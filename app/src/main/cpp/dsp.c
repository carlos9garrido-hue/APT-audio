#include "dsp.h"
#include <math.h>
#include <stdlib.h>
#include "deep_filter.h"

#define RATE 48000.0f
#define TARGET_RMS 0.125f   /* -18 dBFS */
#define MAX_GAIN 8.0f       /* +18 dB */
#define CEILING 0.89f       /* -1 dBFS */

typedef struct { float b0, b1, b2, a1, a2, z1, z2; } Biquad;

struct Dsp {
    DFState *df;
    Biquad highpass, mud, warmth, presence, air;
    float env;      /* nivel que sigue el compresor */
    float gain;     /* ganancia automática */
    float limiter;  /* reducción actual del limitador */
};

static float run(Biquad *f, float x) {
    float y = f->b0 * x + f->z1;
    f->z1 = f->b1 * x - f->a1 * y + f->z2;
    f->z2 = f->b2 * x - f->a2 * y;
    return y;
}

static Biquad norm(float b0, float b1, float b2, float a0, float a1, float a2) {
    Biquad f = { b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, 0, 0 };
    return f;
}

static Biquad highpass(float hz) {
    float w = 2 * (float)M_PI * hz / RATE, c = cosf(w), al = sinf(w) / 1.414f;
    return norm((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al);
}

static Biquad peak(float hz, float db, float q) {
    float w = 2 * (float)M_PI * hz / RATE, c = cosf(w), al = sinf(w) / (2 * q);
    float a = powf(10, db / 40);
    return norm(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a);
}

static Biquad highshelf(float hz, float db) {
    float w = 2 * (float)M_PI * hz / RATE, c = cosf(w), al = sinf(w) / 1.414f;
    float a = powf(10, db / 40), r = 2 * sqrtf(a) * al;
    return norm(a * ((a + 1) + (a - 1) * c + r), -2 * a * ((a - 1) + (a + 1) * c),
                a * ((a + 1) + (a - 1) * c - r), (a + 1) - (a - 1) * c + r,
                2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - r);
}

Dsp *dsp_create(const char *model) {
    Dsp *d = calloc(1, sizeof(Dsp));
    d->df = model[0] ? df_create(model, 100.0f) : NULL;
    d->highpass = highpass(80);
    d->mud = peak(350, -2.0f, 1.0f);
    d->warmth = peak(180, 1.5f, 0.9f);
    d->presence = peak(3500, 1.0f, 0.9f);
    d->air = highshelf(9000, 1.0f);
    d->gain = 1;
    d->limiter = 1;
    return d;
}

void dsp_destroy(Dsp *d) {
    if (d->df) df_free(d->df);
    free(d);
}

float dsp_process(Dsp *d, int16_t *pcm, float amount, int boost, int studio) {
    if (amount < 0) { /* sin procesar: solo medir */
        float peak = 0;
        for (int i = 0; i < FRAME; i++) peak = fmaxf(peak, fabsf(pcm[i] / 32768.0f));
        return peak;
    }
    float in[FRAME], clean[FRAME];
    for (int i = 0; i < FRAME; i++) in[i] = run(&d->highpass, pcm[i] / 32768.0f);

    /* Intensidad: límite de atenuación de 6 a 30 dB. Sin límite suena robótico. */
    df_set_atten_lim(d->df, 6.0f + 24.0f * amount);
    /* Devuelve la relación voz/ruido estimada, que sirve para detectar voz. */
    float snr = df_process_frame(d->df, in, clean);

    float energy = 0;
    float x[FRAME];
    for (int i = 0; i < FRAME; i++) {
        float s = amount > 0 ? clean[i] : in[i];
        if (studio) s = run(&d->air, run(&d->presence, run(&d->warmth, run(&d->mud, s))));
        x[i] = s;
        energy += s * s;
    }
    float rms = sqrtf(energy / FRAME);

    /* Solo ajusta la ganancia cuando hay voz, para no inflar el silencio. */
    float start = d->gain;
    if (!boost) {
        d->gain = 1;
    } else if (snr > 0.0f && rms > 0.001f) {
        float want = TARGET_RMS / rms;
        if (want > MAX_GAIN) want = MAX_GAIN;
        if (want < 1) want = 1;
        d->gain += (want - d->gain) * (want < d->gain ? 0.08f : 0.02f);
    }

    float top = 0;
    for (int i = 0; i < FRAME; i++) {
        float s = x[i] * (start + (d->gain - start) * i / FRAME);
        if (studio) {
            /* compresor suave 2.5:1 sobre -20 dBFS, con 2 dB de compensación */
            float a = fabsf(s);
            d->env += (a - d->env) * (a > d->env ? 0.004f : 0.00015f);
            if (d->env > 0.1f) s *= powf(d->env / 0.1f, -0.6f);
            s *= 1.26f;
        }
        /* limitador: baja al instante y se recupera poco a poco */
        d->limiter += (1 - d->limiter) * 0.0002f;
        if (fabsf(s) * d->limiter > CEILING) d->limiter = CEILING / fabsf(s);
        s *= d->limiter;
        if (fabsf(s) > top) top = fabsf(s);
        pcm[i] = (int16_t)lrintf(s * 32767);
    }
    return top;
}
