package com.njvpro.smart.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class IptvRepository(private val context: Context) {
    private val gson = Gson()
    private val prefs = context.getSharedPreferences("njvpro_smart_prefs", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "njvpro_catalog.json")

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getSettings(): AppSettings {
        val json = prefs.getString("settings", null) ?: return AppSettings()
        return runCatching { gson.fromJson(json, AppSettings::class.java) }.getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString("settings", gson.toJson(settings)).apply()
    }

    fun getSources(): List<PlaylistSource> {
        val json = prefs.getString("sources", null) ?: return emptyList()
        val type = object : TypeToken<List<PlaylistSource>>() {}.type
        return runCatching { gson.fromJson<List<PlaylistSource>>(json, type) }.getOrDefault(emptyList())
    }

    fun saveSources(sources: List<PlaylistSource>) {
        prefs.edit().putString("sources", gson.toJson(sources)).apply()
    }

    fun getFavorites(): Set<String> {
        return prefs.getStringSet("favorites", emptySet()) ?: emptySet()
    }

    fun toggleFavorite(itemId: String): Set<String> {
        val current = getFavorites().toMutableSet()
        if (current.contains(itemId)) current.remove(itemId) else current.add(itemId)
        prefs.edit().putStringSet("favorites", current).apply()
        return current
    }

    fun getLastPlayed(): MediaItem? {
        val json = prefs.getString("last_played", null) ?: return null
        return runCatching { gson.fromJson(json, MediaItem::class.java) }.getOrNull()
    }

    fun saveLastPlayed(item: MediaItem) {
        prefs.edit().putString("last_played", gson.toJson(item)).apply()
    }

    suspend fun loadCatalog(): List<MediaItem> = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext emptyList()
        val type = object : TypeToken<List<MediaItem>>() {}.type
        runCatching { gson.fromJson<List<MediaItem>>(cacheFile.readText(), type) }.getOrDefault(emptyList())
    }

    suspend fun saveCatalog(items: List<MediaItem>) = withContext(Dispatchers.IO) {
        cacheFile.writeText(gson.toJson(items))
    }

    suspend fun clearAllData() = withContext(Dispatchers.IO) {
        prefs.edit().clear().apply()
        if (cacheFile.exists()) cacheFile.delete()
    }

    private suspend fun fetchString(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", getSettings().userAgent)
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("Erreur HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }
    }

    suspend fun importXtreamSource(
        name: String,
        rawServer: String,
        username: String,
        password: String
    ): Pair<PlaylistSource, List<MediaItem>> = withContext(Dispatchers.IO) {
        val baseUrl = rawServer.trim().trimEnd('/')
        val apiBase = "$baseUrl/player_api.php?username=${username.trim()}&password=${password.trim()}"
        val sourceId = UUID.randomUUID().toString()
        val ext = getSettings().liveFormat

        val authJson = JsonParser.parseString(fetchString(apiBase)).asJsonObject
        val userInfo = authJson.getAsJsonObject("user_info")
        val status = userInfo?.get("status")?.asString ?: "Active"
        val expRaw = userInfo?.get("exp_date")?.takeIf { !it.isJsonNull }?.asString
        val expFormatted = expRaw?.toLongOrNull()?.let { ts ->
            val sdf = SimpleDateFormat("MMMM d, yyyy", Locale.FRENCH)
            sdf.format(Date(ts * 1000L))
        } ?: "Illimitée"

        val items = mutableListOf<MediaItem>()

        val liveCats = runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_live_categories")).asJsonArray
            arr.associate {
                val o = it.asJsonObject
                o.get("category_id").asString to o.get("category_name").asString
            }
        }.getOrDefault(emptyMap())

        runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_live_streams")).asJsonArray
            arr.forEach { el ->
                val o = el.asJsonObject
                val streamId = o.get("stream_id")?.asString ?: return@forEach
                val title = o.get("name")?.asString ?: "Chaîne $streamId"
                val catId = o.get("category_id")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val logo = o.get("stream_icon")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val epgId = o.get("epg_channel_id")?.takeIf { !it.isJsonNull }?.asString ?: ""
                items.add(
                    MediaItem(
                        id = "${sourceId}_live_$streamId",
                        name = title,
                        group = liveCats[catId] ?: "Télévision en direct",
                        logo = logo,
                        streamUrl = "$baseUrl/live/${username.trim()}/${password.trim()}/$streamId.$ext",
                        type = StreamType.LIVE,
                        sourceId = sourceId,
                        epgChannelId = epgId,
                        extension = ext
                    )
                )
            }
        }

        val vodCats = runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_vod_categories")).asJsonArray
            arr.associate {
                val o = it.asJsonObject
                o.get("category_id").asString to o.get("category_name").asString
            }
        }.getOrDefault(emptyMap())

        runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_vod_streams")).asJsonArray
            arr.forEach { el ->
                val o = el.asJsonObject
                val streamId = o.get("stream_id")?.asString ?: return@forEach
                val title = o.get("name")?.asString ?: "Film $streamId"
                val catId = o.get("category_id")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val logo = o.get("stream_icon")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val container = o.get("container_extension")?.takeIf { !it.isJsonNull }?.asString ?: "mp4"
                items.add(
                    MediaItem(
                        id = "${sourceId}_vod_$streamId",
                        name = title,
                        group = vodCats[catId] ?: "Films",
                        logo = logo,
                        streamUrl = "$baseUrl/movie/${username.trim()}/${password.trim()}/$streamId.$container",
                        type = StreamType.VOD,
                        sourceId = sourceId,
                        extension = container
                    )
                )
            }
        }

        val seriesCats = runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_series_categories")).asJsonArray
            arr.associate {
                val o = it.asJsonObject
                o.get("category_id").asString to o.get("category_name").asString
            }
        }.getOrDefault(emptyMap())

        runCatching {
            val arr = JsonParser.parseString(fetchString("$apiBase&action=get_series")).asJsonArray
            arr.forEach { el ->
                val o = el.asJsonObject
                val sId = o.get("series_id")?.asString ?: return@forEach
                val title = o.get("name")?.asString ?: "Série $sId"
                val catId = o.get("category_id")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val cover = o.get("cover")?.takeIf { !it.isJsonNull }?.asString ?: ""
                items.add(
                    MediaItem(
                        id = "${sourceId}_series_$sId",
                        name = title,
                        group = seriesCats[catId] ?: "Séries",
                        logo = cover,
                        streamUrl = "",
                        type = StreamType.SERIES,
                        sourceId = sourceId,
                        seriesId = sId
                    )
                )
            }
        }

        val source = PlaylistSource(
            id = sourceId,
            name = name.ifBlank { "Serveur Xtream" },
            type = "XTREAM",
            serverUrl = baseUrl,
            username = username.trim(),
            password = password.trim(),
            expirationDate = expFormatted,
            status = if (status.equals("Active", true)) "ok" else status
        )
        Pair(source, items)
    }

    suspend fun fetchSeriesEpisodes(source: PlaylistSource, seriesId: String): List<EpisodeItem> =
        withContext(Dispatchers.IO) {
            val url = "${source.serverUrl}/player_api.php?username=${source.username}&password=${source.password}&action=get_series_info&series_id=$seriesId"
            val root = JsonParser.parseString(fetchString(url)).asJsonObject
            val episodesObj = root.getAsJsonObject("episodes") ?: return@withContext emptyList()
            val result = mutableListOf<EpisodeItem>()
            for ((seasonKey, seasonVal) in episodesObj.entrySet()) {
                val seasonNum = seasonKey.toIntOrNull() ?: 1
                if (seasonVal.isJsonArray) {
                    seasonVal.asJsonArray.forEach { epEl ->
                        val ep = epEl.asJsonObject
                        val epId = ep.get("id")?.asString ?: return@forEach
                        val epNum = ep.get("episode_num")?.asInt ?: 1
                        val title = ep.get("title")?.takeIf { !it.isJsonNull }?.asString ?: "Épisode $epNum"
                        val ext = ep.get("container_extension")?.takeIf { !it.isJsonNull }?.asString ?: "mp4"
                        result.add(
                            EpisodeItem(
                                id = epId,
                                season = seasonNum,
                                episodeNum = epNum,
                                title = title,
                                streamUrl = "${source.serverUrl}/series/${source.username}/${source.password}/$epId.$ext"
                            )
                        )
                    }
                }
            }
            result.sortedWith(compareBy({ it.season }, { it.episodeNum }))
        }

    suspend fun importM3uFromUrl(name: String, m3uUrl: String): Pair<PlaylistSource, List<MediaItem>> =
        withContext(Dispatchers.IO) {
            val content = fetchString(m3uUrl.trim())
            val sourceId = UUID.randomUUID().toString()
            val items = parseM3uText(content, sourceId)
            val source = PlaylistSource(
                id = sourceId,
                name = name.ifBlank { "Liste M3U" },
                type = "M3U",
                m3uUrl = m3uUrl.trim(),
                expirationDate = "Illimitée",
                status = "ok"
            )
            Pair(source, items)
        }

    fun parseM3uText(rawText: String, sourceId: String): List<MediaItem> {
        val lines = rawText.lines()
        val items = mutableListOf<MediaItem>()
        var currentName = ""
        var currentGroup = "Général"
        var currentLogo = ""
        var currentEpg = ""

        val logoRegex = Regex("""tvg-logo="([^"]*)"""")
        val groupRegex = Regex("""group-title="([^"]*)"""")
        val idRegex = Regex("""tvg-id="([^"]*)"""")

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:")) {
                currentLogo = logoRegex.find(line)?.groupValues?.getOrNull(1) ?: ""
                currentGroup = groupRegex.find(line)?.groupValues?.getOrNull(1)?.ifBlank { "Général" } ?: "Général"
                currentEpg = idRegex.find(line)?.groupValues?.getOrNull(1) ?: ""
                val commaIdx = line.lastIndexOf(',')
                currentName = if (commaIdx != -1 && commaIdx + 1 < line.length) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    "Flux ${items.size + 1}"
                }
            } else if (!line.startsWith("#")) {
                val lower = line.lowercase()
                val type = when {
                    lower.contains("/movie/") || lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".avi") -> StreamType.VOD
                    lower.contains("/series/") -> StreamType.SERIES
                    else -> StreamType.LIVE
                }
                items.add(
                    MediaItem(
                        id = "${sourceId}_m3u_${items.size}",
                        name = currentName.ifBlank { "Flux ${items.size + 1}" },
                        group = currentGroup,
                        logo = currentLogo,
                        streamUrl = line,
                        type = type,
                        sourceId = sourceId,
                        epgChannelId = currentEpg
                    )
                )
                currentName = ""
            }
        }
        return items
    }
}
