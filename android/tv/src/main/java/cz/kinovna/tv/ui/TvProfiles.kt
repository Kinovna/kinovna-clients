package cz.kinovna.tv.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import cz.kinovna.core.R
import cz.kinovna.core.session.ProfileColors
import cz.kinovna.core.session.ProfilesRepository
import cz.kinovna.core.ui.PinViewModel
import cz.kinovna.core.ui.ProfilesViewModel
import cz.kinovna.core.ui.color

/** Avatar content in a circle: the profile picture (#63), otherwise the initial of the name. */
@Composable
private fun AvatarInitial(name: String, size: Dp, avatarUrl: String? = null) {
    val url = cz.kinovna.core.content.ImageUrls.resolve(LocalServer.current, avatarUrl, (size.value * 2).toInt())
    if (url != null) {
        coil3.compose.AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(ProfileColors.initial(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

/** Round profile avatar (picture, otherwise color and initial), e.g. in Profile. */
@Composable
fun TvProfileAvatar(name: String, color: Long, size: Dp, modifier: Modifier = Modifier, avatarUrl: String? = null) {
    Box(modifier.size(size).background(Color(color), CircleShape)) { AvatarInitial(name, size, avatarUrl) }
}

/**
 * "Who's watching?" on TV: focusable round avatars, the current profile highlighted and with focus.
 * After pairing an account with multiple profiles and from Profile ([onBack] = back without a change).
 */
@Composable
fun TvProfilePickerScreen(onDone: () -> Unit, onBack: (() -> Unit)? = null, viewModel: ProfilesViewModel = hiltViewModel()) {
    val load by viewModel.state.collectAsStateWithLifecycle()
    val switching by viewModel.switching.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val created by viewModel.created.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    if (onBack != null) BackHandler(onBack = onBack)
    LaunchedEffect(viewModel) { viewModel.reload() }
    TvScreen {
        TvLoad(load, onRetry = { viewModel.reload() }) { data ->
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
            ) {
                TvBrand()
                Text(stringResource(R.string.profiles_who_is_watching), style = MaterialTheme.typography.displaySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    // focus on the current profile, after creating on the new one
                    val initial = data.profiles.firstOrNull { it.id.toString() == created }
                        ?: data.profiles.firstOrNull { it.id == data.currentId } ?: data.profiles.firstOrNull()
                    data.profiles.forEach { profile ->
                        val current = profile.id == data.currentId
                        val focus = if (profile == initial) rememberInitialFocus(profile.id) else null
                        Column(
                            Modifier.width(150.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val color = Color(profile.color)
                            Surface(
                                onClick = { viewModel.choose(profile, onDone) },
                                enabled = switching == null,
                                modifier = Modifier
                                    .size(120.dp)
                                    .let { if (focus != null) it.focusRequester(focus) else it },
                                shape = ClickableSurfaceDefaults.shape(CircleShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = color,
                                    focusedContainerColor = color,
                                    disabledContainerColor = color.copy(alpha = 0.5f),
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(
                                        BorderStroke(3.dp, if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else Color.Transparent),
                                        shape = CircleShape,
                                    ),
                                    focusedBorder = Border(BorderStroke(4.dp, MaterialTheme.colorScheme.primary), shape = CircleShape),
                                ),
                            ) { AvatarInitial(profile.name, 120.dp, profile.avatarUrl) }
                            Text(
                                if (switching == profile.id.toString()) stringResource(R.string.server_checking) else profile.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // new profile (account admin only): name from the keyboard, the rest on the web
                    if (data.canManage) {
                        Column(
                            Modifier.width(150.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                onClick = { adding = true },
                                enabled = switching == null,
                                modifier = Modifier.size(120.dp),
                                shape = ClickableSurfaceDefaults.shape(CircleShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    focusedBorder = Border(BorderStroke(4.dp, MaterialTheme.colorScheme.primary), shape = CircleShape),
                                ),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(
                                stringResource(R.string.profiles_add),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                error?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
                if (adding) {
                    TvNameDialog(
                        title = stringResource(R.string.profiles_add),
                        confirmLabel = stringResource(R.string.lists_create),
                        placeholder = stringResource(R.string.profiles_name),
                        onConfirm = { name ->
                            adding = false
                            viewModel.create(name)
                        },
                        onDismiss = { adding = false },
                    )
                }
                if (data.canManage) {
                    Text(
                        stringResource(R.string.profiles_manage_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                }
            }
        }
    }
}

/** Digits from the remote control keys (0–9 and the numeric keypad). */
private fun remoteDigit(keyCode: Int): Char? = when (keyCode) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
    else -> null
}

/** PIN keypad key: gold when focused. */
@Composable
private fun TvPinKey(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.width(84.dp).height(56.dp),
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.medium),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Black.copy(alpha = 0.35f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = MaterialTheme.colorScheme.primary,
            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() } }
}

/**
 * Unlocking a locked title with the account PIN: dots, a keypad for the D-pad and digits from the remote
 * (delete with the Del key). [onUnlocked] on success, [onDismiss] = cancelled (Back).
 */
@Composable
fun TvPinDialog(itemId: String, onUnlocked: () -> Unit, onDismiss: () -> Unit, viewModel: PinViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cancel = {
        viewModel.reset()
        onDismiss()
    }
    TvDialogFrame(
        stringResource(R.string.parental_unlock_title),
        onDismiss = cancel,
        maxWidth = 760.dp,
        modifier = Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val digit = remoteDigit(event.key.nativeKeyCode)
            when {
                digit != null -> viewModel.press(digit)
                event.key.nativeKeyCode == KeyEvent.KEYCODE_DEL -> viewModel.erase()
                else -> return@onPreviewKeyEvent false
            }
            true
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) }
                Text(stringResource(R.string.parental_unlock_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Dots of the entered PIN (at least four).
                Row(Modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(maxOf(ProfilesRepository.PIN_MIN, state.pin.length)) { index ->
                        val filled = index < state.pin.length
                        val outline = when {
                            state.error != null -> MaterialTheme.colorScheme.error
                            filled -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.border
                        }
                        Box(
                            Modifier
                                .size(16.dp)
                                .border(2.dp, outline, CircleShape)
                                .background(if (filled) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                        )
                    }
                }
                state.error?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("123", "456", "789", " 0<").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { key ->
                            when (key) {
                                ' ' -> Spacer(Modifier.width(84.dp))
                                '<' -> TvPinKey(viewModel::erase, enabled = !state.busy) {
                                    Icon(Icons.AutoMirrored.Rounded.Backspace, stringResource(R.string.parental_delete_digit))
                                }
                                else -> {
                                    val focus = if (key == '1') rememberInitialFocus() else null
                                    TvPinKey(
                                        { viewModel.press(key) },
                                        enabled = !state.busy,
                                        modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier,
                                    ) { Text(key.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End)) {
            TvButton(stringResource(R.string.action_cancel), cancel, primary = false)
            TvButton(
                if (state.busy) stringResource(R.string.server_checking) else stringResource(R.string.parental_unlock),
                { viewModel.submit(itemId, onUnlocked) },
                icon = Icons.Rounded.LockOpen,
                enabled = state.canSubmit,
            )
        }
    }
}
