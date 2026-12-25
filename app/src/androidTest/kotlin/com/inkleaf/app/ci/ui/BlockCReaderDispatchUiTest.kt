package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.ci.CiFixtures
import com.inkleaf.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 Block B/C — library→series→reader (B7) and deterministic reader dispatch (C9/C11).
 * Manga(CBZ) → paged reader, Novel(EPUB) → novel reader (core invariant #4).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockCReaderDispatchUiTest : UiTestBase() {

    private fun openFirstBookOf(seriesTitle: String) {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(seriesTitle, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // B7: Tap tile → SeriesDetail.
        composeRule.onAllNodesWithText(seriesTitle, substring = true)[0].performClick()
        // "Read" opens the reader.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Read").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Read").performClick()
    }

    /** C9: Manga (CBZ, no shelf tag) → paged reader. */
    @Test fun c9_manga_opens_paged_reader() {
        inject(); seedServers(CiKomga.A); launch()
        openFirstBookOf(CiFixtures.MANGA_SERIES)
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("reader_paged").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reader_paged").assertIsDisplayed()
    }

    /** C11: Novel (EPUB) → novel reader (format beats everything). */
    @Test fun c11_novel_opens_novel_reader() {
        inject(); seedServers(CiKomga.A); launch()
        openFirstBookOf(CiFixtures.NOVELS_A.first())  // "Alpha-Novel"
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithTag("reader_novel").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reader_novel").assertIsDisplayed()
    }
}
