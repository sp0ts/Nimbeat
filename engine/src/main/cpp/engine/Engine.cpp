#include "engine/Engine.h"

#include "engine/Analyzer.h"
#include <chrono>
#include <algorithm>
#include <bit>
#include <cmath>
#include <cstring>
#include "core/Json.h"
#include "core/Log.h"

namespace nimbeat {

namespace {
size_t nextPow2(size_t v) { size_t p = 1; while (p < v) p <<= 1; return p; }
constexpr uint32_t kDsdSilence = 0x69696969u;
constexpr int32_t kDopSilence = 0x00696900;   // el marcador lo pone pull()
constexpr size_t kChunk = 2048;               // frames por vuelta del decodificador
constexpr size_t kDsdPcmChunk = 4096;         // bytes por canal por vuelta en DSD → PCM
constexpr uint32_t kConvertedBits = 24;       // resolución que se declara tras remuestrear o convertir DSD
constexpr uint32_t kProcessedBits = 24;       // los que se piden al DAC si Nimbeat va a cambiar las muestras (D-341)
constexpr uint32_t kFloatBits = 24;           // precisión de un float32: con 24 bits en el DAC no se pierde nada que se oiga

// Cuántos bits necesita una pista en el DAC (D-292). exact: con esos sale tal cual. enough: con esos basta y no hace falta
// permiso. strict: por debajo de enough no se baja sin permiso, porque es sin pérdida y sale sin convertir.
struct Depth { uint32_t exact, enough; bool strict; };
Depth depthOf(const SourceFormat& s, bool converted) {
    if (converted) return {kConvertedBits, kConvertedBits, false};
    if (s.floatSource) return {32, kFloatBits, s.lossless};
    return {s.bitsPerSample, s.lossless ? s.bitsPerSample : std::min(s.bitsPerSample, kFloatBits), s.lossless};
}

// Los bits del DAC para esa pista a esa frecuencia: los justos si los hay (o 24, si Nimbeat va a procesar y los hay); si no, los
// más que ofrezca. 0: no se puede.
uint32_t bitsAt(const OutputCaps& caps, uint32_t rate, const Depth& d) {
    uint32_t exact = 0, wide = 0, most = 0;
    for (const PcmFormat& f : caps.formats) {
        if (f.rate != rate) continue;
        most = std::max(most, f.bits);
        if (f.bits >= d.exact && (exact == 0 || f.bits < exact)) exact = f.bits;
        if (f.bits >= std::max(d.exact, kProcessedBits) && (wide == 0 || f.bits < wide)) wide = f.bits;
    }
    if (caps.processed && wide) return wide;
    if (exact) return exact;
    return most >= d.enough || !d.strict || caps.reduceBits ? most : 0;
}

// A qué frecuencia se convierte: si el DAC ofrece alguna con 24 bits o más, entre esas; si no, entre todas.
uint32_t convertedRate(uint32_t rate, const OutputCaps& caps) {
    if (!caps.dac) return pickRate(rate, caps.rates);
    std::vector<uint32_t> good, all;
    for (const PcmFormat& f : caps.formats) {
        all.push_back(f.rate);
        if (f.bits >= kConvertedBits) good.push_back(f.rate);
    }
    return pickRate(rate, good.empty() ? all : good);
}

// Con un DAC: los bits que recibe, a la frecuencia ya elegida.
void negotiateBits(WireFormat& w, const SourceFormat& s, const OutputCaps& caps) {
    const Depth d = depthOf(s, w.resampled || w.dsdToPcm);
    w.cableBits = bitsAt(caps, w.sampleRate, d);
    w.validBits = std::min(d.exact, w.cableBits);
    w.refused = w.cableBits == 0;
}
}

WireFormat wireFor(const SourceFormat& s, DsdMode mode, const OutputCaps& caps) {
    WireFormat w;
    w.channels = 2;   // el mono se duplica a los dos canales
    if (s.sampleRate == 0) { w.refused = true; return w; }
    if (s.kind == StreamKind::Pcm) {
        // Convertir la frecuencia solo si el DAC no la ofrece con ningunos bits (D-15): si la ofrece con menos, manda depthOf.
        const bool offered = std::any_of(caps.formats.begin(), caps.formats.end(), [&](const PcmFormat& f) { return f.rate == s.sampleRate; });
        w.sampleRate = offered ? s.sampleRate : convertedRate(s.sampleRate, caps);
        w.validBits = s.bitsPerSample;
        if (w.sampleRate != s.sampleRate) {
            w.resampled = true;
            w.sourceRate = s.sampleRate;
            w.validBits = kConvertedBits;
        }
        if (caps.dac) negotiateBits(w, s, caps);
    } else if (caps.dsdToPcm) {
        w.sampleRate = convertedRate(pcmRateForDsd(s.sampleRate), caps);
        w.validBits = kConvertedBits;
        w.dsdToPcm = true;
        w.sourceRate = s.sampleRate;
        if (caps.dac) negotiateBits(w, s, caps);
    } else if (mode == DsdMode::DoP) {
        w.sampleRate = s.sampleRate / 16;   // 16 bits DSD por muestra de 24 bit
        w.validBits = 24;
        w.dop = true;
        w.dsdRate = s.sampleRate;
    } else {
        w.sampleRate = s.sampleRate / 32;   // 32 bits DSD por palabra
        w.validBits = 32;
        w.nativeDsd = true;
        w.dsdRate = s.sampleRate;
    }
    return w;
}

Engine::~Engine() { stop(); }

std::string Engine::formatJson(const SourceFormat& s) {
    const bool dsd = s.kind == StreamKind::Dsd;
    const double seconds = dsd ? (double)s.totalFrames * 8.0 / s.sampleRate : (double)s.totalFrames / s.sampleRate;
    Json j;
    j.begin().str("codec", s.codec).str("kind", dsd ? "DSD" : "PCM").num("sampleRate", s.sampleRate)
        .num("channels", s.channels).num("bits", s.bitsPerSample).num("seconds", seconds)
        .boolean("lossless", s.lossless).boolean("floatSource", s.floatSource).num("bitrate", s.bitrate);
    if (dsd) j.num("dsdMultiple", s.sampleRate / 44100);
    if (!std::isnan(s.rgTrackGain)) j.num("rgTrack", s.rgTrackGain);
    if (!std::isnan(s.rgAlbumGain)) j.num("rgAlbum", s.rgAlbumGain);
    if (s.rgTrackPeak > 0) j.num("rgTrackPeak", s.rgTrackPeak);
    if (s.rgAlbumPeak > 0) j.num("rgAlbumPeak", s.rgAlbumPeak);
    j.end();
    return j.text();
}

std::string Engine::openErrorJson(const std::string& error) {
    Json j;
    j.begin().str("error", error);
    if (openReadError()) j.str("reason", "read");
    j.end();
    return j.text();
}

std::string Engine::refusalJson(const SourceFormat& s, const OutputCaps& caps) {
    const uint32_t need = depthOf(s, false).enough;
    uint32_t here = 0;
    std::map<uint32_t, uint32_t> top;   // bits → la frecuencia más alta con esos bits
    for (const PcmFormat& f : caps.formats) {
        if (f.rate == s.sampleRate) here = std::max(here, f.bits);
        top[f.bits] = std::max(top[f.bits], f.rate);
    }
    std::string packet;
    if (s.sampleRate && top.empty() && !caps.tight.empty()) {
        PcmFormat f = caps.tight.front();
        for (const PcmFormat& t : caps.tight) if (t.rate == s.sampleRate && (f.rate != t.rate || t.bits > f.bits)) f = t;
        packet = "El DAC anuncia " + std::to_string(f.bits) + " bits a " + std::to_string(f.rate) + " Hz, pero no caben en los paquetes USB que declara";
    }
    Json j;
    if (s.sampleRate == 0 || !packet.empty()) {
        j.begin().str("error", s.sampleRate ? packet : "El archivo no dice su frecuencia").str("reason", s.sampleRate ? "packet" : "noRate")
            .num("rate", s.sampleRate).end();
        return j.text();
    }
    j.begin().str("error", top.empty() ? "El DAC no anuncia una salida PCM estéreo" : "El DAC no ofrece " + std::to_string(need) + " bits a " +
        std::to_string(s.sampleRate) + " Hz: llega a " + std::to_string(here)).str("reason", top.empty() ? "noPcm" : "bits")
        .num("rate", s.sampleRate).num("needBits", need).num("hereBits", here).beginArray("offers");
    for (auto [bits, rate] : top) j.beginItem().num("bits", bits).num("maxRate", rate).end();
    j.endArray().end();
    return j.text();
}

void Engine::analyze(Decoder& d, const int32_t* pcm, size_t frames) {
    if (!d.analyzer) d.analyzer = std::make_unique<Analyzer>(d.format());
    Analyzer& a = *d.analyzer;
    if (a.done()) return;
    if (frames) a.feed(pcm, frames);
    else a.finish();   // fin de la pista: con lo que haya
    if (!a.done()) return;
    std::lock_guard<std::mutex> g(anMu_);
    analyses_[curId_] = a.json();
    while (analyses_.size() > 64) analyses_.erase(analyses_.begin());
}

std::string Engine::analysisJson(int trackId) const {
    std::lock_guard<std::mutex> g(anMu_);
    auto it = analyses_.find(trackId);
    return it == analyses_.end() ? std::string() : it->second;
}

std::string Engine::openFile(std::shared_ptr<ByteSource> src, int trackId) {
    stop();
    {
        std::lock_guard<std::mutex> g(anMu_);
        analyses_.clear();
    }
    std::string err;
    cur_ = openDecoder(std::move(src), err, &hurry_);
    prev_.reset();
    prevId_ = -1;
    {
        std::lock_guard<std::mutex> g(mu_);
        next_.reset();
        nextId_ = -1;
        cmd_ = {};
        segments_.clear();
    }
    ring_.reset();
    if (!cur_) return openErrorJson(err);
    curId_ = trackId;
    decoderTrack_ = trackId;
    rewind_ = false;
    startOffset_ = 0;
    src_ = cur_->format();
    return formatJson(src_);
}

bool Engine::prepare(DsdMode mode, const OutputCaps& caps, std::string& error) {
    if (!cur_) { error = "No hay archivo abierto"; return false; }
    stop();
    if (src_.channels > 2) {
        error = "El archivo tiene " + std::to_string(src_.channels) + " canales; por ahora Nimbeat reproduce 1 o 2.";
        return false;
    }
    if (wireFor(src_, mode, caps).refused) { error = src_.sampleRate ? "El DAC no ofrece un formato para esta pista" : "El archivo no dice su frecuencia"; return false; }
    dsp_.reset();   // salida nueva: filtros limpios (el consumidor está detenido)
    dsdMode_ = mode;
    caps_ = caps;
    wire_ = wireFor(src_, mode, caps);
    cable_ = wire_.cableBits;   // hasta que la salida confirme el suyo
    conv_.reset();
    if (!setupConverter(src_)) { error = "No se pudo preparar la conversión de " + src_.codec; return false; }
    ring_ = std::make_unique<RingBuffer<int32_t>>(nextPow2(std::max<size_t>(1 << 17, wire_.sampleRate * wire_.channels)));
    endState_ = kProducing;
    flushPending_ = false;
    eofWait_ = false;
    framesReal_ = framesSilence_ = underruns_ = 0;
    missedSeeks_ = 0;
    inUnderrun_ = false;
    dopMarker_ = 0x05;
    pauseState_ = paused_ ? kPaused : kPlaying;
    rampLen_ = std::max<uint32_t>(1, wire_.sampleRate / 100);   // 10 ms
    rampIn_ = rampOut_ = 0;
    gain_ = gainGoal_ = wantedGain();
    gainLeft_ = rgLeft_ = 0;
    clips_ = 0;
    dbuf_.resize(Dsp::kBlock * wire_.channels);
    {
        std::lock_guard<std::mutex> g(mu_);
        segments_.clear();
        startSegment(wireFrames(src_, startOffset_));
        heard_ = &segments_.front();
        rgSeen_ = rgVersion_;
        rg_ = rgGoal_ = replayGain(src_);
    }
    startOffset_ = 0;
    running_ = true;
    thread_ = std::thread(&Engine::decodeLoop, this);
    // Pre-carga de ~250 ms para que la salida no arranque en vacío.
    const size_t target = wire_.sampleRate * wire_.channels / 4;
    for (int i = 0; i < 200 && ring_->available() < target && endState_ == kProducing; ++i)
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    return true;
}

void Engine::stop() {
    running_ = false;
    hurry_ = true;
    if (thread_.joinable()) thread_.join();
    hurry_ = leaving_ = false;
    std::lock_guard<std::mutex> g(mu_);
    cmd_ = {};   // la orden que no alcanzó a cumplirse
    goal_ = {};
}

void Engine::closeFiles() {
    std::unique_ptr<Decoder> cur, prev, next;   // se cierran al salir, sin el candado
    std::lock_guard<std::mutex> g(mu_);
    cur = std::move(cur_);
    prev = std::move(prev_);
    next = std::move(next_);
}

// ---------------------------------------------------------------- cola de pistas

bool Engine::fits(const SourceFormat& s) const {
    if (s.channels == 0 || s.channels > 2) return false;
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    if (w.refused || w.sampleRate != wire_.sampleRate || w.dop != wire_.dop || w.nativeDsd != wire_.nativeDsd || w.dsdRate != wire_.dsdRate) return false;
    if (w.dop || w.nativeDsd) return w.validBits <= wire_.validBits;
    // Lo que tendría abriendo la salida para ella sola. Sin pérdida no acepta menos que eso; a lo demás le basta con 24 bits.
    const Depth d = depthOf(s, w.resampled || w.dsdToPcm);
    const uint32_t own = w.cableBits ? w.cableBits : w.validBits, cable = cable_.load();
    return std::min(d.strict ? d.exact : d.enough, own) <= (cable ? cable : wire_.validBits);
}

bool Engine::needsConversion(const SourceFormat& s) const {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    return w.resampled || w.dsdToPcm;
}

uint32_t Engine::precision(const SourceFormat& s) const { return needsConversion(s) ? 32 : s.bitsPerSample; }

bool Engine::sameConversion(const SourceFormat& s) const {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    if (!w.resampled && !w.dsdToPcm) return !conv_;
    return conv_ && conv_->signature() == Converter::Signature{w.dsdToPcm, s.sampleRate, w.sampleRate};
}

// Solo el hilo decodificador (o antes de arrancarlo).
bool Engine::setupConverter(const SourceFormat& s) {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    bool ok = true;
    if (!w.resampled && !w.dsdToPcm) {
        conv_.reset();
    } else {
        const Converter::Signature sig{w.dsdToPcm, s.sampleRate, w.sampleRate};
        if (conv_ && conv_->signature() == sig) {
            conv_->reset();
        } else {
            auto c = std::make_unique<Converter>();
            std::string e;
            ok = c->init(sig, e);
            c->leaveHeadroom();
            if (ok) conv_ = std::move(c);
            else { conv_.reset(); LOGE("%s", e.c_str()); }
        }
    }
    return ok;
}

std::string Engine::describe(const SourceFormat& s) const {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    return w.resampled || w.dsdToPcm ? Converter::describe({w.dsdToPcm, s.sampleRate, w.sampleRate}) : "";
}

std::string Engine::conversion() const {
    std::lock_guard<std::mutex> g(mu_);
    return segments_.empty() ? "" : describe(segments_.back().source);
}

std::string Engine::signalJson(const SourceFormat& s) const {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    const bool pcm = !w.dop && !w.nativeDsd, converted = w.resampled || w.dsdToPcm;
    const double gain = replayGain(s);
    const uint32_t cable = pcm ? cable_.load() : 0;
    Json j;
    j.begin().boolean("dsd", s.kind == StreamKind::Dsd).num("sourceRate", s.sampleRate).num("sourceBits", s.bitsPerSample)
        .num("sentRate", wire_.sampleRate).num("sentBits", cable ? cable : wire_.validBits).str("carrier", w.nativeDsd ? "dsd" : w.dop ? "dop" : "pcm")
        .str("conversion", w.dsdToPcm ? "dsd" : w.resampled ? "resample" : "none").str("conversionText", describe(s))
        .num("gainDb", 20 * std::log10(gain)).beginArray("processing");
    if (converted) j.itemStr("conversion");
    if (cable && precision(s) > cable) j.itemStr("bits");
    if (gain != 1.0) j.itemStr("replayGain");
    if (pcm) {   // el DSD tal cual no pasa por aquí
        const DspConfig c = dsp_.config();
        DspConfig eq = c;
        eq.crossfeed = 0;
        eq.balance = 0;
        if (eq.active()) j.itemStr("equalizer");
        if (c.crossfeed > 0) j.itemStr("crossfeed");
        if (c.balance != 0) j.itemStr("balance");
        if (volTarget_.load() != 1.0) j.itemStr("volume");
    }
    if (muted_) j.itemStr("mute");
    j.endArray().end();
    return j.text();
}

std::string Engine::setNext(std::unique_ptr<Decoder> dec, int trackId, int ifDecoding) {
    if (!dec) return "{\"error\":\"sin decodificador\"}";
    const SourceFormat s = dec->format();
    const bool gapless = ring_ && fits(s);
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    {
        std::lock_guard<std::mutex> g(mu_);
        if (ifDecoding >= 0 && aim() != ifDecoding) return "{\"error\":\"taken\"}";
        next_.swap(dec);   // la anterior se cierra al salir, sin el candado
        nextId_ = trackId;
        rewindNext_ = false;
        nextIsNew_ = pending();
    }
    std::string j = formatJson(s);
    j.insert(j.size() - 1, std::string(",\"gapless\":") + (gapless ? "true" : "false") +
                               ",\"wireRate\":" + std::to_string(w.sampleRate) +
                               ",\"converted\":" + (w.resampled || w.dsdToPcm ? "true" : "false"));
    return j;
}

bool Engine::clearNext(int ifDecoding) {
    std::unique_ptr<Decoder> gone;
    std::lock_guard<std::mutex> g(mu_);
    if (ifDecoding >= 0 && aim() != ifDecoding) return false;
    gone = std::move(next_);
    nextId_ = -1;
    nextIsNew_ = pending();
    return true;
}

std::string Engine::advance() {
    stop();
    std::unique_ptr<Decoder> n;
    int id;
    {
        std::lock_guard<std::mutex> g(mu_);
        n = std::move(next_);
        id = nextId_;
        nextId_ = -1;
    }
    if (!n) return "{\"error\":\"No hay pista siguiente\"}";
    cur_ = std::move(n);
    curId_ = id;
    decoderTrack_ = id;
    prev_.reset();
    prevId_ = -1;
    rewind_ = rewindNext_;
    startOffset_ = 0;
    src_ = cur_->format();
    return formatJson(src_);
}

// Una orden aceptada manda desde ya: el final de la pista la espera, y un corte que quedaba por oírse no se va a oír ni a avisar.
bool Engine::order(Command::Type type, int trackId, const SourceFormat& s, uint64_t offset) {
    int state = kEof;
    if (!endState_.compare_exchange_strong(state, kProducing) && state == kEnded) return false;
    cmd_.type = type;
    cmd_.trackId = trackId;
    goal_ = {trackId, type == Command::Seek, offset, wireFrames(s, s.totalFrames), kPending};
    for (Segment& g : segments_) if (g.failedAt > ring_->readCount() / wire_.channels) g.cut = Cut::None;
    hurry_ = true;
    return true;
}

bool Engine::jump(std::unique_ptr<Decoder>& dec, int trackId) {
    if (!dec || !running_ || !fits(dec->format())) return false;
    std::unique_ptr<Decoder> gone;
    std::lock_guard<std::mutex> g(mu_);
    if (!order(Command::Jump, trackId, dec->format(), 0)) return false;
    cmd_.dec.swap(dec);
    gone = std::move(next_);   // seguía a la que se deja
    nextId_ = -1;
    nextIsNew_ = false;
    return true;
}

bool Engine::seek(int trackId, double seconds) {
    if (!running_) {   // antes de prepare(): se empieza desde ahí
        if (!cur_ || trackId != curId_) return false;
        startOffset_ = sourceUnits(src_, seconds);
        rewind_ = false;
        if (reach(*cur_, startOffset_)) return true;
        startOffset_ = 0;
        cur_->seek(0);
        return false;
    }
    std::unique_ptr<Decoder> gone;
    std::lock_guard<std::mutex> g(mu_);
    if (cmd_.type == Command::Jump) return false;   // un cambio de canción pendiente manda
    if (trackId != curId_ && trackId != prevId_) return false;
    const int was = aim();
    const SourceFormat& s = (trackId == curId_ ? cur_ : prev_)->format();
    if (!order(Command::Seek, trackId, s, wireFrames(s, sourceUnits(s, seconds)))) return false;
    cmd_.seconds = seconds;
    if (nextIsNew_ && trackId != was) {   // la siguiente era para el destino anterior
        gone = std::move(next_);
        nextId_ = -1;
        nextIsNew_ = false;
    }
    return true;
}

// Un salto que falla casi al final termina la canción, como siempre: ahí FFmpeg a veces no puede, y ya no quedaba qué oír (D-289).
// Uno que falla por no poder leer se corta en ese punto y se avisa. Con cualquier otro no hay audio de ahí: quien llama elige otro.
bool Engine::reach(Decoder& d, uint64_t to) const {
    if (d.seek(to) || d.cut() != Cut::None || hurry_) return true;
    const SourceFormat& s = d.format();
    return to + 2ull * (s.kind == StreamKind::Dsd ? s.sampleRate / 8 : s.sampleRate) >= s.totalFrames;
}

uint64_t Engine::sourceUnits(const SourceFormat& s, double seconds) const {
    seconds = std::max(0.0, seconds);
    if (s.kind == StreamKind::Pcm)
        return std::min<uint64_t>((uint64_t)std::llround(seconds * s.sampleRate), s.totalFrames);
    // DSD: bytes por canal, alineados a 4 (un frame de cable en nativo, dos en DoP).
    uint64_t bytes = std::min<uint64_t>((uint64_t)(seconds * s.sampleRate / 8.0 + 1e-6), s.totalFrames);
    return bytes - bytes % 4;
}

uint64_t Engine::wireFrames(const SourceFormat& s, uint64_t srcUnits) const {
    const WireFormat w = wireFor(s, dsdMode_, caps_);
    if (w.resampled || w.dsdToPcm) {
        const double seconds = s.kind == StreamKind::Pcm ? (double)srcUnits / s.sampleRate : srcUnits * 8.0 / s.sampleRate;
        return (uint64_t)std::llround(seconds * w.sampleRate);
    }
    if (s.kind == StreamKind::Pcm) return srcUnits;
    return srcUnits / (w.dop ? 2 : 4);
}

// Con mu_ tomado. Empieza un segmento de posición en el punto actual de escritura, o [delay] frames después si
// el conversor sigue entre pistas y todavía tiene dentro el final de la anterior (retardo del filtro).
void Engine::startSegment(uint64_t offset, uint64_t delay, bool seek) {
    const SourceFormat& f = cur_->format();
    Segment* last = segments_.empty() ? nullptr : &segments_.back();
    Segment& s = segments_.emplace_back();
    s.start = (ring_ ? ring_->writeCount() / wire_.channels : 0) + delay;
    s.trackId = curId_;
    s.offset = offset;
    s.total = wireFrames(f, f.totalFrames);
    s.source = f;
    s.samples = needsConversion(f) ? Samples::Headroom : cur_->readsFloat() ? Samples::Float : Samples::Wire;
    s.bits = precision(f);
    s.seek = seek;
    if (last) last->next.store(&s, std::memory_order_release);
    while (segments_.size() > 16 && &segments_.front() != heard_.load(std::memory_order_acquire)) segments_.pop_front();
}

// Puede haber tramos que un salto dejó sin escribir y que "empiezan" más adelante: manda el último que ya empezó.
const Engine::Segment* Engine::segmentAt(int64_t frame) const {
    const Segment* seg = nullptr;
    for (const Segment& s : segments_) if ((int64_t)s.start <= frame) seg = &s;
    return !seg && !segments_.empty() ? &segments_.front() : seg;
}

// Con mu_ tomado: si la siguiente pista cabe en el formato actual, se encadena (gapless).
// El segmento de posición lo abre quien llama, después de escribir la cola del conversor.
bool Engine::chainNext() {
    if (!next_ || !fits(next_->format())) return false;
    prev_ = std::move(cur_);
    prevId_ = curId_;
    cur_ = std::move(next_);
    curId_ = nextId_;
    nextId_ = -1;
    rewind_ = rewindNext_;
    rewindNext_ = false;
    return true;
}

void Engine::markFailure(Decoder& d) {
    if (d.cut() == Cut::None || segments_.empty()) return;
    segments_.back().cut = d.cut();
    segments_.back().failure = d.failure();
    segments_.back().failedAt = ring_->writeCount() / wire_.channels;
}

// Con mu_ tomado. Lo que estaba en la cola ya no va a sonar.
void Engine::flushRing() {
    flushUpTo_.store(ring_->writeCount(), std::memory_order_release);
    flushPending_.store(true, std::memory_order_release);
}

// Cumple la orden que espera, si hay. Un salto lee el archivo y sin red puede tardar mucho: se busca el punto sin mu_ y sin
// cambiar nada de lo que otros ven, y al final se aplica de una vez. Si mientras tanto llegó otra orden, o stop(), se abandona.
void Engine::handleCommand() {
    std::unique_ptr<Decoder> gone, before;   // se cierran al salir, sin el candado
    std::unique_lock<std::mutex> g(mu_);
    while (cmd_.type != Command::None) {
        Command c = std::move(cmd_);
        cmd_ = {};
        hurry_ = false;
        if (!running_) { hurry_ = true; return; }   // stop() pudo llegar justo antes
        if (c.type == Command::Jump) {
            gone = std::move(cur_);
            cur_ = std::move(c.dec);
            curId_ = c.trackId;
        } else {
            // La pista que todavía suena puede ser la anterior, si el decodificador ya pasó a la siguiente.
            const bool back = c.trackId != curId_;
            Decoder& d = back ? *prev_ : *cur_;
            const uint64_t pos = sourceUnits(d.format(), c.seconds);
            g.unlock();
            bool there = reach(d, pos);
            uint64_t at = 0;
            if (!there) {   // sigue donde se oye, y eso es lo que se informa
                g.lock();
                const int64_t now = (int64_t)(ring_->readCount() / wire_.channels);
                const Segment* s = segmentAt(now);
                if (s && s->trackId == c.trackId) at = s->offset + (uint64_t)std::max<int64_t>(0, now - (int64_t)s->start);
                g.unlock();
                d.seek(sourceUnits(d.format(), (double)at / wire_.sampleRate));
            }
            g.lock();
            if (cmd_.type != Command::None || !running_) continue;
            if (!there) { goal_.offset = at; missedSeeks_++; }
            if (back) {
                if (nextIsNew_) {
                    gone = std::move(cur_);
                } else {   // vuelve a ser la siguiente, desde el principio
                    gone = std::move(next_);
                    next_ = std::move(cur_);
                    nextId_ = curId_;
                    rewindNext_ = true;
                }
                cur_ = std::move(prev_);
                curId_ = c.trackId;
            }
        }
        before = std::move(prev_);   // lo que quedaba de la pista anterior se descarta con la cola
        prevId_ = -1;
        nextIsNew_ = false;
        rewind_ = false;
        eofWait_ = false;
        decoderTrack_ = curId_;
        setupConverter(cur_->format());   // el filtro empieza limpio en el punto nuevo
        flushRing();
        startSegment(goal_.offset, 0, c.type == Command::Seek);
        goal_.from = segments_.back().start;
    }
}

// ---------------------------------------------------------------- hilo decodificador

size_t Engine::decodeChunk(Decoder& d, std::vector<int32_t>& out, bool& eof) {
    const SourceFormat& s = d.format();
    const uint32_t ch = s.channels;
    auto& pcm = pcmBuf_;
    auto& st = stereoBuf_;
    auto& dsd = dsdBuf_;
    auto& flt = fltBuf_;
    out.clear();
    eof = false;
    size_t got = 0;
    // Se decide por la pista, no por el cable: una pista DSD puede llegar (gapless o salto) a un cable que abrió
    // una pista PCM convertida a la misma frecuencia.
    if (s.kind == StreamKind::Dsd && caps_.dsdToPcm) {
        dsd.resize(kDsdPcmChunk * ch);
        const size_t bytes = d.readDsd(dsd.data(), kDsdPcmChunk);
        if (bytes == 0) { eof = true; return 0; }
        if (conv_) conv_->pushDsd(dsd.data(), bytes, ch, out);
        return out.size() / 2;
    }
    if (s.kind == StreamKind::Pcm && d.readsFloat()) {
        flt.resize(kChunk * 2);
        got = d.readFloat(flt.data(), kChunk);
        if (got == 0) { eof = true; return 0; }
        if (ch == 1) for (size_t f = got; f-- > 0;) flt[2 * f] = flt[2 * f + 1] = flt[f];   // mono → estéreo
        if (conv_) { conv_->pushFloat(flt.data(), got, out); return out.size() / 2; }
        out.resize(got * 2);
        for (size_t i = 0; i < got * 2; ++i) out[i] = std::bit_cast<int32_t>(flt[i]);
        return got;
    }
    if (s.kind == StreamKind::Pcm) {
        pcm.resize(kChunk * ch);
        got = d.readPcm(pcm.data(), kChunk);
        analyze(d, pcm.data(), got);
    } else {
        const size_t per = wire_.dop ? 2 : 4;   // bytes DSD por canal en cada frame de cable
        dsd.resize(kChunk * per * ch);
        pcm.resize(kChunk * ch);
        size_t bytes = d.readDsd(dsd.data(), kChunk * per);
        if (bytes % per) {                       // completar el último frame con silencio DSD
            size_t pad = per - bytes % per;
            memset(dsd.data() + bytes * ch, 0x69, pad * ch);
            bytes += pad;
        }
        got = bytes / per;
        for (size_t f = 0; f < got; ++f)
            for (uint32_t c = 0; c < ch; ++c) {
                const uint8_t* b = &dsd[(f * per) * ch + c];
                uint32_t v;
                if (wire_.dop) {
                    v = ((uint32_t)b[0] << 16) | ((uint32_t)b[ch] << 8);
                } else {
                    uint8_t b0 = b[0], b1 = b[ch], b2 = b[2 * ch], b3 = b[3 * ch];
                    v = dsdMode_ == DsdMode::NativeMsbFirst
                            ? (b0 | (b1 << 8) | (b2 << 16) | ((uint32_t)b3 << 24))
                            : (b3 | (b2 << 8) | (b1 << 16) | ((uint32_t)b0 << 24));
                }
                pcm[f * ch + c] = (int32_t)v;
            }
    }
    if (got == 0) { eof = true; return 0; }
    std::vector<int32_t>& stereo = conv_ ? st : out;
    stereo.resize(got * 2);
    if (ch == 1) for (size_t f = 0; f < got; ++f) stereo[2 * f] = stereo[2 * f + 1] = pcm[f];   // mono → estéreo
    else std::copy(pcm.begin(), pcm.begin() + got * 2, stereo.begin());
    if (conv_) conv_->pushPcm(st.data(), got, out);
    return out.size() / 2;
}

bool Engine::writeOut(const std::vector<int32_t>& v) {
    const uint32_t wch = wire_.channels;
    const size_t n = v.size();
    size_t off = 0;
    while (off < n && running_) {
        const size_t room = ring_->space() / wch * wch;   // solo frames completos
        off += ring_->write(v.data() + off, std::min(n - off, room));
        if (off < n) {
            std::this_thread::sleep_for(std::chrono::milliseconds(2));
            std::lock_guard<std::mutex> g(mu_);
            if (cmd_.type != Command::None) return false;   // un seek o salto descarta lo que queda de este bloque
        }
    }
    return off >= n;
}

// Fin del archivo actual: encadena la siguiente si cabe (gapless). Si el conversor no sigue igual, primero se
// escribe lo que queda dentro de su filtro, para que la pista termine completa.
void Engine::endOfTrack() {
    bool chained, keepConv;
    Decoder* ended;
    {
        std::lock_guard<std::mutex> g(mu_);
        if (cmd_.type != Command::None) return;   // una orden nueva descarta esta pista: ni terminó ni se cortó
        keepConv = next_ && fits(next_->format()) && sameConversion(next_->format());
        ended = cur_.get();
        chained = chainNext();   // la que termina queda en prev_
        if (!chained && conv_ == nullptr) { markFailure(*ended); endState_ = kEof; return; }
    }
    if (conv_ && !keepConv) {
        std::vector<int32_t> tail;
        conv_->drain(tail);
        writeOut(tail);
    }
    std::lock_guard<std::mutex> g(mu_);
    if (cmd_.type != Command::None) return;
    markFailure(*ended);
    if (!chained) { endState_ = kEof; return; }
    if (!keepConv) setupConverter(cur_->format());
    decoderTrack_ = curId_;
    startSegment(0, keepConv && conv_ ? conv_->pending() : 0);
}

void Engine::decodeLoop() {
    const uint32_t wch = wire_.channels;
    std::vector<int32_t> out;
    out.reserve(kChunk * wch * 4);
    while (running_) {
        handleCommand();
        if (!running_) break;   // no hay que seguir desde donde quedó un salto abandonado
        if (rewind_) {
            rewind_ = false;
            cur_->seek(0);
            continue;   // si otra orden lo apuró, el decodificador quedó en cualquier parte: primero se cumple
        }
        if (endState_ != kProducing) {
            // Fin del archivo: si llega tarde una pista compatible, todavía se puede encadenar.
            {
                std::lock_guard<std::mutex> g(mu_);
                int expected = kEof;
                if (next_ && fits(next_->format()) && endState_.compare_exchange_strong(expected, kProducing)) {
                    chainNext();
                    setupConverter(cur_->format());   // el conversor ya se vació: empieza limpio
                    decoderTrack_ = curId_;
                    startSegment(0);
                }
            }
            if (endState_ != kProducing) { std::this_thread::sleep_for(std::chrono::milliseconds(3)); continue; }
        }
        // Espacio para un bloque completo (con remuestreo, el bloque de salida puede ser más grande).
        const double ratio = conv_ ? conv_->ratio() * (cur_->format().kind == StreamKind::Dsd ? (double)kDsdPcmChunk / kChunk : 1.0) : 1.0;
        const size_t need = std::min(ring_->capacity() / 2, (size_t)(kChunk * ratio + 256) * wch);
        if (ring_->space() < need) {
            std::this_thread::sleep_for(std::chrono::milliseconds(2));
            continue;
        }
        if (eofWait_) {   // ver abajo: se espera la siguiente pista sin vaciar el conversor
            bool hasNext;
            {
                std::lock_guard<std::mutex> g(mu_);
                hasNext = next_ != nullptr;
            }
            if (!hasNext && ring_->available() > (size_t)wire_.sampleRate / 5 * wch) {
                std::this_thread::sleep_for(std::chrono::milliseconds(2));
                continue;
            }
            eofWait_ = false;
            endOfTrack();
            continue;
        }
        bool eof = false;
        decodeChunk(*cur_, out, eof);
        if (eof && hurry_) {   // una orden nueva manda: que se quedara sin audio puede ser solo por no insistir
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
            continue;
        }
        if (eof) {
            // Con conversión, vaciar el filtro corta la continuidad con la pista siguiente. Si la app todavía no la
            // entregó (pistas cortas), se espera mientras queden más de 200 ms en la cola.
            if (conv_) eofWait_ = true;
            else endOfTrack();
            continue;
        }
        writeOut(out);
    }
}

// ---------------------------------------------------------------- consumidor (salida)

int32_t Engine::applyDop(int32_t v) { return (int32_t)((uint32_t)v | ((uint32_t)dopMarker_ << 24)); }

bool Engine::finished() const {
    if (!ring_) return false;
    int expected = kEof;
    if (ring_->available() == 0 && !flushPending_.load()) endState_.compare_exchange_strong(expected, kEnded);
    return endState_.load() == kEnded;
}

size_t Engine::pull(int32_t* out, size_t frames) {
    const uint32_t ch = wire_.channels;
    const bool pcm = !wire_.dop && !wire_.nativeDsd;
    if (!ring_) {
        std::fill(out, out + frames * ch, 0);
        return 0;
    }
    if (flushPending_.exchange(false, std::memory_order_acq_rel)) {
        ring_->skipTo(flushUpTo_.load(std::memory_order_acquire));
        if (pcm) rampIn_ = rampLen_;   // el audio nuevo entra con una rampa corta: sin clic
    }
    const bool wantPause = paused_.load();
    if (wantPause && pauseState_ == kPlaying) {
        pauseState_ = pcm ? kFadingOut : kPaused;
        rampOut_ = rampLen_;
    } else if (!wantPause && pauseState_ != kPlaying) {
        if (pauseState_ == kPaused) {   // D-288: no sonaba nada, así que el volumen vigente entra de golpe
            gain_ = gainGoal_ = wantedGain();
            rgSeen_ = rgVersion_.load(std::memory_order_acquire);
            rg_ = rgGoal_ = replayGain(heard_.load(std::memory_order_relaxed)->source);
            gainLeft_ = rgLeft_ = 0;
        }
        pauseState_ = kPlaying;
        // El fundido es para reanudar (D-29). La primera música tras abrir la salida pasa intacta desde su primer cuadro.
        if (pcm && framesReal_.load(std::memory_order_relaxed) > 0) rampIn_ = rampLen_;
    }
    size_t want = pauseState_ == kPaused ? 0 : pauseState_ == kFadingOut ? std::min<size_t>(frames, rampOut_) : frames;
    const uint64_t at = ring_->readCount() / ch;
    // Solo frames completos: el productor puede haber escrito un frame a medias en este instante.
    const size_t avail = ring_->available() / ch;
    const size_t got = ring_->read(out, std::min(want, avail) * ch) / ch;

    const int32_t silence = wire_.nativeDsd ? (int32_t)kDsdSilence : wire_.dop ? kDopSilence : 0;
    if (pcm) process(out, got, at);
    else {
        if (uint64_t end; got > 0) enter(at + got - 1, end);
        if (muted_.load(std::memory_order_relaxed)) std::fill(out, out + got * ch, silence);
    }
    if (pauseState_ == kFadingOut && rampOut_ == 0) pauseState_ = kPaused;
    std::fill(out + got * ch, out + frames * ch, silence);
    if (wire_.dop) {
        for (size_t f = 0; f < frames; ++f) {
            for (uint32_t c = 0; c < ch; ++c) out[f * ch + c] = applyDop(out[f * ch + c]);
            dopMarker_ = dopMarker_ == 0x05 ? 0xFA : 0x05;
        }
    }
    framesReal_ += got;
    framesSilence_ += frames - got;
    if (got < want && endState_.load() == kProducing && !flushPending_.load()) {
        if (!inUnderrun_) { underruns_++; inUnderrun_ = true; }
    } else if (got == want) {
        inUnderrun_ = false;
    }
    return got;
}

void Engine::setVolume(double gain) { volTarget_ = std::clamp(gain, 0.0, 1.0); }

// Consumidor. El segmento del frame `frame` de la cola, y dónde empieza el que le sigue.
Engine::Segment* Engine::enter(uint64_t frame, uint64_t& end) {
    Segment* const was = heard_.load(std::memory_order_relaxed);
    Segment* s = was;
    for (Segment* n = s->next.load(std::memory_order_acquire); n; n = n->next.load(std::memory_order_acquire)) if (n->start <= frame) s = n;
    end = UINT64_MAX;
    for (Segment* n = s->next.load(std::memory_order_acquire); n; n = n->next.load(std::memory_order_acquire)) if (n->start > frame) end = std::min(end, n->start);
    if (s != was) {
        if (s->seek && s->trackId == was->trackId) s->clips.store(was->clips.load(std::memory_order_relaxed), std::memory_order_relaxed);
        // La ganancia de la pista entra entera en su primera muestra: ni un cuadro con la de la vecina.
        rg_ = rgGoal_ = replayGain(s->source);
        rgLeft_ = 0;
        heard_.store(s, std::memory_order_release);
    }
    return s;
}

// Consumidor. Sin volumen, sin rampa, sin DSP y sin ReplayGain no toca nada: bit-perfect. Tampoco si a la pista le sobran
// bits en el DAC (van en cero); si le faltan, se redondea como todo lo demás, con dither (D-292).
// Si no, pasa a doble precisión, donde la música no se recorta: ReplayGain de esa pista, DSP (ecualizador, crossfeed,
// balance), volumen y fundido. Lo que pase de kMaxPeak tras ReplayGain es un archivo dañado: ahí se para, y cuenta como recorte. Al final se redondea una sola vez, con dither TPDF de ±1 LSB de la salida, y se cuenta lo que no cupo.
void Engine::process(int32_t* out, size_t frames, uint64_t at) {
    const double target = wantedGain();
    if (target != gainGoal_) {
        gainGoal_ = target;
        gainLeft_ = rampLen_;
        gainInc_ = (target - gain_) / rampLen_;
    }
    const bool dsp = wire_.sampleRate > 0 && dsp_.update(wire_.sampleRate);
    const uint32_t ch = wire_.channels;
    const uint32_t cable = cable_.load(std::memory_order_relaxed);
    const uint32_t bits = std::clamp<uint32_t>(outBits_.load(std::memory_order_relaxed), 8, 32);
    const double lsb = std::ldexp(1.0, 32 - (int)bits);
    const double maxQ = std::ldexp(1.0, (int)bits - 1) - 1, minQ = -std::ldexp(1.0, (int)bits - 1);
    // Recorte es pasar de 0 dBFS más de lo que explican el dither y el redondeo de la etiqueta de pico.
    const double limit = 1 + std::max(1e-5, 2 * lsb / 2147483648.0);
    auto uniform = [this]() {   // xorshift64*, [0, 1)
        rng_ ^= rng_ >> 12; rng_ ^= rng_ << 25; rng_ ^= rng_ >> 27;
        return (double)((rng_ * 2685821657736338717ull) >> 11) * (1.0 / 9007199254740992.0);
    };
    uint64_t end = 0;
    for (size_t done = 0; done < frames;) {
        Segment& s = *enter(at + done, end);
        if (const uint64_t ver = rgVersion_.load(std::memory_order_acquire); ver != rgSeen_) {   // cambiaron los ajustes
            rgSeen_ = ver;
            rgGoal_ = replayGain(s.source);
            rgLeft_ = framesReal_.load(std::memory_order_relaxed) > 0 ? rampLen_ : 0;
            rgInc_ = rgLeft_ ? (rgGoal_ - rg_) / rampLen_ : 0;
            if (!rgLeft_) rg_ = rgGoal_;
        }
        const bool fadeOut = pauseState_ == kFadingOut;
        // Un tramo en que nada empieza ni termina a mitad.
        size_t n = (size_t)std::min<uint64_t>({frames - done, Dsp::kBlock, end - (at + done)});
        if (fadeOut) n = std::min<size_t>(n, rampOut_); else if (rampIn_ > 0) n = std::min<size_t>(n, rampIn_);
        if (gainLeft_ > 0) n = std::min<size_t>(n, gainLeft_);
        if (rgLeft_ > 0) n = std::min<size_t>(n, rgLeft_);
        int32_t* o = out + done * ch;
        done += n;
        const bool untouched = !dsp && !fadeOut && rampIn_ == 0 && gain_ == 1.0 && gainLeft_ == 0 && rg_ == 1.0 && rgLeft_ == 0 && (cable == 0 || s.bits <= cable);
        if (untouched && s.samples == Samples::Wire) continue;
        double* d = dbuf_.data();
        switch (s.samples) {
            case Samples::Wire: for (size_t i = 0; i < n * ch; ++i) d[i] = o[i] * (1.0 / 2147483648.0); break;
            case Samples::Float: for (size_t i = 0; i < n * ch; ++i) d[i] = std::bit_cast<float>(o[i]); break;
            case Samples::Headroom: for (size_t i = 0; i < n * ch; ++i) d[i] = o[i] * (Converter::kHeadroom / 2147483648.0); break;
        }
        uint64_t clipped = 0;
        if (untouched) {   // solo hay que ponerlas a escala de cable
            for (size_t i = 0; i < n * ch; ++i) { clipped += std::fabs(d[i]) > limit; o[i] = toWire(d[i]); }
        } else {
            uint64_t over = 0;
            for (size_t f = 0; f < n; ++f) {
                if (rgLeft_ > 0) { rg_ += rgInc_; if (--rgLeft_ == 0) rg_ = rgGoal_; }
                for (uint32_t c = 0; c < ch; ++c) {
                    double& x = d[f * ch + c];
                    x *= rg_;
                    if (std::fabs(x) > kMaxPeak) { x = std::copysign(kMaxPeak, x); ++over; }
                }
            }
            if (dsp) dsp_.process(d, n, ch);
            for (size_t f = 0; f < n; ++f) {
                if (gainLeft_ > 0) { gain_ += gainInc_; if (--gainLeft_ == 0) gain_ = gainGoal_; }
                double g = gain_;
                if (fadeOut) g *= (double)rampOut_-- / rampLen_;
                else if (rampIn_ > 0) g *= (double)(rampLen_ - rampIn_--) / rampLen_;
                if (gain_ == 0) {   // volumen en 0: ceros exactos, el dither también se oiría (D-295)
                    std::fill(o + f * ch, o + (f + 1) * ch, 0);
                    continue;
                }
                for (uint32_t c = 0; c < ch; ++c) {
                    const double x = d[f * ch + c] * g;
                    clipped += std::fabs(x) > limit;
                    const double q = std::nearbyint(x * (2147483648.0 / lsb) + uniform() - uniform());
                    o[f * ch + c] = (int32_t)(std::clamp(q, minQ, maxQ) * lsb);
                }
            }
            clipped = std::max(clipped, over);   // con el volumen a tope, lo que pasó del primer límite pasa también del segundo
        }
        if (clipped) {
            clips_.fetch_add(clipped, std::memory_order_relaxed);
            s.clips.fetch_add(clipped, std::memory_order_relaxed);
        }
    }
}

void Engine::setReplayGain(int mode, double untaggedDb, bool preventClip) {
    rgUntagged_ = untaggedDb;
    rgClip_ = preventClip;
    rgMode_ = mode;
    rgVersion_.fetch_add(1);
}

// Sale solo de las etiquetas de la pista y de los ajustes. DSD nativo y DoP no se tocan.
double Engine::replayGain(const SourceFormat& s) const {
    const int mode = rgMode_.load(std::memory_order_relaxed);
    if (mode == 0 || wire_.dop || wire_.nativeDsd) return 1;
    double g = NAN, peak = 0;
    if (mode == 2 && !std::isnan(s.rgAlbumGain)) { g = s.rgAlbumGain; peak = s.rgAlbumPeak; }
    else if (!std::isnan(s.rgTrackGain)) { g = s.rgTrackGain; peak = s.rgTrackPeak; }
    else if (!std::isnan(s.rgAlbumGain)) { g = s.rgAlbumGain; peak = s.rgAlbumPeak; }
    if (std::isnan(g)) { g = rgUntagged_.load(std::memory_order_relaxed); peak = 0; }
    const double lin = std::pow(10.0, g / 20.0);
    return rgClip_.load(std::memory_order_relaxed) && peak > 0 && lin * peak > 1.0 ? 1.0 / peak : lin;
}

int Engine::readWire(uint8_t* dst, size_t maxBytes, Container c) {
    if (!ring_) return -1;
    const uint32_t ch = wire_.channels;
    const size_t bps = containerBytes(c);
    size_t frames = maxBytes / (bps * ch);
    if (frames == 0) return 0;
    if (scratch_.size() < frames * ch) scratch_.resize(frames * ch);
    size_t avail = ring_->available() / ch;
    if (avail == 0) {
        if (finished()) return -1;
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
        return 0;
    }
    frames = std::min(frames, avail);
    size_t got = pull(scratch_.data(), frames);
    return (int)convertWire(scratch_.data(), got * ch, c, dst);
}

size_t convertWire(const int32_t* src, size_t samples, Container c, uint8_t* dst) {
    uint8_t* p = dst;
    for (size_t i = 0; i < samples; ++i) {
        const int32_t v = src[i];
        switch (c) {
            case Container::S16: { int16_t s = (int16_t)(v >> 16); memcpy(p, &s, 2); p += 2; break; }
            case Container::S24Packed: { uint32_t u = (uint32_t)v >> 8; p[0] = u & 0xFF; p[1] = (u >> 8) & 0xFF; p[2] = (u >> 16) & 0xFF; p += 3; break; }
            case Container::S32: memcpy(p, &v, 4); p += 4; break;
            case Container::Float: {
                // Exacto para muestras de hasta 24 bits: float32 tiene 24 bits de mantisa.
                float f = (float)(v >> 8) / 8388608.0f;
                memcpy(p, &f, 4); p += 4; break;
            }
        }
    }
    return (size_t)(p - dst);
}

std::string Engine::statsJson(int64_t latencyFrames) const {
    const uint32_t ch = std::max(1u, wire_.channels);
    const bool ended = finished();
    // Posición audible: lo leído de la cola menos lo que la salida aún no hizo sonar.
    int trackId = decoderTrack_.load(), decoderTrack = trackId;
    double position = 0, duration = 0;
    bool hasNext = false;
    int nextId = -1;
    bool seeking = false;
    std::string interrupted, heard, conversion;
    if (ring_) {
        const Segment* cut = nullptr;
        const int64_t played = std::max<int64_t>(0, (int64_t)(ring_->readCount() / ch) - std::max<int64_t>(0, latencyFrames));
        std::lock_guard<std::mutex> g(mu_);
        const Segment* seg = segmentAt(played);
        if (seg) {
            trackId = seg->trackId;
            const uint64_t at = seg->offset + (uint64_t)std::max<int64_t>(0, played - (int64_t)seg->start);
            const double rate = std::max(1u, wire_.sampleRate);
            position = std::min<double>(at, seg->total) / rate;
            duration = (double)seg->total / rate;
            heard = signalJson(seg->source);
            heard.insert(1, "\"trackId\":" + std::to_string(seg->trackId) + ",\"clips\":" + std::to_string(seg->clips.load()) + ",");
            conversion = describe(seg->source);
        }
        for (const auto& s : segments_) if (s.cut != Cut::None && (ended || (int64_t)s.failedAt <= played)) cut = &s;
        if (cut) {
            Json c;
            c.begin().num("trackId", cut->trackId).num("at", (unsigned long long)cut->failedAt)
                .num("position", (double)(cut->offset + (cut->failedAt > cut->start ? cut->failedAt - cut->start : 0)) / std::max(1u, wire_.sampleRate))
                .str("reason", cut->cut == Cut::Read ? "read" : "short").str("error", cut->failure).end();
            interrupted = c.text();
        }
        hasNext = next_ != nullptr;
        nextId = nextId_;
        seeking = pending();
        decoderTrack = pending() ? goal_.trackId : decoderTrack_.load();
        if (goal_.from > (uint64_t)played) {   // la última orden todavía no se oye
            const double rate = std::max(1u, wire_.sampleRate);
            if (goal_.seek) trackId = goal_.trackId;
            position = std::min(goal_.offset, goal_.total) / rate;
            duration = goal_.total / rate;
            if (pending() && goal_.seek && goal_.trackId != curId_ && !nextIsNew_) {   // la que ya se lee vuelve a ser la siguiente
                hasNext = true;
                nextId = curId_;
            }
        }
    }
    Json j;
    j.begin().num("wireRate", wire_.sampleRate).num("framesReal", (unsigned long long)framesReal_.load())
        .num("framesSilence", (unsigned long long)framesSilence_.load())
        .num("underruns", (unsigned long long)underruns_.load())
        .num("buffered", (unsigned long long)(ring_ ? ring_->available() / ch : 0))
        .num("trackId", trackId).num("position", position).num("duration", duration)
        .num("decoderTrack", decoderTrack).boolean("hasNext", hasNext).num("nextId", nextId)
        .boolean("paused", paused_.load()).boolean("muted", muted_.load()).num("volume", volTarget_.load()).str("conversion", conversion)
        .boolean("seeking", seeking).num("missedSeeks", missedSeeks_.load()).boolean("eof", endState_.load() != kProducing).boolean("finished", ended)
        .num("clips", (unsigned long long)clips_.load());   // desde que se abrió la salida
    if (!heard.empty()) j.raw("heard", heard);           // la pista que se oye ahora (ver signalJson)
    const std::string an = analysisJson(trackId);
    if (!an.empty()) j.raw("analysis", an);
    if (!interrupted.empty()) j.raw("interrupted", interrupted);   // el último corte que ya se oyó (D-289)
    j.end();
    return j.text();
}

}  // namespace nimbeat
