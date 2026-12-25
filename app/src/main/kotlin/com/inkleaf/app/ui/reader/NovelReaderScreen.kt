package com.inkleaf.app.ui.reader

import android.graphics.Bitmap
import android.annotation.SuppressLint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.text.style.TextAlign
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.common.label
import com.inkleaf.app.ui.components.EinkColorPicker
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.FilteredReaderImage
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.domain.model.ReaderKind
import com.inkleaf.domain.model.BookmarkMarkerStyle
import com.inkleaf.domain.model.NovelBookmark
import com.inkleaf.domain.render.IntRect
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.ReaderBottomSheet
import com.inkleaf.ui.slots.ReaderTapZones

/**
 * Roman-Reader (ViewerType.NOVEL): shows a **reflowed** EPUB-Page, the the
 * [NovelReaderViewModel] over the crengine-Engine to Pixel-Size the Viewport
 * rearranged. Builds on the shared [ReaderScaffold] on (Third-Tap-Zones,
 * Overlay, Status-Footer)  -  no Parallel-Linie (see `shared-structure-before-variants`).
 *
 * **No Animation:** The Page is a immediate State-Switch
 * (currentPage). The Refresh runs  -  as in Paged-Reader  -  over the shared
 * Refresh-Behavior becomes dynamic over the [com.inkleaf.data.eink.EinkContextController]
 * controlled (E-Ink, `animation-gating`).
 */
