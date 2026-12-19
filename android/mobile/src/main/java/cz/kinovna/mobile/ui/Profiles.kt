package cz.kinovna.mobile.ui

import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.core.R
import cz.kinovna.core.session.ProfileColors
import cz.kinovna.core.session.ProfilesRepository
import cz.kinovna.core.ui.PinViewModel
import cz.kinovna.core.ui.ProfilesViewModel
import cz.kinovna.core.ui.color

/** Round profile avatar: the profile picture (#63), otherwise color and the initial of the name. */
@Composable
fun ProfileAvatar(name: String, color: Long, size: Dp, modifier: Modifier = Modifier, avatarUrl: String? = null) {
    Box(
        modifier
            .size(size)
            .background(Color(color), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val url = imageUrl(avatarUrl, (size.value * 3).toInt())
        if (url != null) {
            coil3.compose.AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
            return@Box
        }
        Text(
            ProfileColors.initial(name),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}

/**
 * "Who's watching?": account profiles, the current one highlighted. After login of an account with multiple profiles
 * and from Profile ([onBack] = back without a change). [onDone] after a profile is chosen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilePickerScreen(onDone: () -> Unit, onBack: (() -> Unit)? = null, viewModel: ProfilesViewModel = hiltViewModel()) {
    val load by viewModel.state.collectAsStateWithLifecycle()
    val switching by viewModel.switching.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val server = LocalServer.current
    if (onBack != null) BackHandler(onBack = onBack)
    LaunchedEffect(viewModel) { viewModel.reload() }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        LoadContent(load, onRetry = { viewModel.reload() }) { data ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
            ) {
                BrandHeader()
                Text(
                    stringResource(R.string.profiles_who_is_watching),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                FlowRow(
                    Modifier.widthIn(max = 640.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    data.profiles.forEach { profile ->
                        val current = profile.id == data.currentId
                        Column(
                            Modifier
                                .width(112.dp)
                                .clip(MaterialTheme.shapes.large)
                                .clickable(enabled = switching == null) { viewModel.choose(profile, onDone) }
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                ProfileAvatar(
                                    profile.name,
                                    profile.color,
                                    88.dp,
                                    Modifier
                                        .border(3.dp, if (current) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                        .padding(6.dp),
                                    avatarUrl = profile.avatarUrl,
                                )
                                if (switching == profile.id.toString()) CircularProgressIndicator(Modifier.size(40.dp), color = Color.White)
                            }
                            Text(
                                profile.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                ErrorMessage(error?.text(), Modifier.widthIn(max = 440.dp))
                if (data.canManage) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, server.removeSuffix("/").plus("/profile#profiles").toUri()))
                            }
                        }) {
                            Icon(Icons.Rounded.ManageAccounts, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.profiles_manage))
                        }
                        Text(
                            stringResource(R.string.profiles_manage_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 360.dp),
                        )
                    }
                }
            }
        }
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
            }
        }
    }
}

/** The entered PIN as dots (at least four). */
@Composable
private fun PinDots(length: Int, error: Boolean) {
    Row(Modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(maxOf(ProfilesRepository.PIN_MIN, length)) { index ->
            val filled = index < length
            val outline = if (error) MaterialTheme.colorScheme.error else if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            Box(
                Modifier
                    .size(14.dp)
                    .border(2.dp, outline, CircleShape)
                    .background(if (filled) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
            )
        }
    }
}

/** PIN numeric keypad: 1–9, 0 and delete. */
@Composable
private fun PinKeys(enabled: Boolean, onDigit: (Char) -> Unit, onErase: () -> Unit) {
    val rows = listOf("123", "456", "789", " 0<")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    val shape = MaterialTheme.shapes.medium
                    val base = Modifier
                        .width(72.dp)
                        .height(48.dp)
                        .clip(shape)
                    when (key) {
                        ' ' -> Spacer(base)
                        '<' -> Box(
                            base.clickable(enabled = enabled, onClick = onErase),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Backspace,
                                stringResource(R.string.parental_delete_digit),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        else -> Box(
                            base
                                .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                                .clickable(enabled = enabled) { onDigit(key) },
                            contentAlignment = Alignment.Center,
                        ) { Text(key.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

/**
 * Unlocking a title locked by the parental lock with the account PIN (4–8 digits).
 * [onUnlocked] on success (playback starts again), [onDismiss] = cancelled.
 */
@Composable
fun PinDialog(itemId: String, onUnlocked: () -> Unit, onDismiss: () -> Unit, viewModel: PinViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    KinovnaDialogFrame(
        title = stringResource(R.string.parental_unlock_title),
        onDismiss = {
            viewModel.reset()
            onDismiss()
        },
        confirmLabel = stringResource(R.string.parental_unlock),
        confirmEnabled = state.canSubmit,
        onConfirm = { viewModel.submit(itemId, onUnlocked) },
    ) {
        val info: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) }
                Text(
                    stringResource(R.string.parental_unlock_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    PinDots(state.pin.length, error = state.error != null)
                }
                state.error?.let {
                    Text(it.text(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
            }
        }
        val keys: @Composable () -> Unit = { PinKeys(enabled = !state.busy, onDigit = viewModel::press, onErase = viewModel::erase) }
        // In landscape (player) side by side so the dialog fits without scrolling.
        if (landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { info() }
                keys()
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                info()
                keys()
            }
        }
    }
}
