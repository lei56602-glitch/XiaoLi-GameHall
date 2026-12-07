package com.leixiaoli.gamehall

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.InputDevice
import com.leixiaoli.gamehall.core.input.GamepadInputRouter
import android.webkit.WebChromeClient
import android.webkit.CookieManager
import android.webkit.WebViewClient
import android.webkit.WebView
import android.webkit.URLUtil
import android.os.Environment
import android.os.Build
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.app.DownloadManager
import android.widget.Toast
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Shapes
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
import com.leixiaoli.gamehall.core.engine.GameEngineFacade
import com.leixiaoli.gamehall.DiagnosticLogger
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private class InvalidDownloadedRomException(message: String) : Exception(message)

class MainActivity : ComponentActivity() {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (GamepadInputRouter.dispatchKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (GamepadInputRouter.dispatchGenericMotionEvent(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticLogger.initialize(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF0A84FF),
                    secondary = Color(0xFF64D2FF),
                    surface = Color(0xFF1C1C1E),
                    surfaceVariant = Color(0xFF2C2C2E),
                    background = Color(0xFF000000),
                    onSurface = Color(0xFFF5F5F7),
                    outline = Color(0xFF48484A),
                    error = Color(0xFFFF453A)
                ),
                shapes = Shapes(
                    small = RoundedCornerShape(11.dp),
                    medium = RoundedCornerShape(16.dp),
                    large = RoundedCornerShape(22.dp)
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF000000)) {
                    GameHallApp(
                        onGameModeChanged = { playing ->
                            requestedOrientation = if (playing && resources.configuration.smallestScreenWidthDp < 600)
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        WindowCompat.setDecorFitsSystemWindows(window, false)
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
    val mainTvFocusRequester = remember { FocusRequester() }
    val directory = remember { File(context.filesDir, "games/FC").apply { mkdirs() } }
    val arcadeDirectory = remember { File(context.filesDir, "games/ARCADE").apply { mkdirs() } }
    val games = remember {
        mutableStateListOf<File>().apply {
            directory.listFiles()?.filter { it.isFile && it.extension.equals("zip", true) }?.forEach { oldZip ->
                val migrated = File(arcadeDirectory, oldZip.name)
                if (!migrated.exists()) runCatching {
                    oldZip.copyTo(migrated, overwrite = false)
                    if (GamePlatformDetector.detect(migrated) == GamePlatform.ARCADE) oldZip.delete() else migrated.delete()
                }
            }
            addAll(directory.listFiles()?.filter { it.isFile && GamePlatformDetector.detect(it) == GamePlatform.NES }.orEmpty())
            addAll(arcadeDirectory.listFiles()?.filter { it.isFile && GamePlatformDetector.detect(it) == GamePlatform.ARCADE }.orEmpty())
        }
    }
    var currentGame by remember { mutableStateOf<File?>(null) }
    var gameQuery by remember { mutableStateOf("") }
    var importingGames by remember { mutableStateOf(false) }
    val importScope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf("游戏库") }
    var showDiagnostics by remember { mutableStateOf(false) }
    val gameIdentityMap = remember { mutableStateMapOf<String, NesGameIdentity>() }
    var renameGameFile by remember { mutableStateOf<File?>(null) }
    var renameGameDraft by remember { mutableStateOf("") }
    var learningGamepadTarget by remember { mutableStateOf<String?>(null) }
    var learningGamepadAxisTarget by remember { mutableStateOf<String?>(null) }
    var selectedGamepadDescriptor by remember { mutableStateOf("default") }
    val gamepadSettingsPrefs = remember { context.getSharedPreferences("gamepad_map_global", Context.MODE_PRIVATE) }
    var gamepadDeadzone by remember { mutableStateOf(gamepadSettingsPrefs.getFloat("deadzone", 0.22f).coerceIn(0.08f, 0.65f)) }
    var controllerRefresh by remember { mutableStateOf(0) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == "手柄设置") {
            while (true) {
                delay(1200)
                controllerRefresh++
            }
        }
    }
    val gamepadTargets = listOf("UP", "DOWN", "LEFT", "RIGHT", "A", "B", "C", "D", "L", "R", "START", "SELECT")
    fun defaultGamepadKey(target: String): Int = when (target) {
        "UP" -> KeyEvent.KEYCODE_DPAD_UP
        "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
        "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
        "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "A" -> KeyEvent.KEYCODE_BUTTON_A
        "B" -> KeyEvent.KEYCODE_BUTTON_B
        "C" -> KeyEvent.KEYCODE_BUTTON_X
        "D" -> KeyEvent.KEYCODE_BUTTON_Y
        "L" -> KeyEvent.KEYCODE_BUTTON_L1
        "R" -> KeyEvent.KEYCODE_BUTTON_R1
        "START" -> KeyEvent.KEYCODE_BUTTON_START
        else -> KeyEvent.KEYCODE_BUTTON_SELECT
    }
    fun controllerProfileId(device: InputDevice?): String =
        device?.descriptor?.takeIf { it.isNotBlank() } ?: device?.name?.takeIf { it.isNotBlank() } ?: "default"
    fun mappedGamepadKey(target: String, descriptor: String = selectedGamepadDescriptor): Int {
        val legacyTarget = when (target) { "C" -> "X"; "D" -> "Y"; else -> null }
        val scoped = if (descriptor == "default") Int.MIN_VALUE else gamepadSettingsPrefs.getInt("device_${descriptor}_key_${target}", Int.MIN_VALUE)
        if (scoped != Int.MIN_VALUE) return scoped
        if (descriptor != "default" && legacyTarget != null) {
            val legacyScoped = gamepadSettingsPrefs.getInt("device_${descriptor}_key_${legacyTarget}", Int.MIN_VALUE)
            if (legacyScoped != Int.MIN_VALUE) return legacyScoped
        }
        val global = gamepadSettingsPrefs.getInt("key_" + target, Int.MIN_VALUE)
        if (global != Int.MIN_VALUE) return global
        if (legacyTarget != null) {
            val legacyGlobal = gamepadSettingsPrefs.getInt("key_" + legacyTarget, Int.MIN_VALUE)
            if (legacyGlobal != Int.MIN_VALUE) return legacyGlobal
        }
        return defaultGamepadKey(target)
    }
    fun defaultAxisMapping(target: String): String = when (target) { "LEFT" -> "X-"; "RIGHT" -> "X+"; "UP" -> "Y-"; else -> "Y+" }
    fun mappedAxisMapping(target: String, descriptor: String = selectedGamepadDescriptor): String {
        val scoped = if (descriptor == "default") null else gamepadSettingsPrefs.getString("device_${descriptor}_axis_${target}", null)
        return scoped ?: gamepadSettingsPrefs.getString("axis_" + target, defaultAxisMapping(target)) ?: defaultAxisMapping(target)
    }
    fun axisMappingLabel(target: String): String = when (mappedAxisMapping(target)) {
        "X-" -> "X轴负向"
        "X+" -> "X轴正向"
        "Y-" -> "Y轴负向"
        "Y+" -> "Y轴正向"
        "disabled" -> "已停用"
        else -> "未映射"
    }
    fun gamepadTargetLabel(target: String): String = when(target) {
        "UP" -> "方向上"; "DOWN" -> "方向下"; "LEFT" -> "方向左"; "RIGHT" -> "方向右"
        "A" -> "A 键（连发射击）"; "B" -> "B 键（连发跳跃）"; "C" -> "C 键（单发射击）"; "D" -> "D 键（单次跳跃）"
        "L" -> "L 键"; "R" -> "R 键"; "START" -> "开始"; else -> "选择"
    }
    val downloadPrefs = remember { context.getSharedPreferences("game_download_state", Context.MODE_PRIVATE) }
    var pendingDownloadIds by remember {
        val legacy = downloadPrefs.getLong("pending_id", -1L).takeIf { it > 0L }
        val stored = downloadPrefs.getStringSet("pending_ids", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        mutableStateOf(stored + listOfNotNull(legacy))
    }
    fun persistPendingDownloads(ids: Set<Long>) {
        pendingDownloadIds = ids
        downloadPrefs.edit().putStringSet("pending_ids", ids.map { it.toString() }.toSet()).remove("pending_id").apply()
    }
    // Keep Chromium alive while switching tabs so reopening Downloads does not recreate WebView.
    var downloadWebView by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            downloadWebView?.let { view ->
                runCatching { view.stopLoading() }
                runCatching { view.destroy() }
            }
        }
    }
    val downloadManager = remember {
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    }
    var watchedDownloadTree by remember {
        mutableStateOf(downloadPrefs.getString("external_tree_uri", null)?.let(Uri::parse))
    }
    val browserFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                watchedDownloadTree = uri
                downloadPrefs.edit().putString("external_tree_uri", uri.toString()).apply()
                Toast.makeText(context, "已授权监测目录：浏览器下载文件将自动检查", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "目录授权失败，请重新选择", Toast.LENGTH_LONG).show()
            }
        }
    }

    DisposableEffect(selectedTab, learningGamepadTarget, learningGamepadAxisTarget, currentGame) {
        if (currentGame == null && selectedTab == "手柄设置") {
            GamepadInputRouter.keyListener = null
            GamepadInputRouter.deviceKeyListener = { device, keyCode, isDown ->
                val target = learningGamepadTarget
                if (target != null && isDown) {
                    val descriptor = controllerProfileId(device)
                    selectedGamepadDescriptor = descriptor
                    gamepadTargets.forEach { existing ->
                        if (existing != target && mappedGamepadKey(existing, descriptor) == keyCode) {
                            gamepadSettingsPrefs.edit().putInt("device_${descriptor}_key_${existing}", -1).apply()
                        }
                    }
                    gamepadSettingsPrefs.edit().putInt("device_${descriptor}_key_${target}", keyCode).apply()
                    learningGamepadTarget = null
                    Toast.makeText(context, "已学习：${KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")} → ${gamepadTargetLabel(target)}", Toast.LENGTH_SHORT).show()
                    true
                } else false
            }
            GamepadInputRouter.axisListener = null
            GamepadInputRouter.deviceAxisListener = { device, rawX, rawY ->
                val target = learningGamepadAxisTarget
                if (target == null) false else {
                    val x = rawX.coerceIn(-1f, 1f)
                    val y = rawY.coerceIn(-1f, 1f)
                    if (kotlin.math.max(kotlin.math.abs(x), kotlin.math.abs(y)) < 0.65f) false
                    else {
                        val descriptor = controllerProfileId(device)
                        selectedGamepadDescriptor = descriptor
                        val mapping = if (kotlin.math.abs(x) >= kotlin.math.abs(y)) {
                            "X" + if (x < 0f) "-" else "+"
                        } else {
                            "Y" + if (y < 0f) "-" else "+"
                        }
                        listOf("UP", "DOWN", "LEFT", "RIGHT").filter { it != target }.forEach { existing ->
                            if (mappedAxisMapping(existing, descriptor) == mapping) {
                                gamepadSettingsPrefs.edit().putString("device_${descriptor}_axis_${existing}", "disabled").apply()
                            }
                        }
                        gamepadSettingsPrefs.edit().putString("device_${descriptor}_axis_${target}", mapping).apply()
                        learningGamepadAxisTarget = null
                        Toast.makeText(context, "已学习摇杆：$mapping → ${gamepadTargetLabel(target)}", Toast.LENGTH_SHORT).show()
                        true
                    }
                }
            }
        }
        onDispose {
            if (currentGame == null && selectedTab == "手柄设置") {
                GamepadInputRouter.keyListener = null
                GamepadInputRouter.axisListener = null
                GamepadInputRouter.deviceKeyListener = null
                GamepadInputRouter.deviceAxisListener = null
            }
        }
    }

    // 下载自动导入采用持久轮询，不依赖一次性的下载完成广播。
    // pending_id 在下载开始时立即持久化；应用重启后 LaunchedEffect 会继续检测。
    LaunchedEffect(pendingDownloadIds.minOrNull(), directory, arcadeDirectory) {
        val id = pendingDownloadIds.minOrNull() ?: return@LaunchedEffect
        var finished = false
        while (!finished) {
            val statusResult = runCatching {
                downloadManager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
                    if (!cursor.moveToFirst()) null else {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val reason = if (status == DownloadManager.STATUS_FAILED) {
                            cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                        } else 0
                        val localText = if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                        } else null
                        val title = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE))
                        Triple(status, reason, localText to title)
                    }
                }
            }
            val record = statusResult.getOrNull()
            if (record == null) {
                // 下载记录暂时不可见时不放弃，持续检测。
                delay(1000)
                continue
            }
            val status = record.first
            if (status == DownloadManager.STATUS_FAILED) {
                Toast.makeText(context, "下载失败，错误代码：${record.second}", Toast.LENGTH_LONG).show()
                persistPendingDownloads(pendingDownloadIds - id)
                
                finished = true
                continue
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                delay(1000)
                continue
            }

            val localText = record.third.first

            // SUCCESSFUL 也不代表文件已立即可读；优先直接按任务 ID 取文件，
            // 即使系统没有返回 COLUMN_LOCAL_URI，也先尝试这一条路径。
            val importResult = runCatching {
                withContext(Dispatchers.IO) {
                    directory.mkdirs()
                    val temp = File.createTempFile("incoming_", ".download", directory)
                    try {
                        // 某些 Android 系统返回的 COLUMN_LOCAL_URI 不允许应用直接打开，
                        // 因此优先使用 DownloadManager.openDownloadedFile，URI 仅作备用。
                        val copiedFromTask = runCatching {
                            downloadManager.openDownloadedFile(id).use { descriptor ->
                                FileInputStream(descriptor.fileDescriptor).use { input ->
                                    temp.outputStream().use { output -> input.copyTo(output) }
                                }
                            }
                        }.isSuccess && temp.length() >= 16L
                        if (!copiedFromTask) {
                            temp.delete()
                            val uriText = localText?.takeIf { it.isNotBlank() }
                                ?: error("下载文件暂时不可读取")
                            context.contentResolver.openInputStream(Uri.parse(uriText))?.use { input ->
                                temp.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("下载文件暂时不可读取")
                        }
                        if (temp.length() < 16L) error("下载文件尚未完整写入")
                        val isNes = temp.inputStream().use { input -> NesRomFormat.hasValidHeader(input) }
                        val isArcade = GamePlatformDetector.isValidZipArchive(temp)
                        val suggestedName = record.third.second
                            ?: ((if (isArcade) "ARCADE_" else "FC_") + System.currentTimeMillis() + if (isArcade) ".zip" else ".nes")
                        val isBios = GamePlatformDetector.isKnownArcadeBios(suggestedName)
                        if ((!isNes && !isArcade) || (isBios && !GamePlatformDetector.isValidZipArchive(temp))) {
                            throw InvalidDownloadedRomException("下载内容不是有效的 NES ROM、街机 ROMset 或 BIOS ZIP")
                        }
                        val targetDirectory = if (isArcade || isBios) arcadeDirectory else directory
                        targetDirectory.mkdirs()
                        val target = uniqueFile(targetDirectory, normalizedGameFileName(suggestedName, isArcade || isBios))
                        if (!temp.renameTo(target)) temp.copyTo(target, overwrite = false)
                        target
                    } finally {
                        temp.delete()
                    }
                }
            }

            val target = importResult.getOrNull()
            if (target == null) {
                val error = importResult.exceptionOrNull()
                if (error is InvalidDownloadedRomException) {
                    Toast.makeText(context, error.message ?: "下载文件格式不正确", Toast.LENGTH_LONG).show()
                    persistPendingDownloads(pendingDownloadIds - id)
                    
                    finished = true
                } else {
                    // 文件尚未落盘、URI 暂不可读或复制过程异常：不清除任务，继续检测。
                    delay(1000)
                }
                continue
            }

            val isBiosFile = GamePlatformDetector.isKnownArcadeBios(target.name)
            val duplicate = if (isBiosFile) null else games.firstOrNull {
                it.absolutePath != target.absolutePath &&
                    runCatching { NesGameCatalog.sameRom(it, target) }.getOrDefault(false)
            }
            if (isBiosFile) {
                Toast.makeText(context, "街机 BIOS 已安装：${target.name}", Toast.LENGTH_LONG).show()
            } else if (duplicate != null) {
                target.delete()
                gameQuery = ""
                selectedTab = "游戏库"
                Toast.makeText(
                    context,
                    "下载完成，已检测到该游戏：游戏库中已有副本，跳过重复导入",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                if (games.none { it.absolutePath == target.absolutePath }) {
                    games.add(0, target)
                }
                gameQuery = ""
                selectedTab = "游戏库"
                Toast.makeText(
                    context,
                    "下载完成，已自动检测并导入：${if (target.extension.equals("zip", true)) GamePlatformDetector.displayName(target) else NesGameCatalog.identify(context, target).displayName}",
                    Toast.LENGTH_LONG
                ).show()
            }
            // 只清除待处理任务状态；绝不删除 Downloads/XiaoLiGameHall 中的原始下载文件。
            persistPendingDownloads(pendingDownloadIds - id)
            
            finished = true
        }
    }

    // 游戏库目录持续巡检：下载导入之外，用户手动放入目录的 ROM 也会自动入库。
    LaunchedEffect(directory, arcadeDirectory, importingGames) {
        while (true) {
            val found = (directory.listFiles().orEmpty().asList() + arcadeDirectory.listFiles().orEmpty().asList())
                .filter { file -> file.isFile && file.length() >= 22L && GamePlatformDetector.detect(file) != null }
            if (!importingGames) {
                found.forEach { file ->
                    if (games.none { it.absolutePath == file.absolutePath || it.name.equals(file.name, true) }) {
                        games.add(0, file)
                    }
                }
            }
            delay(1500)
        }
    }

    LaunchedEffect(watchedDownloadTree, directory, arcadeDirectory, importingGames) {
        val tree = watchedDownloadTree ?: return@LaunchedEffect
        val stableSizes = mutableMapOf<String, Long>()
        while (true) {
            val candidates = withContext(Dispatchers.IO) {
                ExternalDownloadScanner.listCandidateFiles(context, tree)
            }
            val importedUris = downloadPrefs.getStringSet("external_imported", emptySet()).orEmpty().toMutableSet()
            for (uri in candidates) {
                val uriKey = uri.toString()
                if (uriKey in importedUris) continue
                val size = ExternalDownloadScanner.fileSize(context, uri)
                if (size <= 0L) continue
                val previousSize = stableSizes.put(uriKey, size)
                if (previousSize != size) continue
                val externalName = ExternalDownloadScanner.displayName(context, uri)
                    ?: ("browser_" + System.currentTimeMillis() + if (uri.toString().endsWith(".zip")) ".zip" else ".nes")
                if (GamePlatformDetector.isKnownArcadeBios(externalName) && externalName.endsWith(".zip", true)) {
                    val biosInstalled = withContext(Dispatchers.IO) {
                        val tempBios = File.createTempFile("browser_bios_", ".zip", arcadeDirectory)
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                tempBios.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("无法读取街机 BIOS")
                            if (!GamePlatformDetector.isValidZipArchive(tempBios)) false
                            else {
                                tempBios.copyTo(File(arcadeDirectory, normalizedGameFileName(externalName, true)).also { arcadeDirectory.mkdirs() }, overwrite = true)
                                true
                            }
                        } finally {
                            tempBios.delete()
                        }
                    }
                    if (biosInstalled) {
                        importedUris.add(uriKey)
                        downloadPrefs.edit().putStringSet("external_imported", importedUris).apply()
                        Toast.makeText(context, "街机 BIOS 已安装：$externalName", Toast.LENGTH_LONG).show()
                    }
                    continue
                }
                val imported = withContext(Dispatchers.IO) {
                    val name = externalName
                    val suffix = if (name.endsWith(".zip", true)) ".zip" else ".nes"
                    val temp = File.createTempFile("browser_incoming_", suffix, directory)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temp.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("无法读取浏览器下载文件")
                        val platform = GamePlatformDetector.detect(temp) ?: return@withContext null
                        val safeName = name.filter { it != '/' && it.code != 92 && !it.isISOControl() }
                            .trim().ifBlank { "browser_" + System.currentTimeMillis() + suffix }
                        val targetDirectory = if (platform == GamePlatform.ARCADE) arcadeDirectory else directory
                        targetDirectory.mkdirs()
                        val target = uniqueFile(targetDirectory, safeName)
                        if (!temp.renameTo(target)) temp.copyTo(target, overwrite = false)
                        val identity = NesGameCatalog.identify(context, target).let {
                            if (platform == GamePlatform.ARCADE) it.copy(displayName = GamePlatformDetector.displayName(target)) else it
                        }
                        target to identity
                    } finally {
                        temp.delete()
                    }
                }
                if (imported != null) {
                    val (target, identity) = imported
                    val duplicate = withContext(Dispatchers.IO) {
                        games.toList().firstOrNull { existing ->
                            existing.absolutePath != target.absolutePath &&
                                runCatching { NesGameCatalog.sameRom(existing, target) }.getOrDefault(false)
                        }
                    }
                    if (duplicate != null) target.delete() else {
                        if (games.none { it.absolutePath == target.absolutePath }) games.add(0, target)
                        gameIdentityMap[target.absolutePath] = identity
                        Toast.makeText(context, "浏览器下载游戏已自动识别并导入：${identity.displayName}", Toast.LENGTH_LONG).show()
                    }
                    importedUris.add(uriKey)
                    downloadPrefs.edit().putStringSet("external_imported", importedUris).apply()
                }
            }
            delay(3000)
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !importingGames) {
            importingGames = true
            Toast.makeText(context, "正在导入游戏并识别内容…", Toast.LENGTH_SHORT).show()
            val existingGames = games.toList()
            val knownIdentities = gameIdentityMap.toMap()
            importScope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val knownCrcs = mutableSetOf<String>()
                        existingGames.forEach { existing ->
                            val crc = knownIdentities[existing.absolutePath]?.crc32
                                ?: runCatching { NesGameCatalog.identify(context, existing).crc32 }.getOrNull()
                            if (crc != null) knownCrcs.add(crc)
                        }
                        val importedFiles = mutableListOf<Pair<File, NesGameIdentity>>()
                        var skipped = 0
                        var installedBios = 0
                        val failures = mutableListOf<String>()
                        uris.forEach { uri ->
                            var createdFile: File? = null
                            try {
                                val name = queryName(context, uri) ?: "FC_${System.currentTimeMillis()}.nes"
                                if (GamePlatformDetector.isKnownArcadeBios(name) && name.endsWith(".zip", true)) {
                                    val biosName = normalizedGameFileName(name, true)
                                    arcadeDirectory.mkdirs()
                                    val biosTarget = File(arcadeDirectory, biosName)
                                    createdFile = biosTarget
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        biosTarget.outputStream().use { output -> input.copyTo(output) }
                                    } ?: error("无法读取 BIOS 文件")
                                    if (GamePlatformDetector.isValidZipArchive(biosTarget)) {
                                        createdFile = null
                                        installedBios++
                                    } else {
                                        biosTarget.delete()
                                        createdFile = null
                                        skipped++
                                        failures.add("$name：BIOS ZIP 文件无效")
                                    }
                                } else if (!name.endsWith(".nes", true) && !name.endsWith(".zip", true)) {
                                    skipped++
                                    failures.add("$name：格式不支持")
                                } else {
                                    val safeName = name.filter { it != '/' && it != '\\' && !it.isISOControl() }
                                        .trim().ifBlank { "FC_" + System.currentTimeMillis() + ".nes" }
                                    val staging = File.createTempFile("import_", if (name.endsWith(".zip", true)) ".zip" else ".nes", directory)
                                    createdFile = staging
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        staging.outputStream().use { output -> input.copyTo(output) }
                                    } ?: error("无法读取文件")
                                    val platform = GamePlatformDetector.detect(staging)
                                    if (platform == null) {
                                        staging.delete()
                                        createdFile = null
                                        skipped++
                                        failures.add("$name：文件头无效")
                                    } else {
                                        val targetDirectory = if (platform == GamePlatform.ARCADE) arcadeDirectory else directory
                                        targetDirectory.mkdirs()
                                        val target = uniqueFile(targetDirectory, safeName)
                                        if (!staging.renameTo(target)) staging.copyTo(target, overwrite = false)
                                        staging.delete()
                                        createdFile = target
                                        val identity = NesGameCatalog.identify(context, target).let {
                                            if (platform == GamePlatform.ARCADE) it.copy(displayName = GamePlatformDetector.displayName(target)) else it
                                        }
                                        if (identity.crc32 in knownCrcs) {
                                            target.delete()
                                            createdFile = null
                                            skipped++
                                            failures.add("$name：与已导入游戏内容相同，已跳过重复文件")
                                        } else {
                                            knownCrcs.add(identity.crc32)
                                            importedFiles.add(target to identity)
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                createdFile?.delete()
                                skipped++
                                failures.add("${queryName(context, uri) ?: "文件"}：${e.localizedMessage ?: "导入失败"}")
                            }
                        }
                        Pair(Triple(importedFiles, skipped, failures), installedBios)
                    }
                    result.first.first.forEach { (file, identity) ->
                        if (games.none { it.absolutePath == file.absolutePath }) games.add(file)
                        gameIdentityMap[file.absolutePath] = identity
                    }
                    val imported = result.first.first.size
                    val skipped = result.first.second
                    Toast.makeText(context, "导入完成：游戏 $imported 个，BIOS ${result.second} 个，跳过 $skipped 个", Toast.LENGTH_LONG).show()
                    if (result.first.third.isNotEmpty()) {
                        Toast.makeText(context, result.first.third.take(3).joinToString("；"), Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, e.localizedMessage ?: "导入过程异常中断", Toast.LENGTH_LONG).show()
                } finally {
                    importingGames = false
                }
            }
        } else if (importingGames) {
            Toast.makeText(context, "正在导入，请稍候", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(games.size) {
        // Only identify newly-added ROMs; do not re-read every existing game whenever one file is imported.
        val snapshot = games.filter { gameIdentityMap[it.absolutePath] == null }
        if (snapshot.isNotEmpty()) {
            val identities = withContext(Dispatchers.IO) {
                snapshot.associate { file ->
                    file.absolutePath to runCatching {
                        NesGameCatalog.identify(context, file).let {
                            if (file.extension.equals("zip", true)) it.copy(displayName = GamePlatformDetector.displayName(file)) else it
                        }
                    }.getOrNull()
                }
            }
            identities.forEach { (path, identity) -> if (identity != null) gameIdentityMap[path] = identity }
        }
    }

    LaunchedEffect(currentGame) { onGameModeChanged(currentGame != null) }

    val uiPrefs = remember { context.getSharedPreferences("game_hall_ui", Context.MODE_PRIVATE) }

    var eightDirectionMode by remember { mutableStateOf(uiPrefs.getBoolean("eight_direction_mode", true)) }

    if (renameGameFile != null) {
        PremiumAlertDialog(
            onDismissRequest = { renameGameFile = null },
            title = { Text("修改游戏名称") },
            text = {
                OutlinedTextField(
                    value = renameGameDraft,
                    onValueChange = { renameGameDraft = it },
                    singleLine = true,
                    label = { Text("游戏名称") }
                )
            },
            confirmButton = {
                PremiumTextButton(onClick = {
                    val file = renameGameFile
                    if (file != null && NesGameCatalog.rename(context, file, renameGameDraft)) {
                        gameIdentityMap[file.absolutePath] = NesGameCatalog.identify(context, file)
                        Toast.makeText(context, "游戏名称已保存", Toast.LENGTH_SHORT).show()
                    }
                    renameGameFile = null
                }) { Text("保存") }
            },
            dismissButton = { PremiumTextButton(onClick = { renameGameFile = null }) { Text("取消") } }
        )
    }

    if (currentGame == null) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val wideLayout = maxWidth > maxHeight
            LaunchedEffect(wideLayout, currentGame) {
                if (wideLayout && currentGame == null) mainTvFocusRequester.requestFocus()
            }
            Row(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF000000), Color(0xFF000000))))) {
                if (wideLayout) {
                    Column(
                        Modifier.width(190.dp).fillMaxHeight().focusGroup()
                            .background(Brush.verticalGradient(listOf(Color(0xFF111827), Color(0xFF090D16))))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(Modifier.size(38.dp).background(Brush.linearGradient(listOf(Color(0xFF21C7F5), Color(0xFF176BFF))), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                TabIcon("游戏库", true)
                            }
                            Text("小李游戏厅", color = Color(0xFFF5F7FC), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        listOf("游戏库", "导入", "下载", "存档", "手柄设置", "设置").forEach { tab ->
                            var tabFocused by remember(tab) { mutableStateOf(false) }
                            Row(
                                Modifier.fillMaxWidth().height(62.dp)
                                    .then(if (tab == "游戏库") Modifier.focusRequester(mainTvFocusRequester) else Modifier)
                                    .onFocusChanged { tabFocused = it.isFocused }
                                    .background(
                                        if (tabFocused) Brush.horizontalGradient(listOf(Color(0xFF087EFF), Color(0xFF0755B8)))
                                        else if (selectedTab == tab) Brush.horizontalGradient(listOf(Color(0xFF1D2B42), Color(0xFF172338)))
                                        else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .border(if (tabFocused) 2.dp else 1.dp, if (tabFocused) Color(0xFF42C9FF) else if (selectedTab == tab) Color(0xFF29415F) else Color.Transparent, RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (tab == "导入") {
                                            selectedTab = "游戏库"
                                            importer.launch(arrayOf("*/*"))
                                        } else selectedTab = tab
                                    }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { TabIcon(tab, selectedTab == tab || tabFocused) }
                                Text(if (tab == "手柄设置") "手柄设置" else tab,
                                    color = if (selectedTab == tab || tabFocused) Color.White else Color(0xFFADB9CC),
                                    fontSize = 15.sp, fontWeight = if (selectedTab == tab || tabFocused) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().focusGroup()) {
            Row(
                Modifier.fillMaxWidth().height(68.dp).background(Color(0xFF111113)).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                var backFocused by remember { mutableStateOf(false) }
                Box(
                    Modifier.size(46.dp)
                        .onFocusChanged { backFocused = it.isFocused }
                        .background(if (backFocused) Color(0xFF183B59) else Color.Transparent, RoundedCornerShape(12.dp))
                        .border(if (backFocused) 3.dp else 0.dp, if (backFocused) Color(0xFF64D2FF) else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { selectedTab = "游戏库" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(22.dp)) {
                        val c = Color(0xFFF5F5F7)
                        drawLine(c, Offset(size.width * .78f, size.height * .5f), Offset(size.width * .20f, size.height * .5f), 2.4.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(c, Offset(size.width * .20f, size.height * .5f), Offset(size.width * .48f, size.height * .22f), 2.4.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(c, Offset(size.width * .20f, size.height * .5f), Offset(size.width * .48f, size.height * .78f), 2.4.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                Text(
                    "小李游戏厅", color = Color.White, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                var settingsFocused by remember { mutableStateOf(false) }
                Box(
                    Modifier.size(46.dp)
                        .onFocusChanged { settingsFocused = it.isFocused }
                        .background(if (settingsFocused) Color(0xFF183B59) else Color.Transparent, RoundedCornerShape(12.dp))
                        .border(if (settingsFocused) 3.dp else 0.dp, if (settingsFocused) Color(0xFF64D2FF) else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { selectedTab = "设置" },
                    contentAlignment = Alignment.Center
                ) { TabIcon("设置", settingsFocused) }
            }

            when (selectedTab) {
                "游戏库" -> {
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF20283A))
                                .padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "多平台模拟器 · FC / NES / 街机", color = Color(0xFFB5C0D2),
                                    fontSize = 19.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                PremiumButton(
                                    onClick = { importer.launch(arrayOf("*/*")) },
                                    shape = RoundedCornerShape(28.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                                ) { Text("导入游戏文件", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("导入本地游戏文件", color = Color(0xFF9EAABD), fontSize = 12.sp, modifier = Modifier.weight(1f))
                                PremiumTextButton(
                                    onClick = {
                                        if (importingGames) {
                                            Toast.makeText(context, "正在导入，请稍候", Toast.LENGTH_SHORT).show()
                                        } else {
                                            importScope.launch {
                                                val found = withContext(Dispatchers.IO) {
                                                    (directory.listFiles().orEmpty().asList() + arcadeDirectory.listFiles().orEmpty().asList())
                                                        .distinctBy { it.absolutePath }
                                                        .filter { file -> file.isFile && GamePlatformDetector.detect(file) != null }
                                                }
                                                if (!importingGames) {
                                                    val existingPaths = games.map { it.absolutePath }.toSet()
                                                    val added = found.filter { it.absolutePath !in existingPaths }
                                                    added.forEach { games.add(0, it) }
                                                    Toast.makeText(context, "扫描完成：发现 ${found.size} 个有效游戏，新增 ${added.size} 个", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) { Text("扫描目录", color = Color(0xFF55D7E5), fontSize = 12.sp) }
                                PremiumButton(
                                    onClick = { selectedTab = "下载" },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 7.dp)
                                ) { Text("下载游戏", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                            }
                        }

                        if (games.size > 3) OutlinedTextField(
                            value = gameQuery,
                            onValueChange = { gameQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            placeholder = { Text("搜索游戏名称", color = Color(0xFF9BA7BA)) },
                            leadingIcon = { Text("⌕", color = Color(0xFF9BA7BA), fontSize = 23.sp) },
                            colors = androidx.compose.material3.TextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF252D40),
                                unfocusedContainerColor = Color(0xFF252D40),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = Color(0xFF12C5D8)
                            )
                        )

                        Text(
                            "已导入游戏（${games.size}）", color = Color.White,
                            fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp)
                        )
                        val filteredGames = games.filter {
                            (gameIdentityMap[it.absolutePath]?.displayName ?: cleanGameName(it))
                                .contains(gameQuery.trim(), ignoreCase = true)
                        }
                        if (filteredGames.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    if (games.isEmpty()) "还没有游戏，点击上方按钮导入 .nes 或街机 .zip 文件" else "没有找到匹配的游戏",
                                    color = Color(0xFF7F8BA0), fontSize = 14.sp
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (wideLayout) 3 else 2),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(filteredGames, key = { it.absolutePath }) { game ->
                                    val identity = gameIdentityMap[game.absolutePath]
                                    val title = if (game.extension.equals("zip", true))
                                        identity?.takeIf { it.manuallyNamed }?.displayName ?: GamePlatformDetector.displayName(game)
                                        else identity?.displayName ?: cleanGameName(game)
                                    val isTank = title.contains("坦克")
                                    Column(
                                        Modifier.fillMaxWidth().focusGroup()
                                            .background(Color(0xFF151C2A), RoundedCornerShape(20.dp))
                                            .border(1.dp, Color(0xFF2B3B54), RoundedCornerShape(20.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            Modifier.fillMaxWidth().height(126.dp)
                                                .background(
                                                    Brush.linearGradient(
                                                        if (isTank) listOf(Color(0xFF344A42), Color(0xFF202A27))
                                                        else listOf(Color(0xFF263B63), Color(0xFF201F36))
                                                    ),
                                                    RoundedCornerShape(14.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (game.extension.equals("zip", true)) {
                                                Text("ARCADE", color = Color(0xFFD7ECFF), fontSize = 14.sp, fontWeight = FontWeight.Black)
                                            } else GameCover(context, identity, title)
                                        }
                                        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(
                                            when {
                                                identity?.manuallyNamed == true && identity.databaseName != null -> "手动命名 · 原名：${identity.databaseName}"
                                                identity?.manuallyNamed == true -> "手动命名 · 未匹配数据库"
                                                identity?.recognized == true && identity.displayName.equals(identity.databaseName, ignoreCase = true) -> "已识别 · 英文原名"
                                                identity?.recognized == true -> identity.databaseName ?: "已识别游戏"
                                                game.extension.equals("zip", true) -> "街机 · ${game.length() / 1024} KB"
                                                else -> "FC · ${game.length() / 1024} KB"
                                            },
                                            color = Color(0xFFAAB5C7), fontSize = 12.sp, maxLines = 1
                                        )
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            PremiumButton(
                                                onClick = { currentGame = game },
                                                modifier = Modifier.weight(1f).height(42.dp),
                                                shape = RoundedCornerShape(22.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF), contentColor = Color.White),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                            ) { Text("▶ 开始游戏", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                                            PremiumTextButton(
                                                onClick = { renameGameFile = game; renameGameDraft = title },
                                                modifier = Modifier.weight(0.72f).height(42.dp),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                                            ) { Text("✎ 改名", color = Color(0xFFB9C9E2), fontSize = 13.sp, maxLines = 1) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "下载" -> {
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("游戏下载", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            PremiumTextButton(onClick = { selectedTab = "游戏库" }) {
                                Text("返回游戏库", color = Color(0xFF64D2FF), fontSize = 13.sp)
                            }
                        }
                        GameDownloadPage(
                            url = GAME_DOWNLOAD_URL,
                            cachedWebView = downloadWebView,
                            onWebViewReady = { downloadWebView = it },
                            activeDownloadIds = pendingDownloadIds,
                            onSelectFolder = { browserFolderPicker.launch(watchedDownloadTree) },
                            onDownloadStarted = { id ->
                                persistPendingDownloads(pendingDownloadIds + id)
                                Toast.makeText(context, "下载已开始，完成后会自动加入已导入游戏", Toast.LENGTH_LONG).show()
                            },
                            onDownloadCancelled = { id -> persistPendingDownloads(pendingDownloadIds - id) },
                            onMessage = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                        )
                    }
                }
                "存档" -> {
                    val saveDirectory = File(context.filesDir, "saves")
                    val saves = saveDirectory.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()
                    Column(Modifier.weight(1f).fillMaxWidth().padding(20.dp)) {
                        Text("游戏存档", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(16.dp))
                        if (saves.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text("还没有存档\n进入游戏后，在暂停菜单中保存进度。", color = Color(0xFF8491A6), fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(saves, key = { it.absolutePath }) { save ->
                                    Column(
                                        Modifier.fillMaxWidth().background(Color(0xFF1C1C1E), RoundedCornerShape(14.dp)).padding(16.dp)
                                    ) {
                                        Text(save.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${save.length()} 字节", color = Color(0xFF9BA8BC), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                "设置" -> {
                    Column(Modifier.weight(1f).fillMaxWidth().padding(20.dp)) {
                        Text("设置", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(18.dp))
                        Row(
                            Modifier.fillMaxWidth().background(Color(0xFF1C1C1E), RoundedCornerShape(16.dp)).padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("方向识别模式", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (eightDirectionMode) "八方向：支持斜向移动与射击" else "四方向：适合坦克大战等直角转向游戏",
                                    color = Color(0xFF9BA8BC), fontSize = 12.sp
                                )
                            }
                            PremiumTextButton(
                                onClick = {
                                    eightDirectionMode = !eightDirectionMode
                                    uiPrefs.edit().putBoolean("eight_direction_mode", eightDirectionMode).apply()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (eightDirectionMode) "八方向" else "四方向", color = Color(0xFF64D2FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("提示：魂斗罗等需要斜向操作的游戏建议使用八方向；坦克大战建议使用四方向。", color = Color(0xFF8491A6), fontSize = 12.sp)
                        Spacer(Modifier.height(18.dp))
                        PremiumButton(onClick = { selectedTab = "手柄设置" }) {
                            Text("实体手柄设置 / 连接检测 / 按键映射  →")
                        }
                        Spacer(Modifier.height(12.dp))
                        PremiumButton(onClick = { showDiagnostics = true }) {
                            Text("故障诊断 / 闪退日志 / 导出记录  →")
                        }
                        if (showDiagnostics) {
                            AlertDialog(
                                onDismissRequest = { showDiagnostics = false },
                                title = { Text("故障诊断日志") },
                                text = {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(
                                            "自动记录游戏加载、BIOS、动态库、核心初始化、首帧、原生错误和未捕获异常。日志仅保存在本机。",
                                            color = Color(0xFF9BA8BC), fontSize = 12.sp
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            DiagnosticLogger.readAll().takeLast(14000),
                                            color = Color(0xFFE4EAF4), fontSize = 10.sp,
                                            modifier = Modifier.fillMaxWidth().height(300.dp).verticalScroll(rememberScrollState())
                                        )
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val logText = DiagnosticLogger.readAll()
                                        runCatching {
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "小李游戏厅故障诊断日志")
                                                putExtra(Intent.EXTRA_TEXT, logText)
                                            }
                                            context.startActivity(Intent.createChooser(share, "导出诊断日志"))
                                        }.onFailure { error ->
                                            DiagnosticLogger.record("EXPORT_ERROR", "导出诊断日志失败", error)
                                            Toast.makeText(context, "日志导出失败，记录已保留在应用内", Toast.LENGTH_LONG).show()
                                        }
                                    }) { Text("导出日志") }
                                },
                                dismissButton = {
                                    Row {
                                        TextButton(onClick = { DiagnosticLogger.clear() }) { Text("清空") }
                                        TextButton(onClick = { showDiagnostics = false }) { Text("关闭") }
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("隐私与存储", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("游戏文件和存档保存在本机应用目录，不会上传。卸载应用可能会清除本地文件。", color = Color(0xFF8491A6), fontSize = 12.sp)
                    }
                }
                "手柄设置" -> {
                    val refreshToken = controllerRefresh
                    val connectedControllers = mutableListOf<android.view.InputDevice>()
                    for (deviceId: Int in android.view.InputDevice.getDeviceIds()) {
                        val controller: android.view.InputDevice? = android.view.InputDevice.getDevice(deviceId)
                        if (controller != null) {
                            val sources: Int = controller.sources
                            val isController: Boolean =
                                (sources and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
                                (sources and android.view.InputDevice.SOURCE_DPAD) == android.view.InputDevice.SOURCE_DPAD ||
                                (sources and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
                            if (isController) connectedControllers.add(controller)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("蓝牙 / USB 手柄", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            PremiumTextButton(onClick = { selectedTab = "设置"; learningGamepadTarget = null }) { Text("返回设置") }
                        }
                        Text(if (connectedControllers.isEmpty()) "当前未检测到手柄。请先配对并连接，连接状态会自动刷新。" else
                            "已检测到：${connectedControllers.joinToString("、") { it.name }}",
                            color = if (connectedControllers.isEmpty()) Color(0xFFFFC36A) else Color(0xFF53E0A5), fontSize = 13.sp)
                        if (connectedControllers.isNotEmpty()) {
                            Text("选择要配置的实体手柄（映射按设备分别保存）：", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                connectedControllers.forEach { device ->
                                    val descriptor = controllerProfileId(device)
                                    PremiumTextButton(onClick = { selectedGamepadDescriptor = descriptor }) {
                                        Text(if (selectedGamepadDescriptor == descriptor) "✓ ${device.name}" else device.name, maxLines = 1)
                                    }
                                }
                            }
                        }
                        val selectedControllerName = connectedControllers.firstOrNull { controllerProfileId(it) == selectedGamepadDescriptor }?.name
                        Text("当前配置：${selectedControllerName ?: if (selectedGamepadDescriptor == "default") "全局默认" else selectedGamepadDescriptor}", color = Color(0xFF9BA8BC), fontSize = 11.sp)
                        PremiumTextButton(onClick = {
                            runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                                .onFailure { Toast.makeText(context, "无法打开系统蓝牙设置", Toast.LENGTH_SHORT).show() }
                        }) { Text("打开系统蓝牙设置") }
                        Text("逐项点击「学习」，再按下手柄上对应的实体按键。方向键、动作键均可重新映射；映射保存在本机。", color = Color(0xFF9BA8BC), fontSize = 12.sp)
                        gamepadTargets.forEach { target ->
                            Row(Modifier.fillMaxWidth().background(Color(0xFF1C1C1E), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(gamepadTargetLabel(target), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(if (mappedGamepadKey(target) < 0) "未映射" else KeyEvent.keyCodeToString(mappedGamepadKey(target)).removePrefix("KEYCODE_"),
                                        color = Color(0xFF9BA8BC), fontSize = 11.sp)
                                }
                                if (target in listOf("UP", "DOWN", "LEFT", "RIGHT")) {
                                    PremiumTextButton(onClick = { learningGamepadAxisTarget = target; learningGamepadTarget = null }) {
                                        Text(if (learningGamepadAxisTarget == target) "推动摇杆…" else "摇杆")
                                    }
                                }
                                PremiumTextButton(onClick = { learningGamepadTarget = target; learningGamepadAxisTarget = null }) {
                                    Text(if (learningGamepadTarget == target) "等待按键…" else "按键学习")
                                }
                            }
                        }
                        if (learningGamepadTarget != null) {
                            Text("正在学习「${gamepadTargetLabel(learningGamepadTarget!!)}」，请按下实体手柄按键。", color = Color(0xFF53E0A5), fontSize = 13.sp)
                            PremiumTextButton(onClick = { learningGamepadTarget = null }) { Text("取消学习") }
                        }
                        Text("摇杆死区：${(gamepadDeadzone * 100).toInt()}%", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        PremiumSlider(value = gamepadDeadzone, onValueChange = {
                            gamepadDeadzone = it
                            gamepadSettingsPrefs.edit().putFloat("deadzone", it).apply()
                        }, valueRange = 0.08f..0.65f)
                        if (learningGamepadAxisTarget != null) {
                            Text("正在学习「${gamepadTargetLabel(learningGamepadAxisTarget!!)}」的摇杆方向，请将摇杆推向目标方向并保持。", color = Color(0xFF53E0A5), fontSize = 13.sp)
                            PremiumTextButton(onClick = { learningGamepadAxisTarget = null }) { Text("取消摇杆学习") }
                        }
                        Text("摇杆方向映射：", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        Text("上 ${axisMappingLabel("UP")}   下 ${axisMappingLabel("DOWN")}   左 ${axisMappingLabel("LEFT")}   右 ${axisMappingLabel("RIGHT")}", color = Color(0xFF9BA8BC), fontSize = 12.sp)
                        Text("死区建议从 20%–25% 开始；数值越低，轻推越容易响应。方向键不受死区影响。", color = Color(0xFF9BA8BC), fontSize = 12.sp)
                        PremiumTextButton(onClick = {
                            if (selectedGamepadDescriptor == "default") {
                                gamepadTargets.forEach { target -> gamepadSettingsPrefs.edit().remove("key_" + target).apply() }
                                listOf("key_X", "key_Y").forEach { legacyKey -> gamepadSettingsPrefs.edit().remove(legacyKey).apply() }
                                listOf("UP", "DOWN", "LEFT", "RIGHT").forEach { target -> gamepadSettingsPrefs.edit().remove("axis_" + target).apply() }
                            } else {
                                gamepadSettingsPrefs.all.keys.filter { it.startsWith("device_${selectedGamepadDescriptor}_") }.forEach { key ->
                                    gamepadSettingsPrefs.edit().remove(key).apply()
                                }
                            }
                            learningGamepadTarget = null
                            learningGamepadAxisTarget = null
                            if (selectedGamepadDescriptor == "default") {
                                gamepadDeadzone = 0.22f
                                gamepadSettingsPrefs.edit().putFloat("deadzone", 0.22f).apply()
                            }
                        }) { Text("恢复标准默认映射") }
                    }
                }
            }

            if (!wideLayout) Row(
                Modifier.fillMaxWidth().height(72.dp).background(Color(0xFF111113)).padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("游戏库", "下载", "存档", "手柄设置", "设置").forEach { tab ->
                    var tabFocused by remember(tab) { mutableStateOf(false) }
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .onFocusChanged { tabFocused = it.isFocused }
                            .background(
                                if (tabFocused) Color(0xFF183B59) else if (selectedTab == tab) Color(0xFF242426) else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .border(
                                if (tabFocused) 2.dp else 0.dp,
                                if (tabFocused) Color(0xFF64D2FF) else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedTab = tab },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        TabIcon(tab, selectedTab == tab)
                        Text(
                            tab, color = if (selectedTab == tab) Color(0xFF64D2FF) else Color(0xFF9AA5B8),
                            fontSize = 12.sp, fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
                }
            }
        }
    } else {
        PlayerScreen(game = currentGame!!, eightDirectionMode = eightDirectionMode, onExit = { currentGame = null })
    }
}

private data class DownloadProgressUi(
    val id: Long,
    val title: String,
    val status: String,
    val downloaded: Long,
    val total: Long,
    val running: Boolean
)

private fun formatDownloadBytes(bytes: Long): String {
    if (bytes < 1024L) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}

@Composable
private fun GameDownloadPage(
    url: String,
    cachedWebView: WebView?,
    onWebViewReady: (WebView) -> Unit,
    activeDownloadIds: Set<Long>,
    onSelectFolder: () -> Unit,
    onDownloadStarted: (Long) -> Unit,
    onDownloadCancelled: (Long) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val manager = remember { context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager }
    val largeScreen = context.resources.configuration.screenWidthDp >= 720
    val sources = remember {
        mutableStateListOf<GameDownloadSource>().apply { addAll(GameDownloadSources.load(context)) }
    }
    var selectedSourceId by remember { mutableStateOf(GameDownloadSources.selectedId(context)) }
    var draftName by remember { mutableStateOf("") }
    var draftUrl by remember { mutableStateOf("") }
    var editingSourceId by remember { mutableStateOf<String?>(null) }
    var sourceError by remember { mutableStateOf<String?>(null) }
    val activeSource = sources.firstOrNull { it.id == selectedSourceId && it.enabled }
        ?: sources.firstOrNull { it.enabled }
        ?: sources.first()
    val activeUrl = activeSource.url

    LaunchedEffect(activeSource.id) {
        selectedSourceId = activeSource.id
        GameDownloadSources.select(context, activeSource.id)
    }

    var sourceManagementExpanded by remember { mutableStateOf(false) }
    var taskRows by remember { mutableStateOf(emptyList<DownloadProgressUi>()) }
    LaunchedEffect(activeDownloadIds) {
        while (true) {
            val snapshot = withContext(Dispatchers.IO) {
                activeDownloadIds.sorted().mapNotNull { id ->
                    runCatching {
                        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
                            if (!cursor.moveToFirst()) null else {
                                val titleIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                                val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                                val reasonIndex = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                                val bytesIndex = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                                val totalIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                                val statusCode = cursor.getInt(statusIndex)
                                val statusText = when (statusCode) {
                                    DownloadManager.STATUS_PENDING -> "排队中"
                                    DownloadManager.STATUS_RUNNING -> "下载中"
                                    DownloadManager.STATUS_PAUSED -> "已暂停"
                                    DownloadManager.STATUS_SUCCESSFUL -> "下载完成 · 等待校验导入"
                                    DownloadManager.STATUS_FAILED -> "下载失败（${cursor.getInt(reasonIndex)}）"
                                    else -> "状态未知"
                                }
                                DownloadProgressUi(
                                    id = id,
                                    title = cursor.getString(titleIndex) ?: "游戏下载",
                                    status = statusText,
                                    downloaded = cursor.getLong(bytesIndex).coerceAtLeast(0L),
                                    total = cursor.getLong(totalIndex).coerceAtLeast(-1L),
                                    running = statusCode == DownloadManager.STATUS_PENDING || statusCode == DownloadManager.STATUS_RUNNING || statusCode == DownloadManager.STATUS_PAUSED
                                )
                            }
                        }
                    }.getOrNull()
                }
            }
            taskRows = snapshot
            delay(1000)
        }
    }
    var webViewFocused by remember { mutableStateOf(false) }
    var browserReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Let the destination and its controls draw before constructing Chromium's WebView.
        withFrameNanos { }
        withFrameNanos { }
        browserReady = true
    }

    Column(
        Modifier.fillMaxSize().padding(
            horizontal = if (largeScreen) 18.dp else 10.dp,
            vertical = if (largeScreen) 10.dp else 4.dp
        ),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact source bar: keep the browser visible on short TV screens.
        Row(
            Modifier.fillMaxWidth()
                .background(Color(0xFF1C1C1E), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF38383A), RoundedCornerShape(16.dp))
                .padding(horizontal = if (largeScreen) 18.dp else 10.dp, vertical = if (largeScreen) 10.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("下载源", color = Color(0xFFF5F5F7), fontSize = if (largeScreen) 17.sp else 14.sp, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sources.filter { it.enabled }.forEach { source ->
                    val selected = selectedSourceId == source.id
                    PremiumTextButton(
                        onClick = {
                            selectedSourceId = source.id
                            GameDownloadSources.select(context, source.id)
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            (if (selected) "● " else "○ ") + source.name,
                            color = if (selected) Color(0xFF55DCEB) else Color(0xFFCAD5E3),
                            maxLines = 1,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            PremiumTextButton(
                onClick = { sourceManagementExpanded = !sourceManagementExpanded },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) { Text(if (sourceManagementExpanded) "收起管理" else "管理下载源", color = Color(0xFF64D2FF), fontSize = if (largeScreen) 14.sp else 12.sp) }
        }

        if (taskRows.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().height(112.dp)
                    .background(Color(0xFF111827), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF2B3B54), RoundedCornerShape(14.dp))
                    .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("下载任务 · ${taskRows.size} 个", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                taskRows.forEach { task ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(task.title, color = Color(0xFFE8EEF8), fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(task.status, color = Color(0xFF64D2FF), fontSize = 11.sp)
                            if (task.running) {
                                PremiumTextButton(onClick = {
                                    manager.remove(task.id)
                                    onDownloadCancelled(task.id)
                                }, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)) {
                                    Text("取消", color = Color(0xFFFF9A9A), fontSize = 11.sp)
                                }
                            }
                        }
                        val progress = if (task.total > 0L) (task.downloaded.toFloat() / task.total.toFloat()).coerceIn(0f, 1f) else 0f
                        Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0xFF29364B), CircleShape)) {
                            if (task.total > 0L) Box(Modifier.fillMaxWidth(progress).height(4.dp).background(Color(0xFF0A84FF), CircleShape))
                        }
                        Text(
                            if (task.total > 0L) "${(progress * 100).toInt()}% · ${formatDownloadBytes(task.downloaded)} / ${formatDownloadBytes(task.total)}"
                            else "${formatDownloadBytes(task.downloaded)} · 总大小未知",
                            color = Color(0xFF98A7BB), fontSize = 10.sp
                        )
                    }
                }
            }
        }

        if (sourceManagementExpanded) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0xFF1C1C1E), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFF38383A), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                sources.filterNot { it.builtIn }.forEach { source ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(source.name, color = Color(0xFFB8C5D6), modifier = Modifier.weight(1f), maxLines = 1, fontSize = 12.sp)
                        PremiumCheckbox(checked = source.enabled, onCheckedChange = { enabled ->
                            val index = sources.indexOfFirst { it.id == source.id }
                            if (index >= 0) {
                                sources[index] = source.copy(enabled = enabled)
                                GameDownloadSources.save(context, sources.toList())
                                if (!enabled && selectedSourceId == source.id) {
                                    val fallback = sources.firstOrNull { it.enabled }
                                    if (fallback != null) {
                                        selectedSourceId = fallback.id
                                        GameDownloadSources.select(context, fallback.id)
                                    }
                                }
                            }
                        })
                        PremiumTextButton(onClick = {
                            editingSourceId = source.id
                            draftName = source.name
                            draftUrl = source.url
                            sourceError = null
                        }) { Text("编辑", fontSize = 12.sp) }
                        PremiumTextButton(onClick = {
                            sources.removeAll { it.id == source.id }
                            if (selectedSourceId == source.id) {
                                selectedSourceId = sources.firstOrNull { it.enabled }?.id ?: "builtin-default"
                            }
                            GameDownloadSources.save(context, sources.toList())
                            GameDownloadSources.select(context, selectedSourceId)
                        }) { Text("删除", color = Color(0xFFFF9A9A), fontSize = 12.sp) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftName, onValueChange = { draftName = it },
                        modifier = Modifier.weight(0.8f), singleLine = true, label = { Text("源名称") }
                    )
                    OutlinedTextField(
                        value = draftUrl, onValueChange = { draftUrl = it },
                        modifier = Modifier.weight(1.4f), singleLine = true,
                        label = { Text("游戏下载网址（HTTP/HTTPS）") }
                    )
                }
                if (!sourceError.isNullOrBlank()) Text(sourceError!!, color = Color(0xFFFF9A9A), fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PremiumButton(onClick = {
                        val name = draftName.trim().ifBlank { "自定义下载源" }.take(40)
                        val address = draftUrl.trim()
                        if (!GameDownloadSources.isValidUrl(address)) {
                            sourceError = "网址格式不正确，请填写完整的 http:// 或 https:// 地址"
                        } else {
                            val id = editingSourceId
                            if (id == null) {
                                val source = GameDownloadSource(java.util.UUID.randomUUID().toString(), name, address)
                                sources.add(source)
                                selectedSourceId = source.id
                            } else {
                                val index = sources.indexOfFirst { it.id == id }
                                if (index >= 0) sources[index] = sources[index].copy(name = name, url = address)
                                selectedSourceId = id
                            }
                            GameDownloadSources.save(context, sources.toList())
                            GameDownloadSources.select(context, selectedSourceId)
                            draftName = ""
                            draftUrl = ""
                            editingSourceId = null
                            sourceError = null
                        }
                    }) { Text(if (editingSourceId == null) "添加下载源" else "保存修改") }
                    if (editingSourceId != null) {
                        PremiumTextButton(onClick = { editingSourceId = null; draftName = ""; draftUrl = ""; sourceError = null }) {
                            Text("取消编辑")
                        }
                    }
                    PremiumTextButton(onClick = onSelectFolder) { Text("授权监测下载目录") }
                }
                Text(
                    "网页下载完成后会自动校验并导入；浏览器下载目录需要先授权。",
                    color = Color(0xFF98A7BB), fontSize = 11.sp
                )
            }
        }

        if (browserReady) {
            AndroidView(
                modifier = Modifier.weight(1f, fill = true).fillMaxWidth()
                    .background(Color(0xFF1C1C1E), RoundedCornerShape(18.dp))
                    .border(
                        width = if (webViewFocused) 3.dp else 1.dp,
                        color = if (webViewFocused) Color(0xFF64D2FF) else Color(0xFF48484A),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .focusable()
                    .onFocusChanged { webViewFocused = it.isFocused },
                factory = { viewContext ->
                    cachedWebView ?: WebView(viewContext).apply {
                        setBackgroundColor(android.graphics.Color.rgb(28, 28, 30))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.textZoom = 100
                        settings.defaultFontSize = 16
                        settings.minimumFontSize = 12
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                        isFocusable = true
                        isFocusableInTouchMode = true
                        descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, pageUrl: String?) {
                                super.onPageFinished(view, pageUrl)
                                val navigationScript = """
                                    (function() {
                                      const nodes = document.querySelectorAll('a,button,input,textarea,select,[role="button"],[onclick],[tabindex]');
                                      nodes.forEach(function(el) {
                                        if (el.tabIndex < 0) el.tabIndex = 0;
                                        el.style.scrollMargin = '24px';
                                      });
                                      if (!document.getElementById('xiaoli-tv-focus-style')) {
                                        const style = document.createElement('style');
                                        style.id = 'xiaoli-tv-focus-style';
                                        style.textContent = ':focus-visible{outline:3px solid #168BFF!important;outline-offset:3px!important;border-radius:6px} input,textarea{color:#111!important;background-color:#fff!important;caret-color:#168BFF!important}';
                                        document.head.appendChild(style);
                                      }
                                      document.addEventListener('focusin', function(event) {
                                        const el = event.target;
                                        if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) {
                                          setTimeout(function(){ el.scrollIntoView({block:'center',inline:'nearest',behavior:'smooth'}); }, 120);
                                        }
                                      }, true);
                                    })();
                                """.trimIndent()
                                view.evaluateJavascript(navigationScript, null)
                            }
                        }
                        webChromeClient = WebChromeClient()
                        setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
                            runCatching {
                                val fileName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType).ifBlank { "FC_" + System.currentTimeMillis() + ".nes" }
                                val request = DownloadManager.Request(Uri.parse(downloadUrl))
                                    .setTitle(fileName)
                                    .setDescription("小李游戏厅正在下载游戏，完成后自动校验并加入游戏库")
                                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    .setAllowedOverMetered(true)
                                    .setAllowedOverRoaming(false)
                                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "XiaoLiGameHall/$fileName")
                                if (!userAgent.isNullOrBlank()) request.addRequestHeader("User-Agent", userAgent)
                                CookieManager.getInstance().getCookie(downloadUrl)?.let { request.addRequestHeader("Cookie", it) }
                                onDownloadStarted(manager.enqueue(request))
                            }.onFailure { onMessage("无法启动下载：${it.localizedMessage ?: "未知错误"}") }
                        }
                        tag = activeUrl
                        loadUrl(activeUrl)
                        onWebViewReady(this)
                    }
                },
                update = { webView ->
                    // A source change should trigger one navigation, not a duplicate load on recomposition.
                    if (webView.tag != activeUrl) {
                        webView.tag = activeUrl
                        webView.loadUrl(activeUrl)
                    }
                }
            )
        } else {
            Box(
                Modifier.weight(1f, fill = true).fillMaxWidth()
                    .background(Color(0xFF1C1C1E), RoundedCornerShape(18.dp))
                    .border(1.dp, Color(0xFF48484A), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("正在准备下载页面", color = Color(0xFFF5F5F7), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("下载源和页面控件已就绪", color = Color(0xFF98989D), fontSize = 12.sp)
                }
            }
        }
    }
}

private fun cleanGameName(file: File): String {
    val raw = file.nameWithoutExtension
    return raw.replace(Regex("(?i)^\\s*(FC|NES)[ _-]*"), "").trim().ifBlank { raw }
}

private fun queryName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

private fun normalizedNesFileName(name: String): String {
    val leaf = name.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('\\')
    val base = leaf.substringBeforeLast('.', leaf).trim().ifBlank { "FC_" + System.currentTimeMillis() }
    val safeBase = base.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100)
    return "$safeBase.nes"
}

private fun uniqueFile(dir: File, name: String): File {
    val base = name.substringBeforeLast('.', name)
    val ext = name.substringAfterLast('.', "nes")
    var file = File(dir, name)
    var i = 2
    while (file.exists()) file = File(dir, "$base ($i).$ext").also { i++ }
    return file
}

private const val GAME_DOWNLOAD_URL = "https://www.games12345.com/games/index.php?query=%E5%9D%A6%E5%85%8B"

private const val A = 1
private const val B = 2
private const val SELECT = 4
private const val START = 8
private const val UP = 16
private const val DOWN = 32
private const val LEFT = 64
private const val RIGHT = 128

private data class CheatEntry(
    val name: String,
    val code: String,
    val enabled: Boolean = true,
    val source: String = "",
    val romCrc32: String = "",
    val verified: Boolean = false
)

internal fun cheatCodeType(value: String): String? {
    val code = value.trim().uppercase()
    val rawRam = Regex("^[0-9A-F]{4}:[0-9A-F]{2}$")
    val rawCompare = Regex("^[0-9A-F]{4}\\?[0-9A-F]{2}:[0-9A-F]{2}$")
    val gameGenie = Regex("^[APZLGITYEOXUKSVN]{6}([APZLGITYEOXUKSVN]{2})?$")
    val proActionReplay = Regex("^[0-9A-F]{8}$")
    return when {
        rawRam.matches(code) || rawCompare.matches(code) -> "RAM"
        gameGenie.matches(code) -> "Game Genie"
        proActionReplay.matches(code) -> "Pro Action Replay"
        else -> null
    }
}

internal fun cheatFormatError(value: String): String? =
    if (cheatCodeType(value) != null) null
    else "FCEUmm 格式不匹配：Game Genie 6/8 位、PAR 8 位十六进制、RAM 为 AAAA:VV 或 AAAA?CC:VV"

@Composable
private fun PlayerScreen(game: File, eightDirectionMode: Boolean = true, onExit: () -> Unit) {
    val context = LocalContext.current
    val engine = remember(game.absolutePath) { GameEngineFacade(context, game) }
    val isArcadeGame = game.extension.equals("zip", true)
    var gameRomCrc32 by remember(game.absolutePath) { mutableStateOf<String?>(null) }
    LaunchedEffect(game.absolutePath) {
        if (!isArcadeGame) {
            gameRomCrc32 = withContext(Dispatchers.IO) {
                runCatching { NesGameCatalog.identify(context, game).crc32 }.getOrNull()
            }
        }
    }
    val pressed = remember { mutableStateMapOf<String, Boolean>() }
    val oneShotHandler = remember(game.absolutePath) { Handler(Looper.getMainLooper()) }
    val oneShotHeld = remember(game.absolutePath) { mutableSetOf<String>() }
    val oneShotReleaseCallbacks = remember(game.absolutePath) { mutableMapOf<String, Runnable>() }
    val bits = remember { AtomicInteger(0) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCheats by remember { mutableStateOf(false) }
    var showControlSettings by remember { mutableStateOf(false) }
    var showGamepadMapping by remember { mutableStateOf(false) }
    var learningGamepadTarget by remember { mutableStateOf<String?>(null) }
    var learningGamepadAxisTarget by remember { mutableStateOf<String?>(null) }
    var selectedGamepadDescriptor by remember { mutableStateOf("default") }
    var showVideoLayoutSettings by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var toolbarExpanded by remember { mutableStateOf(false) }
    var showPauseMenu by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var pauseMessage by remember { mutableStateOf("游戏已暂停") }
    val controlPrefs = remember { context.getSharedPreferences("control_settings", Context.MODE_PRIVATE) }
    val gamepadPrefs = remember {
        context.getSharedPreferences("gamepad_map_global", Context.MODE_PRIVATE)
    }
    val gamepadOverridePrefs = remember(game.absolutePath) {
        context.getSharedPreferences("gamepad_map_override_${game.absolutePath.hashCode()}", Context.MODE_PRIVATE)
    }
    var gamepadDeadzone by remember { mutableStateOf(gamepadPrefs.getFloat("deadzone", 0.22f).coerceIn(0.08f, 0.65f)) }
    val gamepadTargets = listOf("UP", "DOWN", "LEFT", "RIGHT", "A", "B", "C", "D", "L", "R", "START", "SELECT")
    fun defaultGamepadKey(target: String): Int = when (target) {
        "UP" -> KeyEvent.KEYCODE_DPAD_UP
        "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
        "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
        "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "A" -> KeyEvent.KEYCODE_BUTTON_A
        "B" -> KeyEvent.KEYCODE_BUTTON_B
        "C" -> KeyEvent.KEYCODE_BUTTON_X
        "D" -> KeyEvent.KEYCODE_BUTTON_Y
        "L" -> KeyEvent.KEYCODE_BUTTON_L1
        "R" -> KeyEvent.KEYCODE_BUTTON_R1
        "START" -> KeyEvent.KEYCODE_BUTTON_START
        else -> KeyEvent.KEYCODE_BUTTON_SELECT
    }
    fun controllerProfileId(device: InputDevice?): String =
        device?.descriptor?.takeIf { it.isNotBlank() } ?: device?.name?.takeIf { it.isNotBlank() } ?: "default"
    fun mappedGamepadKey(target: String, descriptor: String = selectedGamepadDescriptor): Int {
        val legacyTarget = when (target) { "C" -> "X"; "D" -> "Y"; else -> null }
        val gameOverride = if (descriptor == "default") Int.MIN_VALUE else gamepadOverridePrefs.getInt("device_${descriptor}_key_${target}", Int.MIN_VALUE)
        if (gameOverride != Int.MIN_VALUE) return gameOverride
        if (descriptor != "default" && legacyTarget != null) {
            val legacyGameOverride = gamepadOverridePrefs.getInt("device_${descriptor}_key_${legacyTarget}", Int.MIN_VALUE)
            if (legacyGameOverride != Int.MIN_VALUE) return legacyGameOverride
        }
        val deviceDefault = if (descriptor == "default") Int.MIN_VALUE else gamepadPrefs.getInt("device_${descriptor}_key_${target}", Int.MIN_VALUE)
        if (deviceDefault != Int.MIN_VALUE) return deviceDefault
        if (descriptor != "default" && legacyTarget != null) {
            val legacyDeviceDefault = gamepadPrefs.getInt("device_${descriptor}_key_${legacyTarget}", Int.MIN_VALUE)
            if (legacyDeviceDefault != Int.MIN_VALUE) return legacyDeviceDefault
        }
        val globalDefault = gamepadPrefs.getInt("key_" + target, Int.MIN_VALUE)
        if (globalDefault != Int.MIN_VALUE) return globalDefault
        if (legacyTarget != null) {
            val legacyGlobalDefault = gamepadPrefs.getInt("key_" + legacyTarget, Int.MIN_VALUE)
            if (legacyGlobalDefault != Int.MIN_VALUE) return legacyGlobalDefault
        }
        return defaultGamepadKey(target)
    }
    fun gamepadKeyLabel(target: String): String {
        val code = mappedGamepadKey(target)
        return if (code < 0) "未设置" else KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    }
    var turboRate by remember { mutableStateOf(controlPrefs.getInt("turbo_rate", 10).coerceIn(5, 30)) }
    BackHandler {
        when {
            toolbarExpanded -> toolbarExpanded = false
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
    var cheatApplyToken by remember { mutableStateOf(0) }
    var cheatDraftName by remember { mutableStateOf("") }
    var cheatDraftCode by remember { mutableStateOf("") }
    var cheatDraftSource by remember { mutableStateOf("") }
    var cheatDraftError by remember { mutableStateOf<String?>(null) }
    val cheatPrefs = remember { context.getSharedPreferences("game_cheats", Context.MODE_PRIVATE) }
    val cheatKey = remember(game.absolutePath) { game.absolutePath }
    var globalOpacity by remember { mutableStateOf(controlPrefs.getFloat("global_opacity", 0.78f).coerceIn(0.15f, 1f)) }
    var videoFilter by remember { mutableStateOf(controlPrefs.getInt("video_filter", 0).coerceIn(0, 10)) }
    val layoutPrefix = remember(game.absolutePath) { "game_" + game.absolutePath.hashCode() }
    var controlMode by remember(game.absolutePath) {
        mutableStateOf(controlPrefs.getString(layoutPrefix + "_control_mode", "thumb") ?: "thumb")
    }
    // Physical Bluetooth/USB gamepads automatically replace on-screen touch controls.
    var physicalControllerConnected by remember(game.absolutePath) { mutableStateOf(false) }
    LaunchedEffect(game.absolutePath) {
        while (true) {
            val connected = android.view.InputDevice.getDeviceIds().asSequence()
                .mapNotNull { android.view.InputDevice.getDevice(it) }
                .any { device ->
                    !device.isVirtual && (
                        (device.sources and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD ||
                        (device.sources and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
                    )
                }
            physicalControllerConnected = connected
            delay(700)
        }
    }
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
        if (pressed["AXIS_UP"] == true) value = value or UP
        if (pressed["AXIS_DOWN"] == true) value = value or DOWN
        if (pressed["AXIS_LEFT"] == true) value = value or LEFT
        if (pressed["AXIS_RIGHT"] == true) value = value or RIGHT
        bits.set(value)
        engine.setTurboMask((if (pressed["A"] == true) B else 0) or (if (pressed["B"] == true) A else 0))
        engine.setPad1(value)
    }

    DisposableEffect(game) {
        val axisKeys = listOf("AXIS_UP", "AXIS_DOWN", "AXIS_LEFT", "AXIS_RIGHT")
        fun defaultAxisMapping(target: String): String = when (target) { "LEFT" -> "X-"; "RIGHT" -> "X+"; "UP" -> "Y-"; else -> "Y+" }
        fun mappedAxisMapping(target: String, descriptor: String): String {
            val gameOverride = if (descriptor == "default") null else gamepadOverridePrefs.getString("device_${descriptor}_axis_${target}", null)
            if (gameOverride != null) return gameOverride
            val scoped = if (descriptor == "default") null else gamepadPrefs.getString("device_${descriptor}_axis_${target}", null)
            return scoped ?: gamepadPrefs.getString("axis_" + target, defaultAxisMapping(target)) ?: defaultAxisMapping(target)
        }
        GamepadInputRouter.keyListener = null
        GamepadInputRouter.deviceKeyListener = { device, keyCode, isDown ->
            val descriptor = controllerProfileId(device)
            selectedGamepadDescriptor = descriptor
            val isDpadNavigationKey = keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
                keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
                keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == KeyEvent.KEYCODE_ENTER
            val uiOverlayNeedsFocus = showPauseMenu || showCheats || showControlSettings ||
                showGamepadMapping || showVideoLayoutSettings || showExitConfirm || toolbarExpanded
            if (learningGamepadTarget != null && isDown) {
                val target = learningGamepadTarget!!
                gamepadTargets.forEach { existing ->
                    if (mappedGamepadKey(existing, descriptor) == keyCode) {
                        gamepadOverridePrefs.edit().putInt("device_${descriptor}_key_${existing}", -1).apply()
                    }
                }
                gamepadOverridePrefs.edit().putInt("device_${descriptor}_key_${target}", keyCode).apply()
                learningGamepadTarget = null
                Toast.makeText(context, "已学习：${KeyEvent.keyCodeToString(keyCode)} → ${target}", Toast.LENGTH_SHORT).show()
                true
            } else if (isDpadNavigationKey && uiOverlayNeedsFocus) {
                // Let Android TV / keyboard focus move through pause, settings, cheat and confirmation dialogs.
                false
            } else {
                val target = gamepadTargets.firstOrNull { mappedGamepadKey(it, descriptor) == keyCode }
                if (target != null) {
                    val key = when (target) {
                        "A", "B", "C", "D" -> target
                        "L" -> "SELECT"
                        "R" -> "START"
                        else -> target
                    }
                    if (target == "C" || target == "D") {
                        // C/D are tap buttons on the virtual panel: emit one short pulse per physical press.
                        if (isDown) {
                            if (oneShotHeld.add(target)) {
                                // Match TapButton: a short 90 ms pulse, independent of how long the physical key is held.
                                oneShotReleaseCallbacks.remove(target)?.let { oneShotHandler.removeCallbacks(it) }
                                update(target, true, 0)
                                val release = Runnable {
                                    update(target, false, 0)
                                    oneShotReleaseCallbacks.remove(target)
                                }
                                oneShotReleaseCallbacks[target] = release
                                oneShotHandler.postDelayed(release, 90L)
                            }
                        } else {
                            oneShotHeld.remove(target)
                        }
                    } else {
                        update(key, isDown, 0)
                    }
                    true
                } else false
            }
        }
        GamepadInputRouter.axisListener = null
        GamepadInputRouter.deviceAxisListener = { device, rawX, rawY ->
            val descriptor = controllerProfileId(device)
            selectedGamepadDescriptor = descriptor
            val x = rawX.coerceIn(-1f, 1f)
            val y = rawY.coerceIn(-1f, 1f)
            val learningTarget = learningGamepadAxisTarget
            if (learningTarget != null) {
                if (kotlin.math.max(kotlin.math.abs(x), kotlin.math.abs(y)) >= 0.65f) {
                    val mapping = if (kotlin.math.abs(x) >= kotlin.math.abs(y)) "X" + if (x < 0f) "-" else "+"
                        else "Y" + if (y < 0f) "-" else "+"
                    listOf("UP", "DOWN", "LEFT", "RIGHT").filter { it != learningTarget }.forEach { existing ->
                        if (mappedAxisMapping(existing, descriptor) == mapping) {
                            gamepadOverridePrefs.edit().putString("device_${descriptor}_axis_${existing}", "disabled").apply()
                        }
                    }
                    gamepadOverridePrefs.edit().putString("device_${descriptor}_axis_${learningTarget}", mapping).apply()
                    learningGamepadAxisTarget = null
                    Toast.makeText(context, "本游戏摇杆方向已保存：$mapping", Toast.LENGTH_SHORT).show()
                }
                true
            } else {
            axisKeys.forEach { pressed[it] = false }
            listOf("UP", "DOWN", "LEFT", "RIGHT").forEach { target ->
                val mapping = mappedAxisMapping(target, descriptor)
                val active = when (mapping) {
                    "X-" -> x < -gamepadDeadzone
                    "X+" -> x > gamepadDeadzone
                    "Y-" -> y < -gamepadDeadzone
                    "Y+" -> y > gamepadDeadzone
                    else -> false
                }
                pressed["AXIS_" + target] = active
            }
            update("AXIS_REFRESH", false, 0)
            true
            }
        }
        onDispose {
            GamepadInputRouter.keyListener = null
            GamepadInputRouter.axisListener = null
            GamepadInputRouter.deviceKeyListener = null
            GamepadInputRouter.deviceAxisListener = null
            axisKeys.forEach { pressed[it] = false }
            oneShotReleaseCallbacks.values.toList().forEach { oneShotHandler.removeCallbacks(it) }
            oneShotReleaseCallbacks.clear()
            oneShotHeld.clear()
            listOf("A", "B", "C", "D").forEach { update(it, false, 0) }
            update("START", false, 0)
            update("SELECT", false, 0)
            axisKeys.forEach { pressed.remove(it) }
        }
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
                            item.optBoolean("enabled", true),
                            item.optString("source", ""),
                            item.optString("romCrc32", ""),
                            item.optBoolean("verified", false)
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
            cheatApplyToken++
        } else error = engine.lastError().ifBlank { "游戏加载失败" }
    }
    LaunchedEffect(game.absolutePath, loaded, gameRomCrc32, cheatApplyToken) {
        if (!loaded || gameRomCrc32.isNullOrBlank() || isArcadeGame) return@LaunchedEffect
        engine.resetCheats()
        cheatEntries.forEachIndexed { index, entry ->
            val versionMatches = entry.romCrc32.isNotBlank() && entry.romCrc32.equals(gameRomCrc32, true)
            if (entry.enabled && versionMatches && entry.source.isNotBlank() && cheatFormatError(entry.code) == null) {
                engine.setCheat(index, true, entry.code)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { engine.setPaused(false); engine.setPad1(0); engine.setTurboMask(0); engine.unload() }
    }

    val toolbarFocusRequester = remember { FocusRequester() }
    LaunchedEffect(game.absolutePath) {
        delay(250)
        runCatching { toolbarFocusRequester.requestFocus() }
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).background(Color.Black)) {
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
            if (!physicalControllerConnected) {
            if (!editMode) {
                if (controlMode == "physical") {
                    PhysicalDpad(
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 18.dp),
                        opacity = globalOpacity,
                        scale = buttonScale["JOYSTICK"] ?: 1f,
                        onDirection = { name, down -> update(name, down, 0) }
                    )
                } else {
                    ThumbDirectionArea(
                        modifier = Modifier.align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .fillMaxWidth(0.5f),
                        opacity = globalOpacity,
                        eightDirectionMode = eightDirectionMode,
                        onDirection = { name, down -> update(name, down, 0) }
                    )
                }
            }
            Column(
                Modifier.align(Alignment.BottomEnd).padding(end = if (wideLayout) 26.dp else 22.dp, bottom = if (wideLayout) 72.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // A/B hold-to-fire/jump; C/D are short single-action pulses.
                if (controlMode == "physical") {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PhysicalActionButton("A", Color(0xFFB53A34), opacity = globalOpacity, scale = buttonScale["A"] ?: 1f) { down -> update("A", down, B) }
                        PhysicalActionButton("B", Color(0xFFD9A93E), opacity = globalOpacity, scale = buttonScale["B"] ?: 1f) { down -> update("B", down, B) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PhysicalActionButton("C", Color(0xFF2F63B8), opacity = globalOpacity, tap = true, scale = buttonScale["C"] ?: 1f) { down -> update("C", down, A) }
                        PhysicalActionButton("D", Color(0xFF32945B), opacity = globalOpacity, tap = true, scale = buttonScale["D"] ?: 1f) { down -> update("D", down, A) }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HoldButton("A", Color(0xFFB53A34), opacity = globalOpacity, scale = buttonScale["A"] ?: 1f, touchScale = buttonTouchScale["A"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["A"] ?: Offset.Zero).x.dp, y = (controlOffsets["A"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("A", it) }, buttonTouchBounds = buttonTouchBounds, onButtonSlide = { key, down -> update(key, down, 0) }, onBoundsChanged = { buttonTouchBounds["A"] = it }) { down -> update("A", down, B) }
                        HoldButton("B", Color(0xFFD9A93E), opacity = globalOpacity, scale = buttonScale["B"] ?: 1f, touchScale = buttonTouchScale["B"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["B"] ?: Offset.Zero).x.dp, y = (controlOffsets["B"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("B", it) }, buttonTouchBounds = buttonTouchBounds, onButtonSlide = { key, down -> update(key, down, 0) }, onBoundsChanged = { buttonTouchBounds["B"] = it }) { down -> update("B", down, B) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TapButton("C", Color(0xFF2F63B8), opacity = globalOpacity, scale = buttonScale["C"] ?: 1f, touchScale = buttonTouchScale["C"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["C"] ?: Offset.Zero).x.dp, y = (controlOffsets["C"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("C", it) }) { down -> update("C", down, A) }
                        TapButton("D", Color(0xFF32945B), opacity = globalOpacity, scale = buttonScale["D"] ?: 1f, touchScale = buttonTouchScale["D"] ?: 1.25f, modifier = Modifier.offset(x = (controlOffsets["D"] ?: Offset.Zero).x.dp, y = (controlOffsets["D"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("D", it) }) { down -> update("D", down, A) }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = if (wideLayout) 8.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HoldButton("SELECT", Color(0xCC3A3F46), small = true, opacity = globalOpacity, scale = buttonScale["SELECT"] ?: 1f, modifier = Modifier.offset(x = (controlOffsets["SELECT"] ?: Offset.Zero).x.dp, y = (controlOffsets["SELECT"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("SELECT", it) }) { down -> update("SELECT", down, SELECT) }
                HoldButton("START", Color(0xCC3A3F46), small = true, opacity = globalOpacity, scale = buttonScale["START"] ?: 1f, modifier = Modifier.offset(x = (controlOffsets["START"] ?: Offset.Zero).x.dp, y = (controlOffsets["START"] ?: Offset.Zero).y.dp), editMode = editMode, onMove = { moveControl("START", it) }) { down -> update("START", down, START) }
            }
            } // Hide touch controls while a physical gamepad is connected.
        } else {
            Text(error ?: if (isArcadeGame) "正在启动街机模拟核心…" else "正在启动 FC 模拟核心…", color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        if (toolbarExpanded) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(8.dp).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GameToolbarButton("暂停") { isPaused = true; engine.setPaused(true); showPauseMenu = true }
                GameToolbarButton(if (editMode) "完成编辑" else "控制布局") { editMode = !editMode }
                GameToolbarButton("画面布局") { showVideoLayoutSettings = true }
                GameToolbarButton("设置") { showControlSettings = true }
                if (!isArcadeGame) GameToolbarButton("金手指") { showCheats = true }
                GameToolbarButton("退出", Color(0xFFFF8A8A)) { showExitConfirm = true }
                GameToolbarButton("收起 ▾") { toolbarExpanded = false }
            }
        } else {
            var triangleFocused by remember { mutableStateOf(false) }
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp)
                    .focusRequester(toolbarFocusRequester)
                    .onFocusChanged { triangleFocused = it.isFocused }
                    .background(
                        if (triangleFocused) Color(0xFF183B59) else Color(0xE61C1C1E),
                        RoundedCornerShape(15.dp)
                    )
                    .border(
                        if (triangleFocused) 3.dp else 1.dp,
                        if (triangleFocused) Color(0xFF64D2FF) else Color(0xFF48484A),
                        RoundedCornerShape(15.dp)
                    )
                    .clickable { toolbarExpanded = true },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(21.dp)) {
                    val stroke = 2.4.dp.toPx()
                    drawLine(Color(0xFFF5F5F7), Offset(size.width * 0.18f, size.height * 0.28f),
                        Offset(size.width * 0.82f, size.height * 0.28f), stroke, cap = StrokeCap.Round)
                    drawLine(Color(0xFFF5F5F7), Offset(size.width * 0.18f, size.height * 0.50f),
                        Offset(size.width * 0.82f, size.height * 0.50f), stroke, cap = StrokeCap.Round)
                    drawLine(Color(0xFFF5F5F7), Offset(size.width * 0.18f, size.height * 0.72f),
                        Offset(size.width * 0.62f, size.height * 0.72f), stroke, cap = StrokeCap.Round)
                }
            }
        }
        if (showPauseMenu) {
            PremiumAlertDialog(
                onDismissRequest = { showPauseMenu = false; isPaused = false; engine.setPaused(false) },
                title = { Text("游戏已暂停") },
                text = { Text(pauseMessage) },
                confirmButton = {
                    PremiumTextButton(onClick = {
                        showPauseMenu = false
                        isPaused = false
                        engine.setPaused(false)
                    }) { Text("继续游戏") }
                },
                dismissButton = {
                    Row {
                        PremiumTextButton(onClick = {
                            val saveFile = File(context.filesDir, "saves/" + game.nameWithoutExtension + ".slot0.state")
                            saveFile.parentFile?.mkdirs()
                            engine.saveState(0, saveFile)
                            pauseMessage = if (saveFile.exists() && saveFile.length() > 0) "即时存档已保存" else "存档失败，请检查存储空间"
                        }) { Text("存档") }
                        PremiumTextButton(onClick = {
                            val saveFile = File(context.filesDir, "saves/" + game.nameWithoutExtension + ".slot0.state")
                            pauseMessage = if (saveFile.exists() && engine.loadState(0, saveFile)) "即时存档已读取" else "没有可读取的即时存档"
                        }) { Text("读档") }
                        PremiumTextButton(onClick = {
                            showPauseMenu = false
                            showExitConfirm = true
                        }) { Text("退出") }
                    }
                }
            )
        }
        if (showExitConfirm) {
            PremiumAlertDialog(
                onDismissRequest = { showExitConfirm = false; if (isPaused) showPauseMenu = true },
                title = { Text("退出当前游戏？") },
                text = { Text("退出后将返回游戏列表。") },
                confirmButton = {
                    PremiumTextButton(onClick = {
                        showExitConfirm = false
                        onExit()
                    }) { Text("退出") }
                },
                dismissButton = {
                    PremiumTextButton(onClick = { showExitConfirm = false; if (isPaused) showPauseMenu = true }) { Text("继续游戏") }
                }
            )
        }
        if (showControlSettings) {
            PremiumAlertDialog(
                onDismissRequest = { showControlSettings = false },
                title = { Text("控制器设置") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("操作模式", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PremiumTextButton(onClick = {
                                controlMode = "thumb"
                                controlPrefs.edit().putString(layoutPrefix + "_control_mode", controlMode).apply()
                            }) { Text((if (controlMode == "thumb") "● " else "○ ") + "触摸滑动") }
                            PremiumTextButton(onClick = {
                                controlMode = "physical"
                                controlPrefs.edit().putString(layoutPrefix + "_control_mode", controlMode).apply()
                            }) { Text((if (controlMode == "physical") "● " else "○ ") + "屏幕十字键") }
                        }
                        Text(if (controlMode == "physical") "屏幕固定十字方向键与凸起 A/B/C/D 按钮；可直接用手指操作，也可连接实体手柄。A/B 按住连发，C/D 单次触发。" else "左半屏为大面积触摸方向区：手指滑动控制角色。", fontSize = 12.sp, color = Color(0xFF9CA8BA))
                        Text("全局透明度：" + (globalOpacity * 100).toInt() + "%")
                        PremiumSlider(
                            value = globalOpacity,
                            onValueChange = {
                                globalOpacity = it
                                controlPrefs.edit().putFloat("global_opacity", it).apply()
                            },
                            valueRange = 0.15f..1f
                        )
                        Text("连发速度：" + turboRate + " 次/秒", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        PremiumSlider(
                            value = turboRate.toFloat(),
                            onValueChange = {
                                turboRate = it.toInt().coerceIn(5, 30)
                                controlPrefs.edit().putInt("turbo_rate", turboRate).apply()
                                engine.setTurboRate(turboRate)
                            },
                            valueRange = 5f..30f,
                            steps = 24
                        )
                        Text("右侧按键尺寸（分别调整大小，不影响全局透明度）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("左半屏为隐形拇指感应区：滑动方向控制角色，触点显示指纹反馈。", fontSize = 12.sp, color = Color(0xFF9CA8BA))
                        PremiumTextButton(onClick = {
                            showControlSettings = false
                            showGamepadMapping = true
                        }) { Text("蓝牙手柄按键映射与学习  →") }
                        listOf("A", "B", "C", "D", "START", "SELECT", "JOYSTICK").forEach { key ->
                            val value = buttonScale[key] ?: 1f
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (key == "JOYSTICK") "方向键" else key, modifier = Modifier.width(82.dp), fontSize = 13.sp)
                                PremiumSlider(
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
                                PremiumSlider(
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
                        PremiumTextButton(onClick = {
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
                        PremiumTextButton(onClick = {
                            showControlSettings = false
                            showVideoLayoutSettings = true
                        }) { Text("打开游戏画面布局调试  →") }
                        Text("画面滤镜（默认原始像素）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        listOf("原始像素", "扫描线", "CRT", "点阵", "XBR", "HQ2X", "HQ4X", "XBR+点阵", "4XBR", "4XBR+点阵", "HQ4X+点阵").forEachIndexed { index, name ->
                            PremiumTextButton(onClick = {
                                videoFilter = index
                                controlPrefs.edit().putInt("video_filter", index).apply()
                                engine.setVideoFilter(index)
                            }) {
                                Text((if (videoFilter == index) "✓ " else "") + name)
                            }
                        }
                    }
                },
                confirmButton = { PremiumTextButton(onClick = { showControlSettings = false }) { Text("完成") } }
            )
        }
        if (showGamepadMapping) {
            val connectedNames = buildList<String> {
                InputDevice.getDeviceIds().forEach { id ->
                    val device = InputDevice.getDevice(id)
                    if (device != null) {
                        val sources = device.sources
                        val isController =
                            (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                            (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                        if (isController) add(device.name)
                    }
                }
            }.distinct()
            PremiumAlertDialog(
                onDismissRequest = { showGamepadMapping = false; learningGamepadTarget = null; learningGamepadAxisTarget = null },
                title = { Text("蓝牙 / USB 手柄映射") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            if (connectedNames.isEmpty()) "尚未检测到实体游戏手柄。请先在 Android 蓝牙设置中配对并连接。" else "已识别手柄：" + connectedNames.joinToString("、"),
                            color = if (connectedNames.isEmpty()) Color(0xFFB7791F) else Color(0xFF16834A),
                            fontSize = 12.sp
                        )
                        Text("本游戏按键覆盖：只影响当前游戏，优先于全局和手柄默认映射。点击学习后按下实体按键即可。", fontSize = 12.sp)
                        gamepadTargets.forEach { target ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when (target) {
                                        "UP" -> "方向上"; "DOWN" -> "方向下"; "LEFT" -> "方向左"; "RIGHT" -> "方向右"
                                        "A" -> "面板 A（连发射击）"; "B" -> "面板 B（连发跳跃）"; "C" -> "面板 C（单发射击）"; "D" -> "面板 D（单次跳跃）"
                                        "L" -> "肩键 L"; "R" -> "肩键 R"; "START" -> "开始"; else -> "选择"
                                    },
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(gamepadKeyLabel(target), fontSize = 11.sp, color = Color(0xFF7B8798), modifier = Modifier.padding(end = 8.dp))
                                if (target in listOf("UP", "DOWN", "LEFT", "RIGHT")) {
                                    PremiumTextButton(onClick = { learningGamepadAxisTarget = target; learningGamepadTarget = null }) {
                                        Text(if (learningGamepadAxisTarget == target) "推动摇杆…" else "摇杆")
                                    }
                                }
                                PremiumTextButton(onClick = { learningGamepadTarget = target; learningGamepadAxisTarget = null }) {
                                    Text(if (learningGamepadTarget == target) "等待按键…" else "按键学习")
                                }
                            }
                        }
                        if (learningGamepadTarget != null) {
                            Text("正在等待输入：${learningGamepadTarget}。按下实体手柄按键即可完成。", color = Color(0xFF16834A), fontSize = 12.sp)
                            PremiumTextButton(onClick = { learningGamepadTarget = null }) { Text("取消学习") }
                        }
                        if (learningGamepadAxisTarget != null) {
                            Text("正在学习本游戏的「${learningGamepadAxisTarget}」摇杆方向，请推向目标方向并保持。", color = Color(0xFF16834A), fontSize = 12.sp)
                            PremiumTextButton(onClick = { learningGamepadAxisTarget = null }) { Text("取消摇杆学习") }
                        }
                        Text("摇杆灵敏度 / 死区：" + (gamepadDeadzone * 100).toInt() + "%", fontSize = 12.sp)
                        PremiumSlider(
                            value = gamepadDeadzone,
                            onValueChange = {
                                gamepadDeadzone = it
                                gamepadPrefs.edit().putFloat("deadzone", it).apply()
                            },
                            valueRange = 0.15f..0.85f
                        )
                        Text("左摇杆和摇杆帽控制方向；十字键也可直接控制方向。死区可调，避免轻微漂移。", fontSize = 11.sp, color = Color(0xFF7B8798))
                        PremiumTextButton(onClick = {
                            gamepadOverridePrefs.edit().clear().apply()
                            learningGamepadTarget = null
                            learningGamepadAxisTarget = null
                        }) { Text("清除本游戏映射覆盖") }
                    }
                },
                confirmButton = { PremiumTextButton(onClick = { showGamepadMapping = false; learningGamepadTarget = null; learningGamepadAxisTarget = null }) { Text("完成") } }
            )
        }
        if (showVideoLayoutSettings) {
            PremiumAlertDialog(
                onDismissRequest = { showVideoLayoutSettings = false },
                title = { Text("游戏画面布局调试") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("画面显示模式", fontWeight = FontWeight.SemiBold)
                        listOf("4:3 完整显示（推荐）", "全屏拉伸（会改变比例）", "保持比例铺满（会裁切边缘）").forEachIndexed { index, label ->
                            PremiumTextButton(onClick = {
                                videoLayoutMode = index
                                controlPrefs.edit().putInt(layoutPrefix + "_video_mode", index).apply()
                                applyVideoLayout()
                            }) { Text((if (videoLayoutMode == index) "● " else "○ ") + label) }
                        }
                        VideoLayoutPreview(
                            mode = videoLayoutMode,
                            zoom = videoZoom,
                            offsetX = videoOffsetX,
                            offsetY = videoOffsetY,
                            viewportAspect = context.resources.displayMetrics.widthPixels.toFloat() /
                                context.resources.displayMetrics.heightPixels.coerceAtLeast(1).toFloat()
                        )
                        Text("画面缩放：" + (videoZoom * 100).toInt() + "%")
                        PremiumSlider(value = videoZoom, onValueChange = {
                            videoZoom = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_zoom", it).apply()
                            applyVideoLayout()
                        }, valueRange = 0.5f..2f)
                        Text("水平位置：" + (videoOffsetX * 100).toInt() + "%")
                        PremiumSlider(value = videoOffsetX, onValueChange = {
                            videoOffsetX = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_x", it).apply()
                            applyVideoLayout()
                        }, valueRange = -0.5f..0.5f)
                        Text("垂直位置：" + (videoOffsetY * 100).toInt() + "%")
                        PremiumSlider(value = videoOffsetY, onValueChange = {
                            videoOffsetY = it
                            controlPrefs.edit().putFloat(layoutPrefix + "_video_y", it).apply()
                            applyVideoLayout()
                        }, valueRange = -0.5f..0.5f)
                        PremiumTextButton(onClick = {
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
                        Text(
                            if (videoLayoutMode == 2) "注意：铺满会裁掉上下或左右边缘，可能切掉底部生命数、分数和状态信息。建议优先使用 4:3 完整显示。"
                            else if (videoLayoutMode == 1) "拉伸会改变原始 4:3 比例，人物和物体可能变宽或变高。"
                            else "当前模式完整保留游戏画面；电视两侧或上下可能出现留边。",
                            fontSize = 11.sp,
                            color = Color(0xFFAEAEB2)
                        )
                    }
                },
                confirmButton = { PremiumTextButton(onClick = { showVideoLayoutSettings = false }) { Text("完成") } }
            )
        }
        if (showCheats) {
            PremiumAlertDialog(
                onDismissRequest = { showCheats = false },
                title = { Text("金手指管理 · 当前游戏") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("FCEUmm 核心可识别的代码格式", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Game Genie：6/8 位，字符集 APZLGITYEOXUKSVN", fontSize = 11.sp)
                        Text("Pro Action Replay：8 位十六进制，例如 12345678", fontSize = 11.sp)
                        Text("RAM：AAAA:VV；比较值：AAAA?CC:VV（十六进制）", fontSize = 11.sp)
                        Text("8位代码若同时符合 Game Genie 字符集，FCEUmm 会优先按 Game Genie 解析；12345678 这类数字码才按 PAR 解析。", fontSize = 11.sp, color = Color(0xFFAEAEB2))
                        Text("当前 ROM 文件 CRC32（含文件头）：" + (gameRomCrc32 ?: "正在计算…"), fontSize = 11.sp, color = Color(0xFF64D2FF))
                        Text("格式判断依据是 FCEUmm 的 retro_cheat_set / FCEUI_DecodePAR 解析规则。核心接口不返回游戏效果确认；格式通过不等于实际生效。", fontSize = 11.sp, color = Color(0xFFAEAEB2))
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
                        OutlinedTextField(
                            value = cheatDraftSource,
                            onValueChange = { cheatDraftSource = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("代码来源（网址、攻略名称或版本说明）") }
                        )
                        val currentError = cheatFormatError(cheatDraftCode)
                        if (cheatDraftCode.isNotBlank()) {
                            Text(
                                currentError ?: ("核心语法识别：" + cheatCodeType(cheatDraftCode) + " · 效果尚未验证"),
                                color = if (currentError == null) Color(0xFF30D158) else Color(0xFFFF453A),
                                fontSize = 11.sp
                            )
                        }
                        PremiumButton(
                            onClick = {
                                val code = cheatDraftCode.trim().uppercase()
                                if (cheatFormatError(code) == null) {
                                    if (cheatEntries.any { it.code.equals(code, true) }) {
                                        cheatDraftError = "这条代码已经添加过"
                                    } else {
                                        if (gameRomCrc32.isNullOrBlank() || cheatDraftSource.isBlank()) {
                                            cheatDraftError = "需要先取得 ROM CRC32，并填写代码来源"
                                        } else {
                                            cheatEntries.add(CheatEntry(
                                                name = cheatDraftName.trim().ifBlank { "作弊码 " + (cheatEntries.size + 1) },
                                                code = code,
                                                enabled = true,
                                                source = cheatDraftSource.trim(),
                                                romCrc32 = gameRomCrc32!!,
                                                verified = false
                                            ))
                                            cheatDraftName = ""
                                            cheatDraftCode = ""
                                            cheatDraftSource = ""
                                            cheatDraftError = null
                                        }
                                    }
                                } else cheatDraftError = cheatFormatError(code)
                            },
                            enabled = cheatDraftCode.isNotBlank() && currentError == null &&
                                cheatDraftSource.isNotBlank() && !gameRomCrc32.isNullOrBlank(),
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
                            val entryError = cheatFormatError(entry.code)
                            val versionMatches = entry.romCrc32.isNotBlank() && entry.romCrc32.equals(gameRomCrc32, true)
                            val entryCanApply = entryError == null && versionMatches && entry.source.isNotBlank()
                            Row(
                                Modifier.fillMaxWidth().background(Color(0xFF2C2C2E), RoundedCornerShape(10.dp)).padding(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PremiumCheckbox(
                                    checked = entry.enabled,
                                    onCheckedChange = { checked ->
                                        cheatEntries[index] = entry.copy(enabled = checked)
                                    },
                                    enabled = entryCanApply
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, color = Color(0xFFF5F5F7), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(entry.code, color = Color(0xFFAEAEB2), fontSize = 11.sp)
                                    Text("来源：" + entry.source.ifBlank { "未记录" }, color = Color(0xFF98989D), fontSize = 10.sp)
                                    Text(
                                        when {
                                            entryError != null -> "核心格式错误 · 不会应用"
                                            !versionMatches -> "ROM 版本未绑定或不匹配 · 不会应用"
                                            entry.source.isBlank() -> "来源缺失 · 不会应用"
                                            entry.verified -> "ROM 版本匹配 · 已标记实测有效"
                                            else -> "ROM 版本匹配 · 格式可识别 · 效果未验证"
                                        },
                                        color = when {
                                            entryError != null || (entry.romCrc32.isNotBlank() && !versionMatches) -> Color(0xFFFF453A)
                                            entry.verified -> Color(0xFF30D158)
                                            else -> Color(0xFFFF9F0A)
                                        },
                                        fontSize = 10.sp
                                    )
                                    PremiumTextButton(
                                        enabled = entryCanApply,
                                        onClick = { cheatEntries[index] = entry.copy(verified = !entry.verified) }
                                    ) { Text(if (entry.verified) "取消实测标记" else "标记实测有效") }
                                }
                                PremiumTextButton(onClick = { cheatEntries.removeAt(index) }) { Text("删除") }
                            }
                        }
                        Text("只有来源已记录且 ROM CRC32 匹配的条目才会提交到核心。旧记录未绑定版本时会保留显示，但不会自动应用。实测标记由使用者确认，不由格式检查代替。", fontSize = 11.sp, color = Color(0xFFAEAEB2))
                    }
                },
                confirmButton = {
                    PremiumTextButton(onClick = {
                        engine.resetCheats()
                        // FCEUmm 当前 libretro 实现会忽略 retro_cheat_set 的 enabled/index 参数；
                        // 因此先 reset，再只把启用且格式有效的条目重新提交，才能可靠实现单条停用。
                        cheatEntries.filter {
                            it.enabled &&
                                it.source.isNotBlank() &&
                                it.romCrc32.isNotBlank() &&
                                it.romCrc32.equals(gameRomCrc32, true) &&
                                cheatFormatError(it.code) == null
                        }.forEachIndexed { index, entry -> engine.setCheat(index, true, entry.code) }
                        cheatApplyToken++
                        val json = JSONArray()
                        cheatEntries.forEach { entry ->
                            json.put(JSONObject()
                                .put("name", entry.name)
                                .put("code", entry.code)
                                .put("enabled", entry.enabled)
                                .put("source", entry.source)
                                .put("romCrc32", entry.romCrc32)
                                .put("verified", entry.verified))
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
                    PremiumTextButton(onClick = { showCheats = false }) { Text("取消") }
                }
            )
        }
        }
    }
}

@Composable
private fun VideoLayoutPreview(
    mode: Int,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    viewportAspect: Float
) {
    val aspect = viewportAspect.coerceIn(0.8f, 2.5f)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.fillMaxWidth().height(116.dp)) {
            val frameW = minOf(size.width, size.height * aspect)
            val frameH = frameW / aspect
            val frameX = (size.width - frameW) / 2f
            val frameY = (size.height - frameH) / 2f
            val targetAspect = 4f / 3f
            var imageW = frameW
            var imageH = frameH
            if (mode != 1) {
                if (mode == 2) {
                    if (aspect > targetAspect) imageH = imageW / targetAspect
                    else imageW = imageH * targetAspect
                } else {
                    if (aspect > targetAspect) imageW = imageH * targetAspect
                    else imageH = imageW / targetAspect
                }
            }
            imageW *= zoom
            imageH *= zoom
            val imageX = frameX + (frameW - imageW) / 2f + offsetX * frameW
            val imageY = frameY + (frameH - imageH) / 2f + offsetY * frameH
            drawRoundRect(
                Color(0xFF090A0C),
                Offset(frameX, frameY),
                androidx.compose.ui.geometry.Size(frameW, frameH),
                androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())
            )
            val visibleLeft = maxOf(frameX, imageX)
            val visibleTop = maxOf(frameY, imageY)
            val visibleRight = minOf(frameX + frameW, imageX + imageW)
            val visibleBottom = minOf(frameY + frameH, imageY + imageH)
            if (visibleRight > visibleLeft && visibleBottom > visibleTop) {
                drawRect(
                    Color(0xFF0A84FF).copy(alpha = 0.28f),
                    Offset(visibleLeft, visibleTop),
                    androidx.compose.ui.geometry.Size(visibleRight - visibleLeft, visibleBottom - visibleTop)
                )
            }
            val safeLineY = imageY + imageH * 0.92f
            if (safeLineY in frameY..(frameY + frameH)) {
                drawLine(
                    Color(0xFFFF9F0A),
                    Offset(maxOf(frameX, imageX), safeLineY),
                    Offset(minOf(frameX + frameW, imageX + imageW), safeLineY),
                    2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            drawRoundRect(
                Color(0xFF64D2FF),
                Offset(frameX, frameY),
                androidx.compose.ui.geometry.Size(frameW, frameH),
                androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                style = Stroke(2.dp.toPx())
            )
        }
        Text(
            "蓝色区域为实际可见画面，橙色线为底部信息参考线；超出亮框的内容会被裁掉。",
            color = Color(0xFF98989D),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun PremiumAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.border(1.dp, Color(0xFF38383A), RoundedCornerShape(24.dp)),
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color(0xFF1C1C1E),
        titleContentColor = Color(0xFFF5F5F7),
        textContentColor = Color(0xFFAEAEB2),
        tonalElevation = 0.dp
    )
}

@Composable
private fun PremiumSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .border(
                if (focused) 2.dp else 0.dp,
                if (focused) Color(0xFF64D2FF) else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps
        )
    }
}

@Composable
private fun PremiumCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .border(
                if (focused) 2.dp else 0.dp,
                if (focused) Color(0xFF64D2FF) else Color.Transparent,
                RoundedCornerShape(9.dp)
            )
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun PremiumTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    TextButton(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .background(
                if (focused) Color(0xFF183B59) else Color.Transparent,
                RoundedCornerShape(11.dp)
            )
            .border(
                if (focused) 3.dp else 0.dp,
                if (focused) Color(0xFF64D2FF) else Color.Transparent,
                RoundedCornerShape(11.dp)
            ),
        enabled = enabled,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
private fun PremiumButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.small,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.buttonColors(),
    border: androidx.compose.foundation.BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .border(
                if (focused) 3.dp else 0.dp,
                if (focused) Color(0xFF64D2FF) else Color.Transparent,
                shape
            ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
private fun TabIcon(tab: String, selected: Boolean) {
    val tint = if (selected) Color(0xFF64D2FF) else Color(0xFF98989D)
    Canvas(Modifier.size(23.dp)) {
        val sw = 1.9.dp.toPx()
        val x = size.width
        val y = size.height
        when (tab) {
            "返回" -> {
                drawLine(tint, Offset(x * .82f, y * .50f), Offset(x * .18f, y * .50f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .18f, y * .50f), Offset(x * .48f, y * .20f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .18f, y * .50f), Offset(x * .48f, y * .80f), sw, cap = StrokeCap.Round)
            }
            "导入" -> {
                drawLine(tint, Offset(x * .5f, y * .12f), Offset(x * .5f, y * .68f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .27f, y * .40f), Offset(x * .5f, y * .16f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .73f, y * .40f), Offset(x * .5f, y * .16f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .16f, y * .80f), Offset(x * .84f, y * .80f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .16f, y * .80f), Offset(x * .16f, y * .66f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .84f, y * .80f), Offset(x * .84f, y * .66f), sw, cap = StrokeCap.Round)
            }
            "游戏库" -> {
                drawRoundRect(tint, Offset(x * .12f, y * .12f), androidx.compose.ui.geometry.Size(x * .76f, y * .76f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = Stroke(sw))
                drawLine(tint, Offset(x * .12f, y * .40f), Offset(x * .88f, y * .40f), sw)
                drawLine(tint, Offset(x * .40f, y * .12f), Offset(x * .40f, y * .88f), sw)
            }
            "下载" -> {
                drawLine(tint, Offset(x * .5f, y * .08f), Offset(x * .5f, y * .62f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .27f, y * .40f), Offset(x * .5f, y * .64f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .73f, y * .40f), Offset(x * .5f, y * .64f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .16f, y * .78f), Offset(x * .84f, y * .78f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .16f, y * .78f), Offset(x * .16f, y * .64f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .84f, y * .78f), Offset(x * .84f, y * .64f), sw, cap = StrokeCap.Round)
            }
            "存档" -> {
                drawRoundRect(tint, Offset(x * .16f, y * .10f), androidx.compose.ui.geometry.Size(x * .68f, y * .80f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = Stroke(sw))
                drawLine(tint, Offset(x * .30f, y * .34f), Offset(x * .70f, y * .34f), sw)
                drawLine(tint, Offset(x * .30f, y * .52f), Offset(x * .70f, y * .52f), sw)
                drawLine(tint, Offset(x * .30f, y * .70f), Offset(x * .60f, y * .70f), sw)
            }
            "手柄设置" -> {
                drawRoundRect(tint, Offset(x * .08f, y * .25f), androidx.compose.ui.geometry.Size(x * .84f, y * .52f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()), style = Stroke(sw))
                drawLine(tint, Offset(x * .25f, y * .50f), Offset(x * .47f, y * .50f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(x * .36f, y * .39f), Offset(x * .36f, y * .61f), sw, cap = StrokeCap.Round)
                drawCircle(tint, x * .045f, Offset(x * .68f, y * .46f))
                drawCircle(tint, x * .045f, Offset(x * .79f, y * .56f))
            }
            else -> {
                drawCircle(tint, x * .30f, Offset(x * .5f, y * .5f), style = Stroke(sw))
                drawCircle(tint, x * .08f, Offset(x * .5f, y * .5f))
                for (i in 0 until 8) {
                    val angle = i * (Math.PI / 4.0)
                    val inner = Offset((x * (.38f * kotlin.math.cos(angle) + .5)).toFloat(), (y * (.38f * kotlin.math.sin(angle) + .5)).toFloat())
                    val outer = Offset((x * (.48f * kotlin.math.cos(angle) + .5)).toFloat(), (y * (.48f * kotlin.math.sin(angle) + .5)).toFloat())
                    drawLine(tint, inner, outer, sw, cap = StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun GameToolbarButton(label: String, color: Color = Color.White, onClick: () -> Unit) {
    var focused by remember(label) { mutableStateOf(false) }
    Text(
        label,
        color = color,
        fontSize = 13.sp,
        modifier = Modifier.height(44.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color(0xFF183B59) else Color(0xE61C1C1E), RoundedCornerShape(12.dp))
            .border(if (focused) 3.dp else 1.dp,
                if (focused) Color(0xFF64D2FF) else Color(0xFF48484A), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        maxLines = 1
    )
}

@Composable
private fun ThumbDirectionArea(
    modifier: Modifier,
    opacity: Float = 1f,
    eightDirectionMode: Boolean = true,
    onDirection: (String, Boolean) -> Unit
) {
    val density = LocalDensity.current.density
    var fingerPosition by remember { mutableStateOf<Offset?>(null) }
    var activeDirections by remember { mutableStateOf(emptySet<String>()) }

    // 方向状态与轨迹状态分离：不再拿当前输出按键集合充当运动历史。
    fun classifyDirection(vector: Offset, previousMotion: Set<String>): Set<String> {
        val ax = kotlin.math.abs(vector.x)
        val ay = kotlin.math.abs(vector.y)
        val major = maxOf(ax, ay)
        val minor = minOf(ax, ay)
        val wasMoving = previousMotion.isNotEmpty()
        if (major < (if (wasMoving) 8f else 14f) * density) return emptySet()

        if (!eightDirectionMode) {
            // 四方向模式采用主轴锁定与滞回，避免接近 45° 时左右/上下反复跳变。
            val previousHorizontal = previousMotion.contains("LEFT") || previousMotion.contains("RIGHT")
            val previousVertical = previousMotion.contains("UP") || previousMotion.contains("DOWN")
            val horizontal = when {
                previousHorizontal && ax >= ay * 0.78f -> true
                previousVertical && ay >= ax * 0.78f -> false
                else -> ax >= ay
            }
            return when {
                horizontal && vector.x < 0f -> setOf("LEFT")
                horizontal && vector.x > 0f -> setOf("RIGHT")
                !horizontal && vector.y < 0f -> setOf("UP")
                !horizontal && vector.y > 0f -> setOf("DOWN")
                else -> emptySet()
            }
        }

        val ratio = minor / major.coerceAtLeast(1f)
        val wasDiagonal = previousMotion.size == 2
        val diagonal = if (wasDiagonal) {
            ratio >= 0.42f && minor >= 8f * density
        } else {
            ratio >= 0.65f && minor >= 12f * density
        }

        return buildSet {
            if (diagonal || ax >= ay) {
                if (vector.x < 0f) add("LEFT") else if (vector.x > 0f) add("RIGHT")
            }
            if (diagonal || ay > ax) {
                if (vector.y < 0f) add("UP") else if (vector.y > 0f) add("DOWN")
            }
        }
    }

    Canvas(modifier = modifier.pointerInput(density, eightDirectionMode) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pointerId = down.id
            var anchor = down.position
            var sentDirections = emptySet<String>()
            var previousMotion = emptySet<String>()
            val samples = java.util.ArrayDeque<Pair<Long, Offset>>()
            val maxRadius = 112.dp.toPx()
            val reversalDistance = 7.dp.toPx()

            fun publish(next: Set<String>) {
                (sentDirections - next).forEach { onDirection(it, false) }
                (next - sentDirections).forEach { onDirection(it, true) }
                sentDirections = next
                activeDirections = next
            }

            try {
                fingerPosition = down.position
                publish(emptySet())
                down.consume()

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }

                    val current = change.position
                    val now = SystemClock.uptimeMillis()
                    fingerPosition = current
                    samples.addLast(now to current)
                    while (samples.size > 2 && now - samples.peekFirst().first > 80L) {
                        samples.removeFirst()
                    }

                    val rawIntent = current - anchor
                    val firstSample = samples.peekFirst()?.second ?: current
                    val recentTrend = current - firstSample
                    val trendStrong = hypot(recentTrend.x, recentTrend.y) >= reversalDistance

                    // 明确反向时优先采用最近轨迹趋势，并重置参考点；
                    // 不要求手指先退回旧锚点另一侧，降低方向切换迟滞。
                    val reversingX =
                        (previousMotion.contains("LEFT") && recentTrend.x > reversalDistance) ||
                        (previousMotion.contains("RIGHT") && recentTrend.x < -reversalDistance)
                    val reversingY =
                        (previousMotion.contains("UP") && recentTrend.y > reversalDistance) ||
                        (previousMotion.contains("DOWN") && recentTrend.y < -reversalDistance)
                    val reversing = trendStrong && (reversingX || reversingY)

                    val intent = if (reversing) {
                        val trendLength = hypot(recentTrend.x, recentTrend.y).coerceAtLeast(1f)
                        val anchorDistance = minOf(trendLength, 44.dp.toPx()).coerceAtLeast(24.dp.toPx())
                        anchor = current - recentTrend * (anchorDistance / trendLength)
                        recentTrend
                    } else {
                        rawIntent
                    }

                    val distance = hypot(intent.x, intent.y)
                    if (!reversing && distance > maxRadius) {
                        // 只在超出有效半径时有限度跟随锚点，避免长距离拖动失控。
                        val targetRadius = maxRadius * 0.62f
                        val shift = distance - targetRadius
                        anchor += intent * (shift / distance)
                    }

                    val vector = if (reversing) intent else current - anchor
                    val nextMotion = classifyDirection(vector, previousMotion)
                    previousMotion = nextMotion
                    publish(nextMotion)
                    change.consume()
                }
            } finally {
                publish(emptySet())
                fingerPosition = null
            }
        }
    }) {
        val point = fingerPosition
        if (point != null) {
            val alpha = opacity.coerceIn(0.15f, 1f)
            val radius = 27.dp.toPx()
            drawCircle(Color(0xFF72C4FF).copy(alpha = alpha * 0.16f), radius * 1.55f, point)
            drawCircle(Color(0xFF8FD2FF).copy(alpha = alpha * 0.72f), radius, point,
                style = Stroke(width = 1.6.dp.toPx()))
            drawCircle(Color.White.copy(alpha = alpha * 0.58f), radius * 0.72f, point,
                style = Stroke(width = 1.dp.toPx()))
            for (i in 0..4) {
                val inset = i * 3.4.dp.toPx()
                val r = radius * 0.72f - inset
                if (r > 3.dp.toPx()) {
                    drawArc(
                        color = Color(0xFFBCE8FF).copy(alpha = alpha * 0.72f),
                        startAngle = 205f + i * 5f,
                        sweepAngle = 125f - i * 8f,
                        useCenter = false,
                        topLeft = Offset(point.x - r, point.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                        style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            if (activeDirections.isNotEmpty()) {
                drawCircle(Color(0xFF1689E8).copy(alpha = alpha * 0.18f), radius * 0.32f, point)
            }
        }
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
                                // A/B 的扩大触控区域可能重叠；重叠时选择距离触控区域中心最近的按键，
                                // 避免 list 顺序固定导致从 A 滑向 B 时仍被判定为 A。
                                val target = listOf("A", "B")
                                    .mapNotNull { key ->
                                        val bounds = buttonTouchBounds[key]
                                        if (bounds != null && bounds.contains(rootPoint)) {
                                            val centerX = (bounds.left + bounds.right) / 2f
                                            val centerY = (bounds.top + bounds.bottom) / 2f
                                            val dx = rootPoint.x - centerX
                                            val dy = rootPoint.y - centerY
                                            key to (dx * dx + dy * dy)
                                        } else null
                                    }
                                    .minByOrNull { it.second }
                                    ?.first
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
