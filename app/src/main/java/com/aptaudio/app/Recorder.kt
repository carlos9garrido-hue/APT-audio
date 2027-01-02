package com.aptaudio.app

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue

private const val RATE = 48000
private const val FRAME = 480

/** Graba en un hilo aparte y guarda el MP3 en Música/APT Audio. */
class Recorder(
    private val context: Context,
    private val onLevel: (Float) -> Unit,
    private val onFinished: (String?) -> Unit
) {
    @Volatile var denoise = true
    @Volatile var amount = 0.4f
    @Volatile var keepOriginal = false
    @Volatile var boost = true
    @Volatile var studio = true
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        running = true
        Thread { record() }.start()
    }

    /** No bloquea: al terminar de procesar se llama a onFinished. */
    fun stop() {
        running = false
    }

    /** La IA se lee desde un archivo: se copia desde la app la primera vez. */
    private fun model(): String {
        val file = File(context.filesDir, "dfn3.tar.gz")
        if (!file.exists()) {
            val temp = File(context.filesDir, "dfn3.tmp")
            context.assets.open("dfn3.bin").use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            check(temp.renameTo(file)) { "No se pudo preparar la IA" }
        }
        return file.path
    }

    private fun create(name: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/APT Audio")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        return context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("No se pudo crear el archivo")
    }

    private fun publish(uri: Uri) {
        val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
        context.contentResolver.update(uri, done, null, null)
    }

    /** Segundo MP3 sin ningún filtro, para comparar. */
    private inner class Original(stamp: String) {
        private val uri = create("APT $stamp original.mp3")
        private val file = context.contentResolver.openOutputStream(uri)!!
        private val handle = Engine.create("")
        private val out = ByteArray(8192)
        private val level = FloatArray(1)

        fun write(pcm: ShortArray) {
            val n = Engine.encode(handle, pcm.copyOf(), -1f, false, false, out, level)
            if (n > 0) file.write(out, 0, n)
        }

        fun close() {
            file.write(out, 0, maxOf(Engine.flush(handle, out), 0))
            file.close()
            Engine.destroy(handle)
            publish(uri)
        }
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
            uri = create("APT $stamp.mp3")

            // Un hilo solo captura y otro procesa: así no se pierde audio
            // si la IA tarda más en un teléfono lento.
            val queue = LinkedBlockingQueue<ShortArray>()
            val end = ShortArray(0)
            var micError: String? = null
            mic.startRecording()
            val capture = Thread {
                while (running) {
                    val pcm = ShortArray(FRAME)
                    var got = 0
                    while (got < FRAME) {
                        val n = mic.read(pcm, got, FRAME - got)
                        if (n <= 0) break
                        got += n
                    }
                    if (got < FRAME) {
                        micError = "Se interrumpió el micrófono"
                        running = false
                    } else {
                        queue.put(pcm)
                    }
                }
                queue.put(end)
            }
            capture.start()

            try {
                handle = Engine.create(model())
                val out = ByteArray(8192)
                val level = FloatArray(1)
                resolver.openOutputStream(uri)!!.use { file ->
                    var count = 0
                    val copy = if (keepOriginal) Original(stamp) else null
                    while (true) {
                        val pcm = queue.take()
                        if (pcm === end) break
                        copy?.write(pcm) // antes de que el filtro modifique el bloque
                        val bytes = Engine.encode(
                            handle, pcm, if (denoise) amount else 0f, boost, studio, out, level
                        )
                        check(bytes >= 0) { "Falló la codificación MP3" }
                        file.write(out, 0, bytes)
                        if (++count % 5 == 0) onLevel(level[0])
                    }
                    file.write(out, 0, maxOf(Engine.flush(handle, out), 0))
                    copy?.close()
                }
                error = micError
            } finally {
                running = false
                capture.join()
            }
        } catch (e: Exception) {
            error = e.message ?: "Error al grabar"
        } finally {
            mic?.release()
            if (handle != 0L) Engine.destroy(handle)
            // Se conserva lo grabado aunque haya fallado a la mitad.
            uri?.let { publish(it) }
            onFinished(error)
        }
    }
}
