package com.filldemaia.cronos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {
    @Test
    fun `portrait phone with room retains the existing clock`() {
        assertFalse(useFlowingClock(360f, 600f, 1f))
        assertFalse(useFlowingClock(412f, 800f, 1f))
    }

    @Test
    fun `constrained screens and large fonts use non-overlapping flow`() {
        assertTrue(useFlowingClock(320f, 650f, 1f))
        assertTrue(useFlowingClock(360f, 450f, 1f))
        assertTrue(useFlowingClock(800f, 360f, 1f))
        assertTrue(useFlowingClock(800f, 1100f, 1f))
        assertTrue(useFlowingClock(360f, 600f, 1.3f))
        assertTrue(useFlowingClock(412f, 800f, 2f))
    }

    @Test
    fun `grid preserves three columns on ordinary phones and expands on tablets`() {
        assertEquals(2, stationGridColumns(284f, 1f))
        assertEquals(3, stationGridColumns(324f, 1f))
        assertEquals(4, stationGridColumns(600f, 1f))
        assertEquals(5, stationGridColumns(800f, 1f))
        assertEquals(6, stationGridColumns(1080f, 1f))
    }

    @Test
    fun `grid reduces columns for larger font sizes and very narrow areas`() {
        assertEquals(1, stationGridColumns(284f, 2f))
        assertEquals(2, stationGridColumns(500f, 1.3f))
        assertEquals(3, stationGridColumns(1080f, 2f))
        assertEquals(1, stationGridColumns(100f, 1f))
    }
}
