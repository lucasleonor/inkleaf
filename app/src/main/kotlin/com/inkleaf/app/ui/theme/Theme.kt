package com.inkleaf.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.inkleaf.app.ui.components.LocalDisplayBehavior
import com.inkleaf.app.ui.pack.TokenOverride
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.UiSlotPack
import com.inkleaf.ui.theme.LocalDesignTokens
import com.inkleaf.ui.theme.LocalUiPack
import com.inkleaf.ui.theme.UiPack
import com.inkleaf.ui.theme.UiPackRegistry

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/**
 * Host-Theme: selects the [UiPack] the current Device ([LocalDisplayBehavior] → [packFor]) and
 * renders whose full Schema/Tokens/Shapes/Typo. The three Platforms (mono E-Ink · Kaleido · LCD)
 * are three Packs behind a Seam  -  no Fork. Motion/Shadow stay over the Axes
 * host-forced; the Pack provides only the Look. Default mono = reiner E-Ink-Look on the Target.
 */
@Composable
fun KomgaReaderTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    slotPack: UiSlotPack = UiSlotPack(),
    tokenOverride: TokenOverride? = null,
    externalPack: UiPack? = null,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val behavior = LocalDisplayBehavior.current
    val devicePack = UiPackRegistry.forBehavior(behavior)
    // External Full-Theme-Pack (Phase 2) replaces the Device-Pack  -  ONLY if the Device Color
    // allowed (`allowsAccentColor`). Today is the: Smartphone-Mode yes, **E-Ink-Mode (mono) no**  -  there
    // remains the S/W-Pack (`displayBehaviorFor`: EINK→allowsAccentColor=false). A future Color-E-Ink-Profile
    // with allowsAccentColor=true would the Pack aware through.
    val pack = if (behavior.allowsAccentColor) externalPack ?: devicePack else devicePack
    // Token-Override a external UI-Packs (L2) on the device-selected Tokens apply:
    // Corner always applies (invariant-neutral); the **Accent** is E-Ink-host-forced  -  only if the
    // Device Accent allowed (mono E-Ink ignored him, remains Schwarz). onAccent remains from Pack.
    val baseTokens = pack.designTokens(dark)
    val tokens = tokenOverride?.let { o ->
        baseTokens.copy(
            accent = if (behavior.allowsAccentColor) o.accent ?: baseTokens.accent else baseTokens.accent,
            cornerRadius = o.cornerRadius ?: baseTokens.cornerRadius,
        )
    } ?: baseTokens
    MaterialTheme(
        colorScheme = pack.colorScheme(dark),
        shapes = pack.shapes,
        typography = pack.typography,
    ) {
        CompositionLocalProvider(
            LocalUiPack provides pack,
            LocalDesignTokens provides tokens,
            // Slot-Seam: the active Slot-Pack resolve (missing Regions → Default). By default these are
            // the bundled Pack; a alternatives Pack ([slotPack]) replaces individual Regions,
            // without that the Consumer (Call-Sites bottom) itself change. Motion/Accent stay over
            // the above Locals **host-forced**  -  a Slot provides only Content, never the Policy.
            LocalResolvedSlots provides resolveSlots(slotPack),
            content = content,
        )
    }
}
