package com.helium.translate.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import com.helium.translate.data.GeminiTtsClient
import com.helium.translate.data.GeminiTtsRequest
import com.helium.translate.data.NeuralTtsEngine
import com.helium.translate.data.TtsStreamEvent
import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays natural streaming neural voices via `gemini-3.8-flash-lite-tts` (24 kHz PCM over AudioTrack)
 * when enabled and online, with transparent automatic fallback to the device's offline TextToSpeech.
 */
class HybridSpeechOutputManager(
    private val deviceTts: SpeechOutputController,
    private val neuralTtsEngine: NeuralTtsEngine = GeminiTtsClient(),
) : SpeechOutputController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeNeuralJob: Job? = null
    private val trackLock = Any()
    private var audioTrack: AudioTrack? = null

    override fun speak(
        utteranceId: String,
        text: String,
        language: SupportedLanguage,
        speechRate: Float,
        onStarted: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        stopNeuralOnly()
        deviceTts.speak(utteranceId, text, language, speechRate, onStarted, onFinished, onError)
    }

    override fun speakWithOptions(
        utteranceId: String,
        text: String,
        language: SupportedLanguage,
        speechRate: Float,
        useGeminiNaturalVoice: Boolean,
        apiKey: String,
        voice: GeminiVoicePreset,
        tone: TranslationTone,
        onStarted: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onFinished()
            return
        }

        stop()

        if (!useGeminiNaturalVoice || apiKey.isBlank()) {
            deviceTts.speak(utteranceId, cleanText, language, speechRate, onStarted, onFinished, onError)
            return
        }

        activeNeuralJob = scope.launch {
            var playedAnyChunk = false
            var encounteredError = false

            try {
                neuralTtsEngine.streamSpeech(
                    GeminiTtsRequest(
                        apiKey = apiKey,
                        text = cleanText,
                        voice = voice,
                        tone = tone,
                    ),
                ).collect { event ->
                    when (event) {
                        is TtsStreamEvent.AudioChunk -> {
                            if (!playedAnyChunk) {
                                playedAnyChunk = true
                                withContext(Dispatchers.Main) { onStarted() }
                            }
                            writePcm24k(event.pcm24kBytes, speechRate)
                        }

                        is TtsStreamEvent.Completed -> Unit

                        is TtsStreamEvent.Error -> {
                            encounteredError = true
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                encounteredError = true
            }

            if (playedAnyChunk) {
                drainAudioTrack()
                withContext(Dispatchers.Main) { onFinished() }
            } else if (encounteredError || !playedAnyChunk) {
                // Graceful fallback to offline device TTS so the user always hears the translation
                withContext(Dispatchers.Main) {
                    deviceTts.speak(
                        utteranceId = utteranceId,
                        text = cleanText,
                        language = language,
                        speechRate = speechRate,
                        onStarted = onStarted,
                        onFinished = onFinished,
                        onError = onError,
                    )
                }
            }
        }
    }

    override fun stop() {
        stopNeuralOnly()
        deviceTts.stop()
    }

    override fun release() {
        stopNeuralOnly()
        scope.cancel()
        synchronized(trackLock) {
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }
        deviceTts.release()
    }

    private fun stopNeuralOnly() {
        activeNeuralJob?.cancel()
        activeNeuralJob = null
        synchronized(trackLock) {
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
            }
        }
    }

    private fun writePcm24k(pcmBytes: ByteArray, speechRate: Float) {
        if (pcmBytes.isEmpty()) return
        synchronized(trackLock) {
            val track = ensureAudioTrack() ?: return
            runCatching {
                track.playbackParams = PlaybackParams().setSpeed(speechRate.coerceIn(0.6f, 1.5f))
            }
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }
            runCatching {
                track.write(pcmBytes, 0, pcmBytes.size, AudioTrack.WRITE_BLOCKING)
            }
        }
    }

    private fun drainAudioTrack() {
        synchronized(trackLock) {
            val track = audioTrack ?: return
            runCatching {
                track.stop()
                track.flush()
            }
        }
    }

    private fun ensureAudioTrack(): AudioTrack? {
        audioTrack?.let { if (it.state == AudioTrack.STATE_INITIALIZED) return it }

        val sampleRate = GeminiTtsClient.OUTPUT_SAMPLE_RATE_HZ
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf * 2, 9600))
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return null
        }
        audioTrack = track
        return track
    }
}
