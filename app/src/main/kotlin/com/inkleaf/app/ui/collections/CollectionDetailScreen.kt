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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.AnchoredMenuPopup
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.EinkSearchBar
import com.inkleaf.app.ui.components.FilteredAsyncImage
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.SyncIconButton
import com.inkleaf.app.ui.components.TileTitleBand
import com.inkleaf.ui.slots.DetailScaffoldState
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.app.ui.library.LibraryUiState
import com.inkleaf.app.ui.library.LibraryViewModel
import com.inkleaf.ui.slots.HeaderSearch
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.Series
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * Detail of a collection — framed via the `detail` slot, the header via the `header` slot with
 * its optional search capability (title ↔ search field via magnifier). On the right in the header: "+" (works from
 * the library, series collections only) · Sync · Delete. The works are shown as a cover grid
 * (3 columns) in the body.
 */
@Composable
fun CollectionDetailScreen(
    collectionId: Long,
    onBack: () -> Unit,
    onOpenSeries: (seriesId: String, sourceId: Long) -> Unit,
    viewModel: CollectionsViewModel = hiltViewModel(),
    libraryVm: LibraryViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val collections by viewModel.collections.collectAsState()
    val collection = collections.find { it.id == collectionId }
    val syncLinks by viewModel.syncLinks(collectionId).collectAsState(emptyList())
    val syncing by viewModel.syncing.collectAsState()

    // On open, probe the reachability of the member sources once → offline show only local works.
    LaunchedEffect(collectionId) { viewModel.probeCollectionSources(collectionId) }
    val membersFlow = remember(collectionId) { viewModel.membersFor(collectionId) }
    val membersUi by membersFlow.collectAsState(initial = CollectionMembersUi(emptyList(), emptyOffline = false))

    var searchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var syncAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var showSyncPanel by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    if (collection == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(s.collections) }
        return
    }
    val isSeries = collection.kind == CollectionKind.SERIES
    // Only locally available members when the source(s) are offline (otherwise all); then filter by search.
    val available = membersUi.members
    val members = if (query.isBlank()) available
    else available.filter { it.title.contains(query, ignoreCase = true) }

    LocalResolvedSlots.current.detail(
        DetailScaffoldState(
            title = collection.name,
            onBack = onBack,
            actions = {
                if (isSeries) {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(AppIcons.Plus, contentDescription = s.addWorks, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                SyncIconButton(
                    onClick = { showSyncPanel = true },
                    syncing = syncing,
                    contentDescription = s.collectionSyncNow,
                    modifier = Modifier.onGloballyPositioned {
                        val p = it.positionInWindow()
                        syncAnchor = IntOffset((p.x + it.size.width).toInt(), (p.y + it.size.height).toInt())
                    },
                )
                IconButton(onClick = { showDelete = true }) {
                    Icon(AppIcons.Delete, contentDescription = s.deleteCollection, tint = MaterialTheme.colorScheme.onSurface)
                }
            },
            search = HeaderSearch(
                active = searchActive,
                query = query,
                onQueryChange = { query = it },
                onOpen = { searchActive = true },
                onClose = { searchActive = false; query = "" },
                placeholder = s.searchInCollection(collection.name),
                actionLabel = s.searchAction,
            ),
            content = { padding ->
                if (membersUi.loading) {
                    // Reachability probe still running — loading indicator (E-Ink-safe), no member flash.
                    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                } else if (membersUi.emptyOffline && query.isBlank()) {
                    // Offline and nothing downloaded — a message instead of blank, non-openable tiles.
                    Box(
                        Modifier.fillMaxSize().padding(padding).padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            s.collectionNoLocalWorks,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = EinkTokens.tileGap),
                        contentPadding = PaddingValues(top = EinkTokens.tileGap, bottom = LocalContentBottomInset.current + 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                        verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                    ) {
                        items(members, key = { it.sourceId.toString() + it.remoteId }) { member ->
                            MemberTile(
                                member = member,
                                isSeries = isSeries,
                                onOpen = if (isSeries) ({ onOpenSeries(member.remoteId, member.sourceId) }) else null,
                                onRemove = { viewModel.removeMember(collectionId, member.sourceId, member.remoteId) },
                            )
                        }
                    }
                }
            },
        ),
    )

    // Sync status as a context field directly under the sync icon (outside tap closes = "blur").
    if (showSyncPanel) {
        AnchoredMenuPopup(anchor = syncAnchor, alignEnd = true, onDismiss = { showSyncPanel = false }) {
            Column(Modifier.width(268.dp)) {
                Text(
                    s.collectionSyncInfoTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                if (syncLinks.isEmpty()) {
                    SyncStatusRow(label = s.collectionLocalOnly, status = s.collectionLocalOnly, synced = false)
                } else {
                    syncLinks.forEachIndexed { i, link ->
                        if (i > 0) {
                            Box(Modifier.fillMaxWidth().height(EinkTokens.hairline).background(MaterialTheme.colorScheme.outlineVariant))
                        }
                        SyncStatusRow(
                            label = s.sourceLabel(link.sourceId),
                            status = if (link.dirty) s.collectionPending else s.collectionSynced,
                            synced = !link.dirty,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                EinkOutlinedButton(
                    onClick = { viewModel.syncNow(); showSyncPanel = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.collectionSyncNow)
                }
            }
        }
    }

    if (showAdd && isSeries) {
        AddWorksModal(
            existingKeys = remember(collection.members) { collection.members.map { it.sourceId to it.remoteId }.toSet() },
            libraryVm = libraryVm,
            onConfirm = { picked ->
                viewModel.addMembers(collectionId, picked)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }

    if (showDelete) {
        var serverToo by remember { mutableStateOf(false) }
        AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.deleteCollection,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { showDelete = false }),
            confirmButton = DialogButtonSpec(label = s.deleteCollection, onClick = {
                viewModel.delete(collectionId, serverToo)
                showDelete = false
                onBack()
            }),
            content = {
            Text(collection.name, style = MaterialTheme.typography.bodyLarge)
            ChoiceRow(label = s.deleteCollectionServerToo, selected = serverToo, onSelect = { serverToo = !serverToo })
        },
        ),
    )
    }
}

/** A source row in the sync context field: source on the left, status dot (filled = in sync) + label on the right. */
@Composable
private fun SyncStatusRow(label: String, status: String, synced: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .then(
                    if (synced) Modifier.background(MaterialTheme.colorScheme.onSurface)
                    else Modifier.border(EinkTokens.hairline, MaterialTheme.colorScheme.onSurface, CircleShape),
                ),
        )
        Spacer(Modifier.width(6.dp))
        Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Modal "Add works": the entire library series list, filterable by search. Each cover
 * carries a "+"/✓ overlay on the top right for (de-)selecting; **Save** applies all, **Cancel**
 * discards. Works already contained are pre-marked with ✓.
 */
@Composable
private fun AddWorksModal(
    existingKeys: Set<Pair<Long, String>>,
    libraryVm: LibraryViewModel,
    onConfirm: (List<CollectionMember>) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val libState by libraryVm.state.collectAsState()
    val allSeries = (libState as? LibraryUiState.Content)?.series ?: emptyList()

    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) allSeries
    else allSeries.filter { it.title.contains(query, ignoreCase = true) }

    // Local (staged) selection of the works to add — only "Save" applies it.
    val staged = remember { mutableStateListOf<Series>() }

    AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = "",
            dismissButton = DialogButtonSpec(s.cancel, onClick = onDismiss),
            confirmButton = DialogButtonSpec(label = s.save, onClick = { onConfirm(staged.map { CollectionMember(it.sourceId, it.remoteId, it.title) }) }),
            confirmEnabled = staged.isNotEmpty(),
            content = {
        EinkSearchBar(
            query = query,
            onQueryChange = { query = it },
            onSubmit = {},
            placeholder = s.addWorksHint,
            actionLabel = s.searchAction,
            clearLabel = s.clearSearch,
            onClear = { query = "" },
            modifier = Modifier.fillMaxWidth(),
        )
        // 4-cover grid; FIXED height → the modal opens immediately at full size (no growing,
        // calm on E-Ink). The tiles carry only cover + selection overlay (no title) and keep
        // their frame space even before loading — no size jumps.
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().height(ADD_GRID_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
            verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        ) {
            items(shown, key = { it.sourceId.toString() + it.remoteId }) { series ->
                val isStaged = staged.any { it.sourceId == series.sourceId && it.remoteId == series.remoteId }
                val alreadyIn = (series.sourceId to series.remoteId) in existingKeys
                AddWorkTile(
                    series = series,
                    checked = alreadyIn || isStaged,
                    enabled = !alreadyIn,
                    onToggle = {
                        if (isStaged) staged.removeAll { it.sourceId == series.sourceId && it.remoteId == series.remoteId }
                        else staged.add(series)
                    },
                )
            }
        }
    },
        ),
    )
}

/** Fixed height of the selection grid — the modal immediately has its final size. */
private val ADD_GRID_HEIGHT = 440.dp

/** Cover tile in the "Add works" grid: only cover (frame placeholder) + "+"/✓ overlay. */
@Composable
private fun AddWorkTile(series: Series, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val ctx = LocalContext.current
    val accent = LocalDesignTokens.current.accent
    val onAccent = LocalDesignTokens.current.onAccent
    val request = remember(series.sourceId, series.remoteId) {
        ImageRequest.Builder(ctx).data(SourceCover(series.sourceId, series.remoteId, isSeries = true)).crossfade(false).build()
    }
    Box(
        Modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(6.dp))
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onToggle),
    ) {
        FilteredAsyncImage(
            model = request,
            contentDescription = series.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .then(
                    if (checked) Modifier.background(accent)
                    else Modifier.background(MaterialTheme.colorScheme.surface).border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, CircleShape),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (checked) AppIcons.Check else AppIcons.Plus,
                contentDescription = null,
                tint = if (checked) onAccent else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/**
 * Member as a **cover tile** (2:3): cover (source-agnostic via [SourceCover]), title band
 * at the bottom, remove action on the top right.
 */
@Composable
private fun MemberTile(
    member: CollectionMember,
    isSeries: Boolean,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val request = remember(member, isSeries) {
        ImageRequest.Builder(ctx)
            .data(SourceCover(member.sourceId, member.remoteId, isSeries))
            .crossfade(false).build()
    }
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(8.dp))
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
    ) {
        FilteredAsyncImage(
            model = request,
            contentDescription = member.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        val cornerShape = RoundedCornerShape(bottomStart = 10.dp)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .clip(cornerShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, cornerShape),
        ) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(
                    AppIcons.Delete,
                    contentDescription = s.removeFromCollection,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        TileTitleBand(member.title, Modifier.align(Alignment.BottomStart))
    }
}
