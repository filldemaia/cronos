package com.filldemaia.cronos.radio.domain.playback

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RadioBufferAllocatorTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cancellationReleasesFileBeforeNextAttemptReusesItsPath() = runBlocking {
        val allocator = RadioBufferAllocator()
        val file = File(folder.root, "timeshift.buffer")
        val opened = CountDownLatch(1)
        val allowReturn = CountDownLatch(1)
        val old = async(Dispatchers.Default) {
            allocator.open(Dispatchers.IO) {
                DiskRingBuffer(file, 8).also {
                    it.append(byteArrayOf(1, 2, 3))
                    opened.countDown()
                    check(allowReturn.await(5, TimeUnit.SECONDS))
                }
            }
        }
        try {
            assertTrue(opened.await(5, TimeUnit.SECONDS))
            old.cancel()
            val next = async(Dispatchers.Default) {
                allocator.open(Dispatchers.IO) {
                    // The cancelled handoff must close/delete its own buffer
                    // before a new attempt may create the same fixed filename.
                    assertFalse(file.exists())
                    DiskRingBuffer(file, 8)
                }
            }
            allowReturn.countDown()
            old.cancelAndJoin()
            val buffer = next.await()
            try {
                buffer.append(byteArrayOf(9, 8, 7))
                val bytes = ByteArray(3)
                assertEquals(3, buffer.read(0, bytes, 0, bytes.size))
                assertArrayEquals(byteArrayOf(9, 8, 7), bytes)
            } finally { buffer.close() }
            assertFalse(file.exists())
        } finally {
            allowReturn.countDown()
            old.cancelAndJoin()
        }
    }

    @Test fun decoderEventsDoNotBelongToAnAttemptUntilOwnSourceAttached() {
        val fence = PlayerSourceFence()
        assertFalse(fence.accepts(1))
        fence.attach(1)
        assertTrue(fence.accepts(1))
        assertFalse(fence.accepts(2))
        fence.detach()
        assertFalse(fence.accepts(1))
        assertFalse(fence.accepts(2))
        fence.attach(2)
        assertTrue(fence.accepts(2))
        assertFalse(fence.accepts(1))
    }
}
