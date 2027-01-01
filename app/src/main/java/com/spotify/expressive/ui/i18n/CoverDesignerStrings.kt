package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.CoverBackground
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverPalette
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverSymbol
import com.spotify.expressive.domain.model.CoverTextPosition

/** Texte für das Gestalten eines Playlist-Covers. Vieles davon hören nur Nutzer einer Vorlesehilfe. */
@Immutable
data class CoverDesignerStrings(
    // Knöpfe im Bearbeiten-Blatt und Kopf
    val title: String,
    val choosePhoto: String,
    val preview: String,
    val shuffle: String,
    val apply: String,
    val discardTitle: String,
    val discardText: String,
    val discard: String,
    val photoFailed: String,
    val saveFailed: String,
    // Regler
    val colors: String,
    val background: String,
    val shape: String,
    val size: String,
    val content: String,
    val noContent: String,
    val symbol: String,
    val emoji: String,
    val photo: String,
    val emojiLabel: String,
    val otherPhoto: String,
    val text: String,
    val showText: String,
    val textLabel: String,
    val top: String,
    val middle: String,
    val bottom: String,
    // Hintergründe
    val solid: String,
    val gradient: String,
    val dots: String,
    val waves: String,
    val rays: String,
    // Farbpaletten
    val coral: String,
    val honey: String,
    val mint: String,
    val sky: String,
    val lilac: String,
    val night: String,
    val ocean: String,
    val forest: String,
    val berry: String,
    val ember: String,
    // Formen
    val noShape: String,
    val circle: String,
    val square: String,
    val cookie: String,
    val flower: String,
    val clover: String,
    val sun: String,
    val burst: String,
    val heart: String,
    val pentagon: String,
    val gem: String,
    // Symbole, soweit nicht oben
    val musicNote: String,
    val headphones: String,
    val microphone: String,
    val piano: String,
    val star: String,
    val bolt: String,
    val flame: String,
    val moon: String,
    val snowflake: String,
    val tree: String,
    val beachUmbrella: String,
    val plane: String,
    val car: String,
    val dumbbell: String,
    val party: String,
    val coffee: String,
    val gamepad: String,
) {
    fun nameOf(palette: CoverPalette): String = when (palette) {
        CoverPalette.EXPRESSIFY -> "Expressify"
        CoverPalette.CORAL -> coral
        CoverPalette.HONEY -> honey
        CoverPalette.MINT -> mint
        CoverPalette.SKY -> sky
        CoverPalette.LILAC -> lilac
        CoverPalette.NIGHT -> night
        CoverPalette.OCEAN -> ocean
        CoverPalette.FOREST -> forest
        CoverPalette.BERRY -> berry
        CoverPalette.EMBER -> ember
    }

    fun nameOf(background: CoverBackground): String = when (background) {
        CoverBackground.SOLID -> solid
        CoverBackground.GRADIENT -> gradient
        CoverBackground.DOTS -> dots
        CoverBackground.WAVES -> waves
        CoverBackground.RAYS -> rays
    }

    fun nameOf(shape: CoverShape): String = when (shape) {
        CoverShape.NONE -> noShape
        CoverShape.CIRCLE -> circle
        CoverShape.SQUARE -> square
        CoverShape.COOKIE -> cookie
        CoverShape.FLOWER -> flower
        CoverShape.CLOVER -> clover
        CoverShape.SUNNY -> sun
        CoverShape.BURST -> burst
        CoverShape.HEART -> heart
        CoverShape.PENTAGON -> pentagon
        CoverShape.GEM -> gem
    }

    fun nameOf(content: CoverContent): String = when (content) {
        CoverContent.NONE -> noContent
        CoverContent.SYMBOL -> symbol
        CoverContent.EMOJI -> emoji
        CoverContent.PHOTO -> photo
    }

    fun nameOf(symbol: CoverSymbol): String = when (symbol) {
        CoverSymbol.MUSIC_NOTE -> musicNote
        CoverSymbol.HEADPHONES -> headphones
        CoverSymbol.MICROPHONE -> microphone
        CoverSymbol.PIANO -> piano
        CoverSymbol.HEART -> heart
        CoverSymbol.STAR -> star
        CoverSymbol.BOLT -> bolt
        CoverSymbol.FLAME -> flame
        CoverSymbol.SUN -> sun
        CoverSymbol.MOON -> moon
        CoverSymbol.SNOWFLAKE -> snowflake
        CoverSymbol.FLOWER -> flower
        CoverSymbol.TREE -> tree
        CoverSymbol.BEACH -> beachUmbrella
        CoverSymbol.PLANE -> plane
        CoverSymbol.CAR -> car
        CoverSymbol.DUMBBELL -> dumbbell
        CoverSymbol.PARTY -> party
        CoverSymbol.COFFEE -> coffee
        CoverSymbol.GAMEPAD -> gamepad
    }

    fun nameOf(position: CoverTextPosition): String = when (position) {
        CoverTextPosition.TOP -> top
        CoverTextPosition.MIDDLE -> middle
        CoverTextPosition.BOTTOM -> bottom
    }

    companion object {
        private val en = CoverDesignerStrings(
            title = "Design cover",
            choosePhoto = "Choose photo",
            preview = "Cover preview",
            shuffle = "Surprise me",
            apply = "Use cover",
            discardTitle = "Discard this design?",
            discardText = "Your changes to the cover will be lost.",
            discard = "Discard",
            photoFailed = "This photo couldn't be loaded. Try another one.",
            saveFailed = "The cover couldn't be saved. Check your free storage and try again.",
            colors = "Colors",
            background = "Background",
            shape = "Shape",
            size = "Size",
            content = "Motif",
            noContent = "None",
            symbol = "Symbol",
            emoji = "Emoji",
            photo = "Photo",
            emojiLabel = "Your emoji",
            otherPhoto = "Change photo",
            text = "Text",
            showText = "Show text",
            textLabel = "Text on the cover",
            top = "Top",
            middle = "Middle",
            bottom = "Bottom",
            solid = "Solid",
            gradient = "Gradient",
            dots = "Dots",
            waves = "Waves",
            rays = "Rays",
            coral = "Coral",
            honey = "Honey",
            mint = "Mint",
            sky = "Sky",
            lilac = "Lilac",
            night = "Night",
            ocean = "Ocean",
            forest = "Forest",
            berry = "Berry",
            ember = "Embers",
            noShape = "No shape",
            circle = "Circle",
            square = "Square",
            cookie = "Cookie",
            flower = "Flower",
            clover = "Clover",
            sun = "Sun",
            burst = "Burst",
            heart = "Heart",
            pentagon = "Pentagon",
            gem = "Gem",
            musicNote = "Music note",
            headphones = "Headphones",
            microphone = "Microphone",
            piano = "Piano",
            star = "Star",
            bolt = "Lightning bolt",
            flame = "Flame",
            moon = "Moon",
            snowflake = "Snowflake",
            tree = "Tree",
            beachUmbrella = "Beach umbrella",
            plane = "Airplane",
            car = "Car",
            dumbbell = "Dumbbell",
            party = "Party",
            coffee = "Coffee cup",
            gamepad = "Game controller",
        )

        private val de = CoverDesignerStrings(
            title = "Cover gestalten",
            choosePhoto = "Foto wählen",
            preview = "Vorschau des Covers",
            shuffle = "Würfeln",
            apply = "Übernehmen",
            discardTitle = "Entwurf verwerfen?",
            discardText = "Deine Änderungen am Cover gehen dabei verloren.",
            discard = "Verwerfen",
            photoFailed = "Das Foto ließ sich nicht laden. Versuch es mit einem anderen.",
            saveFailed = "Das Cover ließ sich nicht speichern. Prüf den freien Speicherplatz und versuch es noch einmal.",
            colors = "Farben",
            background = "Hintergrund",
            shape = "Form",
            size = "Größe",
            content = "Motiv",
            noContent = "Keins",
            symbol = "Symbol",
            emoji = "Emoji",
            photo = "Foto",
            emojiLabel = "Dein Emoji",
            otherPhoto = "Anderes Foto",
            text = "Text",
            showText = "Text zeigen",
            textLabel = "Text auf dem Cover",
            top = "Oben",
            middle = "Mitte",
            bottom = "Unten",
            solid = "Einfarbig",
            gradient = "Verlauf",
            dots = "Punkte",
            waves = "Wellen",
            rays = "Strahlen",
            coral = "Koralle",
            honey = "Honig",
            mint = "Minze",
            sky = "Himmel",
            lilac = "Flieder",
            night = "Nacht",
            ocean = "Ozean",
            forest = "Wald",
            berry = "Beere",
            ember = "Glut",
            noShape = "Keine Form",
            circle = "Kreis",
            square = "Quadrat",
            cookie = "Keks",
            flower = "Blume",
            clover = "Kleeblatt",
            sun = "Sonne",
            burst = "Strahlenkranz",
            heart = "Herz",
            pentagon = "Fünfeck",
            gem = "Edelstein",
            musicNote = "Musiknote",
            headphones = "Kopfhörer",
            microphone = "Mikrofon",
            piano = "Klavier",
            star = "Stern",
            bolt = "Blitz",
            flame = "Flamme",
            moon = "Mond",
            snowflake = "Schneeflocke",
            tree = "Baum",
            beachUmbrella = "Sonnenschirm",
            plane = "Flugzeug",
            car = "Auto",
            dumbbell = "Hantel",
            party = "Party",
            coffee = "Kaffeetasse",
            gamepad = "Gamepad",
        )

        private val es = CoverDesignerStrings(
            title = "Diseñar portada",
            choosePhoto = "Elegir foto",
            preview = "Vista previa de la portada",
            shuffle = "Sorpréndeme",
            apply = "Usar portada",
            discardTitle = "¿Descartar este diseño?",
            discardText = "Se perderán los cambios de la portada.",
            discard = "Descartar",
            photoFailed = "No se ha podido cargar la foto. Prueba con otra.",
            saveFailed = "No se ha podido guardar la portada. Comprueba el espacio libre e inténtalo de nuevo.",
            colors = "Colores",
            background = "Fondo",
            shape = "Forma",
            size = "Tamaño",
            content = "Motivo",
            noContent = "Ninguno",
            symbol = "Símbolo",
            emoji = "Emoji",
            photo = "Foto",
            emojiLabel = "Tu emoji",
            otherPhoto = "Cambiar foto",
            text = "Texto",
            showText = "Mostrar texto",
            textLabel = "Texto de la portada",
            top = "Arriba",
            middle = "En el centro",
            bottom = "Abajo",
            solid = "Liso",
            gradient = "Degradado",
            dots = "Puntos",
            waves = "Ondas",
            rays = "Rayos",
            coral = "Coral",
            honey = "Miel",
            mint = "Menta",
            sky = "Cielo",
            lilac = "Lila",
            night = "Noche",
            ocean = "Océano",
            forest = "Bosque",
            berry = "Frutos rojos",
            ember = "Brasas",
            noShape = "Sin forma",
            circle = "Círculo",
            square = "Cuadrado",
            cookie = "Galleta",
            flower = "Flor",
            clover = "Trébol",
            sun = "Sol",
            burst = "Destello",
            heart = "Corazón",
            pentagon = "Pentágono",
            gem = "Gema",
            musicNote = "Nota musical",
            headphones = "Auriculares",
            microphone = "Micrófono",
            piano = "Piano",
            star = "Estrella",
            bolt = "Rayo",
            flame = "Llama",
            moon = "Luna",
            snowflake = "Copo de nieve",
            tree = "Árbol",
            beachUmbrella = "Sombrilla",
            plane = "Avión",
            car = "Coche",
            dumbbell = "Mancuerna",
            party = "Fiesta",
            coffee = "Taza de café",
            gamepad = "Mando de videojuegos",
        )

        private val fr = CoverDesignerStrings(
            title = "Créer une pochette",
            choosePhoto = "Choisir une photo",
            preview = "Aperçu de la pochette",
            shuffle = "Au hasard",
            apply = "Utiliser",
            discardTitle = "Abandonner cette création ?",
            discardText = "Vos modifications de la pochette seront perdues.",
            discard = "Abandonner",
            photoFailed = "Impossible de charger cette photo. Essayez-en une autre.",
            saveFailed = "Impossible d'enregistrer la pochette. Vérifiez l'espace libre et réessayez.",
            colors = "Couleurs",
            background = "Arrière-plan",
            shape = "Forme",
            size = "Taille",
            content = "Motif",
            noContent = "Aucun",
            symbol = "Symbole",
            emoji = "Emoji",
            photo = "Photo",
            emojiLabel = "Votre emoji",
            otherPhoto = "Changer de photo",
            text = "Texte",
            showText = "Afficher le texte",
            textLabel = "Texte sur la pochette",
            top = "En haut",
            middle = "Au milieu",
            bottom = "En bas",
            solid = "Uni",
            gradient = "Dégradé",
            dots = "Points",
            waves = "Vagues",
            rays = "Rayons",
            coral = "Corail",
            honey = "Miel",
            mint = "Menthe",
            sky = "Ciel",
            lilac = "Lilas",
            night = "Nuit",
            ocean = "Océan",
            forest = "Forêt",
            berry = "Fruits rouges",
            ember = "Braise",
            noShape = "Aucune forme",
            circle = "Cercle",
            square = "Carré",
            cookie = "Cookie",
            flower = "Fleur",
            clover = "Trèfle",
            sun = "Soleil",
            burst = "Éclat",
            heart = "Cœur",
            pentagon = "Pentagone",
            gem = "Gemme",
            musicNote = "Note de musique",
            headphones = "Casque audio",
            microphone = "Micro",
            piano = "Piano",
            star = "Étoile",
            bolt = "Éclair",
            flame = "Flamme",
            moon = "Lune",
            snowflake = "Flocon de neige",
            tree = "Arbre",
            beachUmbrella = "Parasol",
            plane = "Avion",
            car = "Voiture",
            dumbbell = "Haltère",
            party = "Fête",
            coffee = "Tasse de café",
            gamepad = "Manette de jeu",
        )

        private val pt = CoverDesignerStrings(
            title = "Criar capa",
            choosePhoto = "Escolher foto",
            preview = "Prévia da capa",
            shuffle = "Surpreenda-me",
            apply = "Usar capa",
            discardTitle = "Descartar esta criação?",
            discardText = "Suas alterações na capa serão perdidas.",
            discard = "Descartar",
            photoFailed = "Não foi possível carregar a foto. Tente outra.",
            saveFailed = "Não foi possível salvar a capa. Verifique o espaço livre e tente de novo.",
            colors = "Cores",
            background = "Fundo",
            shape = "Forma",
            size = "Tamanho",
            content = "Motivo",
            noContent = "Nenhum",
            symbol = "Símbolo",
            emoji = "Emoji",
            photo = "Foto",
            emojiLabel = "Seu emoji",
            otherPhoto = "Trocar foto",
            text = "Texto",
            showText = "Mostrar texto",
            textLabel = "Texto na capa",
            top = "No topo",
            middle = "No meio",
            bottom = "Embaixo",
            solid = "Liso",
            gradient = "Degradê",
            dots = "Pontos",
            waves = "Ondas",
            rays = "Raios",
            coral = "Coral",
            honey = "Mel",
            mint = "Menta",
            sky = "Céu",
            lilac = "Lilás",
            night = "Noite",
            ocean = "Oceano",
            forest = "Floresta",
            berry = "Frutas vermelhas",
            ember = "Brasa",
            noShape = "Sem forma",
            circle = "Círculo",
            square = "Quadrado",
            cookie = "Biscoito",
            flower = "Flor",
            clover = "Trevo",
            sun = "Sol",
            burst = "Explosão",
            heart = "Coração",
            pentagon = "Pentágono",
            gem = "Gema",
            musicNote = "Nota musical",
            headphones = "Fones de ouvido",
            microphone = "Microfone",
            piano = "Piano",
            star = "Estrela",
            bolt = "Raio",
            flame = "Chama",
            moon = "Lua",
            snowflake = "Floco de neve",
            tree = "Árvore",
            beachUmbrella = "Guarda-sol",
            plane = "Avião",
            car = "Carro",
            dumbbell = "Halter",
            party = "Festa",
            coffee = "Xícara de café",
            gamepad = "Controle de videogame",
        )

        private val it = CoverDesignerStrings(
            title = "Crea copertina",
            choosePhoto = "Scegli foto",
            preview = "Anteprima della copertina",
            shuffle = "Sorprendimi",
            apply = "Usa copertina",
            discardTitle = "Scartare questa creazione?",
            discardText = "Le modifiche alla copertina andranno perse.",
            discard = "Scarta",
            photoFailed = "Impossibile caricare la foto. Provane un'altra.",
            saveFailed = "Impossibile salvare la copertina. Controlla lo spazio libero e riprova.",
            colors = "Colori",
            background = "Sfondo",
            shape = "Forma",
            size = "Dimensione",
            content = "Motivo",
            noContent = "Nessuno",
            symbol = "Simbolo",
            emoji = "Emoji",
            photo = "Foto",
            emojiLabel = "La tua emoji",
            otherPhoto = "Cambia foto",
            text = "Testo",
            showText = "Mostra testo",
            textLabel = "Testo sulla copertina",
            top = "In alto",
            middle = "Al centro",
            bottom = "In basso",
            solid = "Tinta unita",
            gradient = "Sfumatura",
            dots = "Punti",
            waves = "Onde",
            rays = "Raggi",
            coral = "Corallo",
            honey = "Miele",
            mint = "Menta",
            sky = "Cielo",
            lilac = "Lilla",
            night = "Notte",
            ocean = "Oceano",
            forest = "Bosco",
            berry = "Frutti di bosco",
            ember = "Brace",
            noShape = "Nessuna forma",
            circle = "Cerchio",
            square = "Quadrato",
            cookie = "Biscotto",
            flower = "Fiore",
            clover = "Quadrifoglio",
            sun = "Sole",
            burst = "Raggiera",
            heart = "Cuore",
            pentagon = "Pentagono",
            gem = "Gemma",
            musicNote = "Nota musicale",
            headphones = "Cuffie",
            microphone = "Microfono",
            piano = "Pianoforte",
            star = "Stella",
            bolt = "Fulmine",
            flame = "Fiamma",
            moon = "Luna",
            snowflake = "Fiocco di neve",
            tree = "Albero",
            beachUmbrella = "Ombrellone",
            plane = "Aereo",
            car = "Automobile",
            dumbbell = "Manubrio",
            party = "Festa",
            coffee = "Tazza di caffè",
            gamepad = "Controller di gioco",
        )

        fun forResolved(language: ResolvedLanguage): CoverDesignerStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

/** Texte für das Gestalten eines Playlist-Covers in der aktuellen App-Sprache. */
val AppStrings.coverDesignerTexts: CoverDesignerStrings get() = CoverDesignerStrings.forResolved(language)
