package com.filldemaia.cronos.radio.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.util.Log
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.annotation.OptIn as AndroidXOptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media.MediaBrowserServiceCompat
import com.filldemaia.cronos.radio.RadioApp
import com.filldemaia.cronos.radio.data.local.AppJson
import com.filldemaia.cronos.radio.data.model.AlarmLog
import com.filldemaia.cronos.radio.data.model.AlarmOutcome
import com.filldemaia.cronos.radio.data.model.AppSettings
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.di.AppContainer
import com.filldemaia.cronos.radio.domain.playback.AttemptKind
import com.filldemaia.cronos.radio.domain.playback.AudioFrameIndexer
import com.filldemaia.cronos.radio.domain.playback.DiskRingBuffer
import com.filldemaia.cronos.radio.domain.playback.RadioBufferAllocator
import com.filldemaia.cronos.radio.domain.playback.PlayerSourceFence
import com.filldemaia.cronos.radio.domain.playback.FallbackPlanner
import com.filldemaia.cronos.radio.domain.playback.FramePoint
import com.filldemaia.cronos.radio.domain.playback.RadioRewindPolicy
import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import com.filldemaia.cronos.radio.domain.playback.liveReadTarget
import com.filldemaia.cronos.radio.domain.playback.planSeek
import com.filldemaia.cronos.radio.domain.playback.FrameTimeline
import com.filldemaia.cronos.radio.domain.playback.PlaybackAttempt
import com.filldemaia.cronos.MainActivity
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Servei de reproducció en primer pla.
 *
 * És alhora un MediaBrowserService (notificació, pantalla de bloqueig,
 * Bluetooth, Android Auto bàsic) i el motor que grava el directe al disc per
 * permetre el time-shift. Les alarmes programades entren pel mateix camí que
 * la reproducció manual (BroadcastReceiver → startForegroundService).
 */
@AndroidXOptIn(UnstableApi::class)
class PlaybackService : MediaBrowserServiceCompat() {

