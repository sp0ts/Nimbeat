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
    WasapiCaps known;                 // lo que aceptaba el último DAC en exclusivo: preguntarlo son decenas de llamadas al driver
    uint32_t knownAt = 0;             // y cuántos cambios de dispositivos iban entonces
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
char* openNext(nb_engine* e, std::shared_ptr<ByteSource> src, int32_t track, int32_t ifDecoding) {
    std::string error;
    auto dec = openDecoder(std::move(src), error, e->engine.hurry());
    if (!dec) return give(Engine::openErrorJson(error));
    std::lock_guard<std::mutex> g(e->lock);
    return give(e->engine.setNext(std::move(dec), track, ifDecoding));
}

char* jump(nb_engine* e, std::shared_ptr<ByteSource> src, int32_t track) {
    std::string error;
    auto dec = openDecoder(std::move(src), error, e->engine.hurry());
    if (!dec) return give(Engine::openErrorJson(error));
    const SourceFormat format = dec->format();
    std::string j = Engine::formatJson(format);
    std::lock_guard<std::mutex> g(e->lock);
    const bool ok = e->engine.jump(dec, track);
    j.insert(j.size() - 1, ok ? ",\"gapless\":true,\"signal\":" + e->engine.signalJson(format) : ",\"restart\":true");
    return give(j);
}

std::string wireJson(const Engine& engine) {
    const WireFormat& w = engine.wire();
    Json j;
    j.begin().num("sampleRate", w.sampleRate).num("validBits", w.validBits).num("cableBits", w.cableBits).boolean("dop", w.dop)
        .boolean("resampled", w.resampled).boolean("dsdToPcm", w.dsdToPcm).num("sourceRate", w.sourceRate)
        .str("conversion", engine.conversion()).end();
    return j.text();
}

// Lo que entiende el motor de un DAC que acepta esos formatos.
OutputCaps capsOf(const std::vector<PcmFormat>& formats, const SourceFormat& src, bool dsdToPcm, bool reduceBits, bool processed) {
    OutputCaps caps;
    caps.dac = true;
    caps.formats = formats;
    caps.reduceBits = reduceBits;
    caps.processed = processed;
    // DoP: solo si el DAC lleva 24 bits intactos a esa frecuencia (D-30). Sin una canción DSD, si los lleva a alguna: lo que siga puede serlo.
    const uint32_t rate = src.kind == StreamKind::Dsd ? src.sampleRate / 16 : 0;
    caps.dsdToPcm = dsdToPcm || std::none_of(formats.begin(), formats.end(), [&](const PcmFormat& f) { return f.bits >= 24 && (!rate || f.rate == rate); });
    return caps;
}

// El motivo por el que no se pudo preparar: que el DAC no ofrezca un formato que sirva se explica con datos (D-292).
std::string prepared(Engine& engine, const OutputCaps& caps) {
    std::string error;
    if (engine.prepare(DsdMode::DoP, caps, error)) return "";
    const SourceFormat& src = engine.source();
    if (caps.dac && src.channels <= 2 && wireFor(src, DsdMode::DoP, caps).refused) return Engine::refusalJson(src, caps);
    Json j;
    j.begin().str("error", error).str("reason", "error").end();
    return j.text();
}

std::string formatsJson(const WasapiCaps& d) {
    std::string rates, formats;
    for (uint32_t r : d.rates) rates += (rates.empty() ? "" : ",") + std::to_string(r);
    for (const PcmFormat& f : d.formats) formats += (formats.empty() ? "{\"rate\":" : ",{\"rate\":") + std::to_string(f.rate) + ",\"bits\":" + std::to_string(f.bits) + "}";
    return "\"rates\":[" + rates + "],\"formats\":[" + formats + "]";
}

std::string report(nb_engine* e) {
    std::string s = "{\"engine\":" + e->engine.statsJson(e->output ? e->output->latencyFrames() : 0);
    s += ",\"wire\":" + wireJson(e->engine);
    if (e->output) s += ",\"output\":" + e->output->statsJson();
    return s + "}";
}

void remember(nb_engine* e, const std::string& s) {
    std::lock_guard<std::mutex> last(e->statsLock);
    e->lastStats = s;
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
char* nb_next_path(nb_engine* e, const char* path, int32_t track, int32_t if_decoding) { return openNext(e, pathSource(path), track, if_decoding); }
char* nb_next_source(nb_engine* e, const nb_source* s, int32_t track, int32_t if_decoding) { return openNext(e, std::make_shared<AppSource>(*s), track, if_decoding); }
char* nb_jump_path(nb_engine* e, const char* path, int32_t track) { return jump(e, pathSource(path), track); }
char* nb_jump_source(nb_engine* e, const nb_source* s, int32_t track) { return jump(e, std::make_shared<AppSource>(*s), track); }

int32_t nb_next_clear(nb_engine* e, int32_t if_decoding) {
    std::lock_guard<std::mutex> g(e->lock);
    return e->engine.clearNext(if_decoding) ? 1 : 0;
}

char* nb_advance(nb_engine* e) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    return give(e->engine.advance());
}

char* nb_devices(void) { return give(wasapiDevicesJson()); }
int32_t nb_watch_devices(void (*event)(void*, int32_t, const char*), void* ctx) { return wasapiWatch(event, ctx) ? 1 : 0; }
char* nb_device_volume(const char* device) { return give(wasapiVolumeJson(device)); }
int32_t nb_set_device_volume(const char* device, double db) { return wasapiSetVolume(device, db) ? 1 : 0; }

