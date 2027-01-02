package com.aptaudio.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast

/** Reproductor fijo en la parte inferior: pausa, barra de avance y saltos. */
class Player(private val context: Context, private val share: (Uri) -> Unit) {
    private var media: MediaPlayer? = null
    private var current: Uri? = null
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setOnAudioFocusChangeListener { if (it < 0) pause() }
        .build()

    private val title = context.label("", 15f)
    private val bar = SeekBar(context).apply { paint() }
    private val elapsed = context.label("0:00", 12f, GREY)
    private val total = context.label("0:00", 12f, GREY)
    private val toggle = context.circle(R.drawable.ic_play, WHITE, "Reproducir", 16)

    val view: LinearLayout = context.card().apply { visibility = View.GONE }

    private val tick = object : Runnable {
        override fun run() {
            val m = media ?: return
            bar.progress = m.currentPosition
            elapsed.text = time(m.currentPosition)
            if (m.isPlaying) handler.postDelayed(this, 200)
        }
    }

    init {
        view.addView(title.apply {
            maxLines = 1
            gravity = Gravity.CENTER
        })
        view.addView(bar)
        view.addView(context.row().apply {
            addView(elapsed, LinearLayout.LayoutParams(0, -2, 1f))
            addView(total)
        })
        view.addView(context.row().apply {
            fun add(button: View, size: Int) = addView(
                button,
                LinearLayout.LayoutParams(context.dp(size), context.dp(size)).apply {
                    setMargins(context.dp(10), 0, context.dp(10), 0)
                }
            )
            add(context.circle(R.drawable.ic_back, PURPLE, "Retroceder 10 segundos", 10), 44)
            add(toggle, 60)
            add(context.circle(R.drawable.ic_next, PURPLE, "Avanzar 10 segundos", 10), 44)
            add(context.circle(R.drawable.ic_share, PURPLE, "Compartir", 10), 44)
            getChildAt(0).setOnClickListener { jump(-10000) }
            getChildAt(2).setOnClickListener { jump(10000) }
            getChildAt(3).setOnClickListener { current?.let(share) }
        })
        toggle.setOnClickListener { if (media?.isPlaying == true) pause() else play() }
        bar.onChange { value, fromUser ->
            if (fromUser) {
                media?.seekTo(value)
                elapsed.text = time(value)
            }
        }
    }

    fun open(uri: Uri, name: String) {
        release()
        val m = MediaPlayer()
        try {
            m.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            )
            m.setDataSource(context, uri)
            m.prepare()
        } catch (e: Exception) {
            m.release()
            Toast.makeText(context, "No se pudo reproducir", Toast.LENGTH_LONG).show()
            return
        }
        m.setOnCompletionListener {
            pause()
            it.seekTo(0)
            bar.progress = 0
            elapsed.text = time(0)
        }
        media = m
        current = uri
        title.text = name
        bar.max = m.duration
        total.text = time(m.duration)
        view.visibility = View.VISIBLE
        play()
    }

    private fun play() {
        val m = media ?: return
        audio.requestAudioFocus(focus)
        m.start()
        toggle.setImageResource(R.drawable.ic_pause)
        toggle.contentDescription = "Pausar"
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun pause() {
        media?.takeIf { it.isPlaying }?.pause()
        audio.abandonAudioFocusRequest(focus)
        toggle.setImageResource(R.drawable.ic_play)
        toggle.contentDescription = "Reproducir"
    }

    private fun jump(ms: Int) {
        val m = media ?: return
        val to = (m.currentPosition + ms).coerceIn(0, m.duration)
        m.seekTo(to)
        bar.progress = to
        elapsed.text = time(to)
    }

    fun release() {
        handler.removeCallbacks(tick)
        pause()
        media?.release()
        media = null
        current = null
        view.visibility = View.GONE
    }
}
