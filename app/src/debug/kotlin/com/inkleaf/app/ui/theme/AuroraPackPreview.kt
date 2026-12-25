package com.inkleaf.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.ui.theme.AuroraPack

/**
 * Swap proof: [AuroraPack] renders with the correct ColorScheme, Shapes and Typography.
 * ONLY debug/preview, not a user setting.
 */
@Preview(name = "Aurora dark")
@Preview(name = "Aurora light")
@Composable
private fun AuroraPackPreview() {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = AuroraPack.colorScheme(dark),
        shapes = AuroraPack.shapes,
        typography = AuroraPack.typography,
    ) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Library",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
