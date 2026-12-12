package com.nerorium.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom

data class StreamQuality(val bitrate: Int = 0, val format: String = "")

class ApiException(message: String) : Exception(message)

class SubsonicClient(baseUrl: String, private val user: String, password: String) {
    private val base = baseUrl.trim().trimEnd('/').let {
        if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
    }
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    // saltを固定してURLを安定させ、画像キャッシュを効かせる
    private val salt = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val token = md5(password + salt)

    private fun url(method: String, params: Map<String, String> = emptyMap()): HttpUrl =
        "$base/rest/$method".toHttpUrl().newBuilder().apply {
            addQueryParameter("u", user)
            addQueryParameter("t", token)
            addQueryParameter("s", salt)
            addQueryParameter("v", "1.16.1")
            addQueryParameter("c", "nerorium")
            addQueryParameter("f", "json")
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

    private suspend fun call(method: String, params: Map<String, String> = emptyMap()): Response =
        withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url(method, params)).build()).execute().use { res ->
                if (!res.isSuccessful) throw ApiException("HTTP ${res.code}")
                val body = json.decodeFromString<Envelope>(res.body!!.string()).response
                if (body.status != "ok") throw ApiException(body.error?.message ?: "Unknown error")
                body
            }
        }

    @Volatile
    var quality: () -> StreamQuality = { StreamQuality() }

    fun streamUrl(id: String): String {
        val q = quality()
        val params = mutableMapOf("id" to id)
        if (q.bitrate > 0) params["maxBitRate"] = "${q.bitrate}"
        if (q.format.isNotEmpty()) params["format"] = q.format
        if (q.bitrate > 0 || q.format.isNotEmpty()) params["estimateContentLength"] = "true"
        return url("stream", params).toString()
    }

    fun coverUrl(id: String?, size: Int = 400): String? =
        id?.let { url("getCoverArt", mapOf("id" to it, "size" to size.toString())).toString() }

    suspend fun ping() {
        call("ping")
    }

    suspend fun albums(type: String, size: Int, offset: Int): List<Album> =
        call("getAlbumList2", mapOf("type" to type, "size" to "$size", "offset" to "$offset"))
            .albumList2?.album.orEmpty()

    suspend fun artists(): List<Artist> =
        call("getArtists").artists?.index.orEmpty().flatMap { it.artist }

    suspend fun artist(id: String): Artist = call("getArtist", mapOf("id" to id)).artist!!

    suspend fun album(id: String): Album = call("getAlbum", mapOf("id" to id)).album!!

    suspend fun playlists(): List<Playlist> = call("getPlaylists").playlists?.playlist.orEmpty()

    suspend fun playlist(id: String): Playlist = call("getPlaylist", mapOf("id" to id)).playlist!!

    suspend fun search(query: String): SearchResult =
        call("search3", mapOf("query" to query, "artistCount" to "10", "albumCount" to "20", "songCount" to "30"))
            .searchResult3 ?: SearchResult()

    suspend fun starred(): SearchResult = call("getStarred2").starred2 ?: SearchResult()

    suspend fun setStar(id: String, star: Boolean, album: Boolean) {
        call(if (star) "star" else "unstar", mapOf((if (album) "albumId" else "id") to id))
    }

    private fun md5(s: String) =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
