package com.inkleaf.app.ui.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import com.inkleaf.ui.icons.AppIcons

/**
 * Uniform Title: Title left (optional Back-Arrow), Action-Icons right.
 * **Addressable Chrome-Building**  -  one place for the Header-Look instead per Screen a own
 * `TopAppBar` (SeriesDetail, Settings-Subpages, …). A later UI-Pack replaces exact this
 * Region (Target modular UI, `big-picture-and-goals.md`), without every Screen to.
 *
 * @param onBack `null` = no Back-Arrow (Top-Level-Screen). Otherwise Hardware-Back-equivalent Action.
 * @param actions right Action-Icons (only **functioning** Actions, no Dead-Buttons).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StandardTopAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.Back, contentDescription = null)
                }
            }
        },
        actions = actions,
    )
}
