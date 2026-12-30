package com.helium.translate.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed interface StreamEvent {
    data class InteractionCreated(val interactionId: String) : StreamEvent
    data class TextDelta(val text: String) : StreamEvent
    data class Completed(
        val interactionId: String?,
        val totalTokens: Int?,
    ) : StreamEvent

    data class Error(val message: String) : StreamEvent
}

data class ParsedTranslation(
    val translation: String,
    val pronunciation: String?,
)

object GeminiHeliumSseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private const val PRONUNCIATION_MARKER = "PRON:"

    /**
     * Parses a single SSE `data:` JSON payload emitted by the Gemini Interactions API (v1).
     * Handles `interaction.created`, `step.start` (including initial `model_output` text parts),
     * `step.delta` (`delta.type == "text"`), `interaction.completed`, and error events.
     */
    fun parseDataPayload(
        data: String,
        eventNameHint: String? = null,
    ): List<StreamEvent> {
        val trimmed = data.trim()
        if (trimmed.isEmpty() || trimmed == "[DONE]") return emptyList()

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return emptyList()

        val eventType = root["event_type"]?.jsonPrimitive?.contentOrNull
            ?: eventNameHint
            ?: return emptyList()

        return when (eventType) {
            "interaction.created" -> {
                val id = root["interaction"]?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: root["id"]?.jsonPrimitive?.contentOrNull
                if (!id.isNullOrBlank()) listOf(StreamEvent.InteractionCreated(id)) else emptyList()
            }

            "step.start" -> {
                val step = root["step"]?.jsonObject ?: return emptyList()
                val stepType = step["type"]?.jsonPrimitive?.contentOrNull
                if (stepType != "model_output") return emptyList()
                val contentArray = step["content"] as? JsonArray ?: return emptyList()
                extractTextChunks(contentArray).map { StreamEvent.TextDelta(it) }
            }

            "step.delta" -> {
                val delta = root["delta"]?.jsonObject ?: return emptyList()
                val deltaType = delta["type"]?.jsonPrimitive?.contentOrNull
                if (deltaType != "text") return emptyList()
                val text = delta["text"]?.jsonPrimitive?.contentOrNull
                    ?: delta["content"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                if (!text.isNullOrEmpty()) listOf(StreamEvent.TextDelta(text)) else emptyList()
            }

            "interaction.completed" -> {
                val interaction = root["interaction"]?.jsonObject
                val id = interaction?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: root["interaction_id"]?.jsonPrimitive?.contentOrNull
                val totalTokens = interaction?.get("usage")?.jsonObject
                    ?.get("total_tokens")?.jsonPrimitive?.intOrNull
                listOf(StreamEvent.Completed(interactionId = id, totalTokens = totalTokens))
            }

            "error", "interaction.failed" -> {
                val message = extractErrorMessage(root)
                listOf(StreamEvent.Error(message))
            }

            else -> {
                // Also handle status_update failures gracefully.
                val status = root["status"]?.jsonPrimitive?.contentOrNull
                if (eventType == "interaction.status_update" && status == "failed") {
                    listOf(StreamEvent.Error(extractErrorMessage(root)))
                } else {
                    emptyList()
                }
            }
        }
    }

    /**
     * Splits raw streamed model output into main translation text and an optional
     * pronunciation guide line formatted as `PRON: ...`.
     */
    fun parseTranslationOutput(raw: String): ParsedTranslation {
        val markerIndex = raw.indexOf(PRONUNCIATION_MARKER)
        if (markerIndex < 0) {
            // Avoid flashing a partial prefix like "\nPRO" while streaming.
            val cleaned = trimPartialMarkerSuffix(raw)
            return ParsedTranslation(translation = cleaned.trim(), pronunciation = null)
        }
        val translationPart = raw.substring(0, markerIndex).trim()
        val pronunciationPart = raw.substring(markerIndex + PRONUNCIATION_MARKER.length)
            .lineSequence()
            .firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return ParsedTranslation(
            translation = translationPart,
            pronunciation = pronunciationPart,
        )
    }

    private fun trimPartialMarkerSuffix(text: String): String {
        val lastNewline = text.lastIndexOf('\n')
        if (lastNewline < 0) return text
        val tail = text.substring(lastNewline + 1)
        if (tail.isNotEmpty() && PRONUNCIATION_MARKER.startsWith(tail)) {
            return text.substring(0, lastNewline)
        }
        return text
    }

    private fun extractTextChunks(contentArray: JsonArray): List<String> {
        val chunks = mutableListOf<String>()
        for (item in contentArray) {
            val obj = item as? JsonObject ?: continue
            if (obj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                val text = obj["text"]?.jsonPrimitive?.contentOrNull
                if (!text.isNullOrEmpty()) {
                    chunks.add(text)
                }
            }
        }
        return chunks
    }

    private fun extractErrorMessage(root: JsonObject): String {
        val errorObj = root["error"]?.jsonObject
        val directMsg = errorObj?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root["message"]?.jsonPrimitive?.contentOrNull
        if (!directMsg.isNullOrBlank()) return directMsg

        val errors = root["interaction"]?.jsonObject?.get("errors") as? JsonArray
            ?: root["errors"] as? JsonArray
        val firstErr = errors?.firstOrNull()?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        return firstErr ?: "Gemini Helium 스트리밍 중 오류가 발생했습니다."
    }
}
