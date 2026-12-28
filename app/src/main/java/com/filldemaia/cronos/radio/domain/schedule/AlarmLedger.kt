package com.filldemaia.cronos.radio.domain.schedule

import com.filldemaia.cronos.radio.data.model.Schedule

/** Pure rules for the single authoritative, device-protected alarm ledger. */
internal object AlarmLedger {
    // v2.0.1 had two copies. A consumed one-shot with identical configuration
    // must not be re-enabled by its stale credential-protected counterpart.
    fun migrate(ce: List<Schedule>, de: List<Schedule>): List<Schedule> =
        ce.map { old ->
            val copy = de.firstOrNull { it.id == old.id }
            if (old.enabled && old.isOneShot && copy == old.copy(enabled = false))
                copy ?: old
            else old
        }

    fun edit(all: List<Schedule>, schedule: Schedule): List<Schedule> {
        val old = all.firstOrNull { it.id == schedule.id }
        val updated = schedule.copy(
            revision = (old?.revision ?: 0L) + 1,
            lastFiredAtMillis = 0L,
            snoozeAtMillis = null,
            snoozeToken = null,
            lastSnoozeToken = null
        )
        return (all.filterNot { it.id == updated.id } + updated)
            .sortedWith(compareBy({ it.hour }, { it.minute }, { it.createdAtMillis }))
    }

    /** The caller may have obtained the schedule before its save assigned a
     * revision, but it may not arm a different configuration or a consumed occurrence. */
    fun canArm(current: Schedule?, requested: Schedule, plannedAt: Long): Boolean =
        current != null && current.enabled && plannedAt > current.lastFiredAtMillis &&
            (!current.isOneShot || current.oneShotAtMillis == plannedAt) &&
            current.copy(
                revision = requested.revision, lastFiredAtMillis = requested.lastFiredAtMillis,
                snoozeAtMillis = requested.snoozeAtMillis, snoozeToken = requested.snoozeToken,
                lastSnoozeToken = requested.lastSnoozeToken
            ) == requested

    fun canCancelRegular(current: Schedule?): Boolean = current?.enabled != true

    fun consume(all: List<Schedule>, incoming: Schedule, plannedAt: Long): Pair<List<Schedule>, Schedule>? {
        val current = all.firstOrNull { it.id == incoming.id } ?: return null
        if (!current.enabled || current.revision != incoming.revision ||
            plannedAt <= current.lastFiredAtMillis ||
            (current.isOneShot && current.oneShotAtMillis != plannedAt)) return null
        val updated = current.copy(
            enabled = !current.isOneShot,
            lastFiredAtMillis = plannedAt,
            // A new regular occurrence supersedes the older postponed one.
            snoozeAtMillis = null,
            snoozeToken = null,
            lastSnoozeToken = null
        )
        return (all.map { if (it.id == current.id) updated else it }) to updated
    }

    const val SNOOZE_MILLIS = 9 * 60_000L
    // A reboot may cross the snooze time: ring when the phone returns within
    // half an hour, never resurrect a wakeup from hours/days ago.
    const val SNOOZE_GRACE_MILLIS = 30 * 60_000L

    fun defer(
        all: List<Schedule>, ringing: Schedule, now: Long, token: String
    ): Pair<List<Schedule>, Schedule>? {
        val current = all.firstOrNull { it.id == ringing.id } ?: return null
        if (current.revision != ringing.revision || current.lastFiredAtMillis <= 0 ||
            current.lastFiredAtMillis != ringing.lastFiredAtMillis ||
            current.lastSnoozeToken != ringing.lastSnoozeToken ||
            current.snoozeToken != null) return null
        val updated = current.copy(snoozeAtMillis = now + SNOOZE_MILLIS, snoozeToken = token)
        return (all.map { if (it.id == current.id) updated else it }) to updated
    }

    /** The receipt must survive a reboot and distinguish repeat snoozes. */
    fun consumeSnooze(
        all: List<Schedule>, incoming: Schedule, plannedAt: Long, now: Long
    ): Pair<List<Schedule>, Schedule>? {
        val current = all.firstOrNull { it.id == incoming.id } ?: return null
        if (current.revision != incoming.revision || current.snoozeToken == null ||
            current.snoozeToken != incoming.snoozeToken || current.snoozeAtMillis != plannedAt ||
            snoozeTrigger(current, now) == null || plannedAt > now) return null
        val updated = current.copy(
            snoozeAtMillis = null, snoozeToken = null, lastSnoozeToken = current.snoozeToken
        )
        return (all.map { if (it.id == current.id) updated else it }) to updated
    }

    fun cancelSnooze(all: List<Schedule>, incoming: Schedule): List<Schedule> =
        all.map { current ->
            if (current.id == incoming.id && current.revision == incoming.revision &&
                current.snoozeToken != null && current.snoozeToken == incoming.snoozeToken) {
                current.copy(snoozeAtMillis = null, snoozeToken = null)
            } else current
        }

    fun snoozeTrigger(schedule: Schedule, now: Long): Long? {
        val at = schedule.snoozeAtMillis ?: return null
        if (schedule.snoozeToken == null || now - at > SNOOZE_GRACE_MILLIS) return null
        return maxOf(at, now)
    }

}
