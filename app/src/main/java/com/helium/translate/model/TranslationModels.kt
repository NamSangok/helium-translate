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
) {
    NATURAL(
        koreanLabel = "자연스럽게",
        promptInstruction = "Use natural, idiomatic everyday conversational phrasing.",
    ),
    POLITE(
        koreanLabel = "정중하게",
        promptInstruction = "Use polite, respectful, formal conversational register (e.g., 존댓말, usted, 丁寧語, 您).",
    ),
    CASUAL(
        koreanLabel = "친근하게",
        promptInstruction = "Use warm, friendly, casual conversational phrasing suitable for friends.",
    );

    companion object {
        fun fromName(name: String?): TranslationTone =
            entries.firstOrNull { it.name == name } ?: NATURAL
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
    val autoSpeak: Boolean = true,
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
