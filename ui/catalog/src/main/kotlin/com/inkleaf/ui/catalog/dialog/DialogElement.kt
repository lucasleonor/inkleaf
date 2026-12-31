package com.inkleaf.ui.catalog.dialog

import androidx.compose.runtime.Composable

/**
 * Internal platform implementation behind [AdaptiveDialog]. One implementation per UI
 * form-factor, each in its own file; `internal` keeps them invisible outside `:ui:catalog`.
 */
internal interface DialogElement {

    /** Renders the dialog described by [spec] in this platform's look. */
    @Composable
    fun Show(spec: AdaptiveDialogSpec)
}
