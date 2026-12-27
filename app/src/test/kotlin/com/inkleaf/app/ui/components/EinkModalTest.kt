package com.inkleaf.app.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Unit tests for the [EinkModal] -> DialogState mapping ([modalDialogState]): a null dismiss
 * label means a single-action footer, and a null onDismiss falls back to onConfirm.
 */
class EinkModalTest {

    @Test
    fun `null dismissLabel yields single-action dialog and onDismiss falls back to onConfirm`() {
        val onConfirm: () -> Unit = {}
        val state = modalDialogState(
            title = "Size",
            onDismiss = null,
            confirmLabel = "Close",
            onConfirm = onConfirm,
            dismissLabel = null,
            confirmEnabled = true,
            headerAction = null,
            content = {},
        )
        assertTrue(state.singleAction)
        assertSame(onConfirm, state.onDismiss, "system dismiss must behave like the single button")
        assertEquals("Close", state.dismissLabel, "surface still needs a non-null label")
    }

    @Test
    fun `dismissLabel keeps the two-button footer and its own onDismiss`() {
        val onDismiss: () -> Unit = {}
        val onConfirm: () -> Unit = {}
        val state = modalDialogState(
            title = "Delete",
            onDismiss = onDismiss,
            confirmLabel = "Delete",
            onConfirm = onConfirm,
            dismissLabel = "Cancel",
            confirmEnabled = true,
            headerAction = null,
            content = {},
        )
        assertFalse(state.singleAction)
        assertSame(onDismiss, state.onDismiss)
        assertSame(onConfirm, state.onConfirm)
        assertEquals("Cancel", state.dismissLabel)
        assertEquals("Delete", state.confirmLabel)
    }
}
