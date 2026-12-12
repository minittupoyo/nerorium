package com.nerorium.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.store by preferencesDataStore("settings")

data class Server(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val user: String,
    val password: String,
)

@Serializable
private class StoredServer(val id: String, val name: String, val url: String, val user: String, val password: String)

class SettingsStore(private val context: Context) {
    private val serversKey = stringPreferencesKey("servers")
    private val activeKey = stringPreferencesKey("active_server")
    private val lyricsKey = booleanPreferencesKey("lyrics_visible")
    private val bitrateKey = intPreferencesKey("stream_bitrate")
    private val formatKey = stringPreferencesKey("stream_format")
    private val mobileBitrateKey = intPreferencesKey("stream_bitrate_mobile")
    private val mobileFormatKey = stringPreferencesKey("stream_format_mobile")
    private val lbEnabledKey = booleanPreferencesKey("lb_enabled")
    private val lbUrlKey = stringPreferencesKey("lb_url")
    private val lbTokenKey = stringPreferencesKey("lb_token")
    private val lbUserKey = stringPreferencesKey("lb_user")
    private val legacyUrl = stringPreferencesKey("url")
    private val legacyUser = stringPreferencesKey("user")
    private val legacyPass = stringPreferencesKey("password")

    suspend fun loadServers(): List<Server> {
        val p = context.store.data.first()
        p[serversKey]?.let { json ->
            return runCatching { Json.decodeFromString<List<StoredServer>>(json) }.getOrDefault(emptyList())
                .map { Server(it.id, it.name, it.url, it.user, SecretBox.decrypt(it.password).orEmpty()) }
        }
        val url = p[legacyUrl] ?: return emptyList()
        val server = Server(
            name = hostOf(url), url = url, user = p[legacyUser].orEmpty(), password = p[legacyPass].orEmpty(),
        )
        saveServers(listOf(server))
        context.store.edit {
            it.remove(legacyUrl)
            it.remove(legacyUser)
            it.remove(legacyPass)
        }
        return listOf(server)
    }

    suspend fun saveServers(servers: List<Server>) {
        val json = Json.encodeToString(
            servers.map { StoredServer(it.id, it.name, it.url, it.user, SecretBox.encrypt(it.password)) },
        )
        context.store.edit { it[serversKey] = json }
    }

    suspend fun activeId(): String? = context.store.data.first()[activeKey]

    suspend fun setActiveId(id: String?) {
        context.store.edit { if (id == null) it.remove(activeKey) else it[activeKey] = id }
    }

    suspend fun streaming(): Pair<StreamQuality, StreamQuality> = context.store.data.first().let {
        val wifi = StreamQuality(it[bitrateKey] ?: 0, it[formatKey].orEmpty())
        wifi to StreamQuality(it[mobileBitrateKey] ?: wifi.bitrate, it[mobileFormatKey] ?: wifi.format)
    }

    suspend fun setStreaming(wifi: StreamQuality, mobile: StreamQuality) {
        context.store.edit {
            it[bitrateKey] = wifi.bitrate
            it[formatKey] = wifi.format
            it[mobileBitrateKey] = mobile.bitrate
            it[mobileFormatKey] = mobile.format
        }
    }

    suspend fun listenBrainz(): ListenBrainzConfig = context.store.data.first().let {
        ListenBrainzConfig(
            enabled = it[lbEnabledKey] ?: false,
            url = it[lbUrlKey] ?: LISTENBRAINZ_DEFAULT_URL,
            token = it[lbTokenKey]?.let(SecretBox::decrypt).orEmpty(),
            user = it[lbUserKey].orEmpty(),
        )
    }

    suspend fun setListenBrainz(c: ListenBrainzConfig) {
        context.store.edit {
            it[lbEnabledKey] = c.enabled
            it[lbUrlKey] = c.url
            it[lbTokenKey] = SecretBox.encrypt(c.token)
            it[lbUserKey] = c.user
        }
    }

    suspend fun lyricsVisible(): Boolean = context.store.data.first()[lyricsKey] ?: false

    suspend fun setLyricsVisible(value: Boolean) {
        context.store.edit { it[lyricsKey] = value }
    }
}

fun hostOf(url: String): String =
    url.substringAfter("://").substringBefore('/').ifBlank { url }
