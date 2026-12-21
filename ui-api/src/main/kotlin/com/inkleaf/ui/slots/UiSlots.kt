package com.inkleaf.ui.slots

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * # UI slot seam (layout layer of the modular UI) — built regions: Header, HomeHeader, Dialog, Settings, Tiles, Overlay, Detail, ReaderChrome
 *
 * The [com.inkleaf.ui.theme.UiPack] seam makes the **look** swappable (color, typography,
 * tokens — "theme first"). This seam is the **"layout after that"** from `big-picture-and-goals.md`
 * (ui-modularity): addressable, **individually replaceable chrome regions**. A "UI pack" fills one,
 * several or all regions; if one is missing, it cleanly falls back to the default pack (analogous
 * to `StubSource` for sources). The **host** renders and **enforces the E-Ink invariants**
 * (motion/accent via `LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`) — a slot
 * provides **content/structure, never the motion/color policy**.
 *
 * ## Complete (conceptual) slot list
 *
 * The six chrome regions, each individually replaceable: **header · homeHeader · overlay ·
 * tiles · settings · dialog**. Plus the seventh region **detail**: the **full-screen detail scaffold**
 * (Scaffold + header via the `header` slot + optional snackbar + body) — not a chrome region of its
 * own, but the shared scaffold that the detail routes **compose** via the `header` slot.
 * And the eighth region **readerChrome**: the **whole reader scaffold** (`ReaderScaffold` —
 * full-screen background, tap zones, hints, status footer, persistentBars, start hint and the
 * already slotted `overlay`). The reader **engines** + the `Viewer` seam (seam B) stay **core,
 * outside** — a readerChrome pack touches neither the refresh scheduler nor engine navigation.
 * The originally mentioned region **nav** is **not** a region slot: the navigation skeleton
 * (bottom bar/drawer/side rail) belongs to the **shell pack** (`AppShellState`/`DeclarativeShell`
 * + `ShellDescriptor`, form-factor seam, see `architecture-seams.md`), one layer **above** the
 * region slots — don't claim as an open region slot what is solved there.
 *
 * ## Status: six chrome regions + the detail and readerChrome regions built, as the `:ui-api` module contract
 *
 * Built are the six chrome regions — **header** ([HeaderState] surface above the
 * centralized `StandardTopAppBar`, with **optional** search capability [HeaderSearch]:
 * title↔search field; search-less callers stay unchanged via the compat path [ResolvedSlots.header]),
 * **homeHeader** ([HomeHeaderState] surface), **dialog** ([DialogState] surface, the
 * Onyx dialog frame behind [DialogSlot]), **settings** ([SettingsState] surface, the
 * settings skeleton — sidebar master-detail vs. accordion — behind [SettingsSlot]), **tiles**
 * ([TileState] surface, the series tile behind [TilesSlot], in library + groups) and
 * **overlay** ([ReaderOverlayState] surface, the toggleable reader chrome menu bar behind
 * [OverlaySlot]) — plus **detail** ([DetailScaffoldState] surface, the full-screen detail scaffold
 * behind [DetailSlot]) and **readerChrome** ([ReaderScaffoldState] surface, the whole reader scaffold
 * behind [ReaderChromeSlot]). The contracts + decoupled surfaces have lived in the `:ui-api` module
 * since A1; the **coupled default renderers** (Onyx look, tied to app i18n/components) stay in
 * `:app`. The contract is **not yet frozen** (no ABI gate — comes with the pack loader L1/L2).
 */

/**
 * Optional search capability of a header: magnifier toggle ([onOpen]/[onClose]) + search field state.
 * When [active] is set, the header shows the search field instead of the title; otherwise a magnifier
 * in front of [HeaderState.actions]. Model is the [HomeHeaderSearch] capability of the homeHeader
 * region — the host owns the logic, the slot only arranges.
 */
data class HeaderSearch(
    val active: Boolean,
    val query: String,
    val onQueryChange: (String) -> Unit,
    val onOpen: () -> Unit,
    val onClose: () -> Unit,
    val placeholder: String? = null,
    /** Describes the **action** of the magnifier (a11y), not the field. Falls back to `searchAction` otherwise. */
    val actionLabel: String? = null,
)

