package com.filldemaia.cronos

import android.widget.DatePicker
import android.widget.TimePicker
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.ui.screens.ScheduleEditorSheet
import com.filldemaia.cronos.radio.ui.theme.CronosTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercise the real editor, but intercept save/test/delete callbacks so no
 * personal schedules are written and neither radio nor an alarm is started.
 */
@RunWith(AndroidJUnit4::class)
class ScheduleEditorUiTest {
    @get:Rule val composeRule = createComposeRule()
    private val stations = listOf(
        Station(id = "rac1", name = "RAC1", urls = listOf("https://example.invalid/rac1")),
        Station(id = "info", name = "Catalunya Informació", urls = listOf("https://example.invalid/info")),
        Station(id = "rac1-mes1", name = "RAC+1", urls = listOf("https://example.invalid/legacy"))
    )

    @Test
    fun createsWeeklyRadioDraftAndRetainsAllPerAlarmSettings() {
        val saved = AtomicReference<Schedule?>()
        composeRule.setContent {
            CronosTheme {
                ScheduleEditorSheet(
                    initial = null, stations = stations, defaultFadeSeconds = 20,
                    onDismiss = {}, onTest = {}, onDelete = {}, onSave = { saved.set(it) }
                )
            }
        }
        composeRule.onNodeWithText("Nova alarma").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hora: 07").performScrollTo().assertHasClickAction()
        val save = composeRule.onNodeWithTag("alarm-editor-save").assertIsDisplayed().assertIsEnabled()
        // Validation still rejects an empty weekly recurrence.
        listOf("Dilluns", "Dimarts", "Dimecres", "Dijous", "Divendres").forEach { day ->
            composeRule.onNodeWithContentDescription(day).performScrollTo().assertIsOn().performClick().assertIsOff()
        }
        save.assertIsNotEnabled()
        composeRule.onNodeWithText("Cap de setmana").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Dissabte").assertIsOn()
        composeRule.onNodeWithContentDescription("Diumenge").assertIsOn()
        save.assertIsEnabled()

        composeRule.onNodeWithTag("alarm-editor-station").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC+1").assertDoesNotExist()
        composeRule.onNodeWithText("Catalunya Informació").performClick()
        composeRule.onNodeWithTag("alarm-editor-reserve").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC+1").assertDoesNotExist()
        composeRule.onNodeWithText("RAC1").performScrollTo().performClick().assertIsOn()
        composeRule.onNodeWithText("Volum gradual").performScrollTo().performClick()
        composeRule.onNodeWithText("10 s").performClick()
        composeRule.onNodeWithText("Temps d’ajornament").performScrollTo().performClick()
        composeRule.onNodeWithText("5 min").performClick()
        composeRule.onNodeWithText("Aturada automàtica").performScrollTo().performClick()
        composeRule.onNodeWithText("30 min").performClick()
        composeRule.onNodeWithContentDescription("Alarma activada").performScrollTo().performClick().assertIsOff()
        save.performClick()

        composeRule.runOnIdle {
            val result = saved.get()
            assertNotNull(result)
            checkNotNull(result)
            assertEquals(7, result.hour)
            assertEquals(0, result.minute)
            assertEquals(listOf(6, 7), result.repeatDays)
            assertNull(result.oneShotAtMillis)
            assertEquals("info", result.stationId)
            assertEquals(listOf("rac1"), result.fallbackStationIds)
            assertNull(result.soundUri)
            assertEquals(80, result.volumePercent)
            assertEquals(10, result.fadeInSeconds)
            assertEquals(30, result.stopAfterMinutes)
            assertEquals(5, result.snoozeMinutes)
            assertEquals(false, result.enabled)
        }
    }

