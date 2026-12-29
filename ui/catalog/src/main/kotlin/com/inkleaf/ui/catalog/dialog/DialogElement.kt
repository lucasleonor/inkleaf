package com.inkleaf.ui.catalog.dialog

import androidx.compose.runtime.Composable
import com.inkleaf.ui.catalog.uitype.UiType

/**
 * Internal platform implementation behind [AdaptiveDialog]. One implementation per [UiType],
 * each in its own file; `internal` keeps them invisible outside `:ui:catalog`.
 *
 * The [forUiType] factory is a pure function so the delegation is unit-testable without a
 * compose runtime (this module runs plain JUnit, no Robolectric).
 */
internal interface DialogElement {

    /** Renders the dialog described by [spec] in this platform's look. */
    @Composable
    fun Show(spec: AdaptiveDialogSpec)

    companion object {
        /** Resolves the element for [uiType]; exhaustive over [UiType], so a new form-factor fails to compile here. */
        fun forUiType(uiType: UiType): DialogElement = when (uiType) {
            UiType.EINK -> EinkDialogElement
            UiType.SMARTPHONE -> SmartphoneDialogElement
        }
    }
}
