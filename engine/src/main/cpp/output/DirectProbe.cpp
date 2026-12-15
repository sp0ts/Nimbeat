// Prueba de la salida directa del teléfono (D-137), pensada para el Quad DAC de LG (G7, V50).
//
// En Android 9 a 11 no hay forma pública de pedir una salida PCM directa (sin el mezclador de Android). Apps como UAPP
// o Poweramp lo logran llamando a android::AudioTrack (la clase nativa del sistema) con AUDIO_OUTPUT_FLAG_DIRECT. Esa
// clase está en libaudioclient.so, que ya está cargada en el proceso de la app; sus funciones se buscan con ElfSymbols.
//
// La firma de AudioTrack::set() es la misma en Android 9, 10 y 11 (revisada en el código de AOSP de las tres versiones)
// y cambia en Android 12. Por eso la prueba solo corre en Android 9 a 11 y exige el nombre exacto de cada función:
// si algo no calza, no se llama a nada y el informe dice qué faltó.
//
// Con la salida abierta suena un tono suave (440 Hz, -20 dBFS) hasta que se detiene. Se informa por qué salida de
// Android va y a qué frecuencia corre: la del mezclador es fija (48 kHz en el G7); una directa corre a la pedida.

#include <android/api-level.h>
#include <jni.h>
#include <sys/system_properties.h>
#include <sys/types.h>

#include <atomic>
#include <cmath>
#include <cstring>
#include <mutex>
#include <new>
#include <string>
#include <thread>
#include <vector>

#include "core/Json.h"
#include "output/ElfSymbols.h"

using namespace nimbeat;

