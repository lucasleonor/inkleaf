package com.inkleaf.source.komga

import okhttp3.Interceptor
import okhttp3.Response

/** Attaches the Komga API key to every request (`X-API-Key`). */
class ApiKeyInterceptor(private val apiKey: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("X-API-Key", apiKey)
            .build()
        return chain.proceed(request)
    }
}
