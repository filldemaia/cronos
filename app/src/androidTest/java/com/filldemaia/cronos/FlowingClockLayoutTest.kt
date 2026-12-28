package com.filldemaia.cronos

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
    fun hourAndSymbolRemainReachableAtLargeFontSize() {
        val phrase = "Dos quarts i cinc minuts de dotze"
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(currentDensity.density, 2f)) {
                MaterialTheme {
                    FlowingClockLayout(
                        currentTime = phrase,
                        currentDate = "dilluns, 28 de desembre de 2026",
                        greeting = "Bon dia, Catalunya!",
                        hourFontSize = 32.sp,
                        fontFamily = null,
                        shadow = Shadow(Color.Transparent, Offset.Zero, 0f)
                    )
                }
            }
        }

        // There is a single accessible hour, not a second invisible copy.
        composeRule.onAllNodesWithText(phrase).assertCountEquals(1)
        composeRule.onNodeWithText(phrase).performScrollTo()
        composeRule.onNodeWithText(phrase).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Donec perficiam")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
