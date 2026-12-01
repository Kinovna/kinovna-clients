package cz.kinovna.player.offline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import cz.kinovna.core.session.SettingsStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Downloads a title's original in the background (foreground with a progress notification). Resumes a partially
 * downloaded file (`Range`), WorkManager retries after a network outage.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun downloads(): Downloads

        fun settings(): SettingsStore
    }

    private val deps = EntryPointAccessors.fromApplication(context, Deps::class.java)
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val itemId = inputData.getString(KEY_ITEM) ?: return@withContext Result.failure()
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val store = deps.downloads().store
        val item = store.get(itemId) ?: return@withContext Result.failure()
        val server = deps.settings().server ?: deps.settings().load() ?: return@withContext Result.retry()
        val absolute = if (url.startsWith("http")) url else server.toString().trimEnd('/') + "/" + url.trimStart('/')
        val file = store.file(item)
        setForeground(foreground(item, 0f))
        try {
            val already = if (file.exists()) file.length() else 0L
            val request = Request.Builder().url(absolute).apply { if (already > 0) header("Range", "bytes=$already-") }.build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    store.update(itemId) { it.copy(state = OfflineState.FAILED, error = "HTTP ${response.code}") }
                    return@withContext if (response.code in 500..599) Result.retry() else Result.failure()
                }
                val resumed = response.code == 206
                val body = response.body ?: return@withContext Result.retry()
                val total = if (resumed) already + body.contentLength() else body.contentLength()
                var done = if (resumed) already else 0L
                store.update(itemId) { it.copy(state = OfflineState.DOWNLOADING, totalBytes = total.takeIf { t -> t > 0 } ?: it.totalBytes, downloadedBytes = done, error = null) }
                var lastUpdate = 0L
                FileOutputStream(file, resumed).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            if (isStopped) return@withContext Result.failure()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            val now = System.currentTimeMillis()
                            if (now - lastUpdate > PROGRESS_MS) {
                                lastUpdate = now
                                store.update(itemId) { it.copy(downloadedBytes = done) }
                                setForeground(foreground(item, if (total > 0) done.toFloat() / total else 0f))
                            }
                        }
                    }
                }
                store.update(itemId) { it.copy(state = OfflineState.DONE, downloadedBytes = done, totalBytes = maxOf(done, it.totalBytes)) }
                Result.success()
            }
        } catch (e: IOException) {
            store.update(itemId) { it.copy(state = OfflineState.DOWNLOADING, error = e.message) }
            Result.retry()
        }
    }

    private fun foreground(item: OfflineItem, progress: Float): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(item.title)
            .setContentText(item.subtitle)
            .setProgress(100, (progress * 100).toInt(), progress <= 0f)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        val id = item.itemId.hashCode()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    companion object {
        const val KEY_ITEM = "item"
        const val KEY_URL = "url"
        private const val CHANNEL = "kinovna-downloads"
        private const val BUFFER = 256 * 1024
        private const val PROGRESS_MS = 1_000L
    }
}
