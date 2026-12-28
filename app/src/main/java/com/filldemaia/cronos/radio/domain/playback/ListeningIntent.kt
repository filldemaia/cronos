package com.filldemaia.cronos.radio.domain.playback

/** Listening intention, independent of a transport's changing technical latency. */
enum class ListeningIntent {
    LIVE, DELAYED, PAUSED;

    val followsLive: Boolean get() = this == LIVE
    val wantsPlayback: Boolean get() = this != PAUSED

    fun afterResume(keepPosition: Boolean): ListeningIntent = when {
        this != PAUSED -> this
        keepPosition -> DELAYED
        else -> LIVE
    }

    fun afterSeek(reachesEdge: Boolean): ListeningIntent = when {
        this == PAUSED -> PAUSED
        reachesEdge -> LIVE
        else -> DELAYED
    }

    /** A replaced source cannot retain its old buffered timeline. Preserve an explicit pause. */
    fun afterReconnect(): ListeningIntent = if (this == PAUSED) PAUSED else LIVE

    fun displayPosition(window: TimeshiftWindow, actualPositionUs: Long): Long =
        if (followsLive) window.liveEdgeUs else window.clampSeek(actualPositionUs)
}

/** Leave enough complete audio before the buffered edge to prime the decoder. */
internal fun liveReadTarget(window: TimeshiftWindow): Long =
    window.clampSeek(window.liveEdgeUs - 2_500_000L)

/** A scrub is an absolute timeline position, not a ratio that drifts as new audio arrives. */
internal data class SeekTarget(val positionUs: Long, val returnLive: Boolean) {
    fun displayPosition(window: TimeshiftWindow): Long =
        if (returnLive) window.liveEdgeUs else window.clampSeek(positionUs)

    companion object {
        fun fromProgress(window: TimeshiftWindow, progress: Float): SeekTarget {
            val ratio = progress.coerceIn(0f, 1f)
            return SeekTarget(window.startUs + (window.durationUs.toDouble() * ratio).toLong(), ratio == 1f)
        }
    }
}

/** Only a new accepted seek/source revision acknowledges a pending preview. */
internal data class PendingSeek(val target: SeekTarget, val revision: Long) {
    fun awaits(currentRevision: Long): Boolean = currentRevision == revision
}

internal data class SeekPlan(val intent: ListeningIntent, val readTargetUs: Long)

internal fun planSeek(window: TimeshiftWindow, targetUs: Long, intent: ListeningIntent, explicitlyLive: Boolean = false): SeekPlan {
    val next = if (explicitlyLive) ListeningIntent.LIVE else intent.afterSeek(targetUs >= window.liveEdgeUs)
    return SeekPlan(next, if (next.followsLive) liveReadTarget(window) else window.clampSeek(targetUs))
}
