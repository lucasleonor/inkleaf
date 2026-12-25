package com.inkleaf.data.plugin.repo

import kotlinx.serialization.json.Json
import java.net.URI

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** Parses a `repo.json` index. Returns null when the JSON is not an index object/is broken.
 *  Individual entries missing a mandatory field (packageName/apkUrl/fingerprint/versionCode>0) are discarded. */
fun parseRepoIndex(text: String): RepoIndex? {
    val idx = runCatching { json.decodeFromString(RepoIndex.serializer(), text) }.getOrNull() ?: return null
    val valid = idx.plugins.filter {
        it.packageName.isNotBlank() && it.apkUrl.isNotBlank() && it.fingerprint.isNotBlank() && it.versionCode > 0
    }
    return idx.copy(plugins = valid)
}

/** Resolves a repo-relative URL against the base of [repoUrl]; an absolute http(s) URL is returned unchanged.
 *  Generic for apkUrl/previewUrl/readmeUrl. */
fun resolveRepoUrl(repoUrl: String, urlOrPath: String): String {
    if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) return urlOrPath
    return URI(repoUrl).resolve(urlOrPath).toString()
}

/** Maps the index `type` to [PluginKind]; unknown → SOURCE (conservative). */
fun pluginKindOf(type: String): PluginKind = when {
    type.equals("preset", ignoreCase = true) -> PluginKind.PRESET
    type.equals("language", ignoreCase = true) -> PluginKind.LANGUAGE
    type.equals("reader_preset", ignoreCase = true) -> PluginKind.READER_PRESET
    type.equals("ui_pack", ignoreCase = true) -> PluginKind.UI_PACK
    type.equals("panel_model", ignoreCase = true) -> PluginKind.PANEL_MODEL
    type.equals("font", ignoreCase = true) -> PluginKind.FONT
    else -> PluginKind.SOURCE
}

/** Dedup by packageName, keeps the entry with the highest versionCode (incl. repo origin). */
fun mergeRepoEntries(all: List<BrowsableEntry>): List<BrowsableEntry> =
    all.groupBy { it.entry.packageName }
        .map { (_, group) -> group.maxBy { it.entry.versionCode } }

/** State of an entry relative to the installed package (null = not installed). */
fun installState(entryVersionCode: Long, installedVersionCode: Long?): InstallState = when {
    installedVersionCode == null -> InstallState.NOT_INSTALLED
    installedVersionCode >= entryVersionCode -> InstallState.INSTALLED
    else -> InstallState.UPDATE_AVAILABLE
}

/** SHA-256 hex without colons/whitespace, lowercase. */
fun normalizeFingerprint(s: String): String =
    s.filterNot { it == ':' || it.isWhitespace() }.lowercase()

/** True when the index fingerprint and APK cert SHA are equal after normalization. */
fun fingerprintMatches(indexFingerprint: String, apkCertSha256: String): Boolean =
    normalizeFingerprint(indexFingerprint) == normalizeFingerprint(apkCertSha256)
