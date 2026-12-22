package com.wearports.ai.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.Trash
import com.composables.icons.lucide.Volume
import com.composables.icons.lucide.X
import com.wearports.ai.AiApp
import com.wearports.ai.audio.Speaker
import com.wearports.ai.audio.VoiceRecorder
import com.wearports.ai.core.Conversation
import com.wearports.ai.core.Msg
import com.wearports.ai.core.Provider
import com.wearports.ai.net.ChatEvent
import com.wearports.ai.net.MissingKeyException
import com.wearports.ai.net.NoTranscriberException
import com.wearports.ai.ui.hasMic
import com.wearports.ai.ui.markdown
import com.wearports.ai.ui.openOnPhone
import com.wearports.ai.ui.rememberTextInput
import com.wearports.ai.ui.rememberWithMic
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class Phase { IDLE, RECORDING, TRANSCRIBING, THINKING }

class ChatViewModel(private val p: Provider, convId: String, val handsFree: Boolean) : ViewModel() {
    private val app = AiApp.instance
    val conv = MutableStateFlow(app.store.conversation(convId) ?: Conversation(provider = p.id))
    val streaming = MutableStateFlow<String?>(null)
    val phase = MutableStateFlow(Phase.IDLE)
    /** Transcribed text waiting for confirmation when auto-send is off. */
    val draft = MutableStateFlow<String?>(null)
    /** Set when no cloud transcriber is available, so the UI falls back to the system recognizer. */
    val needsSystemStt = MutableStateFlow(false)
    val recorder = VoiceRecorder()
    val speaker = Speaker(app)
    private var job: Job? = null
    @Volatile private var discardRecordingFlag = false

    fun send(text: String, viaVoice: Boolean = false) {
        if (text.isBlank() || phase.value == Phase.THINKING) return
        draft.value = null
        speaker.stop()
        val c = conv.value
        val next = c.copy(
            title = c.title.ifBlank { text.take(40) },
            messages = c.messages + Msg("user", text, viaVoice = viaVoice),
        )
        conv.value = next
        app.store.upsert(next)
        streamReply(next, viaVoice = viaVoice)
    }

    fun regenerateLast() {
        if (phase.value == Phase.THINKING) return
        val msgs = conv.value.messages
        val lastUserIdx = msgs.indexOfLast { it.role == "user" }
        if (lastUserIdx < 0) return
        val trimmed = conv.value.copy(messages = msgs.subList(0, lastUserIdx + 1))
        conv.value = trimmed
        app.store.upsert(trimmed)
        streamReply(trimmed, viaVoice = msgs[lastUserIdx].viaVoice)
    }

