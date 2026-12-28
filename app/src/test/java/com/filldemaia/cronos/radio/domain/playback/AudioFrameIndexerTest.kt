package com.filldemaia.cronos.radio.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFrameIndexerTest {
    private fun frame(size: Int, vararg header: Int): ByteArray = ByteArray(size).apply {
        header.forEachIndexed { index, value -> this[index] = value.toByte() }
    }

    @Test fun mp3HeaderSplitAcrossChunksKeepsBothFrames() {
        val frame = frame(417, 0xff, 0xfb, 0x90, 0x00)
        for (split in 1..3) {
            val indexer = AudioFrameIndexer()
            val data = frame + frame
            val frames = indexer.feed(data.copyOfRange(0, split)) + indexer.feed(data.copyOfRange(split, data.size))
            assertEquals("split=$split", listOf(0L, 417L), frames.map { it.offset })
        }
    }

    @Test fun adtsHeaderSplitAcrossChunksKeepsBothFrames() {
        val frame = frame(20, 0xff, 0xf1, 0x50, 0x80, 0x02, 0x9f, 0xfc)
        for (split in 1..6) {
            val indexer = AudioFrameIndexer()
            val data = frame + frame
            val frames = indexer.feed(data.copyOfRange(0, split)) + indexer.feed(data.copyOfRange(split, data.size))
            assertEquals("split=$split", listOf(0L, 20L), frames.map { it.offset })
        }
    }

    @Test fun mp3HeaderSplitAfterFirstFrameKeepsNextFrame() {
        val frame = frame(417, 0xff, 0xfb, 0x90, 0x00)
        for (split in 1..3) {
            val indexer = AudioFrameIndexer()
            val data = frame + frame
            val frames = indexer.feed(data.copyOfRange(0, frame.size + split)) +
                indexer.feed(data.copyOfRange(frame.size + split, data.size))
            assertEquals("split=$split", listOf(0L, 417L), frames.map { it.offset })
        }
    }
    @Test fun falseAdtsSyncBeforeMp3DoesNotLockWrongFormat() {
        val falseHeader = byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0xfc.toByte(), 0, 0, 0, 0)
        val mp3 = frame(417, 0xff, 0xfb, 0x90, 0x00)
        val indexer = AudioFrameIndexer()
        val frames = indexer.feed(falseHeader + mp3 + mp3)
        assertEquals(AudioFrameIndexer.Container.MP3, indexer.container)
        assertEquals(listOf(7L, 424L), frames.map { it.offset })
    }

    @Test fun mp3Mpeg25SyncIsRecognized() {
        val mp3 = frame(417, 0xff, 0xe3, 0x80, 0x00)
        // MPEG 2.5 Layer III, 64 kbps at 11.025 kHz: 417 bytes/frame.
        val indexer = AudioFrameIndexer()
        assertEquals(listOf(0L, 417L), indexer.feed(mp3 + mp3).map { it.offset })
    }
}
