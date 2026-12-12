package com.nerorium.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val synced: List<LyricLine>, val plain: String?, val instrumental: Boolean) {
    val isEmpty get() = synced.isEmpty() && plain.isNullOrBlank() && !instrumental
}

@Serializable
private data class LrclibTrack(
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Double = 0.0,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

class LyricsRepository(private val dir: File) {
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<String, Lyrics>()

    @Volatile
    var serverId: String = ""

    private fun file(id: String) = File(dir, "${serverId.replace(UNSAFE, "_")}/${id.replace(UNSAFE, "_")}.json")

    private fun toLyrics(t: LrclibTrack) = Lyrics(parseLrc(t.syncedLyrics.orEmpty()), t.plainLyrics, t.instrumental)

    suspend fun get(id: String, title: String, artist: String, album: String?, durationSec: Int): Lyrics {
        val key = "$serverId/$id"
        cache[key]?.let { return it }
        return withContext(Dispatchers.IO) {
            val f = file(id)
            val stored = runCatching { json.decodeFromString<LrclibTrack>(f.readText()) }.getOrNull()
            if (stored != null) return@withContext toLyrics(stored).also { cache[key] = it }

            val track = fetchExact(title, artist, album, durationSec) ?: search(title, artist, durationSec)
            val lyrics = track?.let(::toLyrics) ?: Lyrics(emptyList(), null, false)
            if (track != null) runCatching {
                f.parentFile?.mkdirs()
                f.writeText(json.encodeToString(LrclibTrack.serializer(), track))
            }
            lyrics.also { cache[key] = it }
        }
    }

    suspend fun cacheSize(): Long = withContext(Dispatchers.IO) { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cache.clear()
        dir.deleteRecursively()
        Unit
    }

    private fun request(path: String, params: Map<String, String>): String? {
        val url = "https://lrclib.net/api/$path".toHttpUrl().newBuilder()
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val req = Request.Builder().url(url).header("User-Agent", "Nerorium/0.1").build()
        return http.newCall(req).execute().use { res ->
            when {
                res.code == 404 -> null
                !res.isSuccessful -> throw ApiException("LRCLIB HTTP ${res.code}")
                else -> res.body!!.string()
            }
        }
    }

    private fun fetchExact(title: String, artist: String, album: String?, durationSec: Int): LrclibTrack? {
        val params = mutableMapOf("track_name" to title, "artist_name" to artist)
        album?.let { params["album_name"] = it }
        if (durationSec > 0) params["duration"] = "$durationSec"
        return request("get", params)?.let { json.decodeFromString<LrclibTrack>(it) }
    }

    private fun search(title: String, artist: String, durationSec: Int): LrclibTrack? {
        val body = request("search", mapOf("track_name" to title, "artist_name" to artist)) ?: return null
        val results = json.decodeFromString<List<LrclibTrack>>(body)
        return results
            .filter { durationSec <= 0 || abs(it.duration - durationSec) <= 3 }
            .let { list -> list.firstOrNull { !it.syncedLyrics.isNullOrBlank() } ?: list.firstOrNull() }
    }
}

private val UNSAFE = Regex("[^A-Za-z0-9_-]")

private val timeTag = Regex("""\[(\d+):(\d{2})(?:[.:](\d{1,3}))?]""")

fun parseLrc(text: String): List<LyricLine> =
    text.lineSequence().flatMap { line ->
        val tags = timeTag.findAll(line).toList()
        val content = line.substring(tags.lastOrNull()?.range?.last?.plus(1) ?: 0).trim()
        tags.map { m ->
            val (min, sec, frac) = m.destructured
            val ms = frac.padEnd(3, '0').ifEmpty { "0" }.toLong()
            LyricLine(min.toLong() * 60_000 + sec.toLong() * 1000 + ms, content)
        }
    }.sortedBy { it.timeMs }.toList()
