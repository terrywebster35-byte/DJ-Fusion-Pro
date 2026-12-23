package com.djfusionpro.shared
import kotlin.math.min

enum class DeckId { A, B }
data class DeckState(
 val title:String="Load a track", val loaded:Boolean=false, val playing:Boolean=false,
 val positionMs:Long=0, val durationMs:Long=0, val bpm:Double?=null, val musicalKey:String?=null,
 val gain:Float=1f, val pitch:Float=1f, val high:Float=0f, val mid:Float=0f, val low:Float=0f,
 val cueMs:Long=0, val loopInMs:Long?=null, val loopOutMs:Long?=null,
 val hotCuesMs:List<Long?> = List(8){null}
)
data class MixerState(val deckA:DeckState=DeckState(),val deckB:DeckState=DeckState(),val crossfader:Float=.5f,val masterGain:Float=.75f) {
 fun deck(id:DeckId)=if(id==DeckId.A) deckA else deckB
 fun updateDeck(id:DeckId, f:(DeckState)->DeckState)=if(id==DeckId.A) copy(deckA=f(deckA)) else copy(deckB=f(deckB))
 fun effectiveGain(id:DeckId):Float { val d=deck(id); val pan=if(id==DeckId.A) 1f-crossfader else crossfader; return min(1f,(d.gain*masterGain*pan*2f).coerceIn(0f,1f)) }
}
class MixerController(initial:MixerState=MixerState()) {
 var state=initial; private set
 fun load(id:DeckId,title:String,durationMs:Long){ state=state.updateDeck(id){it.copy(title=title,loaded=true,playing=false,positionMs=0,durationMs=durationMs)} }
 fun toggle(id:DeckId){ state=state.updateDeck(id){if(it.loaded) it.copy(playing=!it.playing) else it} }
 fun seek(id:DeckId,ms:Long){state=state.updateDeck(id){it.copy(positionMs=ms.coerceIn(0,it.durationMs.coerceAtLeast(0)))}}
 fun setCrossfader(v:Float){state=state.copy(crossfader=v.coerceIn(0f,1f))}
 fun setMaster(v:Float){state=state.copy(masterGain=v.coerceIn(0f,1f))}
 fun setGain(id:DeckId,v:Float){state=state.updateDeck(id){it.copy(gain=v.coerceIn(0f,1f))}}
 fun setPitch(id:DeckId,v:Float){state=state.updateDeck(id){it.copy(pitch=v.coerceIn(.8f,1.2f)}}
}
