package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

sealed interface LiveTranslateEvent {
    data object SetupComplete : LiveTranslateEvent
    data class AudioChunk(val pcm24kBytes: ByteArray) : LiveTranslateEvent
    data class InputTranscription(val text: String) : LiveTranslateEvent
    data class OutputTranscription(val text: String) : LiveTranslateEvent
    data object TurnComplete : LiveTranslateEvent
    data object Interrupted : LiveTranslateEvent
    data class GoAway(val timeLeft: String?) : LiveTranslateEvent
    data class Error(val message: String) : LiveTranslateEvent
}

object GeminiLiveTranslateProtocol {
    const val MODEL_GEMINI_4_LIVE_TRANSLATE = "models/gemini-4-live-translate"
    const val DEFAULT_PRESET_VOICE = "Fola"
    const val INPUT_SAMPLE_RATE_HZ = 16_000
    const val OUTPUT_SAMPLE_RATE_HZ = 24_000
    const val INPUT_CHUNK_BYTES = 3_200 // 100 ms of 16 kHz 16-bit LE mono PCM

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildWebSocketUrl(
        apiKey: String,
        host: String = "wss://generativelanguage.googleapis.com",
    ): String {
        val base = host.trimEnd('/')
        return "$base/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${apiKey.trim()}"
    }

    /**
     * Builds the initial BidiGenerateContent `setup` JSON message for `gemini-4-live-translate`.
     * When [replicateSpeakerVoice] is true, `speechConfig` is omitted so the model automatically
     * replicates the speaker's own voice. When false, `speechConfig` is added as a sibling of
     * `translationConfig` inside `generationConfig`.
     */
    fun buildSetupMessage(
        targetLanguage: SupportedLanguage,
        tone: TranslationTone,
        replicateSpeakerVoice: Boolean,
        model: String = MODEL_GEMINI_4_LIVE_TRANSLATE,
    ): String {
        val instruction = buildString {
            append("Translate spoken conversation naturally into ${targetLanguage.englishName} (${targetLanguage.nativeName}). ")
            append(tone.promptInstruction)
        }

        val root = buildJsonObject {
            put(
                "setup",
                buildJsonObject {
                    put("model", JsonPrimitive(model))
                    put(
                        "systemInstruction",
                        buildJsonObject {
                            put(
                                "parts",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("text", JsonPrimitive(instruction))
                                        },
                                    )
                                },
                            )
                        },
                    )
                    put("inputAudioTranscription", buildJsonObject {})
                    put("outputAudioTranscription", buildJsonObject {})
                    put(
                        "generationConfig",
                        buildJsonObject {
                            put(
                                "responseModalities",
                                buildJsonArray {
                                    add(JsonPrimitive("AUDIO"))
                                },
                            )
                            put(
                                "translationConfig",
                                buildJsonObject {
                                    put("targetLanguageCode", JsonPrimitive(targetLanguage.isoCode))
                                    put("echoTargetLanguage", JsonPrimitive(false))
                                },
                            )
                            if (!replicateSpeakerVoice) {
                                put(
                                    "speechConfig",
                                    buildJsonObject {
                                        put(
                                            "voiceConfig",
                                            buildJsonObject {
                                                put(
                                                    "prebuiltVoiceConfig",
                                                    buildJsonObject {
                                                        put("voiceName", JsonPrimitive(DEFAULT_PRESET_VOICE))
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun buildAudioChunkMessage(pcm16kBytes: ByteArray): String {
        val encoded = Base64.getEncoder().encodeToString(pcm16kBytes)
        val root = buildJsonObject {
            put(
                "realtimeInput",
                buildJsonObject {
                    put(
                        "audio",
                        buildJsonObject {
                            put("data", JsonPrimitive(encoded))
                            put("mimeType", JsonPrimitive("audio/pcm;rate=16000"))
                        },
                    )
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun buildAudioStreamEndMessage(): String {
        val root = buildJsonObject {
            put(
                "realtimeInput",
                buildJsonObject {
                    put("audioStreamEnd", JsonPrimitive(true))
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun parseServerMessage(rawJson: String): List<LiveTranslateEvent> {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return emptyList()

        val events = mutableListOf<LiveTranslateEvent>()

        if (root.containsKey("setupComplete")) {
            events.add(LiveTranslateEvent.SetupComplete)
        }

        root["goAway"]?.jsonObject?.let { goAway ->
            val timeLeft = goAway["timeLeft"]?.jsonPrimitive?.contentOrNull
            events.add(LiveTranslateEvent.GoAway(timeLeft))
        }

        root["error"]?.jsonObject?.let { errorObj ->
            val msg = errorObj["message"]?.jsonPrimitive?.contentOrNull
                ?: "Gemini Live 통역 오류가 발생했습니다."
            events.add(LiveTranslateEvent.Error(msg))
        }

        val serverContent = root["serverContent"]?.jsonObject ?: return events

        val parts = serverContent["modelTurn"]?.jsonObject?.get("parts") as? JsonArray
        if (parts != null) {
            for (partEl in parts) {
                val inlineData = (partEl as? JsonObject)?.get("inlineData") as? JsonObject ?: continue
                val dataB64 = inlineData["data"]?.jsonPrimitive?.contentOrNull ?: continue
                val bytes = runCatching { Base64.getDecoder().decode(dataB64) }.getOrNull() ?: continue
                if (!isTinyZeroChunk(bytes)) {
                    events.add(LiveTranslateEvent.AudioChunk(bytes))
                }
            }
        }

        serverContent["inputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotEmpty() }
            ?.let { events.add(LiveTranslateEvent.InputTranscription(it)) }

        serverContent["outputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotEmpty() }
            ?.let { events.add(LiveTranslateEvent.OutputTranscription(it)) }

        if (serverContent["interrupted"]?.jsonPrimitive?.booleanOrNull == true) {
            events.add(LiveTranslateEvent.Interrupted)
        }

        if (serverContent["turnComplete"]?.jsonPrimitive?.booleanOrNull == true) {
            events.add(LiveTranslateEvent.TurnComplete)
        }

        return events
    }

    /**
     * Filters empty or <= 4-byte all-zero leading PCM chunks before audio playback.
     */
    fun isTinyZeroChunk(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        if (bytes.size > 4) return false
        return bytes.all { it == 0.toByte() }
    }
}
