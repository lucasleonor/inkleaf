package com.inkleaf.app.ui.series

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.localizedContentType
import com.inkleaf.app.i18n.localizedSeriesStatus
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.FilteredAsyncImage
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.domain.model.Book
import com.inkleaf.domain.model.ContentType
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * Fusionierte Hero-Karte: großes Cover trägt Titel + Status/Genres, darunter die
 * Serien-Beschreibung (falls vorhanden) und die Lese-/Download-Aktionen. Ersetzt die
 * frühere kleine Cover-Karte plus den separaten Kapitel-Detailblock.
 */
@Composable
internal fun SeriesHeroCard(
    seriesTitle: String,
    bookCount: Int,
    seriesRemoteId: String,
    sourceId: Long?,
    status: String?,
    genres: List<String>,
    contentType: ContentType?,
    autoContentType: ContentType?,
    description: String?,
    currentBook: Book?,
    allLocal: Boolean,
    downloadProgress: DownloadProgress?,
    cancelling: Boolean,
    onOpenTypeMenu: () -> Unit,
    onTypeMenuAnchor: (IntOffset) -> Unit,
    onRead: () -> Unit,
    onDownloadAll: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemoveAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val seriesCover = sourceId?.let { SourceCover(it, seriesRemoteId, isSeries = true) }
    val statusText = status?.takeIf { it.isNotBlank() }?.let { s.localizedSeriesStatus(it) }
    val subtitle = listOfNotNull("$bookCount ${s.chapters}", statusText).joinToString(" · ")
    var fullDescription by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Großes Cover links
            if (seriesCover != null) {
                FilteredAsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(seriesCover)
                        .crossfade(true)
                        .build(),
                    contentDescription = seriesTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(HERO_COVER_WIDTH)
                        .height(HERO_COVER_HEIGHT),
                )
            }

            // Titel + Status + Genres + Typ, darunter die Beschreibung (füllt bis zur Cover-Unterkante).
            // Endpadding lässt Platz fürs Aktions-Icon oben rechts.
            Column(modifier = Modifier.weight(1f).height(HERO_COVER_HEIGHT).padding(end = 36.dp)) {
                Text(
                    seriesTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (genres.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    GenreChips(genres = genres)
                }
                // Typ-Chip unter den Genres: wirksamer (Bibliothek/manuell) Typ; sonst der
                // auto-erkannte Typ mit „Auto"-Badge; sonst „Unbekannt".
                Spacer(Modifier.height(8.dp))
                HeroTypeRow(contentType = contentType, autoContentType = autoContentType)
                Spacer(Modifier.height(8.dp))
                TruncatedDescription(
                    text = description ?: s.noDescription,
                    muted = description == null,
                    onReadMore = { fullDescription = description },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
            // Burger oben rechts in der Hero-Ecke: öffnet das Typ-Zuweisungs-Menü darunter.
            IconButton(
                onClick = onOpenTypeMenu,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInWindow()
                        onTypeMenuAnchor(
                            IntOffset(
                                (pos.x + coords.size.width).toInt(),
                                (pos.y + coords.size.height).toInt(),
                            ),
                        )
                    },
            ) {
                Icon(AppIcons.Overflow, contentDescription = s.assignType)
            }
        }

        // Aktionsschaltflächen: Lesen (primär) + Download/Entfernen-Toggle
        if (currentBook != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onRead, modifier = Modifier.weight(1f)) {
                    Text(s.read, maxLines = 1)
                }
                when {
                    // Abbruch läuft: aktuelles Kapitel wird noch fertig geladen → Lade-Anzeige
                    // (E-Ink: „Lädt…", Smartphone: Spinner) statt Stop-Button.
                    cancelling -> EinkOutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.weight(1f),
                    ) {
                        LoadingIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    // Gleiche Breite (weight 1f) — der Lesen-Button dehnt sich beim Statuswechsel nicht aus.
                    // E-Ink: statischer Fortschrittstext (x/y + Speed, ≤1 Update/s), kein ghostender Spinner.
                    downloadProgress != null -> Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EinkOutlinedButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.weight(1f),
                        ) {
                            val p = downloadProgress
                            val speed = if (p.bytesPerSec > 0) {
                                " · ${SeriesDetailViewModel.humanReadableSize(p.bytesPerSec)}/s"
                            } else {
                                ""
                            }
                            // Voller Kontrast trotz disabled-Button (E-Ink: graues disabled = zu blass).
                            Text(
                                "${p.current}/${p.total}$speed",
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        // Abbrechen-Rechteck rechts: stoppt den Serien-Download (kein weiteres Kapitel).
                        EinkOutlinedButton(
                            onClick = onCancelDownload,
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.width(48.dp),
                        ) {
                            Icon(
                                AppIcons.Stop,
                                contentDescription = s.cancel,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    allLocal -> EinkOutlinedButton(onClick = onRemoveAll, modifier = Modifier.weight(1f)) {
                        Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.removeDownload, maxLines = 1)
                    }
                    else -> EinkOutlinedButton(onClick = onDownloadAll, modifier = Modifier.weight(1f)) {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.downloadAll, maxLines = 1)
                    }
                }
            }
        }
        fullDescription?.let { desc ->
            DescriptionModal(title = seriesTitle, text = desc, onDismiss = { fullDescription = null })
        }
    }
}

private val HERO_COVER_WIDTH = 160.dp
private val HERO_COVER_HEIGHT = 240.dp

/**
 * Typ-Chip: gefüllt (solides Schwarz / invertiert) zur Abgrenzung von den outline-Genre-Chips.
 * Zeigt den wirksamen Inhaltstyp oder „Unbekannt".
 */
