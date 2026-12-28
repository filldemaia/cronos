package com.filldemaia.cronos.radio.playback

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class AlarmToneFileCacheTest {
    @get:Rule val folder = TemporaryFolder()

    // Synthetic silence fixture; not a recording or a musical passage.
    private fun writeFixture(file: File, dataSize: Int) {
        RandomAccessFile(file, "rw").use {
            it.setLength(44L + dataSize)
            it.writeBytes("RIFF")
            it.writeInt(Integer.reverseBytes(36 + dataSize))
            it.writeBytes("WAVE")
            it.seek(36)
            it.writeBytes("data")
            it.writeInt(Integer.reverseBytes(dataSize))
        }
    }

    @Test fun truncatedOldFileIsRegeneratedAndValidFileReused() {
        val target = File(folder.root, "tone.wav")
        writeFixture(target, 128)
        RandomAccessFile(target, "rw").use { it.setLength(60) }
        var generations = 0
        repeat(2) {
            assertEquals(target, AlarmToneFileCache.ensure(target, 128) {
                generations++
                writeFixture(it, 128)
            })
        }
        assertEquals(1, generations)
        assertEquals(172L, target.length())
    }

    @Test fun interruptedGenerationDoesNotPublishPartialFile() {
        val target = File(folder.root, "tone.wav")
        try {
            AlarmToneFileCache.ensure(target, 128) {
                it.writeBytes(ByteArray(60))
                throw java.io.IOException("interrupted")
            }
            fail("Expected interruption")
        } catch (_: java.io.IOException) { }
        assertFalse(target.exists())
        assertTrue(folder.root.listFiles()!!.isEmpty())
        assertEquals(target, AlarmToneFileCache.ensure(target, 128) { writeFixture(it, 128) })
    }

    @Test fun sameLengthCorruptedHeaderIsRegenerated() {
        val target = File(folder.root, "tone.wav").apply { writeBytes(ByteArray(172)) }
        var generated = false
        AlarmToneFileCache.ensure(target, 128) {
            generated = true
            writeFixture(it, 128)
        }
        assertTrue(generated)
    }
}
