package com.djfusionpro.shared
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable fun FusionMixer() {
 var state by remember { mutableStateOf(MixerState()) }
 MaterialTheme(colorScheme=darkColorScheme(background=FusionTheme.background,surface=FusionTheme.panel,primary=FusionTheme.deckA,onBackground=FusionTheme.text,onSurface=FusionTheme.text)) {
  Column(Modifier.fillMaxSize().background(FusionTheme.background).padding(8.dp)) {
   Row(Modifier.fillMaxWidth().background(FusionTheme.panel2).padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
    Text("DJ FUSION PRO",fontWeight=FontWeight.Bold,letterSpacing=2.sp); Spacer(Modifier.weight(1f)); Text("2 DECK",color=FusionTheme.muted,fontSize=11.sp)
   }
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth().height(54.dp).background(FusionTheme.panel).padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
    Text("A",color=FusionTheme.deckA); Spacer(Modifier.weight(1f)); Text("DUAL WAVEFORM DISPLAY",color=FusionTheme.muted,fontSize=10.sp); Spacer(Modifier.weight(1f)); Text("B",color=FusionTheme.deckB)
   }
   Spacer(Modifier.height(8.dp))
   Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    DeckPanel("A",FusionTheme.deckA,state.deckA,Modifier.weight(1.52f)){state=state.copy(deckA=it)}
    MixerPanel(state,Modifier.weight(1.08f)){state=it}
    DeckPanel("B",FusionTheme.deckB,state.deckB,Modifier.weight(1.52f)){state=state.copy(deckB=it)}
   }
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth().background(FusionTheme.panel).padding(10.dp)){Text("MUSIC LIBRARY / PLAYLIST",fontWeight=FontWeight.Bold);Spacer(Modifier.weight(1f));Text("LOCAL AUDIO",color=FusionTheme.muted,fontSize=10.sp)}
  }
 }
}
@Composable private fun DeckPanel(name:String,accent:Color,d:DeckState,modifier:Modifier,change:(DeckState)->Unit){
 Column(modifier.fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(FusionTheme.panel).border(1.dp,FusionTheme.line,RoundedCornerShape(10.dp)).padding(9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
  Row(verticalAlignment=Alignment.CenterVertically){Text("DECK $name",color=accent,fontWeight=FontWeight.Bold);Spacer(Modifier.weight(1f));Text(d.bpm?.let{"%.1f BPM".format(it)}?:"BPM —",color=FusionTheme.muted,fontSize=9.sp)}
  Spacer(Modifier.height(8.dp))
  Box(Modifier.size(105.dp).clip(CircleShape).background(Color(0xFF090A0C)).border(6.dp,FusionTheme.line,CircleShape),contentAlignment=Alignment.Center){Box(Modifier.size(40.dp).clip(CircleShape).background(accent),contentAlignment=Alignment.Center){Text(name,color=Color.Black,fontWeight=FontWeight.Black)}}
  Text(d.title,color=FusionTheme.text,maxLines=1,fontSize=11.sp)
  Slider(value=if(d.durationMs>0)d.positionMs.toFloat()/d.durationMs else 0f,onValueChange={change(d.copy(positionMs=(it*d.durationMs).toLong()))},enabled=d.loaded)
  Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){DarkButton("LOAD"){};AccentButton(if(d.playing)"PAUSE" else "PLAY"){change(d.copy(playing=!d.playing))}}
  Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){AccentButton("CUE"){change(d.copy(positionMs=d.cueMs))};DarkButton("SET CUE"){change(d.copy(cueMs=d.positionMs))};DarkButton("SYNC"){}}
  Text("HIGH   MID   LOW",color=FusionTheme.muted,fontSize=9.sp)
  Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){repeat(3){Knob(0f){}}}
  Text("CHANNEL FADER",color=FusionTheme.muted,fontSize=9.sp);Slider(value=d.gain,onValueChange={change(d.copy(gain=it))})
  Text("PITCH",color=FusionTheme.muted,fontSize=9.sp);Slider(value=d.pitch,onValueChange={change(d.copy(pitch=it))},valueRange=.8f..1.2f)
  Text("HOT CUES",color=FusionTheme.muted,fontSize=9.sp)
  Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){(1..4).forEach{AccentButton("$it") {}}}
  Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){(5..8).forEach{AccentButton("$it") {}}}
  Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){DarkButton("LOOP IN"){};DarkButton("LOOP OUT"){}}
  Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){DarkButton("BASS FX"){};DarkButton("REVERB"){}}
 }
}
@Composable private fun MixerPanel(s:MixerState,modifier:Modifier,change:(MixerState)->Unit){
 Column(modifier.fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(FusionTheme.panel).border(1.dp,FusionTheme.line,RoundedCornerShape(10.dp)).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
  Text("MASTER",fontWeight=FontWeight.Bold,letterSpacing=2.sp);Knob(s.masterGain){change(s.copy(masterGain=it))}
  Text("CROSS FADER",color=FusionTheme.muted,fontSize=9.sp);Slider(value=s.crossfader,onValueChange={change(s.copy(crossfader=it))})
  Text("A                         B",color=FusionTheme.muted,fontSize=9.sp);Text("CUE MIX / BOOTH",color=FusionTheme.muted,fontSize=9.sp)
 }
}
@Composable private fun Knob(value:Float,onChange:(Float)->Unit){var v by remember(value){mutableFloatStateOf(value)};Slider(value=v,onValueChange={v=it;onChange(it)},modifier=Modifier.width(72.dp))}
@Composable private fun DarkButton(label:String,action:()->Unit){OutlinedButton(onClick=action,contentPadding=PaddingValues(horizontal=6.dp,vertical=2.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=FusionTheme.text)){Text(label,fontSize=8.sp)}}
@Composable private fun AccentButton(label:String,action:()->Unit){Button(onClick=action,contentPadding=PaddingValues(horizontal=6.dp,vertical=2.dp),colors=ButtonDefaults.buttonColors(containerColor=FusionTheme.deckA,contentColor=Color.Black)){Text(label,fontSize=8.sp,fontWeight=FontWeight.Bold)}}
