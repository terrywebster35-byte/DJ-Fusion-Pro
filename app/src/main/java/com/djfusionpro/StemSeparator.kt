package com.djfusionpro

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FileInputStream
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

object StemSeparator {
    private const val MODEL_URL = "https://huggingface.co/adefossez/HTDemucs-6s/resolve/3c5ee475be622df764938de97e4281a7b07ffa58/5c90dfd2.safetensors"
    private const val MODEL_SHA = "d2a1745f0744721f6b8ca5bf469b67c651ea5ed1b52998cab033b2158609d411"
    private val cancelled = AtomicBoolean(false)
    data class Result(val vocals: File, val instrumental: File)

    fun cancel() {
        cancelled.set(true)
        NativeEngine.cancel()
    }

    fun separate(context: Context, uri: Uri, progress: (Int, String) -> Unit): Result {
        cancelled.set(false)
        val root = File(context.cacheDir, "stems").apply { mkdirs() }
        val model = File(context.filesDir, "htdemucs_6s.safetensors")
        if (!model.exists() || sha256(model) != MODEL_SHA) {
            val tmp = File(context.filesDir, model.name + ".part")
            URL(MODEL_URL).openStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var total = 0L
                    while (true) {
                        check(!cancelled.get()) { "Separation cancelled" }
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        total += count
                        progress((total * 100 / 55_000_000L).toInt().coerceIn(0, 99), "Downloading AI model")
                    }
                }
            }
            check(sha256(tmp) == MODEL_SHA) { "AI model checksum failed" }
            if (!tmp.renameTo(model)) {
                tmp.copyTo(model, overwrite = true)
                tmp.delete()
            }
        }

        val raw = File(root, "input.f32")
        val prepared = File(root, "prepared.f32")
        val outputDir = File(root, "separated").apply { mkdirs() }
        val inputRate = decodeToFloat(context, uri, raw) { value -> progress(value, "Preparing track") }
        NativeEngine.loadModel(model.absolutePath)
        NativeEngine.prepareInput(raw.absolutePath, inputRate, 2, prepared.absolutePath) { fraction, stage ->
            if (!cancelled.get()) progress((fraction * 100).toInt(), stage)
            !cancelled.get()
        }
        // One segment at a time keeps peak memory lower on phones.
        // Use more parallel segments on phones with enough physical RAM.
        // The engine still distributes each segment's maths across CPU cores.
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val totalRamGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val segmentThreads = when {
            totalRamGb >= 12.0 -> 3
            totalRamGb >= 8.0 -> 2
            else -> 1
        }
        progress(0, "Starting parallel AI processing")
        NativeEngine.separate(
            prepared.absolutePath,
            outputDir.absolutePath,
            setOf("drums", "bass", "other", "vocals", "guitar", "piano"),
            segmentThreads
        ) { fraction, stage ->
            if (!cancelled.get()) progress((fraction * 100).toInt(), stage)
            !cancelled.get()
        }

        val vocals = File(outputDir, "vocals.wav")
        val instrumental = File(outputDir, "instrumental.wav")
        combineInstrumental(outputDir, instrumental)
        check(vocals.exists() && instrumental.exists()) { "Stem files were not created" }
        return Result(vocals, instrumental)
    }

    private fun decodeToFloat(context: Context, uri: Uri, target: File, progress: (Int) -> Unit): Int {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = index
                    format = candidate
                    break
                }
            }
            require(track >= 0 && format != null) { "No supported audio track" }
            extractor.selectTrack(track)
            val sourceFormat = format!!
            val sampleRate = sourceFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = sourceFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val duration = sourceFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            codec = MediaCodec.createDecoderByType(sourceFormat.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(sourceFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val frameBytes = ByteArray(8)
            val frame = ByteBuffer.wrap(frameBytes).order(ByteOrder.LITTLE_ENDIAN)
            BufferedOutputStream(FileOutputStream(target), 256 * 1024).use { stream ->
                while (!outputDone) {
                    check(!cancelled.get()) { "Separation cancelled" }
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex)!!
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outputIndex = codec.dequeueOutputBuffer(info, 10000)
                    if (outputIndex >= 0) {
                        val output = codec.getOutputBuffer(outputIndex)
                        if (info.size > 0 && output != null) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val pcm = output.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            while (pcm.remaining() >= channels) {
                                val left: Float
                                val right: Float
                                if (channels == 1) {
                                    left = pcm.get().toFloat() / 32768f
                                    right = left
                                } else {
                                    left = pcm.get().toFloat() / 32768f
                                    right = pcm.get().toFloat() / 32768f
                                    repeat(channels - 2) { pcm.get() }
                                }
                                frame.clear()
                                frame.putFloat(left)
                                frame.putFloat(right)
                                stream.write(frameBytes)
                            }
                        }
                        outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                        val time = extractor.sampleTime.coerceAtLeast(0L)
                        progress((time * 100 / duration).toInt().coerceIn(0, 99))
                    } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        // The decoder output is PCM; the source sample rate is passed to the resampler.
                    }
                }
            }
            return sampleRate
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    private fun combineInstrumental(directory: File, target: File) {
        val names = listOf("drums.wav", "bass.wav", "other.wav", "guitar.wav", "piano.wav")
        val files = names.map { File(directory, it) }
        require(files.all { it.exists() && it.length() >= 44L }) { "One or more instrumental stems are missing or empty" }
        val dataBytes = files.minOf { it.length() - 44L }
        require(dataBytes <= 0xFFFFFFFFL - 36L) { "Instrumental mix is too large for WAV output" }
        val header = ByteArray(44)
        FileInputStream(files.first()).use { input ->
            var remaining = 44
            while (remaining > 0) {
                val count = input.read(header, 44 - remaining, remaining)
                require(count > 0) { "Invalid WAV header in instrumental stem" }
                remaining -= count
            }
        }
        val riffSize = 36L + dataBytes
        for (index in 0..3) {
            header[4 + index] = (riffSize ushr (8 * index)).toByte()
            header[40 + index] = (dataBytes ushr (8 * index)).toByte()
        }
        val inputs = files.map { file ->
            FileInputStream(file).apply {
                var skipped = 0L
                while (skipped < 44L) {
                    val count = skip(44L - skipped)
                    if (count <= 0L) error("Could not seek past WAV header")
                    skipped += count
                }
            }
        }
        try {
            FileOutputStream(target).use { output ->
                output.write(header)
                val blockBytes = 64 * 1024
                val buffers = Array(files.size) { ByteArray(blockBytes) }
                val mixed = ByteArray(blockBytes)
                var remaining = dataBytes
                while (remaining > 0L) {
                    val count = minOf(blockBytes.toLong(), remaining).toInt()
                    for (index in inputs.indices) {
                        var read = 0
                        while (read < count) {
                            val n = inputs[index].read(buffers[index], read, count - read)
                            require(n > 0) { "Unexpected end of instrumental stem" }
                            read += n
                        }
                    }
                    var offset = 0
                    while (offset + 1 < count) {
                        var sum = 0
                        for (index in buffers.indices) {
                            val lo = buffers[index][offset].toInt() and 0xFF
                            val hi = buffers[index][offset + 1].toInt()
                            sum += (hi shl 8) or lo
                        }
                        val sample = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        mixed[offset] = sample.toByte()
                        mixed[offset + 1] = (sample shr 8).toByte()
                        offset += 2
                    }
                    output.write(mixed, 0, count)
                    remaining -= count.toLong()
                }
            }
        } finally {
            inputs.forEach { try { it.close() } catch (_: Exception) {} }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
