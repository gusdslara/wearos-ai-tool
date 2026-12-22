package com.wearports.ai.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Key
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Trash
import com.composables.icons.lucide.Wifi
import com.composables.icons.lucide.Zap
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.wearports.ai.AiApp
import com.wearports.ai.BuildConfigInfo
import com.wearports.ai.Routes
import com.wearports.ai.core.Feature
import com.wearports.ai.core.ModelSlot
import com.wearports.ai.core.Provider
import com.wearports.ai.pairing.LanPairServer
import com.wearports.ai.pairing.PairContract
import com.wearports.ai.ui.ProviderLogo
import com.wearports.ai.ui.openOnPhone
import com.wearports.ai.ui.rememberTextInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

const val DOCS_URL = "https://github.com/gusdslara/wearos-ai-tool#readme"

@Composable
fun SettingsScreen(nav: NavController) {
    val prefs = AiApp.instance.prefs
    val s by prefs.state.collectAsState()
    val keys by AiApp.instance.vault.configured.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    ListScreen { spec ->
        header("Ajustes", spec)
        action(spec, "Chaves de API", Lucide.Key, "${keys.size} de ${Provider.entries.size} configuradas", tonal = false) { nav.navigate("keys") }
        header("Respostas", spec)
        toggle(spec, "Respostas curtas", s.conciseAnswers, "Otimizadas para a tela do relógio") { v -> prefs.update { it.copy(conciseAnswers = v) } }
        toggle(spec, "Pesquisa na web", s.webSearch, "Gemini e ChatGPT buscam fontes atuais") { v -> prefs.update { it.copy(webSearch = v) } }
        toggle(spec, "Ler respostas em voz alta", s.speakReplies) { v -> prefs.update { it.copy(speakReplies = v) } }
        header("Voz", spec)
        toggle(spec, "Enviar ditado direto", s.autoSendVoice, "Desligado: confirma o texto antes") { v -> prefs.update { it.copy(autoSendVoice = v) } }
        toggle(spec, "Interromper na chamada", s.allowBargeIn, "Recomendado só com fones Bluetooth") { v -> prefs.update { it.copy(allowBargeIn = v) } }
        header("Avançado", spec)
        Provider.entries.forEach { p ->
            action(spec, "Recursos do ${p.label}", leading = { ProviderLogo(p, 20.dp) }) { nav.navigate(Routes.features(p)) }
        }
        action(spec, "Modelos", Lucide.Zap, "Trocar o modelo de cada função") { nav.navigate("models") }
        toggle(spec, "Modo demonstração", s.demoMode, "Dados fictícios, sem rede. Para mostrar o app") { v -> AiApp.instance.setDemo(v) }
        action(spec, "Guia completo", Lucide.Info, "Abre a documentação no celular") { scope.launch { openOnPhone(ctx, DOCS_URL) } }
        note(spec, "AI Wear ${BuildConfigInfo.version(ctx)}")
    }
}

@Composable
fun KeysScreen(nav: NavController) {
    val vault = AiApp.instance.vault
    val keys by vault.configured.collectAsState()
    ListScreen { spec ->
        header("Chaves de API", spec)
        Provider.entries.forEach { p ->
            action(spec, p.label, secondary = if (p in keys) "Salva · ${vault.preview(p)}" else "Sem chave", leading = { ProviderLogo(p) }) {
                nav.navigate(Routes.key(p))
            }
        }
        header("Adicionar pelo celular", spec)
        action(spec, "App no celular", Lucide.Smartphone, "Recomendado. Funciona por Bluetooth", tonal = false) { nav.navigate("pair/phone") }
        action(spec, "QR code", Lucide.Wifi, "Sem instalar nada. Precisa de Wi-Fi") { nav.navigate("pair/qr") }
        note(spec, "Ou toque num assistente acima para digitar a chave no relógio. As chaves ficam criptografadas no relógio.")
    }
}

