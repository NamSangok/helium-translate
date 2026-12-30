package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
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
import java.util.concurrent.TimeUnit

data class TranslationRequest(
    val apiKey: String,
    val sourceText: String,
    val sourceLanguage: SupportedLanguage,
    val targetLanguage: SupportedLanguage,
    val tone: TranslationTone,
    val showPronunciation: Boolean,
    val keepContext: Boolean,
    val previousInteractionId: String?,
)

interface TranslationEngine {
    fun streamTranslate(request: TranslationRequest): Flow<StreamEvent>
}

class GeminiHeliumClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val model: String = MODEL_GEMINI_HELIUM,
) : TranslationEngine {

    private val json = Json { ignoreUnknownKeys = true }

    override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = callbackFlow {
        val trimmedKey = request.apiKey.trim()
        if (trimmedKey.isEmpty()) {
            trySend(StreamEvent.Error("설정에서 Gemini API 키를 입력해주세요."))
            close()
            return@callbackFlow
        }

        val payload = buildRequestPayload(request)
        val bodyJson = json.encodeToString(JsonObject.serializer(), payload)

        val httpRequest = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/interactions")
            .header("x-goog-api-key", trimmedKey)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpRequest)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    trySend(StreamEvent.Error("네트워크 오류: ${e.localizedMessage ?: "연결 실패"}"))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        val rawError = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                        val friendly = parseHttpError(res.code, rawError)
                        trySend(StreamEvent.Error(friendly))
                        close()
                        return
                    }

                    val body = res.body
                    if (body == null) {
                        trySend(StreamEvent.Error("빈 응답을 받았습니다."))
                        close()
                        return
                    }

                    try {
                        val reader = BufferedReader(body.charStream())
                        var currentEventName: String? = null
                        val dataBuilder = StringBuilder()

                        fun flushEvent() {
                            if (dataBuilder.isNotEmpty()) {
                                val events = GeminiHeliumSseParser.parseDataPayload(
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
                            trySend(StreamEvent.Error("스트림 읽기 오류: ${e.localizedMessage ?: "연결 끊김"}"))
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

    internal fun buildRequestPayload(request: TranslationRequest): JsonObject {
        val includePronunciation =
            request.showPronunciation && request.targetLanguage.supportsPronunciationHint
        val systemInstruction = buildSystemInstruction(
            sourceLanguage = request.sourceLanguage,
            targetLanguage = request.targetLanguage,
            tone = request.tone,
            includePronunciation = includePronunciation,
        )

        val userPrompt =
            "[${request.sourceLanguage.englishName} -> ${request.targetLanguage.englishName}] ${request.sourceText.trim()}"

        return buildJsonObject {
            put("model", JsonPrimitive(model))
            put("input", JsonPrimitive(userPrompt))
            put("system_instruction", JsonPrimitive(systemInstruction))
            put("stream", JsonPrimitive(true))
            put("store", JsonPrimitive(request.keepContext))
            if (request.keepContext && !request.previousInteractionId.isNullOrBlank()) {
                put("previous_interaction_id", JsonPrimitive(request.previousInteractionId))
            }
            put(
                "generation_config",
                buildJsonObject {
                    put("thinking_level", JsonPrimitive("low"))
                    put("max_output_tokens", JsonPrimitive(1024))
                },
            )
        }
    }

    internal fun buildSystemInstruction(
        sourceLanguage: SupportedLanguage,
        targetLanguage: SupportedLanguage,
        tone: TranslationTone,
        includePronunciation: Boolean,
    ): String {
        val pronunciationRule = if (includePronunciation) {
            val guideType = when (targetLanguage) {
                SupportedLanguage.JAPANESE -> "hiragana reading + romaji"
                SupportedLanguage.CHINESE -> "pinyin with tone marks"
                SupportedLanguage.KOREAN -> "natural romanization"
                else -> "pronunciation guide"
            }
            "Then on a second line, output ONLY `PRON: <$guideType>`."
        } else {
            "Do NOT output pronunciation guides, notes, explanations, quotes, or markdown."
        }

        return buildString {
            appendLine("You are a real-time spoken conversation interpreter powered by Gemini Helium.")
            appendLine(
                "Translate the user's utterance from ${sourceLanguage.englishName} (${sourceLanguage.nativeName}) " +
                    "into ${targetLanguage.englishName} (${targetLanguage.nativeName}).",
            )
            appendLine(tone.promptInstruction)
            appendLine("Preserve the speaker's intent, emotion, and conversational context across turns.")
            appendLine("Output ONLY the translated sentence on the first line (no prefixes, no brackets, no quotes).")
            append(pronunciationRule)
        }
    }

    private fun parseHttpError(code: Int, rawBody: String): String {
        val apiMessage = runCatching {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()

        return when (code) {
            400 -> "요청 오류 (400): ${apiMessage ?: "입력 형식을 확인해주세요."}"
            401, 403 -> "API 키 인증 실패 ($code): Gemini API 키를 확인해주세요."
            402 -> "선불 크레딧이 소진되었습니다 (402). AI Studio(aistudio.google.com/billing)에서 크레딧을 충전하거나 무료 티어 API 키를 사용해주세요."
            404 -> "모델 또는 엔드포인트를 찾을 수 없습니다 (404): ${apiMessage ?: model}"
            429 -> "요청 한도 초과 (429): 잠시 후 다시 시도해주세요."
            else -> "서버 오류 ($code): ${apiMessage ?: "잠시 후 다시 시도해주세요."}"
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val MODEL_GEMINI_HELIUM = "gemini-helium"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
