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

// Pista actual. Detiene la salida. Los errores al abrir traen "reason":"read" si fue por no poder leer (D-342).
NB_API char* nb_open_path(nb_engine* e, const char* path, int32_t track);
NB_API char* nb_open_source(nb_engine* e, const nb_source* source, int32_t track);
// Pista siguiente. "gapless" dice si se encadenará sin pausa. Con if_decoding >= 0 solo se entrega si el decodificador sigue en esa
// pista; si ya empezó a leer la que tenía, devuelve {"error":"taken"} y no cambia nada.
NB_API char* nb_next_path(nb_engine* e, const char* path, int32_t track, int32_t if_decoding);
NB_API char* nb_next_source(nb_engine* e, const nb_source* source, int32_t track, int32_t if_decoding);
// La quita. 0 si el decodificador ya la tomó (ver if_decoding).
NB_API int32_t nb_next_clear(nb_engine* e, int32_t if_decoding);
// Cambia de pista sin cerrar la salida, si cabe en el formato abierto: {"gapless":true,"signal"}. Si no, {"restart":true} y la app reabre.
NB_API char* nb_jump_path(nb_engine* e, const char* path, int32_t track);
NB_API char* nb_jump_source(nb_engine* e, const nb_source* source, int32_t track);
// La siguiente pasa a ser la actual, tras terminar en un cambio de formato. Después: nb_start.
NB_API char* nb_advance(nb_engine* e);

// Dispositivos de salida, y avisos de cuando cambian (ver WasapiOutput.h). Con event en null, los avisos se cortan.
NB_API char* nb_devices(void);
NB_API int32_t nb_watch_devices(void (*event)(void* ctx, int32_t what, const char* id), void* ctx);
// Lo que acepta un dispositivo: {"id","name","rates","formats":[{"rate","bits"}]}. mode como en nb_start.
NB_API char* nb_caps(const char* device, int32_t mode);
// El volumen del dispositivo, y ponerlo en dB (ver WasapiOutput.h). Pueden esperar al driver hasta 4 s.
NB_API char* nb_device_volume(const char* device);
NB_API int32_t nb_set_device_volume(const char* device, double db);

// Prepara el motor para el dispositivo y abre la salida. device: su id, o "" para el predeterminado.
// Si antes se llamó nb_pause(1), la salida arranca callada: se aplica el volumen y recién ahí nb_pause(0) suelta la música (D-288).
// mode: 0 WASAPI exclusivo, 1 WASAPI compartido, 2 sin sonido (pruebas). dsd_pcm: convertir el DSD a PCM aunque el
// dispositivo admita DoP. En exclusivo el motor elige frecuencia y bits juntos entre lo que acepta el DAC (D-292): reduce_bits permite
// quitarle bits a lo que no cabe, con dither, y processed pide 24 o más porque Nimbeat va a calcular (D-341).
// Devuelve {"wire", "signal": qué le pasa a la canción (D-291), "output", "rates", "formats": lo que acepta en ese modo} o, si falla,
// {"error", "reason"} (ver WasapiOutput::start). Si el DAC no ofrece los bits de la canción, lo de Engine::refusalJson.
NB_API char* nb_start(nb_engine* e, const char* device, int32_t mode, int32_t dsd_pcm, int32_t reduce_bits, int32_t processed);
NB_API void nb_stop(nb_engine* e);
NB_API void nb_pause(nb_engine* e, int32_t paused);
NB_API int32_t nb_seek(nb_engine* e, int32_t track, double seconds);
NB_API void nb_volume(nb_engine* e, double gain);
NB_API void nb_mute(nb_engine* e, int32_t muted);                            // calla sin pausar, también el DSD (D-295)
// ReplayGain (D-126): mode 0 apagado, 1 canción, 2 álbum; untagged_db, para lo que no trae etiquetas.
NB_API void nb_replay_gain(nb_engine* e, int32_t mode, double untagged_db, int32_t prevent_clip);
// Ecualizador, crossfeed y balance: {encendido, preamplificación dB, balance −1…1, crossfeed 0…3, bandas, (tipo, Hz, dB, Q)…}, con n números.
NB_API void nb_dsp(nb_engine* e, const double* config, int32_t n);
// {"engine":{...},"wire","output":{...}}. No espera: si el motor está ocupado, devuelve el último informe. "heard", dentro de "engine", es lo
// que le pasa a la canción que se oye; "interrupted", que una se cortó y por qué (D-289).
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
// nb_prepare_dac hace lo de nb_start en exclusivo, para un DAC imaginario que acepta esos formatos: "96000/24 44100/16".
NB_API char* nb_prepare(nb_engine* e, int32_t rate, int32_t dsd_pcm);
NB_API char* nb_prepare_dac(nb_engine* e, const char* formats, int32_t dsd_pcm, int32_t reduce_bits, int32_t processed);
NB_API int32_t nb_read(nb_engine* e, uint8_t* dst, int32_t bytes);

#ifdef __cplusplus
}
#endif
