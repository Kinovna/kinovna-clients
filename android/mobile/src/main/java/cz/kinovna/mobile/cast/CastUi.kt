package cz.kinovna.mobile.cast

import android.view.ContextThemeWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.mobile.ui.KinovnaImage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Access to [CastManager] from Compose (app singleton). */
@HiltViewModel
class CastViewModel @Inject constructor(val cast: CastManager) : ViewModel()

/**
 * System Cast button (device picker, connection state). MediaRouter requires an AppCompat theme,
 * the dark theme also gives a light icon on the dark player.
 */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context ->
            MediaRouteButton(ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat)).apply {
                CastButtonFactory.setUpMediaRouteButton(context.applicationContext, this)
                contentDescription = context.getString(R.string.cast)
            }
        },
        modifier = modifier.size(48.dp),
    )
}

/** In place of the video while playing on Chromecast: the title image and "Playing on …". */
@Composable
fun CastingBackdrop(image: String?, device: String, loading: Boolean) {
    Box(Modifier.fillMaxSize()) {
        KinovnaImage(image, ImageUrls.BACKDROP_PHONE, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.85f))))
        Column(
            Modifier
                // Above the controls in the middle (which span the whole screen).
                .align(Alignment.TopCenter)
                .padding(top = 88.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Cast, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Text(
                stringResource(if (loading) R.string.cast_loading else R.string.cast_playing_on, device),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
