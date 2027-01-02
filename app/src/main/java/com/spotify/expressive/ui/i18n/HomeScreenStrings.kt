package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable

/** Texte für Playlists auf dem Startbildschirm: als Symbol und im Widget. */
@Immutable
data class HomeScreenStrings(
    // Playlist als Symbol
    val addToHomeScreen: String,
    val addToHomeScreenSubtitle: String,
    val iconPreview: String,
    val iconName: String,
    val onTap: String,
    val tapPlays: String,
    val tapOpens: String,
    val add: String,
    val alreadyAdded: String,
    val updateIcon: String,
    val addAnother: String,
    val iconUpdated: String,
    val iconNotAccepted: String,
    // Widget mit Lieblings-Playlists
    val playName: String,
    val widgetLoggedOut: String,
    val widgetEmpty: String,
) {
    companion object {
        private val en = HomeScreenStrings(
            addToHomeScreen = "Add to home screen",
            addToHomeScreenSubtitle = "Start this playlist with one tap",
            iconPreview = "Icon preview",
            iconName = "Name below the icon",
            onTap = "When tapped",
            tapPlays = "Play the playlist",
            tapOpens = "Only open it",
            add = "Add",
            alreadyAdded = "This playlist is already on your home screen. Its icon will be updated.",
            updateIcon = "Update icon",
            addAnother = "Add another icon",
            iconUpdated = "Icon updated",
            iconNotAccepted = "Your home screen didn't accept the icon.",
            playName = "Play “{name}”",
            widgetLoggedOut = "Sign in to Expressify to see your playlists here.",
            widgetEmpty = "Your playlists will show up here. Tap to open Expressify.",
        )

        private val de = HomeScreenStrings(
            addToHomeScreen = "Zum Startbildschirm hinzufügen",
            addToHomeScreenSubtitle = "Diese Playlist mit einem Tipp starten",
            iconPreview = "Vorschau des Symbols",
            iconName = "Name unter dem Symbol",
            onTap = "Beim Antippen",
            tapPlays = "Playlist abspielen",
            tapOpens = "Nur öffnen",
            add = "Hinzufügen",
            alreadyAdded = "Diese Playlist liegt schon auf deinem Startbildschirm. Ihr Symbol wird aktualisiert.",
            updateIcon = "Symbol aktualisieren",
            addAnother = "Weiteres Symbol hinzufügen",
            iconUpdated = "Symbol aktualisiert",
            iconNotAccepted = "Dein Startbildschirm hat das Symbol nicht angenommen.",
            playName = "„{name}“ abspielen",
            widgetLoggedOut = "Melde dich in Expressify an, um hier deine Playlists zu sehen.",
            widgetEmpty = "Hier erscheinen deine Playlists. Tippe, um Expressify zu öffnen.",
        )

        private val es = HomeScreenStrings(
            addToHomeScreen = "Añadir a la pantalla de inicio",
            addToHomeScreenSubtitle = "Inicia esta playlist con un toque",
            iconPreview = "Vista previa del icono",
            iconName = "Nombre bajo el icono",
            onTap = "Al tocar",
            tapPlays = "Reproducir la playlist",
            tapOpens = "Solo abrirla",
            add = "Añadir",
            alreadyAdded = "Esta playlist ya está en tu pantalla de inicio. Se actualizará su icono.",
            updateIcon = "Actualizar icono",
            addAnother = "Añadir otro icono",
            iconUpdated = "Icono actualizado",
            iconNotAccepted = "Tu pantalla de inicio no ha aceptado el icono.",
            playName = "Reproducir «{name}»",
            widgetLoggedOut = "Inicia sesión en Expressify para ver aquí tus playlists.",
            widgetEmpty = "Aquí aparecerán tus playlists. Toca para abrir Expressify.",
        )

        private val fr = HomeScreenStrings(
            addToHomeScreen = "Ajouter à l'écran d'accueil",
            addToHomeScreenSubtitle = "Lancez cette playlist d'un simple appui",
            iconPreview = "Aperçu de l'icône",
            iconName = "Nom sous l'icône",
            onTap = "Au toucher",
            tapPlays = "Lire la playlist",
            tapOpens = "L'ouvrir seulement",
            add = "Ajouter",
            alreadyAdded = "Cette playlist est déjà sur votre écran d'accueil. Son icône sera mise à jour.",
            updateIcon = "Mettre à jour l'icône",
            addAnother = "Ajouter une autre icône",
            iconUpdated = "Icône mise à jour",
            iconNotAccepted = "Votre écran d'accueil n'a pas accepté l'icône.",
            playName = "Lire « {name} »",
            widgetLoggedOut = "Connectez-vous à Expressify pour voir vos playlists ici.",
            widgetEmpty = "Vos playlists apparaîtront ici. Touchez pour ouvrir Expressify.",
        )

        private val pt = HomeScreenStrings(
            addToHomeScreen = "Adicionar à tela inicial",
            addToHomeScreenSubtitle = "Comece esta playlist com um toque",
            iconPreview = "Prévia do ícone",
            iconName = "Nome abaixo do ícone",
            onTap = "Ao tocar no ícone",
            tapPlays = "Tocar a playlist",
            tapOpens = "Só abrir",
            add = "Adicionar",
            alreadyAdded = "Esta playlist já está na sua tela inicial. O ícone será atualizado.",
            updateIcon = "Atualizar ícone",
            addAnother = "Adicionar outro ícone",
            iconUpdated = "Ícone atualizado",
            iconNotAccepted = "Sua tela inicial não aceitou o ícone.",
            playName = "Tocar “{name}”",
            widgetLoggedOut = "Entre no Expressify para ver suas playlists aqui.",
            widgetEmpty = "Suas playlists vão aparecer aqui. Toque para abrir o Expressify.",
        )

        private val it = HomeScreenStrings(
            addToHomeScreen = "Aggiungi alla schermata Home",
            addToHomeScreenSubtitle = "Avvia questa playlist con un tocco",
            iconPreview = "Anteprima dell'icona",
            iconName = "Nome sotto l'icona",
            onTap = "Quando la tocchi",
            tapPlays = "Riproduci la playlist",
            tapOpens = "Aprila soltanto",
            add = "Aggiungi",
            alreadyAdded = "Questa playlist è già nella schermata Home. La sua icona verrà aggiornata.",
            updateIcon = "Aggiorna icona",
            addAnother = "Aggiungi un'altra icona",
            iconUpdated = "Icona aggiornata",
            iconNotAccepted = "La schermata Home non ha accettato l'icona.",
            playName = "Riproduci «{name}»",
            widgetLoggedOut = "Accedi a Expressify per vedere qui le tue playlist.",
            widgetEmpty = "Qui appariranno le tue playlist. Tocca per aprire Expressify.",
        )

        fun forResolved(language: ResolvedLanguage): HomeScreenStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

val AppStrings.homeScreenTexts: HomeScreenStrings get() = HomeScreenStrings.forResolved(language)
