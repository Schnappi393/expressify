package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Texte für ganze Ordner, die Warteschlange als Playlist und Lieblingssongs ohne Playlist. */
@Immutable
data class CollectionStrings(
    private val language: ResolvedLanguage,
    // Ganzen Ordner abspielen
    val shuffle: String,
    val onePlaying: String,
    val manyPlaying: String,
    val oneShuffling: String,
    val manyShuffling: String,
    val oneSkipped: String,
    val manySkipped: String,
    val folderEmpty: String,
    val folderNotLoaded: String,
    // Warteschlange als Playlist
    val saveQueue: String,
    val queueName: String,
    val datePattern: String,
    /** Nur der Erste des Monats, für Sprachen mit „1er“ oder „1°“. */
    val firstDayPattern: String,
    val currentSongFirst: String,
    val queueLimited: String,
    val oneQueueSaved: String,
    val manyQueueSaved: String,
    val queueUnfinished: String,
    // Lieblingssongs ohne Playlist
    val onlyWithoutPlaylist: String,
    val oneWithoutPlaylist: String,
    val manyWithoutPlaylist: String,
    val allInPlaylists: String,
    val showAllLiked: String,
    val checkAgain: String,
    val likedIncomplete: String,
) {
    fun folderStarted(folder: String, count: Int, shuffled: Boolean): String =
        (if (shuffled) language.plural(count, oneShuffling, manyShuffling) else language.plural(count, onePlaying, manyPlaying))
            .fill("folder" to folder)

    fun playlistsSkipped(count: Int): String = language.plural(count, oneSkipped, manySkipped)

    /** Namensvorschlag mit Datum, zum Beispiel „Warteschlange 1. Januar“. */
    fun queueNameFor(date: LocalDate): String {
        val pattern = if (date.dayOfMonth == 1) firstDayPattern else datePattern
        val formatter = DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(language.code))
        return queueName.fill("date" to date.format(formatter))
    }

    fun queueSaved(playlist: String, count: Int): String =
        language.plural(count, oneQueueSaved, manyQueueSaved).fill("playlist" to playlist)

    fun songsWithoutPlaylist(count: Int): String = language.plural(count, oneWithoutPlaylist, manyWithoutPlaylist)

    companion object {
        private val en = CollectionStrings(
            language = ResolvedLanguage.EN,
            shuffle = "Shuffle",
            onePlaying = "Playing “{folder}”: {count} song",
            manyPlaying = "Playing “{folder}”: {count} songs",
            oneShuffling = "Shuffling “{folder}”: {count} song",
            manyShuffling = "Shuffling “{folder}”: {count} songs",
            oneSkipped = "{count} playlist couldn't be loaded.",
            manySkipped = "{count} playlists couldn't be loaded.",
            folderEmpty = "There are no playable songs in “{folder}”.",
            folderNotLoaded = "“{folder}” couldn't be loaded.",
            saveQueue = "Save as playlist",
            queueName = "Queue {date}",
            datePattern = "MMMM d",
            firstDayPattern = "MMMM d",
            currentSongFirst = "The song playing now comes first.",
            queueLimited = "Only the first {count} of {total} songs will be saved.",
            oneQueueSaved = "“{playlist}” saved with {count} song",
            manyQueueSaved = "“{playlist}” saved with {count} songs",
            queueUnfinished = "“{playlist}” was created, but some songs are still missing.",
            onlyWithoutPlaylist = "Only songs without a playlist",
            oneWithoutPlaylist = "{count} song without a playlist",
            manyWithoutPlaylist = "{count} songs without a playlist",
            allInPlaylists = "All your liked songs are already in a playlist.",
            showAllLiked = "Show all",
            checkAgain = "Check again",
            likedIncomplete = "Your Liked Songs couldn't be loaded completely.",
        )

        private val de = CollectionStrings(
            language = ResolvedLanguage.DE,
            shuffle = "Mischen",
            onePlaying = "„{folder}“ läuft: {count} Song",
            manyPlaying = "„{folder}“ läuft: {count} Songs",
            oneShuffling = "„{folder}“ läuft gemischt: {count} Song",
            manyShuffling = "„{folder}“ läuft gemischt: {count} Songs",
            oneSkipped = "{count} Playlist konnte nicht geladen werden.",
            manySkipped = "{count} Playlists konnten nicht geladen werden.",
            folderEmpty = "In „{folder}“ gibt es keine abspielbaren Songs.",
            folderNotLoaded = "„{folder}“ konnte nicht geladen werden.",
            saveQueue = "Als Playlist speichern",
            queueName = "Warteschlange {date}",
            datePattern = "d. MMMM",
            firstDayPattern = "d. MMMM",
            currentSongFirst = "Der laufende Song ist der erste.",
            queueLimited = "Gespeichert werden nur die ersten {count} von {total} Songs.",
            oneQueueSaved = "„{playlist}“ mit {count} Song gespeichert",
            manyQueueSaved = "„{playlist}“ mit {count} Songs gespeichert",
            queueUnfinished = "„{playlist}“ ist angelegt, aber es fehlen noch Songs.",
            onlyWithoutPlaylist = "Nur Songs ohne Playlist",
            oneWithoutPlaylist = "{count} Song ohne Playlist",
            manyWithoutPlaylist = "{count} Songs ohne Playlist",
            allInPlaylists = "Alle Lieblingssongs stecken schon in einer Playlist.",
            showAllLiked = "Alle anzeigen",
            checkAgain = "Erneut prüfen",
            likedIncomplete = "Deine Lieblingssongs konnten nicht vollständig geladen werden.",
        )

        private val es = CollectionStrings(
            language = ResolvedLanguage.ES,
            shuffle = "Aleatorio",
            onePlaying = "Reproduciendo «{folder}»: {count} canción",
            manyPlaying = "Reproduciendo «{folder}»: {count} canciones",
            oneShuffling = "«{folder}» en modo aleatorio: {count} canción",
            manyShuffling = "«{folder}» en modo aleatorio: {count} canciones",
            oneSkipped = "No se pudo cargar {count} playlist.",
            manySkipped = "No se pudieron cargar {count} playlists.",
            folderEmpty = "No hay canciones que se puedan reproducir en «{folder}».",
            folderNotLoaded = "No se pudo cargar «{folder}».",
            saveQueue = "Guardar como playlist",
            queueName = "Cola del {date}",
            datePattern = "d 'de' MMMM",
            firstDayPattern = "d 'de' MMMM",
            currentSongFirst = "La canción que está sonando es la primera.",
            queueLimited = "Solo se guardarán las primeras {count} de {total} canciones.",
            oneQueueSaved = "«{playlist}» guardada con {count} canción",
            manyQueueSaved = "«{playlist}» guardada con {count} canciones",
            queueUnfinished = "«{playlist}» se ha creado, pero aún faltan canciones.",
            onlyWithoutPlaylist = "Solo canciones sin playlist",
            oneWithoutPlaylist = "{count} canción sin playlist",
            manyWithoutPlaylist = "{count} canciones sin playlist",
            allInPlaylists = "Todas tus canciones favoritas ya están en alguna playlist.",
            showAllLiked = "Mostrar todas",
            checkAgain = "Revisar de nuevo",
            likedIncomplete = "No se pudieron cargar todas tus canciones favoritas.",
        )

        private val fr = CollectionStrings(
            language = ResolvedLanguage.FR,
            shuffle = "Aléatoire",
            onePlaying = "Lecture de « {folder} » : {count} titre",
            manyPlaying = "Lecture de « {folder} » : {count} titres",
            oneShuffling = "« {folder} » en lecture aléatoire : {count} titre",
            manyShuffling = "« {folder} » en lecture aléatoire : {count} titres",
            oneSkipped = "{count} playlist n'a pas pu être chargée.",
            manySkipped = "{count} playlists n'ont pas pu être chargées.",
            folderEmpty = "Aucun titre lisible dans « {folder} ».",
            folderNotLoaded = "Impossible de charger « {folder} ».",
            saveQueue = "Enregistrer comme playlist",
            queueName = "File d'attente du {date}",
            datePattern = "d MMMM",
            firstDayPattern = "d'er' MMMM",
            currentSongFirst = "Le titre en cours est le premier.",
            queueLimited = "Seuls les {count} premiers titres sur {total} seront enregistrés.",
            oneQueueSaved = "« {playlist} » enregistrée avec {count} titre",
            manyQueueSaved = "« {playlist} » enregistrée avec {count} titres",
            queueUnfinished = "« {playlist} » a été créée, mais il manque encore des titres.",
            onlyWithoutPlaylist = "Uniquement les titres sans playlist",
            oneWithoutPlaylist = "{count} titre sans playlist",
            manyWithoutPlaylist = "{count} titres sans playlist",
            allInPlaylists = "Tous vos titres likés sont déjà dans une playlist.",
            showAllLiked = "Tout afficher",
            checkAgain = "Vérifier à nouveau",
            likedIncomplete = "Vos titres likés n'ont pas pu être chargés en entier.",
        )

        private val pt = CollectionStrings(
            language = ResolvedLanguage.PT,
            shuffle = "Aleatório",
            onePlaying = "Tocando “{folder}”: {count} música",
            manyPlaying = "Tocando “{folder}”: {count} músicas",
            oneShuffling = "“{folder}” no aleatório: {count} música",
            manyShuffling = "“{folder}” no aleatório: {count} músicas",
            oneSkipped = "Não foi possível carregar {count} playlist.",
            manySkipped = "Não foi possível carregar {count} playlists.",
            folderEmpty = "Não há músicas disponíveis para tocar em “{folder}”.",
            folderNotLoaded = "Não foi possível carregar “{folder}”.",
            saveQueue = "Salvar como playlist",
            queueName = "Fila de {date}",
            datePattern = "d 'de' MMMM",
            firstDayPattern = "d'º' 'de' MMMM",
            currentSongFirst = "A música que está tocando é a primeira.",
            queueLimited = "Só as primeiras {count} de {total} músicas serão salvas.",
            oneQueueSaved = "“{playlist}” salva com {count} música",
            manyQueueSaved = "“{playlist}” salva com {count} músicas",
            queueUnfinished = "“{playlist}” foi criada, mas ainda faltam músicas.",
            onlyWithoutPlaylist = "Só músicas sem playlist",
            oneWithoutPlaylist = "{count} música sem playlist",
            manyWithoutPlaylist = "{count} músicas sem playlist",
            allInPlaylists = "Todas as suas músicas curtidas já estão em alguma playlist.",
            showAllLiked = "Mostrar todas",
            checkAgain = "Verificar de novo",
            likedIncomplete = "Não foi possível carregar todas as suas músicas curtidas.",
        )

        private val it = CollectionStrings(
            language = ResolvedLanguage.IT,
            shuffle = "Casuale",
            onePlaying = "In riproduzione «{folder}»: {count} brano",
            manyPlaying = "In riproduzione «{folder}»: {count} brani",
            oneShuffling = "«{folder}» in riproduzione casuale: {count} brano",
            manyShuffling = "«{folder}» in riproduzione casuale: {count} brani",
            oneSkipped = "Impossibile caricare {count} playlist.",
            manySkipped = "Impossibile caricare {count} playlist.",
            folderEmpty = "Nessun brano riproducibile in «{folder}».",
            folderNotLoaded = "Impossibile caricare «{folder}».",
            saveQueue = "Salva come playlist",
            queueName = "Coda {date}",
            datePattern = "d MMMM",
            firstDayPattern = "d'°' MMMM",
            currentSongFirst = "Il brano in riproduzione è il primo.",
            queueLimited = "Verranno salvati solo i primi {count} brani su {total}.",
            oneQueueSaved = "«{playlist}» salvata con {count} brano",
            manyQueueSaved = "«{playlist}» salvata con {count} brani",
            queueUnfinished = "«{playlist}» è stata creata, ma mancano ancora dei brani.",
            onlyWithoutPlaylist = "Solo brani senza playlist",
            oneWithoutPlaylist = "{count} brano senza playlist",
            manyWithoutPlaylist = "{count} brani senza playlist",
            allInPlaylists = "Tutti i tuoi brani preferiti sono già in una playlist.",
            showAllLiked = "Mostra tutti",
            checkAgain = "Controlla di nuovo",
            likedIncomplete = "Non è stato possibile caricare tutti i tuoi brani preferiti.",
        )

        fun forResolved(language: ResolvedLanguage): CollectionStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

val AppStrings.collectionTexts: CollectionStrings get() = CollectionStrings.forResolved(language)
