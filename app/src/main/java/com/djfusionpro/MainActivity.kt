package com.djfusionpro

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.media.audiofx.BassBoost
import android.media.audiofx.PresetReverb
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.ScrollView
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private object FusionStyle {
    // Restrained charcoal / brushed-metal palette with muted deck accents.
    const val BG = 0xFF090B0E.toInt()
    const val PANEL = 0xFF15181C.toInt()
    const val PANEL2 = 0xFF20252A.toInt()
    const val LINE = 0xFF3A4148.toInt()
    const val TEXT = 0xFFE5E8EB.toInt()
    const val MUTED = 0xFF92999F.toInt()
    const val CYAN = 0xFF5799A5.toInt()
    const val ORANGE = 0xFFB47B55.toInt()
}

class MainActivity : Activity() {
    private val players = arrayOfNulls<MediaPlayer>(2)
    private var controllerMidi: ControllerMidi? = null
    private var controllerStatus: TextView? = null
    private var midiLearnTarget: String? = null
    private var ddj200ProfileActive = false
    private val ddj200JogTouched = booleanArrayOf(false, false)
    private val midiMappings by lazy { getSharedPreferences("controller_midi_mappings", MODE_PRIVATE) }
    private val pendingPlayers = arrayOfNulls<MediaPlayer>(2)

