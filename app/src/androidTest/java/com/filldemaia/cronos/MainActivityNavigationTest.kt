package com.filldemaia.cronos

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
    fun radioMosaicFeaturesRac1AndKeepsRacPlusOneReachable() {
        composeRule.onNodeWithContentDescription("Ràdio").performClick().assertIsSelected()
        composeRule.onNodeWithContentDescription("Mostra les emissores en mosaic").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("station-grid-card-rac1").fetchSemanticsNodes().isNotEmpty()
        }
        val feature = composeRule.onNodeWithTag("station-grid-card-rac1")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
        val featuredWidth = feature.fetchSemanticsNode().boundsInRoot.width
        val ordinary = composeRule.onNodeWithTag("station-grid-card-catalunya-radio")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
        val config = composeRule.activity.resources.configuration
        if (config.screenWidthDp >= 340 && config.fontScale < 1.3f) {
            assertTrue("RAC1 must occupy the featured full-width row",
                featuredWidth > ordinary.fetchSemanticsNode().boundsInRoot.width)
        }
        val tail = composeRule.onNodeWithTag("station-grid-card-rac1-mes1")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("RAC+1").assertIsDisplayed()
        // The last built-in station was formerly Arrels. It must precede RAC+1.
        val arrels = composeRule.onNodeWithTag("station-grid-card-radio-arrels").fetchSemanticsNode().boundsInRoot
        val racPlus = tail.fetchSemanticsNode().boundsInRoot
        assertTrue(arrels.top < racPlus.top ||
            (arrels.top == racPlus.top && arrels.left < racPlus.left))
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
