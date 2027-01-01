package com.inkleaf.app.ui.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.inkleaf.ui.icons.AppIcons
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import com.inkleaf.app.ui.common.UiErrorText
import com.inkleaf.app.ui.common.snackbar
import com.inkleaf.app.ui.components.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.inkleaf.app.ui.components.LocalOnHome
import com.inkleaf.ui.slots.DetailScaffoldState
import com.inkleaf.ui.slots.LocalResolvedSlots
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.inkleaf.app.ui.collections.AddToCollectionSheet
import com.inkleaf.app.ui.collections.CollectionsViewModel
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.app.ui.components.AnchoredMenuPopup
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.source.SourceId
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesDetailScreen(
    onBack: () -> Unit,
    onOpenBook: (bookId: String, sourceId: Long, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String, contentType: String?) -> Unit,
    viewModel: SeriesDetailViewModel = hiltViewModel(),
    collectionsVm: CollectionsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val state by viewModel.state.collectAsState()
    // For the bookmark-active state: does the series belong to any collection?
    val collections by collectionsVm.collections.collectAsState()
    val inLibrary by viewModel.inLibrary.collectAsState()
    val localIds by viewModel.localBookIds.collectAsState()
    val downloadingIds by viewModel.downloadingIds.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val downloadPercents by viewModel.bookDownloadPercent.collectAsState()
    val cancelling by viewModel.cancelling.collectAsState()
    val chapterViewMode by viewModel.chapterViewMode.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var typeMenuOpen by remember { mutableStateOf(false) }
    var burgerAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var showAddToCollection by remember { mutableStateOf(false) }
    // Removing a LOCAL work deletes the REAL file on the device → confirm via warning modal first.
    var pendingLocalDelete by remember { mutableStateOf<LocalDelete?>(null) }
    // Tap-to-read on a non-EPUB book that needs a type decision (unknown type, or NOVEL on an
    // image file): ask first on this screen — the pick is persisted as the series override,
    // so the popup fires only once per series.
    var pendingTypePrompt by remember { mutableStateOf<Pair<Book, TypePromptKind>?>(null) }
    val contentState = state as? SeriesDetailUiState.Content
    val openBook: (bookId: String, sourceId: Long, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String, contentType: String?) -> Unit =
        { bookId, bookSourceId, pageCount, format, forceStream, viewerMode, contentType ->
            val book = contentState?.books?.firstOrNull { it.remoteId == bookId }
            val prompt = book?.let { typePromptFor(format, contentType)?.let { kind -> it to kind } }
            if (prompt != null) {
                pendingTypePrompt = prompt
            } else {
                onOpenBook(bookId, bookSourceId, pageCount, format, forceStream, viewerMode, contentType)
            }
        }

    // Show error events as a snackbar
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SeriesDetailEvent.DownloadError -> snackbarHostState.showSnackbar(event.error.snackbar(s))
                SeriesDetailEvent.DownloadCancelled -> snackbarHostState.showSnackbar(s.downloadCancelled)
            }
        }
    }

    val title = when (val c = state) {
        is SeriesDetailUiState.Content -> c.seriesTitle
        else -> "Series"
    }
    // Detail scaffold via the slot seam (replaceable by UI packs): scaffold + header + snackbar +
    // body. Header actions (RowScope): collections bookmark + "Go to library" (jumps via
    // LocalOnHome to the graph root, from any detail screen). Back navigation is carried by onBack.
    LocalResolvedSlots.current.detail(
        DetailScaffoldState(
            title = title,
            onBack = onBack,
            actions = {
                IconButton(onClick = { viewModel.toggleLibrary() }) {
                    Icon(
                        if (inLibrary) AppIcons.Library else AppIcons.Plus,
                        contentDescription = if (inLibrary) s.removeFromLibrary else s.addToLibrary,
                    )
                }
                (state as? SeriesDetailUiState.Content)?.let { c ->
                    val seriesSourceId = c.books.firstOrNull()?.sourceId
                    val inAnyCollection = seriesSourceId != null && collections.any { col ->
                        col.kind == CollectionKind.SERIES &&
                            col.members.any { it.sourceId == seriesSourceId && it.remoteId == c.seriesRemoteId }
                    }
                    IconButton(onClick = { showAddToCollection = true }) {
                        Icon(
                            if (inAnyCollection) AppIcons.BookmarkFilled else AppIcons.Bookmark,
                            contentDescription = s.addToCollection,
                        )
                    }
                }
                val onHome = LocalOnHome.current
                IconButton(onClick = onHome) {
                    Icon(AppIcons.Home, contentDescription = s.readerHome)
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            content = { padding ->
                when (val current = state) {
                    is SeriesDetailUiState.Loading -> {
                        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                    }
                    is SeriesDetailUiState.NoServer -> {
                        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                            Text("No server connected.")
                        }
                    }
                    is SeriesDetailUiState.Error -> {
                        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                            UiErrorText(current.error)
                        }
                    }
                    is SeriesDetailUiState.Content -> {
                        SeriesDetailContent(
                            books = current.books,
                            seriesTitle = current.seriesTitle,
                            seriesRemoteId = current.seriesRemoteId,
                            seriesSummary = current.seriesSummary,
                            seriesStatus = current.seriesStatus,
                            seriesGenres = current.seriesGenres,
                            contentType = current.effectiveContentType,
                            autoContentType = current.autoContentType,
                            viewerModes = current.viewerModes,
                            localIds = localIds,
                            downloadingIds = downloadingIds,
                            downloadPercents = downloadPercents,
                            downloadProgress = downloadProgress,
                            cancelling = cancelling,
                            onOpenBook = openBook,
                            onOpenChapter = viewModel::onOpenChapter,
                            onDownload = viewModel::download,
                            onRemoveDownload = { id ->
                                if (current.books.firstOrNull()?.sourceId == SourceId.LOCAL) {
                                    pendingLocalDelete = LocalDelete.One(id)
                                } else {
                                    viewModel.removeDownload(id)
                                }
                            },
                            onDownloadAll = { viewModel.downloadAll(current.books) },
                            onCancelDownload = viewModel::cancelDownloadAll,
                            onRemoveAll = {
                                if (current.books.firstOrNull()?.sourceId == SourceId.LOCAL) {
                                    pendingLocalDelete = LocalDelete.All
                                } else {
                                    viewModel.removeAll(current.books)
                                }
                            },
                            onSetRead = viewModel::setRead,
                            onOpenTypeMenu = { typeMenuOpen = true },
                            onTypeMenuAnchor = { burgerAnchor = it },
                            gridMode = chapterViewMode == "GRID",
                            onToggleViewMode = {
                                viewModel.setChapterViewMode(if (chapterViewMode == "GRID") "LIST" else "GRID")
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding),
                        )
                    }
                }
            },
        ),
    )

    val content = state as? SeriesDetailUiState.Content
    if (typeMenuOpen && content != null) {
        TypeMenu(
            anchor = burgerAnchor,
            current = content.manualContentType,
            onPick = { type ->
                viewModel.setType(type)
                typeMenuOpen = false
            },
            onDismiss = { typeMenuOpen = false },
        )
    }

    // Unknown/invalid series type on a non-EPUB book: ask once, persist the pick as the
    // series override, then open the reader with the chosen type.
    pendingTypePrompt?.let { (book, kind) ->
        TypePromptDialog(
            kind = kind,
            format = book.format.name,
            onSelect = { type ->
                viewModel.setType(type)
                pendingTypePrompt = null
                onOpenBook(
                    book.remoteId, book.sourceId, book.pageCount, book.format.name, false,
                    content?.viewerModes?.get(book.remoteId) ?: "PAGED",
                    type.name,
                )
            },
            onDismiss = { pendingTypePrompt = null },
        )
    }

    // Add the series to a (series) collection — the series' sourceId taken from its books.
    val seriesSourceId = content?.books?.firstOrNull()?.sourceId
    if (showAddToCollection && content != null && seriesSourceId != null) {
        AddToCollectionSheet(
            kind = CollectionKind.SERIES,
            member = CollectionMember(seriesSourceId, content.seriesRemoteId, content.seriesTitle),
            onDismiss = { showAddToCollection = false },
        )
    }

    // Warning before deleting LOCAL files: unlike a server download, this is the real
    // file in the device folder — it is removed irreversibly (no recycle bin).
    pendingLocalDelete?.let { target ->
        AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.deleteLocalFileTitle,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { pendingLocalDelete = null }),
            confirmButton = DialogButtonSpec(label = s.deleteLocalFileConfirm, onClick = {
                when (target) {
                    is LocalDelete.One -> viewModel.removeDownload(target.bookRemoteId)
                    LocalDelete.All -> (state as? SeriesDetailUiState.Content)?.let { viewModel.removeAll(it.books) }
                }
                pendingLocalDelete = null
            }),
            content = {
            Text(s.deleteLocalFileWarning)
        },
        ),
    )
    }
}

