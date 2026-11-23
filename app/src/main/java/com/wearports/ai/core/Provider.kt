package com.wearports.ai.core

import androidx.compose.ui.graphics.Color
import com.wearports.ai.R

/** What each provider can do through its official API (checked against the docs, Nov 2026). */
enum class Feature { CHAT, VOICE_CALL, VOICE_TURNS, IMAGE, VIDEO, DEEP_RESEARCH, WEB_SEARCH }

enum class Provider(
    val id: String,
    val label: String,
    val icon: Int,
    val accent: Color,
    val features: Set<Feature>,
    val keyConsoleUrl: String,
    val keyHint: String,
) {
    GEMINI(
        id = "gemini",
        label = "Gemini",
        icon = R.drawable.ic_gemini,
        accent = Color(0xFF8AB4F8),
        features = setOf(
            Feature.CHAT, Feature.VOICE_CALL, Feature.IMAGE, Feature.VIDEO,
            Feature.DEEP_RESEARCH, Feature.WEB_SEARCH,
        ),
        keyConsoleUrl = "https://aistudio.google.com/apikey",
        keyHint = "AIza…",
    ),
    OPENAI(
        id = "openai",
        label = "ChatGPT",
        icon = R.drawable.ic_chatgpt,
        accent = Color(0xFF74D4B4),
        // Sora / Videos API was shut down on 2026-09-24, so no VIDEO here.
        features = setOf(
            Feature.CHAT, Feature.VOICE_CALL, Feature.IMAGE,
            Feature.DEEP_RESEARCH, Feature.WEB_SEARCH,
        ),
        keyConsoleUrl = "https://platform.openai.com/api-keys",
        keyHint = "sk-…",
    ),
    PERPLEXITY(
        id = "perplexity",
        label = "Perplexity",
        icon = R.drawable.ic_perplexity,
        accent = Color(0xFF5ED3E0),
        // No realtime voice, image or video API: voice works as turn-by-turn (mic + TTS).
        features = setOf(Feature.CHAT, Feature.VOICE_TURNS, Feature.DEEP_RESEARCH, Feature.WEB_SEARCH),
        keyConsoleUrl = "https://www.perplexity.ai/account/api/keys",
        keyHint = "pplx-…",
    );

    fun supports(f: Feature) = f in features

    companion object {
        fun of(id: String?): Provider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/** Model slots the user can override in Settings > Modelos. */
enum class ModelSlot(val label: String) { CHAT("Chat"), LIVE("Voz ao vivo"), IMAGE("Imagem"), VIDEO("Vídeo"), RESEARCH("Pesquisa"), TRANSCRIBE("Transcrição") }

object DefaultModels {
    fun of(p: Provider, slot: ModelSlot): String? = when (p) {
        Provider.GEMINI -> when (slot) {
            ModelSlot.CHAT -> "gemini-4-hydrogen"
            ModelSlot.LIVE -> "gemini-3.8-live"
            ModelSlot.IMAGE -> "gemini-nano-banana-2.1"
            ModelSlot.VIDEO -> "gemini-omni-1.2-flash"
            ModelSlot.RESEARCH -> "deep-research-preview-04-2026"
            ModelSlot.TRANSCRIBE -> "gemini-3.5-flash-lite"
        }
        Provider.OPENAI -> when (slot) {
            ModelSlot.CHAT -> "gpt-6.1-terra"
            ModelSlot.LIVE -> "gpt-realtime-2.1"
            ModelSlot.IMAGE -> "gpt-image-2.6-flare"
            ModelSlot.VIDEO -> null
            ModelSlot.RESEARCH -> "gpt-6.2-astra"
            ModelSlot.TRANSCRIBE -> "gpt-transcribe"
        }
        // Perplexity Agent API is driven by "effort" levels; the slot value is the effort.
        Provider.PERPLEXITY -> when (slot) {
            ModelSlot.CHAT -> "fast"
            ModelSlot.RESEARCH -> "high"
            else -> null
        }
    }
}
