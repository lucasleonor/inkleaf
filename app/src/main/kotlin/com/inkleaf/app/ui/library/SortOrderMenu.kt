package com.inkleaf.app.ui.library

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.AnchoredMenuPopup
import com.inkleaf.app.ui.components.FilterRow
import com.inkleaf.domain.model.LibrarySortOrder

/**
 * Non-modal sort-order menu for the curated library tab. Single-select: tapping an
 * order applies it and closes the menu; a check mark marks the active order.
 */
@Composable
fun SortOrderMenu(
    anchor: IntOffset,
    selected: LibrarySortOrder,
    onSelect: (LibrarySortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val options = listOf(
        LibrarySortOrder.LAST_READ to s.sortLastRead,
        LibrarySortOrder.TITLE to s.sortTitle,
        LibrarySortOrder.AUTHOR to s.sortAuthor,
        LibrarySortOrder.RECENTLY_ADDED to s.sortRecentlyAdded,
    )
    AnchoredMenuPopup(anchor = anchor, alignEnd = true, onDismiss = onDismiss) {
        options.forEachIndexed { index, (order, label) ->
            if (index > 0) HorizontalDivider()
            FilterRow(label = label, checked = order == selected) {
                onSelect(order)
                onDismiss()
            }
        }
    }
}