    private fun streamReply(target: Conversation, viaVoice: Boolean) {
        phase.value = Phase.THINKING
        streaming.value = ""
        job = viewModelScope.launch {
            val sb = StringBuilder()
            try {
                app.ai.chat(p, target).collect { ev ->
                    when (ev) {
                        is ChatEvent.Delta -> { sb.append(ev.text); streaming.value = sb.toString() }
                        is ChatEvent.Done -> {
                            val done = conv.value.copy(
                                messages = conv.value.messages + Msg("assistant", sb.toString().ifBlank { "(sem resposta)" }, ev.sources),
                                remoteId = ev.remoteId ?: conv.value.remoteId,
                            )
                            conv.value = done
                            app.store.upsert(done)
                            if (handsFree || app.prefs.state.value.speakReplies || viaVoice && handsFree) speaker.speak(sb.toString())
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    if (sb.isNotEmpty()) conv.value = conv.value.copy(messages = conv.value.messages + Msg("assistant", "$sb…"))
                } else {
                    val msg = (e as? MissingKeyException)?.message ?: e.message ?: "Falha de conexão"
                    conv.value = conv.value.copy(messages = conv.value.messages + Msg("error", msg))
                }
                app.store.upsert(conv.value)
            } finally {
                streaming.value = null
                phase.value = Phase.IDLE
            }
            if (handsFree && hasMic(app)) {
                // Hands-free loop: wait for the spoken reply to finish, then listen again.
                speaker.speaking.first { !it }
                if (phase.value == Phase.IDLE) record()
            }
        }
    }

    fun stopGenerating() { job?.cancel() }

    fun record() {
        if (!app.ai.canTranscribeInCloud()) { needsSystemStt.value = true; return }
        speaker.stop()
        discardRecordingFlag = false
        phase.value = Phase.RECORDING
        viewModelScope.launch {
            try {
                val wav = recorder.record()
                if (discardRecordingFlag || wav == null) { phase.value = Phase.IDLE; return@launch }
                phase.value = Phase.TRANSCRIBING
                val text = app.ai.transcribe(wav, p)
                phase.value = Phase.IDLE
                when {
                    text.isBlank() -> Unit
                    app.prefs.state.value.autoSendVoice || handsFree -> send(text, viaVoice = true)
                    else -> draft.value = text
                }
            } catch (e: NoTranscriberException) {
                phase.value = Phase.IDLE; needsSystemStt.value = true
            } catch (e: Exception) {
                phase.value = Phase.IDLE
                conv.value = conv.value.copy(messages = conv.value.messages + Msg("error", "Voz: ${e.message}"))
            }
        }
    }

    fun stopRecording() = recorder.stop()

    fun discardRecording() {
        discardRecordingFlag = true
        recorder.stop()
        phase.value = Phase.IDLE
    }

    fun deleteConversation() { app.store.deleteConversation(conv.value.id) }

    override fun onCleared() { speaker.shutdown(); recorder.stop() }
}

@Composable
fun ChatScreen(nav: NavController, p: Provider, convId: String, mode: String) {
    val vm: ChatViewModel = viewModel(key = "chat-$convId-$mode") { ChatViewModel(p, convId, handsFree = mode == "voice") }
    val conv by vm.conv.collectAsState()
    val streaming by vm.streaming.collectAsState()
    val phase by vm.phase.collectAsState()
    val draft by vm.draft.collectAsState()
    val needsSystemStt by vm.needsSystemStt.collectAsState()
    val settings by AiApp.instance.prefs.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var confirmDelete by remember { mutableStateOf(false) }

    val type = rememberTextInput { vm.send(it) }
    val editDraft = rememberTextInput { vm.send(it, viaVoice = true) }
    val micDenied = { vm.conv.value = vm.conv.value.copy(messages = vm.conv.value.messages + Msg("error", "Permita o microfone em Ajustes do relógio > Apps > AI Wear.")) }
    val talk = rememberWithMic(micDenied) { vm.record() }

    // Fallback for Perplexity-only setups: the watch's own speech recognizer.
    val systemStt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        vm.needsSystemStt.value = false
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { vm.send(it, viaVoice = true) }
        }
    }
    LaunchedEffect(needsSystemStt) {
        if (needsSystemStt) {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale com ${p.label}")
            runCatching { systemStt.launch(i) }.onFailure {
                vm.needsSystemStt.value = false
                type("Pergunte ao ${p.label}", null) // no recognizer on this watch: fall back to keyboard
            }
        }
    }
    LaunchedEffect(Unit) { if ((mode == "talk" || mode == "voice") && conv.messages.isEmpty()) talk() }

    // Keep the newest content in view while streaming, unless the user scrolled up to read.
    val total = conv.messages.size + (if (streaming != null) 1 else 0)
    LaunchedEffect(conv.messages.size) {
        if (total > 0) runCatching { listState.animateScrollToItem(total + 1) }
    }
    LaunchedEffect(streaming?.length?.div(160)) {
        if (streaming != null && total > 0 && !listState.canScrollForward) {
            runCatching { listState.animateScrollToItem(total + 1) }
        }
    }

    // Keep the screen awake while recording or in hands-free mode.
    val activity = ctx as? Activity
    DisposableEffect(phase, vm.handsFree) {
        val keep = phase == Phase.RECORDING || vm.handsFree
        if (keep) activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            state = listState,
            edgeButton = {
                when (phase) {
                    Phase.THINKING -> EdgeButton(onClick = vm::stopGenerating) { Icon(Lucide.Square, "Parar resposta") }
                    else -> EdgeButton(onClick = talk) { Icon(Lucide.Mic, "Falar") }
                }
            },
        ) { spec ->
            header(if (conv.title.isBlank()) p.label else conv.title.take(28), spec)
            if (conv.messages.isEmpty() && streaming == null) {
                note(spec, if (vm.handsFree) "Modo voz: fale, ouça a resposta e continue falando." else "Toque no microfone para falar ou no teclado para digitar.")
                if (settings.webSearch) note(spec, "Pesquisa na web ligada")
            }
            conv.messages.forEachIndexed { i, m ->
                val isLast = i == conv.messages.lastIndex
                item {
                    Bubble(m, accent, muted, Modifier.fillMaxWidth(),
                        onSpeak = if (m.role == "assistant") ({ vm.speaker.speak(m.text) }) else null,
                        onRegenerate = if (isLast && (m.role == "assistant" || m.role == "error") && phase == Phase.IDLE) ({ vm.regenerateLast() }) else null,
                        onErrorAction = if (m.role == "error") {
                            when {
                                m.text.contains("Modelo", ignoreCase = true) -> ("Modelos" to { nav.navigate("models") })
                                m.text.contains("Chave", ignoreCase = true) || m.text.contains("Configure", ignoreCase = true) -> ("Chaves" to { nav.navigate("keys") })
                                else -> null
                            }
                        } else null,
                        onSource = { url -> scope.launch { openOnPhone(ctx, url) } })
                }
            }
            streaming?.let { s ->
                item {
                    if (s.isEmpty()) Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    } else Bubble(Msg("assistant", s), accent, muted, Modifier.fillMaxWidth(), null, null, null, {})
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    FilledTonalIconButton(onClick = { type("Pergunte ao ${p.label}", null) }) { Icon(Lucide.Keyboard, "Digitar") }
                    if (conv.messages.isNotEmpty() && phase == Phase.IDLE) {
                        FilledTonalIconButton(
                            onClick = {
                                if (!confirmDelete) confirmDelete = true
                                else { vm.deleteConversation(); nav.popBackStack() }
                            },
                            colors = if (confirmDelete) {
                                androidx.wear.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            } else androidx.wear.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(),
                        ) { Icon(Lucide.Trash, if (confirmDelete) "Confirmar apagar conversa" else "Apagar conversa") }
                    }
                }
            }
            if (confirmDelete) note(spec, "Toque na lixeira de novo para apagar", error = true)
        }

        when (phase) {
            Phase.RECORDING -> RecordingOverlay(vm)
            Phase.TRANSCRIBING -> BusyOverlay("Transcrevendo…")
            else -> Unit
        }
        draft?.let { d -> DraftOverlay(d, onSend = { vm.send(d, true) }, onEdit = { editDraft("Editar", d) }, onCancel = { vm.draft.value = null }) }
    }
}