    @Test
    fun editsOneShotWithSystemPickersAndPreservesSavedIdentity() {
        val date = LocalDate.now().plusDays(1)
        val oneShot = date.atTime(7, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val initial = Schedule(
            id = "test-edited", hour = 7, minute = 30, repeatDays = emptyList(),
            oneShotAtMillis = oneShot, stationId = "rac1", soundUri = "default",
            volumePercent = 65, fadeInSeconds = 60, stopAfterMinutes = 45, snoozeMinutes = 20,
            createdAtMillis = 123456L, revision = 9L, lastFiredAtMillis = 321L
        )
        val saved = AtomicReference<Schedule?>()
        val tests = AtomicInteger()
        val deletes = AtomicInteger()
        composeRule.setContent {
            CronosTheme {
                ScheduleEditorSheet(
                    initial, stations, 20, onDismiss = {},
                    onTest = { tests.incrementAndGet() }, onDelete = { deletes.incrementAndGet() },
                    onSave = { saved.set(it) }
                )
            }
        }
        composeRule.onNodeWithText("Edita l'alarma").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Minut: 30").performScrollTo().performClick()
        onView(isAssignableFrom(TimePicker::class.java)).check(matches(isDisplayed()))
        pressBack()
        composeRule.onNodeWithText("Un sol cop").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("alarm-editor-date").performScrollTo().performClick()
        onView(isAssignableFrom(DatePicker::class.java)).check(matches(isDisplayed()))
        pressBack()
        composeRule.onNodeWithText("To del sistema").performScrollTo().assertIsSelected()
        composeRule.onNodeWithText("To d'alarma predeterminat").performScrollTo().assertHasClickAction()
        composeRule.onNodeWithText("Volum gradual").performScrollTo().performClick()
        composeRule.onNodeWithText("30 s").performClick()
        composeRule.onNodeWithText("Prova l'alarma").performScrollTo().performClick()
        composeRule.onNodeWithText("Elimina l'alarma").performScrollTo().performClick()
        composeRule.onNodeWithTag("alarm-editor-save").assertIsEnabled().performClick()

        composeRule.runOnIdle {
            assertEquals(1, tests.get())
            assertEquals(1, deletes.get())
            val result = checkNotNull(saved.get())
            assertTrue(result.isOneShot)
            assertEquals(initial.copy(fadeInSeconds = 30), result)
        }
    }

    @Test
    fun legacyPrimaryRemainsSelectedAndEditableWithoutBecomingNewFallback() {
        val initial = Schedule(hour = 7, minute = 0, stationId = "rac1-mes1")
        val saved = AtomicReference<Schedule?>()
        composeRule.setContent {
            CronosTheme {
                ScheduleEditorSheet(initial, stations, 20, {}, {}, {}, { saved.set(it) })
            }
        }
        composeRule.onNodeWithText("RAC+1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("alarm-editor-save").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(initial, saved.get()) }

        composeRule.onNodeWithTag("alarm-editor-station").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC1").performClick()
        composeRule.onNodeWithTag("alarm-editor-reserve").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC+1").assertDoesNotExist()
        composeRule.onNodeWithTag("alarm-editor-save").performClick()
        composeRule.runOnIdle { assertEquals(initial.copy(stationId = "rac1"), saved.get()) }
    }

    @Test
    fun legacyFallbackRemainsSelectedButIsNotOfferedAsPrimary() {
        val initial = Schedule(hour = 7, minute = 0, stationId = "rac1",
            fallbackStationIds = listOf("rac1-mes1"))
        val saved = AtomicReference<Schedule?>()
        composeRule.setContent {
            CronosTheme {
                ScheduleEditorSheet(initial, stations, 20, {}, {}, {}, { saved.set(it) })
            }
        }
        composeRule.onNodeWithTag("alarm-editor-station").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC+1").assertDoesNotExist()
        composeRule.onNodeWithText("Catalunya Informació").performClick()
        composeRule.onNodeWithTag("alarm-editor-reserve").performScrollTo().performClick()
        composeRule.onNodeWithText("RAC+1").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("alarm-editor-save").performClick()
        composeRule.runOnIdle { assertEquals(initial.copy(stationId = "info"), saved.get()) }
        composeRule.onNodeWithText("RAC+1").performScrollTo().performClick().assertIsOff()
        composeRule.onNodeWithTag("alarm-editor-save").performClick()
        composeRule.runOnIdle {
            assertEquals(initial.copy(stationId = "info", fallbackStationIds = emptyList()), saved.get())
        }
    }
}
