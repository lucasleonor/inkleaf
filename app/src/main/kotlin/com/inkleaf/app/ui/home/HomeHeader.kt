package com.inkleaf.app.ui.home

import androidx.compose.foundation.layout.Arrangement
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
 * Set in **drawer-shell mode** (otherwise `null`): opens the navigation drawer. When set,
 * [DefaultHomeHeader] shows a **burger on the left** (instead of the status cluster) plus a
 * **right-aligned search icon** that expands into the centered search — otherwise (bottom-bar
 * mode) the usual status + inline search. App-internal (not a ui-api contract): the `DrawerShell`
 * provides it, the header reads it. This keeps **one** top bar (the drawer no longer builds a
 * second one), and clock/battery give way to the burger.
 */
val LocalDrawerToggle = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Built-in default layout (Onyx look) — two arrangements, depending on the shell:
 * - **Bottom-bar mode** (default, `LocalDrawerToggle == null`): status cluster on the left ·
 *   inline search (max 408 dp) · filter · right actions · menu overlay. Same behavior as before.
 * - **Drawer mode** (`LocalDrawerToggle != null`): **burger on the left** (opens the drawer,
 *   replaces clock/battery) · on the right **actions + filter + search icon**; the icon expands
 *   into the **centered** search (like the collections search). One top bar instead of two — the
 *   drawer no longer builds its own.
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
    // Single row with a flexible search field: status, search, filter and actions can never
    // overlap each other, no matter how wide the actions are (the previous absolutely-positioned
    // center box overlapped the filter icon once the actions grew, e.g. with the grid size button).
    TopAppBar(title = {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            // Minimum gap between every child, so the search pill never touches the status text
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.status()
            HeaderSearchField(state, Modifier.weight(1f).widthIn(max = 408.dp))
            FilterSlot(state)
            state.actions(this)
        }
        state.menu()
    })
}

/**
 * Drawer mode: burger on the left instead of the status; actions + filter + search icon on the right.
 * Tapping the icon opens the **centered** search (local [searchOpen] state, like the collections
 * search); closing returns to the icon (and clears the search query).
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
                    // The filter belongs to the active search — between the search field and the close X (instead of hidden).
                    FilterSlot(state)
                    IconButton(onClick = {
                        state.search.onClear?.invoke()
                        searchOpen = false
                    }) {
                        Icon(AppIcons.Close, contentDescription = null)
                    }
                }
            } else {
                // ONE row across the full width: burger + title (with `weight` -> the title truncates
                // instead of being covered by the right actions/search), on the right actions + search icon.
                // Without an active search there is NO filter (it only appears with the search, see above).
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

/** The search row shared by both modes (pulls all fields from [HomeHeaderState.search]). */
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

/** Filter icon slot with a fixed width (40 dp) + anchor measurement for the filter overlay; empty without a filter capability. */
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
