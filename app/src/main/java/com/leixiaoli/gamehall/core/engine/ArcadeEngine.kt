package com.leixiaoli.gamehall.core.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.Surface
import com.leixiaoli.gamehall.core.jni.ArcadeNative
import com.leixiaoli.gamehall.DiagnosticLogger
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * MAME 2016 session. It is deliberately separate from NesEngine so the
 * existing FCEUmm runtime and its timing/input path remain untouched.
 */
class ArcadeEngine(private val context: Context) {
    private val running = AtomicBoolean(false)
    private val padBits = AtomicInteger(0)
    private val turboMask = AtomicInteger(0)
    private var thread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private val audioBuffer = ShortArray(8192)

    @Volatile private var paused = false
    @Volatile private var loaded = false
    @Volatile private var turboPeriodFrames = 6
    @Volatile private var fastForward = false
    @Volatile private var validationError = ""

    fun ensureLoaded(): Boolean = ArcadeNative.ensureLoaded()

    fun loadRom(rom: File, systemDir: String, saveDir: String, onFrame: () -> Unit): Boolean {
        validationError = ""
        DiagnosticLogger.record("ARCADE", "开始加载游戏：${rom.absolutePath}")
        if (!ensureLoaded()) {
            DiagnosticLogger.record("ARCADE_ERROR", "JNI 桥接库加载失败")
            validationError = "街机运行桥接库未能加载"
            return false
        }
        DiagnosticLogger.record("ARCADE", "JNI 桥接库已加载")
        if (!rom.isFile || !rom.extension.equals("zip", true)) {
            validationError = "所选文件不是有效的街机 ZIP ROM"
            DiagnosticLogger.record("ROM_ERROR", validationError + "；文件=${rom.absolutePath}")
            return false
        }
        unload()
        // Identify IGS PGM hardware by the MAME 0.174 driver ID (ROMset name), not its storage folder.
        val driver = rom.nameWithoutExtension.lowercase()
        val pgmDrivers = setOf("orlegend", "orlegende", "orlegendc", "orlegendca", "orlegend111c", "orlegend111t", "orlegend111k", "orlegend105k", "drgw2", "dw2v100x", "drgw2c", "drgw2j", "drgw2hk", "drgw3", "drgw3105", "drgw3103", "drgw3100", "dwex", "kov", "kov115", "kov100", "kovplus", "kovplusa", "kovsgqyz", "kovsgqyza", "kovsgqyzb", "kovsh", "kovsh103", "kovsh102", "kovsh101", "kovsh100", "kovqhsgs", "photoy2k", "photoy2k104", "photoy2k102", "py2k2", "pgm3in1", "killbld", "killbld104", "puzlstar", "olds103t", "olds", "olds100", "olds100a", "kov2", "kov2106", "kov2103", "kov2102", "kov2101", "kov2100", "kov2p", "kov2p204", "kov2p202", "ddp2", "ddp2101", "ddp2100", "ddp2hk", "ddp2101hk", "ddp2100hk", "ddp2k", "ddp2101k", "ddp2100k", "ddp2j", "ddp2101j", "ddp2100j", "ddp2t", "ddp2101t", "ddp2100t", "ddp2c", "ddp2101c", "ddp2100c", "dw2001", "dwpc", "puzzli2", "puzzli2s", "martmast", "martmastc", "martmastc102", "dmnfrnt", "dmnfrnta", "dmnfrntb", "dmnfrntpcb", "theglad", "theglad100", "theglad101", "thegladpcb", "oldsplus", "kovshp", "kovshpa", "kovytzy", "kovshxas", "kovlsqh", "kovlsqh2", "kovlsjb", "kovlsjba", "killbldp", "svg", "svgtw", "svgpcb", "happy6", "happy6101", "ket", "ket1", "keta", "ketb", "ketarr10", "ketarrf", "ketarr15", "ketarrs15", "ketarr151", "ketarrs151", "ketarr", "ketbl", "espgal", "espgalbl", "ddpdoj", "ddpdoja", "ddpdojb", "ddpdojblk", "ddpdojblka", "ddpdojblkbl")
        val platform = if (driver in pgmDrivers) "pgm" else "arcade"
        val platformDir = if (platform == "pgm") File(context.filesDir, "arcade_systems/pgm") else File(systemDir)
        if (!platformDir.exists() && !platformDir.mkdirs()) {
            validationError = "无法创建街机系统目录：" + platformDir.absolutePath
            DiagnosticLogger.record("ARCADE_PLATFORM_ERROR", validationError)
            return false
        }
        DiagnosticLogger.record("ARCADE_PLATFORM", "MAME 驱动=" + driver + "；硬件平台=" + platform + "；ROM目录=" + rom.parent + "；系统目录=" + platformDir.absolutePath)

        if (platform == "pgm") {
            DiagnosticLogger.record("BIOS_CHECK", "检查 PGM BIOS ZIP 可读性、完整性并部署；具体芯片匹配交由 MAME 核心核验")
            val sourceBios = File(rom.parentFile, "pgm.zip")
            val targetBios = File(platformDir, "pgm.zip")
            var biosEntryNames = emptyList<String>()
            val readableBios = runCatching {
                if (!sourceBios.isFile || sourceBios.length() < 1024L) return@runCatching false
                java.util.zip.ZipFile(sourceBios).use { zip ->
                    val entries = zip.entries()
                    val names = mutableListOf<String>()
                    val buffer = ByteArray(64 * 1024)
                    var totalUncompressed = 0L
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        names.add(entry.name)
                        zip.getInputStream(entry).use { input ->
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                totalUncompressed += count
                            }
                        }
                    }
                    biosEntryNames = names
                    names.isNotEmpty() && totalUncompressed > 0L
                }
            }.getOrDefault(false)
            DiagnosticLogger.record(
                "BIOS_CONTENT",
                "PGM BIOS ZIP条目（\u0024{biosEntryNames.size}个）：" +
                    biosEntryNames.joinToString("；").take(3500)
            )
            if (!readableBios) {
                validationError = "PGM BIOS ZIP 无法读取或为空；请检查文件是否为完整 ZIP。"
                DiagnosticLogger.record("BIOS_ERROR", validationError + "；来源=" + sourceBios.absolutePath)
                return false
            }
            val copied = runCatching {
                sourceBios.copyTo(targetBios, overwrite = true)
                java.util.zip.ZipFile(targetBios).use { zip ->
                    val entries = zip.entries()
                    var count = 0
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (input.read(buffer) != -1) { }
                        }
                        count++
                    }
                    count > 0
                }
            }.getOrDefault(false)
            if (!copied) {
                validationError = "PGM BIOS ZIP 复制到专用系统目录失败或完整性复核不通过"
                DiagnosticLogger.record("BIOS_ERROR", validationError + "；目标=" + targetBios.absolutePath)
                return false
            }
            DiagnosticLogger.record(
                "BIOS_OK",
                "PGM BIOS ZIP 已通过读取/完整性检查并部署到 " + targetBios.absolutePath +
                    "；芯片名称与 ROM CRC 将由 MAME 核心按实际 ROMset 继续核验"
            )
        }
        // The MAME core is packaged as an APK asset, not a JNI library.
        // Modern Android may keep JNI libraries unextracted inside the APK, so
        // dlopen() cannot reliably use nativeLibraryDir for a separately loaded core.
        val coreDir = File(context.filesDir, "cores")
        val core = File(coreDir, "libmame2016_libretro_android.so")
        if (!core.isFile || core.length() < 1024L * 1024L) {
            validationError = try {
                coreDir.mkdirs()
                val temp = File(coreDir, "mame2016.tmp")
                context.assets.open("cores/libmame2016_libretro_android.so").use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                if (!temp.isFile || temp.length() < 1024L * 1024L) {
                    temp.delete()
                    throw IllegalStateException("APK 内的 MAME 核心文件大小异常")
                }
                if (core.exists()) core.delete()
                if (!temp.renameTo(core)) {
                    temp.copyTo(core, overwrite = true)
                    temp.delete()
                }
                ""
            } catch (e: Exception) {
                "APK 中缺少 MAME 2016 核心文件，或复制失败：" + (e.message ?: "未知错误")
            }
            if (validationError.isNotEmpty()) {
                DiagnosticLogger.record("CORE_ASSET_ERROR", validationError)
                return false
            }
        }
        DiagnosticLogger.markNativeStage("即将 dlopen MAME 核心；core=${core.absolutePath}")
        ArcadeNative.setDiagnosticPath(DiagnosticLogger.nativeStagePath())
        DiagnosticLogger.markNativeStage("即将执行 retro_init / retro_load_game")
        if (!ArcadeNative.loadCore(core.absolutePath, rom.absolutePath, platformDir.absolutePath, saveDir)) {
            validationError = ArcadeNative.lastError()
            DiagnosticLogger.record("ARCADE_ERROR", "原生核心加载失败：${validationError}")
            return false
        }
        DiagnosticLogger.markNativeStage("retro_load_game 成功；准备初始化音频与游戏循环")
        loaded = true
        paused = false
        padBits.set(0)
        turboMask.set(0)
        DiagnosticLogger.record("ARCADE", "核心加载成功；分辨率=${ArcadeNative.videoWidth()}x${ArcadeNative.videoHeight()}；采样率=${ArcadeNative.audioSampleRate()}")
        startAudio(ArcadeNative.audioSampleRate().takeIf { it in 8000..192000 } ?: 48000)
        running.set(true)
        thread = thread(name = "mame2016-loop", isDaemon = true) {
            var frameCounter = 0L
            while (running.get()) {
                if (paused) {
                    Thread.sleep(16)
                    continue
                }
                val start = System.nanoTime()
                val raw = padBits.get()
                val mask = turboMask.get()
                val period = turboPeriodFrames.coerceAtLeast(2)
                val framePad = if (mask != 0 && frameCounter % period >= period / 2) raw and mask.inv() else raw
                ArcadeNative.setPad1(framePad)
                if (frameCounter == 0L) DiagnosticLogger.markNativeStage("开始执行首帧 retro_run")
                ArcadeNative.runFrame()
                if (frameCounter == 0L) DiagnosticLogger.markNativeStage("首帧 retro_run 已返回；进入稳定运行")
                frameCounter++
                if (frameCounter % 60L == 0L) DiagnosticLogger.markNativeStage("第 $frameCounter 帧已返回；准备读取音频")
                val count = ArcadeNative.readAudio(audioBuffer)
                if (frameCounter % 60L == 0L) DiagnosticLogger.markNativeStage("第 $frameCounter 帧音频读取完成；样本帧数=$count")
                if (count > 0) audioTrack?.write(audioBuffer, 0, count * 2, AudioTrack.WRITE_NON_BLOCKING)
                if (frameCounter % 60L == 0L) DiagnosticLogger.markNativeStage("第 $frameCounter 帧音频输出完成；准备更新画面回调")
                onFrame()
                if (frameCounter % 60L == 0L) DiagnosticLogger.markNativeStage("第 $frameCounter 帧全部处理完成")
                val target = if (fastForward) 1_000_000L else 1_000_000_000L / 60
                val remaining = target - (System.nanoTime() - start)
                if (remaining > 0) Thread.sleep(remaining / 1_000_000L, (remaining % 1_000_000L).toInt())
            }
        }
        DiagnosticLogger.record("ARCADE", "街机游戏循环已启动")
        return true
    }

    private fun startAudio(rate: Int) {
        stopAudio()
        runCatching {
            val size = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(4096)
            audioTrack = AudioTrack(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                size, AudioTrack.MODE_STREAM, AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
            ).also { it.play() }
        }.onFailure { DiagnosticLogger.record("AUDIO_ERROR", "初始化街机音频失败", it) }
    }

    private fun stopAudio() {
        audioTrack?.let { runCatching { it.stop() }; runCatching { it.release() } }
        audioTrack = null
    }

    fun setSurface(surface: Surface?) { if (loaded) ArcadeNative.setSurface(surface) }
    fun setPad1(bits: Int) { padBits.set(bits) }
    fun setTurboMask(mask: Int) { turboMask.set(mask and 0x03) }
    fun setTurboRate(hz: Int) { turboPeriodFrames = (60 / hz.coerceIn(5, 30)).coerceAtLeast(2) }
    fun setPaused(value: Boolean) { paused = value }
    fun setFastForward(value: Boolean) { fastForward = value }
    fun reset() { if (loaded) ArcadeNative.reset() }
    fun videoWidth(): Int = if (loaded) ArcadeNative.videoWidth() else 640
    fun videoHeight(): Int = if (loaded) ArcadeNative.videoHeight() else 480
    fun lastError(): String = validationError.ifBlank { ArcadeNative.lastError() }

    fun saveState(slot: Int, destination: File): Boolean {
        if (!loaded) return false
        destination.parentFile?.mkdirs()
        return ArcadeNative.saveState(destination.absolutePath)
    }

    fun loadState(slot: Int, source: File): Boolean = loaded && source.isFile && ArcadeNative.loadState(source.absolutePath)

    fun unload() {
        DiagnosticLogger.record("ARCADE", "卸载街机引擎；loaded=$loaded running=${running.get()}")
        padBits.set(0)
        turboMask.set(0)
        paused = false
        if (running.getAndSet(false)) {
            thread?.let { it.interrupt(); runCatching { it.join(500) } }
            thread = null
        }
        stopAudio()
        if (loaded) {
            ArcadeNative.setSurface(null)
            ArcadeNative.unload()
        }
        loaded = false
    }
}
