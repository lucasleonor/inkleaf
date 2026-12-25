package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.ci.CiFixtures
import com.inkleaf.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/** Spec §9 Block A — add (A1) and remove (A4) a server via the real UI. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockAServerUiTest : UiTestBase() {

    /**
     * Opens Settings → connection section **layout-agnostically**. The `settings` slot region
     * renders adaptively by width (`DefaultSettings`): narrow (CI default, < 600 dp) as an accordion,
     * wide as master-detail. In **both** layouts the connection section (`CONNECTION`, the
     * first) is already open or default-selected — the "Add server" button is therefore already
     * visible. Clicking the already-open accordion section would **collapse** it again and
     * hide the button (exactly the cause of the earlier nightly failure). Hence only click if
     * the section is not yet visible.
     */
    private fun openConnectionSettings() {
        composeRule.onNodeWithText("Settings").performClick()
        // Wait for the section list (not waitForIdle: a running loading spinner would keep
        // Compose permanently "busy" → ComposeNotIdleException). Poll concrete nodes like the
        // rest of the suite.
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("Connection").fetchSemanticsNodes().isNotEmpty()
        }
        val alreadyOpen = composeRule
            .onAllNodesWithContentDescription("Add server")
            .fetchSemanticsNodes().isNotEmpty()
        if (!alreadyOpen) {
            composeRule.onNodeWithText("Connection").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithContentDescription("Add server")
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /**
     * A1: User adds a server via the UI (fill fields → Save) and then sees
     * the live library. No DB seeding — the real add-server flow IS the test.
     */
    @Test fun a1_add_server_via_ui_shows_library() {
        inject(); launch()   // start without seed — empty library

        // To Settings → Connection → "+".
        openConnectionSettings()
        composeRule.onNodeWithContentDescription("Add server").performClick()

        // Fill the fields (Basic Auth against CI Komga A).
        composeRule.onNodeWithText("Display Name").performTextInput("CI-A")
        composeRule.onNodeWithText("Server URL").performTextInput(CiKomga.A.baseUrl)
        composeRule.onNodeWithText("Username").performTextInput(CiKomga.ADMIN_USER)
        composeRule.onNodeWithText("Password").performTextInput(CiKomga.ADMIN_PASS)
        composeRule.onNodeWithText("Save").performClick()

        // Back to the library ("Browse") → live content must appear.
        composeRule.onNodeWithText("Browse").performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A4: Remove a preconfigured server via the UI → library falls back to the empty state,
     * app does not crash.
     */
    @Test fun a4_remove_server_shows_empty_state() {
        inject()
        seedServers(CiKomga.A)
        launch()

        // Wait until the library is loaded, then remove.
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        openConnectionSettings()
        composeRule.onNodeWithContentDescription("Remove").performClick()

        // Back to the library → empty-state text.
        composeRule.onNodeWithText("Browse").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("No content yet", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
