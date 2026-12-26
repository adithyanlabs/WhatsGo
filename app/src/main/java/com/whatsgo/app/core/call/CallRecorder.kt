package com.whatsgo.app.core.call

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentLinkedQueue

internal class CallRecorder(private val context: Context) {
    private val mic = ConcurrentLinkedQueue<ByteArray>()
    private val peer = ConcurrentLinkedQueue<ByteArray>()
    private val temp = File(context.cacheDir, "call_rec_${System.nanoTime()}.wav")
    private var out: RandomAccessFile? = null
    private var job: Job? = null
    private var written = 0L
    private var voiceSamples = 0

    fun micFrame(pcm: ByteArray) {
        mic.add(pcm)
        while (mic.size > MAX_QUEUED) mic.poll()
    }

    fun peerFrame(pcm: ByteArray) {
        peer.add(pcm)
        while (peer.size > MAX_QUEUED) peer.poll()
    }

    fun start(scope: CoroutineScope, seed: VoicemailTaker.Capture? = null) {
        if (job != null) return
        temp.parentFile?.mkdirs()
        val file = RandomAccessFile(temp, "rw")
        file.setLength(0)
        file.write(ByteArray(HEADER_BYTES))
        if (seed != null) {
            file.write(seed.pcm)
            written += seed.pcm.size
            if (seed.hasVoice) voiceSamples = Wav.MIN_VOICE_SAMPLES
        }
        out = file
        job = scope.launch(Dispatchers.IO) {
            var next = System.nanoTime()
            while (isActive) {
                writeFrame(file, mic.poll(), peer.poll())
                next += FRAME_NANOS
                val wait = (next - System.nanoTime()) / 1_000_000
                if (wait > 0) delay(wait) else if (wait < -500) next = System.nanoTime()
            }
        }
    }

    private fun writeFrame(file: RandomAccessFile, mic: ByteArray?, peer: ByteArray?) {
        val bytes = maxOf(mic?.size ?: 0, peer?.size ?: 0, SILENCE_BYTES)
        val mixed = mic?.copyOf(bytes) ?: ByteArray(bytes)
        if (peer != null) Wav.mixInto(mixed, 0, peer)
        if (voiceSamples < Wav.MIN_VOICE_SAMPLES) {
            voiceSamples += (mic?.let { Wav.voiceSamples(it) } ?: 0) + (peer?.let { Wav.voiceSamples(it) } ?: 0)
        }
        file.write(mixed)
        written += bytes
    }

    suspend fun finishTo(dest: File?, requireVoice: Boolean = false): Int? {
        job?.cancelAndJoin()
        job = null
        val file = out ?: return null
        out = null
        return try {
            if (dest == null) return null
            while (mic.isNotEmpty() || peer.isNotEmpty()) writeFrame(file, mic.poll(), peer.poll())
            if (requireVoice && voiceSamples < Wav.MIN_VOICE_SAMPLES) return null
            if (!requireVoice && written < Wav.BYTES_PER_SECOND) return null
            file.seek(0)
            file.write(Wav.header(written.toInt()))
            file.close()
            dest.parentFile?.mkdirs()
            temp.copyTo(dest, overwrite = true)
            Wav.durationSeconds(written)
        } catch (_: Exception) {
            dest?.delete()
            null
        } finally {
            runCatching { file.close() }
            temp.delete()
        }
    }

    private companion object {
        const val HEADER_BYTES = 44
        const val SILENCE_BYTES = 1920
        const val MAX_QUEUED = 12
        const val FRAME_NANOS = 60_000_000L
    }
}
