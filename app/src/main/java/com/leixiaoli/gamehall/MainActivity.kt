package com.leixiaoli.gamehall

import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF10131B)
                ) {
                    GameHallApp(
                        onGameModeChanged = { playing ->
                            requestedOrientation = if (playing) {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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
    val gameDirectory = remember {
        File(context.filesDir, "games/FC").apply { mkdirs() }
    }
    val games = remember {
        mutableStateListOf<File>().apply {
            addAll(gameDirectory.listFiles()?.filter { it.isFile && it.extension.equals("nes", true) } ?: emptyList())
        }
    }
    var selectedGame by remember { mutableStateOf<File?>(null) }
    var importMessage by remember { mutableStateOf("只支持导入你合法取得的 FC .nes 游戏文件") }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val displayName = queryDisplayName(context, uri) ?: ("FC_" + System.currentTimeMillis() + ".nes")
                if (!displayName.substringAfterLast('.', "").equals("nes", true)) {
                    importMessage = "文件格式不正确，请选择 .nes 文件"
                } else {
                    val safeName = displayName.replace("/", "_").replace("\\", "_")
                    val target = uniqueFile(gameDirectory, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("无法读取所选文件")
                    if (target.length() < 16) {
                        target.delete()
                        error("文件内容不完整，不是有效的 NES ROM")
                    }
                    games.add(target)
                    importMessage = "已导入：" + target.name
                }
            } catch (error: Exception) {
                importMessage = "导入失败：" + (error.localizedMessage ?: "未知错误")
            }
        }
    }

    BackHandler(enabled = selectedGame != null) {
        selectedGame = null
    }

    LaunchedEffect(selectedGame) {
        onGameModeChanged(selectedGame != null)
    }

    val currentGame = selectedGame
    if (currentGame == null) {
        LibraryScreen(
            games = games,
            message = importMessage,
            onImport = { importLauncher.launch(arrayOf("*/*")) },
            onSelect = { selectedGame = it },
            onDelete = { file ->
                if (file.delete()) games.remove(file)
            }
        )
    } else {
        PlayerShell(
            gameName = currentGame.name,
            onExit = { selectedGame = null }
        )
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}

private fun uniqueFile(directory: File, name: String): File {
    val base = name.substringBeforeLast('.', name)
    val extension = name.substringAfterLast('.', "nes")
    var candidate = File(directory, name)
    var index = 2
    while (candidate.exists()) {
        candidate = File(directory, "$base ($index).$extension")
        index++
    }
    return candidate
}

@Composable
private fun LibraryScreen(
    games: List<File>,
    message: String,
    onImport: () -> Unit,
    onSelect: (File) -> Unit,
    onDelete: (File) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("小李游戏厅", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Text("FC / NES 模拟器", color = Color(0xFF9CA8BA), fontSize = 14.sp)
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onImport,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2878E8))
        ) {
            Text("＋  导入游戏文件（.nes）", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        Text(message, color = Color(0xFF9CA8BA), fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
        Text("已导入游戏（${games.size}）", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        if (games.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有游戏文件\n点击上方按钮，从手机中导入 .nes 文件", color = Color(0xFF778397), lineHeight = 24.sp)
            }
        } else {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                games.forEach { game ->
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(Color(0xFF1C2330), RoundedCornerShape(12.dp))
                            .clickable { onSelect(game) }
                            .padding(horizontal = 15.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("FC", color = Color(0xFF68A7FF), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(13.dp))
                        Text(game.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("打开", color = Color(0xFF68A7FF), fontSize = 13.sp)
                        Spacer(Modifier.width(12.dp))
                        Text("删除", color = Color(0xFFE58B8B), fontSize = 12.sp,
                            modifier = Modifier.clickable { onDelete(game) })
                    }
                }
            }
        }
        Text("游戏文件仅保存在本机，不会上传。", color = Color(0xFF647187), fontSize = 11.sp)
    }
}

@Composable
private fun PlayerShell(gameName: String, onExit: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(gameName, color = Color(0xFFB8C2D3), fontSize = 12.sp)
            Text("FC 模拟核心接入阶段", color = Color(0xFF69778D), fontSize = 11.sp)
        }
        Text("游戏画面区域", color = Color(0xFF354052), modifier = Modifier.align(Alignment.Center))
        DirectionPad(modifier = Modifier.align(Alignment.CenterStart).padding(start = 22.dp))
        ActionButtons(modifier = Modifier.align(Alignment.CenterEnd).padding(end = 22.dp))
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            SmallControl("SELECT")
            SmallControl("START")
        }
        Text(
            "退出",
            color = Color(0xFF9CA8BA),
            modifier = Modifier.align(Alignment.TopEnd).padding(14.dp).clickable { onExit() }
        )
    }
}

@Composable
private fun DirectionPad(modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(142.dp).background(Color(0x553C4A60), CircleShape).border(1.dp, Color(0x557E91AC), CircleShape))
        Box(Modifier.size(46.dp).background(Color(0xAA26364B), CircleShape).border(1.dp, Color(0x887E91AC), CircleShape))
        Text("↑", color = Color(0xFFDDE7F5), fontSize = 25.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 3.dp))
        Text("↓", color = Color(0xFFDDE7F5), fontSize = 25.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
        Text("←", color = Color(0xFFDDE7F5), fontSize = 25.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 3.dp))
        Text("→", color = Color(0xFFDDE7F5), fontSize = 25.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 3.dp))
    }
}

@Composable
private fun ActionButtons(modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
            GameButton("X", Color(0xCC347BCB))
            GameButton("Y", Color(0xCCB64A4A))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
            GameButton("B", Color(0xCC299C78))
            GameButton("A", Color(0xCC347BCB))
        }
    }
}

@Composable
private fun GameButton(label: String, color: Color) {
    Box(
        modifier = Modifier.size(61.dp).background(color, CircleShape)
            .border(1.dp, Color(0x88FFFFFF), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallControl(label: String) {
    Box(
        modifier = Modifier.width(76.dp).height(25.dp)
            .background(Color(0x885B6574), RoundedCornerShape(18.dp))
            .border(1.dp, Color(0x667D8DA4), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color(0xFFE0E7F0), fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}
