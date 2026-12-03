#include "engine/Engine.h"
#include <chrono>
#include <algorithm>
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
}

WireFormat wireFor(const SourceFormat& s, DsdMode mode) {
    WireFormat w;
    w.channels = 2;   // el mono se duplica a los dos canales
    if (s.kind == StreamKind::Pcm) {
        w.sampleRate = s.sampleRate;
        w.validBits = s.bitsPerSample;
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
    j.end();
    return j.text();
}

std::string Engine::openFile(int fd, int trackId) {
    stop();
    std::string err;
    cur_ = openDecoder(fd, err);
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
    if (!cur_) {
        Json j;
        j.begin().str("error", err).end();
        return j.text();
    }
    curId_ = trackId;
    decoderTrack_ = trackId;
    prevTrack_ = -1;
    startOffset_ = 0;
    src_ = cur_->format();
    return formatJson(src_);
}

bool Engine::prepare(DsdMode mode, std::string& error) {
    if (!cur_) { error = "No hay archivo abierto"; return false; }
    stop();
    if (src_.channels > 2) {
        error = "El archivo tiene " + std::to_string(src_.channels) + " canales; por ahora Nimbeat reproduce 1 o 2.";
        return false;
    }
    dsdMode_ = mode;
    wire_ = wireFor(src_, mode);
    ring_ = std::make_unique<RingBuffer<int32_t>>(nextPow2(std::max<size_t>(1 << 17, wire_.sampleRate * wire_.channels)));
    endState_ = kProducing;
    flushPending_ = false;
    framesReal_ = framesSilence_ = underruns_ = 0;
    inUnderrun_ = false;
    dopMarker_ = 0x05;
    pauseState_ = paused_ ? kPaused : kPlaying;
    rampLen_ = std::max<uint32_t>(1, wire_.sampleRate / 100);   // 10 ms
    rampIn_ = rampOut_ = 0;
    {
        std::lock_guard<std::mutex> g(mu_);
        segments_.clear();
        startSegment(wireFrames(src_, startOffset_));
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
    if (thread_.joinable()) thread_.join();
}

// ---------------------------------------------------------------- cola de pistas

bool Engine::fits(const SourceFormat& s) const {
    if (s.channels == 0 || s.channels > 2) return false;
    const WireFormat w = wireFor(s, dsdMode_);
    return w.sampleRate == wire_.sampleRate && w.dop == wire_.dop && w.nativeDsd == wire_.nativeDsd &&
           w.dsdRate == wire_.dsdRate && w.validBits <= wire_.validBits;
}

std::string Engine::setNext(std::unique_ptr<Decoder> dec, int trackId) {
    if (!dec) return "{\"error\":\"sin decodificador\"}";
    const SourceFormat s = dec->format();
    const bool gapless = ring_ && fits(s);
    {
        std::lock_guard<std::mutex> g(mu_);
        next_ = std::move(dec);
        nextId_ = trackId;
    }
    std::string j = formatJson(s);
    j.insert(j.size() - 1, std::string(",\"gapless\":") + (gapless ? "true" : "false"));
    return j;
}

void Engine::clearNext() {
    std::lock_guard<std::mutex> g(mu_);
    next_.reset();
    nextId_ = -1;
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
        cmd_ = {};
    }
    if (!n) return "{\"error\":\"No hay pista siguiente\"}";
    cur_ = std::move(n);
    curId_ = id;
    decoderTrack_ = id;
    prev_.reset();
    prevId_ = -1;
    prevTrack_ = -1;
    startOffset_ = 0;
    src_ = cur_->format();
    return formatJson(src_);
}

bool Engine::jump(std::unique_ptr<Decoder>& dec, int trackId) {
    if (!dec || !running_ || endState_ == kEnded || !fits(dec->format())) return false;
    std::lock_guard<std::mutex> g(mu_);
    cmd_.type = Command::Jump;
    cmd_.trackId = trackId;
    cmd_.dec = std::move(dec);
    return true;
}

bool Engine::seek(int trackId, double seconds) {
    if (!running_) {   // antes de prepare(): se empieza desde ahí
        if (!cur_ || trackId != curId_) return false;
        startOffset_ = sourceUnits(src_, seconds);
        return cur_->seek(startOffset_);
    }
    if (endState_ == kEnded) return false;
    if (trackId != decoderTrack_.load() && trackId != prevTrack_.load()) return false;
    std::lock_guard<std::mutex> g(mu_);
    if (cmd_.type == Command::Jump) return false;   // un salto pendiente manda
    cmd_.type = Command::Seek;
    cmd_.trackId = trackId;
    cmd_.dec.reset();
    cmd_.seconds = seconds;   // se pasa a unidades del archivo en el hilo, con el formato de esa pista
    return true;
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
    if (s.kind == StreamKind::Pcm) return srcUnits;
    return srcUnits / (wireFor(s, dsdMode_).dop ? 2 : 4);
}

// Con mu_ tomado. Empieza un segmento de posición en el punto actual de escritura.
void Engine::startSegment(uint64_t offset) {
    const uint64_t start = ring_ ? ring_->writeCount() / wire_.channels : 0;
    const SourceFormat& s = cur_->format();
    segments_.push_back({start, curId_, offset, wireFrames(s, s.totalFrames)});
    if (segments_.size() > 16) segments_.erase(segments_.begin());
}

// Con mu_ tomado: si la siguiente pista cabe en el formato actual, se encadena (gapless).
bool Engine::chainNext() {
    if (!next_ || !fits(next_->format())) return false;
    prev_ = std::move(cur_);
    prevId_ = curId_;
    cur_ = std::move(next_);
    curId_ = nextId_;
    nextId_ = -1;
    prevTrack_ = prevId_;
    decoderTrack_ = curId_;
    startSegment(0);
    return true;
}

void Engine::flushRing() {
    flushUpTo_.store(ring_->writeCount(), std::memory_order_release);
    flushPending_.store(true, std::memory_order_release);
}

void Engine::handleCommand() {
    std::lock_guard<std::mutex> g(mu_);
    if (cmd_.type == Command::None) return;
    Command c = std::move(cmd_);
    cmd_ = {};
    if (c.type == Command::Jump) {
        cur_ = std::move(c.dec);
        curId_ = c.trackId;
        prev_.reset();
        prevId_ = -1;
        next_.reset();
        nextId_ = -1;
        prevTrack_ = -1;
        decoderTrack_ = curId_;
        flushRing();
        startSegment(0);
    } else {
        if (c.trackId != curId_) {
            // Seek en la pista que todavía suena aunque el decodificador ya pasó a la siguiente.
            if (!prev_ || c.trackId != prevId_) return;
            next_ = std::move(cur_);
            nextId_ = curId_;
            next_->seek(0);
            cur_ = std::move(prev_);
            curId_ = prevId_;
            prevId_ = -1;
            prevTrack_ = -1;
            decoderTrack_ = curId_;
        }
        prev_.reset();   // lo que quedaba de la pista anterior se descarta con la cola
        prevId_ = -1;
        prevTrack_ = -1;
        const SourceFormat& s = cur_->format();
        const uint64_t pos = sourceUnits(s, c.seconds);
        cur_->seek(pos);
        flushRing();
        startSegment(wireFrames(s, pos));
    }
    int expected = kEof;
    endState_.compare_exchange_strong(expected, kProducing);
}

// ---------------------------------------------------------------- hilo decodificador

size_t Engine::decodeChunk(Decoder& d, int32_t* out, size_t frames) {
    const SourceFormat& s = d.format();
    const uint32_t ch = s.channels;
    thread_local std::vector<int32_t> pcm;
    thread_local std::vector<uint8_t> dsd;
    size_t got = 0;
    if (s.kind == StreamKind::Pcm) {
        pcm.resize(frames * ch);
        got = d.readPcm(pcm.data(), frames);
    } else {
        const size_t per = wire_.dop ? 2 : 4;   // bytes DSD por canal en cada frame de cable
        dsd.resize(frames * per * ch);
        pcm.resize(frames * ch);
        size_t bytes = d.readDsd(dsd.data(), frames * per);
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
    if (ch == 1) for (size_t f = 0; f < got; ++f) out[2 * f] = out[2 * f + 1] = pcm[f];   // mono → estéreo
    else std::copy(pcm.begin(), pcm.begin() + got * 2, out);
    return got;
}

void Engine::decodeLoop() {
    const uint32_t wch = wire_.channels;
    std::vector<int32_t> out(kChunk * wch);
    while (running_) {
        handleCommand();
        if (endState_ != kProducing) {
            // Fin del archivo: si llega tarde una pista compatible, todavía se puede encadenar.
            {
                std::lock_guard<std::mutex> g(mu_);
                int expected = kEof;
                if (next_ && fits(next_->format()) && endState_.compare_exchange_strong(expected, kProducing)) chainNext();
            }
            if (endState_ != kProducing) { std::this_thread::sleep_for(std::chrono::milliseconds(3)); continue; }
        }
        if (ring_->space() < out.size()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(2));
            continue;
        }
        const size_t frames = decodeChunk(*cur_, out.data(), kChunk);
        if (frames == 0) {
            std::lock_guard<std::mutex> g(mu_);
            if (!chainNext()) endState_ = kEof;
            continue;
        }
        const size_t n = frames * wch;
        size_t off = 0;
        while (off < n && running_) {
            const size_t room = ring_->space() / wch * wch;   // solo frames completos
            off += ring_->write(out.data() + off, std::min(n - off, room));
            if (off < n) {
                std::this_thread::sleep_for(std::chrono::milliseconds(2));
                std::lock_guard<std::mutex> g(mu_);
                if (cmd_.type != Command::None) break;   // un seek o salto descarta lo que queda de este bloque
            }
        }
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
        pauseState_ = kPlaying;
        if (pcm) rampIn_ = rampLen_;
    }
    size_t want = pauseState_ == kPaused ? 0 : pauseState_ == kFadingOut ? std::min<size_t>(frames, rampOut_) : frames;
    // Solo frames completos: el productor puede haber escrito un frame a medias en este instante.
    const size_t avail = ring_->available() / ch;
    const size_t got = ring_->read(out, std::min(want, avail) * ch) / ch;

    if (pauseState_ == kFadingOut) {
        for (size_t f = 0; f < got; ++f) {
            const double g = (double)(rampOut_ - f) / rampLen_;
            for (uint32_t c = 0; c < ch; ++c) out[f * ch + c] = (int32_t)std::lrint(out[f * ch + c] * g);
        }
        rampOut_ -= (uint32_t)got;
        if (rampOut_ == 0) pauseState_ = kPaused;
    } else if (rampIn_ > 0) {
        const size_t n = std::min<size_t>(got, rampIn_);
        for (size_t f = 0; f < n; ++f) {
            const double g = (double)(rampLen_ - rampIn_ + f) / rampLen_;
            for (uint32_t c = 0; c < ch; ++c) out[f * ch + c] = (int32_t)std::lrint(out[f * ch + c] * g);
        }
        rampIn_ -= (uint32_t)n;
    }
    const int32_t silence = wire_.nativeDsd ? (int32_t)kDsdSilence : wire_.dop ? kDopSilence : 0;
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
    int trackId = decoderTrack_.load();
    double position = 0, duration = 0;
    bool hasNext = false;
    int nextId = -1;
    if (ring_) {
        const int64_t played = std::max<int64_t>(0, (int64_t)(ring_->readCount() / ch) - std::max<int64_t>(0, latencyFrames));
        std::lock_guard<std::mutex> g(mu_);
        const Segment* seg = nullptr;
        for (const auto& s : segments_) if ((int64_t)s.start <= played) seg = &s;
        if (!seg && !segments_.empty()) seg = &segments_.front();
        if (seg) {
            trackId = seg->trackId;
            const uint64_t at = seg->offset + (uint64_t)std::max<int64_t>(0, played - (int64_t)seg->start);
            const double rate = std::max(1u, wire_.sampleRate);
            position = std::min<double>(at, seg->total) / rate;
            duration = (double)seg->total / rate;
        }
        hasNext = next_ != nullptr;
        nextId = nextId_;
    }
    Json j;
    j.begin().num("wireRate", wire_.sampleRate).num("framesReal", (unsigned long long)framesReal_.load())
        .num("framesSilence", (unsigned long long)framesSilence_.load())
        .num("underruns", (unsigned long long)underruns_.load())
        .num("buffered", (unsigned long long)(ring_ ? ring_->available() / ch : 0))
        .num("trackId", trackId).num("position", position).num("duration", duration)
        .num("decoderTrack", decoderTrack_.load()).boolean("hasNext", hasNext).num("nextId", nextId)
        .boolean("paused", paused_.load())
        .boolean("eof", endState_.load() != kProducing).boolean("finished", ended);
    j.end();
    return j.text();
}

}  // namespace nimbeat
