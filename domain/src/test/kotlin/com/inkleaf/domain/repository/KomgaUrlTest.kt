package com.inkleaf.domain.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KomgaUrlTest {

    @Test
    fun `normalizes URL without path`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("https://komga.intern.gg-tech.work"),
        )
    }

    @Test
    fun `normalizes URL with trailing slash`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("https://komga.intern.gg-tech.work/"),
        )
    }

    @Test
    fun `keeps complete API path with slash unchanged`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("https://komga.intern.gg-tech.work/api/v1/"),
        )
    }

    @Test
    fun `appends slash to API path without trailing slash`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("https://komga.intern.gg-tech.work/api/v1"),
        )
    }

    @Test
    fun `adds missing https scheme`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("komga.intern.gg-tech.work"),
        )
    }

    @Test
    fun `trims whitespace at the start and end`() {
        assertEquals(
            "https://komga.intern.gg-tech.work/api/v1/",
            KomgaUrl.normalize("  https://komga.intern.gg-tech.work  "),
        )
    }
}
