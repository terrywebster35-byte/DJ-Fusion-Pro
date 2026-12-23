package com.djfusionpro.shared
import kotlin.test.Test
import kotlin.test.assertEquals
class MixerControllerTest {
 @Test fun crossfaderClamps(){val c=MixerController();c.setCrossfader(2f);assertEquals(1f,c.state.crossfader)}
 @Test fun seekClamps(){val c=MixerController();c.load(DeckId.A,"x.wav",1000);c.seek(DeckId.A,1500);assertEquals(1000L,c.state.deckA.positionMs)}
 @Test fun unloadedDeckCannotPlay(){val c=MixerController();c.toggle(DeckId.A);assertEquals(false,c.state.deckA.playing)}
 @Test fun crossfaderRoutes(){val c=MixerController();c.setCrossfader(0f);assertEquals(1f,c.state.effectiveGain(DeckId.A));assertEquals(0f,c.state.effectiveGain(DeckId.B))}
}
