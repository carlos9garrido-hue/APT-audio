#include <jni.h>
#include <stdlib.h>
#include "dsp.h"
#include "lame.h"

#define OUT_SIZE 8192

typedef struct { Dsp *dsp; lame_t mp3; } Engine;

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_com_aptaudio_app_Engine_##name

JNI(jlong, create)(JNIEnv *env, jobject self, jstring model) {
    Engine *e = calloc(1, sizeof(Engine));
    const char *path = (*env)->GetStringUTFChars(env, model, NULL);
    e->dsp = dsp_create(path);
    (*env)->ReleaseStringUTFChars(env, model, path);
    e->mp3 = lame_init();
    lame_set_in_samplerate(e->mp3, 48000);
    lame_set_out_samplerate(e->mp3, 48000);
    lame_set_num_channels(e->mp3, 1);
    lame_set_mode(e->mp3, MONO);
    lame_set_brate(e->mp3, 128);
    lame_set_quality(e->mp3, 5);
    lame_set_bWriteVbrTag(e->mp3, 0);
    lame_init_params(e->mp3);
    return (jlong)(intptr_t)e;
}

/* Limpia el bloque y lo codifica. Devuelve los bytes MP3 escritos en out. */
JNI(jint, encode)(JNIEnv *env, jobject self, jlong handle, jshortArray pcm,
                  jfloat amount, jboolean boost, jboolean studio,
                  jbyteArray out, jfloatArray level) {
    Engine *e = (Engine *)(intptr_t)handle;
    int16_t frame[FRAME];
    unsigned char mp3[OUT_SIZE];
    (*env)->GetShortArrayRegion(env, pcm, 0, FRAME, frame);
    float top = dsp_process(e->dsp, frame, amount, boost, studio);
    (*env)->SetFloatArrayRegion(env, level, 0, 1, &top);
    int n = lame_encode_buffer(e->mp3, frame, frame, FRAME, mp3, OUT_SIZE);
    if (n > 0) (*env)->SetByteArrayRegion(env, out, 0, n, (jbyte *)mp3);
    return n;
}

JNI(jint, flush)(JNIEnv *env, jobject self, jlong handle, jbyteArray out) {
    Engine *e = (Engine *)(intptr_t)handle;
    unsigned char mp3[OUT_SIZE];
    int n = lame_encode_flush(e->mp3, mp3, OUT_SIZE);
    if (n > 0) (*env)->SetByteArrayRegion(env, out, 0, n, (jbyte *)mp3);
    return n;
}

JNI(void, destroy)(JNIEnv *env, jobject self, jlong handle) {
    Engine *e = (Engine *)(intptr_t)handle;
    lame_close(e->mp3);
    dsp_destroy(e->dsp);
    free(e);
}
