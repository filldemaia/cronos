package com.filldemaia.cronos

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FlowingClockLayoutTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun hourAndDateRemainReachableAtLargeFontSize() {
        val phrase = "Dos quarts i cinc minuts de dotze"
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(currentDensity.density, 2f)) {
                MaterialTheme {
                    FlowingClockLayout(
                        currentTime = phrase,
                        minute = 35,
                        currentDate = "dilluns, 28 de desembre del 2026",
                        greeting = "Bon dia, Catalunya!",
                        hourFontSize = 32.sp,
                        fontFamily = null
                    )
                }
            }
        }

        // There is a single accessible hour, not a second invisible copy.
        composeRule.onAllNodesWithText(phrase).assertCountEquals(1)
        composeRule.onNodeWithText(phrase).performScrollTo()
        composeRule.onNodeWithText(phrase).assertIsDisplayed()
        composeRule.onNodeWithText("Dilluns, 28 de desembre del 2026")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("11:35").assertCountEquals(0)
        composeRule.onNodeWithTag("clock-quarter-face").performScrollTo().assertIsDisplayed()
    }
}
