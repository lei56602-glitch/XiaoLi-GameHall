package com.leixiaoli.gamehall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class GameDownloadSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false
)

object GameDownloadSources {
    const val DEFAULT_URL = "https://www.games12345.com/games/index.php?query=%E5%9D%A6%E5%85%8B"
    private const val PREFS = "game_download_sources"
    private const val KEY_SOURCES = "sources"
    private const val KEY_SELECTED = "selected"

    fun load(context: Context): List<GameDownloadSource> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val result = mutableListOf(GameDownloadSource("builtin-default", "默认游戏下载站", DEFAULT_URL, true, true))
        val raw = prefs.getString(KEY_SOURCES, null)
        if (!raw.isNullOrBlank()) runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val url = item.optString("url").trim()
                if (!isValidUrl(url)) continue
                val id = item.optString("id").ifBlank { "custom-$i" }
                result += GameDownloadSource(
                    id = id,
                    name = item.optString("name").ifBlank { "自定义下载源" }.take(40),
                    url = url,
                    enabled = item.optBoolean("enabled", true)
                )
            }
        }
        return result
    }

    fun selectedId(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED, "builtin-default") ?: "builtin-default"

    fun select(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SELECTED, id).apply()
    }

    fun save(context: Context, sources: List<GameDownloadSource>) {
        val array = JSONArray()
        sources.filterNot { it.builtIn }.forEach { source ->
            array.put(JSONObject()
                .put("id", source.id)
                .put("name", source.name.take(40))
                .put("url", source.url)
                .put("enabled", source.enabled))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SOURCES, array.toString()).apply()
    }

    fun isValidUrl(value: String): Boolean = runCatching {
        val uri = URI(value.trim())
        (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
}
