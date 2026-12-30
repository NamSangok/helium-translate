package com.helium.translate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.helium.translate.data.GeminiHeliumClient
import com.helium.translate.data.GeminiLiveTranslateClient
import com.helium.translate.data.GeminiTtsClient
import com.helium.translate.data.LocalStorageRepository
import com.helium.translate.data.SettingsRepository
import com.helium.translate.ui.TranslatorScreen
import com.helium.translate.ui.TranslatorViewModel
import com.helium.translate.ui.theme.HeliumTranslateTheme
import com.helium.translate.voice.HybridSpeechOutputManager
import com.helium.translate.voice.LivePcmAudioEngine
import com.helium.translate.voice.SpeechRecognitionManager
import com.helium.translate.voice.TextToSpeechManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContext = applicationContext
        val sharedHttpClient = GeminiHeliumClient.defaultHttpClient()
        val viewModelFactory = TranslatorViewModel.Factory(
            translationEngine = GeminiHeliumClient(httpClient = sharedHttpClient),
            settingsStore = SettingsRepository(appContext),
            archiveStore = LocalStorageRepository(appContext.filesDir),
            speechInput = SpeechRecognitionManager(appContext),
            speechOutput = HybridSpeechOutputManager(
                deviceTts = TextToSpeechManager(appContext),
                neuralTtsEngine = GeminiTtsClient(httpClient = sharedHttpClient),
            ),
            liveTranslateController = GeminiLiveTranslateClient(LivePcmAudioEngine()),
        )

        setContent {
            HeliumTranslateTheme {
                val vm: TranslatorViewModel = viewModel(factory = viewModelFactory)
                TranslatorScreen(viewModel = vm)
            }
        }
    }
}
