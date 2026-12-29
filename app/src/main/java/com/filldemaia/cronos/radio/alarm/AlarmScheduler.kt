package com.filldemaia.cronos.radio.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.UserManager
import androidx.core.net.toUri
import com.filldemaia.cronos.radio.data.local.AppJson
import com.filldemaia.cronos.radio.data.local.DeviceProtectedStore
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.data.repository.ScheduleRepository
import com.filldemaia.cronos.radio.data.repository.SettingsRepository
import com.filldemaia.cronos.radio.data.repository.StationRepository
import com.filldemaia.cronos.radio.domain.schedule.NextOccurrenceCalculator
import com.filldemaia.cronos.radio.domain.schedule.AlarmLedger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import com.filldemaia.cronos.radio.playback.PlaybackCommands
import com.filldemaia.cronos.MainActivity
import com.filldemaia.cronos.radio.util.PermissionManager
import java.time.Instant
import kotlinx.serialization.encodeToString

data class ArmSummary(
    val armed: Int,
    val failed: Int,
    val nextAt: Instant?
)

class AlarmScheduler(
    private val context: Context,
    private val scheduleRepository: ScheduleRepository,
    private val stationRepository: StationRepository,
    private val settingsRepository: SettingsRepository,
    private val deviceProtectedStore: DeviceProtectedStore
) {

    private val snoozeMutex = Mutex()
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /**
     * Rearma totes les programacions. És segur cridar-ho abans del desbloqueig:
     * si DataStore encara no és accessible (direct boot), es fa servir la còpia
     * a l'emmagatzematge protegit pel dispositiu.
     */
    suspend fun armAll(now: Instant = Instant.now()): ArmSummary {
        val schedules = scheduleRepository.current()
        if (userUnlocked()) {
            runCatching { stationRepository.mirrorStations() }
            runCatching { deviceProtectedStore.saveSettings(settingsRepository.current()) }
        }

        // Expiration is ledger state, independent of exact-alarm permission.
        val expired = schedules.filter { it.snoozeToken != null &&
            AlarmLedger.snoozeTrigger(it, now.toEpochMilli()) == null }
        expired.forEach { cancelSnooze(it) }

        if (!PermissionManager.exactAlarmGranted(context)) {
            return ArmSummary(
                armed = 0,
                failed = schedules.count { it.enabled } + schedules.count { AlarmLedger.snoozeTrigger(it, now.toEpochMilli()) != null },
                nextAt = null
            )
        }

        var armed = 0
        var failed = 0
        var nextOverall: Instant? = null
        for (schedule in schedules) {
            if (schedule.snoozeToken != null) {
                val trigger = AlarmLedger.snoozeTrigger(schedule, now.toEpochMilli())
                if (trigger == null) {
                    // Already pruned above, before checking permission.
                } else if (armPendingSnooze(schedule, now.toEpochMilli())) {
                    armed++
                    val at = Instant.ofEpochMilli(trigger)
                    if (nextOverall == null || at.isBefore(nextOverall)) nextOverall = at
                } else failed++
            }
            if (!schedule.enabled) {
                cancelInactiveRegular(schedule.id)
                continue
            }
            val next = NextOccurrenceCalculator.next(schedule, now)
            if (next == null) {
                // A just-delivered one-shot may still be entering its receiver.
                // Only consume it in the receiver, not in startup armAll().
                failed++
                continue
            }
            val ok = arm(schedule, next, now)
            if (ok) {
                armed++
                if (nextOverall == null || next.isBefore(nextOverall)) nextOverall = next
            } else {
                failed++
            }
        }
        return ArmSummary(armed, failed, nextOverall)
    }

    suspend fun arm(
        schedule: Schedule,
        nextAt: Instant,
        now: Instant = Instant.now()
    ): Boolean = snoozeMutex.withLock {
        if (!PermissionManager.exactAlarmGranted(context)) return@withLock false
        // Keep the fresh read, stale check and AlarmManager mutation in the
        // same lock as cancellation / delivery. A startup rearm must not
        // overwrite a more recent user edit or cancel a newly enabled alarm.
        val current = scheduleRepository.find(schedule.id) ?: return@withLock false
        if (!AlarmLedger.canArm(current, schedule, nextAt.toEpochMilli())) return@withLock false
        if (current.snoozeToken == null) cancelOccurrence(current.id, isSnooze = true)
        runCatching {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(nextAt.toEpochMilli(), showIntent()),
                operationFor(current, nextAt, isTest = false)
            )
            true
        }.getOrDefault(false)
    }

    private suspend fun cancelInactiveRegular(scheduleId: String) = snoozeMutex.withLock {
        if (AlarmLedger.canCancelRegular(scheduleRepository.find(scheduleId)))
            cancelOccurrence(scheduleId, isSnooze = false)
    }

    /**
     * Prova manual: programa una alarma real d'aquí a uns segons. Passa pel
     * mateix BroadcastReceiver, servei, wake lock i cadena de fallbacks.
     */
    fun scheduleTestNow(
        schedule: Schedule,
        now: Instant = Instant.now(),
        secondsFromNow: Long = 5
    ): Boolean {
        if (!PermissionManager.exactAlarmGranted(context)) return false
        val triggerAt = now.plusSeconds(secondsFromNow.coerceAtLeast(1))
        // Un id diferent garanteix que la prova no substitueixi l'alarma real
        // (PendingIntent identity inclou el requestCode i la data).
        val testSchedule = schedule.copy(
            id = "test-${schedule.id}-${System.currentTimeMillis()}",
            enabled = true
        )
        return runCatching {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAt.toEpochMilli(), showIntent()),
                operationFor(testSchedule, triggerAt, isTest = true)
            )
            true
        }.getOrDefault(false)
    }

    suspend fun snooze(schedule: Schedule, isTest: Boolean): Boolean {
        if (!PermissionManager.exactAlarmGranted(context)) return false
        if (isTest) {
            val at = Instant.now().plusMillis(schedule.snoozeDurationMillis)
            val trial = schedule.copy(id = testSnoozeId(schedule), enabled = true)
            return runCatching {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(at.toEpochMilli(), showIntent()),
                    operationFor(trial, at, isTest = true)
                )
                true
            }.getOrDefault(false)
        }
        return snoozeMutex.withLock {
            val now = System.currentTimeMillis()
            val pending = scheduleRepository.defer(schedule, now, UUID.randomUUID().toString())
                ?: return@withLock false
            if (setSnoozeAlarm(pending, now)) true else {
                // Leave the currently ringing alarm active and allow retry.
                scheduleRepository.cancelSnooze(pending)
                cancelOccurrence(pending.id, isSnooze = true)
                false
            }
        }
    }

    private fun testSnoozeId(schedule: Schedule) = "test-snooze-${schedule.id}"
    fun cancelTestSnooze(schedule: Schedule) = cancelOccurrence(testSnoozeId(schedule), isSnooze = false)

    private suspend fun armPendingSnooze(schedule: Schedule, now: Long): Boolean =
        snoozeMutex.withLock {
            val current = scheduleRepository.find(schedule.id) ?: return@withLock false
            if (current.snoozeToken != schedule.snoozeToken || current.revision != schedule.revision)
                return@withLock false
            setSnoozeAlarm(current, now)
        }

    private fun setSnoozeAlarm(schedule: Schedule, now: Long): Boolean {
        if (!PermissionManager.exactAlarmGranted(context)) return false
        val planned = schedule.snoozeAtMillis ?: return false
        val trigger = AlarmLedger.snoozeTrigger(schedule, now) ?: return false
        return runCatching {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(trigger, showIntent()),
                operationFor(schedule, Instant.ofEpochMilli(planned), isTest = false, isSnooze = true)
            )
            true
        }.getOrDefault(false)
    }

    suspend fun cancelSnooze(schedule: Schedule) = snoozeMutex.withLock {
        val current = scheduleRepository.find(schedule.id)
        if (current != null && current.revision == schedule.revision && current.snoozeToken != null &&
            current.snoozeToken == schedule.snoozeToken) {
            scheduleRepository.cancelSnooze(schedule)
            cancelOccurrence(schedule.id, isSnooze = true)
            true
        } else false
    }

    /**
     * S'executa quan l'alarma ha disparat. El rearmament s'ha de fer sempre,
     * abans d'intentar reproduir res: si el servei no pot arrencar, demà ha de
     * tornar a sonar igualment.
     */
    data class FireResult(val schedule: Schedule, val rearmed: Boolean)

    suspend fun handleAlarmFired(
        schedule: Schedule, plannedAt: Long, isTest: Boolean, isSnooze: Boolean = false
    ): FireResult? {
        if (isSnooze) return snoozeMutex.withLock {
            val now = System.currentTimeMillis()
            val current = scheduleRepository.consumeSnooze(schedule, plannedAt, now)
            if (current == null) {
                // Expired delivery: remove only the matching pending token.
                val stored = scheduleRepository.find(schedule.id)
                if (stored != null && stored.snoozeToken == schedule.snoozeToken && stored.revision == schedule.revision) {
                    if (AlarmLedger.snoozeTrigger(stored, now) == null) {
                        scheduleRepository.cancelSnooze(stored)
                        cancelOccurrence(stored.id, isSnooze = true)
                    } else if (stored.snoozeAtMillis?.let { it > now } == true) {
                        // Clock adjustment raced the broadcast: keep the actual due time.
                        setSnoozeAlarm(stored, now)
                    }
                }
                return@withLock null
            }
            cancelOccurrence(current.id, isSnooze = true)
            FireResult(current, true)
        }
        if (isTest) return FireResult(schedule, true)
        val current = snoozeMutex.withLock {
            val consumed = scheduleRepository.consume(schedule, plannedAt) ?: return@withLock null
            cancelOccurrence(consumed.id, isSnooze = true)
            consumed
        } ?: return null
        if (current.isOneShot) {
            cancelInactiveRegular(current.id)
            return FireResult(current, true)
        }
        val next = NextOccurrenceCalculator.next(current, Instant.now().plusMillis(500))
        val rearmed = if (next != null) RearmRetry.run { arm(current, next) } else false
        if (next == null) snoozeMutex.withLock {
            val stored = scheduleRepository.find(current.id)
            if (stored == null || stored.revision == current.revision &&
                NextOccurrenceCalculator.next(stored, Instant.now()) == null)
                cancelOccurrence(current.id, isSnooze = false)
        }
        return FireResult(current, rearmed)
    }

    private fun userUnlocked(): Boolean = runCatching {
        val manager = context.getSystemService(Context.USER_SERVICE) as UserManager
        manager.isUserUnlocked
    }.getOrDefault(true)

    suspend fun cancel(scheduleId: String) = snoozeMutex.withLock {
        val current = scheduleRepository.find(scheduleId)
        if (AlarmLedger.canCancelRegular(current)) cancelOccurrence(scheduleId, isSnooze = false)
        if (current?.snoozeToken == null) cancelOccurrence(scheduleId, isSnooze = true)
    }

    private fun cancelOccurrence(scheduleId: String, isSnooze: Boolean) {
        val intent = receiverIntent(scheduleId, isSnooze)
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(scheduleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    fun isArmed(scheduleId: String, isSnooze: Boolean = false): Boolean {
        val intent = receiverIntent(scheduleId, isSnooze)
        return PendingIntent.getBroadcast(
            context,
            requestCode(scheduleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) != null
    }

    fun clearTestAlarm(scheduleId: String) {
        cancelOccurrence(scheduleId, isSnooze = false)
    }

    fun operationFor(
        schedule: Schedule,
        plannedAt: Instant,
        isTest: Boolean,
        isSnooze: Boolean = false
    ): PendingIntent {
        val intent = receiverIntent(schedule.id, isSnooze).apply {
            putExtra(PlaybackCommands.EXTRA_SCHEDULE_JSON, AppJson.encodeToString(schedule))
            putExtra(PlaybackCommands.EXTRA_PLANNED_AT, plannedAt.toEpochMilli())
            putExtra(PlaybackCommands.EXTRA_IS_TEST, isTest)
            putExtra(PlaybackCommands.EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(schedule.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun receiverIntent(scheduleId: String, isSnooze: Boolean = false): Intent =
        Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_SCHEDULE
            data = "radiocatalana://schedule/$scheduleId${if (isSnooze) "/snooze" else ""}".toUri()
        }

    private fun showIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            SHOW_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCode(scheduleId: String): Int = 20_000 + (scheduleId.hashCode() and 0x3FFFFF)

    companion object {
        const val ACTION_FIRE_SCHEDULE = "com.filldemaia.cronos.radio.action.FIRE_SCHEDULE"
        private const val SHOW_REQUEST_CODE = 7100
    }
}
