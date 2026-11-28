package com.wearports.ai.net

import android.util.Base64
import com.wearports.ai.core.Msg
import com.wearports.ai.core.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface ChatEvent {
    data class Delta(val text: String) : ChatEvent
    data class Done(val sources: List<Source>, val remoteId: String?) : ChatEvent
}

data class ChatOptions(val model: String, val system: String?, val webSearch: Boolean)

/** State of a long-running remote job (deep research). */
data class RemoteJob(val id: String, val done: Boolean, val failed: Boolean, val text: String?, val sources: List<Source>, val error: String?)

// =================================================================================================
// OpenAI Responses API — also used for Perplexity's Agent API, which follows the same shape.
// =================================================================================================

class ResponsesBackend(
    private val key: String,
    private val endpoint: String, // full URL of the create endpoint
    private val perplexity: Boolean,
) {
    private fun req(url: String) = Request.Builder().url(url).header("Authorization", "Bearer $key")

    private fun base(model: String, system: String?, web: Boolean) = buildJsonObject {
        // Perplexity takes an "effort" level; a value with "/" is treated as an explicit model id.
        if (perplexity && !model.contains('/')) put("effort", model) else put("model", model)
        if (perplexity && model.contains('/')) put("max_steps", 8)
        system?.let { put("instructions", it) }
        if (web || perplexity) putJsonArray("tools") { addJsonObject { put("type", "web_search") } }
    }

    fun chat(history: List<Msg>, o: ChatOptions): Flow<ChatEvent> = flow {
        val body = buildJsonObject {
            base(o.model, o.system, o.webSearch).forEach { (k, v) -> put(k, v) }
            put("stream", true)
            put("input", buildJsonArray {
                history.filter { it.role == "user" || it.role == "assistant" }.takeLast(16).forEach { m ->
                    addJsonObject { put("role", m.role); put("content", m.text) }
                }
            })
        }
        var sources = emptyList<Source>()
        var id: String? = null
        Net.sse(Net.http, req(endpoint).post(Net.body(body)).build()).collect { (_, data) ->
            val ev = Net.json.parseToJsonElement(data).obj() ?: return@collect
            when (ev.s("type")) {
                "response.output_text.delta" -> ev.s("delta")?.let { emit(ChatEvent.Delta(it)) }
                "response.completed" -> { id = ev.path("response", "id").str(); sources = sources(ev["response"]) }
                "response.failed", "error" -> throw ApiException(0,
                    (ev.path("response", "error", "message") ?: ev.path("error", "message") ?: ev["message"]).str() ?: "Falha na resposta")
            }
        }
        emit(ChatEvent.Done(sources, id))
    }

    suspend fun startResearch(prompt: String, model: String, system: String): String {
        val body = buildJsonObject {
            base(model, system, true).forEach { (k, v) -> put(k, v) }
            if (!perplexity) putJsonObject("reasoning") { put("effort", "high") }
            put("background", true)
            put("input", prompt)
        }
        val r = Net.postJson(Net.http, req(endpoint).post(Net.body(body)).build())
        return r.s("id") ?: throw ApiException(0, "Resposta sem id")
    }

    suspend fun poll(id: String): RemoteJob {
        val r = Net.postJson(Net.http, req("$endpoint/$id").get().build())
        val status = r.s("status")
        val done = status == "completed"
        val failed = status in setOf("failed", "cancelled", "incomplete", "expired")
        return RemoteJob(id, done, failed, if (done) outputText(r) else null, if (done) sources(r) else emptyList(),
            r.path("error", "message").str() ?: if (failed) "Status: $status" else null)
    }

    // ---- OpenAI-only media endpoints ----

    suspend fun image(prompt: String, model: String): ByteArray {
        val body = buildJsonObject {
            put("model", model); put("prompt", prompt); put("size", "1024x1024")
            put("quality", "medium"); put("output_format", "jpeg"); put("n", 1)
        }
        val r = Net.postJson(Net.slowHttp, req("https://api.openai.com/v1/images/generations").post(Net.body(body)).build())
        val b64 = r["data"].arr().firstOrNull().path("b64_json").str() ?: throw ApiException(0, "Sem imagem na resposta")
        return Base64.decode(b64, Base64.DEFAULT)
    }

    suspend fun transcribe(wav: ByteArray, model: String): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("file", "voice.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val r = Net.postJson(Net.http, req("https://api.openai.com/v1/audio/transcriptions").post(form).build())
        return r.s("text").orEmpty().trim()
    }

    private fun outputText(r: JsonObject): String = r["output"].arr()
        .filter { it.obj()?.s("type") == "message" }
        .flatMap { it.path("content").arr() }
        .mapNotNull { it.obj()?.s("text") }
        .joinToString("\n")

    private fun sources(r: JsonElement?): List<Source> {
        val out = linkedMapOf<String, Source>()
        r.path("output").arr().forEach { item ->
            val o = item.obj() ?: return@forEach
            when (o.s("type")) {
                "message" -> o["content"].arr().flatMap { it.path("annotations").arr() }.forEach { a ->
                    val ao = a.obj() ?: return@forEach
                    ao.s("url")?.let { u -> out.putIfAbsent(u, Source(ao.s("title") ?: u, u)) }
                }
                "search_results" -> o["results"].arr().forEach { s ->
                    val so = s.obj() ?: return@forEach
                    so.s("url")?.let { u -> out.putIfAbsent(u, Source(so.s("title") ?: u, u)) }
                }
            }
        }
        return out.values.take(12)
    }
}

