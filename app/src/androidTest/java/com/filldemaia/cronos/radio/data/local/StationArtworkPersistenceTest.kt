package com.filldemaia.cronos.radio.data.local

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filldemaia.cronos.radio.RadioApp
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StationArtworkPersistenceTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RadioApp

    @Test fun coverIsSeparatePrivateBoundedAndReplaceable() = runBlocking {
        val first = syntheticImage(Color.MAGENTA)
        val second = syntheticImage(Color.CYAN)
        val bad = File.createTempFile("invalid-cover-", ".png", app.cacheDir).apply { writeText("not an image") }
        val repository = app.container.stationRepository
        val added = repository.addCustom("E2E cover", "http://127.0.0.1:1/test", Uri.fromFile(first), Uri.fromFile(first))
        try {
            val previous = added.artworkFile!!
            val logoFile = added.logoFile!!
            assertNotEquals(previous, logoFile)
            assertNull(StationLogoStore.decode(app, previous))
            assertNull(StationLogoStore.decodeArtwork(app, logoFile))
            assertTrue(first.delete())
            val stored = StationLogoStore.decodeArtwork(app, previous)!!
            assertEquals(1024, stored.width)
            assertEquals(576, stored.height)
            assertEquals(Color.MAGENTA, stored.getPixel(512, 288))
            stored.recycle()

            // Alarm/direct-boot mirror must not contain CE image filenames.
            val mirrored = app.container.deviceProtectedStore.loadStations().first { it.id == added.id }
            assertNull(mirrored.logoFile)
            assertNull(mirrored.artworkFile)

            assertTrue(runCatching { repository.setCustomArtwork(added.id, Uri.fromFile(bad)) }.isFailure)
            assertEquals(previous, repository.find(added.id)?.artworkFile)
            assertNotNull(StationLogoStore.decodeArtwork(app, previous)?.also { it.recycle() })

            repository.setCustomArtwork(added.id, Uri.fromFile(second))
            val replacement = repository.find(added.id)?.artworkFile!!
            assertNotEquals(previous, replacement)
            assertNull(StationLogoStore.decodeArtwork(app, previous))
            assertNotNull(StationLogoStore.decode(app, logoFile)?.also { it.recycle() })
            val saved = StationLogoStore.decodeArtwork(app, replacement)!!
            assertEquals(Color.CYAN, saved.getPixel(512, 288))
            saved.recycle()

            repository.setCustomArtwork(added.id, null)
            assertNull(repository.find(added.id)?.artworkFile)
            assertNull(StationLogoStore.decodeArtwork(app, replacement))
            assertNotNull(StationLogoStore.decode(app, logoFile)?.also { it.recycle() })
            repository.setCustomArtwork(added.id, Uri.fromFile(second))
            val last = repository.find(added.id)?.artworkFile!!
            repository.removeCustom(added.id)
            assertNull(StationLogoStore.decodeArtwork(app, last))
            assertNull(StationLogoStore.decode(app, logoFile))
        } finally {
            repository.removeCustom(added.id)
            first.delete()
            second.delete()
            bad.delete()
        }
    }

    private fun syntheticImage(color: Int): File {
        val file = File.createTempFile("synthetic-cover-", ".png", app.cacheDir)
        val bitmap = Bitmap.createBitmap(2048, 1152, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { bitmap.recycle() }
        return file
    }
}
