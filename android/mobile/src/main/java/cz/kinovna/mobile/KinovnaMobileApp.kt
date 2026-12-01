package cz.kinovna.mobile

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import cz.kinovna.api.model.Platform
import cz.kinovna.core.content.KinovnaImageLoader
import cz.kinovna.core.device.ClientInfo
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@HiltAndroidApp
class KinovnaMobileApp : Application(), SingletonImageLoader.Factory {
    @javax.inject.Inject
    lateinit var liveEvents: cz.kinovna.core.content.LiveEvents

    @javax.inject.Inject
    lateinit var networkRecovery: cz.kinovna.core.session.NetworkRecovery

    @javax.inject.Inject
    lateinit var downloads: cz.kinovna.player.offline.Downloads

    @javax.inject.Inject
    lateinit var cast: cz.kinovna.mobile.cast.CastManager

    override fun onCreate() {
        super.onCreate()
        // Live events from the server (foreground only and logged in).
        liveEvents.start()

        // Reconnect after the network recovers; send positions from offline playback (Downloads watches the login).
        networkRecovery.start()
        downloads.startSync()
        // Chromecast (only with Google Play services).
        cast.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = KinovnaImageLoader.create(context)
}

@Module
@InstallIn(SingletonComponent::class)
object MobileModule {
    @Provides
    @Singleton
    fun clientInfo(): ClientInfo = ClientInfo(platform = Platform.ANDROID, appVersion = BuildConfig.VERSION_NAME)
}
