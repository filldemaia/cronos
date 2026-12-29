package com.filldemaia.cronos.radio.playback

import android.os.SystemClock
import android.content.ComponentName
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.util.Base64
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filldemaia.cronos.MainActivity
import com.filldemaia.cronos.radio.RadioApp
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import com.filldemaia.cronos.radio.ui.RadioViewModel
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the real foreground PlaybackService, player, buffer and RadioViewModel.
 * All HTTP is local loopback; the fixture is newly generated, quiet sine tones.
 * No broadcaster, user audio, network access or permission changes.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceEndToEndTest {
    private val app = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as RadioApp
    private val container = app.container
    private val state get() = container.playbackStateStore.state.value

    @Test
    fun playsAndRewindsSyntheticStreamPreservesPauseAndRecoversFromSourceChange() {
        assertFalse("Run only on an isolated test app with no active playback", PlaybackService.isRunning)
        assertFalse(state.isScheduled)
        val previousId = runBlocking { container.settingsRepository.current().lastStationId }
        val added = mutableListOf<Station>()
        LocalToneServer().use { server ->
            fun station(name: String, path: String): Station =
                runBlocking { container.stationRepository.addCustom(name, server.url(path)) }
                    .also { added.add(it) }

            val first = station("E2E synthetic first", "first")
            val broken = station("E2E synthetic unavailable", "broken")
            val stalled = station("E2E synthetic stalled", "stall")
            val second = station("E2E synthetic second", "second.mp3")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun action(block: (RadioViewModel) -> Unit) =
                    scenario.onActivity { activity ->
                        block(ViewModelProvider(activity)[RadioViewModel::class.java])
                    }

                var browser: MediaBrowserCompat? = null
                var controller: MediaControllerCompat? = null
                try {
                    action { it.playStation(first) }
                    val live = await("first synthetic audio is playing with real buffer") {
                        it.station?.id == first.id && it.isPlaying && !it.isBuffering &&
                            it.hasTimeshift && it.window.durationUs >= 5_000_000L &&
                            it.listeningIntent == ListeningIntent.LIVE
                    }
                    assertEquals(1f, live.displayProgress, 0.0001f)
                    // Same-UID Android MediaBrowser verifies what system media
                    // controls actually receive, not just the artwork renderer.
                    val connected = CountDownLatch(1)
                    scenario.onActivity { activity ->
                        browser = MediaBrowserCompat(
                            activity,
                            ComponentName(activity, PlaybackService::class.java),
                            object : MediaBrowserCompat.ConnectionCallback() {
                                override fun onConnected() {
                                    controller = MediaControllerCompat(activity, browser!!.sessionToken)
                                    connected.countDown()
                                }
                                override fun onConnectionFailed() { connected.countDown() }
                            },
                            null
                        ).also { it.connect() }
                    }
                    assertTrue("media browser connected", connected.await(10, TimeUnit.SECONDS) && controller != null)
                    await("first station exposes bounded MediaSession artwork") { hasArtwork(controller, first.name) }
                    await("decoder advances") { it.isPlaying && it.positionUs > live.positionUs + 300_000L }

                    action { it.togglePlayPause() }
                    val paused = await("explicit pause") {
                        it.station?.id == first.id && !it.isPlaying && it.listeningIntent == ListeningIntent.PAUSED
                    }
                    val buffered = await("synthetic buffer grows during pause", 12_000) {
                        !it.isPlaying && it.listeningIntent == ListeningIntent.PAUSED &&
                            it.liveEdgeUs > paused.liveEdgeUs + 1_000_000L
                    }
                    assertTrue("paused decoder position does not follow live",
                        buffered.positionUs <= paused.positionUs + 1_500_000L)
                    assertTrue(buffered.displayProgress < 1f)

                    val target = buffered.window.startUs
                    action { it.seekToUs(target) }
                    val rewound = await("seek accepted without resuming paused audio") {
                        it.seekRevision > buffered.seekRevision && !it.isPlaying &&
                            it.listeningIntent == ListeningIntent.PAUSED && it.positionUs <= target + 500_000L
                    }
                    action { it.togglePlayPause() }
                    val delayed = await("resume from rewound position") {
                        it.isPlaying && it.listeningIntent == ListeningIntent.DELAYED &&
                            it.positionUs > rewound.positionUs + 300_000L
                    }
                    assertTrue(delayed.displayProgress < 1f)

                    action { it.goLive() }
                    val returned = await("return to live restarts actual decoder") {
                        it.seekRevision > delayed.seekRevision && it.isPlaying &&
                            it.listeningIntent == ListeningIntent.LIVE
                    }
                    assertEquals(1f, returned.displayProgress, 0.0001f)
                    await("decoder advances after seek to live") { it.isPlaying && it.positionUs > returned.positionUs + 300_000L }

                    // A real HTTP error, not a manually set error snapshot.
                    action { it.playStation(broken) }
                    await("failure leaves recoverable error", 35_000) {
                        it.station?.id == broken.id && !it.isPlaying && !it.isBuffering &&
                            it.errorMessage?.contains("No s'ha pogut connectar") == true
                    }

                    // Cancel a request still waiting for its initial synthetic bytes.
                    action { it.playStation(stalled) }
                    await("stalled request accepted by loopback server") {
                        it.station?.id == stalled.id && it.isBuffering && server.seen("stall")
                    }
                    action { it.playStation(second) }
                    val recovered = await("new station survives cancellation of old source") {
                        it.station?.id == second.id && it.isPlaying && !it.isBuffering &&
                            it.errorMessage == null && it.hasTimeshift
                    }
                    assertTrue("new source must remain playing", server.seen("second.mp3"))
                    await("replacement station exposes MediaSession artwork") { hasArtwork(controller, second.name) }
                    await("new source decoder advances after old connection is closed") {
                        it.station?.id == second.id && it.isPlaying && it.errorMessage == null &&
                            it.positionUs > recovered.positionUs + 1_000_000L
                    }
                } finally {
                    scenario.onActivity { browser?.disconnect() }
                    if (PlaybackService.isRunning) action { it.stop() }
                    await("service stops and clears playback", 12_000) {
                        !PlaybackService.isRunning && it.mode == PlaybackMode.IDLE && it.station == null
                    }
                    runBlocking {
                        added.forEach { container.stationRepository.removeCustom(it.id) }
                        container.settingsRepository.update { it.copy(lastStationId = previousId) }
                    }
                }
            }
        }
    }

    private fun hasArtwork(controller: MediaControllerCompat?, station: String): Boolean {
        val metadata = controller?.metadata ?: return false
        if (metadata.getString(MediaMetadataCompat.METADATA_KEY_TITLE) != station) return false
        val artwork = metadata.getBitmap(MediaMetadataCompat.METADATA_KEY_ART) ?: return false
        return artwork.width in 1..384 && artwork.height in 1..216
    }

    private fun await(
        description: String,
        timeoutMs: Long = 30_000,
        predicate: (PlaybackSnapshot) -> Boolean
    ): PlaybackSnapshot {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var latest = state
        while (SystemClock.elapsedRealtime() < deadline) {
            latest = state
            if (predicate(latest)) return latest
            SystemClock.sleep(100)
        }
        throw AssertionError("$description: $latest")
    }

    /**
     * An intentionally synthetic source: six copies of a short sine
     * per packet, a small initial burst, then approximately real-time flow.
     * Each MP3 chunk has no ID3/Xing header or bit reservoir dependencies.
     */
    internal class LocalToneServer : Closeable {
        private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val closed = AtomicBoolean(false)
        private val clients = ConcurrentHashMap.newKeySet<Socket>()
        private val received = ConcurrentHashMap.newKeySet<String>()
        private val unavailable = ConcurrentHashMap.newKeySet<String>()
        private val mp3 = Base64.decode(TONE, Base64.DEFAULT)
        private val aac = Base64.decode(AAC, Base64.DEFAULT)
        private val acceptor = Thread({
            while (!closed.get()) {
                val socket = try { server.accept() } catch (_: Exception) { break }
                clients.add(socket)
                Thread({ serve(socket) }, "CronosSyntheticClient").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "CronosSyntheticServer").apply {
            isDaemon = true
            start()
        }

        fun url(path: String): String = "http://127.0.0.1:${server.localPort}/$path"
        fun seen(path: String): Boolean = path in received
        // Existing connections finish within one packet; new ones receive 503.
        fun disconnectAndReject(path: String) { unavailable.add(path) }

        private fun serve(socket: Socket) {
            try {
                socket.use { peer ->
                    peer.soTimeout = 5_000
                    val reader = peer.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val request = reader.readLine() ?: return
                    val path = request.split(' ').getOrNull(1)?.removePrefix("/") ?: return
                    while (true) {
                        val line = reader.readLine() ?: return
                        if (line.isEmpty()) break
                    }
                    received.add(path)
                    val output = peer.getOutputStream()
                    if (path == "broken" || path in unavailable) {
                        output.write(("HTTP/1.1 503 Service Unavailable\r\n" +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        output.flush()
                        return
                    }
                    val contentType = if (path == "second.mp3") "audio/aac" else "audio/mpeg"
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                    output.flush()
                    if (path == "stall") {
                        // No audio bytes while this attempt is cancelled.
                        // A read exits with EOF as soon as the client closes.
                        peer.soTimeout = 30_000
                        peer.getInputStream().read()
                        return
                    }
                    if (path != "first" && path != "second.mp3") return
                    // The AAC stream deliberately has a misleading .mp3 URL, as in real 3Cat metadata.
                    val tone = if (path == "second.mp3") aac else mp3
                    repeat(40) { output.write(tone) }
                    output.flush()
                    while (!closed.get() && path !in unavailable) {
                        repeat(6) { output.write(tone) }
                        output.flush()
                        Thread.sleep(950)
                    }
                }
            } catch (_: Exception) {
                // Source switch and normal teardown close the connection.
            } finally {
                clients.remove(socket)
            }
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            server.close()
            acceptor.join(2_000)
            clients.forEach { runCatching { it.close() } }
        }
    }

    private companion object {
        // Original synthetic sine, generated using ffmpeg/lavfi.
        const val TONE = """
//MwxAAQIJooAMbMUTKMxhMITCEwhMpURxUZvGYkUGTAptM2cetmSh5h4aBgctupupozhnDOHIch
/H8jADAYDAYWTJk00IAAAAAw8PDw//MyxAAPIJZEAN5MaZp2mdM6Xcu5j6AIusBAcMET8FI52AcM
g8sZdzOnZd1/YdAIBAISCkiRIkSJEqOkFBQUFCgoKCgkFBQUFlTEFNRQAP/zMMQADYBF7PTn9ECA
qsKYD+a3cgkxDhl5OCpqYAiACGmTinYmaRJb6Q0YIN2W0NVWquoWTW7/xXA329Hejr2fW+hMQU1F
My4xMDAAAP/zMsQAC/BJ7FI/PiA3YixqigcYqwq8WtKbGAIABJphAwUHASqFzeyKiti1zFUWvv6v
o/61P/rVW3/6/6UxBTUUzLjEwMAAAAAAAAAAAAD/8zDEAAugQf2+LvwgwAFkkEEkAFUoFmJ7D7Qy
10tEdmKAI0CE0GRWTTLGps1Pv/XR6NVd/+Iez/ZW7rTEFNRTMuMTAwAAAAAAAAAAAAD/8zDEAA04
SdwA7/ZA/WOplnxjxS5c1L4BAAxgGABib80ZhHIAokRKRb6TT4Wb9p/uurvKPZ79Da3/qellPsXv
ISiYgpqKZlxiYGAAAAD/8zLEAA4QSdwA7/ZA/H9zTPTIeji5yQoCABTALwDY3003xOPBhIhUk3si
sBEhWq7e1D29ewjU9NOg8s9t2Ve7pYjrV+STEFNRTMuMTAwA//MwxAAL2EX1lD+yJMAD+xewKNUL
GBoIyyl2l3GAIAafETbQbCr6BZ68PZVRfzP9m//yX+99i6v17fViyYgpqKZlxiYGAAAAAAAAAAAA
//MwxAANSVXgQP6EZCQ/9brN1MCJCLi9ygJZEwCUA2NrbOLz7hg4ir51ZFYRU+/v9fT9P66jp//t
vxkf7v/RyVv2JiCmopmXGJgYAAAA//MyxAAKgDo5vgx4IoAQnJbZbgBnMgQV0MJk7QwpDlQ6yntN
PUTMRZpk0q33ud7v7//7Kve5i0xBTUUzLjEwMAAAAAAAAAAAAAAAAAAAAP/zMMQAD6ieRADGkk1o
Ku1MFtqrKahgkrAKMKlxSwNzgNtKEYkESLVsbG4L9QdA4YEYeITR8wjUTWZewoukDIwOMqB0jVSN
KzNOlupiCP/zMsQAD+ieFADGGEgucoepYt9UKVxbUCqCkxiIUMXLQ0T7UYViVKyIaBLMDMsGxZJQ
8lMwVonlrTMED8QMiMzFSICCYjMgIJCMz/9iYgg=
"""
        // A second original sine encoded as ADTS AAC, independent of file extension.
        const val AAC = """
//FcQBt//N4CAExhdmM2MS4xOS4xMDEAAgRqW6FovQkPRH6eOnr7/p+/jf1bSpJJkSRuRD4kWHZX
ZPdXaqZKMKmSpkowrqgowtNWy1QV3ZRJhFl70nZ2K01hNNRWLYuNi1W5xsXGxaqpnTZzLU1plqa0
y1NaZamzmWmWprTLTLRJRJRJRJRJRJWhgYGBtDAwMDfJgYGBvk3yYGBgYGBgYGBpZZZZZZZZZZZZ
ZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZYoooooooooooooooooooooooooooooookc//FcQBhf/AEw
NQCoSyoQAiEBEIAiEAiNhWGAoFgiZ//HVy//7H/n/PMtUi6ntx8fPhuk2DgYH9DYGN2atRyeEkgz
VQxTgAwMaROBgYGRI3SN1jGLGYyTnMnzQS1LzaTD1lYiA4gFXVvv36rNVUts2a5jubC4x/D3ifyN
h2kFeObKlPdI5kooGW5Q4lXIUWyzyL1ZnOikamwaEVWN3wkdWzv6YW13hjU4d4UUhbrCe70qxjWz
lWHP3hzqkUsLpUL3XOD/8VxAEz/8ATA1AIRLKhgIIQCJUDQlCgtCIdEIdC//jxa//6v/r/N7iNTO
K68zvmmZhlAUUULzp5VbTrBplwS7hCLwD5T/m+U9UlmmmWtboxi+DDayZaOy31ncUQeLomINLCsH
RQKDu8KVyeMwyHJRoHiaa+WN3Tk8J9v0anjy3EEXGw6wu6LI3LRla/8QTKNvAVKS2CAJF+D/8VxA
FT/8AT41AIRrGRQCIQCIQEIQGg4DYYCg9CQdG//71mZ+v/9L/+HjUuZNaefbXjxmMWqADzzzzt3n
hlXQZ/Mp1OVhNZTzzzzzz1TnoyLud6SzWdpbK0fU+bV+k040MjdMK4l2zOreRqps9ZcU4m5Pymko
cV0HtWBF6Egl20dAlKLU1JmMS3H6E4x29++irH4KQfe/ui13Ic7bE070YxgXTHDfnA0c//FcQBVf
/ADsVS3FXRCV8P7ldf+nPP1/63/26u7ly4uSS1w9b1UBmPF8fg+bjfdCBI0NDQ0JConuMBzRwHa7
bsZk4ITJJBo9Qb/JgETGMmIWPwxjD7bRJ894w+20SfOMYfbaJPmYYfa4SfMw8PtcJPmoH+xDs+Zh
9vsQk+cYPTcEfMw+20D5/MDVeB2RgTryz3twmk0oWpOVauDmaeXJtmViMxUCEORMV4D/8VxAFT/8
AO6bsol0JBWU6EgrKda7Jda3/9b/5+utavV56//0/+/464u+L5/b/+n+/xa4uESvP/p9L+Oa0yAx
+0886kd2UpSlQzz808/NPPzTz/Kefmn+UM8/NzfKGfjPPzQi4Kd8ap306eeyq1bBSlMsykgY2DAx
sGBjYNeBjYMyDAwMDGzYMSJDgZkCBmCUwYMMDw8/YAADjw+A/ldHb76Jvj4DvvoH//FcQAGf/AEY
gbRw
"""
    }
}
