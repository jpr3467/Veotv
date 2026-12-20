package com.example.model

enum class StreamCategory(val displayName: String) {
    NACIONALES("Nacionales"),
    INTERNACIONALES("Internacionales"),
    DEPORTES("Deportes"),
    NOTICIAS("Noticias"),
    PELICULAS("Películas"),
    SERIES("Series"),
    INFANTILES("Infantiles"),
    MUSICA("Música"),
    OTROS("Otros");

    companion object {
        val primaryCategories = listOf(
            NACIONALES,
            INTERNACIONALES,
            DEPORTES,
            NOTICIAS,
            PELICULAS,
            SERIES,
            INFANTILES,
            MUSICA
        )

        fun fromStorage(value: String): StreamCategory {
            return entries.firstOrNull { it.name == value } ?: OTROS
        }
    }
}

enum class PlaylistSourceType {
    URL,
    LOCAL_FILE
}

object CategoryClassifier {
    private val sportsKeywords = listOf(
        "deporte", "sport", "futbol", "fútbol", "soccer", "espn", "fox sport",
        "dazn", "tudn", "tyc", "bein", "nba", "nfl", "ufc", "mlb", "nhl",
        "formula 1", "f1", "tennis", "golf", "motor", "racing", "lucha", "box",
        "win sports", "directv sports", "gol tv", "ligas", "champions"
    )
    private val newsKeywords = listOf(
        "noticia", "news", "24h", "24 horas", "cnn", "bbc", "euronews", "dw ",
        "bloomberg", "cnbc", "msnbc", "fox news", "telediario", "milenio",
        "forotv", "c5n", "tn ", "teleSUR", "france 24", "rt ", "al jazeera", "info"
    )
    private val moviesKeywords = listOf(
        "pelicula", "película", "movie", "cine", "cinema", "film", "vod",
        "hbo", "cinemax", "tcm", "paramount", "starz", "golden", "de pelicula",
        "multipremier", "estudio", "studio", "action", "horror", "terror", "comedia",
        "estrenos", "taquilla", "ppv"
    )
    private val seriesKeywords = listOf(
        "serie", "novela", "drama", "sitcom", "anime", "telenovela",
        "axn", "warner", "sony", "universal", "fx ", "syfy", "amc", "tnt series",
        "netflix", "temporada", "season", "episode"
    )
    private val kidsKeywords = listOf(
        "infantil", "kid", "niño", "nino", "cartoon", "disney", "nick",
        "nickelodeon", "discovery kids", "clan", "boing", "baby", "junior",
        "toons", "paka", "pixar", "dreamworks", "animado"
    )
    private val musicKeywords = listOf(
        "musica", "música", "music", "mtv", "vh1", "telehit", "htv", "radio",
        "hits", "concert", "concierto", "rock", "pop", "jazz", "salsa",
        "reggaeton", "ritmoson", "mezzo", "audio"
    )
    private val nationalKeywords = listOf(
        "nacional", "local", "abierto", "tdt", "general", "entretenimiento",
        "mexico", "méxico", "espana", "españa", "argentina", "colombia",
        "chile", "peru", "perú", "ecuador", "venezuela", "uruguay", "paraguay",
        "bolivia", "costa rica", "panama", "panamá", "guatemala", "republica",
        "caracol", "rcn", "azteca", "televisa", "las estrellas", "telefe",
        "eltrece", "tve", "antena 3", "telecinco", "la sexta", "cuatro"
    )
    private val internationalKeywords = listOf(
        "internacional", "world", "mundo", "global", "documental", "documentary",
        "discovery", "natgeo", "national geographic", "history", "animal planet",
        "travel", "cultura", "science", "ciencia", "europe", "europa", "usa",
        "uk", "france", "italia", "germany", "brasil", "portugal", "latino"
    )

    private val vodVideoExtRegex = Regex("""(?i)\.(mp4|mkv|avi|mov|webm)(?:\?|$)""")
    private val vodSeriesMarkerRegex = Regex("""(?i)\b(s\d{1,2}\s*[-_.]?\s*e\d{1,3}|\d{1,2}x\d{1,3}|temporada|season|episod[io]o|cap[ií]tulo)\b""")

