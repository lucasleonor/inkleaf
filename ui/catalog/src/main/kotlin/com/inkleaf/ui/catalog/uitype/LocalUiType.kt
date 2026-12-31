package com.inkleaf.ui.catalog.uitype

import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.Composable

/**
 * CompositionLocal providing the current UI form-factor (E-Ink vs Smartphone) to generic elements
 * in `com.inkleaf.ui.catalog` (see the per-element packages such as `com.inkleaf.ui.catalog.dialog`).
 *
 * Defaults to [UiType.EINK] for E-Ink-targeted devices.
 * Should be set once at the root composition in [MainActivity.setContent] using
 * [ProvideUiType].
 */
val LocalUiType: ProvidableCompositionLocal<UiType> = compositionLocalOf(neverEqualPolicy()) {
    UiType.EINK
}

/**
 * Wrapper that sets [LocalUiType] for the given content.
 * Usage in [MainActivity]'s [androidx.activity.compose.setContent] root:
 *
 * ```kotlin
 * ProvideUiType(remember { mutableStateOf(uiType) }) {
 *   AppContent()
 * }
 * ```
 */
@Composable
fun ProvideUiType(
    value: androidx.compose.runtime.State<UiType>,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(LocalUiType provides value.value, content = content)
}
