package com.whatsgo.app.core.call

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.whatsgo.app.core.ChatSession
import com.whatsgo.app.core.VoicemailRecordingSettings
import engine.VoicemailPromptListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal object Wav {
    const val RATE = 16_000
    const val BYTES_PER_SECOND = RATE * 2

    fun durationSeconds(bytes: Long): Int =
        if (bytes <= 0) 0 else (bytes / BYTES_PER_SECOND).toInt().coerceAtLeast(1)

    fun voiceSamples(pcm: ByteArray, length: Int = pcm.size): Int {
        val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        var audible = 0
        repeat(length / 2) {
            if (abs(samples.short.toInt()) >= 128) audible++
        }
        return audible
    }

    fun mixInto(target: ByteArray, offset: Int, pcm: ByteArray, length: Int = pcm.size) {
        val src = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val dst = ByteBuffer.wrap(target).order(ByteOrder.LITTLE_ENDIAN)
        repeat(length / 2) {
            val pos = offset + it * 2
            val sum = dst.getShort(pos) + src.short
            dst.putShort(pos, sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }
    }

    fun mixVoicemailGreeting(target: ByteArray, offset: Int, greeting: ByteArray, length: Int) {
        val caller = ByteBuffer.wrap(target).order(ByteOrder.LITTLE_ENDIAN)
        val prompt = ByteBuffer.wrap(greeting).order(ByteOrder.LITTLE_ENDIAN)
        val samples = length / 2
        val blockSamples = RATE / 100
        var gain = 1.0
        for (start in 0 until samples step blockSamples) {
            val end = minOf(start + blockSamples, samples)
            var headroom = 1.0
            var audible = 0
            for (i in start until end) {
                val voice = caller.getShort(offset + i * 2).toInt()
                val local = prompt.getShort(i * 2).toInt()
                if (abs(voice) >= 128) audible++
                if (local > 0) headroom = minOf(headroom, (32767 - voice).toDouble() / local)
                if (local < 0) headroom = minOf(headroom, (-32768 - voice).toDouble() / local)
            }
            // Keep caller gain fixed. Duck the greeting quickly and release smoothly,
            // using the remaining headroom across the block to avoid clipping.
            val targetGain = if (audible >= 8) minOf(headroom, 0.15) else headroom
            gain = minOf(gain, targetGain)
            for (i in start until end) {
                val pos = offset + i * 2
                val local = (prompt.getShort(i * 2) * gain).toInt()
                caller.putShort(pos, (caller.getShort(pos) + local).toShort())
                gain = minOf(targetGain, gain + 0.002)
            }
        }
    }

    // Require a small amount of actual caller audio, excluding silence and single-sample noise.
    const val MIN_VOICE_SAMPLES = RATE / 100

    fun header(dataLen: Int, rate: Int = RATE): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
        header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        header.putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(dataLen)
        return header.array()
    }

    fun write(file: File, pcm: ByteArray, rate: Int = RATE) {
        file.parentFile?.mkdirs()
        file.outputStream().use { it.write(header(pcm.size, rate)); it.write(pcm) }
    }

    fun readPcm16k(file: File): ByteArray? = runCatching {
        val bytes = file.readBytes()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 44 || String(bytes, 0, 4) != "RIFF") return null
        var pos = 12
        var channels = 1
        var rate = RATE
        var bits = 16
        var dataStart = -1
        var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val len = bb.getInt(pos + 4)
            if (id == "fmt ") {
                channels = bb.getShort(pos + 10).toInt().coerceAtLeast(1)
                rate = bb.getInt(pos + 12)
                bits = bb.getShort(pos + 22).toInt()
            } else if (id == "data") {
                dataStart = pos + 8
                dataLen = if (len < 0 || dataStart + len > bytes.size) bytes.size - dataStart else len
                break
            }
            pos += 8 + len + (len and 1)
        }
        if (dataStart < 0 || bits != 16) return null
        val frames = dataLen / (2 * channels)
        val mono = ShortArray(frames) { i ->
            var sum = 0
            for (c in 0 until channels) sum += bb.getShort(dataStart + (i * channels + c) * 2)
            (sum / channels).toShort()
        }
        val outCount = (frames.toLong() * RATE / rate).toInt()
        val out = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until outCount) {
            val src = i.toDouble() * rate / RATE
            val a = src.toInt().coerceAtMost(frames - 1)
            val b = (a + 1).coerceAtMost(frames - 1)
            val f = src - a
            out.putShort((mono[a] * (1 - f) + mono[b] * f).toInt().toShort())
        }
        out.array()
    }.getOrNull()
}