/**
 * Capability surface of the header region: title + optional back + actions + optional search
 * ([search]). A pack renders the top bar from it. Look/E-Ink invariants stay
 * host-enforced — the slot provides only content/structure.
 */
data class HeaderState(
    val title: String,
    val onBack: (() -> Unit)?,
    val actions: @Composable RowScope.() -> Unit = {},
    val search: HeaderSearch? = null,
)

/**
 * Contract of the header region. Carries a [HeaderState] surface (title · optional back arrow ·
 * right action icons · optional [HeaderSearch]) — no functional loss compared to the direct
 * `StandardTopAppBar` call. An alternative pack provides a different header with the **same**
 * call shape. The existing search-less callers stay **unchanged** via the **compat path**
 * [ResolvedSlots.header] (extension).
 */
typealias HeaderSlot = @Composable (state: HeaderState) -> Unit

/**
 * Contract of the home-header region. Wider than [HeaderSlot]: the home header carries status
 * clusters, search field, generic filter slot and tab-specific actions — all encapsulated in
 * [HomeHeaderState]. A pack arranges these capabilities; the host (core) builds the surface and owns
 * the logic ("new UI, same core logic"). E-Ink invariants stay host-enforced.
 */
typealias HomeHeaderSlot = @Composable (state: HomeHeaderState) -> Unit

/**
 * Contract of the dialog region. A pack renders the Onyx dialog frame from the [DialogState] surface
 * (title · optional header action · scrolling body · cancel/confirm) — same call shape,
 * different look. The E-Ink invariants (no animation) stay host-enforced, not the pack's business.
 */
typealias DialogSlot = @Composable (state: DialogState) -> Unit

/**
 * Contract of the settings region. A pack arranges the host-built sections from the [SettingsState]
 * surface (sidebar master-detail, accordion, flat list …) and owns the navigation state itself —
 * same call shape, different skeleton. The section contents are host-built, the pack only places
 * them. The E-Ink invariants (gated animation) stay host-enforced.
 */
typealias SettingsSlot = @Composable (state: SettingsState) -> Unit

/**
 * Contract of the tiles region. A pack renders a **single** series tile from the [TileState] surface
 * (work + local status + navigation callbacks) — same call shape, different tile look
 * (badge, title style, frame). The grid/column count stays screen-owned; the slot only swaps the
 * tile. The `modifier` carries the caller's grid-item layout modifier (unlike dialog/settings, which
 * are full-screen). Cover loading + the E-Ink filter stay host-enforced.
 */
typealias TilesSlot = @Composable (state: TileState, modifier: Modifier) -> Unit

/**
 * Contract of the overlay region: the toggleable reader chrome menu bar. **`BoxScope` extension**,
 * because the bar positions itself inside the reader `Box` via `Modifier.align(Alignment.TopCenter)`
 * (unlike the other slots). A pack renders the bar from the [ReaderOverlayState] surface (title ·
 * navigation/shortcut callbacks · reader-specific actions) — same call shape, different
 * arrangement (e.g. burger menu, shortcuts on the left). Visibility (chromeVisible) + the E-Ink
 * scrim stay **host-enforced** (`ReaderScaffold` only renders when `chromeVisible`), not the pack's.
 */
typealias OverlaySlot = @Composable BoxScope.(state: ReaderOverlayState) -> Unit

/**
 * Contract of the detail region: the **full-screen detail scaffold**. A pack frames the host-built
 * pieces of the [DetailScaffoldState] surface (title + back + header actions → header slot · optional
 * snackbar host · padding-passing body) — same call shape, different framing (e.g. later
 * master-detail on tablets). The host builds the body, the pack only places it. Header look + the
 * E-Ink invariants stay enforced via the header slot / the host, not the pack's business.
 */
typealias DetailSlot = @Composable (state: DetailScaffoldState) -> Unit

