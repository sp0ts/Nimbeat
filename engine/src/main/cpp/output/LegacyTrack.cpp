#include "output/LegacyTrack.h"

#include <android/api-level.h>

#include <cstring>
#include <new>

#include "core/Json.h"
#include "output/ElfSymbols.h"

namespace nimbeat::legacy {

namespace {

constexpr int32_t kStreamMusic = 3;
constexpr uint32_t kChannelOutStereo = 0x3;
constexpr int32_t kTransferSync = 3;
constexpr uint32_t kUidInvalid = 0xFFFFFFFFu;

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
using PositionFn = int32_t (*)(const void* self, uint32_t* position);
using UnderrunFn = uint32_t (*)(const void* self);
using RateFn = int32_t (*)(int32_t io, uint32_t* rate);
using FramesFn = int32_t (*)(int32_t io, size_t* frames);
using LatencyFn = int32_t (*)(int32_t io, uint32_t* ms);
using RefFn = void (*)(const void* self, const void* id);

#if defined(__LP64__)
#define SIZE_T_MANGLE "m"
#else
#define SIZE_T_MANGLE "j"
#endif

}  // namespace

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
    PositionFn position = nullptr;
    UnderrunFn underruns = nullptr;
    RateFn rate = nullptr;
    FramesFn frames = nullptr;
    LatencyFn latency = nullptr;
    RefFn incStrong = nullptr, decStrong = nullptr;
};

namespace {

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
    need(a, client, "_ZN7android10AudioTrack11getPositionEPj", a.position, false);
    need(a, client, "_ZNK7android10AudioTrack16getUnderrunCountEv", a.underruns, false);
    need(a, client, "_ZN7android11AudioSystem13getFrameCountEiP" SIZE_T_MANGLE, a.frames, false);
    need(a, client, "_ZN7android11AudioSystem10getLatencyEiPj", a.latency, false);
    need(a, utils, "_ZNK7android7RefBase9incStrongEPKv", a.incStrong);
    need(a, utils, "_ZNK7android7RefBase9decStrongEPKv", a.decStrong);
    a.ready = a.missing.empty();
    if (!a.ready) a.error = "Faltan funciones: " + a.missing;
    return a;
}

const Api& api() {
    static Api a = load();
    return a;
}

// AudioTrack se crea con su constructor vacío en memoria propia (más que suficiente: la clase ocupa ~1-2 KB) y se maneja
// con la cuenta de referencias del sistema (RefBase es su primera base): al soltar la última, el sistema la destruye y
// libera la memoria con free, igual que la nuestra.
constexpr size_t kTrackBytes = 16 * 1024;

}  // namespace

bool ready() { return api().ready; }
int sdk() { return api().sdk; }
const std::string& error() { return api().error; }

std::string symbolsJson() {
    const Api& a = api();
    Json j;
    j.begin().boolean("ready", a.ready).num("sdk", a.sdk).str("client", a.client).str("utils", a.utils).str("set", a.setName);
    if (!a.error.empty()) j.str("error", a.error);
    j.end();
    return j.text();
}

OutputInfo outputInfo(int32_t output) {
    const Api& a = api();
    OutputInfo o;
    o.output = output;
    if (!a.ready || output == 0) return o;
    a.rate(output, &o.rate);
    if (a.frames != nullptr) a.frames(output, &o.frames);
    if (a.latency != nullptr) a.latency(output, &o.latencyMs);
    return o;
}

std::string outputJson(const OutputInfo& o) {
    Json j;
    j.begin().num("output", o.output);
    if (o.rate > 0) j.num("outputRate", o.rate);
    if (o.frames > 0) j.num("outputFrames", (unsigned long long)o.frames);
    if (o.latencyMs > 0) j.num("latencyMs", o.latencyMs);
    j.end();
    return j.text();
}

Mixers mixers() {
    Mixers m;
    if (!ready()) return m;
    {
        Track t;
        if (t.open(48000, kFmt16, kFlagDeepBuffer) == 0) m.deep = t.output();
    }
    {
        Track t;
        if (t.open(48000, kFmt16, kFlagFast) == 0) m.fast = t.output();
    }
    return m;
}

int32_t Track::open(uint32_t rate, uint32_t format, uint32_t flags, bool doNotReconnect) {
    close();
    const Api& a = api();
    if (!a.ready) return -38;   // -ENOSYS
    void* mem = ::operator new(kTrackBytes, std::nothrow);
    if (mem == nullptr) return -12;   // -ENOMEM
    memset(mem, 0, kTrackBytes);
    a.ctor(mem);
    a.incStrong(mem, mem);
    mem_ = mem;
    void* noSharedBuffer = nullptr;   // sp<IMemory> vacío
    const int32_t status = a.set(mem, kStreamMusic, rate, format, kChannelOutStereo, 0, flags, nullptr, nullptr, 0,
                                 &noSharedBuffer, false, 0, kTransferSync, nullptr, kUidInvalid, -1, nullptr, doNotReconnect,
                                 1.0f, 0);
    if (status != 0) close();
    return status;
}

int32_t Track::output() const { return mem_ ? api().getOutput(mem_) : 0; }
int32_t Track::start() { return mem_ ? api().start(mem_) : -19; }
void Track::stop() { if (mem_) api().stop(mem_); }
ssize_t Track::write(const void* buffer, size_t bytes) { return mem_ ? api().write(mem_, buffer, bytes, true) : -19; }

bool Track::position(uint32_t& frames) const {
    const Api& a = api();
    return mem_ && a.position != nullptr && a.position(mem_, &frames) == 0;
}

int32_t Track::routedDevice() const {
    const Api& a = api();
    return mem_ && a.routed != nullptr ? a.routed(mem_) : -1;
}

uint32_t Track::underruns() const {
    const Api& a = api();
    return mem_ && a.underruns != nullptr ? a.underruns(mem_) : 0;
}

void Track::close() {
    if (mem_ == nullptr) return;
    api().decStrong(mem_, mem_);
    mem_ = nullptr;
}

}  // namespace nimbeat::legacy
