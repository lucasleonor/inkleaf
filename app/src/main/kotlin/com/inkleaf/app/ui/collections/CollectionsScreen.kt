package com.inkleaf.app.ui.collections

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.CollageTile
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.EntityListRow
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.TileViewMode
import com.inkleaf.app.ui.components.tileViewModeOf
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.SyncStatus
import com.inkleaf.domain.model.UserCollection
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * Collections tab. Three views via the **rotating button in the home top bar** (list · tile ·
 * large tile, persisted; default large tile); the "+" (new collection) also sits at the top.
 * Tile mechanics from [CollageTile], list row from [EntityListRow] — both shared with the
 * libraries (DRY). Each entry carries Edit (rename) + Delete and opens the detail view.
 */
@Composable
fun CollectionsScreen(
    onOpenCollection: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onNewCollection: () -> Unit = {},
    showCreateDialog: Boolean = false,
    onDismissCreate: () -> Unit = {},
    viewModel: CollectionsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    LaunchedEffect(Unit) { viewModel.syncOnceOnEnter() }
    val collections by viewModel.collections.collectAsState()
    val localOnly by viewModel.localOnly.collectAsState()
    val viewModeStr by viewModel.viewMode.collectAsState()
    val viewMode = tileViewModeOf(viewModeStr, TileViewMode.LARGE_TILE)

    // Sync info dialog at screen level (shared by list AND tile instead of duplicated per tile).
    var syncInfoFor by remember { mutableStateOf<UserCollection?>(null) }
    var renaming by remember { mutableStateOf<UserCollection?>(null) }
    var deleting by remember { mutableStateOf<UserCollection?>(null) }

    if (collections.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text(
                    s.collectionsEmpty,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
                EinkOutlinedButton(onClick = onNewCollection, modifier = Modifier.fillMaxWidth(0.7f)) {
                    Text(s.newCollection)
                }
            }
        }
    } else {
        val cols = viewMode.columns
        if (cols == null) {
            LazyColumn(
                modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = EinkTokens.screenPadding,
                    end = EinkTokens.screenPadding,
                    top = EinkTokens.screenPadding,
                    bottom = LocalContentBottomInset.current + EinkTokens.screenPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
            ) {
                items(collections, key = { it.id }) { collection ->
                    CollectionRow(
                        collection = collection,
                        isLocalOnly = localOnly[collection.id] == true,
                        onClick = { onOpenCollection(collection.id) },
                        onBadge = { syncInfoFor = collection },
                        onEdit = { renaming = collection },
                        onDelete = { deleting = collection },
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                modifier = modifier.fillMaxSize().padding(horizontal = EinkTokens.tileGap),
                contentPadding = PaddingValues(top = EinkTokens.tileGap, bottom = LocalContentBottomInset.current + 4.dp),
                horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
            ) {
                items(collections, key = { it.id }) { collection ->
                    CollectionGridTile(
                        collection = collection,
                        isLocalOnly = localOnly[collection.id] == true,
                        onClick = { onOpenCollection(collection.id) },
                        onBadge = { syncInfoFor = collection },
                        onEdit = { renaming = collection },
                        onDelete = { deleting = collection },
                    )
                }
            }
        }
    }

    // New collection (triggered by the "+" in the top bar or the empty state).
    if (showCreateDialog) {
        key(showCreateDialog) {
            var name by remember { mutableStateOf("") }
            var kind by remember { mutableStateOf(CollectionKind.SERIES) }
            AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.newCollection,
            dismissButton = DialogButtonSpec(s.cancel, onClick = onDismissCreate),
            confirmButton = DialogButtonSpec(label = s.create, onClick = {
                    viewModel.create(name.trim(), kind)
                    onDismissCreate()
                }),
            confirmEnabled = name.isNotBlank(),
            content = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.collectionName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ChoiceRow(
                    label = s.collectionKindSeries,
                    selected = kind == CollectionKind.SERIES,
                    onSelect = { kind = CollectionKind.SERIES },
                )
                ChoiceRow(
                    label = s.collectionKindBook,
                    selected = kind == CollectionKind.BOOK,
                    onSelect = { kind = CollectionKind.BOOK },
                )
            },
        ),
    )
        }
    }

    // Rename.
    renaming?.let { collection ->
        key(collection.id) {
            var name by remember { mutableStateOf(collection.name) }
            AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.editLibrary,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { renaming = null }),
            confirmButton = DialogButtonSpec(label = s.save, onClick = {
                    viewModel.rename(collection.id, name.trim())
                    renaming = null
                }),
            confirmEnabled = name.isNotBlank(),
            content = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.collectionName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ),
    )
        }
    }

    // Delete (with optional server-side deletion).
    deleting?.let { collection ->
        key(collection.id) {
            var serverToo by remember { mutableStateOf(false) }
            AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.deleteCollection,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { deleting = null }),
            confirmButton = DialogButtonSpec(label = s.deleteCollection, onClick = {
                    viewModel.delete(collection.id, serverToo)
                    deleting = null
                }),
            content = {
                Text(collection.name, style = MaterialTheme.typography.bodyLarge)
                ChoiceRow(
                    label = s.deleteCollectionServerToo,
                    selected = serverToo,
                    onSelect = { serverToo = !serverToo },
                )
            },
        ),
    )
        }
    }

    // Collections that vanished on the server: confirm whether they should also be deleted locally.
    val vanished by viewModel.vanished.collectAsState()
    if (vanished.isNotEmpty()) {
        AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.collectionVanishedTitle,
            dismissButton = DialogButtonSpec(s.collectionVanishedKeepHere, onClick = { viewModel.dismissVanished() }),
            confirmButton = DialogButtonSpec(label = s.collectionVanishedDeleteHere, onClick = { viewModel.confirmVanishedDelete(vanished.map { it.collectionId }) }),
            content = {
            Text(s.collectionVanishedBody, style = MaterialTheme.typography.bodyMedium)
            vanished.forEach { v ->
                Text("• ${v.name}", style = MaterialTheme.typography.bodyLarge)
            }
        },
        ),
    )
    }

    syncInfoFor?.let { collection ->
        val links by viewModel.syncLinks(collection.id).collectAsState(emptyList())
        val hasForbidden = links.any { it.status == SyncStatus.FORBIDDEN }
        AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.collectionSyncInfoTitle,
            button = DialogButtonSpec(s.close, onClick = { syncInfoFor = null }),
            headerAction = {
                IconButton(onClick = { syncInfoFor = null }) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
            Text(
                if (hasForbidden) s.collectionSyncForbidden else s.collectionSyncUnsupported,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        ),
    )
    }
}

