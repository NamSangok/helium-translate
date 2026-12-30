package com.helium.translate.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class SpeakerSide {
    BOTTOM,
    TOP,
}

enum class AppMode {
    CONVERSATION,
    FACE_TO_FACE,
    LIVE_VOICE,
}

enum class TranslationTone(
    val koreanLabel: String,
    val promptInstruction: String,
    val ttsStylePrompt: String,
) {
    NATURAL(
        koreanLabel = "자연스럽게",
        promptInstruction = "Use natural, idiomatic everyday conversational phrasing.",
        ttsStylePrompt = "natural, warm, and conversational",
    ),
    POLITE(
        koreanLabel = "정중하게",
        promptInstruction = "Use polite, respectful, formal conversational register (e.g., 존댓말, usted, 丁寧語, 您).",
        ttsStylePrompt = "polite, calm, clear, and respectful",
    ),
    CASUAL(
        koreanLabel = "친근하게",
        promptInstruction = "Use warm, friendly, casual conversational phrasing suitable for friends.",
        ttsStylePrompt = "cheerful, friendly, and relaxed",
    );

    companion object {
        fun fromName(name: String?): TranslationTone =
            entries.firstOrNull { it.name == name } ?: NATURAL
    }
}

enum class GeminiVoicePreset(
    val voiceId: String,
    val koreanLabel: String,
    val description: String,
) {
    KORE("Kore", "Kore (또렷한 여성)", "자연스럽고 또렷한 표준 대화 음색"),
    AOEDE("Aoede", "Aoede (부드러운 여성)", "따뜻하고 부드러운 친화적 음색"),
    LEDA("Leda", "Leda (밝은 여성)", "밝고 생동감 있는 대화 음색"),
    PUCK("Puck", "Puck (친근한 남성)", "경쾌하고 친근한 일상 대화 음색"),
    CHARON("Charon", "Charon (차분한 남성)", "신뢰감 있는 차분한 중저음 음색"),
    FOLA("Fola", "Fola (균형 잡힌 기본)", "Gemini 기본 대화용 자연 음색");

    companion object {
        fun fromVoiceId(id: String?): GeminiVoicePreset =
            entries.firstOrNull { it.voiceId.equals(id, ignoreCase = true) } ?: KORE
    }
}

enum class TranslationModelOption(
    val modelId: String,
    val thinkingLevel: String,
    val shortLabel: String,
    val description: String,
) {
    FAST_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        thinkingLevel = "minimal",
        shortLabel = "⚡ 초고속",
        description = "gemini-3.5-flash-lite (thinking: minimal) · 체감 지연 최소화",
    ),
    HELIUM(
        modelId = "gemini-helium",
        thinkingLevel = "low",
        shortLabel = "🧠 Helium",
        description = "gemini-helium (thinking: low) · 503 혼잡 시 초고속 모델 자동 폴백",
    );

    companion object {
        fun fromName(name: String?): TranslationModelOption =
            entries.firstOrNull { it.name == name } ?: FAST_FLASH_LITE
    }
}

enum class LiveConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class ConversationTurn(
    val id: String = UUID.randomUUID().toString(),
    val speaker: SpeakerSide,
    val sourceLanguage: SupportedLanguage,
    val targetLanguage: SupportedLanguage,
    val sourceText: String,
    val translatedText: String = "",
    val pronunciationHint: String? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
    val isFavorite: Boolean = false,
    val engineLabel: String = "Gemini Helium",
    val latencyMs: Long? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Serializable
data class SavedTranslationRecord(
    val id: String,
    val speakerName: String,
    val sourceIso: String,
    val targetIso: String,
    val sourceText: String,
    val translatedText: String,
    val pronunciationHint: String? = null,
    val isFavorite: Boolean = false,
    val engineLabel: String = "Gemini Helium",
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun toTurn(): ConversationTurn = ConversationTurn(
        id = id,
        speaker = SpeakerSide.entries.firstOrNull { it.name == speakerName } ?: SpeakerSide.BOTTOM,
        sourceLanguage = SupportedLanguage.fromIsoCode(sourceIso),
        targetLanguage = SupportedLanguage.fromIsoCode(targetIso),
        sourceText = sourceText,
        translatedText = translatedText,
        pronunciationHint = pronunciationHint,
        isStreaming = false,
        errorMessage = null,
        isFavorite = isFavorite,
        engineLabel = engineLabel,
        timestampMs = timestampMs,
    )

    companion object {
        fun fromTurn(turn: ConversationTurn): SavedTranslationRecord = SavedTranslationRecord(
            id = turn.id,
            speakerName = turn.speaker.name,
            sourceIso = turn.sourceLanguage.isoCode,
            targetIso = turn.targetLanguage.isoCode,
            sourceText = turn.sourceText,
            translatedText = turn.translatedText,
            pronunciationHint = turn.pronunciationHint,
            isFavorite = turn.isFavorite,
            engineLabel = turn.engineLabel,
            timestampMs = turn.timestampMs,
        )
    }
}

@Serializable
data class FavoritePhrase(
    val id: String = UUID.randomUUID().toString(),
    val sourceIso: String,
    val targetIso: String,
    val sourceText: String,
    val translatedText: String,
    val pronunciationHint: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class TranslatorSettings(
    val apiKey: String = "",
    val modelOption: TranslationModelOption = TranslationModelOption.FAST_FLASH_LITE,
    val autoSpeak: Boolean = true,
    val useGeminiNaturalVoice: Boolean = true,
    val geminiVoice: GeminiVoicePreset = GeminiVoicePreset.KORE,
    val speechRate: Float = 1.0f,
    val tone: TranslationTone = TranslationTone.NATURAL,
    val keepContext: Boolean = true,
    val showPronunciation: Boolean = true,
    val flipTopHalfInSplitMode: Boolean = true,
    val liveReplicateSpeakerVoice: Boolean = true,
)

data class LiveSessionUiState(
    val connectionState: LiveConnectionState = LiveConnectionState.DISCONNECTED,
    val targetLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val inputTranscript: String = "",
    val outputTranscript: String = "",
    val inputLevel: Float = 0f,
    val isModelSpeaking: Boolean = false,
    val statusDetail: String = "시작 버튼을 누르고 말하면 즉시 상대 언어로 통역해 들려줍니다.",
)

data class TranslatorUiState(
    val mode: AppMode = AppMode.CONVERSATION,
    val bottomLanguage: SupportedLanguage = SupportedLanguage.KOREAN,
    val topLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val turns: List<ConversationTurn> = emptyList(),
    val savedHistory: List<SavedTranslationRecord> = emptyList(),
    val favorites: List<FavoritePhrase> = emptyList(),
    val activeListeningSide: SpeakerSide? = null,
    val interimSpeechText: String = "",
    val soundLevelRms: Float = 0f,
    val speakingTurnId: String? = null,
    val draftInputText: String = "",
    val draftInputSpeaker: SpeakerSide = SpeakerSide.BOTTOM,
    val settings: TranslatorSettings = TranslatorSettings(),
    val liveState: LiveSessionUiState = LiveSessionUiState(),
    val activeInteractionId: String? = null,
    val statusBanner: String? = null,
    val showSettingsSheet: Boolean = false,
    val showHistorySheet: Boolean = false,
    val showPhrasebookSheet: Boolean = false,
    val isSpeechRecognitionAvailable: Boolean = true,
) {
    val hasApiKey: Boolean
        get() = settings.apiKey.isNotBlank()
}
