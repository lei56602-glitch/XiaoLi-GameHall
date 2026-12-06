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
        assertEquals("双截龙2", NesGameCatalog.toChineseTitle("Double Dragon II (USA)"))
        assertEquals("忍者龙剑传2", NesGameCatalog.toChineseTitle("Ninja Gaiden II (USA)"))
        assertEquals("洛克人6", NesGameCatalog.toChineseTitle("Mega Man 6 (USA)"))
        assertEquals("恶魔城2", NesGameCatalog.toChineseTitle("Castlevania II - Simon's Quest (USA)"))
        assertEquals("超级魂斗罗", NesGameCatalog.toChineseTitle("Super C (USA)"))
    }

    @Test fun hidesNumericOrMojibakeFilenames() {
        assertTrue(NesGameCatalog.isUnreadable(NesGameCatalog.cleanFilename("FC_000123")))
        assertTrue(NesGameCatalog.isUnreadable("鏂版父鐢"))
    }

    @Test fun stripsDownloadPrefixesAndNumericIds() {
        assertEquals("Contra", NesGameCatalog.cleanFilename("NES_000123_Contra"))
    }
}
