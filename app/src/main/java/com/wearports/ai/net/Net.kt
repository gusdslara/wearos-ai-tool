package com.wearports.ai.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val code: Int, message: String) : Exception(message)

object Net {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val JSON = "application/json".toMediaType()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS) // keeps realtime websockets alive over BT proxy
        .build()

    /** For image/video generation, which can take minutes before the first byte. */
    val slowHttp: OkHttpClient = http.newBuilder().readTimeout(15, TimeUnit.MINUTES).callTimeout(20, TimeUnit.MINUTES).build()

    fun body(o: JsonElement): RequestBody = o.toString().toRequestBody(JSON)

    suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
    }

    /** Executes and parses JSON, mapping HTTP errors into readable messages. */
    suspend fun postJson(client: OkHttpClient, req: Request): JsonObject {
        client.newCall(req).await().use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) throw ApiException(r.code, errorMessage(r.code, text))
            return json.parseToJsonElement(text) as JsonObject
        }
    }

    /**
     * Server-sent events as (eventName, data) pairs. Ends on stream close or "[DONE]".
     * Cancelling the collector cancels the HTTP call.
     */
    fun sse(client: OkHttpClient, req: Request): Flow<Pair<String?, String>> = callbackFlow {
        val call = client.newCall(req)
        val resp = try { call.await() } catch (e: Exception) { close(e); awaitClose { }; return@callbackFlow }
        resp.use { r ->
            if (!r.isSuccessful) {
                close(ApiException(r.code, errorMessage(r.code, r.body.string())))
                return@use
            }
            val src = r.body.source()
            var event: String? = null
            val data = StringBuilder()
            while (!src.exhausted()) {
                val line = src.readUtf8Line() ?: break
                when {
                    line.isEmpty() -> {
                        if (data.isNotEmpty()) {
                            val d = data.toString()
                            if (d == "[DONE]") break
                            trySend(event to d)
                        }
                        event = null; data.setLength(0)
                    }
                    line.startsWith("event:") -> event = line.substring(6).trim()
                    line.startsWith("data:") -> { if (data.isNotEmpty()) data.append('\n'); data.append(line.substring(5).trimStart()) }
                }
            }
            if (data.isNotEmpty() && data.toString() != "[DONE]") trySend(event to data.toString())
        }
        close()
        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    fun errorMessage(code: Int, body: String): String {
        val detail = runCatching {
            val o = json.parseToJsonElement(body)
            (o.path("error", "message") ?: o.path("message") ?: o.path("detail"))?.str()
        }.getOrNull() ?: body.take(160)
        val hint = when (code) {
            401, 403 -> "Chave inválida ou sem permissão"
            404 -> "Modelo ou endpoint não encontrado (confira em Ajustes > Modelos)"
            429 -> "Limite ou créditos esgotados"
            in 500..599 -> "Serviço indisponível, tente de novo"
            else -> "Erro $code"
        }
        return "$hint. $detail".trim()
    }
}

// --- small JSON helpers -----------------------------------------------------------------------

fun JsonElement?.path(vararg keys: String): JsonElement? {
    var cur = this
    for (k in keys) cur = (cur as? JsonObject)?.get(k) ?: return null
    return cur
}
fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonObject.s(key: String): String? = this[key]?.let { (it as? JsonPrimitive)?.contentOrNull }
@Suppress("unused") fun JsonElement.asText() = jsonPrimitive.content
