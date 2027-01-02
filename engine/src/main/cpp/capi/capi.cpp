#include "capi/nimbeat.h"
#include <algorithm>
#include <cerrno>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include "core/Json.h"
#include "decoder/Tags.h"
#include "engine/Engine.h"
#include "output/SilentOutput.h"
#include "output/WasapiOutput.h"

using namespace nimbeat;

struct nb_engine {
    std::mutex lock;
    Engine engine;
    std::unique_ptr<Output> output;   // después del motor: se destruye antes, y deja de leer de él
    std::mutex statsLock;             // solo para lastStats, que se lee sin esperar a lock
    std::string lastStats = "{}";
};

namespace {

enum Mode : int32_t { kExclusive = 0, kShared = 1, kSilent = 2 };

char* give(const std::string& s) {
    auto* p = static_cast<char*>(malloc(s.size() + 1));
    if (p) memcpy(p, s.c_str(), s.size() + 1);
    return p;
}

char* fail(const std::string& error, const std::string& reason = "error") {
    Json j;
    j.begin().str("error", error).str("reason", reason).end();
    return give(j.text());
}

class AppSource final : public ByteSource {
public:
    explicit AppSource(const nb_source& s) : s_(s) {}
    ~AppSource() override { if (s_.close) s_.close(s_.ctx); }
    int64_t size() const override { return s_.size; }
    int64_t readAt(void* dst, size_t n, int64_t offset) override {
        const int64_t got = s_.read(s_.ctx, dst, (int64_t)n, offset);
        return got < 0 ? -EIO : got;   // la app solo dice que falló: se repite como un tropiezo de la red (D-289)
    }
private:
    nb_source s_;
};

char* open(nb_engine* e, std::shared_ptr<ByteSource> src, int32_t track) {
    e->engine.hurryUp();   // quien tenga el candado puede estar insistiendo con una lectura que falla
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();   // ninguna salida puede estar leyendo mientras se abre
    return give(e->engine.openFile(std::move(src), track));
}

// Se abre fuera del candado: analizar el archivo puede tardar.
char* openNext(nb_engine* e, std::shared_ptr<ByteSource> src, int32_t track) {
    std::string error;
    auto dec = openDecoder(std::move(src), error, e->engine.hurry());
    if (!dec) return give(Engine::openErrorJson(error));
    std::lock_guard<std::mutex> g(e->lock);
    return give(e->engine.setNext(std::move(dec), track));
}

std::string wireJson(const Engine& engine) {
    const WireFormat& w = engine.wire();
    Json j;
    j.begin().num("sampleRate", w.sampleRate).num("validBits", w.validBits).boolean("dop", w.dop)
        .boolean("resampled", w.resampled).boolean("dsdToPcm", w.dsdToPcm).num("sourceRate", w.sourceRate)
        .str("conversion", engine.conversion()).end();
    return j.text();
}

}  // namespace

nb_engine* nb_create(void) { return new nb_engine(); }

void nb_destroy(nb_engine* e) {
    if (!e) return;
    e->engine.hurryUp();
    e->output.reset();
    e->engine.stop();
    delete e;
}

void nb_free(void* p) { free(p); }

char* nb_open_path(nb_engine* e, const char* path, int32_t track) { return open(e, pathSource(path), track); }
char* nb_open_source(nb_engine* e, const nb_source* s, int32_t track) { return open(e, std::make_shared<AppSource>(*s), track); }
char* nb_next_path(nb_engine* e, const char* path, int32_t track) { return openNext(e, pathSource(path), track); }
char* nb_next_source(nb_engine* e, const nb_source* s, int32_t track) { return openNext(e, std::make_shared<AppSource>(*s), track); }

void nb_next_clear(nb_engine* e) {
    std::lock_guard<std::mutex> g(e->lock);
    e->engine.clearNext();
}

char* nb_advance(nb_engine* e) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    return give(e->engine.advance());
}

char* nb_devices(void) { return give(wasapiDevicesJson()); }

