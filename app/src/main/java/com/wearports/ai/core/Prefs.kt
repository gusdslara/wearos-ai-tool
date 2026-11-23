package com.wearports.ai.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Toggles shown in Ajustes. Exposed as a StateFlow so screens recompose on change. */
data class AppSettings(
    val conciseAnswers: Boolean = true,
    val webSearch: Boolean = true,
    val speakReplies: Boolean = false,
    val autoSendVoice: Boolean = true,
    val allowBargeIn: Boolean = false,
    val hiddenFeatures: Set<String> = emptySet(),
    val lastProvider: String = Provider.GEMINI.id,
    val demoMode: Boolean = false,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state

    fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_state.value)
        sp.edit()
            .putBoolean("concise", next.conciseAnswers)
            .putBoolean("web", next.webSearch)
            .putBoolean("speak", next.speakReplies)
            .putBoolean("autosend", next.autoSendVoice)
            .putBoolean("bargein", next.allowBargeIn)
            .putStringSet("hidden", next.hiddenFeatures)
            .putString("last", next.lastProvider)
            .putBoolean("demo", next.demoMode)
            .apply()
        _state.value = next
    }

    fun isEnabled(p: Provider, f: Feature) = p.supports(f) && "${p.id}:${f.name}" !in _state.value.hiddenFeatures

    fun toggleFeature(p: Provider, f: Feature) = update {
        val k = "${p.id}:${f.name}"
        it.copy(hiddenFeatures = if (k in it.hiddenFeatures) it.hiddenFeatures - k else it.hiddenFeatures + k)
    }

    fun model(p: Provider, slot: ModelSlot): String? =
        sp.getString("model:${p.id}:${slot.name}", null)?.takeIf { it.isNotBlank() } ?: DefaultModels.of(p, slot)

    fun setModel(p: Provider, slot: ModelSlot, value: String?) {
        sp.edit().apply {
            if (value.isNullOrBlank()) remove("model:${p.id}:${slot.name}") else putString("model:${p.id}:${slot.name}", value.trim())
        }.apply()
        _state.value = _state.value.copy() // nudge observers
    }

    fun isCustomModel(p: Provider, slot: ModelSlot) = sp.contains("model:${p.id}:${slot.name}")

    private fun read() = AppSettings(
        conciseAnswers = sp.getBoolean("concise", true),
        webSearch = sp.getBoolean("web", true),
        speakReplies = sp.getBoolean("speak", false),
        autoSendVoice = sp.getBoolean("autosend", true),
        allowBargeIn = sp.getBoolean("bargein", false),
        hiddenFeatures = sp.getStringSet("hidden", emptySet())!!.toSet(),
        lastProvider = sp.getString("last", Provider.GEMINI.id)!!,
        demoMode = sp.getBoolean("demo", false),
    )

    companion object {
        const val WATCH_SYSTEM_PROMPT =
            "Você está respondendo em um relógio inteligente com tela redonda pequena. " +
                "Responda no idioma do usuário, de forma direta e curta (até ~80 palavras), " +
                "sem tabelas e com no máximo 4 itens em listas. Se o usuário pedir detalhes, pode estender."
    }
}
