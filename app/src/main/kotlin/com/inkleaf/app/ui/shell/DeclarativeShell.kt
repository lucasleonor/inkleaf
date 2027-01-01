package com.inkleaf.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.BadgeDot
import com.inkleaf.app.ui.components.BottomNavItem
import com.inkleaf.app.ui.components.EinkBottomBar
import com.inkleaf.app.ui.components.LocalContentBottomInset
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.home.LocalDrawerToggle
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.shell.AppShellState
import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellNavStyle
import com.inkleaf.ui.shell.ShellPack
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens
import kotlinx.coroutines.launch

/**
 * The ONE host-owned shell: interprets a [ShellDescriptor] (data) and renders the host-built
 * [AppShellState] pieces (header/content/nav) in the skeleton named by the descriptor. Replaces the former
 * bespoke built-ins DefaultShell/PhoneShell — the same arrangement, now descriptor-switched. This is
 * the in-tree proof of the 1→3 path: an external pack (L2) only supplies the descriptor, this renderer stays.
 * E-Ink invariants (drawer snapTo instead of slide) remain host-enforced.
 */
class DeclarativeShell(val descriptor: ShellDescriptor) : ShellPack {
    @Composable
    override fun Render(state: AppShellState) = when (descriptor.navStyle) {
        ShellNavStyle.BOTTOM_BAR -> BottomBarShell(state)
        ShellNavStyle.DRAWER -> DrawerShell(state)
        ShellNavStyle.FLOATING_NAV -> FloatingNavShell(state)
    }
}

/**
 * Shared overlay-bar skeleton: persistent home header at the top (homeHeader slot, only when the active
 * destination supplies one), content of the active destination behind it, a floating bar as overlay
 * at the bottom. The concrete bar comes in as the [bar] slot — so [BottomBarShell] and [FloatingNavShell]
 * share the scaffold (inset mechanics via `onSizeChanged`/[LocalContentBottomInset]) in ONE place
 * (`shared-structure-before-variants`). Only arranges — no tab/VM/dialog logic (the host HomeShellHost owns that).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverlayBarShell(
    state: AppShellState,
    bar: @Composable (items: List<BottomNavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) -> Unit,
) {
    val slots = LocalResolvedSlots.current
    Scaffold(
        topBar = { state.selected.header?.let { slots.homeHeader(it) } },
    ) { inner ->
        var barHeightPx by remember { mutableIntStateOf(0) }
        val barInset = with(LocalDensity.current) { barHeightPx.toDp() }
        Box(Modifier.fillMaxSize().padding(inner)) {
            CompositionLocalProvider(LocalContentBottomInset provides barInset) {
                ShellContent(state)
            }
            bar(
                state.destinations.map { BottomNavItem(it.icon, it.label, it.badge) },
                state.destinations.indexOfFirst { it.id == state.selectedId },
                { idx -> state.onSelect(state.destinations[idx].id) },
                Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeightPx = it.height },
            )
        }
    }
}

/** Built-in E-Ink/tablet skeleton: floating [EinkBottomBar] as overlay bar (see [OverlayBarShell]). */
@Composable
private fun BottomBarShell(state: AppShellState) =
    OverlayBarShell(state) { items, selected, onSelect, modifier ->
        EinkBottomBar(items = items, selectedIndex = selected, onSelect = onSelect, modifier = modifier)
    }

/** FLOATING_NAV skeleton: floating pill nav [FloatingNavBar] as overlay bar (see [OverlayBarShell]). */
@Composable
private fun FloatingNavShell(state: AppShellState) =
    OverlayBarShell(state) { items, selected, onSelect, modifier ->
        FloatingNavBar(items = items, selectedIndex = selected, onSelect = onSelect, modifier = modifier)
    }

