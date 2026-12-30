package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiHeliumClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: GeminiHeliumClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = GeminiHeliumClient(baseUrl = server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun streamsTranslationViaGeminiHeliumInteractionsApi() = runTest {
        val sseBody = buildString {
            appendLine("event: interaction.created")
            appendLine("""data: {"event_type":"interaction.created","interaction":{"id":"int_helium_1","status":"in_progress","model":"gemini-helium"}}""")
            appendLine()
            appendLine("event: step.start")
            appendLine("""data: {"event_type":"step.start","index":1,"step":{"type":"model_output","content":[{"type":"text","text":"¡Hola! "}]}}""")
            appendLine()
            appendLine("event: step.delta")
            appendLine("""data: {"event_type":"step.delta","index":1,"delta":{"type":"text","text":"Mucho gusto."}}""")
            appendLine()
            appendLine("event: interaction.completed")
            appendLine("""data: {"event_type":"interaction.completed","interaction":{"id":"int_helium_1","status":"completed","usage":{"total_tokens":28}}}""")
            appendLine()
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                .setBody(sseBody),
        )

        val events = client.streamTranslate(
            TranslationRequest(
                apiKey = "test-api-key",
                sourceText = "안녕하세요, 반갑습니다.",
                sourceLanguage = SupportedLanguage.KOREAN,
                targetLanguage = SupportedLanguage.SPANISH,
                tone = TranslationTone.POLITE,
                showPronunciation = true,
                keepContext = true,
                previousInteractionId = "int_prev_0",
            ),
        ).toList()

        val recorded = server.takeRequest()
        assertEquals("/v1/interactions", recorded.path)
        assertEquals("test-api-key", recorded.getHeader("x-goog-api-key"))
        assertEquals("text/event-stream", recorded.getHeader("Accept"))

        val bodyJson = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("gemini-helium", bodyJson["model"]?.jsonPrimitive?.content)
        assertEquals("true", bodyJson["stream"]?.jsonPrimitive?.content)
        assertEquals("int_prev_0", bodyJson["previous_interaction_id"]?.jsonPrimitive?.content)
        assertEquals(
            "low",
            bodyJson["generation_config"]?.jsonObject?.get("thinking_level")?.jsonPrimitive?.content,
        )

        assertEquals(
            listOf(
                StreamEvent.InteractionCreated("int_helium_1"),
                StreamEvent.TextDelta("¡Hola! "),
                StreamEvent.TextDelta("Mucho gusto."),
                StreamEvent.Completed("int_helium_1", 28),
            ),
            events,
        )
    }

    @Test
    fun emitsFriendlyErrorOnUnauthorizedResponse() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"API key not valid."}}"""),
        )

        val events = client.streamTranslate(
            TranslationRequest(
                apiKey = "bad-key",
                sourceText = "Hello",
                sourceLanguage = SupportedLanguage.ENGLISH,
                targetLanguage = SupportedLanguage.JAPANESE,
                tone = TranslationTone.NATURAL,
                showPronunciation = true,
                keepContext = false,
                previousInteractionId = null,
            ),
        ).toList()

        assertEquals(1, events.size)
        val err = events.first() as StreamEvent.Error
        assertTrue(err.message.contains("401"))
    }

    @Test
    fun automaticallyFallsBackToFastFlashLiteOn503HighDemand() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"error":{"message":"gemini-helium is currently experiencing high demand"}}"""),
        )
        val fallbackSse = buildString {
            appendLine("event: step.delta")
            appendLine("""data: {"event_type":"step.delta","index":0,"delta":{"type":"text","text":"Nice to meet you!"}}""")
            appendLine()
            appendLine("event: interaction.completed")
            appendLine("""data: {"event_type":"interaction.completed","interaction":{"id":"int_fast_1","status":"completed"}}""")
            appendLine()
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                .setBody(fallbackSse),
        )

        val events = client.streamTranslate(
            TranslationRequest(
                apiKey = "valid-key",
                sourceText = "만나서 반갑습니다",
                sourceLanguage = SupportedLanguage.KOREAN,
                targetLanguage = SupportedLanguage.ENGLISH,
                tone = TranslationTone.NATURAL,
                showPronunciation = false,
                keepContext = true,
                previousInteractionId = "int_prev",
                modelOption = com.helium.translate.model.TranslationModelOption.HELIUM,
            ),
        ).toList()

        val firstReq = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val secondReq = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("gemini-helium", firstReq["model"]?.jsonPrimitive?.content)
        assertEquals("gemini-3.5-flash-lite", secondReq["model"]?.jsonPrimitive?.content)
        assertEquals(
            "minimal",
            secondReq["generation_config"]?.jsonObject?.get("thinking_level")?.jsonPrimitive?.content,
        )

        assertTrue(events.any { it == StreamEvent.TextDelta("Nice to meet you!") })
    }
}
