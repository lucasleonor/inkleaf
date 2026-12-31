package com.inkleaf.app.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.inkleaf.app.i18n.Strings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.CollageTile
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.EntityListRow
import com.inkleaf.app.ui.components.FieldCaption
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.TileViewMode
import com.inkleaf.app.ui.components.tileViewModeOf
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Shelf

/**
 * Libraries tab. Three views via the shared [ViewModeToggle] (list · tile · large
 * tile, persisted; default list). The tile mechanics come from the shared [CollageTile],
 * the list row from [EntityListRow] (DRY with the collections). Creation is triggered externally via
 * [showCreateDialog] (FAB in the home top bar); editing per entry.
 */
@Composable
fun GroupsScreen(
    onOpenGroup: (shelfId: Long) -> Unit,
    showCreateDialog: Boolean,
    onDismissCreate: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val state by viewModel.state.collectAsState()
    val options by viewModel.options.collectAsState()
    val covers by viewModel.covers.collectAsState()
    val viewModeStr by viewModel.viewMode.collectAsState()
    val viewMode = tileViewModeOf(viewModeStr, TileViewMode.LIST)
    var editing by remember { mutableStateOf<Shelf?>(null) }

    val dialogOpen = showCreateDialog || editing != null

    LaunchedEffect(dialogOpen) {
        if (dialogOpen) viewModel.loadContainers()
    }
    // Collage covers (first 4 titles per library) only loaded for the tile views.
    LaunchedEffect(state.shelves, viewMode) {
        if (state.shelves.isNotEmpty() && viewMode != TileViewMode.LIST) viewModel.loadCovers()
    }

    if (state.shelves.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(s.noGroupsHint, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
        }
    } else {
        Column(modifier.fillMaxSize()) {
            // View-mode switch lives in the home top bar (rotating button on the right).
            // Opening is source-agnostic: GroupBrowse resolves the shelf sources itself
            // (multi-source, incl. offline/local) — no "active source" needed.
            val openGroup: (Shelf) -> Unit = { shelf -> onOpenGroup(shelf.id) }
            val cols = viewMode.columns
            if (cols == null) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = EinkTokens.screenPadding,
                        end = EinkTokens.screenPadding,
                        top = 4.dp,
                        bottom = LocalContentBottomInset.current + 4.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                ) {
                    items(state.shelves, key = { it.id }) { shelf ->
                        GroupListRow(shelf, s, { openGroup(shelf) }, { editing = shelf }, { viewModel.deleteGroup(shelf.id) })
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier.fillMaxSize().padding(horizontal = EinkTokens.tileGap),
                    contentPadding = PaddingValues(top = 4.dp, bottom = LocalContentBottomInset.current + 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                    verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
                ) {
                    items(state.shelves, key = { it.id }) { shelf ->
                        GroupTile(shelf, covers[shelf.id] ?: emptyList(), { openGroup(shelf) }, { editing = shelf }, { viewModel.deleteGroup(shelf.id) })
                    }
                }
            }
        }
    }

    if (dialogOpen) {
        val dismiss = {
            editing = null
            onDismissCreate()
        }
        LibraryEditDialog(
            existing = editing,
            options = options,
            hasAnyServer = state.serverConfig != null,
            onSave = { id, name, selected, type ->
                viewModel.saveGroup(id, name, selected, type)
                dismiss()
            },
            onDismiss = dismiss,
        )
    }
}

/** Library tile: shared [CollageTile] with type chip (top left) + actions (top right). */
@Composable
private fun GroupTile(
    shelf: Shelf,
    covers: List<SourceCover>,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalStrings.current
    CollageTile(
        covers = covers,
        name = shelf.name,
        onClick = onClick,
        modifier = Modifier.aspectRatio(2f / 3f),
        topStart = { shelf.defaultContentType?.let { TypeChip(labelForContentType(it, s)) } },
        topEnd = { CornerActions(onEdit = onEdit, onDelete = onDelete) },
    )
}

/** Library row (list view): shared [EntityListRow], actions on the right. */
@Composable
private fun GroupListRow(
    shelf: Shelf,
    s: Strings,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    EntityListRow(
        title = shelf.name,
        subtitle = shelf.defaultContentType?.let { labelForContentType(it, s) },
        onClick = onClick,
        trailing = {
            CornerAction(AppIcons.Edit, s.editLibrary, onEdit)
            CornerAction(AppIcons.Delete, s.deleteGroup, onDelete)
        },
    )
}

