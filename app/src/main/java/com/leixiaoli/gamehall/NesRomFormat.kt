package com.leixiaoli.gamehall

import java.io.File
import java.io.InputStream

object NesRomFormat {
    private val magic = byteArrayOf(0x4E, 0x45, 0x53, 0x1A)

    fun hasValidHeader(header: ByteArray): Boolean =
        header.size >= 4 && header[0] == magic[0] && header[1] == magic[1] &&
            header[2] == magic[2] && header[3] == magic[3]

    fun hasValidHeader(input: InputStream): Boolean = hasValidHeader(readPrefix(input, 4))

    fun readPrefix(file: File, length: Int): ByteArray =
        file.inputStream().use { readPrefix(it, length) }

    fun readPrefix(input: InputStream, length: Int): ByteArray {
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = input.read(bytes, offset, length - offset)
            if (count <= 0) break
            offset += count
        }
        return if (offset == length) bytes else bytes.copyOf(offset)
    }
}
