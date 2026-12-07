package com.leixiaoli.gamehall.core.engine

import android.content.Context
import android.view.Surface
import java.io.File

/** Keeps PlayerScreen's existing controls shared while selecting the core by ROM format. */
class GameEngineFacade(context: Context, game: File) {
    private val arcade = game.extension.equals("zip", true)
    private val nesEngine = NesEngine.get()
    private val arcadeEngine = ArcadeEngine(context.applicationContext)

    fun ensureLoaded(): Boolean = if (arcade) arcadeEngine.ensureLoaded() else nesEngine.ensureLoaded()
    fun loadRom(game: File, systemDir: String, saveDir: String, onFrame: () -> Unit): Boolean =
        if (arcade) arcadeEngine.loadRom(game, game.parentFile?.absolutePath ?: systemDir, saveDir, onFrame)
        else nesEngine.loadRom(game, systemDir, saveDir, onFrame)

    fun setSurface(surface: Surface?) { if (arcade) arcadeEngine.setSurface(surface) else nesEngine.setSurface(surface) }
    fun setPad1(bits: Int) { if (arcade) arcadeEngine.setPad1(bits) else nesEngine.setPad1(bits) }
    fun setTurboMask(mask: Int) { if (arcade) arcadeEngine.setTurboMask(mask) else nesEngine.setTurboMask(mask) }
    fun setTurboRate(rate: Int) { if (arcade) arcadeEngine.setTurboRate(rate) else nesEngine.setTurboRate(rate) }
    fun setPaused(value: Boolean) { if (arcade) arcadeEngine.setPaused(value) else nesEngine.setPaused(value) }
    fun setFastForward(value: Boolean) { if (arcade) arcadeEngine.setFastForward(value) else nesEngine.setFastForward(value) }
    fun setVideoFilter(filter: Int) { if (!arcade) nesEngine.setVideoFilter(filter) }
    fun setVideoLayout(mode: Int, zoom: Float, x: Float, y: Float) {
        if (!arcade) nesEngine.setVideoLayout(mode, zoom, x, y)
    }
    fun setCheat(index: Int, enabled: Boolean, code: String) { if (!arcade) nesEngine.setCheat(index, enabled, code) }
    fun resetCheats() { if (!arcade) nesEngine.resetCheats() }
    fun saveState(slot: Int, destination: File): Boolean =
        if (arcade) arcadeEngine.saveState(slot, destination) else nesEngine.saveState(slot, destination)
    fun loadState(slot: Int, source: File): Boolean =
        if (arcade) arcadeEngine.loadState(slot, source) else nesEngine.loadState(slot, source)
    fun reset(hard: Boolean = false) { if (arcade) arcadeEngine.reset() else nesEngine.reset(hard) }
    fun lastError(): String = if (arcade) arcadeEngine.lastError() else nesEngine.lastError()
    fun videoWidth(): Int = if (arcade) arcadeEngine.videoWidth() else nesEngine.videoWidth()
    fun videoHeight(): Int = if (arcade) arcadeEngine.videoHeight() else nesEngine.videoHeight()
    fun unload() { if (arcade) arcadeEngine.unload() else nesEngine.unload() }
    fun setRegion(region: Int) { if (!arcade) nesEngine.setRegion(region) }
    fun setSampleRate(rate: Int) { if (!arcade) nesEngine.setSampleRate(rate) }
}
