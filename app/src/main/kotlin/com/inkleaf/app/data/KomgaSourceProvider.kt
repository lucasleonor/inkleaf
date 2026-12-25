package com.inkleaf.app.data

import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.source.komga.KomgaSource
import com.inkleaf.source.komga.KomgaSourceFactory
import javax.inject.Inject
import javax.inject.Singleton

/** Builds out a persisted [ServerConfig] a [KomgaSource]. Null = not connected. */
@Singleton
class KomgaSourceProvider @Inject constructor() {
    fun from(config: ServerConfig?): KomgaSource? = config?.let {
        runCatching {
            KomgaSourceFactory.create(
                name = it.name,
                baseUrl = it.baseUrl,
                apiKey = it.apiKey,
                username = it.username,
                password = it.password,
            )
        }.getOrNull()
    }
}
