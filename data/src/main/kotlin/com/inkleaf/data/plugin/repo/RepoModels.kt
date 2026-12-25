package com.inkleaf.data.plugin.repo

import kotlinx.serialization.Serializable

/** Plugin type in the repo index (only for label/filter — install is the same for both). */
enum class PluginKind { SOURCE, PRESET, LANGUAGE, READER_PRESET, UI_PACK, PANEL_MODEL, FONT }

/** Install state of an index entry relative to the installed package. */
enum class InstallState { NOT_INSTALLED, INSTALLED, UPDATE_AVAILABLE }

/** A `repo.json` index. Unknown fields are ignored when parsing (forward-compatible). */
@Serializable
data class RepoIndex(
    val name: String = "",
    val plugins: List<RepoPluginEntry> = emptyList(),
)

/** A single plugin entry in the index. Defaults allow tolerant parsing; mandatory fields
 *  are checked in [parseRepoIndex] (empty → entry discarded). */
@Serializable
data class RepoPluginEntry(
    val packageName: String = "",
    val name: String = "",
    val description: String = "",
    val type: String = "source",
    val abiVersion: Int = 0,
    val versionCode: Long = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val fingerprint: String = "",
    /** Optional repo-relative or absolute URL of a preview image. */
    val previewUrl: String = "",
    /** Optional repo-relative or absolute URL of a README/description document. */
    val readmeUrl: String = "",
    /** Optional SPDX license identifier (e.g. "OFL-1.1"). */
    val license: String = "",
)

/** A merged, display-ready entry with repo origin. */
data class BrowsableEntry(
    val entry: RepoPluginEntry,
    val repoName: String,
    val repoUrl: String,
    val kind: PluginKind,
)
