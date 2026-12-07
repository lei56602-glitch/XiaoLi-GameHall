package com.leixiaoli.gamehall

import android.content.Context
import java.io.File
import java.util.zip.CRC32
import org.json.JSONObject

data class NesGameIdentity(
    val crc32: String,
    val databaseName: String?,
    val displayName: String,
    val recognized: Boolean,
    val manuallyNamed: Boolean = false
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
        return NesGameIdentity(crcText, databaseName, display, databaseName != null, custom.isNotBlank())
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

    internal fun cleanFilename(value: String): String =
        value.replace(Regex("(?i)^\\s*(FC|NES)[ _-]*"), "")
            .replace(Regex("^\\s*\\d+\\s*[-_.、)]*\\s*"), "")
            .replace(Regex("[_]+"), " ").trim()

    internal fun isUnreadable(value: String): Boolean {
        if (value.isBlank()) return true
        if (value.contains('\uFFFD')) return true
        if (value.contains("锟斤拷") || value.contains("烫烫烫")) return true
        if (value.matches(Regex("^[0-9\\s._-]+$"))) return true
        val letters = value.count { it.isLetterOrDigit() }
        val odd = value.count { it.code in 0x80..0x9F || it == '锟' || it == '烫' || it == '屯' }
        val mojibakeMarkers = listOf("鐢", "鏂", "绔", "鍚", "浣", "鎴", "瀹", "閿", "鍒", "绋", "鏃", "鐩", "鍗", "鍙", "缁", "鍦")
        val mojibakeCount = mojibakeMarkers.count(value::contains)
        return letters == 0 || (value.length >= 4 && odd >= 2) || mojibakeCount >= 2
    }

    internal fun toChineseTitle(source: String): String {
        val name = source.substringBefore(" (").trim()
        val lower = name.lowercase()
        val known = listOf(
            "super mario bros. 3" to "超级马里奥兄弟3",
            "super mario bros 3" to "超级马里奥兄弟3",
            "double dragon ii" to "双截龙2",
            "ninja gaiden ii" to "忍者龙剑传2",
            "teenage mutant ninja turtles ii" to "忍者神龟2",
            "tmnt ii" to "忍者神龟2",
            "mega man 4" to "洛克人4",
            "mega man 5" to "洛克人5",
            "mega man 6" to "洛克人6",
            "castlevania ii" to "恶魔城2",
            "punch-out" to "拳无虚发",
            "super c" to "超级魂斗罗",
            "pro wrestling" to "职业摔角",
            "tecmo bowl" to "特库摩世界杯橄榄球",
            "baseball stars" to "棒球明星",
            "super mario bros. 2" to "超级马里奥兄弟2",
            "super mario bros 2" to "超级马里奥兄弟2",
            "castlevania iii" to "恶魔城3",
            "mega man 2" to "洛克人2",
            "mega man 3" to "洛克人3",
            "contra force" to "魂斗罗力量",
            "river city ransom" to "热血物语",
            "mighty final fight" to "热血格斗传说",
            "teenage mutant ninja turtles" to "忍者神龟",
            "shadow of the ninja" to "忍者龙牙",
            "life force" to "沙罗曼蛇",
            "solomon's key" to "所罗门之钥",
            "the legend of zelda" to "塞尔达传说",
            "zelda ii" to "林克的冒险",
            "kid icarus" to "光神话",
            "ghosts 'n goblins" to "魔界村",
            "ghosts n goblins" to "魔界村",
            "milon's secret castle" to "米隆的城堡",
            "little nemo" to "小尼莫",
            "the goonies" to "七宝奇谋",
            "city connection" to "城市连接",
            "wrecking crew" to "拆屋工",
            "blaster master" to "超惑星战记",
            "star soldier" to "星际战士",
            "star force" to "星际力量",
            "twinbee" to "兵蜂",
            "power blade" to "特救指令",
            "journey to silius" to "暗夜骑士",
            "darkwing duck" to "狡猾飞天德",
            "bucky o'hare" to "巴基·奥黑尔",
            "little samson" to "小小萨姆森",
            "super dodge ball" to "热血高校躲避球",
            "nintendo world cup" to "热血足球",
            "bionic commando" to "赤影战士",
            "captain tsubasa" to "天使之翼",
            "strider" to "出击飞龙",
            "renegade" to "热血硬派",
            "battle city" to "坦克大战",
            "super contra" to "超级魂斗罗",
            "contra" to "魂斗罗",
            "super mario bros" to "超级马里奥兄弟",
            "mario bros" to "马里奥兄弟",
            "duck hunt" to "打鸭子",
            "dr. mario" to "马里奥医生",
            "kirby's adventure" to "星之卡比",
            "castlevania" to "恶魔城",
            "mega man" to "洛克人",
            "rockman" to "洛克人",
            "metroid" to "银河战士",
            "gradius" to "宇宙巡航机",
            "bomberman" to "炸弹人",
            "battletoads" to "忍者蛙",
            "jackal" to "赤色要塞",
            "rush'n attack" to "绿色兵团",
            "ikari warriors" to "怒",
            "top gun" to "壮志凌云",
            "final fantasy" to "最终幻想",
            "dragon quest" to "勇者斗恶龙",
            "solstice" to "日蚀",
            "bucky o'hare" to "巴基·奥黑尔",
            "tiny toon adventures" to "兔宝宝历险记",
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
            "mappy" to "猫捉老鼠",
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
