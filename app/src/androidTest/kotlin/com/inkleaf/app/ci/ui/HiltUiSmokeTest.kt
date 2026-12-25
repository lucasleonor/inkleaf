package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inkleaf.app.ci.CiFixtures
import com.inkleaf.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the UI test infrastructure end-to-end: in-memory DB (Hilt) + pre-start seeding of a
 * CI server + real MainActivity Compose UI + live library from the CI Komga.
 *
 * `createEmptyComposeRule` does NOT start any Activity automatically — we seed the DB first and
 * only then launch MainActivity manually, otherwise the app would read the (empty) DB before the seed.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HiltUiSmokeTest : UiTestBase() {

    @Before fun seedAndLaunch() {
        inject()
        seedServers(CiKomga.A)   // in-memory DB → isolated
        launch()
    }

    /** A1 (UI smoke): after launch, the live library with the manga series appears. */
    @Test fun library_shows_seeded_server_content() {
        composeRule.waitUntil(timeoutMillis = 20_000) {
            composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(CiFixtures.MANGA_SERIES, substring = true)
            .fetchSemanticsNodes().isNotEmpty().let { found ->
                assert(found) { "Manga series '${CiFixtures.MANGA_SERIES}' must appear in the library" }
            }
    }
}
