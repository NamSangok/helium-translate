package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationModelOption
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
    val modelOption: TranslationModelOption = TranslationModelOption.HELIUM,
)

interface TranslationEngine {
    fun streamTranslate(request: TranslationRequest): Flow<StreamEvent>
}

class GeminiHeliumClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val overrideModel: String? = null,
) : TranslationEngine {

    private val json = Json { ignoreUnknownKeys = true }

    override fun streamTranslate(request: TranslationRequest): Flow<StreamEvent> = flow {
        val trimmedKey = request.apiKey.trim()
        if (trimmedKey.isEmpty()) {
            emit(StreamEvent.Error("설정에서 Gemini API 키를 입력해주세요."))
            return@flow
        }

        // Build ordered attempt plan: primary model, then instant fallback on 503/429 high demand
        val attempts = buildAttemptPlan(request.modelOption)

        var lastError: String? = null
        for ((index, attempt) in attempts.withIndex()) {
            if (!currentCoroutineContext().isActive) return@flow

            val outcome = executeStreamingAttempt(
                apiKey = trimmedKey,
                request = request,
                modelId = attempt.modelId,
                thinkingLevel = attempt.thinkingLevel,
                // Do not pass previous_interaction_id across a different fallback model
                allowPreviousInteraction = (index == 0),
                emitEvent = { evt -> emit(evt) },
            )

            when (outcome) {
                is AttemptOutcome.Succeeded -> return@flow
                is AttemptOutcome.RetryableOverload -> {
                    lastError = outcome.message
                    if (index < attempts.lastIndex) {
                        delay(RETRY_DELAY_MS)
                        continue
                    }
                }
                is AttemptOutcome.FatalError -> {
                    emit(StreamEvent.Error(outcome.message))
                    return@flow
                }
            }
        }

        emit(StreamEvent.Error(lastError ?: "서버 혼잡으로 번역을 완료하지 못했습니다. 잠시 후 다시 시도해주세요."))
    }.flowOn(Dispatchers.IO)

    private suspend fun executeStreamingAttempt(
        apiKey: String,
        request: TranslationRequest,
        modelId: String,
        thinkingLevel: String,
        allowPreviousInteraction: Boolean,
        emitEvent: suspend (StreamEvent) -> Unit,
    ): AttemptOutcome {
        val payload = buildRequestPayload(
            request = request,
            modelId = modelId,
            thinkingLevel = thinkingLevel,
            allowPreviousInteraction = allowPreviousInteraction,
        )
        val bodyJson = json.encodeToString(JsonObject.serializer(), payload)

        val httpRequest = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/interactions")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(httpRequest)
        return try {
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    val rawError = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                    val friendly = parseHttpError(res.code, rawError, modelId)
                    return if (res.code == 503 || res.code == 429) {
                        AttemptOutcome.RetryableOverload(friendly)
                    } else {
                        AttemptOutcome.FatalError(friendly)
                    }
                }

                val body = res.body ?: return AttemptOutcome.FatalError("빈 응답을 받았습니다.")
                val reader = BufferedReader(body.charStream())
                var currentEventName: String? = null
                val dataBuilder = StringBuilder()
                var emittedAnyText = false

                suspend fun flushEvent(): AttemptOutcome? {
                    if (dataBuilder.isNotEmpty()) {
                        val events = GeminiHeliumSseParser.parseDataPayload(
                            data = dataBuilder.toString(),
                            eventNameHint = currentEventName,
                        )
                        dataBuilder.setLength(0)
                        for (evt in events) {
                            when (evt) {
                                is StreamEvent.TextDelta -> {
                                    emittedAnyText = true
                                    emitEvent(evt)
                                }
                                is StreamEvent.Error -> {
                                    if (!emittedAnyText && evt.message.contains("high demand", ignoreCase = true)) {
                                        return AttemptOutcome.RetryableOverload(evt.message)
                                    }
                                    return AttemptOutcome.FatalError(evt.message)
                                }
                                else -> emitEvent(evt)
                            }
                        }
                    }
                    currentEventName = null
                    return null
                }

                var line: String? = reader.readLine()
                while (line != null && currentCoroutineContext().isActive) {
                    when {
                        line.isEmpty() -> {
                            flushEvent()?.let { return it }
                        }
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
                flushEvent()?.let { return it }
                AttemptOutcome.Succeeded
            }
        } catch (e: IOException) {
            if (!currentCoroutineContext().isActive) {
                AttemptOutcome.Succeeded
            } else {
                AttemptOutcome.FatalError("네트워크 오류: ${e.localizedMessage ?: "연결 실패"}")
            }
        }
    }

    private fun buildAttemptPlan(option: TranslationModelOption): List<ModelAttempt> {
        if (!overrideModel.isNullOrBlank()) {
            return listOf(ModelAttempt(overrideModel, option.thinkingLevel))
        }
        return when (option) {
            TranslationModelOption.FAST_FLASH_LITE -> listOf(
                ModelAttempt(MODEL_FAST_FLASH_LITE, "minimal"),
                ModelAttempt(MODEL_GEMINI_HELIUM, "low"),
            )
            TranslationModelOption.HELIUM -> listOf(
                ModelAttempt(MODEL_GEMINI_HELIUM, "low"),
                ModelAttempt(MODEL_FAST_FLASH_LITE, "minimal"),
            )
        }
    }

    internal fun buildRequestPayload(
        request: TranslationRequest,
        modelId: String = overrideModel ?: request.modelOption.modelId,
        thinkingLevel: String = request.modelOption.thinkingLevel,
        allowPreviousInteraction: Boolean = true,
    ): JsonObject {
        val includePronunciation =
            request.showPronunciation && request.targetLanguage.supportsPronunciationHint
        val systemInstruction = buildSystemInstruction(
            sourceLanguage = request.sourceLanguage,
            targetLanguage = request.targetLanguage,
            tone = request.tone,
            includePronunciation = includePronunciation,
        )

        val userPrompt =
            "[${request.sourceLanguage.isoCode}->${request.targetLanguage.isoCode}] ${request.sourceText.trim()}"

        return buildJsonObject {
            put("model", JsonPrimitive(modelId))
            put("input", JsonPrimitive(userPrompt))
            put("system_instruction", JsonPrimitive(systemInstruction))
            put("stream", JsonPrimitive(true))
            put("store", JsonPrimitive(request.keepContext && allowPreviousInteraction))
            if (request.keepContext && allowPreviousInteraction && !request.previousInteractionId.isNullOrBlank()) {
                put("previous_interaction_id", JsonPrimitive(request.previousInteractionId))
            }
            put(
                "generation_config",
                buildJsonObject {
                    put("thinking_level", JsonPrimitive(thinkingLevel))
                    put("max_output_tokens", JsonPrimitive(256))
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
        val pronLine = if (includePronunciation) {
            val guide = when (targetLanguage) {
                SupportedLanguage.JAPANESE -> "romaji"
                SupportedLanguage.CHINESE -> "pinyin"
                SupportedLanguage.KOREAN -> "romanization"
                else -> "pronunciation"
            }
            "Line 2: PRON: <$guide>"
        } else {
            "No notes, quotes, or extra lines."
        }
        return "Live interpreter: translate ${sourceLanguage.englishName} to ${targetLanguage.englishName}. " +
            "${tone.promptInstruction} Line 1: ONLY the translation. $pronLine"
    }

    private fun parseHttpError(code: Int, rawBody: String, modelId: String): String {
        val apiMessage = runCatching {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()

        return when (code) {
            400 -> "요청 오류 (400): ${apiMessage ?: "입력 형식을 확인해주세요."}"
            401, 403 -> "API 키 인증 실패 ($code): Gemini API 키를 확인해주세요."
            402 -> "선불 크레딧이 소진되었습니다 (402). AI Studio(aistudio.google.com/billing)에서 크레딧을 충전하거나 무료 티어 API 키를 사용해주세요."
            404 -> "모델을 찾을 수 없습니다 (404): ${apiMessage ?: modelId}"
            429 -> "요청 한도 초과 (429): 잠시 후 다시 시도해주세요."
            503 -> "모델 서버 일시 혼잡 (503): 잠시 후 다시 시도해주세요."
            else -> "서버 오류 ($code): ${apiMessage ?: "잠시 후 다시 시도해주세요."}"
        }
    }

    private data class ModelAttempt(
        val modelId: String,
        val thinkingLevel: String,
    )

    private sealed interface AttemptOutcome {
        data object Succeeded : AttemptOutcome
        data class RetryableOverload(val message: String) : AttemptOutcome
        data class FatalError(val message: String) : AttemptOutcome
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val MODEL_GEMINI_HELIUM = "gemini-helium"
        const val MODEL_FAST_FLASH_LITE = "gemini-3.5-flash-lite"
        private const val RETRY_DELAY_MS = 350L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
