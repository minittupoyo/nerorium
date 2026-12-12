package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.text.format.Formatter
import androidx.compose.ui.platform.LocalContext
import com.nerorium.app.data.ListenBrainzClient
import com.nerorium.app.data.ListenBrainzConfig
import com.nerorium.app.data.LyricsRepository
import com.nerorium.app.data.normalizeListenBrainzUrl
import com.nerorium.app.data.Server
import com.nerorium.app.data.StreamQuality
import com.nerorium.app.data.SubsonicClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    servers: List<Server>,
    activeId: String?,
    lyrics: LyricsRepository,
    listenBrainz: ListenBrainzConfig,
    onListenBrainz: (ListenBrainzConfig) -> Unit,
    wifi: StreamQuality,
    mobile: StreamQuality,
    onStreaming: (StreamQuality, StreamQuality) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onSave: (Server) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<Server?>(null) }
    var editingLb by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { cacheSize = lyrics.cacheSize() }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .safeDrawingPadding(),
    ) {
        BackTopBar(stringResource(R.string.settings), onBack)
        LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    stringResource(R.string.servers),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(servers, key = { it.id }) { s ->
                ListItem(
                    headlineContent = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${s.user} @ ${s.url}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = if (s.id == activeId) ({ Icon(Icons.Default.Check, stringResource(R.string.active)) }) else null,
                    modifier = Modifier.clickable { editing = s },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.add_server)) },
                    leadingContent = { Icon(Icons.Default.Add, null) },
                    modifier = Modifier.clickable(onClick = onAdd),
                )
            }
            item {
                SectionLabel("ListenBrainz", top = 24.dp)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.scrobble)) },
                    supportingContent = {
                        Text(
                            when {
                                listenBrainz.token.isEmpty() -> stringResource(R.string.not_configured)
                                listenBrainz.user.isNotEmpty() -> "${listenBrainz.user} @ ${listenBrainz.url}"
                                else -> listenBrainz.url
                            },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = listenBrainz.enabled,
                            enabled = listenBrainz.token.isNotEmpty(),
                            onCheckedChange = { onListenBrainz(listenBrainz.copy(enabled = it)) },
                        )
                    },
                    modifier = Modifier.clickable { editingLb = true },
                )
            }
            item {
                SectionLabel(stringResource(R.string.streaming_wifi), top = 16.dp)
                QualityItems(wifi) { onStreaming(it, mobile) }
                SectionLabel(stringResource(R.string.streaming_mobile), top = 16.dp)
                QualityItems(mobile) { onStreaming(wifi, it) }
                Text(
                    stringResource(R.string.streaming_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                Text(
                    stringResource(R.string.cache),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.lyrics_cache)) },
                    supportingContent = { Text(cacheSize?.let { Formatter.formatShortFileSize(ctx, it) } ?: stringResource(R.string.calculating)) },
                    trailingContent = {
                        TextButton(
                            enabled = (cacheSize ?: 0L) > 0L,
                            onClick = {
                                scope.launch {
                                    lyrics.clearCache()
                                    cacheSize = lyrics.cacheSize()
                                }
                            },
                        ) { Text(stringResource(R.string.clear)) }
                    },
                )
            }
        }
    }

    if (editingLb) {
        ListenBrainzDialog(
            config = listenBrainz,
            onDismiss = { editingLb = false },
            onSave = { onListenBrainz(it); editingLb = false },
        )
    }

    editing?.let { s ->
        EditServerDialog(
            server = s,
            onDismiss = { editing = null },
            onSave = { onSave(it); editing = null },
            onDelete = { onDelete(s.id); editing = null },
        )
    }
}

@Composable
private fun EditServerDialog(
    server: Server,
    onDismiss: () -> Unit,
    onSave: (Server) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(server.name) }
    var url by remember { mutableStateOf(server.url) }
    var user by remember { mutableStateOf(server.user) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val connFailed = stringResource(R.string.connection_failed)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.edit_server)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                OutlinedTextField(
                    url, { url = it }, label = { Text(stringResource(R.string.server_url)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.username)) }, singleLine = true)
                OutlinedTextField(
                    password, { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    placeholder = { Text(stringResource(R.string.unchanged)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && url.isNotBlank() && user.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val updated = server.copy(
                            name = name.trim().ifBlank { com.nerorium.app.data.hostOf(url.trim()) },
                            url = url.trim(),
                            user = user.trim(),
                            password = password.ifEmpty { server.password },
                        )
                        runCatching { SubsonicClient(updated.url, updated.user, updated.password).ping() }
                            .onSuccess { onSave(updated) }
                            .onFailure {
                                if (it is CancellationException) throw it
                                error = it.message ?: connFailed
                            }
                        busy = false
                    }
                },
            ) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !busy, onClick = { confirmDelete = true }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.remove_server)) },
            text = { Text(stringResource(R.string.remove_server_confirm, server.name)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.remove)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val BITRATES = listOf(0, 320, 256, 192, 128, 96)
private val FORMATS = listOf("", "mp3", "opus", "aac")

@Composable
private fun QualityItems(q: StreamQuality, onChange: (StreamQuality) -> Unit) {
    ChoiceItem(
        stringResource(R.string.max_bitrate), q.bitrate, BITRATES, { if (it == 0) stringResource(R.string.original_quality) else "$it kbps" },
    ) { onChange(q.copy(bitrate = it)) }
    ChoiceItem(stringResource(R.string.format), q.format, FORMATS, { it.ifEmpty { stringResource(R.string.server_default) } }) { onChange(q.copy(format = it)) }
}

@Composable
private fun SectionLabel(text: String, top: androidx.compose.ui.unit.Dp) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 8.dp),
    )
}

@Composable
private fun <T> ChoiceItem(title: String, value: T, options: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(label(value)) },
            modifier = Modifier.clickable { open = true },
        )
        DropdownMenu(open, { open = false }, offset = androidx.compose.ui.unit.DpOffset(16.dp, 0.dp)) {
            options.forEach {
                DropdownMenuItem(
                    text = { Text(label(it)) },
                    trailingIcon = { if (it == value) Icon(Icons.Default.Check, null) },
                    onClick = { open = false; onSelect(it) },
                )
            }
        }
    }
}

@Composable
private fun ListenBrainzDialog(config: ListenBrainzConfig, onDismiss: () -> Unit, onSave: (ListenBrainzConfig) -> Unit) {
    var url by remember { mutableStateOf(config.url) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val connFailed = stringResource(R.string.connection_failed)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("ListenBrainz") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it }, label = { Text(stringResource(R.string.server_url)) }, singleLine = true,
                    supportingText = { Text(stringResource(R.string.official_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    token, { token = it },
                    label = { Text(stringResource(R.string.user_token)) },
                    placeholder = { if (config.token.isNotEmpty()) Text(stringResource(R.string.unchanged)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && url.isNotBlank() && (token.isNotBlank() || config.token.isNotEmpty()),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val u = normalizeListenBrainzUrl(url)
                        val t = token.trim().ifEmpty { config.token }
                        try {
                            val user = ListenBrainzClient(u, t).validate()
                            onSave(ListenBrainzConfig(enabled = true, url = u, token = t, user = user))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: connFailed
                        }
                        busy = false
                    }
                },
            ) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (config.token.isNotEmpty()) {
                    TextButton(enabled = !busy, onClick = { onSave(ListenBrainzConfig(url = config.url)) }) {
                        Text(stringResource(R.string.disconnect), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
