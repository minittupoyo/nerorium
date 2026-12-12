package com.nerorium.app.ui

import androidx.compose.ui.res.stringResource
import com.nerorium.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nerorium.app.data.Server
import com.nerorium.app.data.hostOf
import com.nerorium.app.data.SubsonicClient
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(onBack: (() -> Unit)? = null, onLoggedIn: (Server) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val connFailed = stringResource(R.string.connection_failed)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Nerorium", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            name, { name = it },
            label = { Text(stringResource(R.string.name_optional)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            url, { url = it },
            label = { Text(stringResource(R.string.server_url)) },
            placeholder = { Text("http://192.168.0.10:4533") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            user, { user = it },
            label = { Text(stringResource(R.string.username)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            password, { password = it },
            label = { Text(stringResource(R.string.password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !busy && url.isNotBlank() && user.isNotBlank(),
            onClick = {
                busy = true
                error = null
                scope.launch {
                    val u = url.trim()
                    val server = Server(name = name.trim().ifBlank { hostOf(u) }, url = u, user = user.trim(), password = password)
                    runCatching { SubsonicClient(server.url, server.user, server.password).ping() }
                        .onSuccess { onLoggedIn(server) }
                        .onFailure {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            error = it.message ?: connFailed
                        }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.connect))
        }
        if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
    }
}
