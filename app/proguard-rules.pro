# ProGuard & R8 Konfiguration für com.spotify.expressive (Release-Optimierung)

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class * implements kotlinx.serialization.KSerializer {
    <fields>;
    <methods>;
}
-keep @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers @kotlinx.serialization.Serializable class * {
    kotlinx.serialization.KSerializer serializer(...);
    *** Companion;
}
-keepnames class kotlinx.serialization.** { *; }

# Retrofit 2
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# OkHttp 3 & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }

# Spotify App Remote SDK & interne Services
-keep class com.spotify.** { *; }
-dontwarn com.spotify.**

# Gson (zwingend erforderlich für Spotify App Remote SDK JSON-Mapper)
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn com.google.gson.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Coil 3 Image Loading & Caching
-dontwarn coil3.**
-keep class coil3.** { *; }

# App Domain Models & API DTOs (verhindert Field-Stripping)
-keep class com.spotify.expressive.domain.model.** { *; }
-keep class com.spotify.expressive.data.api.model.** { *; }
-keep class com.spotify.expressive.data.repository.CachedPlaylistEntry { *; }
-keep class com.spotify.expressive.data.repository.CachedTrackEntry { *; }
-keep class com.spotify.expressive.data.repository.CachedPodcastShowEntry { *; }
-keep class com.spotify.expressive.data.repository.CachedUserProfileEntry { *; }
-keep class com.spotify.expressive.data.api.model.RemoveTracksRequest { *; }
-keep class com.spotify.expressive.data.api.model.RemovePlaylistItemsRequest { *; }
-keep class com.spotify.expressive.data.api.model.TrackUriObject { *; }
-keep class com.spotify.expressive.data.api.model.CreatePlaylistRequest { *; }
-keep class com.spotify.expressive.data.api.model.UpdatePlaylistDetailsRequest { *; }
-keep class com.spotify.expressive.data.api.model.FollowPlaylistRequest { *; }
-keep class com.spotify.expressive.data.api.model.ExternalIdsDto { *; }
-keep class com.spotify.expressive.data.api.model.CopyrightDto { *; }
-keep class com.spotify.expressive.data.api.model.PlaybackActionsDto { *; }
-keep class com.spotify.expressive.data.api.model.PlaybackDisallowsDto { *; }
-keep class com.spotify.expressive.data.credits.** { *; }
-keep class com.spotify.expressive.data.lyrics.** { *; }
-keep class com.spotify.expressive.data.settings.** { *; }
-keep class com.spotify.expressive.data.history.** { *; }
-keep class com.spotify.expressive.data.update.** { *; }
-keep class com.spotify.expressive.data.audio.** { *; }
-keep class com.spotify.expressive.widget.** { *; }
-keep class com.spotify.expressive.ui.stats.** { *; }
-keep class com.spotify.expressive.ui.navigation.** { *; }
-keep class com.spotify.expressive.ui.navigation.AlbumDetailRoute { *; }
-keep class com.spotify.expressive.ui.navigation.ArtistDiscographyRoute { *; }
-keep class com.spotify.expressive.domain.model.AlbumDetail { *; }
-keep class com.spotify.expressive.domain.model.PlayerArtistRef { *; }

# AndroidX Palette
-keep class androidx.palette.graphics.** { *; }

# Google ML Kit (On-Device Lyrics-Übersetzung & Spracherkennung)
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.firebase.**
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.tasks.** { *; }

# Sensor-Gesten & Design-Studio / App-Icon-Manager
-keep class com.spotify.expressive.data.sensor.** { *; }
-keep class com.spotify.expressive.ui.navigation.DesignStudioRoute { *; }
-keep class com.spotify.expressive.ui.navigation.SettingsCategoryRoute { *; }

# Playlist-Verwaltung, Smart Mixes, Lokale Suche & System-Komponenten
-keep class com.spotify.expressive.data.api.model.ReorderPlaylistItemsRequest { *; }
-keep class com.spotify.expressive.data.api.model.TrackUriPositionsObject { *; }
-keep class com.spotify.expressive.data.api.model.RemoveTracksAtPositionsRequest { *; }
-keep class com.spotify.expressive.data.api.model.RemovePlaylistItemsAtPositionsRequest { *; }
-keep class com.spotify.expressive.data.mixes.** { *; }
-keep class com.spotify.expressive.data.search.** { *; }
-keep class com.spotify.expressive.system.** { *; }
