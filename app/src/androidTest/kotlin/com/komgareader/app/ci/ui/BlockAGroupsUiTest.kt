package com.komgareader.app.ci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.komgareader.app.ci.CiKomga
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9 Block A / R2 — eine App-Bibliothek (Gruppe) über das echte UI an der **zweiten** Quelle
 * erstellen. Zwei Quellen gemischt (Komga-REST + OPDS gegen dieselbe CI-Instanz A): das Erstell-Modal
 * muss **beide** Quellen listen (Komga als Container-Quelle mit Libraries, OPDS als „ganze Quelle"),
 * und eine an der OPDS-Quelle (nicht der ersten) erstellte Gruppe muss angelegt werden. Bewacht den
 * entfernten `ActiveSource.current()`-Werk-Resolver-Bug end-to-end durchs UI. (Dass der persistierte
 * Shelf tatsächlich die OPDS-`sourceId` trägt, prüft `BlockAMixedSourcesTest.a7` am Seam; die
 * Auflösung/Anzeige des Regal-Inhalts prüft der Browse-Pfad.)
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BlockAGroupsUiTest : UiTestBase() {

    @Test fun a8_gruppe_an_zweiter_quelle_ueber_ui_listet_beide_quellen() {
        inject()
        seedServers(CiKomga.A, CiKomga.A_OPDS)
        launch()

        // Bibliotheken-Tab → „+" (neue Bibliothek).
        composeRule.onNodeWithText("Bibliotheken").performClick()
        composeRule.onNodeWithContentDescription("Neue Bibliothek").performClick()

        // Modal listet BEIDE Quellen: Komga-Quellen-Header (exakt) + OPDS-Ganz-Quelle-Zeile (exakt).
        // „CI-Komga-A" ist Teilstring von „CI-Komga-A-OPDS" → Exakt-Match trennt die zwei Knoten.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("CI-Komga-A-OPDS").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("CI-Komga-A").assertIsDisplayed()
        composeRule.onNodeWithText("CI-Komga-A-OPDS").assertIsDisplayed()

        // Name eingeben, die OPDS-Quelle (zweite) wählen, erstellen.
        composeRule.onNodeWithText("Name").performTextInput("Nur OPDS")
        composeRule.onNodeWithText("CI-Komga-A-OPDS").performClick()
        composeRule.onNodeWithText("Erstellen").performClick()

        // Modal ist geschlossen (kein „Erstellen" mehr) und die neue Gruppe steht in der Liste.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Erstellen").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Nur OPDS").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Nur OPDS").assertIsDisplayed()
    }
}
