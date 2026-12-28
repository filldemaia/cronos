package com.filldemaia.cronos.radio.playback

import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import com.filldemaia.cronos.radio.domain.playback.PendingSeek
import com.filldemaia.cronos.radio.domain.playback.SeekTarget
import com.filldemaia.cronos.radio.domain.playback.TimeshiftWindow
import com.filldemaia.cronos.radio.domain.playback.liveReadTarget
import com.filldemaia.cronos.radio.domain.playback.planSeek
import org.junit.Assert.*
import org.junit.Test

class LiveListeningTest {
    private val base = PlaybackSnapshot(mode = PlaybackMode.TIMESHIFT, liveEdgeUs = 120_000_000L,
        positionUs = 110_000_000L, isPlaying = true)

    @Test fun liveUIStaysAtEdgeDespiteVariableTechnicalLatency() {
        for (latency in listOf(0L, 2_000_000L, 10_000_000L, 15_000_000L)) {
            val snapshot = base.copy(positionUs = base.liveEdgeUs - latency)
            assertTrue(snapshot.isAtLive)
            assertEquals(1f, snapshot.displayProgress, 0f)
            assertEquals(snapshot.liveEdgeUs, snapshot.displayPositionUs)
            assertEquals("-00:00", snapshot.delayLabel)
            // The true playback position remains available for the timestamp and real seeks.
            assertEquals(latency, snapshot.window.delayUs(snapshot.positionUs))
        }
        val buffering = base.copy(isBuffering = true, isPlaying = false)
        assertTrue(buffering.isAtLive)
    }

    @Test fun intentionalRewindEvenUnderTwoSecondsStaysDelayed() {
        val plan = planSeek(base.window, 119_000_000L, ListeningIntent.LIVE)
        val snapshot = base.copy(positionUs = plan.readTargetUs, listeningIntent = plan.intent)
        assertFalse(snapshot.isAtLive)
        assertEquals("-00:01", snapshot.delayLabel)
        assertTrue(snapshot.displayProgress < 1f)
        assertEquals(ListeningIntent.DELAYED, snapshot.listeningIntent.afterResume(true))
    }

    @Test fun pauseAccumulatesActualDelayAndResumeKeepsPosition() {
        val paused = base.copy(listeningIntent = ListeningIntent.PAUSED, isPlaying = false)
        val later = paused.copy(liveEdgeUs = 125_000_000L)
        assertFalse(later.isAtLive)
        assertEquals("-00:15", later.delayLabel)
        assertEquals(paused.positionUs, later.displayPositionUs)
        assertEquals(ListeningIntent.DELAYED, later.listeningIntent.afterResume(true))
        val pausedSeek = planSeek(later.window, later.window.liveEdgeUs, ListeningIntent.PAUSED)
        assertEquals(ListeningIntent.PAUSED, pausedSeek.intent)
        assertEquals(later.window.liveEdgeUs, pausedSeek.readTargetUs)
    }

    @Test fun explicitGoLiveAndForwardToEdgeUsePlayableMargin() {
        val window = base.window
        for (intent in ListeningIntent.entries) {
            val goLive = planSeek(window, Long.MAX_VALUE, intent, explicitlyLive = true)
            assertEquals(ListeningIntent.LIVE, goLive.intent)
            assertTrue(goLive.intent.wantsPlayback)
            assertEquals(window.liveEdgeUs - 2_500_000L, goLive.readTargetUs)
        }
        val forward = planSeek(window, window.liveEdgeUs + 1_000_000L, ListeningIntent.DELAYED)
        assertEquals(ListeningIntent.LIVE, forward.intent)
        assertEquals(liveReadTarget(window), forward.readTargetUs)
        assertEquals(9_000_000L, liveReadTarget(TimeshiftWindow(9_000_000L, 10_000_000L)))
    }

    @Test fun newSourceDropsUnavailableHistoryButDoesNotOverrideExplicitPause() {
        assertEquals(ListeningIntent.LIVE, ListeningIntent.DELAYED.afterReconnect())
        assertEquals(ListeningIntent.LIVE, ListeningIntent.LIVE.afterReconnect())
        assertEquals(ListeningIntent.PAUSED, ListeningIntent.PAUSED.afterReconnect())
        assertFalse(ListeningIntent.PAUSED.wantsPlayback)
    }

    @Test fun hlsTechnicalOffsetDoesNotClaimHistory() {
        val live = PlaybackSnapshot(mode = PlaybackMode.HLS_LIVE, hlsLiveOffsetMs = 20_000L)
        assertTrue(live.isAtLive)
        assertFalse(live.hasTimeshift)
        assertEquals("-00:00", live.delayLabel)
        assertEquals(ListeningIntent.LIVE, ListeningIntent.PAUSED.afterResume(keepPosition = false))
    }

    @Test fun pendingScrubKeepsAbsoluteTargetInGrowingWindowUntilRealAck() {
        val window = TimeshiftWindow(1_000_000L, 121_000_000L)
        val target = SeekTarget.fromProgress(window, 0.5f)
        assertEquals(61_000_000L, target.positionUs)
        assertFalse(target.returnLive)
        val grown = TimeshiftWindow(1_000_000L, 131_000_000L)
        assertEquals(target.positionUs, target.displayPosition(grown))
        assertTrue(grown.progress(target.positionUs) < 0.5f)
        val pending = PendingSeek(target, 7L)
        assertTrue(pending.awaits(7L))
        assertFalse(pending.awaits(8L))
        val end = SeekTarget.fromProgress(window, 1f)
        assertTrue(end.returnLive)
        assertEquals(grown.liveEdgeUs, end.displayPosition(grown))
    }
}