@Composable
private fun TypeChip(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.surface,
            maxLines = 1,
        )
    }
}

/**
 * Hero type row: the authoritative filled chip when an effective type exists; otherwise the
 * auto-detected type plus an outlined „Auto" badge (reads as a guess, not a fact); otherwise
 * the plain „Unbekannt" chip.
 */
@Composable
private fun HeroTypeRow(contentType: ContentType?, autoContentType: ContentType?) {
    val s = LocalStrings.current
    when {
        contentType != null -> TypeChip(label = s.localizedContentType(contentType))
        autoContentType != null -> Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TypeChip(label = s.localizedContentType(autoContentType))
            AutoBadge(label = s.tagAuto)
        }
        else -> TypeChip(label = s.localizedContentType(null))
    }
}

/** Outlined badge marking an auto-detected (heuristic) value — distinct from the filled type chip. */
@Composable
private fun AutoBadge(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/** Genre-Chips als E-Ink-Border-Tags (max. 3, Rest abgeschnitten). */
@Composable
private fun GenreChips(genres: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        genres.take(3).forEach { genre ->
            Box(
                modifier = Modifier
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            ) {
                Text(
                    genre,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Hero-Ersatz: zeigt Titel + Beschreibung eines einzelnen Kapitels statt der Serien-Info.
 * Wird über das Info-Icon eines Kapitels geöffnet; der Zurück-Pfeil stellt die Serie wieder her.
 */
@Composable
internal fun ChapterInfoHero(
    book: Book,
    genres: List<String>,
    contentType: ContentType?,
    isLocal: Boolean,
    isDownloading: Boolean,
    downloadPercent: Int,
    onRead: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val bookCover = SourceCover(book.sourceId, book.remoteId, isSeries = false)
    var fullDescription by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                run {
                    FilteredAsyncImage(
                        model = ImageRequest.Builder(ctx)
                            .data(bookCover)
                            .crossfade(false)
                            .build(),
                        contentDescription = book.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(HERO_COVER_WIDTH).height(HERO_COVER_HEIGHT),
                    )
                }
                // Genres + Typ bleiben wie beim Serien-Hero (ändern sich nicht pro Kapitel).
                Column(modifier = Modifier.weight(1f).height(HERO_COVER_HEIGHT).padding(end = 36.dp)) {
                    Text(
                        book.number?.let { "$it · ${book.title}" } ?: book.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (genres.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        GenreChips(genres = genres)
                    }
                    Spacer(Modifier.height(8.dp))
                    TypeChip(label = s.localizedContentType(contentType))
                    Spacer(Modifier.height(8.dp))
                    TruncatedDescription(
                        text = book.summary?.takeIf { it.isNotBlank() } ?: s.noDescription,
                        muted = book.summary.isNullOrBlank(),
                        onReadMore = { fullDescription = book.summary },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
            // Zurück zur Serien-Hero-Karte.
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(AppIcons.Back, contentDescription = s.backToSeries)
            }
        }
        // Lese-/Download-Aktionen — beziehen sich auf dieses Kapitel.
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onRead, modifier = Modifier.weight(1f)) {
                Text(s.read, maxLines = 1)
            }
            when {
                isDownloading -> EinkOutlinedButton(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.weight(1f),
                ) {
                    // Fortschritt in % (≤1 fps) statt nur „Lädt"; Button behält Maße (weight 1f).
                    // Voller Kontrast trotz disabled-Button (E-Ink: graues disabled = zu blass).
                    Text("$downloadPercent%", maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
                }
                isLocal -> EinkOutlinedButton(onClick = onRemoveDownload, modifier = Modifier.weight(1f)) {
                    Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.removeDownload, maxLines = 1)
                }
                else -> EinkOutlinedButton(onClick = onDownload, modifier = Modifier.weight(1f)) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.download, maxLines = 1)
                }
            }
        }
        fullDescription?.let { desc ->
            DescriptionModal(
                title = book.number?.let { "$it · ${book.title}" } ?: book.title,
                text = desc,
                onDismiss = { fullDescription = null },
            )
        }
    }
}

/**
 * Beschreibung im Hero, neben dem Cover: füllt den Platz unter den Tags bis zur Cover-Unterkante.
 * Passt der Text nicht, wird er mit „…" gekürzt und ein „Mehr lesen" eingeblendet, das den
 * vollständigen Text in einem Readonly-Modal zeigt — der Hero behält so seine Form.
 */
@Composable
private fun TruncatedDescription(
    text: String,
    muted: Boolean,
    onReadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val style = MaterialTheme.typography.bodyMedium
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val lineHeightDp = with(density) { style.lineHeight.toDp() }
        val fitLines = (maxHeight.value / lineHeightDp.value).toInt().coerceAtLeast(1)
        var overflow by remember(text, fitLines) { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Text(
                text,
                style = style,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
                // Bei Überlauf eine Zeile für „Mehr lesen" reservieren.
                maxLines = if (overflow) (fitLines - 1).coerceAtLeast(1) else fitLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) overflow = true },
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            )
            if (overflow) {
                Text(
                    s.readMore,
                    style = style,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(onClick = onReadMore),
                )
            }
        }
    }
}

/** Readonly-Modal mit nur einem X oben — zeigt die vollständige Beschreibung, scrollbar. */
@Composable
private fun DescriptionModal(title: String, text: String, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = title,
            button = DialogButtonSpec(s.close, onClick = onDismiss),
            headerAction = {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
        )
    },
        ),
    )
}
