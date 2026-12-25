package com.inkleaf.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.slots.resolveSlots
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.SettingsSection
import com.inkleaf.ui.slots.SettingsSectionId
import com.inkleaf.ui.slots.SettingsSlot
import com.inkleaf.ui.slots.SettingsState
import com.inkleaf.ui.slots.UiSlotPack
import com.inkleaf.ui.theme.EinkTokens

/**
 * Swap proof: an alternative settings skeleton — a **flat single-scroll list** of all
 * sections (title header + `section.content(query)` one below another, without sidebar/accordion),
 * which arranges the same [SettingsState] surface differently without touching a single call site.
 * Demonstrates that a UI pack can replace the settings layout via the `settings` region while the
 * call sites still call `SettingsScreen(...)` unchanged. ONLY debug/preview, not a user setting.
 */
@Composable
fun AlternativeSettings(state: SettingsState) {
    val visible = if (state.query.isBlank()) {
        state.sections
    } else {
        state.sections.filter { sectionMatches(it.searchTerms, state.query) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(EinkTokens.screenPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        visible.forEach { section ->
            Text(section.title, style = MaterialTheme.typography.titleLarge)
            // section.scrollable is deliberately ignored in this swap proof (no scrollable=false
            // section in the fake state). Production packs must evaluate scrollable (cf. DefaultSettings).
            section.content(state.query)
        }
    }
}

/**
 * Shows that the same [SettingsState] surface, via a pack with an alternative `settings` slot,
 * renders the [AlternativeSettings] skeleton — same surface, different layout, call site
 * unchanged. Fed with a small fake [SettingsState] (dummy sections), since `hiltViewModel()` is
 * not available in previews.
 */
@Preview(widthDp = 1264, heightDp = 600)
@Composable
private fun AlternativeSettingsPreview() {
    val alternative: SettingsSlot = { state -> AlternativeSettings(state) }
    val fakeState = SettingsState(
        sections = listOf(
            SettingsSection(
                id = SettingsSectionId.APPEARANCE,
                icon = AppIcons.Contrast,
                title = "Appearance",
                searchTerms = listOf("Appearance"),
                content = { Text("Content of the Appearance section.") },
            ),
            SettingsSection(
                id = SettingsSectionId.ABOUT,
                icon = AppIcons.Info,
                title = "About",
                searchTerms = listOf("About"),
                content = { Text("Content of the About section.") },
            ),
        ),
        query = "",
    )
    CompositionLocalProvider(
        LocalResolvedSlots provides resolveSlots(UiSlotPack(settings = alternative)),
    ) {
        LocalResolvedSlots.current.settings(fakeState)
    }
}
