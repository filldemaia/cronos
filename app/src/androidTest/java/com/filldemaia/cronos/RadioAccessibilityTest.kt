package com.filldemaia.cronos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filldemaia.cronos.radio.data.model.AppSettings
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.playback.PlaybackMode
import com.filldemaia.cronos.radio.playback.PlaybackSnapshot
import com.filldemaia.cronos.radio.ui.components.CronosSeekBar
import com.filldemaia.cronos.radio.ui.screens.FullPlayerScreen
import com.filldemaia.cronos.radio.ui.screens.LayoutToggle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioAccessibilityTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun stationLayoutToggleHasAccessibleSelectedStateAnd48DpTargets() {
        composeRule.setContent {
            MaterialTheme {
                var grid by remember { mutableStateOf(true) }
                LayoutToggle(grid, { grid = it })
            }
        }
        val mosaic = composeRule.onNodeWithContentDescription("Mostra les emissores en mosaic")
        val list = composeRule.onNodeWithContentDescription("Mostra les emissores en llista")
        mosaic.assertIsSelected().assertWidthIsAtLeast(48.dp)
        list.assertWidthIsAtLeast(48.dp).performClick().assertIsSelected()
    }

    @Test
    fun playbackControlsRemainReachableInShortViewportWithLargeFonts() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Box(Modifier.size(320.dp, 280.dp)) {
                        FullPlayerScreen(
                            playback = PlaybackSnapshot(mode = PlaybackMode.HLS_LIVE),
                            settings = AppSettings(),
                            onClose = {}, onTogglePlayPause = {}, onStop = {}, onStopLocalAlarm = {},
                            onSeekRelative = {}, onGoLive = {}, onSeekToUs = {}, onSetSleepTimer = {}
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithContentDescription("Tanca el reproductor").assertHasClickAction().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Reprodueix").performScrollTo().assertHasClickAction().assertIsDisplayed()
    }

    @Test
    fun fullPlayerShowsWideStationCoverWithAccessibleName() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 600.dp)) {
                    FullPlayerScreen(
                        playback = PlaybackSnapshot(mode = PlaybackMode.HLS_LIVE,
                            station = Station(id = "rac1", name = "RAC1", urls = emptyList(), logoRes = "logo_rac1")),
                        settings = AppSettings(),
                        onClose = {}, onTogglePlayPause = {}, onStop = {}, onStopLocalAlarm = {},
                        onSeekRelative = {}, onGoLive = {}, onSeekToUs = {}, onSetSleepTimer = {}
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("Portada de RAC1")
            .assertWidthIsAtLeast(160.dp).assertIsDisplayed()
    }

    @Test
    fun cancellingAScrubNeverCommitsIt() {
        var committed = 0
        var cancelled = 0
        composeRule.setContent {
            MaterialTheme {
                CronosSeekBar(0.5f, {}, { committed++ }, isLive = false,
                    onValueChangeCancelled = { cancelled++ })
            }
        }
        val seek = composeRule.onNodeWithContentDescription("Posició de reproducció")
        seek.performTouchInput {
            down(center)
            moveBy(Offset(20f, 0f))
            cancel()
        }
        composeRule.runOnIdle { assertEquals(0, committed); assertEquals(1, cancelled) }
        seek.performTouchInput {
            down(center)
            moveBy(Offset(20f, 0f))
            up()
        }
        composeRule.runOnIdle { assertEquals(1, committed); assertEquals(1, cancelled) }
    }

}
