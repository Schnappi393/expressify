package com.spotify.expressive.data.update

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

private val Context.changelogDataStore by preferencesDataStore(name = "spotify_expressive_changelog")

@Immutable
data class ChangelogFeatureItem(
    val iconKey: String,
    val badge: String,
    val title: String,
    val description: String,
)

@Immutable
data class ChangelogUiState(
    val shouldShowWhatsNew: Boolean = false,
    val currentVersionName: String = "1.10.11",
    val currentVersionCode: Long = 28L,
    val lastSeenVersionName: String? = null,
    val isLoadingGitHubNotes: Boolean = false,
    val githubReleaseTitle: String? = null,
    val githubReleaseNotes: String? = null,
    val githubReleaseTag: String? = null,
)

class ChangelogManager(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.changelogDataStore

    private val _state = MutableStateFlow(
        ChangelogUiState(
            currentVersionName = getInstalledVersionName(appContext),
            currentVersionCode = getInstalledVersionCode(appContext),
        ),
    )
    val state: StateFlow<ChangelogUiState> = _state.asStateFlow()

    private var hasCheckedStartup = false

    fun checkVersionOnStartup() {
        if (hasCheckedStartup) return
        hasCheckedStartup = true

        scope.launch(Dispatchers.IO) {
            val currentName = getInstalledVersionName(appContext)
            val currentCode = getInstalledVersionCode(appContext)
            val prefs = runCatching { dataStore.data.first() }.getOrNull()
            val lastSeenName = prefs?.get(KEY_LAST_SEEN_VERSION_NAME)
            val lastSeenCode = prefs?.get(KEY_LAST_SEEN_VERSION_CODE)

            val isNewUpdate = lastSeenName != currentName || (lastSeenCode != null && lastSeenCode != currentCode)
            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "Changelog-Prüfung: aktuell=v$currentName ($currentCode), zuletzt gesehen=${lastSeenName ?: "keine"} ($lastSeenCode) -> showWhatsNew=$isNewUpdate",
            )

            _state.update {
                it.copy(
                    shouldShowWhatsNew = isNewUpdate,
                    currentVersionName = currentName,
                    currentVersionCode = currentCode,
                    lastSeenVersionName = lastSeenName,
                )
            }

            if (isNewUpdate) {
                fetchGitHubReleaseNotesAsync()
            }
        }
    }

    fun openWhatsNewManually() {
        _state.update {
            it.copy(
                shouldShowWhatsNew = true,
                currentVersionName = getInstalledVersionName(appContext),
                currentVersionCode = getInstalledVersionCode(appContext),
            )
        }
        if (_state.value.githubReleaseNotes == null && !_state.value.isLoadingGitHubNotes) {
            fetchGitHubReleaseNotesAsync()
        }
    }

    fun markCurrentVersionAsSeen() {
        val currentName = getInstalledVersionName(appContext)
        val currentCode = getInstalledVersionCode(appContext)
        _state.update {
            it.copy(
                shouldShowWhatsNew = false,
                lastSeenVersionName = currentName,
            )
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                dataStore.edit { prefs ->
                    prefs[KEY_LAST_SEEN_VERSION_NAME] = currentName
                    prefs[KEY_LAST_SEEN_VERSION_CODE] = currentCode
                }
            }
        }
    }

    private fun fetchGitHubReleaseNotesAsync() {
        scope.launch(Dispatchers.IO) {
            _state.update { it.copy(isLoadingGitHubNotes = true) }
            try {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/Schnappi393/expressify/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Expressify-Android")
                    .build()

                val response = withContext(Dispatchers.IO) { okHttpClient.newCall(request).execute() }
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        _state.update { it.copy(isLoadingGitHubNotes = false) }
                        return@launch
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) {
                        _state.update { it.copy(isLoadingGitHubNotes = false) }
                        return@launch
                    }
                    val release = json.decodeFromString<GitHubRelease>(body)
                    val currentVersion = getInstalledVersionName(appContext)
                    val releaseVersion = release.tagName.trim().removePrefix("v").removePrefix("V")
                    val matchesCurrent = releaseVersion.equals(currentVersion, ignoreCase = true)
                    val notes = if (matchesCurrent) release.body?.trim()?.takeIf { it.isNotBlank() } else null
                    _state.update {
                        it.copy(
                            isLoadingGitHubNotes = false,
                            githubReleaseTitle = if (matchesCurrent) (release.name?.takeIf { n -> n.isNotBlank() } ?: release.tagName) else null,
                            githubReleaseNotes = notes,
                            githubReleaseTag = if (matchesCurrent) release.tagName else null,
                        )
                    }
                }
            } catch (_: Exception) {
                _state.update { it.copy(isLoadingGitHubNotes = false) }
            }
        }
    }

    companion object {
        private val KEY_LAST_SEEN_VERSION_NAME = stringPreferencesKey("last_seen_version_name")
        private val KEY_LAST_SEEN_VERSION_CODE = longPreferencesKey("last_seen_version_code")

        val CURRENT_FEATURES: List<ChangelogFeatureItem>
            get() {
                val s = com.spotify.expressive.ui.i18n.currentAppStrings
                return listOf(
                    ChangelogFeatureItem(
                        iconKey = "devices",
                        badge = s.whatsNewConnectBadge,
                        title = s.whatsNewConnectTitle,
                        description = s.whatsNewConnectDesc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "design_studio",
                        badge = s.whatsNewNameBadge,
                        title = s.whatsNewNameTitle,
                        description = s.whatsNewNameDesc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "lyrics_translate",
                        badge = s.whatsNewF1Badge,
                        title = s.whatsNewF1Title,
                        description = s.whatsNewF1Desc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "podcast_video",
                        badge = s.whatsNewF2Badge,
                        title = s.whatsNewF2Title,
                        description = s.whatsNewF2Desc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "login",
                        badge = s.whatsNewF3Badge,
                        title = s.whatsNewF3Title,
                        description = s.whatsNewF3Desc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "repeat",
                        badge = s.whatsNewF5Badge,
                        title = s.whatsNewF5Title,
                        description = s.whatsNewF5Desc,
                    ),
                    ChangelogFeatureItem(
                        iconKey = "song_credits",
                        badge = s.whatsNewF4Badge,
                        title = s.whatsNewF4Title,
                        description = s.whatsNewF4Desc,
                    ),
                )
            }

        val V1_1_0_FEATURES: List<ChangelogFeatureItem>
            get() = CURRENT_FEATURES

        fun getInstalledVersionName(context: Context): String =
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.10.0"

        fun getInstalledVersionCode(context: Context): Long =
            runCatching {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
            }.getOrDefault(17L)
    }
}
