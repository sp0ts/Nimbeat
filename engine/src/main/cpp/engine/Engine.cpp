#include "engine/Engine.h"
#include <chrono>
#include <algorithm>
#include <cstring>
#include "core/Json.h"
#include "core/Log.h"

namespace nimbeat {

namespace {
size_t nextPow2(size_t v) { size_t p = 1; while (p < v) p <<= 1; return p; }
constexpr uint32_t kDsdSilence = 0x69696969u;
}

Engine::~Engine() { stop(); }

std::string Engine::openFile(int fd) {
    stop();
    std::string err;
    dec_ = openDecoder(fd, err);
    Json j;
    j.begin();
    if (!dec_) {
        j.str("error", err).end();
        return j.text();
    }
    src_ = dec_->format();
    const bool dsd = src_.kind == StreamKind::Dsd;
    double seconds = dsd ? (double)src_.totalFrames * 8.0 / src_.sampleRate : (double)src_.totalFrames / src_.sampleRate;
    j.str("codec", src_.codec).str("kind", dsd ? "DSD" : "PCM").num("sampleRate", src_.sampleRate)
        .num("channels", src_.channels).num("bits", src_.bitsPerSample).num("seconds", seconds)
        .boolean("lossless", src_.lossless).boolean("floatSource", src_.floatSource)
        .num("bitrate", src_.bitrate);
    if (dsd) j.num("dsdMultiple", src_.sampleRate / 44100);
    j.end();
    return j.text();
}

bool Engine::prepare(DsdMode mode, std::string& error) {
    if (!dec_) { error = "No hay archivo abierto"; return false; }
    running_ = false;
    if (thread_.joinable()) thread_.join();
    if (src_.channels > 2) {
        error = "El archivo tiene " + std::to_string(src_.channels) + " canales; por ahora Nimbeat reproduce 1 o 2.";
        return false;
    }
    dsdMode_ = mode;
    wire_ = {};
    wire_.channels = 2;   // el mono se duplica a los dos canales
    if (src_.kind == StreamKind::Pcm) {
        wire_.sampleRate = src_.sampleRate;
        wire_.validBits = src_.bitsPerSample;
    } else if (mode == DsdMode::DoP) {
        wire_.sampleRate = src_.sampleRate / 16;   // 16 bits DSD por muestra de 24 bit
        wire_.validBits = 24;
        wire_.dop = true;
        wire_.dsdRate = src_.sampleRate;
    } else {
        wire_.sampleRate = src_.sampleRate / 32;   // 32 bits DSD por palabra
        wire_.validBits = 32;
        wire_.nativeDsd = true;
        wire_.dsdRate = src_.sampleRate;
    }
    ring_ = std::make_unique<RingBuffer<int32_t>>(nextPow2(std::max<size_t>(1 << 17, wire_.sampleRate * wire_.channels)));
    eof_ = false;
    framesReal_ = framesSilence_ = underruns_ = 0;
    inUnderrun_ = false;
    dopMarker_ = 0x05;
    running_ = true;
    thread_ = std::thread(&Engine::decodeLoop, this);
    // Pre-carga de ~250 ms para que la salida no arranque en vacío.
    const size_t target = wire_.sampleRate * wire_.channels / 4;
    for (int i = 0; i < 200 && ring_->available() < target && !eof_; ++i)
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    return true;
}

void Engine::stop() {
    running_ = false;
    if (thread_.joinable()) thread_.join();
}

void Engine::decodeLoop() {
    const uint32_t ch = src_.channels;   // canales del archivo (1 o 2)
    const uint32_t wch = wire_.channels; // canales del cable (2)
    const size_t chunk = 2048;
    std::vector<int32_t> pcm(chunk * ch);
    std::vector<int32_t> out(chunk * wch);
    std::vector<uint8_t> dsd(chunk * 4 * ch);
    while (running_) {
        if (ring_->space() < out.size()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(2));
            continue;
        }
        size_t frames = 0;
        if (src_.kind == StreamKind::Pcm) {
            frames = dec_->readPcm(pcm.data(), chunk);
        } else {
            const size_t per = wire_.dop ? 2 : 4;   // bytes DSD por canal en cada frame de cable
            size_t got = dec_->readDsd(dsd.data(), chunk * per);
            if (got % per) {                         // completar el último frame con silencio DSD
                size_t pad = per - got % per;
                memset(dsd.data() + got * ch, 0x69, pad * ch);
                got += pad;
            }
            frames = got / per;
            for (size_t f = 0; f < frames; ++f)
                for (uint32_t c = 0; c < ch; ++c) {
                    const uint8_t* b = &dsd[(f * per) * ch + c];
                    uint32_t v;
                    if (wire_.dop) {
                        v = ((uint32_t)b[0] << 16) | ((uint32_t)b[ch] << 8);  // el marcador lo pone el consumidor
                    } else {
                        uint8_t b0 = b[0], b1 = b[ch], b2 = b[2 * ch], b3 = b[3 * ch];
                        v = dsdMode_ == DsdMode::NativeMsbFirst
                                ? (b0 | (b1 << 8) | (b2 << 16) | ((uint32_t)b3 << 24))
                                : (b3 | (b2 << 8) | (b1 << 16) | ((uint32_t)b0 << 24));
                    }
                    pcm[f * ch + c] = (int32_t)v;
                }
        }
        if (frames == 0) { eof_ = true; break; }
        const int32_t* src = pcm.data();
        if (ch != wch) {   // mono → estéreo
            for (size_t f = 0; f < frames; ++f) out[2 * f] = out[2 * f + 1] = pcm[f];
            src = out.data();
        }
        size_t n = frames * wch, off = 0;
        while (off < n && running_) {
            off += ring_->write(src + off, n - off);
            if (off < n) std::this_thread::sleep_for(std::chrono::milliseconds(2));
        }
    }
}

