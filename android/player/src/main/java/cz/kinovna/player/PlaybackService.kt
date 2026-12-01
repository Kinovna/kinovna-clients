package cz.kinovna.player

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Background playback: holds the [MediaSession] of the current player, so Media3 shows a notification
 * with controls, playback runs as a foreground service (even with the display off) and
 * control from Bluetooth, watches and Google Assistant works.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    override fun onCreate() {
        super.onCreate()
        ActivePlayback.session?.let { addSession(it) }
        ActivePlayback.service = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = ActivePlayback.session

    /** App closed from the recents screen: report stop, end HLS and the service. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        ActivePlayback.onTaskRemoved?.invoke()
        stopSafely()
    }

    /**
     * Ending the service without a crash. After playback starts Media3 calls `startForegroundService` and
     * `startForeground` only after the notification is built (it loads the title image). When the service
     * stops earlier (a quick Back from the player), the system kills the app after ~10 s
     * (`ForegroundServiceDidNotStartInTimeException`). So the session is removed first,
     * the service briefly goes to the foreground with an empty notification and removes it right away.
     */
    fun stopSafely() {
        sessions.toList().forEach { removeSession(it) }
        runCatching {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    android.app.NotificationChannel(STOP_CHANNEL, "Playback", android.app.NotificationManager.IMPORTANCE_MIN),
                )
            }
            val notification = androidx.core.app.NotificationCompat.Builder(this, STOP_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_pause)
                .setSilent(true)
                .build()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                startForeground(STOP_NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(STOP_NOTIFICATION_ID, notification)
            }
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private companion object {
        const val STOP_CHANNEL = "kinovna-playback-stop"
        const val STOP_NOTIFICATION_ID = 0x4b31
    }

    override fun onDestroy() {
        ActivePlayback.service = null
        super.onDestroy()
    }

    internal fun attach(session: MediaSession) {
        if (session !in sessions) addSession(session)
    }
}

/** Playback that is currently running (the only one in the app), for [PlaybackService]. */
internal object ActivePlayback {
    var session: MediaSession? = null
        set(value) {
            field = value
            if (value != null) service?.attach(value)
        }
    var service: PlaybackService? = null
    var onTaskRemoved: (() -> Unit)? = null
}
