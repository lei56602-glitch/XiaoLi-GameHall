package com.leixiaoli.gamehall.core.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import android.view.Surface
import com.leixiaoli.gamehall.core.jni.NesNative
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * High-level façade around [NesNative]. Owns the emulation thread, the
 * AudioTrack for sound, and optional hardware-accelerated surface rendering.
 *
 * Lifecycle:
 *  - [ensureLoaded] loads the native library (call once at app startup).
 *  - [loadRom] boots a native session and starts the emulation thread.
 *  - [setSurface] attaches a Surface for direct ANativeWindow blitting.
 *  - [unload] / [shutdown] stop the thread and release audio.
 *  - [setPad1] pushes controller state to the core for the next frame.
 *
 * When a Surface is attached via [setSurface], the native core blits each
 * frame directly to the surface buffer (hardware-accelerated path). The
 * Kotlin-side frame buffer copy is skipped entirely, giving smooth 60fps.
 */
class NesEngine private constructor() {

    val frameBuffer = IntArray(256 * 240)

    private val running = AtomicBoolean(false)
    private val padBits = java.util.concurrent.atomic.AtomicInteger(0)
    private val turboMask = java.util.concurrent.atomic.AtomicInteger(0)
    private val turboPeriodFrames = java.util.concurrent.atomic.AtomicInteger(6)
    private var thread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private val audioBuf = ShortArray(8192) // pulled per frame, ~93ms @44.1k stereo

    @Volatile var isLoaded = false
        private set

    @Volatile private var _fastForward = false
    @Volatile private var hasSurface = false
    @Volatile private var _paused = false

    fun ensureLoaded(): Boolean = NesNative.ensureLoaded()

    /**
     * Load a ROM and start the emulation thread.
     * @param rom the .nes ROM file
     * @param systemDir directory for FDS BIOS etc. (app files dir)
     * @param saveDir directory for SRAM / save states
     * @param onFrame called on the emulation thread after each produced frame
     * @return true if the ROM loaded and emulation started
     */
    fun loadRom(
        rom: File,
        systemDir: String,
        saveDir: String,
        onFrame: () -> Unit
    ): Boolean {
        if (!ensureLoaded()) return false

        // Stop any existing emulation thread first.
        _paused = false
        padBits.set(0)
        turboMask.set(0)
        if (!stop()) return false

        NesNative.setPaths(systemDir, saveDir)

        if (!NesNative.loadRom(rom.absolutePath)) {
            return false
        }
        isLoaded = true

        // Apply current fast-forward state
        NesNative.setFastForward(_fastForward)

        // Set up AudioTrack at the core's native sample rate.
        startAudio(NesNative.audioSampleRate().takeIf { it > 0 } ?: 44100)

        val coreFrameRate = NesNative.frameRate().takeIf { it in 40.0..70.0 } ?: 60.0988
        val framePeriodNs = (1_000_000_000.0 / coreFrameRate).toLong()
        running.set(true)
        thread = thread(name = "nescore-loop", isDaemon = true) {
            var frameCounter = 0
            var nextFrameNs = System.nanoTime()
            while (running.get()) {
                if (_paused) {
                    // Paused: drain audio to prevent buffer overflow, but don't step the core
                    val n = NesNative.readAudio(audioBuf)
                    if (n > 0) {
                        audioTrack?.write(audioBuf, 0, n * 2, AudioTrack.WRITE_NON_BLOCKING)
                    }
                    try { Thread.sleep(16) } catch (_: InterruptedException) { break }
                    continue
                }

                val rawPad = padBits.get()
                val activeTurboMask = turboMask.get()
                val turboPeriod = turboPeriodFrames.get().coerceAtLeast(2)
                val framePad = if (activeTurboMask != 0 && frameCounter % turboPeriod >= turboPeriod / 2) {
                    rawPad and activeTurboMask.inv()
                } else rawPad
                NesNative.setPad1(framePad)
                NesNative.runFrame()
                frameCounter++

                // Only copy the frame buffer to Kotlin if we DON'T have a
                // hardware-accelerated surface (the native code already blitted
                // the frame directly to the ANativeWindow when a surface is set).
                if (!hasSurface) {
                    NesNative.getFrameBuffer(frameBuffer)
                }

                // Pull and play audio
                val n = NesNative.readAudio(audioBuf)
                if (n > 0) {
                    audioTrack?.write(audioBuf, 0, n * 2, AudioTrack.WRITE_NON_BLOCKING)
                }

                onFrame()

                // Pace against the exact timing reported by FCEUmm (NTSC ~60.1,
                // PAL ~50.0). EGL swap interval is disabled so presentation cannot
                // block the emulation thread at an incompatible TV refresh rate.
                if (_fastForward) {
                    try { Thread.sleep(1) } catch (_: InterruptedException) { break }
                } else {
                    nextFrameNs += framePeriodNs
                    val now = System.nanoTime()
                    val remaining = nextFrameNs - now
                    if (remaining > 0L) {
                        try {
                            Thread.sleep(remaining / 1_000_000L, (remaining % 1_000_000L).toInt())
                        } catch (_: InterruptedException) { break }
                    } else if (-remaining > framePeriodNs * 2L) {
                        // Do not enter a catch-up spiral after a long frame or resume.
                        nextFrameNs = now
                    }
                }
            }
        }
        return true
    }

