package com.leixiaoli.gamehall

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.leixiaoli.gamehall.core.engine.ArcadeEngine
import java.io.File

/**
 * 街机最小界面诊断页：完全不用 Compose，只有一个 SurfaceView 和一排系统原生按钮。
 *
 * 目的：把“闪退”拆成两个变量——
 *   1) 这个页面能稳定跑游戏  -> 问题在原来那套 Compose 界面；
 *   2) 这个页面也 0.3 秒内闪退 -> 问题在 MAME 核心/系统运行时，跟界面无关。
 *
 * 按钮位置和原来的街机手感无关，只保证能投币、能按 START、能按 A/B。
 */
class ArcadeTestActivity : Activity() {
    private var engine: ArcadeEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticLogger.initialize(applicationContext)
        val arcade = ArcadeEngine(this)
        engine = arcade

        val rom = File(filesDir, "games/ARCADE/orlegend.zip")

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        val surface = SurfaceView(this)
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                arcade.setSurface(holder.surface)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                arcade.setSurface(holder.surface)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                arcade.setSurface(null)
            }
        })
        root.addView(surface, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        @Suppress("UNUSED_VARIABLE")
        val status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            text = "正在启动街机核心…"
            setPadding(24, 24, 24, 24)
        }
        root.addView(
            status,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
        )

        val pad = intArrayOf(0)
        fun key(label: String, bit: Int) {
            val button = Button(this)
            button.text = label
            button.textSize = 12f
            button.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pad[0] = pad[0] or bit
                        arcade.setPad1(pad[0])
                        view.isPressed = true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        pad[0] = pad[0] and bit.inv()
                        arcade.setPad1(pad[0])
                        view.isPressed = false
                    }
                }
                true
            }
            panel.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.HORIZONTAL
        panel.setBackgroundColor(0x66000000)
        // 位定义与 core/jni/arcade_bridge.cpp 的 input_state 一致
        key("上", 0x10)
        key("下", 0x20)
        key("左", 0x40)
        key("右", 0x80)
        key("投币", 0x04)
        key("START", 0x08)
        key("打", 0x02)
        key("跳", 0x01)
        val panelParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        root.addView(panel, panelParams)

        setContentView(root)

        if (!rom.isFile) {
            status.text = "找不到 ROM：" + rom.absolutePath
            return
        }

        val ok = arcade.loadRom(rom, File(filesDir, "games/ARCADE").absolutePath, File(filesDir, "saves").apply { mkdirs() }.absolutePath) { }
        status.text = if (ok) {
            "最小界面运行中（无 Compose）：“ + arcade.videoWidth() + “x” + arcade.videoHeight()
        } else {
            "核心启动失败：" + arcade.lastError()
        }
        if (!ok) {
            Toast.makeText(this, arcade.lastError(), Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        runCatching { engine?.unload() }
        engine = null
        super.onDestroy()
    }
}
