package com.spotify.expressive.data.audio

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.math.roundToInt

private val Context.equalizerDataStore by preferencesDataStore(name = "spotify_expressive_equalizer")

enum class AudioOutputRouteType(
    val id: String,
) {
    SPEAKER("speaker"),
    BLUETOOTH("bluetooth"),
    USB_DAC("usb_dac"),
    WIRED_IEM("wired_iem"),
}

@Immutable
@Serializable
data class EqualizerPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    /** 5 Frequenzbänder in dB (-8.0f .. +8.0f): 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz */
    val bandGainsDb: List<Float>,
    /** 0f .. 100f */
    val bassBoostPercent: Float = 0f,
    /** 0f .. 100f */
    val virtualizerPercent: Float = 0f,
    val isCustom: Boolean = false,
)

@Immutable
data class ActiveAudioOutput(
    val routeType: AudioOutputRouteType = AudioOutputRouteType.SPEAKER,
    /** Leer, wenn es keinen eigenen Gerätenamen gibt (interner Lautsprecher). */
    val deviceName: String = "",
)

@Immutable
data class EqualizerUiState(
    val enabled: Boolean = true,
    val activePresetId: String = EqualizerManager.PRESET_FLAT_ID,
    val bandFrequenciesHz: List<Int> = EqualizerManager.DEFAULT_BAND_FREQUENCIES_HZ,
    val bandLabels: List<String> = EqualizerManager.DEFAULT_BAND_LABELS,
    val bandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val bassBoostPercent: Float = 0f,
    val virtualizerPercent: Float = 0f,
    val builtInPresets: List<EqualizerPreset> = EqualizerManager.BUILT_IN_PRESETS,
    val customPresets: List<EqualizerPreset> = emptyList(),
    val autoSwitchEnabled: Boolean = false,
    /** Zuordnung AudioOutputRouteType.id -> Preset.id (oder null für "Keine Änderung") */
    val autoRoutePresets: Map<String, String> = EqualizerManager.DEFAULT_AUTO_ROUTE_PRESETS,
    val activeOutput: ActiveAudioOutput = ActiveAudioOutput(),
    val hardwareAttached: Boolean = false,
) {
    val allPresets: List<EqualizerPreset>
        get() = builtInPresets + customPresets

    val activePresetName: String
        get() = allPresets.firstOrNull { it.id == activePresetId }?.let { currentAppStrings.deviceTexts.presetName(it) }
            ?: currentAppStrings.deviceTexts.eqCustomManual
}

