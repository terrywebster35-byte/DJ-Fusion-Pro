package com.djfusionpro.shared

/**
 * Contract for platform-native audio implementations.
 * Implementations must mix both decks on one clock; UI state is not an audio engine.
 */
interface DeckAudioBackend {
    suspend fun load(deck: DeckId, absolutePath: String)
    suspend fun play(deck: DeckId)
    suspend fun pause(deck: DeckId)
    suspend fun seek(deck: DeckId, positionMs: Long)
    suspend fun setPitch(deck: DeckId, ratio: Float)
    suspend fun setDeckGain(deck: DeckId, gain: Float)
    suspend fun setEqualizer(deck: DeckId, lowDb: Float, midDb: Float, highDb: Float)
    suspend fun setCrossfader(position: Float)
    suspend fun setMasterGain(gain: Float)
    fun positionMs(deck: DeckId): Long
    fun durationMs(deck: DeckId): Long
    fun dispose()
}
