package com.leixiaoli.gamehall

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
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
 * 注意：targetSdk 37 默认强制 edge-to-edge，内容会铺到状态栏下面，
 * 导致文字盖住通知栏、按钮点不到。所以根布局必须自己处理 system bars 的 inset。
 */
class ArcadeTestActivity : Activity() {
    private var engine: ArcadeEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticLogger.initialize(applicationContext)
        val arcade = ArcadeEngine(this)
        engine = arcade

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
                insets
            }
        }
        root.requestApplyInsets()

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
        root.addView(
            surface,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val status = TextView(this)
        status.setTextColor(Color.WHITE)
        status.textSize = 12f
        status.text = "正在启动街机核心"
        status.setPadding(24, 24, 24, 96)
        root.addView(
            status,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        )

        val toLibrary = Button(this)
        toLibrary.text = "进入游戏厅"
        toLibrary.textSize = 12f
        toLibrary.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        root.addView(
            toLibrary,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        )

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.HORIZONTAL
        panel.setBackgroundColor(0x66000000)

        val pad = intArrayOf(0)
        val labels = arrayOf("上", "下", "左", "右", "投币", "START", "打", "跳")
        // 位定义与 core/jni/arcade_bridge.cpp 的 input_state 一致
        val bits = intArrayOf(0x10, 0x20, 0x40, 0x80, 0x04, 0x08, 0x02, 0x01)
        for (index in labels.indices) {
            val bit = bits[index]
            val button = Button(this)
            button.text = labels[index]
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
        root.addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        setContentView(root)

        val zips = scanZips()
        val rom = zips.firstOrNull { it.name.equals("orlegend.zip", true) }
        if (rom == null) {
            val builder = StringBuilder()
            builder.append("没找到 orlegend.zip，应用目录里共 ").append(zips.size).append(" 个压缩包。")
            builder.append("\n先点右上角「进入游戏厅」导入 orlegend.zip（最好连 pgm.zip 一起），")
            builder.append("导完再回来点这个图标。")
            var shown = 0
            for (zip in zips) {
                if (shown >= 14) {
                    break
                }
                builder.append("\n").append(shortPath(zip))
                shown++
            }
            status.textSize = 11f
            status.text = builder.toString()
            return
        }

        status.text = "ROM：" + shortPath(rom)

        val ok = arcade.loadRom(
            rom,
            rom.parentFile?.absolutePath ?: filesDir.absolutePath,
            File(filesDir, "saves").apply { mkdirs() }.absolutePath
        ) { }
        if (ok) {
            status.text = "最小界面运行中（无 Compose）：" + arcade.videoWidth() + "x" + arcade.videoHeight()
        } else {
            status.text = "核心启动失败：" + arcade.lastError()
            Toast.makeText(this, arcade.lastError(), Toast.LENGTH_LONG).show()
        }
    }

    private fun scanZips(): List<File> {
        val found = mutableListOf<File>()
        val roots = mutableListOf<File?>()
        roots.add(filesDir)
        roots.add(getExternalFilesDir(null))
        for (top in roots) {
            if (top == null || !top.isDirectory) {
                continue
            }
            for (file in top.walkTopDown()) {
                if (found.size >= 60) {
                    break
                }
                if (file.isFile && file.name.lowercase().endsWith(".zip")) {
                    found.add(file)
                }
            }
        }
        return found
    }

    private fun shortPath(file: File): String {
        val base = filesDir.absolutePath
        val path = file.absolutePath
        return if (path.startsWith(base)) path.substring(base.length) else path
    }

    override fun onDestroy() {
        runCatching { engine?.unload() }
        engine = null
        super.onDestroy()
    }
}
