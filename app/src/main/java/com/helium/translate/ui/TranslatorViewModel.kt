package com.helium.translate.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.helium.translate.data.GeminiHeliumSseParser
import com.helium.translate.data.LiveTranslateCallbacks
import com.helium.translate.data.LiveTranslateConfig
import com.helium.translate.data.LiveTranslateController
import com.helium.translate.data.LocalArchiveStore
import com.helium.translate.data.SettingsStore
import com.helium.translate.data.StreamEvent
import com.helium.translate.data.TranslationEngine
import com.helium.translate.data.TranslationRequest
import com.helium.translate.model.AppMode
import com.helium.translate.model.ConversationTurn
import com.helium.translate.model.FavoritePhrase
import com.helium.translate.model.LiveConnectionState
import com.helium.translate.model.SavedTranslationRecord
import com.helium.translate.model.SpeakerSide
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslatorSettings
import com.helium.translate.model.TranslatorUiState
import com.helium.translate.voice.SpeechInputController
import com.helium.translate.voice.SpeechOutputController
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TranslatorViewModel(
    private val translationEngine: TranslationEngine,
    private val settingsStore: SettingsStore,
    private val archiveStore: LocalArchiveStore,
    private val speechInput: SpeechInputController,
    private val speechOutput: SpeechOutputController,
    private val liveTranslateController: LiveTranslateController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TranslatorUiState(isSpeechRecognitionAvailable = speechInput.isAvailable),
    )
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    private var activeTranslationJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                settingsStore.settingsFlow,
                settingsStore.bottomLanguageFlow,
                settingsStore.topLanguageFlow,
                archiveStore.historyFlow,
                archiveStore.favoritesFlow,
            ) { settings, bottomLang, topLang, history, favorites ->
                CombinedState(settings, bottomLang, topLang, history, favorites)
            }.collect { combined ->
                val resolvedTop = if (combined.bottomLang == combined.topLang) {
                    SupportedLanguage.entries.first { it != combined.bottomLang }
                } else {
                    combined.topLang
                }
                _uiState.update { state ->
                    val favoriteKeys = combined.favorites.map {
                        FavoriteKey(it.sourceIso, it.targetIso, it.sourceText, it.translatedText)
                    }.toSet()
                    val updatedTurns = state.turns.map { turn ->
                        val fav = FavoriteKey(
                            turn.sourceLanguage.isoCode,
                            turn.targetLanguage.isoCode,
                            turn.sourceText,
                            turn.translatedText,
                        ) in favoriteKeys
                        turn.copy(isFavorite = fav)
                    }
                    state.copy(
                        settings = combined.settings,
                        bottomLanguage = combined.bottomLang,
                        topLanguage = resolvedTop,
                        savedHistory = combined.history,
                        favorites = combined.favorites,
                        turns = updatedTurns,
                        liveState = if (state.liveState.connectionState == LiveConnectionState.DISCONNECTED) {
                            state.liveState.copy(targetLanguage = resolvedTop)
                        } else {
                            state.liveState
                        },
                    )
                }
            }
        }
    }

    fun setMode(mode: AppMode) {
        if (mode != AppMode.LIVE_VOICE &&
            _uiState.value.liveState.connectionState != LiveConnectionState.DISCONNECTED
        ) {
            stopLiveVoiceSession()
        }
        _uiState.update { it.copy(mode = mode) }
    }

    fun selectBottomLanguage(language: SupportedLanguage) {
        val current = _uiState.value
        val newTop = if (current.topLanguage == language) current.bottomLanguage else current.topLanguage
        applyLanguages(bottom = language, top = newTop)
    }

    fun selectTopLanguage(language: SupportedLanguage) {
        val current = _uiState.value
        val newBottom = if (current.bottomLanguage == language) current.topLanguage else current.bottomLanguage
        applyLanguages(bottom = newBottom, top = language)
    }

    fun swapLanguages() {
        val current = _uiState.value
        applyLanguages(bottom = current.topLanguage, top = current.bottomLanguage)
    }

    private fun applyLanguages(bottom: SupportedLanguage, top: SupportedLanguage) {
        _uiState.update {
            it.copy(
                bottomLanguage = bottom,
                topLanguage = top,
                activeInteractionId = null,
                liveState = if (it.liveState.connectionState == LiveConnectionState.DISCONNECTED) {
                    it.liveState.copy(targetLanguage = top)
                } else {
                    it.liveState
                },
            )
        }
        viewModelScope.launch {
            settingsStore.saveLanguages(bottom, top)
        }
    }

    fun updateDraftInput(text: String) {
        _uiState.update { it.copy(draftInputText = text) }
    }

    fun toggleDraftSpeaker() {
        _uiState.update {
            val next = if (it.draftInputSpeaker == SpeakerSide.BOTTOM) SpeakerSide.TOP else SpeakerSide.BOTTOM
            it.copy(draftInputSpeaker = next)
        }
    }

    fun submitDraftText() {
        val state = _uiState.value
        val text = state.draftInputText.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(draftInputText = "") }
        translateUtterance(speaker = state.draftInputSpeaker, text = text)
    }

    fun toggleListening(side: SpeakerSide) {
        val current = _uiState.value
        if (current.activeListeningSide == side) {
            stopListening()
            return
        }
        if (current.activeListeningSide != null) {
            speechInput.stopListening()
        }

        speechOutput.stop()

        val language = if (side == SpeakerSide.BOTTOM) current.bottomLanguage else current.topLanguage
        _uiState.update {
            it.copy(
                activeListeningSide = side,
                interimSpeechText = "",
                soundLevelRms = 0f,
                statusBanner = null,
                speakingTurnId = null,
            )
        }

        speechInput.startListening(
            language = language,
            onPartial = { partial ->
                _uiState.update { state ->
                    if (state.activeListeningSide == side) {
                        state.copy(interimSpeechText = partial)
                    } else {
                        state
                    }
                }
            },
            onFinal = { finalText ->
                _uiState.update {
                    it.copy(
                        activeListeningSide = null,
                        interimSpeechText = "",
                        soundLevelRms = 0f,
                    )
                }
                translateUtterance(speaker = side, text = finalText)
            },
            onRmsChanged = { level ->
                _uiState.update { state ->
                    if (state.activeListeningSide == side) {
                        state.copy(soundLevelRms = level)
                    } else {
                        state
                    }
                }
            },
            onError = { errorMsg ->
                _uiState.update {
                    it.copy(
                        activeListeningSide = null,
                        interimSpeechText = "",
                        soundLevelRms = 0f,
                        statusBanner = errorMsg,
                    )
                }
            },
            onStopped = {
                _uiState.update { state ->
                    if (state.activeListeningSide == side) {
                        state.copy(
                            activeListeningSide = null,
                            soundLevelRms = 0f,
                        )
                    } else {
                        state
                    }
                }
            },
        )
    }

    fun stopListening() {
        speechInput.stopListening()
        _uiState.update {
            it.copy(
                activeListeningSide = null,
                interimSpeechText = "",
                soundLevelRms = 0f,
            )
        }
    }

    fun translateUtterance(speaker: SpeakerSide, text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return

        val state = _uiState.value
        val sourceLang = if (speaker == SpeakerSide.BOTTOM) state.bottomLanguage else state.topLanguage
        val targetLang = if (speaker == SpeakerSide.BOTTOM) state.topLanguage else state.bottomLanguage

        if (!state.hasApiKey) {
            _uiState.update {
                it.copy(
                    statusBanner = "Gemini API 키가 필요합니다. 오른쪽 상단 설정에서 키를 입력해주세요.",
                    showSettingsSheet = true,
                )
            }
            return
        }

        val turn = ConversationTurn(
            speaker = speaker,
            sourceLanguage = sourceLang,
            targetLanguage = targetLang,
            sourceText = cleanText,
            isStreaming = true,
            engineLabel = state.settings.modelOption.shortLabel,
        )

        _uiState.update {
            it.copy(
                turns = it.turns + turn,
                statusBanner = null,
            )
        }

        val startedAtMs = System.currentTimeMillis()
        activeTranslationJob?.cancel()
        activeTranslationJob = viewModelScope.launch {
            val rawOutput = StringBuilder()
            var latestInteractionId = state.activeInteractionId
            var earlySpoken = false

            val request = TranslationRequest(
                apiKey = state.settings.apiKey,
                sourceText = cleanText,
                sourceLanguage = sourceLang,
                targetLanguage = targetLang,
                tone = state.settings.tone,
                showPronunciation = state.settings.showPronunciation,
                keepContext = state.settings.keepContext,
                previousInteractionId = if (state.settings.keepContext) state.activeInteractionId else null,
                modelOption = state.settings.modelOption,
            )

            translationEngine.streamTranslate(request).collect { event ->
                when (event) {
                    is StreamEvent.InteractionCreated -> {
                        latestInteractionId = event.interactionId
                    }

                    is StreamEvent.TextDelta -> {
                        rawOutput.append(event.text)
                        val rawStr = rawOutput.toString()
                        val parsed = GeminiHeliumSseParser.parseTranslationOutput(rawStr)
                        updateTurn(turn.id) { current ->
                            current.copy(
                                translatedText = parsed.translation,
                                pronunciationHint = parsed.pronunciation,
                                isStreaming = true,
                                errorMessage = null,
                            )
                        }
                        // Early-start TTS as soon as line 1 (translated sentence) finishes before PRON line completes
                        if (!earlySpoken &&
                            _uiState.value.settings.autoSpeak &&
                            rawStr.contains('\n') &&
                            parsed.translation.isNotBlank()
                        ) {
                            earlySpoken = true
                            speakTurn(turnId = turn.id, text = parsed.translation, language = targetLang)
                        }
                    }

                    is StreamEvent.Completed -> {
                        if (!event.interactionId.isNullOrBlank()) {
                            latestInteractionId = event.interactionId
                        }
                        val parsed = GeminiHeliumSseParser.parseTranslationOutput(rawOutput.toString())
                        finalizeTurn(
                            turnId = turn.id,
                            translatedText = parsed.translation,
                            pronunciationHint = parsed.pronunciation,
                            targetLang = targetLang,
                            latestInteractionId = latestInteractionId,
                            latencyMs = System.currentTimeMillis() - startedAtMs,
                            alreadySpoken = earlySpoken,
                        )
                    }

                    is StreamEvent.Error -> {
                        updateTurn(turn.id) { current ->
                            current.copy(
                                isStreaming = false,
                                errorMessage = event.message,
                            )
                        }
                        _uiState.update { it.copy(statusBanner = event.message) }
                    }
                }
            }

            val finishedTurn = _uiState.value.turns.firstOrNull { it.id == turn.id }
            if (finishedTurn?.isStreaming == true) {
                val parsed = GeminiHeliumSseParser.parseTranslationOutput(rawOutput.toString())
                finalizeTurn(
                    turnId = turn.id,
                    translatedText = parsed.translation,
                    pronunciationHint = parsed.pronunciation,
                    targetLang = targetLang,
                    latestInteractionId = latestInteractionId,
                    latencyMs = System.currentTimeMillis() - startedAtMs,
                    alreadySpoken = earlySpoken,
                )
            }
        }
    }

    fun selectModelOption(option: com.helium.translate.model.TranslationModelOption) {
        val updated = _uiState.value.settings.copy(modelOption = option)
        _uiState.update {
            it.copy(
                settings = updated,
                activeInteractionId = null,
            )
        }
        viewModelScope.launch {
            settingsStore.saveSettings(updated)
        }
    }

    fun toggleQuickNaturalVoice() {
        val updated = _uiState.value.settings.copy(
            useGeminiNaturalVoice = !_uiState.value.settings.useGeminiNaturalVoice,
        )
        _uiState.update { it.copy(settings = updated) }
        viewModelScope.launch {
            settingsStore.saveSettings(updated)
        }
    }

    private suspend fun finalizeTurn(
        turnId: String,
        translatedText: String,
        pronunciationHint: String?,
        targetLang: SupportedLanguage,
        latestInteractionId: String?,
        latencyMs: Long,
        alreadySpoken: Boolean,
    ) {
        updateTurn(turnId) { current ->
            current.copy(
                translatedText = translatedText,
                pronunciationHint = pronunciationHint,
                isStreaming = false,
                latencyMs = latencyMs,
            )
        }
        if (_uiState.value.settings.keepContext) {
            _uiState.update { it.copy(activeInteractionId = latestInteractionId) }
        }
        val completed = _uiState.value.turns.firstOrNull { it.id == turnId }
        if (completed != null && completed.translatedText.isNotBlank()) {
            archiveStore.upsertHistoryRecord(SavedTranslationRecord.fromTurn(completed))
        }
        if (!alreadySpoken && _uiState.value.settings.autoSpeak && translatedText.isNotBlank()) {
            speakTurn(turnId = turnId, text = translatedText, language = targetLang)
        }
    }

    // --- Gemini Live Direct Voice Translation (`gemini-4-live-translate`) ---

    fun selectLiveTargetLanguage(language: SupportedLanguage) {
        val wasConnected = _uiState.value.liveState.connectionState == LiveConnectionState.CONNECTED ||
            _uiState.value.liveState.connectionState == LiveConnectionState.CONNECTING
        _uiState.update {
            it.copy(liveState = it.liveState.copy(targetLanguage = language))
        }
        if (wasConnected) {
            stopLiveVoiceSession()
            startLiveVoiceSession()
        }
    }

    fun toggleLiveVoiceSession() {
        val state = _uiState.value.liveState.connectionState
        if (state == LiveConnectionState.CONNECTED || state == LiveConnectionState.CONNECTING) {
            stopLiveVoiceSession()
        } else {
            startLiveVoiceSession()
        }
    }

    fun startLiveVoiceSession() {
        val state = _uiState.value
        if (!state.hasApiKey) {
            _uiState.update {
                it.copy(
                    statusBanner = "Gemini API 키가 필요합니다. 오른쪽 상단 설정에서 키를 입력해주세요.",
                    showSettingsSheet = true,
                )
            }
            return
        }

        speechInput.stopListening()
        speechOutput.stop()

        val targetLang = state.liveState.targetLanguage
        _uiState.update {
            it.copy(
                activeListeningSide = null,
                speakingTurnId = null,
                statusBanner = null,
                liveState = it.liveState.copy(
                    connectionState = LiveConnectionState.CONNECTING,
                    inputTranscript = "",
                    outputTranscript = "",
                    inputLevel = 0f,
                    isModelSpeaking = false,
                    statusDetail = "Gemini Live Translate (${targetLang.koreanName}) 연결 중...",
                ),
            )
        }

        val inputBuffer = StringBuilder()
        val outputBuffer = StringBuilder()

        liveTranslateController.startSession(
            config = LiveTranslateConfig(
                apiKey = state.settings.apiKey,
                targetLanguage = targetLang,
                tone = state.settings.tone,
                replicateSpeakerVoice = state.settings.liveReplicateSpeakerVoice,
            ),
            callbacks = object : LiveTranslateCallbacks {
                override fun onConnected() {
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                connectionState = LiveConnectionState.CONNECTED,
                                statusDetail = "연결됨 · 자유롭게 말하면 ${targetLang.flag} ${targetLang.koreanName} 음성으로 바로 통역됩니다.",
                            ),
                        )
                    }
                }

                override fun onInputLevel(level: Float) {
                    _uiState.update {
                        it.copy(liveState = it.liveState.copy(inputLevel = level))
                    }
                }

                override fun onInputTranscript(delta: String) {
                    inputBuffer.append(delta)
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                inputTranscript = inputBuffer.toString().trim(),
                            ),
                        )
                    }
                }

                override fun onOutputTranscript(delta: String) {
                    outputBuffer.append(delta)
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                outputTranscript = outputBuffer.toString().trim(),
                            ),
                        )
                    }
                }

                override fun onModelSpeaking(speaking: Boolean) {
                    _uiState.update {
                        it.copy(liveState = it.liveState.copy(isModelSpeaking = speaking))
                    }
                }

                override fun onTurnComplete() {
                    val src = inputBuffer.toString().trim()
                    val dst = outputBuffer.toString().trim()
                    inputBuffer.setLength(0)
                    outputBuffer.setLength(0)
                    if (dst.isNotEmpty()) {
                        val currentState = _uiState.value
                        val inferredSource = if (currentState.bottomLanguage == targetLang) {
                            currentState.topLanguage
                        } else {
                            currentState.bottomLanguage
                        }
                        val turn = ConversationTurn(
                            speaker = SpeakerSide.BOTTOM,
                            sourceLanguage = inferredSource,
                            targetLanguage = targetLang,
                            sourceText = src.ifEmpty { "(실시간 음성 입력)" },
                            translatedText = dst,
                            isStreaming = false,
                            engineLabel = "Gemini Live",
                        )
                        _uiState.update {
                            it.copy(turns = it.turns + turn)
                        }
                        viewModelScope.launch {
                            archiveStore.upsertHistoryRecord(SavedTranslationRecord.fromTurn(turn))
                        }
                    }
                }

                override fun onGoAway(timeLeft: String?) {
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                statusDetail = "세션 갱신이 필요합니다 (${timeLeft ?: "곧 종료"}). 다시 시작 버튼을 눌러주세요.",
                            ),
                        )
                    }
                }

                override fun onError(message: String) {
                    _uiState.update {
                        it.copy(
                            statusBanner = message,
                            liveState = it.liveState.copy(
                                connectionState = LiveConnectionState.ERROR,
                                inputLevel = 0f,
                                isModelSpeaking = false,
                                statusDetail = message,
                            ),
                        )
                    }
                }

                override fun onDisconnected() {
                    _uiState.update {
                        val nextConn = if (it.liveState.connectionState == LiveConnectionState.ERROR) {
                            LiveConnectionState.ERROR
                        } else {
                            LiveConnectionState.DISCONNECTED
                        }
                        val nextDetail = if (nextConn == LiveConnectionState.ERROR) {
                            it.liveState.statusDetail
                        } else {
                            "통역이 종료되었습니다. 시작 버튼을 눌러 다시 연결하세요."
                        }
                        it.copy(
                            liveState = it.liveState.copy(
                                connectionState = nextConn,
                                inputLevel = 0f,
                                isModelSpeaking = false,
                                statusDetail = nextDetail,
                            ),
                        )
                    }
                }
            },
        )
    }

    fun stopLiveVoiceSession() {
        liveTranslateController.stopSession()
        _uiState.update {
            it.copy(
                liveState = it.liveState.copy(
                    connectionState = LiveConnectionState.DISCONNECTED,
                    inputLevel = 0f,
                    isModelSpeaking = false,
                    statusDetail = "시작 버튼을 누르고 말하면 즉시 상대 언어로 통역해 들려줍니다.",
                ),
            )
        }
    }

    // --- Favorites, Offline Phrasebook & Persistent History ---

    fun toggleFavoriteForTurn(turn: ConversationTurn) {
        if (turn.translatedText.isBlank()) return
        viewModelScope.launch {
            archiveStore.toggleFavorite(
                FavoritePhrase(
                    id = turn.id,
                    sourceIso = turn.sourceLanguage.isoCode,
                    targetIso = turn.targetLanguage.isoCode,
                    sourceText = turn.sourceText,
                    translatedText = turn.translatedText,
                    pronunciationHint = turn.pronunciationHint,
                ),
            )
        }
    }

    fun toggleFavoriteForRecord(record: SavedTranslationRecord) {
        viewModelScope.launch {
            archiveStore.toggleFavorite(
                FavoritePhrase(
                    id = record.id,
                    sourceIso = record.sourceIso,
                    targetIso = record.targetIso,
                    sourceText = record.sourceText,
                    translatedText = record.translatedText,
                    pronunciationHint = record.pronunciationHint,
                ),
            )
        }
    }

    fun deleteFavorite(id: String) {
        viewModelScope.launch {
            archiveStore.deleteFavorite(id)
        }
    }

    fun deleteHistoryRecord(id: String) {
        viewModelScope.launch {
            archiveStore.deleteHistoryRecord(id)
        }
    }

    fun clearAllSavedHistory() {
        viewModelScope.launch {
            archiveStore.clearHistory()
        }
    }

    fun restoreHistoryRecordToConversation(record: SavedTranslationRecord) {
        val turn = record.toTurn()
        _uiState.update { state ->
            val exists = state.turns.any { it.id == turn.id }
            state.copy(
                turns = if (exists) state.turns else state.turns + turn,
                showHistorySheet = false,
                mode = AppMode.CONVERSATION,
            )
        }
    }

    fun insertOfflinePhrase(
        sourceLanguage: SupportedLanguage,
        targetLanguage: SupportedLanguage,
        sourceText: String,
        translatedText: String,
        pronunciationHint: String?,
        speakImmediately: Boolean,
    ) {
        val turn = ConversationTurn(
            speaker = SpeakerSide.BOTTOM,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            sourceText = sourceText,
            translatedText = translatedText,
            pronunciationHint = pronunciationHint,
            isStreaming = false,
            engineLabel = "오프라인 문구",
        )
        _uiState.update {
            it.copy(
                turns = it.turns + turn,
                showPhrasebookSheet = false,
                mode = AppMode.CONVERSATION,
            )
        }
        viewModelScope.launch {
            archiveStore.upsertHistoryRecord(SavedTranslationRecord.fromTurn(turn))
        }
        if (speakImmediately) {
            speakTurn(turn.id, translatedText, targetLanguage)
        }
    }

    fun retryTurn(turnId: String) {
        val turn = _uiState.value.turns.firstOrNull { it.id == turnId } ?: return
        _uiState.update { state ->
            state.copy(turns = state.turns.filterNot { it.id == turnId })
        }
        translateUtterance(speaker = turn.speaker, text = turn.sourceText)
    }

    fun speakTurn(turnId: String, text: String, language: SupportedLanguage) {
        val current = _uiState.value
        if (current.speakingTurnId == turnId) {
            speechOutput.stop()
            _uiState.update { it.copy(speakingTurnId = null) }
            return
        }
        speechOutput.speakWithOptions(
            utteranceId = turnId,
            text = text,
            language = language,
            speechRate = current.settings.speechRate,
            useGeminiNaturalVoice = current.settings.useGeminiNaturalVoice,
            apiKey = current.settings.apiKey,
            voice = current.settings.geminiVoice,
            tone = current.settings.tone,
            onStarted = {
                _uiState.update { it.copy(speakingTurnId = turnId) }
            },
            onFinished = {
                _uiState.update { state ->
                    if (state.speakingTurnId == turnId) state.copy(speakingTurnId = null) else state
                }
            },
            onError = { err ->
                _uiState.update { it.copy(statusBanner = err, speakingTurnId = null) }
            },
        )
    }

    fun previewVoice(
        voice: com.helium.translate.model.GeminiVoicePreset,
        useGeminiNaturalVoice: Boolean,
        apiKey: String,
        speechRate: Float,
        tone: com.helium.translate.model.TranslationTone,
    ) {
        val previewLang = _uiState.value.topLanguage
        val sampleText = when (previewLang) {
            SupportedLanguage.KOREAN -> "안녕하세요! 자연스러운 제미나이 음성으로 통역해 드릴게요."
            SupportedLanguage.ENGLISH -> "Hello! I'll translate your conversation with a natural voice."
            SupportedLanguage.SPANISH -> "¡Hola! Traduciré tu conversación con una voz muy natural."
            SupportedLanguage.JAPANESE -> "こんにちは！自然な声でリアルタイムに通訳します。"
            SupportedLanguage.CHINESE -> "你好！我会用非常自然的声音为你实时翻译。"
        }
        speechOutput.speakWithOptions(
            utteranceId = "voice_preview",
            text = sampleText,
            language = previewLang,
            speechRate = speechRate,
            useGeminiNaturalVoice = useGeminiNaturalVoice,
            apiKey = apiKey,
            voice = voice,
            tone = tone,
            onStarted = { _uiState.update { it.copy(speakingTurnId = "voice_preview") } },
            onFinished = { _uiState.update { it.copy(speakingTurnId = null) } },
            onError = { err -> _uiState.update { it.copy(statusBanner = err, speakingTurnId = null) } },
        )
    }

    fun clearConversation() {
        activeTranslationJob?.cancel()
        speechOutput.stop()
        _uiState.update {
            it.copy(
                turns = emptyList(),
                activeInteractionId = null,
                speakingTurnId = null,
                statusBanner = null,
            )
        }
    }

    fun openSettings() = _uiState.update { it.copy(showSettingsSheet = true) }
    fun dismissSettings() = _uiState.update { it.copy(showSettingsSheet = false) }

    fun openHistory() = _uiState.update { it.copy(showHistorySheet = true) }
    fun dismissHistory() = _uiState.update { it.copy(showHistorySheet = false) }

    fun openPhrasebook() = _uiState.update { it.copy(showPhrasebookSheet = true) }
    fun dismissPhrasebook() = _uiState.update { it.copy(showPhrasebookSheet = false) }

    fun dismissBanner() = _uiState.update { it.copy(statusBanner = null) }

    fun saveSettings(updated: TranslatorSettings) {
        _uiState.update {
            it.copy(
                settings = updated,
                showSettingsSheet = false,
                activeInteractionId = if (updated.keepContext) it.activeInteractionId else null,
                statusBanner = null,
            )
        }
        viewModelScope.launch {
            settingsStore.saveSettings(updated)
        }
    }

    private fun updateTurn(turnId: String, transform: (ConversationTurn) -> ConversationTurn) {
        _uiState.update { state ->
            state.copy(
                turns = state.turns.map { item ->
                    if (item.id == turnId) transform(item) else item
                },
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeTranslationJob?.cancel()
        speechInput.release()
        speechOutput.release()
        liveTranslateController.release()
    }

    private data class CombinedState(
        val settings: TranslatorSettings,
        val bottomLang: SupportedLanguage,
        val topLang: SupportedLanguage,
        val history: List<SavedTranslationRecord>,
        val favorites: List<FavoritePhrase>,
    )

    private data class FavoriteKey(
        val sourceIso: String,
        val targetIso: String,
        val sourceText: String,
        val translatedText: String,
    )

    class Factory(
        private val translationEngine: TranslationEngine,
        private val settingsStore: SettingsStore,
        private val archiveStore: LocalArchiveStore,
        private val speechInput: SpeechInputController,
        private val speechOutput: SpeechOutputController,
        private val liveTranslateController: LiveTranslateController,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TranslatorViewModel(
                translationEngine = translationEngine,
                settingsStore = settingsStore,
                archiveStore = archiveStore,
                speechInput = speechInput,
                speechOutput = speechOutput,
                liveTranslateController = liveTranslateController,
            ) as T
        }
    }
}
