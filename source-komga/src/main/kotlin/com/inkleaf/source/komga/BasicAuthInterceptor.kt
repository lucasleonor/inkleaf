package com.inkleaf.source.komga

import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.Response

/** Attaches HTTP basic-auth credentials to every request (`Authorization: Basic ...`). */
class BasicAuthInterceptor(private val username: String, private val password: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("Authorization", Credentials.basic(username, password))
            .build()
        return chain.proceed(request)
    }
}