@Composable
fun KeyEditScreen(nav: NavController, p: Provider) {
    val vault = AiApp.instance.vault
    val keys by vault.configured.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val type = rememberTextInput { k ->
        val clean = k.replace(" ", "")
        if (clean.length < 16) info = "Essa chave parece curta demais. Confira e tente de novo."
        else { vault.set(p, clean); info = "Chave salva." }
    }
    ListScreen { spec ->
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ProviderLogo(p, 32.dp) } }
        header(p.label, spec)
        note(spec, if (p in keys) "Chave atual: ${vault.preview(p)}" else "Formato esperado: ${p.keyHint}")
        info?.let { note(spec, it) }
        action(spec, "Abrir site da chave no celular", Lucide.Link, "Crie a chave e copie") {
            scope.launch { info = if (openOnPhone(ctx, p.keyConsoleUrl)) "Abrimos o site no celular." else "Celular não encontrado. Acesse ${p.keyConsoleUrl}" }
        }
        action(spec, "Colar pelo celular", Lucide.Smartphone, "App companheiro ou QR code") { nav.navigate("pair/phone") }
        action(spec, "Digitar no relógio", Lucide.Keyboard, "Teclado, ou \"digitar no celular\"") { type("Chave do ${p.label}", null) }
        if (p in keys) {
            action(spec, if (testing) "Testando…" else "Testar chave", Lucide.Check, enabled = !testing) {
                val saved = vault.get(p)
                if (saved.isNullOrBlank()) info = "Nenhuma chave salva."
                else {
                    testing = true
                    info = "Verificando com ${p.label}…"
                    scope.launch {
                        val res = AiApp.instance.ai.verifyKey(p, saved)
                        testing = false
                        info = res.fold(
                            onSuccess = { "Chave válida ✓" },
                            onFailure = { "Falha: ${it.message}" },
                        )
                    }
                }
            }
            action(spec, if (confirm) "Toque de novo para remover" else "Remover chave", Lucide.Trash, danger = confirm) {
                if (!confirm) confirm = true else { vault.set(p, null); confirm = false; info = "Chave removida." }
            }
        }
    }
}

@Composable
fun PairPhoneScreen(nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val keys by AiApp.instance.vault.configured.collectAsState()
    val before = remember { keys }
    // null = searching; "" = phone connected without the app; else node id with the app.
    var companionNode by remember { mutableStateOf<String?>(null) }
    var phoneConnected by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                val info = Wearable.getCapabilityClient(ctx).getCapability(PairContract.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE).await()
                companionNode = info.nodes.firstOrNull { it.isNearby }?.id ?: info.nodes.firstOrNull()?.id
                phoneConnected = Wearable.getNodeClient(ctx).connectedNodes.await().isNotEmpty()
            }
        }
        searched = true
    }

    ListScreen { spec ->
        header("Pelo celular", spec)
        val received = keys - before
        when {
            received.isNotEmpty() -> {
                item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { androidx.wear.compose.material3.Icon(Lucide.Check, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) } }
                note(spec, "Recebido: ${received.joinToString { it.label }}")
                action(spec, "Concluir", tonal = false) { nav.popBackStack("home", false) }
            }
            !searched -> item { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp)) } }
            companionNode != null -> {
                note(spec, if (opened) "Continue no celular: cole as chaves e toque em Enviar ao relógio." else "App AI Wear encontrado no celular.")
                action(spec, if (opened) "Abrir de novo" else "Abrir no celular", Lucide.Smartphone, tonal = opened) {
                    scope.launch { opened = openOnPhone(ctx, PairContract.SETUP_URI, companionNode) }
                }
            }
            phoneConnected -> {
                note(spec, "Celular conectado, mas sem o app AI Wear. Instale o APK do companheiro (veja o guia) ou use o QR code.")
                action(spec, "Usar QR code", Lucide.Wifi, tonal = false) { nav.navigate("pair/qr") }
                action(spec, "Abrir guia no celular", Lucide.Info) { scope.launch { openOnPhone(ctx, DOCS_URL) } }
            }
            else -> {
                note(spec, "Nenhum celular conectado. Use o QR code com qualquer celular na mesma rede Wi-Fi, ou digite a chave no relógio.")
                action(spec, "Usar QR code", Lucide.Wifi, tonal = false) { nav.navigate("pair/qr") }
                action(spec, "Digitar no relógio", Lucide.Keyboard) { nav.navigate("keys") }
            }
        }
    }
}

