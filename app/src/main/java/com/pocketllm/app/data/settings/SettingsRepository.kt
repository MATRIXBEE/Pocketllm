package com.pocketllm.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pocketllm.app.inference.GenerationParams
import com.pocketllm.app.inference.LoadParams
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { DARK, BLACK }

data class AppSettings(
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val contextLength: Int = 2048,
    val maxTokens: Int = 1024,
    val threads: Int = 4,
    val gpuLayers: Int = 0,
    val thinkingEnabled: Boolean = false,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val defaultModelId: String? = null,
    val autoLoadModel: Boolean = true,
    val stopWhenHot: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
) {
    fun generationParams(maxTokensOverride: Int? = null, temperatureOverride: Float? = null) = GenerationParams(
        maxTokens = maxTokensOverride ?: maxTokens,
        temperature = temperatureOverride ?: temperature,
        topK = topK,
        topP = topP,
        minP = minP,
        repeatPenalty = repeatPenalty,
    )

    fun loadParams(contextOverride: Int? = null) = LoadParams(
        contextLength = contextOverride ?: contextLength,
        threads = threads,
        gpuLayers = gpuLayers,
    )

    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are PocketLLM, a helpful assistant running entirely offline on the user's phone. " +
                "Answer clearly and concisely. Use Markdown for lists and code."
        val CONTEXT_CHOICES = listOf(512, 1024, 2048, 4096, 8192)
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object K {
        val temperature = floatPreferencesKey("temperature")
        val topP = floatPreferencesKey("top_p")
        val topK = intPreferencesKey("top_k")
        val minP = floatPreferencesKey("min_p")
        val repeatPenalty = floatPreferencesKey("repeat_penalty")
        val contextLength = intPreferencesKey("context_length")
        val maxTokens = intPreferencesKey("max_tokens")
        val threads = intPreferencesKey("threads")
        val gpuLayers = intPreferencesKey("gpu_layers")
        val thinking = booleanPreferencesKey("thinking")
        val systemPrompt = stringPreferencesKey("system_prompt")
        val defaultModel = stringPreferencesKey("default_model")
        val autoLoad = booleanPreferencesKey("auto_load")
        val stopWhenHot = booleanPreferencesKey("stop_when_hot")
        val theme = stringPreferencesKey("theme")
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            temperature = p[K.temperature] ?: d.temperature,
            topP = p[K.topP] ?: d.topP,
            topK = p[K.topK] ?: d.topK,
            minP = p[K.minP] ?: d.minP,
            repeatPenalty = p[K.repeatPenalty] ?: d.repeatPenalty,
            contextLength = p[K.contextLength] ?: d.contextLength,
            maxTokens = p[K.maxTokens] ?: d.maxTokens,
            threads = p[K.threads] ?: d.threads,
            gpuLayers = p[K.gpuLayers] ?: d.gpuLayers,
            thinkingEnabled = p[K.thinking] ?: d.thinkingEnabled,
            systemPrompt = p[K.systemPrompt] ?: d.systemPrompt,
            defaultModelId = p[K.defaultModel],
            autoLoadModel = p[K.autoLoad] ?: d.autoLoadModel,
            stopWhenHot = p[K.stopWhenHot] ?: d.stopWhenHot,
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
        )
    }

    val settings: Flow<AppSettings> = store.data.map { read(it) }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val old = read(p)
            val n = transform(old)
            p[K.temperature] = n.temperature.coerceIn(0f, 2f)
            p[K.topP] = n.topP.coerceIn(0.05f, 1f)
            p[K.topK] = n.topK.coerceIn(0, 200)
            p[K.minP] = n.minP.coerceIn(0f, 0.5f)
            p[K.repeatPenalty] = n.repeatPenalty.coerceIn(1f, 2f)
            p[K.contextLength] = n.contextLength.coerceIn(256, 32768)
            p[K.maxTokens] = n.maxTokens.coerceIn(16, 8192)
            p[K.threads] = n.threads.coerceIn(1, 16)
            p[K.gpuLayers] = n.gpuLayers.coerceAtLeast(0)
            p[K.thinking] = n.thinkingEnabled
            p[K.systemPrompt] = n.systemPrompt
            if (n.defaultModelId == null) p.remove(K.defaultModel) else p[K.defaultModel] = n.defaultModelId
            p[K.autoLoad] = n.autoLoadModel
            p[K.stopWhenHot] = n.stopWhenHot
            p[K.theme] = n.themeMode.name
        }
    }

    suspend fun resetGeneration() = update {
        val d = AppSettings()
        it.copy(
            temperature = d.temperature, topP = d.topP, topK = d.topK, minP = d.minP,
            repeatPenalty = d.repeatPenalty, contextLength = d.contextLength, maxTokens = d.maxTokens,
            threads = d.threads, systemPrompt = d.systemPrompt, thinkingEnabled = d.thinkingEnabled,
        )
    }
}
