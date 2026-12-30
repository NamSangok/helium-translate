package com.helium.translate.ui

import com.helium.translate.data.LiveTranslateCallbacks
import com.helium.translate.data.LiveTranslateConfig
import com.helium.translate.data.LiveTranslateController
import com.helium.translate.data.LocalArchiveStore
import com.helium.translate.data.SettingsStore
import com.helium.translate.data.StreamEvent
import com.helium.translate.data.TranslationEngine
import com.helium.translate.data.TranslationRequest
import com.helium.translate.model.FavoritePhrase
import com.helium.translate.model.LiveConnectionState
import com.helium.translate.model.SavedTranslationRecord
import com.helium.translate.model.SpeakerSide
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslatorSettings
import com.helium.translate.voice.SpeechInputController
import com.helium.translate.voice.SpeechOutputController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TranslatorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun translatesStreamingTurnChainsInteractionIdSavesHistoryAndAutoSpeaks() = runTest {
        val requests = mutableListOf<TranslationRequest>()
        val fakeEngine = object : TranslationEngine {
            override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = flow {
                requests.add(request)
                emit(StreamEvent.InteractionCreated("int_${requests.size}"))
                emit(StreamEvent.TextDelta("ありがとうございます"))
                emit(StreamEvent.TextDelta("\nPRON: Arigatou gozaimasu"))
                emit(StreamEvent.Completed("int_${requests.size}", 20))
            }
        }
        val fakeSettings = FakeSettingsStore(
            initialSettings = TranslatorSettings(apiKey = "valid-key", autoSpeak = true),
            initialBottom = SupportedLanguage.KOREAN,
            initialTop = SupportedLanguage.JAPANESE,
        )
        val fakeArchive = FakeArchiveStore()
        val spokenTexts = mutableListOf<Pair<String, SupportedLanguage>>()
        val fakeTts = object : SpeechOutputController {
            override fun speak(
                utteranceId: String,
                text: String,
                language: SupportedLanguage,
                speechRate: Float,
                onStarted: () -> Unit,
                onFinished: () -> Unit,
                onError: (String) -> Unit,
            ) {
                spokenTexts.add(text to language)
                onStarted()
                onFinished()
            }

            override fun stop() = Unit
            override fun release() = Unit
        }

        val viewModel = TranslatorViewModel(
            translationEngine = fakeEngine,
            settingsStore = fakeSettings,
            archiveStore = fakeArchive,
            speechInput = FakeSpeechInput(),
            speechOutput = fakeTts,
            liveTranslateController = FakeLiveTranslateController(),
        )
        advanceUntilIdle()

        viewModel.translateUtterance(SpeakerSide.BOTTOM, "감사합니다")
        advanceUntilIdle()

        val stateAfterFirst = viewModel.uiState.value
        assertEquals(1, stateAfterFirst.turns.size)
        assertEquals(1, stateAfterFirst.savedHistory.size)
        val turn = stateAfterFirst.turns.first()
        assertEquals("ありがとうございます", turn.translatedText)
        assertEquals("Arigatou gozaimasu", turn.pronunciationHint)
        assertFalse(turn.isStreaming)
        assertEquals("int_1", stateAfterFirst.activeInteractionId)
        assertEquals(listOf("ありがとうございます" to SupportedLanguage.JAPANESE), spokenTexts)

        // Toggle favorite on the completed turn
        viewModel.toggleFavoriteForTurn(turn)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.favorites.size)
        assertTrue(viewModel.uiState.value.turns.first().isFavorite)

        // Second turn should chain previousInteractionId = "int_1"
        viewModel.translateUtterance(SpeakerSide.TOP, "どういたしまして")
        advanceUntilIdle()
        assertEquals("int_1", requests[1].previousInteractionId)
        assertEquals(SupportedLanguage.JAPANESE, requests[1].sourceLanguage)
        assertEquals(SupportedLanguage.KOREAN, requests[1].targetLanguage)
    }

    @Test
    fun liveVoiceSessionConnectsStreamsSubtitlesAndArchivesCompletedTurn() = runTest {
        val fakeLive = FakeLiveTranslateController()
        val fakeArchive = FakeArchiveStore()
        val viewModel = TranslatorViewModel(
            translationEngine = object : TranslationEngine {
                override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = flow {}
            },
            settingsStore = FakeSettingsStore(
                initialSettings = TranslatorSettings(apiKey = "live-key"),
                initialBottom = SupportedLanguage.KOREAN,
                initialTop = SupportedLanguage.SPANISH,
            ),
            archiveStore = fakeArchive,
            speechInput = FakeSpeechInput(),
            speechOutput = NoOpSpeechOutput(),
            liveTranslateController = fakeLive,
        )
        advanceUntilIdle()

        viewModel.toggleLiveVoiceSession()
        advanceUntilIdle()

        assertEquals(LiveConnectionState.CONNECTED, viewModel.uiState.value.liveState.connectionState)
        assertEquals(SupportedLanguage.SPANISH, fakeLive.lastConfig?.targetLanguage)

        fakeLive.emitTurn("오늘 날씨 좋네요", "Hace buen tiempo hoy.")
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.turns.size)
        assertEquals("Gemini Live", viewModel.uiState.value.turns.first().engineLabel)
        assertEquals("Hace buen tiempo hoy.", viewModel.uiState.value.savedHistory.first().translatedText)

        viewModel.stopLiveVoiceSession()
        advanceUntilIdle()
        assertEquals(LiveConnectionState.DISCONNECTED, viewModel.uiState.value.liveState.connectionState)
    }

    @Test
    fun swapLanguagesExchangesBottomAndTopAndResetsContext() = runTest {
        val fakeSettings = FakeSettingsStore(
            initialSettings = TranslatorSettings(apiKey = "k"),
            initialBottom = SupportedLanguage.ENGLISH,
            initialTop = SupportedLanguage.CHINESE,
        )
        val viewModel = TranslatorViewModel(
            translationEngine = object : TranslationEngine {
                override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = flow {}
            },
            settingsStore = fakeSettings,
            archiveStore = FakeArchiveStore(),
            speechInput = FakeSpeechInput(),
            speechOutput = NoOpSpeechOutput(),
            liveTranslateController = FakeLiveTranslateController(),
        )
        advanceUntilIdle()

        viewModel.swapLanguages()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(SupportedLanguage.CHINESE, state.bottomLanguage)
        assertEquals(SupportedLanguage.ENGLISH, state.topLanguage)
        assertNull(state.activeInteractionId)
    }

    @Test
    fun missingApiKeyOpensSettingsSheetWithBanner() = runTest {
        val fakeSettings = FakeSettingsStore(
            initialSettings = TranslatorSettings(apiKey = ""),
            initialBottom = SupportedLanguage.KOREAN,
            initialTop = SupportedLanguage.SPANISH,
        )
        val viewModel = TranslatorViewModel(
            translationEngine = object : TranslationEngine {
                override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = flow {}
            },
            settingsStore = fakeSettings,
            archiveStore = FakeArchiveStore(),
            speechInput = FakeSpeechInput(),
            speechOutput = NoOpSpeechOutput(),
            liveTranslateController = FakeLiveTranslateController(),
        )
        advanceUntilIdle()

        viewModel.translateUtterance(SpeakerSide.BOTTOM, "안녕하세요")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showSettingsSheet)
        assertTrue(viewModel.uiState.value.turns.isEmpty())
    }

    private class FakeSettingsStore(
        initialSettings: TranslatorSettings,
        initialBottom: SupportedLanguage,
        initialTop: SupportedLanguage,
    ) : SettingsStore {
        override val settingsFlow = MutableStateFlow(initialSettings)
        override val bottomLanguageFlow = MutableStateFlow(initialBottom)
        override val topLanguageFlow = MutableStateFlow(initialTop)

        override suspend fun saveSettings(settings: TranslatorSettings) {
            settingsFlow.value = settings
        }

        override suspend fun saveLanguages(bottom: SupportedLanguage, top: SupportedLanguage) {
            bottomLanguageFlow.value = bottom
            topLanguageFlow.value = top
        }
    }

    private class FakeArchiveStore : LocalArchiveStore {
        override val historyFlow = MutableStateFlow<List<SavedTranslationRecord>>(emptyList())
        override val favoritesFlow = MutableStateFlow<List<FavoritePhrase>>(emptyList())

        override suspend fun upsertHistoryRecord(record: SavedTranslationRecord) {
            historyFlow.value = listOf(record) + historyFlow.value.filterNot { it.id == record.id }
        }

        override suspend fun deleteHistoryRecord(id: String) {
            historyFlow.value = historyFlow.value.filterNot { it.id == id }
        }

        override suspend fun clearHistory() {
            historyFlow.value = emptyList()
        }

        override suspend fun toggleFavorite(phrase: FavoritePhrase): Boolean {
            val exists = favoritesFlow.value.any {
                it.sourceIso == phrase.sourceIso &&
                    it.targetIso == phrase.targetIso &&
                    it.sourceText == phrase.sourceText &&
                    it.translatedText == phrase.translatedText
            }
            return if (exists) {
                favoritesFlow.value = favoritesFlow.value.filterNot {
                    it.sourceIso == phrase.sourceIso &&
                        it.targetIso == phrase.targetIso &&
                        it.sourceText == phrase.sourceText &&
                        it.translatedText == phrase.translatedText
                }
                false
            } else {
                favoritesFlow.value = listOf(phrase) + favoritesFlow.value
                true
            }
        }

        override suspend fun deleteFavorite(id: String) {
            favoritesFlow.value = favoritesFlow.value.filterNot { it.id == id }
        }
    }

    private class FakeLiveTranslateController : LiveTranslateController {
        var lastConfig: LiveTranslateConfig? = null
        private var activeCallbacks: LiveTranslateCallbacks? = null

        override fun startSession(config: LiveTranslateConfig, callbacks: LiveTranslateCallbacks) {
            lastConfig = config
            activeCallbacks = callbacks
            callbacks.onConnected()
        }

        fun emitTurn(input: String, output: String) {
            activeCallbacks?.onInputTranscript(input)
            activeCallbacks?.onOutputTranscript(output)
            activeCallbacks?.onTurnComplete()
        }

        override fun stopSession() {
            activeCallbacks?.onDisconnected()
            activeCallbacks = null
        }

        override fun release() {
            activeCallbacks = null
        }
    }

    private class FakeSpeechInput : SpeechInputController {
        override val isAvailable: Boolean = true
        override fun startListening(
            language: SupportedLanguage,
            onPartial: (String) -> Unit,
            onFinal: (String) -> Unit,
            onRmsChanged: (Float) -> Unit,
            onError: (String) -> Unit,
            onStopped: () -> Unit,
        ) = Unit

        override fun stopListening() = Unit
        override fun release() = Unit
    }

    private class NoOpSpeechOutput : SpeechOutputController {
        override fun speak(
            utteranceId: String,
            text: String,
            language: SupportedLanguage,
            speechRate: Float,
            onStarted: () -> Unit,
            onFinished: () -> Unit,
            onError: (String) -> Unit,
        ) = Unit

        override fun stop() = Unit
        override fun release() = Unit
    }
}