object VoicemailGreeting {
    private const val MAX_RECORD_SEC = 30
    private const val MAX_IMPORT_SEC = 30

    internal fun dir(context: Context) = File(context.filesDir, "voicemail")

    fun file(context: Context) = File(dir(context), "greeting.wav")

    fun exists(context: Context) = file(context).let { it.exists() && it.length() > 44 }

    fun delete(context: Context) { file(context).delete() }

    fun seconds(context: Context): Int = if (exists(context)) ((file(context).length() - 44) / (Wav.RATE * 2)).toInt() else 0

    fun defaultText(context: Context) = context.getString(com.whatsgo.app.R.string.voicemail_default_greeting)

    internal suspend fun importAudio(context: Context, uri: Uri, session: ChatSession): Boolean = withContext(Dispatchers.IO) {
        if (!session.acceptsAccountData) return@withContext false
        val pcm = runCatching { decodeTo16k(context, uri) }.getOrNull()
        pcm != null && pcm.size >= 3200 && session.withGreetingWrite { Wav.write(file(context), pcm) } != null
    }

    private fun decodeTo16k(context: Context, uri: Uri): ByteArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; format = f; break }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val mono = ByteArrayOutputStream()
            var monoCount = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone && monoCount < MAX_IMPORT_SEC * rate) {
                if (!inputDone) {
                    val ix = codec.dequeueInputBuffer(10_000)
                    if (ix >= 0) {
                        val buf = codec.getInputBuffer(ix) ?: return null
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ix, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ix, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val ox = codec.dequeueOutputBuffer(info, 10_000)
                if (ox >= 0) {
                    val out = codec.getOutputBuffer(ox) ?: return null
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    val shorts = out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val frames = shorts.remaining() / channels
                    val bytes = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (f in 0 until frames) {
                        var sum = 0
                        for (c in 0 until channels) sum += shorts.get()
                        bytes.putShort((sum / channels).toShort())
                    }
                    mono.write(bytes.array())
                    monoCount += frames
                    codec.releaseOutputBuffer(ox, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (ox == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = codec.outputFormat
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                }
            }
            val src = ByteBuffer.wrap(mono.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val inCount = minOf(src.remaining(), MAX_IMPORT_SEC * rate)
            if (inCount <= 0 || rate <= 0) return null
            val outCount = (inCount.toLong() * Wav.RATE / rate).toInt()
            val out = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until outCount) {
                val pos = i.toDouble() * rate / Wav.RATE
                val a = pos.toInt().coerceAtMost(inCount - 1)
                val b = (a + 1).coerceAtMost(inCount - 1)
                val frac = pos - a
                out.putShort((src.get(a) * (1 - frac) + src.get(b) * frac).toInt().toShort())
            }
            return out.array()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    internal suspend fun synthesize(context: Context, text: String, session: ChatSession): Boolean = withContext(Dispatchers.Main) {
        if (!session.acceptsAccountData) return@withContext false
        val tmp = File(context.cacheDir, "voicemail_tts_${System.nanoTime()}.wav")
        var engine: TextToSpeech? = null
        try {
            val done = withTimeoutOrNull(25_000L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    engine = TextToSpeech(context.applicationContext) { status ->
                        val tts = engine
                        if (status != TextToSpeech.SUCCESS || tts == null) {
                            if (cont.isActive) cont.resume(false)
                            return@TextToSpeech
                        }
                        tts.language = Locale.getDefault()
                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(true) }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(false) }
                        })
                        val result = session.withGreetingWrite {
                            tts.synthesizeToFile(text, Bundle(), tmp, "voicemail")
                        }
                        if (result != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
                    }
                }
            } ?: false
            done && withContext(Dispatchers.IO) {
                val pcm = Wav.readPcm16k(tmp)
                pcm != null && pcm.size >= 3200 && session.withGreetingWrite { Wav.write(file(context), pcm) } != null
            }
        } finally {
            runCatching { engine?.shutdown() }
            tmp.delete()
        }
    }

    class Recorder(private val context: Context, private val session: ChatSession) {
        private var record: AudioRecord? = null
        private var job: Job? = null
        private val data = ByteArrayOutputStream()

        @SuppressLint("MissingPermission")
        fun start(scope: CoroutineScope, onLimit: () -> Unit): Boolean {
            if (!session.acceptsAccountData) return false
            val min = AudioRecord.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC, Wav.RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192)
                )
            }.getOrNull() ?: return false
            if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
            record = rec
            rec.startRecording()
            job = scope.launch(Dispatchers.IO) {
                val buf = ByteArray(3200)
                val limit = Wav.RATE * 2 * MAX_RECORD_SEC
                while (isActive && session.acceptsAccountData && data.size() < limit) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) synchronized(data) { data.write(buf, 0, n) }
                }
                if (isActive && session.acceptsAccountData) withContext(Dispatchers.Main) { onLimit() }
            }
            return true
        }

        fun stop(): Boolean {
            job?.cancel(); job = null
            record?.let { runCatching { it.stop() }; it.release() }
            record = null
            val pcm = synchronized(data) { data.toByteArray() }
            if (pcm.size < Wav.RATE) return false
            return session.withGreetingWrite { Wav.write(file(context), pcm) } != null
        }

        fun cancel() {
            job?.cancel(); job = null
            record?.let { runCatching { it.stop() }; it.release() }
            record = null
        }
    }
}

