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

    @Test
    fun `catalog order is preserved and retired station is hidden`() {
        val stations = listOf("catalunya-radio", "icat", "rac1", "rac105", "rac1-mes1", "custom-1")
        assertEquals(
            listOf("catalunya-radio", "icat", "rac1", "rac105", "custom-1"),
            stationDisplayOrder(stations) { it }
        )
        assertFalse(isSelectableStation("rac1-mes1"))
        assertTrue(isSelectableStation("rac1"))
    }

    @Test
    fun `only active playing station becomes featured`() {
        val stations = listOf("catalunya-radio", "icat", "rac1", "custom-1")
        assertEquals(null, featuredStation(stations, "rac1", false) { it })
        assertEquals("icat", featuredStation(stations, "icat", true) { it })
        assertEquals("custom-1", featuredStation(stations, "custom-1", true) { it })
        assertEquals(null, featuredStation(stations, "rac1-mes1", true) { it })
        assertEquals(null, featuredStation(stations, null, true) { it })
    }

    @Test
    fun `ordinary station rows stay balanced at phone and tablet widths`() {
        // Fifteen visible built-ins in an idle mosaic.
        assertEquals(listOf(3, 3, 3, 3, 3), stationGridRowSizes(15, 3))
        assertEquals(listOf(4, 4, 4, 3), stationGridRowSizes(15, 4))
        assertEquals(listOf(5, 5, 5), stationGridRowSizes(15, 6))
        // With a custom station, avoid a lone card at the end of a 3-column grid.
        assertEquals(listOf(3, 3, 3, 3, 2, 2), stationGridRowSizes(16, 3))
        assertEquals(listOf(2, 2, 1), stationGridRowSizes(5, 2))
        assertEquals(listOf(1, 1, 1), stationGridRowSizes(3, 1))
        assertEquals(emptyList<Int>(), stationGridRowSizes(0, 3))
    }

    @Test
    fun `balanced rows account for every station and respect the column limit`() {
        for (columns in 1..6) {
            for (count in 0..100) {
                val rows = stationGridRowSizes(count, columns)
                assertEquals(count, rows.sum())
                assertTrue(rows.all { it in 1..columns })
                if (rows.isNotEmpty()) {
                    assertTrue(rows.max() - rows.min() <= 1)
                    if (columns >= 3 && count >= 2) assertTrue(rows.all { it >= 2 })
                }
            }
        }
    }
}
