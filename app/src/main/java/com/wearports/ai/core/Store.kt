package com.wearports.ai.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class Source(val title: String, val url: String)

@Serializable
data class Msg(
    val role: String, // "user" | "assistant" | "error"
    val text: String,
    val sources: List<Source> = emptyList(),
    val viaVoice: Boolean = false,
)

@Serializable
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val provider: String,
    val title: String = "",
    val messages: List<Msg> = emptyList(),
    /** Gemini Interactions API keeps history server-side; we chain with this id. */
    val remoteId: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class JobKind { IMAGE, VIDEO, RESEARCH }
enum class JobStatus { RUNNING, DONE, FAILED }

@Serializable
data class Job(
    val id: String = UUID.randomUUID().toString(),
    val provider: String,
    val kind: JobKind,
    val prompt: String,
    val status: JobStatus = JobStatus.RUNNING,
    val remoteId: String? = null,
    /** Result text (research report) or absolute file path (image/video). */
    val result: String? = null,
    val sources: List<Source> = emptyList(),
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Tiny JSON-file persistence. The data set on a watch is small, so a file per collection is enough. */
class Store(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val convFile = File(context.filesDir, "conversations.json")
    private val jobFile = File(context.filesDir, "jobs.json")

    private val _conversations = MutableStateFlow(readList<Conversation>(convFile))
    val conversations: StateFlow<List<Conversation>> = _conversations
    private val _jobs = MutableStateFlow(readList<Job>(jobFile))
    val jobs: StateFlow<List<Job>> = _jobs

    val mediaDir: File get() = File(context.filesDir, "media").apply { mkdirs() }

    fun conversation(id: String) = _conversations.value.firstOrNull { it.id == id }

    @Synchronized
    fun upsert(c: Conversation) {
        val list = listOf(c.copy(updatedAt = System.currentTimeMillis())) + _conversations.value.filterNot { it.id == c.id }
        _conversations.value = list.take(60)
        convFile.writeText(json.encodeToString(_conversations.value))
    }

    @Synchronized
    fun deleteConversation(id: String) {
        _conversations.value = _conversations.value.filterNot { it.id == id }
        convFile.writeText(json.encodeToString(_conversations.value))
    }

    fun job(id: String) = _jobs.value.firstOrNull { it.id == id }

    @Synchronized
    fun upsert(j: Job) {
        val now = j.copy(updatedAt = System.currentTimeMillis())
        val existing = _jobs.value.indexOfFirst { it.id == j.id }
        _jobs.value = if (existing >= 0) _jobs.value.toMutableList().also { it[existing] = now } else listOf(now) + _jobs.value
        jobFile.writeText(json.encodeToString(_jobs.value.take(80)))
    }

    @Synchronized
    fun deleteJob(id: String) {
        _jobs.value.firstOrNull { it.id == id }?.result?.let { r -> File(r).takeIf { it.isFile && it.startsWith(mediaDir) }?.delete() }
        _jobs.value = _jobs.value.filterNot { it.id == id }
        jobFile.writeText(json.encodeToString(_jobs.value))
    }

    private inline fun <reified T> readList(f: File): List<T> =
        runCatching { json.decodeFromString<List<T>>(f.readText()) }.getOrDefault(emptyList())
}
