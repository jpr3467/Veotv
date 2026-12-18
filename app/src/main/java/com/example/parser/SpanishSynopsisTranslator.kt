package com.example.parser

import android.util.Log
import com.example.model.AddonEpisode
import com.example.model.AddonMetaDetail
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SpanishSynopsisTranslator(
    private val okHttpClient: OkHttpClient,
    private val onDeviceFallback: (suspend (String) -> String?)? = null
) {
    private val translationCache = ConcurrentHashMap<String, String>()

    private val shortTimeoutClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val genreMapEsLat: Map<String, String> = mapOf(
        "action" to "Acción",
        "action & adventure" to "Acción y aventura",
        "adventure" to "Aventura",
        "animation" to "Animación",
        "anime" to "Anime",
        "biography" to "Biografía",
        "comedy" to "Comedia",
        "crime" to "Crimen",
        "documentary" to "Documental",
        "drama" to "Drama",
        "family" to "Familiar",
        "fantasy" to "Fantasía",
        "film-noir" to "Cine negro",
        "history" to "Historia",
        "horror" to "Terror",
        "kids" to "Infantil",
        "music" to "Música",
        "musical" to "Musical",
        "mystery" to "Misterio",
        "news" to "Noticias",
        "reality" to "Reality",
        "reality-tv" to "Reality Show",
        "romance" to "Romance",
        "sci-fi" to "Ciencia ficción",
        "sci-fi & fantasy" to "Ciencia ficción y fantasía",
        "science fiction" to "Ciencia ficción",
        "short" to "Cortometraje",
        "soap" to "Telenovela",
        "sport" to "Deportes",
        "sports" to "Deportes",
        "talk" to "Entrevistas",
        "talk-show" to "Programa de entrevistas",
        "thriller" to "Suspenso",
        "war" to "Bélica",
        "war & politics" to "Guerra y política",
        "western" to "Viejo Oeste"
    )

    fun looksAlreadySpanish(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return true
        if (clean.any { it in "áéíóúüñÁÉÍÓÚÜÑ¿¡" }) return true

        val padded = " ${clean.lowercase().replace(Regex("""[^\p{L}\p{N}\s]"""), " ")} "
        val spanishHits = listOf(
            " de ", " la ", " el ", " los ", " las ", " una ", " uno ", " unos ",
            " con ", " para ", " por ", " que ", " cuando ", " mientras ", " sobre ",
            " historia ", " película ", " serie ", " vida ", " familia ", " después "
        ).count { padded.contains(it) }

        val englishHits = listOf(
            " the ", " and ", " with ", " from ", " that ", " this ", " when ",
            " after ", " before ", " into ", " his ", " her ", " their ", " who ",
            " story ", " movie ", " series ", " life ", " family ", " must "
        ).count { padded.contains(it) }

        return spanishHits >= 2 && spanishHits > englishHits
    }

    fun localizeGenresToLatinSpanish(genres: List<String>): List<String> {
        return genres.mapNotNull { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return@mapNotNull null
            genreMapEsLat[trimmed.lowercase()] ?: trimmed
        }.distinct()
    }

    fun polishLatinAmericanSpanish(text: String): String {
        var result = text.trim()
        if (result.isEmpty()) return result

        val replacements = listOf(
            Regex("""\bvosotros\b""", RegexOption.IGNORE_CASE) to "ustedes",
            Regex("""\bvuestro\b""", RegexOption.IGNORE_CASE) to "su",
            Regex("""\bvuestra\b""", RegexOption.IGNORE_CASE) to "su",
            Regex("""\bvuestros\b""", RegexOption.IGNORE_CASE) to "sus",
            Regex("""\bvuestras\b""", RegexOption.IGNORE_CASE) to "sus",
            Regex("""\bordenador\b""", RegexOption.IGNORE_CASE) to "computadora",
            Regex("""\bordenadores\b""", RegexOption.IGNORE_CASE) to "computadoras",
            Regex("""\bteléfono móvil\b""", RegexOption.IGNORE_CASE) to "celular",
            Regex("""\bcoche\b""", RegexOption.IGNORE_CASE) to "auto",
            Regex("""\bcoches\b""", RegexOption.IGNORE_CASE) to "autos",
            Regex("""\bconducir\b""", RegexOption.IGNORE_CASE) to "manejar",
            Regex("""\bvale,\b""", RegexOption.IGNORE_CASE) to "está bien,",
            Regex("""\bchaval\b""", RegexOption.IGNORE_CASE) to "chico",
            Regex("""\bchavales\b""", RegexOption.IGNORE_CASE) to "chicos",
            Regex("""\btío\b""", RegexOption.IGNORE_CASE) to "tipo",
            Regex("""\bguay\b""", RegexOption.IGNORE_CASE) to "genial",
            Regex("""\bapartamento\b""", RegexOption.IGNORE_CASE) to "departamento"
        )

        for ((pattern, replacement) in replacements) {
            result = pattern.replace(result, replacement)
        }
        return result.replace(Regex("""\s{2,}"""), " ").trim()
    }

    suspend fun translateToLatinSpanish(text: String): String = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isBlank() || looksAlreadySpanish(clean)) return@withContext clean

        translationCache[clean]?.let { return@withContext it }

        val networkEs419 = runCatching {
            translateViaGoogleEs419(clean)
        }.onFailure {
            if (it is CancellationException) throw it
        }.getOrNull()

        if (!networkEs419.isNullOrBlank()) {
            val polished = polishLatinAmericanSpanish(networkEs419)
            translationCache[clean] = polished
            return@withContext polished
        }

        val onDeviceEs = runCatching {
            onDeviceFallback?.invoke(clean) ?: translateViaMlKit(clean)
        }.onFailure {
            if (it is CancellationException) throw it
        }.getOrNull()

        if (!onDeviceEs.isNullOrBlank()) {
            val polished = polishLatinAmericanSpanish(onDeviceEs)
            translationCache[clean] = polished
            return@withContext polished
        }

        clean
    }

    suspend fun localizeMetaDetail(
        detail: AddonMetaDetail,
        activeSeason: Int = 1
    ): AddonMetaDetail = coroutineScope {
        val translatedDescDeferred = async {
            if (detail.description.isBlank()) "" else translateToLatinSpanish(detail.description)
        }
        val localizedGenres = localizeGenresToLatinSpanish(detail.genres)
        val targetSeason = if (detail.episodes.any { it.season == activeSeason }) {
            activeSeason
        } else {
            detail.episodes.firstOrNull()?.season ?: activeSeason
        }
        val localizedEpisodesDeferred = async {
            localizeEpisodesForSeason(detail.episodes, targetSeason)
        }

        detail.copy(
            description = translatedDescDeferred.await(),
            genres = localizedGenres,
            episodes = localizedEpisodesDeferred.await()
        )
    }

    suspend fun localizeEpisodesForSeason(
        episodes: List<AddonEpisode>,
        season: Int
    ): List<AddonEpisode> = coroutineScope {
        if (episodes.isEmpty()) return@coroutineScope episodes

        val targetIds = episodes
            .filter { it.season == season && it.overview.isNotBlank() && !looksAlreadySpanish(it.overview) }
            .take(24)
            .map { it.id }
            .toSet()

        if (targetIds.isEmpty()) return@coroutineScope episodes

        val translatedById = episodes
            .filter { it.id in targetIds }
            .map { ep ->
                async {
                    ep.id to translateToLatinSpanish(ep.overview)
                }
            }
            .awaitAll()
            .toMap()

        episodes.map { ep ->
            val translated = translatedById[ep.id]
            if (!translated.isNullOrBlank()) {
                ep.copy(overview = translated)
            } else {
                ep
            }
        }
    }

    private fun translateViaGoogleEs419(text: String): String? {
        val clipped = text.take(1800)
        val encoded = URLEncoder.encode(clipped, StandardCharsets.UTF_8.name())
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=es-419&dt=t&q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .build()

        shortTimeoutClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return null
            val outer = JSONArray(body)
            val segments = outer.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until segments.length()) {
                val part = segments.optJSONArray(i)?.optString(0).orEmpty()
                sb.append(part)
            }
            return sb.toString().trim().takeIf { it.isNotBlank() }
        }
    }

    private suspend fun translateViaMlKit(text: String): String? {
        return withTimeoutOrNull(8_000L) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.SPANISH)
                .build()
            val translator = Translation.getClient(options)
            try {
                val conditions = DownloadConditions.Builder().build()
                translator.downloadModelIfNeeded(conditions).await()
                translator.translate(text.take(1800)).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SpanishTranslator", "ML Kit fallback unavailable: ${e.message}")
                null
            } finally {
                runCatching { translator.close() }
            }
        }
    }
}
