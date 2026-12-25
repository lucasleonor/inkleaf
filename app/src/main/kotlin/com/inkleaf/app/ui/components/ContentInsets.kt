package com.inkleaf.app.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Lower Free, the scrolling Contents as `contentPadding` reserve should, so their
 * **last Items over the floating Bottom-Menubar free stand**  -  while the Content itself
 * full until to Bottom suffices and **behind the transparent Margins the Bar shines**.
 *
 * From App-Scaffold ([com.inkleaf.app.ui.home.HomeScreen]) on the measured Bar-Height set.
 * A Scroller liest `LocalContentBottomInset.current` in his `contentPadding(bottom = …)`.
 * Default 0  -  Screens without overlaying Bar stay untouched.
 */
val LocalContentBottomInset = compositionLocalOf { 0.dp }
