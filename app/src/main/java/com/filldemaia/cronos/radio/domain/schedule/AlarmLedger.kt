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
            lastFiredAtMillis = 0L
        )
        return (all.filterNot { it.id == updated.id } + updated)
            .sortedWith(compareBy({ it.hour }, { it.minute }, { it.createdAtMillis }))
    }

    fun consume(all: List<Schedule>, incoming: Schedule, plannedAt: Long): Pair<List<Schedule>, Schedule>? {
        val current = all.firstOrNull { it.id == incoming.id } ?: return null
        if (!current.enabled || current.revision != incoming.revision ||
            plannedAt <= current.lastFiredAtMillis) return null
        val updated = current.copy(
            enabled = !current.isOneShot,
            lastFiredAtMillis = plannedAt
        )
        return (all.map { if (it.id == current.id) updated else it }) to updated
    }
}
