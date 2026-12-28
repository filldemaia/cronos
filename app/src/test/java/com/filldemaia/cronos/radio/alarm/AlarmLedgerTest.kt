package com.filldemaia.cronos.radio.alarm

import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.domain.schedule.AlarmLedger
import org.junit.Assert.*
import org.junit.Test

class AlarmLedgerTest {
    private val single = Schedule(id = "one", hour = 7, minute = 0, stationId = "radio", oneShotAtMillis = 1000)
    private val recurring = single.copy(id = "repeat", oneShotAtMillis = null)

    @Test fun migratedConsumedOneShotRemainsDisabled() {
        assertFalse(AlarmLedger.migrate(listOf(single), listOf(single.copy(enabled = false))).single().enabled)
    }

    @Test fun explicitNewDateWinsLegacyConflict() {
        val edited = single.copy(oneShotAtMillis = 2000)
        assertEquals(edited, AlarmLedger.migrate(listOf(edited), listOf(single.copy(enabled = false))).single())
    }

    @Test fun directBootConsumptionIsIdempotent() {
        val (ledger, consumed) = AlarmLedger.consume(listOf(single), single, 1000)!!
        assertFalse(consumed.enabled)
        assertNull(AlarmLedger.consume(ledger, single, 1000))
    }

    @Test fun recurringDeliveryCanBeConsumedOnlyOnce() {
        val (ledger, consumed) = AlarmLedger.consume(listOf(recurring), recurring, 1000)!!
        assertTrue(consumed.enabled)
        assertNull(AlarmLedger.consume(ledger, recurring, 1000))
        assertNotNull(AlarmLedger.consume(ledger, consumed, 2000))
    }

    @Test fun staleArmingAndCancellationRespectCurrentLedger() {
        val edited = AlarmLedger.edit(listOf(single), single.copy(minute = 30, oneShotAtMillis = 2000)).single()
        assertFalse(AlarmLedger.canArm(edited, single, 1000))
        assertTrue(AlarmLedger.canArm(edited, edited, 2000))
        assertFalse(AlarmLedger.canCancelRegular(edited))
        assertTrue(AlarmLedger.canCancelRegular(edited.copy(enabled = false)))
        assertTrue(AlarmLedger.canCancelRegular(null))
        val consumed = recurring.copy(lastFiredAtMillis = 1000)
        assertFalse(AlarmLedger.canArm(consumed, recurring, 1000))
        assertTrue(AlarmLedger.canArm(consumed, recurring, 2000))
    }

    @Test fun oneShotRejectsUnexpectedOccurrence() {
        assertNull(AlarmLedger.consume(listOf(single), single, 999))
        assertNull(AlarmLedger.consume(listOf(single), single, 1001))
        assertNotNull(AlarmLedger.consume(listOf(single), single, 1000))
    }

    @Test fun staleIntentCannotRecreateDeletedOrEditedAlarm() {
        assertNull(AlarmLedger.consume(emptyList(), single, 1000))
        val changed = AlarmLedger.edit(listOf(single), single.copy(minute = 30, oneShotAtMillis = 2000))
        assertNull(AlarmLedger.consume(changed, single, 1000))
        assertNotNull(AlarmLedger.consume(changed, changed.single(), 2000))
    }
}
