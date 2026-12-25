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
import androidx.hilt.navigation.compose.hiltViewModel
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.CollageTile
import com.inkleaf.app.ui.components.EinkInfoDialog
import com.inkleaf.app.ui.components.EinkModal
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

/**
 * Collections-Tab. Three Views over the **rotating Button in the Home-Top** (List · Tile ·
 * big Tile, persisted; Default big Tile); the "+" (new Collection) lies also top.
 * Tile-Mechanism out [CollageTile], Listen-Row out [EntityListRow]  -  both shared with the
 * Libraries (DRY). Every Entry carries Edit (rename) + Delete and opens the Detail.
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

    // Sync-Info-Dialog on Screen-Level (from List AND Tile shared, instead je Tile duplicated).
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

    // New Collection (from "+" in the Top or Empty-State triggered).
    if (showCreateDialog) {
        key(showCreateDialog) {
            var name by remember { mutableStateOf("") }
            var kind by remember { mutableStateOf(CollectionKind.SERIES) }
            EinkModal(
                title = s.newCollection,
                onDismiss = onDismissCreate,
                confirmLabel = s.create,
                onConfirm = {
                    viewModel.create(name.trim(), kind)
                    onDismissCreate()
                },
                dismissLabel = s.cancel,
                confirmEnabled = name.isNotBlank(),
            ) {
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
            }
        }
    }

    // Rename.
    renaming?.let { collection ->
        key(collection.id) {
            var name by remember { mutableStateOf(collection.name) }
            EinkModal(
                title = s.editLibrary,
                onDismiss = { renaming = null },
                confirmLabel = s.save,
                onConfirm = {
                    viewModel.rename(collection.id, name.trim())
                    renaming = null
                },
                dismissLabel = s.cancel,
                confirmEnabled = name.isNotBlank(),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.collectionName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    // Delete (with optional Server-Delete).
    deleting?.let { collection ->
        key(collection.id) {
            var serverToo by remember { mutableStateOf(false) }
            EinkModal(
                title = s.deleteCollection,
                onDismiss = { deleting = null },
                confirmLabel = s.deleteCollection,
                onConfirm = {
                    viewModel.delete(collection.id, serverToo)
                    deleting = null
                },
                dismissLabel = s.cancel,
            ) {
                Text(collection.name, style = MaterialTheme.typography.bodyLarge)
                ChoiceRow(
                    label = s.deleteCollectionServerToo,
                    selected = serverToo,
                    onSelect = { serverToo = !serverToo },
                )
            }
        }
    }

    // Am Server disappeared Collections: confirm, whether also local deleted are should.
    val vanished by viewModel.vanished.collectAsState()
    if (vanished.isNotEmpty()) {
        EinkModal(
            title = s.collectionVanishedTitle,
            onDismiss = { viewModel.dismissVanished() },
            confirmLabel = s.collectionVanishedDeleteHere,
            onConfirm = { viewModel.confirmVanishedDelete(vanished.map { it.collectionId }) },
            dismissLabel = s.collectionVanishedKeepHere,
        ) {
            Text(s.collectionVanishedBody, style = MaterialTheme.typography.bodyMedium)
            vanished.forEach { v ->
                Text("• ${v.name}", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

    syncInfoFor?.let { collection ->
        val links by viewModel.syncLinks(collection.id).collectAsState(emptyList())
        val hasForbidden = links.any { it.status == SyncStatus.FORBIDDEN }
        EinkInfoDialog(
            title = s.collectionSyncInfoTitle,
            onDismiss = { syncInfoFor = null },
            closeLabel = s.close,
        ) {
            Text(
                if (hasForbidden) s.collectionSyncForbidden else s.collectionSyncUnsupported,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Subtitle a Collection: "N Series" or "N Books". */
@Composable
private fun collectionSubtitle(collection: UserCollection): String {
    val s = LocalStrings.current
    val kindLabel = when (collection.kind) {
        CollectionKind.SERIES -> s.collectionKindSeries
        CollectionKind.BOOK -> s.collectionKindBook
    }
    return "${collection.members.size} $kindLabel"
}

/** First until to four Members-Cover the Collection for the Collage-Tile. */
private fun collectionCovers(collection: UserCollection): List<SourceCover> =
    collection.members.take(4).map {
        SourceCover(it.sourceId, it.remoteId, isSeries = collection.kind == CollectionKind.SERIES)
    }

/** Collection-Row (Listen-View): shared [EntityListRow], right Badge + Edit + Delete. */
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

/** Collection-Tile (Tile-View): shared [CollageTile] + Actions (top right), Badge (top links). */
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

/** Action-Corner (Edit + Delete), to the Tile snug  -  how at the Libraries. */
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

/** Individual-Icon-Button (40 dp)  -  Tile and Listen-Lines-Action. */
@Composable
private fun ActionIcon(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Badge-Chip "Only local": Icon + Label, Hairline-Border, independent Click-Area (opens the
 * Sync-Explanation-Dialog), without the surrounding Click to.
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
