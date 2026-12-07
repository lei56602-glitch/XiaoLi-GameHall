package com.leixiaoli.gamehall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class GamePlatformTest {
    @Test fun mapsKnownArcadeSetsToChineseNames() {
        assertEquals("西游释厄传", GamePlatformDetector.displayName(File("orlegend.zip")))
        assertEquals("西游释厄传（中国版）", GamePlatformDetector.displayName(File("orlegendc.zip")))
    }

    @Test fun unreadableArcadeFilenameUsesSafeFallback() {
        assertEquals("未识别街机游戏", GamePlatformDetector.displayName(File("锟斤拷乱码.zip")))
    }

    @Test fun unknownPlatformIsNotAssumedToBePlayable() {
        assertNull(GamePlatformDetector.detect(File("readme.txt")))
        assertNull(GamePlatformDetector.detect(File("game.7z")))
    }
}
