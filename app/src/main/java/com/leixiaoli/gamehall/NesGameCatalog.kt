package com.leixiaoli.gamehall

import android.content.Context
import java.io.File
import java.util.zip.CRC32
import org.json.JSONObject

data class NesGameIdentity(
    val crc32: String,
    val databaseName: String?,
    val displayName: String,
    val recognized: Boolean
)

object NesGameCatalog {
    private const val PREFS = "nes_game_names"
    @Volatile private var database: Map<String, String>? = null

    private fun loadDatabase(context: Context): Map<String, String> {
        database?.let { return it }
        synchronized(this) {
            database?.let { return it }
            val result = LinkedHashMap<String, String>()
            listOf("nes_no_intro_crc.json", "nes_crc.json").forEach { asset ->
                runCatching {
                    context.assets.open(asset).bufferedReader(Charsets.UTF_8).use { reader ->
                        val json = JSONObject(reader.readText())
                        val keys = json.keys()
                        while (keys.hasNext()) {
                            val crc = keys.next().lowercase()
                            if (!result.containsKey(crc)) result[crc] = json.optString(crc)
                        }
                    }
                }
            }
            database = result
            return result
        }
    }

    fun identify(context: Context, file: File): NesGameIdentity {
        val crc = CRC32()
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                crc.update(buffer, 0, count)
            }
        }
        val crcText = "%08x".format(crc.value)
        val database = loadDatabase(context)
        // No-Intro DAT entries commonly hash the cartridge payload without the 16-byte iNES header.
        // Also test the trainer-stripped payload used by ROMs carrying the iNES trainer flag.
        val header = runCatching { NesRomFormat.readPrefix(file, 16) }.getOrDefault(ByteArray(0))
        val payloadCrc = if (header.size >= 16 && header[0] == 0x4E.toByte() && header[1] == 0x45.toByte() &&
            header[2] == 0x53.toByte() && header[3] == 0x1A.toByte()) {
            "%08x".format(crc(file, 16))
        } else null
        val trainerPayloadCrc = if (payloadCrc != null && (header[6].toInt() and 0x04) != 0) {
            "%08x".format(crc(file, 528))
        } else null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val custom = prefs.getString("name_$crcText", null)?.trim().orEmpty()
        val databaseName = database[crcText] ?: payloadCrc?.let(database::get) ?: trainerPayloadCrc?.let(database::get)
        val detected = databaseName?.let(::toChineseTitle)
        val fallback = cleanFilename(file.nameWithoutExtension)
        val safeFallback = if (isUnreadable(fallback)) "未识别游戏" else fallback
        val display = custom.ifBlank { detected ?: safeFallback }
        return NesGameIdentity(crcText, databaseName, display, databaseName != null || custom.isNotBlank())
    }

    fun rename(context: Context, file: File, name: String): Boolean {
        val value = name.trim().take(60)
        if (value.isBlank()) return false
        val identity = identify(context, file)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("name_${identity.crc32}", value).apply()
        return true
    }

    fun sameRom(first: File, second: File): Boolean =
        runCatching { crc(first) == crc(second) }.getOrDefault(false)

    private fun crc(file: File, skipBytes: Int = 0): Long {
        val crc = CRC32()
        file.inputStream().buffered().use { input ->
            var remaining = skipBytes
            while (remaining > 0) {
                val skipped = input.skip(remaining.toLong()).toInt()
                if (skipped <= 0) break
                remaining -= skipped
            }
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                crc.update(buffer, 0, count)
            }
        }
        return crc.value
    }

    private fun cleanFilename(value: String): String =
        value.replace(Regex("(?i)^\\s*(FC|NES)[ _-]*"), "")
            .replace(Regex("[_]+"), " ").trim()

    private fun isUnreadable(value: String): Boolean {
        if (value.isBlank()) return true
        if (value.contains('\uFFFD')) return true
        if (value.matches(Regex("^[0-9\\s._-]+$"))) return true
        val letters = value.count { it.isLetterOrDigit() }
        val odd = value.count { it.code in 0x80..0x9F || it == '锟' || it == '烫' || it == '屯' }
        return letters == 0 || (value.length >= 4 && odd >= 2)
    }

    private fun toChineseTitle(source: String): String {
        val name = source.substringBefore(" (").trim()
        val lower = name.lowercase()
        val known = listOf(
            "battle city" to "坦克大战",
            "contra" to "魂斗罗",
            "super mario bros" to "超级马里奥兄弟",
            "mario bros" to "马里奥兄弟",
            "duck hunt" to "打鸭子",
            "excitebike" to "越野机车",
            "ninja gaiden" to "忍者龙剑传",
            "double dragon" to "双截龙",
            "adventure island" to "冒险岛",
            "tetris" to "俄罗斯方块",
            "pac-man" to "吃豆人",
            "pacman" to "吃豆人",
            "road fighter" to "公路赛车",
            "chip 'n dale" to "松鼠大作战",
            "chip n dale" to "松鼠大作战",
            "snow bros" to "雪人兄弟",
            "teenage mutant ninja turtles" to "忍者神龟",
            "tmnt" to "忍者神龟",
            "tiny toon" to "兔宝宝历险记",
            "mappy" to "淘金者",
            "balloon fight" to "气球大战",
            "ice climber" to "敲冰块",
            "circus charlie" to "马戏团",
            "donkey kong" to "大金刚",
            "popeye" to "大力水手",
            "galaga" to "小蜜蜂",
            "1942" to "1942",
            "arkanoid" to "打砖块",
            "lode runner" to "淘金者",
            "felix the cat" to "菲力猫"
        )
        return known.firstOrNull { lower.contains(it.first) }?.second ?: name.ifBlank { source }
    }
}
