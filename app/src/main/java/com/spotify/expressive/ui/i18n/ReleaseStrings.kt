package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable

/** Texte für die Neuerscheinungen gefolgter Künstler und die laufende Anzeige des Sleep-Timers. */
@Immutable
data class ReleaseStrings(
    private val language: ResolvedLanguage,
    // Bereich auf der Startseite
    val sectionTitle: String,
    val sectionSubtitle: String,
    // Schalter in den Einstellungen
    val notifications: String,
    val notificationsSub: String,
    // Benachrichtigung
    val channel: String,
    val channelDescription: String,
    val newAlbum: String,
    val newSingle: String,
    val newEp: String,
    val newReleasesOne: String,
    val newReleasesMany: String,
    // Laufender Sleep-Timer
    val timerChannelDescription: String,
    val timerStopsAt: String,
    val timerStopsAfterSong: String,
    val timerStopsAfterEpisode: String,
    val timerExtend: String,
    val timerEnd: String,
    /** So kurz wie möglich: Im Status-Symbol ist nur Platz für etwa sieben Zeichen. */
    val timerChipSong: String,
    val timerChipEpisode: String,
) {
    fun newRelease(albumType: String, name: String): String = when (albumType) {
        "single" -> newSingle
        "ep" -> newEp
        else -> newAlbum
    }.fill("name" to name)

    fun newReleases(count: Int): String = language.plural(count, newReleasesOne, newReleasesMany)

    companion object {
        private val en = ReleaseStrings(
            language = ResolvedLanguage.EN,
            sectionTitle = "New from your artists",
            sectionSubtitle = "Albums, singles and EPs from the last 90 days",
            notifications = "New release notifications",
            notificationsSub = "Check followed artists for new albums, singles and EPs about once a day in the background",
            channel = "New releases",
            channelDescription = "Notifies you about new music from artists you follow",
            newAlbum = "New album: {name}",
            newSingle = "New single: {name}",
            newEp = "New EP: {name}",
            newReleasesOne = "{count} new release",
            newReleasesMany = "{count} new releases",
            timerChannelDescription = "Shows the remaining time while the sleep timer is running",
            timerStopsAt = "Playback stops at {time}",
            timerStopsAfterSong = "Playback stops after this song",
            timerStopsAfterEpisode = "Playback stops after this episode",
            timerExtend = "+{minutes} min",
            timerEnd = "End",
            timerChipSong = "1 song",
            timerChipEpisode = "1 ep.",
        )

        private val de = ReleaseStrings(
            language = ResolvedLanguage.DE,
            sectionTitle = "Neu von deinen Künstlern",
            sectionSubtitle = "Alben, Singles und EPs der letzten 90 Tage",
            notifications = "Benachrichtigungen für Neuerscheinungen",
            notificationsSub = "Gefolgte Künstler etwa einmal täglich im Hintergrund auf neue Alben, Singles und EPs prüfen",
            channel = "Neuerscheinungen",
            channelDescription = "Benachrichtigt bei neuer Musik von Künstlern, denen du folgst",
            newAlbum = "Neues Album: {name}",
            newSingle = "Neue Single: {name}",
            newEp = "Neue EP: {name}",
            newReleasesOne = "{count} Neuerscheinung",
            newReleasesMany = "{count} Neuerscheinungen",
            timerChannelDescription = "Zeigt die Restzeit, solange der Sleep-Timer läuft",
            timerStopsAt = "Wiedergabe stoppt um {time}",
            timerStopsAfterSong = "Wiedergabe stoppt nach diesem Song",
            timerStopsAfterEpisode = "Wiedergabe stoppt nach dieser Folge",
            timerExtend = "+{minutes} Min.",
            timerEnd = "Beenden",
            timerChipSong = "1 Song",
            timerChipEpisode = "1 Folge",
        )

        private val es = ReleaseStrings(
            language = ResolvedLanguage.ES,
            sectionTitle = "Novedades de tus artistas",
            sectionSubtitle = "Álbumes, sencillos y EP de los últimos 90 días",
            notifications = "Notificaciones de lanzamientos",
            notificationsSub = "Buscar una vez al día en segundo plano nuevos álbumes, sencillos y EP de los artistas que sigues",
            channel = "Nuevos lanzamientos",
            channelDescription = "Avisa de música nueva de los artistas que sigues",
            newAlbum = "Nuevo álbum: {name}",
            newSingle = "Nuevo sencillo: {name}",
            newEp = "Nuevo EP: {name}",
            newReleasesOne = "{count} lanzamiento nuevo",
            newReleasesMany = "{count} lanzamientos nuevos",
            timerChannelDescription = "Muestra el tiempo restante mientras el temporizador está activo",
            timerStopsAt = "Fin de la reproducción: {time}",
            timerStopsAfterSong = "La reproducción se detiene después de esta canción",
            timerStopsAfterEpisode = "La reproducción se detiene después de este episodio",
            timerExtend = "+{minutes} min",
            timerEnd = "Finalizar",
            timerChipSong = "1 tema",
            timerChipEpisode = "1 ep.",
        )

        private val fr = ReleaseStrings(
            language = ResolvedLanguage.FR,
            sectionTitle = "Nouveautés de vos artistes",
            sectionSubtitle = "Albums, singles et EP des 90 derniers jours",
            notifications = "Notifications de nouveautés",
            notificationsSub = "Rechercher environ une fois par jour en arrière-plan les nouveaux albums, singles et EP des artistes suivis",
            channel = "Nouvelles sorties",
            channelDescription = "Signale les nouveautés des artistes que vous suivez",
            newAlbum = "Nouvel album : {name}",
            newSingle = "Nouveau single : {name}",
            newEp = "Nouvel EP : {name}",
            newReleasesOne = "{count} nouvelle sortie",
            newReleasesMany = "{count} nouvelles sorties",
            timerChannelDescription = "Affiche le temps restant tant que la minuterie est active",
            timerStopsAt = "Arrêt de la lecture à {time}",
            timerStopsAfterSong = "La lecture s'arrête après ce titre",
            timerStopsAfterEpisode = "La lecture s'arrête après cet épisode",
            timerExtend = "+{minutes} min",
            timerEnd = "Arrêter",
            timerChipSong = "1 titre",
            timerChipEpisode = "1 ép.",
        )

        private val pt = ReleaseStrings(
            language = ResolvedLanguage.PT,
            sectionTitle = "Novidades dos seus artistas",
            sectionSubtitle = "Álbuns, singles e EPs dos últimos 90 dias",
            notifications = "Notificações de lançamentos",
            notificationsSub = "Verificar uma vez por dia em segundo plano novos álbuns, singles e EPs dos artistas que você segue",
            channel = "Novos lançamentos",
            channelDescription = "Avisa sobre novas músicas dos artistas que você segue",
            newAlbum = "Novo álbum: {name}",
            newSingle = "Novo single: {name}",
            newEp = "Novo EP: {name}",
            newReleasesOne = "{count} novo lançamento",
            newReleasesMany = "{count} novos lançamentos",
            timerChannelDescription = "Mostra o tempo restante enquanto o timer está ativo",
            timerStopsAt = "Fim da reprodução: {time}",
            timerStopsAfterSong = "A reprodução para depois desta música",
            timerStopsAfterEpisode = "A reprodução para depois deste episódio",
            timerExtend = "+{minutes} min",
            timerEnd = "Encerrar",
            timerChipSong = "1 faixa",
            timerChipEpisode = "1 ep.",
        )

        private val it = ReleaseStrings(
            language = ResolvedLanguage.IT,
            sectionTitle = "Novità dai tuoi artisti",
            sectionSubtitle = "Album, singoli ed EP degli ultimi 90 giorni",
            notifications = "Notifiche nuove uscite",
            notificationsSub = "Controlla circa una volta al giorno in background i nuovi album, singoli ed EP degli artisti che segui",
            channel = "Nuove uscite",
            channelDescription = "Ti avvisa della nuova musica degli artisti che segui",
            newAlbum = "Nuovo album: {name}",
            newSingle = "Nuovo singolo: {name}",
            newEp = "Nuovo EP: {name}",
            newReleasesOne = "{count} nuova uscita",
            newReleasesMany = "{count} nuove uscite",
            timerChannelDescription = "Mostra il tempo rimanente mentre il timer di spegnimento è attivo",
            timerStopsAt = "Fine della riproduzione: {time}",
            timerStopsAfterSong = "La riproduzione si ferma dopo questo brano",
            timerStopsAfterEpisode = "La riproduzione si ferma dopo questo episodio",
            timerExtend = "+{minutes} min",
            timerEnd = "Termina",
            timerChipSong = "1 brano",
            timerChipEpisode = "1 ep.",
        )

        fun forResolved(language: ResolvedLanguage): ReleaseStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

/** Texte für Neuerscheinungen und die Timer-Anzeige in der aktuellen App-Sprache. */
val AppStrings.releaseTexts: ReleaseStrings get() = ReleaseStrings.forResolved(language)
