// Lectores DSF y DSDIFF (DFF) propios: entregan los bits DSD intactos, sin convertir a PCM.
#include <algorithm>
#include <cstring>
#include <vector>
#include "decoder/Decoder.h"

namespace nimbeat {

namespace {

uint32_t le32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((uint32_t)p[3] << 24); }
uint64_t le64(const uint8_t* p) { return le32(p) | ((uint64_t)le32(p + 4) << 32); }
uint32_t be32(const uint8_t* p) { return ((uint32_t)p[0] << 24) | (p[1] << 16) | (p[2] << 8) | p[3]; }
uint64_t be64(const uint8_t* p) { return ((uint64_t)be32(p) << 32) | be32(p + 4); }
uint16_t be16(const uint8_t* p) { return (uint16_t)((p[0] << 8) | p[1]); }

constexpr uint64_t kMostAudio = 1ull << 40;   // bytes por canal: más es una cabecera dañada, y las cuentas se desbordarían

uint8_t reverseBits(uint8_t b) {
    b = (uint8_t)((b & 0xF0) >> 4 | (b & 0x0F) << 4);
    b = (uint8_t)((b & 0xCC) >> 2 | (b & 0x33) << 2);
    b = (uint8_t)((b & 0xAA) >> 1 | (b & 0x55) << 1);
    return b;
}

// DSF (Sony): datos en bloques por canal de blockSize bytes; bitsPerSample=1 indica bits en orden LSB primero.
class DsfDecoder : public Decoder {
public:
    DsfDecoder(std::unique_ptr<FileSource> src, SourceFormat fmt, int64_t dataStart, uint32_t blockSize, bool lsbFirst)
        : src_(std::move(src)), fmt_(std::move(fmt)), dataStart_(dataStart), block_(blockSize), lsb_(lsbFirst),
          group_(blockSize * fmt_.channels) {
        src_->seek(dataStart_, 0);
        src_->insist(kPatience, true);
    }
    const SourceFormat& format() const override { return fmt_; }
    size_t readDsd(uint8_t* out, size_t frames) override {
        const uint32_t ch = fmt_.channels;
        size_t done = 0;
        while (done < frames && delivered_ < fmt_.totalFrames) {
            if (pos_ >= block_ || !loaded_) {
                if (!load()) break;
                pos_ = 0;
            }
            size_t n = std::min<size_t>({frames - done, block_ - pos_, (size_t)(fmt_.totalFrames - delivered_)});
            for (size_t i = 0; i < n; ++i)
                for (uint32_t c = 0; c < ch; ++c) {
                    uint8_t b = group_[c * block_ + pos_ + i];
                    out[(done + i) * ch + c] = lsb_ ? reverseBits(b) : b;
                }
            pos_ += n;
            done += n;
            delivered_ += n;
        }
        return done;
    }
    bool seek(uint64_t pos) override {
        cutHere(Cut::None, "");
        if (pos >= fmt_.totalFrames) { delivered_ = fmt_.totalFrames; return true; }
        const uint64_t group = pos / block_;
        if (!src_->seek(dataStart_ + (int64_t)(group * group_.size()), 0)) { delivered_ = fmt_.totalFrames; return false; }   // el archivo no llega
        delivered_ = pos;
        loaded_ = false;
        pos_ = block_;   // fuerza la lectura del grupo en readDsd
        if (pos % block_ && load()) pos_ = pos % block_;
        return true;
    }
private:
    static constexpr int kPatience = 9;   // antes, cada grupo que no llegaba era silencio y la canción seguía: aquí se espera más que en PCM

    // Lee el grupo siguiente. El último puede venir incompleto en archivos mal cerrados: lo que falta se rellena con
    // silencio DSD. Si falta antes, o la lectura falla, no hay más audio y cut() dice por qué.
    bool load() {
        if (cut() != Cut::None) return false;
        const size_t got = src_->read(group_.data(), group_.size());
        if (src_->error()) cutHere(Cut::Read, readFailure(src_->error()));
        else if (got < group_.size() && delivered_ + block_ < fmt_.totalFrames)
            cutHere(Cut::Short, incomplete(delivered_ * 8.0 / fmt_.sampleRate, fmt_.totalFrames * 8.0 / fmt_.sampleRate));
        if (cut() != Cut::None) return false;
        std::fill(group_.begin() + (long)got, group_.end(), 0x69);
        return loaded_ = true;
    }

    std::unique_ptr<FileSource> src_;
    SourceFormat fmt_;
    int64_t dataStart_;
    uint32_t block_;
    bool lsb_;
    std::vector<uint8_t> group_;
    size_t pos_ = 0;
    bool loaded_ = false;
    uint64_t delivered_ = 0;
};

// DSDIFF (Philips): datos ya entrelazados byte a byte, MSB primero.
class DffDecoder : public Decoder {
public:
    DffDecoder(std::unique_ptr<FileSource> src, SourceFormat fmt, int64_t dataStart)
        : src_(std::move(src)), fmt_(std::move(fmt)), dataStart_(dataStart) {
        src_->seek(dataStart, 0);
        src_->insist(kInsist, true);
    }
    bool seek(uint64_t pos) override {
        cutHere(Cut::None, "");
        pos = std::min<uint64_t>(pos, fmt_.totalFrames);
        if (!src_->seek(dataStart_ + (int64_t)(pos * fmt_.channels), 0)) { delivered_ = fmt_.totalFrames; return false; }   // el archivo no llega
        delivered_ = pos;
        return true;
    }
    const SourceFormat& format() const override { return fmt_; }
    size_t readDsd(uint8_t* out, size_t frames) override {
        if (cut() != Cut::None) return 0;
        size_t n = std::min<uint64_t>(frames, fmt_.totalFrames - delivered_);
        size_t got = src_->read(out, n * fmt_.channels) / fmt_.channels;
        delivered_ += got;
        if (got < n) {
            // Unos milisegundos de menos en el final pasan; más es un archivo cortado.
            if (src_->error()) cutHere(Cut::Read, readFailure(src_->error()));
            else if (delivered_ + kTail < fmt_.totalFrames)
                cutHere(Cut::Short, incomplete(delivered_ * 8.0 / fmt_.sampleRate, fmt_.totalFrames * 8.0 / fmt_.sampleRate));
        }
        return got;
    }
private:
    static constexpr uint64_t kTail = 4096;   // bytes por canal: 12 ms en DSD64, como un bloque de DSF
    std::unique_ptr<FileSource> src_;
    SourceFormat fmt_;
    int64_t dataStart_;
    uint64_t delivered_ = 0;
};

}  // namespace

