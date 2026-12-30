package com.helium.translate.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import com.helium.translate.data.GeminiLiveTranslateProtocol
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

interface LiveAudioBridge {
    fun startCapture(
        onChunk: (pcm16kBytes: ByteArray, normalizedLevel: Float) -> Unit,
        onError: (String) -> Unit,
    )

    fun stopCapture()
    fun playPcm24k(pcmBytes: ByteArray)
    fun flushPlayback()
    fun release()
}

class LivePcmAudioEngine : LiveAudioBridge {

    private val isCapturing = AtomicBoolean(false)
    private var captureThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    private val playbackLock = Any()
    private var audioTrack: AudioTrack? = null

    @SuppressLint("MissingPermission")
    override fun startCapture(
        onChunk: (pcm16kBytes: ByteArray, normalizedLevel: Float) -> Unit,
        onError: (String) -> Unit,
    ) {
        stopCapture()

        val sampleRate = GeminiLiveTranslateProtocol.INPUT_SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            onError("마이크 오디오 장치를 초기화할 수 없습니다.")
            return
        }

        val chunkBytes = GeminiLiveTranslateProtocol.INPUT_CHUNK_BYTES
        val bufferSize = maxOf(minBuf * 2, chunkBytes * 2)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: SecurityException) {
            onError("마이크 권한이 필요합니다.")
            return
        } catch (e: Exception) {
            onError("오디오 녹음기 생성 실패: ${e.localizedMessage ?: "알 수 없는 오류"}")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("오디오 녹음기를 초기화하지 못했습니다.")
            return
        }

        audioRecord = recorder
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }.getOrNull()
        }

        isCapturing.set(true)
        recorder.startRecording()

        captureThread = Thread({
            val chunk = ByteArray(chunkBytes)
            while (isCapturing.get()) {
                var offset = 0
                while (offset < chunkBytes && isCapturing.get()) {
                    val read = recorder.read(chunk, offset, chunkBytes - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset > 0 && isCapturing.get()) {
                    val packet = if (offset == chunkBytes) chunk.copyOf() else chunk.copyOf(offset)
                    val level = computeNormalizedRms(packet)
                    onChunk(packet, level)
                }
            }
        }, "LivePcmCaptureThread").apply {
            isDaemon = true
            start()
        }
    }

    override fun stopCapture() {
        isCapturing.set(false)
        runCatching { audioRecord?.stop() }
        runCatching { captureThread?.join(300) }
        captureThread = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { audioRecord?.release() }
        audioRecord = null
    }

    override fun playPcm24k(pcmBytes: ByteArray) {
        if (pcmBytes.isEmpty()) return
        synchronized(playbackLock) {
            val track = ensureAudioTrack() ?: return
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }
            runCatching {
                track.write(pcmBytes, 0, pcmBytes.size, AudioTrack.WRITE_BLOCKING)
            }
        }
    }

    override fun flushPlayback() {
        synchronized(playbackLock) {
            val track = audioTrack ?: return
            runCatching {
                track.pause()
                track.flush()
                track.play()
            }
        }
    }

    override fun release() {
        stopCapture()
        synchronized(playbackLock) {
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }
    }

    private fun ensureAudioTrack(): AudioTrack? {
        audioTrack?.let { if (it.state == AudioTrack.STATE_INITIALIZED) return it }

        val sampleRate = GeminiLiveTranslateProtocol.OUTPUT_SAMPLE_RATE_HZ
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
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

    private fun computeNormalizedRms(pcm16Le: ByteArray): Float {
        val sampleCount = pcm16Le.size / 2
        if (sampleCount == 0) return 0f
        var sumSquares = 0.0
        for (i in 0 until sampleCount) {
            val low = pcm16Le[i * 2].toInt() and 0xFF
            val high = pcm16Le[i * 2 + 1].toInt()
            val sample = (high shl 8) or low
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        return (rms * 4.5f).coerceIn(0f, 1f)
    }
}
