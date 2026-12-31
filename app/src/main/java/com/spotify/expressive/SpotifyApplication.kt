package com.spotify.expressive

import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.di.AppContainer
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class SpotifyApplication : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Vor allem anderen: Auch Widgets, Kachel und Wecker laufen ohne Oberfläche und brauchen die richtige Sprache
        currentAppStrings = AppStrings.forLanguage(AppLanguage.SYSTEM)
        DiagnosticsLogger.init(this)
        container = AppContainer(this)

        container.appScope.launch {
            container.settingsRepository.settings
                .map { it.appLanguage }
                .distinctUntilChanged()
                .collect { currentAppStrings = AppStrings.forLanguage(it) }
        }

        // App Remote verbinden, solange der Nutzer eingeloggt ist (bleibt auch im Hintergrund / bei gesperrtem Bildschirm aktiv)
        container.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            container.authManager.authState.collect { auth ->
                if (auth == AuthState.LoggedIn) {
                    container.remoteManager.connect()
                } else {
                    container.remoteManager.disconnect()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        currentAppStrings = AppStrings.forLanguage(container.settingsRepository.settings.value.appLanguage)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.imageOkHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(250L * 1024 * 1024) // 250 MB Disk-Cache für Album-Cover
                    .build()
            }
            .crossfade(true)
            .build()
}