    private val vocalPlayers = arrayOfNulls<MediaPlayer>(2)
    private val loadedUris = arrayOfNulls<Uri>(2)
    private val stemReady = booleanArrayOf(false, false)
    private val vocalEnabled = booleanArrayOf(true, true)
    private val instrumentalEnabled = booleanArrayOf(true, true)
    private val stemStatus = arrayOfNulls<TextView>(2)
    private val labels = arrayOfNulls<TextView>(2)
    private val status = arrayOfNulls<TextView>(2)
    private val volumes = floatArrayOf(1f, 1f)
    private val channelFaders = floatArrayOf(1f, 1f)
    private val syncRatios = floatArrayOf(1f, 1f)
    private val cuePositions = longArrayOf(0L, 0L)
    private val loopIns = longArrayOf(-1L, -1L)
    private val loopOuts = longArrayOf(-1L, -1L)
    private val loopEnabled = booleanArrayOf(false, false)
    private val equalizers = arrayOfNulls<Equalizer>(2)
    private val progressBars = arrayOfNulls<SeekBar>(2)
    private val waveforms = arrayOfNulls<WaveformView>(2)
    private var overlayWaveform: OverlayWaveformView? = null
    private val recordViews = arrayOfNulls<RecordView>(2)
    private val pitchBars = arrayOfNulls<SeekBar>(2)
    private val hotCues = Array(2) { LongArray(8) { -1L } }
    private val keyLock = booleanArrayOf(true, true)
    private val bassEffects = arrayOfNulls<BassBoost>(2)
    private val reverbEffects = arrayOfNulls<PresetReverb>(2)
    private val bassOn = booleanArrayOf(false, false)
    private val reverbOn = booleanArrayOf(false, false)
    private val pitchLabels = arrayOfNulls<TextView>(2)
    private val seeking = booleanArrayOf(false, false)
    private val bpmValues = arrayOf("—", "—")
    private val beatOffsetsMs = longArrayOf(0L, 0L)
    private val keyValues = arrayOf("—", "—")
    private val analysisTokens = intArrayOf(0, 0)
    private val loadTokens = intArrayOf(0, 0)
    private val handler = Handler(Looper.getMainLooper())
    private var crossfade = 0.5f
    private var masterGain = 0.75f
    private var masterDeck = 0
    private var autoMixRunnable: Runnable? = null
    private var autoMixActive = false
    private var autoMixFrom = 0
    private var autoMixTo = 1
    private var autoMixStartTime = 0L
    private val playlistUris = ArrayList<Uri>()
    private val playlistNames = ArrayList<String>()
    private var playlistIndex = 0
    private var playlistDeck = 0
    private var playlistActive = false
    private var playlistTransitionTriggered = false
    private var playlistPreloadedIndex = -1
    private var playlistListLabel: TextView? = null
    private val autoMixDurationMs = 10000L
    private val progressTask = object : Runnable {
        override fun run() {
            for (deck in 0..1) {
                val player = players[deck] ?: continue
                try {
                    val position = player.currentPosition
                    val vocal = vocalPlayers[deck]
                    if (vocal != null) { try {
                        if (player.isPlaying && !vocal.isPlaying) vocal.start()
                        else if (!player.isPlaying && vocal.isPlaying) vocal.pause()
                        if (kotlin.math.abs(vocal.currentPosition - position) > 180) vocal.seekTo(position.coerceAtMost(vocal.duration))
                    } catch (_: Exception) {} }
                    val duration = player.duration.coerceAtLeast(1)
                    if (!seeking[deck]) progressBars[deck]?.progress =
                        (position.toLong() * 1000L / duration).toInt()
                    waveforms[deck]?.refresh()
                    overlayWaveform?.refresh()
                    recordViews[deck]?.setPlaying(player.isPlaying)
                    recordViews[deck]?.refresh()
                    if (loopEnabled[deck] && loopOuts[deck] > loopIns[deck] &&
                        position >= loopOuts[deck]) player.seekTo(loopIns[deck].toInt())
                    if (playlistActive && deck == playlistDeck && !playlistTransitionTriggered &&
                        playlistIndex < playlistUris.lastIndex && player.duration - position <= autoMixDurationMs.toInt() &&
                        playlistPreloadedIndex == playlistIndex + 1 && players[1 - playlistDeck] != null) {
                        playlistTransitionTriggered = true
                        startAutoMix()
                    }
                } catch (_: Exception) {}
            }
            handler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = FusionStyle.BG
        window.navigationBarColor = FusionStyle.BG
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        buildInterface()
        controllerMidi = ControllerMidi(this, object : ControllerMidi.Listener {
            override fun onDevicesChanged(names: List<String>) {
                ddj200ProfileActive = names.any { it.contains("DDJ-200", ignoreCase = true) }
                controllerStatus?.text = when {
                    names.isEmpty() -> "NO MIDI CONTROLLER CONNECTED"
                    ddj200ProfileActive -> "PIONEER DDJ-200 DETECTED • AUTO PROFILE ACTIVE"
                    else -> "CONNECTED: " + names.joinToString(" • ")
                }
            }
            override fun onMidiMessage(deviceName: String, status: Int, data1: Int, data2: Int) {
                handleMidiMessage(status, data1, data2, deviceName)
            }
        })
        handler.post(progressTask)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        buildInterface()
    }

    private fun buildInterface() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(6), dp(7), dp(8))
            setBackgroundColor(FusionStyle.BG)
        }

        // Compact top bar, modelled on a traditional two-deck DJ workstation.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(FusionStyle.PANEL2)
        }
        header.addView(text("DJ FUSION PRO", 15f, FusionStyle.TEXT, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(pill("2 DECK • ANDROID", FusionStyle.CYAN))
        page.addView(header, full())

        val waveRow = column().apply { setPadding(dp(5), dp(5), dp(5), dp(5)); setBackgroundColor(FusionStyle.PANEL) }
        val waveHeader = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        waveHeader.addView(text("A", 9f, FusionStyle.CYAN, true), LinearLayout.LayoutParams(dp(18), -2))
        waveHeader.addView(text("DECK A  /  DECK B", 8f, FusionStyle.MUTED, true), LinearLayout.LayoutParams(0, -2, 1f))
        waveHeader.addView(text("B", 9f, FusionStyle.ORANGE, true))
        waveRow.addView(waveHeader, full())
        val overlay = OverlayWaveformView(this,
            { players[0]?.currentPosition?.toLong() ?: 0L }, { try { players[0]?.duration?.toLong() ?: 0L } catch (_: Exception) { 0L } },
            { target -> try { players[0]?.seekTo(target.toInt()) } catch (_: Exception) {} },
            { players[1]?.currentPosition?.toLong() ?: 0L }, { try { players[1]?.duration?.toLong() ?: 0L } catch (_: Exception) { 0L } },
            { target -> try { players[1]?.seekTo(target.toInt()) } catch (_: Exception) {} })
        overlayWaveform = overlay
        waveforms[0] = overlay.deckA
        waveforms[1] = overlay.deckB
        waveRow.addView(overlay, LinearLayout.LayoutParams(-1, dp(92)).apply { topMargin = dp(3) })
        page.addView(waveRow, margin(0, 5, 0, 5))

        // Reference layout: Deck A | full central mixer | Deck B.
        val performance = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        performance.addView(deckPanel(0),
            LinearLayout.LayoutParams(0, -2, 1.52f).apply { setMargins(0, 0, dp(3), 0) })
        performance.addView(mixerPanel(),
            LinearLayout.LayoutParams(0, -2, 1.08f).apply { setMargins(dp(2), 0, dp(2), 0) })
        performance.addView(deckPanel(1),
            LinearLayout.LayoutParams(0, -2, 1.52f).apply { setMargins(dp(3), 0, 0, 0) })
        page.addView(performance, full())

        // Browser / playlist is deliberately placed beneath the decks.
        val library = column().apply {
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setBackgroundColor(FusionStyle.PANEL)
        }
        val libraryHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        libraryHead.addView(text("MUSIC LIBRARY", 11f, FusionStyle.TEXT, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        libraryHead.addView(text("TRACKS / PLAYLIST", 8f, FusionStyle.MUTED, true))
        library.addView(libraryHead, full())
        val playlistActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        playlistActions.addView(actionButton("ADD TRACKS", FusionStyle.CYAN) { selectPlaylistTracks() },
            LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(2), dp(5), dp(3), 0) })
        playlistActions.addView(actionButton("PLAY AUTOMIX", FusionStyle.ORANGE) { startPlaylist() },
            LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(3), dp(5), dp(3), 0) })
        playlistActions.addView(actionButton("CLEAR", FusionStyle.PANEL2) { clearPlaylist() },
            LinearLayout.LayoutParams(dp(68), dp(36)).apply { setMargins(dp(3), dp(5), dp(2), 0) })
        library.addView(playlistActions, full())
        playlistListLabel = text("No tracks in the playlist", 9f, FusionStyle.MUTED).apply {
            setPadding(dp(3), dp(5), dp(3), dp(2))
            maxLines = 2
        }
        library.addView(playlistListLabel, full())
        page.addView(library, margin(0, 5, 0, 5))

        // Secondary panels remain available below the browser, not between decks and mixer.
        val extras = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        extras.addView(controllerPanel(), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(3), 0) })
        extras.addView(featureModules(), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, 0, 0) })
        page.addView(extras, full())

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(FusionStyle.BG)
            addView(page)
        })
    }

    private fun isWideLayout(): Boolean {
        val config = resources.configuration
        return config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
            config.screenWidthDp > config.screenHeightDp
    }


    private fun compactDeckPanel(deck: Int): View {
        val accent = if (deck == 0) FusionStyle.CYAN else FusionStyle.ORANGE
        val name = if (deck == 0) "A" else "B"
        val panel = column().apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(FusionStyle.PANEL)
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("DECK " + name, 14f, accent, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(pill(if (deck == 0) "LEFT" else "RIGHT", accent))
        panel.addView(head, full())
        labels[deck] = text("Load a track", 11f, FusionStyle.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE; setPadding(0, dp(5), 0, 0) }
        panel.addView(labels[deck], full())
        status[deck] = text("BPM —  •  KEY —  •  00:00 / --:--", 8f, FusionStyle.MUTED)
        panel.addView(status[deck], full())
        val record = RecordView(this, accent, name)
        recordViews[deck] = record
        panel.addView(record, LinearLayout.LayoutParams(dp(104), dp(104)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(5); bottomMargin = dp(3) })
        val seek = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(FusionStyle.TEXT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) seeking[deck] = true }
                override fun onStartTrackingTouch(bar: SeekBar?) { seeking[deck] = true }
                override fun onStopTrackingTouch(bar: SeekBar?) { players[deck]?.let { if (it.duration > 0) it.seekTo(it.duration * progress / 1000) }; seeking[deck] = false }
            })
        }
        progressBars[deck] = seek
        panel.addView(seek, full())
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(actionButton("LOAD", accent) { selectAudio(deck) }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(4), dp(2), 0) })
        buttons.addView(actionButton("PLAY / PAUSE", FusionStyle.PANEL2) { toggle(deck) }, LinearLayout.LayoutParams(0, dp(38), 1.35f).apply { setMargins(dp(2), dp(4), dp(2), 0) })
        panel.addView(buttons, full())
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("CUE", FusionStyle.PANEL2) { players[deck]?.seekTo(cuePositions[deck].toInt()) }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(4), dp(2), 0) })
        actions.addView(actionButton("SET CUE", FusionStyle.PANEL2) { cuePositions[deck] = players[deck]?.currentPosition?.toLong() ?: 0L }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(4), dp(2), 0) })
        actions.addView(actionButton("SYNC", FusionStyle.PANEL2) { syncDeck(deck) }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(4), dp(2), 0) })
        panel.addView(actions, full())
        panel.addView(text("TEMPO", 8f, FusionStyle.MUTED, true).apply { setPadding(0, dp(4), 0, 0) }, full())
        pitchBars[deck] = SeekBar(this).apply {
            max = 160; progress = 80
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { applyPitch(deck) }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        panel.addView(pitchBars[deck], full())

        // Keep loops and performance pads visible on each main deck.
        val loopRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        loopRow.addView(actionButton("IN", FusionStyle.PANEL2) {
            loopIns[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            status[deck]?.text = "LOOP IN SET"
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        loopRow.addView(actionButton("OUT", FusionStyle.PANEL2) {
            loopOuts[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            if (loopOuts[deck] <= loopIns[deck]) status[deck]?.text = "OUT MUST FOLLOW IN"
            else { loopEnabled[deck] = true; status[deck]?.text = "LOOP ACTIVE" }
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        loopRow.addView(actionButton(if (loopEnabled[deck]) "LOOP ON" else "LOOP 4s", accent) {
            loopEnabled[deck] = !loopEnabled[deck]
            if (loopEnabled[deck] && (loopIns[deck] < 0L || loopOuts[deck] <= loopIns[deck])) {
                loopIns[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
                loopOuts[deck] = loopIns[deck] + 4000L
            }
            status[deck]?.text = if (loopEnabled[deck]) "LOOP ACTIVE" else "LOOP OFF"
            buildInterface()
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        panel.addView(loopRow, full())

        panel.addView(text("PERFORMANCE PADS • HOT CUES", 8f, FusionStyle.MUTED, true).apply {
            setPadding(dp(2), dp(6), 0, dp(2))
        }, full())
        for (rowIndex in 0..1) {
            val pads = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (columnIndex in 0..3) {
                val cue = rowIndex * 4 + columnIndex
                pads.addView(actionButton("${cue + 1}", if (hotCues[deck][cue] >= 0L) accent else FusionStyle.PANEL2) {
                    val player = players[deck]
                    if (player == null) status[deck]?.text = "LOAD A TRACK FIRST"
                    else if (hotCues[deck][cue] < 0L) {
                        hotCues[deck][cue] = player.currentPosition.toLong()
                        status[deck]?.text = "HOT CUE ${cue + 1} STORED"
                    } else {
                        player.seekTo(hotCues[deck][cue].toInt())
                        status[deck]?.text = "JUMPED TO CUE ${cue + 1}"
                    }
                }, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            panel.addView(pads, full())
        }

        val fxRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var bassButton: Button
        bassButton = actionButton(if (bassOn[deck]) "BASS FX ON" else "BASS FX", FusionStyle.PANEL2) {
            toggleBass(deck)
            bassButton.text = if (bassOn[deck]) "BASS FX ON" else "BASS FX"
        }
        fxRow.addView(bassButton, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
        lateinit var reverbButton: Button
        reverbButton = actionButton(if (reverbOn[deck]) "REVERB ON" else "REVERB", FusionStyle.PANEL2) {
            toggleReverb(deck)
            reverbButton.text = if (reverbOn[deck]) "REVERB ON" else "REVERB"
        }
        fxRow.addView(reverbButton, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
        lateinit var keyButton: Button
        keyButton = actionButton(if (keyLock[deck]) "KEY LOCK" else "KEY UNLOCK", accent) {
            keyLock[deck] = !keyLock[deck]
            applyPitch(deck)
            keyButton.text = if (keyLock[deck]) "KEY LOCK" else "KEY UNLOCK"
        }
        fxRow.addView(keyButton, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(3), dp(2), 0) })
        panel.addView(fxRow, full())
        return panel
    }

    private fun pitchControlView(deck: Int): View {
        val accent = if (deck == 0) FusionStyle.CYAN else FusionStyle.ORANGE
        val panel = column().apply { gravity = Gravity.CENTER; setPadding(dp(1), dp(2), dp(1), dp(2)) }
        pitchLabels[deck] = text("+0.0%", 8f, accent, true).apply { gravity = Gravity.CENTER }
        panel.addView(pitchLabels[deck], LinearLayout.LayoutParams(-1, dp(17)))
        pitchBars[deck] = SeekBar(this).apply {
            max = 160
            progress = 80
            rotation = -90f
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    val percent = (value - 80) / 10f
                    pitchLabels[deck]?.text = String.format(java.util.Locale.US, "%+.1f%%", percent)
                    applyPitch(deck)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        panel.addView(pitchBars[deck], LinearLayout.LayoutParams(dp(112), dp(28)).apply { gravity = Gravity.CENTER })
        val steps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        steps.addView(actionButton("−", FusionStyle.PANEL2) {
            pitchBars[deck]?.let { it.progress = (it.progress - 1).coerceAtLeast(0) }
        }, LinearLayout.LayoutParams(0, dp(27), 1f).apply { setMargins(dp(1), dp(2), dp(1), 0) })
        steps.addView(actionButton("+", FusionStyle.PANEL2) {
            pitchBars[deck]?.let { it.progress = (it.progress + 1).coerceAtMost(160) }
        }, LinearLayout.LayoutParams(0, dp(27), 1f).apply { setMargins(dp(1), dp(2), dp(1), 0) })
        panel.addView(steps, LinearLayout.LayoutParams(-1, dp(30)))
        panel.addView(text("PITCH", 7f, FusionStyle.MUTED, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, dp(15)))
        return panel
    }

    private fun sideControlPanel(deck: Int): View {
        val accent = if (deck == 0) FusionStyle.CYAN else FusionStyle.ORANGE
        val name = if (deck == 0) "A" else "B"
        val panel = column().apply {
            setPadding(dp(5), dp(8), dp(5), dp(8))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("FX • DECK $name", 9f, accent, true), full())
        panel.addView(text("EFFECTS / CONTROL", 7f, FusionStyle.MUTED, true), margin(0, 3, 0, 4))
        panel.addView(actionButton(if (bassOn[deck]) "BASS FX ON" else "BASS FX", FusionStyle.PANEL2) {
            toggleBass(deck)
            buildInterface()
        }, margin(0, 3, 0, 0))
        panel.addView(actionButton(if (reverbOn[deck]) "REVERB ON" else "REVERB", FusionStyle.PANEL2) {
            toggleReverb(deck)
            buildInterface()
        }, margin(0, 3, 0, 0))
        panel.addView(actionButton(if (keyLock[deck]) "KEY LOCK ON" else "KEY LOCK OFF", accent) {
            keyLock[deck] = !keyLock[deck]
            applyPitch(deck)
            buildInterface()
        }, margin(0, 3, 0, 0))
        panel.addView(actionButton("SYNC DECK", FusionStyle.PANEL2) {
            syncDeck(deck)
        }, margin(0, 3, 0, 0))
        panel.addView(actionButton(if (masterDeck == deck) "★ MASTER DECK" else "SET MASTER", FusionStyle.PANEL2) {
            setMasterDeck(deck)
            buildInterface()
        }, margin(0, 3, 0, 0))
        panel.addView(actionButton("RESET TEMPO", FusionStyle.PANEL2) {
            pitchBars[deck]?.progress = 80
            applyPitch(deck)
        }, margin(0, 3, 0, 0))
        panel.addView(text("These controls use the existing deck audio functions.", 7f, FusionStyle.MUTED), margin(0, 8, 0, 0))
        return panel
    }

    private fun deckPanel(deck: Int): View {
        val accent = if (deck == 0) FusionStyle.CYAN else FusionStyle.ORANGE
        val panel = column().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(FusionStyle.PANEL)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(text(if (deck == 0) "DECK A" else "DECK B", 15f, accent, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(pill(if (deck == 0) "LEFT" else "RIGHT", accent))
        panel.addView(top, full())

        labels[deck] = text("No track loaded", 13f, FusionStyle.TEXT, true).apply {
            setPadding(0, dp(8), 0, dp(2))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        panel.addView(labels[deck], full())
        status[deck] = text("00:00 / --:--   •   BPM —   •   KEY —", 10f, FusionStyle.MUTED)
        panel.addView(status[deck], full())


        val seek = SeekBar(this).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(FusionStyle.TEXT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val p = players[deck] ?: return
                        if (p.duration > 0) status[deck]?.text =
                            "${timeText((p.duration * value / 1000))} / ${timeText(p.duration)}"
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { seeking[deck] = true }
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    val p = players[deck]
                    if (p != null && p.duration > 0) p.seekTo(p.duration * progress / 1000)
                    seeking[deck] = false
                }
            })
        }
        progressBars[deck] = seek
        panel.addView(seek, full())


        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (deck == 0) controls.addView(pitchControlView(deck),
            LinearLayout.LayoutParams(dp(42), dp(142)).apply { setMargins(0, 0, dp(5), 0) })
        controls.addView(JogWheelView(this, accent) { deltaMs ->
            val player = players[deck]
            if (player != null) {
                try {
                    val target = (player.currentPosition + deltaMs.toInt()).coerceIn(0, player.duration)
                    player.seekTo(target)
                } catch (_: Exception) {}
            }
        }, LinearLayout.LayoutParams(dp(132), dp(132)))
        if (deck == 1) controls.addView(pitchControlView(deck),
            LinearLayout.LayoutParams(dp(42), dp(142)).apply { setMargins(dp(5), 0, 0, 0) })
        val right = column().apply { setPadding(dp(8), 0, 0, 0) }
        // Keep the deck level control beside the jog wheel.
        right.addView(text("DECK LEVEL", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(7), 0, 0)
        }, full())
        right.addView(SeekBar(this).apply {
            max = 100
            progress = (volumes[deck] * 100).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    volumes[deck] = value / 100f
                    applyMix()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, full())
        controls.addView(right, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(controls, margin(0, 2, 0, 0))

        val primaryTransport = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val loadButton = roundTransportButton("LOAD TRACK", FusionStyle.PANEL2) { selectAudio(deck) }
        primaryTransport.addView(loadButton,
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(2), dp(6), dp(3), 0) })
        val playButton = roundTransportButton("▶  PLAY / PAUSE", accent) { toggle(deck) }
        primaryTransport.addView(playButton,
            LinearLayout.LayoutParams(0, dp(48), 1.5f).apply { setMargins(dp(3), dp(6), dp(2), 0) })
        panel.addView(primaryTransport, full())

        val syncTransport = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        syncTransport.addView(roundTransportButton("SYNC", FusionStyle.PANEL2) { syncDeck(deck) },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(2), dp(4), dp(3), 0) })
        syncTransport.addView(roundTransportButton(if (masterDeck == deck) "★ MASTER" else "SET MASTER", FusionStyle.PANEL2) { setMasterDeck(deck); buildInterface() },
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(3), dp(4), dp(2), 0) })
        panel.addView(syncTransport, full())

        val transport = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        transport.addView(actionButton("SET CUE", accent) {
            cuePositions[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            status[deck]?.text = "CUE SET  ${timeText(cuePositions[deck].toInt())}"
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(8), dp(2), 0) })
        transport.addView(actionButton("JUMP CUE", accent) {
            players[deck]?.seekTo(cuePositions[deck].toInt())
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(8), dp(2), 0) })
        transport.addView(actionButton(if (loopEnabled[deck]) "LOOP ON" else "LOOP", FusionStyle.PANEL2) {
            loopEnabled[deck] = !loopEnabled[deck]
            if (loopEnabled[deck] && (loopIns[deck] < 0 || loopOuts[deck] <= loopIns[deck])) {
                loopIns[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
                loopOuts[deck] = loopIns[deck] + 4000L
            }
            status[deck]?.text = if (loopEnabled[deck]) "LOOP ACTIVE" else "LOOP OFF"
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(8), dp(2), 0) })
        panel.addView(transport, full())

        val loopRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        loopRow.addView(actionButton("IN", FusionStyle.PANEL2) {
            loopIns[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            status[deck]?.text = "LOOP IN SET"
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        loopRow.addView(actionButton("OUT", FusionStyle.PANEL2) {
            loopOuts[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            if (loopOuts[deck] <= loopIns[deck]) status[deck]?.text = "OUT MUST FOLLOW IN"
            else { loopEnabled[deck] = true; status[deck]?.text = "LOOP ACTIVE" }
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        panel.addView(loopRow, full())

        panel.addView(text("HOT CUES  •  TAP TO SET / JUMP", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(9), 0, dp(3))
        }, full())
        for (rowIndex in 0..1) {
            val cueRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (columnIndex in 0..3) {
                val cue = rowIndex * 4 + columnIndex
                val pad = actionButton("${cue + 1}", accent) {
                    val player = players[deck]
                    if (player == null) {
                        status[deck]?.text = "LOAD A TRACK FIRST"
                    } else if (hotCues[deck][cue] < 0L) {
                        hotCues[deck][cue] = player.currentPosition.toLong()
                        status[deck]?.text = "HOT CUE ${cue + 1} STORED"
                    } else {
                        player.seekTo(hotCues[deck][cue].toInt())
                        status[deck]?.text = "JUMPED TO CUE ${cue + 1}"
                    }
                }
                cueRow.addView(pad, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            panel.addView(cueRow, full())
        }

        // Instant beat-loop performance pads: each press creates a loop from
        // the current playhead using the analysed BPM (120 BPM fallback).
        panel.addView(text("LOOP PERFORMANCE PADS", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(7), 0, dp(2))
        }, full())
        val loopPads = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(1, 2, 4, 8).forEach { beats ->
            loopPads.addView(roundTransportButton("${beats} BEAT", accent) {
                val player = players[deck]
                if (player == null) {
                    status[deck]?.text = "LOAD A TRACK FIRST"
                } else {
                    val bpm = bpmValues[deck].toFloatOrNull()?.takeIf { it > 0f } ?: 120f
                    val length = (60000f / bpm * beats).toLong().coerceAtLeast(100L)
                    val start = player.currentPosition.toLong()
                    loopIns[deck] = start
                    loopOuts[deck] = (start + length).coerceAtMost(player.duration.toLong())
                    loopEnabled[deck] = loopOuts[deck] > loopIns[deck]
                    status[deck]?.text = if (loopEnabled[deck]) "${beats}-BEAT LOOP ACTIVE" else "LOOP UNAVAILABLE"
                }
            }, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        panel.addView(loopPads, full())

        panel.addView(text("FX / PERFORMANCE PADS", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(6), 0, dp(2))
        }, full())
        val fxPads = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fxPads.addView(roundTransportButton("BASS FX", FusionStyle.PANEL2) {
            toggleBass(deck)
            status[deck]?.text = if (bassOn[deck]) "BASS FX ON" else "BASS FX OFF"
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        fxPads.addView(roundTransportButton("REVERB", FusionStyle.PANEL2) {
            toggleReverb(deck)
            status[deck]?.text = if (reverbOn[deck]) "REVERB ON" else "REVERB OFF"
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        fxPads.addView(roundTransportButton("KEY LOCK", FusionStyle.PANEL2) {
            keyLock[deck] = !keyLock[deck]
            applyPitch(deck)
            status[deck]?.text = if (keyLock[deck]) "KEY LOCK ON" else "KEY LOCK OFF"
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        fxPads.addView(roundTransportButton("RESET", FusionStyle.PANEL2) {
            pitchBars[deck]?.progress = 80
            applyPitch(deck)
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        panel.addView(fxPads, full())

        val deckTools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var keyButton: Button
        keyButton = actionButton("KEY LOCK: ON", FusionStyle.PANEL2) {
            keyLock[deck] = !keyLock[deck]
            keyButton.text = if (keyLock[deck]) "KEY LOCK: ON" else "KEY LOCK: OFF"
            status[deck]?.text = keyButton.text.toString()
            applyPitch(deck)
        }
        deckTools.addView(keyButton, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
            setMargins(dp(2), dp(5), dp(2), 0)
        })
        deckTools.addView(actionButton("RESET PITCH", FusionStyle.PANEL2) {
            pitchBars[deck]?.progress = 80
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
            setMargins(dp(2), dp(5), dp(2), 0)
        })
        panel.addView(deckTools, full())

        val fxRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fxRow.addView(actionButton("BASS BOOST", FusionStyle.PANEL2) { toggleBass(deck) },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        fxRow.addView(actionButton("REVERB", FusionStyle.PANEL2) { toggleReverb(deck) },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(5), dp(2), 0) })
        panel.addView(fxRow, full())

        panel.addView(text("STEMS  •  VOCALS / INSTRUMENTAL", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(9), 0, dp(2))
        }, full())
        panel.addView(text("True stem separation is being added to the audio engine. These controls are shown as a planned feature and are not active yet.", 8f, FusionStyle.MUTED), full())
        val stemRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stemRow.addView(actionButton("VOCALS  •  NEXT", FusionStyle.PANEL2) {}, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
            setMargins(dp(2), dp(4), dp(2), 0)
        }.also { })
        stemRow.addView(actionButton("INSTRUMENTAL  •  NEXT", FusionStyle.PANEL2) {}, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
            setMargins(dp(2), dp(4), dp(2), 0)
        })
        for (i in 0 until stemRow.childCount) stemRow.getChildAt(i).isEnabled = false
        panel.addView(stemRow, full())

        // EQ is rendered beside the deck jog wheel above; avoid duplicate legacy EQ controls.
        return panel
    }

    private fun controllerPanel(): View {
        val panel = column().apply { setPadding(dp(12), dp(11), dp(12), dp(11)); setBackgroundColor(FusionStyle.PANEL) }
        panel.addView(text("HARDWARE CONTROLLER", 12f, FusionStyle.TEXT, true), full())
        panel.addView(text("USB / BLUETOOTH MIDI • AUTO DETECTION • CUSTOM MIDI LEARN", 9f, FusionStyle.CYAN, true), margin(0, 3, 0, 0))
        controllerStatus = text("SCANNING FOR MIDI CONTROLLERS…", 10f, FusionStyle.MUTED, true)
        panel.addView(controllerStatus, full())
        panel.addView(text("Tap LEARN, then move or press a control on your controller.", 9f, FusionStyle.MUTED), full())
        val rows = listOf(
            "PLAY_A" to "DECK A PLAY / PAUSE", "PLAY_B" to "DECK B PLAY / PAUSE",
            "CUE_A" to "DECK A CUE", "CUE_B" to "DECK B CUE",
            "SET_CUE_A" to "DECK A SET CUE", "SET_CUE_B" to "DECK B SET CUE",
            "SYNC_A" to "DECK A SYNC", "SYNC_B" to "DECK B SYNC",
            "LOOP_A" to "DECK A LOOP", "LOOP_B" to "DECK B LOOP",
            "PITCH_A" to "DECK A PITCH", "PITCH_B" to "DECK B PITCH",
            "VOLUME_A" to "DECK A LEVEL", "VOLUME_B" to "DECK B LEVEL",
            "CHANNEL_A" to "DECK A CHANNEL FADER", "CHANNEL_B" to "DECK B CHANNEL FADER",
            "EQ_LOW_A" to "DECK A LOW EQ", "EQ_MID_A" to "DECK A MID EQ", "EQ_HIGH_A" to "DECK A HIGH EQ",
            "EQ_LOW_B" to "DECK B LOW EQ", "EQ_MID_B" to "DECK B MID EQ", "EQ_HIGH_B" to "DECK B HIGH EQ",
            "CROSSFADER" to "CROSSFADER", "MASTER" to "MASTER LEVEL"
        )
        rows.forEach { (key, label) ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val saved = midiMappings.getString(key, null)
            row.addView(text(if (saved == null) label + " • NOT MAPPED" else label + " • MAPPED", 9f, if (saved == null) FusionStyle.MUTED else FusionStyle.CYAN, true), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(actionButton(if (midiLearnTarget == key) "WAITING…" else "LEARN", FusionStyle.PANEL2) { midiLearnTarget = key; controllerStatus?.text = "MIDI LEARN: " + label + " — MOVE OR PRESS A CONTROL"; buildInterface() }, LinearLayout.LayoutParams(dp(92), dp(36)))
            panel.addView(row, margin(0, 4, 0, 0))
        }
        panel.addView(text("Buttons learn MIDI notes; knobs and faders learn MIDI CC. Jog wheels can be mapped as relative CC controls in a later controller profile.", 8f, FusionStyle.MUTED), margin(0, 7, 0, 0))
        panel.addView(actionButton("CLEAR ALL MAPPINGS", FusionStyle.PANEL2) { midiMappings.edit().clear().apply(); midiLearnTarget = null; buildInterface() }, margin(0, 7, 0, 0))
        return panel
    }

    private fun handleMidiMessage(statusByte: Int, data1: Int, data2: Int, deviceName: String = "") {
        if (ddj200ProfileActive && deviceName.contains("DDJ-200", ignoreCase = true)) {
            handleDdj200Message(statusByte, data1, data2)
            return
        }
        val command = statusByte and 0xF0
        val key = command.toString() + ":" + (data1 and 0x7F)
        val target = midiLearnTarget
        if (target != null) {
            midiMappings.edit().putString(target, key).apply()
            midiLearnTarget = null
            controllerStatus?.text = "MIDI LEARN SAVED: " + target
            buildInterface()
            return
        }
        val noteOn = command == 0x90 && data2 > 0
        val isCc = command == 0xB0
        val value = (data2.coerceIn(0, 127) / 127f)
        fun mapped(name: String) = midiMappings.getString(name, null) == key
        if (noteOn) {
            if (mapped("PLAY_A")) toggle(0)
            if (mapped("PLAY_B")) toggle(1)
            if (mapped("CUE_A")) players[0]?.seekTo(cuePositions[0].toInt())
            if (mapped("CUE_B")) players[1]?.seekTo(cuePositions[1].toInt())
            if (mapped("SET_CUE_A")) cuePositions[0] = players[0]?.currentPosition?.toLong() ?: 0L
            if (mapped("SET_CUE_B")) cuePositions[1] = players[1]?.currentPosition?.toLong() ?: 0L
            if (mapped("SYNC_A")) syncDeck(0)
            if (mapped("SYNC_B")) syncDeck(1)
            if (mapped("LOOP_A")) toggleMidiLoop(0)
            if (mapped("LOOP_B")) toggleMidiLoop(1)
        }
        if (isCc) {
            if (mapped("CROSSFADER")) { crossfade = value; applyMix() }
            if (mapped("MASTER")) { masterGain = value; applyMix() }
            if (mapped("PITCH_A")) { pitchBars[0]?.progress = (value * 160f).roundToInt(); applyPitch(0) }
            if (mapped("PITCH_B")) { pitchBars[1]?.progress = (value * 160f).roundToInt(); applyPitch(1) }
            if (mapped("VOLUME_A")) { volumes[0] = value; applyMix() }
            if (mapped("VOLUME_B")) { volumes[1] = value; applyMix() }
            if (mapped("CHANNEL_A")) { channelFaders[0] = value; applyMix() }
            if (mapped("CHANNEL_B")) { channelFaders[1] = value; applyMix() }
            for (deck in 0..1) {
                val suffix = if (deck == 0) "A" else "B"
                listOf("LOW", "MID", "HIGH").forEachIndexed { band, name ->
                    if (mapped("EQ_" + name + "_" + suffix)) setEqBand(deck, band, ((value - 0.5f) * 3000f).roundToInt())
                }
            }
        }
    }

    // Factory mapping based on AlphaTheta/Pioneer DJ's published DDJ-200 MIDI list.
    // Deck controls use MIDI channels 1 and 2; mixer controls use channel 7.
    private fun handleDdj200Message(statusByte: Int, data1: Int, data2: Int) {
        val command = statusByte and 0xF0
        val channel = statusByte and 0x0F
        val noteOn = command == 0x90 && data2 > 0
        val noteOff = command == 0x80 || (command == 0x90 && data2 == 0)
        val isCc = command == 0xB0
        val deck = when (channel) { 0 -> 0; 1 -> 1; else -> -1 }
        if (deck >= 0 && noteOn) {
            when (data1) {
                11 -> toggle(deck)                 // PLAY / PAUSE
                12 -> players[deck]?.seekTo(cuePositions[deck].toInt()) // CUE
                92 -> syncDeck(deck)               // BEAT SYNC
                54 -> ddj200JogTouched[deck] = true // JOG touch
            }
        }
        if (deck >= 0 && noteOff && data1 == 54) ddj200JogTouched[deck] = false

        if (deck >= 0 && isCc) {
            val value = data2.coerceIn(0, 127) / 127f
            when (data1) {
                0 -> { pitchBars[deck]?.progress = (value * 160f).roundToInt(); applyPitch(deck) }
                7 -> setEqBand(deck, 2, ((value - 0.5f) * 3000f).roundToInt()) // HI
                11 -> setEqBand(deck, 1, ((value - 0.5f) * 3000f).roundToInt()) // MID
                15 -> setEqBand(deck, 0, ((value - 0.5f) * 3000f).roundToInt()) // LOW
                19 -> { channelFaders[deck] = value; applyMix() }
                33, 34, 35, 41 -> {
                    // DDJ-200 jog messages are relative: values above/below centre
                    // represent direction and movement, not an absolute position.
                    val delta = data2 - 64
                    val player = players[deck]
                    if (player != null && delta != 0) {
                        try {
                            val sensitivity = if (ddj200JogTouched[deck] || data1 == 34) 85 else 24
                            player.seekTo((player.currentPosition + delta * sensitivity).coerceIn(0, player.duration).toInt())
                        } catch (_: Exception) {}
                    }
                }
            }
        }
        if (isCc && channel == 6 && data1 == 31) {
            crossfade = data2.coerceIn(0, 127) / 127f
            applyMix()
        }
        // Performance pads: channels 8/10 are Deck A/B; channels 9/11 are shifted.
        if (noteOn && (channel == 7 || channel == 9) && data1 in 0..7) {
            val padDeck = if (channel == 7) 0 else 1
            triggerDdj200Pad(padDeck, data1)
        }
    }

    private fun triggerDdj200Pad(deck: Int, pad: Int) {
        if (pad in 0..3) {
            val player = players[deck] ?: return
            if (hotCues[deck][pad] < 0L) hotCues[deck][pad] = player.currentPosition.toLong()
            else player.seekTo(hotCues[deck][pad].toInt())
        } else {
            when (pad) {
                4 -> toggleBass(deck)
                5 -> toggleReverb(deck)
                6 -> toggleMidiLoop(deck)
                7 -> keyLock[deck] = !keyLock[deck]
            }
        }
    }

    private fun toggleMidiLoop(deck: Int) {
        loopEnabled[deck] = !loopEnabled[deck]
        if (loopEnabled[deck] && (loopIns[deck] < 0L || loopOuts[deck] <= loopIns[deck])) {
            loopIns[deck] = players[deck]?.currentPosition?.toLong() ?: 0L
            loopOuts[deck] = loopIns[deck] + 4000L
        }
        status[deck]?.text = if (loopEnabled[deck]) "LOOP ACTIVE" else "LOOP OFF"
    }
    private fun featureModules(): View {
        val panel = column().apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("PERFORMANCE FX", 11f, FusionStyle.TEXT, true), full())
        panel.addView(text("Deck effects", 9f, FusionStyle.MUTED), margin(0, 3, 0, 4))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("A • BASS", FusionStyle.CYAN) { toggleBass(0); buildInterface() },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(3), dp(3), 0) })
        actions.addView(actionButton("A • REVERB", FusionStyle.PANEL2) { toggleReverb(0); buildInterface() },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(3), dp(3), dp(3), 0) })
        actions.addView(actionButton("B • BASS", FusionStyle.ORANGE) { toggleBass(1); buildInterface() },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(3), dp(3), dp(3), 0) })
        actions.addView(actionButton("B • REVERB", FusionStyle.PANEL2) { toggleReverb(1); buildInterface() },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(3), dp(3), dp(2), 0) })
        panel.addView(actions, full())
        return panel
    }

    private fun crossfaderPanel(): View {
        val panel = column().apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("CROSSFADER", 9f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, full())
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(text("A", 11f, FusionStyle.CYAN, true))
        row.addView(SeekBar(this).apply {
            max = 100
            progress = (crossfade * 100).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(FusionStyle.CYAN)
            thumbTintList = android.content.res.ColorStateList.valueOf(FusionStyle.TEXT)
            splitTrack = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) { crossfade = value / 100f; applyMix() }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            setMargins(dp(10), 0, dp(10), 0)
        })
        row.addView(text("B", 11f, FusionStyle.ORANGE, true))
        panel.addView(row, full())
        return panel
    }

    private fun mixerPanel(): View {
        // Full central mixer: rotary channel EQ, channel faders, master section and crossfader.
        val panel = column().apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(dp(5), dp(8), dp(5), dp(8))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("MIXER", 12f, FusionStyle.CYAN, true).apply {
            gravity = Gravity.CENTER
        }, margin(0, 0, 0, 5))

        val channels = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        for (deck in 0..1) {
            val accent = if (deck == 0) FusionStyle.CYAN else FusionStyle.ORANGE
            val strip = column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(2), dp(3), dp(2), dp(3))
                setBackgroundColor(FusionStyle.PANEL2)
            }
            strip.addView(text(if (deck == 0) "A" else "B", 13f, accent, true).apply {
                gravity = Gravity.CENTER
            }, full())
            listOf("HIGH", "MID", "LOW").forEachIndexed { index, label ->
                strip.addView(text(label, 7f, FusionStyle.MUTED, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                }, full())
                strip.addView(RotaryEqKnobView(this, accent, 50) { value ->
                    setEqBand(deck, 2 - index, ((value - 50) * 30).coerceIn(-1500, 1500))
                }, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    gravity = Gravity.CENTER
                    topMargin = dp(1)
                })
            }
            strip.addView(text("CHANNEL", 6f, FusionStyle.MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, dp(2))
            }, full())
            strip.addView(VerticalFaderView(this, accent, (channelFaders[deck] * 100).toInt()) { value ->
                channelFaders[deck] = value / 100f
                applyMix()
            }, LinearLayout.LayoutParams(dp(36), dp(142)).apply {
                gravity = Gravity.CENTER
                topMargin = dp(2)
            })
            strip.addView(text("LEVEL", 6f, FusionStyle.MUTED, true).apply {
                gravity = Gravity.CENTER
            }, full())
            channels.addView(strip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(1), 0, dp(1), 0)
            })
        }

        val master = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(3), dp(2), dp(3))
        }
        master.addView(text("MASTER", 8f, FusionStyle.TEXT, true).apply {
            gravity = Gravity.CENTER
        }, full())
        master.addView(RotaryEqKnobView(this, FusionStyle.TEXT, 75) { value ->
            masterGain = value / 100f
            applyMix()
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { gravity = Gravity.CENTER })
        master.addView(text("BOOTH", 7f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, margin(0, 5, 0, 1))
        master.addView(RotaryEqKnobView(this, FusionStyle.TEXT, 70) { }, LinearLayout.LayoutParams(dp(42), dp(42)))
        master.addView(text("CUE MIX", 7f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, margin(0, 5, 0, 1))
        master.addView(RotaryEqKnobView(this, FusionStyle.TEXT, 50) { }, LinearLayout.LayoutParams(dp(42), dp(42)))
        master.addView(text("CUE VOL", 7f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, margin(0, 5, 0, 1))
        master.addView(RotaryEqKnobView(this, FusionStyle.TEXT, 65) { }, LinearLayout.LayoutParams(dp(42), dp(42)))
        channels.addView(master, LinearLayout.LayoutParams(0, -2, 1.05f))
        // Keep Deck B's channel strip on the right, beside Deck B; master controls sit centrally.
        channels.removeView(master)
        channels.addView(master, 1, LinearLayout.LayoutParams(0, -2, 1.05f))
        panel.addView(channels, full())

        val cross = column().apply {
            setPadding(dp(4), dp(5), dp(4), dp(3))
            setBackgroundColor(FusionStyle.PANEL2)
        }
        cross.addView(text("CROSSFADER", 8f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, full())
        val crossRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        crossRow.addView(text("A", 10f, FusionStyle.CYAN, true))
        crossRow.addView(SeekBar(this).apply {
            max = 100
            progress = (crossfade * 100).toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(FusionStyle.CYAN)
            thumbTintList = android.content.res.ColorStateList.valueOf(FusionStyle.TEXT)
            splitTrack = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) { crossfade = value / 100f; applyMix() }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            setMargins(dp(5), 0, dp(5), 0)
        })
        crossRow.addView(text("B", 10f, FusionStyle.ORANGE, true))
        cross.addView(crossRow, full())
        panel.addView(cross, margin(0, 6, 0, 0))
        return panel
    }

    private fun musicServicesPanel(): View {
        val panel = column().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("MUSIC SERVICES", 12f, FusionStyle.TEXT, true), full())
        panel.addView(text("Open a provider to sign in. In-app playback and deck loading require approved DJ access.", 9f, FusionStyle.MUTED), margin(0, 4, 0, 8))
        val services = listOf(
            Triple("Spotify", "https://open.spotify.com/", "MUSIC LIBRARY"),
            Triple("Apple Music", "https://music.apple.com/", "MUSIC LIBRARY"),
            Triple("YouTube Music", "https://music.youtube.com/", "MUSIC LIBRARY"),
            Triple("Amazon Music", "https://music.amazon.co.uk/", "MUSIC LIBRARY"),
            Triple("TIDAL", "https://tidal.com/", "HI-FI CATALOG"),
            Triple("Beatport Streaming", "https://stream.beatport.com/", "DJ STREAMING"),
            Triple("SoundCloud", "https://soundcloud.com/", "CREATOR CATALOG"),
            Triple("Deezer", "https://www.deezer.com/", "MUSIC LIBRARY")
        )
        services.forEach { service ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(5), dp(5), dp(5))
                setBackgroundColor(FusionStyle.PANEL2)
            }
            val info = column()
            info.addView(text(service.first, 11f, FusionStyle.TEXT, true))
            info.addView(text(service.third + "  •  OPEN PROVIDER", 7f, FusionStyle.MUTED))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(actionButton("OPEN", FusionStyle.CYAN) {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(service.second))) } catch (_: Exception) {}
            }, LinearLayout.LayoutParams(dp(76), dp(36)))
            panel.addView(row, margin(0, 3, 0, 3))
        }
        panel.addView(text("Sign-in currently opens the official service. In-app account linking and direct deck playback are not implemented yet and depend on provider approval.", 8f, FusionStyle.MUTED), margin(0, 7, 0, 0))
        return panel
    }

    private fun selectAudio(deck: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, 100 + deck)
    }

    private fun selectPlaylistTracks() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, 102)
    }

    private fun displayName(uri: Uri): String {
        return try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: (uri.lastPathSegment ?: "Audio track")
        } catch (_: Exception) { uri.lastPathSegment ?: "Audio track" }
    }

    private fun refreshPlaylistLabel() {
        playlistListLabel?.text = if (playlistNames.isEmpty()) "Playlist is empty"
            else playlistNames.mapIndexed { i, name -> if (i == playlistIndex && playlistActive) "▶ $name" else "${i + 1}. $name" }
                .joinToString(java.lang.System.lineSeparator())
    }

    private fun clearPlaylist() {
        playlistActive = false
        playlistTransitionTriggered = false
        playlistPreloadedIndex = -1
        playlistUris.clear()
        playlistNames.clear()
        refreshPlaylistLabel()
        status.forEach { it?.text = "PLAYLIST CLEARED" }
    }

    private fun startPlaylist() {
        if (playlistUris.isEmpty()) {
            playlistListLabel?.text = "Add audio tracks first"
            return
        }
        stopAutoMix("PLAYLIST STARTING")
        playlistActive = true
        playlistIndex = 0
        playlistDeck = 0
        playlistTransitionTriggered = false
        playlistPreloadedIndex = -1
        refreshPlaylistLabel()
        loadAudio(playlistDeck, playlistUris[0], true)
        if (playlistUris.size > 1) {
            playlistPreloadedIndex = 1
            loadAudio(1 - playlistDeck, playlistUris[1], false)
        }
    }

    private fun onPlaylistTransitionComplete() {
        if (!playlistActive) return
        playlistIndex++
        playlistDeck = 1 - playlistDeck
        playlistTransitionTriggered = false
        refreshPlaylistLabel()
        val next = playlistIndex + 1
        if (next <= playlistUris.lastIndex) {
            playlistPreloadedIndex = next
            loadAudio(1 - playlistDeck, playlistUris[next], false)
        } else {
            playlistPreloadedIndex = -1
            if (playlistIndex >= playlistUris.lastIndex) playlistActive = false
        }
    }

    @Deprecated("Uses activity result callback for this initial prototype")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == 102) {
            val incoming = ArrayList<Uri>()
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) incoming.add(clip.getItemAt(i).uri)
            } ?: data.data?.let { incoming.add(it) }
            incoming.forEach { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                playlistUris.add(uri)
                playlistNames.add(displayName(uri))
            }
            refreshPlaylistLabel()
            return
        }
        if (requestCode !in 100..101) return
        val deck = requestCode - 100
        val uri = data.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        // Loading a deck must never start playback; the user presses PLAY when ready.
        loadAudio(deck, uri, false)
    }

    private fun loadAudio(deck: Int, uri: Uri, autoStart: Boolean) {
        loadedUris[deck] = uri
        stemReady[deck] = false
        try { vocalPlayers[deck]?.release() } catch (_: Exception) {}
        vocalPlayers[deck] = null
        val loadToken = ++loadTokens[deck]
        analysisTokens[deck]++
        try {
            players[deck]?.release()
            players[deck] = null
            pendingPlayers[deck]?.release()
            pendingPlayers[deck] = null
            val player = MediaPlayer()
            pendingPlayers[deck] = player
            player.setDataSource(this, uri)
            player.setOnPreparedListener {
                if (loadTokens[deck] != loadToken || pendingPlayers[deck] !== player) {
                    try { it.release() } catch (_: Exception) {}
                    return@setOnPreparedListener
                }
                pendingPlayers[deck] = null
                players[deck] = it
                try { equalizers[deck]?.release() } catch (_: Exception) {}
                try { bassEffects[deck]?.release() } catch (_: Exception) {}
                try { reverbEffects[deck]?.release() } catch (_: Exception) {}
                try { equalizers[deck] = Equalizer(0, it.audioSessionId).apply { enabled = true } }
                catch (_: Exception) { equalizers[deck] = null }
                try {
                    bassEffects[deck] = BassBoost(0, it.audioSessionId).apply {
                        setStrength(500.toShort()); enabled = bassOn[deck]
                    }
                } catch (_: Exception) { bassEffects[deck] = null }
                try {
                    reverbEffects[deck] = PresetReverb(0, it.audioSessionId).apply {
                        preset = PresetReverb.PRESET_MEDIUMROOM; enabled = reverbOn[deck]
                    }
                } catch (_: Exception) { reverbEffects[deck] = null }
                labels[deck]?.text = displayName(uri)
                recordViews[deck]?.setArtwork(null)
                recordViews[deck]?.setPlaying(autoStart)
                waveforms[deck]?.setPeaks(FloatArray(0))
                bpmValues[deck] = "ANALYSING"
                beatOffsetsMs[deck] = 0L
                keyValues[deck] = "ANALYSING"
                updateTrackStatus(deck, 0, it.duration)
                progressBars[deck]?.progress = 0
                if (autoStart) it.start()
                applyMix()
                analysisTokens[deck]++
                val token = analysisTokens[deck]
                Thread {
                    val result = try {
                        TrackAnalyzer.analyze(this, uri) { peaks ->
                            runOnUiThread {
                                if (analysisTokens[deck] == token && players[deck] === it) {
                                    overlayWaveform?.setPeaks(deck, peaks)
                                }
                            }
                        }
                    } catch (_: Exception) { TrackAnalysis(null, null) }
                    val artwork = readEmbeddedArtwork(uri)
                    runOnUiThread {
                        if (analysisTokens[deck] == token && players[deck] === it) {
                            recordViews[deck]?.setArtwork(artwork)
                            bpmValues[deck] = result.bpm?.let { value -> String.format(java.util.Locale.US, "%.1f", value) } ?: "N/A"
                            beatOffsetsMs[deck] = result.beatOffsetMs
                            keyValues[deck] = result.musicalKey ?: "N/A"
                            waveforms[deck]?.setPeaks(result.waveform)
                            updateTrackStatus(deck, it.currentPosition, it.duration)
                        }
                    }
                }.start()
            }
            player.setOnErrorListener { failedPlayer, _, _ ->
                if (loadTokens[deck] == loadToken && pendingPlayers[deck] === failedPlayer) {
                    pendingPlayers[deck] = null
                    labels[deck]?.text = "Unable to play this file"
                    if (playlistActive && deck != playlistDeck) playlistPreloadedIndex = -1
                    players[deck] = null
                    try { failedPlayer.release() } catch (_: Exception) {}
                }
                true
            }
            player.prepareAsync()
            labels[deck]?.text = "Loading track…"
        } catch (_: Exception) {
            if (loadTokens[deck] == loadToken) {
                try { pendingPlayers[deck]?.release() } catch (_: Exception) {}
                pendingPlayers[deck] = null
                labels[deck]?.text = "Could not open audio file"
                if (playlistActive && deck != playlistDeck) playlistPreloadedIndex = -1
            }
        }
    }

    private fun readEmbeddedArtwork(uri: Uri): Bitmap? {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.embeddedPicture?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun updateTrackStatus(deck: Int, position: Int, duration: Int) {
        status[deck]?.text = String.format(java.util.Locale.US, "%s / %s   •   BPM %s   •   KEY %s", timeText(position), timeText(duration), bpmValues[deck], keyValues[deck])
    }

    private fun toggle(deck: Int) {
        val player = players[deck]
        if (player == null) {
            labels[deck]?.text = "Load a track first"
        } else if (player.isPlaying) {
            player.pause()
            try { vocalPlayers[deck]?.pause() } catch (_: Exception) {}
            recordViews[deck]?.setPlaying(false)
            status[deck]?.text = "PAUSED"
        } else {
            player.start()
            try { vocalPlayers[deck]?.start() } catch (_: Exception) {}
            recordViews[deck]?.setPlaying(true)
            status[deck]?.text = "PLAYING"
        }
    }

    private fun applyPitch(deck: Int): Boolean {
        val value = pitchBars[deck]?.progress ?: 80
        val manualSpeed = 1f + (value - 80) / 1000f
        val speed = (manualSpeed * syncRatios[deck]).coerceIn(0.5f, 2f)
        return try {
            val player = players[deck] ?: return false
            player.playbackParams = PlaybackParams()
                .setSpeed(speed)
                .setPitch(if (keyLock[deck]) 1f else speed)
            try { vocalPlayers[deck]?.playbackParams = PlaybackParams().setSpeed(speed).setPitch(if (keyLock[deck]) 1f else speed) } catch (_: Exception) {}
            true
        } catch (_: Exception) { false }
    }

    private fun setMasterDeck(deck: Int) {
        masterDeck = deck
        buildInterface()
        status.forEachIndexed { index, label ->
            label?.text = if (index == masterDeck) "MASTER DECK • BPM " + bpmValues[index] else "FOLLOWER • SYNC TO DECK " + if (masterDeck == 0) "A" else "B"
        }
    }

    private fun syncDeck(deck: Int) {
        if (deck == masterDeck) {
            status[deck]?.text = "SELECT THE OTHER DECK TO SYNC"
            return
        }
        val source = players[masterDeck]
        val target = players[deck]
        if (source == null || target == null) {
            status[deck]?.text = "LOAD BOTH DECKS FIRST"
            return
        }
        val sourceBpm = bpmValues[masterDeck].toFloatOrNull()
        val targetBpm = bpmValues[deck].toFloatOrNull()
        if (sourceBpm == null || targetBpm == null || sourceBpm <= 0f || targetBpm <= 0f) {
            status[deck]?.text = "WAIT FOR BOTH BPM READINGS"
            return
        }
        // Match follower tempo to the master, preserving the user's manual pitch offset.
        val ratio = (sourceBpm / targetBpm).coerceIn(0.5f, 2f)
        try {
            syncRatios[deck] = ratio
            if (!applyPitch(deck)) throw IllegalStateException("Playback speed unavailable")
            val sourcePeriod = 60000.0 / sourceBpm
            val targetPeriod = 60000.0 / targetBpm
            val sourceOffset = beatOffsetsMs[masterDeck].toDouble()
            val targetOffset = beatOffsetsMs[deck].toDouble()
            val sourcePosition = source.currentPosition.toDouble()
            val targetPosition = target.currentPosition.toDouble()
            val sourcePhase = ((sourcePosition - sourceOffset) % sourcePeriod + sourcePeriod) % sourcePeriod
            val targetPhaseWanted = sourcePhase / sourcePeriod * targetPeriod
            val currentBeatNumber = ((targetPosition - targetOffset) / targetPeriod).roundToLong()
            val aligned = (targetOffset + currentBeatNumber * targetPeriod + targetPhaseWanted)
                .coerceIn(0.0, target.duration.toDouble())
            target.seekTo(aligned.roundToInt())
            val followerName = if (deck == 0) "A" else "B"
            val masterName = if (masterDeck == 0) "A" else "B"
            status[deck]?.text = String.format(java.util.Locale.US,
                "SYNCED TO %s • %.1f BPM • TEMPO %+.1f%%", masterName, sourceBpm,
                (ratio - 1f) * 100f)
            status[masterDeck]?.text = String.format(java.util.Locale.US, "MASTER • %.1f BPM", sourceBpm)
        } catch (_: Exception) {
            syncRatios[deck] = 1f
            applyPitch(deck)
            status[deck]?.text = "SYNC FAILED — PLAYBACK ENGINE REJECTED CHANGE"
        }
    }

    private fun toggleBass(deck: Int) {
        bassOn[deck] = !bassOn[deck]
        try { bassEffects[deck]?.enabled = bassOn[deck] } catch (_: Exception) {}
        status[deck]?.text = if (bassOn[deck]) "BASS BOOST ON" else "BASS BOOST OFF"
    }

    private fun toggleReverb(deck: Int) {
        reverbOn[deck] = !reverbOn[deck]
        try { reverbEffects[deck]?.enabled = reverbOn[deck] } catch (_: Exception) {}
        status[deck]?.text = if (reverbOn[deck]) "REVERB ON" else "REVERB OFF"
    }

    private fun startAutoMix() {
        if (autoMixActive) {
            stopAutoMix("AUTOMIX STOPPED")
            return
        }
        val a = players[0]
        val b = players[1]
        if (a == null || b == null) {
            status.forEach { it?.text = "AUTOMIX NEEDS BOTH DECKS LOADED" }
            return
        }

        val aPlaying = try { a.isPlaying } catch (_: Exception) { false }
        val bPlaying = try { b.isPlaying } catch (_: Exception) { false }
        autoMixFrom = when {
            aPlaying && !bPlaying -> 0
            bPlaying && !aPlaying -> 1
            else -> 0
        }
        autoMixTo = 1 - autoMixFrom
        autoMixStartTime = android.os.SystemClock.elapsedRealtime()
        autoMixActive = true

        try {
            crossfade = if (autoMixFrom == 0) 0f else 1f
            if (!aPlaying && !bPlaying) a.start()
            val incoming = players[autoMixTo] ?: return
            incoming.seekTo(0)
            incoming.start()
            recordViews[autoMixTo]?.setPlaying(true)
            applyMix()
        } catch (_: Exception) {
            stopAutoMix("AUTOMIX COULD NOT START")
            return
        }

        status[autoMixFrom]?.text = "AUTOMIX • TRANSITIONING OUT"
        status[autoMixTo]?.text = "AUTOMIX • TRANSITIONING IN"
        val task = object : Runnable {
            override fun run() {
                if (!autoMixActive) return
                val elapsed = android.os.SystemClock.elapsedRealtime() - autoMixStartTime
                val fraction = (elapsed.toFloat() / autoMixDurationMs).coerceIn(0f, 1f)
                crossfade = if (autoMixFrom == 0) fraction else 1f - fraction
                applyMix()
                if (fraction >= 1f) {
                    try { players[autoMixFrom]?.pause()
                        recordViews[autoMixFrom]?.setPlaying(false) } catch (_: Exception) {}
                    autoMixActive = false
                    autoMixRunnable = null
                    status[autoMixFrom]?.text = "AUTOMIX • TRANSITION COMPLETE"
                    status[autoMixTo]?.text = "PLAYING • AUTOMIX COMPLETE"
                    if (playlistActive) onPlaylistTransitionComplete()
                } else {
                    handler.postDelayed(this, 50L)
                }
            }
        }
        autoMixRunnable = task
        handler.post(task)
    }

    private fun stopAutoMix(message: String) {
        autoMixRunnable?.let { handler.removeCallbacks(it) }
        autoMixRunnable = null
        autoMixActive = false
        status.forEach { it?.text = message }
        applyMix()
    }

    private fun applyMix() {
        val a = kotlin.math.cos(crossfade * Math.PI / 2.0).toFloat()
        val b = kotlin.math.sin(crossfade * Math.PI / 2.0).toFloat()
        val gains = floatArrayOf(a, b)
        for (deck in 0..1) {
            val base = (volumes[deck] * channelFaders[deck] * gains[deck] * masterGain).coerceIn(0f, 1f)
            val instrumentalGain = if (stemReady[deck] && !instrumentalEnabled[deck]) 0f else base
            val vocalGain = if (vocalEnabled[deck]) base else 0f
            try { players[deck]?.setVolume(instrumentalGain, instrumentalGain) } catch (_: Exception) {}
            try { vocalPlayers[deck]?.setVolume(vocalGain, vocalGain) } catch (_: Exception) {}
        }
    }

    private fun setEqBand(deck: Int, logicalBand: Int, level: Int) {
        try {
            val eq = equalizers[deck] ?: return
            if (eq.numberOfBands < 1) return
            val targetHz = when (logicalBand) { 0 -> 100; 1 -> 1000; else -> 8000 }
            var best: Short = 0
            var distance = Int.MAX_VALUE
            for (i in 0 until eq.numberOfBands) {
                val range = eq.getBandFreqRange(i.toShort())
                val centre = (range[0].toInt() + range[1].toInt()) / 2
                val d = kotlin.math.abs(centre - targetHz * 1000)
                if (d < distance) { distance = d; best = i.toShort() }
            }
            val bounded = level.coerceIn(eq.bandLevelRange[0].toInt(), eq.bandLevelRange[1].toInt())
            eq.setBandLevel(best, bounded.toShort())
        } catch (_: Exception) {}
    }

    private fun timeText(ms: Int): String {
        val seconds = (ms.coerceAtLeast(0) / 1000)
        return String.format(java.util.Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private fun pill(value: String, color: Int) = TextView(this).apply {
        text = value
        textSize = 8f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color)
        setPadding(dp(8), dp(5), dp(8), dp(5))
        setBackgroundColor(FusionStyle.PANEL2)
    }

    private fun roundTransportButton(value: String, color: Int, action: () -> Unit) =
        actionButton(value, color, action).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(color)
                setStroke(dp(1), 0x66FFFFFF)
            }
            setTextColor(if (color == FusionStyle.PANEL2) FusionStyle.TEXT else 0xFF07111B.toInt())
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            elevation = dp(3).toFloat()
        }

    private fun actionButton(value: String, color: Int, action: () -> Unit) =
        Button(this).apply {
            text = value
            textSize = 10f
            isAllCaps = false
            setTextColor(if (color == FusionStyle.PANEL2) FusionStyle.TEXT else FusionStyle.BG)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(color))
            minHeight = dp(42)
            setPadding(dp(5), 0, dp(5), 0)
            setOnClickListener { action() }
        }

    private fun full() = LinearLayout.LayoutParams(-1, -2)
    private fun margin(l: Int, t: Int, r: Int, b: Int) =
        LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(l), dp(t), dp(r), dp(b))
        }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        for (deck in 0..1) {
            loadTokens[deck]++
            analysisTokens[deck]++
        }
        handler.removeCallbacks(progressTask)
        controllerMidi?.close()
        autoMixRunnable?.let { handler.removeCallbacks(it) }
        autoMixActive = false
        players.forEach { it?.release() }
        vocalPlayers.forEach { try { it?.release() } catch (_: Exception) {} }
        pendingPlayers.forEach { try { it?.release() } catch (_: Exception) {} }
        recordViews.forEach { it?.setPlaying(false) }
        equalizers.forEach { try { it?.release() } catch (_: Exception) {} }
        bassEffects.forEach { try { it?.release() } catch (_: Exception) {} }
        reverbEffects.forEach { try { it?.release() } catch (_: Exception) {} }
        super.onDestroy()
    }
}

