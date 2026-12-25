package com.inkleaf.app.ui.icons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.theme.KomgaReaderTheme
import com.inkleaf.ui.icons.ActiveIconPack
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.icons.DefaultIconPack
import com.inkleaf.ui.icons.IconKey
import com.inkleaf.ui.icons.IconPack
import com.inkleaf.ui.icons.LucideIcons

/**
 * **Proof of the icon pack seam — no core refactor needed.** An [AlternativeIconPack] overrides
 * only [IconKey.Home] (→ `Library` glyph) and returns `null` for all other keys; the holder
 * [ActiveIconPack] then falls back to the [DefaultIconPack] per key cleanly. The call sites
 * (`Icon(AppIcons.Home, …)`) do not change — they suddenly show the alt glyph for `Home`,
 * the default for the rest.
 *
 * Deliberately only a **debug/preview path**, **not** a user setting (the pack loader/chooser is
 * target state, L1/L2). Unlike the UI slot previews, the pack is set **process-globally** (spec §2:
 * icons are an app-wide look, not a CompositionLocal). Since [ActiveIconPack] is global state,
 * [IconRaster] sets the pack in a [DisposableEffect] and **restores the previous value in
 * `onDispose`** — otherwise a rendered alternative preview would leak the glyph into other previews
 * of the same process.
 */
private val AlternativeIconPack = IconPack { key ->
    if (key == IconKey.Home) LucideIcons.Library else null
}

@Composable
private fun IconRaster(pack: IconPack) {
    // Set in the body so the `AppIcons.*` read below show the pack glyph in the same composition
    // pass (a global `var` triggers no recomposition — setting it in an effect would come too late).
    ActiveIconPack.current = pack
    // …and reset when leaving the preview, so the global state does not leak into other previews
    // of the same process.
    DisposableEffect(pack) {
        onDispose { ActiveIconPack.current = DefaultIconPack }
    }
    KomgaReaderTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(AppIcons.Home, contentDescription = "Home")
                Icon(AppIcons.Search, contentDescription = "Search")
                Icon(AppIcons.Settings, contentDescription = "Settings")
                Icon(AppIcons.Library, contentDescription = "Library")
            }
            Text("Home left — remaining glyphs from the default pack.")
        }
    }
}

/** Default pack: all glyphs as shipped. */
@Preview(name = "Icon pack · Default", widthDp = 320, heightDp = 160)
@Composable
private fun IconPackDefaultPreview() {
    IconRaster(DefaultIconPack)
}

/** Alternative pack: only `Home` replaced, the rest falls back to the default — same call sites. */
@Preview(name = "Icon pack · Alternative (Home replaced)", widthDp = 320, heightDp = 160)
@Composable
private fun IconPackAlternativePreview() {
    IconRaster(AlternativeIconPack)
}