/** Target of a confirmation-required deletion of local files (one work or the whole series). */
private sealed interface LocalDelete {
    data class One(val bookRemoteId: String) : LocalDelete
    data object All : LocalDelete
}

@Composable
private fun SeriesDetailContent(
    books: List<Book>,
    seriesTitle: String,
    seriesRemoteId: String,
    seriesSummary: String?,
    seriesStatus: String?,
    seriesGenres: List<String>,
    contentType: ContentType?,
    autoContentType: ContentType?,
    viewerModes: Map<String, String>,
    localIds: Set<String>,
    downloadingIds: Set<String>,
    downloadPercents: Map<String, Int>,
    downloadProgress: DownloadProgress?,
    cancelling: Boolean,
    onOpenBook: (bookId: String, sourceId: Long, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String, contentType: String?) -> Unit,
    onOpenChapter: (Book) -> Unit,
    onDownload: (Book) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onDownloadAll: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemoveAll: () -> Unit,
    onSetRead: (Book, Boolean) -> Unit,
    onOpenTypeMenu: () -> Unit,
    onTypeMenuAnchor: (IntOffset) -> Unit,
    gridMode: Boolean,
    onToggleViewMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // "Continue reading": first chapter not yet completed (current or next
    // unread); if all are read, the first one. So "Read" opens the right chapter.
    val continueBookId = books.firstOrNull { !it.readCompleted }?.remoteId ?: books.firstOrNull()?.remoteId
    var selectedBook by rememberSaveable(books) { mutableStateOf(continueBookId) }

    val currentBook = books.firstOrNull { it.remoteId == selectedBook } ?: books.firstOrNull()
    // Exactly ONE bookmark: the furthest-read chapter (last with a reading position in
    // reading order). If you jump from chapter 1 to 5, it moves to 5 — no accumulating.
    val bookmarkBookId = books.lastOrNull { it.lastReadPage != null }?.remoteId
    // Description: the series summary takes precedence, otherwise the selected book's summary.
    val description = seriesSummary?.takeIf { it.isNotBlank() }
        ?: currentBook?.summary?.takeIf { it.isNotBlank() }
    // If a chapter is selected via the info icon, its description replaces the hero card.
    var infoBook by remember(books) { mutableStateOf<Book?>(null) }
    // Chapter selected via long-press "Add to collection" (opens the sheet, kind=BOOK).
    var bookForCollection by remember(books) { mutableStateOf<Book?>(null) }
    // "Selected" = the chapter currently in the hero: the one chosen via info, otherwise the
    // current (continue) chapter. The tile's selection frame hangs off this.
    val heroBook = infoBook ?: currentBook

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        contentPadding = PaddingValues(horizontal = EinkTokens.screenPadding, vertical = EinkTokens.tileGap),
    ) {
        // Hero card: normally the series; via the info icon the selected chapter (replaced in place).
        item(span = { GridItemSpan(maxLineSpan) }) {
            val info = infoBook
            if (info != null) {
                ChapterInfoHero(
                    book = info,
                    genres = seriesGenres,
                    contentType = contentType,
                    isLocal = info.remoteId in localIds,
                    isDownloading = info.remoteId in downloadingIds,
                    downloadPercent = downloadPercents[info.remoteId] ?: 0,
                    onRead = {
                        onOpenChapter(info)
                        onOpenBook(
                            info.remoteId, info.sourceId, info.pageCount, info.format.name, false,
                            viewerModes[info.remoteId] ?: "PAGED",
                            contentType?.name,
                        )
                    },
                    onDownload = { onDownload(info) },
                    onRemoveDownload = { onRemoveDownload(info.remoteId) },
                    onBack = { infoBook = null },
                    modifier = Modifier.padding(12.dp),
                )
            } else {
            SeriesHeroCard(
                seriesTitle = seriesTitle,
                bookCount = books.size,
                seriesRemoteId = seriesRemoteId,
                sourceId = books.firstOrNull()?.sourceId,
                status = seriesStatus,
                genres = seriesGenres,
                contentType = contentType,
                autoContentType = autoContentType,
                description = description,
                currentBook = currentBook,
                allLocal = books.isNotEmpty() && books.all { it.remoteId in localIds },
                downloadProgress = downloadProgress,
                cancelling = cancelling,
                onOpenTypeMenu = onOpenTypeMenu,
                onTypeMenuAnchor = onTypeMenuAnchor,
                onRead = {
                    currentBook?.let {
                        onOpenChapter(it)
                        onOpenBook(
                            it.remoteId, it.sourceId, it.pageCount, it.format.name, false,
                            viewerModes[it.remoteId] ?: "PAGED",
                            contentType?.name,
                        )
                    }
                },
                onDownloadAll = onDownloadAll,
                onCancelDownload = onCancelDownload,
                onRemoveAll = onRemoveAll,
                modifier = Modifier.padding(12.dp),
            )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            ChaptersSectionHeader(
                count = books.size,
                gridMode = gridMode,
                onToggleViewMode = onToggleViewMode,
            )
        }

        if (gridMode) {
            items(books, key = { it.remoteId }) { book ->
                ChapterTile(
                    book = book,
                    isSelected = book.remoteId == heroBook?.remoteId,
                    showBookmark = book.remoteId == bookmarkBookId,
                    isLocal = book.remoteId in localIds,
                    isDownloading = book.remoteId in downloadingIds,
                    downloadPercent = downloadPercents[book.remoteId] ?: 0,
                    onOpen = {
                        onOpenChapter(book)
                        onOpenBook(
                            book.remoteId, book.sourceId, book.pageCount, book.format.name, false,
                            viewerModes[book.remoteId] ?: "PAGED",
                            contentType?.name,
                        )
                    },
                    onDownload = { onDownload(book) },
                    onRemoveDownload = { onRemoveDownload(book.remoteId) },
                    onSetRead = { read -> onSetRead(book, read) },
                    onAddToCollection = { bookForCollection = book },
                    onShowInfo = { infoBook = book },
                )
            }
        } else {
            items(books, key = { it.remoteId }, span = { GridItemSpan(maxLineSpan) }) { book ->
                Column {
                    ChapterRow(
                        book = book,
                        isSelected = book.remoteId == heroBook?.remoteId,
                        showBookmark = book.remoteId == bookmarkBookId,
                        isLocal = book.remoteId in localIds,
                        isDownloading = book.remoteId in downloadingIds,
                        onOpen = {
                            onOpenChapter(book)
                            onOpenBook(
                                book.remoteId, book.sourceId, book.pageCount, book.format.name, false,
                                viewerModes[book.remoteId] ?: "PAGED",
                                contentType?.name,
                            )
                        },
                        onDownload = { onDownload(book) },
                        onRemoveDownload = { onRemoveDownload(book.remoteId) },
                        onSetRead = { read -> onSetRead(book, read) },
                        onAddToCollection = { bookForCollection = book },
                        onShowInfo = { infoBook = book },
                    )
                    HorizontalDivider(thickness = EinkTokens.hairline)
                }
            }
        }
    }

    // Add a single chapter to a book collection (read list) — via long-press.
    bookForCollection?.let { book ->
        AddToCollectionSheet(
            kind = CollectionKind.BOOK,
            member = CollectionMember(book.sourceId, book.remoteId, book.title),
            onDismiss = { bookForCollection = null },
        )
    }
}

/**
 * Burger menu for manual type assignment (even without a library). Bordered E-Ink popup,
 * checkmark on the currently selected type; "Automatic" clears the manual assignment.
 */
@Composable
private fun TypeMenu(
    anchor: IntOffset,
    current: ContentType?,
    onPick: (ContentType?) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val options: List<Pair<ContentType?, String>> = listOf(
        null to s.tagAuto,
        ContentType.MANGA to s.tagManga,
        ContentType.COMIC to s.tagComic,
        ContentType.WEBTOON to s.tagWebtoon,
        ContentType.NOVEL to s.tagNovel,
    )
    // alignEnd: unfolds to the left under the burger at the top right.
    AnchoredMenuPopup(anchor = anchor, alignEnd = true, onDismiss = onDismiss) {
        options.forEachIndexed { index, (type, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPick(type) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (type == current) {
                    Icon(
                        AppIcons.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (index < options.lastIndex) HorizontalDivider()
        }
    }
}
