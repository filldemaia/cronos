package com.filldemaia.cronos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class QuarterProgressTest {
    @Test
    fun quartersFillFromRealLocalMinuteAndResetAtHour() {
        fun assertProgress(minute: Int, vararg expected: Float) {
            assertArrayEquals("minute $minute", expected, FloatArray(4) { quarterProgress(minute, it) }, 0.0001f)
        }
        assertProgress(0, 0f, 0f, 0f, 0f)
        assertProgress(14, 14f / 15f, 0f, 0f, 0f)
        assertProgress(15, 1f, 0f, 0f, 0f)
        assertProgress(19, 1f, 4f / 15f, 0f, 0f)
        assertProgress(30, 1f, 1f, 0f, 0f)
        assertProgress(45, 1f, 1f, 1f, 0f)
        assertProgress(54, 1f, 1f, 1f, 9f / 15f)
        assertProgress(59, 1f, 1f, 1f, 14f / 15f)
        assertProgress(0, 0f, 0f, 0f, 0f)
    }

    @Test
    fun secondsSweepMakesExactlyOneClockwiseRevolutionPerMinute() {
        assertEquals(-90f, quarterLightFrame(37, 0).headAngle, .0001f)
        assertEquals(0f, quarterLightFrame(37, 15_000).headAngle, .0001f)
        assertEquals(90f, quarterLightFrame(37, 30_000).headAngle, .0001f)
        assertEquals(180f, quarterLightFrame(37, 45_000).headAngle, .0001f)
        assertEquals(269.994f, quarterLightFrame(37, 59_999).headAngle, .0001f)
    }

    @Test
    fun minutePulseRisesThenReturnsToNormalAndOnlyHourIsGolden() {
        for (minute in 0..59) {
            assertEquals(minute == 0, quarterLightFrame(minute, 550).golden)
            assertEquals(0f, quarterLightFrame(minute, 0).pulse, .0001f)
            assertTrue(quarterLightFrame(minute, 275).pulse in .49f..0.51f)
            assertEquals(1f, quarterLightFrame(minute, 550).pulse, .0001f)
            assertTrue(quarterLightFrame(minute, 1_875).pulse in .49f..0.51f)
            assertEquals(0f, quarterLightFrame(minute, 3_200).pulse, .0001f)
            assertEquals(0f, quarterLightFrame(minute, 59_999).pulse, .0001f)
        }
    }

    @Test
    fun trailingLightFadesAndSeamRemainsContinuous() {
        for (head in listOf(-90f, -3f, 0f, 7f, 90f, 180f, 269.99f)) {
            val stops = quarterLightStops(head)
            assertEquals(0f, stops.first().position, 0f)
            assertEquals(1f, stops.last().position, 0f)
            assertEquals(stops.first().strength, stops.last().strength, .0001f)
            assertTrue(stops.zipWithNext().all { (a,b) -> a.position < b.position })
            assertEquals(.96f, lightStrengthAt(head, head), .0001f)
            assertTrue(lightStrengthAt(head-12, head) > lightStrengthAt(head-28, head))
            assertTrue(lightStrengthAt(head-28, head) > lightStrengthAt(head-51, head))
            assertEquals(0f, lightStrengthAt(head-53, head), .0001f)
            assertEquals(0f, lightStrengthAt(head+8, head), .0001f)
            assertFalse(stops.any { it.strength !in 0f..1f })
        }
    }
}
