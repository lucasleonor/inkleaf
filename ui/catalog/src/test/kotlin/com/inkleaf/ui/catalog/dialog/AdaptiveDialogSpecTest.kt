package com.inkleaf.ui.catalog.dialog

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Contract of the sealed [AdaptiveDialogSpec]: button lists per dialog kind, and the explicit
 * system-dismiss behavior (back / outside tap) of each kind.
 */
class AdaptiveDialogSpecTest {

    private val content: @Composable ColumnScope.() -> Unit = {}

    @Test
    fun `info has a single full-width button and system dismiss does not fire the button`() {
        var fired = false
        val spec = AdaptiveDialogSpec.Info(
            title = "Info",
            button = DialogButtonSpec("OK") { fired = true },
            content = content,
        )
        assertEquals(1, spec.buttons.size)
        assertTrue(spec.singleAction)
        assertTrue(spec.dismissOnSystemAction)
        spec.onSystemDismiss()
        assertFalse(fired, "system dismiss on Info must only close, never fire the button")
    }

    @Test
    fun `choice has two buttons and system dismiss acts as the dismiss button`() {
        var dismissed = false
        var confirmed = false
        val spec = AdaptiveDialogSpec.Choice(
            title = "Delete?",
            dismissButton = DialogButtonSpec("Cancel") { dismissed = true },
            confirmButton = DialogButtonSpec("Delete") { confirmed = true },
            content = content,
        )
        assertEquals(listOf("Cancel", "Delete"), spec.buttons.map { it.label })
        assertFalse(spec.singleAction)
        assertTrue(spec.dismissOnSystemAction)
        spec.onSystemDismiss()
        assertTrue(dismissed)
        assertFalse(confirmed, "system dismiss must never fire the confirm action")
    }

    @Test
    fun `forced choice disables system dismiss entirely`() {
        var dismissed = false
        val spec = AdaptiveDialogSpec.ForcedChoice(
            title = "Delete?",
            dismissButton = DialogButtonSpec("Cancel") { dismissed = true },
            confirmButton = DialogButtonSpec("Delete") {},
            content = content,
        )
        assertFalse(spec.dismissOnSystemAction)
        spec.onSystemDismiss()
        assertFalse(dismissed)
        assertEquals(2, spec.buttons.size)
    }

    @Test
    fun `confirm enabled flag is carried through`() {
        val spec = AdaptiveDialogSpec.Choice(
            title = "T",
            dismissButton = DialogButtonSpec("Cancel") {},
            confirmButton = DialogButtonSpec("OK") {},
            confirmEnabled = false,
            content = content,
        )
        assertFalse(spec.confirmEnabled)
    }

    @Test
    fun `button spec requires both label and action`() {
        val button = DialogButtonSpec(label = "OK", onClick = {})
        assertEquals("OK", button.label)
    }
}
