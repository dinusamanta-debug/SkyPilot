package com.skypilot.agent.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.skypilot.agent.core.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Full-duplex PCM audio engine for Gemini Live API:
 * - Captures 16 kHz, 16-bit mono PCM microphone audio with echo cancellation
 * - Plays 24 kHz, 16-bit mono PCM audio responses with instant barge-in flush
 */
class LiveAudioEngine(private val scope: CoroutineScope) {

    private var audioRecord: AudioRecord? = null
    private var recordJob: Job? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var audioTrack: AudioTrack? = null
    private val playLock = Any()

    @SuppressLint("MissingPermission")
    fun startCapture(onPcmChunk: (ByteArray) -> Unit) {
        stopCapture()
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull() ?: return

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return
        }

        val sid = recorder.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(sid)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(sid)?.apply { enabled = true }
        }

        audioRecord = recorder
        recorder.startRecording()
        SessionState.setMicActive(true)

        recordJob = scope.launch(Dispatchers.IO) {
            val chunk = ByteArray(CHUNK_BYTES)
            while (isActive) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    val copy = chunk.copyOf(read)
                    SessionState.setAudioLevel(computeRmsLevel(copy))
                    onPcmChunk(copy)
                }
            }
        }
    }

    fun stopCapture() {
        recordJob?.cancel()
        recordJob = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        SessionState.setMicActive(false)
    }

    fun ensurePlayback() {
        synchronized(playLock) {
            if (audioTrack != null) return
            val minBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()
            track.play()
            audioTrack = track
        }
    }

    fun playPcm24k(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        synchronized(playLock) {
            val track = audioTrack ?: run {
                ensurePlayback()
                audioTrack
            } ?: return
            runCatching { track.write(bytes, 0, bytes.size) }
        }
    }

    /** Instant barge-in flush when user interrupts or presses Stop. */
    fun flushPlayback() {
        synchronized(playLock) {
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
                audioTrack?.play()
            }
        }
    }

    fun release() {
        stopCapture()
        synchronized(playLock) {
            runCatching { audioTrack?.stop() }
            runCatching { audioTrack?.release() }
            audioTrack = null
        }
    }

    private fun computeRmsLevel(pcm16: ByteArray): Float {
        var sum = 0.0
        val samples = pcm16.size / 2
        if (samples == 0) return 0f
        var i = 0
        while (i + 1 < pcm16.size) {
            val sample = ((pcm16[i + 1].toInt() shl 8) or (pcm16[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
            i += 2
        }
        val rms = sqrt(sum / samples)
        return (rms / 10000.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
        private const val CHUNK_BYTES = 3200 // 100ms of 16kHz 16-bit mono PCM
    }
}
