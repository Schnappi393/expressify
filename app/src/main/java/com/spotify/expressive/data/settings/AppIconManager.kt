package com.spotify.expressive.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Immutable
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory

@Immutable
enum class AppIconOption(
    val id: String,
    val aliasClassName: String,
    val label: String,
) {
    EXPRESSIVE(
        id = "expressive",
        aliasClassName = "com.spotify.expressive.MainActivityAliasExpressive",
        label = "Expressive",
    ),
    CLASSIC_GREEN(
        id = "classic_green",
        aliasClassName = "com.spotify.expressive.MainActivityAliasClassicGreen",
        label = "Classic Green",
    ),
    OLED_MINIMAL(
        id = "oled_minimal",
        aliasClassName = "com.spotify.expressive.MainActivityAliasOledMinimal",
        label = "OLED Minimal",
    ),
    MATERIAL_YOU(
        id = "material_you",
        aliasClassName = "com.spotify.expressive.MainActivityAliasMaterialYou",
        label = "Material You",
    ),
    NEON_MIDNIGHT(
        id = "neon_midnight",
        aliasClassName = "com.spotify.expressive.MainActivityAliasNeonMidnight",
        label = "Neon Midnight",
    ),
    ;

    companion object {
        fun fromId(id: String?): AppIconOption =
            entries.firstOrNull { it.id == id } ?: EXPRESSIVE
    }
}

/**
 * Verwaltet den sicheren Wechsel zwischen den 5 `<activity-alias>`-Launcher-Icons im Manifest:
 * - Aktiviert ZUERST den neuen Alias (`COMPONENT_ENABLED_STATE_ENABLED`, `DONT_KILL_APP`)
 * - Deaktiviert erst DANACH alle übrigen Aliase (`COMPONENT_ENABLED_STATE_DISABLED`, `DONT_KILL_APP`),
 *   sodass die App zu keinem Zeitpunkt aus dem Launcher verschwindet.
 * - OAuth-Deep-Links (`spotifyexpressive://callback`) liegen direkt auf `MainActivity` und bleiben
 *   unabhängig vom aktiven Icon zu 100% funktionsfähig.
 */
object AppIconManager {

    fun getCurrentEnabledIcon(context: Context): AppIconOption {
        val pm = context.packageManager
        val pkg = context.packageName
        AppIconOption.entries.forEach { option ->
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, option.aliasClassName))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return option
            }
        }
        return AppIconOption.EXPRESSIVE
    }

    fun applyIcon(context: Context, target: AppIconOption): Boolean {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName

            // Schritt 1: Neuen Alias zuerst aktivieren, damit immer mind. 1 Launcher-Eintrag aktiv ist
            val targetComp = ComponentName(pkg, target.aliasClassName)
            pm.setComponentEnabledSetting(
                targetComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )

            // Schritt 2: Erst danach alle anderen Aliase sauber deaktivieren
            AppIconOption.entries
                .filter { it != target }
                .forEach { other ->
                    val otherComp = ComponentName(pkg, other.aliasClassName)
                    pm.setComponentEnabledSetting(
                        otherComp,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }

            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "App-Icon gewechselt auf '${target.label}' (${target.aliasClassName})",
            )
            true
        }.onFailure { err ->
            DiagnosticsLogger.logError(
                category = LogCategory.SYSTEM,
                message = "App-Icon-Wechsel fehlgeschlagen: ${err.message}",
                throwable = err,
            )
        }.getOrDefault(false)
    }
}
