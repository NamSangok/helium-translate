package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import com.helium.translate.voice.LiveAudioBridge
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class LiveTranslateConfig(
    val apiKey: String,
    val targetLanguage: SupportedLanguage,
    val tone: TranslationTone,
    val replicateSpeakerVoice: Boolean,
)

interface LiveTranslateCallbacks {
    fun onConnected()
    fun onInputLevel(level: Float)
    fun onInputTranscript(delta: String)
    fun onOutputTranscript(delta: String)
    fun onModelSpeaking(speaking: Boolean)
    fun onTurnComplete()
    fun onGoAway(timeLeft: String?)
    fun onError(message: String)
    fun onDisconnected()
}

interface LiveTranslateController {
    fun startSession(config: LiveTranslateConfig, callbacks: LiveTranslateCallbacks)
    fun stopSession()
    fun release()
}

class GeminiLiveTranslateClient(
    private val audioBridge: LiveAudioBridge,
    private val httpClient: OkHttpClient = defaultWebSocketClient(),
    private val wsHost: String = "wss://generativelanguage.googleapis.com",
) : LiveTranslateController {

    private var webSocket: WebSocket? = null
    private val isActive = AtomicBoolean(false)
    private val setupDone = AtomicBoolean(false)

    override fun startSession(config: LiveTranslateConfig, callbacks: LiveTranslateCallbacks) {
        stopSession()

        val key = config.apiKey.trim()
        if (key.isEmpty()) {
            callbacks.onError("설정에서 Gemini API 키를 입력해주세요.")
            callbacks.onDisconnected()
            return
        }

        isActive.set(true)
        setupDone.set(false)

        val request = Request.Builder()
            .url(GeminiLiveTranslateProtocol.buildWebSocketUrl(apiKey = key, host = wsHost))
            .build()

        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val setupJson = GeminiLiveTranslateProtocol.buildSetupMessage(
                        targetLanguage = config.targetLanguage,
                        tone = config.tone,
                        replicateSpeakerVoice = config.replicateSpeakerVoice,
                    )
                    webSocket.send(setupJson)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleServerPayload(webSocket, text, callbacks)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    handleServerPayload(webSocket, bytes.utf8(), callbacks)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    val wasActive = isActive.getAndSet(false)
                    setupDone.set(false)
                    audioBridge.stopCapture()
                    callbacks.onModelSpeaking(false)
                    if (wasActive && code != 1000) {
                        val detail = reason.ifBlank { "코드 $code" }
                        callbacks.onError("Live 연결이 종료되었습니다 ($detail).")
                    }
                    callbacks.onDisconnected()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val wasActive = isActive.getAndSet(false)
                    setupDone.set(false)
                    audioBridge.stopCapture()
                    callbacks.onModelSpeaking(false)
                    if (wasActive) {
                        val httpCode = response?.code
                        val message = when (httpCode) {
                            401, 403 -> "API 키 인증 실패 ($httpCode): Gemini API 키를 확인해주세요."
                            402 -> "선불 크레딧이 소진되었습니다 (402). AI Studio(aistudio.google.com/billing)에서 크레딧을 충전하거나 무료 티어 키를 사용해주세요."
                            404 -> "Gemini Live Translate 모델을 찾을 수 없습니다 (404)."
                            else -> "Live 연결 오류: ${t.localizedMessage ?: "네트워크 연결 실패"}"
                        }
                        callbacks.onError(message)
                    }
                    callbacks.onDisconnected()
                }
            },
        )
    }

    override fun stopSession() {
        val wasActive = isActive.getAndSet(false)
        setupDone.set(false)
        audioBridge.stopCapture()
        audioBridge.flushPlayback()
        val ws = webSocket
        webSocket = null
        if (ws != null) {
            if (wasActive) {
                runCatching { ws.send(GeminiLiveTranslateProtocol.buildAudioStreamEndMessage()) }
            }
            runCatching { ws.close(1000, "Client stopped session") }
        }
    }

    override fun release() {
        stopSession()
        audioBridge.release()
    }

    private fun handleServerPayload(
        ws: WebSocket,
        payload: String,
        callbacks: LiveTranslateCallbacks,
    ) {
        val events = GeminiLiveTranslateProtocol.parseServerMessage(payload)
        for (event in events) {
            when (event) {
                is LiveTranslateEvent.SetupComplete -> {
                    if (setupDone.compareAndSet(false, true) && isActive.get()) {
                        callbacks.onConnected()
                        audioBridge.startCapture(
                            onChunk = { pcmBytes, level ->
                                callbacks.onInputLevel(level)
                                if (isActive.get()) {
                                    ws.send(GeminiLiveTranslateProtocol.buildAudioChunkMessage(pcmBytes))
                                }
                            },
                            onError = { errMsg ->
                                callbacks.onError(errMsg)
                                stopSession()
                            },
                        )
                    }
                }

                is LiveTranslateEvent.AudioChunk -> {
                    callbacks.onModelSpeaking(true)
                    audioBridge.playPcm24k(event.pcm24kBytes)
                }

                is LiveTranslateEvent.InputTranscription -> {
                    callbacks.onInputTranscript(event.text)
                }

                is LiveTranslateEvent.OutputTranscription -> {
                    callbacks.onOutputTranscript(event.text)
                }

                is LiveTranslateEvent.Interrupted -> {
                    callbacks.onModelSpeaking(false)
                    audioBridge.flushPlayback()
                }

                is LiveTranslateEvent.TurnComplete -> {
                    callbacks.onModelSpeaking(false)
                    callbacks.onTurnComplete()
                }

                is LiveTranslateEvent.GoAway -> {
                    callbacks.onGoAway(event.timeLeft)
                }

                is LiveTranslateEvent.Error -> {
                    callbacks.onError(event.message)
                }
            }
        }
    }

    companion object {
        fun defaultWebSocketClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Required for long-lived WebSockets
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}