@Composable
fun NovelReaderScreen(
    readerKind: ReaderKind,
    bookRemoteId: String,
    sourceId: Long,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    novelVm: NovelReaderViewModel = hiltViewModel(),
) {
    val state by novelVm.uiState.collectAsState()
    val reflowConfig by novelVm.reflowConfig.collectAsState()
    val chapters by novelVm.chapters.collectAsState()
    val currentChapterTitle by novelVm.currentChapterTitle.collectAsState()
    val chapterFractions by novelVm.chapterFractions.collectAsState()
    val bookTitle by novelVm.bookTitle.collectAsState()
    val bookAuthor by novelVm.bookAuthor.collectAsState()
    val availableNovelFonts by novelVm.availableNovelFonts.collectAsState()
    val fontSampleFiles by novelVm.fontSampleFiles.collectAsState()
    val bookmarks by novelVm.bookmarksFlow.collectAsState()
    val bookmarkMode by novelVm.bookmarkMode.collectAsState()
    // The persisted default marker style for *new* bookmarks (the pinned sheet selector); existing
    // bookmarks carry their own style + colour and are drawn per-bookmark (see [BookmarkMarkers]).
    val defaultMarkerStyle by novelVm.markerStyle.collectAsState()
    val highlightedBookmark by novelVm.highlightedBookmark.collectAsState()
    val strings = LocalStrings.current
    var sheetExpanded by remember { mutableStateOf(false) }
    var sheetTab by rememberSaveable { mutableStateOf(NovelSheetTab.TYPOGRAPHY) }
    var searchPanelOpen by remember { mutableStateOf(false) }
    var tocPanelOpen by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<Long?>(null) }
    // Colour-picker target: the bookmark ids whose marker colour is being chosen (one id = single,
    // many = batch). Non-null opens the colour modal  -  part of the exclusive single-modal discipline.
    var colorPickerTargetIds by remember { mutableStateOf<List<Long>?>(null) }

    ReadingSessionEffect(readerKind, bookRemoteId, sourceId, state.currentPage)

    // Report page settle for progress tracking; refresh is device-managed via EinkContext.
    LaunchedEffect(state.currentPage) {
        novelVm.onPageSettled(state.currentPage)
    }

    // Max. a Dialog simultaneously over the Reader (E-Ink-Design): exclusive Branch.
    // The colour picker, rename dialog, search and TOC panels all share this single-modal discipline.
    val colorIds = colorPickerTargetIds
    when {
        searchPanelOpen -> NovelSearchPanel(
            pageCount = state.pageCount,
            onSearch = novelVm::search,
            onHitSelected = novelVm::goToAnchor,
            onGoToPage = novelVm::navigateTo,
            onGoToProgress = novelVm::goToProgress,
            onDismiss = { searchPanelOpen = false },
        )
        tocPanelOpen -> NovelTocPanel(
            chapters = chapters,
            onChapterSelected = novelVm::goToAnchor,
            onDismiss = { tocPanelOpen = false },
        )
        // Bookmark-Label rename (E-Ink-Dialog with a Text).
        renameId != null -> {
            val id = renameId!!
            val existing = bookmarks.firstOrNull { it.id == id }
            BookmarkRenameDialog(
                initial = existing?.label.orEmpty(),
                onConfirm = { novelVm.renameBookmark(id, it); renameId = null },
                onDismiss = { renameId = null },
            )
        }
        // Bookmark marker colour: single id -> that bookmark's current colour, many -> black.
        colorIds != null -> EinkColorPicker(
            title = strings.novelBookmarkColorTitle,
            initial = if (colorIds.size == 1) {
                bookmarks.firstOrNull { it.id == colorIds[0] }?.color ?: 0xFF000000.toInt()
            } else {
                0xFF000000.toInt()
            },
            onPick = { c ->
                if (colorIds.size == 1) novelVm.setBookmarkColor(colorIds[0], c)
                else novelVm.applyColorToBookmarks(colorIds, c)
                colorPickerTargetIds = null
            },
            onDismiss = { colorPickerTargetIds = null },
        )
    }

    // Hardware back closes the bottom sheet first.
    BackHandler(sheetExpanded) { sheetExpanded = false }

    ReaderScaffold(
        modifier = Modifier.testTag("reader_novel"),
        chrome = novelVm,
        title = "${state.currentPage + 1} / ${state.pageCount.coerceAtLeast(1)}",
        onBack = onBack,
        onHome = onHome,
        onSettings = onSettings,
        onPrev = novelVm::prevPage,
        onNext = novelVm::nextPage,
        background = Color.White,
        tapZones = if (bookmarkMode) {
            null
        } else {
            ReaderTapZones.HorizontalThirds(novelVm::prevPage, novelVm::toggleChrome, novelVm::nextPage)
        },
        showTapZoneHints = !bookmarkMode,
        // Hold off the system back-edge swipes so they don't collide with reading gestures (the
        // system home swipe-up is an OS-level gesture and cannot be disabled by the app).
        gestureExclusion = true,
        actions = {
            IconButton(onClick = { novelVm.toggleBookmarkMode() }) {
                Icon(
                    if (bookmarkMode) AppIcons.BookmarkFilled else AppIcons.Bookmark,
                    contentDescription = strings.novelBookmarkMode,
                    tint = Color.White,
                )
            }
            IconButton(onClick = { tocPanelOpen = true }) {
                Icon(AppIcons.ListView, contentDescription = strings.novelToc, tint = Color.White)
            }
            IconButton(onClick = { searchPanelOpen = true }) {
                Icon(
                    AppIcons.Search,
                    contentDescription = strings.novelSearch,
                    tint = Color.White,
                )
            }
        },
        // Permanent, own Page-Header (Author·Title | Clock) + Page-Footer (Chapter | Page·%)  - 
        // replaces the turned crengine-Stripe. Both out the shared ReaderInfoBar (DRY).
        persistentBars = {
            NovelPageHeader(author = bookAuthor, title = bookTitle)
            NovelPageFooter(
                currentPage = state.currentPage,
                pageCount = state.pageCount,
                chapterTitle = currentChapterTitle,
                chapterFractions = chapterFractions,
            )
        },
        bottomSheet = ReaderBottomSheet(
            expanded = sheetExpanded,
            onExpandedChange = { sheetExpanded = it },
            peekLabel = strings.novelSettings,
            content = {
                NovelSettingsSheet(
                    selectedTab = sheetTab,
                    onTabChange = { sheetTab = it },
                    config = reflowConfig,
                    onFontSizeEm = novelVm::setFontSizeEm,
                    onLineHeight = novelVm::setLineHeight,
                    onFontWeight = novelVm::setFontWeight,
                    onMargin = novelVm::setMargin,
                    onTextAlign = novelVm::setTextAlign,
                    onHyphenation = novelVm::setHyphenation,
                    onFontFamily = novelVm::setFontFamily,
                    bookmarks = bookmarks,
                    defaultMarkerStyle = defaultMarkerStyle,
                    onDefaultMarkerStyle = novelVm::setDefaultMarkerStyle,
                    onBookmarkJump = novelVm::jumpToBookmark,
                    onBookmarkRename = { renameId = it },
                    onBookmarkDelete = novelVm::deleteBookmark,
                    onBookmarkPickColor = { colorPickerTargetIds = it },
                    onBookmarkApplyMode = novelVm::applyMarkerStyleToBookmarks,
                    onBookmarkDeleteMany = novelVm::deleteBookmarks,
                    onBookmarkJumped = { sheetExpanded = false },
                    availableFonts = availableNovelFonts,
                    fontFiles = fontSampleFiles,
                )
            },
        ),
    ) {
        // The Viewport there only here his Pixel-Size her: so opens the VM the
        // EPUB and layers it fitting to (idempotent).
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewportW = constraints.maxWidth
            val viewportH = constraints.maxHeight
            LaunchedEffect(viewportW, viewportH) {
                novelVm.open(viewportW, viewportH)
            }

            when {
                state.error != null -> Box(
                    Modifier.fillMaxSize().background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(32.dp),
                    ) {
                        Text(state.error!!.kind.label(), color = Color.Black, textAlign = TextAlign.Center)
                        if (state.error!!.detail.isNotBlank()) {
                            Text(
                                state.error!!.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Black.copy(alpha = 0.6f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                state.loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
                else -> {
                    // On Page AND Layout-Generation keys: after a Re-Layout
                    // (Typo-Change) is the Render-Cache cleared; without the
                    // Generations-Key would produceState the old Bitmap-Reference,
                    // itself if the Page same remains -> fresh render.
                    @SuppressLint("ProduceStateDoesNotAssignValue") // value is assigned in the producer (lint false positive)
                    val bmp by produceState<Bitmap?>(
                        initialValue = null,
                        key1 = state.currentPage,
                        key2 = state.layoutGeneration,
                    ) {
                        value = novelVm.renderPage(state.currentPage)
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (bookmarkMode) {
                                    Modifier.pointerInput(state.currentPage, bookmarkMode) {
                                        detectTapGestures { offset ->
                                            novelVm.onWordTap(offset.x.toInt(), offset.y.toInt())
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp != null) {
                            FilteredReaderImage(
                                bitmap = bmp!!,
                                contentDescription = "Page ${state.currentPage + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            BookmarkMarkers(
                                novelVm = novelVm,
                                bookmarks = bookmarks,
                                currentPage = state.currentPage,
                                layoutGeneration = state.layoutGeneration,
                                highlightedXpointer = highlightedBookmark,
                                marginLeftPx = reflowConfig.margin.left,
                            )
                        } else {
                            LoadingIndicator()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Permanent **Page-Header** top (replaces the crengine-Stripe): links Author·Title,
 * right the ongoing Time. Out the shared [ReaderInfoBar] (DRY with the Footer),
 * Hairline-Divider after bottom to Page.
 */
@Composable
private fun BoxScope.NovelPageHeader(author: String, title: String) {
    val left = listOf(author, title).filter { it.isNotBlank() }.joinToString(" · ")
    ReaderInfoBar(
        align = Alignment.TopCenter,
        dividerOnTop = false,
        start = { ReaderInfoText(left) },
        end = { ReaderInfoText(rememberClockText()) },
    )
}

/**
 * Permanent **Page-Footer** bottom: links the current Chapter, **centered** the
 * KOReader-kind Progress (Pill with Chapter-Points), right Page X / N.
 * Out same shared [ReaderInfoBar] (DRY with the Header), Hairline-Divider after
 * top to Page. All Texts localized ([LocalStrings]).
 */
@Composable
private fun BoxScope.NovelPageFooter(
    currentPage: Int,
    pageCount: Int,
    chapterTitle: String?,
    chapterFractions: List<Float>,
) {
    val last = (pageCount - 1).coerceAtLeast(1)
    val progress = (currentPage.toFloat() / last).coerceIn(0f, 1f)
    val pageLabel = "${currentPage + 1} / ${pageCount.coerceAtLeast(1)}"
    ReaderInfoBar(
        align = Alignment.BottomCenter,
        dividerOnTop = true,
        start = { ReaderInfoText(chapterTitle.orEmpty()) },
        center = {
            NovelProgressBar(
                progress = progress,
                chapterFractions = chapterFractions,
            )
        },
        end = { ReaderInfoText(pageLabel) },
    )
}

/**
 * KOReader-kind Progress: a elongated **Oval (Pill)** as **Outline** (empty = knows with
 * thin Edge). The Progress is a **centered thin Line**, the from left until [progress] grows
 *  -  top and bottom in Oval remains knows, so it a Line *in* Oval is, no full blackened
 * Oval. On the Center sit **small Chapter-Dots** ([chapterFractions], je Start
 * 0-1): upcoming heben itself on the Knows ab, read go in the Progress-Linie under.
 *
 * Fills the full Wide seines Slots. **E-Ink (Mandatory):** monochrom schwarz, **no Animation**  - 
 * the Fill follows direct the Page (immediate State-Switch).
 */
@Composable
private fun NovelProgressBar(
    progress: Float,
    chapterFractions: List<Float>,
) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT),
    ) {
        val h = size.height
        val w = size.width
        val r = h / 2f
        val strokePx = BAR_STROKE.toPx()
        // Oval-Outline (Pill): thinner black Rand, white Inner.
        drawRoundRect(
            color = Color.Black,
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokePx),
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(w - strokePx, h - strokePx),
        )
        // Progress as centered thin Linie between the Roundings; top/bottom remains knows.
        val left = r
        val trackW = (w - 2f * r).coerceAtLeast(0f)
        val lineH = h * 0.30f
        val lineR = lineH / 2f
        val fillW = (trackW * progress).coerceIn(0f, trackW)
        if (fillW > 0f) {
            drawRoundRect(
                color = Color.Black,
                topLeft = Offset(left, (h - lineH) / 2f),
                size = Size(fillW, lineH),
                cornerRadius = CornerRadius(lineR, lineR),
            )
        }
        // Small Chapter-Dots on the Center (subtle Ticks, same Strength how the Linie).
        val dotR = lineR
        chapterFractions.forEach { f ->
            val cx = left + trackW * f.coerceIn(0f, 1f)
            drawCircle(color = Color.Black, radius = dotR, center = Offset(cx, h / 2f))
        }
    }
}

private val BAR_HEIGHT = 12.dp
private val BAR_STROKE = 1.5.dp

/**
 * Draws the Bookmark-Marker over the rendered Page. The Rects come out the
 * crengine-Engine ([NovelReaderViewModel.bookmarkRectsForCurrentPage]) in same Pixel-Space
 * how the 1:1 depicted Pages-Bitmap. **No Animation** (E-Ink). Each bookmark carries its
 * own [NovelBookmark.markerStyle] and [NovelBookmark.color], so the mark is drawn **per-bookmark**:
 * a margin bar, an underline or a numbered flag  -  in that bookmark's content colour (default black).
 */
@Composable
private fun BookmarkMarkers(
    novelVm: NovelReaderViewModel,
    bookmarks: List<NovelBookmark>,
    currentPage: Int,
    layoutGeneration: Int,
    highlightedXpointer: String?,
    marginLeftPx: Int,
) {
    @SuppressLint("ProduceStateDoesNotAssignValue") // value is assigned in the producer (lint false positive)
    val rects by produceState(
        initialValue = emptyMap<String, IntRect>(),
        currentPage,
        layoutGeneration,
        bookmarks,
    ) {
        value = novelVm.bookmarkRectsForCurrentPage()
    }
    if (rects.isEmpty()) return
    // Per-xpointer lookup of the bookmark, so each rect draws with its own style + colour + number.
    val byXpointer = remember(bookmarks) { bookmarks.associateBy { it.xpointer } }
    val textMeasurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        rects.forEach { (xpointer, r) ->
            val bookmark = byXpointer[xpointer] ?: return@forEach
            val color = Color(bookmark.color)
            val highlighted = xpointer == highlightedXpointer
            val lineHeight = (r.bottom - r.top).toFloat()
            when (bookmark.markerStyle) {
                BookmarkMarkerStyle.MARGIN.name -> {
                    // A vertical stroke in the LEFT margin gutter that TRACKS the page margin: the
                    // text column starts at [marginLeftPx] in this 1:1 px space (rendered bitmap ==
                    // canvas), so seat the stroke just left of the text keeping a small relative gap,
                    // instead of hugging the screen edge (request 2026-06-16). When the margin grows
                    // the stroke moves right with the text; a tiny margin clamps it to the edge.
                    val width = if (highlighted) 14f else 8f
                    val gapToText = 10f
                    val x = (marginLeftPx - gapToText - width).coerceAtLeast(0f)
                    // Centre the stroke on the GLYPH row, not the line box. r.bottom is the glyph
                    // vertical centre (see the underline branch); the line box (r.top..r.bottom)
                    // reaches up into the inter-line leading, so drawing from r.top made the stroke
                    // sit in the gap BETWEEN lines instead of beside a specific line of text
                    // (request 2026-06-16). Span ~75% of the line height around the glyph centre.
                    val markHeight = lineHeight * 0.75f
                    val markTop = r.bottom - markHeight / 2f
                    drawRect(
                        color = color,
                        topLeft = Offset(x, markTop),
                        size = Size(width, markHeight),
                    )
                }
                BookmarkMarkerStyle.FLAG.name -> drawFlag(
                    textMeasurer = textMeasurer,
                    number = bookmark.number,
                    rect = r,
                    lineHeight = lineHeight,
                    highlighted = highlighted,
                    color = color,
                )
                else -> {
                    // Underline BELOW the glyphs. getRectEx returns the LINE box whose bottom sits
                    // around the glyph vertical center (not the baseline  -  verified pixel-exact on a
                    // real Boox: for a 62px line the baseline is ~12px below rect.bottom), so a line at
                    // rect.bottom cut through the text (strikethrough). Drop ~26% of the line height
                    // below rect.bottom to clear the baseline with a little breathing room; this scales
                    // with the font size. The highlighted (just-jumped) word draws much thicker so it
                    // stands out among several marks (request 2026-06-16).
                    val y = r.bottom + lineHeight * 0.26f
                    val thickness = if (highlighted) 9f else 3f
                    drawRect(
                        color = color,
                        topLeft = Offset(r.left.toFloat(), y),
                        size = Size((r.right - r.left).toFloat(), thickness),
                    )
                }
            }
        }
    }
}

/**
 * Flag marker: a short vertical stroke in the gap just before the bookmarked word, carrying the
 * bookmark [number] above it (Kindle-like). The pole is centered on the glyph row (rect.bottom is
 * the glyph vertical center  -  see [BookmarkMarkers]) and spans ~60% of the line height; the
 * highlighted (just-jumped) flag is thicker. Drawn in the bookmark's [color]; no animation (E-Ink).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFlag(
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    number: Int,
    rect: IntRect,
    lineHeight: Float,
    highlighted: Boolean,
    color: Color,
) {
    val poleHeight = lineHeight * 0.6f
    val centerY = rect.bottom.toFloat()
    val top = centerY - poleHeight / 2f
    val width = if (highlighted) 6f else 4f
    // Seat the pole close to the bookmarked word (~5px left of its glyphs) so it leaves generous room
    // on the LEFT to the previous word's last letter  -  centring it in the gap looked squeezed against
    // that letter (request 2026-06-16, "more room from the last letter on the left"). The number leans
    // right (left-aligned to the pole) so it never reaches back over the previous word.
    val x = (rect.left - 5).coerceAtLeast(0).toFloat()
    drawRect(color = color, topLeft = Offset(x, top), size = Size(width, poleHeight))
    if (number > 0) {
        val measured = textMeasurer.measure(
            text = number.toString(),
            style = TextStyle(color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold),
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(x, top - measured.size.height),
        )
    }
}

/**
 * Rename-Dialog for a Bookmark-Label: a individual Text in [EinkModal]
 * (same E-Ink-Form as the Collection-Rename). A empty Value is allowed
 * (= no Label); the VM interpreted `null`/empty as "no Label".
 */
@Composable
private fun BookmarkRenameDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    var label by remember { mutableStateOf(initial) }
    EinkModal(
        title = strings.novelBookmarkRename,
        onDismiss = onDismiss,
        confirmLabel = strings.save,
        onConfirm = { onConfirm(label.trim()) },
        dismissLabel = strings.cancel,
    ) {
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
