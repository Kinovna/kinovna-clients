package cz.kinovna.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat

/** Address of the logged-in server (for images). */
val LocalServer = compositionLocalOf { "" }

/** Image URL at the given width. */
@Composable
fun imageUrl(path: String?, width: Int): String? = ImageUrls.resolve(LocalServer.current, path, width)

/** Image with a dark placeholder until it loads (or when missing). */
@Composable
fun KinovnaImage(path: String?, width: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val url = imageUrl(path, width)
        if (url == null) {
            Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(32.dp))
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Label (quality, block badge). */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .background(
                if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                MaterialTheme.shapes.small,
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** The image of a locked title (parental lock) is blurred. */
internal fun Modifier.lockedBlur(locked: Boolean): Modifier = if (locked) blur(16.dp) else this

/** Lock over the image of a title locked by the profile's parental lock ([compact] = small image, no label). */
@Composable
internal fun BoxScope.LockOverlay(compact: Boolean = false) {
    Column(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(if (compact) 28.dp else 40.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(if (compact) 16.dp else 20.dp)) }
        if (!compact) Text(
            stringResource(cz.kinovna.core.R.string.parental_locked).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

/** Image overlays: lock, watched / unwatched episodes, badge, progress. */
@Composable
private fun BoxScope.Overlays(item: ItemSummaryDto, progress: Float?, badge: String?) {
    if (item.locked) LockOverlay()
    val data = item.userData
    val unwatched = data?.unwatchedCount?.takeIf { it > 0 }
    when {
        data?.watched == true && unwatched == null -> Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(22.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp)) }
        unwatched != null -> Tag(unwatched.toString(), Modifier.align(Alignment.TopEnd).padding(6.dp), accent = true)
    }
    if (badge != null) Tag(badge, Modifier.align(Alignment.TopStart).padding(6.dp))
    val value = progress ?: data?.progress
    if (value != null && value > 0f && data?.watched != true) {
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(4.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.Black.copy(alpha = 0.5f),
            drawStopIndicator = {},
        )
    }
}

/** Card with a 2:3 poster and a title. */
@Composable
fun PosterCard(
    item: ItemSummaryDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    badge: String? = null,
    progress: Float? = null,
) {
    val text = ItemFormat.card(LocalContext.current, item)
    Column(
        modifier
            .let { if (width != null) it.width(width) else it }
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            KinovnaImage(item.images.poster, ImageUrls.POSTER_PHONE, Modifier.fillMaxSize().lockedBlur(item.locked))
            Overlays(item, progress, badge)
        }
        CardLabels(text)
    }
}

/** 16:9 card (continue watching, episodes). */
@Composable
fun LandscapeCard(
    item: ItemSummaryDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    badge: String? = null,
    progress: Float? = null,
) {
    val text = ItemFormat.card(LocalContext.current, item)
    Column(
        modifier
            .let { if (width != null) it.width(width) else it }
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            KinovnaImage(item.images.still ?: item.images.backdrop ?: item.images.poster, ImageUrls.STILL, Modifier.fillMaxSize().lockedBlur(item.locked))
            Overlays(item, progress, badge)
        }
        CardLabels(text)
    }
}

@Composable
private fun CardLabels(text: ItemFormat.CardText) {
    Column(Modifier.padding(horizontal = 2.dp)) {
        Text(text.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (text.subtitle.isNotEmpty()) {
            Text(
                text.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Row of quality labels. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagRow(tags: List<String>, modifier: Modifier = Modifier, accent: Boolean = false) {
    if (tags.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { Tag(it, accent = accent) }
    }
}
