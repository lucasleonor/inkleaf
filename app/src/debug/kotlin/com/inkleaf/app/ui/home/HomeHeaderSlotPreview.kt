package com.inkleaf.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.inkleaf.ui.slots.HomeHeaderSearch
import com.inkleaf.ui.slots.HomeHeaderState

/**
 * Swap proof: an alternative home header layout (status on top, actions below, menu overlay)
 * that arranges the same [HomeHeaderState] surface differently — without touching tab logic.
 * Demonstrates that a UI pack can replace the whole header. ONLY debug/preview, not a user setting.
 */
@Composable
fun AlternativeHomeHeader(state: HomeHeaderState) {
    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.status()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            state.actions(this)
        }
        state.menu()
    }
}

@Preview(widthDp = 1264, heightDp = 200)
@Composable
private fun AlternativeHomeHeaderPreview() {
    AlternativeHomeHeader(
        HomeHeaderState(
            status = {},
            search = HomeHeaderSearch("", {}, {}, "Search", "", null, null, null),
            filter = null,
            menu = {},
            actions = {},
        ),
    )
}