/** Subtitle of a collection: "N series" or "N books". */
@Composable
private fun collectionSubtitle(collection: UserCollection): String {
    val s = LocalStrings.current
    val kindLabel = when (collection.kind) {
        CollectionKind.SERIES -> s.collectionKindSeries
        CollectionKind.BOOK -> s.collectionKindBook
    }
    return "${collection.members.size} $kindLabel"
}

/** First up to four member covers of the collection for the collage tile. */
private fun collectionCovers(collection: UserCollection): List<SourceCover> =
    collection.members.take(4).map {
        SourceCover(it.sourceId, it.remoteId, isSeries = collection.kind == CollectionKind.SERIES)
    }

/** Collection row (list view): shared [EntityListRow], on the right badge + Edit + Delete. */
@Composable
private fun CollectionRow(
    collection: UserCollection,
    isLocalOnly: Boolean,
    onClick: () -> Unit,
    onBadge: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalStrings.current
    EntityListRow(
        title = collection.name,
        subtitle = collectionSubtitle(collection),
        onClick = onClick,
        trailing = {
            if (isLocalOnly) {
                LocalOnlyBadge(onClick = onBadge)
                Spacer(Modifier.width(4.dp))
            }
            ActionIcon(AppIcons.Edit, s.editLibrary, onEdit)
            ActionIcon(AppIcons.Delete, s.deleteCollection, onDelete)
        },
    )
}

/** Collection tile (tile view): shared [CollageTile] + actions (top right), badge (top left). */
@Composable
private fun CollectionGridTile(
    collection: UserCollection,
    isLocalOnly: Boolean,
    onClick: () -> Unit,
    onBadge: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalStrings.current
    CollageTile(
        covers = collectionCovers(collection),
        name = collection.name,
        onClick = onClick,
        modifier = Modifier.aspectRatio(2f / 3f),
        topStart = { if (isLocalOnly) LocalOnlyBadge(onClick = onBadge) },
        topEnd = { CollectionCornerActions(onEdit = onEdit, onDelete = onDelete, s = s) },
    )
}

/** Action corner (Edit + Delete), snug against the tile corner — like with the libraries. */
@Composable
private fun CollectionCornerActions(onEdit: () -> Unit, onDelete: () -> Unit, s: com.inkleaf.app.i18n.Strings) {
    val shape = RoundedCornerShape(bottomStart = 10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionIcon(AppIcons.Edit, s.editLibrary, onEdit)
        ActionIcon(AppIcons.Delete, s.deleteCollection, onDelete)
    }
}

/** Single icon button (40 dp) — tile corner and list-row action. */
@Composable
private fun ActionIcon(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Badge chip "Local only": icon + label, hairline border, own click area (opens the
 * sync explanation dialog) without triggering the surrounding click.
 */
@Composable
private fun LocalOnlyBadge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val chipShape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, chipShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AppIcons.Local,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = s.collectionLocalOnly,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
