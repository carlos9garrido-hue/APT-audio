package com.aptaudio.app

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val RATE = 48000
private const val FRAME = 480

/** Graba en un hilo aparte y guarda el MP3 en Música/APT Audio. */
class Recorder(
    private val context: Context,
    private val onLevel: (Float) -> Unit,
    private val onFinished: (String?) -> Unit
) {
    @Volatile var denoise = true
    @Volatile var amount = 0.6f
    @Volatile var boost = true
    @Volatile var studio = true
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread { record() }.also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join(2000)
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun record() {
        var mic: AudioRecord? = null
        var uri: Uri? = null
        var handle = 0L
        var error: String? = null
        val resolver = context.contentResolver
        try {
            val min = AudioRecord.getMinBufferSize(
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            mic = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, RATE) // medio segundo de margen
            )
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "No se pudo abrir el micrófono" }

            val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "APT $stamp.mp3")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/APT Audio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo")

            handle = Engine.create()
            val pcm = ShortArray(FRAME)
            val out = ByteArray(8192)
            val level = FloatArray(1)
            resolver.openOutputStream(uri)!!.use { file ->
                mic.startRecording()
                var count = 0
                while (running) {
                    var got = 0
                    while (got < FRAME) {
                        val n = mic.read(pcm, got, FRAME - got)
                        check(n > 0) { "Se interrumpió el micrófono" }
                        got += n
                    }
                    val bytes = Engine.encode(handle, pcm, if (denoise) amount else 0f, boost, studio, out, level)
                    check(bytes >= 0) { "Falló la codificación MP3" }
                    file.write(out, 0, bytes)
                    if (++count % 5 == 0) onLevel(level[0])
                }
                file.write(out, 0, maxOf(Engine.flush(handle, out), 0))
            }
        } catch (e: Exception) {
            error = e.message ?: "Error al grabar"
        } finally {
            mic?.release()
            if (handle != 0L) Engine.destroy(handle)
            // Se conserva lo grabado aunque haya fallado a la mitad.
            uri?.let {
                val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                resolver.update(it, done, null, null)
            }
            onFinished(error)
        }
    }
}