// =================================================================================================
// Gemini — Interactions API (generateContent is legacy since 2026).
// =================================================================================================

class GeminiBackend(private val key: String) {
    private val base = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private fun req(url: String) = Request.Builder().url(url)
        .header("x-goog-api-key", key)
        .header("Api-Revision", "2026-05-20")

    fun chat(latest: Msg, previousId: String?, o: ChatOptions): Flow<ChatEvent> = flow {
        val body = buildJsonObject {
            put("model", o.model)
            put("stream", true)
            put("input", latest.text)
            o.system?.let { put("system_instruction", it) }
            previousId?.let { put("previous_interaction_id", it) }
            if (o.webSearch) putJsonArray("tools") { addJsonObject { put("type", "google_search") } }
        }
        var id: String? = previousId
        val sources = linkedMapOf<String, Source>()
        Net.sse(Net.http, req("$base?alt=sse").post(Net.body(body)).build()).collect { (_, data) ->
            val ev = Net.json.parseToJsonElement(data).obj() ?: return@collect
            when (ev.s("event_type")) {
                "interaction.created" -> id = ev.path("interaction", "id").str() ?: id
                "step.delta" -> {
                    val d = ev["delta"].obj() ?: return@collect
                    when (d.s("type")) {
                        "text" -> d.s("text")?.let { emit(ChatEvent.Delta(it)) }
                        else -> collectCitations(d, sources)
                    }
                }
                "interaction.completed" -> {
                    id = ev.path("interaction", "id").str() ?: id
                    ev.path("interaction", "steps").arr().forEach { collectCitations(it, sources) }
                }
                "error" -> throw ApiException(0, ev.path("error", "message").str() ?: "Falha na resposta")
            }
        }
        emit(ChatEvent.Done(sources.values.take(12), id))
    }

    /** Citations show up as url_citation annotations; walk the tree defensively. */
    private fun collectCitations(e: JsonElement?, into: MutableMap<String, Source>) {
        when (e) {
            is JsonObject -> {
                if (e.s("type") == "url_citation") e.s("url")?.let { into.putIfAbsent(it, Source(e.s("title") ?: it, it)) }
                e.values.forEach { collectCitations(it, into) }
            }
            is JsonArray -> e.forEach { collectCitations(it, into) }
            else -> Unit
        }
    }

    private suspend fun create(body: JsonObject, slow: Boolean = false) =
        Net.postJson(if (slow) Net.slowHttp else Net.http, req(base).post(Net.body(body)).build())

    private fun outputs(r: JsonObject, type: String) = r["steps"].arr()
        .filter { it.obj()?.s("type") == "model_output" }
        .flatMap { it.path("content").arr() }
        .mapNotNull { it.obj() }
        .filter { it.s("type") == type }

    suspend fun transcribe(wav: ByteArray, model: String): String {
        val r = create(buildJsonObject {
            put("model", model)
            putJsonArray("input") {
                addJsonObject { put("type", "text"); put("text", "Transcreva o áudio literalmente, no idioma falado. Responda só com a transcrição.") }
                addJsonObject { put("type", "audio"); put("mime_type", "audio/wav"); put("data", Base64.encodeToString(wav, Base64.NO_WRAP)) }
            }
        })
        return outputs(r, "text").mapNotNull { it.s("text") }.joinToString("").trim()
    }

    suspend fun image(prompt: String, model: String): ByteArray {
        val r = create(buildJsonObject {
            put("model", model)
            putJsonArray("input") { addJsonObject { put("type", "text"); put("text", prompt) } }
            putJsonObject("response_format") { put("type", "image"); put("mime_type", "image/jpeg"); put("aspect_ratio", "1:1") }
        }, slow = true)
        val b64 = outputs(r, "image").firstNotNullOfOrNull { it.s("data") }
            ?: throw ApiException(0, outputs(r, "text").firstNotNullOfOrNull { it.s("text") } ?: "Sem imagem na resposta")
        return Base64.decode(b64, Base64.DEFAULT)
    }

    suspend fun video(prompt: String, model: String): ByteArray {
        val r = create(buildJsonObject {
            put("model", model)
            put("input", prompt)
            putJsonObject("response_format") {
                put("type", "video"); put("aspect_ratio", "16:9"); put("resolution", "720p"); put("duration", "6s")
            }
        }, slow = true)
        val b64 = outputs(r, "video").firstNotNullOfOrNull { it.s("data") }
            ?: throw ApiException(0, outputs(r, "text").firstNotNullOfOrNull { it.s("text") } ?: "Sem vídeo na resposta")
        return Base64.decode(b64, Base64.DEFAULT)
    }

    suspend fun startResearch(prompt: String, agent: String): String {
        val r = create(buildJsonObject { put("agent", agent); put("input", prompt); put("background", true) })
        return r.s("id") ?: throw ApiException(0, "Resposta sem id")
    }

    suspend fun poll(id: String): RemoteJob {
        val r = Net.postJson(Net.http, req("$base/$id").get().build())
        val status = r.s("status")
        val done = status == "completed"
        val failed = status in setOf("failed", "cancelled", "incomplete", "expired")
        val sources = linkedMapOf<String, Source>().also { collectCitations(r["steps"], it) }
        return RemoteJob(id, done, failed,
            if (done) outputs(r, "text").mapNotNull { it.s("text") }.joinToString("\n") else null,
            sources.values.take(20), r.path("error", "message").str() ?: if (failed) "Status: $status" else null)
    }
}

@Suppress("unused") private fun JsonArray.plusStr(s: String) = buildJsonArray { this@plusStr.forEach { add(it) }; add(s) }
