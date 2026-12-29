package com.inkleaf.ui.catalog.dialog

import com.inkleaf.ui.catalog.uitype.UiType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream
import kotlin.reflect.KClass

/**
 * Delegation contract (task T2): the generic `AdaptiveDialog` reads `LocalUiType` and delegates to the
 * [DialogElement] implementation chosen by [DialogElement.forUiType] — EINK routes to [EinkDialogElement],
 * SMARTPHONE routes to [SmartphoneDialogElement].
 *
 * The project runs no Robolectric, so compose UI tests cannot execute under `:ui:catalog:test`; the
 * delegation is therefore pinned as a pure function (`forUiType`) that `AdaptiveDialog` must use, which keeps
 * the routing unit-testable without a compose runtime.
 *
 * [EinkDialogElement] and [SmartphoneDialogElement] are `internal` to `:ui:catalog`; this test source set
 * is part of the same module, so it can see them — and any accidental `public` would only be caught by
 * `:app` failing to... not compile — the visibility itself is compiler-enforced outside the module.
 */
class DialogElementDelegationTest {

    @ParameterizedTest(name = "LocalUiType {0} routes to {1}")
    @MethodSource("uiTypeToElement")
    fun `delegation picks the element implementation matching the ui type`(
        uiType: UiType,
        expectedElement: KClass<*>,
    ) {
        // When
        val element = DialogElement.forUiType(uiType)
        // Then
        assertEquals(expectedElement, element::class, "Expected element class to match for $uiType")
    }

    @ParameterizedTest(name = "every UiType {0} resolves to a dialog element")
    @EnumSource(UiType::class)
    fun `every ui type resolves to a dialog element`(uiType: UiType) {
        // When
        val element = DialogElement.forUiType(uiType)
        // Then — a non-exhaustive `when` in forUiType would throw here instead
        assertNotNull(element, "Expected non-null dialog element for $uiType")
    }

    @Test
    fun `eink and smartphone delegate to distinct implementations`() {
        // When
        val eink = DialogElement.forUiType(UiType.EINK)
        val smartphone = DialogElement.forUiType(UiType.SMARTPHONE)
        // Then
        assertNotEquals(eink::class, smartphone::class, "EINK and SMARTPHONE should delegate to different implementations")
    }

    companion object {
        @JvmStatic
        fun uiTypeToElement(): Stream<Arguments> = Stream.of(
            Arguments.of(UiType.EINK, EinkDialogElement::class),
            Arguments.of(UiType.SMARTPHONE, SmartphoneDialogElement::class),
        )
    }
}