    /**
     * Attach a [Surface] for hardware-accelerated direct rendering.
     * The native core will blit each frame directly to the surface via
     * ANativeWindow, bypassing the JNI frame buffer copy entirely.
     * Pass null to detach (e.g. when the SurfaceView is destroyed).
     */
    fun setSurface(surface: Surface?) {
        hasSurface = surface != null
        NesNative.setSurface(surface)
    }

    /**
     * Set a core option (e.g. NTSC filter, aspect ratio, palette).
     * The change takes effect on the next frame.
     */
    fun setCoreOption(key: String, value: String) {
        NesNative.setCoreOption(key, value)
    }

    /** Current video width from the core (e.g. 256, or 302 with NTSC filter). */
    fun videoWidth(): Int = if (isLoaded) NesNative.videoWidth() else 256

    /** Current video height from the core (e.g. 240). */
    fun videoHeight(): Int = if (isLoaded) NesNative.videoHeight() else 240

    /**
     * Set the frontend video post-processing filter.
     *   0 = none, 1 = scanline, 2 = crt, 3 = dot, 4 = xbr,
     *   5 = hq2x, 6 = hq4x, 7 = xbr+dot
     */
    fun setVideoFilter(filter: Int) = NesNative.setVideoFilter(filter)
    fun setVideoLayout(mode: Int, zoom: Float, offsetX: Float, offsetY: Float) = NesNative.setVideoLayout(mode, zoom, offsetX, offsetY)
    fun setCheat(index: Int, enabled: Boolean, code: String) = NesNative.setCheat(index, enabled, code)
    fun resetCheats() = NesNative.resetCheats()

    fun setFastForward(on: Boolean) {
        _fastForward = on
        if (isLoaded) NesNative.setFastForward(on)
    }

    /**
     * Pause or resume emulation. When paused, the emulation thread stays alive
     * but doesn't call runFrame(), so the game freezes while the UI remains responsive.
     */
    fun setPaused(paused: Boolean) {
        _paused = paused
    }

    private fun startAudio(sampleRate: Int) {
        stopAudio()
        try {
            val bufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            val track = builder.build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                // 以前这里静默失败，结果是“游戏能玩但一点声都没有”，很难查。
                Log.e("NesEngine", "AudioTrack 初始化失败，state=${track.state}")
                track.release()
                audioTrack = null
                return
            }
            audioTrack = track
            track.play()
        } catch (e: Exception) {
            // 音频仍然不致命，但必须留下日志，不能吞掉
            Log.e("NesEngine", "AudioTrack 创建失败，本局将没有声音", e)
            audioTrack = null
        }
    }

    private fun stopAudio() {
        audioTrack?.let {
            try { it.stop() } catch (_: Exception) {}
            try { it.release() } catch (_: Exception) {}
        }
        audioTrack = null
    }

    fun reset(hard: Boolean = false) = NesNative.reset(hard)

    fun unload() {
        padBits.set(0)
        turboMask.set(0)
        NesNative.setPad1(0)
        if (!stop()) return
        stopAudio()
        setSurface(null)
        if (isLoaded) {
            NesNative.unload()
            isLoaded = false
        }
    }

    fun shutdown() = unload()

    fun setPad1(bits: Int) { padBits.set(bits) }
    fun setTurboMask(mask: Int) { turboMask.set(mask and 0x03) }
    fun setTurboRate(hz: Int) { turboPeriodFrames.set((60 / hz.coerceIn(5, 30)).coerceAtLeast(2)) }
    fun setRegion(region: Int) = NesNative.setRegion(region)
    fun setSampleRate(rate: Int) = NesNative.setSampleRate(rate)
    fun saveState(slot: Int, dst: File) = NesNative.saveState(slot, dst.absolutePath)
    fun loadState(slot: Int, src: File) = NesNative.loadState(slot, src.absolutePath)
    fun lastError(): String = NesNative.lastError()

    /**
     * 停止模拟线程。返回 true 表示线程确实已经退出 —— 只有这时才可以安全地
     * 调用 retro_unload_game()/retro_deinit()，否则会和仍在执行的 retro_run 并发。
     */
    private fun stop(): Boolean {
        val t = thread
        if (!running.getAndSet(false)) {
            thread = null
            return t?.isAlive != true
        }
        t?.interrupt()
        if (t != null) {
            try { t.join(2_000) } catch (_: InterruptedException) {}
        }
        thread = null
        if (t?.isAlive == true) {
            Log.e("NesEngine", "模拟线程 2 秒内没有退出，跳过释放核心以避免 use-after-free")
            return false
        }
        return true
    }

    companion object {
        @Volatile private var instance: NesEngine? = null
        fun get(): NesEngine = instance ?: synchronized(this) {
            instance ?: NesEngine().also { instance = it }
        }
        fun ensureLoaded() = get().ensureLoaded()
    }
}
