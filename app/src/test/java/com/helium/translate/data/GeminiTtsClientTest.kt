package com.helium.translate.data

import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class GeminiTtsClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: GeminiTtsClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = GeminiTtsClient(baseUrl = server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun streams24kPcmAudioFromGemini38FlashLiteTts() = runTest {
        val pcmChunk1 = byteArrayOf(12, 34, 56, 78, 90, 100)
        val pcmChunk2 = byteArrayOf(1, 2, 3, 4, 5, 6)
        val b64Chunk1 = Base64.getEncoder().encodeToString(pcmChunk1)
        val b64Chunk2 = Base64.getEncoder().encodeToString(pcmChunk2)

        val sse = buildString {
            appendLine("event: step.start")
            appendLine("""data: {"event_type":"step.start","index":0,"step":{"type":"model_output","content":[{"type":"audio","data":"$b64Chunk1"}]}}""")
            appendLine()
            appendLine("event: step.delta")
            appendLine("""data: {"event_type":"step.delta","index":0,"delta":{"type":"audio","data":"$b64Chunk2"}}""")
            appendLine()
            appendLine("event: interaction.completed")
            appendLine("""data: {"event_type":"interaction.completed","interaction":{"id":"tts_1","status":"completed"}}""")
            appendLine()
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                .setBody(sse),
        )

        val events = client.streamSpeech(
            GeminiTtsRequest(
                apiKey = "tts-key",
                text = "Have a wonderful day!",
                voice = GeminiVoicePreset.AOEDE,
                tone = TranslationTone.CASUAL,
            ),
        ).toList()

        val recorded = server.takeRequest()
        assertEquals("/v1beta/interactions", recorded.path)
        assertEquals("tts-key", recorded.getHeader("x-goog-api-key"))

        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("gemini-3.8-flash-lite-tts", body["model"]?.jsonPrimitive?.content)
        assertEquals("true", body["stream"]?.jsonPrimitive?.content)
        assertEquals("false", body["store"]?.jsonPrimitive?.content)
        assertEquals(
            "audio/l16",
            body["response_format"]?.jsonObject?.get("mime_type")?.jsonPrimitive?.content,
        )
        assertEquals(
            "Aoede",
            body["generation_config"]?.jsonObject
                ?.get("speech_config")?.jsonArray?.first()?.jsonObject
                ?.get("voice")?.jsonPrimitive?.content,
        )
        val style = body["input"]?.jsonArray?.first()?.jsonObject
            ?.get("content")?.jsonArray?.first()?.jsonObject
            ?.get("annotations")?.jsonArray?.first()?.jsonObject
            ?.get("style")?.jsonPrimitive?.content
        assertEquals(TranslationTone.CASUAL.ttsStylePrompt, style)

        assertEquals(3, events.size)
        assertArrayEquals(pcmChunk1, (events[0] as TtsStreamEvent.AudioChunk).pcm24kBytes)
        assertArrayEquals(pcmChunk2, (events[1] as TtsStreamEvent.AudioChunk).pcm24kBytes)
        assertEquals(TtsStreamEvent.Completed, events[2])
    }

    @Test
    fun emitsErrorOnHttpFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(402))
        val events = client.streamSpeech(
            GeminiTtsRequest(
                apiKey = "k",
                text = "Hello",
                voice = GeminiVoicePreset.KORE,
                tone = TranslationTone.NATURAL,
            ),
        ).toList()
        assertEquals(1, events.size)
        assertTrue((events.first() as TtsStreamEvent.Error).message.contains("402"))
    }
}
