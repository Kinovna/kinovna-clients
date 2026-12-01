package cz.kinovna.core.playback

import cz.kinovna.api.model.CapabilityProfile
import cz.kinovna.api.model.PlanDto
import cz.kinovna.api.model.PlanRequestDto
import cz.kinovna.api.model.ProgressReport
import cz.kinovna.api.model.SeekRequest
import cz.kinovna.api.model.UserDataDto
import cz.kinovna.core.content.ContentChange
import cz.kinovna.core.content.ContentChanges
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.apiCall
import cz.kinovna.core.net.bodyOrThrow
import cz.kinovna.core.net.successOrThrow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Playback plan request. `null` = the server decides (chosen version, automatic tracks, position). */
data class PlanRequest(
    val itemId: String,
    val mediaFileId: String? = null,
    val audioStream: Int? = null,
    /** `off`, `emb_{file}_{index}`, `ext_{id}`; `null` = automatic. */
    val subtitle: String? = null,
    val startMs: Long? = null,
    /** Profile of another player (Chromecast); `null` = this device's profile. */
    val capabilities: CapabilityProfile? = null,
)

/** Playback: plan, HLS session, progress reporting. */
@Singleton
class PlaybackRepository @Inject constructor(
    private val api: KinovnaApi,
    private val changes: ContentChanges,
) {
    suspend fun plan(request: PlanRequest): PlanDto = apiCall {
        api.playback.plan(
            PlanRequestDto(
                mediaItemId = UUID.fromString(request.itemId),
                mediaFileId = request.mediaFileId?.let(UUID::fromString),
                audioStream = request.audioStream,
                subtitle = request.subtitle,
                startMs = request.startMs,
                capabilities = request.capabilities,
            ),
        ).bodyOrThrow()
    }

    /** Seek outside the generated HLS range: the server starts generating from [positionMs]; returns the new `stream_offset_ms`. */
    suspend fun hlsSeek(sessionId: UUID, positionMs: Long): Long = apiCall {
        api.playback.seek(sessionId, SeekRequest(positionMs)).bodyOrThrow().streamOffsetMs
    }

    /** Ends the HLS session (frees ffmpeg on the server). Errors are ignored. */
    suspend fun hlsEnd(sessionId: UUID) {
        runCatching { apiCall { api.playback.end(sessionId).successOrThrow() } }
    }

    suspend fun progress(report: ProgressReport): UserDataDto {
        val result = apiCall { api.watch.progress(report).bodyOrThrow() }
        // Position and watched state change: Home, detail and lists refresh (on stop, otherwise they would refresh every 10 s).
        if (report.event == cz.kinovna.api.model.ProgressEvent.STOP) changes.emit(ContentChange.Item(report.mediaItemId.toString()))
        return result
    }
}
