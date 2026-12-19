package cz.kinovna.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import cz.kinovna.core.R
import cz.kinovna.core.i18n.UiText

@Composable
fun UiText.text(): String = resolve(LocalContext.current)

/** Screen background with safe margins for TV (overscan). */
@Composable
fun TvScreen(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 58.dp, vertical = 32.dp),
    ) { content() }
}

@Composable
fun TvBrand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.onPrimary) }
        Spacer(Modifier.size(14.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    }
}

/** Button for the D-pad (prominent focus: enlargement + gold fill); medium font so the bars do not overflow. */
@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    /** A lower button for bars (library): smaller padding so the bar does not overflow. */
    compact: Boolean = false,
) {
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
    // Focus always gold (brand color); unfocused buttons dark so they are readable even on a photo.
    val colors = ButtonDefaults.colors(
        containerColor = if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.55f),
        contentColor = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        focusedContainerColor = MaterialTheme.colorScheme.primary,
        focusedContentColor = MaterialTheme.colorScheme.onPrimary,
    )
    val padding = if (compact) androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp) else ButtonDefaults.ContentPadding
    Button(onClick = onClick, modifier = modifier, enabled = enabled, colors = colors, contentPadding = padding, content = content)
}

/**
 * Text field on TV. Typing (and with it the keyboard) starts only after OK: until then the field is read-only,
 * because Android TV opens the keyboard as soon as a field starts accepting text, even if focus
 * only passes through it (e.g. when entering Movies) – the open keyboard then took the arrows
 * and it was impossible to leave the field. The arrows move focus to the neighboring element (otherwise the field would "swallow" them),
 * leaving the field ends typing.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val view = androidx.compose.ui.platform.LocalView.current
    var editing by remember { mutableStateOf(false) }
    // OK pressed again while typing: ask for the keyboard again
    var showRequest by remember { mutableStateOf(0) }
    // keyboard only after typing is turned on: the field must first start accepting text, so the
    // request waits for the next frames (on slower TVs an immediate request got lost and only
    // the "use the keyboard on your mobile device" notice appeared)
    LaunchedEffect(editing, showRequest) { if (editing) showTvKeyboard(view, keyboard) }
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = !editing,
        singleLine = true,
        label = label?.let { { androidx.compose.material3.Text(it) } },
        placeholder = placeholder?.let {
            { androidx.compose.material3.Text(it, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        },
        leadingIcon = leadingIcon?.let { { androidx.compose.material3.Icon(it, null, Modifier.size(20.dp)) } },
        textStyle = textStyle,
        keyboardOptions = keyboardOptions.copy(showKeyboardOnFocus = false),
        keyboardActions = keyboardActions,
        modifier = modifier
            .onFocusChanged { if (!it.isFocused) editing = false }
            .onPreviewKeyEvent { event ->
                if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    androidx.compose.ui.input.key.Key.DirectionDown -> focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
                    androidx.compose.ui.input.key.Key.DirectionUp -> focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
                    androidx.compose.ui.input.key.Key.DirectionLeft -> focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)
                    androidx.compose.ui.input.key.Key.DirectionRight -> focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
                    androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter -> {
                        if (editing) showRequest++ else editing = true
                        true
                    }
                    else -> false
                }
            },
    )
}

/**
 * Shows the on-screen keyboard for the focused text field. If the Compose request does not open it
 * (the IME did not attach in time), it asks the input method manager directly.
 */
private suspend fun showTvKeyboard(
    view: android.view.View,
    keyboard: androidx.compose.ui.platform.SoftwareKeyboardController?,
) {
    androidx.compose.runtime.withFrameNanos { }
    androidx.compose.runtime.withFrameNanos { }
    keyboard?.show()
    kotlinx.coroutines.delay(300)
    val imeVisible = androidx.core.view.ViewCompat.getRootWindowInsets(view)
        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
    if (!imeVisible) {
        val imm = view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        imm?.showSoftInput(view, 0)
    }
}

/** On first display moves focus to the element with this [FocusRequester]. */
@Composable
fun rememberInitialFocus(key: Any? = Unit): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(key) { runCatching { requester.requestFocus() } }
    return requester
}

