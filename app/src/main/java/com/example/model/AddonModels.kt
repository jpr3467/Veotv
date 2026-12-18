package com.example.model

enum class AddonPlatform(val displayName: String) {
    STREMIO("Stremio"),
    NUVIO("Nuvio")
}

data class AddonCatalogSpec(
    val type: String,
    val id: String,
    val name: String,
    val supportsSearch: Boolean = false,
    val genres: List<String> = emptyList()
)

data class InstalledAddon(
    val id: Long,
    val addonId: String,
    val name: String,
    val version: String,
    val description: String,
    val logoUrl: String,
    val platform: AddonPlatform,
    val maskedManifestUrl: String,
    val types: List<String>,
    val resources: List<String>,
    val catalogs: List<AddonCatalogSpec>,
    val isEnabled: Boolean
)

data class AddonMediaItem(
    val id: String,
    val type: String, // "movie" or "series"
    val title: String,
    val posterUrl: String,
    val backgroundUrl: String,
    val releaseInfo: String,
    val description: String,
    val addonName: String,
    val addonDbId: Long,
    val genres: List<String> = emptyList(),
    val catalogTag: String = ""
)

data class EditorialCarousel(
    val key: String,
    val title: String,
    val subtitle: String,
    val addonItems: List<AddonMediaItem> = emptyList(),
    val vodChannels: List<ChannelWithEpg> = emptyList()
)

data class AddonEpisode(
    val id: String,
    val season: Int,
    val episode: Int,
    val title: String,
    val overview: String,
    val thumbnailUrl: String
)

data class AddonMetaDetail(
    val description: String = "",
    val backgroundUrl: String = "",
    val posterUrl: String = "",
    val releaseInfo: String = "",
    val genres: List<String> = emptyList(),
    val episodes: List<AddonEpisode> = emptyList()
)

data class AddonSubtitleTrack(
    val url: String,
    val lang: String,
    val label: String
)

data class AddonStreamOption(
    val title: String,
    val subtitleInfo: String,
    val streamUrl: String,
    val headers: Map<String, String>,
    val addonName: String,
    val externalSubtitles: List<AddonSubtitleTrack> = emptyList(),
    val qualityTag: String = "",
    val languageHint: String = "",
    val isTorrentP2P: Boolean = false,
    val infoHash: String = "",
    val fileIdx: Int? = null,
    val magnetUri: String = "",
    val trackers: List<String> = emptyList()
)

data class AddonStreamsFetchResult(
    val streams: List<AddonStreamOption>,
    val torrentOnlyCount: Int = 0
)

data class VodSourceOption(
    val id: String,
    val title: String,
    val details: String,
    val streamUrl: String,
    val headers: Map<String, String>,
    val sourceBadge: String,
    val externalSubtitles: List<AddonSubtitleTrack> = emptyList(),
    val isFromM3u: Boolean = false,
    val isTorrentP2P: Boolean = false,
    val infoHash: String = "",
    val fileIdx: Int? = null,
    val magnetUri: String = ""
)

data class VodWatchProgress(
    val mediaKey: String,
    val title: String,
    val mediaType: String,
    val posterUrl: String,
    val backgroundUrl: String,
    val releaseInfo: String,
    val description: String,
    val addonDbId: Long,
    val addonMediaId: String,
    val addonName: String,
    val m3uChannelId: Long,
    val episodeId: String,
    val episodeSeason: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val lastStreamUrl: String,
    val lastSourceBadge: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMillis: Long
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else 0f
}

data class PhoneAccountProfile(
    val phoneE164: String,
    val displayName: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val savedPlaylistsCount: Int = 0,
    val savedAddonsCount: Int = 0,
    val linkedScreensCount: Int = 1,
    val maxScreensAllowed: Int = MAX_SCREENS
) {
    companion object {
        const val MAX_SCREENS = 7
    }
}

enum class DebridProvider(val displayName: String) {
    NONE("Sin Debrid"),
    REAL_DEBRID("Real-Debrid"),
    TORBOX("TorBox"),
    ALLDEBRID("AllDebrid")
}

data class TorrentBridgeConfig(
    val torrServerUrl: String = "",
    val debridProvider: DebridProvider = DebridProvider.NONE,
    val hasDebridToken: Boolean = false
)

