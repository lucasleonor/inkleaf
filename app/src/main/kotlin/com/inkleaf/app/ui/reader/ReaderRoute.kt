package com.inkleaf.app.ui.reader

import com.inkleaf.domain.model.ImageReaderMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.inkleaf.app.ui.components.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.common.label
import com.inkleaf.domain.eink.EinkContext
import com.inkleaf.domain.model.ReaderKind

private fun einkContextFor(mode: ImageReaderMode, isNovel: Boolean): EinkContext = when {
    isNovel -> EinkContext.NOVEL
    mode == ImageReaderMode.WEBTOON -> EinkContext.WEBTOON
    mode == ImageReaderMode.COMIC -> EinkContext.COMIC
    else -> EinkContext.PAGED
}

/**
 * Reader-Host: selects the right reader screen based on [ReaderContent] and [ImageReaderMode].
 * Applies the appropriate [EinkContext] via [EinkContextEffect] so the E-Ink controller
 * automatically switches to the matching refresh profile (No-Op on non-Boox devices).
 */
@Composable
fun ReaderRoute(
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onAdvanceToBook: (bookId: String, pageCount: Int, format: String) -> Unit = { _, _, _ -> },
    viewModel: ReaderViewModel = hiltViewModel(),
    mangaVm: MangaReaderViewModel = hiltViewModel(),
    webtoonVm: WebtoonReaderViewModel = hiltViewModel(),
) {
    val content by viewModel.content.collectAsState()
    val mode by viewModel.viewerMode.collectAsState()
    val displayMode by viewModel.displayMode.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val s = LocalStrings.current

    // Host bridge for the type-specific VMs: navigation/settle (pager state, progress)
    // remain host tasks and are delegated to the host via the [Viewer] contract.
    LaunchedEffect(viewModel) {
        mangaVm.host = viewModel
        webtoonVm.host = viewModel
    }

    // Book change at the edges (#18): next-at-end → next book (auto-advance),
    // prev-at-start → previous book — both via the same reader route.
    LaunchedEffect(Unit) {
        viewModel.advanceToNext.collect { book ->
            onAdvanceToBook(book.remoteId, book.pageCount, book.format.name)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.goToPrevious.collect { book ->
            onAdvanceToBook(book.remoteId, book.pageCount, book.format.name)
        }
    }
    // Edge warnings (no next/previous book) shown as a snackbar.
    LaunchedEffect(Unit) {
        viewModel.notice.collect { n ->
            snackbarHostState.showSnackbar(
                when (n) {
                    ReaderNotice.NO_NEXT_BOOK -> s.readerNoticeNoNextBook
                    ReaderNotice.NO_PREVIOUS_BOOK -> s.readerNoticeNoPreviousBook
                }
            )
        }
    }

    // Declare the current reader context so the E-Ink controller applies the right profile.
    // Re-evaluated on mode toggle and content change (Novel/Webtoon/Comic/Paged).
    EinkContextEffect(einkContextFor(mode, isNovel = content is ReaderContent.Novel))

    Box(Modifier.fillMaxSize()) {
    when (val c = content) {
        is ReaderContent.Loading -> {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                LoadingIndicator(onDark = true)
            }
        }
        is ReaderContent.Error -> {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text(c.error.kind.label(), color = Color.White, textAlign = TextAlign.Center)
                    if (c.error.detail.isNotBlank()) {
                        Text(
                            c.error.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        is ReaderContent.Novel -> {
            NovelReaderScreen(
                readerKind = ReaderKind.NOVEL,
                bookRemoteId = viewModel.bookRemoteId,
                sourceId = viewModel.sourceId,
                onBack = onBack,
                onHome = onHome,
                onSettings = onSettings,
            )
        }
        is ReaderContent.Pages -> {
            when (mode) {
                ImageReaderMode.PAGED -> PagedReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.PAGED,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onToggleMode = viewModel::toggleViewerMode,
                    viewModel = viewModel,
                    mangaVm = mangaVm,
                )
                ImageReaderMode.WEBTOON -> WebtoonReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.WEBTOON,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    displayMode = displayMode,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onPageVisible = webtoonVm::onPageSettled,
                    onToggleMode = viewModel::toggleViewerMode,
                    webtoonVm = webtoonVm,
                )
                ImageReaderMode.COMIC -> ComicReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.COMIC,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onToggleMode = viewModel::toggleViewerMode,
                )
            }
        }
        is ReaderContent.Webtoon -> {
            when (mode) {
                ImageReaderMode.PAGED -> PagedReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.PAGED,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onToggleMode = viewModel::toggleViewerMode,
                    viewModel = viewModel,
                    mangaVm = mangaVm,
                )
                ImageReaderMode.WEBTOON -> WebtoonReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.WEBTOON,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    displayMode = displayMode,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onPageVisible = webtoonVm::onPageSettled,
                    onToggleMode = viewModel::toggleViewerMode,
                    webtoonVm = webtoonVm,
                )
                ImageReaderMode.COMIC -> ComicReaderScreen(
                    pages = c.pages,
                    initialPage = c.initialPage,
                    readerKind = ReaderKind.COMIC,
                    bookRemoteId = viewModel.bookRemoteId,
                    sourceId = viewModel.sourceId,
                    onBack = onBack,
                    onHome = onHome,
                    onSettings = onSettings,
                    onToggleMode = viewModel::toggleViewerMode,
                )
            }
        }
    }
    SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}