internal class VoicemailTaker(
    private val session: ChatSession,
    private val callId: String,
    private val settings: VoicemailRecordingSettings,
    private val greeting: ByteArray?
) {
    data class Capture(val pcm: ByteArray, val hasVoice: Boolean)

    private val data = Any()
    private val caller = ByteArrayOutputStream()
    private var playedGreetingBytes = 0
    private var greetingOffset = 0
    private var voiceSamples = 0
    private val maxBytes = Wav.BYTES_PER_SECOND.toLong() * settings.maxSeconds
    private var stopped = false
    private var promptJob: Job? = null
    private var limitJob: Job? = null
    val recordImmediately = settings.recordFromAnswer || (greeting == null && !settings.beep)

    fun onFrame(pcm: ByteArray) {
        synchronized(data) {
            val length = minOf((pcm.size and -2).toLong(), maxBytes - caller.size()).toInt()
            if (stopped || length <= 0) return
            caller.write(pcm, 0, length)
            if (voiceSamples < Wav.MIN_VOICE_SAMPLES) voiceSamples += Wav.voiceSamples(pcm, length)
        }
    }

    fun start(scope: CoroutineScope, onLimit: () -> Unit) {
        fun startLimit() {
            limitJob = scope.launch {
                delay(settings.maxSeconds * 1000L)
                onLimit()
            }
        }
        if (recordImmediately) startLimit()
        if (greeting == null && !settings.beep) return
        promptJob = scope.launch {
            val played = withContext(Dispatchers.IO) {
                val listener = if (greeting != null && settings.includeGreeting) {
                    VoicemailPromptListener { bytes ->
                        synchronized(data) {
                            if (!stopped) {
                                if (playedGreetingBytes == 0 && settings.recordFromAnswer) greetingOffset = caller.size()
                                playedGreetingBytes = bytes.toInt()
                            }
                        }
                    }
                } else null
                session.playCallVoicemailPrompt(callId, greeting, if (settings.beep) beep() else null, listener)
            }
            if (!played) onLimit()
            else if (!recordImmediately) startLimit()
        }
    }

    fun stop(): Capture {
        promptJob?.cancel()
        limitJob?.cancel()
        session.stopCallVoicemailPrompt(callId)
        return synchronized(data) {
            stopped = true
            val message = caller.toByteArray()
            val pcm = when {
                greeting == null || playedGreetingBytes == 0 -> message
                settings.recordFromAnswer -> {
                    val greetingBytes = minOf(playedGreetingBytes.toLong(), maxBytes - greetingOffset).toInt()
                    message.copyOf(maxOf(message.size, greetingOffset + greetingBytes)).also {
                        Wav.mixVoicemailGreeting(it, greetingOffset, greeting, greetingBytes)
                    }
                }
                else -> ByteArray(playedGreetingBytes + message.size).also {
                    greeting.copyInto(it, endIndex = playedGreetingBytes)
                    message.copyInto(it, destinationOffset = playedGreetingBytes)
                }
            }
            Capture(pcm, voiceSamples >= Wav.MIN_VOICE_SAMPLES)
        }
    }

    private fun beep(): ByteArray {
        val n = Wav.RATE * 450 / 1000
        val out = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val fade = minOf(1.0, minOf(i, n - i) / 400.0)
            out.putShort((sin(2 * PI * 880 * i / Wav.RATE) * 9000 * fade).toInt().toShort())
        }
        return out.array()
    }
}
