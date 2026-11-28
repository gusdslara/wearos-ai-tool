package com.wearports.ai.live

import android.util.Base64
import com.wearports.ai.audio.MIC_RATE
import com.wearports.ai.audio.PcmPlayer
import com.wearports.ai.audio.openMic
import com.wearports.ai.audio.rms
import com.wearports.ai.audio.toLeBytes
import com.wearports.ai.audio.upsample16to24
import com.wearports.ai.core.Provider
import com.wearports.ai.net.Net
import com.wearports.ai.net.obj
import com.wearports.ai.net.path
import com.wearports.ai.net.s
import com.wearports.ai.net.str
import com.wearports.ai.net.arr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

enum class LiveState { CONNECTING, LISTENING, THINKING, SPEAKING, ERROR, ENDED }

data class Line(val fromUser: Boolean, val text: String)

/**
 * Real-time voice conversation over WebSocket.
 *  - Gemini: Live API (BidiGenerateContent), mic 16 kHz in, 24 kHz out.
 *  - OpenAI: Realtime API (GA), 24 kHz in/out; we upsample the 16 kHz mic.
 * By default it is half-duplex (mic paused while the model speaks), which avoids the
 * watch speaker feeding back into its own mic. "Permitir interromper" turns that off.
 */
class LiveCall(
    private val scope: CoroutineScope,
    private val provider: Provider,
    private val key: String,
    private val model: String,
    private val system: String,
    private val allowBargeIn: Boolean,
) {
    private val _state = MutableStateFlow(LiveState.CONNECTING)
    val state: StateFlow<LiveState> = _state
    private val _lines = MutableStateFlow<List<Line>>(emptyList())
    val lines: StateFlow<List<Line>> = _lines
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    val muted = MutableStateFlow(false)

    private var ws: WebSocket? = null
    private var player: PcmPlayer? = null
    private var micJob: Job? = null
    @Volatile private var ready = false

    fun start() {
        if (key == com.wearports.ai.core.KeyVault.DEMO_KEY) { simulate(); return }
        player = PcmPlayer(24_000)
        val req = when (provider) {
            Provider.GEMINI -> Request.Builder()
                .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$key")
                .build()
            Provider.OPENAI -> Request.Builder()
                .url("wss://api.openai.com/v1/realtime?model=$model")
                .header("Authorization", "Bearer $key")
                .build()
            else -> error("${provider.label} não tem voz em tempo real")
        }
        ws = Net.http.newWebSocket(req, listener)
    }

    /** Demo mode: a scripted call with a fake voice level, so the screen can be shown without a network. */
    private fun simulate() {
        micJob = scope.launch {
            val script = listOf(
                true to "Me lembra o que tenho que comprar no mercado?",
                false to "Claro! Pão, ovos, espinafre e café. Quer que eu monte uma receita com isso?",
                true to "Sim, algo rápido pro jantar.",
                false to "Faça uma omelete de espinafre: leva dez minutos e usa tudo da lista.",
            )
            kotlinx.coroutines.delay(900)
            var i = 0
            while (isActive) {
                val (user, text) = script[i % script.size]
                _state.value = if (user) LiveState.LISTENING else LiveState.SPEAKING
                for (w in text.split(" ")) {
                    _level.value = if (user) (0.35f + kotlin.random.Random.nextFloat() * 0.6f) else 0f
                    appendLine(user, if (openUser || openModel) " $w" else w)
                    kotlinx.coroutines.delay(if (user) 260 else 200)
                }
                _level.value = 0f
                closeTurn()
                if (user) { _state.value = LiveState.THINKING; kotlinx.coroutines.delay(900) } else kotlinx.coroutines.delay(1600)
                i++
            }
        }
    }

    fun end() {
        _state.value = LiveState.ENDED
        micJob?.cancel()
        ws?.close(1000, "bye")
        ws = null
        player?.release()
        player = null
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(setupMessage().toString())
            if (provider == Provider.OPENAI) onReady() // OpenAI accepts audio right after session.update
        }
        override fun onMessage(webSocket: WebSocket, text: String) = handle(text)
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = handle(bytes.utf8()) // Gemini sends JSON as binary frames
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (_state.value == LiveState.ENDED) return
            val body = runCatching { response?.body?.string() }.getOrNull().orEmpty()
            fail(if (response != null) Net.errorMessage(response.code, body) else (t.message ?: "Conexão perdida"))
        }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (_state.value != LiveState.ENDED && code != 1000) fail("Sessão encerrada ($code) $reason")
        }
    }

    private fun fail(msg: String) {
        _error.value = msg
        _state.value = LiveState.ERROR
        micJob?.cancel()
    }

    private fun setupMessage(): JsonObject = when (provider) {
        Provider.GEMINI -> buildJsonObject {
            putJsonObject("setup") {
                put("model", "models/$model")
                putJsonObject("generationConfig") {
                    putJsonArray("responseModalities") { add("AUDIO") }
                    putJsonObject("speechConfig") { putJsonObject("voiceConfig") { putJsonObject("prebuiltVoiceConfig") { put("voiceName", "Kore") } } }
                }
                putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", system) } } }
                putJsonObject("inputAudioTranscription") {}
                putJsonObject("outputAudioTranscription") {}
            }
        }
        else -> buildJsonObject {
            put("type", "session.update")
            putJsonObject("session") {
                put("type", "realtime")
                put("model", model)
                putJsonArray("output_modalities") { add("audio") }
                put("instructions", system)
                putJsonObject("audio") {
                    putJsonObject("input") {
                        putJsonObject("format") { put("type", "audio/pcm"); put("rate", 24000) }
                        putJsonObject("turn_detection") { put("type", "semantic_vad") }
                    }
                    putJsonObject("output") {
                        putJsonObject("format") { put("type", "audio/pcm"); put("rate", 24000) }
                        put("voice", "marin")
                    }
                }
            }
        }
    }

    private fun onReady() {
        if (ready) return
        ready = true
        _state.value = LiveState.LISTENING
        micJob = scope.launch(Dispatchers.IO) { pumpMic() }
    }

    private suspend fun pumpMic() {
        val rec = try { openMic() } catch (e: Exception) { fail(e.message ?: "Microfone indisponível"); return }
        val buf = ShortArray(MIC_RATE / 10) // 100 ms chunks
        try {
            rec.startRecording()
            while (kotlin.coroutines.coroutineContext.isActive) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                _level.value = (rms(buf, n) * 8).coerceIn(0f, 1f)
                val speaking = player?.isSpeaking == true
                if (_state.value == LiveState.SPEAKING && !speaking) _state.value = LiveState.LISTENING
                if (muted.value || (speaking && !allowBargeIn)) continue
                val msg = when (provider) {
                    Provider.GEMINI -> buildJsonObject {
                        putJsonObject("realtimeInput") {
                            putJsonObject("audio") {
                                put("data", Base64.encodeToString(buf.toLeBytes(n), Base64.NO_WRAP))
                                put("mimeType", "audio/pcm;rate=16000")
                            }
                        }
                    }
                    else -> buildJsonObject {
                        put("type", "input_audio_buffer.append")
                        put("audio", Base64.encodeToString(upsample16to24(buf, n).toLeBytes(), Base64.NO_WRAP))
                    }
                }
                ws?.send(msg.toString())
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            _level.value = 0f
        }
    }

    private fun handle(text: String) {
        val m = runCatching { Net.json.parseToJsonElement(text).obj() }.getOrNull() ?: return
        if (provider == Provider.GEMINI) handleGemini(m) else handleOpenAi(m)
    }

    private fun handleGemini(m: JsonObject) {
        if (m.containsKey("setupComplete")) onReady()
        m.path("error", "message").str()?.let { fail(it) }
        val sc = m["serverContent"].obj() ?: return
        if (sc["interrupted"]?.toString() == "true") { player?.flush(); _state.value = LiveState.LISTENING }
        sc.path("modelTurn", "parts").arr().forEach { part ->
            part.path("inlineData", "data").str()?.let { b64 ->
                player?.enqueue(Base64.decode(b64, Base64.DEFAULT)); _state.value = LiveState.SPEAKING
            }
        }
        sc.path("inputTranscription", "text").str()?.let { appendLine(true, it) }
        sc.path("outputTranscription", "text").str()?.let { appendLine(false, it) }
        if (sc["turnComplete"]?.toString() == "true") closeTurn()
    }

    private fun handleOpenAi(m: JsonObject) {
        when (m.s("type")) {
            "response.output_audio.delta" -> m.s("delta")?.let {
                player?.enqueue(Base64.decode(it, Base64.DEFAULT)); _state.value = LiveState.SPEAKING
            }
            "response.output_audio_transcript.delta" -> m.s("delta")?.let { appendLine(false, it) }
            "conversation.item.input_audio_transcription.completed" -> m.s("transcript")?.let { appendLine(true, it); closeTurn() }
            "input_audio_buffer.speech_started" -> { player?.flush(); _state.value = LiveState.LISTENING }
            "input_audio_buffer.speech_stopped" -> _state.value = LiveState.THINKING
            "response.done" -> closeTurn()
            "error" -> m.path("error", "message").str()?.let { msg ->
                // Non-fatal errors (e.g. cancelling an already-finished response) arrive here too.
                if (_state.value == LiveState.CONNECTING) fail(msg) else _error.value = msg
            }
        }
    }

    // Transcripts arrive in fragments; glue them into the current bubble per speaker.
    private var openUser = false
    private var openModel = false
    private fun appendLine(user: Boolean, fragment: String) {
        val list = _lines.value.toMutableList()
        val open = if (user) openUser else openModel
        val idx = list.indexOfLast { it.fromUser == user }
        if (open && idx >= 0 && idx == list.lastIndex) list[idx] = list[idx].copy(text = list[idx].text + fragment)
        else list += Line(user, fragment.trimStart())
        _lines.value = list.takeLast(30)
        if (user) openUser = true else openModel = true
    }
    private fun closeTurn() { openUser = false; openModel = false }
}
