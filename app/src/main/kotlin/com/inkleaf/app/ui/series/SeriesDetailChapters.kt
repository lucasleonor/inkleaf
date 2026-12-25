package com.inkleaf.app.ui.series

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.AnchoredMenuPopup
import com.inkleaf.app.ui.components.FilteredAsyncImage
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.domain.model.Book
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens

@Composable
internal fun ChaptersSectionHeader(
    count: Int,
    gridMode: Boolean,
    onToggleViewMode: () -> Unit,
) {
    val s = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${s.chapters} ($count)",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        // Toggle List ⇄ Tile: shows the Target-Layout-Icon. Immediate Switch (E-Ink).
        IconButton(onClick = onToggleViewMode) {
            Icon(
                if (gridMode) AppIcons.ListView else AppIcons.GridView,
                contentDescription =
                    if (gridMode) s.chapterViewSwitchToList else s.chapterViewSwitchToGrid,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Reading in Percent: 100 if completed, otherwise Reading/Page, 0 if unread. */
private fun readPercent(book: Book): Int {
    if (book.readCompleted) return 100
    val page = book.lastReadPage
    return if (page != null && book.pageCount > 0) (page * 100 / book.pageCount).coerceIn(0, 100) else 0
}

@Composable
internal fun ChapterRow(
    book: Book,
    isSelected: Boolean,
    showBookmark: Boolean,
    isLocal: Boolean,
    isDownloading: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onSetRead: (Boolean) -> Unit,
    onAddToCollection: () -> Unit,
    onShowInfo: () -> Unit,
) {
    val s = LocalStrings.current
    var menuOpen by remember { mutableStateOf(false) }
    var rowPos by remember { mutableStateOf(Offset.Zero) }
    var pressAnchor by remember { mutableStateOf(IntOffset.Zero) }

    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowPos = it.positionInWindow() }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onOpen() },
                    onLongPress = { local ->
                        // Touch in Window → Context opens exact there.
                        pressAnchor = IntOffset((rowPos.x + local.x).toInt(), (rowPos.y + local.y).toInt())
                        menuOpen = true
                    },
                )
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                style = MaterialTheme.typography.bodyMedium,
                // Selection in Listen-Mode further over bold Label (no gray Background more).
                fontWeight = if (isSelected) FontWeight.Bold else null,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val percent = readPercent(book)
            val subtitle = when {
                book.readCompleted -> "${s.statusRead} · $percent%"
                book.lastReadPage != null -> "${s.pagesShort} ${book.lastReadPage}/${book.pageCount} · $percent%"
                else -> "${book.pageCount} ${s.pagesShort} · $percent%"
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Status-/Action-Icons: Bookmark (Reading) · Checkmark (read) · Cloud/Remove.
        // E-Ink: Read becomes as Checkmark-Logo shown, not over Text.
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onShowInfo, modifier = Modifier.size(36.dp)) {
                Icon(
                    AppIcons.Info,
                    contentDescription = s.chapterInfo,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (showBookmark) {
                Icon(
                    AppIcons.Bookmark,
                    contentDescription = s.resumeHere,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            if (book.readCompleted) {
                Icon(
                    AppIcons.Check,
                    contentDescription = s.statusRead,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            when {
                isDownloading -> LoadingIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                isLocal -> IconButton(onClick = onRemoveDownload, modifier = Modifier.size(36.dp)) {
                    Icon(
                        AppIcons.Delete,
                        contentDescription = s.removeDownload,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                else -> IconButton(onClick = onDownload, modifier = Modifier.size(36.dp)) {
                    Icon(
                        AppIcons.Download,
                        contentDescription = s.download,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

    if (menuOpen) {
        EinkActionMenu(
            anchor = pressAnchor,
            onDismiss = { menuOpen = false },
            items = listOf(
                s.markRead to { onSetRead(true) },
                s.markUnread to { onSetRead(false) },
                s.addToCollection to onAddToCollection,
            ),
        )
    }
}

/**
 * Chapter as Tile: own Cover with Status-/Action-Overlays in the Corners.
 * top-right = Bookmark + "read"-Checkmark, bottom-right = Download/Delete.
 * Tap opens the Chapter, Long-Press opens the Read/Unread-Menu (how ChapterRow).
 */
@Composable
internal fun ChapterTile(
    book: Book,
    isSelected: Boolean,
    showBookmark: Boolean,
    isLocal: Boolean,
    isDownloading: Boolean,
    downloadPercent: Int,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onSetRead: (Boolean) -> Unit,
    onAddToCollection: () -> Unit,
    onShowInfo: () -> Unit,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var tilePos by remember { mutableStateOf(Offset.Zero) }
    var pressAnchor by remember { mutableStateOf(IntOffset.Zero) }
    val bookCover = SourceCover(book.sourceId, book.remoteId, isSeries = false)

    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { tilePos = it.positionInWindow() }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onOpen() },
                    onLongPress = { local ->
                        pressAnchor = IntOffset(
                            (tilePos.x + local.x).toInt(),
                            (tilePos.y + local.y).toInt(),
                        )
                        menuOpen = true
                    },
                )
            }
            .padding(4.dp)
            // Selection without gray Fill: dicker black Frame to the whole Tile
            // (Cover + Title below), within the Tile-Marge.
            .then(
                if (isSelected) {
                    Modifier.border(
                        2.5.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(EinkTokens.tileRadius),
                    )
                } else {
                    Modifier
                },
            )
            .padding(if (isSelected) 6.dp else 0.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .border(
                    EinkTokens.hairline,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(EinkTokens.tileRadius),
                )
                .clip(RoundedCornerShape(EinkTokens.tileRadius)),
        ) {
            FilteredAsyncImage(
                model = ImageRequest.Builder(ctx)
                    .data(bookCover)
                    .crossfade(false)
                    .build(),
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // top-right: Info  -  always opens the chapter description (also if none exist).
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                CoverBadge(onClick = onShowInfo) {
                    Icon(
                        AppIcons.Info,
                        contentDescription = s.chapterInfo,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            // top-links: Bookmark + Checkmark (only what applies), vertical stacked.
            Column(
                Modifier.align(Alignment.TopStart).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showBookmark) CoverBadge {
                    Icon(
                        AppIcons.Bookmark,
                        contentDescription = s.resumeHere,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (book.readCompleted) CoverBadge {
                    Icon(
                        AppIcons.Check,
                        contentDescription = s.statusRead,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            // bottom-right: Download / Delete / Lade-Spinner.
            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                when {
                    isDownloading -> CoverBadge {
                        Text(
                            "$downloadPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    isLocal -> CoverBadge(onClick = onRemoveDownload) {
                        Icon(
                            AppIcons.Delete,
                            contentDescription = s.removeDownload,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    else -> CoverBadge(onClick = onDownload) {
                        Icon(
                            AppIcons.Download,
                            contentDescription = s.download,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            // bottom-links: Reading in Percent.
            Box(Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                CoverBadge {
                    Text(
                        "${readPercent(book)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            book.number?.let { "$it · ${book.title}" } ?: book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isSelected) FontWeight.Bold else null,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (menuOpen) {
        EinkActionMenu(
            anchor = pressAnchor,
            onDismiss = { menuOpen = false },
            items = listOf(
                s.markRead to { onSetRead(true) },
                s.markUnread to { onSetRead(false) },
                s.addToCollection to onAddToCollection,
            ),
        )
    }
}

/**
 * Opaque Eck-Chip on the Cover: solid Area + Hairline-Frame, so Icons on
 * each (Kaleido-)Cover high-contrast stay. Optional clickable (Download/Delete).
 */
@Composable
private fun CoverBadge(
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    var chip = Modifier
        .background(MaterialTheme.colorScheme.surface, shape)
        .border(EinkTokens.hairline, MaterialTheme.colorScheme.outlineVariant, shape)
    if (onClick != null) chip = chip.clickable(onClick = onClick)
    // Chip encloses the Icon eng (how the Bookmark-Chip)  -  also clickable, no fixes 36dp.
    Box(chip.padding(4.dp), contentAlignment = Alignment.Center) { content() }
}

/**
 * Slim E-Ink-Context (Long-Press): opens exact am Touch [anchor].
 */
@Composable
private fun EinkActionMenu(
    anchor: IntOffset,
    onDismiss: () -> Unit,
    items: List<Pair<String, () -> Unit>>,
) {
    AnchoredMenuPopup(anchor = anchor, alignEnd = false, onDismiss = onDismiss) {
        items.forEachIndexed { index, (label, action) ->
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { action(); onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            )
            if (index < items.lastIndex) HorizontalDivider()
        }
    }
}
