#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <cerrno>
#include <algorithm>
#include <cstring>
#include <vector>
#include <memory>
#include <mutex>
#include <string>
#include "core/Json.h"
#include "engine/Engine.h"
#include "engine/Transcoder.h"
#include "output/AAudioOutput.h"
#include "output/DirectOutput.h"
#include "output/UsbAudioOutput.h"

using namespace nimbeat;

namespace {
struct Handle {
    std::mutex lock;
    Engine engine;
    std::unique_ptr<UsbAudioOutput> usb;
    int usbConnection = 0;                  // sube con cada DAC abierto: una orden vieja no llega al nuevo (D-288)
    std::unique_ptr<AAudioOutput> android;
    std::unique_ptr<DirectOutput> direct;   // salida directa del teléfono (D-138)
    std::string lastStats = "{}";
    // Antes de tocar el motor (abrir o preparar), ninguna salida puede estar leyendo de él.
    void stopOutputs() {
        if (android) android->stop();
        if (direct) direct->stop();
        if (usb) usb->stop();
    }
};
Handle* H(jlong h) { return reinterpret_cast<Handle*>(h); }
jstring S(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }
std::string err(const std::string& m) { Json j; j.begin().str("error", m).end(); return j.text(); }
// Con el candado y las salidas detenidas. Un DAC que no puede con la pista responde con datos (Engine::refusalJson).
std::string prepared(Handle* x, DsdMode mode, const OutputCaps& caps) {
    std::string e;
    if (!x->engine.prepare(mode, caps, e))
        return wireFor(x->engine.source(), mode, caps).refused ? Engine::refusalJson(x->engine.source(), caps) : err(e);
    const auto& w = x->engine.wire();
    Json j;
    j.begin().num("sampleRate", w.sampleRate).num("channels", w.channels).num("validBits", w.validBits)
        .boolean("dop", w.dop).boolean("nativeDsd", w.nativeDsd).boolean("resampled", w.resampled)
        .boolean("dsdToPcm", w.dsdToPcm).num("sourceRate", w.sourceRate).str("conversion", x->engine.conversion())
        .raw("signal", x->engine.signalJson(x->engine.source())).end();
    return j.text();
}
}

extern "C" {

JNIEXPORT jlong JNICALL Java_app_nimbeat_engine_NativeEngine_nativeCreate(JNIEnv*, jclass) {
    return reinterpret_cast<jlong>(new Handle());
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeDestroy(JNIEnv*, jclass, jlong h) {
    auto* x = H(h);
    x->stopOutputs();
    x->engine.stop();
    delete x;
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeOpenFile(JNIEnv* env, jclass, jlong h, jint fd, jint trackId) {
    auto* x = H(h);
    x->engine.hurryUp();   // quien tenga el candado puede estar abriendo sin red
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    return S(env, x->engine.openFile(fd, trackId));
}

// La pista siguiente se abre fuera del candado: FFmpeg puede tardar en analizar el archivo.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetNext(JNIEnv* env, jclass, jlong h, jint fd, jint trackId) {
    auto* x = H(h);
    std::string e;
    auto dec = openDecoder(fd, e, x->engine.hurry());
    if (!dec) return S(env, Engine::openErrorJson(e));
    std::lock_guard<std::mutex> g(x->lock);
    return S(env, x->engine.setNext(std::move(dec), trackId));
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeClearNext(JNIEnv*, jclass, jlong h) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    x->engine.clearNext();
}

// Editar la cola mientras suena: cambia (fd >= 0) o quita (fd < 0) la siguiente solo si el decodificador sigue en
// la pista ifDecoding. Si ya empezó a leer la siguiente devuelve {"error":"taken"}.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeReplaceNext(JNIEnv* env, jclass, jlong h, jint fd, jint trackId, jint ifDecoding) {
    auto* x = H(h);
    if (fd < 0) {
        std::lock_guard<std::mutex> g(x->lock);
        return S(env, x->engine.clearNext(ifDecoding) ? "{}" : "{\"error\":\"taken\"}");
    }
    std::string e;
    auto dec = openDecoder(fd, e, x->engine.hurry());
    if (!dec) return S(env, Engine::openErrorJson(e));
    std::lock_guard<std::mutex> g(x->lock);
    return S(env, x->engine.setNext(std::move(dec), trackId, ifDecoding));
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeAdvance(JNIEnv* env, jclass, jlong h) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    return S(env, x->engine.advance());
}

// Salta a otra pista. Si el formato cabe, la salida sigue abierta ("gapless":true); si no, "restart":true y la
// app reabre todo con openFile.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeJump(JNIEnv* env, jclass, jlong h, jint fd, jint trackId) {
    auto* x = H(h);
    std::string e;
    auto dec = openDecoder(fd, e, x->engine.hurry());
    if (!dec) return S(env, Engine::openErrorJson(e));
    const SourceFormat fmt = dec->format();
    std::string j = Engine::formatJson(fmt);
    std::lock_guard<std::mutex> g(x->lock);
    const bool ok = x->engine.jump(dec, trackId);
    j.insert(j.size() - 1, ok ? ",\"gapless\":true,\"signal\":" + x->engine.signalJson(fmt) : ",\"restart\":true");
    return S(env, j);
}

