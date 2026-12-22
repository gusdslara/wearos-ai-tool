package com.wearports.ai.companion

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Trash
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** Mirror of the watch's PairContract. Keep both copies in sync. */
private object Contract {
    const val PATH_KEYS = "/wearai/keys"
    const val PATH_STATUS = "/wearai/status"
    const val PATH_ACK = "/wearai/ack"
}

private data class Prov(val id: String, val label: String, val icon: Int, val hint: String, val prefix: String, val console: String, val note: String)

private val providers = listOf(
    Prov("gemini", "Gemini", R.drawable.ic_gemini, "AIza…", "AIza", "https://aistudio.google.com/apikey",
        "Google AI Studio > Get API key. Tem cota gratuita."),
    Prov("openai", "ChatGPT", R.drawable.ic_chatgpt, "sk-…", "sk-", "https://platform.openai.com/api-keys",
        "OpenAI Platform > API keys. Precisa de créditos (é separado do ChatGPT Plus)."),
    Prov("perplexity", "Perplexity", R.drawable.ic_perplexity, "pplx-…", "pplx-", "https://www.perplexity.ai/account/api/keys",
        "Perplexity > API. Precisa de créditos (é separado do Pro)."),
)

private fun detectProviderForKey(text: String): Prov? {
    val clean = text.trim()
    if (clean.length < 20) return null
    return providers.firstOrNull { clean.startsWith(it.prefix) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // `adb shell am start -n com.wearports.ai/com.wearports.ai.companion.MainActivity --ez demo true`
        val demo = intent.getBooleanExtra("demo", false)
        setContent { CompanionTheme { Surface(Modifier.fillMaxSize()) { SetupScreen(demo) } } }
    }
}

