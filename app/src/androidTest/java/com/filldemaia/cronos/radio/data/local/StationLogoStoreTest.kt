package com.filldemaia.cronos.radio.data.local

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StationLogoStoreTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun importIsBoundedPrivateAndSurvivesRemovalOfOriginal() = runBlocking {
        val id = "custom-${UUID.randomUUID()}"
        val source = File.createTempFile("synthetic-logo-", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.MAGENTA)
            source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            val name = StationLogoStore.importLogo(context, id, Uri.fromFile(source))
            assertEquals("$id.png", name)
            assertTrue(source.delete())
            val saved = StationLogoStore.decode(context, name)!!
            assertEquals(512, saved.width)
            assertEquals(256, saved.height)
            saved.recycle()
            StationLogoStore.remove(context, name)
            assertNull(StationLogoStore.decode(context, name))
        } finally {
            source.delete()
            StationLogoStore.remove(context, "$id.png")
        }
    }

    @Test fun refusesInvalidFileAndPathTraversal() = runBlocking {
        val source = File.createTempFile("synthetic-invalid-", ".png", context.cacheDir).apply { writeText("not an image") }
        val id = "custom-${UUID.randomUUID()}"
        try {
            assertTrue(runCatching { StationLogoStore.importLogo(context, id, Uri.fromFile(source)) }.isFailure)
            assertTrue(runCatching { StationLogoStore.importLogo(context, "../escape", Uri.fromFile(source)) }.isFailure)
            assertNull(StationLogoStore.decode(context, "../escape.png"))
            assertNull(StationLogoStore.decode(context, "$id.png"))
        } finally { source.delete() }
    }
}
