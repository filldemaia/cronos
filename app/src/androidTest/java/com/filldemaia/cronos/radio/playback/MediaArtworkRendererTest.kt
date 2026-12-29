package com.filldemaia.cronos.radio.playback

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filldemaia.cronos.radio.data.local.StationLogoStore
import com.filldemaia.cronos.radio.data.model.Station
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaArtworkRendererTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    @Test fun originalLandscapeFallbackAndPrivateCoverAreSmallAndDistinct() = runBlocking {
        val id = "custom-${UUID.randomUUID()}"
        val source = File.createTempFile("synthetic-cover-", ".png", context.cacheDir)
        var file: String? = null
        try {
            val image = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888)
            try {
                image.eraseColor(Color.MAGENTA)
                source.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { image.recycle() }
            file = StationLogoStore.importArtwork(context, id, Uri.fromFile(source))
            val station = Station(id = id, name = "Test", urls = emptyList(), isCustom = true, artworkFile = file)
            val chosen = MediaArtworkRenderer.render(context, station, allowPrivateImages = true)
            val locked = MediaArtworkRenderer.render(context, station, allowPrivateImages = false)
            val fallback = MediaArtworkRenderer.render(context, Station(
                id = "rac1", name = "RAC1", urls = emptyList(), logoColor = "#E30613", logoRes = "logo_rac1"
            ), allowPrivateImages = true)
            try {
                for (bitmap in listOf(chosen, locked, fallback)) {
                    assertEquals(384, bitmap.width)
                    assertEquals(216, bitmap.height)
                    assertTrue(bitmap.byteCount <= 384 * 216 * 4)
                }
                assertEquals(Color.MAGENTA, chosen.getPixel(192, 108))
                assertNotEquals(Color.MAGENTA, locked.getPixel(192, 108))
                assertNotEquals(fallback.getPixel(10, 10), fallback.getPixel(192, 108))
                val snapshot = PlaybackSnapshot(station = station, mode = PlaybackMode.HLS_LIVE)
                val notification = NotificationHelper(context).playbackNotification(snapshot, null, chosen)
                assertNotNull(notification.getLargeIcon())
                val alarm = NotificationHelper(context).playbackNotification(snapshot.copy(isScheduled = true), null, chosen)
                assertNull(alarm.getLargeIcon())
            } finally {
                chosen.recycle()
                locked.recycle()
                fallback.recycle()
            }
        } finally {
            StationLogoStore.removeArtwork(context, file)
            source.delete()
        }
    }
}
