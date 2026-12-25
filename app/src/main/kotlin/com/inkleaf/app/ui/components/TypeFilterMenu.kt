package com.inkleaf.app.ui.components

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.localizedContentType
import com.inkleaf.domain.model.ContentType

/**
 * Not-modal Filter-Menu for Browse. Two Axes, combinable (AND):
 * Work-Type (Multi-select, no "Auto"  -  they are Filter, no Assignment) and
 * "Downloaded" (only local saved Works). Tap toggles, the Menu remains
 * open; Checkmark marked active Entries. Works under the Filter-Icon after left on.
 */
@Composable
fun TypeFilterMenu(
    anchor: IntOffset,
    selected: Set<ContentType>,
    onToggle: (ContentType) -> Unit,
    downloadedSelected: Boolean,
    onToggleDownloaded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val options = listOf(
        ContentType.MANGA,
        ContentType.COMIC,
        ContentType.WEBTOON,
        ContentType.NOVEL,
    )
    AnchoredMenuPopup(anchor = anchor, alignEnd = true, onDismiss = onDismiss) {
        options.forEach { type ->
            FilterRow(label = s.localizedContentType(type), checked = type in selected) { onToggle(type) }
            HorizontalDivider()
        }
        FilterRow(label = s.filterDownloaded, checked = downloadedSelected, onClick = onToggleDownloaded)
    }
}
