package com.helium.translate.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiHeliumSseParserTest {

    @Test
    fun parsesInteractionCreatedAndCompletedEvents() {
        val created = GeminiHeliumSseParser.parseDataPayload(
            """{"interaction":{"id":"v1_abc123","status":"in_progress","model":"gemini-helium"},"event_type":"interaction.created"}""",
        )
        assertEquals(listOf(StreamEvent.InteractionCreated("v1_abc123")), created)

        val completed = GeminiHeliumSseParser.parseDataPayload(
            """{"interaction":{"id":"v1_abc123","status":"completed","usage":{"total_tokens":42}},"event_type":"interaction.completed"}""",
        )
        assertEquals(listOf(StreamEvent.Completed("v1_abc123", 42)), completed)
    }

    @Test
    fun parsesInitialTextFromStepStartAndSubsequentStepDeltas() {
        val startEvents = GeminiHeliumSseParser.parseDataPayload(
            """{"index":1,"step":{"type":"model_output","content":[{"type":"text","text":"こんにちは"}]},"event_type":"step.start"}""",
        )
        assertEquals(listOf(StreamEvent.TextDelta("こんにちは")), startEvents)

        val thoughtStart = GeminiHeliumSseParser.parseDataPayload(
            """{"index":0,"step":{"type":"thought","signature":"sig"},"event_type":"step.start"}""",
        )
        assertTrue(thoughtStart.isEmpty())

        val deltaEvents = GeminiHeliumSseParser.parseDataPayload(
            """{"index":1,"delta":{"type":"text","text":"、お元気ですか？"},"event_type":"step.delta"}""",
        )
        assertEquals(listOf(StreamEvent.TextDelta("、お元気ですか？")), deltaEvents)

        val thoughtDelta = GeminiHeliumSseParser.parseDataPayload(
            """{"index":0,"delta":{"type":"thought_summary","content":{"type":"text","text":"thinking..."}},"event_type":"step.delta"}""",
        )
        assertTrue(thoughtDelta.isEmpty())
    }

    @Test
    fun parsesErrorEvent() {
        val events = GeminiHeliumSseParser.parseDataPayload(
            """{"event_type":"error","error":{"message":"Quota exceeded"}}""",
        )
        assertEquals(listOf(StreamEvent.Error("Quota exceeded")), events)
    }

    @Test
    fun splitsTranslationAndPronunciationCleanlyDuringStreaming() {
        val partialPrefix = GeminiHeliumSseParser.parseTranslationOutput("你好\nPRO")
        assertEquals("你好", partialPrefix.translation)
        assertNull(partialPrefix.pronunciation)

        val full = GeminiHeliumSseParser.parseTranslationOutput(
            "你好，很高兴认识你！\nPRON: Nǐ hǎo, hěn gāoxìng rènshi nǐ!",
        )
        assertEquals("你好，很高兴认识你！", full.translation)
        assertEquals("Nǐ hǎo, hěn gāoxìng rènshi nǐ!", full.pronunciation)
    }
}
