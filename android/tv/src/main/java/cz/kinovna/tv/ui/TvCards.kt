package cz.kinovna.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat

/** Address of the logged-in server (for images). */
val LocalServer = compositionLocalOf { "" }

@Composable
fun TvImage(path: String?, width: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val url = ImageUrls.resolve(LocalServer.current, path, width)
        if (url == null) {
            Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun TvTag(text: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .background(if (accent) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** The image of a locked title (parental lock) is blurred. */
internal fun Modifier.lockedBlur(locked: Boolean): Modifier = if (locked) blur(20.dp) else this

/** Lock over the image of a title locked by the profile's parental lock. */
@Composable
private fun BoxScope.TvLockOverlay() {
    Column(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp)) }
        Text(
            androidx.compose.ui.res.stringResource(cz.kinovna.core.R.string.parental_locked).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

/** Overlays: lock, watched, unwatched episodes, badge, progress. */
@Composable
private fun BoxScope.TvOverlays(item: ItemSummaryDto, progress: Float?, badge: String?) {
    if (item.locked) TvLockOverlay()
    val data = item.userData
    val unwatched = data?.unwatchedCount?.takeIf { it > 0 }
    when {
        data?.watched == true && unwatched == null -> Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(26.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp)) }
        unwatched != null -> TvTag(unwatched.toString(), Modifier.align(Alignment.TopEnd).padding(8.dp), accent = true)
    }
    if (badge != null) TvTag(badge, Modifier.align(Alignment.TopStart).padding(8.dp))
    val value = progress ?: data?.progress
    if (value != null && value > 0f && data?.watched != true) {
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(5.dp)
                .background(Color.Black.copy(alpha = 0.6f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .height(5.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** The card [modifier] belongs on the focusable card (focusRequester). Focusable card: enlargement and a gold frame on focus (prominent on TV). */
@Composable
private fun FocusCard(onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused() },
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = CardDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.primary), shape = MaterialTheme.shapes.medium),
        ),
        shape = CardDefaults.shape(MaterialTheme.shapes.medium),
        colors = CardDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) { Box(Modifier.fillMaxSize(), content = content) }
}

@Composable
fun TvPosterCard(
    item: ItemSummaryDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = TvPosterWidth,
    badge: String? = null,
    progress: Float? = null,
    onFocused: () -> Unit = {},
) {
    val text = ItemFormat.card(LocalContext.current, item)
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FocusCard(onClick, onFocused, modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            TvImage(item.images.poster, ImageUrls.POSTER_TV, Modifier.fillMaxSize().lockedBlur(item.locked))
            TvOverlays(item, progress, badge)
        }
        TvCardLabels(text)
    }
}

@Composable
fun TvLandscapeCard(
    item: ItemSummaryDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = TvLandscapeWidth,
    badge: String? = null,
    progress: Float? = null,
    showBadges: Boolean = false,
    onFocused: () -> Unit = {},
) {
    val text = ItemFormat.card(LocalContext.current, item)
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FocusCard(onClick, onFocused, modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            TvImage(item.images.still ?: item.images.backdrop ?: item.images.poster, ImageUrls.STILL, Modifier.fillMaxSize().lockedBlur(item.locked))
            TvOverlays(item, progress, badge)
        }
        TvCardLabels(text)
        // Quality labels (resolution, audio, language) – for episodes as a track overview.
        if (showBadges && item.badges.isNotEmpty()) {
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item.badges.take(3).forEach { TvTag(it) }
            }
        }
    }
}

/** Last card of the row "Show all ›" (same size as the row cards, D-pad right to the end). */
@Composable
fun TvShowAllCard(onClick: () -> Unit, landscape: Boolean, modifier: Modifier = Modifier) {
    Column(Modifier.width(if (landscape) TvLandscapeWidth else TvPosterWidth)) {
        FocusCard(onClick, {}, modifier.fillMaxWidth().aspectRatio(if (landscape) 16f / 9f else 2f / 3f)) {
            Column(
                Modifier.align(Alignment.Center).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    androidx.compose.ui.res.stringResource(cz.kinovna.core.R.string.action_show_all),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TvCardLabels(text: ItemFormat.CardText) {
    Column {
        Text(text.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/**
 * Dimming of the background image (detail, hero on Home) so white text is readable even over
 * a light image: overall dimming, a full background from the left under the text and at the bottom under the rows.
 * [bottomFade] = where at the bottom the transition ends in the full background (0–1 of the height).
 */
@Composable
fun TvBackdropScrim(bottomFade: Float = 1f) {
    val background = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f)),
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    0f to background,
                    0.4f to background.copy(alpha = 0.9f),
                    0.75f to background.copy(alpha = 0.4f),
                    1f to Color.Transparent,
                ),
            ),
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to background.copy(alpha = 0.5f),
                    (bottomFade * 0.4f) to Color.Transparent,
                    bottomFade to background,
                ),
            ),
    )
}
