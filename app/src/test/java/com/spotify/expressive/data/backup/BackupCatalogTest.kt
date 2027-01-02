package com.spotify.expressive.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Sorgt dafür, dass nichts Gespeichertes unbemerkt in der Sicherung fehlt: Alles muss bewusst eingeordnet sein. */
class BackupCatalogTest {

    /**
     * Alle Stellen, an denen die App dauerhaft etwas ablegt (ohne `cacheDir`), und was die Sicherung damit macht.
     * Neuer DataStore, neue SharedPreferences oder neue Datei in `filesDir`? Hier eine Zeile ergänzen und sie, wenn sie
     * gesichert werden soll, in `BackupFormat` und `BackupRepository` aufnehmen.
     */
    private val storagePlaces = mapOf(
        "spotify_expressive_settings" to "gesichert, Schlüssel für Schlüssel in BackupCatalog.settings",
        "spotify_expressive_equalizer" to "gesichert, Schlüssel für Schlüssel in BackupCatalog.equalizer",
        "spotify_music_alarm_v1" to "gesichert als „alarm“",
        "listening_history_v1.json" to "gesichert als „history“",
        "spotify_auth" to "ausgelassen: Anmeldedaten, Tokens und Client-ID",
        "diagnostics" to "ausgelassen: Diagnoseprotokolle",
        "playlist_versions" to "ausgelassen: frühere Playlist-Stände gehören zum Konto und wären mit mehreren MB zu groß für die Sicherungsdatei",
        "playback_source" to "ausgelassen: Gerätekennungen und laufende Wiedergabe",
        "last_song" to "ausgelassen: zuletzt gespielter Song",
        "album_colors" to "ausgelassen: Zwischenspeicher",
        "new_releases" to "ausgelassen: Zwischenspeicher der Neuerscheinungen, baut sich neu auf",
        "sleep_timer_notice" to "ausgelassen: merkt sich nur, ob auf diesem Gerät schon nach der Erlaubnis gefragt wurde",
        "spotify_saved_albums_cache" to "ausgelassen: Zwischenspeicher der gespeicherten Alben, kommt von Spotify",
        "spotify_known_playlists_cache" to "ausgelassen: Zwischenspeicher der Playlists, kommt von Spotify",
        "spotify_repo_cache_v2" to "ausgelassen: Zwischenspeicher",
        "spotify_repo_cache" to "ausgelassen: alter Zwischenspeicher",
        "spotify_search_history" to "ausgelassen: Suchverlauf gehört nicht zum Umfang der Sicherung",
        "spotify_expressive_widgets" to "ausgelassen: gilt nur für die Widgets auf diesem Startbildschirm",
        "spotify_login_reminder_v1" to "ausgelassen: gehört zum Login auf diesem Gerät, und der kommt nie in die Sicherung",
        "spotify_podcast_monitor_v1" to "ausgelassen: ein alter Stand würde längst bekannte Folgen als neu melden",
        "spotify_expressive_changelog" to "ausgelassen: merkt sich nur, welche Neuerungen schon gezeigt wurden",
    )

    @Test
    fun everySettingsKeyIsClassified() {
        val sources = source("data/settings/SettingsRepository.kt") + source("data/settings/PlaybackRuleStore.kt") +
            source("data/blocklist/LocalBlocklistRepository.kt")
        report(keyProblems(sources, "settings", BackupCatalog.settings))
    }

    @Test
    fun everyEqualizerKeyIsClassified() {
        report(keyProblems(source("data/audio/EqualizerManager.kt"), "equalizer", BackupCatalog.equalizer))
    }

    @Test
    fun everyStoragePlaceIsClassified() {
        val found = SOURCES.walkTopDown().filter { it.extension == "kt" }
            .flatMap { file -> storagePlacesIn(file.readText()).map { place -> place to file.name } }
            .toList()
        report(
            found.filter { (place, _) -> place !in storagePlaces }.map { (place, file) ->
                "Neuer Speicherort „$place“ in $file ist für die Sicherung noch nicht eingeordnet. " +
                    "Ergänze eine Zeile in BackupCatalogTest.storagePlaces: \"$place\" to \"gesichert …\" oder \"ausgelassen: Grund\"."
            } + (storagePlaces.keys - found.map { it.first }.toSet()).map { place ->
                "Den Speicherort „$place“ gibt es nicht mehr. Entferne seine Zeile aus BackupCatalogTest.storagePlaces."
            },
        )
    }

    @Test
    fun aMissingKeyIsReportedWithTheLineToAdd() {
        val source = """
            val KEY_OLD = booleanPreferencesKey("haptics")
            val KEY_NEW = intPreferencesKey("crossfade_strength")
        """
        assertEquals(
            listOf(
                "Neuer Schlüssel „crossfade_strength“ ist für die Sicherung noch nicht eingeordnet. Ergänze in BackupCatalog.kt " +
                    "in der Liste „settings“ eine Zeile: saved(\"crossfade_strength\", int(0..100)) mit der passenden Regel, " +
                    "oder skipped(\"crossfade_strength\", \"Grund\").",
            ),
            keyProblems(source, "settings", listOf(SavedKey("haptics", flag))),
        )
    }

