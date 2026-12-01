package cz.kinovna.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.api.model.ItemSummaryDto
import cz.kinovna.api.model.ListDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.ItemFormat
import cz.kinovna.core.content.ListsRepository
import cz.kinovna.core.session.Permissions
import cz.kinovna.core.ui.ListDetailViewModel
import cz.kinovna.core.ui.ListsViewModel
import cz.kinovna.core.ui.Load
import cz.kinovna.core.ui.ShareState

/** Lists overview: favorites, Want to watch, own and shared by others. */
@Composable
fun ListsScreen(
    permissions: List<String>,
    onOpenList: (String) -> Unit,
    snackbar: SnackbarHostState,
    viewModel: ListsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    MessagesEffect(viewModel.messages, snackbar)
    Box(Modifier.fillMaxSize()) {
        LoadContent(state, onRetry = { viewModel.refresh() }) { overview ->
            LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { ListSectionTitle(stringResource(R.string.lists_title)) }
                items(overview.own, key = { it.id.toString() }) { list -> ListRow(list) { onOpenList(list.id.toString()) } }
                if (overview.own.none { it.kind == ListsRepository.CUSTOM }) {
                    item { CenteredText(stringResource(R.string.lists_none), Modifier.padding(vertical = 8.dp)) }
                }
                if (overview.shared.isNotEmpty()) {
                    item { ListSectionTitle(stringResource(R.string.lists_shared), Modifier.padding(top = 16.dp)) }
                    items(overview.shared, key = { it.id.toString() }) { list -> ListRow(list) { onOpenList(list.id.toString()) } }
                }
            }
        }
        if (Permissions.LISTS_CREATE in permissions) {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(stringResource(R.string.lists_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            )
        }
    }
    if (creating) {
        NameDialog(
            title = stringResource(R.string.lists_new),
            confirmLabel = stringResource(R.string.lists_create),
            onConfirm = { name, description ->
                creating = false
                viewModel.create(name, description)
            },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun ListSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(bottom = 4.dp))
}

private fun listIcon(list: ListDto): ImageVector = when (list.kind) {
    ListsRepository.FAVORITES -> Icons.Rounded.Favorite
    ListsRepository.WATCHLIST -> Icons.Rounded.Bookmark
    else -> if (list.shareCount > 0 || list.visibility != ListDetailViewModel.VISIBILITY_PRIVATE) Icons.Rounded.People else Icons.AutoMirrored.Rounded.List
}

@Composable
private fun ListRow(list: ListDto, onClick: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(listIcon(list), null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(ItemFormat.listName(context, list), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(
                pluralStringResource(R.plurals.list_items, list.itemCount.toInt(), list.itemCount.toInt()),
                if (!list.own) stringResource(R.string.lists_by, list.owner) else null,
                if (list.visibility != ListDetailViewModel.VISIBILITY_PRIVATE) stringResource(R.string.lists_shared_badge) else null,
            ).joinToString(" · ")
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** List detail: items, sorting, removal; the owner may rename, share and delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListDetailScreen(
    permissions: List<String>,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    snackbar: SnackbarHostState,
    viewModel: ListDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val share by viewModel.share.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    var menu by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    MessagesEffect(viewModel.messages, snackbar)
    LaunchedEffect(deleted) { if (deleted) onBack() }

    val detail = state.valueOrNull
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(detail?.list?.let { ItemFormat.listName(context, it) }.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) }
            },
            actions = {
                val list = detail?.list
                if (list != null && list.own && list.kind == ListsRepository.CUSTOM) {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.action_more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.lists_edit)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = {
                            menu = false
                            editing = true
                        })
                        if (Permissions.LISTS_SHARE in permissions) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.lists_share)) }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = {
                                menu = false
                                viewModel.openSharing()
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.lists_delete)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = {
                            menu = false
                            confirmDelete = true
                        })
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        LoadContent(state, onRetry = { viewModel.refresh() }) { content ->
            if (content.items.isEmpty()) {
                EmptyState(Icons.AutoMirrored.Rounded.List, stringResource(R.string.lists_empty))
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (content.list.description.isNotBlank()) {
                        item { Text(content.list.description, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(content.items, key = { it.id.toString() }) { item ->
                        val index = content.items.indexOf(item)
                        ListItemRow(
                            item = item,
                            canEdit = content.list.canEdit,
                            canMoveUp = index > 0,
                            canMoveDown = index < content.items.lastIndex,
                            onOpen = { onOpenItem(item.id.toString()) },
                            onMove = { viewModel.move(item.id.toString(), it) },
                            onRemove = { viewModel.removeItem(item.id.toString()) },
                        )
                    }
                }
            }
        }
    }

    if (editing && detail != null) {
        NameDialog(
            title = stringResource(R.string.lists_edit),
            confirmLabel = stringResource(R.string.action_save),
            initialName = detail.list.name,
            initialDescription = detail.list.description,
            onConfirm = { name, description ->
                editing = false
                viewModel.rename(name, description)
            },
            onDismiss = { editing = false },
        )
    }
    if (confirmDelete && detail != null) {
        KinovnaDialog(
            title = stringResource(R.string.lists_delete),
            text = stringResource(R.string.lists_delete_confirm, detail.list.name),
            confirmLabel = stringResource(R.string.action_delete),
            icon = Icons.Rounded.Delete,
            destructive = true,
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    share?.let { ShareDialog(it, viewModel) }
}

@Composable
private fun ListItemRow(
    item: ItemSummaryDto,
    canEdit: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val text = ItemFormat.card(LocalContext.current, item)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(56.dp)
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.small),
        ) {
            KinovnaImage(item.images.poster, ImageUrls.POSTER_PHONE, Modifier.fillMaxSize().lockedBlur(item.locked))
            if (item.locked) LockOverlay(compact = true)
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(text.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (canEdit) {
            IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.lists_move_up)) }
            IconButton(onClick = { onMove(1) }, enabled = canMoveDown) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.lists_move_down)) }
            IconButton(onClick = onRemove) { Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.lists_remove_item)) }
        }
    }
}

