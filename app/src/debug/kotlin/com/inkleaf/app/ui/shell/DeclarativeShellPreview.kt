package com.inkleaf.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.app.ui.theme.KomgaReaderTheme
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.shell.AppShellState
import com.inkleaf.ui.shell.ShellDescriptor
import com.inkleaf.ui.shell.ShellDestination
import com.inkleaf.ui.shell.ShellDestinationId
import com.inkleaf.ui.shell.ShellNavStyle

/**
 * Swap proof: the **same** [AppShellState] is rendered once as a drawer and once as a bottom-bar
 * skeleton — only the [ShellDescriptor] switches the skeleton. Proves the 1→3 path in-tree: an
 * external pack (L2) would only have to supply the descriptor, the renderer ([DeclarativeShell]) stays.
 * Debug/preview only, no user setting.
 */
private fun previewShellState(): AppShellState {
    val destinations = listOf(
        ShellDestination(ShellDestinationId.LIBRARY, AppIcons.Library, "Library", header = null) {
            Box(Modifier.fillMaxSize()) { Text("Library content", Modifier.padding(16.dp)) }
        },
        ShellDestination(ShellDestinationId.COLLECTIONS, AppIcons.Bookmark, "Collections", header = null) {
            Box(Modifier.fillMaxSize()) { Text("Collections content", Modifier.padding(16.dp)) }
        },
    )
    return AppShellState(
        destinations = destinations,
        selectedId = ShellDestinationId.LIBRARY,
        onSelect = {},
    )
}

@Preview(name = "DeclarativeShell — Drawer vs. Bottom-Bar", widthDp = 800, heightDp = 480)
@Composable
private fun DeclarativeShellSwapPreview() {
    KomgaReaderTheme {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize()) {
                DeclarativeShell(ShellDescriptor(ShellNavStyle.DRAWER)).Render(previewShellState())
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                DeclarativeShell(ShellDescriptor(ShellNavStyle.BOTTOM_BAR)).Render(previewShellState())
            }
        }
    }
}
