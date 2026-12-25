package com.inkleaf.app.ui.plugins

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig

/** What at Re-Scan cleaned are must, because the associated Plugin-APK uninstalled was. */
data class PrunePlan(
    val presetPackagesToDrop: List<String>,
    val sourceConfigIdsToRemove: List<Long>,
)

/**
 * Pure Cleanup-Planner for uninstalled Plugin-APKs (Uninstall provides no reliable
 * Callback → Re-Scan at Tab-`onResume`). [installedPackages] = current installed, ABI-
 * compatible Plugin-Packages (Sources ∪ Presets). Everything, what in the DB tagged/configured is,
 * but no longer installed, becomes marked as Clean.
 */
fun planPluginPrune(
    installedPackages: Set<String>,
    taggedPresetPackages: List<String>,
    pluginSourceConfigs: List<ServerConfig>,
): PrunePlan {
    val presetDrop = taggedPresetPackages.distinct().filter { it !in installedPackages }
    val sourceRemove = pluginSourceConfigs
        .filter { it.kind == SourceKind.PLUGIN }
        .filter { (it.extras["__pkg"] ?: return@filter false) !in installedPackages }
        .map { it.id }
    return PrunePlan(presetDrop, sourceRemove)
}
