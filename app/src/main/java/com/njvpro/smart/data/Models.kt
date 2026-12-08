package com.njvpro.smart.data

enum class StreamType {
    LIVE, VOD, SERIES
}

data class PlaylistSource(
    val id: String,
    val name: String,
    val type: String, // "XTREAM" or "M3U"
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val expirationDate: String = "Non définie",
    val status: String = "ok"
)

data class MediaItem(
    val id: String,
    val name: String,
    val group: String,
    val logo: String = "",
    val streamUrl: String,
    val type: StreamType,
    val sourceId: String,
    val epgChannelId: String = "",
    val seriesId: String = "",
    val extension: String = "ts"
)

data class EpisodeItem(
    val id: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val streamUrl: String
)

data class AppSettings(
    val userAgent: String = "NJVPRO-SMART/1.0 (Android; ExoPlayer)",
    val liveFormat: String = "ts", // "ts" or "m3u8"
    val bufferMs: Int = 15000
)