/**
 * Contract of the readerChrome region: the **whole reader scaffold** (`ReaderScaffold`). A pack
 * arranges the reading UI from the host-built pieces of the [ReaderScaffoldState]
 * surface (full-screen background · tap zones · hints · chrome menu bar via the `overlay` region ·
 * status footer · persistentBars · start hint · the actual content) — same call shape,
 * different arrangement (e.g. footer on top, different scaffold). The reader **engines** + the
 * `Viewer` seam (seam B: refresh scheduler, engine navigation) stay **core and outside the
 * surface** — the surface only carries the derived `chromeVisible`/`onToggleChrome`. The E-Ink
 * scrim + the animation-gating paths stay host-enforced, not the pack's business.
 */
typealias ReaderChromeSlot = @Composable (state: ReaderScaffoldState) -> Unit

/**
 * A slot pack: one optional slot per region. `null` = don't override this region → default.
 * Future regions are added as further **optional** fields without breaking existing packs
 * (additive).
 */
data class UiSlotPack(
    val header: HeaderSlot? = null,
    val homeHeader: HomeHeaderSlot? = null,
    val dialog: DialogSlot? = null,
    val settings: SettingsSlot? = null,
    val tiles: TilesSlot? = null,
    val overlay: OverlaySlot? = null,
    val detail: DetailSlot? = null,
    val readerChrome: ReaderChromeSlot? = null,
)

/** Resolved slots: every region guaranteed non-null (default filled in where the pack provides nothing). */
data class ResolvedSlots(
    /** Header renderer. Deliberately `headerSlot` (not `header`) — otherwise the property collides
     *  with the compat extension [header] via which the search-less callers keep running verbatim. */
    val headerSlot: HeaderSlot,
    val homeHeader: HomeHeaderSlot,
    val dialog: DialogSlot,
    val settings: SettingsSlot,
    val tiles: TilesSlot,
    val overlay: OverlaySlot,
    val detail: DetailSlot,
    val readerChrome: ReaderChromeSlot,
)

/**
 * Resolver of the slot seam: per region "pack slot **or** default". **Pure function** over nullable
 * references → unit-testable without a Compose runtime (see `SlotFallbackTest`). Passes the
 * reference through unchanged (no wrappers), so referential identity holds.
 */
object UiSlots {
    /**
     * Pure: per region "pack slot or default". [defaults] is provided by the host (app `DefaultSlots`),
     * because the Onyx look couples to app i18n/components and therefore does not live in `:ui-api`.
     */
    fun resolve(pack: UiSlotPack, defaults: ResolvedSlots): ResolvedSlots = ResolvedSlots(
        headerSlot = pack.header ?: defaults.headerSlot,
        homeHeader = pack.homeHeader ?: defaults.homeHeader,
        dialog = pack.dialog ?: defaults.dialog,
        settings = pack.settings ?: defaults.settings,
        tiles = pack.tiles ?: defaults.tiles,
        overlay = pack.overlay ?: defaults.overlay,
        detail = pack.detail ?: defaults.detail,
        readerChrome = pack.readerChrome ?: defaults.readerChrome,
    )
}

/**
 * App-wide provided, **resolved** slots. **Error default**: the host
 * ([com.inkleaf.app.ui.theme.InkLeafTheme]) always provides the active, resolved pack
 * (it knows the app `DefaultSlots`, which don't live here). Consumers read
 * `LocalResolvedSlots.current.header(...)` instead of calling a top bar directly.
 */
val LocalResolvedSlots = staticCompositionLocalOf<ResolvedSlots> {
    error("No ResolvedSlots provided — wrap in InkLeafTheme.")
}

/**
 * Compat form for headers **without** search: builds the [HeaderState] surface and calls
 * [ResolvedSlots.headerSlot]. Keeps the existing `current.header(title, onBack){ actions }` callers
 * (SubPageScaffold, SettingsRoute, DetailScaffold, Preview) **unchanged**. The search-capable path
 * calls `headerSlot(HeaderState(…, search = …))` directly (see `DefaultDetailScaffold` / `CollectionDetailScreen`).
 */
@Composable
fun ResolvedSlots.header(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) = headerSlot(HeaderState(title, onBack, actions))