private class VerticalEqFaderView(
    context: android.content.Context,
    private val accent: Int,
    initial: Int,
    private val onValue: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var value = initial.coerceIn(0, 100)
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_DOWN || event.action == android.view.MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            value = (100 - (event.y / height.coerceAtLeast(1) * 100f).toInt()).coerceIn(0, 100)
            onValue(value); invalidate(); return true
        }
        if (event.action == android.view.MotionEvent.ACTION_UP) { performClick(); return true }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val top = dp(7).toFloat()
        val bottom = height - dp(7).toFloat()
        paint.color = 0xFF394149.toInt()
        paint.strokeWidth = dp(4).toFloat()
        canvas.drawLine(cx, top, cx, bottom, paint)
        val y = bottom - (bottom - top) * value / 100f
        paint.color = accent
        canvas.drawRoundRect(cx - dp(5), y - dp(5), cx + dp(5), y + dp(5), dp(3).toFloat(), dp(3).toFloat(), paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class RotaryEqKnobView(
    context: android.content.Context,
    private val accent: Int,
    initial: Int,
    private val onValue: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var value = initial.coerceIn(0, 100)
    private var lastY = 0f
    private fun setFromTouch(y: Float) {
        value = (value + ((lastY - y) / dp(1).toFloat() * 0.8f).toInt()).coerceIn(0, 100)
        lastY = y
        onValue(value)
        invalidate()
    }
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                setFromTouch(event.y)
                return true
            }
            android.view.MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.39f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3).toFloat()
        paint.color = 0xFF354255.toInt()
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135f, 270f, false, paint)
        paint.color = accent
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135f, 270f * value / 100f, false, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF263244.toInt()
        canvas.drawCircle(cx, cy, radius * 0.78f, paint)
        paint.color = 0xFF0A1019.toInt()
        canvas.drawCircle(cx, cy, radius * 0.61f, paint)
        val angle = Math.toRadians((135.0 + 270.0 * value / 100.0))
        val inner = radius * 0.18f
        val outer = radius * 0.55f
        paint.color = 0xFFF4F7FC.toInt()
        paint.strokeWidth = dp(2).toFloat()
        canvas.drawLine(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner,
            cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer, paint)
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawCircle(cx, cy, dp(2).toFloat(), paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class VerticalFaderView(
    context: android.content.Context,
    private val accent: Int,
    initial: Int,
    private val onValue: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var value = initial.coerceIn(0, 100)
    private fun update(y: Float) {
        value = ((1f - (y / height.coerceAtLeast(1))) * 100f).toInt().coerceIn(0, 100)
        onValue(value)
        invalidate()
    }
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                update(event.y)
                return true
            }
            android.view.MotionEvent.ACTION_UP -> { performClick(); return true }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val top = dp(9).toFloat()
        val bottom = height - dp(9).toFloat()
        paint.color = 0xFF080B12.toInt()
        canvas.drawRoundRect(RectF(cx - dp(4), top, cx + dp(4), bottom), dp(4).toFloat(), dp(4).toFloat(), paint)
        val y = bottom - (bottom - top) * value / 100f
        paint.color = accent
        canvas.drawRoundRect(RectF(cx - dp(2), y, cx + dp(2), bottom), dp(2).toFloat(), dp(2).toFloat(), paint)
        paint.color = 0xFFEAF2FF.toInt()
        canvas.drawRoundRect(RectF(dp(5).toFloat(), y - dp(6), width - dp(5).toFloat(), y + dp(6)), dp(3).toFloat(), dp(3).toFloat(), paint)
        paint.color = 0xFF8998AD.toInt()
        paint.textSize = dp(8).toFloat()
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("$value", cx, height - dp(1).toFloat(), paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class JogWheelView(
    context: android.content.Context,
    private val accent: Int,
    private val onScrub: (Float) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastX = 0f
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val delta = event.x - lastX
                lastX = event.x
                onScrub(delta * 45f)
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                performClick()
                return true
            }
        }
        return true
    }
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.46f
        paint.color = 0xFF273244.toInt()
        canvas.drawCircle(cx, cy, radius, paint)
        paint.color = 0xFF080B12.toInt()
        canvas.drawCircle(cx, cy, radius * 0.87f, paint)
        paint.color = 0xFF364357.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        for (i in 0..5) canvas.drawCircle(cx, cy, radius * (0.35f + i * 0.085f), paint)
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawCircle(cx, cy, radius * 0.24f, paint)
        paint.color = 0xFF080B12.toInt()
        canvas.drawCircle(cx, cy, radius * 0.11f, paint)
        paint.color = 0xFFB7C3D4.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = radius * 0.15f
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("F", cx, cy + radius * 0.055f, paint)
    }
}

