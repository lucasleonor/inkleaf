package com.inkleaf.data.plugin.repo

import com.inkleaf.data.db.PluginRepoDao
import com.inkleaf.data.db.PluginRepoEntity
import com.inkleaf.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A configured repo source (official or user-added). [id] = null for the official repo. */
data class RepoSource(val id: Long?, val url: String, val name: String, val official: Boolean)

/**
 * Manages the active repo sources: the official repo (constant + toggle) plus the user-added
 * user-added ([PluginRepoDao]). Pure management — no network.
 */
class RepoStore(
    private val dao: PluginRepoDao,
    private val settings: SettingsRepository,
) {
    /** All active repos (official first, if enabled), reactive. */
    fun observeActive(): Flow<List<RepoSource>> =
        combine(dao.observeAll(), settings.officialRepoEnabled) { userRepos, officialOn ->
            buildList {
                if (officialOn) add(RepoSource(null, PluginRepoDefaults.OFFICIAL_URL, PluginRepoDefaults.OFFICIAL_NAME, official = true))
                userRepos.forEach { add(RepoSource(it.id, it.url, it.name ?: it.url, official = false)) }
            }
        }

    suspend fun addUserRepo(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotBlank()) dao.insert(PluginRepoEntity(url = trimmed))
    }

    suspend fun removeUserRepo(id: Long) = dao.delete(id)

    suspend fun setOfficialEnabled(enabled: Boolean) = settings.setOfficialRepoEnabled(enabled)

    /** After successfully loading the index, record the readable repo name for a user repo URL. */
    suspend fun rememberName(url: String, name: String) = dao.setName(url, name.ifBlank { null })
}
