package com.filldemaia.cronos.radio.domain.schedule

import com.filldemaia.cronos.radio.data.model.Schedule
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ClockRollbackTest {
    private val zone = ZoneId.of("Europe/Madrid")

    @Test fun rollbackCannotArmAlreadyConsumedOccurrence() {
        val fired = Instant.parse("2026-12-28T06:00:00Z")
        val earlier = Instant.parse("2026-12-28T05:30:00Z")
        val schedule = Schedule(hour = 7, minute = 0, stationId = "test", lastFiredAtMillis = fired.toEpochMilli())
        assertEquals(Instant.parse("2026-12-29T06:00:00Z"), NextOccurrenceCalculator.next(schedule, earlier, zone))
        assertTrue(AlarmLedger.canArm(schedule, schedule, NextOccurrenceCalculator.next(schedule, earlier, zone)!!.toEpochMilli()))
    }

    @Test fun invalidLegacyTimeReportsNoOccurrenceInsteadOfCrashing() {
        val schedule = Schedule(hour = 25, minute = 0, stationId = "test")
        assertNull(NextOccurrenceCalculator.next(schedule, Instant.parse("2026-12-28T05:30:00Z"), zone))
    }
}
