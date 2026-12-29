package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Parameter contract of [AdaptiveDialog] via the pure [adaptiveDialogSpec] builder: which buttons
 * survive, when the footer collapses to a single full-width action, and the system-dismiss fallback.
 */
class AdaptiveDialogSpecTest {

    private val noop: () -> Unit = {}
    private val content: @Composable ColumnScope.() -> Unit = {}

    @Test
    fun `dismiss and confirm together render two buttons`() {
        val spec = adaptiveDialogSpec(
            title = "Delete?",
            onDismiss = noop,
            dismissLabel = "Cancel",
            confirmLabel = "Delete",
            onConfirm = noop,
            content = content,
        )
        assertEquals("Cancel", spec.dismissLabel)
        assertEquals("Delete", spec.confirmLabel)
        assertFalse(spec.singleAction)
    }

    @Test
    fun `null dismiss label collapses to a single full-width confirm`() {
        val spec = adaptiveDialogSpec(
            title = "Info",
            confirmLabel = "OK",
            onConfirm = noop,
            content = content,
        )
        assertNull(spec.dismissLabel)
        assertEquals("OK", spec.confirmLabel)
        assertTrue(spec.singleAction)
    }

    @Test
    fun `null confirm label collapses to a single dismiss action`() {
        val spec = adaptiveDialogSpec(
            title = "Notice",
            onDismiss = noop,
            dismissLabel = "Close",
            content = content,
        )
        assertEquals("Close", spec.dismissLabel)
        assertNull(spec.confirmLabel)
        assertTrue(spec.singleAction)
    }

    @Test
    fun `no labels at all omits the footer but keeps system dismiss working`() {
        val spec = adaptiveDialogSpec(title = "Body only", onDismiss = noop, content = content)
        assertNull(spec.dismissLabel)
        assertNull(spec.confirmLabel)
        assertFalse(spec.singleAction)
        assertSame(noop, spec.onDismissRequest)
    }

    @Test
    fun `button without handler is dropped`() {
        val spec = adaptiveDialogSpec(
            title = "T",
            confirmLabel = "OK", // no onConfirm -> confirm dropped
            onDismiss = noop,
            dismissLabel = "Cancel",
            content = content,
        )
        assertNull(spec.confirmLabel)
        assertEquals("Cancel", spec.dismissLabel)
        assertTrue(spec.singleAction)
    }

    @Test
    fun `system dismiss falls back to confirm when no dismiss handler is given`() {
        val spec = adaptiveDialogSpec(
            title = "T",
            confirmLabel = "OK",
            onConfirm = noop,
            content = content,
        )
        assertSame(noop, spec.onDismissRequest)
    }

    @Test
    fun `confirm enabled flag is carried through`() {
        val spec = adaptiveDialogSpec(
            title = "T",
            confirmLabel = "OK",
            onConfirm = noop,
            confirmEnabled = false,
            content = content,
        )
        assertFalse(spec.confirmEnabled)
    }
}
