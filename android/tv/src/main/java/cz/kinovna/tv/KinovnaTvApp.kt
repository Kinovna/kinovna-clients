package cz.kinovna.tv

import android.app.Application
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import cz.kinovna.core.content.KinovnaImageLoader
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.appcompat.app.AppCompatActivity
import cz.kinovna.api.model.Platform
import cz.kinovna.core.device.ClientInfo
import cz.kinovna.tv.ui.TvRoot
import cz.kinovna.tv.ui.TvTheme
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@HiltAndroidApp
class KinovnaTvApp : Application(), SingletonImageLoader.Factory {
    @javax.inject.Inject
    lateinit var liveEvents: cz.kinovna.core.content.LiveEvents

    @javax.inject.Inject
    lateinit var networkRecovery: cz.kinovna.core.session.NetworkRecovery

    override fun onCreate() {
        super.onCreate()
        // Live events from the server (foreground only and logged in).
        liveEvents.start()

        // Reconnect after the network recovers.
        networkRecovery.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = KinovnaImageLoader.create(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TvBindings {
    /** Google TV "Continue watching". */
    @dagger.Binds
    abstract fun watchNext(impl: WatchNextPublisher): cz.kinovna.core.playback.WatchNextSink
}

@Module
@InstallIn(SingletonComponent::class)
object TvModule {
    @Provides
    @Singleton
    fun clientInfo(): ClientInfo = ClientInfo(platform = Platform.ANDROIDTV, appVersion = BuildConfig.VERSION_NAME)
}

/** AppCompatActivity for the app language (AppCompatDelegate.setApplicationLocales) on Android < 13. */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @javax.inject.Inject
    lateinit var display: cz.kinovna.core.ui.DisplaySettings

    /** Deep link into the running app (singleTask): passed to navigation. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cz.kinovna.core.ui.DeepLinks.deliver(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // text and title size from the display settings (#67); the first frame waits for them so the
            // screen does not jump from the default size
            val display by display.preferences.collectAsState(initial = null)
            display?.let { prefs ->
                TvTheme(prefs) {
                    TvRoot()
                }
            }
        }
    }
}
