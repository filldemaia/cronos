package com.filldemaia.cronos.radio.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioRewindPolicyTest {
    private val minuteUs = 60_000_000L

    @Test
    fun `authorized source with longer history is capped to one hour`() {
        val actual = RadioRewindPolicy.window(0L, 120 * minuteUs, authorized = true)
        assertEquals(60 * minuteUs, actual.startUs)
        assertEquals(60 * minuteUs, actual.durationUs)
        assertEquals(actual.startUs, actual.clampSeek(0L))
    }

    @Test
    fun `short available history is not extended artificially`() {
        val actual = RadioRewindPolicy.window(115 * minuteUs, 120 * minuteUs, authorized = true)
        assertEquals(115 * minuteUs, actual.startUs)
        assertEquals(5 * minuteUs, actual.durationUs)
    }

    @Test
    fun `website capability does not enable unauthorized player history`() {
        val actual = RadioRewindPolicy.window(0L, 120 * minuteUs, authorized = false)
        assertTrue(actual.isEmpty)
        assertEquals(actual.liveEdgeUs, actual.startUs)
        assertEquals("https://www.rac1.cat/directe", RadioRewindPolicy.officialPage("rac1"))
    }

    @Test
    fun `invalid unknown or empty windows remain empty`() {
        assertTrue(RadioRewindPolicy.window(-1L, 50L, authorized = true).isEmpty)
        assertTrue(RadioRewindPolicy.window(51L, 50L, authorized = true).isEmpty)
        assertTrue(RadioRewindPolicy.window(50L, 50L, authorized = true).isEmpty)
        assertTrue(RadioRewindPolicy.window(0L, -1L, authorized = true).isEmpty)
    }

    @Test
    fun `official links exist only for verified groups not sibling stations`() {
        assertEquals("https://www.3cat.cat/3cat/directes/catalunya-radio/",
            RadioRewindPolicy.officialPage("catalunya-radio"))
        assertEquals("https://www.3cat.cat/3cat/directes/3catinfo-radio/",
            RadioRewindPolicy.officialPage("catalunya-informacio"))
        assertEquals("https://www.3cat.cat/3cat/directes/catalunya-musica/",
            RadioRewindPolicy.officialPage("catalunya-musica"))
        assertEquals("https://www.3cat.cat/3cat/directes/icat/",
            RadioRewindPolicy.officialPage("icat"))
        assertNull(RadioRewindPolicy.officialPage("rac105"))
        assertNull(RadioRewindPolicy.officialPage("rac1-mes1"))
        assertNull(RadioRewindPolicy.officialPage("custom"))
    }
}
