package com.inkleaf.ui.slots

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** The individual settings sections. Order = sidebar/accordion order. */
enum class SettingsSectionId { CONNECTION, APPEARANCE, COLOR_FILTER, READER, EINK_DYNAMICS, DOWNLOADS, LANGUAGE, STATISTICS, ABOUT }

/**
 * A settings section: metadata + search terms + its content.
 *
 * @param scrollable false when the section manages its own scrolling (e.g. color filter
 *   pins the preview and scrolls only the sliders) — the host then provides a bound height
 *   instead of scrolling itself.
 */
data class SettingsSection(
    val id: SettingsSectionId,
    val icon: ImageVector,
    val title: String,
    val searchTerms: List<String>,
    val scrollable: Boolean = true,
    /** true = small "dirty" dot on the section icon (e.g. "About" when an app update is ready). */
    val badge: Boolean = false,
    val content: @Composable (query: String) -> Unit,
)