/** Content-type chip top left on the collage; opaque for contrast over covers. */
@Composable
private fun TypeChip(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * Action corner top right: flat, opaque bar with settings + delete, snug against the
 * tile corner (only inner corner rounded) — E-Ink-flat, hairline border.
 */
@Composable
private fun CornerActions(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val shape = RoundedCornerShape(bottomStart = 10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CornerAction(AppIcons.Edit, s.editLibrary, onEdit)
        CornerAction(AppIcons.Delete, s.deleteGroup, onDelete)
    }
}

/** Single icon button (40 dp) — in the tile corner and reused as a list-row action. */
@Composable
private fun CornerAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(
            icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun optionKey(o: ContainerOption): String = "${o.sourceId}|${o.container?.id ?: ""}"

@Composable
private fun LibraryEditDialog(
    existing: Shelf?,
    options: List<ContainerOption>,
    hasAnyServer: Boolean,
    onSave: (id: Long, name: String, selected: List<ContainerOption>, type: ContentType?) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name ?: "") }
    // Preselection from the ShelfSources of the existing shelf: an option is selected when its
    // source is referenced AND (the container is in its containerIds OR the "whole
    // source" option is selected and containerIds is empty). Options load asynchronously → keyed on `options`.
    val preselected = remember(existing?.id, options) {
        val byId = existing?.sources.orEmpty().associateBy { it.sourceId }
        options.filter { o ->
            val ss = byId[o.sourceId] ?: return@filter false
            if (o.container == null) ss.containerIds.isEmpty() else o.container.id in ss.containerIds
        }.map(::optionKey).toSet()
    }
    val selected = remember(existing?.id, options) {
        mutableStateListOf<String>().apply { addAll(preselected) }
    }
    var selectedType by remember(existing?.id) { mutableStateOf(existing?.defaultContentType) }
    val multiSource = options.map { it.sourceId }.distinct().size > 1

    val typeOptions: List<Pair<ContentType?, String>> = listOf(
        null to s.tagAuto,
        ContentType.MANGA to s.tagManga,
        ContentType.COMIC to s.tagComic,
        ContentType.NOVEL to s.tagNovel,
        ContentType.WEBTOON to s.tagWebtoon,
    )

    EinkModal(
        title = if (existing == null) s.createLibrary else s.editLibrary,
        onDismiss = onDismiss,
        confirmLabel = if (existing == null) s.create else s.save,
        onConfirm = {
            if (name.isNotBlank() && selected.isNotEmpty()) {
                onSave(existing?.id ?: 0L, name, options.filter { optionKey(it) in selected }, selectedType)
            }
        },
        confirmEnabled = name.isNotBlank() && selected.isNotEmpty(),
        dismissLabel = s.cancel,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(s.groupName) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FieldCaption(s.selectLibraries)
        if (options.isEmpty()) {
            Text(
                text = s.noServerHint,
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasAnyServer) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        } else {
            // Multi-select as a ChoiceRow list (checkmark = selected) — no naked Material checkbox.
            // With several sources: one heading per source with containers; a "whole source" row
            // carries the source name itself as the label (no duplicate heading).
            Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                options.groupBy { it.sourceId }.forEach { (_, group) ->
                    if (multiSource && group.any { it.container != null }) {
                        FieldCaption(group.first().sourceName)
                    }
                    group.forEach { option ->
                        val key = optionKey(option)
                        ChoiceRow(
                            label = option.container?.name ?: option.sourceName,
                            selected = key in selected,
                            dense = true,
                            onSelect = {
                                if (key in selected) selected.remove(key) else selected.add(key)
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        // Fallback type: single-select as a ChoiceRow list — five options as segments would be
        // too tight on E-Ink; vertical is consistent with the library list above.
        FieldCaption(s.fallbackType)
        typeOptions.forEach { (type, label) ->
            ChoiceRow(
                label = label,
                selected = selectedType == type,
                dense = true,
                onSelect = { selectedType = type },
            )
        }
    }
}

private fun labelForContentType(type: ContentType, s: Strings) = when (type) {
    ContentType.MANGA -> s.tagManga
    ContentType.COMIC -> s.tagComic
    ContentType.NOVEL -> s.tagNovel
    ContentType.WEBTOON -> s.tagWebtoon
}
