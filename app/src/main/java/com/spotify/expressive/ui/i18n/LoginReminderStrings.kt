package com.spotify.expressive.ui.i18n

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.login.LoginEnd
import com.spotify.expressive.domain.login.LoginReminderState
import java.time.Instant
import java.time.ZoneId

/** Texte zur Erinnerung, bevor Spotify den Login beendet. */
@Immutable
data class LoginReminderStrings(
    val endsOn: String,
    val endsSoon: String,
    val cardText: String,
    val renewNow: String,
    val close: String,
    // Zeile in den Einstellungen
    val validUntil: String,
    val validAtLeastUntil: String,
    val settingsText: String,
    val renew: String,
    // Benachrichtigung
    val channel: String,
    val channelDescription: String,
    val notificationText: String,
) {
    companion object {
        private val en = LoginReminderStrings(
            endsOn = "Your Spotify login expires on {date}",
            endsSoon = "Your Spotify login could expire soon",
            cardText = "Spotify ends every login after 180 days. Log in again now and everything keeps working.",
            renewNow = "Renew now",
            close = "Close reminder",
            validUntil = "Login valid until {date}",
            validAtLeastUntil = "Login probably valid until at least {date}",
            settingsText = "Spotify ends every login after 180 days",
            renew = "Renew",
            channel = "Login reminder",
            channelDescription = "Reminds you before your Spotify login expires",
            notificationText = "Open Expressify and tap “Renew now” on the home screen.",
        )

        private val de = LoginReminderStrings(
            endsOn = "Dein Spotify-Login läuft am {date} ab",
            endsSoon = "Dein Spotify-Login könnte bald ablaufen",
            cardText = "Spotify beendet jeden Login nach 180 Tagen. Melde dich jetzt neu an, dann läuft alles weiter.",
            renewNow = "Jetzt erneuern",
            close = "Erinnerung schließen",
            validUntil = "Login gültig bis {date}",
            validAtLeastUntil = "Login voraussichtlich mindestens bis {date} gültig",
            settingsText = "Spotify beendet jeden Login nach 180 Tagen",
            renew = "Erneuern",
            channel = "Login-Erinnerung",
            channelDescription = "Erinnert dich, bevor dein Spotify-Login abläuft",
            notificationText = "Öffne Expressify und tippe auf der Startseite auf „Jetzt erneuern“.",
        )

        private val es = LoginReminderStrings(
            endsOn = "Tu sesión de Spotify caduca el {date}",
            endsSoon = "Tu sesión de Spotify podría caducar pronto",
            cardText = "Spotify cierra cada sesión a los 180 días. Inicia sesión de nuevo ahora y todo seguirá funcionando.",
            renewNow = "Renovar ahora",
            close = "Cerrar recordatorio",
            validUntil = "Sesión válida hasta el {date}",
            validAtLeastUntil = "Sesión válida probablemente al menos hasta el {date}",
            settingsText = "Spotify cierra cada sesión a los 180 días",
            renew = "Renovar",
            channel = "Recordatorio de sesión",
            channelDescription = "Te avisa antes de que caduque tu sesión de Spotify",
            notificationText = "Abre Expressify y toca «Renovar ahora» en la pantalla de inicio.",
        )

        private val fr = LoginReminderStrings(
            endsOn = "Votre connexion Spotify expire le {date}",
            endsSoon = "Votre connexion Spotify pourrait bientôt expirer",
            cardText = "Spotify met fin à chaque connexion au bout de 180 jours. Reconnectez-vous maintenant et tout continuera à fonctionner.",
            renewNow = "Renouveler maintenant",
            close = "Fermer le rappel",
            validUntil = "Connexion valable jusqu’au {date}",
            validAtLeastUntil = "Connexion probablement valable au moins jusqu’au {date}",
            settingsText = "Spotify met fin à chaque connexion au bout de 180 jours",
            renew = "Renouveler",
            channel = "Rappel de connexion",
            channelDescription = "Vous prévient avant que votre connexion Spotify expire",
            notificationText = "Ouvrez Expressify et touchez « Renouveler maintenant » sur l’accueil.",
        )

        private val pt = LoginReminderStrings(
            endsOn = "Seu login do Spotify expira em {date}",
            endsSoon = "Seu login do Spotify pode expirar em breve",
            cardText = "O Spotify encerra cada login após 180 dias. Entre de novo agora e tudo continua funcionando.",
            renewNow = "Renovar agora",
            close = "Fechar lembrete",
            validUntil = "Login válido até {date}",
            validAtLeastUntil = "Login provavelmente válido pelo menos até {date}",
            settingsText = "O Spotify encerra cada login após 180 dias",
            renew = "Renovar",
            channel = "Lembrete de login",
            channelDescription = "Avisa antes que seu login do Spotify expire",
            notificationText = "Abra o Expressify e toque em “Renovar agora” na tela inicial.",
        )

        private val it = LoginReminderStrings(
            endsOn = "Il tuo accesso a Spotify scade il {date}",
            endsSoon = "Il tuo accesso a Spotify potrebbe scadere presto",
            cardText = "Spotify chiude ogni accesso dopo 180 giorni. Accedi di nuovo adesso e tutto continuerà a funzionare.",
            renewNow = "Rinnova ora",
            close = "Chiudi promemoria",
            validUntil = "Accesso valido fino al {date}",
            validAtLeastUntil = "Accesso probabilmente valido almeno fino al {date}",
            settingsText = "Spotify chiude ogni accesso dopo 180 giorni",
            renew = "Rinnova",
            channel = "Promemoria di accesso",
            channelDescription = "Ti avvisa prima che scada il tuo accesso a Spotify",
            notificationText = "Apri Expressify e tocca «Rinnova ora» nella schermata Home.",
        )

        fun forResolved(language: ResolvedLanguage): LoginReminderStrings = when (language) {
            ResolvedLanguage.EN -> en
            ResolvedLanguage.DE -> de
            ResolvedLanguage.ES -> es
            ResolvedLanguage.FR -> fr
            ResolvedLanguage.PT -> pt
            ResolvedLanguage.IT -> it
        }
    }
}

val AppStrings.loginReminderTexts: LoginReminderStrings get() = LoginReminderStrings.forResolved(language)

/** Titel von Karte und Benachrichtigung; ein Datum steht dort nur, wenn es sicher ist. */
fun AppStrings.loginReminderTitle(state: LoginReminderState, zone: ZoneId = ZoneId.systemDefault()): String =
    if (state.end == LoginEnd.ON_DATE) {
        loginReminderTexts.endsOn.fill("date" to dayText(state.expiresAt, zone))
    } else {
        loginReminderTexts.endsSoon
    }

/** Zeile in den Einstellungen. */
fun AppStrings.loginValidityText(state: LoginReminderState, zone: ZoneId = ZoneId.systemDefault()): String = when (state.end) {
    LoginEnd.ON_DATE -> loginReminderTexts.validUntil.fill("date" to dayText(state.expiresAt, zone))
    LoginEnd.NOT_BEFORE_DATE -> loginReminderTexts.validAtLeastUntil.fill("date" to dayText(state.expiresAt, zone))
    LoginEnd.ANY_TIME, null -> loginReminderTexts.endsSoon
}

private fun AppStrings.dayText(epochMs: Long, zone: ZoneId): String =
    releaseDateText(Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toString())
