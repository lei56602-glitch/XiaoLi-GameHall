package com.leixiaoli.gamehall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NesGameCatalogTest {
    @Test fun localizesCommonNesGameNames() {
        assertEquals("坦克大战", NesGameCatalog.toChineseTitle("Battle City (Japan)"))
        assertEquals("魂斗罗", NesGameCatalog.toChineseTitle("Contra (USA)"))
        assertEquals("超级马里奥兄弟3", NesGameCatalog.toChineseTitle("Super Mario Bros. 3 (USA)"))
        assertEquals("塞尔达传说", NesGameCatalog.toChineseTitle("The Legend of Zelda (USA)"))
    }

    @Test fun hidesNumericOrMojibakeFilenames() {
        assertTrue(NesGameCatalog.isUnreadable(NesGameCatalog.cleanFilename("FC_000123")))
        assertTrue(NesGameCatalog.isUnreadable("鏂版父鐢"))
    }

    @Test fun stripsDownloadPrefixesAndNumericIds() {
        assertEquals("Contra", NesGameCatalog.cleanFilename("NES_000123_Contra"))
    }
}
