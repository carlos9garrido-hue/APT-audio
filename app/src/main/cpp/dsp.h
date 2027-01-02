#pragma once
#include <stdint.h>

#define FRAME 480 /* 10 ms a 48 kHz */

typedef struct Dsp Dsp;

Dsp *dsp_create(const char *model);
void dsp_destroy(Dsp *d);
/* Procesa FRAME muestras. Devuelve el pico de salida (0..1). */
float dsp_process(Dsp *d, int16_t *pcm, float amount, int boost, int studio);
