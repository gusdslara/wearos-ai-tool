package com.wearports.ai.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavController
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Film
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Key
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Telescope
import com.composables.icons.lucide.Waves
import com.composables.icons.lucide.X
import com.wearports.ai.AiApp
import com.wearports.ai.Routes
import com.wearports.ai.core.Feature
import com.wearports.ai.core.JobKind
import com.wearports.ai.core.JobStatus
import com.wearports.ai.core.Provider
import com.wearports.ai.ui.ProviderLogo

@Composable
fun HomeScreen(nav: NavController) {
    val app = AiApp.instance
    val keys by app.vault.configured.collectAsState()
    val jobs by app.store.jobs.collectAsState()
    val settings by app.prefs.state.collectAsState()
    val last = Provider.of(settings.lastProvider).takeIf { it in keys } ?: keys.firstOrNull()
    val running = jobs.count { it.status == JobStatus.RUNNING }

    ListScreen(
        edgeButton = last?.let { p ->
            {
                // One tap to talk to the last used assistant: the fastest path on a wrist.
                EdgeButton(onClick = { nav.navigate(Routes.chat(p, mode = "talk")) }) {
                    Icon(Lucide.Mic, contentDescription = "Falar com ${p.label}")
                }
            }
        },
    ) { spec ->
        header("AI Wear", spec)
        if (keys.isEmpty()) {
            note(spec, "Adicione uma chave de API para começar. Pelo celular é mais fácil.")
            action(spec, "Configurar chaves", Lucide.Key, "Celular, QR code ou relógio", tonal = false) { nav.navigate("keys") }
        }
        Provider.entries.forEach { p ->
            action(
                spec, p.label,
                secondary = if (p in keys) capabilitiesLine(p) else "Sem chave · toque para configurar",
                leading = { ProviderLogo(p) },
            ) {
                app.prefs.update { it.copy(lastProvider = p.id) }
                nav.navigate(Routes.provider(p))
            }
        }
        action(spec, "Criações", Lucide.History,
            secondary = if (running > 0) "$running em andamento" else if (jobs.isEmpty()) "Imagens, vídeos e pesquisas" else "${jobs.size} itens") {
            nav.navigate("jobs")
        }
        action(spec, "Ajustes", Lucide.Settings) { nav.navigate("settings") }
    }
}

private fun capabilitiesLine(p: Provider): String {
    val prefs = AiApp.instance.prefs
    return buildList {
        add("Chat")
        if (prefs.isEnabled(p, Feature.VOICE_CALL) || prefs.isEnabled(p, Feature.VOICE_TURNS)) add("Voz")
        if (prefs.isEnabled(p, Feature.IMAGE)) add("Imagem")
        if (prefs.isEnabled(p, Feature.VIDEO)) add("Vídeo")
        if (prefs.isEnabled(p, Feature.DEEP_RESEARCH)) add("Pesquisa")
    }.joinToString(" · ")
}

@Composable
fun ProviderScreen(nav: NavController, p: Provider) {
    val app = AiApp.instance
    val keys by app.vault.configured.collectAsState()
    val convs by app.store.conversations.collectAsState()
    app.prefs.state.collectAsState().value // recompose when feature toggles change
    val hasKey = p in keys
    val on = { f: Feature -> app.prefs.isEnabled(p, f) }

    ListScreen(
        edgeButton = if (hasKey) { { EdgeButton(onClick = { nav.navigate(Routes.chat(p, mode = "talk")) }) { Icon(Lucide.Mic, "Falar") } } } else null,
    ) { spec ->
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ProviderLogo(p, 32.dp) } }
        header(p.label, spec)
        if (!hasKey) {
            note(spec, "Este assistente precisa de uma chave de API (${p.keyHint}).")
            action(spec, "Configurar pelo celular", Lucide.Smartphone, "App companheiro ou QR code", tonal = false) { nav.navigate("pair/phone") }
            action(spec, "Digitar no relógio", Lucide.Key) { nav.navigate(Routes.key(p)) }
            return@ListScreen
        }
        action(spec, "Nova conversa", Lucide.Plus, tonal = false) { nav.navigate(Routes.chat(p)) }
        if (on(Feature.VOICE_CALL)) action(spec, "Chamada de voz", Lucide.Phone, "Tempo real, fale e ouça") { nav.navigate(Routes.live(p)) }
        if (on(Feature.VOICE_TURNS)) action(spec, "Conversa por voz", Lucide.Waves, "Fale, ouça a resposta, repita") { nav.navigate(Routes.chat(p, mode = "voice")) }
        if (on(Feature.IMAGE)) action(spec, "Criar imagem", Lucide.Image) { nav.navigate(Routes.create(p, JobKind.IMAGE)) }
        if (on(Feature.VIDEO)) action(spec, "Criar vídeo", Lucide.Film, "Leva alguns minutos") { nav.navigate(Routes.create(p, JobKind.VIDEO)) }
        if (on(Feature.DEEP_RESEARCH)) action(spec, "Pesquisa profunda", Lucide.Telescope, "Relatório com fontes, 5 a 30 min") { nav.navigate(Routes.create(p, JobKind.RESEARCH)) }

        val recent = convs.filter { it.provider == p.id }.take(6)
        if (recent.isNotEmpty()) {
            header("Recentes", spec)
            recent.forEach { c ->
                action(spec, c.title.ifBlank { "Conversa" }, Lucide.Clock, relativeTime(c.updatedAt)) { nav.navigate(Routes.chat(p, c.id)) }
            }
        }
        action(spec, "Recursos do ${p.label}", Lucide.Settings, "Ligar ou desligar funções") { nav.navigate(Routes.features(p)) }
    }
}

@Composable
fun JobsScreen(nav: NavController) {
    val jobs by AiApp.instance.store.jobs.collectAsState()
    ListScreen { spec ->
        header("Criações", spec)
        if (jobs.isEmpty()) note(spec, "Imagens, vídeos e pesquisas profundas aparecem aqui. Você recebe um aviso quando ficam prontos.")
        jobs.forEach { j ->
            val icon = when (j.kind) { JobKind.IMAGE -> Lucide.Image; JobKind.VIDEO -> Lucide.Film; JobKind.RESEARCH -> Lucide.Telescope }
            val status = when (j.status) {
                JobStatus.RUNNING -> "Em andamento · ${Provider.of(j.provider).label}"
                JobStatus.DONE -> "Pronto · ${relativeTime(j.updatedAt)}"
                JobStatus.FAILED -> "Falhou · ${j.error?.take(40)}"
            }
            action(spec, j.prompt, if (j.status == JobStatus.FAILED) Lucide.X else icon, status) { nav.navigate(Routes.job(j.id)) }
        }
    }
}