    fun classify(groupTitle: String, channelName: String, streamUrl: String = ""): StreamCategory {
        val pipeIdx = streamUrl.indexOf('|')
        val cleanUrl = if (pipeIdx >= 0) streamUrl.substring(0, pipeIdx).trim() else streamUrl.trim()
        val groupLower = groupTitle.lowercase()
        val nameLower = channelName.lowercase()

        if (cleanUrl.contains("/series/", ignoreCase = true)) {
            return StreamCategory.SERIES
        }
        if (cleanUrl.contains("/movie/", ignoreCase = true)) {
            return StreamCategory.PELICULAS
        }
        val maybeVodExt = cleanUrl.contains(".mp4", ignoreCase = true) ||
            cleanUrl.contains(".mkv", ignoreCase = true) ||
            cleanUrl.contains(".avi", ignoreCase = true) ||
            cleanUrl.contains(".mov", ignoreCase = true) ||
            cleanUrl.contains(".webm", ignoreCase = true)
        if (maybeVodExt && vodVideoExtRegex.containsMatchIn(cleanUrl)) {
            val isSeries = vodSeriesMarkerRegex.containsMatchIn(groupLower) ||
                vodSeriesMarkerRegex.containsMatchIn(nameLower) ||
                containsAny(groupLower, seriesKeywords) ||
                containsAny(nameLower, seriesKeywords)
            return if (isSeries) StreamCategory.SERIES else StreamCategory.PELICULAS
        }

        classifyText(groupLower)?.let { return it }
        classifyText(nameLower)?.let { return it }
        return StreamCategory.OTROS
    }

    private fun containsAny(text: String, keywords: List<String>): Boolean {
        for (i in keywords.indices) {
            if (text.contains(keywords[i])) return true
        }
        return false
    }

    private fun classifyText(text: String): StreamCategory? {
        if (text.isBlank()) return null
        return when {
            sportsKeywords.any { text.contains(it) } -> StreamCategory.DEPORTES
            kidsKeywords.any { text.contains(it) } -> StreamCategory.INFANTILES
            newsKeywords.any { text.contains(it) } -> StreamCategory.NOTICIAS
            musicKeywords.any { text.contains(it) } -> StreamCategory.MUSICA
            moviesKeywords.any { text.contains(it) } -> StreamCategory.PELICULAS
            seriesKeywords.any { text.contains(it) } -> StreamCategory.SERIES
            nationalKeywords.any { text.contains(it) } -> StreamCategory.NACIONALES
            internationalKeywords.any { text.contains(it) } -> StreamCategory.INTERNACIONALES
            else -> null
        }
    }
}

data class Playlist(
    val id: Long,
    val name: String,
    val sourceType: PlaylistSourceType,
    val maskedSource: String,
    val epgUrl: String?,
    val channelCount: Int,
    val lastUpdatedMillis: Long,
    val isActive: Boolean,
    val hasCredentials: Boolean
)

data class Channel(
    val id: Long,
    val playlistId: Long,
    val name: String,
    val tvgId: String,
    val tvgName: String,
    val logoUrl: String,
    val rawGroupTitle: String,
    val category: StreamCategory,
    val maskedStreamUrl: String,
    val language: String,
    val country: String,
    val isFavorite: Boolean,
    val isFeatured: Boolean,
    val sortOrder: Int
)

data class EpgProgram(
    val id: Long,
    val channelEpgId: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long
) {
    fun progressFraction(nowMillis: Long = System.currentTimeMillis()): Float {
        val total = (endTimeMillis - startTimeMillis).coerceAtLeast(1L)
        val elapsed = (nowMillis - startTimeMillis).coerceIn(0L, total)
        return (elapsed.toDouble() / total.toDouble()).toFloat()
    }
}

data class ChannelWithEpg(
    val channel: Channel,
    val currentProgram: EpgProgram? = null,
    val nextProgram: EpgProgram? = null
)

data class WatchHistoryItem(
    val channel: Channel,
    val watchedAtMillis: Long,
    val lastPositionMillis: Long
)
