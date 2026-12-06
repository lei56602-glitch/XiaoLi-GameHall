package com.leixiaoli.gamehall

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun GameCover(context: Context, identity: NesGameIdentity?, title: String) {
    var cover by remember(identity?.crc32) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(identity?.crc32, identity?.databaseName) {
        cover = withContext(Dispatchers.IO) {
            val dbName = identity?.databaseName ?: return@withContext null
            val key = identity.crc32
            val folder = File(context.cacheDir, "nes-covers").apply { mkdirs() }
            val cached = File(folder, "$key.png")
            if (!cached.exists()) {
                val fileName = dbName.substringBeforeLast('.', dbName) + ".png"
                val encoded = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
                val url = "https://thumbnails.libretro.com/Nintendo%20-%20Nintendo%20Entertainment%20System/Named_Boxarts/$encoded"
                runCatching {
                    val connection = URL(url).openConnection() as HttpURLConnection
                    connection.connectTimeout = 4500
                    connection.readTimeout = 4500
                    connection.instanceFollowRedirects = true
                    connection.setRequestProperty("User-Agent", "XiaoLiGameHall/1.0")
                    connection.connect()
                    if (connection.responseCode == 200) {
                        connection.inputStream.use { input -> cached.outputStream().use { output -> input.copyTo(output) } }
                    }
                    connection.disconnect()
                }
            }
            if (cached.exists() && cached.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(cached.absolutePath)?.asImageBitmap() }.getOrNull()
            } else null
        }
    }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(13.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF315C77), Color(0xFF44324F)))),
        contentAlignment = Alignment.Center
    ) {
        val image = cover
        if (image != null) {
            Image(image, contentDescription = "$title 游戏封面", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            androidx.compose.material3.Text(
                title.take(2), color = Color(0xFFE9F2E8),
                fontSize = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp)
            )
        }
    }
}
