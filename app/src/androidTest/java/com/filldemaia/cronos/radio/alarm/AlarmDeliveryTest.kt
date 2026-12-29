package com.filldemaia.cronos.radio.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filldemaia.cronos.MainActivity
import com.filldemaia.cronos.radio.RadioApp
import com.filldemaia.cronos.radio.data.model.AlarmOutcome
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.playback.AlarmToneGenerator
import com.filldemaia.cronos.radio.playback.PlaybackCommands
import com.filldemaia.cronos.radio.playback.PlaybackMode
import com.filldemaia.cronos.radio.playback.PlaybackService
import com.filldemaia.cronos.radio.util.PermissionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Dedicated debug emulator only. Real AlarmManager delivery, no external stream or audio capture. */
@RunWith(AndroidJUnit4::class)
class AlarmDeliveryTest {
    @get:Rule val composeRule = createEmptyComposeRule()

    @Test
    fun scheduledLocalSoundIsConsumedAndSnoozedFromAlarmScreen() = withRingingAlarm(AlarmOutcome.SUCCESS) { app, schedule, notification ->
        val container = app.container
        val snapshot = container.playbackStateStore.state.value
        assertNotNull(notification.contentIntent)
        val intent = Intent(app, RingingAlarmActivity::class.java).apply {
            putExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, snapshot.startedAtMillis)
        }
        val before = System.currentTimeMillis()
        ActivityScenario.launch<RingingAlarmActivity>(intent).use {
            composeRule.onNodeWithText("Alarma").assertIsDisplayed()
            composeRule.onNodeWithText("Atura l'alarma").assertIsDisplayed()
            composeRule.onNodeWithText("Continua com a multimèdia").assertDoesNotExist()
            composeRule.onNodeWithText("Ajornar 10 minuts").performClick()
            awaitStopped(app)
        }
        val postponed = runBlocking { requireNotNull(container.scheduleRepository.find(schedule.id)) }
        val snoozeAt = requireNotNull(postponed.snoozeAtMillis)
        assertFalse(postponed.enabled)
        assertNotNull(postponed.snoozeToken)
        assertTrue(snoozeAt in (before + 10 * 60_000L)..(System.currentTimeMillis() + 10 * 60_000L))
        assertTrue(container.alarmScheduler.isArmed(schedule.id, isSnooze = true))
        assertEquals(snoozeAt, requireNotNull(app.getSystemService(AlarmManager::class.java)?.nextAlarmClock).triggerTime)
        assertTrue(runBlocking { container.alarmScheduler.cancelSnooze(postponed) })
        assertFalse(container.alarmScheduler.isArmed(schedule.id, isSnooze = true))
        assertNull(runBlocking { container.scheduleRepository.find(schedule.id)?.snoozeToken })
    }

    @Test
    fun missingRadioStationFallsBackLocallyAndNotificationDismissStopsIt() = withRingingAlarm(AlarmOutcome.LOCAL_ALARM) { app, schedule, notification ->
        val action = requireNotNull(notification.actions.firstOrNull { it.title == "Atura l'alarma" })
        action.actionIntent.send()
        awaitStopped(app)
        assertFalse(app.container.alarmScheduler.isArmed(schedule.id))
        assertNull(runBlocking { app.container.scheduleRepository.find(schedule.id)?.snoozeToken })
    }

    @Test
    fun customSnoozeFromNotificationUsesConfiguredMinutes() = withRingingAlarm(AlarmOutcome.SUCCESS, snoozeMinutes = 15) { app, schedule, notification ->
        val before = System.currentTimeMillis()
        val action = requireNotNull(notification.actions.firstOrNull { it.title == "Ajornar 15 min" })
        action.actionIntent.send()
        awaitStopped(app)
        val postponed = runBlocking { requireNotNull(app.container.scheduleRepository.find(schedule.id)) }
        val at = requireNotNull(postponed.snoozeAtMillis)
        assertEquals(15, postponed.snoozeMinutes)
        assertTrue(at in (before + 15 * 60_000L)..(System.currentTimeMillis() + 15 * 60_000L))
        assertTrue(app.container.alarmScheduler.isArmed(schedule.id, isSnooze = true))
    }

    private fun withRingingAlarm(outcome: AlarmOutcome, snoozeMinutes: Int = Schedule.DEFAULT_SNOOZE_MINUTES, test: (RadioApp, Schedule, Notification) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<RadioApp>()
        check(app.packageName.endsWith(".debug")) { "Run only in the isolated debug package on a dedicated emulator" }
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
        val originalVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val container = app.container
        val scheduler = container.alarmScheduler
        val repo = container.scheduleRepository
        val id = "instrumented-${UUID.randomUUID()}"
        ActivityScenario.launch(MainActivity::class.java).use {
            try {
                assertTrue("Exact-alarm permission must be granted in the emulator", PermissionManager.exactAlarmGranted(app))
                // For the local-sound case, setDataSource loads our generated WAV. For
                // the radio case, an unknown station has zero URLs, so the real fallback
                // chain uses the emulator alarm sound/generated tone with no network.
                val sound = if (outcome == AlarmOutcome.SUCCESS) Uri.fromFile(AlarmToneGenerator.ensureFile(app)).toString() else null
                val previousLogIds = runBlocking { container.reliabilityRepository.currentLogs().map { it.id }.toSet() }
                val planned = Instant.now().plusSeconds(7)
                val local = planned.atZone(ZoneId.systemDefault())
                val schedule = Schedule(id = id, hour = local.hour, minute = local.minute,
                    stationId = "missing-$id", oneShotAtMillis = planned.toEpochMilli(),
                    soundUri = sound, volumePercent = 1, fadeInSeconds = 0, snoozeMinutes = snoozeMinutes)
                val persisted = runBlocking { repo.save(schedule); requireNotNull(repo.find(id)) }
                assertTrue(runBlocking { scheduler.arm(persisted, planned) })
                assertTrue(scheduler.isArmed(id))
                val ringing = runBlocking { withTimeout(30_000) {
                    container.playbackStateStore.state.first { it.isScheduled && it.isLocalAlarm && it.isPlaying && it.station?.id == schedule.stationId }
                } }
                assertEquals(PlaybackMode.LOCAL_ALARM, ringing.mode)
                assertFalse(ringing.isTest)
                assertFalse(ringing.hasTimeshift)
                // The service consumes the occurrence before starting playback.
                val fired = runBlocking { requireNotNull(repo.find(id)) }
                assertFalse(fired.enabled)
                assertEquals(planned.toEpochMilli(), fired.lastFiredAtMillis)
                assertFalse(scheduler.isArmed(id))
                val recorded = runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(10_000) {
                        container.reliabilityRepository.logs.first { logs -> logs.any { it.id !in previousLogIds } }
                    }
                }
                assertNotNull("No reliability log for synthetic alarm; recent log count=" +
                    runBlocking { container.reliabilityRepository.currentLogs().size }, recorded)
                val log = requireNotNull(recorded).first { it.id !in previousLogIds }
                assertEquals("Alarm schedule identity", schedule.id, log.scheduleId)
                assertEquals("Alarm outcome", outcome, log.outcome)
                assertFalse("Real delivery must not be logged as test", log.isTest)
                assertEquals("Planned alarm instant", planned.toEpochMilli(), log.plannedAtMillis)
                // Give the ticker a chance to confirm MediaPlayer.isPlaying; CI's
                // no-audio flag means this does not assert audible physical sound.
                Thread.sleep(1_200)
                assertTrue(container.playbackStateStore.state.value.isPlaying)
                val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
                val until = SystemClock.elapsedRealtime() + 5_000
                var notification: Notification? = null
                while (notification == null && SystemClock.elapsedRealtime() < until) {
                    notification = manager.activeNotifications.firstOrNull { it.id == PlaybackCommands.NOTIFICATION_ID }?.notification
                    if (notification == null) Thread.sleep(100)
                }
                val alarm = requireNotNull(notification) { "Missing foreground alarm notification" }
                assertEquals(Notification.CATEGORY_ALARM, alarm.category)
                assertTrue(alarm.actions.any { it.title == "Ajornar $snoozeMinutes min" })
                assertTrue(alarm.actions.any { it.title == "Atura l'alarma" })
                test(app, schedule, alarm)
            } finally {
                // Only the generated debug test record is removed; never edit other alarms.
                val state = container.playbackStateStore.state.value
                if (state.isScheduled && state.station?.id == "missing-$id") {
                    runCatching {
                        app.startService(PlaybackCommands.authorize(Intent(app, PlaybackService::class.java).apply {
                            action = PlaybackCommands.ACTION_ALARM_DISMISS
                            putExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, state.startedAtMillis)
                        }))
                        awaitStopped(app)
                    }.onFailure { app.stopService(Intent(app, PlaybackService::class.java)) }
                }
                runBlocking { repo.find(id)?.takeIf { it.snoozeToken != null }?.let { scheduler.cancelSnooze(it) }; repo.delete(id); scheduler.cancel(id) }
                audio.setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0)
            }
        }
    }

    private fun awaitStopped(app: RadioApp) {
        runBlocking { withTimeout(10_000) { app.container.playbackStateStore.state.first { !it.isScheduled && !it.isPlaying && it.mode == PlaybackMode.IDLE } } }
    }
}
