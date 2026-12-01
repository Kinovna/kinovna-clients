package cz.kinovna.mobile.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.player.offline.DownloadsViewModel
import cz.kinovna.player.offline.OfflineItem
import cz.kinovna.player.offline.OfflineState

/** Action the user is confirming for a downloaded title. */
private enum class DownloadConfirm { CANCEL, DELETE }

/**
 * Download toggle in the detail: Download → progress → Downloaded. Tapping an in-progress / finished one
 * offers cancel / delete (custom dialog), after an error it downloads again.
 */
@Composable
fun DownloadToggle(item: ItemDto, mediaFileId: String?, downloads: DownloadsViewModel = hiltViewModel()) {
    val items by downloads.items.collectAsStateWithLifecycle()
    val offline = items.firstOrNull { it.itemId == item.id.toString() }
    var confirm by rememberSaveable { mutableStateOf<DownloadConfirm?>(null) }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Downloads even without permission, just without a notification with progress.
        downloads.start(item, mediaFileId)
    }
    val start = {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else downloads.start(item, mediaFileId)
    }

    when (offline?.state) {
        null -> ToggleIcon(Icons.Rounded.Download, stringResource(R.string.download), false, start)
        OfflineState.DONE -> ToggleIcon(Icons.Rounded.DownloadDone, stringResource(R.string.download_done), true) { confirm = DownloadConfirm.DELETE }
        OfflineState.FAILED -> ToggleIcon(Icons.Rounded.ErrorOutline, stringResource(R.string.download_retry), false, start)
        OfflineState.QUEUED, OfflineState.DOWNLOADING -> ToggleIcon(downloadLabel(offline), { confirm = DownloadConfirm.CANCEL }) {
            DownloadProgress(offline)
        }
    }

    confirm?.let { action ->
        DownloadConfirmDialog(action, offline?.title ?: item.title, onConfirm = { downloads.delete(item.id.toString()) }, onDismiss = { confirm = null })
    }
}

@Composable
private fun DownloadProgress(item: OfflineItem) {
    if (item.state == OfflineState.DOWNLOADING && item.totalBytes > 0) {
        CircularProgressIndicator(progress = { item.progress }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
    } else {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
    }
}

@Composable
private fun downloadLabel(item: OfflineItem): String = when (item.state) {
    OfflineState.DOWNLOADING -> if (item.error != null) {
        stringResource(R.string.download_waiting_network)
    } else {
        stringResource(R.string.download_progress, (item.progress * 100).toInt())
    }
    OfflineState.QUEUED -> stringResource(R.string.download_queued)
    OfflineState.FAILED -> stringResource(R.string.download_failed)
    OfflineState.DONE -> stringResource(R.string.download_done)
}

@Composable
private fun DownloadConfirmDialog(action: DownloadConfirm, title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancel = action == DownloadConfirm.CANCEL
    KinovnaDialog(
        title = stringResource(if (cancel) R.string.download_cancel else R.string.download_delete),
        text = stringResource(if (cancel) R.string.download_cancel_confirm else R.string.download_delete_confirm, title),
        confirmLabel = stringResource(if (cancel) R.string.download_cancel else R.string.download_delete),
        icon = Icons.Rounded.Delete,
        destructive = true,
        onConfirm = {
            onDismiss()
            onConfirm()
        },
        onDismiss = onDismiss,
    )
}

/**
 * Downloaded titles: offline playback, download progress, deletion. Available from the profile
 * and from the "Server unavailable" screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(onBack: () -> Unit, onPlay: (itemId: String) -> Unit, downloads: DownloadsViewModel = hiltViewModel()) {
    val items by downloads.items.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.downloads_title)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        if (items.isEmpty()) {
            EmptyState(Icons.Rounded.Download, stringResource(R.string.downloads_empty), stringResource(R.string.downloads_empty_text))
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items.sortedByDescending { it.addedAt }, key = { it.itemId }) { item ->
                    DownloadRow(item, onPlay = { onPlay(item.itemId) }, onDelete = { deleting = item.itemId })
                }
            }
        }
    }
    val target = items.firstOrNull { it.itemId == deleting }
    if (target != null) {
        DownloadConfirmDialog(
            if (target.state == OfflineState.DONE) DownloadConfirm.DELETE else DownloadConfirm.CANCEL,
            target.title,
            onConfirm = { downloads.delete(target.itemId) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun DownloadRow(item: OfflineItem, onPlay: () -> Unit, onDelete: () -> Unit) {
    val done = item.state == OfflineState.DONE
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = done, onClick = onPlay)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KinovnaImage(
            item.image,
            ImageUrls.POSTER_PHONE,
            Modifier
                .width(64.dp)
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val size = if (item.totalBytes > 0) ItemFormat.size(item.totalBytes) else null
            Text(
                listOfNotNull(downloadLabel(item), size).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.state == OfflineState.DOWNLOADING && item.totalBytes > 0) {
                LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
            } else if (item.state == OfflineState.QUEUED || item.state == OfflineState.DOWNLOADING) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (done) Icon(Icons.Rounded.PlayCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.download_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
