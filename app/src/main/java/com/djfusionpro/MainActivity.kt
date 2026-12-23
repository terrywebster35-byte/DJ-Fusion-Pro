package com.djfusionpro

import android.app.Activity
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    private val players = arrayOfNulls<MediaPlayer>(2)
    private val names = arrayOf("Deck A", "Deck B")
    private val labels = arrayOfNulls<TextView>(2)
    private val volumes = floatArrayOf(1f, 1f)
    private var crossfade = 0.5f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0C0F18.toInt()
        window.navigationBarColor = 0xFF0C0F18.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(18, 24, 18, 24)
            setBackgroundColor(0xFF0C0F18.toInt())
        }
        root.addView(TextView(this).apply {
            text = "DJ FUSION PRO"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(0xFF00E1D2.toInt())
        }, fullWidth())

        root.addView(TextView(this).apply {
            text = "TWO-DECK MIXER • ANDROID PREVIEW"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFCCCCCC.toInt())
            setPadding(0, 8, 0, 24)
        }, fullWidth())

        for (i in 0..1) {
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 12, 14, 12)
                setBackgroundColor(0xFF1B212F.toInt())
            }
            panel.addView(TextView(this).apply {
                text = names[i].uppercase()
                textSize = 19f
                setTextColor(0xFF00E1D2.toInt())
            }, fullWidth())
            labels[i] = TextView(this).apply {
                text = "No track loaded"
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                setPadding(0, 8, 0, 8)
            }
            panel.addView(labels[i], fullWidth())

            val row = LinearLayout(this)
            row.addView(Button(this).apply {
                text = "LOAD TRACK"
                setOnClickListener { selectAudio(i) }
            }, LinearLayout.LayoutParams(0, 52, 1f))
            row.addView(Button(this).apply {
                text = "PLAY / PAUSE"
                setOnClickListener { toggle(i) }
            }, LinearLayout.LayoutParams(0, 52, 1f))
            panel.addView(row, fullWidth())

            panel.addView(TextView(this).apply {
                text = "VOLUME"
                setTextColor(0xFFCCCCCC.toInt())
            }, fullWidth())
            panel.addView(SeekBar(this).apply {
                max = 100
                progress = 100
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        volumes[i] = value / 100f
                        applyMix()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }, fullWidth())
            root.addView(panel, fullWidth())
            root.addView(TextView(this).apply { text = " " }, fullWidth())
        }

        root.addView(TextView(this).apply {
            text = "CROSSFADER     A  ◀────────▶  B"
            setTextColor(0xFFFFFFFF.toInt())
        }, fullWidth())
        root.addView(SeekBar(this).apply {
            max = 100
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    crossfade = value / 100f
                    applyMix()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, fullWidth())

        root.addView(TextView(this).apply {
            text = "Load an audio file into either deck to begin."
            setTextColor(0xFFCCCCCC.toInt())
            setPadding(0, 18, 0, 0)
        }, fullWidth())

        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }

    private fun selectAudio(deck: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, 100 + deck)
    }

    @Deprecated("Uses activity result callback for this initial prototype")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || requestCode !in 100..101) return
        val deck = requestCode - 100
        val uri: Uri = data?.data ?: return
        try {
            players[deck]?.release()
            val player = MediaPlayer()
            player.setDataSource(this, uri)
            player.setOnPreparedListener {
                players[deck] = it
                it.start()
                labels[deck]?.text = uri.lastPathSegment ?: "Audio track loaded"
                applyMix()
            }
            player.setOnErrorListener { _, _, _ ->
                labels[deck]?.text = "Unable to play this file"
                true
            }
            player.prepareAsync()
            labels[deck]?.text = "Loading track…"
        } catch (_: Exception) {
            labels[deck]?.text = "Could not open audio file"
        }
    }

    private fun toggle(deck: Int) {
        val player = players[deck]
        if (player == null) {
            labels[deck]?.text = "Load a track first"
        } else if (player.isPlaying) {
            player.pause()
        } else {
            player.start()
        }
    }

    private fun applyMix() {
        for (i in 0..1) {
            val gain = volumes[i] * if (i == 0) (1f - crossfade) else crossfade
            players[i]?.setVolume(gain, gain)
        }
    }

    private fun fullWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    override fun onDestroy() {
        players.forEach { it?.release() }
        super.onDestroy()
    }
}
