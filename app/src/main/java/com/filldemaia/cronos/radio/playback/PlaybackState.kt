package com.filldemaia.cronos.radio.playback

import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.domain.playback.TimeshiftWindow
import com.filldemaia.cronos.radio.domain.playback.RadioRewindPolicy
import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PlaybackMode {
    IDLE,
    TIMESHIFT,
    HLS_LIVE,
    FALLBACK_STATION,
    LOCAL_ALARM
}

data class PlaybackSnapshot(
    val station: Station? = null,
    val mode: PlaybackMode = PlaybackMode.IDLE,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isScheduled: Boolean = false,
    val isTest: Boolean = false,
    val isLocalAlarm: Boolean = false,
    val isFallbackStation: Boolean = false,
    val currentTitle: String? = null,
    val errorMessage: String? = null,
    val positionUs: Long = 0L,
    val windowStartUs: Long = 0L,
    val liveEdgeUs: Long = 0L,
    val bufferDurationUs: Long = 0L,
    /** HLS live latency in milliseconds; null when the player cannot report it. */
    val hlsLiveOffsetMs: Long? = null,
    val volume: Float = 1f,
    val scheduledLabel: String? = null,
    val snoozeMinutes: Int = Schedule.DEFAULT_SNOOZE_MINUTES,
    val sourceLabel: String? = null,
    val startedAtMillis: Long = 0L,
    val stopAfterAtMillis: Long? = null,
    val sleepTimerAtMillis: Long? = null,
    val skipBackSeconds: Int = 10,
    val skipForwardSeconds: Int = 10,
    val listeningIntent: ListeningIntent = ListeningIntent.LIVE,
    /** Advances after an accepted seek or a replacement of the buffered source. */
    val seekRevision: Long = 0L
) {
    val window: TimeshiftWindow
        get() = RadioRewindPolicy.window(
            startUs = windowStartUs,
            liveEdgeUs = liveEdgeUs,
            authorized = mode == PlaybackMode.TIMESHIFT && !isScheduled
        )

    val isAtLive: Boolean
        get() = listeningIntent.followsLive && !isLocalAlarm

    /** Physical position is retained for playback; only progress presentation snaps to live. */
    val displayPositionUs: Long
        get() = listeningIntent.displayPosition(window, positionUs)

    val displayProgress: Float
        get() = window.progress(displayPositionUs)

    val delayLabel: String
        get() = when {
            isLocalAlarm -> "ALARMA"
            isAtLive -> "-00:00"
            mode == PlaybackMode.HLS_LIVE -> hlsLiveOffsetMs
                ?.let { TimeshiftWindow.formatDelay(it * 1_000L) }
                ?: "-00:00"
            else -> window.delayLabel(positionUs)
        }

    val hasTimeshift: Boolean
        get() = !window.isEmpty

    val statusText: String
        get() = when {
            isLocalAlarm -> "To d'alarma local · atura'l manualment"
            errorMessage != null -> errorMessage
            isBuffering -> "Connectant…"
            isFallbackStation -> "Emissora de reserva"
            listeningIntent == ListeningIntent.PAUSED -> "En pausa"
            isAtLive -> "En directe"
            else -> "Retard ${delayLabel.removePrefix("-")}"
        }
}

class PlaybackStateStore {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    fun update(transform: (PlaybackSnapshot) -> PlaybackSnapshot) {
        _state.update(transform)
    }

    fun set(value: PlaybackSnapshot) {
        _state.value = value
    }

    fun reset() {
        _state.value = PlaybackSnapshot()
    }
}
