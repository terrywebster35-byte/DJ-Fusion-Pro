package com.djfusionpro.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MixerControllerTest {
    @Test fun crossfaderClamps() {
        val c = MixerController()
        c.setCrossfader(2f)
        assertEquals(1f, c.state.crossfader)
    }

    @Test fun seekClampsToTrackDuration() {
        val c = MixerController()
        c.load(DeckId.A, "x.wav", 1_000)
        c.seek(DeckId.A, 1_500)
        assertEquals(1_000L, c.state.deckA.positionMs)
        c.seek(DeckId.A, -50)
        assertEquals(0L, c.state.deckA.positionMs)
    }

    @Test fun unloadedDeckCannotPlay() {
        val c = MixerController()
        c.toggle(DeckId.A)
        assertFalse(c.state.deckA.playing)
    }

    @Test fun crossfaderRoutesDecksAtEndpoints() {
        val c = MixerController()
        c.setCrossfader(0f)
        assertEquals(0.75f, c.state.effectiveGain(DeckId.A), 0.0001f)
        assertEquals(0f, c.state.effectiveGain(DeckId.B), 0.0001f)
        c.setCrossfader(1f)
        assertEquals(0f, c.state.effectiveGain(DeckId.A), 0.0001f)
        assertEquals(0.75f, c.state.effectiveGain(DeckId.B), 0.0001f)
    }

    @Test fun hotCueStoresAndReturnsToPosition() {
        val c = MixerController()
        c.load(DeckId.B, "track.wav", 20_000)
        c.seek(DeckId.B, 4_250)
        c.setHotCue(DeckId.B, 2)
        c.seek(DeckId.B, 9_000)
        c.triggerHotCue(DeckId.B, 2)
        assertEquals(4_250L, c.state.deckB.positionMs)
    }

    @Test fun loopOnlyEnablesWhenOutIsAfterIn() {
        val c = MixerController()
        c.load(DeckId.A, "track.wav", 20_000)
        c.seek(DeckId.A, 2_000)
        c.setLoopIn(DeckId.A)
        c.setLoopOut(DeckId.A)
        assertFalse(c.state.deckA.loopEnabled)
        c.seek(DeckId.A, 6_000)
        c.setLoopOut(DeckId.A)
        assertTrue(c.state.deckA.loopEnabled)
        assertEquals(2_000L, c.state.deckA.loopInMs)
        assertEquals(6_000L, c.state.deckA.loopOutMs)
    }

    @Test fun eqValuesAreClamped() {
        val c = MixerController()
        c.setEq(DeckId.A, -2f, 0.25f, 2f)
        assertEquals(-1f, c.state.deckA.low)
        assertEquals(0.25f, c.state.deckA.mid)
        assertEquals(1f, c.state.deckA.high)
    }
}
