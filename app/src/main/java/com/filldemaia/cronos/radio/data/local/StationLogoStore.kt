package com.filldemaia.cronos.radio.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A bounded, private copy. No persisted URI or broad photo-storage permission is needed. */
object StationLogoStore {
    private const val MAX_INPUT_BYTES = 12L * 1024 * 1024
    private const val MAX_SIDE = 512
    private val FILE_NAME = Regex("custom-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png")

    private fun directory(context: Context) = File(context.filesDir, "station-logos")
    private fun file(context: Context, name: String?): File? =
        name?.takeIf { FILE_NAME.matches(it) }?.let { File(directory(context), it) }

    /** Decode once and re-encode, stripping metadata and rejecting oversized/malformed content. */
    suspend fun importLogo(context: Context, stationId: String, uri: Uri): String = withContext(Dispatchers.IO) {
        val name = "$stationId.png"
        val output = file(context, name) ?: throw IOException("Identificador d'emissora invàlid")
        val dir = directory(context)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("No s'ha pogut crear la carpeta de logotips")
        val source = File.createTempFile("import-", ".tmp", dir)
        val encoded = File.createTempFile("logo-", ".tmp", dir)
        try {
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
            // Decode no more than roughly 1024x1024 even for a very high-resolution photo.
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val bitmap = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("No s'ha pogut llegir el logotip")
            try {
                val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true
                ) else bitmap
                try {
                    encoded.outputStream().use { if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("No s'ha pogut desar la imatge") }
                } finally { if (scaled !== bitmap) scaled.recycle() }
            } finally { bitmap.recycle() }
            if (!encoded.renameTo(output)) throw IOException("No s'ha pogut desar el logotip")
            name
        } finally {
            source.delete()
            encoded.delete()
        }
    }

    suspend fun decode(context: Context, name: String?): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { file(context, name)?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
    }

    suspend fun remove(context: Context, name: String?) = withContext(Dispatchers.IO) {
        file(context, name)?.delete()
    }
}
