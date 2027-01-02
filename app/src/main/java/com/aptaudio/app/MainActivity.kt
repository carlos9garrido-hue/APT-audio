package com.aptaudio.app

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.WindowManager
import android.widget.*

class MainActivity : Activity() {
    private lateinit var recorder: Recorder
    private lateinit var player: Player
    private lateinit var button: ImageButton
    private lateinit var status: TextView
    private lateinit var meter: ProgressBar
    private lateinit var clock: Chronometer
    private lateinit var list: LinearLayout
    private var recording = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recorder = Recorder(
            applicationContext,
            onLevel = { level -> runOnUiThread { meter.progress = (level * 100).toInt() } },
            onFinished = { error -> runOnUiThread { finished(error) } }
        )
        player = Player(this, ::share)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        content.addView(label("APT Audio", 26f).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.05f
        })
        clock = Chronometer(this).apply {
            textSize = 52f
            setTextColor(WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(8))
        }
        content.addView(clock)
        meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(WHITE)
        }
        content.addView(meter)

        button = circle(R.drawable.ic_mic, WHITE, "Grabar", 24).apply {
            setOnClickListener { if (recording) stopRecording() else startRecording() }
        }
        content.addView(button, LinearLayout.LayoutParams(dp(96), dp(96)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(16)
        })
        status = label("Toque para grabar", 14f, GREY).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(20))
        }
        content.addView(status)

        val settings = card()
        settings.addView(option("Limpiar ruido con IA") { recorder.denoise = it })
        val strength = label("Intensidad de limpieza: 40 %", 13f, GREY)
        settings.addView(strength)
        settings.addView(SeekBar(this).apply {
            max = 100
            progress = 40
            paint()
            onChange { value, _ ->
                recorder.amount = value / 100f
                strength.text = "Intensidad de limpieza: $value %"
            }
        })
        settings.addView(option("Subir voz baja") { recorder.boost = it })
        settings.addView(option("Sonido de estudio") { recorder.studio = it })
        settings.addView(option("Guardar también el original") { recorder.keepOriginal = it }
            .apply { isChecked = false })
        content.addView(settings)

        content.addView(label("Mis grabaciones", 18f).apply { setPadding(0, dp(24), 0, dp(4)) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PURPLE)
            fitsSystemWindows = true
        }
        root.addView(
            ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(-1, 0, 1f)
        )
        root.addView(player.view, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(12), dp(4), dp(12), dp(12))
        })
        setContentView(root)
        refresh()
    }

    private fun option(text: String, change: (Boolean) -> Unit) = Switch(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(WHITE)
        isChecked = true
        thumbTintList = ColorStateList.valueOf(WHITE)
        trackTintList = ColorStateList.valueOf(GREY)
        setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _, on -> change(on) }
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        player.release()
        recording = true
        button.setImageResource(R.drawable.ic_stop)
        button.contentDescription = "Detener"
        status.text = "Grabando…"
        clock.base = SystemClock.elapsedRealtime()
        clock.start()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        recorder.start()
    }

    private fun stopRecording() {
        button.isEnabled = false
        button.alpha = 0.5f
        status.text = "Guardando…"
        clock.stop()
        recorder.stop()
    }

    private fun finished(error: String?) {
        recording = false
        button.setImageResource(R.drawable.ic_mic)
        button.contentDescription = "Grabar"
        button.isEnabled = true
        button.alpha = 1f
        status.text = "Toque para grabar"
        clock.stop()
        meter.progress = 0
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        toast(error ?: "Guardado en Música/APT Audio")
        refresh()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
        else toast("Se necesita permiso para usar el micrófono")
    }

    private fun refresh() {
        list.removeAllViews()
        val audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        contentResolver.query(
            audio,
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION
            ),
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("Music/APT Audio%"),
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(audio, c.getLong(0))
                val name = c.getString(1).removeSuffix(".mp3")
                val length = c.getInt(2)
                val item = card().apply {
                    addView(label(name, 16f))
                    addView(label(if (length > 0) "MP3 · ${time(length)}" else "MP3", 13f, GREY))
                    setOnClickListener {
                        if (recording) toast("Detenga la grabación para escuchar")
                        else player.open(uri, name)
                    }
                }
                list.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }
        if (list.childCount == 0) list.addView(label("Todavía no hay grabaciones", 14f, GREY))
    }

    private fun share(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("audio/mpeg")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Compartir"))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onStop() {
        super.onStop()
        // Android corta el micrófono en segundo plano: se guarda lo grabado.
        if (recording) stopRecording()
        player.pause()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
