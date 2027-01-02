package com.aptaudio.app

/** Puente con el código nativo (limpieza con IA y codificación MP3). */
object Engine {
    init { System.loadLibrary("aptaudio") }

    external fun create(model: String): Long
    external fun encode(
        handle: Long, pcm: ShortArray, amount: Float, boost: Boolean,
        studio: Boolean, out: ByteArray, level: FloatArray
    ): Int
    external fun flush(handle: Long, out: ByteArray): Int
    external fun destroy(handle: Long)
}
