#pragma once
/* Funciones de la API C de DeepFilterNet (libDF/src/capi.rs, v0.5.6). */
typedef struct DFState DFState;

DFState *df_create(const char *model_path, float atten_lim);
void df_set_atten_lim(DFState *st, float lim_db);
float df_process_frame(DFState *st, float *input, float *output);
void df_free(DFState *st);