@Composable
private fun Bubble(
    m: Msg,
    accent: androidx.compose.ui.graphics.Color,
    muted: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onSpeak: (() -> Unit)?,
    onRegenerate: (() -> Unit)?,
    onErrorAction: Pair<String, () -> Unit>?,
    onSource: (String) -> Unit,
) {
    val user = m.role == "user"
    val error = m.role == "error"
    Column(modifier.padding(vertical = 2.dp), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        Box(
            Modifier
                .padding(start = if (user) 18.dp else 0.dp, end = if (user) 0.dp else 6.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    when {
                        user -> MaterialTheme.colorScheme.primaryContainer
                        error -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                if (user || error) androidx.compose.ui.text.AnnotatedString(m.text) else markdown(m.text, accent, muted),
                style = MaterialTheme.typography.bodyMedium,
                color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (onSpeak != null || onRegenerate != null || onErrorAction != null || m.sources.isNotEmpty()) {
            // Centred so action buttons never land outside the round glass.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                onSpeak?.let { IconButton(onClick = it, modifier = Modifier.size(40.dp)) { Icon(Lucide.Volume, "Ouvir resposta", Modifier.size(18.dp)) } }
                onRegenerate?.let { IconButton(onClick = it, modifier = Modifier.size(40.dp)) { Icon(Lucide.RotateCcw, "Gerar de novo", Modifier.size(18.dp)) } }
                onErrorAction?.let { (label, act) -> TextButton(onClick = act) { Text(label) } }
                if (m.sources.isNotEmpty()) Text("${m.sources.size} fontes", style = MaterialTheme.typography.labelSmall, color = muted)
            }
            // Source chips: full-width, two lines, 40 dp tall touch targets; tap opens on the phone.
            m.sources.take(4).forEachIndexed { i, s ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(onClickLabel = "Abrir fonte no celular") { onSource(s.url) }
                        .heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Lucide.Globe, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("${i + 1}. ${s.title}", Modifier.padding(start = 6.dp), maxLines = 2,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun RecordingOverlay(vm: ChatViewModel) {
    val level by vm.recorder.level.collectAsState()
    val s by animateFloatAsState(1f + level * 0.6f, label = "level")
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
            .clickable { vm.stopRecording() }
            .semantics { contentDescription = "Gravando. Toque para enviar." },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(84.dp).scale(s).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)))
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(Lucide.Mic, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
        }
        // Kept well inside the round glass: discard button + short hint away from the bezel.
        Row(
            Modifier.align(Alignment.BottomCenter).padding(start = 36.dp, end = 36.dp, bottom = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(onClick = vm::discardRecording, modifier = Modifier.size(40.dp)) {
                Icon(Lucide.X, "Descartar áudio", Modifier.size(18.dp))
            }
            Text("Toque no orb\npara enviar", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun BusyOverlay(label: String) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(40.dp))
            Text(label, Modifier.padding(top = 8.dp, start = 40.dp, end = 40.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun DraftOverlay(text: String, onSend: () -> Unit, onEdit: () -> Unit, onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("“$text”", textAlign = TextAlign.Center, maxLines = 5, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(onClick = onCancel) { Icon(Lucide.X, "Descartar") }
                FilledTonalIconButton(onClick = onEdit) { Icon(Lucide.Pencil, "Editar") }
                androidx.wear.compose.material3.FilledIconButton(onClick = onSend) { Icon(Lucide.Send, "Enviar") }
            }
        }
    }
}