char* nb_caps(const char* device, int32_t mode) {
    WasapiCaps d;
    std::string error, reason;
    if (!wasapiCaps(device, mode == kExclusive ? WasapiMode::Exclusive : WasapiMode::Shared, d, error, reason)) return fail(error, reason);
    Json j;
    j.begin().str("id", d.id).str("name", d.name).end();
    std::string s = j.text();
    s.insert(s.size() - 1, "," + formatsJson(d));
    return give(s);
}

char* nb_start(nb_engine* e, const char* device, int32_t mode, int32_t dsd_pcm, int32_t reduce_bits, int32_t processed) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    OutputCaps caps;
    caps.dsdToPcm = dsd_pcm != 0;
    WasapiCaps dev;
    std::string error, reason;
    if (mode != kSilent) {
        const std::string id = device && *device ? device : wasapiDefault();
        const uint32_t now = wasapiChanges();
        if (mode == kExclusive && !id.empty() && e->known.id == id && e->knownAt == now) dev = e->known;
        else if (!wasapiCaps(id, mode == kExclusive ? WasapiMode::Exclusive : WasapiMode::Shared, dev, error, reason, &e->engine)) return fail(error, reason);
        if (mode == kExclusive) { e->known = dev; e->knownAt = now; }
        if (mode == kExclusive) caps = capsOf(dev.formats, e->engine.source(), dsd_pcm != 0, reduce_bits != 0, processed != 0);
        else { caps.rates = dev.rates; caps.dsdToPcm = true; }   // el mezclador no lleva DSD
    }
    if (const std::string why = prepared(e->engine, caps); !why.empty()) return give(why);
    if (mode == kSilent) {
        e->output = std::make_unique<SilentOutput>(&e->engine);
    } else {
        auto out = std::make_unique<WasapiOutput>(dev, mode == kExclusive ? WasapiMode::Exclusive : WasapiMode::Shared);
        if (!out->start(&e->engine, error, reason)) { e->known = {}; return fail(error, reason); }
        e->output = std::move(out);
    }
    remember(e, report(e));
    return give("{\"wire\":" + wireJson(e->engine) + ",\"signal\":" + e->engine.signalJson(e->engine.source()) + ",\"output\":" + e->output->statsJson() + "," + formatsJson(dev) + "}");
}

void nb_stop(nb_engine* e) {
    e->engine.hurryUp();
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    e->engine.stop();
    e->engine.closeFiles();
}

void nb_pause(nb_engine* e, int32_t paused) { e->engine.setPaused(paused != 0); }

int32_t nb_seek(nb_engine* e, int32_t track, double seconds) {
    std::lock_guard<std::mutex> g(e->lock);
    return e->engine.seek(track, seconds) ? 1 : 0;
}

void nb_volume(nb_engine* e, double gain) { e->engine.setVolume(gain); }

void nb_mute(nb_engine* e, int32_t muted) { e->engine.setMuted(muted != 0); }

void nb_replay_gain(nb_engine* e, int32_t mode, double untagged_db, int32_t prevent_clip) { e->engine.setReplayGain(mode, untagged_db, prevent_clip != 0); }

void nb_dsp(nb_engine* e, const double* v, int32_t n) {
    DspConfig c;
    if (v && n >= 5) {
        c.eqOn = v[0] != 0;
        c.preampDb = v[1];
        c.balance = v[2];
        c.crossfeed = (int)v[3];
        c.bands = std::clamp((int)v[4], 0, std::min(DspConfig::kMaxBands, (n - 5) / 4));
        for (int i = 0; i < c.bands; ++i) {
            const double* b = v + 5 + i * 4;
            c.band[i] = {static_cast<EqType>(std::clamp((int)b[0], 0, 6)), b[1], b[2], b[3]};
        }
    }
    e->engine.setDsp(c);
}

char* nb_stats(nb_engine* e) {
    std::unique_lock<std::mutex> g(e->lock, std::try_to_lock);
    if (!g.owns_lock()) {
        std::lock_guard<std::mutex> last(e->statsLock);
        return give(e->lastStats);
    }
    const std::string s = report(e);
    remember(e, s);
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

char* nb_prepare_dac(nb_engine* e, const char* formats, int32_t dsd_pcm, int32_t reduce_bits, int32_t processed) {
    std::lock_guard<std::mutex> g(e->lock);
    e->output.reset();
    std::vector<PcmFormat> all;
    for (const char* p = formats; *p;) {
        char* end = nullptr;
        const uint32_t rate = (uint32_t)strtoul(p, &end, 10), bits = *end == '/' ? (uint32_t)strtoul(end + 1, &end, 10) : 0;
        if (bits) all.push_back({rate, bits});
        if (end == p) break;
        for (p = end; *p == ' ';) ++p;
    }
    if (const std::string why = prepared(e->engine, capsOf(all, e->engine.source(), dsd_pcm != 0, reduce_bits != 0, processed != 0)); !why.empty()) return give(why);
    const uint32_t bits = e->engine.wire().cableBits ? e->engine.wire().cableBits : 24;
    e->engine.setOutputBits(bits, bits);   // lo que haría la salida
    return give("{\"wire\":" + wireJson(e->engine) + ",\"signal\":" + e->engine.signalJson(e->engine.source()) + "}");
}

int32_t nb_read(nb_engine* e, uint8_t* dst, int32_t bytes) { return e->engine.readWire(dst, (size_t)bytes, Container::S24Packed); }
