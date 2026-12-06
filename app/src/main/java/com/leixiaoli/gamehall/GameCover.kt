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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private object NesCoverIndex {
    @Volatile private var values: Map<String, String>? = null

    private fun normalize(value: String): String =
        value.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    private fun lookupKeys(source: String): List<String> {
        val base = source.substringBefore(" (").substringBefore(" [").trim()
        val variants = linkedSetOf(base)
        if (base.startsWith("The ", ignoreCase = true)) variants.add(base.drop(4))
        if (base.endsWith(", The", ignoreCase = true)) variants.add(base.dropLast(5))
        if (base.startsWith("A ", ignoreCase = true)) variants.add(base.drop(2))
        if (base.endsWith(", A", ignoreCase = true)) variants.add(base.dropLast(3))
        return variants.map(::normalize).filter(String::isNotBlank)
    }

    fun find(context: Context, databaseName: String): String? {
        var index = values
        if (index == null) {
            synchronized(this) {
                index = values
                if (index == null) {
                    val loaded = runCatching {
                        context.applicationContext.assets.open("nes_cover_index.json").bufferedReader(Charsets.UTF_8).use { reader ->
                            val json = org.json.JSONObject(reader.readText())
                            buildMap {
                                val keys = json.keys()
                                while (keys.hasNext()) {
                                    val key = keys.next()
                                    val value = json.optString(key).takeIf { it.isNotBlank() && it != "null" }
                                    if (value != null) put(key, value)
                                }
                            }
                        }
                    }.getOrDefault(emptyMap())
                    values = loaded
                    index = loaded
                }
            }
        }
        val lookup = index ?: return null
        return lookupKeys(databaseName).firstNotNullOfOrNull { lookup[it] }
    }
}

@Composable
fun GameCover(context: Context, identity: NesGameIdentity?, title: String) {
    var cover by remember(identity?.crc32) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    val coverFileName = remember(identity?.databaseName) {
        identity?.databaseName?.let { NesCoverIndex.find(context, it) }
    }
    LaunchedEffect(identity?.crc32, coverFileName) {
        cover = withContext(Dispatchers.IO) {
            if (identity == null || coverFileName == null) return@withContext null
            val key = identity.crc32
            val folder = File(context.cacheDir, "nes-covers").apply { mkdirs() }
            val cached = File(folder, "$key.png")
            if (!cached.exists() || cached.length() == 0L) {
                cached.delete()
                val encoded = java.net.URLEncoder.encode(coverFileName, "UTF-8").replace("+", "%20")
                val url = "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Nintendo_Entertainment_System/master/Named_Boxarts/$encoded"
                runCatching {
                    val connection = URL(url).openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 4500
                        connection.readTimeout = 4500
                        connection.instanceFollowRedirects = true
                        connection.setRequestProperty("User-Agent", "XiaoLiGameHall/1.0")
                        if (connection.responseCode == 200) {
                            connection.inputStream.use { input ->
                                cached.outputStream().use { output -> input.copyTo(output) }
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                if (cached.exists() && cached.length() == 0L) cached.delete()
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
                fontSize = 24.sp
            )
        }
    }
}
