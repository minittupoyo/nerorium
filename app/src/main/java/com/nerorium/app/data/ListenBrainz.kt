package com.nerorium.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

const val LISTENBRAINZ_DEFAULT_URL = "https://api.listenbrainz.org"

data class ListenBrainzConfig(
    val enabled: Boolean = false,
    val url: String = LISTENBRAINZ_DEFAULT_URL,
    val token: String = "",
    val user: String = "",
) {
    val ready get() = enabled && token.isNotEmpty()
}

fun normalizeListenBrainzUrl(input: String): String {
    val s = input.trim().trimEnd('/').removeSuffix("/1").trimEnd('/')
    return if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"
}

class HttpStatusException(val code: Int, message: String) : Exception(message)

@Serializable
data class PendingListen(
    val listenedAt: Long,
    val artist: String,
    val track: String,
    val release: String?,
    val durationMs: Long,
)

class ListenBrainzClient(baseUrl: String, private val token: String) {
    private val base = normalizeListenBrainzUrl(baseUrl)
    private val http = OkHttpClient()

    suspend fun validate(): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/1/validate-token").header("Authorization", "Token $token").build()
        http.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw HttpStatusException(res.code, "HTTP ${res.code}")
            val obj = Json.parseToJsonElement(body) as? JsonObject
            if ((obj?.get("valid") as? JsonPrimitive)?.content != "true") throw ApiException("Invalid token")
            (obj["user_name"] as? JsonPrimitive)?.content.orEmpty()
        }
    }

    suspend fun playingNow(l: PendingListen) = submit("playing_now", l, withTime = false)

    suspend fun single(l: PendingListen) = submit("single", l, withTime = true)

    private suspend fun submit(type: String, l: PendingListen, withTime: Boolean) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("listen_type", type)
            put("payload", buildJsonArray {
                add(buildJsonObject {
                    if (withTime) put("listened_at", l.listenedAt)
                    putJsonObject("track_metadata") {
                        put("artist_name", l.artist)
                        put("track_name", l.track)
                        l.release?.let { put("release_name", it) }
                        putJsonObject("additional_info") {
                            put("media_player", "Nerorium")
                            put("submission_client", "Nerorium")
                            if (l.durationMs > 0) put("duration_ms", l.durationMs)
                        }
                    }
                })
            })
        }
        val req = Request.Builder()
            .url("$base/1/submit-listens")
            .header("Authorization", "Token $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw HttpStatusException(res.code, "HTTP ${res.code}")
        }
    }
}

class ListenQueue(private val file: File) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(): MutableList<PendingListen> =
        runCatching { json.decodeFromString<List<PendingListen>>(file.readText()) }.getOrDefault(emptyList()).toMutableList()

    private fun write(list: List<PendingListen>) {
        file.writeText(json.encodeToString(list))
    }

    suspend fun add(l: PendingListen) = withContext(Dispatchers.IO) {
        mutex.withLock { write(read().apply { add(l) }) }
    }

    // 送信できたものと恒久的に拒否されたものを取り除き、通信エラーなどで止まる
    suspend fun flush(client: ListenBrainzClient) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = read()
            while (list.isNotEmpty()) {
                try {
                    client.single(list.first())
                } catch (e: HttpStatusException) {
                    if (e.code != 400) break
                } catch (e: java.io.IOException) {
                    break
                }
                list.removeAt(0)
                write(list)
            }
        }
    }
}
