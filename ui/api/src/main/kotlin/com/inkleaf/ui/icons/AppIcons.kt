package com.inkleaf.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Central icon registry (single source of truth). The UI uses **only** `AppIcons.*` —
 * never `LucideIcons.*` or `androidx.compose.material.icons.*` directly. Names are
 * **semantic** (purpose), not named after the glyph: so the concrete glyph can be swapped
 * centrally without touching call sites.
 *
 * Each property delegates via [ActiveIconPack]/[IconKey] to the **active icon pack**
 * (default = [DefaultIconPack], the current Lucide mapping). A pack can replace the glyphs
 * app-wide without touching these call sites.
 *
 * New need: add an [IconKey], add the mapping in [DefaultIconPack] and add a
 * delegating property here (if the glyph is missing, add it in `tools/icons/icon-set.mjs`
 * and run `npm run generate`).
 */
object AppIcons {
    val Close: ImageVector get() = ActiveIconPack.resolve(IconKey.Close)
    val Back: ImageVector get() = ActiveIconPack.resolve(IconKey.Back)
    val Forward: ImageVector get() = ActiveIconPack.resolve(IconKey.Forward)
    val Check: ImageVector get() = ActiveIconPack.resolve(IconKey.Check)
    val Plus: ImageVector get() = ActiveIconPack.resolve(IconKey.Plus)
    val Minus: ImageVector get() = ActiveIconPack.resolve(IconKey.Minus)
    val ChevronRight: ImageVector get() = ActiveIconPack.resolve(IconKey.ChevronRight)
    val ChevronDown: ImageVector get() = ActiveIconPack.resolve(IconKey.ChevronDown)
    val ChevronUp: ImageVector get() = ActiveIconPack.resolve(IconKey.ChevronUp)
    val Home: ImageVector get() = ActiveIconPack.resolve(IconKey.Home)
    val Search: ImageVector get() = ActiveIconPack.resolve(IconKey.Search)
    val Refresh: ImageVector get() = ActiveIconPack.resolve(IconKey.Refresh)
    val Busy: ImageVector get() = ActiveIconPack.resolve(IconKey.Busy)
    val Edit: ImageVector get() = ActiveIconPack.resolve(IconKey.Edit)
    val Settings: ImageVector get() = ActiveIconPack.resolve(IconKey.Settings)
    val Delete: ImageVector get() = ActiveIconPack.resolve(IconKey.Delete)
    val Download: ImageVector get() = ActiveIconPack.resolve(IconKey.Download)
    val Local: ImageVector get() = ActiveIconPack.resolve(IconKey.Local)
    val Cloud: ImageVector get() = ActiveIconPack.resolve(IconKey.Cloud)
    val Info: ImageVector get() = ActiveIconPack.resolve(IconKey.Info)
    val Filter: ImageVector get() = ActiveIconPack.resolve(IconKey.Filter)
    val Overflow: ImageVector get() = ActiveIconPack.resolve(IconKey.Overflow)
    val Stop: ImageVector get() = ActiveIconPack.resolve(IconKey.Stop)
    val GridView: ImageVector get() = ActiveIconPack.resolve(IconKey.GridView)

    /** Larger cover grid (3-across) — third step of the view switcher. */
    val LargeGridView: ImageVector get() = ActiveIconPack.resolve(IconKey.LargeGridView)
    val ListView: ImageVector get() = ActiveIconPack.resolve(IconKey.ListView)
    val Bookmark: ImageVector get() = ActiveIconPack.resolve(IconKey.Bookmark)

    /** Active state of the bookmark: filled when the work is in at least one collection. */
    val BookmarkFilled: ImageVector get() = ActiveIconPack.resolve(IconKey.BookmarkFilled)
    val Library: ImageVector get() = ActiveIconPack.resolve(IconKey.Library)
    val Plugins: ImageVector get() = ActiveIconPack.resolve(IconKey.Plugins)
    val Contrast: ImageVector get() = ActiveIconPack.resolve(IconKey.Contrast)
    val Palette: ImageVector get() = ActiveIconPack.resolve(IconKey.Palette)
    val Reader: ImageVector get() = ActiveIconPack.resolve(IconKey.Reader)
    val Language: ImageVector get() = ActiveIconPack.resolve(IconKey.Language)
    val Connection: ImageVector get() = ActiveIconPack.resolve(IconKey.Connection)
    val ReaderMode: ImageVector get() = ActiveIconPack.resolve(IconKey.ReaderMode)
    val Tap: ImageVector get() = ActiveIconPack.resolve(IconKey.Tap)
    val Scroll: ImageVector get() = ActiveIconPack.resolve(IconKey.Scroll)
    val PanelMode: ImageVector get() = ActiveIconPack.resolve(IconKey.PanelMode)
    val Typography: ImageVector get() = ActiveIconPack.resolve(IconKey.Typography)
    val TableOfContents: ImageVector get() = ActiveIconPack.resolve(IconKey.TableOfContents)
    val AlignLeft: ImageVector get() = ActiveIconPack.resolve(IconKey.AlignLeft)
    val AlignJustify: ImageVector get() = ActiveIconPack.resolve(IconKey.AlignJustify)
    val PasswordShow: ImageVector get() = ActiveIconPack.resolve(IconKey.PasswordShow)
    val PasswordHide: ImageVector get() = ActiveIconPack.resolve(IconKey.PasswordHide)
    val Stats: ImageVector get() = ActiveIconPack.resolve(IconKey.Stats)
    val Folder: ImageVector get() = ActiveIconPack.resolve(IconKey.Folder)

    /** Octagon with a minus bar — the "report misdetection / remove" capture action. */
    val OctagonMinus: ImageVector get() = ActiveIconPack.resolve(IconKey.OctagonMinus)

    /** Book-open-check — double-page spreads ON (distinct from [ReaderMode] on the icon-only e-ink chrome). */
    val Spread: ImageVector get() = ActiveIconPack.resolve(IconKey.Spread)

    /** Book-open-ban — forced single page (spread mode OFF). */
    val SpreadSingle: ImageVector get() = ActiveIconPack.resolve(IconKey.SpreadSingle)

    /** Book-open-a — auto spread mode (landscape only). */
    val SpreadAuto: ImageVector get() = ActiveIconPack.resolve(IconKey.SpreadAuto)
}
