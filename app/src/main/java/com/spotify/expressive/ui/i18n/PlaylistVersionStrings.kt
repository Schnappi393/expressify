package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.PlaylistVersionComparison
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Texte für „Frühere Stände“ einer Playlist. */
@Immutable
data class PlaylistVersionStrings(
    private val language: ResolvedLanguage,
    val title: String,
    val emptyTitle: String,
    val emptyText: String,
    val storageHint: String,
    // Vergleich mit heute
    val current: String,
    val onlyOrderDiffers: String,
    val onlyCopiesDiffer: String,
    val missingOne: String,
    val missingMany: String,
    val newOne: String,
    val newMany: String,
    val alsoNewOne: String,
    val alsoNewMany: String,
    val comparingSoon: String,
    val notComparable: String,
    // Ein einzelner Stand
    val missingHeading: String,
    val keptHeading: String,
    val missingToday: String,
    val nothingMissing: String,
    val wasEmpty: String,
    val addMissing: String,
    val addTitleOne: String,
    val addTitleMany: String,
    val addText: String,
    val addConfirm: String,
    val create: String,
    val createTitle: String,
    val createTextOne: String,
    val createTextMany: String,
    val createConfirm: String,
    private val copyName: String,
    private val copyDayPattern: String,
    private val copyDayAndYearPattern: String,
    // Ergebnis
    val adding: String,
    val creating: String,
    val addedOne: String,
    val addedMany: String,
    val addedPartly: String,
    val nothingToAdd: String,
    val rejectedOne: String,
    val rejectedMany: String,
    val confirmedSoFar: String,
    val noDoubles: String,
    val createdOne: String,
    val createdMany: String,
    val createdPartly: String,
    val createAgain: String,
    val notAdded: String,
    val notCreated: String,
    val notLoadedCompletely: String,
) {
    private val locale: Locale get() = Locale.forLanguageTag(language.code)

    fun added(count: Int): String = language.plural(count, addedOne, addedMany)
    fun rejected(count: Int): String = language.plural(count, rejectedOne, rejectedMany)
    fun addTitle(count: Int): String = language.plural(count, addTitleOne, addTitleMany)
    fun createText(count: Int): String = language.plural(count, createTextOne, createTextMany)
    fun created(count: Int): String = language.plural(count, createdOne, createdMany)

    /** Unterschied zur heutigen Playlist, etwa „3 Songs fehlen heute, 5 sind neu“. */
    fun difference(comparison: PlaylistVersionComparison): String = when (comparison.kind) {
        PlaylistVersionComparison.Kind.SAME -> current
        PlaylistVersionComparison.Kind.OTHER_ORDER -> onlyOrderDiffers
        PlaylistVersionComparison.Kind.OTHER_COPIES -> onlyCopiesDiffer
        PlaylistVersionComparison.Kind.OTHER_SONGS -> {
            val missing = comparison.missing.size
            val new = comparison.newCount
            when {
                new == 0 -> language.plural(missing, missingOne, missingMany)
                missing == 0 -> language.plural(new, newOne, newMany)
                else -> language.plural(missing, missingOne, missingMany) + ", " +
                    language.plural(new, alsoNewOne, alsoNewMany)
            }
        }
    }

    /** Zeitpunkt eines Stands in der Schreibweise der App-Sprache. */
    fun savedAt(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT)
            .withLocale(locale)
            .format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** Name für die neue Playlist, etwa „Sommer (Stand 1. Januar)“. Kürzt nur den alten Namen, nie das Datum. */
    fun copyName(name: String, savedAt: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(savedAt).atZone(zone).toLocalDate()
        val pattern = if (day.year == today.year) copyDayPattern else copyDayAndYearPattern
        val dated = copyName.fill("date" to DateTimeFormatter.ofPattern(pattern, locale).format(day))
        val space = MAX_NAME_LENGTH - dated.fill("name" to "").length
        return dated.fill("name" to name.trim().shortenedTo(space))
    }

    companion object {
        /** Mehr Zeichen nimmt Spotify für einen Playlist-Namen nicht an. */
        private const val MAX_NAME_LENGTH = 100

        private fun String.shortenedTo(maxLength: Int): String {
            if (length <= maxLength) return this
            val end = maxLength - 1
            // Ein Emoji besteht aus zwei Zeichen und darf nicht zerteilt werden
            return take(if (this[end - 1].isHighSurrogate()) end - 1 else end).trimEnd() + "…"
        }

        private val en = PlaylistVersionStrings(
            language = ResolvedLanguage.EN,
            title = "Earlier versions",
            emptyTitle = "No earlier version yet",
            emptyText = "From now on, the app remembers which songs are in this playlist each time you open it. If something changes, you'll find the previous version here.",
            storageHint = "Up to {count} versions per playlist, stored on this device. Logging out deletes them.",
            current = "Current version",
            onlyOrderDiffers = "Only the order is different",
            onlyCopiesDiffer = "Same songs, only the number of duplicates is different",
            missingOne = "1 song is missing today",
            missingMany = "{count} songs are missing today",
            newOne = "1 song is new today",
            newMany = "{count} songs are new today",
            alsoNewOne = "1 is new",
            alsoNewMany = "{count} are new",
            comparingSoon = "Once all songs are loaded, you'll see how each version differs from today.",
            notComparable = "The playlist isn't fully loaded right now, so it can't be compared with today.",
            missingHeading = "Missing today ({count})",
            keptHeading = "Still there today ({count})",
            missingToday = "Missing today",
            nothingMissing = "Every song from this version is still in the playlist today.",
            wasEmpty = "The playlist was empty in this version.",
            addMissing = "Add missing songs back",
            addTitleOne = "Add 1 song back?",
            addTitleMany = "Add {count} songs back?",
            addText = "Goes to the end of “{playlist}”. Everything else stays as it is.",
            addConfirm = "Add",
            create = "Create as new playlist",
            createTitle = "Create new playlist?",
            createTextOne = "“{name}” gets 1 song from this version. “{playlist}” stays unchanged.",
            createTextMany = "“{name}” gets {count} songs from this version. “{playlist}” stays unchanged.",
            createConfirm = "Create",
            copyName = "{name} (as of {date})",
            copyDayPattern = "MMMM d",
            copyDayAndYearPattern = "MMMM d, yyyy",
            adding = "Adding songs…",
            creating = "Creating playlist…",
            addedOne = "1 song added back",
            addedMany = "{count} songs added back",
            addedPartly = "{added} of {total} songs added back.",
            nothingToAdd = "No song is missing anymore. Nothing was changed.",
            rejectedOne = "Spotify didn't accept 1 song.",
            rejectedMany = "Spotify didn't accept {count} songs.",
            confirmedSoFar = "Confirmed by Spotify: {added} of {total} songs.",
            noDoubles = "Nothing is added twice if you try again.",
            createdOne = "“{name}” created with 1 song",
            createdMany = "“{name}” created with {count} songs",
            createdPartly = "“{name}” was created, but Spotify confirmed only {added} of {total} songs.",
            createAgain = "You can delete it and try again later.",
            notAdded = "Couldn't add the songs.",
            notCreated = "Couldn't create the new playlist.",
            notLoadedCompletely = "The playlist couldn't be loaded completely. Nothing was changed, please try again in a moment.",
        )

        private val de = PlaylistVersionStrings(
            language = ResolvedLanguage.DE,
            title = "Frühere Stände",
            emptyTitle = "Noch kein früherer Stand",
            emptyText = "Ab jetzt merkt sich die App bei jedem Öffnen dieser Playlist, welche Songs darin sind. Ändert sich etwas, findest du den vorherigen Stand hier.",
            storageHint = "Bis zu {count} Stände je Playlist, gespeichert auf diesem Gerät. Beim Abmelden werden sie gelöscht.",
            current = "Aktueller Stand",
            onlyOrderDiffers = "Nur andere Reihenfolge",
            onlyCopiesDiffer = "Gleiche Songs, nur die Zahl der Doppelten ist anders",
            missingOne = "1 Song fehlt heute",
            missingMany = "{count} Songs fehlen heute",
            newOne = "1 Song ist heute neu",
            newMany = "{count} Songs sind heute neu",
            alsoNewOne = "1 ist neu",
            alsoNewMany = "{count} sind neu",
            comparingSoon = "Sobald alle Songs geladen sind, siehst du hier den Unterschied zu heute.",
            notComparable = "Die Playlist ist gerade nicht vollständig geladen, deshalb fehlt der Vergleich mit heute.",
            missingHeading = "Fehlen heute ({count})",
            keptHeading = "Auch heute dabei ({count})",
            missingToday = "Fehlt heute",
            nothingMissing = "Alle Songs dieses Stands sind auch heute in der Playlist.",
            wasEmpty = "In diesem Stand war die Playlist leer.",
            addMissing = "Fehlende Songs wieder hinzufügen",
            addTitleOne = "1 Song wieder hinzufügen?",
            addTitleMany = "{count} Songs wieder hinzufügen?",
            addText = "Hinzugefügt wird am Ende von „{playlist}“. Alles andere bleibt, wie es ist.",
            addConfirm = "Hinzufügen",
            create = "Als neue Playlist anlegen",
            createTitle = "Neue Playlist anlegen?",
            createTextOne = "„{name}“ bekommt 1 Song aus diesem Stand. „{playlist}“ bleibt unverändert.",
            createTextMany = "„{name}“ bekommt {count} Songs aus diesem Stand. „{playlist}“ bleibt unverändert.",
            createConfirm = "Anlegen",
            copyName = "{name} (Stand {date})",
            copyDayPattern = "d. MMMM",
            copyDayAndYearPattern = "d. MMMM yyyy",
            adding = "Songs werden hinzugefügt…",
            creating = "Playlist wird angelegt…",
            addedOne = "1 Song wieder hinzugefügt",
            addedMany = "{count} Songs wieder hinzugefügt",
            addedPartly = "{added} von {total} Songs wieder hinzugefügt.",
            nothingToAdd = "Es fehlt kein Song mehr. Nichts wurde geändert.",
            rejectedOne = "1 Song hat Spotify nicht angenommen.",
            rejectedMany = "{count} Songs hat Spotify nicht angenommen.",
            confirmedSoFar = "Von Spotify bestätigt: {added} von {total} Songs.",
            noDoubles = "Beim nächsten Versuch wird nichts doppelt hinzugefügt.",
            createdOne = "„{name}“ mit 1 Song angelegt",
            createdMany = "„{name}“ mit {count} Songs angelegt",
            createdPartly = "„{name}“ ist angelegt, aber Spotify hat nur {added} von {total} Songs bestätigt.",
            createAgain = "Du kannst sie löschen und es später noch einmal versuchen.",
            notAdded = "Die Songs konnten nicht hinzugefügt werden.",
            notCreated = "Die neue Playlist konnte nicht angelegt werden.",
            notLoadedCompletely = "Die Playlist ließ sich nicht vollständig laden. Nichts wurde geändert, versuch es gleich noch einmal.",
        )

        private val es = PlaylistVersionStrings(
            language = ResolvedLanguage.ES,
            title = "Versiones anteriores",
            emptyTitle = "Aún no hay versiones anteriores",
            emptyText = "A partir de ahora, la app recuerda qué canciones hay en esta playlist cada vez que la abres. Si algo cambia, encontrarás aquí la versión anterior.",
            storageHint = "Hasta {count} versiones por playlist, guardadas en este dispositivo. Se borran al cerrar sesión.",
            current = "Versión actual",
            onlyOrderDiffers = "Solo cambia el orden",
            onlyCopiesDiffer = "Mismas canciones, solo cambia el número de duplicados",
            missingOne = "Hoy falta 1 canción",
            missingMany = "Hoy faltan {count} canciones",
            newOne = "Hoy hay 1 canción nueva",
            newMany = "Hoy hay {count} canciones nuevas",
            alsoNewOne = "1 es nueva",
            alsoNewMany = "{count} son nuevas",
            comparingSoon = "Cuando se carguen todas las canciones, verás aquí la diferencia con hoy.",
            notComparable = "La playlist no está cargada por completo, por eso falta la comparación con hoy.",
            missingHeading = "Faltan hoy ({count})",
            keptHeading = "Siguen hoy ({count})",
            missingToday = "Falta hoy",
            nothingMissing = "Todas las canciones de esta versión siguen hoy en la playlist.",
            wasEmpty = "En esta versión la playlist estaba vacía.",
            addMissing = "Volver a añadir las que faltan",
            addTitleOne = "¿Volver a añadir 1 canción?",
            addTitleMany = "¿Volver a añadir {count} canciones?",
            addText = "Se añade al final de «{playlist}». Todo lo demás queda como está.",
            addConfirm = "Añadir",
            create = "Crear como playlist nueva",
            createTitle = "¿Crear una playlist nueva?",
            createTextOne = "«{name}» recibe 1 canción de esta versión. «{playlist}» no cambia.",
            createTextMany = "«{name}» recibe {count} canciones de esta versión. «{playlist}» no cambia.",
            createConfirm = "Crear",
            copyName = "{name} (versión del {date})",
            copyDayPattern = "d 'de' MMMM",
            copyDayAndYearPattern = "d 'de' MMMM 'de' yyyy",
            adding = "Añadiendo canciones…",
            creating = "Creando la playlist…",
            addedOne = "1 canción añadida de nuevo",
            addedMany = "{count} canciones añadidas de nuevo",
            addedPartly = "Canciones añadidas de nuevo: {added} de {total}.",
            nothingToAdd = "Ya no falta ninguna canción. No se ha cambiado nada.",
            rejectedOne = "Spotify no ha aceptado 1 canción.",
            rejectedMany = "Spotify no ha aceptado {count} canciones.",
            confirmedSoFar = "Confirmadas por Spotify: {added} de {total} canciones.",
            noDoubles = "Si lo intentas de nuevo, no se añade nada por duplicado.",
            createdOne = "«{name}» creada con 1 canción",
            createdMany = "«{name}» creada con {count} canciones",
            createdPartly = "«{name}» está creada, pero Spotify solo ha confirmado {added} de {total} canciones.",
            createAgain = "Puedes borrarla e intentarlo de nuevo más tarde.",
            notAdded = "No se han podido añadir las canciones.",
            notCreated = "No se ha podido crear la playlist nueva.",
            notLoadedCompletely = "No se ha podido cargar la playlist por completo. No se ha cambiado nada, inténtalo de nuevo en un momento.",
        )

        private val fr = PlaylistVersionStrings(
            language = ResolvedLanguage.FR,
            title = "Versions précédentes",
            emptyTitle = "Pas encore de version précédente",
            emptyText = "Désormais, l'application retient les titres de cette playlist à chaque ouverture. Si quelque chose change, vous retrouverez la version précédente ici.",
            storageHint = "Jusqu'à {count} versions par playlist, enregistrées sur cet appareil. La déconnexion les supprime.",
            current = "Version actuelle",
            onlyOrderDiffers = "Seul l'ordre est différent",
            onlyCopiesDiffer = "Mêmes titres, seul le nombre de doublons est différent",
            missingOne = "{count} titre manque aujourd'hui",
            missingMany = "{count} titres manquent aujourd'hui",
            newOne = "{count} titre est nouveau aujourd'hui",
            newMany = "{count} titres sont nouveaux aujourd'hui",
            alsoNewOne = "{count} est nouveau",
            alsoNewMany = "{count} sont nouveaux",
            comparingSoon = "Une fois tous les titres chargés, vous verrez ici la différence avec aujourd'hui.",
            notComparable = "La playlist n'est pas entièrement chargée, la comparaison avec aujourd'hui est donc impossible.",
            missingHeading = "Manquent aujourd'hui ({count})",
            keptHeading = "Toujours présents ({count})",
            missingToday = "Manque aujourd'hui",
            nothingMissing = "Tous les titres de cette version sont encore dans la playlist aujourd'hui.",
            wasEmpty = "Dans cette version, la playlist était vide.",
            addMissing = "Remettre les titres manquants",
            addTitleOne = "Remettre {count} titre ?",
            addTitleMany = "Remettre {count} titres ?",
            addText = "L'ajout se fait à la fin de « {playlist} ». Tout le reste demeure inchangé.",
            addConfirm = "Ajouter",
            create = "Créer comme nouvelle playlist",
            createTitle = "Créer une nouvelle playlist ?",
            createTextOne = "« {name} » reçoit {count} titre de cette version. « {playlist} » reste inchangée.",
            createTextMany = "« {name} » reçoit {count} titres de cette version. « {playlist} » reste inchangée.",
            createConfirm = "Créer",
            copyName = "{name} (version du {date})",
            copyDayPattern = "d MMMM",
            copyDayAndYearPattern = "d MMMM yyyy",
            adding = "Ajout des titres…",
            creating = "Création de la playlist…",
            addedOne = "{count} titre remis dans la playlist",
            addedMany = "{count} titres remis dans la playlist",
            addedPartly = "Titres remis : {added} sur {total}.",
            nothingToAdd = "Il ne manque plus aucun titre. Rien n'a été modifié.",
            rejectedOne = "Spotify n'a pas accepté {count} titre.",
            rejectedMany = "Spotify n'a pas accepté {count} titres.",
            confirmedSoFar = "Titres confirmés par Spotify : {added} sur {total}.",
            noDoubles = "Si vous réessayez, rien ne sera ajouté en double.",
            createdOne = "« {name} » créée avec {count} titre",
            createdMany = "« {name} » créée avec {count} titres",
            createdPartly = "« {name} » est créée, mais Spotify n'a confirmé que {added} des {total} titres.",
            createAgain = "Vous pouvez la supprimer et réessayer plus tard.",
            notAdded = "Impossible d'ajouter les titres.",
            notCreated = "Impossible de créer la nouvelle playlist.",
            notLoadedCompletely = "La playlist n'a pas pu être chargée entièrement. Rien n'a été modifié, réessayez dans un instant.",
        )

        private val pt = PlaylistVersionStrings(
            language = ResolvedLanguage.PT,
            title = "Versões anteriores",
            emptyTitle = "Ainda não há versões anteriores",
            emptyText = "A partir de agora, o app lembra quais músicas estão nesta playlist sempre que você a abre. Se algo mudar, a versão anterior estará aqui.",
            storageHint = "Até {count} versões por playlist, salvas neste dispositivo. Ao sair da conta, elas são apagadas.",
            current = "Versão atual",
            onlyOrderDiffers = "Só a ordem é diferente",
            onlyCopiesDiffer = "Mesmas músicas, só o número de duplicadas é diferente",
            missingOne = "Hoje falta {count} música",
            missingMany = "Hoje faltam {count} músicas",
            newOne = "Hoje há {count} música nova",
            newMany = "Hoje há {count} músicas novas",
            alsoNewOne = "{count} é nova",
            alsoNewMany = "{count} são novas",
            comparingSoon = "Quando todas as músicas carregarem, você verá aqui a diferença para hoje.",
            notComparable = "A playlist não está totalmente carregada, por isso falta a comparação com hoje.",
            missingHeading = "Faltam hoje ({count})",
            keptHeading = "Continuam hoje ({count})",
            missingToday = "Falta hoje",
            nothingMissing = "Todas as músicas desta versão continuam na playlist hoje.",
            wasEmpty = "Nesta versão, a playlist estava vazia.",
            addMissing = "Adicionar de novo as que faltam",
            addTitleOne = "Adicionar {count} música de novo?",
            addTitleMany = "Adicionar {count} músicas de novo?",
            addText = "Entra no final de “{playlist}”. Todo o resto fica como está.",
            addConfirm = "Adicionar",
            create = "Criar como nova playlist",
            createTitle = "Criar uma nova playlist?",
            createTextOne = "“{name}” recebe {count} música desta versão. “{playlist}” não muda.",
            createTextMany = "“{name}” recebe {count} músicas desta versão. “{playlist}” não muda.",
            createConfirm = "Criar",
            copyName = "{name} (versão de {date})",
            copyDayPattern = "d 'de' MMMM",
            copyDayAndYearPattern = "d 'de' MMMM 'de' yyyy",
            adding = "Adicionando músicas…",
            creating = "Criando a playlist…",
            addedOne = "{count} música adicionada de novo",
            addedMany = "{count} músicas adicionadas de novo",
            addedPartly = "Músicas adicionadas de novo: {added} de {total}.",
            nothingToAdd = "Não falta mais nenhuma música. Nada foi alterado.",
            rejectedOne = "O Spotify não aceitou {count} música.",
            rejectedMany = "O Spotify não aceitou {count} músicas.",
            confirmedSoFar = "Músicas confirmadas pelo Spotify: {added} de {total}.",
            noDoubles = "Se você tentar de novo, nada será adicionado em dobro.",
            createdOne = "“{name}” criada com {count} música",
            createdMany = "“{name}” criada com {count} músicas",
            createdPartly = "“{name}” foi criada, mas o Spotify só confirmou {added} de {total} músicas.",
            createAgain = "Você pode excluí-la e tentar de novo mais tarde.",
            notAdded = "Não foi possível adicionar as músicas.",
            notCreated = "Não foi possível criar a nova playlist.",
            notLoadedCompletely = "Não foi possível carregar a playlist por completo. Nada foi alterado, tente de novo em instantes.",
        )

        private val it = PlaylistVersionStrings(
            language = ResolvedLanguage.IT,
            title = "Versioni precedenti",
            emptyTitle = "Ancora nessuna versione precedente",
            emptyText = "D'ora in poi l'app ricorda quali brani ci sono in questa playlist ogni volta che la apri. Se qualcosa cambia, trovi qui la versione precedente.",
            storageHint = "Fino a {count} versioni per playlist, salvate su questo dispositivo. Uscendo dall'account vengono eliminate.",
            current = "Versione attuale",
            onlyOrderDiffers = "Cambia solo l'ordine",
            onlyCopiesDiffer = "Stessi brani, cambia solo il numero di doppioni",
            missingOne = "Oggi manca 1 brano",
            missingMany = "Oggi mancano {count} brani",
            newOne = "Oggi c'è 1 brano nuovo",
            newMany = "Oggi ci sono {count} brani nuovi",
            alsoNewOne = "1 è nuovo",
            alsoNewMany = "{count} sono nuovi",
            comparingSoon = "Quando tutti i brani saranno caricati, qui vedrai la differenza rispetto a oggi.",
            notComparable = "La playlist non è caricata del tutto, quindi manca il confronto con oggi.",
            missingHeading = "Mancano oggi ({count})",
            keptHeading = "Ci sono ancora oggi ({count})",
            missingToday = "Manca oggi",
            nothingMissing = "Tutti i brani di questa versione sono ancora oggi nella playlist.",
            wasEmpty = "In questa versione la playlist era vuota.",
            addMissing = "Aggiungi di nuovo i brani mancanti",
            addTitleOne = "Aggiungere di nuovo 1 brano?",
            addTitleMany = "Aggiungere di nuovo {count} brani?",
            addText = "Si aggiunge alla fine di «{playlist}». Tutto il resto rimane com'è.",
            addConfirm = "Aggiungi",
            create = "Crea come nuova playlist",
            createTitle = "Creare una nuova playlist?",
            createTextOne = "«{name}» riceve 1 brano di questa versione. «{playlist}» non cambia.",
            createTextMany = "«{name}» riceve {count} brani di questa versione. «{playlist}» non cambia.",
            createConfirm = "Crea",
            copyName = "{name} (versione del {date})",
            copyDayPattern = "d MMMM",
            copyDayAndYearPattern = "d MMMM yyyy",
            adding = "Aggiunta dei brani…",
            creating = "Creazione della playlist…",
            addedOne = "1 brano aggiunto di nuovo",
            addedMany = "{count} brani aggiunti di nuovo",
            addedPartly = "Brani aggiunti di nuovo: {added} su {total}.",
            nothingToAdd = "Non manca più nessun brano. Non è stato cambiato nulla.",
            rejectedOne = "Spotify non ha accettato 1 brano.",
            rejectedMany = "Spotify non ha accettato {count} brani.",
            confirmedSoFar = "Brani confermati da Spotify: {added} su {total}.",
            noDoubles = "Se riprovi, nulla viene aggiunto due volte.",
            createdOne = "«{name}» creata con 1 brano",
            createdMany = "«{name}» creata con {count} brani",
            createdPartly = "«{name}» è stata creata, ma Spotify ha confermato solo {added} dei {total} brani.",
            createAgain = "Puoi eliminarla e riprovare più tardi.",
            notAdded = "Impossibile aggiungere i brani.",
            notCreated = "Impossibile creare la nuova playlist.",
            notLoadedCompletely = "Impossibile caricare tutta la playlist. Non è stato cambiato nulla, riprova tra poco.",
        )

        fun forResolved(language: ResolvedLanguage): PlaylistVersionStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

/** Texte für „Frühere Stände“ in der aktuellen App-Sprache. */
val AppStrings.playlistVersionTexts: PlaylistVersionStrings get() = PlaylistVersionStrings.forResolved(language)
