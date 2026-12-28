package com.filldemaia.cronos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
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
}