/** List sharing: all users (private / read / edit) and individual users. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareDialog(load: Load<ShareState>, viewModel: ListDetailViewModel) {
    val ready = (load as? Load.Ready)?.value
    KinovnaDialogFrame(
        title = stringResource(R.string.lists_share),
        onDismiss = viewModel::closeSharing,
        confirmLabel = stringResource(R.string.action_save),
        confirmEnabled = ready != null && !ready.saving,
        onConfirm = viewModel::saveSharing,
    ) {
        when (load) {
            Load.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            is Load.Failed -> ErrorMessage(load.message.text())
            is Load.Ready -> {
                val share = load.value
                Text(stringResource(R.string.lists_share_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AccessRow(
                    stringResource(R.string.lists_share_everyone),
                    when (share.everyone) {
                        ListDetailViewModel.VISIBILITY_SHARED -> false
                        ListDetailViewModel.VISIBILITY_SHARED_EDIT -> true
                        else -> null
                    },
                ) { access ->
                    viewModel.setEveryone(
                        when (access) {
                            null -> ListDetailViewModel.VISIBILITY_PRIVATE
                            false -> ListDetailViewModel.VISIBILITY_SHARED
                            true -> ListDetailViewModel.VISIBILITY_SHARED_EDIT
                        },
                    )
                }
                if (share.users.isEmpty()) CenteredText(stringResource(R.string.lists_no_users))
                share.users.forEach { user ->
                    val id = user.id.toString()
                    AccessRow(user.username, share.access[id]) { viewModel.setAccess(id, it) }
                }
            }
        }
    }
}

/** Access: `null` = do not share, `false` = view, `true` = edit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccessRow(label: String, access: Boolean?, onChange: (Boolean?) -> Unit) {
    val options = listOf<Pair<Boolean?, Int>>(
        null to R.string.lists_access_none,
        false to R.string.lists_access_view,
        true to R.string.lists_access_edit,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, text) ->
                SegmentedButton(
                    selected = access == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    icon = {},
                ) { Text(stringResource(text), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            }
        }
    }
}