JNIEXPORT jboolean JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSeek(JNIEnv*, jclass, jlong h, jint trackId, jdouble seconds) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    return x->engine.seek(trackId, seconds) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetPaused(JNIEnv*, jclass, jlong h, jboolean paused) {
    H(h)->engine.setPaused(paused == JNI_TRUE);
}

// rates: frecuencias que acepta la salida (vacío = cualquiera). dsdToPcm: el DSD se convierte a PCM.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativePrepare(JNIEnv* env, jclass, jlong h, jint dsdMode,
                                                                           jintArray rates, jboolean dsdToPcm) {
    auto* x = H(h);
    OutputCaps caps;
    if (rates) {
        const jsize n = env->GetArrayLength(rates);
        caps.rates.resize(n);
        if (n > 0) env->GetIntArrayRegion(rates, 0, n, reinterpret_cast<jint*>(caps.rates.data()));
    }
    caps.dsdToPcm = dsdToPcm == JNI_TRUE;
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    return S(env, prepared(x, static_cast<DsdMode>(dsdMode), caps));
}

// Para el DAC USB abierto (D-292): frecuencia y bits se eligen juntos entre los formatos que ofrece. Un alt forzado a mano
// (altOverride >= 0) ya es un permiso para quitarle bits a lo que no quepa en él.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativePrepareUsb(JNIEnv* env, jclass, jlong h, jint dsdMode,
                                                                              jboolean dsdToPcm, jboolean reduceBits, jint altOverride, jboolean processed) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    if (!x->usb) return S(env, err("No hay un DAC USB conectado"));
    x->stopOutputs();
    OutputCaps caps;
    caps.dsdToPcm = dsdToPcm == JNI_TRUE;
    caps.dac = true;
    caps.formats = x->usb->pcmFormats(altOverride, &caps.tight);
    caps.reduceBits = reduceBits == JNI_TRUE || altOverride >= 0;
    caps.processed = processed == JNI_TRUE;
    return S(env, prepared(x, static_cast<DsdMode>(dsdMode), caps));
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetVolume(JNIEnv*, jclass, jlong h, jdouble gain) {
    H(h)->engine.setVolume(gain);
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetMuted(JNIEnv*, jclass, jlong h, jboolean muted) {
    H(h)->engine.setMuted(muted == JNI_TRUE);
}

// [eqOn, preampDb, balance, crossfeed, bandas, (tipo, frecuencia, ganancia, Q) × bandas]
JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetDsp(JNIEnv* env, jclass, jlong h, jdoubleArray cfg) {
    const jsize n = env->GetArrayLength(cfg);
    std::vector<double> v(n);
    env->GetDoubleArrayRegion(cfg, 0, n, v.data());
    DspConfig c;
    if (n >= 5) {
        c.eqOn = v[0] != 0;
        c.preampDb = v[1];
        c.balance = v[2];
        c.crossfeed = (int)v[3];
        c.bands = std::min<int>((int)v[4], DspConfig::kMaxBands);
        for (int i = 0; i < c.bands && 5 + i * 4 + 3 < n; ++i) {
            const double* b = &v[5 + i * 4];
            c.band[i].type = static_cast<EqType>(std::clamp((int)b[0], 0, 6));
            c.band[i].freq = b[1];
            c.band[i].gainDb = b[2];
            c.band[i].q = b[3];
        }
    }
    H(h)->engine.setDsp(c);
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeSetReplayGain(JNIEnv*, jclass, jlong h, jint mode, jdouble untaggedDb, jboolean preventClip) {
    H(h)->engine.setReplayGain(mode, untaggedDb, preventClip);
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbVolume(JNIEnv* env, jclass, jlong h) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    return S(env, x->usb ? x->usb->volumeJson() : std::string("{\"available\":false}"));
}

JNIEXPORT jboolean JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbSetVolume(JNIEnv*, jclass, jlong h, jdouble db, jint connection) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    return x->usb && connection == x->usbConnection && x->usb->setVolumeDb(db) ? JNI_TRUE : JNI_FALSE;
}

// Reloj del DAC elegido a mano (avanzado, D-115). sourceId < 0: automático. Devuelve el informe actualizado.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbSetClock(JNIEnv* env, jclass, jlong h, jint sourceId) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    if (!x->usb) return S(env, err("No hay un DAC USB conectado"));
    x->usb->setClockOverride(sourceId);
    return S(env, x->usb->reportJson());
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbAttach(JNIEnv* env, jclass, jlong h, jint fd, jbyteArray desc) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    if (x->usb) x->usb->stop();
    jsize n = env->GetArrayLength(desc);
    std::string bytes(n, '\0');
    env->GetByteArrayRegion(desc, 0, n, reinterpret_cast<jbyte*>(bytes.data()));
    x->usb = std::make_unique<UsbAudioOutput>(fd, reinterpret_cast<const uint8_t*>(bytes.data()), bytes.size());
    std::string report = x->usb->reportJson();
    report.insert(report.size() - 1, ",\"connection\":" + std::to_string(++x->usbConnection));
    return S(env, report);
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbDetach(JNIEnv*, jclass, jlong h) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    x->usb.reset();
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbStart(JNIEnv* env, jclass, jlong h, jint altOverride) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    if (!x->usb) return S(env, err("No hay un DAC USB conectado"));
    std::string e;
    if (!x->usb->start(&x->engine, altOverride, e)) {
        Json j;
        j.begin().str("error", e);
        if (x->engine.leaving()) j.str("reason", "stopped");   // no es un fallo: se pidió detener mientras abría
        j.end();
        return S(env, j.text());
    }
    return S(env, x->usb->statsJson());
}

