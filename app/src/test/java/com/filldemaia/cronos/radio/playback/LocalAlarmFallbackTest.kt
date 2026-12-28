package com.filldemaia.cronos.radio.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalAlarmFallbackTest {
    @Test fun systemSoundFirst() = runBlocking {
        val events = mutableListOf<String>()
        val started = LocalAlarmFallback.start(
            generated = { events += "generated" },
            system = { events += "system" },
            emergency = { events += "emergency" }
        )
        assertTrue(started)
        assertEquals(listOf("system"), events)
    }

    @Test fun unavailableSystemSoundStartsOfflineTone() = runBlocking {
        val events = mutableListOf<String>()
        val started = LocalAlarmFallback.start(
            generated = { events += "generated" },
            system = { events += "system"; error("no provider") },
            emergency = { events += "emergency" }
        )
        assertTrue(started)
        assertEquals(listOf("system", "generated"), events)
    }

    @Test fun bothPlayersFailTriggersEmergency() = runBlocking {
        val events = mutableListOf<String>()
        val started = LocalAlarmFallback.start(
            generated = { events += "generated"; error("disk") },
            system = { events += "system"; error("player") },
            emergency = { events += "emergency" }
        )
        assertFalse(started)
        assertEquals(listOf("system", "generated", "emergency"), events)
    }

    @Test fun cancellationDoesNotStartFallback() = runBlocking {
        val events = mutableListOf<String>()
        try {
            LocalAlarmFallback.start(
                generated = { events += "generated" },
                system = { throw CancellationException() },
                emergency = { events += "emergency" }
            )
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertTrue(events.isEmpty())
        }
    }
}
