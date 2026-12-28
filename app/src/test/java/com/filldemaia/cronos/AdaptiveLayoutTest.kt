package com.filldemaia.cronos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {
    @Test
    fun `phones use bottom navigation and wider screens use a rail`() {
        assertFalse(useNavigationRail(320f, 650f))
        assertFalse(useNavigationRail(412f, 800f))
        assertFalse(useNavigationRail(599f, 360f))
        assertFalse(useNavigationRail(800f, 1100f))
        assertTrue(useNavigationRail(600f, 360f))
        assertTrue(useNavigationRail(840f, 1100f))
        assertTrue(useNavigationRail(1280f, 800f))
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
