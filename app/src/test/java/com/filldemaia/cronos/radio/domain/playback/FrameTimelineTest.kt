package com.filldemaia.cronos.radio.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameTimelineTest {
    @Test fun durationLimitRemovesOnlyOlderFrames() {
        val timeline = FrameTimeline()
        repeat(6) { timeline.addFrame(it.toLong() * 100, 1_000_000) }
        timeline.pruneToDuration(3_000_000)
        assertEquals(listOf(3_000_000L, 4_000_000L, 5_000_000L), timeline.snapshot().map { it.startTimeUs })
        assertEquals(6_000_000L, timeline.latestTimeUs())
    }

    @Test fun shortRecordingKeepsEverything() {
        val timeline = FrameTimeline()
        repeat(2) { timeline.addFrame(it.toLong(), 1_000_000) }
        timeline.pruneToDuration(3_000_000)
        assertEquals(0L, timeline.firstFrame()?.startTimeUs)
    }
    @Test fun searchesRemainCorrectWithALongPrunedBuffer() {
        val timeline = FrameTimeline()
        repeat(100_000) { timeline.addFrame(it.toLong() * 100, 25_000) }
        timeline.pruneBefore(5_000_000L)
        assertEquals(5_000_000L, timeline.firstFrameAtOrAfterOffset(4_999_950L)?.offset)
        assertEquals(5_000_100L, timeline.firstFrameAtOrAfterOffset(5_000_001L)?.offset)
        assertEquals(null, timeline.firstFrameAtOrAfterOffset(10_000_000L))
        assertEquals(1_250_000_000L, timeline.frameAtOrBefore(1_250_012_345L)?.startTimeUs)
        assertEquals(1_250_025_000L, timeline.frameAtOrAfter(1_250_012_345L)?.startTimeUs)
        assertEquals(1_250_000_000L, timeline.timeAtOffset(5_000_050L))
    }
}
