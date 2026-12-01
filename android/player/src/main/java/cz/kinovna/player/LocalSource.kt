package cz.kinovna.player

import android.net.Uri
import cz.kinovna.api.model.Method
import cz.kinovna.api.model.Playable
import cz.kinovna.api.model.PlanDto
import cz.kinovna.api.model.SubtitleDelivery
import cz.kinovna.player.offline.OfflineItem
import java.io.File
import java.util.UUID

/**
 * Downloaded original as a playback source. Always direct play from the file (no HLS session and no
 * `stream_offset_ms`); embedded tracks are switched locally by ExoPlayer.
 */
class LocalSource(private val item: OfflineItem, private val file: File) {
    val mediaFileId: String get() = item.mediaFileId

    private val uri: String get() = Uri.fromFile(file).toString()

    /** Plan from the server switched to the local file (external subtitles stay from the server). */
    fun plan(remote: PlanDto): PlanDto = remote.copy(
        method = Method.DIRECT,
        url = uri,
        sessionId = null,
        streamOffsetMs = 0,
        reasons = emptyList(),
        audioOptions = remote.audioOptions.map { it.copy(playable = Playable.DIRECT) },
        subtitles = remote.subtitles.filter { it.delivery == SubtitleDelivery.EXTERNAL || it.id.startsWith("emb_") },
        downloadUrl = null,
    )

    /** Without a server: a plan from the file only, continues from the position stored on the phone. */
    fun offlinePlan(): PlanDto = PlanDto(
        mediaFileId = UUID.fromString(item.mediaFileId),
        method = Method.DIRECT,
        resumeMs = item.positionMs,
        streamOffsetMs = 0,
        container = item.container,
        durationMs = item.durationMs.takeIf { it > 0 },
        url = uri,
    )
}
