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
    val languageHint: String = ""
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
    val isFromM3u: Boolean = false
)
