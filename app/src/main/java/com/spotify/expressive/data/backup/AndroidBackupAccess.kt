package com.spotify.expressive.data.backup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.spotify.expressive.BuildConfig
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AppIconManager
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.system.MusicAlarmManager
import java.io.InputStream
import java.io.OutputStream

/** Verbindet die Sicherung mit den echten Teilen der App und der Android-Dateiauswahl. */
class AndroidBackupAccess(
    context: Context,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: ListeningHistoryRepository,
    private val alarmManager: MusicAlarmManager,
) : BackupAppAccess {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    override val appVersion: String get() = BuildConfig.VERSION_NAME
    override val alarm: MusicAlarmConfig get() = alarmManager.config.value
    override val appIcon: AppIconOption get() = AppIconManager.getCurrentEnabledIcon(appContext)
    override val canSetExactAlarms: Boolean get() = alarmManager.canScheduleExactAlarms()

    override val canPostNotifications: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    override fun applyAlarm(config: MusicAlarmConfig) = alarmManager.updateConfig(config)

    override fun applyAppIcon(icon: AppIconOption): Boolean {
        val isApplied = AppIconManager.applyIcon(appContext, icon)
        if (isApplied) settingsRepository.setSelectedAppIconId(icon.id)
        return isApplied
    }

    override suspend fun history(): List<ListeningSessionRecord> = historyRepository.loadedSessions()

    override suspend fun mergeHistory(records: List<ListeningSessionRecord>): Int = historyRepository.mergeBackup(records)

    override fun openInput(uri: String): InputStream? = resolver.openInputStream(uri.toUri())

    /** „wt“ kürzt eine vorhandene, längere Datei. Manche Speicheranbieter kennen nur „w“. */
    override fun openOutput(uri: String): OutputStream? =
        runCatching { resolver.openOutputStream(uri.toUri(), "wt") }
            .getOrElse { resolver.openOutputStream(uri.toUri(), "w") }
}
