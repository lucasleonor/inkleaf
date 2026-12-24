package com.inkleaf.app.data

import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.source.komga.KomgaSource
import com.inkleaf.source.komga.KomgaSourceFactory
import javax.inject.Inject
import javax.inject.Singleton

/** Baut aus einer persistierten [ServerConfig] eine [KomgaSource]. Null = nicht verbunden. */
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
