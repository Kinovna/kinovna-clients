package cz.kinovna.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.DetailViewModel
import cz.kinovna.core.ui.Load
import cz.kinovna.core.ui.inList

/**
 * Add to list (TV): own lists in a side panel, OK adds / removes the title (checkmark),
 * at the end "New list" (with permission) – the title is added to it right away.
 */
@Composable
fun TvAddToListPanel(item: ItemDto, canCreate: Boolean, viewModel: DetailViewModel, onDismiss: () -> Unit) {
    val lists by viewModel.myLists.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.loadMyLists() }

    TvSidePanel(stringResource(R.string.detail_add_to_list), onDismiss) {
        when (val state = lists) {
            Load.Loading -> item { Text(stringResource(R.string.server_checking), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            is Load.Failed -> item { Text(state.message.resolve(context), color = MaterialTheme.colorScheme.error) }
            is Load.Ready -> {
                if (state.value.isEmpty()) {
                    item { Text(stringResource(R.string.lists_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(state.value.size) { index ->
                    val list = state.value[index]
                    val checked = item.inList(list.id.toString())
                    val focus = if (index == 0) rememberInitialFocus() else null
                    TvPanelRow(
                        ItemFormat.listName(context, list),
                        { viewModel.setInList(list.id.toString(), !checked) },
                        if (focus != null) Modifier.focusRequester(focus) else Modifier,
                        selected = checked,
                        icon = Icons.AutoMirrored.Rounded.List,
                    )
                }
            }
        }
        if (canCreate) {
            item {
                val empty = (lists as? Load.Ready)?.value?.isEmpty() == true
                val focus = if (empty) rememberInitialFocus() else null
                TvPanelRow(stringResource(R.string.lists_new), { creating = true }, if (focus != null) Modifier.focusRequester(focus) else Modifier, icon = Icons.Rounded.Add)
            }
        }
    }

    if (creating) {
        TvNameDialog(
            title = stringResource(R.string.lists_new),
            confirmLabel = stringResource(R.string.lists_create),
            onConfirm = { name ->
                creating = false
                viewModel.createListAndAdd(name)
            },
            onDismiss = { creating = false },
        )
    }
}

/** Name entry (new list) on TV: a field with a keyboard after OK and confirm / cancel. */
@Composable
fun TvNameDialog(title: String, confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit, placeholder: String = stringResource(R.string.lists_name)) {
    var name by rememberSaveable { mutableStateOf("") }
    val submit = { name.trim().takeIf { it.isNotEmpty() }?.let(onConfirm) }
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .width(560.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large)
                .padding(32.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                val focus = rememberInitialFocus()
                TvTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = placeholder,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.focusRequester(focus),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton(confirmLabel, { submit() }, enabled = name.isNotBlank(), icon = Icons.Rounded.Add)
                    TvButton(stringResource(R.string.action_cancel), onDismiss, primary = false)
                }
            }
        }
    }
}
