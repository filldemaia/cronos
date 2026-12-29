package com.filldemaia.cronos

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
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

    @Test
    fun secondsSweepAndHourlyPulseRenderOnTheActualQuarterFace() {
        val frame = mutableStateOf(quarterLightFrame(37, 15_000))
        composeRule.setContent {
            MaterialTheme {
                QuarterFace(37, Modifier.size(200.dp), fixedFrame = frame.value)
            }
        }
        // 45° clockwise from twelve: centreline of the upper-right blue arc.
        fun sample(): androidx.compose.ui.graphics.Color {
            val map = composeRule.onNodeWithTag("clock-quarter-face").captureToImage().toPixelMap()
            val offset = (minOf(map.width, map.height) * .44f * .70710678f).toInt()
            return map[map.width / 2 + offset, map.height / 2 - offset]
        }
        val normal = sample()
        composeRule.runOnIdle { frame.value = quarterLightFrame(37, 7_500) }
        val sweep = sample()
        assertTrue("The pearl head visibly brightens the arc", sweep.red > normal.red + .20f && sweep.green > normal.green)
        composeRule.runOnIdle { frame.value = quarterLightFrame(0, 550) }
        val gold = sample()
        assertTrue("Hourly pulse is visibly gold", gold.red > .75f && gold.red > gold.blue)
        composeRule.runOnIdle { frame.value = quarterLightFrame(0, 4_000) }
        val reset = sample()
        assertTrue("The face returns to its blue palette", reset.blue > reset.red)
    }
}