/**
 * Focus return in a grid of titles (Library, List): remembers the title with focus and after returning
 * from the detail puts focus back on it, instead of the first title (#64). The target is taken once on
 * entering the screen and used once, so a card scrolled back into view does not take the focus again.
 */
class TvFocusReturn internal constructor(private val last: androidx.compose.runtime.MutableState<String?>) {
    private var target: String? = last.value

    /** Focus is going back to one of [keys]: the first title must not take the initial focus. */
    fun pending(keys: List<String>): Boolean = target != null && target in keys

    /** New content (filter, sort): no return, the initial focus applies. */
    fun cancel() {
        target = null
    }

    /** Modifier of the card with [key] (on the focusable card). */
    @Composable
    fun card(key: String): Modifier {
        val requester = remember { FocusRequester() }
        if (key == target) {
            LaunchedEffect(Unit) {
                runCatching { requester.requestFocus() }
                target = null
            }
        }
        return Modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) last.value = key }
    }
}

@Composable
fun rememberTvFocusReturn(): TvFocusReturn {
    val last = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    return remember { TvFocusReturn(last) }
}

/** Frame of a custom dialog for TV (same look for all dialogs): title and content. */
@Composable
fun TvDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: androidx.compose.ui.unit.Dp = 560.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = maxWidth <= 560.dp)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = modifier
                .widthIn(max = maxWidth)
                .border(1.dp, MaterialTheme.colorScheme.borderVariant, MaterialTheme.shapes.large),
        ) {
            Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                content()
            }
        }
    }
}

/** Custom confirmation dialog for TV. */
@Composable
fun TvConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    TvDialogFrame(title, onDismiss) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 8.dp)) {
            val focus = rememberInitialFocus()
            TvButton(stringResource(R.string.action_cancel), onDismiss, Modifier.focusRequester(focus), primary = false)
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.error,
                    focusedContentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(confirmLabel, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/**
 * Side panel from the right over the content (picking a version, subtitles, genre, lists): animated slide-in,
 * title, optional subtitle and rows ([rows]); Back closes it.
 */
@Composable
fun TvSidePanel(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val shown = androidx.compose.runtime.remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
        Box(Modifier.fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(
                visibleState = shown,
                enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .width(520.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 28.dp, vertical = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(8.dp))
                    androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), content = rows)
                }
            }
        }
    }
}

/** Side panel row: gold focus, optional icon on the left and a checkmark on the right. */
@Composable
fun TvPanelRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
) {
    androidx.tv.material3.ListItem(
        selected = selected,
        onClick = onClick,
        headlineContent = { Text(label, maxLines = 3) },
        leadingContent = icon?.let { { Icon(it, null) } },
        trailingContent = if (selected) {
            { Icon(androidx.compose.material.icons.Icons.Rounded.Check, null) }
        } else {
            null
        },
        colors = tvListItemColors(),
        modifier = modifier,
    )
}

/** Choice of a single option in a side panel (focus on the chosen one). */
@Composable
fun <T> TvChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    /** Rows below the options (e.g. Subtitle look in the subtitle menu). */
    extra: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
) = TvSidePanel(title, onDismiss, subtitle) {
    items(options.size) { index ->
        val (value, label) = options[index]
        val isSelected = value == selected
        val focus = if (isSelected || (index == 0 && options.none { it.first == selected })) rememberInitialFocus() else null
        TvPanelRow(label, { onSelect(value) }, if (focus != null) Modifier.focusRequester(focus) else Modifier, selected = isSelected)
    }
    extra?.invoke(this)
}

/** Row colors (lists, side panels): focus like buttons – gold background, dark text. */
@Composable
fun tvListItemColors() = androidx.tv.material3.ListItemDefaults.colors(
    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
    selectedContentColor = MaterialTheme.colorScheme.primary,
    focusedContainerColor = MaterialTheme.colorScheme.primary,
    focusedContentColor = MaterialTheme.colorScheme.onPrimary,
    focusedSelectedContainerColor = MaterialTheme.colorScheme.primary,
    focusedSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
)
