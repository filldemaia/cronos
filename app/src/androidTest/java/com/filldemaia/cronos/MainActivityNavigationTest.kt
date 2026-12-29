package com.filldemaia.cronos

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import androidx.test.core.app.ApplicationProvider
import com.filldemaia.cronos.radio.RadioApp
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke through the real launcher activity without playing radio or arming alarms. */
@RunWith(AndroidJUnit4::class)
class MainActivityNavigationTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun allFourDestinationsAreReachableAndSelectionSurvivesRecreation() {
        composeRule.onNodeWithContentDescription("Rellotge").assertIsSelected()
        composeRule.onNodeWithText("Hora tradicional catalana").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Logotip TLL").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Ràdio").performClick().assertIsSelected()
        composeRule.onNodeWithText("Els Països Catalans en directe").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Alarmes").performClick().assertIsSelected()
        composeRule.onNodeWithText("Nova").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Configuració").performClick().assertIsSelected()
        composeRule.onNodeWithContentDescription("Mida de l'hora").performScrollTo().assertIsDisplayed()
        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithContentDescription("Configuració").assertIsSelected()
        composeRule.onNodeWithContentDescription("Mida de l'hora").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun radioMosaicIdleHasEqualCardsAndCanonicalOrderWithoutRetiredStation() {
        composeRule.onNodeWithContentDescription("Ràdio").performClick().assertIsSelected()
        composeRule.onNodeWithContentDescription("Mostra les emissores en mosaic").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("station-grid-card-rac1").fetchSemanticsNodes().isNotEmpty()
        }
        val rac = composeRule.onNodeWithTag("station-grid-card-rac1")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
        val racWidth = rac.fetchSemanticsNode().boundsInRoot.width
        val ordinary = composeRule.onNodeWithTag("station-grid-card-catalunya-radio")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
        assertEquals(racWidth, ordinary.fetchSemanticsNode().boundsInRoot.width, 2f)
        val icat = composeRule.onNodeWithTag("station-grid-card-icat").performScrollTo().assertIsDisplayed()
        val rac1 = rac.performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val cat = icat.fetchSemanticsNode().boundsInRoot
        val next = composeRule.onNodeWithTag("station-grid-card-rac105").fetchSemanticsNode().boundsInRoot
        assertTrue(cat.top < rac1.top || (cat.top == rac1.top && cat.left < rac1.left))
        assertTrue(rac1.top < next.top || (rac1.top == next.top && rac1.left < next.left))
        composeRule.onAllNodesWithTag("station-grid-card-rac1-mes1").assertCountEquals(0)
    }

    @Test
    fun retiredStationResolvesExistingAlarmsWithoutAppearingInNewBrowseCatalog() {
        val repository = ApplicationProvider.getApplicationContext<RadioApp>().container.stationRepository
        runBlocking {
            val ids = repository.current().map { it.id }
            val rac = ids.indexOf("rac1")
            assertTrue(rac > 0)
            assertEquals("icat", ids[rac - 1])
            assertEquals("rac105", ids[rac + 1])
            assertTrue("rac1-mes1" !in ids)
            assertEquals("rac1-mes1", repository.find("rac1-mes1")?.id)
            assertTrue(repository.builtInStations().any { it.id == "rac1-mes1" })
        }
    }

    @Test
    fun opensAndCancelsFullScreenAlarmEditorThroughLauncher() {
        composeRule.onNodeWithContentDescription("Alarmes").performClick().assertIsSelected()
        composeRule.onNodeWithText("Nova").performClick()
        composeRule.onNodeWithTag("alarm-editor").assertIsDisplayed()
        composeRule.onNodeWithText("Nova alarma").assertIsDisplayed()
        composeRule.onNodeWithTag("alarm-editor-save").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Cancel·la").performClick()
        composeRule.onNodeWithText("Nova").assertIsDisplayed()
    }
}
