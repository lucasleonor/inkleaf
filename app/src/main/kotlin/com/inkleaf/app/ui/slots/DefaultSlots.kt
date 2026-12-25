package com.inkleaf.app.ui.slots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.DefaultDialog
import com.inkleaf.app.ui.components.DefaultSeriesTile
import com.inkleaf.app.ui.components.EinkSearchBar
import com.inkleaf.app.ui.components.StandardTopAppBar
import com.inkleaf.app.ui.detail.DefaultDetailScaffold
import com.inkleaf.app.ui.home.DefaultHomeHeader
import com.inkleaf.app.ui.reader.DefaultReaderOverlay
import com.inkleaf.app.ui.reader.DefaultReaderScaffold
import com.inkleaf.app.ui.settings.DefaultSettings
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.DialogSlot
import com.inkleaf.ui.slots.DetailSlot
import com.inkleaf.ui.slots.HeaderSlot
import com.inkleaf.ui.slots.HeaderState
import com.inkleaf.ui.slots.HomeHeaderSlot
import com.inkleaf.ui.slots.OverlaySlot
import com.inkleaf.ui.slots.ReaderChromeSlot
import com.inkleaf.ui.slots.ResolvedSlots
import com.inkleaf.ui.slots.SettingsSlot
import com.inkleaf.ui.slots.TilesSlot
import com.inkleaf.ui.slots.UiSlotPack
import com.inkleaf.ui.slots.UiSlots

/**
 * The bundled Default-Pack  -  the todays Onyx-Look, consistent to the previous
 * direct Call. Missing a Community-Pack a Slot, accesses this Value. This Renderer couple
 * an app-i18n/-Components (the `KomgaSource`-Equivalent the UI) and stay therefore in `:app`; the
 * **Contract** lies in Module `:ui-api` (A1).
 */
object DefaultSlots {
    val header: HeaderSlot = { state ->
        DefaultHeader(state)
    }
    val homeHeader: HomeHeaderSlot = { state ->
        DefaultHomeHeader(state)
    }
    val dialog: DialogSlot = { state ->
        DefaultDialog(state)
    }
    val settings: SettingsSlot = { state ->
        DefaultSettings(state)
    }
    val tiles: TilesSlot = { state, modifier ->
        DefaultSeriesTile(state, modifier)
    }
    val overlay: OverlaySlot = { state ->
        // Lambda receivers are BoxScope → the BoxScope extension is called with the implicit receiver.
        DefaultReaderOverlay(state)
    }
    val detail: DetailSlot = { state ->
        DefaultDetailScaffold(state)
    }
    val readerChrome: ReaderChromeSlot = { state ->
        DefaultReaderScaffold(state)
    }

    /** The bundled Slots as resolved Pack  -  Default-Argument for [UiSlots.resolve]. */
    val resolved: ResolvedSlots = ResolvedSlots(
        headerSlot = header,
        homeHeader = homeHeader,
        dialog = dialog,
        settings = settings,
        tiles = tiles,
        overlay = overlay,
        detail = detail,
        readerChrome = readerChrome,
    )
}

/** App-Comfort: resolve against the bundled Default-Pack. */
fun resolveSlots(pack: UiSlotPack): ResolvedSlots = UiSlots.resolve(pack, DefaultSlots.resolved)

/**
 * The bundled such-capable Onyx-Renderer the Header-Region. Without active Search a
 * [StandardTopAppBar] (at existing Such-Capability with upstream Lupe); at `search.active`
 * occurs  -  how before in Collection-Detail  -  a centered search in place of the title (Back
 * links, Actions right). Consistent to earlier `CollectionDetailHeader`. E-Ink-Invariants
 * stay host-forced (no Fade, instant).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefaultHeader(state: HeaderState) {
    val search = state.search
    if (search != null && search.active) {
        val strings = LocalStrings.current
        // Such-Focus-State on this Level hold (not in title-Lambda)  -  so depends his
        // Lifetime am DefaultHeader-Nodes, not am title-Slot, the at Recomposition new
        // arise could (State-Loss / renewed onClose).
        val focus = remember { FocusRequester() }
        // Only close, if the Feld the Focus AGAIN loses (not at initial
        // no focus, which would otherwise close it immediately) and are empty.
        var wasFocused by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { focus.requestFocus() }
        TopAppBar(
            title = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // Local val: [HeaderState] lies in Module :ui-api, a cross-module-Property
                    // is not smart-castable.
                    val onBack = state.onBack
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                            Icon(AppIcons.Back, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    EinkSearchBar(
                        query = search.query,
                        onQueryChange = search.onQueryChange,
                        // Action-Icon the Bar (always visible) = X → closes the Search back to Title.
                        onSubmit = search.onClose,
                        actionIcon = AppIcons.Close,
                        actionLabel = strings.clearSearch,
                        placeholder = search.placeholder ?: state.title,
                        modifier = Modifier
                            .fillMaxWidth(0.74f)
                            .focusRequester(focus)
                            .onFocusChanged {
                                if (it.isFocused) wasFocused = true
                                else if (wasFocused && search.query.isBlank()) search.onClose()
                            },
                    )
                }
            },
        )
    } else {
        StandardTopAppBar(
            title = state.title,
            onBack = state.onBack,
            actions = {
                if (search != null) {
                    IconButton(onClick = search.onOpen) {
                        Icon(
                            AppIcons.Search,
                            contentDescription = search.actionLabel ?: LocalStrings.current.searchAction,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                state.actions(this)
            },
        )
    }
}