char* nb_start(nb_engine* e, const char* device, int32_t mode, int32_t dsd_pcm) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    const SourceFormat& src = e->engine.source();
    OutputCaps caps;
    caps.dsdToPcm = dsd_pcm != 0;
    WasapiCaps dev;
    std::string error, reason;
    if (mode != kSilent) {
        const WasapiMode m = mode == kExclusive ? WasapiMode::Exclusive : WasapiMode::Shared;
        if (!wasapiCaps(device ? device : "", m, dev, error, reason)) return fail(error, reason);
        caps.rates = dev.rates;
        // DoP: solo en exclusivo y si el DAC lleva 24 bits intactos a esa frecuencia (D-30).
        const uint32_t dopRate = src.sampleRate / 16;
        const bool dop = src.kind != StreamKind::Dsd ? !dev.dopRates.empty()
                                                     : std::find(dev.dopRates.begin(), dev.dopRates.end(), dopRate) != dev.dopRates.end();
        if (!dop) caps.dsdToPcm = true;
    }
    if (!e->engine.prepare(DsdMode::DoP, caps, error)) return fail(error);
    if (mode == kSilent) {
        e->output = std::make_unique<SilentOutput>(&e->engine);
    } else {
        auto out = std::make_unique<WasapiOutput>(dev, mode == kExclusive ? WasapiMode::Exclusive : WasapiMode::Shared);
        if (!out->start(&e->engine, error, reason)) return fail(error, reason);
        e->output = std::move(out);
    }
    std::string rates;
    for (uint32_t r : dev.rates) rates += (rates.empty() ? "" : ",") + std::to_string(r);
    return give("{\"wire\":" + wireJson(e->engine) + ",\"signal\":" + e->engine.signalJson(e->engine.source()) + ",\"output\":" + e->output->statsJson() + ",\"rates\":[" + rates + "]}");
}

void nb_stop(nb_engine* e) {
    e->engine.hurryUp();
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    e->engine.stop();
}

void nb_pause(nb_engine* e, int32_t paused) { e->engine.setPaused(paused != 0); }

int32_t nb_seek(nb_engine* e, int32_t track, double seconds) {
    std::lock_guard<std::mutex> g(e->lock);
    return e->engine.seek(track, seconds) ? 1 : 0;
}

void nb_volume(nb_engine* e, double gain) { e->engine.setVolume(gain); }

void nb_mute(nb_engine* e, int32_t muted) { e->engine.setMuted(muted != 0); }

char* nb_stats(nb_engine* e) {
    std::unique_lock<std::mutex> g(e->lock, std::try_to_lock);
    if (!g.owns_lock()) {
        std::lock_guard<std::mutex> last(e->statsLock);
        return give(e->lastStats);
    }
    std::string s = "{\"engine\":" + e->engine.statsJson(e->output ? e->output->latencyFrames() : 0);
    s += ",\"wire\":" + wireJson(e->engine);
    if (e->output) s += ",\"output\":" + e->output->statsJson();
    s += "}";
    std::lock_guard<std::mutex> last(e->statsLock);
    e->lastStats = s;
    return give(s);
}

char* nb_tags(const char* path) {
    const FileTags t = readTags(pathSource(path), false);
    Json j;
    j.begin();
    if (!t.title.empty()) j.str("title", t.title);
    if (!t.artist.empty()) j.str("artist", t.artist);
    if (!t.album.empty()) j.str("album", t.album);
    j.end();
    return give(j.text());
}

uint8_t* nb_cover(const char* path, int32_t* size) {
    const FileTags t = readTags(pathSource(path), true);
    *size = (int32_t)t.cover.size();
    if (t.cover.empty()) return nullptr;
    auto* p = static_cast<uint8_t*>(malloc(t.cover.size()));
    if (p) memcpy(p, t.cover.data(), t.cover.size());
    return p;
}

char* nb_prepare(nb_engine* e, int32_t rate, int32_t dsd_pcm) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    OutputCaps caps;
    if (rate > 0) caps.rates.push_back((uint32_t)rate);
    caps.dsdToPcm = dsd_pcm != 0;
    std::string error;
    if (!e->engine.prepare(DsdMode::DoP, caps, error)) return fail(error);
    return give(wireJson(e->engine));
}

int32_t nb_read(nb_engine* e, uint8_t* dst, int32_t bytes) { return e->engine.readWire(dst, (size_t)bytes, Container::S24Packed); }
