package com.inkleaf.domain.model

/**
 * An externally installable **UI pack** (data-only plugin category UI_PACK): a declarative
 * Descriptor that replaces parts of the UI. **Pure primitives** (like [ReaderPreset]) — no
 * ui-api/Compose types, so `domain`/`data` stay pure. Conversion into ui-api/Compose types
 * (IconPack, ShellDescriptor, token override) happens **only** in `:app`.
 *
 * Every section is optional (subset packs: only icons, only shell, only theme, or combinations) —
 * fehlend = Host-Default.
 *
 * @property navStyle "BOTTOM_BAR" | "DRAWER" | null — overrides the shell's form-factor default.
 * @property iconRemap IconKey name → IconKey name (remap among the existing Lucide glyphs).
 * @property accentHex accent color (`#RRGGBB`) — host-enforced ONLY applied when the device class
 *   Akzentfarbe erlaubt (mono E-Ink ignoriert).
 * @property cornerRadiusDp corner radius in dp (invariant-neutral, always applies).
 * @property theme Voller deklarativer Theme-Deskriptor (Phase 2): Farb-Rollen, Eckenradius, Elevation,
 *   typo — all sections optional. Does not replace `accentHex`/`cornerRadiusDp` (remain for packs
 *   that only set these fields).
 */
data class UiPackSpec(
    val packageName: String,
    val displayName: String,
    val abiVersion: Int,
    val navStyle: String? = null,
    val iconRemap: Map<String, String> = emptyMap(),
    val accentHex: String? = null,
    val cornerRadiusDp: Int? = null,
    val theme: ThemeSpec? = null,
) {
    /** true when the pack supplies at least one section (otherwise it has no effect). */
    val hasAnyOverride: Boolean
        get() = navStyle != null || iconRemap.isNotEmpty() || accentHex != null || cornerRadiusDp != null || theme != null
}