@Composable
private fun CompanionTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF8AD4B9), background = Color(0xFF0B0B0C), surface = Color(0xFF0B0B0C))
        else -> lightColorScheme(primary = Color(0xFF16775A))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun SetupScreen(demo: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val values = remember { mutableStateMapOf<String, String>() }
    val visible = remember { mutableStateMapOf<String, Boolean>() }
    val nodes = remember { mutableStateListOf<Node>() }
    var loading by remember { mutableStateOf(true) }
    var configured by remember { mutableStateOf<Set<String>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var demoWatch by remember { mutableStateOf<String?>(null) }
    var detectedClip by remember { mutableStateOf<Pair<Prov, String>?>(null) }

    fun scanClipboard() {
        runCatching {
            val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip
            val text = clip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
            val match = detectProviderForKey(text)
            detectedClip = if (match != null && values[match.id] != text) match to text else null
        }
    }

    DisposableEffect(ctx) {
        val lifecycle = (ctx as? ComponentActivity)?.lifecycle
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) scanClipboard()
        }
        lifecycle?.addObserver(obs)
        onDispose { lifecycle?.removeObserver(obs) }
    }

    val messages = remember { Wearable.getMessageClient(ctx) }
    DisposableEffect(Unit) {
        val l = MessageClient.OnMessageReceivedListener { e ->
            if (e.path == Contract.PATH_ACK) {
                val o = JSONObject(String(e.data))
                val arr = o.optJSONArray("configured")
                configured = (0 until (arr?.length() ?: 0)).map { arr!!.getString(it) }.toSet()
                if (sending) { sending = false; status = "Pronto! O relógio confirmou as chaves."; values.clear() }
            }
        }
        messages.addListener(l)
        onDispose { messages.removeListener(l) }
    }

    suspend fun refresh() {
        if (demo) { loading = false; demoWatch = "Galaxy Watch8"; configured = setOf("gemini", "openai"); return }
        loading = true
        runCatching {
            nodes.clear()
            nodes.addAll(Wearable.getNodeClient(ctx).connectedNodes.await())
            nodes.forEach { messages.sendMessage(it.id, Contract.PATH_STATUS, ByteArray(0)).await() }
        }.onFailure { status = friendlyError(it) }
        loading = false
    }
    LaunchedEffect(Unit) { refresh() }

    fun send(payload: Map<String, String>) = scope.launch {
        if (demo) { status = "Pronto! O relógio confirmou as chaves."; configured = configured.orEmpty() + payload.keys; values.clear(); return@launch }
        if (nodes.isEmpty()) { status = "Nenhum relógio conectado."; return@launch }
        sending = true
        status = "Enviando…"
        val json = JSONObject(payload).toString().toByteArray()
        runCatching { nodes.forEach { messages.sendMessage(it.id, Contract.PATH_KEYS, json).await() } }
            .onFailure { sending = false; status = friendlyError(it) }
    }

    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_ai_logo), null, Modifier.size(36.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text("AI Wear", style = MaterialTheme.typography.headlineSmall)
                    Text("Chaves de API do relógio", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Lucide.Smartphone, null)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(
                            when {
                                loading -> "Procurando relógio…"
                                demoWatch != null -> demoWatch!!
                                nodes.isEmpty() -> "Nenhum relógio conectado"
                                else -> nodes.joinToString { it.displayName }
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            when {
                                demoWatch == null && nodes.isEmpty() && !loading -> "Abra o Galaxy Wearable / Pixel Watch e conecte o relógio."
                                configured == null -> "Abra o AI Wear no relógio uma vez para ele responder."
                                configured!!.isEmpty() -> "O relógio ainda não tem chaves."
                                else -> "No relógio: " + providers.filter { it.id in configured!! }.joinToString { it.label }
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else TextButton(onClick = { scope.launch { refresh() } }) { Text("Atualizar") }
                }
            }

            Text(
                "Cole só as chaves que quiser enviar. Elas vão direto para o relógio por Bluetooth e ficam criptografadas lá; este app não guarda nada.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            detectedClip?.let { (prov, keyText) ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(painterResource(prov.icon), null, Modifier.size(22.dp))
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text("Chave de ${prov.label} copiada", style = MaterialTheme.typography.titleSmall)
                            Text("Toque para preencher automaticamente.", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { values[prov.id] = keyText; detectedClip = null }) { Text("Colar") }
                    }
                }
            }

            providers.forEach { p ->
                val cur = values[p.id].orEmpty()
                val formatWarning = when {
                    cur.isEmpty() -> null
                    cur.length < 16 -> "Chave curta demais."
                    !cur.startsWith(p.prefix) -> "Formato esperado começa com ${p.prefix}"
                    else -> null
                }
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(p.icon), null, Modifier.size(24.dp))
                            Text(p.label, Modifier.padding(start = 10.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (configured?.contains(p.id) == true) {
                                Icon(Lucide.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(" no relógio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Text(p.note, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = cur,
                            onValueChange = { values[p.id] = it.trim() },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            label = { Text("Chave ${p.label}") },
                            placeholder = { Text(p.hint) },
                            isError = formatWarning != null,
                            supportingText = formatWarning?.let { w -> { Text(w) } },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            visualTransformation = if (visible[p.id] == true) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            trailingIcon = {
                                IconButton(onClick = { visible[p.id] = visible[p.id] != true }) {
                                    Icon(Lucide.Eye, if (visible[p.id] == true) "Ocultar chave" else "Mostrar chave")
                                }
                            },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { open(p.console) }) { Icon(Lucide.Link, null, Modifier.size(16.dp)); Text("  Criar chave") }
                            TextButton(onClick = {
                                val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip
                                clip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { values[p.id] = it }
                            }) { Text("Colar") }
                            Spacer(Modifier.weight(1f))
                            if (configured?.contains(p.id) == true) TextButton(onClick = { send(mapOf(p.id to "")) }) {
                                Icon(Lucide.Trash, null, Modifier.size(16.dp)); Text("  Remover")
                            }
                        }
                    }
                }
            }

            val filled = values.filterValues { it.isNotBlank() }
            Button(
                onClick = { send(filled) },
                enabled = filled.isNotEmpty() && (nodes.isNotEmpty() || demo) && !sending,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Lucide.Send, null, Modifier.size(18.dp))
                Text("  Enviar ${filled.size.takeIf { it > 0 }?.let { "$it " } ?: ""}ao relógio")
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            Text(
                "Sem Bluetooth? No relógio, vá em Ajustes > Chaves de API > QR code e abra a página pelo navegador deste celular (mesmo Wi-Fi).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Turns Play Services errors into something a person can act on. */
private fun friendlyError(t: Throwable): String {
    val code = (t as? com.google.android.gms.common.api.ApiException)?.statusCode
        ?: (t.cause as? com.google.android.gms.common.api.ApiException)?.statusCode
    return when (code) {
        17 -> "Este celular não tem o app do relógio (Galaxy Wearable ou Wear OS) para falar por Bluetooth. Use o QR code no relógio: Ajustes > Chaves de API > QR code."
        else -> "Não foi possível falar com o relógio. Abra o AI Wear no relógio, confira o Bluetooth e toque em Atualizar."
    }
}
