package com.filldemaia.cronos.radio.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Bounded private image copies. No broad photo permission or persisted URI. */
object StationLogoStore {
    private const val MAX_INPUT_BYTES = 12L * 1024 * 1024
    private const val LOGO_MAX_SIDE = 512
    private const val ARTWORK_MAX_SIDE = 1024
    private const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
    private val LOGO_NAME = Regex("custom-$UUID_PATTERN\\.png")
    private val ARTWORK_NAME = Regex("custom-$UUID_PATTERN-cover-$UUID_PATTERN\\.png")

    private fun directory(context: Context) = File(context.filesDir, "station-logos")
    private fun file(context: Context, name: String?, pattern: Regex): File? =
        name?.takeIf { pattern.matches(it) }?.let { File(directory(context), it) }

    /** Decode once and re-encode, stripping metadata and rejecting oversized/malformed content. */
    suspend fun importLogo(context: Context, stationId: String, uri: Uri): String =
        importImage(context, "$stationId.png", LOGO_NAME, LOGO_MAX_SIDE, uri)

    /**
     * A new filename on every import allows atomic replacement: the previous cover
     * is retained if preferences cannot be committed, and the UI has a new cache key.
     */
    suspend fun importArtwork(context: Context, stationId: String, uri: Uri): String =
        importImage(context, "$stationId-cover-${UUID.randomUUID()}.png", ARTWORK_NAME, ARTWORK_MAX_SIDE, uri)

    private suspend fun importImage(
        context: Context, name: String, pattern: Regex, maxSide: Int, uri: Uri
    ): String {
        val output = file(context, name, pattern) ?: throw IOException("Identificador d'emissora invàlid")
        var promoted = false
        try {
            return withContext(Dispatchers.IO) {
                val dir = directory(context)
                if (output.exists()) throw IOException("La imatge ja existeix")
                if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) throw IOException("No s'ha pogut crear la carpeta d'imatges")
                val source = File.createTempFile("import-", ".tmp", dir)
                var encoded: File? = null
                try {
                    val destination = File.createTempFile("image-", ".tmp", dir)
                    encoded = destination
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        source.outputStream().use { out ->
                            val buffer = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_INPUT_BYTES) throw IOException("La imatge és massa gran (màxim 12 MB)")
                                out.write(buffer, 0, count)
                            }
                        }
                    } ?: throw IOException("No s'ha pogut obrir la imatge")
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(source.path, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Format d'imatge no compatible")
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
                    val bitmap = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample })
                        ?: throw IOException("No s'ha pogut llegir la imatge")
                    try {
                        val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
                        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap,
                            (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true
                        ) else bitmap
                        try {
                            destination.outputStream().use {
                                if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("No s'ha pogut desar la imatge")
                            }
                        } finally { if (scaled !== bitmap) scaled.recycle() }
                    } finally { bitmap.recycle() }
                    if (!destination.renameTo(output)) throw IOException("No s'ha pogut desar la imatge")
                    promoted = true
                    name
                } finally {
                    source.delete()
                    encoded?.delete()
                }
            }
        } catch (error: Throwable) {
            // A cancellation at the IO/main dispatcher boundary can otherwise
            // leave a successfully created but unreferenced private file behind.
            if (promoted) withContext(Dispatchers.IO + NonCancellable) { output.delete() }
            throw error
        }
    }

    private suspend fun decodeImage(context: Context, name: String?, pattern: Regex): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching { file(context, name, pattern)?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
        }

    suspend fun decode(context: Context, name: String?): Bitmap? = decodeImage(context, name, LOGO_NAME)
    suspend fun decodeArtwork(context: Context, name: String?): Bitmap? = decodeImage(context, name, ARTWORK_NAME)

    private suspend fun removeImage(context: Context, name: String?, pattern: Regex) =
        withContext(Dispatchers.IO) { file(context, name, pattern)?.delete() }

    suspend fun remove(context: Context, name: String?) = removeImage(context, name, LOGO_NAME)
    suspend fun removeArtwork(context: Context, name: String?) = removeImage(context, name, ARTWORK_NAME)
}
