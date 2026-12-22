package com.inkleaf.app.i18n

import androidx.compose.runtime.staticCompositionLocalOf

/** Provides the currently active [Strings] to every composable. Default: system locale, EN fallback. */
val LocalStrings = staticCompositionLocalOf<Strings> { StringsDe }
