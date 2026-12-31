package com.spotify.expressive.data.lyrics

import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.spotify.expressive.data.settings.LyricsTranslationLanguage
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Immutable
sealed interface LyricsTranslationUiState {
    data object Off : LyricsTranslationUiState
    data class DownloadingModel(
        val sourceLanguageCode: String,
        val targetLanguageCode: String,
        val targetLabel: String,
    ) : LyricsTranslationUiState

    data class Translating(
        val sourceLanguageCode: String,
        val targetLanguageCode: String,
    ) : LyricsTranslationUiState

    data class SameLanguage(
        val languageCode: String,
        val languageLabel: String,
    ) : LyricsTranslationUiState

    data class Translated(
        val sourceLanguageCode: String,
        val targetLanguageCode: String,
        val lines: List<String>,
    ) : LyricsTranslationUiState

    data class Error(val message: String) : LyricsTranslationUiState
}

/**
 * Vollständig lokale On-Device-Live-Übersetzung für Songtexte über Google ML Kit:
 * - Automatische Ausgangssprachen-Erkennung via [LanguageIdentification]
 * - Modell-Check & automatischer Download fehlender Sprachpakete (`downloadModelIfNeeded`)
 * - Asynchrone zeilenweise Übersetzung auf `Dispatchers.Default` mit Refrain-Deduplizierung
 * - RAM-Cache ([LruCache] nach `trackId + targetLang`) gegen doppelte Rechenarbeit
 * - Intelligentes Überspringen, wenn Ausgangssprache == Zielsprache
 */
class LyricsTranslationManager {

    private sealed interface CachedEntry {
        data class TranslatedLines(
            val sourceLang: String,
            val targetLang: String,
            val lines: List<String>,
        ) : CachedEntry

        data class SameLang(
            val langCode: String,
            val label: String,
        ) : CachedEntry
    }

    private val cache = LruCache<String, CachedEntry>(48)

    fun getCached(trackId: String, targetLangCode: String): LyricsTranslationUiState? {
        if (trackId.isBlank()) return null
        val key = cacheKey(trackId, targetLangCode)
        return when (val hit = cache.get(key)) {
            is CachedEntry.TranslatedLines -> LyricsTranslationUiState.Translated(
                sourceLanguageCode = hit.sourceLang,
                targetLanguageCode = hit.targetLang,
                lines = hit.lines,
            )
            is CachedEntry.SameLang -> LyricsTranslationUiState.SameLanguage(
                languageCode = hit.langCode,
                languageLabel = languageDisplayName(hit.langCode),
            )
            null -> null
        }
    }

    suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricsLine>,
        targetLangCode: String,
        onStateChange: (LyricsTranslationUiState) -> Unit,
    ) {
        if (lines.isEmpty()) {
            onStateChange(LyricsTranslationUiState.Off)
            return
        }

        val targetLangOption = LyricsTranslationLanguage.fromCode(targetLangCode)
        val targetMlKitLang = TranslateLanguage.fromLanguageTag(targetLangOption.code)
            ?: TranslateLanguage.GERMAN
        val key = cacheKey(trackId, targetMlKitLang)

        getCached(trackId, targetMlKitLang)?.let { cachedState ->
            onStateChange(cachedState)
            return
        }

        withContext(Dispatchers.Default) {
            try {
                // 1. Ausgangssprache automatisch aus repräsentativen Zeilen bestimmen
                val sampleText = lines
                    .asSequence()
                    .map { it.text.trim() }
                    .filter { it.length >= 4 && !it.all { ch -> !ch.isLetter() } }
                    .take(14)
                    .joinToString("\n")
                    .take(700)

                if (sampleText.isBlank()) {
                    onStateChange(LyricsTranslationUiState.Error(currentAppStrings.playerTexts.noTranslatableLyrics))
                    return@withContext
                }

                val detectedSource = detectSourceLanguage(sampleText, targetMlKitLang)
                if (detectedSource == null) {
                    onStateChange(LyricsTranslationUiState.Error(currentAppStrings.playerTexts.sourceLanguageUnknown))
                    return@withContext
                }

                // 2. Intelligentes Überspringen, wenn bereits in Zielsprache
                if (detectedSource.equals(targetMlKitLang, ignoreCase = true)) {
                    val label = languageDisplayName(detectedSource)
                    cache.put(key, CachedEntry.SameLang(detectedSource, label))
                    onStateChange(LyricsTranslationUiState.SameLanguage(detectedSource, label))
                    return@withContext
                }

                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(detectedSource)
                    .setTargetLanguage(targetMlKitLang)
                    .build()
                val translator = Translation.getClient(options)

                try {
                    // 3. Prüfen, ob beide Sprachpakete bereits lokal gespeichert sind
                    val modelManager = RemoteModelManager.getInstance()
                    val sourceModel = TranslateRemoteModel.Builder(detectedSource).build()
                    val targetModel = TranslateRemoteModel.Builder(targetMlKitLang).build()
                    val sourceReady = runCatching { modelManager.isModelDownloaded(sourceModel).awaitTask() }.getOrDefault(false)
                    val targetReady = runCatching { modelManager.isModelDownloaded(targetModel).awaitTask() }.getOrDefault(false)

                    if (!sourceReady || !targetReady) {
                        onStateChange(
                            LyricsTranslationUiState.DownloadingModel(
                                sourceLanguageCode = detectedSource,
                                targetLanguageCode = targetMlKitLang,
                                targetLabel = targetLangOption.label,
                            ),
                        )
                        DiagnosticsLogger.logInfo(
                            LogCategory.SYSTEM,
                            "ML Kit lädt Sprachpaket ($detectedSource -> $targetMlKitLang)…",
                        )
                        val conditions = DownloadConditions.Builder().build()
                        translator.downloadModelIfNeeded(conditions).awaitTask()
                    }

                    // 4. Zeilen asynchron übersetzen (wiederholte Refrains nur 1x berechnen)
                    onStateChange(
                        LyricsTranslationUiState.Translating(
                            sourceLanguageCode = detectedSource,
                            targetLanguageCode = targetMlKitLang,
                        ),
                    )

                    val lineMemo = HashMap<String, String>(lines.size)
                    val translatedLines = ArrayList<String>(lines.size)
                    for (line in lines) {
                        val raw = line.text.trim()
                        if (raw.isEmpty() || raw.none { it.isLetter() }) {
                            translatedLines.add("")
                            continue
                        }
                        val memoHit = lineMemo[raw]
                        if (memoHit != null) {
                            translatedLines.add(memoHit)
                        } else {
                            val translated = translator.translate(raw).awaitTask().trim()
                            val clean = if (translated.equals(raw, ignoreCase = true)) "" else translated
                            lineMemo[raw] = clean
                            translatedLines.add(clean)
                        }
                    }

                    val immutable = translatedLines.toList()
                    cache.put(
                        key,
                        CachedEntry.TranslatedLines(
                            sourceLang = detectedSource,
                            targetLang = targetMlKitLang,
                            lines = immutable,
                        ),
                    )
                    onStateChange(
                        LyricsTranslationUiState.Translated(
                            sourceLanguageCode = detectedSource,
                            targetLanguageCode = targetMlKitLang,
                            lines = immutable,
                        ),
                    )
                } finally {
                    runCatching { translator.close() }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                DiagnosticsLogger.logWarn(
                    category = LogCategory.SYSTEM,
                    message = "Lyrics-Übersetzung fehlgeschlagen: ${e.message}",
                    throwable = e,
                )
                onStateChange(
                    LyricsTranslationUiState.Error(
                        currentAppStrings.playerTexts.translationUnavailable,
                    ),
                )
            }
        }
    }

    private suspend fun detectSourceLanguage(sample: String, targetLang: String): String? {
        val identifier = LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.32f)
                .build(),
        )
        return try {
            val topTag = identifier.identifyLanguage(sample).awaitTask()
            val mappedTop = if (topTag != "und") TranslateLanguage.fromLanguageTag(topTag) else null
            if (mappedTop != null) {
                mappedTop
            } else {
                val candidates = identifier.identifyPossibleLanguages(sample).awaitTask()
                candidates
                    .sortedByDescending { it.confidence }
                    .firstNotNullOfOrNull { candidate ->
                        if (candidate.languageTag == "und") null
                        else TranslateLanguage.fromLanguageTag(candidate.languageTag)
                    }
                    ?: if (!targetLang.equals(TranslateLanguage.ENGLISH, ignoreCase = true)) {
                        TranslateLanguage.ENGLISH
                    } else {
                        null
                    }
            }
        } finally {
            runCatching { identifier.close() }
        }
    }

    private fun languageDisplayName(code: String): String =
        LyricsTranslationLanguage.entries.firstOrNull { it.code.equals(code, ignoreCase = true) }?.label
            ?: Locale.forLanguageTag(currentAppStrings.language.code).let { appLocale ->
                Locale.forLanguageTag(code).getDisplayLanguage(appLocale).replaceFirstChar { it.titlecase(appLocale) }
            }

    private fun cacheKey(trackId: String, targetLang: String): String =
        "${trackId.trim()}::${targetLang.lowercase(Locale.ROOT)}"
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exc ->
        if (cont.isActive) cont.resumeWithException(exc)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.cancel()
    }
}
