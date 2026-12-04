package com.leixiaoli.gamehall

import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import androidx.compose.ui.viewinterop.AndroidView
import com.leixiaoli.gamehall.core.engine.NesEngine
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF2878E8),
                surface = Color(0xFF1C2330),
                background = Color(0xFF10131B),
                onSurface = Color.White
            )) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF10131B)) {
                    GameHallApp(
                        onGameModeChanged = { playing ->
                            requestedOrientation = if (playing && resources.configuration.smallestScreenWidthDp < 600)
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        WindowCompat.setDecorFitsSystemWindows(window, !playing)
                        val bars = WindowInsetsControllerCompat(window, window.decorView)
                        if (playing) {
                            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            bars.hide(WindowInsetsCompat.Type.systemBars())
                        } else {
                            bars.show(WindowInsetsCompat.Type.systemBars())
                        }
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
    var gameQuery by remember { mutableStateOf("") }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            var imported = 0
            var skipped = 0
            val failures = mutableListOf<String>()
            uris.forEach { uri ->
                var createdFile: File? = null
                try {
                    val name = queryName(context, uri) ?: "FC_${System.currentTimeMillis()}.nes"
                    if (!name.endsWith(".nes", true)) {
                        skipped++
                        failures.add("$name：格式不支持")
                    } else {
                        val safeName = name.filter { it != '/' && it != '\\' && !it.isISOControl() }.trim().ifBlank { "FC_" + System.currentTimeMillis() + ".nes" }
                        val target = uniqueFile(directory, safeName)
                        createdFile = target
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("无法读取文件")
                        val valid = target.inputStream().use {
                            val header = ByteArray(4)
                            it.read(header) == 4 && header.contentEquals(byteArrayOf(0x4E, 0x45, 0x53, 0x1A))
                        }
                        if (!valid) {
                            target.delete()
                            createdFile = null
                            skipped++
                            failures.add("$name：文件头无效")
                        } else {
                            games.add(target)
                            imported++
                        }
                    }
                } catch (e: Exception) {
                    createdFile?.delete()
                    skipped++
                    failures.add("${queryName(context, uri) ?: "文件"}：${e.localizedMessage ?: "导入失败"}")
                }
            }
            message = "本次选择 ${uris.size} 个文件，成功导入 $imported 个，跳过 $skipped 个" +
                if (failures.isNotEmpty()) "（${failures.take(3).joinToString("；")}）" else ""
        }
    }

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
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = gameQuery,
                onValueChange = { gameQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("搜索游戏名称或关键词") },
                leadingIcon = { Text("⌕", color = Color(0xFF68A7FF), fontSize = 20.sp) }
            )
            Spacer(Modifier.height(8.dp))
            val filteredGames = games.filter { it.name.contains(gameQuery.trim(), ignoreCase = true) }
            if (games.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("还没有游戏文件\n点击上方按钮，从手机中导入 .nes 文件", color = Color(0xFF778397))
                }
            } else if (filteredGames.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("没有找到匹配的游戏", color = Color(0xFF778397))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredGames, key = { it.absolutePath }) { game ->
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

private data class CheatEntry(val name: String, val code: String, val enabled: Boolean = true)

private fun cheatFormatError(value: String): String? {
    val code = value.trim().uppercase()
    val gameGenie = Regex("^[APZLGITYEOXUKSVN]{6}([APZLGITYEOXUKSVN]{2})?$")
    val rawRam = Regex("^[0-9A-F]{4}:[0-9A-F]{2}$")
    val rawCompare = Regex("^[0-9A-F]{4}\\?[0-9A-F]{2}:[0-9A-F]{2}$")
    val proActionReplay = Regex("^[0-9A-F]{8}$")
    return if (gameGenie.matches(code) || rawRam.matches(code) || rawCompare.matches(code) || proActionReplay.matches(code)) null
    else "格式不正确：Game Genie 为 6/8 位；PAR 为 8 位十六进制；RAM 码为 AAAA:VV 或 AAAA?CC:VV"
}

@Composable
private fun PlayerScreen(game: File, onExit: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { NesEngine.get() }
    val pressed = remember { mutableStateMapOf<String, Boolean>() }
    val bits = remember { AtomicInteger(0) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCheats by remember { mutableStateOf(false) }
    var showControlSettings by remember { mutableStateOf(false) }
    var showVideoLayoutSettings by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showPauseMenu by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var pauseMessage by remember { mutableStateOf("游戏已暂停") }
    val controlPrefs = remember { context.getSharedPreferences("control_settings", Context.MODE_PRIVATE) }
    var turboRate by remember { mutableStateOf(controlPrefs.getInt("turbo_rate", 10).coerceIn(5, 30)) }
    BackHandler {
        when {
            showExitConfirm -> {
                showExitConfirm = false
                if (isPaused) showPauseMenu = true
            }
            showPauseMenu -> {
                showPauseMenu = false
                isPaused = false
                engine.setPaused(false)
            }
            else -> {
                isPaused = true
                engine.setPaused(true)
                showPauseMenu = true
            }
        }
    }
    var editMode by remember { mutableStateOf(false) }
    val cheatEntries = remember { mutableStateListOf<CheatEntry>() }
    var cheatDraftName by remember { mutableStateOf("") }
    var cheatDraftCode by remember { mutableStateOf("") }
    var cheatDraftError by remember { mutableStateOf<String?>(null) }
    val cheatPrefs = remember { context.getSharedPreferences("game_cheats", Context.MODE_PRIVATE) }
    val cheatKey = remember(game.absolutePath) { game.absolutePath }
    var globalOpacity by remember { mutableStateOf(controlPrefs.getFloat("global_opacity", 0.78f).coerceIn(0.15f, 1f)) }
    var videoFilter by remember { mutableStateOf(controlPrefs.getInt("video_filter", 0).coerceIn(0, 10)) }
    val layoutPrefix = remember(game.absolutePath) { "game_" + game.absolutePath.hashCode() }
    var videoLayoutMode by remember { mutableStateOf(controlPrefs.getInt(layoutPrefix + "_video_mode", 0).coerceIn(0, 2)) }
    var videoZoom by remember { mutableStateOf(controlPrefs.getFloat(layoutPrefix + "_video_zoom", 1f).coerceIn(0.5f, 2f)) }
    var videoOffsetX by remember { mutableStateOf(controlPrefs.getFloat(layoutPrefix + "_video_x", 0f).coerceIn(-0.5f, 0.5f)) }
    var videoOffsetY by remember { mutableStateOf(controlPrefs.getFloat(layoutPrefix + "_video_y", 0f).coerceIn(-0.5f, 0.5f)) }
    fun applyVideoLayout() {
        engine.setVideoLayout(videoLayoutMode, videoZoom, videoOffsetX, videoOffsetY)
    }
    val buttonScale = remember(game.absolutePath) {
        mutableStateMapOf<String, Float>().apply {
            listOf("A", "B", "C", "D", "START", "SELECT", "JOYSTICK").forEach { key ->
                put(key, controlPrefs.getFloat(layoutPrefix + "_scale_" + key, 1f).coerceIn(0.65f, 1.6f))
            }
        }
    }
    val buttonTouchScale = remember(game.absolutePath) {
        mutableStateMapOf<String, Float>().apply {
            listOf("A", "B", "C", "D").forEach { key ->
                put(key, controlPrefs.getFloat(layoutPrefix + "_touch_" + key, 1.25f).coerceIn(1f, 1.8f))
            }
        }
    }
    val buttonTouchBounds = remember { mutableStateMapOf<String, Rect>() }
    val controlOffsets = remember(game.absolutePath) {
        mutableStateMapOf<String, Offset>().apply {
            listOf("A", "B", "C", "D", "START", "SELECT", "JOYSTICK").forEach { key ->
                put(key, Offset(
                    controlPrefs.getFloat(layoutPrefix + "_x_" + key, 0f),
                    controlPrefs.getFloat(layoutPrefix + "_y_" + key, 0f)
                ))
            }
        }
    }
    fun moveControl(key: String, delta: Offset) {
        val next = (controlOffsets[key] ?: Offset.Zero) + delta
        controlOffsets[key] = next
        controlPrefs.edit()
            .putFloat(layoutPrefix + "_x_" + key, next.x)
            .putFloat(layoutPrefix + "_y_" + key, next.y)
            .apply()
    }

    fun update(key: String, down: Boolean, mask: Int) {
        pressed[key] = down
        var value = 0
        // A/C 控制 FC 射击键(B)；B/D 控制 FC 跳跃键(A)。
        if (pressed["B"] == true || pressed["D"] == true) value = value or A
        if (pressed["A"] == true || pressed["C"] == true) value = value or B
        if (pressed["SELECT"] == true) value = value or SELECT
        if (pressed["START"] == true) value = value or START
        if (pressed["UP"] == true) value = value or UP
        if (pressed["DOWN"] == true) value = value or DOWN
        if (pressed["LEFT"] == true) value = value or LEFT
        if (pressed["RIGHT"] == true) value = value or RIGHT
        bits.set(value)
        engine.setTurboMask((if (pressed["A"] == true) B else 0) or (if (pressed["B"] == true) A else 0))
        engine.setPad1(value)
    }

    LaunchedEffect(game) {
        isPaused = false
        showPauseMenu = false
        engine.setPaused(false)
        engine.setTurboRate(turboRate)
        error = null
        loaded = false
        val ok = engine.loadRom(game, context.filesDir.absolutePath, File(context.filesDir, "saves").apply { mkdirs() }.absolutePath) { }
        if (ok) {
            loaded = true
            engine.setVideoFilter(videoFilter)
            applyVideoLayout()
            cheatEntries.clear()
            val storedEntries = cheatPrefs.getString(cheatKey + "_entries", null)
            if (!storedEntries.isNullOrBlank()) {
                try {
                    val array = JSONArray(storedEntries)
                    for (i in 0 until array.length()) {
                        val item = array.getJSONObject(i)
                        cheatEntries.add(CheatEntry(
                            item.optString("name", "作弊码 " + (i + 1)),
                            item.optString("code", ""),
                            item.optBoolean("enabled", true)
                        ))
                    }
                } catch (_: Exception) {
                    cheatEntries.clear()
                }
            } else {
                val legacy = cheatPrefs.getString(cheatKey, "") ?: ""
                val enabled = cheatPrefs.getStringSet(cheatKey + "_enabled", null)
                legacy.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { index, code ->
                    cheatEntries.add(CheatEntry("作弊码 " + (index + 1), code, enabled == null || enabled.contains(index.toString())))
                }
            }
            engine.resetCheats()
            cheatEntries.forEachIndexed { index, entry ->
                if (entry.enabled && cheatFormatError(entry.code) == null) engine.setCheat(index, true, entry.code)
            }
        } else error = engine.lastError().ifBlank { "游戏加载失败" }
    }
    DisposableEffect(Unit) {
        onDispose { engine.setPaused(false); engine.setPad1(0); engine.setTurboMask(0); engine.unload() }
    }

    val joystickSize = (136f * (buttonScale["JOYSTICK"] ?: 1f) + 14f).dp
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wideLayout = maxWidth > maxHeight
        Box(Modifier.fillMaxSize()) {
        if (loaded) {
            AndroidView(
                modifier = Modifier.fillMaxWidth()
                    .fillMaxHeight(if (wideLayout) 1f else 0.56f)
                    .align(if (wideLayout) Alignment.Center else Alignment.TopCenter),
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
            FloatingJoystick(
                Modifier.align(Alignment.BottomStart)
                    .padding(start = if (wideLayout) 26.dp else 18.dp, bottom = if (wideLayout) 72.dp else 18.dp)
                    .offset(x = (controlOffsets["JOYSTICK"] ?: Offset.Zero).x.dp, y = (controlOffsets["JOYSTICK"] ?: Offset.Zero).y.dp)
                    .size(joystickSize),
                opacity = globalOpacity,
                scale = buttonScale["JOYSTICK"] ?: 1f,
                editMode = editMode,
                onMove = { moveControl("JOYSTICK", it) },
                onDirection = { name, down -> update(name, down, 0) }
            )
            Column(
                Modifier.align(if (wideLayout) Alignment.CenterEnd else Alignment.BottomEnd).padding(end = 22.dp, bottom = if (wideLayout) 0.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // A：连发射击，B：连发跳跃；C：单发射击，D：单次跳跃
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoldButton("A", Color(0xFFB53A34), opacity = globalOpacity, scale = buttonScale["A"] ?: 1f, touchScale = buttonTouchScale["A"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["A"] ?: Offset.Zero).x.dp, y = (controlOffsets["A"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("A", it) }, buttonTouchBounds = buttonTouchBounds, onButtonSlide = { key, down -> update(key, down, 0) }, onBoundsChanged = { buttonTouchBounds["A"] = it }) { down -> update("A", down, B) }
                    HoldButton("B", Color(0xFFD9A93E), opacity = globalOpacity, scale = buttonScale["B"] ?: 1f, touchScale = buttonTouchScale["B"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["B"] ?: Offset.Zero).x.dp, y = (controlOffsets["B"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("B", it) }, buttonTouchBounds = buttonTouchBounds, onButtonSlide = { key, down -> update(key, down, 0) }, onBoundsChanged = { buttonTouchBounds["B"] = it }) { down -> update("B", down, B) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TapButton("C", Color(0xFF2F63B8), opacity = globalOpacity, scale = buttonScale["C"] ?: 1f, touchScale = buttonTouchScale["C"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["C"] ?: Offset.Zero).x.dp, y = (controlOffsets["C"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("C", it) }) { down -> update("C", down, A) }
                    TapButton("D", Color(0xFF32945B), opacity = globalOpacity, scale = buttonScale["D"] ?: 1f, touchScale = buttonTouchScale["D"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["D"] ?: Offset.Zero).x.dp, y = (controlOffsets["D"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("D", it) }) { down -> update("D", down, A) }
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = if (wideLayout) 8.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HoldButton("SELECT", Color(0xCC3A3F46), small = true, opacity = globalOpacity, scale = buttonScale["SELECT"] ?: 1f, modifier = Modifier.offset(x = (controlOffsets["SELECT"] ?: Offset.Zero).x.dp, y = (controlOffsets["SELECT"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("SELECT", it) }) { down -> update("SELECT", down, SELECT) }
                HoldButton("START", Color(0xCC3A3F46), small = true, opacity = globalOpacity, scale = buttonScale["START"] ?: 1f, modifier = Modifier.offset(x = (controlOffsets["START"] ?: Offset.Zero).x.dp, y = (controlOffsets["START"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("START", it) }) { down -> update("START", down, START) }
            }
        } else {
            Text(error ?: "正在启动 FC 模拟核心…", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        Row(
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "暂停",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { isPaused = true; engine.setPaused(true); showPauseMenu = true }.padding(horizontal = 12.dp)
            )
            Text(
                if (editMode) "完成控制编辑" else "控制布局",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { editMode = !editMode }.padding(horizontal = 12.dp)
            )
            Text(
                "画面布局", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { showVideoLayoutSettings = true }.padding(horizontal = 12.dp)
            )
            Text(
                "设置", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { showControlSettings = true }.padding(horizontal = 12.dp)
            )
            Text(
                "金手指", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { showCheats = true }.padding(horizontal = 12.dp)
            )
            Text(
                "退出", color = Color(0xFFFF8A8A), fontSize = 13.sp,
                modifier = Modifier.height(44.dp).background(Color(0x66000000), RoundedCornerShape(8.dp))
                    .clickable { showExitConfirm = true }.padding(horizontal = 12.dp)
            )
        }
        if (showPauseMenu) {
            AlertDialog(
                onDismissRequest = { showPauseMenu = false; isPaused = false; engine.setPaused(false) },
                title = { Text("游戏已暂停") },
                text = { Text(pauseMessage) },
                confirmButton = {
                    TextButton(onClick = {
                        showPauseMenu = false
                        isPaused = false
                        engine.setPaused(false)
                    }) { Text("继续游戏") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            val saveFile = File(context.filesDir, "saves/" + game.nameWithoutExtension + ".slot0.state")
                            saveFile.parentFile?.mkdirs()
                            engine.saveState(0, saveFile)
                            pauseMessage = if (saveFile.exists() && saveFile.length() > 0) "即时存档已保存" else "存档失败，请检查存储空间"
                        }) { Text("存档") }
                        TextButton(onClick = {
                            val saveFile = File(context.filesDir, "saves/" + game.nameWithoutExtension + ".slot0.state")
                            pauseMessage = if (saveFile.exists() && engine.loadState(0, saveFile)) "即时存档已读取" else "没有可读取的即时存档"
                        }) { Text("读档") }
                        TextButton(onClick = {
                            showPauseMenu = false
                            showExitConfirm = true
                        }) { Text("退出") }
                    }
                }
            )
        }
        if (showExitConfirm) {
            AlertDialog(
                onDismissRequest = { showExitConfirm = false; if (isPaused) showPauseMenu = true },
                title = { Text("退出当前游戏？") },
                text = { Text("退出后将返回游戏列表。") },
                confirmButton = {
                    TextButton(onClick = {
                        showExitConfirm = false
                        onExit()
                    }) { Text("退出") }
                },
                dismissButton = {
                    TextButton(onClick = { showExitConfirm = false; if (isPaused) showPauseMenu = true }) { Text("继续游戏") }
                }
            )
        }
        if (showControlSettings) {
            AlertDialog(
                onDismissRequest = { showControlSettings = false },
                title = { Text("控制器设置") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("全局透明度：" + (globalOpacity * 100).toInt() + "%")
                        Slider(
                            value = globalOpacity,
                            onValueChange = {
                                globalOpacity = it
                                controlPrefs.edit().putFloat("global_opacity", it).apply()
                            },
                            valueRange = 0.15f..1f
                        )
                        Text("连发速度：" + turboRate + " 次/秒", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Slider(
                            value = turboRate.toFloat(),
                            onValueChange = {
                                turboRate = it.toInt().coerceIn(5, 30)
                                controlPrefs.edit().putInt("turbo_rate", turboRate).apply()
                                engine.setTurboRate(turboRate)
                            },
                            valueRange = 5f..30f,
                            steps = 24
                        )
                        Text("按键尺寸（分别调整大小，不影响全局透明度）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        listOf("JOYSTICK", "A", "B", "C", "D", "START", "SELECT").forEach { key ->
                            val value = buttonScale[key] ?: 1f
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (key == "JOYSTICK") "方向摇杆" else key, modifier = Modifier.width(82.dp), fontSize = 13.sp)
                                Slider(
                                    value = value,
                                    onValueChange = {
                                        buttonScale[key] = it
                                        controlPrefs.edit().putFloat(layoutPrefix + "_scale_" + key, it).apply()
                                    },
                                    valueRange = 0.65f..1.6f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text((value * 100).toInt().toString() + "%", fontSize = 11.sp)
                            }
                        }
                        Text("按键触控范围（只扩大触摸区域，不改变按钮外观）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        listOf("A", "B", "C", "D").forEach { key ->
                            val value = buttonTouchScale[key] ?: 1.25f
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(key + " 范围", modifier = Modifier.width(82.dp), fontSize = 13.sp)
                                Slider(
                                    value = value,
                                    onValueChange = {
                                        buttonTouchScale[key] = it
                                        controlPrefs.edit().putFloat(layoutPrefix + "_touch_" + key, it).apply()
                                    },
                                    valueRange = 1f..1.8f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text((value * 100).toInt().toString() + "%", fontSize = 11.sp)
                            }
                        }
                        TextButton(onClick = {
                            listOf("A", "B", "C", "D", "START", "SELECT", "JOYSTICK").forEach { key ->
                                controlOffsets[key] = Offset.Zero
                                buttonScale[key] = 1f
                                if (key in listOf("A", "B", "C", "D")) {
                                    buttonTouchScale[key] = 1.25f
                                    controlPrefs.edit().putFloat(layoutPrefix + "_touch_" + key, 1.25f).apply()
                                }
                                controlPrefs.edit()
                                    .putFloat(layoutPrefix + "_x_" + key, 0f)
                                    .putFloat(layoutPrefix + "_y_" + key, 0f)
                                    .putFloat(layoutPrefix + "_scale_" + key, 1f)
                                    .apply()
                            }
                        }) { Text("恢复当前游戏默认布局") }
                        TextButton(onClick = {
                            showControlSettings = false
                            showVideoLayoutSettings = true
                        }) { Text("打开游戏画面布局调试  →") }
                        Text("画面滤镜（默认原始像素）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        listOf("原始像素", "扫描线", "CRT", "点阵", "XBR", "HQ2X", "HQ4X", "XBR+点阵", "4XBR", "4XBR+点阵", "HQ4X+点阵").forEachIndexed { index, name ->
                            TextButton(onClick = {
                                videoFilter = index
                                controlPrefs.edit().putInt("video_filter", index).apply()
                                engine.setVideoFilter(index)
                            }) {
                                Text((if (videoFilter == index) "✓ " else "") + name)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showControlSettings = false }) { Text("完成") } }
            )
        }
        if (showVideoLayoutSettings) {
            AlertDialog(
                onDismissRequest = { showVideoLayoutSettings = false },
                title = { Text("游戏画面布局调试") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("画面显示模式", fontWeight = FontWeight.SemiBold)
                        listOf("4:3 居中（完整画面）", "全屏拉伸（不留黑边）", "全屏铺满（保持比例，裁切边缘）").forEachIndexed { index, label ->
                            TextButton(onClick = {
                                videoLayoutMode = index
                                controlPrefs.edit().putInt(layoutPrefix + "_video_mode", index).apply()
                                applyVideoLayout()
                            }) { Text((if (videoLayoutMode == index) "● " else "○ ") + label) }
                        }
                        Text("画面缩放：" + (videoZoom * 100).toInt() + "%")
                        Slider(value = videoZoom, onValueChange = {
                            videoZoom = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_zoom", it).apply()
                            applyVideoLayout()
                        }, valueRange = 0.5f..2f)
                        Text("水平位置：" + (videoOffsetX * 100).toInt() + "%")
                        Slider(value = videoOffsetX, onValueChange = {
                            videoOffsetX = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_x", it).apply()
                            applyVideoLayout()
                        }, valueRange = -0.5f..0.5f)
                        Text("垂直位置：" + (videoOffsetY * 100).toInt() + "%")
                        Slider(value = videoOffsetY, onValueChange = {
                            videoOffsetY = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_y", it).apply()
                            applyVideoLayout()
                        }, valueRange = -0.5f..0.5f)
                        TextButton(onClick = {
                            videoLayoutMode = 0
                            videoZoom = 1f
                            videoOffsetX = 0f
                            videoOffsetY = 0f
                            controlPrefs.edit()
                                .putInt(layoutPrefix + "_video_mode", 0)
                                .putFloat(layoutPrefix + "_video_zoom", 1f)
                                .putFloat(layoutPrefix + "_video_x", 0f)
                                .putFloat(layoutPrefix + "_video_y", 0f)
                                .apply()
                            applyVideoLayout()
                        }) { Text("恢复默认画面布局") }
                        Text("提示：全屏铺满会裁掉画面边缘；全屏拉伸会改变原始比例。", fontSize = 11.sp, color = Color(0xFF7B8798))
                    }
                },
                confirmButton = { TextButton(onClick = { showVideoLayoutSettings = false }) { Text("完成") } }
            )
        }
        if (showCheats) {
            AlertDialog(
                onDismissRequest = { showCheats = false },
                title = { Text("金手指管理 · 当前游戏") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("支持两种格式：", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Game Genie：6 位或 8 位代码，只能使用 APZLGITYEOXUKSVN 字符", fontSize = 11.sp)
                        Text("Pro Action Replay：8 位十六进制，例如 AAAAAAAA", fontSize = 11.sp)
                        Text("RAM 地址码：AAAA:VV；带比较值：AAAA?CC:VV，均为十六进制", fontSize = 11.sp)
                        Text("代码必须对应当前游戏及其版本。代码本身无法可靠推断作弊效果，请按来源填写名称。", fontSize = 11.sp, color = Color(0xFF778397))
                        OutlinedTextField(
                            value = cheatDraftName,
                            onValueChange = { cheatDraftName = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("作弊功能名称（例如：无限生命）") }
                        )
                        OutlinedTextField(
                            value = cheatDraftCode,
                            onValueChange = {
                                cheatDraftCode = it
                                cheatDraftError = cheatFormatError(it)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("粘贴作弊码") },
                            placeholder = { Text("例如：XXXXXX 或 07FF:09") }
                        )
                        val currentError = cheatFormatError(cheatDraftCode)
                        if (cheatDraftCode.isNotBlank()) {
                            Text(currentError ?: "格式检查通过", color = if (currentError == null) Color(0xFF16834A) else Color(0xFFCC4545), fontSize = 11.sp)
                        }
                        Button(
                            onClick = {
                                val code = cheatDraftCode.trim().uppercase()
                                if (cheatFormatError(code) == null) {
                                    if (cheatEntries.any { it.code.equals(code, true) }) {
                                        cheatDraftError = "这条代码已经添加过"
                                    } else {
                                        cheatEntries.add(CheatEntry(
                                            cheatDraftName.trim().ifBlank { "作弊码 " + (cheatEntries.size + 1) },
                                            code,
                                            true
                                        ))
                                        cheatDraftName = ""
                                        cheatDraftCode = ""
                                        cheatDraftError = null
                                    }
                                } else cheatDraftError = cheatFormatError(code)
                            },
                            enabled = cheatDraftCode.isNotBlank() && currentError == null,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("＋ 添加到当前游戏") }
                        if (!cheatDraftError.isNullOrBlank()) {
                            Text(cheatDraftError!!, color = Color(0xFFCC4545), fontSize = 11.sp)
                        }
                        Text("已添加 " + cheatEntries.size + " 条", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        if (cheatEntries.isEmpty()) {
                            Text("尚未添加作弊码。", color = Color(0xFF778397), fontSize = 12.sp)
                        }
                        cheatEntries.forEachIndexed { index, entry ->
                            Row(
                                Modifier.fillMaxWidth().background(Color(0xFFF1F4F8), RoundedCornerShape(10.dp)).padding(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.enabled,
                                    onCheckedChange = { checked ->
                                        cheatEntries[index] = entry.copy(enabled = checked)
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, color = Color(0xFF1D2938), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(entry.code, color = Color(0xFF536276), fontSize = 11.sp)
                                    val entryError = cheatFormatError(entry.code)
                                    Text(
                                        when {
                                            entryError != null -> "格式错误 · 保存时会跳过"
                                            entry.enabled -> "已勾选启用"
                                            else -> "已停用"
                                        },
                                        color = if (entryError != null) Color(0xFFCC4545) else if (entry.enabled) Color(0xFF16834A) else Color(0xFF778397),
                                        fontSize = 10.sp
                                    )
                                }
                                TextButton(onClick = { cheatEntries.removeAt(index) }) { Text("删除") }
                            }
                        }
                        Text("保存后会调用 FCEUmm 的 libretro 作弊接口；接口不返回效果确认，是否生效仍需在游戏内验证。", fontSize = 11.sp, color = Color(0xFF778397))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        engine.resetCheats()
                        // FCEUmm 当前 libretro 实现会忽略 retro_cheat_set 的 enabled/index 参数；
                        // 因此先 reset，再只把启用且格式有效的条目重新提交，才能可靠实现单条停用。
                        cheatEntries.filter { it.enabled && cheatFormatError(it.code) == null }
                            .forEachIndexed { index, entry -> engine.setCheat(index, true, entry.code) }
                        val json = JSONArray()
                        cheatEntries.forEach { entry ->
                            json.put(JSONObject()
                                .put("name", entry.name)
                                .put("code", entry.code)
                                .put("enabled", entry.enabled))
                        }
                        cheatPrefs.edit()
                            .putString(cheatKey + "_entries", json.toString())
                            .putString(cheatKey, cheatEntries.joinToString("\n") { it.code })
                            .putStringSet(cheatKey + "_enabled", cheatEntries.indices.filter { cheatEntries[it].enabled }.map { it.toString() }.toSet())
                            .apply()
                        showCheats = false
                    }) { Text("保存并应用") }
                },
                dismissButton = {
                    TextButton(onClick = { showCheats = false }) { Text("取消") }
                }
            )
        }
        }
    }
}

@Composable
private fun FloatingJoystick(modifier: Modifier, opacity: Float = 1f, scale: Float = 1f, editMode: Boolean = false, onMove: (Offset) -> Unit = {}, onDirection: (String, Boolean) -> Unit) {
    val density = LocalDensity.current.density
    val view = LocalView.current
    var center by remember { mutableStateOf<Offset?>(null) }
    var knob by remember { mutableStateOf<Offset?>(null) }

    Canvas(
        modifier = modifier.pointerInput(editMode) {
            if (editMode) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onMove(Offset(dragAmount.x / density, dragAmount.y / density))
                }
            } else awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val origin = Offset(size.width / 2f, size.height / 2f)
                val radius = 68.dp.toPx() * scale
                center = origin
                knob = origin

                val active = mutableSetOf<String>()
                var sectorIndex = -1

                // 0=右 1=右下 2=下 3=左下 4=左 5=左上 6=上 7=右上
                val sectorSets = arrayOf(
                    setOf("RIGHT"), setOf("RIGHT", "DOWN"), setOf("DOWN"), setOf("DOWN", "LEFT"),
                    setOf("LEFT"), setOf("LEFT", "UP"), setOf("UP"), setOf("UP", "RIGHT")
                )
                val sectorAngles = floatArrayOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)

                fun angleDiff(a: Float, b: Float): Float =
                    kotlin.math.abs((a - b + 540f) % 360f - 180f)

                fun nearestSector(angle: Float): Int {
                    var best = 0
                    var bestDiff = 999f
                    for (i in 0 until 8) {
                        val d = angleDiff(angle, sectorAngles[i])
                        if (d < bestDiff) { bestDiff = d; best = i }
                    }
                    return best
                }

                fun releaseAll() {
                    if (active.isNotEmpty()) {
                        active.toList().forEach { onDirection(it, false) }
                        active.clear()
                    }
                    sectorIndex = -1
                }

                fun applySector(index: Int) {
                    val target = sectorSets[index]
                    val changed = target != active
                    active.toList().filter { it !in target }.forEach { onDirection(it, false) }
                    target.filter { it !in active }.forEach { onDirection(it, true) }
                    active.clear()
                    active.addAll(target)
                    // 整组方向变化只震一次，斜向不会再连震两下
                    if (changed) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }

                fun sendDirection(point: Offset) {
                    val dx = (point.x - origin.x) / radius
                    val dy = (point.y - origin.y) / radius
                    // 圆形死区：斜向和直向的起手距离完全一致（都是 0.20R）
                    if (hypot(dx, dy) < 0.20f) { releaseAll(); return }

                    var deg = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
                    if (deg < 0f) deg += 360f

                    // 迟滞：还在当前扇区（外加 8 度余量）就不切换，45 度附近不会来回抖
                    sectorIndex = if (sectorIndex >= 0 && angleDiff(deg, sectorAngles[sectorIndex]) <= 30.5f) {
                        sectorIndex
                    } else nearestSector(deg)

                    applySector(sectorIndex)
                }

                try {
                    sendDirection(origin)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id }
                        if (pointer == null || !pointer.pressed) break
                        val delta = pointer.position - origin
                        val distance = hypot(delta.x, delta.y)
                        val limited = if (distance > radius) delta * (radius / distance) else delta
                        val next = origin + limited
                        knob = next
                        sendDirection(pointer.position)
                        pointer.consume()
                    }
                } finally {
                    releaseAll()
                    center = null
                    knob = null
                }
            }
        }
    ) {
        val base = center ?: Offset(size.width / 2f, size.height / 2f)
        val thumb = knob ?: base
        val radius = 68.dp.toPx() * scale
        drawCircle(Color(0x663C4A60).copy(alpha = 0x66 / 255f * opacity), radius, base)
        drawCircle(Color(0xAA9CB2D0).copy(alpha = 0xAA / 255f * opacity), radius, base, style = Stroke(2.dp.toPx()))
        drawCircle(Color(0x337EA4D8).copy(alpha = 0x33 / 255f * opacity), radius * 0.68f, base, style = Stroke(1.dp.toPx()))

        // 四个方向箭头常显在摇杆底盘上，拇指推动圆形摇杆帽。
        val arrowColor = Color(0xFFDDE7F5).copy(alpha = opacity)
        val arrowLength = radius * 0.58f
        val shaft = radius * 0.34f
        val head = radius * 0.12f
        fun arrow(dx: Float, dy: Float) {
            val ux = dx
            val uy = dy
            val px = -uy
            val py = ux
            val sx = base.x + ux * shaft
            val sy = base.y + uy * shaft
            val ex = base.x + ux * arrowLength
            val ey = base.y + uy * arrowLength
            drawLine(arrowColor, Offset(sx, sy), Offset(ex, ey), 3.dp.toPx(), StrokeCap.Round)
            drawLine(arrowColor, Offset(ex, ey), Offset(ex - ux * head + px * head, ey - uy * head + py * head), 3.dp.toPx(), StrokeCap.Round)
            drawLine(arrowColor, Offset(ex, ey), Offset(ex - ux * head - px * head, ey - uy * head - py * head), 3.dp.toPx(), StrokeCap.Round)
        }
        // 八方向指示，斜向输入与横纵方向采用相同的方向门限。
        val diagonal = 0.7071067f
        arrow(0f, -1f)
        arrow(diagonal, -diagonal)
        arrow(1f, 0f)
        arrow(diagonal, diagonal)
        arrow(0f, 1f)
        arrow(-diagonal, diagonal)
        arrow(-1f, 0f)
        arrow(-diagonal, -diagonal)

        drawCircle(Color(0xCC347BCB).copy(alpha = 0xCC / 255f * opacity), radius * 0.34f, thumb)
        drawCircle(Color(0xDDEAF4FF).copy(alpha = 0xDD / 255f * opacity), radius * 0.34f, thumb, style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun TapButton(label: String, color: Color, opacity: Float = 1f, scale: Float = 1f, touchScale: Float = 1.25f, modifier: Modifier = Modifier, editMode: Boolean = false, onMove: (Offset) -> Unit = {}, onPress: (Boolean) -> Unit) {
    val density = LocalDensity.current.density
    val view = LocalView.current
    val releaseHandler = remember(label) { Handler(Looper.getMainLooper()) }
    var pendingRelease by remember(label) { mutableStateOf<Runnable?>(null) }
    var isPressed by remember(label) { mutableStateOf(false) }
    val visualSize = 58.dp * scale
    Box(
        Modifier
            .size(visualSize * touchScale)
            .then(modifier)
            .pointerInput(label, editMode, touchScale) {
                if (editMode) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onMove(Offset(dragAmount.x / density, dragAmount.y / density))
                    }
                } else awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    pendingRelease?.let { releaseHandler.removeCallbacks(it) }
                    onPress(true)
                    down.consume()
                    val release = Runnable {
                        onPress(false)
                        pendingRelease = null
                    }
                    pendingRelease = release
                    releaseHandler.postDelayed(release, 90)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                            if (pointer == null || !pointer.pressed) break
                            pointer.consume()
                        }
                    } finally {
                        isPressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(visualSize)
                .graphicsLayer {
                    val pressScale = if (isPressed) 0.93f else 1f
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .shadow(8.dp, CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            color.copy(alpha = 0.58f + 0.42f * opacity),
                            color.copy(alpha = 0.50f + 0.38f * opacity)
                        )
                    ),
                    CircleShape
                )
                .border(
                    if (isPressed) 2.dp else 1.5.dp,
                    Color.White.copy(alpha = (if (isPressed) 0.95f else 0.72f) * opacity),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = Color(0xFF14181F).copy(alpha = 0.92f * opacity), fontSize = if (editMode) 16.sp else 22.sp, fontWeight = FontWeight.Bold)
                val functionLabel = when (label) {
                    "C" -> "射击"
                    "D" -> "跳跃"
                    else -> null
                }
                if (functionLabel != null || editMode) {
                    Text(functionLabel ?: "TAP", color = Color(0xFF20262F).copy(alpha = 0.88f * opacity), fontSize = 9.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun HoldButton(label: String, color: Color, small: Boolean = false, opacity: Float = 1f, scale: Float = 1f, touchScale: Float = 1.25f, modifier: Modifier = Modifier, editMode: Boolean = false, onMove: (Offset) -> Unit = {}, buttonTouchBounds: Map<String, Rect> = emptyMap(), onButtonSlide: (String, Boolean) -> Unit = { _, _ -> }, onBoundsChanged: (Rect) -> Unit = {}, onPress: (Boolean) -> Unit) {
    val density = LocalDensity.current.density
    val view = LocalView.current
    var isPressed by remember(label) { mutableStateOf(false) }
    val visualWidth = (if (small) 74.dp else 58.dp) * scale
    val visualHeight = (if (small) 26.dp else 58.dp) * scale
    Box(
        Modifier.size(visualWidth * touchScale, visualHeight * touchScale).then(modifier)
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
            .pointerInput(label, editMode, touchScale) {
                if (editMode) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onMove(Offset(dragAmount.x / density, dragAmount.y / density))
                    }
                } else awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    val supportsSlide = label == "A" || label == "B"
                    var activeButton: String? = if (supportsSlide) label else null
                    if (supportsSlide) onButtonSlide(label, true) else onPress(true)
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                            if (pointer == null || !pointer.pressed) break
                            val ownBounds = if (supportsSlide) buttonTouchBounds[label] else null
                            if (ownBounds != null) {
                                val rootPoint = Offset(ownBounds.left + pointer.position.x, ownBounds.top + pointer.position.y)
                                val target = listOf("A", "B").firstOrNull { key -> buttonTouchBounds[key]?.contains(rootPoint) == true }
                                if (target != activeButton) {
                                    activeButton?.let { onButtonSlide(it, false) }
                                    target?.let { onButtonSlide(it, true) }
                                    activeButton = target
                                }
                            }
                            pointer.consume()
                        }
                    } finally {
                        isPressed = false
                        if (supportsSlide) activeButton?.let { onButtonSlide(it, false) } else onPress(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(visualWidth, visualHeight)
                .graphicsLayer {
                    val pressScale = if (isPressed) 0.93f else 1f
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .shadow(if (small) 3.dp else 8.dp, if (small) RoundedCornerShape(18.dp) else CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            color.copy(alpha = if (small) 0.92f * opacity else 0.58f + 0.42f * opacity),
                            color.copy(alpha = if (small) 0.80f * opacity else 0.50f + 0.38f * opacity)
                        )
                    ),
                    if (small) RoundedCornerShape(18.dp) else CircleShape
                )
                .border(
                    if (isPressed) 2.dp else 1.5.dp,
                    Color.White.copy(alpha = (if (isPressed) 0.95f else if (small) 0.32f else 0.72f) * opacity),
                    if (small) RoundedCornerShape(18.dp) else CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = if (small) Color.White.copy(alpha = opacity) else Color(0xFF14181F).copy(alpha = 0.92f * opacity), fontSize = if (small) 10.sp else if (editMode) 16.sp else 22.sp, fontWeight = FontWeight.Bold)
                val functionLabel = when (label) {
                    "A" -> "射击·连发"
                    "B" -> "跳跃·连发"
                    else -> null
                }
                if (functionLabel != null || editMode) {
                    Text(functionLabel ?: "HOLD", color = Color(0xFF20262F).copy(alpha = 0.88f * opacity), fontSize = 9.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
