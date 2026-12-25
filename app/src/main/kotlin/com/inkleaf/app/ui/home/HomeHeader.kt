package com.inkleaf.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.components.EinkSearchBar
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.HomeHeaderState

/**
 * In **Drawer-Shell-Mode** set (otherwise `null`): opens the Navigations-Drawer. Sind it set,
 * shows [DefaultHomeHeader] a **Burger links** (instead StatusCluster) + a **right-aligned Lupe**,
 * the to centered Search collapses  -  otherwise (BottomBar-Mode) the accustomed Status + Inline-Search.
 * App-intern (no ui-api-Contract): the `DrawerShell` places him ready, the Header liest him. So remains
 * **a** Top (the Drawer builds no second more), and Time/Battery soft the Burger.
 */
val LocalDrawerToggle = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Bundled Default-Layout (Onyx-Look)  -  two Arrangements, je after Shell:
 * - **BottomBar-Mode** (Default, `LocalDrawerToggle == null`): StatusCluster links · centered
 *   Inline-Search (max 408 dp) · Filter · Right-Actions · Menu-Overlay. Consistent how so.
 * - **Drawer-Mode** (`LocalDrawerToggle != null`): **Burger links** (opens the Drawer, replaces
 *   Time/Battery) · right **Actions + Filter + Lupe**; the Lupe works to **centered** Search on
 *   (how the Collections-Search). A Top instead two  -  the Drawer builds no own more.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefaultHomeHeader(state: HomeHeaderState) {
    val drawerToggle = LocalDrawerToggle.current
    if (drawerToggle != null) DrawerModeHeader(state, drawerToggle) else BottomBarHeader(state)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomBarHeader(state: HomeHeaderState) {
    TopAppBar(title = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart)) { state.status() }
            Row(
                Modifier.align(Alignment.Center).fillMaxWidth(0.62f).widthIn(max = 408.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderSearchField(state, Modifier.weight(1f))
                FilterSlot(state)
            }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                state.actions(this)
            }
            state.menu()
        }
    })
}

/**
 * Drawer-Mode: Burger links instead Status; right Actions + Filter + Lupe. Tap on the Lupe opens the
 * **centered** Search (local [searchOpen]-State, analog to Collections-Search); Close → back to
 * Lupe (and Such-Query cleared).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerModeHeader(state: HomeHeaderState, onMenu: () -> Unit) {
    var searchOpen by remember { mutableStateOf(false) }
    TopAppBar(title = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (searchOpen) {
                Row(
                    Modifier.align(Alignment.Center).fillMaxWidth().widthIn(max = 560.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderSearchField(state, Modifier.weight(1f))
                    // Filter belongs to active Search  -  between Search and Close-X (instead concealed).
                    FilterSlot(state)
                    IconButton(onClick = {
                        state.search.onClear?.invoke()
                        searchOpen = false
                    }) {
                        Icon(AppIcons.Close, contentDescription = null)
                    }
                }
            } else {
                // A Row over the whole Wide: Burger + Title (with `weight` → the Title truncates,
                // instead from the right Actions/the Search covered to are), right Actions + Lupe.
                // Without active Search NO Filter (the appears only with the Search, s. o.).
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onMenu) { Icon(AppIcons.ListView, contentDescription = null) }
                    if (state.title.isNotEmpty()) {
                        Text(
                            state.title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 4.dp, end = 8.dp),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    state.actions(this)
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(AppIcons.Search, contentDescription = state.search.placeholder)
                    }
                }
            }
            state.menu()
        }
    })
}

/** The shared Search both modes (pulls all fields out [HomeHeaderState.search]). */
@Composable
private fun HeaderSearchField(state: HomeHeaderState, modifier: Modifier) {
    EinkSearchBar(
        query = state.search.query,
        onQueryChange = state.search.onQueryChange,
        onSubmit = state.search.onSubmit,
        placeholder = state.search.placeholder,
        actionLabel = state.search.actionLabel,
        clearLabel = state.search.clearLabel,
        onClear = state.search.onClear,
        leading = state.search.leading,
        modifier = modifier,
    )
}

/** Filter-Icon-Slot with fester Wide (40 dp) + Anker-Measurement for Filter-Overlay; empty without Filter-Capability. */
@Composable
private fun FilterSlot(state: HomeHeaderState) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        state.filter?.let { f ->
            IconButton(
                onClick = f.onClick,
                modifier = Modifier.onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    f.onAnchor(
                        IntOffset(
                            (pos.x + coords.size.width).toInt(),
                            (pos.y + coords.size.height).toInt(),
                        ),
                    )
                },
            ) {
                Icon(f.icon, contentDescription = f.contentDescription)
            }
        }
    }
}
