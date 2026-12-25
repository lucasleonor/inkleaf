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
 * The A host-own Shell: interpreted a [ShellDescriptor] (Data) and renders the host-built
 * [AppShellState]-Pieces (header/content/nav) in from Descriptor named Skeleton. Replaces the earlier
 * bespoke Built-into DefaultShell/PhoneShell  -  same arrangement, now descriptor-switched. They are
 * the In-Tree-Proof the 1→3-Path: a external Pack (L2) provides only the Descriptor, this Renderer remains.
 * E-Ink-Invariants (Drawer-snapTo instead Slide) stay host-forced.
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
 * Shared Overlay-Bar-Skeleton: persistent Home-Header top (homeHeader-Slot, only if the active
 * Destination a provides), Content the active Destination behind, a floating Bar as Overlay
 * bottom. The concrete Bar comes as [bar]-Slot  -  so share itself [BottomBarShell] and [FloatingNavShell]
 * the Scaffold (Inset-Mechanism via `onSizeChanged`/[LocalContentBottomInset]) in one place
 * (`shared-structure-before-variants`). Orders ONLY an  -  no Tab-/VM-/Dialog-Logic (the has the
 * Host HomeShellHost).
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

/** Bundled E-Ink/Tablet-Skeleton: floating [EinkBottomBar] as Overlay-Bar (see [OverlayBarShell]). */
@Composable
private fun BottomBarShell(state: AppShellState) =
    OverlayBarShell(state) { items, selected, onSelect, modifier ->
        EinkBottomBar(items = items, selectedIndex = selected, onSelect = onSelect, modifier = modifier)
    }

/** FLOATING_NAV-Skeleton: floating Pill-Nav [FloatingNavBar] as Overlay-Bar (see [OverlayBarShell]). */
@Composable
private fun FloatingNavShell(state: AppShellState) =
    OverlayBarShell(state) { items, selected, onSelect, modifier ->
        FloatingNavBar(items = items, selectedIndex = selected, onSelect = onSelect, modifier = modifier)
    }

/**
 * Swap-Proof-Skeleton for the compact Form-Factor: same Can, fundamental other Arrangement  - 
 * Nav as Drawer instead Bottom-Bar. Consumes SAME [AppShellState] how [BottomBarShell], renders
 * same host-built header/content-Pieces. **A** Top (the existing homeHeader)  -  no
 * second more: the Burger lives in Header, the Drawer becomes over [LocalDrawerToggle] opened (so
 * soft Time/Battery the Burger, and the Search becomes to Lupe→centered, s. [DefaultHomeHeader]).
 * E-Ink-Invariants stay host-forced: open/close are gated via [LocalEinkMode]
 * (on E-Ink immediate `snapTo` instead Slide-Animation, `animation-gating.md`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerShell(state: AppShellState) {
    val slots = LocalResolvedSlots.current
    val tokens = LocalDesignTokens.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Animation-Gating: on E-Ink no Slide  -  immediate State (snapTo).
    val eink = LocalEinkMode.current
    // Open-Action for the Burger in Header (instead a own seconds TopAppBar).
    val openDrawer: () -> Unit = { scope.launch { if (eink) drawer.snapTo(DrawerValue.Open) else drawer.open() } }
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                // Drawer-Header: Logo + App-Name + Hairline-Divider  -  the Tabs glue not more am Rand.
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
                        // Less round as the Material-Default-Pill (28 dp)  -  fits to Theme-Formal.
                        shape = MaterialTheme.shapes.small,
                        // Active Row follows the Host-Mono-Tokens (consistent with EinkBottomBar)  - 
                        // E-Ink: black Background/whiter Text; Kaleido/LCD: Accent.
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = tokens.accent,
                            selectedIconColor = tokens.onAccent,
                            selectedTextColor = tokens.onAccent,
                        ),
                        onClick = {
                            state.onSelect(d.id)
                            scope.launch { if (eink) drawer.snapTo(DrawerValue.Closed) else drawer.close() }
                        },
                    )
                }
            }
        },
    ) {
        // A Top: only the existing homeHeader. The Burger lives darin  -  the DrawerShell places
        // merely the Open-Action over [LocalDrawerToggle] ready; [DefaultHomeHeader] renders him links.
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
 * Content the active Destination  -  shared from allen Skeletons (`shared-structure-before-variants`).
 * **Smartphone/LCD** (`allowsMotion`): a [HorizontalPager] over ALL Destinations does the whole
 * Content between the Tabs swipeable (Tab-Tap ⇄ Swipe-Geste stay synchronous). **E-Ink** (`!allowsMotion`):
 * NO Pager  -  direct Render the active Destination, because each swipe motion causes ghosting/partial refresh
 * generates (`animation-gating.md`). The E-Ink invariant is thus host-forced, not pack-dependent.
 */
@Composable
private fun ShellContent(state: AppShellState) {
    Box(Modifier.fillMaxSize()) {
        if (LocalEinkMode.current) {
            state.selected.content()
        } else {
            val targetIndex = state.destinations.indexOfFirst { it.id == state.selectedId }.coerceAtLeast(0)
            val pagerState = rememberPagerState(initialPage = targetIndex) { state.destinations.size }
            // Tab-Tap (selectedId changes itself) → Pager catch.
            LaunchedEffect(state.selectedId) {
                val to = state.destinations.indexOfFirst { it.id == state.selectedId }.coerceAtLeast(0)
                if (pagerState.currentPage != to) pagerState.animateScrollToPage(to)
            }
            // Swipe-Geste settled → selectedId catch (idempotent: only at real Switch, no Loop).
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
