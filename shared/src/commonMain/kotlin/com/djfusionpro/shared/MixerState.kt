package com.djfusionpro.shared

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class DeckId { A, B }

data class DeckState(
    val title: String = "Load a track",
    val loaded: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bpm: Double? = null,
    val musicalKey: String? = null,
    val gain: Float = 1f,
    val pitch: Float = 1f,
    val high: Float = 0f,
    val mid: Float = 0f,
    val low: Float = 0f,
    val filter: Float = 0f,
    val cueMs: Long = 0L,
    val loopInMs: Long? = null,
    val loopOutMs: Long? = null,
    val loopEnabled: Boolean = false,
    val hotCuesMs: List<Long?> = List(8) { null }
)

data class MixerState(
    val deckA: DeckState = DeckState(),
    val deckB: DeckState = DeckState(),
    val crossfader: Float = 0.5f,
    val masterGain: Float = 0.75f
) {
    fun deck(id: DeckId): DeckState = if (id == DeckId.A) deckA else deckB

    fun updateDeck(id: DeckId, transform: (DeckState) -> DeckState): MixerState =
        if (id == DeckId.A) copy(deckA = transform(deckA)) else copy(deckB = transform(deckB))

    /**
     * Constant-power crossfade: the two deck gains are cosine/sine curves.
     * Master and channel gain are applied after the crossfade law.
     */
    fun effectiveGain(id: DeckId): Float {
        val angle = crossfader.coerceIn(0f, 1f) * (PI.toFloat() / 2f)
        val crossfadeGain = if (id == DeckId.A) cos(angle) else sin(angle)
        return (deck(id).gain.coerceIn(0f, 1f) *
            masterGain.coerceIn(0f, 1f) * crossfadeGain).coerceIn(0f, 1f)
    }
}

class MixerController(initial: MixerState = MixerState()) {
    var state: MixerState = initial
        private set

    fun load(id: DeckId, title: String, durationMs: Long) {
        state = state.updateDeck(id) {
            it.copy(
                title = title,
                loaded = true,
                playing = false,
                positionMs = 0L,
                durationMs = durationMs.coerceAtLeast(0L),
                cueMs = 0L,
                loopInMs = null,
                loopOutMs = null,
                loopEnabled = false,
                hotCuesMs = List(8) { null }
            )
        }
    }

    fun unload(id: DeckId) {
        state = state.updateDeck(id) { DeckState() }
    }

    fun setPlaying(id: DeckId, playing: Boolean) {
        state = state.updateDeck(id) { if (it.loaded) it.copy(playing = playing) else it }
    }

    fun toggle(id: DeckId) = setPlaying(id, !state.deck(id).playing)

    fun seek(id: DeckId, ms: Long) {
        state = state.updateDeck(id) {
            it.copy(positionMs = ms.coerceIn(0L, it.durationMs))
        }
    }

    fun setPositionFromAudio(id: DeckId, ms: Long) = seek(id, ms)

    fun setCrossfader(value: Float) {
        state = state.copy(crossfader = value.coerceIn(0f, 1f))
    }

    fun setMaster(value: Float) {
        state = state.copy(masterGain = value.coerceIn(0f, 1f))
    }

    fun setGain(id: DeckId, value: Float) = update(id) { it.copy(gain = value.coerceIn(0f, 1f)) }
    fun setPitch(id: DeckId, ratio: Float) = update(id) { it.copy(pitch = ratio.coerceIn(0.5f, 2f)) }
    fun setEq(id: DeckId, low: Float, mid: Float, high: Float) = update(id) {
        it.copy(low = low.coerceIn(-1f, 1f), mid = mid.coerceIn(-1f, 1f), high = high.coerceIn(-1f, 1f))
    }
    fun setFilter(id: DeckId, value: Float) = update(id) { it.copy(filter = value.coerceIn(-1f, 1f)) }

    fun setCue(id: DeckId) = update(id) { it.copy(cueMs = it.positionMs) }
    fun returnToCue(id: DeckId) = seek(id, state.deck(id).cueMs)

    fun setHotCue(id: DeckId, index: Int) {
        require(index in 0..7)
        update(id) { deck ->
            deck.copy(hotCuesMs = deck.hotCuesMs.toMutableList().also { it[index] = deck.positionMs })
        }
    }

    fun triggerHotCue(id: DeckId, index: Int) {
        require(index in 0..7)
        state.deck(id).hotCuesMs[index]?.let { seek(id, it) }
    }

    fun setLoopIn(id: DeckId) = update(id) { it.copy(loopInMs = it.positionMs, loopEnabled = false) }
    fun setLoopOut(id: DeckId) = update(id) { deck ->
        val start = deck.loopInMs
        if (start != null && deck.positionMs > start) deck.copy(loopOutMs = deck.positionMs, loopEnabled = true)
        else deck
    }
    fun toggleLoop(id: DeckId) = update(id) { deck ->
        if (deck.loopInMs != null && deck.loopOutMs != null) deck.copy(loopEnabled = !deck.loopEnabled) else deck
    }

    private fun update(id: DeckId, transform: (DeckState) -> DeckState) {
        state = state.updateDeck(id, transform)
    }
}
