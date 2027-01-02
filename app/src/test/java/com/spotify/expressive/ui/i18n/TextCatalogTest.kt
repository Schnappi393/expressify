package com.spotify.expressive.ui.i18n

import java.lang.reflect.Modifier
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft alle Textlisten der einzelnen App-Bereiche auf vollständige und stimmige Übersetzungen. */
class TextCatalogTest {

    private val catalogs: Map<String, (ResolvedLanguage) -> Any> = mapOf(
        "Support" to SupportStrings::forResolved,
        "Settings" to SettingsStrings::forResolved,
        "DeviceFeature" to DeviceFeatureStrings::forResolved,
        "Playlist" to PlaylistStrings::forResolved,
        "PlaylistAction" to PlaylistActionStrings::forResolved,
        "PlaylistTransfer" to PlaylistTransferStrings::forResolved,
        "Player" to PlayerStrings::forResolved,
        "Browse" to BrowseStrings::forResolved,
        "Feature" to FeatureStrings::forResolved,
        "Backup" to BackupStrings::forResolved,
        "Release" to ReleaseStrings::forResolved,
        "PlaylistVersion" to PlaylistVersionStrings::forResolved,
        "CoverDesigner" to CoverDesignerStrings::forResolved,
        "Collection" to CollectionStrings::forResolved,
        "PlaylistCare" to PlaylistCareStrings::forResolved,
        "HomeScreen" to HomeScreenStrings::forResolved,
        "Search" to SearchStrings::forResolved,
        "LoginReminder" to LoginReminderStrings::forResolved,
        "Blocklist" to BlocklistStrings::forResolved,
        "PlaybackRule" to PlaybackRuleStrings::forResolved,
    )

    private val placeholder = Regex("""\{\w+\}""")

    private fun textsOf(catalog: Any): Map<String, String> =
        catalog.javaClass.declaredFields
            .filter { it.type == String::class.java && !Modifier.isStatic(it.modifiers) }
            .associate { field ->
                field.isAccessible = true
                field.name to field.get(catalog) as String
            }

    private fun isSingular(field: String) = field.endsWith("One") || Regex("^one[A-Z]").containsMatchIn(field)

    private fun report(problems: List<String>) =
        assertTrue(problems.joinToString("\n", prefix = "${problems.size} Problem(e):\n"), problems.isEmpty())

    @Test
    fun noTextIsBlank() {
        val problems = catalogs.flatMap { (name, load) ->
            ResolvedLanguage.entries.flatMap { language ->
                textsOf(load(language)).filterValues { it.isBlank() }.keys.map { "$name.$it ($language)" }
            }
        }
        report(problems)
    }

    @Test
    fun placeholdersAreTheSameInEveryLanguage() {
        val problems = catalogs.flatMap { (name, load) ->
            val english = textsOf(load(ResolvedLanguage.EN))
            ResolvedLanguage.entries.flatMap { language ->
                textsOf(load(language)).mapNotNull { (field, text) ->
                    val expected = placeholder.findAll(english.getValue(field)).map { it.value }.toSet()
                    val actual = placeholder.findAll(text).map { it.value }.toSet()
                    // Die Einzahl darf „1“ ausschreiben, statt {count} zu verwenden
                    val difference = (expected - actual) + (actual - expected)
                    val allowed = if (isSingular(field)) setOf("{count}") else emptySet()
                    "$name.$field ($language): $text".takeIf { (difference - allowed).isNotEmpty() }
                }
            }
        }
        report(problems)
    }

    @Test
    fun singularAlsoFitsZeroInFrenchAndPortuguese() {
        // Dort gilt die Einzahl auch für 0; eine ausgeschriebene „1“ wäre dann falsch.
        val problems = catalogs.flatMap { (name, load) ->
            listOf(ResolvedLanguage.FR, ResolvedLanguage.PT).flatMap { language ->
                textsOf(load(language))
                    .filter { (field, text) -> isSingular(field) && Regex("""\b1\b""").containsMatchIn(text) }
                    .map { (field, text) -> "$name.$field ($language): $text" }
            }
        }
        report(problems)
    }

    @Test
    fun noGermanTextInOtherLanguages() {
        val germanOnly = Regex(
            """[ßäÄöÖ]|\b(und|der|nicht|kein|keine|wird|wurde|für|mit|zum|zur|auf|aus|Künstler|Folgen?|Lied(er)?)\b""",
        )
        val problems = catalogs.flatMap { (name, load) ->
            ResolvedLanguage.entries.filter { it != ResolvedLanguage.DE }.flatMap { language ->
                textsOf(load(language)).filterValues { germanOnly.containsMatchIn(it) }
                    .map { (field, text) -> "$name.$field ($language): $text" }
            }
        }
        report(problems)
    }

    @Test
    fun longTextsAreTranslatedEverywhere() {
        // Kurze Texte wie „Playlist“, Widget-Formate und „Spotify Connect Hub“ dürfen gleich lauten, ganze Sätze nicht.
        val problems = catalogs.flatMap { (name, load) ->
            val english = textsOf(load(ResolvedLanguage.EN))
            ResolvedLanguage.entries.filter { it != ResolvedLanguage.EN }.flatMap { language ->
                textsOf(load(language))
                    .filter { (field, text) ->
                        text == english[field] && !field.startsWith("widgetFormat") && field != "connectHub" &&
                            text.replace(placeholder, "").split(' ').count { it.length > 1 } >= 3
                    }
                    .map { (field, text) -> "$name.$field ($language): $text" }
            }
        }
        report(problems)
    }
}
