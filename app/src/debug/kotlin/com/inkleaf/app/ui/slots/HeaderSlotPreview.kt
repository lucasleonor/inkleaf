package com.inkleaf.app.ui.slots

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.inkleaf.app.ui.theme.KomgaReaderTheme
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.HeaderSearch
import com.inkleaf.ui.slots.HeaderState
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.UiSlotPack
import com.inkleaf.ui.slots.header

/**
 * **Proof of the slot seam — no core refactor needed.** A second [UiSlotPack] with an alternative
 * header (centered title instead of left-aligned) is activated solely via
 * `KomgaReaderTheme(slotPack = …)` — the consumer ([com.inkleaf.app.ui.components.SubPageScaffold]
 * etc.) keeps calling `LocalResolvedSlots.current.header(...)` (compat path) unchanged and suddenly
 * renders the other header.
 *
 * Deliberately only a **debug/preview path**, **not** a user setting — the pack loader/chooser is
 * target state (skins plan P2/P3). The E-Ink invariants remain **host-enforced**: this alternative
 * slot only supplies structure (centering), not motion/accent — those stay with the host locals.
 */
@OptIn(ExperimentalMaterial3Api::class)
private val CenteredHeaderPack = UiSlotPack(
    // Centered title as the alternative structure (swap proof). Behavior-identical to the default
    // pack: onBack, actions and the optional search are fully adopted — only the title alignment
    // changes. Motion/accent remain host-enforced (LocalDisplayBehavior/LocalEinkMode).
    header = { state ->
        TopAppBar(
            title = { Text(state.title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            navigationIcon = {
                if (state.onBack != null) {
                    IconButton(onClick = state.onBack!!) { Icon(AppIcons.Back, contentDescription = null) }
                }
            },
            actions = {
                val search = state.search
                if (search != null) {
                    IconButton(onClick = search.onOpen) { Icon(AppIcons.Search, contentDescription = null) }
                }
                state.actions(this)
            },
        )
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeaderSlotDemo(slotPack: UiSlotPack) {
    KomgaReaderTheme(slotPack = slotPack) {
        Scaffold(
            topBar = { LocalResolvedSlots.current.header("Series detail", {}) {} },
        ) { padding ->
            Text("Body stays unchanged.", modifier = Modifier.padding(padding).fillMaxWidth())
        }
    }
}

/** Default pack: header left-aligned (current behavior), searchless. */
@Preview(name = "Header slot · Default (left-aligned)", widthDp = 411, heightDp = 200)
@Composable
private fun HeaderSlotDefaultPreview() {
    HeaderSlotDemo(slotPack = UiSlotPack())
}

/** Alternative pack: header centered — same call site, only the pack swapped. */
@Preview(name = "Header slot · Alternative (centered)", widthDp = 411, heightDp = 200)
@Composable
private fun HeaderSlotCenteredPreview() {
    HeaderSlotDemo(slotPack = CenteredHeaderPack)
}

/**
 * Search state of the default header ([HeaderSearch] with `active = true`): the search field
 * takes the title's place (back on the left). Proves the optional search capability of the header
 * region.
 */
@Preview(name = "Header slot · Default (search active)", widthDp = 411, heightDp = 200)
@Composable
private fun HeaderSlotSearchPreview() {
    KomgaReaderTheme {
        Scaffold(
            topBar = {
                LocalResolvedSlots.current.headerSlot(
                    HeaderState(
                        title = "Collection",
                        onBack = {},
                        search = HeaderSearch(
                            active = true,
                            query = "",
                            onQueryChange = {},
                            onOpen = {},
                            onClose = {},
                            placeholder = "Search in collection",
                        ),
                    ),
                )
            },
        ) { padding ->
            Text("Body stays unchanged.", modifier = Modifier.padding(padding).fillMaxWidth())
        }
    }
}
