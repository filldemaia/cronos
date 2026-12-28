package com.filldemaia.cronos.radio.playback

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Only publish a complete quiet fallback file. Survives interruption during generation. */
internal object AlarmToneFileCache {
    fun ensure(target: File, dataSize: Int, generate: (File) -> Unit): File {
        if (valid(target, dataSize)) return target
        val directory = requireNotNull(target.parentFile)
        val temporary = Files.createTempFile(directory.toPath(), "alarm-tone-", ".tmp").toFile()
        try {
            generate(temporary)
            check(valid(temporary, dataSize)) { "No s'ha pogut generar el to complet" }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
            return target
        } finally {
            temporary.delete()
        }
    }

    private fun valid(file: File, dataSize: Int): Boolean = runCatching {
        if (!file.isFile || file.length() != 44L + dataSize) return false
        RandomAccessFile(file, "r").use { input ->
            val riff = input.readInt()
            val riffSize = Integer.reverseBytes(input.readInt())
            val wave = input.readInt()
            input.seek(36)
            val data = input.readInt()
            val actualDataSize = Integer.reverseBytes(input.readInt())
            riff == 0x52494646 && riffSize == 36 + dataSize && wave == 0x57415645 &&
                data == 0x64617461 && actualDataSize == dataSize
        }
    }.getOrDefault(false)
}
