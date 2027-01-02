package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.search.MusicGenre
import com.spotify.expressive.domain.search.YearRange
import com.spotify.expressive.domain.search.decadeOrNull

/** Texte für Filter und Nachladen in der Suche. Ohne Standardwerte: Eine vergessene Übersetzung fällt so schon beim Kompilieren auf. */
@Immutable
data class SearchStrings(
    val filterYear: String,
    val filterGenre: String,
    val removeYear: String,
    val removeGenre: String,
    val removeFilter: String,
    val hintYear: String,
    val hintGenre: String,
    val hintLibrary: String,
    val yearTitle: String,
    val yearSubtitle: String,
    val decade: String,
    val ownRange: String,
    val yearFrom: String,
    val yearTo: String,
    val yearLimits: String,
    val apply: String,
    val applyYears: String,
    val genreTitle: String,
    val genreSubtitle: String,
    val genreField: String,
    val useGenre: String,
    val noResultsWithFilters: String,
    val noResultsForWithFilters: String,
    val loadMore: String,
    val loadingMore: String,
    val loadMoreFailed: String,
    /** Genres, die in dieser Sprache anders heißen als international. */
    private val genreNames: Map<MusicGenre, String>,
) {
    fun genreName(genre: MusicGenre): String = genreNames[genre] ?: internationalName(genre)

    /** [genre] ist ein Name für Spotify oder eine eigene Eingabe; die bleibt, wie sie ist. */
    fun genreLabel(genre: String): String = MusicGenre.of(genre)?.let(::genreName) ?: genre

    /** „1980er“, „1985“ oder „1985–1992“. */
    fun yearsLabel(years: YearRange, currentYear: Int): String {
        val decadeStart = years.decadeOrNull(currentYear)
        return when {
            decadeStart != null -> decade.fill("year" to decadeStart)
            years.from == years.to -> years.from.toString()
            else -> "${years.from}–${years.to}"
        }
    }

    companion object {
        private val en = SearchStrings(
            filterYear = "Year",
            filterGenre = "Genre",
            removeYear = "Remove year filter",
            removeGenre = "Remove genre filter",
            removeFilter = "Remove filter",
            hintYear = "Spotify only filters songs, albums and artists by year.",
            hintGenre = "Spotify only filters songs and artists by genre.",
            hintLibrary = "Year and genre don't apply to your library.",
            yearTitle = "Filter by year",
            yearSubtitle = "Pick a decade or set your own range",
            decade = "{year}s",
            ownRange = "Your own range",
            yearFrom = "From",
            yearTo = "To",
            yearLimits = "Between {min} and {max}",
            apply = "Apply",
            applyYears = "Apply {years}",
            genreTitle = "Filter by genre",
            genreSubtitle = "Pick a genre or type your own",
            genreField = "Search or type a genre",
            useGenre = "Use “{genre}”",
            noResultsWithFilters = "No results with these filters.",
            noResultsForWithFilters = "No results for “{query}” with these filters.",
            loadMore = "Load more",
            loadingMore = "Loading more results",
            loadMoreFailed = "More results couldn't be loaded.",
            genreNames = emptyMap(),
        )

        private val de = SearchStrings(
            filterYear = "Jahr",
            filterGenre = "Genre",
            removeYear = "Jahresfilter entfernen",
            removeGenre = "Genrefilter entfernen",
            removeFilter = "Filter entfernen",
            hintYear = "Nach Jahr filtert Spotify nur Songs, Alben und Künstler.",
            hintGenre = "Nach Genre filtert Spotify nur Songs und Künstler.",
            hintLibrary = "In deiner Bibliothek gelten Jahr und Genre nicht.",
            yearTitle = "Nach Jahr filtern",
            yearSubtitle = "Wähle ein Jahrzehnt oder einen eigenen Zeitraum",
            decade = "{year}er",
            ownRange = "Eigener Zeitraum",
            yearFrom = "Von",
            yearTo = "Bis",
            yearLimits = "Zwischen {min} und {max}",
            apply = "Übernehmen",
            applyYears = "{years} übernehmen",
            genreTitle = "Nach Genre filtern",
            genreSubtitle = "Wähle ein Genre oder gib ein eigenes ein",
            genreField = "Genre suchen oder eingeben",
            useGenre = "„{genre}“ verwenden",
            noResultsWithFilters = "Keine Treffer mit diesen Filtern.",
            noResultsForWithFilters = "Keine Treffer für „{query}“ mit diesen Filtern.",
            loadMore = "Mehr laden",
            loadingMore = "Weitere Treffer werden geladen",
            loadMoreFailed = "Weitere Treffer konnten nicht geladen werden.",
            genreNames = mapOf(
                MusicGenre.ELECTRONIC to "Elektronisch",
                MusicGenre.CLASSICAL to "Klassik",
                MusicGenre.SOUNDTRACK to "Filmmusik",
                MusicGenre.CHILDREN to "Kinderlieder",
            ),
        )

        private val es = SearchStrings(
            filterYear = "Año",
            filterGenre = "Género",
            removeYear = "Quitar el filtro de año",
            removeGenre = "Quitar el filtro de género",
            removeFilter = "Quitar filtro",
            hintYear = "Spotify solo filtra por año canciones, álbumes y artistas.",
            hintGenre = "Spotify solo filtra por género canciones y artistas.",
            hintLibrary = "El año y el género no se aplican a tu biblioteca.",
            yearTitle = "Filtrar por año",
            yearSubtitle = "Elige una década o tu propio periodo",
            decade = "Década de {year}",
            ownRange = "Periodo propio",
            yearFrom = "Desde",
            yearTo = "Hasta",
            yearLimits = "Entre {min} y {max}",
            apply = "Aplicar",
            applyYears = "Aplicar {years}",
            genreTitle = "Filtrar por género",
            genreSubtitle = "Elige un género o escribe el tuyo",
            genreField = "Busca o escribe un género",
            useGenre = "Usar «{genre}»",
            noResultsWithFilters = "No hay resultados con estos filtros.",
            noResultsForWithFilters = "No hay resultados para «{query}» con estos filtros.",
            loadMore = "Cargar más",
            loadingMore = "Cargando más resultados",
            loadMoreFailed = "No se han podido cargar más resultados.",
            genreNames = mapOf(
                MusicGenre.ELECTRONIC to "Electrónica",
                MusicGenre.ALTERNATIVE to "Alternativa",
                MusicGenre.SINGER_SONGWRITER to "Cantautor",
                MusicGenre.CLASSICAL to "Clásica",
                MusicGenre.SOUNDTRACK to "Bandas sonoras",
                MusicGenre.LATIN to "Latina",
                MusicGenre.CHILDREN to "Infantil",
            ),
        )

        private val fr = SearchStrings(
            filterYear = "Année",
            filterGenre = "Genre",
            removeYear = "Retirer le filtre d'année",
            removeGenre = "Retirer le filtre de genre",
            removeFilter = "Retirer le filtre",
            hintYear = "Spotify ne filtre par année que les titres, les albums et les artistes.",
            hintGenre = "Spotify ne filtre par genre que les titres et les artistes.",
            hintLibrary = "L'année et le genre ne s'appliquent pas à votre bibliothèque.",
            yearTitle = "Filtrer par année",
            yearSubtitle = "Choisissez une décennie ou votre propre période",
            decade = "Années {year}",
            ownRange = "Votre période",
            yearFrom = "Début",
            yearTo = "Fin",
            yearLimits = "Entre {min} et {max}",
            apply = "Appliquer",
            applyYears = "Appliquer {years}",
            genreTitle = "Filtrer par genre",
            genreSubtitle = "Choisissez un genre ou saisissez le vôtre",
            genreField = "Rechercher ou saisir un genre",
            useGenre = "Utiliser « {genre} »",
            noResultsWithFilters = "Aucun résultat avec ces filtres.",
            noResultsForWithFilters = "Aucun résultat pour « {query} » avec ces filtres.",
            loadMore = "Charger plus",
            loadingMore = "Chargement d'autres résultats",
            loadMoreFailed = "Impossible de charger d'autres résultats.",
            genreNames = mapOf(
                MusicGenre.ELECTRONIC to "Électronique",
                MusicGenre.ALTERNATIVE to "Alternatif",
                MusicGenre.SINGER_SONGWRITER to "Auteur-compositeur",
                MusicGenre.CLASSICAL to "Classique",
                MusicGenre.SOUNDTRACK to "Musiques de film",
                MusicGenre.LATIN to "Latino",
                MusicGenre.CHILDREN to "Chansons pour enfants",
            ),
        )

        private val pt = SearchStrings(
            filterYear = "Ano",
            filterGenre = "Gênero",
            removeYear = "Remover filtro de ano",
            removeGenre = "Remover filtro de gênero",
            removeFilter = "Remover filtro",
            hintYear = "O Spotify só filtra por ano músicas, álbuns e artistas.",
            hintGenre = "O Spotify só filtra por gênero músicas e artistas.",
            hintLibrary = "Ano e gênero não valem para a sua biblioteca.",
            yearTitle = "Filtrar por ano",
            yearSubtitle = "Escolha uma década ou seu próprio período",
            decade = "Anos {year}",
            ownRange = "Período próprio",
            yearFrom = "De",
            yearTo = "Até",
            yearLimits = "Entre {min} e {max}",
            apply = "Aplicar",
            applyYears = "Aplicar {years}",
            genreTitle = "Filtrar por gênero",
            genreSubtitle = "Escolha um gênero ou digite o seu",
            genreField = "Busque ou digite um gênero",
            useGenre = "Usar “{genre}”",
            noResultsWithFilters = "Nenhum resultado com esses filtros.",
            noResultsForWithFilters = "Nenhum resultado para “{query}” com esses filtros.",
            loadMore = "Carregar mais",
            loadingMore = "Carregando mais resultados",
            loadMoreFailed = "Não foi possível carregar mais resultados.",
            genreNames = mapOf(
                MusicGenre.ELECTRONIC to "Eletrônica",
                MusicGenre.ALTERNATIVE to "Alternativa",
                MusicGenre.SINGER_SONGWRITER to "Cantor-compositor",
                MusicGenre.CLASSICAL to "Clássica",
                MusicGenre.SOUNDTRACK to "Trilhas sonoras",
                MusicGenre.LATIN to "Latina",
                MusicGenre.CHILDREN to "Infantil",
            ),
        )

        private val it = SearchStrings(
            filterYear = "Anno",
            filterGenre = "Genere",
            removeYear = "Rimuovi il filtro per anno",
            removeGenre = "Rimuovi il filtro per genere",
            removeFilter = "Rimuovi filtro",
            hintYear = "Spotify filtra per anno solo brani, album e artisti.",
            hintGenre = "Spotify filtra per genere solo brani e artisti.",
            hintLibrary = "Anno e genere non valgono per la tua libreria.",
            yearTitle = "Filtra per anno",
            yearSubtitle = "Scegli un decennio o un periodo a tua scelta",
            decade = "Anni {year}",
            ownRange = "Periodo a scelta",
            yearFrom = "Dal",
            yearTo = "Al",
            yearLimits = "Tra {min} e {max}",
            apply = "Applica",
            applyYears = "Applica {years}",
            genreTitle = "Filtra per genere",
            genreSubtitle = "Scegli un genere o scrivi il tuo",
            genreField = "Cerca o scrivi un genere",
            useGenre = "Usa «{genre}»",
            noResultsWithFilters = "Nessun risultato con questi filtri.",
            noResultsForWithFilters = "Nessun risultato per «{query}» con questi filtri.",
            loadMore = "Carica altri",
            loadingMore = "Caricamento di altri risultati",
            loadMoreFailed = "Impossibile caricare altri risultati.",
            genreNames = mapOf(
                MusicGenre.ELECTRONIC to "Elettronica",
                MusicGenre.ALTERNATIVE to "Alternativa",
                MusicGenre.SINGER_SONGWRITER to "Cantautori",
                MusicGenre.CLASSICAL to "Classica",
                MusicGenre.SOUNDTRACK to "Colonne sonore",
                MusicGenre.LATIN to "Latina",
                MusicGenre.CHILDREN to "Per bambini",
            ),
        )

        private fun internationalName(genre: MusicGenre): String = when (genre) {
            MusicGenre.POP -> "Pop"
            MusicGenre.ROCK -> "Rock"
            MusicGenre.HIP_HOP -> "Hip-Hop"
            MusicGenre.RAP -> "Rap"
            MusicGenre.RNB -> "R&B"
            MusicGenre.SOUL -> "Soul"
            MusicGenre.FUNK -> "Funk"
            MusicGenre.DISCO -> "Disco"
            MusicGenre.ELECTRONIC -> "Electronic"
            MusicGenre.HOUSE -> "House"
            MusicGenre.TECHNO -> "Techno"
            MusicGenre.TRANCE -> "Trance"
            MusicGenre.DRUM_AND_BASS -> "Drum & Bass"
            MusicGenre.DUBSTEP -> "Dubstep"
            MusicGenre.AMBIENT -> "Ambient"
            MusicGenre.LO_FI -> "Lo-Fi"
            MusicGenre.INDIE -> "Indie"
            MusicGenre.ALTERNATIVE -> "Alternative"
            MusicGenre.PUNK -> "Punk"
            MusicGenre.METAL -> "Metal"
            MusicGenre.FOLK -> "Folk"
            MusicGenre.COUNTRY -> "Country"
            MusicGenre.SINGER_SONGWRITER -> "Singer-Songwriter"
            MusicGenre.BLUES -> "Blues"
            MusicGenre.JAZZ -> "Jazz"
            MusicGenre.CLASSICAL -> "Classical"
            MusicGenre.SOUNDTRACK -> "Soundtrack"
            MusicGenre.REGGAE -> "Reggae"
            MusicGenre.REGGAETON -> "Reggaeton"
            MusicGenre.LATIN -> "Latin"
            MusicGenre.K_POP -> "K-Pop"
            MusicGenre.AFROBEATS -> "Afrobeats"
            MusicGenre.SCHLAGER -> "Schlager"
            MusicGenre.CHILDREN -> "Children's music"
        }

        fun forResolved(language: ResolvedLanguage): SearchStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

val AppStrings.searchTexts: SearchStrings get() = SearchStrings.forResolved(language)
