package com.inkleaf.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Type-safe key with **exactly one entry per [AppIcons] property** (same names).
 * An icon pack is queried against these keys, not against the semantic properties —
 * so the glyph⟷meaning mapping lives in exactly one place ([DefaultIconPack]).
 *
 * New need: add a key here **and** the mapping in [DefaultIconPack] (generate the glyph
 * via `tools/icons` if needed). The `default-pack covers every IconKey` test catches a
 * forgotten mapping.
 */
enum class IconKey {
    Close, Back, Forward, Check, Plus, Minus, ChevronRight, ChevronDown, ChevronUp, Home, Search,
    Refresh, Edit, Settings, Delete, Download, Local, Cloud, Info, Filter, Overflow, Stop, GridView,
    LargeGridView, ListView, Bookmark, BookmarkFilled, Library, Plugins, Contrast, Palette,
    Reader, Language, Connection, ReaderMode, PanelMode, Typography, TableOfContents, AlignLeft, AlignJustify,
    PasswordShow, PasswordHide, Stats, Folder, Busy, OctagonMinus, Spread, SpreadSingle, SpreadAuto, Tap, Scroll,
}

/**
 * An icon pack supplies glyphs for the semantic [IconKey]s. Returning `null` = do **not**
 * override this key → fallback to the [DefaultIconPack] (analogous to `StubSource`/slot fallback).
 * So a partial pack can replace only some glyphs without leaving a hole.
 */
fun interface IconPack {
    fun resolve(key: IconKey): ImageVector?
}

/**
 * The built-in default pack: the current Lucide mapping — the **one** map (no duplicate in
 * [AppIcons]). [resolve] is non-null here (covers every [IconKey]); the [IconPack] contract allows
 * `null` because partial packs override only some keys.
 */
object DefaultIconPack : IconPack {
    override fun resolve(key: IconKey): ImageVector = when (key) {
        IconKey.Close -> LucideIcons.X
        IconKey.Back -> LucideIcons.ArrowLeft
        IconKey.Forward -> LucideIcons.ArrowRight
        IconKey.Check -> LucideIcons.Check
        IconKey.Plus -> LucideIcons.Plus
        IconKey.Minus -> LucideIcons.Minus
        IconKey.ChevronRight -> LucideIcons.ChevronRight
        IconKey.ChevronDown -> LucideIcons.ChevronDown
        IconKey.ChevronUp -> LucideIcons.ChevronUp
        IconKey.Home -> LucideIcons.House
        IconKey.Search -> LucideIcons.Search
        IconKey.Refresh -> LucideIcons.RefreshCw
        IconKey.Edit -> LucideIcons.SquarePen
        IconKey.Settings -> LucideIcons.Settings
        IconKey.Delete -> LucideIcons.Trash2
        IconKey.Download -> LucideIcons.CloudDownload
        IconKey.Local -> LucideIcons.HardDriveDownload
        IconKey.Cloud -> LucideIcons.Cloud
        IconKey.Info -> LucideIcons.Info
        IconKey.Filter -> LucideIcons.ListFilter
        IconKey.Overflow -> LucideIcons.EllipsisVertical
        IconKey.Stop -> LucideIcons.CircleStop
        IconKey.GridView -> LucideIcons.LayoutGrid
        IconKey.LargeGridView -> LucideIcons.Grid2x2 // deliberately the same glyph as PanelMode (2×2 grid)
        IconKey.ListView -> LucideIcons.List
        IconKey.Bookmark -> LucideIcons.Bookmark
        IconKey.BookmarkFilled -> LucideIcons.BookmarkFilled
        IconKey.Library -> LucideIcons.Library
        IconKey.Plugins -> LucideIcons.Puzzle
        IconKey.Contrast -> LucideIcons.Contrast
        IconKey.Palette -> LucideIcons.Palette
        IconKey.Reader -> LucideIcons.BookOpen
        IconKey.Language -> LucideIcons.Languages
        IconKey.Connection -> LucideIcons.Server
        IconKey.ReaderMode -> LucideIcons.GalleryVertical
        IconKey.Tap -> LucideIcons.GalleryHorizontal
        IconKey.Scroll -> LucideIcons.GalleryVertical
        IconKey.PanelMode -> LucideIcons.Grid2x2 // deliberately the same glyph as LargeGridView
        IconKey.Typography -> LucideIcons.Type
        IconKey.TableOfContents -> LucideIcons.List // deliberately the same glyph as ListView
        IconKey.AlignLeft -> LucideIcons.AlignLeft
        IconKey.AlignJustify -> LucideIcons.AlignJustify
        IconKey.PasswordShow -> LucideIcons.Eye
        IconKey.PasswordHide -> LucideIcons.EyeOff
        IconKey.Stats -> LucideIcons.BarChart3
        IconKey.Folder -> LucideIcons.Folder
        IconKey.OctagonMinus -> LucideIcons.OctagonMinus
        IconKey.Busy -> LucideIcons.Hourglass // discrete "working" glyph (E-Ink can't render a spin)
        IconKey.Spread -> LucideIcons.BookOpenCheck // book-open-check = double-page spreads ON
        IconKey.SpreadSingle -> LucideIcons.BookOpenBan // ban sign = forced single page
        IconKey.SpreadAuto -> LucideIcons.BookOpenA // letter A = auto (landscape only)
    }
}

/**
 * App-wide, swappable icon-pack holder. [current] is set app-wide (e.g. at startup from
 * a setting, later by the pack loader). Deliberately **process-global** instead of `CompositionLocal`,
 * because [AppIcons] is also read outside Composition (data-class fields, default arguments)
 * — Spec §2. [resolve] falls back per key cleanly to [DefaultIconPack], so a partial pack never
 * leaves a hole.
 *
 * **Limitation:** a change of [current] triggers **no** recomposition (global `var`, no
 * `MutableState`). For a one-time set at app start that is irrelevant; a runtime swap (with the
 * later pack loader, L1/L2) must drive the recomposition itself — e.g. `MutableState` wrapper
 * or an activity restart.
 */
object ActiveIconPack {
    @Volatile
    var current: IconPack = DefaultIconPack

    fun resolve(key: IconKey): ImageVector = current.resolve(key) ?: DefaultIconPack.resolve(key)
}
