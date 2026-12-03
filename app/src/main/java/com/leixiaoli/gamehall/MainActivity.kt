package com.leixiaoli.gamehall

import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.leixiaoli.gamehall.core.engine.NesEngine
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF10131B)) {
                    GameHallApp(
                        onGameModeChanged = { playing ->
                            requestedOrientation = if (playing) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            window.decorView.systemUiVisibility = if (playing) {
                                (android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                                    or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                    or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                    or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                            } else 0
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GameHallApp(onGameModeChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val directory = remember { File(context.filesDir, "games/FC").apply { mkdirs() } }
    val games = remember {
        mutableStateListOf<File>().apply {
            addAll(directory.listFiles()?.filter { it.isFile && it.extension.equals("nes", true) } ?: emptyList())
        }
    }
    var currentGame by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf("导入你自己合法取得的 .nes 游戏文件") }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val name = queryName(context, uri) ?: "FC_${System.currentTimeMillis()}.nes"
                if (!name.endsWith(".nes", true)) {
                    message = "格式不支持，请选择 .nes 文件"
                } else {
                    val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val target = uniqueFile(directory, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("无法读取文件")
                    val valid = target.inputStream().use {
                        val header = ByteArray(4)
                        it.read(header) == 4 && header.contentEquals(byteArrayOf(0x4E, 0x45, 0x53, 0x1A))
                    }
                    if (!valid) {
                        target.delete()
                        error("文件头不正确，不是标准 iNES/NES 2.0 文件")
                    }
                    games.add(target)
                    message = "导入成功：${target.name}"
                }
            } catch (e: Exception) {
                message = "导入失败：${e.localizedMessage ?: "未知错误"}"
            }
        }
    }

    BackHandler(enabled = currentGame != null) { currentGame = null }
    LaunchedEffect(currentGame) { onGameModeChanged(currentGame != null) }

    if (currentGame == null) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("小李游戏厅", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("FC / NES 模拟器", color = Color(0xFF9CA8BA), fontSize = 14.sp)
            Spacer(Modifier.height(26.dp))
            Button(
                onClick = { importer.launch(arrayOf("*/*")) },
                Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2878E8))
            ) { Text("＋  导入游戏文件（.nes）", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(10.dp))
            Text(message, color = Color(0xFF9CA8BA), fontSize = 12.sp)
            Spacer(Modifier.height(24.dp))
            Text("已导入游戏（${games.size}）", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            if (games.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("还没有游戏文件\n点击上方按钮，从手机中导入 .nes 文件", color = Color(0xFF778397))
                }
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    games.forEach { game ->
                        Row(
                            Modifier.fillMaxWidth().background(Color(0xFF1C2330), RoundedCornerShape(12.dp))
                                .clickable { currentGame = game }.padding(horizontal = 15.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("FC", color = Color(0xFF68A7FF), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(13.dp))
                            Text(game.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                            Text("运行", color = Color(0xFF68A7FF), fontSize = 13.sp)
                        }
                    }
                }
            }
            Text("游戏文件保存在本机，不会上传。", color = Color(0xFF647187), fontSize = 11.sp)
        }
    } else {
        PlayerScreen(game = currentGame!!, onExit = { currentGame = null })
    }
}

private fun queryName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

private fun uniqueFile(dir: File, name: String): File {
    val base = name.substringBeforeLast('.', name)
    val ext = name.substringAfterLast('.', "nes")
    var file = File(dir, name)
    var i = 2
    while (file.exists()) file = File(dir, "$base ($i).$ext").also { i++ }
    return file
}

private const val A = 1
private const val B = 2
private const val SELECT = 4
private const val START = 8
private const val UP = 16
private const val DOWN = 32
private const val LEFT = 64
private const val RIGHT = 128

@Composable
private fun PlayerScreen(game: File, onExit: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { NesEngine.get() }
    val pressed = remember { mutableStateMapOf<String, Boolean>() }
    val bits = remember { AtomicInteger(0) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun update(key: String, down: Boolean, mask: Int) {
        pressed[key] = down
        var value = 0
        if (pressed["A"] == true || pressed["X"] == true) value = value or A
        if (pressed["B"] == true || pressed["Y"] == true) value = value or B
        if (pressed["SELECT"] == true) value = value or SELECT
        if (pressed["START"] == true) value = value or START
        if (pressed["UP"] == true) value = value or UP
        if (pressed["DOWN"] == true) value = value or DOWN
        if (pressed["LEFT"] == true) value = value or LEFT
        if (pressed["RIGHT"] == true) value = value or RIGHT
        bits.set(value)
        engine.setPad1(value)
    }

    LaunchedEffect(game) {
        error = null
        loaded = false
        val ok = engine.loadRom(game, context.filesDir.absolutePath, File(context.filesDir, "saves").apply { mkdirs() }.absolutePath) { }
        if (ok) loaded = true else error = engine.lastError().ifBlank { "游戏加载失败" }
    }
    DisposableEffect(Unit) {
        onDispose { engine.unload() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (loaded) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) { engine.setSurface(holder.surface) }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                engine.setSurface(holder.surface)
                            }
                            override fun surfaceDestroyed(holder: SurfaceHolder) { engine.setSurface(null) }
                        })
                    }
                }
            )
            DPad(
                Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
                onDirection = { name, down -> update(name, down, 0) }
            )
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 25.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    HoldButton("X", Color(0xCC347BCB)) { down -> update("X", down, A) }
                    HoldButton("Y", Color(0xCCB64A4A)) { down -> update("Y", down, B) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    HoldButton("B", Color(0xCC299C78)) { down -> update("B", down, B) }
                    HoldButton("A", Color(0xCC347BCB)) { down -> update("A", down, A) }
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HoldButton("SELECT", Color(0x885B6574), small = true) { down -> update("SELECT", down, SELECT) }
                HoldButton("START", Color(0x885B6574), small = true) { down -> update("START", down, START) }
            }
        } else {
            Text(error ?: "正在启动 FC 模拟核心…", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        Text("退出", color = Color(0xCCFFFFFF), fontSize = 13.sp,
            modifier = Modifier.align(Alignment.TopEnd).padding(14.dp).clickable { onExit() })
    }
}

@Composable
private fun DPad(modifier: Modifier, onDirection: (String, Boolean) -> Unit) {
    Box(
        modifier.size(156.dp).background(Color(0x553C4A60), CircleShape)
            .border(1.dp, Color(0x557E91AC), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun setAt(point: Offset) {
                        val x = point.x / size.width
                        val y = point.y / size.height
                        onDirection("LEFT", x < 0.40f)
                        onDirection("RIGHT", x > 0.60f)
                        onDirection("UP", y < 0.40f)
                        onDirection("DOWN", y > 0.60f)
                    }
                    setAt(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id }
                        if (pointer == null || !pointer.pressed) break
                        setAt(pointer.position)
                        pointer.consume()
                    }
                    listOf("LEFT", "RIGHT", "UP", "DOWN").forEach { onDirection(it, false) }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("＋", color = Color(0xFFDDE7F5), fontSize = 68.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun HoldButton(label: String, color: Color, small: Boolean = false, onPress: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(if (small) 78.dp else 62.dp, if (small) 28.dp else 62.dp)
            .background(color, if (small) RoundedCornerShape(18.dp) else CircleShape)
            .border(1.dp, Color(0x88FFFFFF), if (small) RoundedCornerShape(18.dp) else CircleShape)
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onPress(true)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id }
                        if (pointer == null || !pointer.pressed) break
                        pointer.consume()
                    }
                    onPress(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = if (small) 9.sp else 19.sp, fontWeight = FontWeight.Bold)
    }
}