class EqualizerManager(
    context: Context,
    private val scope: CoroutineScope,
    private val json: Json,
) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.equalizerDataStore
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    private var hardwareEqualizer: Equalizer? = null
    private var hardwareBassBoost: BassBoost? = null
    private var hardwareVirtualizer: Virtualizer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var boundSessionId: Int = -1

    /** Zuletzt an die Audio-Hardware übertragene Einstellung. */
    private data class AppliedEffects(
        val enabled: Boolean,
        val bandGainsDb: List<Float>,
        val bassBoostPercent: Float,
        val virtualizerPercent: Float,
    )

    private var lastApplied: AppliedEffects? = null

    @Volatile
    private var persistJob: Job? = null

    /** Laden und Speichern nie gleichzeitig, sonst könnte ein alter Stand einen gerade eingespielten überschreiben. */
    private val storeMutex = Mutex()

    /**
     * Nur für `data/backup`: Gelesen wird erst, wenn die letzte Änderung gespeichert ist. Ein neuer Stand gilt sofort,
     * auch für den laufenden Klang. Jeder Schlüssel unten im `companion object` steht auch in `BackupCatalog.equalizer`.
     */
    internal val backupStore: DataStore<Preferences> = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow {
            persistJob?.join()
            emitAll(dataStore.data)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            persistJob?.join()
            return storeMutex.withLock {
                dataStore.updateData(transform).also {
                    loadPersistedState()
                    applyCurrentEffectsToHardware()
                }
            }
        }
    }

    private fun EqualizerUiState.toAppliedEffects() =
        AppliedEffects(enabled, bandGainsDb, bassBoostPercent, virtualizerPercent)

    /** Aktuelle Audio-Session-ID für den nativen Android-System-Equalizer (0 = globaler Output-Mix). */
    val currentAudioSessionId: Int
        get() = if (boundSessionId >= 0) boundSessionId else 0

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioOutputRoute(triggerAutoPreset = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshAudioOutputRoute(triggerAutoPreset = true)
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            storeMutex.withLock { loadPersistedState() }
            // Bewusst abseits des Main-Threads: Das Anlegen der AudioFX-Effekte kostet beim App-Start etliche Millisekunden
            runCatching {
                audioManager?.registerAudioDeviceCallback(
                    audioDeviceCallback,
                    Handler(Looper.getMainLooper()),
                )
            }
            refreshAudioOutputRoute(triggerAutoPreset = false)
            bindIfActive(0)
        }
    }

    /** Prüft, ob tatsächlich eine Klangveränderung (EQ/Bass/Virtualizer) aktiv ist. */
    private fun hasActiveAudioProcessing(s: EqualizerUiState = _state.value): Boolean =
        s.enabled && (
            s.bandGainsDb.any { kotlin.math.abs(it) >= 0.05f } ||
                s.bassBoostPercent >= 1f ||
                s.virtualizerPercent >= 1f
            )

    /**
     * Bindet Audio-Effekte nur dann an den globalen Mix (Session 0), wenn sie wirklich aktiv genutzt werden.
     *
     * Wird bei jedem Play und Songwechsel aufgerufen. Sitzt der Effekt bereits unverändert, bleibt er unberührt:
     * Filter mitten in der Wiedergabe neu zu setzen kann hörbar knacken.
     */
    @Synchronized
    fun bindIfActive(sessionId: Int = 0) {
        if (sessionId <= 0 && !hasActiveAudioProcessing()) return
        val isAlreadyApplied = boundSessionId == sessionId &&
            lastApplied == _state.value.toAppliedEffects() &&
            isInControlOfHardware()
        if (!isAlreadyApplied) bindToAudioSession(sessionId)
    }

    private fun isInControlOfHardware(): Boolean = runCatching {
        (hardwareEqualizer ?: dynamicsProcessing)?.hasControl() == true
    }.getOrDefault(false)

    private suspend fun loadPersistedState() {
        runCatching {
            val prefs = dataStore.data.first()
            val enabled = prefs[KEY_EQ_ENABLED] ?: true
            val presetId = prefs[KEY_ACTIVE_PRESET_ID] ?: PRESET_FLAT_ID
            val matchingBuiltIn = BUILT_IN_PRESETS.firstOrNull { it.id == presetId }
            val gainsRaw = prefs[KEY_BAND_GAINS]
            val parsedGains = if (matchingBuiltIn != null) {
                // Für eingebaute Presets immer die audiophilen v1.2.0 Referenzkurven verwenden
                matchingBuiltIn.bandGainsDb
            } else {
                gainsRaw?.split(",")?.mapNotNull { it.toFloatOrNull()?.coerceIn(-8f, 8f) }
                    ?.takeIf { it.size == BAND_COUNT }
                    ?: listOf(0f, 0f, 0f, 0f, 0f)
            }
            val bass = if (matchingBuiltIn != null) {
                (prefs[KEY_BASS_BOOST] ?: matchingBuiltIn.bassBoostPercent).coerceIn(0f, 100f)
            } else {
                (prefs[KEY_BASS_BOOST] ?: 0f).coerceIn(0f, 100f)
            }
            val virt = if (matchingBuiltIn != null) {
                (prefs[KEY_VIRTUALIZER] ?: matchingBuiltIn.virtualizerPercent).coerceIn(0f, 100f)
            } else {
                (prefs[KEY_VIRTUALIZER] ?: 0f).coerceIn(0f, 100f)
            }
            val autoSwitch = prefs[KEY_AUTO_SWITCH] ?: false

            val customList = prefs[KEY_CUSTOM_PRESETS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<EqualizerPreset>>(raw) }.getOrNull()
            }.orEmpty().map { preset ->
                if (preset.bandGainsDb.size == BAND_COUNT) {
                    preset
                } else {
                    preset.copy(
                        bandGainsDb = List(BAND_COUNT) { idx ->
                            preset.bandGainsDb.getOrElse(idx) { 0f }.coerceIn(-8f, 8f)
                        },
                    )
                }
            }

            val autoMap = prefs[KEY_AUTO_ROUTE_MAP_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
            } ?: DEFAULT_AUTO_ROUTE_PRESETS

            _state.update {
                it.copy(
                    enabled = enabled,
                    activePresetId = presetId,
                    bandGainsDb = parsedGains,
                    bassBoostPercent = bass,
                    virtualizerPercent = virt,
                    customPresets = customList,
                    autoSwitchEnabled = autoSwitch,
                    autoRoutePresets = autoMap,
                )
            }
        }
    }

    private fun persistCurrentState() {
        // Beim Ziehen eines Reglers nur den Endstand schreiben, nicht jeden Zwischenschritt
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) {
            delay(PERSIST_DEBOUNCE_MS)
            storeMutex.withLock {
                val snapshot = _state.value
                runCatching {
                    dataStore.edit { prefs ->
                        prefs[KEY_EQ_ENABLED] = snapshot.enabled
                        prefs[KEY_ACTIVE_PRESET_ID] = snapshot.activePresetId
                        prefs[KEY_BAND_GAINS] = snapshot.bandGainsDb.joinToString(",") {
                            String.format(java.util.Locale.US, "%.2f", it)
                        }
                        prefs[KEY_BASS_BOOST] = snapshot.bassBoostPercent
                        prefs[KEY_VIRTUALIZER] = snapshot.virtualizerPercent
                        prefs[KEY_AUTO_SWITCH] = snapshot.autoSwitchEnabled
                        prefs[KEY_CUSTOM_PRESETS_JSON] = json.encodeToString(snapshot.customPresets)
                        prefs[KEY_AUTO_ROUTE_MAP_JSON] = json.encodeToString(snapshot.autoRoutePresets)
                    }
                }
            }
        }
    }

    /**
     * Bindet `Equalizer`, `BassBoost`, `Virtualizer` (bzw. `DynamicsProcessing` als Fallback).
     * Sendet den AudioFX-Broadcast nur bei einer echten positiven Session-ID (`sessionId > 0`),
     * um `AudioSvc.MusicFx: invalid audio session` Fehler im Logcat zu vermeiden.
     */
    @Synchronized
    fun bindToAudioSession(sessionId: Int = 0) {
        if (sessionId > 0) {
            runCatching {
                val spotifyIntent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "com.spotify.music")
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
                appContext.sendBroadcast(spotifyIntent)
            }
        }

        if (boundSessionId != sessionId || (hardwareEqualizer == null && dynamicsProcessing == null)) {
            releaseHardwareEffects()
            boundSessionId = sessionId

            runCatching {
                hardwareEqualizer = Equalizer(0, sessionId).apply {
                    enabled = _state.value.enabled
                }
            }.onFailure { e ->
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Hardware-Equalizer auf Session $sessionId eingeschränkt (${e.javaClass.simpleName}) – nutze DynamicsProcessing",
                )
            }

            if (_state.value.bassBoostPercent >= 1f) {
                runCatching {
                    hardwareBassBoost = BassBoost(0, sessionId).apply {
                        enabled = _state.value.enabled
                    }
                }
            }

            if (_state.value.virtualizerPercent >= 1f) {
                runCatching {
                    hardwareVirtualizer = Virtualizer(0, sessionId).apply {
                        enabled = _state.value.enabled
                    }
                }
            }

            // DynamicsProcessing nur als Fallback verwenden, falls Hardware-Equalizer nicht verfügbar ist
            if (hardwareEqualizer == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val config = DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        1,
                        true,
                        BAND_COUNT,
                        false,
                        0,
                        false,
                        0,
                        true,
                    ).build()
                    dynamicsProcessing = DynamicsProcessing(0, sessionId, config).apply {
                        enabled = _state.value.enabled
                    }
                }
            }
        }

        _state.update {
            it.copy(hardwareAttached = hardwareEqualizer != null || dynamicsProcessing != null)
        }
        applyCurrentEffectsToHardware(allowBind = false)
    }

    @Synchronized
    private fun applyCurrentEffectsToHardware(allowBind: Boolean = true) {
        val current = _state.value
        val isEnabled = current.enabled

        if (!hasActiveAudioProcessing(current)) {
            if (hardwareEqualizer != null || hardwareBassBoost != null || hardwareVirtualizer != null || dynamicsProcessing != null) {
                releaseHardwareEffects()
                boundSessionId = -1
                _state.update { it.copy(hardwareAttached = false) }
            }
            return
        }

        val sessionId = if (boundSessionId >= 0) boundSessionId else 0
        if (allowBind && hardwareEqualizer == null && dynamicsProcessing == null) {
            bindToAudioSession(sessionId)
            return
        }
        if (current.bassBoostPercent >= 1f && hardwareBassBoost == null) {
            runCatching {
                hardwareBassBoost = BassBoost(0, sessionId).apply { enabled = true }
            }
        }
        if (current.virtualizerPercent >= 1f && hardwareVirtualizer == null) {
            runCatching {
                hardwareVirtualizer = Virtualizer(0, sessionId).apply { enabled = true }
            }
        }

        runCatching {
            hardwareEqualizer?.let { eq ->
                eq.enabled = isEnabled
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minMb = range.getOrElse(0) { -1500 }.toInt()
                val maxMb = range.getOrElse(1) { 1500 }.toInt()

                // Sanfte Headroom-Kompensation gegen Übersteuern/Clipping bei positiven Boosts
                val peakBoostDb = if (isEnabled) (current.bandGainsDb.maxOrNull() ?: 0f).coerceAtLeast(0f) else 0f
                val headroomOffsetDb = if (peakBoostDb > 3.0f) -(peakBoostDb - 3.0f) * 0.45f else 0f

                for (b in 0 until numBands) {
                    val bandShort = b.toShort()
                    val centerFreqHz = (eq.getCenterFreq(bandShort) / 1000).coerceAtLeast(20)
                    val targetDb = if (isEnabled) {
                        interpolateGainAtFrequency(centerFreqHz, current.bandGainsDb) + headroomOffsetDb
                    } else {
                        0f
                    }
                    val totalMb = (targetDb * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(bandShort, totalMb)
                }
            }
        }

        if (hardwareEqualizer == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                dynamicsProcessing?.let { dp ->
                    dp.enabled = isEnabled
                    val cutoffFreqs = floatArrayOf(110f, 450f, 1800f, 7000f, 20000f)
                    val peakBoostDb = if (isEnabled) (current.bandGainsDb.maxOrNull() ?: 0f).coerceAtLeast(0f) else 0f
                    dp.setInputGainAllChannelsTo(if (peakBoostDb > 2.5f) -(peakBoostDb - 2.5f) * 0.5f else 0f)
                    for (i in 0 until BAND_COUNT) {
                        val gain = if (isEnabled) current.bandGainsDb.getOrElse(i) { 0f } else 0f
                        val band = DynamicsProcessing.EqBand(true, cutoffFreqs[i], gain)
                        dp.setPreEqBandAllChannelsTo(i, band)
                    }
                }
            }
        }

        runCatching {
            hardwareBassBoost?.let { bb ->
                bb.enabled = isEnabled && current.bassBoostPercent > 0f
                if (bb.strengthSupported) {
                    // Dezente Skalierung (max 500/1000 bei 100%), damit kein matschiges Clipping entsteht
                    val strength = if (isEnabled) (current.bassBoostPercent * 5f).roundToInt().coerceIn(0, 500).toShort() else 0
                    bb.setStrength(strength)
                }
            }
        }

        runCatching {
            hardwareVirtualizer?.let { virt ->
                virt.enabled = isEnabled && current.virtualizerPercent > 0f
                if (virt.strengthSupported) {
                    val strength = if (isEnabled) (current.virtualizerPercent * 5f).roundToInt().coerceIn(0, 500).toShort() else 0
                    virt.setStrength(strength)
                }
            }
        }
        lastApplied = current.toAppliedEffects()
    }

    /** Logarithmische Interpolation zwischen den 6 Referenzbändern (60Hz .. 15kHz). */
    private fun interpolateGainAtFrequency(freqHz: Int, gainsDb: List<Float>): Float {
        if (gainsDb.isEmpty()) return 0f
        val freqs = DEFAULT_BAND_FREQUENCIES_HZ
        if (freqHz <= freqs.first()) return gainsDb.first()
        if (freqHz >= freqs.last()) return gainsDb.last()

        val logF = ln(freqHz.toDouble())
        for (i in 0 until freqs.lastIndex) {
            val f0 = freqs[i]
            val f1 = freqs[i + 1]
            if (freqHz in f0..f1) {
                val log0 = ln(f0.toDouble())
                val log1 = ln(f1.toDouble())
                val t = ((logF - log0) / (log1 - log0)).toFloat().coerceIn(0f, 1f)
                val g0 = gainsDb.getOrElse(i) { 0f }
                val g1 = gainsDb.getOrElse(i + 1) { 0f }
                return g0 + (g1 - g0) * t
            }
        }
        return 0f
    }

    fun refreshAudioOutputRoute(triggerAutoPreset: Boolean = true) {
        val detected = detectActiveAudioOutput()
        val previousRoute = _state.value.activeOutput.routeType
        _state.update { it.copy(activeOutput = detected) }

        if (triggerAutoPreset && _state.value.autoSwitchEnabled && detected.routeType != previousRoute) {
            val mappedPresetId = _state.value.autoRoutePresets[detected.routeType.id]
            if (!mappedPresetId.isNullOrBlank()) {
                val targetPreset = _state.value.allPresets.firstOrNull { it.id == mappedPresetId }
                if (targetPreset != null) {
                    DiagnosticsLogger.logInfo(
                        LogCategory.PLAYBACK,
                        "Auto-EQ-Wechsel für ${detected.deviceName} (${detected.routeType.id}) -> Profil '${targetPreset.name}'",
                    )
                    selectPreset(targetPreset.id)
                }
            }
        }
    }

    private fun detectActiveAudioOutput(): ActiveAudioOutput {
        val am = audioManager ?: return ActiveAudioOutput()
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()

        // Priorität: 1. USB-DAC, 2. Bluetooth A2DP/BLE, 3. Kabel/IEM, 4. Lautsprecher
        val usbDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (usbDevice != null) {
            val productName = usbDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB-DAC"
            return ActiveAudioOutput(
                routeType = AudioOutputRouteType.USB_DAC,
                deviceName = productName,
            )
        }

        val btDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                it.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
        }
        if (btDevice != null) {
            val productName = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth-Audio"
            return ActiveAudioOutput(
                routeType = AudioOutputRouteType.BLUETOOTH,
                deviceName = productName,
            )
        }

        val wiredDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                it.type == AudioDeviceInfo.TYPE_AUX_LINE
        }
        if (wiredDevice != null) {
            val productName = wiredDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: currentAppStrings.deviceTexts.eqWired
            return ActiveAudioOutput(
                routeType = AudioOutputRouteType.WIRED_IEM,
                deviceName = productName,
            )
        }

        return ActiveAudioOutput(
            routeType = AudioOutputRouteType.SPEAKER,
            deviceName = "",
        )
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        applyCurrentEffectsToHardware()
        persistCurrentState()
    }

    fun selectPreset(presetId: String) {
        val preset = _state.value.allPresets.firstOrNull { it.id == presetId } ?: return
        _state.update {
            it.copy(
                activePresetId = preset.id,
                bandGainsDb = preset.bandGainsDb.take(BAND_COUNT).let { list ->
                    if (list.size == BAND_COUNT) list else List(BAND_COUNT) { idx -> list.getOrElse(idx) { 0f } }
                },
                bassBoostPercent = preset.bassBoostPercent,
                virtualizerPercent = preset.virtualizerPercent,
            )
        }
        applyCurrentEffectsToHardware()
        persistCurrentState()
    }

    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in 0 until BAND_COUNT) return
        val clamped = gainDb.coerceIn(-8f, 8f)
        _state.update { current ->
            val updatedBands = current.bandGainsDb.toMutableList().apply {
                this[bandIndex] = clamped
            }
            current.copy(
                activePresetId = PRESET_CUSTOM_MANUAL_ID,
                bandGainsDb = updatedBands,
            )
        }
        applyCurrentEffectsToHardware()
        persistCurrentState()
    }

    fun setBassBoost(percent: Float) {
        val clamped = percent.coerceIn(0f, 100f)
        _state.update { it.copy(bassBoostPercent = clamped) }
        applyCurrentEffectsToHardware()
        persistCurrentState()
    }

    fun setVirtualizer(percent: Float) {
        val clamped = percent.coerceIn(0f, 100f)
        _state.update { it.copy(virtualizerPercent = clamped) }
        applyCurrentEffectsToHardware()
        persistCurrentState()
    }

    fun saveCustomPreset(name: String) {
        val cleanName = name.trim().ifBlank { currentAppStrings.deviceTexts.eqCustomName }
        val current = _state.value
        val newId = "custom_${System.currentTimeMillis()}"
        val customPreset = EqualizerPreset(
            id = newId,
            name = cleanName,
            // Anzeige übersetzt: DeviceFeatureStrings.presetSubtitle
            subtitle = "",
            bandGainsDb = current.bandGainsDb,
            bassBoostPercent = current.bassBoostPercent,
            virtualizerPercent = current.virtualizerPercent,
            isCustom = true,
        )
        _state.update {
            it.copy(
                customPresets = it.customPresets + customPreset,
                activePresetId = newId,
            )
        }
        persistCurrentState()
    }

    fun deleteCustomPreset(presetId: String) {
        _state.update { current ->
            val remaining = current.customPresets.filterNot { it.id == presetId }
            val nextActive = if (current.activePresetId == presetId) PRESET_FLAT_ID else current.activePresetId
            current.copy(
                customPresets = remaining,
                activePresetId = nextActive,
            )
        }
        persistCurrentState()
    }

    fun setAutoSwitchEnabled(enabled: Boolean) {
        _state.update { it.copy(autoSwitchEnabled = enabled) }
        persistCurrentState()
        if (enabled) {
            refreshAudioOutputRoute(triggerAutoPreset = true)
        }
    }

    fun setAutoPresetForRoute(routeType: AudioOutputRouteType, presetId: String) {
        _state.update { current ->
            val nextMap = current.autoRoutePresets.toMutableMap().apply {
                put(routeType.id, presetId)
            }
            current.copy(autoRoutePresets = nextMap)
        }
        persistCurrentState()
        if (_state.value.autoSwitchEnabled && _state.value.activeOutput.routeType == routeType) {
            selectPreset(presetId)
        }
    }

    fun resetToFlat() {
        selectPreset(PRESET_FLAT_ID)
    }

    private fun releaseHardwareEffects() {
        runCatching { hardwareEqualizer?.release() }
        hardwareEqualizer = null
        runCatching { hardwareBassBoost?.release() }
        hardwareBassBoost = null
        runCatching { hardwareVirtualizer?.release() }
        hardwareVirtualizer = null
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        lastApplied = null
    }

    companion object {
        const val BAND_COUNT = 5
        private const val PERSIST_DEBOUNCE_MS = 250L

        const val PRESET_FLAT_ID = "flat"
        const val PRESET_HARMAN_IEM_ID = "harman_iem"
        const val PRESET_OPEN_BACK_ID = "open_back_warmth"
        const val PRESET_BASS_BOOST_ID = "bass_boost_electronic"
        const val PRESET_VOCAL_PODCAST_ID = "vocal_podcast"
        const val PRESET_CUSTOM_MANUAL_ID = "custom_manual"

        val DEFAULT_BAND_FREQUENCIES_HZ = listOf(60, 230, 910, 3600, 14000)
        val DEFAULT_BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

        val BUILT_IN_PRESETS = listOf(
            EqualizerPreset(
                id = PRESET_FLAT_ID,
                name = "Flat / Neutral",
                subtitle = "0.0 dB Studio-Referenz ohne Verfärbung",
                bandGainsDb = listOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
                bassBoostPercent = 0f,
                virtualizerPercent = 0f,
            ),
            EqualizerPreset(
                id = PRESET_HARMAN_IEM_ID,
                name = "Harman / IEM Target",
                subtitle = "Sanfter Sub-Bass-Shelf (+2.5 dB) & klare Präsenz (+2.0 dB)",
                bandGainsDb = listOf(2.5f, -1.0f, 0.0f, 2.0f, 1.0f),
                bassBoostPercent = 15f,
                virtualizerPercent = 10f,
            ),
            EqualizerPreset(
                id = PRESET_OPEN_BACK_ID,
                name = "Open-Back Warmth",
                subtitle = "Tiefton-Ausgleich (+3.0 dB) für offene Kopfhörer",
                bandGainsDb = listOf(3.0f, 1.5f, 0.0f, -1.0f, 1.0f),
                bassBoostPercent = 20f,
                virtualizerPercent = 25f,
            ),
            EqualizerPreset(
                id = PRESET_BASS_BOOST_ID,
                name = "Bass Boost (Clean Punch)",
                subtitle = "Sauberer Tiefton-Boost (+4.0 dB) ohne Übersteuern",
                bandGainsDb = listOf(4.0f, 2.0f, 0.0f, 0.0f, 1.0f),
                bassBoostPercent = 25f,
                virtualizerPercent = 15f,
            ),
            EqualizerPreset(
                id = PRESET_VOCAL_PODCAST_ID,
                name = "Vocal / Podcast Fokus",
                subtitle = "Rumpeln abgesenkt (-2.5 dB), Sprache sanft angehoben (+2.5 dB)",
                bandGainsDb = listOf(-2.5f, -0.5f, 2.5f, 2.5f, 0.0f),
                bassBoostPercent = 0f,
                virtualizerPercent = 10f,
            ),
        )

        val DEFAULT_AUTO_ROUTE_PRESETS = mapOf(
            AudioOutputRouteType.USB_DAC.id to PRESET_HARMAN_IEM_ID,
            AudioOutputRouteType.BLUETOOTH.id to PRESET_BASS_BOOST_ID,
            AudioOutputRouteType.WIRED_IEM.id to PRESET_HARMAN_IEM_ID,
            AudioOutputRouteType.SPEAKER.id to PRESET_FLAT_ID,
        )

        private val KEY_EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        private val KEY_ACTIVE_PRESET_ID = stringPreferencesKey("eq_active_preset_id")
        private val KEY_BAND_GAINS = stringPreferencesKey("eq_band_gains_v2")
        private val KEY_BASS_BOOST = floatPreferencesKey("eq_bass_boost_v2")
        private val KEY_VIRTUALIZER = floatPreferencesKey("eq_virtualizer_v2")
        private val KEY_AUTO_SWITCH = booleanPreferencesKey("eq_auto_switch_v2")
        private val KEY_CUSTOM_PRESETS_JSON = stringPreferencesKey("eq_custom_presets_json")
        private val KEY_AUTO_ROUTE_MAP_JSON = stringPreferencesKey("eq_auto_route_map_json")
    }
}
