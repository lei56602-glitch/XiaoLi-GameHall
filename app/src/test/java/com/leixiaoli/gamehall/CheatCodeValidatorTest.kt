package com.leixiaoli.gamehall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class CheatCodeValidatorTest {
    @Test fun identifiesGameGenieCodesUsingCoreCharacterSet() {
        assertEquals("Game Genie", cheatCodeType("APZLGI"))
        assertEquals("Game Genie", cheatCodeType("APZLGIAP"))
    }

    @Test fun identifiesProActionReplayAfterGameGenieCheck() {
        assertEquals("Pro Action Replay", cheatCodeType("12345678"))
        // The core checks Game Genie first, so this all-Game-Genie alphabet code is not PAR.
        assertEquals("Game Genie", cheatCodeType("AAAAAAAA"))
    }

    @Test fun identifiesRawRamAndCompareCodes() {
        assertEquals("RAM", cheatCodeType("07FF:09"))
        assertEquals("RAM", cheatCodeType("07FF?00:09"))
    }

    @Test fun rejectsMalformedCodes() {
        assertNull(cheatCodeType("ABCDEF"))
        assertNull(cheatCodeType("1234567Z"))
        assertNotNull(cheatFormatError("12345"))
    }
}
