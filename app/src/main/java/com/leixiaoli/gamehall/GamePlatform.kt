package com.leixiaoli.gamehall

import java.io.File
import java.util.zip.ZipFile

enum class GamePlatform { NES, ARCADE }

/**
 * Conservative platform detection. A ZIP is treated as an arcade ROM set only
 * when it is a readable archive with at least one non-directory payload entry.
 * We never extract arbitrary archive paths into the app's filesystem.
 */
object GamePlatformDetector {
    fun detect(file: File): GamePlatform? = when (file.extension.lowercase()) {
        "nes" -> if (runCatching { file.inputStream().use { NesRomFormat.hasValidHeader(it) } }.getOrDefault(false)) {
            GamePlatform.NES
        } else null
        "zip" -> if (isArcadeRomSet(file)) GamePlatform.ARCADE else null
        else -> null
    }

    fun isKnownArcadeBios(fileName: String): Boolean =
        fileName.substringAfterLast('/').substringBeforeLast('.', fileName).lowercase() in
            setOf("pgm", "neogeo", "qsound", "cps2", "cps3", "ym2610", "ym2203", "ym2608")

    fun isArcadeRomSet(file: File): Boolean =
        !isKnownArcadeBios(file.name) && isValidZipArchive(file)

    fun isValidZipArchive(file: File): Boolean {
        if (!file.isFile || file.length() < 22L || file.length() > 1024L * 1024L * 1024L) return false
        return runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var count = 0
                var payload = false
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    count++
                    if (count > 10000) return@use false
                    if (!entry.isDirectory && entry.size != 0L) {
                        if (entry.name.startsWith("/") || entry.name.contains(92.toChar()) || entry.name.split('/').any { it == ".." }) return@use false
                        payload = true
                    }
                }
                payload
            }
        }.getOrDefault(false)
    }

    fun displayName(file: File): String {
        val key = file.nameWithoutExtension.lowercase()
        val known = mapOf(
            "orlegend" to "西游释厄传",
            "orlegende" to "西游释厄传（海外版）",
            "orlegendc" to "西游释厄传（中国版）",
            "orlegendca" to "西游释厄传（中国版）",
            "orlegend111c" to "西游释厄传（中国版）",
            "orlegend111t" to "西游释厄传（台湾版）",
            "orlegend105k" to "西游释厄传（韩国版）",
            "kov" to "三国战纪",
            "kovplus" to "三国战纪 Plus",
            "kov2" to "三国战纪 2",
            "dino" to "恐龙快打",
            "punisher" to "惩罚者",
            "captcomm" to "名将",
            "wof" to "圆桌骑士",
            "knights" to "圆桌骑士",
            "ffight" to "快打旋风",
            "cadash" to "卡达叙传说",
            "mslug" to "合金弹头",
            "mslug2" to "合金弹头 2",
            "mslug3" to "合金弹头 3"
        )
        val fallback = file.nameWithoutExtension
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return known[key] ?: fallback.takeUnless { NesGameCatalog.isUnreadable(it) }
            ?: "未识别街机游戏"
    }
}

internal fun normalizedGameFileName(name: String, isArcade: Boolean): String {
    val leaf = name.substringBefore('?').substringBefore('#')
        .substringAfterLast('/').substringAfterLast(92.toChar())
    val base = leaf.substringBeforeLast('.', leaf).trim()
        .ifBlank { (if (isArcade) "ARCADE_" else "FC_") + System.currentTimeMillis() }
    val safeBase = base.map { ch ->
        if (ch.code < 32 || ch.code in setOf(47, 92, 58, 42, 63, 34, 60, 62, 124)) '_' else ch
    }.joinToString("").take(100)
    return "$safeBase.${if (isArcade) "zip" else "nes"}"
}