std::unique_ptr<Decoder> openDsf(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry) {
    auto src = std::make_unique<FileSource>(std::move(bytes), hurry);
    uint8_t h[28], f[52];
    if (src->read(h, 28) != 28 || memcmp(h, "DSD ", 4) != 0) return nullptr;
    if (src->read(f, 52) != 52 || memcmp(f, "fmt ", 4) != 0) { error = "DSF sin bloque fmt"; return nullptr; }
    uint32_t formatId = le32(f + 16), channels = le32(f + 24), rate = le32(f + 28), bits = le32(f + 32);
    uint64_t samples = le64(f + 36);
    uint32_t block = le32(f + 44);
    constexpr uint32_t kMaxBlock = 1 << 20;   // el formato dice 4096: uno mayor es una cabecera dañada, y se reservaría esa memoria
    if (formatId != 0) { error = "DSF con formato no DSD raw"; return nullptr; }
    if (channels == 0 || channels > 8 || block == 0 || block > kMaxBlock || rate == 0 || (bits != 1 && bits != 8)) { error = "DSF con cabecera inválida"; return nullptr; }
    const int64_t fmtEnd = 28 + (int64_t)std::min<uint64_t>(le64(f + 4), (uint64_t)src->size());
    src->seek(fmtEnd, 0);
    uint8_t d[12];
    if (src->read(d, 12) != 12 || memcmp(d, "data", 4) != 0) { error = "DSF sin bloque data"; return nullptr; }
    SourceFormat fmt;
    fmt.kind = StreamKind::Dsd;
    fmt.sampleRate = rate;
    fmt.channels = channels;
    fmt.bitsPerSample = 1;
    fmt.totalFrames = std::min(samples / 8, kMostAudio);
    fmt.codec = "DSF";
    return std::make_unique<DsfDecoder>(std::move(src), fmt, fmtEnd + 12, block, bits == 1);
}

std::unique_ptr<Decoder> openDff(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry) {
    auto src = std::make_unique<FileSource>(std::move(bytes), hurry);
    uint8_t h[16];
    if (src->read(h, 16) != 16 || memcmp(h, "FRM8", 4) != 0 || memcmp(h + 12, "DSD ", 4) != 0) return nullptr;
    SourceFormat fmt;
    fmt.kind = StreamKind::Dsd;
    fmt.bitsPerSample = 1;
    fmt.codec = "DFF";
    const int64_t end = (int64_t)std::min<uint64_t>(be64(h + 4), (uint64_t)src->size() - 12) + 12;
    bool compressed = false;
    // Al final de una parte. Un tamaño que se sale del archivo es mentira: se sigue buscando desde donde se iba, nunca hacia atrás.
    auto skip = [&](int64_t from, uint64_t size) { if (size <= (uint64_t)src->size()) src->seek(from + (int64_t)size + (int64_t)(size & 1), 0); };
    while (src->tell() + 12 <= end) {
        uint8_t c[12];
        if (src->read(c, 12) != 12) break;
        uint64_t size = be64(c + 4);
        int64_t start = src->tell();
        if (memcmp(c, "PROP", 4) == 0) {
            uint8_t t[4];
            src->read(t, 4);
            const int64_t last = start + (int64_t)std::min<uint64_t>(size, (uint64_t)(src->size() - start));
            while (src->tell() + 12 <= last) {
                uint8_t s[12];
                if (src->read(s, 12) != 12) break;
                uint64_t ss = be64(s + 4);
                int64_t sstart = src->tell();
                uint8_t v[6] = {};
                if (memcmp(s, "FS  ", 4) == 0 && src->read(v, 4) == 4) fmt.sampleRate = be32(v);
                else if (memcmp(s, "CHNL", 4) == 0 && src->read(v, 2) == 2) fmt.channels = be16(v);
                else if (memcmp(s, "CMPR", 4) == 0 && src->read(v, 4) == 4) compressed = memcmp(v, "DSD ", 4) != 0;
                skip(sstart, ss);
            }
        } else if (memcmp(c, "DSD ", 4) == 0) {
            if (compressed) { error = "DFF comprimido (DST): no se admite en la fase 0"; return nullptr; }
            if (fmt.channels == 0 || fmt.sampleRate == 0) { error = "DFF sin propiedades"; return nullptr; }
            fmt.totalFrames = std::min(size / fmt.channels, kMostAudio);
            return std::make_unique<DffDecoder>(std::move(src), fmt, start);
        } else if (memcmp(c, "DST ", 4) == 0) {
            error = "DFF comprimido (DST): no se admite en la fase 0";
            return nullptr;
        }
        skip(start, size);
    }
    error = "DFF sin bloque de audio";
    return nullptr;
}

}  // namespace nimbeat
