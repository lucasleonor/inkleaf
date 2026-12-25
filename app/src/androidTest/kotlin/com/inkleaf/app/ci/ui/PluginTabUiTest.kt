package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec guarantee "plugin loads AND is integrated in the UI": the installed Kavita source plugin
 * appears in the Plugins tab. Server-less — only lists installed APKs (real PluginHost from AppModule).
 * Prerequisite: the Kavita plugin APK is installed. Otherwise (e.g. CI without APK provisioning)
 * the test is skipped instead of failing — precondition, not an error.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PluginTabUiTest : UiTestBase() {

    @Test fun installed_kavita_plugin_appears_in_plugins_tab() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val kavitaInstalled = runCatching {
            ctx.packageManager.getPackageInfo("com.inkleaf.plugin.kavita", 0); true
        }.getOrDefault(false)
        assumeTrue("Kavita plugin APK not installed — skipped (CI APK provisioning)", kavitaInstalled)

        inject()
        launch()   // no server needed — plugin discovery is server-independent

        // To the Plugins tab.
        composeRule.onNodeWithText("Plugins").performClick()

        // The installed Kavita plugin must appear as a row (displayName "Kavita").
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Kavita", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Kavita", substring = true).assertIsDisplayed()
    }
}
