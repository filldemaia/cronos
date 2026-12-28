package com.filldemaia.cronos.radio.alarm

import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.domain.schedule.AlarmLedger
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json

class DurableSnoozeTest {
    private val now = 1_000_000L
    private val single = Schedule(id = "one", hour = 7, minute = 0, stationId = "radio", oneShotAtMillis = now)
    private val recurring = single.copy(id = "repeat", oneShotAtMillis = null)
    private fun consumed(schedule: Schedule) = AlarmLedger.consume(listOf(schedule), schedule, now)!!
    private fun deferred(schedule: Schedule = single): Pair<List<Schedule>, Schedule> {
        val (ledger, ringing) = consumed(schedule)
        return AlarmLedger.defer(ledger, ringing, now, "first")!!
    }

    @Test fun oneShotSnoozeSurvivesPersistenceAndReboot() {
        val (ledger, pending) = deferred()
        val restored = Json.decodeFromString<List<Schedule>>(Json.encodeToString(ledger))
        val at = now + AlarmLedger.SNOOZE_MILLIS
        assertFalse(restored.single().enabled)
        assertEquals(at, AlarmLedger.snoozeTrigger(restored.single(), now + 60_000))
        val (after, ringing) = AlarmLedger.consumeSnooze(restored, pending, at, at)!!
        assertFalse(ringing.enabled)
        assertNull(ringing.snoozeToken)
        assertEquals("first", ringing.lastSnoozeToken)
        assertNull(AlarmLedger.consumeSnooze(after, pending, at, at))
    }

    @Test fun recurringSnoozeDoesNotDisableTomorrow() {
        val (ledger, pending) = deferred(recurring)
        val at = pending.snoozeAtMillis!!
        val (after, ringing) = AlarmLedger.consumeSnooze(ledger, pending, at, at)!!
        assertTrue(ringing.enabled)
        assertEquals(now, ringing.lastFiredAtMillis)
        val (_, again) = AlarmLedger.defer(after, ringing, at, "second")!!
        assertEquals(at + AlarmLedger.SNOOZE_MILLIS, again.snoozeAtMillis)
        assertEquals("second", again.snoozeToken)
        assertNull(AlarmLedger.defer(listOf(again), ringing, at, "third"))
    }

    @Test fun overdueRebootRingsOnlyWithinGraceAndNeverEarly() {
        val (ledger, pending) = deferred()
        val at = pending.snoozeAtMillis!!
        assertNull(AlarmLedger.consumeSnooze(ledger, pending, at, at - 1))
        assertEquals(at + 60_000, AlarmLedger.snoozeTrigger(pending, at + 60_000))
        assertNotNull(AlarmLedger.consumeSnooze(ledger, pending, at, at + 60_000))
        val expired = at + AlarmLedger.SNOOZE_GRACE_MILLIS + 1
        assertNull(AlarmLedger.snoozeTrigger(pending, expired))
        assertNull(AlarmLedger.consumeSnooze(ledger, pending, at, expired))
    }

    @Test fun editDeleteCancelAndNewRegularOccurrenceInvalidateOldSnooze() {
        val (ledger, pending) = deferred(recurring)
        val at = pending.snoozeAtMillis!!
        assertNull(AlarmLedger.consumeSnooze(AlarmLedger.edit(ledger, pending.copy(minute = 30)), pending, at, at))
        assertNull(AlarmLedger.consumeSnooze(emptyList(), pending, at, at))
        assertNull(AlarmLedger.consumeSnooze(AlarmLedger.cancelSnooze(ledger, pending), pending, at, at))
        val (regular, _) = AlarmLedger.consume(ledger, pending, now + 2 * 60_000)!!
        assertNull(AlarmLedger.consumeSnooze(regular, pending, at, at))
    }

    @Test fun failedArmRollbackCanRetryWithoutAcceptingStaleToken() {
        val (ledger, pending) = deferred()
        val cleared = AlarmLedger.cancelSnooze(ledger, pending)
        val (_, ringing) = consumed(single)
        val (retry, next) = AlarmLedger.defer(cleared, ringing, now, "retry")!!
        val at = next.snoozeAtMillis!!
        assertNull(AlarmLedger.consumeSnooze(retry, pending, at, at))
        assertEquals(retry, AlarmLedger.cancelSnooze(retry, pending))
        assertNotNull(AlarmLedger.consumeSnooze(retry, next, at, at))
    }

    @Test fun oldGenerationCannotCreateSnooze() {
        val (ledger, ringing) = consumed(single)
        assertNull(AlarmLedger.defer(AlarmLedger.edit(ledger, ringing), ringing, now, "old"))
        assertNull(AlarmLedger.defer(emptyList(), ringing, now, "old"))
    }
}
