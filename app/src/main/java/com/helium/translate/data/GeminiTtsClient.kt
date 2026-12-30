package com.helium.translate.data

import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

data class GeminiTtsRequest(
    val apiKey: String,
    val text: String,
    val voice: GeminiVoicePreset,
    val tone: TranslationTone,
)

sealed interface TtsStreamEvent {
    data class AudioChunk(val pcm24kBytes: ByteArray) : TtsStreamEvent
    data object Completed : TtsStreamEvent
    data class Error(val message: String) : TtsStreamEvent
}

interface NeuralTtsEngine {
    fun streamSpeech(request: GeminiTtsRequest): Flow<TtsStreamEvent>
}

class GeminiTtsClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val model: String = MODEL_GEMINI_TTS,
) : NeuralTtsEngine {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override fun streamSpeech(request: GeminiTtsRequest): Flow<TtsStreamEvent> = callbackFlow {
        val trimmedKey = request.apiKey.trim()
        val cleanText = request.text.trim()
        if (trimmedKey.isEmpty() || cleanText.isEmpty()) {
            trySend(TtsStreamEvent.Error("Gemini TTS 요청 값이 비어 있습니다."))
            close()
            return@callbackFlow
        }

        val payload = buildRequestPayload(request)
        val bodyJson = json.encodeToString(JsonObject.serializer(), payload)

        val httpRequest = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1beta/interactions")
            .header("x-goog-api-key", trimmedKey)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpRequest)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    trySend(TtsStreamEvent.Error("AI 음성 네트워크 오류: ${e.localizedMessage ?: "연결 실패"}"))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        trySend(TtsStreamEvent.Error("AI 음성 응답 오류 (${res.code})"))
                        close()
                        return
                    }

                    val body = res.body
                    if (body == null) {
                        trySend(TtsStreamEvent.Error("AI 음성 응답이 비어 있습니다."))
                        close()
                        return
                    }

                    try {
                        val reader = BufferedReader(body.charStream())
                        var currentEventName: String? = null
                        val dataBuilder = StringBuilder()

                        fun flushEvent() {
                            if (dataBuilder.isNotEmpty()) {
                                val events = parseSseData(
                                    data = dataBuilder.toString(),
                                    eventNameHint = currentEventName,
                                )
                                for (evt in events) {
                                    trySend(evt)
                                }
                                dataBuilder.setLength(0)
                            }
                            currentEventName = null
                        }

                        var line: String? = reader.readLine()
                        while (line != null && !call.isCanceled()) {
                            when {
                                line.isEmpty() -> flushEvent()
                                line.startsWith("event:") -> {
                                    currentEventName = line.removePrefix("event:").trim()
                                }
                                line.startsWith("data:") -> {
                                    if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
                                    dataBuilder.append(line.removePrefix("data:").trimStart())
                                }
                            }
                            line = reader.readLine()
                        }
                        flushEvent()
                    } catch (e: IOException) {
                        if (!call.isCanceled()) {
                            trySend(TtsStreamEvent.Error("AI 음성 스트림 오류: ${e.localizedMessage ?: "연결 끊김"}"))
                        }
                    } finally {
                        close()
                    }
                }
            }
        })

        awaitClose {
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildRequestPayload(request: GeminiTtsRequest): JsonObject {
        return buildJsonObject {
            put("model", JsonPrimitive(model))
            put(
                "input",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", JsonPrimitive("user_input"))
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", JsonPrimitive("text"))
                                            put("text", JsonPrimitive(request.text.trim()))
                                            put(
                                                "annotations",
                                                buildJsonArray {
                                                    add(
                                                        buildJsonObject {
                                                            put("type", JsonPrimitive("speech_metadata"))
                                                            put("style", JsonPrimitive(request.tone.ttsStylePrompt))
                                                        },
                                                    )
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
            put(
                "response_format",
                buildJsonObject {
                    put("type", JsonPrimitive("audio"))
                    put("mime_type", JsonPrimitive("audio/l16"))
                    put("sample_rate", JsonPrimitive(OUTPUT_SAMPLE_RATE_HZ))
                },
            )
            put(
                "generation_config",
                buildJsonObject {
                    put(
                        "speech_config",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("voice", JsonPrimitive(request.voice.voiceId))
                                },
                            )
                        },
                    )
                },
            )
            put("store", JsonPrimitive(false))
            put("stream", JsonPrimitive(true))
        }
    }

    internal fun parseSseData(data: String, eventNameHint: String? = null): List<TtsStreamEvent> {
        val trimmed = data.trim()
        if (trimmed.isEmpty() || trimmed == "[DONE]") return emptyList()
        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return emptyList()

        val eventType = root["event_type"]?.jsonPrimitive?.contentOrNull
            ?: eventNameHint
            ?: return emptyList()

        return when (eventType) {
            "step.start" -> {
                val step = root["step"]?.jsonObject ?: return emptyList()
                if (step["type"]?.jsonPrimitive?.contentOrNull != "model_output") return emptyList()
                val content = step["content"] as? JsonArray ?: return emptyList()
                val out = mutableListOf<TtsStreamEvent>()
                for (item in content) {
                    val obj = item as? JsonObject ?: continue
                    if (obj["type"]?.jsonPrimitive?.contentOrNull == "audio") {
                        val b64 = obj["data"]?.jsonPrimitive?.contentOrNull ?: continue
                        val bytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: continue
                        if (!GeminiLiveTranslateProtocol.isTinyZeroChunk(bytes)) {
                            out.add(TtsStreamEvent.AudioChunk(bytes))
                        }
                    }
                }
                out
            }

            "step.delta" -> {
                val delta = root["delta"]?.jsonObject ?: return emptyList()
                if (delta["type"]?.jsonPrimitive?.contentOrNull != "audio") return emptyList()
                val b64 = delta["data"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
                val bytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: return emptyList()
                if (GeminiLiveTranslateProtocol.isTinyZeroChunk(bytes)) {
                    emptyList()
                } else {
                    listOf(TtsStreamEvent.AudioChunk(bytes))
                }
            }

            "interaction.completed" -> listOf(TtsStreamEvent.Completed)

            "error", "interaction.failed" -> {
                val msg = root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: "AI 음성 생성 중 오류가 발생했습니다."
                listOf(TtsStreamEvent.Error(msg))
            }

            else -> emptyList()
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val MODEL_GEMINI_TTS = "gemini-3.8-flash-lite-tts"
        const val OUTPUT_SAMPLE_RATE_HZ = 24_000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
