package com.wearports.ai.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

const val MIC_RATE = 16_000

/** Opens the mic tuned for voice, with echo cancellation when the watch supports it. */
@SuppressLint("MissingPermission") // callers check RECORD_AUDIO first
fun openMic(): AudioRecord {
    val min = AudioRecord.getMinBufferSize(MIC_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MIC_RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, MIC_RATE))
    if (rec.state != AudioRecord.STATE_INITIALIZED) {
        rec.release()
        throw IllegalStateException("Microfone indisponível")
    }
    if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.enabled = true
    if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.enabled = true
    return rec
}

fun rms(buf: ShortArray, n: Int): Float {
    if (n <= 0) return 0f
    var sum = 0.0
    for (i in 0 until n) { val v = buf[i] / 32768.0; sum += v * v }
    return sqrt(sum / n).toFloat()
}

fun ShortArray.toLeBytes(n: Int = size): ByteArray =
    ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> for (i in 0 until n) b.putShort(this[i]) }.array()

/** Linear resampler 16 kHz -> 24 kHz (OpenAI Realtime expects 24 kHz PCM). */
fun upsample16to24(src: ShortArray, n: Int): ShortArray {
    val outLen = n * 3 / 2
    val out = ShortArray(outLen)
    for (i in 0 until outLen) {
        val pos = i * 2.0 / 3.0
        val i0 = pos.toInt().coerceAtMost(n - 1)
        val i1 = (i0 + 1).coerceAtMost(n - 1)
        val f = pos - i0
        out[i] = (src[i0] * (1 - f) + src[i1] * f).toInt().toShort()
    }
    return out
}

/**
 * Push-to-talk / hands-free recorder for chat messages.
 * Stops on [stop], after ~1.6 s of silence following speech, or at 60 s.
 */
class VoiceRecorder {
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level
    @Volatile private var stopRequested = false

    fun stop() { stopRequested = true }

    /** Returns a WAV file in memory, or null when nothing was said. */
    suspend fun record(autoStopOnSilence: Boolean = true): ByteArray? = withContext(Dispatchers.IO) {
        stopRequested = false
        val rec = openMic()
        val pcm = ByteArrayOutputStream()
        val buf = ShortArray(MIC_RATE / 20) // 50 ms
        var heardSpeech = false
        var silentMs = 0
        var totalMs = 0
        var noise = 0.01f
        try {
            rec.startRecording()
            while (coroutineContext.isActive && !stopRequested && totalMs < 60_000) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                pcm.write(buf.toLeBytes(n))
                val level = rms(buf, n)
                _level.value = (level * 8).coerceIn(0f, 1f)
                totalMs += 50
                if (totalMs < 400) noise = maxOf(noise, level) // calibrate on the first 400 ms
                if (level > noise * 2.2f + 0.008f) { heardSpeech = true; silentMs = 0 } else silentMs += 50
                if (autoStopOnSilence && heardSpeech && silentMs > 1600) break
                if (autoStopOnSilence && !heardSpeech && totalMs > 8000) break
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            _level.value = 0f
        }
        if (!heardSpeech && pcm.size() < MIC_RATE) null else wav(pcm.toByteArray(), MIC_RATE)
    }

    private fun wav(pcm: ByteArray, rate: Int): ByteArray {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + pcm.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1)
        h.putInt(rate); h.putInt(rate * 2); h.putShort(2); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(pcm.size)
        return h.array() + pcm
    }
}

/** Streams 16-bit mono PCM (24 kHz from both realtime APIs) to the speaker. */
class PcmPlayer(rate: Int = 24_000) {
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    private val queue = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = true
    @Volatile private var framesWritten = 0L
    private val writer = Thread {
        while (running) {
            val chunk = try { queue.take() } catch (_: InterruptedException) { break }
            if (chunk.isEmpty()) continue
            track.write(chunk, 0, chunk.size)
            framesWritten += chunk.size / 2
        }
    }.apply { isDaemon = true; name = "pcm-player" }

    init { track.play(); writer.start() }

    fun enqueue(pcm: ByteArray) { queue.offer(pcm) }

    /** True while queued or buffered audio is still coming out of the speaker. */
    val isSpeaking: Boolean
        get() = queue.isNotEmpty() || track.playbackHeadPosition.toLong() and 0xffffffffL < framesWritten

    fun flush() {
        queue.clear()
        track.pause(); track.flush(); track.play()
        framesWritten = track.playbackHeadPosition.toLong() and 0xffffffffL
    }

    fun release() {
        running = false
        writer.interrupt()
        runCatching { track.stop() }
        track.release()
    }
}

/** Device text-to-speech for reading replies aloud (and Perplexity's voice mode). */
class Speaker(context: Context) {
    private var ready = false
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking
    private val tts = TextToSpeech(context.applicationContext) { ok -> ready = ok == TextToSpeech.SUCCESS }.apply {
        setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(id: String?) { _speaking.value = true }
            override fun onDone(id: String?) { _speaking.value = false }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { _speaking.value = false }
        })
    }

    fun speak(text: String) {
        if (!ready) return
        tts.language = Locale.getDefault()
        val clean = text.replace(Regex("""\[(\d+)]|[*_#`>]"""), "").replace(Regex("""\((https?://[^)]+)\)"""), "")
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "reply")
        _speaking.value = true
    }

    fun stop() { tts.stop(); _speaking.value = false }
    fun shutdown() { tts.shutdown() }
}
