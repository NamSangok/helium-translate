package com.helium.translate.data

import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GeminiLiveTranslateProtocolTest {

    @Test
    fun buildsSetupMessageWithSpeakerVoiceReplicationAndPresetVoiceOption() {
        val replicatedRaw = GeminiLiveTranslateProtocol.buildSetupMessage(
            targetLanguage = SupportedLanguage.SPANISH,
            tone = TranslationTone.POLITE,
            replicateSpeakerVoice = true,
        )
        val replicated = Json.parseToJsonElement(replicatedRaw).jsonObject["setup"]!!.jsonObject
        assertEquals("models/gemini-4-live-translate", replicated["model"]?.jsonPrimitive?.content)
        val genCfg = replicated["generationConfig"]!!.jsonObject
        assertEquals("es", genCfg["translationConfig"]!!.jsonObject["targetLanguageCode"]?.jsonPrimitive?.content)
        assertNull(genCfg["speechConfig"])

        val presetRaw = GeminiLiveTranslateProtocol.buildSetupMessage(
            targetLanguage = SupportedLanguage.JAPANESE,
            tone = TranslationTone.NATURAL,
            replicateSpeakerVoice = false,
        )
        val presetGenCfg = Json.parseToJsonElement(presetRaw).jsonObject["setup"]!!.jsonObject["generationConfig"]!!.jsonObject
        assertEquals(
            "Fola",
            presetGenCfg["speechConfig"]!!.jsonObject["voiceConfig"]!!.jsonObject["prebuiltVoiceConfig"]!!.jsonObject["voiceName"]?.jsonPrimitive?.content,
        )
        // Must be sibling of translationConfig, not nested inside it.
        assertNull(presetGenCfg["translationConfig"]!!.jsonObject["speechConfig"])
    }

    @Test
    fun buildsAudioChunkAndStreamEndMessages() {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val msg = GeminiLiveTranslateProtocol.buildAudioChunkMessage(pcm)
        val audio = Json.parseToJsonElement(msg).jsonObject["realtimeInput"]!!.jsonObject["audio"]!!.jsonObject
        assertEquals("audio/pcm;rate=16000", audio["mimeType"]?.jsonPrimitive?.content)
        assertArrayEquals(pcm, Base64.getDecoder().decode(audio["data"]?.jsonPrimitive?.content))

        val endMsg = GeminiLiveTranslateProtocol.buildAudioStreamEndMessage()
        assertEquals(
            "true",
            Json.parseToJsonElement(endMsg).jsonObject["realtimeInput"]!!.jsonObject["audioStreamEnd"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun parsesServerEventsAndFiltersLeadingTinyZeroPcmChunks() {
        assertEquals(
            listOf(LiveTranslateEvent.SetupComplete),
            GeminiLiveTranslateProtocol.parseServerMessage("""{"setupComplete":{}}"""),
        )

        val tinyZerosB64 = Base64.getEncoder().encodeToString(byteArrayOf(0, 0, 0, 0))
        val validAudio = byteArrayOf(10, 20, 30, 40, 50, 60)
        val validB64 = Base64.getEncoder().encodeToString(validAudio)

        val serverPayload = """
            {
              "serverContent": {
                "modelTurn": {
                  "parts": [
                    {"inlineData": {"mimeType": "audio/pcm;rate=24000", "data": "$tinyZerosB64"}},
                    {"inlineData": {"mimeType": "audio/pcm;rate=24000", "data": "$validB64"}}
                  ]
                },
                "inputTranscription": {"text": "안녕하세요"},
                "outputTranscription": {"text": "Hello"},
                "turnComplete": true
              }
            }
        """.trimIndent()

        val events = GeminiLiveTranslateProtocol.parseServerMessage(serverPayload)
        assertEquals(4, events.size)
        val audioEvent = events[0] as LiveTranslateEvent.AudioChunk
        assertArrayEquals(validAudio, audioEvent.pcm24kBytes)
        assertEquals(LiveTranslateEvent.InputTranscription("안녕하세요"), events[1])
        assertEquals(LiveTranslateEvent.OutputTranscription("Hello"), events[2])
        assertEquals(LiveTranslateEvent.TurnComplete, events[3])
    }

    @Test
    fun detectsTinyZeroChunksAccurately() {
        assertTrue(GeminiLiveTranslateProtocol.isTinyZeroChunk(byteArrayOf()))
        assertTrue(GeminiLiveTranslateProtocol.isTinyZeroChunk(byteArrayOf(0, 0)))
        assertTrue(GeminiLiveTranslateProtocol.isTinyZeroChunk(byteArrayOf(0, 0, 0, 0)))
        assertFalse(GeminiLiveTranslateProtocol.isTinyZeroChunk(byteArrayOf(0, 1)))
        assertFalse(GeminiLiveTranslateProtocol.isTinyZeroChunk(ByteArray(10)))
    }
}
