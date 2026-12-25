package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 Block D — create a collection via the UI (D14, create only; sync separately). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockDCollectionUiTest : UiTestBase() {

    @Test fun d14_create_collection() {
        inject(); seedServers(CiKomga.A); launch()

        composeRule.onNodeWithText("Collections").performClick()
        composeRule.onNodeWithContentDescription("New collection").performClick()
        composeRule.onNodeWithText("Name").performTextInput("My collection")
        composeRule.onNodeWithText("Create").performClick()

        // The new collection must appear in the list.
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("My collection", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