private class OverlayWaveformView(
    context: android.content.Context,
    private val posA: () -> Long, private val durA: () -> Long, private val seekA: (Long) -> Unit,
    private val posB: () -> Long, private val durB: () -> Long, private val seekB: (Long) -> Unit
) : View(context) {
    val deckA = WaveformView(context, FusionStyle.CYAN, posA, durA, seekA)
    val deckB = WaveformView(context, FusionStyle.ORANGE, posB, durB, seekB)
    @Volatile private var peaksA = FloatArray(0)
    @Volatile private var peaksB = FloatArray(0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun refresh() { invalidate() }
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_DOWN || event.action == android.view.MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val a = event.y < height / 2f
            val dur = if (a) durA() else durB()
            val pos = if (a) posA() else posB()
            if (dur > 0L) {
                val progress = (pos.toFloat() / dur).coerceIn(0f, 1f)
                val span = 0.24f
                val start = (progress - span / 2f).coerceIn(0f, 1f - span)
                val target = ((start + event.x / width.coerceAtLeast(1) * span) * dur).toLong()
                if (a) seekA(target) else seekB(target)
            }
            return true
        }
        if (event.action == android.view.MotionEvent.ACTION_UP) { performClick(); return true }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    fun setPeaks(deck: Int, values: FloatArray) { if (deck == 0) { peaksA = values.copyOf(); deckA.setPeaks(values) } else { peaksB = values.copyOf(); deckB.setPeaks(values) }; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF080E17.toInt())
        val mid = height / 2f
        fun draw(data: FloatArray, pos: Long, dur: Long, top: Float, bottom: Float, colour: Int) {
            if (data.isEmpty()) { paint.color = colour; paint.textSize = dp(8).toFloat(); paint.textAlign = Paint.Align.CENTER; canvas.drawText("LOAD TRACK", width / 2f, (top + bottom) / 2f + dp(3), paint); return }
            val progress = (pos.toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val span = 0.24f; val start = (progress - span / 2f).coerceIn(0f, 1f - span)
            val centre = (top + bottom) / 2f; val step = width.toFloat() / data.size
            for (i in data.indices) {
                val t = start + i.toFloat() / data.size * span
                val amp = data[(t * (data.size - 1)).toInt().coerceIn(0, data.lastIndex)].coerceIn(0.02f, 1f)
                val h = (bottom - top) * 0.43f * amp
                paint.color = if (t <= progress) 0xFFEAF2FF.toInt() else colour
                canvas.drawRoundRect(RectF(i * step, centre - h, i * step + step * 0.8f, centre + h), dp(1).toFloat(), dp(1).toFloat(), paint)
            }
            paint.color = colour; paint.strokeWidth = dp(1).toFloat()
            canvas.drawLine(((progress - start) / span).coerceIn(0f, 1f) * width, top, ((progress - start) / span).coerceIn(0f, 1f) * width, bottom, paint)
        }
        draw(peaksA, posA(), durA(), 0f, mid, FusionStyle.CYAN)
        draw(peaksB, posB(), durB(), mid, height.toFloat(), FusionStyle.ORANGE)
        paint.color = 0xFF718096.toInt(); canvas.drawLine(0f, mid, width.toFloat(), mid, paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class WaveformView(
    context: android.content.Context,
    private val accent: Int,
    private val positionMs: () -> Long,
    private val durationMs: () -> Long,
    private val seekToMs: (Long) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    @Volatile private var peaks = FloatArray(0)
    fun setPeaks(values: FloatArray) {
        peaks = values.copyOf()
        invalidate()
    }
    fun refresh() = invalidate()

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val duration = durationMs()
                if (duration > 0L && width > 0) {
                    val progress = (positionMs().toFloat() / duration).coerceIn(0f, 1f)
                    val visibleFraction = 0.24f
                    val start = (progress - visibleFraction / 2f).coerceIn(0f, 1f - visibleFraction)
                    val target = start + (event.x / width).coerceIn(0f, 1f) * visibleFraction
                    seekToMs((target * duration).toLong())
                }
                return true
            }
            android.view.MotionEvent.ACTION_UP -> { performClick(); return true }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF0A1019.toInt())
        val data = peaks
        val mid = height / 2f
        if (data.isEmpty()) {
            paint.color = 0xFF718096.toInt()
            paint.textSize = dp(10).toFloat()
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("ANALYSING AUDIO WAVEFORM…", width / 2f, mid + dp(3), paint)
            return
        }
        val duration = durationMs().coerceAtLeast(1L)
        val progress = (positionMs().coerceIn(0L, duration).toFloat() / duration).coerceIn(0f, 1f)
        val visibleFraction = 0.24f
        val start = (progress - visibleFraction / 2f).coerceIn(0f, 1f - visibleFraction)
        val count = data.size
        val step = width.toFloat() / count
        val barWidth = (step * 0.82f).coerceAtLeast(1f)
        for (i in data.indices) {
            val trackProgress = start + (i.toFloat() / count) * visibleFraction
            val source = (trackProgress * (data.size - 1)).toInt().coerceIn(0, data.lastIndex)
            val amp = data[source].coerceIn(0.015f, 1f)
            val h = (height * 0.44f * amp).coerceAtLeast(dp(1).toFloat())
            val x = i * step + (step - barWidth) / 2f
            paint.color = if (trackProgress <= progress) 0xFFEAF7FF.toInt() else accent
            canvas.drawRoundRect(RectF(x, mid - h, x + barWidth, mid + h), dp(1).toFloat(), dp(1).toFloat(), paint)
        }
        // Fixed centre playhead: the waveform scrolls beneath it as the track plays.
        val playheadX = ((progress - start) / visibleFraction).coerceIn(0f, 1f) * width
        paint.color = 0xFFFFFFFF.toInt()
        paint.strokeWidth = dp(2).toFloat()
        canvas.drawLine(playheadX, 0f, playheadX, height.toFloat(), paint)
        paint.color = 0xFF263448.toInt()
        paint.strokeWidth = dp(1).toFloat()
        canvas.drawLine(0f, mid, width.toFloat(), mid, paint)
        paint.color = 0xFF8D9AAF.toInt()
        paint.textSize = dp(8).toFloat()
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("−", dp(4).toFloat(), dp(10).toFloat(), paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("+", width - dp(4).toFloat(), dp(10).toFloat(), paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}


private class RecordView(
    context: android.content.Context,
    private val accent: Int,
    private val deckLabel: String
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    @Volatile private var artwork: Bitmap? = null
    @Volatile private var playing = false
    private var angle = 0f

    fun setArtwork(bitmap: Bitmap?) {
        artwork = bitmap
        invalidate()
    }

    fun setPlaying(value: Boolean) {
        if (playing != value) {
            playing = value
            invalidate()
        }
    }

    fun refresh() {
        if (playing) {
            angle = (angle + 4.2f) % 360f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val radius = side * 0.47f
        canvas.save()
        canvas.rotate(angle, cx, cy)

        paint.color = 0xFF05070B.toInt()
        canvas.drawCircle(cx, cy, radius, paint)
        paint.color = 0xFF252D3A.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1).toFloat()
        for (i in 1..9) {
            val r = radius * (0.42f + i * 0.055f)
            canvas.drawCircle(cx, cy, r, paint)
        }
        paint.style = Paint.Style.FILL

        val artRadius = radius * 0.43f
        val art = artwork
        if (art != null && !art.isRecycled) {
            val save = canvas.save()
            val clip = android.graphics.Path().apply {
                addCircle(cx, cy, artRadius, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clip)
            val scale = maxOf((artRadius * 2f) / art.width, (artRadius * 2f) / art.height)
            val w = art.width * scale
            val h = art.height * scale
            val dest = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            paint.color = android.graphics.Color.WHITE
            canvas.drawBitmap(art, null, dest, paint)
            canvas.restoreToCount(save)
        } else {
            paint.color = accent
            canvas.drawCircle(cx, cy, artRadius, paint)
            paint.color = FusionStyle.BG
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = artRadius * 1.05f
            paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(deckLabel, cx, cy + artRadius * 0.36f, paint)
        }
        paint.color = 0xFFEAF2FF.toInt()
        canvas.drawCircle(cx, cy, dp(3).toFloat(), paint)
        canvas.restore()

        paint.color = if (playing) accent else FusionStyle.MUTED
        paint.textSize = dp(8).toFloat()
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(if (playing) "●  DECK $deckLabel PLAYING" else "DECK $deckLabel • STOPPED",
            cx, height - dp(1).toFloat(), paint)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
