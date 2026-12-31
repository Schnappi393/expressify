package com.spotify.expressive.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val badge: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
    CRASH("CRASH"),
}

enum class LogCategory(val label: String) {
    AUTH("Auth / PKCE"),
    HTTP("Web API / HTTP"),
    APP_REMOTE("App Remote SDK"),
    PLAYBACK("Playback"),
    SYSTEM("System / UI"),
    CRASH("Crash"),
}

@Immutable
data class DiagnosticEntry(
    val id: Long,
    val timestampMs: Long,
    val formattedTime: String,
    val level: LogLevel,
    val category: LogCategory,
    val message: String,
    val details: String? = null,
)

@Immutable
data class CrashReport(
    val timestampMs: Long,
    val formattedTime: String,
    val threadName: String,
    val exceptionType: String,
    val message: String,
    val stackTrace: String,
    val recentLogsSnapshot: String,
) {
    fun toFormattedReport(): String = buildString {
        appendLine("=== EXPRESSIFY ABSTURZBERICHT ===")
        appendLine("Zeitpunkt: $formattedTime")
        appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        appendLine("Thread: $threadName")
        appendLine("Exception: $exceptionType: $message")
        appendLine()
        appendLine("--- STACKTRACE ---")
        appendLine(stackTrace.trim())
        if (recentLogsSnapshot.isNotBlank()) {
            appendLine()
            appendLine("--- LETZTE LOGS VOR DEM ABSTURZ ---")
            appendLine(recentLogsSnapshot.trim())
        }
    }
}

/**
 * Zentrales Absturz- und Bug-Logging-System:
 * - Installiert einen globalen [Thread.UncaughtExceptionHandler], der jeden Absturz samt Stacktrace
 *   und den letzten Log-Einträgen vor dem Prozess-Ende synchron auf den Flash-Speicher schreibt.
 * - Hält einen reaktiven Ring-Buffer ([entries]) für die In-App-Diagnose-Konsole und spiegelt alle
 *   Einträge persistent in `filesDir/diagnostics/session.log`.
 */
object DiagnosticsLogger {

    private const val MAX_ENTRIES = 250
    private const val MAX_PERSISTED_LINES = 400
    private const val TAG = "SpotifyDiag"

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    private var diagnosticsDir: File? = null
    private var logFile: File? = null
    private var lastCrashFile: File? = null
    private var previousExceptionHandler: Thread.UncaughtExceptionHandler? = null

    private val nextId = AtomicLong(1L)

