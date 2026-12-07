package com.leixiaoli.gamehall.core.jni

import android.view.Surface
import com.leixiaoli.gamehall.DiagnosticLogger

/** JNI facade for the separately loaded MAME 2016 libretro core. */
object ArcadeNative {
    @Volatile private var loaded = false

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return runCatching {
            System.loadLibrary("arcadebridge")
            loaded = true
            true
        }.onFailure { DiagnosticLogger.record("JNI_ERROR", "加载 arcadebridge 失败", it) }.getOrDefault(false)
    }

    external fun setDiagnosticPath(path: String)
    external fun loadCore(corePath: String, romPath: String, systemDir: String, saveDir: String): Boolean
    external fun unload()
    external fun runFrame()
    external fun reset()
    external fun setPad1(bits: Int)
    external fun readAudio(out: ShortArray): Int
    external fun audioSampleRate(): Int
    external fun setSurface(surface: Surface?)
    external fun saveState(path: String): Boolean
    external fun loadState(path: String): Boolean
    external fun videoWidth(): Int
    external fun videoHeight(): Int
    external fun lastError(): String
}
