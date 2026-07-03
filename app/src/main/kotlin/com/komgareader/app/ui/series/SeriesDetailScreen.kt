package com.komgareader.app.ui.series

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
import com.komgareader.ui.icons.AppIcons
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import com.komgareader.app.ui.common.UiErrorText
import com.komgareader.app.ui.common.snackbar
import com.komgareader.app.ui.components.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.komgareader.app.ui.components.LocalOnHome
import com.komgareader.ui.slots.DetailScaffoldState
import com.komgareader.ui.slots.LocalResolvedSlots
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
import androidx.hilt.navigation.compose.hiltViewModel
import com.komgareader.app.ui.collections.AddToCollectionSheet
import com.komgareader.app.ui.collections.CollectionsViewModel
import com.komgareader.domain.model.CollectionKind
import com.komgareader.domain.model.CollectionMember
import com.komgareader.app.ui.components.AnchoredMenuPopup
import com.komgareader.app.ui.components.EinkModal
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.ui.theme.EinkTokens
import com.komgareader.domain.model.Book
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.source.SourceId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesDetailScreen(
    onBack: () -> Unit,
    onOpenBook: (bookId: String, sourceId: Long, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String) -> Unit,
    viewModel: SeriesDetailViewModel = hiltViewModel(),
    collectionsVm: CollectionsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val state by viewModel.state.collectAsState()
    // Für den Lesezeichen-Aktiv-Zustand: gehört die Serie irgendeiner Collection an?
    val collections by collectionsVm.collections.collectAsState()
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
    // Entfernen eines LOKALEN Werks löscht die ECHTE Datei auf dem Gerät → erst Warn-Modal bestätigen.
    var pendingLocalDelete by remember { mutableStateOf<LocalDelete?>(null) }

    // Fehler-Events als Snackbar anzeigen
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
        else -> "Serie"
    }
    // Detail-Gerüst über die Slot-Naht (austauschbar durch UI-Packs): Scaffold + Header + Snackbar +
    // Body. Header-Aktionen (RowScope): Collections-Bookmark + „Zur Bibliothek" (springt über
    // LocalOnHome bis zur Graph-Wurzel, von jedem Detail-Screen aus). Zurück-Navigation trägt onBack.
    LocalResolvedSlots.current.detail(
        DetailScaffoldState(
            title = title,
            onBack = onBack,
            actions = {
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
                            Text("Kein Server verbunden.")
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
                            onOpenBook = onOpenBook,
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

    // Serie zu einer (Serien-)Collection hinzufügen — sourceId der Serie aus ihren Büchern.
    val seriesSourceId = content?.books?.firstOrNull()?.sourceId
    if (showAddToCollection && content != null && seriesSourceId != null) {
        AddToCollectionSheet(
            kind = CollectionKind.SERIES,
            member = CollectionMember(seriesSourceId, content.seriesRemoteId, content.seriesTitle),
            onDismiss = { showAddToCollection = false },
        )
    }

    // Warnung vor dem Löschen LOKALER Dateien: anders als ein Server-Download ist das die echte
    // Datei im Geräteordner — sie wird unwiderruflich entfernt (kein Papierkorb).
    pendingLocalDelete?.let { target ->
        EinkModal(
            title = s.deleteLocalFileTitle,
            onDismiss = { pendingLocalDelete = null },
            confirmLabel = s.deleteLocalFileConfirm,
            onConfirm = {
                when (target) {
                    is LocalDelete.One -> viewModel.removeDownload(target.bookRemoteId)
                    LocalDelete.All -> (state as? SeriesDetailUiState.Content)?.let { viewModel.removeAll(it.books) }
                }
                pendingLocalDelete = null
            },
            dismissLabel = s.cancel,
        ) {
            Text(s.deleteLocalFileWarning)
        }
    }
}

/** Ziel einer bestätigungspflichtigen Löschung lokaler Dateien (ein Werk oder die ganze Serie). */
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
    onOpenBook: (bookId: String, sourceId: Long, pageCount: Int, format: String, forceStream: Boolean, viewerMode: String) -> Unit,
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
    // „Weiterlesen": erstes noch nicht abgeschlossenes Kapitel (laufendes oder nächstes
    // ungelesenes); sind alle gelesen, das erste. So öffnet „Lesen" das richtige Kapitel.
    val continueBookId = books.firstOrNull { !it.readCompleted }?.remoteId ?: books.firstOrNull()?.remoteId
    var selectedBook by rememberSaveable(books) { mutableStateOf(continueBookId) }

    val currentBook = books.firstOrNull { it.remoteId == selectedBook } ?: books.firstOrNull()
    // Genau EIN Lesezeichen: am weitesten gelesenen Kapitel (letztes mit Leseposition in
    // Lesereihenfolge). Springt man von Kapitel 1 zu 5, wandert es zu 5 — kein Sammeln.
    val bookmarkBookId = books.lastOrNull { it.lastReadPage != null }?.remoteId
    // Beschreibung: Serien-Summary hat Vorrang, sonst Summary des ausgewählten Buchs.
    val description = seriesSummary?.takeIf { it.isNotBlank() }
        ?: currentBook?.summary?.takeIf { it.isNotBlank() }
    // Wenn ein Kapitel per Info-Icon gewählt ist, ersetzt seine Beschreibung die Hero-Karte.
    var infoBook by remember(books) { mutableStateOf<Book?>(null) }
    // Kapitel, das per Long-Press „Zu Collection hinzufügen" gewählt wurde (öffnet das Sheet, kind=BOOK).
    var bookForCollection by remember(books) { mutableStateOf<Book?>(null) }
    // „Selektiert" = das Kapitel, das gerade im Hero steht: das per Info gewählte, sonst das
    // aktuelle (Continue-)Kapitel. Daran hängt der Auswahl-Rahmen der Kachel.
    val heroBook = infoBook ?: currentBook

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
        contentPadding = PaddingValues(horizontal = EinkTokens.screenPadding, vertical = EinkTokens.tileGap),
    ) {
        // Hero-Karte: normal die Serie; per Info-Icon das gewählte Kapitel (in-place ersetzt).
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

    // Einzelnes Kapitel zu einer Buch-Collection (Read-List) hinzufügen — über Long-Press.
    bookForCollection?.let { book ->
        AddToCollectionSheet(
            kind = CollectionKind.BOOK,
            member = CollectionMember(book.sourceId, book.remoteId, book.title),
            onDismiss = { bookForCollection = null },
        )
    }
}

/**
 * Burger-Menü zur manuellen Typ-Zuweisung (auch ohne Bibliothek). Bordered E-Ink-Popup,
 * Häkchen am aktuell gewählten Typ; „Automatisch" löscht die manuelle Zuweisung.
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
    // alignEnd: klappt unter dem Burger oben rechts nach links auf.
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
