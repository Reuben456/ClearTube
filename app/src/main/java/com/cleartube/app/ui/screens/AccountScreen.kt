package com.cleartube.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.cleartube.app.Graph
import com.cleartube.app.data.auth.DeviceCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(showMessage: (String) -> Unit) {
    val account by Graph.auth.account.collectAsState()
    val configured by Graph.auth.configured.collectAsState()
    var editingClient by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val acc = account
        when {
            acc != null -> SignedIn(acc.name, acc.email, acc.picture, showMessage)
            !configured || editingClient -> ClientSetup(onDone = { editingClient = false })
            else -> {
                SignIn(showMessage)
                TextButton({ editingClient = true }) { Text("Change OAuth client") }
            }
        }
    }
}

@Composable
private fun SignIn(showMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    Icon(Icons.Rounded.AccountCircle, null, Modifier.size(88.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Sign in with Google", style = MaterialTheme.typography.titleLarge)

    val c = code
    if (c == null) {
        Text(
            "You'll get a short code. Enter it at google.com/device in any browser (this phone or another device) and approve access.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button({
            error = null
            job = scope.launch {
                runCatching {
                    val dc = Graph.auth.startDeviceLogin()
                    code = dc
                    copy(ctx, dc.userCode)
                    Graph.auth.awaitDeviceLogin(dc)
                }.onSuccess { showMessage("Signed in") }
                    .onFailure { if (it !is kotlinx.coroutines.CancellationException) error = it.message }
                code = null
            }
        }, Modifier.fillMaxWidth()) { Text("Get sign-in code") }
    } else {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("1. Open", style = MaterialTheme.typography.labelLarge)
                Text(c.verificationUrl.removePrefix("https://"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text("2. Enter this code", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                SelectionContainer {
                    Text(c.userCode, fontSize = 34.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 4.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton({ copy(ctx, c.userCode); showMessage("Code copied") }) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Text(" Copy")
                    }
                    Button({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.verificationUrl))) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Text(" Open browser")
                    }
                }
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("  Waiting for you to approve…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TextButton({ job?.cancel(); code = null }) { Text("Cancel") }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun ClientSetup(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var id by remember { mutableStateOf(Graph.auth.savedClientId) }
    var secret by remember { mutableStateOf("") }

    Text("One-time Google setup", style = MaterialTheme.typography.titleLarge)
    Text(
        "Google only lets apps use your YouTube account through an OAuth client you own. It's free and takes about 3 minutes, " +
            "and you only need to do it once. Browsing, playback, captions and local subscriptions all work without this.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "Open console.cloud.google.com and create a project.",
                "APIs & Services → Library → enable \"YouTube Data API v3\".",
                "OAuth consent screen → External → add your Gmail under Test users.",
                "Credentials → Create credentials → OAuth client ID → type \"TVs and Limited Input devices\".",
                "Copy the Client ID and Client secret below.",
            ).forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium) }
            OutlinedButton(
                { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/apis/credentials"))) },
                Modifier.fillMaxWidth(),
            ) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Text(" Open Google Cloud Console") }
        }
    }
    val looksLikeId = id.trim().endsWith(".apps.googleusercontent.com")
    OutlinedTextField(
        id, { id = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Client ID") }, singleLine = true,
        isError = id.isNotBlank() && !looksLikeId,
        supportingText = if (id.isNotBlank() && !looksLikeId) { { Text("Client IDs end with .apps.googleusercontent.com") } } else null,
    )
    OutlinedTextField(secret, { secret = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Client secret") }, singleLine = true)
    Button(
        { Graph.auth.saveClient(id, secret); onDone() },
        Modifier.fillMaxWidth(),
        enabled = id.isNotBlank() && secret.isNotBlank(),
    ) { Text("Save") }
}

@Composable
private fun SignedIn(name: String, email: String, picture: String?, showMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    AsyncImage(picture, null, Modifier.size(96.dp).clip(CircleShape))
    Text(name, style = MaterialTheme.typography.titleLarge)
    Text(email, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton({
        scope.launch {
            runCatching { Graph.library.refreshAccountSubscriptions() }
            showMessage("Subscriptions refreshed")
        }
    }, Modifier.fillMaxWidth()) { Text("Refresh subscriptions") }
    OutlinedButton({
        scope.launch {
            runCatching { Graph.library.importAccountSubscriptionsLocally() }
                .onSuccess { showMessage("Copied $it subscriptions to this device") }
                .onFailure { showMessage(it.message ?: "Import failed") }
        }
    }, Modifier.fillMaxWidth()) { Text("Keep a copy of subscriptions on this device") }
    Button({ scope.launch { Graph.auth.signOut() } }, Modifier.fillMaxWidth()) { Text("Sign out") }
}

private fun copy(ctx: Context, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", text))
}
