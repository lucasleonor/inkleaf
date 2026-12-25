package com.inkleaf.data.plugin.repo

/**
 * The official plugin repo (collection repo `Gabriel-Graf/KomgaReaderPlugins`, `repo.json` on `main`
 * via GitHub-Raw). Deliberately a constant (no DB seed): the URL swap is a one-line edit,
 * without migration/seed pitfall. Can be disabled in the browser via the settings flag `official_repo_enabled`.
 */
object PluginRepoDefaults {
    const val OFFICIAL_NAME = "Komga Reader Official"
    const val OFFICIAL_URL = "https://raw.githubusercontent.com/Gabriel-Graf/KomgaReaderPlugins/main/repo.json"
}
