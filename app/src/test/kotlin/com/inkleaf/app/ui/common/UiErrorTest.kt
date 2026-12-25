package com.inkleaf.app.ui.common

import com.inkleaf.domain.render.DocumentOpenException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.FileNotFoundException
import java.io.IOException

class UiErrorTest {

    @Test fun `HTTP 401 maps to UNAUTHORIZED, detail raw`() {
        val e = uiErrorOf(RuntimeException("HTTP 401 Unauthorized"))
        assertEquals(ErrorKind.UNAUTHORIZED, e.kind)
        assertEquals("HTTP 401 Unauthorized", e.detail)
    }

    @Test fun `HTTP 403 maps to FORBIDDEN`() {
        assertEquals(ErrorKind.FORBIDDEN, uiErrorOf(RuntimeException("HTTP 403 Forbidden")).kind)
    }

    @Test fun `HTTP 404 maps to NOT_FOUND`() {
        assertEquals(ErrorKind.NOT_FOUND, uiErrorOf(RuntimeException("HTTP 404 Not Found")).kind)
    }

    @Test fun `HTTP 500 maps to SERVER`() {
        assertEquals(ErrorKind.SERVER, uiErrorOf(RuntimeException("HTTP 500 Internal Server Error")).kind)
    }

    @Test fun `HTTP 503 maps to SERVER`() {
        assertEquals(ErrorKind.SERVER, uiErrorOf(RuntimeException("HTTP 503 Service Unavailable")).kind)
    }

    @Test fun `RuntimeException with IOException cause without code becomes NO_CONNECTION`() {
        val cause = IOException("connection refused")
        val e = uiErrorOf(RuntimeException("Wrapper", cause))
        assertEquals(ErrorKind.NO_CONNECTION, e.kind)
        assertEquals("Wrapper", e.detail)
    }

    @Test fun `direct IOException becomes NO_CONNECTION`() {
        val e = uiErrorOf(IOException("Failed to connect to /10.0.2.2:25600"))
        assertEquals(ErrorKind.NO_CONNECTION, e.kind)
        assertEquals("Failed to connect to /10.0.2.2:25600", e.detail)
    }

    @Test fun `null becomes UNKNOWN with empty detail`() {
        val e = uiErrorOf(null)
        assertEquals(ErrorKind.UNKNOWN, e.kind)
        assertEquals("", e.detail)
    }

    @Test fun `generic error without code and without IO becomes UNKNOWN`() {
        val e = uiErrorOf(Exception("weird"))
        assertEquals(ErrorKind.UNKNOWN, e.kind)
        assertEquals("weird", e.detail)
    }

    @Test fun `other 4xx code becomes UNKNOWN`() {
        assertEquals(ErrorKind.UNKNOWN, uiErrorOf(RuntimeException("HTTP 418 I'm a teapot")).kind)
    }

    @Test fun `DocumentOpenException with FileNotFoundException cause becomes FILE_ERROR, not NOT_FOUND`() {
        val e = uiErrorOf(DocumentOpenException("cannot open local file", FileNotFoundException("/data/books/1.cbz")))
        assertEquals(ErrorKind.FILE_ERROR, e.kind)
    }

    @Test fun `FileNotFoundException without DocumentOpenException in the chain stays NOT_FOUND`() {
        val e = uiErrorOf(RuntimeException("wrapper", FileNotFoundException("missing")))
        assertEquals(ErrorKind.NOT_FOUND, e.kind)
    }
}