JNIEXPORT void JNICALL Java_app_nimbeat_engine_NativeEngine_nativeStop(JNIEnv*, jclass, jlong h) {
    auto* x = H(h);
    x->engine.hurryUp();   // quien tenga el candado puede estar abriendo sin red
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    x->android.reset();
    x->direct.reset();
    x->engine.stop();
}

// Salida de Android (AAudio). deviceId 0 = la que elija el sistema. container: ver NativeEngine.Container.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeAndroidStart(JNIEnv* env, jclass, jlong h, jint deviceId, jint container) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    x->direct.reset();
    x->android = std::make_unique<AAudioOutput>(deviceId, static_cast<Container>(container));
    std::string e;
    if (!x->android->start(&x->engine, e)) { x->android.reset(); return S(env, err(e)); }
    return S(env, x->android->statsJson());
}

// Salida directa del teléfono (D-138). Si no se puede, {"error":..., "reason":...} y la app usa la salida normal.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeDirectStart(JNIEnv* env, jclass, jlong h) {
    auto* x = H(h);
    std::lock_guard<std::mutex> g(x->lock);
    x->stopOutputs();
    x->android.reset();
    x->direct = std::make_unique<DirectOutput>();
    std::string e, reason;
    if (!x->direct->start(&x->engine, e, reason)) {
        x->direct.reset();
        Json j;
        j.begin().str("error", e).str("reason", reason).end();
        return S(env, j.text());
    }
    return S(env, x->direct->statsJson());
}

JNIEXPORT jint JNICALL Java_app_nimbeat_engine_NativeEngine_nativeReadWire(JNIEnv* env, jclass, jlong h, jobject buffer, jint maxBytes, jint container) {
    auto* dst = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    if (!dst) return -1;
    return H(h)->engine.readWire(dst, (size_t)maxBytes, static_cast<Container>(container));
}

JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeStats(JNIEnv* env, jclass, jlong h) {
    auto* x = H(h);
    // Si otro hilo está abriendo o preparando (puede tardar), se devuelve el último informe en vez de esperar.
    std::unique_lock<std::mutex> g(x->lock, std::try_to_lock);
    if (!g.owns_lock()) return S(env, x->lastStats);
    // USB: ~16 ms en vuelo, se ignora
    const int64_t latency = x->android ? x->android->latencyFrames() : x->direct ? x->direct->latencyFrames() : 0;
    std::string s = "{\"engine\":" + x->engine.statsJson(latency);
    if (x->usb) s += ",\"usb\":" + x->usb->statsJson();
    // La salida directa se informa como "android" (mismos campos, con "direct":true).
    if (x->android) s += ",\"android\":" + x->android->statsJson();
    else if (x->direct) s += ",\"android\":" + x->direct->statsJson();
    s += "}";
    x->lastStats = s;
    return S(env, s);
}

