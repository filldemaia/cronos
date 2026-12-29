package com.filldemaia.cronos.radio.playback

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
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
import com.filldemaia.cronos.radio.alarm.RingingAlarmActivity
import com.filldemaia.cronos.radio.data.model.AlarmOutcome
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import com.filldemaia.cronos.radio.util.PermissionManager
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the scheduled direct Media3 path (unlike manual disk-buffered
 * playback), using the existing newly generated AAC sine served locally
 * as a misleading .mp3 URL. No broadcaster, captured radio, or external
 * network is used. A real device/audio output is outside this test's scope.
 */
@RunWith(AndroidJUnit4::class)
class ScheduledRadioContinuationTest {
    @get:Rule val composeRule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<RadioApp>()
    private val state get() = app.container.playbackStateStore.state.value

    @Test
    fun scheduledAacRadioPlaysThenContinuesAsMediaAndRejectsOldDismiss() {
        check(app.packageName.endsWith(".debug")) { "Use only the dedicated debug emulator" }
        assertFalse("No playback may be active when the test starts", PlaybackService.isRunning)
        assertFalse(state.isScheduled)
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                app.packageName, Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val audio = requireNotNull(app.getSystemService(AudioManager::class.java))
        val originalAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val container = app.container
        val repository = container.scheduleRepository
        val scheduler = container.alarmScheduler
        val oldStationId = runBlocking { container.settingsRepository.current().lastStationId }
        val scheduleId = "instrumented-radio-${UUID.randomUUID()}"
        var station: Station? = null
        var backupStation: Station? = null

        PlaybackServiceEndToEndTest.LocalToneServer().use { server ->
            ActivityScenario.launch(MainActivity::class.java).use {
                try {
                    assertTrue("Exact-alarm permission must be granted", PermissionManager.exactAlarmGranted(app))
                    val synthetic = runBlocking {
                        container.stationRepository.addCustom("E2E scheduled AAC", server.url("second.mp3"))
                    }
                    station = synthetic
                    val backup = runBlocking {
                        container.stationRepository.addCustom("E2E alarm backup", server.url("first"))
                    }
                    backupStation = backup
                    val previousLogIds = runBlocking { container.reliabilityRepository.currentLogs().map { it.id }.toSet() }
                    val planned = Instant.now().plusSeconds(7)
                    val local = planned.atZone(ZoneId.systemDefault())
                    val alarm = Schedule(
                        id = scheduleId, hour = local.hour, minute = local.minute,
                        oneShotAtMillis = planned.toEpochMilli(), stationId = synthetic.id,
                        volumePercent = 1, fadeInSeconds = 0, stopAfterMinutes = 2,
                        fallbackStationIds = listOf(backup.id), soundUri = null
                    )
                    val persisted = runBlocking { repository.save(alarm); requireNotNull(repository.find(scheduleId)) }
                    assertTrue(persisted.usesRadio)
                    assertTrue(runBlocking { scheduler.arm(persisted, planned) })
                    assertTrue(scheduler.isArmed(scheduleId))

                    // Let Android AlarmManager deliver the real scheduled intent.
                    // A local fallback would satisfy playing, then fail explicitly.
                    val ringing = await("scheduled radio starts playing") {
                        it.station?.id == synthetic.id && it.isScheduled && it.isPlaying
                    }
                    assertFalse("AAC radio must not fall back to local alarm", ringing.isLocalAlarm)
                    assertFalse("Must play the chosen station", ringing.isFallbackStation)
                    assertFalse(ringing.isTest)
                    assertEquals(PlaybackMode.HLS_LIVE, ringing.mode)
                    assertFalse(ringing.hasTimeshift)
                    assertTrue("The actual loopback stream was requested", server.seen("second.mp3"))
                    val fired = runBlocking { requireNotNull(repository.find(scheduleId)) }
                    assertFalse(fired.enabled)
                    assertEquals(planned.toEpochMilli(), fired.lastFiredAtMillis)
                    assertFalse(scheduler.isArmed(scheduleId))

                    // The success outcome is logged only after the actual player starts.
                    val recorded = runBlocking {
                        withTimeout(12_000) {
                            container.reliabilityRepository.logs.first { logs ->
                                logs.any { it.id !in previousLogIds && it.scheduleId == scheduleId }
                            }
                        }
                    }.first { it.id !in previousLogIds && it.scheduleId == scheduleId }
                    assertEquals(AlarmOutcome.SUCCESS, recorded.outcome)
                    assertFalse(recorded.isTest)
                    assertEquals(planned.toEpochMilli(), recorded.plannedAtMillis)

                    val notification = awaitNotification("alarm notification with all three actions") {
                        it.category == Notification.CATEGORY_ALARM &&
                            it.actions.any { action -> action.title == "Continua com a multimèdia" } &&
                            it.actions.any { action -> action.title == "Ajornar 10 min" } &&
                            it.actions.any { action -> action.title == "Atura l'alarma" }
                    }
                    val staleDismiss = requireNotNull(notification.actions.firstOrNull {
                        it.title == "Atura l'alarma"
                    }).actionIntent

                    val intent = Intent(app, RingingAlarmActivity::class.java).apply {
                        putExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, ringing.startedAtMillis)
                    }
                    ActivityScenario.launch<RingingAlarmActivity>(intent).use {
                        composeRule.onNodeWithText("Continua com a multimèdia").assertIsDisplayed()
                        composeRule.onNodeWithText("Ajornar 10 minuts").assertIsDisplayed()
                        composeRule.onNodeWithText("Atura l'alarma").assertIsDisplayed()
                        composeRule.onNodeWithText("Continua com a multimèdia").performClick()
                    }

                    // Continuation must become an ordinary radio session and
                    // establish a new real buffer, not merely hide the alarm UI.
                    val ordinary = await("radio continues as ordinary media") {
                        it.station?.id == synthetic.id && !it.isScheduled && !it.isLocalAlarm &&
                            !it.isTest && it.isPlaying && !it.isBuffering &&
                            it.mode == PlaybackMode.TIMESHIFT && it.hasTimeshift
                    }
                    assertNull("Alarm auto-stop is not inherited", ordinary.stopAfterAtMillis)
                    assertFalse("Must continue the selected station", ordinary.isFallbackStation)
                    assertEquals(ListeningIntent.LIVE, ordinary.listeningIntent)
                    assertEquals(1f, ordinary.displayProgress, 0.0001f)
                    awaitNotification("ordinary media notification replaces alarm controls") {
                        it.category == Notification.CATEGORY_TRANSPORT &&
                            it.actions.none { action -> action.title == "Atura l'alarma" }
                    }

                    // Send the captured immutable PendingIntent from the old
                    // alarm. It must not stop ordinary media after conversion.
                    val beforeStaleDismiss = state.positionUs
                    staleDismiss.send()
                    // Let the service process the old action before asserting
                    // forward progress; do not accept progress made before send.
                    SystemClock.sleep(1_200)
                    await("decoder still advances after stale alarm dismissal") {
                        it.station?.id == synthetic.id && !it.isScheduled && it.isPlaying &&
                            !it.isLocalAlarm && it.positionUs > beforeStaleDismiss + 500_000L
                    }
                    assertTrue(PlaybackService.isRunning)
                    assertFalse(scheduler.isArmed(scheduleId))
                    assertNull(runBlocking { repository.find(scheduleId)?.snoozeToken })

                    // A later failure in ordinary media must retry this
                    // station, not inherit the alarm-specific backup list.
                    assertFalse(server.seen("first"))
                    server.disconnectAndReject("second.mp3")
                    await("ordinary media connection failure does not switch stations") {
                        assertFalse("The alarm backup must not be contacted after continuation", server.seen("first"))
                        it.station?.id == synthetic.id && !it.isScheduled && !it.isPlaying &&
                            !it.isBuffering && it.errorMessage?.contains("No s'ha pogut connectar") == true
                    }
                    assertFalse(server.seen("first"))
                } finally {
                    try {
                        if (PlaybackService.isRunning) {
                            // Only our dedicated debug service; use the proper
                            // alarm-instance dismissal while it is still ringing.
                            val snapshot = state
                            val command = Intent(app, PlaybackService::class.java).apply {
                                action = if (snapshot.isScheduled)
                                    PlaybackCommands.ACTION_ALARM_DISMISS else PlaybackCommands.ACTION_STOP
                                if (snapshot.isScheduled)
                                    putExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, snapshot.startedAtMillis)
                            }
                            try {
                                app.startService(PlaybackCommands.authorize(command))
                                await("test playback stops", 12_000) {
                                    !PlaybackService.isRunning && it.mode == PlaybackMode.IDLE
                                }
                            } catch (error: Throwable) {
                                app.stopService(Intent(app, PlaybackService::class.java))
                                throw error
                            }
                        }
                    } finally {
                        try {
                            runBlocking {
                                repository.find(scheduleId)?.takeIf { it.snoozeToken != null }?.let {
                                    scheduler.cancelSnooze(it)
                                }
                                repository.delete(scheduleId)
                                scheduler.cancel(scheduleId)
                                station?.let { container.stationRepository.removeCustom(it.id) }
                                backupStation?.let { container.stationRepository.removeCustom(it.id) }
                                container.settingsRepository.update { it.copy(lastStationId = oldStationId) }
                            }
                        } finally {
                            audio.setStreamVolume(AudioManager.STREAM_ALARM, originalAlarmVolume, 0)
                        }
                    }
                }
            }
        }
    }

    private fun await(
        description: String,
        timeoutMs: Long = 35_000,
        predicate: (PlaybackSnapshot) -> Boolean
    ): PlaybackSnapshot {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var latest = state
        while (SystemClock.elapsedRealtime() < deadline) {
            latest = state
            if (predicate(latest)) return latest
            SystemClock.sleep(100)
        }
        throw AssertionError("$description: $latest")
    }

    private fun awaitNotification(description: String, predicate: (Notification) -> Boolean): Notification {
        val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val current = manager.activeNotifications.firstOrNull {
                it.id == PlaybackCommands.NOTIFICATION_ID
            }?.notification
            if (current != null && predicate(current)) return current
            SystemClock.sleep(100)
        }
        throw AssertionError(description)
    }
}