namespace {

// Valores de system/audio.h (iguales en Android 9 a 11).
constexpr int32_t kStreamMusic = 3;
constexpr uint32_t kChannelOutStereo = 0x3;
constexpr int32_t kTransferSync = 3;
constexpr uint32_t kUidInvalid = 0xFFFFFFFFu;
enum : uint32_t { kFmt16 = 0x1, kFmt32 = 0x3, kFmt8_24 = 0x4, kFmtFloat = 0x5, kFmt24Packed = 0x6 };

using CtorFn = void (*)(void* self);
using SetFn = int32_t (*)(void* self, int32_t stream, uint32_t rate, uint32_t format, uint32_t channelMask, size_t frameCount,
                          uint32_t flags, void* callback, void* user, int32_t notificationFrames, void* const* sharedBuffer,
                          bool threadCanCallJava, int32_t session, int32_t transfer, const void* offloadInfo, uint32_t uid,
                          int32_t pid, const void* attributes, bool doNotReconnect, float maxRequiredSpeed, int32_t selectedDevice);
using StartFn = int32_t (*)(void* self);
using StopFn = void (*)(void* self);
using WriteFn = ssize_t (*)(void* self, const void* buffer, size_t bytes, bool blocking);
using GetOutputFn = int32_t (*)(const void* self);
using RoutedFn = int32_t (*)(void* self);
using RateFn = int32_t (*)(int32_t io, uint32_t* rate);
using FramesFn = int32_t (*)(int32_t io, size_t* frames);
using LatencyFn = int32_t (*)(int32_t io, uint32_t* ms);
using RefFn = void (*)(const void* self, const void* id);

#if defined(__LP64__)
#define SIZE_T_MANGLE "m"
#else
#define SIZE_T_MANGLE "j"
#endif

struct Api {
    bool ready = false;
    int sdk = 0;
    std::string error, client, utils, setName, missing;
    CtorFn ctor = nullptr;
    SetFn set = nullptr;
    StartFn start = nullptr;
    StopFn stop = nullptr;
    WriteFn write = nullptr;
    GetOutputFn getOutput = nullptr;
    RoutedFn routed = nullptr;
    RateFn rate = nullptr;
    FramesFn frames = nullptr;
    LatencyFn latency = nullptr;
    RefFn incStrong = nullptr, decStrong = nullptr;
};

template <typename F>
void need(Api& a, const ElfSymbols& lib, const char* name, F& out, bool required = true) {
    out = reinterpret_cast<F>(lib.find(name));
    if (out == nullptr && required) a.missing += std::string(a.missing.empty() ? "" : ", ") + name;
}

Api load() {
    Api a;
    a.sdk = android_get_device_api_level();
    if (a.sdk < 28 || a.sdk > 30) { a.error = "Solo Android 9 a 11 (este equipo: API " + std::to_string(a.sdk) + ")"; return a; }
    ElfSymbols client, utils;
    if (!client.open("libaudioclient.so")) { a.error = client.error(); return a; }
    if (!utils.open("libutils.so")) { a.error = utils.error(); return a; }
    a.client = client.path();
    a.utils = utils.path();

    // AudioTrack::set(): se busca por su forma (tipos de los primeros parámetros, sesión, atributos y el último
    // parámetro, el dispositivo elegido) y tiene que haber exactamente una.
    const std::string prefix = "_ZN7android10AudioTrack3setE19audio_stream_type_tj14audio_format_tj" SIZE_T_MANGLE "20audio_output_flags_t";
    int candidates = 0;
    client.each([&](const char* n, void* addr) {
        const std::string s(n);
        if (s.rfind(prefix, 0) != 0) return true;
        if (s.find("15audio_session_t") == std::string::npos || s.find("18audio_attributes_t") == std::string::npos) return true;
        if (s.size() < 3 || s.compare(s.size() - 3, 3, "bfi") != 0) return true;
        ++candidates;
        a.setName = s;
        a.set = reinterpret_cast<SetFn>(addr);
        return true;
    });
    if (candidates != 1) {
        a.set = nullptr;
        a.missing += std::string(a.missing.empty() ? "" : ", ") + "AudioTrack::set (" + std::to_string(candidates) + " candidatas)";
    }
    need(a, client, "_ZN7android10AudioTrackC1Ev", a.ctor);
    need(a, client, "_ZN7android10AudioTrack5startEv", a.start);
    need(a, client, "_ZN7android10AudioTrack4stopEv", a.stop);
    need(a, client, "_ZN7android10AudioTrack5writeEPKv" SIZE_T_MANGLE "b", a.write);
    need(a, client, "_ZNK7android10AudioTrack9getOutputEv", a.getOutput);
    need(a, client, "_ZN7android11AudioSystem15getSamplingRateEiPj", a.rate);
    need(a, client, "_ZN7android10AudioTrack17getRoutedDeviceIdEv", a.routed, false);
    need(a, client, "_ZN7android11AudioSystem13getFrameCountEiP" SIZE_T_MANGLE, a.frames, false);
    need(a, client, "_ZN7android11AudioSystem10getLatencyEiPj", a.latency, false);
    need(a, utils, "_ZNK7android7RefBase9incStrongEPKv", a.incStrong);
    need(a, utils, "_ZNK7android7RefBase9decStrongEPKv", a.decStrong);
    a.ready = a.missing.empty();
    if (!a.ready) a.error = "Faltan funciones: " + a.missing;
    return a;
}

Api& api() {
    static Api a = load();
    return a;
}

// AudioTrack se crea con su constructor vacío en memoria propia (más que suficiente: la clase ocupa ~1-2 KB) y se
// maneja con la cuenta de referencias del sistema (RefBase es su primera base): al soltar la última, el sistema la
// destruye y libera la memoria con free, igual que la nuestra.
constexpr size_t kTrackBytes = 16 * 1024;

int bytesPerSample(uint32_t format) {
    switch (format) {
        case kFmt16: return 2;
        case kFmt24Packed: return 3;
        default: return 4;
    }
}

struct Probe {
    std::mutex lock;
    void* track = nullptr;
    uint32_t rate = 0, format = 0;
    int32_t output = 0;
    std::thread thread;
    std::atomic<bool> run{false};
    std::atomic<long long> frames{0};
    std::atomic<int> writeError{0};

    void tone() {
        const Api& a = api();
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
            const ssize_t w = a.write(track, buf.data(), buf.size(), true);
            if (w < 0) { writeError = (int)w; break; }
            frames += w / (2 * bps);
        }
    }

    // Llamar con [lock] tomado.
    void stopLocked() {
        if (track == nullptr) return;
        const bool wasRunning = run.exchange(false);
        api().stop(track);  // despierta a write() si estaba esperando
        if (thread.joinable()) thread.join();
        (void)wasRunning;
    }