// Pide al kernel que vuelva a conectar su driver de audio (snd-usb-audio) a cada interfaz,
// para que Android recupere el DAC sin desconectar el cable. Las interfaces deben estar ya liberadas.
JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_NativeEngine_nativeUsbReconnectKernel(JNIEnv* env, jclass, jint fd, jintArray ifaces) {
    jsize n = env->GetArrayLength(ifaces);
    std::string out;
    jint* ids = env->GetIntArrayElements(ifaces, nullptr);
    for (jsize k = 0; k < n; ++k) {
        usbdevfs_ioctl cmd{};
        cmd.ifno = ids[k];
        cmd.ioctl_code = USBDEVFS_CONNECT;
        cmd.data = nullptr;
        int r = ioctl(fd, USBDEVFS_IOCTL, &cmd);
        out += "interfaz " + std::to_string(ids[k]) + ": ";
        if (r >= 0) out += "driver del sistema reconectado";
        else if (errno == EBUSY) out += "ya tenía su driver (Android lo reconectó)";
        else out += std::string("error ") + std::strerror(errno);
        out += "\n";
    }
    env->ReleaseIntArrayElements(ifaces, ids, JNI_ABORT);
    return S(env, out);
}

}  // extern "C"

// D-145: revisar MQA de un archivo sin reproducirlo (no usa el motor: se puede llamar en paralelo).
extern "C" JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_MqaCheck_nativeAnalyzeMqa(JNIEnv* env, jclass, jint fd, jdouble seconds) {
    return env->NewStringUTF(nimbeat::analyzeMqaFile(fd, seconds).c_str());
}

// D-148: convertir una descarga a FLAC 16 u Opus 160 (no usa el motor de reproducción; un trabajo por objeto).
extern "C" JNIEXPORT jlong JNICALL Java_app_nimbeat_engine_Transcoder_nativeNew(JNIEnv*, jclass) {
    return (jlong)(intptr_t) new nimbeat::TranscodeJob();
}

extern "C" JNIEXPORT void JNICALL Java_app_nimbeat_engine_Transcoder_nativeCancel(JNIEnv*, jclass, jlong h) {
    reinterpret_cast<nimbeat::TranscodeJob*>(h)->cancel = true;
}

extern "C" JNIEXPORT jdouble JNICALL Java_app_nimbeat_engine_Transcoder_nativeProgress(JNIEnv*, jclass, jlong h) {
    auto* j = reinterpret_cast<nimbeat::TranscodeJob*>(h);
    const uint64_t total = j->total;
    return total > 0 ? std::min(1.0, (double)j->done / (double)total) : 0.0;
}

extern "C" JNIEXPORT void JNICALL Java_app_nimbeat_engine_Transcoder_nativeFree(JNIEnv*, jclass, jlong h) {
    delete reinterpret_cast<nimbeat::TranscodeJob*>(h);
}

extern "C" JNIEXPORT jstring JNICALL Java_app_nimbeat_engine_Transcoder_nativeRun(JNIEnv* env, jclass, jlong h, jint fd, jstring out,
                                                                                    jint target, jobjectArray tags) {
    const char* o = env->GetStringUTFChars(out, nullptr);
    std::string outPath(o);
    env->ReleaseStringUTFChars(out, o);
    std::vector<std::pair<std::string, std::string>> t;
    const jsize n = tags ? env->GetArrayLength(tags) : 0;
    for (jsize i = 0; i + 1 < n; i += 2) {
        auto k = (jstring)env->GetObjectArrayElement(tags, i), v = (jstring)env->GetObjectArrayElement(tags, i + 1);
        if (k && v) {
            const char* ks = env->GetStringUTFChars(k, nullptr);
            const char* vs = env->GetStringUTFChars(v, nullptr);
            t.emplace_back(ks, vs);
            env->ReleaseStringUTFChars(k, ks);
            env->ReleaseStringUTFChars(v, vs);
        }
        if (k) env->DeleteLocalRef(k);
        if (v) env->DeleteLocalRef(v);
    }
    const std::string r = nimbeat::transcodeFile(fd, outPath, (nimbeat::TranscodeTarget)target, t, reinterpret_cast<nimbeat::TranscodeJob*>(h));
    return env->NewStringUTF(r.c_str());
}
