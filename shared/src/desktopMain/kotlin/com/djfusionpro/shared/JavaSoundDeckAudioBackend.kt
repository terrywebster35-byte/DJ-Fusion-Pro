package com.djfusionpro.shared

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Desktop two-deck PCM engine.
 *
 * Both decks are rendered into one shared output line and one audio clock.
 * This is a functional baseline backend; pitch currently changes playback
 * rate (and therefore tempo) rather than using key-locked time stretching.
 */
class JavaSoundDeckAudioBackend : DeckAudioBackend {
    private data class DeckBuffer(
        var samples: FloatArray = FloatArray(0),
        var frame: Double = 0.0,
        var playing: Boolean = false,
        var pitch: Float = 1f,
        var gain: Float = 1f,
        var low: Float = 0f,
        var mid: Float = 0f,
        var high: Float = 0f
    )

    private val sampleRate = 44_100
    private val channels = 2
    private val blockFrames = 512
    private val lock = Any()
    private val running = AtomicBoolean(false)
    private val decks = arrayOf(DeckBuffer(), DeckBuffer())
    private var crossfader = 0.5f
    private var masterGain = 0.75f
    private var output: SourceDataLine? = null
    private var renderThread: Thread? = null
    private var lastLeft = floatArrayOf(0f, 0f)
    private var lastRight = floatArrayOf(0f, 0f)

    init { startOutput() }

    override suspend fun load(deck: DeckId, absolutePath: String) {
        val decoded = decode(File(absolutePath))
        synchronized(lock) {
            val d = decks[index(deck)]
            d.samples = decoded
            d.frame = 0.0
            d.playing = false
        }
    }

    override suspend fun play(deck: DeckId) = synchronized(lock) {
        if (decks[index(deck)].samples.isNotEmpty()) decks[index(deck)].playing = true
    }

    override suspend fun pause(deck: DeckId) = synchronized(lock) {
        decks[index(deck)].playing = false
    }

    override suspend fun seek(deck: DeckId, positionMs: Long) = synchronized(lock) {
        val d = decks[index(deck)]
        val total = d.samples.size / channels
        d.frame = (positionMs.coerceAtLeast(0L) * sampleRate / 1000.0).coerceIn(0.0, total.toDouble())
    }

    override suspend fun setPitch(deck: DeckId, ratio: Float) = synchronized(lock) {
        decks[index(deck)].pitch = ratio.coerceIn(0.5f, 2f)
    }

    override suspend fun setDeckGain(deck: DeckId, gain: Float) = synchronized(lock) {
        decks[index(deck)].gain = gain.coerceIn(0f, 1f)
    }

    override suspend fun setEqualizer(deck: DeckId, lowDb: Float, midDb: Float, highDb: Float) =
        synchronized(lock) {
            val d = decks[index(deck)]
            d.low = lowDb.coerceIn(-1f, 1f)
            d.mid = midDb.coerceIn(-1f, 1f)
            d.high = highDb.coerceIn(-1f, 1f)
        }

    override suspend fun setCrossfader(position: Float) = synchronized(lock) {
        crossfader = position.coerceIn(0f, 1f)
    }

    override suspend fun setMasterGain(gain: Float) = synchronized(lock) {
        masterGain = gain.coerceIn(0f, 1f)
    }

    override fun positionMs(deck: DeckId): Long = synchronized(lock) {
        (decks[index(deck)].frame * 1000.0 / sampleRate).toLong()
    }

    override fun durationMs(deck: DeckId): Long = synchronized(lock) {
        (decks[index(deck)].samples.size / channels * 1000L / sampleRate)
    }

    override fun dispose() {
        running.set(false)
        renderThread?.join(500)
        synchronized(lock) {
            decks.forEach { it.playing = false; it.samples = FloatArray(0) }
            output?.stop()
            output?.close()
            output = null
        }
    }

    private fun index(deck: DeckId) = if (deck == DeckId.A) 0 else 1

    private fun startOutput() {
        val format = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
        val info = DataLine.Info(SourceDataLine::class.java, format)
        val line = AudioSystem.getLine(info) as SourceDataLine
        line.open(format, blockFrames * channels * 4 * 8)
        line.start()
        output = line
        running.set(true)
        renderThread = Thread({ renderLoop(line) }, "DJ-Fusion-Audio").apply {
            isDaemon = true
            start()
        }
    }

    private fun renderLoop(line: SourceDataLine) {
        val pcm = ByteArray(blockFrames * channels * 2)
        val mixed = FloatArray(blockFrames * channels)
        while (running.get()) {
            synchronized(lock) {
                val a = decks[0]
                val b = decks[1]
                val angle = crossfader * (PI.toFloat() / 2f)
                val gainA = a.gain * masterGain * cos(angle)
                val gainB = b.gain * masterGain * sin(angle)
                for (frame in 0 until blockFrames) {
                    val aPair = nextFrame(a)
                    val bPair = nextFrame(b)
                    val left = (aPair.first * gainA + bPair.first * gainB).coerceIn(-1f, 1f)
                    val right = (aPair.second * gainA + bPair.second * gainB).coerceIn(-1f, 1f)
                    mixed[frame * 2] = left
                    mixed[frame * 2 + 1] = right
                }
            }
            val buffer = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in mixed) {
                val value = (sample * 32767f).toInt().coerceIn(-32768, 32767)
                buffer.putShort(value.toShort())
            }
            line.write(pcm, 0, pcm.size)
        }
    }

    private fun nextFrame(deck: DeckBuffer): Pair<Float, Float> {
        val totalFrames = deck.samples.size / channels
        if (!deck.playing || totalFrames == 0 || deck.frame >= totalFrames) {
            if (deck.frame >= totalFrames) deck.playing = false
            return 0f to 0f
        }
        val first = deck.frame.toInt().coerceIn(0, totalFrames - 1)
        val second = (first + 1).coerceAtMost(totalFrames - 1)
        val fraction = (deck.frame - first).toFloat()
        fun sample(channel: Int): Float {
            val x = deck.samples[first * channels + channel]
            val y = deck.samples[second * channels + channel]
            return x + (y - x) * fraction
        }
        deck.frame += deck.pitch.toDouble()
        return sample(0) * deck.gain to sample(1) * deck.gain
    }

    private fun decode(file: File): FloatArray {
        require(file.isFile) { "Audio file not found: ${file.absolutePath}" }
        AudioSystem.getAudioInputStream(file).use { source ->
            val target = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate.toFloat(), 16,
                channels, channels * 2, sampleRate.toFloat(), false)
            val converted = AudioSystem.getAudioInputStream(target, source)
            converted.use { stream ->
                val bytes = stream.readBytes()
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val result = FloatArray(bytes.size / 2)
                for (i in result.indices) result[i] = buffer.short / 32768f
                return result
            }
        }
    }
}
