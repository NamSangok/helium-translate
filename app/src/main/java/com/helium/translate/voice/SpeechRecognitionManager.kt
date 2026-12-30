package com.helium.translate.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.helium.translate.model.SupportedLanguage

interface SpeechInputController {
    val isAvailable: Boolean
    fun startListening(
        language: SupportedLanguage,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onRmsChanged: (Float) -> Unit,
        onError: (String) -> Unit,
        onStopped: () -> Unit,
    )

    fun stopListening()
    fun release()
}

class SpeechRecognitionManager(
    private val context: Context,
) : SpeechInputController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun startListening(
        language: SupportedLanguage,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onRmsChanged: (Float) -> Unit,
        onError: (String) -> Unit,
        onStopped: () -> Unit,
    ) {
        mainHandler.post {
            if (!isAvailable) {
                onError("이 기기에서 음성 인식을 사용할 수 없습니다. 텍스트 입력을 이용해주세요.")
                onStopped()
                return@post
            }

            destroyInternal()

            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr

            var deliveredFinal = false

            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    // Normalize typical SpeechRecognizer rmsdB range (-2..10) into 0f..1f
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    onRmsChanged(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    onRmsChanged(0f)
                }

                override fun onError(error: Int) {
                    if (deliveredFinal) return
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "오디오 녹음 오류가 발생했습니다."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요합니다."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "음성 인식 네트워크 연결을 확인해주세요."
                        SpeechRecognizer.ERROR_NO_MATCH -> "음성을 인식하지 못했습니다. 다시 말씀해주세요."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식기가 바쁩니다. 잠시 후 다시 시도해주세요."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "음성이 감지되지 않았습니다."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            "${language.koreanName} 음성 인식 팩이 기기에 설치되어 있지 않습니다."
                        else -> "음성 인식 중 오류가 발생했습니다 (코드 $error)."
                    }
                    onError(message)
                    onStopped()
                }

                override fun onResults(results: Bundle?) {
                    deliveredFinal = true
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (text.isNotEmpty()) {
                        onFinal(text)
                    } else {
                        onError("음성을 인식하지 못했습니다. 다시 말씀해주세요.")
                    }
                    onStopped()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartial(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47Tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47Tag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
            }

            try {
                sr.startListening(intent)
            } catch (e: Exception) {
                onError("음성 인식을 시작할 수 없습니다: ${e.localizedMessage ?: "알 수 없는 오류"}")
                onStopped()
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
        }
    }

    override fun release() {
        mainHandler.post {
            destroyInternal()
        }
    }

    private fun destroyInternal() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }
}