@Composable
fun PairQrScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val server = remember { LanPairServer(ctx.applicationContext, AiApp.instance.vault, scope) }
    DisposableEffect(Unit) {
        server.start()
        onDispose { server.stop() }
    }
    val state by server.state.collectAsState()
    ListScreen { spec ->
        header("QR code", spec)
        when (val s = state) {
            LanPairServer.State.WaitingWifi -> {
                item { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp)) } }
                note(spec, "Ligando o Wi-Fi do relógio…")
            }
            is LanPairServer.State.Ready -> {
                item {
                    val qr = remember(s.url) { qrBitmap(s.url, 220) }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        // White quiet zone keeps the code scannable against the black watch face.
                        Image(qr.asImageBitmap(), "QR code com o endereço de configuração", filterQuality = FilterQuality.None,
                            modifier = Modifier.size(150.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp))
                    }
                }
                note(spec, "Aponte a câmera do celular. Ele precisa estar no mesmo Wi-Fi.")
                note(spec, s.url)
            }
            is LanPairServer.State.Saved -> {
                item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { androidx.wear.compose.material3.Icon(Lucide.Check, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) } }
                note(spec, "${s.count} chave(s) salva(s). Pode fechar a página no celular.")
            }
            is LanPairServer.State.Failed -> {
                note(spec, s.reason, error = true)
                note(spec, "Confira se o Wi-Fi do relógio está ligado em Configurações > Conexões, ou use o app companheiro.")
            }
        }
    }
}

private fun qrBitmap(text: String, size: Int): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val px = IntArray(size * size) { i -> if (m[i % size, i / size]) AColor.BLACK else AColor.WHITE }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
fun ModelsScreen() {
    val prefs = AiApp.instance.prefs
    prefs.state.collectAsState().value
    var editing by remember { mutableStateOf<Pair<Provider, ModelSlot>?>(null) }
    val input = rememberTextInput { v -> editing?.let { (p, s) -> prefs.setModel(p, s, v) } }
    ListScreen { spec ->
        header("Modelos", spec)
        note(spec, "Padrões verificados em nov/2026. Troque se um provedor lançar ou desligar um modelo.")
        Provider.entries.forEach { p ->
            header(p.label, spec)
            ModelSlot.entries.filter { prefs.model(p, it) != null }.forEach { slot ->
                val custom = prefs.isCustomModel(p, slot)
                action(spec, slot.label, secondary = (prefs.model(p, slot) ?: "") + if (custom) " · personalizado" else "") {
                    editing = p to slot
                    input("${p.label} · ${slot.label}", prefs.model(p, slot))
                }
            }
            if (ModelSlot.entries.any { prefs.isCustomModel(p, it) }) action(spec, "Restaurar padrões do ${p.label}", Lucide.Settings) {
                ModelSlot.entries.forEach { prefs.setModel(p, it, null) }
            }
            if (p == Provider.PERPLEXITY) note(spec, "Perplexity usa níveis de esforço: fast, low, medium, high, xhigh, ultra. Ou um id como openai/gpt-6-luna.")
        }
    }
}

@Composable
fun FeaturesScreen(p: Provider) {
    val prefs = AiApp.instance.prefs
    prefs.state.collectAsState().value
    ListScreen { spec ->
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ProviderLogo(p, 28.dp) } }
        header("Recursos", spec)
        note(spec, "Desligue o que não usa para deixar o menu do ${p.label} mais curto.")
        p.features.filter { it != Feature.CHAT }.forEach { f ->
            toggle(spec, f.label(), prefs.isEnabled(p, f), f.hint()) { prefs.toggleFeature(p, f) }
        }
        val missing = Feature.entries.filter { it != Feature.CHAT && !p.supports(it) && !(it == Feature.VOICE_TURNS && p.supports(Feature.VOICE_CALL)) }
        if (missing.isNotEmpty()) note(spec, "Sem API oficial: " + missing.joinToString { it.label().lowercase() } + ".")
    }
}

private fun Feature.label() = when (this) {
    Feature.CHAT -> "Chat"
    Feature.VOICE_CALL -> "Chamada de voz"
    Feature.VOICE_TURNS -> "Conversa por voz"
    Feature.IMAGE -> "Criar imagem"
    Feature.VIDEO -> "Criar vídeo"
    Feature.DEEP_RESEARCH -> "Pesquisa profunda"
    Feature.WEB_SEARCH -> "Pesquisa na web"
}

private fun Feature.hint() = when (this) {
    Feature.VOICE_CALL -> "Áudio em tempo real"
    Feature.VOICE_TURNS -> "Microfone + leitura da resposta"
    Feature.WEB_SEARCH -> "Fontes atuais no chat"
    Feature.VIDEO -> "Clipes de 6 s"
    else -> null
}

