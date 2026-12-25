package com.inkleaf.app.ui.pack

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inkleaf.domain.model.UiPackSpec
import com.inkleaf.ui.icons.DefaultIconPack
import com.inkleaf.ui.icons.IconKey
import com.inkleaf.ui.icons.IconPack
import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellNavStyle

/**
 * App-page Converter, the a pure [UiPackSpec] (domain, Primitive) in the ui-api/Compose-Types
 * translate. Aware **only here** (in `:app`)  -  `domain`/`data` stay Compose-/ui-api-free (Spec §4).
 * Every Converter there `null` back, if the Section missing or unusable are → the Host falls clean
 * on his Default back (analog StubSource/Slot-Fallback).
 */

/** Token-Override a UI-Packs: only the fields, the a declarative Pack set may (Spec §5.3). */
data class TokenOverride(val accent: Color?, val cornerRadius: Dp?)

/**
 * Builds out [UiPackSpec.iconRemap] a [IconPack]. Meaning per Entry: "render the Semantics the
 * Key-IconKeys with the Hyphen the Value-IconKeys". Invalid IconKey-Namen (Key OR Value)
 * are discarded  -  no Crash. `null`, if no valid Entries remaining stay (→ DefaultIconPack).
 */
fun UiPackSpec.toIconPack(): IconPack? {
    val remap: Map<IconKey, IconKey> = iconRemap.mapNotNull { (from, to) ->
        val fromKey = IconKey.entries.firstOrNull { it.name == from } ?: return@mapNotNull null
        val toKey = IconKey.entries.firstOrNull { it.name == to } ?: return@mapNotNull null
        fromKey to toKey
    }.toMap()
    if (remap.isEmpty()) return null
    return IconPack { key -> remap[key]?.let { DefaultIconPack.resolve(it) } }
}

/**
 * Translated [UiPackSpec.navStyle] in a [ShellDescriptor], the the Form-Factor-Default overwrites.
 * `null`, if no/a invalid navStyle set is (→ Form-Factor-Default remains).
 */
fun UiPackSpec.shellOverride(): ShellDescriptor? {
    val style = navStyle?.let { name -> ShellNavStyle.entries.firstOrNull { it.name == name } } ?: return null
    return ShellDescriptor(style)
}

/**
 * Translated the theme-Section in a [TokenOverride]. Accent as `#RRGGBB`/`RRGGBB` tolerant parsed
 * (invalid → null), Corner on 0..32 dp clamped. `null`, if no theme-fields set are.
 * The **E-Ink-Gate** (Accent only at `allowsAccentColor`) lies NOT here, but host-forced in
 * [com.inkleaf.app.ui.theme.KomgaReaderTheme]  -  this Converter is pure.
 */
fun UiPackSpec.tokenOverride(): TokenOverride? {
    val accent = accentHex?.let(::parseHexColor)
    val corner = cornerRadiusDp?.coerceIn(0, 32)?.dp
    if (accent == null && corner == null) return null
    return TokenOverride(accent, corner)
}

/** Parses `#RRGGBB` or `RRGGBB` in a [Color]; `null` at invalid Format. Rein, without Android. */
fun parseHexColor(hex: String): Color? {
    val cleaned = hex.removePrefix("#")
    if (cleaned.length != 6) return null
    val rgb = cleaned.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or rgb)
}
