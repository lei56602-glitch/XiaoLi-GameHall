package com.leixiaoli.gamehall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NesRomFormatTest {
    @Test fun acceptsValidINesHeader() {
        assertTrue(NesRomFormat.hasValidHeader(byteArrayOf(0x4E, 0x45, 0x53, 0x1A, 0x00)))
    }

    @Test fun rejectsInvalidOrShortHeaders() {
        assertFalse(NesRomFormat.hasValidHeader(byteArrayOf(0x4E, 0x45, 0x53)))
        assertFalse(NesRomFormat.hasValidHeader(byteArrayOf(0x4E, 0x45, 0x53, 0x00)))
    }
}