/**
 * Swap-proof skeleton for the compact form factor: the same capabilities, fundamentally different arrangement —
 * nav as a drawer instead of a bottom bar. Consumes the SAME [AppShellState] as [BottomBarShell], renders
 * the same host-built header/content pieces. **One** top bar (the existing homeHeader) — no
 * second one: the burger lives in the header, the drawer is opened via [LocalDrawerToggle] (so
 * clock/battery give way to the burger, and search becomes the magnifier→centered, see [DefaultHomeHeader]).
 * E-Ink invariants remain host-enforced: open/close is gated via [LocalEinkMode]
 * (on E-Ink an immediate `snapTo` instead of a slide animation, `animation-gating.md`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerShell(state: AppShellState) {
    val slots = LocalResolvedSlots.current
    val tokens = LocalDesignTokens.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Animation gating: on E-Ink no slide — immediate state change (snapTo).
    val eink = LocalEinkMode.current
    // Open action for the burger in the header (instead of a second TopAppBar of its own).
    // Single-flight via [DrawerState.targetValue]: a second tap during a running
    // state change must not mutate the AnchoredDraggableState concurrently —
    // an inconsistent combination of currentValue=Open and an invalid offset renders
    // only the scrim (full-screen grey) without the sheet. The burger therefore toggles:
    // when open it closes (recovery path), otherwise it opens.
    val openDrawer: () -> Unit = {
        scope.launch {
            when (drawer.targetValue) {
                DrawerValue.Open -> if (eink) drawer.snapTo(DrawerValue.Closed) else drawer.close()
                DrawerValue.Closed -> if (eink) drawer.snapTo(DrawerValue.Open) else drawer.open()
            }
        }
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                // Drawer header: logo + app name + hairline divider — the tabs no longer stick to the edge.
                val s = LocalStrings.current
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.Library, contentDescription = null, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        s.appName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                HorizontalDivider(
                    thickness = EinkTokens.hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Spacer(Modifier.height(8.dp))
                state.destinations.forEach { d ->
                    NavigationDrawerItem(
                        icon = {
                            Box {
                                Icon(d.icon, contentDescription = null)
                                if (d.badge) {
                                    BadgeDot(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp))
                                }
                            }
                        },
                        label = { Text(d.label) },
                        selected = d.id == state.selectedId,
                        // Less round than the Material default pill (28 dp) — matches the theme's shape language.
                        shape = MaterialTheme.shapes.small,
                        // Active row follows the host mono tokens (consistent with EinkBottomBar) —
                        // E-Ink: black background/white text; Kaleido/LCD: accent.
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = tokens.accent,
                            selectedIconColor = tokens.onAccent,
                            selectedTextColor = tokens.onAccent,
                        ),
                        onClick = {
                            state.onSelect(d.id)
                            scope.launch {
                                if (drawer.targetValue == DrawerValue.Open) {
                                    if (eink) drawer.snapTo(DrawerValue.Closed) else drawer.close()
                                }
                            }
                        },
                    )
                }
            }
        },
    ) {
        // ONE top bar: only the existing homeHeader. The burger lives in it — DrawerShell only
        // provides the open action via [LocalDrawerToggle]; [DefaultHomeHeader] renders it on the left.
        CompositionLocalProvider(LocalDrawerToggle provides openDrawer) {
            Scaffold(
                topBar = { state.selected.header?.let { slots.homeHeader(it) } },
            ) { inner ->
                Box(Modifier.fillMaxSize().padding(inner)) { ShellContent(state) }
            }
        }
    }
}

/**
 * Content of the active destination — shared by all skeletons (`shared-structure-before-variants`).
 * **Smartphone/LCD** (`allowsMotion`): a [HorizontalPager] across ALL destinations makes the whole
 * content swipeable between tabs (tab tap ⇄ swipe gesture stay in sync). **E-Ink** (`!allowsMotion`):
 * NO pager — direct rendering of the active destination, because every swipe movement
 * causes ghosting/partial refreshes (`animation-gating.md`). The E-Ink invariant is thus host-enforced, not pack-dependent.
 */
@Composable
private fun ShellContent(state: AppShellState) {
    Box(Modifier.fillMaxSize()) {
        if (LocalEinkMode.current) {
            state.selected.content()
        } else {
            val targetIndex = state.destinations.indexOfFirst { it.id == state.selectedId }.coerceAtLeast(0)
            val pagerState = rememberPagerState(initialPage = targetIndex) { state.destinations.size }
            // Tab tap (selectedId changes) → follow with the pager.
            LaunchedEffect(state.selectedId) {
                val to = state.destinations.indexOfFirst { it.id == state.selectedId }.coerceAtLeast(0)
                if (pagerState.currentPage != to) pagerState.animateScrollToPage(to)
            }
            // Swipe gesture settled → follow with selectedId (idempotent: only on a real change, no loop).
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.collect { page ->
                    val id = state.destinations[page].id
                    if (id != state.selectedId) state.onSelect(id)
                }
            }
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize()) { state.destinations[page].content() }
            }
        }
        // Host-built banner centered BELOW the toolbar (above the content). The host owns
        // visibility/motion (E-Ink invariant host-enforced); the shell only places it.
        state.banner?.let { banner ->
            Box(Modifier.align(Alignment.TopCenter)) { banner() }
        }
    }
}