int32_t Engine::applyDop(int32_t v) { return (int32_t)((uint32_t)v | ((uint32_t)dopMarker_ << 24)); }

size_t Engine::pull(int32_t* out, size_t frames) {
    const uint32_t ch = wire_.channels;
    // Solo frames completos: el productor puede haber escrito un frame a medias en este instante.
    const size_t avail = ring_ ? ring_->available() / ch : 0;
    size_t got = ring_ ? ring_->read(out, std::min(frames, avail) * ch) / ch : 0;
    for (size_t f = got; f < frames; ++f)
        for (uint32_t c = 0; c < ch; ++c)
            out[f * ch + c] = wire_.nativeDsd ? (int32_t)kDsdSilence : wire_.dop ? (int32_t)0x00696900 : 0;
    if (wire_.dop) {
        for (size_t f = 0; f < frames; ++f) {
            for (uint32_t c = 0; c < ch; ++c) out[f * ch + c] = applyDop(out[f * ch + c]);
            dopMarker_ = dopMarker_ == 0x05 ? 0xFA : 0x05;
        }
    }
    framesReal_ += got;
    framesSilence_ += frames - got;
    if (got < frames && !eof_) {
        if (!inUnderrun_) { underruns_++; inUnderrun_ = true; }
    } else if (got == frames) {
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
        if (eof_) return -1;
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

std::string Engine::statsJson() const {
    Json j;
    j.begin().num("wireRate", wire_.sampleRate).num("framesReal", (unsigned long long)framesReal_.load())
        .num("framesSilence", (unsigned long long)framesSilence_.load())
        .num("underruns", (unsigned long long)underruns_.load())
        .num("buffered", (unsigned long long)(ring_ ? ring_->available() / std::max(1u, wire_.channels) : 0))
        .boolean("eof", eof_.load()).boolean("finished", finished());
    j.end();
    return j.text();
}

}  // namespace nimbeat
