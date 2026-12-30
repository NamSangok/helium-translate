package com.helium.translate.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone

interface SpeechOutputController {
    fun speak(
        utteranceId: String,
        text: String,
        language: SupportedLanguage,
        speechRate: Float,
        onStarted: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    )

    fun speakWithOptions(
        utteranceId: String,
        text: String,
        language: SupportedLanguage,
        speechRate: Float,
        useGeminiNaturalVoice: Boolean,
        apiKey: String,
        voice: GeminiVoicePreset,
        tone: TranslationTone,
        onStarted: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        speak(utteranceId, text, language, speechRate, onStarted, onFinished, onError)
    }

    fun stop()
    fun release()
}

class TextToSpeechManager(context: Context) : SpeechOutputController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var pendingSpeak: (() -> Unit)? = null

    private var activeOnStart: (() -> Unit)? = null
    private var activeOnFinish: (() -> Unit)? = null
    private var activeOnError: ((String) -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            isReady = (status == TextToSpeech.SUCCESS)
            if (isReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { activeOnStart?.invoke() }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { activeOnFinish?.invoke() }
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            activeOnError?.invoke("음성 출력 중 오류가 발생했습니다.")
                            activeOnFinish?.invoke()
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            activeOnError?.invoke("음성 출력 오류 (코드 $errorCode)")
                            activeOnFinish?.invoke()
                        }
                    }
                })
                pendingSpeak?.invoke()
                pendingSpeak = null
            }
        }
    }

    override fun speak(
        utteranceId: String,
        text: String,
        language: SupportedLanguage,
        speechRate: Float,
        onStarted: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onFinished()
            return
        }

        val action: () -> Unit = {
            val engine = tts
            if (engine == null || !isReady) {
                onError("TTS 엔진을 초기화하지 못했습니다.")
                onFinished()
            } else {
                activeOnStart = onStarted
                activeOnFinish = onFinished
                activeOnError = onError

                val langResult = engine.setLanguage(language.locale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                    langResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    onError("${language.koreanName} TTS 음성 데이터가 기기에 설치되어 있지 않습니다.")
                    onFinished()
                } else {
                    engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
                    engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
            }
        }

        if (isReady) {
            action()
        } else {
            pendingSpeak = action
        }
    }

    override fun stop() {
        runCatching { tts?.stop() }
        activeOnFinish?.invoke()
    }

    override fun release() {
        pendingSpeak = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }
}
