package com.filldemaia.cronos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filldemaia.cronos.radio.ui.components.CronosSlider
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabNavigationTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun swipeAndTapSelectTheSameAccessibleDestinationWithoutVisibleLabels() {
        composeRule.setContent {
            MaterialTheme {
                val pager = rememberPagerState(pageCount = { MainTab.entries.size })
                val scope = rememberCoroutineScope()
                Column(Modifier.fillMaxSize()) {
                    TabPager(pager, Modifier.weight(1f).testTag("pager")) { page ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (page == MainTab.AJUSTAMENTS.ordinal) {
                                var slider by remember { mutableFloatStateOf(0.5f) }
                                CronosSlider(slider, { slider = it }, Modifier.fillMaxWidth().testTag("volume"))
                            }
                        }
                    }
                    TabNavigation(pager.currentPage, { page -> scope.launch { pager.animateScrollToPage(page) } }, rail = false)
                }
            }
        }
        composeRule.onNodeWithContentDescription("Rellotge").assertIsSelected()
        composeRule.onAllNodesWithText("Rellotge").assertCountEquals(0)
        composeRule.onNodeWithTag("pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Ràdio").assertIsSelected()
        composeRule.onNodeWithTag("pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Rellotge").assertIsSelected()
        composeRule.onNodeWithContentDescription("Configuració").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Configuració").assertIsSelected()
        // A horizontal gesture on a child slider must not change tabs.
        composeRule.onNodeWithTag("volume").performTouchInput {
            swipe(Offset(width * 0.5f, height * 0.5f), Offset(width * 0.1f, height * 0.5f), durationMillis = 300)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Configuració").assertIsSelected()
    }

    @Test
    fun railAlsoExposesAccessibleNamesAndSelectedState() {
        composeRule.setContent {
            MaterialTheme { TabNavigation(MainTab.ALARMES.ordinal, {}, rail = true) }
        }
        composeRule.onNodeWithContentDescription("Alarmes").assertIsSelected()
        composeRule.onAllNodesWithText("Alarmes").assertCountEquals(0)
    }

    @Test
    fun compactBottomNavigationCentersIconsAndRetainsTouchTargets() {
        composeRule.setContent {
            MaterialTheme { TabNavigation(MainTab.RADIO.ordinal, {}, rail = false) }
        }
        composeRule.onNodeWithTag("cronos-bottom-navigation").assertHeightIsEqualTo(56.dp)
        MainTab.entries.forEach { tab ->
            val target = composeRule.onNodeWithContentDescription(tab.label)
                .assertHeightIsEqualTo(56.dp).assertWidthIsAtLeast(48.dp)
            val icon = composeRule.onNodeWithContentDescription(tab.label, useUnmergedTree = true)
            val targetBounds = target.fetchSemanticsNode().boundsInRoot
            val iconBounds = icon.fetchSemanticsNode().boundsInRoot
            assertEquals(targetBounds.center.x, iconBounds.center.x, 1f)
            assertEquals(targetBounds.center.y, iconBounds.center.y, 1f)
            composeRule.onAllNodesWithText(tab.label).assertCountEquals(0)
        }
        composeRule.onNodeWithContentDescription("Ràdio").assertIsSelected()
    }
}
