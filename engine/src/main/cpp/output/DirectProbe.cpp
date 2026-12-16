// Prueba de la salida directa del teléfono (D-137), pensada para el Quad DAC de LG (G7, V50).
//
// Abre una android::AudioTrack con las banderas pedidas (ver LegacyTrack.h) y la hace sonar con un tono, para ver qué
// salida de Android le toca. Solo Android 9 a 11.
//
// Con la salida abierta suena un tono suave (440 Hz, -20 dBFS) hasta que se detiene. Se informa por qué salida de
// Android va y a qué frecuencia corre. Es directa si no es ninguna de las salidas del mezclador (nativeMixers) y corre a
// la frecuencia pedida.

#include <jni.h>
#include <sys/system_properties.h>

#include <atomic>
#include <cmath>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "core/Json.h"
#include "output/LegacyTrack.h"

using namespace nimbeat;
using namespace nimbeat::legacy;

namespace {

int bytesPerSample(uint32_t format) {
    switch (format) {
        case kFmt16: return 2;
        case kFmt24Packed: return 3;
        default: return 4;
    }
}

struct Probe {
    std::mutex lock;
    Track track;
    uint32_t rate = 0, format = 0;
    std::thread thread;
    std::atomic<bool> run{false};
    std::atomic<long long> frames{0};
    std::atomic<int> writeError{0};

    void tone() {
        const int bps = bytesPerSample(format);
        const size_t chunk = rate / 50;  // 20 ms
        std::vector<uint8_t> buf(chunk * 2 * bps);
        const double step = 2 * M_PI * 440.0 / rate, amp = 0.1;
        const double fade = rate / 20.0;  // 50 ms de entrada, sin golpe
        double phase = 0;
        long long n = 0;
        while (run.load()) {
            uint8_t* p = buf.data();
            for (size_t i = 0; i < chunk; ++i, ++n) {
                const double x = std::sin(phase) * amp * (n < fade ? n / fade : 1.0);
                phase += step;
                if (phase > 2 * M_PI) phase -= 2 * M_PI;
                for (int c = 0; c < 2; ++c) {
                    switch (format) {
                        case kFmt16: { const int16_t v = (int16_t)std::lround(x * 32767.0); memcpy(p, &v, 2); p += 2; break; }
                        case kFmt24Packed: {
                            const int32_t v = (int32_t)std::lround(x * 8388607.0);
                            p[0] = (uint8_t)(v & 0xFF); p[1] = (uint8_t)((v >> 8) & 0xFF); p[2] = (uint8_t)((v >> 16) & 0xFF);
                            p += 3;
                            break;
                        }
                        case kFmt8_24: { const int32_t v = (int32_t)std::lround(x * 8388607.0); memcpy(p, &v, 4); p += 4; break; }
                        case kFmt32: { const int32_t v = (int32_t)std::lround(x * 2147483647.0); memcpy(p, &v, 4); p += 4; break; }
                        default: { const float v = (float)x; memcpy(p, &v, 4); p += 4; break; }
                    }
                }
            }
            const ssize_t w = track.write(buf.data(), buf.size());
            if (w < 0) { writeError = (int)w; break; }
            frames += w / (2 * bps);
        }
    }

    // Llamar con [lock] tomado.
    void closeLocked() {
        if (!track.isOpen()) return;
        run = false;
        track.stop();  // despierta a write() si estaba esperando
        if (thread.joinable()) thread.join();
        track.close();
    }
};

Probe& probe() {
    static Probe p;
    return p;
}

jstring S(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeSymbols(JNIEnv* env, jclass) {
    return S(env, symbolsJson());
}

// Las salidas del mezclador de música (búfer grande y rápida), para saber si otra salida es directa.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeMixers(JNIEnv* env, jclass) {
    if (!ready()) return S(env, "{}");
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    const Mixers m = mixers();
    Json j;
    j.begin().raw("deep", outputJson(outputInfo(m.deep))).raw("fast", outputJson(outputInfo(m.fast))).end();
    return S(env, j.text());
}

// Abre una salida con el formato y las banderas pedidas, sin sonar todavía. JSON con el estado de set() y la salida
// de Android elegida (número, frecuencia, tamaño, latencia).
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeOpen(JNIEnv* env, jclass, jint rate, jint format, jint flags) {
    if (!ready()) { Json j; j.begin().boolean("ok", false).str("error", error()).end(); return S(env, j.text()); }
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    p.closeLocked();
    const int32_t status = p.track.open((uint32_t)rate, (uint32_t)format, (uint32_t)flags);
    p.rate = (uint32_t)rate;
    p.format = (uint32_t)format;
    p.frames = 0;
    p.writeError = 0;
    Json j;
    j.begin().boolean("ok", status == 0).num("status", status);
    if (status == 0) j.raw("out", outputJson(outputInfo(p.track.output())));
    j.end();
    return S(env, j.text());
}

JNIEXPORT jint JNICALL Java_app_nimbeat_engine_DirectProbe_nativeStart(JNIEnv*, jclass) {
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    if (!p.track.isOpen()) return -1;
    if (p.run.load()) return 0;
    const int32_t status = p.track.start();
    if (status != 0) return status;
    p.run = true;
    p.thread = std::thread([&p] { p.tone(); });
    return 0;
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeStatus(JNIEnv* env, jclass) {
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    Json j;
    j.begin().boolean("open", p.track.isOpen()).boolean("running", p.run.load()).num("frames", p.frames.load())
        .num("writeError", p.writeError.load());
    if (p.track.isOpen()) {
        j.raw("out", outputJson(outputInfo(p.track.output())));   // puede cambiar al empezar a sonar
        const int32_t routed = p.track.routedDevice();
        if (routed >= 0) j.num("routedDevice", routed);
    }
    j.end();
    return S(env, j.text());
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_DirectProbe_nativeClose(JNIEnv*, jclass) {
    if (!ready()) return;
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    p.closeLocked();
}

// Propiedad del sistema (solo lectura). Vacío si no existe o Android no deja leerla.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeProperty(JNIEnv* env, jclass, jstring name) {
    const char* n = env->GetStringUTFChars(name, nullptr);
    char value[PROP_VALUE_MAX] = {};
    __system_property_get(n, value);
    env->ReleaseStringUTFChars(name, n);
    return S(env, value);
}

}  // extern "C"
