package com.spotify.expressive.data.backup

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.spotify.expressive.data.audio.EqualizerPreset
import com.spotify.expressive.data.backup.BackupSamples.NOW
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.system.MusicAlarmConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class BackupFormatTest {

    private val savedSettings = BackupCatalog.settings.filterIsInstance<SavedKey<*>>()
    private val savedEqualizer = BackupCatalog.equalizer.filterIsInstance<SavedKey<*>>()

    private fun encodeSample(flagValue: Boolean = false, history: List<ListeningSessionRecord> = BackupSamples.history) =
        BackupFormat.encode(
            createdAtMs = NOW,
            appVersion = "1.10.13",
            settings = BackupSamples.settings(flagValue),
            equalizer = BackupSamples.equalizer(flagValue),
            alarm = BackupSamples.alarm,
            appIcon = AppIconOption.NEON_MIDNIGHT,
            history = history,
        )

    private fun decode(text: String) = BackupFormat.decode(text.encodeToByteArray(), NOW)

    /** Sicherung, in der nur die angegebenen Abschnitte stehen. */
    private fun file(sections: String, format: String = "1") =
        """{"type":"expressify-backup","format":$format,"appVersion":"1.10.13","createdAt":"2026-12-24T18:00:00Z",$sections}"""

    private fun problemOf(bytes: ByteArray, supportedVersion: Int = BackupFormat.VERSION): BackupProblem? =
        runCatching { BackupFormat.decode(bytes, NOW, supportedVersion) }.exceptionOrNull()?.let { (it as BackupException).problem }

    private fun problemOf(text: String) = problemOf(text.encodeToByteArray())

    // --- Hin- und Rückweg ---

    @Test
    fun everySavedKeySurvivesTheRoundTrip() {
        listOf(false, true).forEach { flagValue ->
            val content = BackupFormat.decode(encodeSample(flagValue), NOW)
            assertEquals(BackupSamples.settings(flagValue).savedValues(BackupCatalog.settings), content.settings)
            assertEquals(BackupSamples.equalizer(flagValue).savedValues(BackupCatalog.equalizer), content.equalizer)
            assertEquals(BackupSamples.alarm, BackupFormat.restoredAlarm(MusicAlarmConfig(), content.alarm!!))
            assertEquals(AppIconOption.NEON_MIDNIGHT, content.appIcon)
            assertEquals(BackupSamples.history, content.history)
            assertEquals("1.10.13", content.appVersion)
            assertEquals(NOW, content.createdAtMs)
            assertEquals(0, content.unusableCount)
        }
    }

    @Test
    fun everyKeyHasASampleValue() {
        (savedSettings + savedEqualizer).forEach { key ->
            assertTrue("Für „${key.name}“ nimmt die Regel keinen Beispielwert an", BackupSamples.valueFor(key) != null)
        }
    }

    /** Ein neuer Schlüssel braucht wirklich nur seine Zeile im Katalog, auch in den Tests. */
    @Test
    fun everyRuleWorksForANewKeyWithoutAnythingElse() {
        listOf(
            SavedKey("neu", flag), SavedKey("neu", int(5..9)), SavedKey("neu", long(-3L..-1L)), SavedKey("neu", float(0.4f..2f)),
            SavedKey("neu", text()), SavedKey("neu", textSet), SavedKey("neu", oneOf(ThemeMode.entries)), SavedKey("neu", code(listOf("x"))),
            SavedKey("neu", word), SavedKey("neu", order(ThemeMode.entries)), SavedKey("neu", ids), SavedKey("neu", pairs),
            SavedKey("neu", counters), SavedKey("neu", timestamps), SavedKey("neu", countedPlays), SavedKey("neu", folders),
        ).forEachIndexed { index, key -> assertTrue("Regel Nr. $index", BackupSamples.valueFor(key) != null) }
    }

    @Test
    fun keysThatWereNeverSetAreSavedAsDefault() {
        val bytes = BackupFormat.encode(
            NOW, "1.10.13", emptyPreferences(), emptyPreferences(), MusicAlarmConfig(), AppIconOption.EXPRESSIVE, emptyList(),
        )
        val content = BackupFormat.decode(bytes, NOW)
        assertEquals(savedSettings.associate { it.name to null }, content.settings)
        assertEquals(savedEqualizer.associate { it.name to null }, content.equalizer)
        assertEquals(0, content.unusableCount)
    }

    @Test
    fun credentialsAndOtherUnlistedValuesStayOutOfTheFile() {
        val text = encodeSample().decodeToString()
        assertFalse(BackupSamples.SECRET in text)
        listOf("access_token", "refresh_token", "pkce", "client_id", "selected_app_icon_id").forEach { assertFalse(it, it in text) }
        assertEquals(
            setOf("type", "format", "appVersion", "createdAt", "settings", "equalizer", "alarm", "appIcon", "history"),
            Json.parseToJsonElement(text).jsonObject.keys,
        )
    }

    @Test
    fun aDamagedStoreStillGivesAReadableFile() {
        val settings = mutablePreferencesOf(
            // Art passt nicht zum Katalog
            intPreferencesKey("theme_mode") to 3,
            floatPreferencesKey("visualizer_sensitivity") to Float.NaN,
            intPreferencesKey("visualizer_bar_count") to 64,
        )
        val history = BackupSamples.history + BackupSamples.record("zukunft", minutesAgo = -10_000_000L)
        val bytes = BackupFormat.encode(
            NOW, "1.10.13", settings, emptyPreferences(), MusicAlarmConfig(), AppIconOption.EXPRESSIVE, history,
        )
        val content = BackupFormat.decode(bytes, NOW)
        assertFalse("theme_mode" in content.settings)
        assertFalse("visualizer_sensitivity" in content.settings)
        assertEquals(64, content.settings["visualizer_bar_count"])
        assertEquals(BackupSamples.history, content.history)
        assertEquals(0, content.unusableCount)
    }

    @Test
    fun aFullHistoryFitsWellBelowTheLimit() {
        fun bytesFor(title: String) = encodeSample(
            history = List(3_000) { BackupSamples.record("550e8400-e29b-41d4-a716-%012d".format(it), title = title).copy(albumName = title) },
        ).size
        assertTrue(bytesFor("Ein ganz normaler Songtitel (2026 Remaster)") < BackupFormat.MAX_BYTES / 4)
        assertTrue(bytesFor("長い題名".repeat(40)) < BackupFormat.MAX_BYTES * 3 / 4)
    }

    // --- Ältere und neuere Dateien ---

    /** So sieht eine Datei im Format 1 aus. Dieser Text darf sich nie ändern: Alte Sicherungen müssen lesbar bleiben. */
    private val formatOne = """
        {"type":"expressify-backup","format":1,"appVersion":"1.10.13","createdAt":"2027-01-01T12:00:00Z",
        "settings":{"app_language":"de","theme_mode":"OLED_BLACK","haptics":false,"np_backdrop_blur_dp":30,
        "lyrics_offset_ms":-250,"visualizer_sensitivity":1.35,"home_section_order":null,
        "pinned_playlist_ids":"37i9dQ\n5xYz","library_folders":"[{\"id\":\"f1\",\"name\":\"Sommer\",\"playlistIds\":[\"37i9dQ\"]}]"},
        "equalizer":{"eq_enabled":true,"eq_active_preset_id":"harman_iem","eq_bass_boost_v2":15.0},
        "alarm":{"enabled":false,"hour":6,"minute":30,"targetType":"LIKED_SONGS","targetPlaylistId":null,
        "targetPlaylistName":"Lieblingssongs","targetPlaylistUri":null,"fadeInDurationSec":30,"repeatDays":[1,2]},
        "appIcon":"classic_green",
        "history":[{"id":"h1","trackId":"t1","uri":"spotify:track:t1","title":"Titel","artist":"Band","albumName":"Album",
        "imageUrl":null,"durationMs":200000,"listenedMs":150000,"startedAtEpochMs":1798800000000,"isPodcast":false}]}
    """.trimIndent()

    @Test
    fun formatOneStaysReadableForever() {
        // Auch eine spätere App-Version mit höherer Formatnummer muss die Datei annehmen
        listOf(1, 2, 9).forEach { supportedVersion ->
            val content = BackupFormat.decode(formatOne.encodeToByteArray(), NOW, supportedVersion)
            assertEquals("OLED_BLACK", content.settings["theme_mode"])
            assertEquals(false, content.settings["haptics"])
            assertEquals(30, content.settings["np_backdrop_blur_dp"])
            assertEquals(-250L, content.settings["lyrics_offset_ms"])
            assertEquals(1.35f, content.settings["visualizer_sensitivity"])
            assertEquals("37i9dQ\n5xYz", content.settings["pinned_playlist_ids"])
            assertEquals(15f, content.equalizer["eq_bass_boost_v2"])
            assertEquals(setOf(1, 2), BackupFormat.restoredAlarm(MusicAlarmConfig(), content.alarm!!).repeatDays)
            assertEquals(AppIconOption.CLASSIC_GREEN, content.appIcon)
            assertEquals("Titel", content.history.single().title)
            assertEquals(0, content.unusableCount)
        }
    }

    @Test
    fun missingKeysAreLeftAloneWhileNullMeansDefault() {
        val content = decode(formatOne)
        assertFalse("compact_track_list" in content.settings)
        assertFalse("eq_custom_presets_json" in content.equalizer)
        assertTrue("home_section_order" in content.settings)
        assertNull(content.settings["home_section_order"])
    }

    @Test
    fun alarmFieldsMissingInTheFileKeepTheirPresentValue() {
        val content = decode(file(""""alarm":{"enabled":true,"hour":5,"somethingNew":1}"""))
        val current = BackupSamples.alarm
        assertEquals(current.copy(enabled = true, hour = 5), BackupFormat.restoredAlarm(current, content.alarm!!))
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val content = decode(file(""""settings":{"haptics":true,"brand_new":[1,2]},"somethingNew":{"a":1}"""))
        assertEquals(mapOf("haptics" to true), content.settings)
        assertEquals(0, content.unusableCount)
        assertEquals(Instant.parse("2026-12-24T18:00:00Z").toEpochMilli(), content.createdAtMs)
    }

    @Test
    fun aNewerFormatIsRecognised() {
        assertEquals(BackupProblem.NEWER_FORMAT, problemOf(file(""""settings":"ganz anders"""", format = "2")))
    }

    // --- Kaputte und fremde Dateien ---

    @Test
    fun brokenAndForeignFilesAreRejected() {
        val complete = encodeSample().decodeToString()
        mapOf(
            "leer" to "",
            "Text" to "Einkaufsliste: Milch, Brot",
            "abgeschnitten" to complete.take(complete.length / 2),
            "ohne letzte Klammer" to complete.dropLast(1),
            "Liste" to "[1,2,3]",
            "null" to "null",
            "fremdes JSON" to """{"name":"package","version":"1.0.0"}""",
            "andere Art" to """{"type":"other-backup","format":1,"settings":{"haptics":true}}""",
            "ohne Formatnummer" to """{"type":"expressify-backup","settings":{"haptics":true}}""",
            "Formatnummer als Text" to file(""""settings":{"haptics":true}""", format = "\"1\""),
            "Formatnummer 0" to file(""""settings":{"haptics":true}""", format = "0"),
            "ohne brauchbaren Inhalt" to file(""""settings":{"haptics":"ja"},"history":7"""),
            "tief verschachtelt" to "[".repeat(200_000),
            "tief verschachtelt mit Kennzeichen" to file(""""settings":${"[".repeat(200_000)}"""),
            "riesige fremde Liste" to "[" + "1,".repeat(4_000_000) + "1]",
        ).forEach { (name, text) -> assertEquals(name, BackupProblem.NOT_A_BACKUP, problemOf(text)) }
        assertEquals(BackupProblem.NOT_A_BACKUP, problemOf(ByteArray(2_000) { (it * 31).toByte() }))
        assertEquals(BackupProblem.NOT_A_BACKUP, problemOf(complete.toByteArray(Charsets.UTF_16)))
    }

    @Test
    fun aByteOrderMarkFromAnEditorDoesNotHurt() {
        assertEquals(mapOf("haptics" to true), decode("\uFEFF" + file(""""settings":{"haptics":true}""")).settings)
    }

    @Test
    fun tooLargeFilesAreRejectedBeforeReadingThem() {
        assertEquals(BackupProblem.TOO_LARGE, problemOf(ByteArray(BackupFormat.MAX_BYTES + 1) { ' '.code.toByte() }))
    }

    // --- Falsche Werte ---

    @Test
    fun wrongTypesNeverReachTheStores() {
        val wrong: List<JsonElement> = listOf(
            JsonPrimitive("kaputt ⚠"), JsonPrimitive(""), JsonPrimitive("true"), JsonPrimitive("12"), JsonPrimitive(true),
            JsonPrimitive(12), JsonPrimitive(-7.5), JsonPrimitive("99999999999999999999"), JsonArray(listOf(JsonPrimitive(1))),
            JsonObject(mapOf("a" to JsonNull)),
        )
        (savedSettings + savedEqualizer).forEach { key ->
            val expected = BackupSamples.valueFor(key)!!.javaClass
            wrong.forEach { element ->
                val section = if (key in savedSettings) "settings" else "equalizer"
                // Ein zweiter, gültiger Abschnitt, damit die Datei selbst brauchbar bleibt
                val content = decode(file(""""$section":{"${key.name}":$element},"appIcon":"expressive""""))
                val values = if (key in savedSettings) content.settings else content.equalizer
                if (key.name in values) {
                    assertEquals("${key.name} = $element", expected, values[key.name]?.javaClass)
                    assertEquals(0, content.unusableCount)
                } else {
                    assertEquals("${key.name} = $element", 1, content.unusableCount)
                }
            }
        }
    }

    /** Heute speichert die App keine Textmengen, ein neuer Schlüssel dieser Art soll trotzdem mit einer Zeile gehen. */
    @Test
    fun aSetOfTextsSurvivesTheRoundTrip() {
        val stored = setOf("a", "b \"c\"", "")
        assertEquals(stored, textSet.check(jsonOf(stored)!!, NOW))
        assertEquals(emptySet<String>(), textSet.check(jsonOf(emptySet<String>())!!, NOW))
        listOf("""["a",1]""", """["a",null]""", "\"a\"", "7", "{}").forEach {
            assertNull(it, textSet.check(Json.parseToJsonElement(it), NOW))
        }
    }

    private fun setting(name: String, value: String): Any? =
        decode(file(""""settings":{"$name":$value},"appIcon":"expressive"""")).settings.getOrDefault(name, "fehlt")

    private fun sound(name: String, value: String): Any? =
        decode(file(""""equalizer":{"$name":$value},"appIcon":"expressive"""")).equalizer.getOrDefault(name, "fehlt")

    private fun quoted(raw: String) = JsonPrimitive(raw).toString()

    @Test
    fun numbersStayInsideTheirRange() {
        assertEquals(90, setting("np_backdrop_blur_dp", "5000"))
        assertEquals(24, setting("visualizer_bar_count", "-1"))
        assertEquals(3_000L, setting("lyrics_offset_ms", "99999999999"))
        assertEquals(0.4f, setting("visualizer_sensitivity", "-3"))
        assertEquals(100f, sound("eq_bass_boost_v2", "1000.5"))
        listOf("1e999", "99999999999999999999").forEach { assertEquals(it, "fehlt", setting("np_backdrop_blur_dp", it)) }
        assertEquals("fehlt", setting("visualizer_sensitivity", "1e999"))
        assertEquals("fehlt", setting("seamless_overlap_sec", "2.5"))
    }

    @Test
    fun unknownNamesAreRejectedOrDropped() {
        assertEquals("fehlt", setting("theme_mode", "\"PINK\""))
        assertEquals("fehlt", setting("app_language", "\"xx\""))
        assertEquals("fehlt", setting("library_section_order", "\"A,B\""))
        assertEquals("PODCASTS,FOLLOWS", setting("library_section_order", "\"PODCASTS, NEU,FOLLOWS,PODCASTS\""))
        assertEquals("fehlt", setting("library_playlist_sort", "\"a b\""))
    }

    @Test
    fun unusableLinesAreDropped() {
        assertEquals("a\t3\nc\t0", setting("playlist_play_counts", quoted("a\t3\nkaputt\nb\t-4\n\nc\t0\nd\t99999999999999")))
        assertEquals("fehlt", setting("playlist_play_counts", quoted("kaputt")))
        assertEquals("", setting("playlist_play_counts", quoted("")))
        assertEquals("a\t$NOW", setting("playlist_last_played", quoted("a\t$NOW\nb\t${NOW * 2}")))
        assertEquals("fehlt", setting("local_podcast_progress", quoted("ep\tspotify:episode:ep\tName\t\t\t\tx\t1\t1")))
        assertEquals("x@5", setting("merged_recent_playlist_plays", quoted("x@5\ny")))
        assertEquals("a\t5000\t0", setting("song_ranges", quoted("a\t5000\t0\nb\t9000\t8000\nc\t1")))
        assertEquals("s\t1.5\t0", setting("podcast_rules", quoted("s\t1.5\t0\nt\t99\t0")))
    }

    @Test
    fun foldersWithTheSameIdAreKeptOnlyOnce() {
        val raw = Json.encodeToString(
            listOf(LibraryFolder("1", "Rock", listOf("a")), LibraryFolder("1", "Pop"), LibraryFolder(" ", "Leer"), LibraryFolder("2", "Jazz")),
        )
        val cleaned = Json.decodeFromString<List<LibraryFolder>>(setting("library_folders", quoted(raw)) as String)
        assertEquals(listOf("Rock", "Jazz"), cleaned.map { it.name })
        assertEquals("fehlt", setting("library_folders", quoted("""[{"id":1""")))
        assertEquals("[]", setting("library_folders", quoted("[]")))
    }

    @Test
    fun soundProfilesKeepToTheLimitsOfTheEqualizer() {
        fun profile(id: String, vararg gains: Float) = EqualizerPreset(
            id = id, name = "Profil $id", subtitle = "", bandGainsDb = gains.toList(), bassBoostPercent = 400f, virtualizerPercent = -1f,
        )
        val raw = Json.encodeToString(
            listOf(profile("custom_1", 99f, -99f, 1f), profile("flat", 1f, 1f, 1f, 1f, 1f), profile("custom_1", 0f)),
        )
        val cleaned = Json.decodeFromString<List<EqualizerPreset>>(sound("eq_custom_presets_json", quoted(raw)) as String).single()
        assertEquals(listOf(8f, -8f, 1f, 0f, 0f), cleaned.bandGainsDb)
        assertEquals(100f, cleaned.bassBoostPercent)
        assertEquals(0f, cleaned.virtualizerPercent)
        assertTrue(cleaned.isCustom)
        // Nur ein Profil mit der Kennung eines eingebauten: Der ganze Wert ist unbrauchbar
        assertEquals("fehlt", sound("eq_custom_presets_json", quoted(Json.encodeToString(listOf(profile("flat", 1f))))))
        listOf("1,2,3", "1,2,3,4,NaN", "a,b,c,d,e").forEach { assertEquals(it, "fehlt", sound("eq_band_gains_v2", quoted(it))) }
        assertEquals("fehlt", sound("eq_auto_route_map_json", quoted("[1]")))
    }

    @Test
    fun anAlarmIsTakenAsAWholeOrNotAtAll() {
        mapOf(
            "Stunde 25" to """{"enabled":true,"hour":25,"minute":0}""",
            "Minute -1" to """{"enabled":true,"hour":7,"minute":-1}""",
            "Stunde als Text" to """{"enabled":true,"hour":"sieben","minute":0}""",
            "Wochentag 9" to """{"enabled":true,"hour":7,"minute":0,"repeatDays":[1,9]}""",
            "unbekanntes Ziel" to """{"enabled":true,"hour":7,"minute":0,"targetType":"RADIO"}""",
            "fremde Adresse" to """{"enabled":true,"hour":7,"minute":0,"targetType":"PLAYLIST","targetPlaylistUri":"https://example.com"}""",
            "keine Angaben" to "5",
        ).forEach { (name, alarm) ->
            val content = decode(file(""""alarm":$alarm,"settings":{"haptics":true}"""))
            assertNull(name, content.alarm)
            assertEquals(name, 1, content.unusableCount)
        }
    }

    @Test
    fun unusableHistoryEntriesAreSkippedAndCounted() {
        fun entry(id: String, uri: String = "spotify:track:$id", start: Long = NOW - 1_000L, listened: Long = 1L) =
            """{"id":"$id","trackId":"t","uri":"$uri","title":"T","artist":"A","durationMs":1000,"listenedMs":$listened,"startedAtEpochMs":$start}"""
        val entries = listOf(
            entry("ok"), entry("ok"), entry(""), entry("leer", uri = ""), entry("zukunft", start = NOW + 2 * DAY_MS),
            entry("negativ", listened = -5), entry("null", start = 0), "7", """{"id":"halb"}""",
        )
        val content = decode(file(""""history":[${entries.joinToString(",")}]"""))
        assertEquals(listOf("ok"), content.history.map { it.id })
        assertEquals(7, content.unusableCount)
    }

    @Test
    fun anUnknownAppIconIsIgnored() {
        val content = decode(file(""""appIcon":"gold","settings":{"haptics":true}"""))
        assertNull(content.appIcon)
        assertEquals(1, content.unusableCount)
    }

    @Test
    fun randomDamageNeverCausesAnythingButARejection() {
        val bytes = encodeSample()
        val random = java.util.Random(7)
        repeat(400) {
            val damaged = bytes.copyOf()
            repeat(1 + random.nextInt(6)) { damaged[random.nextInt(damaged.size)] = random.nextInt(128).toByte() }
            runCatching { BackupFormat.decode(damaged, NOW) }.onFailure { error ->
                if (error !is BackupException) fail("Unerwarteter Fehler: $error")
            }
        }
    }
}
