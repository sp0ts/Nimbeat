// API en C del motor, para Windows (D-281).
//
// Todo el texto va en UTF-8. Las funciones que devuelven char* entregan JSON, con {"error":...} si algo falla;
// quien llama lo libera con nb_free. Ids de pista: los pone la app, 0 o más.
#pragma once
#include <stdint.h>

#ifdef _WIN32
#define NB_API __declspec(dllexport)
#else
#define NB_API __attribute__((visibility("default")))
#endif

#ifdef __cplusplus
extern "C" {
#endif

typedef struct nb_engine nb_engine;

// Una canción que la app va entregando (streaming). read deja en dst hasta n bytes desde offset y puede esperar a que
// lleguen: 0 = fin, negativo = error. close se llama una vez, cuando el motor ya no la necesita, también si no se abrió.
typedef struct nb_source {
    void* ctx;
    int64_t size;
    int64_t (*read)(void* ctx, void* dst, int64_t n, int64_t offset);
    void (*close)(void* ctx);
} nb_source;

NB_API nb_engine* nb_create(void);
NB_API void nb_destroy(nb_engine* e);
NB_API void nb_free(void* p);

// Pista actual. Detiene la salida.
NB_API char* nb_open_path(nb_engine* e, const char* path, int32_t track);
NB_API char* nb_open_source(nb_engine* e, const nb_source* source, int32_t track);
// Pista siguiente. "gapless" dice si se encadenará sin pausa.
NB_API char* nb_next_path(nb_engine* e, const char* path, int32_t track);
NB_API char* nb_next_source(nb_engine* e, const nb_source* source, int32_t track);
NB_API void nb_next_clear(nb_engine* e);
// La siguiente pasa a ser la actual, tras terminar en un cambio de formato. Después: nb_start.
NB_API char* nb_advance(nb_engine* e);

// Dispositivos de salida: {"devices":[{"id","name","default"}]}.
NB_API char* nb_devices(void);
// Prepara el motor para el dispositivo y empieza a sonar. device: su id, o "" para el predeterminado.
// mode: 0 WASAPI exclusivo, 1 WASAPI compartido, 2 sin sonido (pruebas). dsd_pcm: convertir el DSD a PCM aunque el
// dispositivo admita DoP. Devuelve {"wire", "signal": qué le pasa a la canción (D-291), "output", "rates": las que acepta en ese modo} o, si falla,
// {"error", "reason"} (ver WasapiOutput::start).
NB_API char* nb_start(nb_engine* e, const char* device, int32_t mode, int32_t dsd_pcm);
NB_API void nb_stop(nb_engine* e);
NB_API void nb_pause(nb_engine* e, int32_t paused);
NB_API int32_t nb_seek(nb_engine* e, int32_t track, double seconds);
NB_API void nb_volume(nb_engine* e, double gain);
NB_API void nb_mute(nb_engine* e, int32_t muted);                            // calla sin pausar, también el DSD (D-295)
// {"engine":{...},"output":{...}}. No espera: si el motor está ocupado, devuelve el último informe.
NB_API char* nb_stats(nb_engine* e);

// Etiquetas de un archivo: {"title","artist","album"}, sin los que falten. No usa el motor.
NB_API char* nb_tags(const char* path);
// La portada guardada en el archivo, tal cual (JPEG, PNG…). nullptr si no tiene.
NB_API uint8_t* nb_cover(const char* path, int32_t* size);

// Si algo nativo se cae (el motor, un driver o un componente de Windows), anota dónde en este archivo. Una sola vez, al abrir la app y
// antes que nada. No atiende la falla: la app se cierra igual. 0 si no se pudo poner.
NB_API int32_t nb_crash_file(const char* path);

// Para las pruebas: prepara el motor sin salida (rate 0 = la de la canción) y lee lo que recibiría el DAC en PCM de
// 24 bits. nb_read devuelve bytes, 0 si todavía no hay y -1 al terminar.
NB_API char* nb_prepare(nb_engine* e, int32_t rate, int32_t dsd_pcm);
NB_API int32_t nb_read(nb_engine* e, uint8_t* dst, int32_t bytes);

#ifdef __cplusplus
}
#endif
