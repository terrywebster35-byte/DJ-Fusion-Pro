package com.djfusionpro

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.ScrollView

private object FusionStyle {
    const val BG = 0xFF080B12.toInt()
    const val PANEL = 0xFF141A25.toInt()
    const val PANEL2 = 0xFF1C2533.toInt()
    const val LINE = 0xFF303B4D.toInt()
    const val TEXT = 0xFFF3F6FC.toInt()
    const val MUTED = 0xFF8D9AAF.toInt()
    const val CYAN = 0xFF16D6D0.toInt()
    const val ORANGE = 0xFFFFA64D.toInt()
}

class MainActivity : Activity() {
    private val players = arrayOfNulls<MediaPlayer>(2)
    private val labels = arrayOfNulls<TextView>(2)
    private val status = arrayOfNulls<TextView>(2)
    private val volumes = floatArrayOf(1f, 1f)
    private var crossfade = 0.5f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = FusionStyle.BG
        window.navigationBarColor = FusionStyle.BG

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(22))
            setBackgroundColor(FusionStyle.BG)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = column()
        brand.addView(text("DJ FUSION", 21f, FusionStyle.TEXT, true))
        brand.addView(text("PRO  •  PERFORMANCE MIXER", 9f, FusionStyle.CYAN, true))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(pill("ANDROID BETA", FusionStyle.CYAN))
        page.addView(header, full())

        val master = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setBackgroundColor(FusionStyle.PANEL)
        }
        master.addView(text("MASTER", 10f, FusionStyle.MUTED, true), LinearLayout.LayoutParams(0, -2, 1f))
        master.addView(text("●  AUDIO ENGINE READY", 9f, FusionStyle.CYAN, true))
        page.addView(master, margin(0, 12, 0, 10))

        page.addView(deckPanel(0), margin(0, 0, 0, 10))
        page.addView(mixerPanel(), margin(0, 0, 0, 10))\n        page.addView(featureModules(), margin(0, 0, 0, 10))
        page.addView(deckPanel(1), margin(0, 0, 0, 10))

        val library = column().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            setBackgroundColor(FusionStyle.PANEL)
        }
        library.addView(text("MUSIC LIBRARY", 12f, FusionStyle.TEXT, true))
        library.addView(text("Load tracks from your device using either deck's LOAD button.", 11f, FusionStyle.MUTED))
        page.addView(library, margin(0, 0, 0, 8))
        page.addView(text("DJ FUSION PRO  •  ORIGINAL INTERFACE", 9f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }, full())

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(FusionStyle.BG)
            addView(page)
        })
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
        status[deck] = text("00:00  /  --:--       BPM --.-       KEY --", 10f, FusionStyle.MUTED)
        panel.addView(status[deck], full())

        panel.addView(WaveformView(this, accent), LinearLayout.LayoutParams(-1, dp(46)).apply {
            topMargin = dp(9)
            bottomMargin = dp(8)
        })

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(JogWheelView(this, accent), LinearLayout.LayoutParams(dp(112), dp(112)))
        val right = column().apply {
            setPadding(dp(12), 0, 0, 0)
        }
        right.addView(actionButton("LOAD TRACK", accent) { selectAudio(deck) }, full())
        right.addView(actionButton("▶   PLAY / PAUSE", FusionStyle.PANEL2) { toggle(deck) }, margin(0, 6, 0, 0))
        right.addView(text("DECK LEVEL", 9f, FusionStyle.MUTED, true).apply {
            setPadding(0, dp(8), 0, 0)
        }, full())
        right.addView(SeekBar(this).apply {
            max = 100
            progress = 100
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

        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("CUE", "SYNC", "LOOP", "HOT CUE").forEach {
            quick.addView(text(it, 9f, FusionStyle.MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(9), dp(7), dp(2))
                setBackgroundColor(FusionStyle.PANEL2)
            }, LinearLayout.LayoutParams(0, dp(31), 1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
        panel.addView(quick, margin(0, 9, 0, 0))
        panel.addView(text("Performance controls shown as layout preview", 8f, FusionStyle.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        }, full())
        return panel
    }

    private fun mixerPanel(): View {
        val panel = column().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(FusionStyle.PANEL2)
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(text("4-CHANNEL MIXER", 12f, FusionStyle.TEXT, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(pill("CH 1–2 ACTIVE", FusionStyle.CYAN))
        panel.addView(heading, full())

        val strips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
        }
        for (channel in 0..3) {
            val active = channel < 2
            val accent = if (channel % 2 == 0) FusionStyle.CYAN else FusionStyle.ORANGE
            val strip = column().apply {
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(7), dp(3), dp(7))
                setBackgroundColor(if (active) FusionStyle.PANEL else FusionStyle.BG)
                alpha = if (active) 1f else 0.48f
            }
            strip.addView(text("CH ${channel + 1}", 10f, accent, true).apply {
                gravity = Gravity.CENTER
            }, full())
            strip.addView(text(if (active) (if (channel == 0) "DECK A" else "DECK B") else "EXPANSION",
                7f, FusionStyle.MUTED, true).apply { gravity = Gravity.CENTER }, margin(0, 3, 0, 2))
            listOf("GAIN", "HI", "MID", "LOW").forEach { label ->
                strip.addView(text(label, 8f, FusionStyle.MUTED, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(5), 0, 0)
                }, full())
                if (label == "GAIN" && active) {
                    strip.addView(SeekBar(this).apply {
                        max = 100
                        progress = 100
                        progressTintList = android.content.res.ColorStateList.valueOf(accent)
                        thumbTintList = android.content.res.ColorStateList.valueOf(accent)
                        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                                volumes[channel] = value / 100f
                                applyMix()
                            }
                            override fun onStartTrackingTouch(bar: SeekBar?) {}
                            override fun onStopTrackingTouch(bar: SeekBar?) {}
                        })
                    }, LinearLayout.LayoutParams(-1, dp(24)))
                } else {
                    strip.addView(text("—", 10f, FusionStyle.MUTED).apply { gravity = Gravity.CENTER }, full())
                }
            }
            strips.addView(strip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            })
        }
        panel.addView(strips, full())

        val cross = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        cross.addView(text("A", 11f, FusionStyle.CYAN, true))
        cross.addView(SeekBar(this).apply {
            max = 100
            progress = 50
            progressTintList = android.content.res.ColorStateList.valueOf(FusionStyle.CYAN)
            thumbTintList = android.content.res.ColorStateList.valueOf(FusionStyle.TEXT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    crossfade = value / 100f
                    applyMix()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        cross.addView(text("B", 11f, FusionStyle.ORANGE, true))
        panel.addView(cross, margin(0, 7, 0, 0))
        panel.addView(text("MASTER CROSSFADER", 8f, FusionStyle.MUTED, true).apply {
            gravity = Gravity.CENTER
        }, full())
        panel.addView(text("EQ, channel filters and FX controls are planned for the next engine stage.",
            8f, FusionStyle.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
        }, full())
        return panel
    }

    private fun featureModules(): View {
        val panel = column().apply {
            setPadding(dp(12), dp(11), dp(12), dp(11))
            setBackgroundColor(FusionStyle.PANEL)
        }
        panel.addView(text("PERFORMANCE MODULES", 11f, FusionStyle.TEXT, true), full())
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        listOf("FX", "SAMPLER", "STEMS", "VIDEO").forEachIndexed { index, title ->
            val accent = when (index) {
                0 -> 0xFFCB78FF.toInt()
                1 -> FusionStyle.CYAN
                2 -> FusionStyle.ORANGE
                else -> 0xFF8EA8FF.toInt()
            }
            row.addView(column().apply {
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(10), dp(3), dp(8))
                setBackgroundColor(FusionStyle.PANEL2)
                addView(text(title, 9f, accent, true).apply { gravity = Gravity.CENTER })
                addView(text("COMING NEXT", 7f, FusionStyle.MUTED).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(2), dp(7), dp(2), 0)
            })
        }
        panel.addView(row, full())
        return panel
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
                status[deck]?.text = "PLAYING       BPM --.-       KEY --"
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
            status[deck]?.text = "PAUSED"
        } else {
            player.start()
            status[deck]?.text = "PLAYING"
        }
    }

    private fun applyMix() {
        for (i in 0..1) {
            val gain = volumes[i] * if (i == 0) (1f - crossfade) else crossfade
            players[i]?.setVolume(gain, gain)
        }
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
        players.forEach { it?.release() }
        super.onDestroy()
    }
}

private class JogWheelView(context: android.content.Context, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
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

private class WaveformView(context: android.content.Context, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF0A1019.toInt())
        val mid = height / 2f
        paint.color = accent
        for (i in 0 until 76) {
            val x = width * i / 76f
            val wave = (kotlin.math.abs(kotlin.math.sin(i * 0.63)) * 0.68 +
                kotlin.math.abs(kotlin.math.cos(i * 0.21)) * 0.32).toFloat()
            val h = dp(3) + wave * height * 0.42f
            canvas.drawRoundRect(RectF(x, mid - h, x + dp(2), mid + h), dp(1).toFloat(), dp(1).toFloat(), paint)
        }
        paint.color = 0xFFFFFFFF.toInt()
        paint.strokeWidth = dp(1).toFloat()
        canvas.drawLine(width * 0.5f, 0f, width * 0.5f, height.toFloat(), paint)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
