package cz.kinovna.mobile.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.ItemActionDto
import cz.kinovna.api.model.ItemDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.ui.DetailViewModel
import cz.kinovna.core.ui.Load
import cz.kinovna.core.ui.inList
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Frame of a custom dialog (same look for all app dialogs). */
@Composable
fun KinovnaDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraLarge),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { content() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(if (onConfirm == null) R.string.action_close else R.string.action_cancel))
                    }
                    if (onConfirm != null && confirmLabel != null) {
                        Spacer(Modifier.size(8.dp))
                        Button(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmLabel, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

/** Dialog with a name and description (new list, list edit). */
@Composable
fun NameDialog(
    title: String,
    confirmLabel: String,
    initialName: String = "",
    initialDescription: String = "",
    onConfirm: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    KinovnaDialogFrame(title, onDismiss, confirmLabel, confirmEnabled = name.isNotBlank(), onConfirm = { onConfirm(name.trim(), description.trim()) }) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.lists_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.lists_description)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
    }
}

/** "Add to list": checking own lists, or a new list. */
@Composable
fun AddToListDialog(item: ItemDto, canCreate: Boolean, viewModel: DetailViewModel, onDismiss: () -> Unit) {
    val lists by viewModel.myLists.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.loadMyLists() }
    KinovnaDialogFrame(stringResource(R.string.detail_add_to_list), onDismiss) {
        when (val state = lists) {
            Load.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            is Load.Failed -> ErrorMessage(state.message.text())
            is Load.Ready -> {
                if (state.value.isEmpty()) CenteredText(stringResource(R.string.lists_none))
                state.value.forEach { list ->
                    val checked = item.inList(list.id.toString())
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setInList(list.id.toString(), !checked) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { viewModel.setInList(list.id.toString(), it) })
                        Text(ItemFormat.listName(LocalContext.current, list))
                    }
                }
            }
        }
        if (canCreate) {
            TextButton(onClick = { creating = true }) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.lists_new))
            }
        }
    }
    if (creating) {
        NameDialog(
            title = stringResource(R.string.lists_new),
            confirmLabel = stringResource(R.string.lists_create),
            onConfirm = { name, _ ->
                creating = false
                viewModel.createListAndAdd(name)
            },
            onDismiss = { creating = false },
        )
    }
}

/**
 * Plugin action form from a JSON schema (`input_schema`): text, number and boolean fields.
 * More complex schemas (nested objects) are entered on the web.
 */
@Composable
fun ActionInputDialog(action: ItemActionDto, onSubmit: (JsonObject) -> Unit, onDismiss: () -> Unit) {
    val properties = remember(action) {
        action.inputSchema?.get("properties")?.let { runCatching { it.jsonObject }.getOrNull() }.orEmpty()
    }
    val required = remember(action) {
        (action.inputSchema?.get("required") as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    }
    // Default values from the schema are prefilled.
    val values = remember(action) {
        mutableStateMapOf<String, String>().apply {
            properties.forEach { (key, schema) ->
                val default = (schema as? JsonObject)?.get("default") as? JsonPrimitive
                if (default != null && default.booleanOrNull == null) default.contentOrNull?.let { put(key, it) }
            }
        }
    }
    val flags = remember(action) { mutableStateMapOf<String, Boolean>() }
    val complete = required.all { key -> !values[key].isNullOrBlank() || flags.containsKey(key) }
    KinovnaDialogFrame(
        action.label,
        onDismiss,
        confirmLabel = action.label,
        confirmEnabled = complete,
        onConfirm = {
            val body = buildMap<String, kotlinx.serialization.json.JsonElement> {
                properties.forEach { (key, schema) ->
                    val type = schema.jsonObject["type"]?.jsonPrimitive?.contentOrNull
                    when (type) {
                        "boolean" -> put(key, JsonPrimitive(flags[key] ?: defaultFlag(schema)))
                        "integer" -> values[key]?.toLongOrNull()?.let { put(key, JsonPrimitive(it)) }
                        "number" -> values[key]?.toDoubleOrNull()?.let { put(key, JsonPrimitive(it)) }
                        else -> values[key]?.takeIf { it.isNotBlank() }?.let { put(key, JsonPrimitive(it)) }
                    }
                }
            }
            onSubmit(JsonObject(body))
        },
    ) {
        properties.forEach { (key, schema) ->
            val obj = schema.jsonObject
            val label = obj["title"]?.jsonPrimitive?.contentOrNull ?: key
            val hint = obj["description"]?.jsonPrimitive?.contentOrNull
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "boolean" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Switch(checked = flags[key] ?: defaultFlag(schema), onCheckedChange = { flags[key] = it })
                }
                else -> OutlinedTextField(
                    value = values[key].orEmpty(),
                    onValueChange = { values[key] = it },
                    label = { Text(label) },
                    supportingText = hint?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (obj["type"]?.jsonPrimitive?.contentOrNull in listOf("integer", "number")) KeyboardType.Number else KeyboardType.Text,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun defaultFlag(schema: kotlinx.serialization.json.JsonElement): Boolean =
    runCatching { schema.jsonObject["default"]?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: false

/**
 * Version picker in a bottom sheet: "Automatic" and version cards (name, External link label,
 * quality, size). [selected] `null` = automatic.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun VersionPickerSheet(
    versions: List<cz.kinovna.api.model.VersionDto>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.detail_version), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            VersionOption(
                selected = selected == null,
                title = stringResource(R.string.detail_version_auto),
                subtitle = stringResource(R.string.detail_version_auto_hint),
                onClick = { onSelect(null) },
            )
            versions.forEach { version ->
                VersionOption(
                    selected = selected == version.id.toString(),
                    title = ItemFormat.versionTitle(context, version),
                    subtitle = ItemFormat.versionDetails(version).ifEmpty { null },
                    remote = version.remote,
                    badges = ItemFormat.versionBadges(version),
                    onClick = { onSelect(version.id.toString()) },
                )
            }
        }
    }
}

@Composable
private fun VersionOption(
    selected: Boolean,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    remote: Boolean = false,
    badges: List<String> = emptyList(),
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier
            .fillMaxWidth()
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (remote) Tag(stringResource(R.string.detail_remote), accent = true)
            }
            TagRow(badges)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