    /** Schreibt Log-Zeilen in Reihenfolge abseits der aufrufenden Threads – jeder HTTP-Aufruf wird protokolliert. */
    private val diskExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "diagnostics-log").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    private fun onDiskThread(task: () -> Unit) {
        runCatching { diskExecutor.execute { runCatching(task) } }
    }

    private val _entries = MutableStateFlow<List<DiagnosticEntry>>(emptyList())
    val entries: StateFlow<List<DiagnosticEntry>> = _entries.asStateFlow()

    private val _lastCrash = MutableStateFlow<CrashReport?>(null)
    val lastCrash: StateFlow<CrashReport?> = _lastCrash.asStateFlow()

    fun init(context: Context) {
        val dir = File(context.applicationContext.filesDir, "diagnostics").apply { mkdirs() }
        diagnosticsDir = dir
        logFile = File(dir, "session.log")
        lastCrashFile = File(dir, "last_crash.txt")

        installUncaughtExceptionHandler()
        onDiskThread {
            loadPersistedCrashReport()
            loadPersistedSessionLogs()
            inspectLastProcessExitReason(context.applicationContext)
        }

        logInfo(
            category = LogCategory.SYSTEM,
            message = "App gestartet (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})",
        )
    }

    private fun inspectLastProcessExitReason(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
            val latest = reasons.firstOrNull() ?: return
            val reasonLabel = when (latest.reason) {
                ApplicationExitInfo.REASON_ANR -> "ANR (Main-Thread blockiert)"
                ApplicationExitInfo.REASON_CRASH -> "Java/Kotlin Crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native Crash (SIGSEGV/SIGABRT)"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Ressourcenlimit"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "Low Memory Killer"
                else -> null
            }
            if (reasonLabel != null) {
                val exitTime = synchronized(timeFormat) { timeFormat.format(Date(latest.timestamp)) }
                logWarn(
                    category = LogCategory.CRASH,
                    message = "Letzter Prozess-Exit ($exitTime): $reasonLabel",
                    details = "PID=${latest.pid}, Status=${latest.status}, Beschreibung: ${latest.description ?: "-"}",
                )
            }
        }
    }

    private fun installUncaughtExceptionHandler() {
        val currentHandler = Thread.getDefaultUncaughtExceptionHandler()
        if (currentHandler === uncaughtHandler) return
        previousExceptionHandler = currentHandler
        Thread.setDefaultUncaughtExceptionHandler(uncaughtHandler)
    }

    private val uncaughtHandler = Thread.UncaughtExceptionHandler { thread, throwable ->
        runCatching {
            val now = System.currentTimeMillis()
            val formatted = synchronized(timeFormat) { timeFormat.format(Date(now)) }
            val stack = Log.getStackTraceString(throwable)
            val recentLogs = _entries.value.take(40).reversed().joinToString("\n") { entry ->
                "[${entry.formattedTime}] [${entry.level.badge}] [${entry.category.label}] ${entry.message}" +
                    (entry.details?.let { "\n  -> ${it.take(500)}" } ?: "")
            }

            val report = CrashReport(
                timestampMs = now,
                formattedTime = formatted,
                threadName = thread.name,
                exceptionType = throwable.javaClass.name,
                message = throwable.message ?: "(keine Nachricht)",
                stackTrace = stack,
                recentLogsSnapshot = recentLogs,
            )

            lastCrashFile?.writeText(
                buildString {
                    appendLine("TIMESTAMP_MS=$now")
                    appendLine("TIME=$formatted")
                    appendLine("THREAD=${thread.name}")
                    appendLine("TYPE=${throwable.javaClass.name}")
                    appendLine("MESSAGE=${(throwable.message ?: "").replace('\n', ' ')}")
                    appendLine("===STACK===")
                    appendLine(stack)
                    appendLine("===LOGS===")
                    appendLine(recentLogs)
                },
            )

            appendToDiskLog(
                formattedTime = formatted,
                level = LogLevel.CRASH,
                category = LogCategory.CRASH,
                message = "UNCAUGHT EXCEPTION in Thread ${thread.name}: ${throwable.javaClass.simpleName}: ${throwable.message}",
                details = stack,
            )
        }
        previousExceptionHandler?.uncaughtException(thread, throwable)
    }

    private fun isCancellation(throwable: Throwable?, message: String? = null): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 10) {
            if (cur is kotlinx.coroutines.CancellationException || cur is java.util.concurrent.CancellationException) {
                return true
            }
            cur = cur.cause
            depth++
        }
        if (!message.isNullOrBlank() && message.contains("was cancelled", ignoreCase = true)) {
            if (message.contains("Playback-Fehler:", ignoreCase = true) ||
                message.contains("CancellationException", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun isLegacyCancellationLogLine(line: String): Boolean =
        line.contains("CancellationException", ignoreCase = true) ||
            (line.contains("Playback-Fehler:", ignoreCase = true) && line.contains("was cancelled", ignoreCase = true))

    fun logInfo(category: LogCategory, message: String, details: String? = null) {
        record(LogLevel.INFO, category, message, details)
    }

    fun logWarn(category: LogCategory, message: String, details: String? = null, throwable: Throwable? = null) {
        if (isCancellation(throwable, message)) return
        val fullDetails = mergeDetails(details, throwable)
        record(LogLevel.WARN, category, message, fullDetails)
    }

    fun logError(category: LogCategory, message: String, throwable: Throwable? = null, details: String? = null) {
        if (isCancellation(throwable, message)) return
        val fullDetails = mergeDetails(details, throwable)
        record(LogLevel.ERROR, category, message, fullDetails)
    }

    @Synchronized
    private fun record(
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String?,
    ) {
        val now = System.currentTimeMillis()
        val formatted = synchronized(timeFormat) { timeFormat.format(Date(now)) }
        val entry = DiagnosticEntry(
            id = nextId.getAndIncrement(),
            timestampMs = now,
            formattedTime = formatted,
            level = level,
            category = category,
            message = message,
            details = details?.takeIf { it.isNotBlank() },
        )

        when (level) {
            LogLevel.INFO -> Log.i(TAG, if (details.isNullOrBlank()) "[${category.label}] $message" else "[${category.label}] $message\n$details")
            LogLevel.WARN -> Log.w(TAG, "[${category.label}] $message ${details.orEmpty()}")
            LogLevel.ERROR, LogLevel.CRASH -> Log.e(TAG, "[${category.label}] $message\n${details.orEmpty()}")
        }

        _entries.update { current ->
            (listOf(entry) + current).take(MAX_ENTRIES)
        }

        onDiskThread { appendToDiskLog(formatted, level, category, message, details) }
    }

    private fun mergeDetails(details: String?, throwable: Throwable?): String? {
        val stack = throwable?.let {
            "${it.javaClass.name}: ${it.message}\n${Log.getStackTraceString(it)}".trim()
        }
        return when {
            !details.isNullOrBlank() && !stack.isNullOrBlank() -> "$details\n\n$stack"
            !details.isNullOrBlank() -> details
            !stack.isNullOrBlank() -> stack
            else -> null
        }
    }

    private fun appendToDiskLog(
        formattedTime: String,
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String?,
    ) {
        val file = logFile ?: return
        runCatching {
            val singleLineDetails = details
                ?.replace("\r", "")
                ?.replace("\n", " ⏎ ")
                ?.take(1200)
            val line = buildString {
                append(formattedTime)
                append(" | ")
                append(level.name)
                append(" | ")
                append(category.name)
                append(" | ")
                append(message.replace("\n", " "))
                if (!singleLineDetails.isNullOrBlank()) {
                    append(" | ")
                    append(singleLineDetails)
                }
                append('\n')
            }
            file.appendText(line)
        }
    }

    private fun loadPersistedSessionLogs() {
        val file = logFile ?: return
        if (!file.exists()) return
        runCatching {
            val rawLines = file.readLines()
            val cleanedLines = rawLines.filterNot(::isLegacyCancellationLogLine)
            val lines = cleanedLines.takeLast(MAX_PERSISTED_LINES)
            if (cleanedLines.size != rawLines.size || cleanedLines.size > MAX_PERSISTED_LINES) {
                file.writeText(if (lines.isEmpty()) "" else lines.joinToString("\n") + "\n")
            }
            lines.takeLast(120).forEach { rawLine ->
                Log.i(TAG, "[HIST] $rawLine")
            }
            val parsed = lines.mapNotNull { line ->
                val parts = line.split(" | ", limit = 5)
                if (parts.size < 4) return@mapNotNull null
                val time = parts[0]
                val level = runCatching { LogLevel.valueOf(parts[1]) }.getOrDefault(LogLevel.INFO)
                val cat = runCatching { LogCategory.valueOf(parts[2]) }.getOrDefault(LogCategory.SYSTEM)
                val msg = parts[3]
                val det = parts.getOrNull(4)?.replace(" ⏎ ", "\n")
                DiagnosticEntry(
                    id = nextId.getAndIncrement(),
                    timestampMs = 0L,
                    formattedTime = time,
                    level = level,
                    category = cat,
                    message = msg,
                    details = det,
                )
            }.reversed()
            // Seit dem Start sind evtl. schon neue Einträge da – die alten gehören dahinter
            _entries.update { current -> (current + parsed).take(MAX_ENTRIES) }
        }
    }

    private fun loadPersistedCrashReport() {
        val file = lastCrashFile ?: return
        if (!file.exists()) return
        runCatching {
            val content = file.readText()
            if (content.isBlank()) return
            val stackMarker = "===STACK===\n"
            val logsMarker = "===LOGS===\n"
            val headerPart = content.substringBefore(stackMarker, "")
            val stackAndLogs = content.substringAfter(stackMarker, "")
            val stack = stackAndLogs.substringBefore(logsMarker, stackAndLogs).trim()
            val logs = stackAndLogs.substringAfter(logsMarker, "").trim()

            val headerMap = headerPart.lines()
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
                }
                .toMap()

            _lastCrash.value = CrashReport(
                timestampMs = headerMap["TIMESTAMP_MS"]?.toLongOrNull() ?: 0L,
                formattedTime = headerMap["TIME"] ?: "Unbekannt",
                threadName = headerMap["THREAD"] ?: "main",
                exceptionType = headerMap["TYPE"] ?: "Throwable",
                message = headerMap["MESSAGE"] ?: "",
                stackTrace = stack,
                recentLogsSnapshot = logs,
            )
        }
    }

    fun dismissCrashReport() {
        _lastCrash.value = null
        onDiskThread { lastCrashFile?.delete() }
    }

    fun clearLogs() {
        _entries.value = emptyList()
        onDiskThread { logFile?.writeText("") }
        logInfo(LogCategory.SYSTEM, "Diagnose-Protokoll geleert")
    }

    /** Erzeugt einen vollständigen Diagnosebericht zum Kopieren und Einfügen in den Chat. */
    fun buildFullReport(extraStateSummary: String = ""): String = buildString {
        appendLine("==========================================")
        appendLine("EXPRESSIFY – BUG & CRASH REPORT")
        appendLine("==========================================")
        appendLine("Erstellt: ${synchronized(timeFormat) { timeFormat.format(Date()) }}")
        appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("Package: com.spotify.expressive")
        if (extraStateSummary.isNotBlank()) {
            appendLine()
            appendLine("--- AKTUELLER APP-ZUSTAND ---")
            appendLine(extraStateSummary.trim())
        }

        _lastCrash.value?.let { crash ->
            appendLine()
            appendLine(crash.toFormattedReport())
        }

        appendLine()
        appendLine("--- DIAGNOSE-LOGS (neueste zuerst, ${_entries.value.size} Einträge) ---")
        _entries.value.take(120).forEach { entry ->
            appendLine("[${entry.formattedTime}] [${entry.level.badge}] [${entry.category.label}] ${entry.message}")
            if (!entry.details.isNullOrBlank()) {
                entry.details.lines().take(25).forEach { line ->
                    appendLine("    $line")
                }
            }
        }
    }
}
