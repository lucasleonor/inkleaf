package com.inkleaf.app.ui.components

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * "To Library"-Action: clears the Navigations-Stack until the graph root and brings the
 * Home/Library-Screen again after top  -  from **each** Detail-Screen out reachable, without the
 * Callback through each Route-Signature to thread.
 *
 * From App-Scaffold ([com.inkleaf.app.MainActivity]) to the NavHost provided (same
 * Home-Navigation how the Reader-`onHome`). Default = No-Op, so Previews/Tests without Navigation
 * compose. Consumer read `LocalOnHome.current` (e.g. the Home-Button in Series-Detail-Header).
 */
val LocalOnHome = staticCompositionLocalOf<() -> Unit> { {} }
