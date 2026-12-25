package com.inkleaf.data.plugin.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Loads repo indices + APKs over HTTPS. Pure I/O (no parsing, no install logic) —
 * verification/installation is done by the PluginInstaller. All calls on IO.
 */
class PluginRepoClient(private val http: OkHttpClient) {

    /** Loads the index text; null on network/HTTP error (caller skips the repo). */
    suspend fun fetchIndex(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    /** Fetches arbitrary text (e.g. README markdown); null on network/HTTP error. */
    suspend fun fetchText(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    /** Downloads [url] to [dest]; true on success. On error [dest] is deleted. */
    suspend fun download(url: String, dest: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                dest.outputStream().use { out -> body.byteStream().copyTo(out) }
                true
            }
        }.getOrElse { dest.delete(); false }
    }
}
