package com.helium.translate.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.helium.translate.BuildConfig
import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationModelOption
import com.helium.translate.model.TranslationTone
import com.helium.translate.model.TranslatorSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "helium_translate_prefs")

interface SettingsStore {
    val settingsFlow: Flow<TranslatorSettings>
    val bottomLanguageFlow: Flow<SupportedLanguage>
    val topLanguageFlow: Flow<SupportedLanguage>

    suspend fun saveSettings(settings: TranslatorSettings)
    suspend fun saveLanguages(bottom: SupportedLanguage, top: SupportedLanguage)
}

class SettingsRepository(private val context: Context) : SettingsStore {

    override val settingsFlow: Flow<TranslatorSettings> = context.dataStore.data.map { prefs ->
        val storedKey = prefs[KEY_API_KEY].orEmpty()
        TranslatorSettings(
            apiKey = storedKey.ifBlank { BuildConfig.GEMINI_API_KEY },
            modelOption = TranslationModelOption.fromName(prefs[KEY_MODEL_OPTION]),
            autoSpeak = prefs[KEY_AUTO_SPEAK] ?: true,
            useGeminiNaturalVoice = prefs[KEY_USE_GEMINI_VOICE] ?: true,
            geminiVoice = GeminiVoicePreset.fromVoiceId(prefs[KEY_GEMINI_VOICE]),
            speechRate = prefs[KEY_SPEECH_RATE] ?: 1.0f,
            tone = TranslationTone.fromName(prefs[KEY_TONE]),
            keepContext = prefs[KEY_KEEP_CONTEXT] ?: true,
            showPronunciation = prefs[KEY_SHOW_PRONUNCIATION] ?: true,
            flipTopHalfInSplitMode = prefs[KEY_FLIP_TOP_HALF] ?: true,
            liveReplicateSpeakerVoice = prefs[KEY_LIVE_REPLICATE_VOICE] ?: true,
        )
    }

    override val bottomLanguageFlow: Flow<SupportedLanguage> = context.dataStore.data.map { prefs ->
        SupportedLanguage.fromIsoCode(prefs[KEY_BOTTOM_LANG] ?: SupportedLanguage.KOREAN.isoCode)
    }

    override val topLanguageFlow: Flow<SupportedLanguage> = context.dataStore.data.map { prefs ->
        SupportedLanguage.fromIsoCode(prefs[KEY_TOP_LANG] ?: SupportedLanguage.ENGLISH.isoCode)
    }

    override suspend fun saveSettings(settings: TranslatorSettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_API_KEY] = settings.apiKey.trim()
            prefs[KEY_MODEL_OPTION] = settings.modelOption.name
            prefs[KEY_AUTO_SPEAK] = settings.autoSpeak
            prefs[KEY_USE_GEMINI_VOICE] = settings.useGeminiNaturalVoice
            prefs[KEY_GEMINI_VOICE] = settings.geminiVoice.voiceId
            prefs[KEY_SPEECH_RATE] = settings.speechRate.coerceIn(0.6f, 1.5f)
            prefs[KEY_TONE] = settings.tone.name
            prefs[KEY_KEEP_CONTEXT] = settings.keepContext
            prefs[KEY_SHOW_PRONUNCIATION] = settings.showPronunciation
            prefs[KEY_FLIP_TOP_HALF] = settings.flipTopHalfInSplitMode
            prefs[KEY_LIVE_REPLICATE_VOICE] = settings.liveReplicateSpeakerVoice
        }
    }

    override suspend fun saveLanguages(bottom: SupportedLanguage, top: SupportedLanguage) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BOTTOM_LANG] = bottom.isoCode
            prefs[KEY_TOP_LANG] = top.isoCode
        }
    }

    companion object {
        private val KEY_API_KEY = stringPreferencesKey("gemini_api_key")
        private val KEY_MODEL_OPTION = stringPreferencesKey("translation_model_option")
        private val KEY_AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        private val KEY_USE_GEMINI_VOICE = booleanPreferencesKey("use_gemini_natural_voice")
        private val KEY_GEMINI_VOICE = stringPreferencesKey("gemini_voice_preset")
        private val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        private val KEY_TONE = stringPreferencesKey("translation_tone")
        private val KEY_KEEP_CONTEXT = booleanPreferencesKey("keep_context")
        private val KEY_SHOW_PRONUNCIATION = booleanPreferencesKey("show_pronunciation")
        private val KEY_FLIP_TOP_HALF = booleanPreferencesKey("flip_top_half")
        private val KEY_LIVE_REPLICATE_VOICE = booleanPreferencesKey("live_replicate_voice")
        private val KEY_BOTTOM_LANG = stringPreferencesKey("bottom_language")
        private val KEY_TOP_LANG = stringPreferencesKey("top_language")
    }
}
