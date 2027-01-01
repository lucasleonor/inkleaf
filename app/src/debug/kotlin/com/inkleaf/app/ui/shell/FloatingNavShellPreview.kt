package com.inkleaf.app.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.inkleaf.app.ui.components.BottomNavItem
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.AuroraPack
import com.inkleaf.ui.theme.LocalDesignTokens

/**
 * Swap proof: [FloatingNavBar] renders with the Aurora look (cobalt accent, shadow depth,
 * rounded pill). Debug/preview only, no user setting.
 */
@Preview(name = "Aurora FloatingNavBar")
@Composable
private fun FloatingNavBarPreview() {
    MaterialTheme(colorScheme = AuroraPack.colorScheme(dark = true)) {
        CompositionLocalProvider(LocalDesignTokens provides AuroraPack.designTokens(dark = true)) {
            Surface(color = MaterialTheme.colorScheme.background) {
                FloatingNavBar(
                    items = listOf(
                        BottomNavItem(AppIcons.Library, "Library"),
                        BottomNavItem(AppIcons.Bookmark, "Collections"),
                        BottomNavItem(AppIcons.Settings, "Settings"),
                    ),
                    selectedIndex = 0,
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
