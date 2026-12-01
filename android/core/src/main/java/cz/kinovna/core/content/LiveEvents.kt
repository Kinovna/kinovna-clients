package cz.kinovna.core.content

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import cz.kinovna.core.di.ApplicationScope
import cz.kinovna.core.net.BaseUrlInterceptor
import cz.kinovna.core.session.SessionRepository
import cz.kinovna.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Live events from the server (`GET /events`, SSE): library changes, watches, lists.
 * Converts them to [ContentChange] so Home, detail and lists refresh by themselves.
 * The connection runs only in the foreground with a logged-in user; after an error it reconnects with a growing delay.
 */
@Singleton
class LiveEvents @Inject constructor(
    client: OkHttpClient,
    private val session: SessionRepository,
    private val changes: ContentChanges,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** SSE must not have a read timeout (the server sends a keep-alive every 15 s). */
    // A persistent SSE connection in its own queue: it does not take a slot from regular server requests.
    private val sseClient = client.newBuilder().readTimeout(0, TimeUnit.SECONDS).dispatcher(okhttp3.Dispatcher()).build()
    private val foreground = MutableStateFlow(false)
    private val pending = Channel<ContentChange>(Channel.UNLIMITED)
    private var connection: Job? = null

    /** Called by the app in `Application.onCreate`. */
    fun start() {
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    foreground.value = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    foreground.value = false
                }
            })
        }
        scope.launch {
            combine(foreground, session.state) { fg, state -> fg && state is SessionState.SignedIn }
                .distinctUntilChanged()
                .collect { active ->
                    connection?.cancel()
                    connection = if (active) scope.launch { connectLoop() } else null
                }
        }
        scope.launch { coalesce() }
    }

    private suspend fun connectLoop() {
        var backoff = INITIAL_BACKOFF_MS
        while (true) {
            val opened = listenOnce()
            backoff = if (opened) INITIAL_BACKOFF_MS else (backoff * 2).coerceAtMost(MAX_BACKOFF_MS)
            delay(backoff)
        }
    }

    /** One connection; returns `true` if it was opened successfully (then it restarts from a short delay). */
    private suspend fun listenOnce(): Boolean = suspendCancellableCoroutine { continuation ->
        var opened = false
        val request = Request.Builder().url(BaseUrlInterceptor.PLACEHOLDER + "api/v1/events").header("Accept", "text/event-stream").build()
        val source = EventSources.createFactory(sseClient).newEventSource(
            request,
            object : EventSourceListener() {
                override fun onOpen(eventSource: EventSource, response: Response) {
                    opened = true
                    // After a (re)connect events may have been missed: refresh everything.
                    pending.trySend(ContentChange.All)
                }

                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    toChange(type, data)?.let { pending.trySend(it) }
                }

                override fun onClosed(eventSource: EventSource) {
                    if (continuation.isActive) continuation.resume(opened)
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    if (t != null) Log.d("Kinovna", "Live events: ${t.message}")
                    if (continuation.isActive) continuation.resume(opened)
                }
            },
        )
        continuation.invokeOnCancellation { source.cancel() }
    }

    /** Merges a burst of events (e.g. a library scan) into a single refresh after [COALESCE_MS]. */
    private suspend fun coalesce() {
        while (true) {
            val batch = mutableSetOf(pending.receive())
            withTimeoutOrNull(COALESCE_MS) {
                while (true) batch += pending.receive()
            }
            val all = ContentChange.All in batch
            withContext(Dispatchers.Main) {
                if (all) {
                    changes.emit(ContentChange.All)
                } else {
                    batch.forEach(changes::emit)
                }
            }
        }
    }

    companion object {
        private const val INITIAL_BACKOFF_MS = 2_000L
        private const val MAX_BACKOFF_MS = 60_000L
        private const val COALESCE_MS = 1_000L

        /** Server event → content change (`null` = the client is not interested). */
        fun toChange(type: String?, data: String): ContentChange? = when (type) {
            "resync", "item_added", "item_removed", "scan_finished" -> ContentChange.All
            "item_updated", "item_watched", "item_unwatched", "playback_stopped", "file_status_changed", "file_added" ->
                itemId(data)?.let(ContentChange::Item) ?: ContentChange.All
            "list_created", "list_updated", "list_deleted", "list_item_added", "list_item_removed" -> ContentChange.Lists
            else -> null
        }

        /** `item_id` anywhere in the event (in the root or in `payload`). */
        private fun itemId(data: String): String? {
            val json = runCatching { cz.kinovna.core.net.ApiFactory.json.parseToJsonElement(data) }.getOrNull() ?: return null
            fun find(element: JsonElement): String? = when (element) {
                is JsonObject -> (element["item_id"] as? JsonPrimitive)?.contentOrNull ?: element.values.firstNotNullOfOrNull(::find)
                else -> null
            }
            return find(json)
        }
    }
}