    void closeLocked() {
        if (track == nullptr) return;
        stopLocked();
        api().decStrong(track, track);
        track = nullptr;
        output = 0;
    }
};

Probe& probe() {
    static Probe p;
    return p;
}

std::string outputInfo(const Api& a, int32_t output) {
    Json j;
    j.begin().num("output", output);
    uint32_t r = 0;
    if (output != 0 && a.rate(output, &r) == 0) j.num("outputRate", r);
    size_t f = 0;
    if (output != 0 && a.frames != nullptr && a.frames(output, &f) == 0) j.num("outputFrames", (unsigned long long)f);
    uint32_t ms = 0;
    if (output != 0 && a.latency != nullptr && a.latency(output, &ms) == 0) j.num("latencyMs", ms);
    j.end();
    return j.text();
}

jstring S(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeSymbols(JNIEnv* env, jclass) {
    const Api& a = api();
    Json j;
    j.begin().boolean("ready", a.ready).num("sdk", a.sdk).str("client", a.client).str("utils", a.utils).str("set", a.setName);
    if (!a.error.empty()) j.str("error", a.error);
    j.end();
    return S(env, j.text());
}

// Abre una salida con el formato y las banderas pedidas, sin sonar todavía. JSON con el estado de set() y la salida
// de Android elegida (número, frecuencia, tamaño, latencia).
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeOpen(JNIEnv* env, jclass, jint rate, jint format, jint flags) {
    const Api& a = api();
    if (!a.ready) { Json j; j.begin().boolean("ok", false).str("error", a.error).end(); return S(env, j.text()); }
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    p.closeLocked();
    void* mem = ::operator new(kTrackBytes, std::nothrow);
    if (mem == nullptr) { Json j; j.begin().boolean("ok", false).str("error", "sin memoria").end(); return S(env, j.text()); }
    memset(mem, 0, kTrackBytes);
    a.ctor(mem);
    a.incStrong(mem, mem);
    void* noSharedBuffer = nullptr;  // sp<IMemory> vacío
    const int32_t status = a.set(mem, kStreamMusic, (uint32_t)rate, (uint32_t)format, kChannelOutStereo, 0, (uint32_t)flags,
                                 nullptr, nullptr, 0, &noSharedBuffer, false, 0, kTransferSync, nullptr, kUidInvalid, -1,
                                 nullptr, false, 1.0f, 0);
    p.track = mem;
    p.rate = (uint32_t)rate;
    p.format = (uint32_t)format;
    p.frames = 0;
    p.writeError = 0;
    Json j;
    j.begin().boolean("ok", status == 0).num("status", status);
    if (status != 0) {
        p.closeLocked();
    } else {
        p.output = a.getOutput(mem);
        j.raw("out", outputInfo(a, p.output));
    }
    j.end();
    return S(env, j.text());
}

JNIEXPORT jint JNICALL Java_app_nimbeat_engine_DirectProbe_nativeStart(JNIEnv*, jclass) {
    const Api& a = api();
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    if (p.track == nullptr) return -1;
    if (p.run.load()) return 0;
    const int32_t status = a.start(p.track);
    if (status != 0) return status;
    p.run = true;
    p.thread = std::thread([&p] { p.tone(); });
    return 0;
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_DirectProbe_nativeStatus(JNIEnv* env, jclass) {
    const Api& a = api();
    Probe& p = probe();
    std::lock_guard<std::mutex> g(p.lock);
    Json j;
    j.begin().boolean("open", p.track != nullptr).boolean("running", p.run.load()).num("frames", p.frames.load())
        .num("writeError", p.writeError.load());
    if (p.track != nullptr) {
        p.output = a.getOutput(p.track);  // puede cambiar al empezar a sonar
        j.raw("out", outputInfo(a, p.output));
        if (a.routed != nullptr) j.num("routedDevice", a.routed(p.track));
    }
    j.end();
    return S(env, j.text());
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_DirectProbe_nativeClose(JNIEnv*, jclass) {
    if (!api().ready) return;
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
