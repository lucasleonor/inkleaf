package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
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

/**
 * Spec §9 Block A / R2 — create an app library (group) via the real UI at the **second** source.
 * Two mixed sources (Komga REST + OPDS against the same CI instance A): the create modal
 * must list **both** sources (Komga as a container source with libraries, OPDS as a "whole source"),
 * and a group created at the OPDS source (not the first) must be created. Guards the removed
 * `ActiveSource.current()` work-resolver bug end-to-end through the UI. (That the persisted
 * shelf actually carries the OPDS `sourceId` is checked by `BlockAMixedSourcesTest.a7` at the seam; the
 * resolution/display of the shelf content is checked by the browse path.)
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockAGroupsUiTest : UiTestBase() {

    @Test fun a8_group_at_second_source_via_ui_lists_both_sources() {
        inject()
        seedServers(CiKomga.A, CiKomga.A_OPDS)
        launch()

        // Libraries tab → "+" (new library).
        composeRule.onNodeWithText("Libraries").performClick()
        composeRule.onNodeWithContentDescription("New Library").performClick()

        // Modal lists BOTH sources: Komga source header (exact) + OPDS whole-source row (exact).
        // "CI-Komga-A" is a substring of "CI-Komga-A-OPDS" → exact match separates the two nodes.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("CI-Komga-A-OPDS").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("CI-Komga-A").assertIsDisplayed()
        composeRule.onNodeWithText("CI-Komga-A-OPDS").assertIsDisplayed()

        // Enter name, choose the OPDS source (second), create.
        composeRule.onNodeWithText("Name").performTextInput("Only OPDS")
        composeRule.onNodeWithText("CI-Komga-A-OPDS").performClick()
        composeRule.onNodeWithText("Create").performClick()

        // Modal is closed (no more "Create") and the new group is in the list.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Create").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Only OPDS").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Only OPDS").assertIsDisplayed()
    }
}
