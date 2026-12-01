package cz.kinovna.mobile

import android.os.Bundle
import androidx.activity.compose.setContent
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import cz.kinovna.mobile.ui.KinovnaTheme
import cz.kinovna.mobile.ui.RootScreen
import dagger.hilt.android.AndroidEntryPoint

/** AppCompatActivity for the app language (AppCompatDelegate.setApplicationLocales) on Android < 13. */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    /** Android < 12: PiP when leaving the app during playback (12+ does this via autoEnter). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PictureInPicture.wanted && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
            runCatching { enterPictureInPictureMode(PictureInPicture.params(autoEnter = false)) }
        }
    }

    /** Deep link into the running app (singleTask): passed to navigation. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cz.kinovna.core.ui.DeepLinks.deliver(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Dark theme: light icons in the status and navigation bars.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent {
            KinovnaTheme {
                RootScreen()
            }
        }
    }
}

/** Picture-in-picture state for the activity (the player turns it on only while playing). */
object PictureInPicture {
    @Volatile
    var wanted: Boolean = false

    fun params(autoEnter: Boolean): android.app.PictureInPictureParams =
        android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational(16, 9))
            .apply { if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(true) }
            .build()
}