    private lateinit var container: AppContainer
    private lateinit var notifications: NotificationHelper
    private lateinit var stateStore: PlaybackStateStore

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate +
        CoroutineExceptionHandler { _, error ->
            Log.e("PlaybackService", "Error no gestionat del servei", error)
            activeRequest?.schedule?.let { schedule ->
                runCatching { notifications.postAlarmFallback(schedule) }
                    .onFailure { Log.e("PlaybackService", "No s'ha pogut publicar l'avís", it) }
            }
        })
    private val io = Dispatchers.IO
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private lateinit var mediaSession: MediaSessionCompat
    private data class MediaArtworkKey(
        val stationId: String, val name: String, val logoText: String, val logoColor: String,
        val logoRes: String, val logoFile: String?, val artworkFile: String?, val unlocked: Boolean
    )
    private var mediaArtworkKey: MediaArtworkKey? = null
    private var mediaArtwork: Bitmap? = null
    private var mediaArtworkJob: Job? = null
    private data class MediaMetadataKey(val title: String, val artist: String, val album: String,
        val durationMs: Long, val artwork: Bitmap?)
    private var lastMediaMetadata: MediaMetadataKey? = null
    private var artworkStations: Map<String, Station> = emptyMap()
    private var player: ExoPlayer? = null
    private var playerUsage: Int = -1
    private var localPlayer: MediaPlayer? = null

    private var foregroundStarted = false
    private var activeRequest: PlaybackRequest? = null
    private var currentMode = PlaybackMode.IDLE
    private var playbackBaseTimeUs = 0L
    private var latestSettings = AppSettings()

    private var buffer: DiskRingBuffer? = null
    private var timeline: FrameTimeline? = null
    private var indexer: AudioFrameIndexer? = null
    private var recorder: StreamRecorder? = null

    private var chainJob: Job? = null
    private var watchdogJob: Job? = null
    private var autoStopJob: Job? = null
    private var sleepJob: Job? = null
    private var fadeJob: Job? = null
    private var tickerJob: Job? = null
    private var alarmSafetyJob: Job? = null
    private var preparationJob: Job? = null
    private var ringingSchedule: Schedule? = null
    private var snoozingInstance: Long? = null
    private var dismissSnoozingInstance: Long? = null
    private var alarmFocus: AudioFocusRequest? = null

    private var sessionGeneration = 0
    private var activeAttemptId = 0
    private val playerSourceFence = PlayerSourceFence()
    private var attemptFailure: CompletableDeferred<Throwable>? = null
    private var lastLoggedOutcome: AlarmOutcome? = null
    private var publishCounter = 0L
    private var switchingSource = false
    private var hlsBaselineOffsetMs: Long? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private data class PlaybackRequest(
        val station: Station,
        val fallbackStations: List<Station>,
        val schedule: Schedule?,
        val isScheduled: Boolean,
        val isTest: Boolean,
        val plannedAtMillis: Long?,
        val volume: Float,
        val fadeSeconds: Int,
        val stopAfterMinutes: Int?,
        val startedAtMillis: Long = System.currentTimeMillis()
    )

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (activeRequest == null || switchingSource || !playerSourceFence.accepts(activeAttemptId)) return
            when (playbackState) {
                Player.STATE_BUFFERING, Player.STATE_IDLE -> refreshProgress(forcePublish = true)
                Player.STATE_ENDED -> failCurrentAttempt(IOException("El directe s'ha acabat"))
                Player.STATE_READY -> refreshProgress(forcePublish = true)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (activeRequest == null || switchingSource || !playerSourceFence.accepts(activeAttemptId)) return
            if (isBufferOverrun(error)) {
                // El buffer ha sobreescrit la posició de pausa. No cal caure a
                // una altra emissora: reancorem al fotograma més antic.
                reanchorToOldest()
                return
            }
            failCurrentAttempt(error)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // Un canvi de font intern (salt a la finestra) atura el player un
            // instant; no publiquem aquest fals «pausat» ni fem parpellejar la
            // notificació.
            if (activeRequest == null || switchingSource || !playerSourceFence.accepts(activeAttemptId)) return
            refreshProgress(forcePublish = true)
        }
    }

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            ensureForeground()
            resumePlayback()
        }

        override fun onPause() {
            pausePlayback()
        }

        override fun onStop() {
            stopAndFinish()
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            ensureForeground()
            playStationById(mediaId)
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            ensureForeground()
            val needle = query?.trim()?.lowercase().orEmpty()
            serviceScope.launch {
                val stations = withContext(io) {
                    runCatching { container.stationRepository.current() }.getOrDefault(emptyList())
                }
                val match = if (needle.isEmpty()) {
                    null
                } else {
                    stations.firstOrNull { station ->
                        val name = station.name.lowercase()
                        name.contains(needle) ||
                            needle.contains(name) ||
                            station.tagline.lowercase().contains(needle)
                    }
                }
                playStationById(match?.id)
            }
        }

        override fun onSeekTo(pos: Long) {
            if (!stateStore.state.value.hasTimeshift) return
            val window = stateStore.state.value.window
            // MediaSession's right edge is the explicit request to return live.
            if (pos >= window.durationUs / 1_000L) goLive()
            else seekToWindow(window.startUs + pos.coerceAtLeast(0L) * 1000L)
        }

        override fun onFastForward() {
            seekRelative(latestSettings.skipForwardSeconds * 1_000_000L)
        }

        override fun onRewind() {
            seekRelative(-latestSettings.skipBackSeconds * 1_000_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as RadioApp).container
        notifications = container.notificationHelper
        stateStore = container.playbackStateStore

        mediaSession = MediaSessionCompat(this, "Cronos").apply {
            setCallback(sessionCallback, Handler(Looper.getMainLooper()))
            setSessionActivity(contentIntent())
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            isActive = true
        }
        setSessionToken(mediaSession.sessionToken)
        isRunning = true
        startTicker()

        // Manté els salts del reproductor i de la notificació sincronitzats amb
        // els ajustos sense haver de reiniciar el servei. En direct boot
        // DataStore encara no és llegible: no ha de fer caure el servei.
        serviceScope.launch {
            runCatching {
                container.settingsRepository.settings.collect { settings ->
                    latestSettings = settings
                    updateState {
                        it.copy(
                            skipBackSeconds = settings.skipBackSeconds,
                            skipForwardSeconds = settings.skipForwardSeconds
                        )
                    }
                    publish(notify = foregroundStarted)
                }
            }
        }
        // A cover edit affects presentation, not the active playback request.
        // Before the first unlock the CE preferences may be unavailable.
        serviceScope.launch {
            runCatching {
                container.stationRepository.stations.collect { stations ->
                    artworkStations = stations.filter { it.isCustom }.associateBy { it.id }
                    if (stateStore.state.value.station?.isCustom == true) publish(notify = foregroundStarted)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!PlaybackCommands.isAuthorized(intent)) {
            if (!foregroundStarted) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (intent?.action in setOf(PlaybackCommands.ACTION_ALARM_CONTINUE,
                PlaybackCommands.ACTION_ALARM_SNOOZE, PlaybackCommands.ACTION_ALARM_DISMISS) &&
            (!stateStore.state.value.isScheduled ||
                intent?.getLongExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, -1) != stateStore.state.value.startedAtMillis)) {
            if (!foregroundStarted) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        // First foreground notification must already be an alarm (high
        // priority + full-screen intent), not an ordinary media notification
        // that is later silently replaced.
        if (intent?.action == PlaybackCommands.ACTION_START_SCHEDULE) {
            val schedule = intent.getStringExtra(PlaybackCommands.EXTRA_SCHEDULE_JSON)?.let {
                runCatching { AppJson.decodeFromString<Schedule>(it) }.getOrNull()
            }
            if (schedule != null) {
                stateStore.set(PlaybackSnapshot(
                    isBuffering = true,
                    isScheduled = true,
                    isTest = intent.getBooleanExtra(PlaybackCommands.EXTRA_IS_TEST, false),
                    scheduledLabel = schedule.timeLabel(),
                    snoozeMinutes = schedule.effectiveSnoozeMinutes,
                    startedAtMillis = System.currentTimeMillis()
                ))
            }
        }
        // Sempre hem de ser en primer pla abans de fer cap feina llarga.
        ForegroundStartDecision.proceed(::ensureForeground) { error ->
            Log.e("PlaybackService", "No s'ha pogut activar el primer pla", error)
            val schedule = intent?.getStringExtra(PlaybackCommands.EXTRA_SCHEDULE_JSON)?.let { raw ->
                runCatching { AppJson.decodeFromString<Schedule>(raw) }.getOrNull()
            }
            if (schedule != null) {
                runCatching { notifications.postAlarmFallback(schedule) }
                    .onFailure { Log.e("PlaybackService", "No s'ha pogut publicar l'avís", it) }
            }
        }

        try { when (intent?.action) {
            PlaybackCommands.ACTION_START_SCHEDULE -> handleScheduleStart(intent)
            PlaybackCommands.ACTION_ALARM_CONTINUE,
            PlaybackCommands.ACTION_ALARM_SNOOZE,
            PlaybackCommands.ACTION_ALARM_DISMISS -> {
                if (intent.getLongExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, -1) == stateStore.state.value.startedAtMillis &&
                    stateStore.state.value.isScheduled) {
                    when (intent.action) {
                        PlaybackCommands.ACTION_ALARM_CONTINUE -> continueAsMedia()
                        PlaybackCommands.ACTION_ALARM_SNOOZE -> snoozeAlarm()
                        else -> stopAndFinish()
                    }
                }
            }
            PlaybackCommands.ACTION_PLAY_STATION -> {
                val id = intent.getStringExtra(PlaybackCommands.EXTRA_STATION_ID)
                playStationById(id)
            }
            PlaybackCommands.ACTION_TOGGLE_PLAY_PAUSE -> togglePlayPause()
            PlaybackCommands.ACTION_PLAY -> resumePlayback()
            PlaybackCommands.ACTION_PAUSE -> pausePlayback()
            PlaybackCommands.ACTION_SEEK_RELATIVE -> {
                val delta = intent.getLongExtra(PlaybackCommands.EXTRA_SEEK_US, 0L)
                seekRelative(delta)
            }
            PlaybackCommands.ACTION_SEEK_TO -> {
                seekToWindow(intent.getLongExtra(PlaybackCommands.EXTRA_SEEK_US, 0L))
            }
            PlaybackCommands.ACTION_GO_LIVE -> goLive()
            PlaybackCommands.ACTION_STOP,
            PlaybackCommands.ACTION_STOP_LOCAL_ALARM -> stopAndFinish()
            PlaybackCommands.ACTION_SLEEP_TIMER -> {
                val minutes = intent.getIntExtra(PlaybackCommands.EXTRA_SLEEP_MINUTES, 0)
                setSleepTimer(if (minutes > 0) minutes else null)
            }
            Intent.ACTION_MEDIA_BUTTON -> handleMediaButton(intent)
            null -> if (activeRequest == null) stopSelf()
            else -> Unit
        } } catch (error: Exception) {
            Log.e("PlaybackService", "Error processant una ordre", error)
            val schedule = intent?.getStringExtra(PlaybackCommands.EXTRA_SCHEDULE_JSON)?.let { raw ->
                runCatching { AppJson.decodeFromString<Schedule>(raw) }.getOrNull()
            }
            if (schedule != null) {
                runCatching { notifications.postAlarmFallback(schedule) }
                    .onFailure { Log.e("PlaybackService", "No s'ha pogut publicar l'avís", it) }
                serviceScope.launch { playLocalAlarm("Error del servei", schedule) }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Una alarma o una reproducció en curs no s'ha d'aturar en treure l'app
        // de la llista de recents.
        if (activeRequest == null && ringingSchedule == null) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        sessionGeneration++
        tickerJob?.cancel()
        mediaArtworkJob?.cancel()
        mediaArtwork = null
        mediaArtworkKey = null
        serviceScope.cancel()
        stopRecorderAndBuffer()
        stopLocalTone()
        releaseAlarmFocus()
        releaseLocks()
        runCatching { player?.release() }
        player = null
        mediaSession.isActive = false
        mediaSession.release()
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // MediaBrowserService (Android Auto / assistents)
    // ------------------------------------------------------------------

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot? {
        val manager = androidx.media.MediaSessionManager.getSessionManager(this)
        val remote = androidx.media.MediaSessionManager.RemoteUserInfo(
            clientPackageName, -1, clientUid
        )
        return if (clientUid == applicationInfo.uid || manager.isTrustedForMediaControl(remote))
            BrowserRoot(ROOT_ID, null) else null
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<List<MediaBrowserCompat.MediaItem>>
    ) {
        if (parentId != ROOT_ID) {
            result.sendResult(emptyList())
            return
        }
        result.detach()
        serviceScope.launch {
            val stations = withContext(io) {
                runCatching { container.stationRepository.current() }.getOrDefault(emptyList())
            }
            result.sendResult(
                stations.map { station ->
                    val description = MediaDescriptionCompat.Builder()
                        .setMediaId(station.id)
                        .setTitle(station.name)
                        .setSubtitle(station.tagline)
                        .build()
                    MediaBrowserCompat.MediaItem(
                        description,
                        MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
                    )
                }
            )
        }
    }

    // ------------------------------------------------------------------
    // Entrada d'accions
    // ------------------------------------------------------------------

    private fun handleScheduleStart(intent: Intent) {
        val raw = intent.getStringExtra(PlaybackCommands.EXTRA_SCHEDULE_JSON)
        val schedule = raw?.let {
            runCatching { AppJson.decodeFromString<Schedule>(it) }.getOrNull()
        }
        if (schedule == null) {
            stopAndFinish()
            return
        }
        val plannedAt = intent.getLongExtra(
            PlaybackCommands.EXTRA_PLANNED_AT,
            System.currentTimeMillis()
        )
        val isTest = intent.getBooleanExtra(PlaybackCommands.EXTRA_IS_TEST, false)

        // Una alarma no pot sonar en silenci perquè el volum d'alarma estigui baix.
        preparationJob?.cancel()
        sessionGeneration++
        endPlaybackResources()
        val instance = stateStore.state.value.startedAtMillis
        ringingSchedule = schedule
        ensureAlarmVolume(schedule.volume)
        // El receptor allibera el seu wake lock al cap de pocs segons: el servei
        // n'ha de tenir un des del primer moment.
        acquireLocks()

        stateStore.set(
            PlaybackSnapshot(
                isBuffering = true,
                isScheduled = true,
                isTest = isTest,
                snoozeMinutes = schedule.effectiveSnoozeMinutes,
                scheduledLabel = buildString {
                    append(schedule.timeLabel())
                    if (!schedule.isOneShot) append(" · ${schedule.daysLabel()}")
                },
                startedAtMillis = instance,
                skipBackSeconds = latestSettings.skipBackSeconds,
                skipForwardSeconds = latestSettings.skipForwardSeconds
            )
        )
        publish(notify = true)

        preparationJob = serviceScope.launch {
            try {
                val station = if (schedule.usesRadio) resolveStation(schedule.stationId) else null
                val fallbacks = schedule.fallbackStationIds
                    .filter { it != schedule.stationId }
                    .mapNotNull { resolveStation(it) }
                val primary = station ?: Station(
                    id = schedule.stationId,
                    name = if (schedule.usesRadio) "Emissora no trobada" else "To del sistema",
                    tagline = "Cal revisar la programació",
                    urls = emptyList()
                )
                beginSession(
                    PlaybackRequest(
                        station = primary,
                        fallbackStations = fallbacks,
                        schedule = schedule,
                        isScheduled = true,
                        isTest = isTest,
                        plannedAtMillis = plannedAt,
                        volume = schedule.volume,
                        fadeSeconds = schedule.fadeInSeconds,
                        stopAfterMinutes = schedule.stopAfterMinutes,
                        startedAtMillis = instance
                    )
                )
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                // Cap error de preparació no pot deixar l'alarma en silenci.
                playLocalAlarm(
                    "No s'ha pogut preparar la reproducció (${error.message ?: "error"}). " +
                    "To d'alarma local actiu.", schedule
                )
            }
        }
    }

    /**
     * Resol l'emissora fins i tot abans del desbloqueig: DataStore (CE) no és
     * llegible, però el catàleg de l'APK i la còpia protegida sí.
     */
    private suspend fun resolveStation(id: String): Station? {
        if (isUserUnlocked()) {
            runCatching { container.stationRepository.find(id) }.getOrNull()?.let { return it }
        }
        runCatching { container.stationRepository.builtInStations() }
            .getOrNull()
            ?.firstOrNull { it.id == id }
            ?.let { return it }
        return withContext(io) {
            container.deviceProtectedStore.loadStations().firstOrNull { it.id == id }
        }
    }

    private fun playStationById(stationId: String?) {
        preparationJob?.cancel()
        preparationJob = serviceScope.launch {
            val settings = withContext(io) { container.settingsRepository.current() }
            val requested = stationId ?: settings.lastStationId
            val station = withContext(io) {
                container.stationRepository.find(requested)
                    ?: container.stationRepository.current().firstOrNull()
            }
            if (station == null) {
                updateState {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "No hi ha cap emissora disponible."
                    )
                }
                return@launch
            }
            withContext(io) {
                runCatching {
                    container.settingsRepository.update { it.copy(lastStationId = station.id) }
                }
            }
            beginSession(
                PlaybackRequest(
                    station = station,
                    fallbackStations = emptyList(),
                    schedule = null,
                    isScheduled = false,
                    isTest = false,
                    plannedAtMillis = null,
                    volume = 1f,
                    fadeSeconds = 0,
                    stopAfterMinutes = null
                )
            )
        }
    }

    private fun handleMediaButton(intent: Intent) {
        @Suppress("DEPRECATION")
        val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (event.action != KeyEvent.ACTION_DOWN) return
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> togglePlayPause()
            KeyEvent.KEYCODE_MEDIA_PLAY -> resumePlayback()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pausePlayback()
            KeyEvent.KEYCODE_MEDIA_STOP -> stopAndFinish()
        }
    }

    // ------------------------------------------------------------------
    // Cicle de sessió
    // ------------------------------------------------------------------

    private fun beginSession(request: PlaybackRequest) {
        sessionGeneration++
        val token = sessionGeneration
        endPlaybackResources()

        activeRequest = request
        ringingSchedule = request.schedule
        lastLoggedOutcome = null
        playbackBaseTimeUs = 0L
        attemptFailure = null

        if (request.isScheduled) requestAlarmFocus()
        ensurePlayer(
            if (request.isScheduled) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA
        )
        acquireLocks()

        currentMode = PlaybackMode.TIMESHIFT
        stateStore.set(
            PlaybackSnapshot(
                station = request.station,
                mode = PlaybackMode.TIMESHIFT,
                isPlaying = false,
                isBuffering = true,
                isScheduled = request.isScheduled,
                isTest = request.isTest,
                snoozeMinutes = request.schedule?.effectiveSnoozeMinutes ?: Schedule.DEFAULT_SNOOZE_MINUTES,
                scheduledLabel = request.schedule?.let {
                    buildString {
                        append(it.timeLabel())
                        if (!it.isOneShot) append(" · ${it.daysLabel()}")
                    }
                },
                startedAtMillis = request.startedAtMillis,
                volume = request.volume,
                stopAfterAtMillis = request.stopAfterMinutes?.let {
                    request.startedAtMillis + it * 60_000L
                },
                skipBackSeconds = latestSettings.skipBackSeconds,
                skipForwardSeconds = latestSettings.skipForwardSeconds
            )
        )
        publish(notify = true)
        startAutoStop(request)
        if (request.isScheduled && request.schedule?.usesRadio == false) {
            chainJob = serviceScope.launch { playLocalAlarm("To del sistema", request.schedule) }
        } else {
            startChain(request, token)
            startAlarmSafety(request, token)
        }
    }

    /**
     * Xarxa de seguretat de les alarmes: si al cap de [ALARM_SAFETY_TIMEOUT_MS]
     * no hi ha so, sona el to local. Així una xarxa lenta o una cadena de
     * reintents llarga no pot deixar l'usuari sense despertador.
     */
    private fun startAlarmSafety(request: PlaybackRequest, token: Int) {
        alarmSafetyJob?.cancel()
        if (!request.isScheduled) return
        alarmSafetyJob = serviceScope.launch {
            delay(ALARM_SAFETY_TIMEOUT_MS)
            if (!isCurrent(request, token)) return@launch
            if (stateStore.state.value.isPlaying) return@launch
            playLocalAlarm(
                "El directe no ha respost a temps. To d'alarma local actiu."
            )
        }
    }

    private fun startChain(request: PlaybackRequest, token: Int) {
        chainJob?.cancel()
        chainJob = serviceScope.launch {
            val attempts = FallbackPlanner.plan(
                primary = request.station,
                fallbackStations = request.fallbackStations,
                retriesPerUrl = if (request.isScheduled) 1 else 2,
                baseBackoffMs = 1_500L,
                includeLocalTone = request.isScheduled
            )
            var index = 0
            while (isActive && isCurrent(request, token)) {
                if (index >= attempts.size) {
                    handleChainExhausted(request)
                    return@launch
                }
                val attempt = attempts[index++]
                if (attempt.delayBeforeMs > 0) delay(attempt.delayBeforeMs)
                if (!isCurrent(request, token)) return@launch

                if (attempt.kind == AttemptKind.LOCAL_TONE) {
                    playLocalAlarm(
                        "Cap emissora no ha respost. El to d'alarma continuarà fins que l'aturis."
                    )
                    return@launch
                }

                val succeeded = runCatching { tryAttempt(request, attempt) }
                    .onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        // Un error inesperat no ha de matar la cadena de seguretat.
                    }
                    .getOrDefault(false)
                if (succeeded) {
                    updateState {
                        it.copy(
                            isBuffering = player?.playbackState == Player.STATE_BUFFERING,
                            isPlaying = player?.isPlaying == true,
                            errorMessage = null,
                            sourceLabel = attempt.label,
                            isFallbackStation = attempt.kind == AttemptKind.FALLBACK_STATION
                        )
                    }
                    publish(notify = true)
                    val failure = attemptFailure?.await()
                    if (!isCurrent(request, token)) return@launch
                    updateState {
                        it.copy(
                            isBuffering = true,
                            isPlaying = false,
                            errorMessage = failure?.message ?: "S'ha perdut el directe."
                        )
                    }
                    publish(notify = true)
                }
                // Retire the failed source before another attempt can get its own
                // decoder/timeline. The old loader must never publish/fail the next.
                detachPlayerSource()
                stopRecorderAndBuffer()
                if (!request.isScheduled) {
                    updateState { it.copy(windowStartUs = 0L, liveEdgeUs = 0L, bufferDurationUs = 0L,
                        positionUs = 0L, isPlaying = false, isBuffering = true,
                        listeningIntent = it.listeningIntent.afterReconnect(), seekRevision = it.seekRevision + 1L) }
                    publish(notify = true)
                }
                if (succeeded) delay(600)
            }
        }
    }

    private fun isCurrent(request: PlaybackRequest, token: Int): Boolean =
        activeRequest === request && sessionGeneration == token

    private suspend fun tryAttempt(request: PlaybackRequest, attempt: PlaybackAttempt): Boolean {
        val station = attempt.station ?: return false
        val url = attempt.url ?: return false
        detachPlayerSource()
        val attemptId = ++activeAttemptId
        attemptFailure = CompletableDeferred()

        hlsBaselineOffsetMs = null
        updateState {
            it.copy(
                station = station,
                mode = if (station.isHls(url) || request.isScheduled) PlaybackMode.HLS_LIVE else PlaybackMode.TIMESHIFT,
                isBuffering = true,
                isPlaying = false,
                isFallbackStation = attempt.kind == AttemptKind.FALLBACK_STATION,
                sourceLabel = attempt.label,
                errorMessage = null,
                windowStartUs = 0L,
                liveEdgeUs = 0L,
                bufferDurationUs = 0L,
                positionUs = 0L,
                hlsLiveOffsetMs = null,
                listeningIntent = it.listeningIntent.afterReconnect(),
                seekRevision = it.seekRevision + 1L
            )
        }
        publish(notify = true)

        return if (station.isHls(url) || request.isScheduled) {
            startHls(request, attempt, url, attemptId)
        } else {
            startProgressive(request, attempt, url, attemptId)
        }
    }

    private suspend fun startProgressive(
        request: PlaybackRequest,
        attempt: PlaybackAttempt,
        url: String,
        attemptId: Int
    ): Boolean {
        stopRecorderAndBuffer()
        // El buffer existent només conserva fins a una hora de l'escolta actual.
        // No es fa cap captura de l'emissora abans de començar a escoltar.
        val extent = try {
            radioBufferAllocator.open(io) {
                DiskRingBuffer(
                    file = File(bufferDirectory(), "timeshift.buffer"),
                    capacityBytes = capacityBytes(attempt.station ?: request.station)
                )
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            return false
        }
        val newTimeline = FrameTimeline()
        val newIndexer = AudioFrameIndexer().apply { reset(0) }
        buffer = extent
        timeline = newTimeline
        indexer = newIndexer

        val newRecorder = StreamRecorder(
            url = url,
            buffer = extent,
            timeline = newTimeline,
            indexer = newIndexer,
            maxDurationUs = RadioRewindPolicy.MAX_DURATION_US,
            client = httpClient,
            onFailure = { error -> serviceScope.launch { failAttempt(attemptId, error) } },
            onProgress = {}
        )
        recorder = newRecorder
        newRecorder.start()

        val gotAudio = waitForBufferedAudio(newRecorder, newTimeline)
        if (!gotAudio) {
            newRecorder.stop()
            stopRecorderAndBuffer()
            return false
        }

        val firstFrame = newTimeline.firstFrameAtOrAfterOffset(extent.oldestOffset)
        val intent = stateStore.state.value.listeningIntent
        val startFrame = if (firstFrame != null && intent.followsLive) {
            val window = RadioRewindPolicy.window(firstFrame.startTimeUs, newTimeline.latestTimeUs(), authorized = true)
            newTimeline.frameAtOrBefore(liveReadTarget(window))
                ?.takeIf { it.offset >= extent.oldestOffset } ?: firstFrame
        } else firstFrame
        if (startFrame == null) {
            newRecorder.stop()
            stopRecorderAndBuffer()
            return false
        }

        if (!setPlayerSourceAt(startFrame, playWhenReady = intent.wantsPlayback)) {
            newRecorder.stop()
            stopRecorderAndBuffer()
            return false
        }
        currentMode = PlaybackMode.TIMESHIFT
        startWatchdog(attemptId)
        applyVolume(request.volume, request.fadeSeconds)

        if (!waitForPlayerReady(requireAudible = request.isScheduled)) {
            newRecorder.stop()
            stopRecorderAndBuffer()
            return false
        }
        onAudible(attempt)
        return true
    }

    private suspend fun startHls(
        request: PlaybackRequest,
        attempt: PlaybackAttempt,
        url: String,
        attemptId: Int
    ): Boolean {
        stopRecorderAndBuffer()
        val p = ensurePlayer(
            if (request.isScheduled) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA
        )
        val factory = OkHttpDataSource.Factory(httpClient)
            .setUserAgent("Cronos/1.0 (Android)")
            .setDefaultRequestProperties(mapOf("Icy-MetaData" to "0"))
        val source: MediaSource =
            if (attempt.station?.isHls(url) == true)
                HlsMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(url))
            else ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(url))
        switchingSource = true
        runCatching {
            p.stop()
            p.clearMediaItems()
            p.setMediaSource(source)
            p.prepare()
            p.playWhenReady = stateStore.state.value.listeningIntent.wantsPlayback
        }.onFailure {
            switchingSource = false
            return false
        }
        switchingSource = false
        playerSourceFence.attach(attemptId)
        currentMode = PlaybackMode.HLS_LIVE
        startWatchdog(attemptId)
        applyVolume(request.volume, request.fadeSeconds)
        if (!waitForPlayerReady(if (request.isScheduled) ALARM_ATTEMPT_MS else READY_TIMEOUT_MS, requireAudible = request.isScheduled)) {
            p.stop()
            return false
        }
        onAudible(attempt)
        return true
    }

    private suspend fun waitForBufferedAudio(
        recorder: StreamRecorder,
        timeline: FrameTimeline
    ): Boolean {
        val deadline = SystemClock.elapsedRealtime() + START_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (recorder.lastError != null) return false
            if (timeline.latestTimeUs() >= MIN_START_BUFFER_US && timeline.size() >= 2) return true
            delay(100)
        }
        return timeline.latestTimeUs() >= MIN_START_BUFFER_US / 2
    }

    private suspend fun waitForPlayerReady(timeoutMs: Long = READY_TIMEOUT_MS, requireAudible: Boolean = true): Boolean {
        val p = player ?: return false
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (attemptFailure?.isCompleted == true) return false
            when (p.playbackState) {
                Player.STATE_READY -> if (p.isPlaying || (!requireAudible && !stateStore.state.value.listeningIntent.wantsPlayback)) return true
                Player.STATE_BUFFERING -> Unit
                Player.STATE_ENDED, Player.STATE_IDLE -> return false
            }
            if (p.currentPosition > 0) return true
            delay(120)
        }
        return p.isPlaying || (!requireAudible && !stateStore.state.value.listeningIntent.wantsPlayback && p.playbackState == Player.STATE_READY)
    }

    private fun onAudible(attempt: PlaybackAttempt) {
        alarmSafetyJob?.cancel()
        alarmSafetyJob = null
        val request = activeRequest ?: return
        val outcome = if (attempt.kind == AttemptKind.FALLBACK_STATION) {
            AlarmOutcome.FALLBACK_STATION
        } else {
            AlarmOutcome.SUCCESS
        }
        logOutcome(
            request,
            outcome,
            "So actiu amb ${attempt.label}" +
                (request.plannedAtMillis?.let {
                    " · desviació ${(System.currentTimeMillis() - it).coerceAtLeast(0)} ms"
                } ?: "")
        )
    }

    private fun handleChainExhausted(request: PlaybackRequest) {
        if (request.isScheduled) {
            serviceScope.launch {
                playLocalAlarm("No s'ha pogut reproduir cap font. To d'alarma local actiu.")
            }
            return
        }
        updateState {
            it.copy(
                isBuffering = false,
                isPlaying = false,
                errorMessage = "No s'ha pogut connectar amb l'emissora."
            )
        }
        publish(notify = true)
        releaseLocks()
        val token = sessionGeneration
        serviceScope.launch {
            delay(20_000)
            if (sessionGeneration == token && activeRequest === request &&
                localPlayer?.isPlaying != true
            ) {
                stopAndFinish()
            }
        }
    }

    private suspend fun playLocalAlarm(reason: String, emergencySchedule: Schedule? = activeRequest?.schedule) {
        // Si ens crida la mateixa xarxa de seguretat, no ens hem de cancel·lar.
        val currentJob = coroutineContext[Job]
        if (alarmSafetyJob !== currentJob) alarmSafetyJob?.cancel()
        alarmSafetyJob = null
        if (chainJob !== currentJob) chainJob?.cancel()
        chainJob = null
        watchdogJob?.cancel()
        if (emergencySchedule?.usesRadio != false) autoStopJob?.cancel()
        sleepJob?.cancel()
        fadeJob?.cancel()
        stopRecorderAndBuffer()
        runCatching {
            player?.stop()
            player?.clearMediaItems()
        }

        requestAlarmFocus()
        val started = LocalAlarmFallback.start(system = {
            val configured = emergencySchedule?.soundUri
            val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val chosen = configured?.takeUnless { it == "default" }?.let(android.net.Uri::parse)
            val candidates = listOfNotNull(chosen, defaultUri).distinct()
            var failure: Exception? = null
            for (uri in candidates) {
                try {
                    startLocalTone { setDataSource(this@PlaybackService, uri) }
                    failure = null
                    break
                } catch (error: Exception) {
                    failure = error
                }
            }
            if (localPlayer == null) throw failure ?: IllegalStateException("Cap to del sistema")
        }, generated = {
            val file = withContext(io) { AlarmToneGenerator.ensureFile(this@PlaybackService) }
            startLocalTone { setDataSource(file.absolutePath) }
        }, emergency = {
            emergencySchedule?.let { schedule ->
                runCatching { notifications.postAlarmFallback(schedule) }
            }
        })

        currentMode = PlaybackMode.LOCAL_ALARM
        acquireLocks()
        updateState {
            it.copy(
                mode = if (started) PlaybackMode.LOCAL_ALARM else PlaybackMode.IDLE,
                isLocalAlarm = true,
                isPlaying = started,
                isBuffering = false,
                isFallbackStation = false,
                errorMessage = reason,
                sourceLabel = if (started) "To d'alarma local" else "Error de so",
                positionUs = 0L,
                windowStartUs = 0L,
                liveEdgeUs = 0L,
                bufferDurationUs = 0L,
                volume = emergencySchedule?.volume ?: 0.8f,
                stopAfterAtMillis = if (emergencySchedule?.usesRadio == false) it.stopAfterAtMillis else null,
                sleepTimerAtMillis = null
            )
        }
        activeRequest?.let { request ->
            logOutcome(
                request,
                if (!started) AlarmOutcome.ERROR else if (emergencySchedule?.usesRadio == false) AlarmOutcome.SUCCESS else AlarmOutcome.LOCAL_ALARM,
                if (started) "$reason · to local en bucle" else "$reason · no s'ha pogut iniciar el to local"
            )
        }
        publish(notify = true)
    }

    // ------------------------------------------------------------------
    // Reproductor
    // ------------------------------------------------------------------

    private fun ensurePlayer(usage: Int): ExoPlayer {
        val existing = player
        if (existing != null && playerUsage == usage) return existing
        if (existing != null) {
            existing.removeListener(playerListener)
            runCatching { existing.release() }
        }
        playerUsage = usage
        val attributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(
                if (usage == AudioAttributes.USAGE_ALARM) {
                    C.AUDIO_CONTENT_TYPE_SPEECH
                } else {
                    C.AUDIO_CONTENT_TYPE_MUSIC
                }
            )
            .build()
        val created = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, usage != AudioAttributes.USAGE_ALARM)
            .setHandleAudioBecomingNoisy(usage != AudioAttributes.USAGE_ALARM)
            .build()
        created.addListener(playerListener)
        player = created
        return created
    }

    private fun setPlayerSourceAt(frame: FramePoint, playWhenReady: Boolean): Boolean {
        val p = player ?: return false
        val extent = buffer ?: return false
        val factory = RingBufferDataSourceFactory(extent, frame.offset)
        val source = ProgressiveMediaSource.Factory(factory)
            .createMediaSource(MediaItem.fromUri(RingBufferDataSourceFactory.uri()))
        playerSourceFence.detach()
        switchingSource = true
        val previousBase = playbackBaseTimeUs
        val result = runCatching {
            p.stop()
            p.clearMediaItems()
            playbackBaseTimeUs = frame.startTimeUs
            p.setMediaSource(source)
            p.prepare()
            // stop() deixa playWhenReady a false: cal tornar-lo a activar
            // explícitament perquè el salt no deixi la reproducció en pausa.
            if (playWhenReady) p.play() else p.pause()
        }
        switchingSource = false
        if (result.isFailure) playbackBaseTimeUs = previousBase
        else playerSourceFence.attach(activeAttemptId)
        return result.isSuccess
    }

    private fun reanchorToOldest() {
        val tl = timeline ?: return
        val extent = buffer ?: return
        val first = oldestSeekableFrame(tl, extent) ?: return
        val p = player ?: return
        val intent = stateStore.state.value.listeningIntent
        val window = RadioRewindPolicy.window(first.startTimeUs, tl.latestTimeUs(), authorized = true)
        // If the user still follows live, recovering from a long stall should
        // not silently start an hour-old section of the ring buffer.
        val frame = if (intent.followsLive) tl.frameAtOrBefore(liveReadTarget(window))
            ?.takeIf { it.offset >= extent.oldestOffset && it.startTimeUs >= first.startTimeUs } ?: first
        else first
        if (setPlayerSourceAt(frame, playWhenReady = p.playWhenReady)) {
            watchdogJob?.cancel()
            startWatchdog(activeAttemptId)
            updateState {
                it.copy(positionUs = frame.startTimeUs, isBuffering = true, isPlaying = p.isPlaying,
                    seekRevision = it.seekRevision + 1L,
                    errorMessage = if (intent.followsLive) null else
                        "La pausa ha superat el buffer. Continuem des del punt més antic.")
            }
            publish(notify = true)
        } else {
            failCurrentAttempt(IOException("No s'ha pogut recuperar el buffer"))
        }
    }

    private fun togglePlayPause() {
        if (currentMode == PlaybackMode.LOCAL_ALARM) return
        if (activeRequest == null) {
            playStationById(null)
            return
        }
        val p = player ?: return
        // While connecting, playWhenReady may still be false even though the
        // user asked to listen. The explicit intent is authoritative.
        if (p.playWhenReady || (stateStore.state.value.isBuffering && stateStore.state.value.listeningIntent.wantsPlayback)) pausePlayback()
        else resumePlayback()
    }

    private fun pausePlayback() {
        if (currentMode == PlaybackMode.LOCAL_ALARM) return
        val p = player ?: return
        if (activeRequest?.isScheduled == false) {
            updateState { it.copy(listeningIntent = ListeningIntent.PAUSED, isPlaying = false) }
        }
        p.pause()
        // El gravador existent no s'atura: en reprendre, el time-shift continua creixent.
        updateState { it.copy(isPlaying = false) }
        publish(notify = true)
    }

    private fun resumePlayback() {
        if (currentMode == PlaybackMode.LOCAL_ALARM) return
        if (activeRequest == null) {
            playStationById(null)
            return
        }
        val p = player ?: return
        if (activeRequest?.isScheduled == false) {
            val snapshot = stateStore.state.value
            val current = snapshot.listeningIntent
            if (current == ListeningIntent.PAUSED && snapshot.mode == PlaybackMode.HLS_LIVE && p.isCurrentMediaItemLive) {
                p.seekToDefaultPosition()
            }
            updateState { it.copy(listeningIntent = current.afterResume(snapshot.mode == PlaybackMode.TIMESHIFT)) }
        }
        p.play()
        updateState { it.copy(isPlaying = p.isPlaying) }
        publish(notify = true)
    }

    private fun seekRelative(deltaUs: Long) {
        if (currentMode == PlaybackMode.LOCAL_ALARM) return
        val p = player ?: return
        // No exposem una finestra HLS sense integració de DVR autoritzada.
        if (currentMode != PlaybackMode.TIMESHIFT || !stateStore.state.value.hasTimeshift) return
        val snapshot = stateStore.state.value
        // A forward button at the displayed live edge is already at its goal.
        if (deltaUs >= 0L && snapshot.isAtLive) return
        val current = playbackBaseTimeUs + p.currentPosition * 1000L
        seekToWindow(current + deltaUs)
    }

    private fun seekToWindow(targetUs: Long, explicitlyLive: Boolean = false) {
        if (currentMode == PlaybackMode.LOCAL_ALARM) return
        val p = player ?: return
        if (currentMode != PlaybackMode.TIMESHIFT || stateStore.state.value.isScheduled) return
        val tl = timeline ?: return
        val extent = buffer ?: return
        val first = oldestSeekableFrame(tl, extent) ?: return
        val window = RadioRewindPolicy.window(first.startTimeUs, tl.latestTimeUs(), authorized = true)
        if (window.isEmpty) return
        val currentIntent = stateStore.state.value.listeningIntent
        val plan = planSeek(window, targetUs, currentIntent, explicitlyLive)
        val nextIntent = plan.intent
        val candidate = tl.frameAtOrBefore(plan.readTargetUs)
            ?.takeIf { it.offset >= extent.oldestOffset && it.startTimeUs >= first.startTimeUs }
            ?: first
        if (candidate.offset < extent.oldestOffset) return
        val play = explicitlyLive || (p.playWhenReady && nextIntent.wantsPlayback)
        if (setPlayerSourceAt(candidate, playWhenReady = play)) {
            watchdogJob?.cancel()
            startWatchdog(activeAttemptId)
            updateState {
                it.copy(positionUs = candidate.startTimeUs, listeningIntent = nextIntent,
                    seekRevision = it.seekRevision + 1L, isPlaying = p.isPlaying,
                    isBuffering = true, errorMessage = null)
            }
            publish(notify = true)
        } else {
            failCurrentAttempt(IOException("No s'ha pogut canviar la posició de reproducció"))
        }
    }

    /** First complete frame still in the existing buffer and inside its one-hour limit. */
    private fun oldestSeekableFrame(tl: FrameTimeline, extent: DiskRingBuffer): FramePoint? {
        val first = tl.firstFrameAtOrAfterOffset(extent.oldestOffset) ?: return null
        val window = RadioRewindPolicy.window(first.startTimeUs, tl.latestTimeUs(), authorized = true)
        if (window.isEmpty) return null
        return if (first.startTimeUs >= window.startUs) first else
            tl.frameAtOrAfter(window.startUs)?.takeIf {
                it.startTimeUs >= window.startUs && it.offset >= extent.oldestOffset
            }
    }

    private fun goLive() {
        if (currentMode == PlaybackMode.LOCAL_ALARM || stateStore.state.value.isScheduled) return
        val p = player ?: return
        if (currentMode == PlaybackMode.HLS_LIVE) {
            if (p.isCurrentMediaItemLive) p.seekToDefaultPosition()
            p.play()
            updateState { it.copy(listeningIntent = ListeningIntent.LIVE,
                seekRevision = it.seekRevision + 1L, isPlaying = p.isPlaying) }
            publish(notify = true)
            return
        }
        if (!stateStore.state.value.hasTimeshift) {
            // Live requested during initial connection or before a paused
            // source has enough indexed frames. Honour it when the source starts.
            updateState { it.copy(listeningIntent = ListeningIntent.LIVE,
                seekRevision = it.seekRevision + 1L) }
            p.play()
            publish(notify = true)
            return
        }
        // Explicit return to live uses a safe decoder margin, but never
        // presents that necessary latency as a user-requested delay.
        seekToWindow(Long.MAX_VALUE, explicitlyLive = true)
    }

    private fun applyVolume(target: Float, fadeSeconds: Int) {
        val p = player ?: return
        fadeJob?.cancel()
        val bounded = target.coerceIn(0f, 1f)
        if (fadeSeconds <= 0) {
            p.volume = bounded
            updateState { it.copy(volume = bounded) }
            return
        }
        p.volume = 0f
        fadeJob = serviceScope.launch {
            val steps = fadeSeconds * 10
            for (step in 1..steps) {
                val fraction = step.toFloat() / steps
                p.volume = bounded * fraction
                if (step % 10 == 0) {
                    updateState { it.copy(volume = bounded * fraction) }
                }
                delay(100)
            }
            p.volume = bounded
            updateState { it.copy(volume = bounded) }
        }
    }

    private fun startWatchdog(attemptId: Int) {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            var lastPosition = player?.currentPosition ?: 0L
            var lastChange = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(5_000)
                val p = player ?: return@launch
                if (currentMode == PlaybackMode.LOCAL_ALARM) return@launch
                if (!p.playWhenReady) {
                    lastPosition = p.currentPosition
                    lastChange = SystemClock.elapsedRealtime()
                    continue
                }
                val position = p.currentPosition
                if (position != lastPosition) {
                    lastPosition = position
                    lastChange = SystemClock.elapsedRealtime()
                } else if (SystemClock.elapsedRealtime() - lastChange > STALL_TIMEOUT_MS) {
                    failAttempt(attemptId, IOException("La reproducció s'ha encallat"))
                    return@launch
                }
            }
        }
    }

    private fun failAttempt(attemptId: Int, error: Throwable) {
        if (activeRequest == null) return
        if (attemptId != activeAttemptId) return
        val pending = attemptFailure ?: return
        if (!pending.isCompleted) pending.complete(error)
    }

    private fun failCurrentAttempt(error: Throwable) {
        failAttempt(activeAttemptId, error)
    }

    private fun isBufferOverrun(error: Throwable): Boolean =
        generateSequence(error as Throwable?) { it.cause }
            .any { it is RingBufferDataSource.BufferOverrunSignal }

    // ------------------------------------------------------------------
    // Serveis de fons, temporitzadors i estat
    // ------------------------------------------------------------------

    private fun startAutoStop(request: PlaybackRequest) {
        autoStopJob?.cancel()
        val minutes = request.stopAfterMinutes ?: return
        autoStopJob = serviceScope.launch {
            delay(minutes * 60_000L)
            if (activeRequest === request && (currentMode != PlaybackMode.LOCAL_ALARM || request.schedule?.usesRadio == false)) {
                stopAndFinish()
            }
        }
    }

    private fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            updateState { it.copy(sleepTimerAtMillis = null) }
            publish(notify = true)
            return
        }
        val at = System.currentTimeMillis() + minutes * 60_000L
        updateState { it.copy(sleepTimerAtMillis = at) }
        publish(notify = true)
        sleepJob = serviceScope.launch {
            delay(minutes * 60_000L)
            if (currentMode != PlaybackMode.LOCAL_ALARM) stopAndFinish()
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(1_000)
                refreshProgress(forcePublish = false)
            }
        }
    }

    private fun refreshProgress(forcePublish: Boolean) {
        if (activeRequest == null) return
        if (currentMode == PlaybackMode.LOCAL_ALARM) {
            val playing = localPlayer?.isPlaying == true
            updateState { it.copy(isPlaying = playing) }
        } else {
            // While a new attempt fills its buffer, the player may still expose
            // values from the previous source. Do not mix the two timelines.
            if (!playerSourceFence.accepts(activeAttemptId)) return
            val p = player ?: return
            if (currentMode == PlaybackMode.TIMESHIFT) {
                val tl = timeline
                if (tl != null) {
                    val extent = buffer ?: return
                    val first = oldestSeekableFrame(tl, extent)
                    if (first != null) {
                        val live = tl.latestTimeUs()
                        val window = RadioRewindPolicy.window(first.startTimeUs, live, authorized = true)
                        val position = window.clampSeek(playbackBaseTimeUs + p.currentPosition * 1_000L)
                        updateState {
                            it.copy(
                                positionUs = position,
                                windowStartUs = window.startUs,
                                liveEdgeUs = window.liveEdgeUs,
                                bufferDurationUs = window.durationUs,
                                isPlaying = p.isPlaying,
                                isBuffering = p.playbackState == Player.STATE_BUFFERING,
                                volume = p.volume
                            )
                        }
                    } else {
                        // La font s'ha buidat o l'índex encara no està disponible.
                        updateState {
                            it.copy(windowStartUs = 0L, liveEdgeUs = 0L, bufferDurationUs = 0L,
                                positionUs = 0L, isPlaying = p.isPlaying,
                                isBuffering = p.playbackState == Player.STATE_BUFFERING)
                        }
                    }
                }
            } else {
                // En HLS la latència del manifest (20-30 s) és inherent. Només
                // és «retard» allò que l'usuari hi afegeix retrocedint, així que
                // mesurem el desviament respecte de la millor latència vista.
                val rawOffset = p.currentLiveOffset
                    .takeIf { it != C.TIME_UNSET }
                    ?.coerceAtLeast(0L)
                if (rawOffset != null) {
                    val base = hlsBaselineOffsetMs
                    if (base == null || rawOffset < base) hlsBaselineOffsetMs = rawOffset
                }
                val extraDelay = rawOffset?.let {
                    (it - (hlsBaselineOffsetMs ?: it)).coerceAtLeast(0L)
                }
                updateState {
                    it.copy(
                        isPlaying = p.isPlaying,
                        isBuffering = p.playbackState == Player.STATE_BUFFERING,
                        volume = p.volume,
                        hlsLiveOffsetMs = extraDelay
                    )
                }
            }
        }
        publishCounter++
        publish(notify = forcePublish || publishCounter % 5L == 0L)
    }

    private fun updateState(transform: (PlaybackSnapshot) -> PlaybackSnapshot) {
        stateStore.update(transform)
    }

    /** Keep one bounded bitmap per station/cover revision, not one render per tick. */
    private fun refreshMediaArtwork(snapshot: PlaybackSnapshot) {
        val playingStation = snapshot.station?.takeUnless { snapshot.isLocalAlarm || snapshot.isScheduled }
        val station = playingStation?.let { artworkStations[it.id] ?: it }
        val unlocked = isUserUnlocked()
        val key = station?.let {
            MediaArtworkKey(it.id, it.name, it.logoText, it.logoColor, it.logoRes,
                if (unlocked) it.logoFile else null, if (unlocked) it.artworkFile else null, unlocked)
        }
        if (key == mediaArtworkKey) return
        mediaArtworkJob?.cancel()
        mediaArtworkKey = key
        mediaArtwork = null
        if (station == null) return
        mediaArtworkJob = serviceScope.launch {
            val bitmap = try {
                withContext(io) { MediaArtworkRenderer.render(this@PlaybackService, station, unlocked) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("PlaybackService", "No s'ha pogut crear la portada", error)
                null
            }
            // Do not publish art from a previous station after a quick switch.
            if (mediaArtworkKey == key && bitmap != null) {
                mediaArtwork = bitmap
                publish(notify = foregroundStarted)
            }
        }
    }

    private fun publish(notify: Boolean) {
        val snapshot = stateStore.state.value
        val durationMs = if (snapshot.hasTimeshift) snapshot.window.durationUs / 1000L else -1L
        refreshMediaArtwork(snapshot)
        val metadata = MediaMetadataKey(
            snapshot.station?.name ?: "cronos",
            if (snapshot.isLocalAlarm) "Alarma local" else snapshot.station?.tagline.orEmpty(),
            if (snapshot.isAtLive) "En directe" else snapshot.delayLabel,
            durationMs,
            mediaArtwork
        )
        // Unchanged HLS/paused metadata needs no repeated Binder transaction.
        // A growing real rewind window still publishes its exact duration.
        if (metadata != lastMediaMetadata) {
            mediaSession.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, metadata.title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, metadata.artist)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, metadata.album)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, metadata.durationMs)
                    .apply { metadata.artwork?.let { putBitmap(MediaMetadataCompat.METADATA_KEY_ART, it) } }
                    .build()
            )
            lastMediaMetadata = metadata
        }
        val playbackState = when {
            snapshot.isLocalAlarm && snapshot.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            snapshot.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            snapshot.isBuffering -> PlaybackStateCompat.STATE_BUFFERING
            activeRequest != null -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_STOPPED
        }
        val positionMs = when {
            snapshot.hasTimeshift -> (snapshot.displayPositionUs - snapshot.window.startUs) / 1000L
            currentMode == PlaybackMode.HLS_LIVE -> player?.currentPosition ?: 0L
            else -> 0L
        }
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_STOP or
                        (if (snapshot.hasTimeshift) (
                            PlaybackStateCompat.ACTION_SEEK_TO or
                                PlaybackStateCompat.ACTION_FAST_FORWARD or
                                PlaybackStateCompat.ACTION_REWIND
                            ) else 0L)
                )
                .setState(
                    playbackState,
                    positionMs.coerceAtLeast(0L),
                    if (snapshot.isPlaying) 1f else 0f
                )
                .setBufferedPosition(if (snapshot.hasTimeshift) snapshot.window.durationUs / 1000L else 0L)
                .build()
        )
        if (notify && foregroundStarted) {
            notifications.postPlayback(snapshot, mediaSession.sessionToken, mediaArtwork)
        }
    }

    private fun endPlaybackResources() {
        alarmSafetyJob?.cancel()
        alarmSafetyJob = null
        chainJob?.cancel()
        watchdogJob?.cancel()
        autoStopJob?.cancel()
        sleepJob?.cancel()
        fadeJob?.cancel()
        chainJob = null
        watchdogJob = null
        autoStopJob = null
        sleepJob = null
        fadeJob = null
        detachPlayerSource()
        stopRecorderAndBuffer()
        stopLocalTone()
        releaseAlarmFocus()
        releaseLocks()
        activeRequest = null
        attemptFailure = null
        playbackBaseTimeUs = 0L
        currentMode = PlaybackMode.IDLE
    }

    private fun stopAndFinish() {
        val instance = stateStore.state.value.startedAtMillis
        if (snoozingInstance == instance && stateStore.state.value.isScheduled) {
            dismissSnoozingInstance = instance
            return
        }
        preparationJob?.cancel()
        preparationJob = null
        ringingSchedule = null
        sessionGeneration++
        endPlaybackResources()
        stateStore.reset()
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setState(PlaybackStateCompat.STATE_STOPPED, 0L, 0f)
                .build()
        )
        publish(notify = false)
        notifications.cancelPlayback()
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        stopSelf()
    }

    private fun detachPlayerSource() {
        playerSourceFence.detach()
        watchdogJob?.cancel()
        watchdogJob = null
        fadeJob?.cancel()
        fadeJob = null
        runCatching { player?.stop() }
        runCatching { player?.clearMediaItems() }
    }

    private fun stopRecorderAndBuffer() {
        playerSourceFence.detach()
        recorder?.stop()
        recorder = null
        runCatching { buffer?.close(true) }
        buffer = null
        timeline = null
        indexer = null
    }

    private fun startLocalTone(source: MediaPlayer.() -> Unit) {
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            mp.source()
            mp.isLooping = true
            val target = activeRequest?.volume ?: 0.8f
            val fade = activeRequest?.fadeSeconds ?: 0
            mp.setVolume(if (fade > 0) 0.05f.coerceAtMost(target) else target,
                if (fade > 0) 0.05f.coerceAtMost(target) else target)
            mp.prepare()
            mp.start()
            localPlayer = mp
            if (fade > 0) {
                fadeJob = serviceScope.launch {
                    repeat(fade * 10) { step ->
                        if (localPlayer !== mp) return@launch
                        val volume = target * ((step + 1).toFloat() / (fade * 10))
                        mp.setVolume(volume, volume)
                        delay(100)
                    }
                }
            }
        } catch (error: Exception) {
            runCatching { mp.release() }
            throw error
        }
    }

    private fun requestAlarmFocus() {
        if (alarmFocus != null) return
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    player?.pause()
                    localPlayer?.pause()
                } else if (change == AudioManager.AUDIOFOCUS_GAIN && stateStore.state.value.isScheduled) {
                    if (currentMode == PlaybackMode.LOCAL_ALARM) localPlayer?.start() else player?.play()
                }
            }.build()
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) alarmFocus = focus
    }

    private fun releaseAlarmFocus() {
        alarmFocus?.let { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
        alarmFocus = null
    }

    private fun continueAsMedia() {
        if (snoozingInstance == stateStore.state.value.startedAtMillis) return
        val request = activeRequest ?: return
        val station = stateStore.state.value.station ?: return
        if (!request.isScheduled || request.schedule?.usesRadio != true ||
            stateStore.state.value.isLocalAlarm || !stateStore.state.value.isPlaying) return
        // New ordinary media session; normal rewind/buffer rules apply again.
        // Keep the station that actually rang, but not the alarm's emergency
        // fallback stations: ordinary listening retries only its own URLs.
        beginSession(request.copy(station = station, fallbackStations = emptyList(),
            schedule = null, isScheduled = false, isTest = false, plannedAtMillis = null,
            fadeSeconds = 0, stopAfterMinutes = null))
    }

    private fun snoozeAlarm() {
        val schedule = ringingSchedule ?: return
        val snapshot = stateStore.state.value
        if (snoozingInstance == snapshot.startedAtMillis) return
        snoozingInstance = snapshot.startedAtMillis
        // Persist on IO while the alarm keeps ringing. Another alarm may
        // replace it, so completion must never stop that newer session.
        serviceScope.launch {
            val snoozed = try {
                container.alarmScheduler.snooze(schedule, snapshot.isTest)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                false
            }
            val dismissed = dismissSnoozingInstance == snapshot.startedAtMillis
            if (snoozingInstance == snapshot.startedAtMillis) snoozingInstance = null
            if (dismissed) dismissSnoozingInstance = null
            val replaced = stateStore.state.value.startedAtMillis != snapshot.startedAtMillis ||
                !stateStore.state.value.isScheduled
            if (replaced || dismissed) {
                if (snoozed && snapshot.isTest) container.alarmScheduler.cancelTestSnooze(schedule)
                if (snoozed && !snapshot.isTest) {
                    runCatching {
                        val pending = container.scheduleRepository.find(schedule.id)
                        if (pending != null && pending.revision == schedule.revision &&
                            pending.lastFiredAtMillis == schedule.lastFiredAtMillis &&
                            pending.lastSnoozeToken == schedule.lastSnoozeToken) {
                            container.alarmScheduler.cancelSnooze(pending)
                        }
                    }.onFailure { Log.e("PlaybackService", "No s'ha pogut cancel·lar l'ajornament", it) }
                }
                if (dismissed && !replaced) stopAndFinish()
                return@launch
            }
            if (snoozed) stopAndFinish()
            else {
                updateState { it.copy(errorMessage = "No s'ha pogut ajornar. Revisa els permisos i l'emmagatzematge.") }
                publish(notify = true)
            }
        }
    }

    private fun stopLocalTone() {
        localPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        localPlayer = null
    }

    private fun ensureForeground() {
        val snapshot = stateStore.state.value
        val notification = notifications.playbackNotification(snapshot, mediaSession.sessionToken)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                PlaybackCommands.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(PlaybackCommands.NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Cronos:Playback"
            ).apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }
        if (wifiLock?.isHeld != true) {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wifi.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "Cronos:Wifi"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) runCatching { it.release() } }
        wifiLock = null
    }

    private fun capacityBytes(station: Station): Long {
        val kbps = station.bitrateKbps.coerceIn(48, 192)
        val bytesPerSecond = kbps * 1000L / 8L
        val minutes = RadioRewindPolicy.MAX_MINUTES
        // Un 50% de marge perquè el bitrate real del stream pot ser més alt.
        return (minutes * 60L * bytesPerSecond * 3L / 2L).coerceAtLeast(8L * 1024L * 1024L)
    }

    private fun isUserUnlocked(): Boolean = runCatching {
        (getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked
    }.getOrDefault(true)

    /**
     * Abans del desbloqueig, cacheDir (CE) no és escrivible. El buffer ha d'anar
     * a l'emmagatzematge protegit pel dispositiu perquè l'alarma pugui sonar.
     */
    private fun bufferDirectory(): File =
        if (isUserUnlocked()) cacheDir else container.deviceProtectedStore.cacheDir

    /**
     * Puja el volum del flux d'alarma fins al nivell configurat. Només apuja:
     * mai rebaixa el que l'usuari hagi triat.
     */
    private fun ensureAlarmVolume(target: Float) {
        runCatching {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (max <= 0) return
            val wanted = (max * target.coerceIn(0f, 1f)).roundToInt().coerceIn(1, max)
            val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            if (current < wanted) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, wanted, 0)
            }
        }
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            8100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun logOutcome(request: PlaybackRequest, outcome: AlarmOutcome, message: String) {
        if (!request.isScheduled) return
        if (outcome != AlarmOutcome.ERROR && lastLoggedOutcome == outcome) return
        lastLoggedOutcome = outcome
        val log = AlarmLog(
            id = UUID.randomUUID().toString(),
            scheduleId = request.schedule?.id ?: "test",
            scheduleLabel = request.schedule?.let {
                "${it.timeLabel()} · ${if (it.isOneShot) "un sol cop" else it.daysLabel()}"
            } ?: "Prova manual",
            stationName = request.station.name,
            plannedAtMillis = request.plannedAtMillis ?: request.startedAtMillis,
            actualAtMillis = System.currentTimeMillis(),
            outcome = outcome,
            message = message,
            isTest = request.isTest
        )
        serviceScope.launch(io) {
            runCatching { container.reliabilityRepository.addLog(log) }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    Log.e("PlaybackService", "No s'ha pogut desar el resultat de l'alarma", error)
                }
        }
        serviceScope.launch {
            runCatching { container.refreshReliabilityNotification() }
        }
    }

    companion object {
        private val radioBufferAllocator = RadioBufferAllocator()
        const val ROOT_ID = "radiocatalana-root"
        const val START_TIMEOUT_MS = 14_000L
        const val READY_TIMEOUT_MS = 10_000L
        const val MIN_START_BUFFER_US = 900_000L
        const val STALL_TIMEOUT_MS = 25_000L
        // Temps màxim sense so abans de saltar al to local en una alarma.
        const val ALARM_SAFETY_TIMEOUT_MS = 30_000L
        const val ALARM_ATTEMPT_MS = 8_000L
        private const val WAKE_LOCK_TIMEOUT_MS = 12L * 60L * 60L * 1000L

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
