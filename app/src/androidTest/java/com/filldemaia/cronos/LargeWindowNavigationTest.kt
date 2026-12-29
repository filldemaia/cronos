package com.filldemaia.cronos

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs through the real launcher with an actual large emulator window. CI sets
 * the Android display and font scale before launching; a phone-only run skips
 * this test, while an explicit large-window run fails if its configuration
 * did not take effect. No station is played and no alarm is armed.
 */
@RunWith(AndroidJUnit4::class)
class LargeWindowNavigationTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun largeWindowClockAndAllDestinationsRemainUsable() {
        val mode = InstrumentationRegistry.getArguments().getString("largeWindow")
        assumeTrue(mode != null)
        assertTrue("Unexpected largeWindow argument: $mode", mode == "normal" || mode == "largeFont")

        val config = composeRule.activity.resources.configuration
        assertTrue("Expected landscape window, got ${config.screenWidthDp}x${config.screenHeightDp}dp",
            config.screenWidthDp >= 960 && config.screenHeightDp >= 500 &&
                config.screenWidthDp > config.screenHeightDp)
        val largeFont = mode == "largeFont"
        assertTrue("Unexpected font scale: ${config.fontScale}",
            if (largeFont) config.fontScale >= 1.9f else config.fontScale < 1.3f)

        val clockNav = composeRule.onNodeWithContentDescription("Rellotge").assertIsSelected().assertIsDisplayed()
        val radioNav = composeRule.onNodeWithContentDescription("Ràdio").assertIsDisplayed()
        val alarmNav = composeRule.onNodeWithContentDescription("Alarmes").assertIsDisplayed()
        val settingsNav = composeRule.onNodeWithContentDescription("Configuració").assertIsDisplayed()
        val firstNav = clockNav.fetchSemanticsNode().boundsInRoot
        val secondNav = radioNav.fetchSemanticsNode().boundsInRoot
        val lastNav = settingsNav.fetchSemanticsNode().boundsInRoot
        // Rail items must stack vertically in the actual launcher; the bottom bar
        // would have horizontal centers instead.
        assertTrue(secondNav.center.y > firstNav.center.y && lastNav.center.y > secondNav.center.y)
        assertEquals(firstNav.center.x, lastNav.center.x, 1f)

        composeRule.onNodeWithText("Hora tradicional catalana").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("clock-written-hour").assertCountEquals(1)
        val hour = composeRule.onNodeWithTag("clock-written-hour").performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        hour.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.size)
        assertFalse("Written time must not be ellipsized or overflow its actual text layout",
            layouts.single().hasVisualOverflow)

        val face = composeRule.onNodeWithTag("clock-quarter-face")
        if (!largeFont) {
            face.assertIsDisplayed()
            // The approved H layout is side by side, with the written time to
            // the left of the graphic, and no overlap.
            val hourBounds = hour.fetchSemanticsNode().boundsInRoot
            val faceBounds = face.fetchSemanticsNode().boundsInRoot
            assertTrue("Written time overlaps the clock face: $hourBounds / $faceBounds",
                hourBounds.right <= faceBounds.left)
        } else {
            // At 2x font size the face follows the text, and scrolling must
            // expose it rather than squeezing/clipping either.
            face.performScrollTo().assertIsDisplayed()
        }

        radioNav.performClick().assertIsSelected()
        composeRule.onNodeWithText("Els Països Catalans en directe").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mostra les emissores en mosaic")
            .performClick().assertIsSelected()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Catalunya Ràdio")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val featuredWidth = composeRule.onNodeWithTag("station-grid-card-rac1")
            .performScrollTo().assertIsDisplayed().assertHasClickAction()
            .fetchSemanticsNode().boundsInRoot.width
        val station = composeRule.onNodeWithText("Catalunya Ràdio").performScrollTo()
            .assertIsDisplayed().assertHasClickAction()
        val secondStation = composeRule.onNodeWithText("Catalunya Informació")
            .assertIsDisplayed().assertHasClickAction()
        val stationBounds = station.fetchSemanticsNode().boundsInRoot
        assertTrue("RAC1 must remain a full-width feature on large screens", featuredWidth > stationBounds.width)
        val secondBounds = secondStation.fetchSemanticsNode().boundsInRoot
        assertTrue("Adaptive mosaic should put these stations in separate columns",
            stationBounds.right <= secondBounds.left)

        alarmNav.performClick().assertIsSelected()
        composeRule.onNodeWithText("Nova").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("alarm-editor").assertIsDisplayed()
        if (!largeFont) composeRule.onNodeWithTag("alarm-editor-columns").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hora: 07").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Aturada automàtica").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("alarm-editor-save").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Cancel·la").performClick()
        settingsNav.performClick().assertIsSelected()
        composeRule.onNodeWithContentDescription("Mida de l'hora").performScrollTo().assertIsDisplayed()
        composeRule.activityRule.scenario.recreate()
        settingsNav.assertIsSelected()
        composeRule.onNodeWithContentDescription("Mida de l'hora").performScrollTo().assertIsDisplayed()
    }
}
