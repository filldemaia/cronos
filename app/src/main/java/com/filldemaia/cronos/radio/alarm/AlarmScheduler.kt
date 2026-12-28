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

        if (!PermissionManager.exactAlarmGranted(context)) {
            return ArmSummary(
                armed = 0,
                failed = schedules.count { it.enabled },
                nextAt = null
            )
        }

        var armed = 0
        var failed = 0
        var nextOverall: Instant? = null
        for (schedule in schedules) {
            if (!schedule.enabled) {
                cancel(schedule.id)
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
    ): Boolean {
        if (!PermissionManager.exactAlarmGranted(context)) return false
        val current = scheduleRepository.find(schedule.id) ?: return false
        if (!current.enabled || current.copy(revision = schedule.revision, lastFiredAtMillis = schedule.lastFiredAtMillis) != schedule) return false
        return runCatching {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(nextAt.toEpochMilli(), showIntent()),
                operationFor(current, nextAt, isTest = false)
            )
            true
        }.getOrDefault(false)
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

    fun snooze(schedule: Schedule): Boolean {
        if (!PermissionManager.exactAlarmGranted(context)) return false
        val triggerAt = Instant.now().plusSeconds(9 * 60L)
        val snoozed = schedule.copy(id = "snooze-${schedule.id}-${System.currentTimeMillis()}", enabled = true)
        return runCatching {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAt.toEpochMilli(), showIntent()),
                operationFor(snoozed, triggerAt, isTest = false, isSnooze = true)
            )
            true
        }.getOrDefault(false)
    }

    /**
     * S'executa quan l'alarma ha disparat. El rearmament s'ha de fer sempre,
     * abans d'intentar reproduir res: si el servei no pot arrencar, demà ha de
     * tornar a sonar igualment.
     */
    data class FireResult(val schedule: Schedule, val rearmed: Boolean)

    suspend fun handleAlarmFired(schedule: Schedule, plannedAt: Long, isTest: Boolean): FireResult? {
        if (isTest) return FireResult(schedule, true)
        val current = scheduleRepository.consume(schedule, plannedAt) ?: return null
        if (current.isOneShot) {
            cancel(current.id)
            return FireResult(current, true)
        }
        val next = NextOccurrenceCalculator.next(current, Instant.now().plusMillis(500))
        val rearmed = if (next != null) RearmRetry.run { arm(current, next) } else false
        if (next == null) cancel(current.id)
        return FireResult(current, rearmed)
    }

    private fun userUnlocked(): Boolean = runCatching {
        val manager = context.getSystemService(Context.USER_SERVICE) as UserManager
        manager.isUserUnlocked
    }.getOrDefault(true)

    fun cancel(scheduleId: String) {
        val intent = receiverIntent(scheduleId)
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

    fun isArmed(scheduleId: String): Boolean {
        val intent = receiverIntent(scheduleId)
        return PendingIntent.getBroadcast(
            context,
            requestCode(scheduleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) != null
    }

    fun clearTestAlarm(scheduleId: String) {
        cancel(scheduleId)
    }

    fun operationFor(
        schedule: Schedule,
        plannedAt: Instant,
        isTest: Boolean,
        isSnooze: Boolean = false
    ): PendingIntent {
        val intent = receiverIntent(schedule.id).apply {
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

    private fun receiverIntent(scheduleId: String): Intent =
        Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_SCHEDULE
            data = "radiocatalana://schedule/$scheduleId".toUri()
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
