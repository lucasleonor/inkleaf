package com.komgareader.app.ui.series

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
import com.komgareader.app.data.coil.SourceCover
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.AnchoredMenuPopup
import com.komgareader.app.ui.components.FilteredAsyncImage
import com.komgareader.app.ui.components.LoadingIndicator
import com.komgareader.domain.model.Book
import com.komgareader.ui.icons.AppIcons
import com.komgareader.ui.theme.EinkTokens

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
        // Toggle Liste ⇄ Kachel: zeigt das Ziel-Layout-Icon. Sofortiger Wechsel (E-Ink).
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

/** Lesefortschritt in Prozent: 100 wenn abgeschlossen, sonst Leseposition/Seitenzahl, 0 wenn ungelesen. */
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
                        // Druckpunkt in Fensterkoordinaten → Kontextmenü öffnet genau dort.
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
                // Auswahl im Listen-Modus weiter über fettes Label (kein grauer Hintergrund mehr).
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
        // Status-/Aktions-Icons: Lesezeichen (Leseposition) · Häkchen (gelesen) · Cloud/Entfernen.
        // E-Ink: Gelesen wird als Häkchen-Logo gezeigt, nicht über Textfarbe.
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
 * Kapitel als Kachel: eigenes Cover mit Status-/Aktions-Overlays in den Ecken.
 * oben-rechts = Lesezeichen + „gelesen"-Häkchen, unten-rechts = Download/Löschen.
 * Tap öffnet das Kapitel, Long-Press öffnet das Gelesen/Ungelesen-Menü (wie ChapterRow).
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
            // Auswahl ohne graue Füllung: dicker schwarzer Rahmen um die ganze Kachel
            // (Cover + Titel darunter), innerhalb der Kachel-Marge.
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
            // oben-rechts: Info — öffnet immer die Kapitel-Beschreibung (auch wenn keine da ist).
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
            // oben-links: Lesezeichen + Häkchen (nur was zutrifft), vertikal gestapelt.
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
            // unten-rechts: Download / Löschen / Lade-Spinner.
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
            // unten-links: Lesefortschritt in Prozent.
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
 * Opaker Eck-Chip auf dem Cover: solide Fläche + Hairline-Rahmen, damit Icons auf
 * jedem (Kaleido-)Cover kontraststark bleiben. Optional klickbar (Download/Löschen).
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
    // Chip umschließt das Icon eng (wie der Lesezeichen-Chip) — auch klickbar, kein fixes 36dp.
    Box(chip.padding(4.dp), contentAlignment = Alignment.Center) { content() }
}

/**
 * Schlankes E-Ink-Kontextmenü (Long-Press): öffnet genau am Druckpunkt [anchor].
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
