package com.inkleaf.app.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.header

/**
 * Settings as **full Page over the Reader**  -  same [SettingsScreen] how in
 * Library-Tab (DRY, no Duplicate), only in a [Scaffold] with Header-Bar, whose
 * Back-Arrow ([onBack]) an **first Position links** in the below underlying Reader
 * leads.
 *
 * Session-Copy comes automatic out the Compose-Back-Stack: The `settings`-Route
 * becomes **over** the concrete Reader-Route pushed, also lands `popBackStack()` exact in
 * Reader, out the they opened was. Becomes a other Work opened, arises a new
 * Reader-Route; the old Settings/Reader-Pairing have long been popped → no obsolete
 * Back-Link. The Settings-**Tab** in `HomeScreen` remains untouched (no Back-to-Reader).
 *
 * The Header-Bar runs over the Slot-Seam ([LocalResolvedSlots]) how all Subpages  - 
 * a UI-Pack replaces they consistent. Search remains the Simplicity half the Tab
 * reserved (static title here); the reader entry is a shortcut, no
 * Such-Entry.
 */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Scaffold(
        modifier = modifier,
        topBar = { LocalResolvedSlots.current.header(strings.settingsTitle, onBack) {} },
    ) { padding ->
        SettingsScreen(
            query = "",
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}
