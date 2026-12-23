package com.djfusionpro

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.*

data class TrackAnalysis(val bpm: Double?, val musicalKey: String?, val waveform: FloatArray = FloatArray(0), val beatOffsetMs: Long = 0L)

object TrackAnalyzer {
    fun analyze(context: Context, uri: Uri, onWaveform: (FloatArray) -> Unit = {}): TrackAnalysis {
        val samples = decode(context, uri)
        val waveform = buildWaveform(samples)
        onWaveform(waveform)
        if (samples.size < 11025 * 8) return TrackAnalysis(null, null, waveform, 0L)
        val analysisSamples = if (samples.size > 11025 * 60) samples.copyOfRange(0, 11025 * 60) else samples
        val bpm = detectBpm(analysisSamples)
        val phase = bpm?.let { detectBeatOffset(analysisSamples, it) } ?: 0L
        return TrackAnalysis(bpm, detectKey(analysisSamples), waveform, phase)
    }

    private fun decode(context: Context, uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return FloatArray(0)
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            val out = ArrayList<Float>(11025 * 45)
            var inputDone = false
            var outputDone = false
            var sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var outputRate = sourceRate
            var totalFrames = 0
            val maxFrames = sourceRate * 60 * 3
            while (!outputDone && totalFrames < maxFrames) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10000)
                    if (index >= 0) {
                        val buffer = codec.getInputBuffer(index)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(info, 10000)
                if (outputIndex >= 0) {
                    val buffer = codec.getOutputBuffer(outputIndex)
                    if (info.size > 0 && buffer != null) {
                        val outFormat = codec.outputFormat
                        outputRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val pcm = buffer.slice().order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        while (pcm.remaining() >= channels && totalFrames < maxFrames) {
                            var sum = 0f
                            repeat(channels) { sum += pcm.get().toFloat() / 32768f }
                            val mono = sum / channels
                            // Decimate to approximately 11.025 kHz for lightweight analysis.
                            val stride = max(1, outputRate / 11025)
                            if (totalFrames % stride == 0) out.add(mono)
                            totalFrames++
                        }
                    }
                    outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outputIndex, false)
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val changed = codec.outputFormat
                    outputRate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                }
            }
            return out.toFloatArray()
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    private fun buildWaveform(samples: FloatArray, bins: Int = 720): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        val result = FloatArray(bins)
        for (bin in 0 until bins) {
            val start = (bin.toLong() * samples.size / bins).toInt()
            val end = (((bin + 1L) * samples.size / bins).toInt()).coerceAtLeast(start + 1).coerceAtMost(samples.size)
            var peak = 0f
            var sum = 0.0
            for (i in start until end) {
                val value = abs(samples[i])
                if (value > peak) peak = value
                sum += value.toDouble()
            }
            val average = (sum / (end - start).coerceAtLeast(1)).toFloat()
            // Blend peak and average so transients remain visible without making quiet passages disappear.
            result[bin] = (peak * 0.72f + average * 0.28f).coerceIn(0.015f, 1f)
        }
        return result
    }

    private fun detectBpm(x: FloatArray): Double? {
        val rate = 11025
        val frame = 1024
        val hop = 512
        val energy = ArrayList<Double>()
        var offset = 0
        while (offset + frame < x.size) {
            var sum = 0.0
            for (i in 0 until frame) {
                val v = x[offset + i].toDouble()
                sum += v * v
            }
            energy.add(sqrt(sum / frame))
            offset += hop
        }
        if (energy.size < 100) return null
        val novelty = DoubleArray(energy.size)
        for (i in 1 until energy.size) novelty[i] = max(0.0, energy[i] - energy[i - 1])
        val mean = novelty.average()
        for (i in novelty.indices) novelty[i] -= mean
        val minLag = (60.0 * rate / (hop * 200.0)).roundToInt()
        val maxLag = (60.0 * rate / (hop * 60.0)).roundToInt().coerceAtMost(novelty.size / 2)
        var bestLag = -1
        var best = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var score = 0.0
            for (i in lag until novelty.size) score += novelty[i] * novelty[i - lag]
            if (score > best) { best = score; bestLag = lag }
        }
        if (bestLag <= 0 || best <= 0.0) return null
        var bpm = 60.0 * rate / (hop * bestLag)
        while (bpm < 70.0) bpm *= 2.0
        while (bpm > 180.0) bpm /= 2.0
        return if (bpm in 70.0..180.0) (bpm * 10.0).roundToInt() / 10.0 else null
    }


    // Estimate the track's first strong beat phase from the onset envelope.
    // This is a practical beat-grid anchor, not a manually corrected DJ beat grid.
    private fun detectBeatOffset(x: FloatArray, bpm: Double): Long {
        val rate = 11025
        val frame = 1024
        val hop = 512
        val energy = ArrayList<Double>()
        var offset = 0
        while (offset + frame < x.size) {
            var sum = 0.0
            for (i in 0 until frame) {
                val v = x[offset + i].toDouble()
                sum += v * v
            }
            energy.add(sqrt(sum / frame))
            offset += hop
        }
        if (energy.size < 8) return 0L
        val novelty = DoubleArray(energy.size)
        for (i in 1 until energy.size) novelty[i] = max(0.0, energy[i] - energy[i - 1])
        val period = (60.0 * rate / (hop * bpm)).roundToInt().coerceAtLeast(1)
        val search = min(period, novelty.size)
        var bestPhase = 0
        var bestScore = Double.NEGATIVE_INFINITY
        for (phase in 0 until search) {
            var score = 0.0
            var count = 0
            var i = phase
            while (i < novelty.size) {
                score += novelty[i]
                count++
                i += period
            }
            if (count > 0 && score / count > bestScore) {
                bestScore = score / count
                bestPhase = phase
            }
        }
        return (bestPhase.toLong() * hop * 1000L / rate).coerceAtLeast(0L)
    }

    private fun detectKey(x: FloatArray): String? {
        val sampleRate = 11025.0
        val size = 4096
        val chroma = DoubleArray(12)
        var frames = 0
        val hop = 8192
        var start = 0
        while (start + size < x.size) {
            val re = DoubleArray(size)
            val im = DoubleArray(size)
            for (i in 0 until size) {
                val window = 0.5 - 0.5 * cos(2.0 * PI * i / (size - 1))
                re[i] = x[start + i] * window
            }
            fft(re, im)
            for (bin in 2 until size / 2) {
                val hz = bin * sampleRate / size
                if (hz < 55.0 || hz > 2000.0) continue
                val midi = (69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)).roundToInt()
                val pitchClass = ((midi % 12) + 12) % 12
                chroma[pitchClass] += hypot(re[bin], im[bin])
            }
            frames++
            start += hop
        }
        if (frames == 0 || chroma.sum() <= 0.0) return null
        val major = doubleArrayOf(6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88)
        val minor = doubleArrayOf(6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17)
        val names = arrayOf("C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B")
        val mean = chroma.average()
        val norm = chroma.map { it - mean }
        var best = Double.NEGATIVE_INFINITY
        var result: String? = null
        for (root in 0..11) {
            for (mode in 0..1) {
                val profile = if (mode == 0) major else minor
                var score = 0.0
                for (i in 0..11) score += norm[(i + root) % 12] * profile[i]
                if (score > best) {
                    best = score
                    result = names[root] + if (mode == 0) " major" else " minor"
                }
            }
        }
        return result
    }

    private fun fft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wr0 = cos(angle); val wi0 = sin(angle)
            var base = 0
            while (base < n) {
                var wr = 1.0; var wi = 0.0
                for (k in 0 until len / 2) {
                    val u = base + k
                    val v = u + len / 2
                    val vr = real[v] * wr - imag[v] * wi
                    val vi = real[v] * wi + imag[v] * wr
                    real[v] = real[u] - vr; imag[v] = imag[u] - vi
                    real[u] += vr; imag[u] += vi
                    val nextWr = wr * wr0 - wi * wi0
                    wi = wr * wi0 + wi * wr0
                    wr = nextWr
                }
                base += len
            }
            len = len shl 1
        }
    }
}
