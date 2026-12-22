package com.inkleaf.app.i18n

import androidx.compose.runtime.staticCompositionLocalOf

/** Provides the currently active [Strings] to every composable. Default: German; MainActivity overrides with the resolved language. */
val LocalStrings = staticCompositionLocalOf<Strings> { StringsDe }
