package com.inkleaf.app.ui.detail

import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import com.inkleaf.ui.slots.DetailScaffoldState
import com.inkleaf.ui.slots.HeaderState
import com.inkleaf.ui.slots.LocalResolvedSlots

/**
 * The bundled Default-Renderer the Detail-Scaffold: a Material-[Scaffold] with the Header over
 * the `header`-Slot, the Snackbar-Host and the padding-handed Body. Exact the before in the
 * Detail-Routes duplicated Scaffold  -  consistent.
 */
@Composable
fun DefaultDetailScaffold(state: DetailScaffoldState) {
    Scaffold(
        topBar = {
            LocalResolvedSlots.current.headerSlot(
                HeaderState(state.title, state.onBack, state.actions, state.search),
            )
        },
        snackbarHost = state.snackbarHost,
    ) { padding -> state.content(padding) }
}
