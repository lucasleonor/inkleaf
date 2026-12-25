package com.inkleaf.data.plugin.repo

/** Type filter of the plugins tab (chip "All/Sources/Presets/Languages/Reader presets"). */
enum class PluginTypeFilter { ALL, SOURCES, PRESETS, LANGUAGES, READER_PRESETS, UI_PACKS, PANEL_MODELS, FONTS }

/** A browser row: merged entry + derived install state + ABI compatibility. */
data class BrowserRow(
    val item: BrowsableEntry,
    val state: InstallState,
    val compatible: Boolean,
)

/** Source-agnostic view of an installed plugin APK (source OR preset). */
data class InstalledEntry(
    val packageName: String,
    val displayName: String,
    val kind: PluginKind,
)

/** Filtering result: both sections + whether a divider belongs between them. */
data class VisibleRows(
    val installed: List<InstalledEntry>,
    val discovered: List<BrowserRow>,
    val showDivider: Boolean,
)

private fun PluginKind.matches(filter: PluginTypeFilter): Boolean = when (filter) {
    PluginTypeFilter.ALL -> true
    PluginTypeFilter.SOURCES -> this == PluginKind.SOURCE
    PluginTypeFilter.PRESETS -> this == PluginKind.PRESET
    PluginTypeFilter.LANGUAGES -> this == PluginKind.LANGUAGE
    PluginTypeFilter.READER_PRESETS -> this == PluginKind.READER_PRESET
    PluginTypeFilter.UI_PACKS -> this == PluginKind.UI_PACK
    PluginTypeFilter.PANEL_MODELS -> this == PluginKind.PANEL_MODEL
    PluginTypeFilter.FONTS -> this == PluginKind.FONT
}

/**
 * Pure filtering of the plugins tab: apply type chip + search text to installed AND discovered.
 * Installed stay on top; an already installed entry disappears from the discovered list below
 * (it is already listed above) — an available update [InstallState.UPDATE_AVAILABLE] however remains
 * visible below, because it is action-relevant. The divider only appears when, after filtering, BOTH
 * sections have content (no floating line over an empty area).
 */
fun visibleRows(
    installed: List<InstalledEntry>,
    discovered: List<BrowserRow>,
    query: String,
    typeFilter: PluginTypeFilter,
): VisibleRows {
    val q = query.trim()
    val filteredInstalled = installed.filter {
        it.kind.matches(typeFilter) && (q.isBlank() || it.displayName.contains(q, ignoreCase = true))
    }
    val filteredDiscovered = discovered.filter {
        it.state != InstallState.INSTALLED &&
            it.item.kind.matches(typeFilter) && (
            q.isBlank() ||
                it.item.entry.name.contains(q, ignoreCase = true) ||
                it.item.entry.description.contains(q, ignoreCase = true)
        )
    }
    return VisibleRows(filteredInstalled, filteredDiscovered, showDivider = filteredInstalled.isNotEmpty() && filteredDiscovered.isNotEmpty())
}
