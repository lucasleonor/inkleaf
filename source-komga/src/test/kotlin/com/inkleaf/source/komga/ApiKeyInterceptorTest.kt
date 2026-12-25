package com.inkleaf.source.komga

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiKeyInterceptorTest {

    private val server = MockWebServer()

    @AfterTest fun tearDown() = server.shutdown()

    @Test
    fun `sets the X-API-Key header on every request`() {
        server.enqueue(MockResponse().setBody("ok"))
        val client = OkHttpClient.Builder().addInterceptor(ApiKeyInterceptor("secret123")).build()

        client.newCall(Request.Builder().url(server.url("/api/v1/series")).build()).execute().close()

        val recorded = server.takeRequest()
        assertEquals("secret123", recorded.getHeader("X-API-Key"))
    }
}
