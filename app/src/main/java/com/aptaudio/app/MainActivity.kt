package com.aptaudio.app

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.WindowManager
import android.widget.*

class MainActivity : Activity() {
    private lateinit var recorder: Recorder
    private lateinit var button: Button
    private lateinit var meter: ProgressBar
    private lateinit var clock: Chronometer
    private lateinit var list: LinearLayout
    private var player: MediaPlayer? = null
    private var recording = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recorder = Recorder(
            applicationContext,
            onLevel = { level -> runOnUiThread { meter.progress = (level * 100).toInt() } },
            onFinished = { error -> runOnUiThread { finished(error) } }
        )

        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "APT Audio"
            textSize = 28f
            gravity = Gravity.CENTER
        })
        clock = Chronometer(this).apply { textSize = 40f; gravity = Gravity.CENTER }
        root.addView(clock)
        meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        root.addView(meter)
        button = Button(this).apply {
            text = "Grabar"
            textSize = 22f
            setOnClickListener { if (recording) stopRecording() else startRecording() }
        }
        root.addView(button)
        root.addView(option("Limpiar ruido con IA") { recorder.denoise = it })
        val strength = TextView(this).apply { text = "Intensidad de limpieza: 60 %" }
        root.addView(strength)
        root.addView(SeekBar(this).apply {
            max = 100
            progress = 60
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    recorder.amount = value / 100f
                    strength.text = "Intensidad de limpieza: $value %"
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })
        root.addView(option("Subir voz baja") { recorder.boost = it })
        root.addView(option("Sonido de estudio") { recorder.studio = it })
        root.addView(TextView(this).apply {
            text = "Grabaciones (mantenga presionada una para compartir)"
            setPadding(0, pad, 0, 0)
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
        refresh()
    }

    private fun option(label: String, change: (Boolean) -> Unit) = Switch(this).apply {
        text = label
        isChecked = true
        setOnCheckedChangeListener { _, on -> change(on) }
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        stopPlayback()
        recording = true
        button.text = "Detener"
        clock.base = SystemClock.elapsedRealtime()
        clock.start()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        recorder.start()
    }

    private fun stopRecording() {
        button.isEnabled = false
        recorder.stop()
    }

    private fun finished(error: String?) {
        recording = false
        button.text = "Grabar"
        button.isEnabled = true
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
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME),
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("Music/APT Audio%"),
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { c ->
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(audio, c.getLong(0))
                list.addView(Button(this).apply {
                    text = c.getString(1)
                    isAllCaps = false
                    setOnClickListener { play(uri) }
                    setOnLongClickListener { share(uri); true }
                })
            }
        }
    }

    private fun play(uri: Uri) {
        if (recording) return
        val wasPlaying = player?.isPlaying == true
        stopPlayback()
        if (wasPlaying) return // un segundo toque detiene
        player = MediaPlayer.create(this, uri)?.apply { start() }
        if (player == null) toast("No se pudo reproducir")
    }

    private fun stopPlayback() {
        player?.release()
        player = null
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
        stopPlayback()
    }
}
