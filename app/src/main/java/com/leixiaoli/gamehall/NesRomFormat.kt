package com.leixiaoli.gamehall

object NesRomFormat {
    private val magic = byteArrayOf(0x4E, 0x45, 0x53, 0x1A)

    fun hasValidHeader(header: ByteArray): Boolean =
        header.size >= 4 && header[0] == magic[0] && header[1] == magic[1] &&
            header[2] == magic[2] && header[3] == magic[3]
}
