package com.wearports.ai.net

import com.wearports.ai.core.Conversation
import com.wearports.ai.core.Demo
import com.wearports.ai.core.Feature
import com.wearports.ai.core.KeyVault
import com.wearports.ai.core.ModelSlot
import com.wearports.ai.core.Prefs
import com.wearports.ai.core.Provider
import kotlinx.coroutines.flow.Flow

class MissingKeyException(val provider: Provider) : Exception("Configure a chave do ${provider.label}")

/** Single entry point the UI talks to. Picks backend, key and model per provider. */
class AiService(private val vault: KeyVault, private val prefs: Prefs) {

    private fun key(p: Provider) = vault.get(p) ?: throw MissingKeyException(p)
    private fun model(p: Provider, s: ModelSlot) = prefs.model(p, s) ?: throw ApiException(0, "${p.label} não oferece ${s.label} pela API")

    private fun responses(p: Provider) = when (p) {
        Provider.OPENAI -> ResponsesBackend(key(p), "https://api.openai.com/v1/responses", perplexity = false)
        Provider.PERPLEXITY -> ResponsesBackend(key(p), "https://api.perplexity.ai/v1/agent", perplexity = true)
        Provider.GEMINI -> error("gemini uses GeminiBackend")
    }

    fun chat(p: Provider, conv: Conversation): Flow<ChatEvent> {
        if (vault.demo) return Demo.chat(p, conv.messages.last().text)
        val s = prefs.state.value
        val o = ChatOptions(
            model = model(p, ModelSlot.CHAT),
            system = if (s.conciseAnswers) Prefs.WATCH_SYSTEM_PROMPT else null,
            webSearch = s.webSearch && prefs.isEnabled(p, Feature.WEB_SEARCH),
        )
        return when (p) {
            Provider.GEMINI -> GeminiBackend(key(p)).chat(conv.messages.last { it.role == "user" }, conv.remoteId, o)
            else -> responses(p).chat(conv.messages, o)
        }
    }

    /** Speech-to-text with whichever key is available: OpenAI first (best STT), then Gemini. */
    suspend fun transcribe(wav: ByteArray, prefer: Provider): String {
        if (vault.demo) return Demo.transcribe()
        val order = listOf(prefer, Provider.OPENAI, Provider.GEMINI).distinct().filter { vault.has(it) && it != Provider.PERPLEXITY }
        val p = order.firstOrNull() ?: throw NoTranscriberException()
        return when (p) {
            Provider.OPENAI -> responses(p).transcribe(wav, model(p, ModelSlot.TRANSCRIBE))
            else -> GeminiBackend(key(p)).transcribe(wav, model(p, ModelSlot.TRANSCRIBE))
        }
    }

    fun canTranscribeInCloud() = vault.demo || vault.has(Provider.OPENAI) || vault.has(Provider.GEMINI)

    suspend fun image(p: Provider, prompt: String): ByteArray = if (vault.demo) Demo.image(prompt) else when (p) {
        Provider.GEMINI -> GeminiBackend(key(p)).image(prompt, model(p, ModelSlot.IMAGE))
        Provider.OPENAI -> responses(p).image(prompt, model(p, ModelSlot.IMAGE))
        Provider.PERPLEXITY -> throw ApiException(0, "Perplexity não gera imagens pela API")
    }

    suspend fun video(p: Provider, prompt: String): ByteArray = if (vault.demo) throw ApiException(0, "Vídeo não é simulado no modo demonstração") else when (p) {
        Provider.GEMINI -> GeminiBackend(key(p)).video(prompt, model(p, ModelSlot.VIDEO))
        else -> throw ApiException(0, "${p.label} não gera vídeos pela API")
    }

    suspend fun startResearch(p: Provider, prompt: String): String {
        if (vault.demo) return "demo"
        val sys = "Produza um relatório de pesquisa completo e bem estruturado em markdown, no idioma da pergunta, citando as fontes."
        return when (p) {
            Provider.GEMINI -> GeminiBackend(key(p)).startResearch(prompt, model(p, ModelSlot.RESEARCH))
            else -> responses(p).startResearch(prompt, model(p, ModelSlot.RESEARCH), sys)
        }
    }

    suspend fun pollResearch(p: Provider, id: String): RemoteJob = if (vault.demo) Demo.research() else when (p) {
        Provider.GEMINI -> GeminiBackend(key(p)).poll(id)
        else -> responses(p).poll(id)
    }

    fun liveKey(p: Provider) = key(p)
    val isDemo get() = vault.demo
    fun liveModel(p: Provider) = model(p, ModelSlot.LIVE)

    /** Lightweight key verification against each provider's official API (no token cost). */
    suspend fun verifyKey(p: Provider, rawKey: String): Result<Unit> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (vault.demo) return@withContext Result.success(Unit)
        val k = rawKey.trim()
        if (k.length < 16) return@withContext Result.failure(Exception("Chave curta demais."))
        runCatching {
            val req = when (p) {
                Provider.GEMINI -> okhttp3.Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1")
                    .header("x-goog-api-key", k)
                    .get()
                    .build()
                Provider.OPENAI -> okhttp3.Request.Builder()
                    .url("https://api.openai.com/v1/models")
                    .header("Authorization", "Bearer $k")
                    .get()
                    .build()
                // Perplexity doesn't expose a free /models list; querying a missing agent ID
                // returns 401/403 if the key is invalid and 404 if authenticated.
                Provider.PERPLEXITY -> okhttp3.Request.Builder()
                    .url("https://api.perplexity.ai/v1/agent/verify-key-check")
                    .header("Authorization", "Bearer $k")
                    .get()
                    .build()
            }
            Net.http.newCall(req).execute().use { r ->
                when {
                    r.isSuccessful -> Unit
                    p == Provider.PERPLEXITY && r.code == 404 -> Unit
                    else -> throw ApiException(r.code, Net.errorMessage(r.code, r.body.string()))
                }
            }
        }
    }
}

class NoTranscriberException : Exception("Sem chave para transcrever áudio")