    @Test
    fun everyWayToStoreSomethingIsNoticed() {
        mapOf(
            """val Context.a by preferencesDataStore(name = "neu_a")""" to "neu_a",
            """val Context.b by preferencesDataStore("neu_b")""" to "neu_b",
            """context.getSharedPreferences(PREFS, 0); private const val PREFS = "neu_c"""" to "neu_c",
            """File(context.filesDir, "neu_d.json")""" to "neu_d.json",
            """context.filesDir.resolve("neu_e")""" to "neu_e",
            """File(context.filesDir.path + "/neu_f")""" to ".filesDir",
            """PreferenceDataStoreFactory.create { file }""" to "PreferenceDataStoreFactory",
            """Room.databaseBuilder(context, Db::class.java, "neu_g")""" to "databaseBuilder",
            """File(context.noBackupFilesDir, "neu_h")""" to "noBackupFilesDir",
        ).forEach { (source, place) -> assertEquals(source, listOf(place), storagePlacesIn(source)) }
    }

    @Test
    fun wrongTypesLeftoversAndUnreadableDeclarationsAreReported() {
        val source = """
            val KEY_SIZE = intPreferencesKey("size")
            val KEY_DYNAMIC = intPreferencesKey(name)
        """
        val problems = keyProblems(source, "settings", listOf(SavedKey("size", flag), SkippedKey("gone", "Grund")))
        assertEquals(problems.joinToString("\n"), 3, problems.size)
        assertTrue(problems.any { "„size“ ist vom Typ int, seine Regel in BackupCatalog.kt ist für boolean" in it })
        assertTrue(problems.any { "„gone“" in it && "nicht mehr" in it })
        assertTrue(problems.any { "ohne festen Namen" in it })
    }

    @Test
    fun credentialsAreNeverPartOfTheCatalog() {
        val forbidden = Regex("token|secret|verifier|client|pkce|password|device_id", RegexOption.IGNORE_CASE)
        val suspicious = (BackupCatalog.settings + BackupCatalog.equalizer)
            .filterIsInstance<SavedKey<*>>().map { it.name }.filter { forbidden.containsMatchIn(it) }
        assertEquals(emptyList<String>(), suspicious)
    }

    private fun keyProblems(source: String, list: String, catalog: List<CatalogKey>): List<String> = buildList {
        val declared = Regex("""(\w+)PreferencesKey\(\s*"([^"]+)"\s*\)""").findAll(source)
            .map { it.groupValues[2] to it.groupValues[1] }.toList()
        if (Regex("""\w+PreferencesKey\(""").findAll(source).count() != declared.size) {
            add("Ein Schlüssel ohne festen Namen im Quelltext lässt sich nicht prüfen. Schreibe den Namen direkt in die Klammer.")
        }
        declared.forEach { (name, type) ->
            val entry = catalog.firstOrNull { it.name == name }
            if (entry == null) {
                add(
                    "Neuer Schlüssel „$name“ ist für die Sicherung noch nicht eingeordnet. Ergänze in BackupCatalog.kt " +
                        "in der Liste „$list“ eine Zeile: saved(\"$name\", ${exampleRule(type)}) mit der passenden Regel, " +
                        "oder skipped(\"$name\", \"Grund\").",
                )
            } else if (entry is SavedKey<*> && entry.rule.type != type) {
                add("Der Schlüssel „$name“ ist vom Typ $type, seine Regel in BackupCatalog.kt ist für ${entry.rule.type}.")
            }
        }
        catalog.filter { entry -> declared.none { it.first == entry.name } }.forEach {
            add("Den Schlüssel „${it.name}“ gibt es nicht mehr. Entferne seine Zeile aus der Liste „$list“ in BackupCatalog.kt.")
        }
        catalog.groupBy { it.name }.filterValues { it.size > 1 }.keys.forEach {
            add("Der Schlüssel „$it“ steht doppelt in der Liste „$list“ in BackupCatalog.kt.")
        }
    }

    private fun exampleRule(type: String) = when (type) {
        "boolean" -> "flag"
        "int" -> "int(0..100)"
        "long" -> "long(0L..100L)"
        "float" -> "float(0f..1f)"
        "string" -> "text()"
        "stringSet" -> "textSet"
        else -> "eine neue Regel für $type in BackupRules.kt"
    }

    /** Namen stehen direkt im Aufruf oder als Konstante in derselben Datei. */
    private fun storagePlacesIn(source: String): List<String> {
        val named = listOf(
            """preferencesDataStore\(\s*(?:name = )?""",
            """getSharedPreferences\(\s*""",
            """openFileOutput\(\s*""",
            """\.filesDir(?:,\s*|\.resolve\(\s*)""",
        ).flatMap { call ->
            Regex("""$call("[^"]+"|\w+)""").findAll(source).map { match ->
                val argument = match.groupValues[1]
                val constant = Regex("""const val $argument(?:: String)? = "([^"]+)"""").find(source)?.groupValues?.get(1)
                if (argument.startsWith('"')) argument.trim('"') else constant ?: argument
            }
        }
        // Bisher ungenutzte Arten zu speichern. Taucht eine auf, steht ihr Aufruf selbst als Name in der Meldung
        val unusual = Regex(
            """\.filesDir\b(?!,|\.resolve\()|\b(?:\w*DataStoreFactory|noBackupFilesDir|getExternalFilesDirs?|getDatabasePath|databaseBuilder|getDir)\b""",
        ).findAll(source).map { it.value }
        return (named + unusual).distinct()
    }

    private fun source(path: String) = File(SOURCES, path).readText()

    private fun report(problems: List<String>) = assertTrue(problems.joinToString("\n", prefix = "\n"), problems.isEmpty())

    private companion object {
        /** Unit-Tests laufen im Ordner des App-Moduls. */
        val SOURCES = File("src/main/java/com/spotify/expressive")
    }
}
