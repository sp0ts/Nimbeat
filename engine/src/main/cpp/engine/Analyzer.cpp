#include "engine/Analyzer.h"

#include <algorithm>
#include <cmath>
#include <complex>

#include "core/Json.h"
#include "decoder/Decoder.h"

namespace nimbeat {

namespace {

constexpr uint64_t kMqaMask = 0xFFFFFFFFFull;     // 36 bits
constexpr uint64_t kMqaSync = 0xBE0498C88ull;     // firma de sincronía de MQA
constexpr double kBand = 500.0;                   // ancho de banda (Hz) para buscar el corte
constexpr double kSilence = 1e-4;                 // RMS por debajo de -80 dBFS: no cuenta

// FFT compleja radix 2, en el lugar.
void fft(std::vector<std::complex<double>>& a) {
    const size_t n = a.size();
    for (size_t i = 1, j = 0; i < n; ++i) {
        size_t bit = n >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) std::swap(a[i], a[j]);
    }
    for (size_t len = 2; len <= n; len <<= 1) {
        const double ang = -2 * M_PI / (double)len;
        const std::complex<double> wl(std::cos(ang), std::sin(ang));
        for (size_t i = 0; i < n; i += len) {
            std::complex<double> w(1);
            for (size_t k = 0; k < len / 2; ++k) {
                const std::complex<double> u = a[i + k], v = a[i + k + len / 2] * w;
                a[i + k] = u + v;
                a[i + k + len / 2] = u - v;
                w *= wl;
            }
        }
    }
}

}  // namespace

Analyzer::Analyzer(const SourceFormat& s) : fmt_(s), ch_(std::max<uint32_t>(1, s.channels)) {
    enabled_ = s.kind == StreamKind::Pcm && s.lossless && !s.floatSource && s.sampleRate >= 32000 && s.channels >= 1;
    limit_ = (uint64_t)s.sampleRate * 30;
    buf_.reserve(kFft);
    power_.assign(kFft / 2 + 1, 0.0);
    if (!enabled_) { done_ = true; verdict_ = "skipped"; }
}

Analyzer::Analyzer(const SourceFormat& s, double seconds, bool mqaOnly) : Analyzer(s) {
    mqaOnly_ = mqaOnly;
    if (mqaOnly) {
        // MQA solo existe en PCM entero estéreo; el espectro no hace falta.
        enabled_ = s.kind == StreamKind::Pcm && !s.floatSource && s.channels >= 2;
        done_ = !enabled_;
        if (!enabled_) verdict_ = "skipped";
    }
    limit_ = (uint64_t)(s.sampleRate * seconds);
}

void Analyzer::feed(const int32_t* pcm, size_t frames) {
    if (done_) return;
    const bool stereo = ch_ >= 2;
    for (size_t f = 0; f < frames; ++f) {
        const int32_t l = pcm[f * ch_];
        const int32_t r = stereo ? pcm[f * ch_ + 1] : l;
        orBits_ |= (uint32_t)l | (uint32_t)r;
        if (stereo) {
            const uint32_t diff = ((uint32_t)(l ^ r)) >> 8;   // los 24 bits de arriba, justificados a la derecha
            if (tailPos_ >= 0) {
                tail_ = (tail_ << 1) | ((diff >> tailPos_) & 1u);
                if (++tailN_ == 34) mqaTail();
            }
            for (int p = 0; p < 24; ++p) {
                mqaReg_[p] = ((mqaReg_[p] << 1) | ((diff >> p) & 1u)) & kMqaMask;
                if (mqaReg_[p] == kMqaSync) {
                    ++mqaHits_[p];
                    if (tailPos_ < 0 && mqaRate_ == 0) { tailPos_ = p; tailN_ = 0; tail_ = 0; }
                }
            }
            // Solo MQA: con dos firmas en la misma posición y la cola leída ya no hace falta seguir.
            if (mqaOnly_ && tailPos_ < 0 && mqaRate_ != 0) {
                for (int p = 0; p < 24; ++p) if (mqaHits_[p] >= 2) { finish(); return; }
            }
        }
        buf_.push_back(((double)l + (double)r) / 4294967296.0);   // (l + r) / 2, a ±1
        if (buf_.size() == (size_t)kFft) window();
        if (done_) return;
    }
    fed_ += frames;
    // Una pista casi toda en silencio no se analiza para siempre: como máximo 10 minutos de audio recibido.
    if (fed_ >= (uint64_t)fmt_.sampleRate * 600) finish();
}

// Los 34 bits que siguen a la firma (el bit m, contado desde el frame que la completa, queda en tail_ >> (34 - m)).
// Bits 3 a 6: la frecuencia original. El de más abajo elige la base (0: 44,1 kHz; 1: 48 kHz) y los otros tres, leídos
// al revés, el exponente del múltiplo. Bits 29 a 33: el origen ("provenance"); más de 8 es MQA Studio.
void Analyzer::mqaTail() {
    auto bit = [&](int m) { return (unsigned)((tail_ >> (34 - m)) & 1u); };
    unsigned c = 0, prov = 0;
    for (int m = 3; m <= 6; ++m) c |= bit(m) << (6 - m);
    for (int m = 29; m <= 33; ++m) prov |= bit(m) << (33 - m);
    const uint32_t base = (c & 1u) ? 48000 : 44100;
    const unsigned exp = ((c >> 3) & 1u) | (((c >> 2) & 1u) << 1) | (((c >> 1) & 1u) << 2);
    if (exp <= 3) mqaRate_ = base << exp;   // hasta 8× (352,8 / 384 kHz); más sería DSD, que no se informa
    mqaStudio_ = prov > 8;
    tailPos_ = -1;
}

void Analyzer::window() {
    double sum = 0;
    for (double v : buf_) sum += v * v;
    const double rms = std::sqrt(sum / (double)buf_.size());
    if (rms >= kSilence && mqaOnly_) {
        seen_ += kFft;
    } else if (rms >= kSilence) {
        std::vector<std::complex<double>> a(kFft);
        for (int i = 0; i < kFft; ++i) {
            const double w = 0.5 - 0.5 * std::cos(2 * M_PI * i / (kFft - 1));
            a[i] = buf_[i] * w;
        }
        fft(a);
        for (size_t k = 0; k < power_.size(); ++k) power_[k] += std::norm(a[k]);
        ++windows_;
        seen_ += kFft;
    }
    buf_.clear();
    if (seen_ >= limit_) finish();
}

void Analyzer::finish() {
    if (done_) return;
    done_ = true;
    verdict();
}

void Analyzer::verdict() {
    const double rate = fmt_.sampleRate;
    const bool enough = seen_ >= (uint64_t)(rate * 5);   // al menos 5 s con sonido
    for (int p = 0; p < 24; ++p)
        if (mqaHits_[p] > 0 && (mqaPos_ < 0 || mqaHits_[p] > mqaHits_[mqaPos_])) mqaPos_ = p;

    // Bits reales: el bit más bajo que alguna vez estuvo en uno.
    const int claimed = (int)fmt_.bitsPerSample;
    if (orBits_ != 0) {
        const int tz = __builtin_ctz(orBits_);
        realBits_ = std::min(claimed, 32 - tz);
    }
    padded_ = enough && claimed > 16 && realBits_ > 0 && realBits_ <= 16;

    // Espectro en bandas de 500 Hz (dB).
    if (windows_ > 0 && enough) {
        const double binHz = rate / kFft;
        const double nyq = rate / 2, top = nyq * 0.95;
        const int bands = (int)(top / kBand);
        std::vector<double> db(bands, -300.0);
        for (int b = 0; b < bands; ++b) {
            const size_t k0 = (size_t)std::ceil(b * kBand / binHz), k1 = std::min(power_.size(), (size_t)std::ceil((b + 1) * kBand / binHz));
            double s = 0;
            size_t n = 0;
            for (size_t k = k0; k < k1; ++k) { s += power_[k]; ++n; }
            if (n) db[b] = 10 * std::log10(s / (double)n / windows_ + 1e-30);
        }
        auto mean = [&](double from, double to) {
            int b0 = std::max(0, (int)(from / kBand)), b1 = std::min(bands, (int)(to / kBand));
            double s = 0;
            int n = 0;
            for (int b = b0; b < b1; ++b) { s += db[b]; ++n; }
            return n ? s / n : -300.0;
        };
        auto peak = [&](double from, double to) {
            int b0 = std::max(0, (int)(from / kBand)), b1 = std::min(bands, (int)(to / kBand));
            double m = -300.0;
            for (int b = b0; b < b1; ++b) m = std::max(m, db[b]);
            return m;
        };
        const double ref = peak(200, 8000);
        // El acantilado: el borde donde más cae el nivel, con todo lo de arriba bastante más bajo.
        double best = 0;
        int at = 0;
        for (double f = 11000; f + 2000 <= top; f += kBand) {
            const double below = mean(f - 2000, f), above = mean(f, f + 2000), rest = peak(f + 1000, top);
            if (below < ref - 90) continue;          // ahí ya no hay música
            const double drop = below - above;
            if (rest <= below - 20 && drop > best) { best = drop; at = (int)f; }
        }
        if (best >= 25) {
            // El borde más empinado puede quedar al final de la caída (un filtro suave baja en 2 a 4 kHz). La
            // frecuencia de corte que se informa es donde empieza: la primera banda 15 dB bajo el nivel de antes.
            const double before = mean(at - 6000, at - 3000);
            int knee = at;
            for (double f = at - 3000; f < at; f += kBand)
                if (db[(int)(f / kBand)] < before - 15) { knee = (int)f; break; }
            cutoffHz_ = knee;
            dropDb_ = best;
        }
        upsampled_ = rate > 48000 && cutoffHz_ > 0 && cutoffHz_ <= 24500;
        lossy_ = cutoffHz_ > 0 && cutoffHz_ < 19500;
    }

    if (!enough) verdict_ = "short";
    else if (upsampled_ || lossy_ || padded_) verdict_ = "suspect";
    else verdict_ = "ok";
}

std::string Analyzer::json() const {
    Json j;
    j.begin()
        .boolean("done", done_)
        .str("verdict", verdict_)
        .num("seconds", fmt_.sampleRate ? (double)seen_ / fmt_.sampleRate : 0.0)
        .num("rate", fmt_.sampleRate)
        .num("bits", fmt_.bitsPerSample)
        .num("realBits", realBits_)
        .num("cutoffHz", cutoffHz_)
        .num("dropDb", std::round(dropDb_ * 10) / 10)
        .boolean("upsampled", upsampled_)
        .boolean("lossy", lossy_)
        .boolean("padded", padded_)
        .num("mqa", mqaPos_ >= 0 ? mqaHits_[mqaPos_] : 0)
        .num("mqaBit", mqaPos_)
        .num("mqaRate", mqaRate_)
        .boolean("mqaStudio", mqaStudio_)
        .end();
    return j.text();
}

std::string analyzeMqaFile(int fd, double seconds) {
    std::string err;
    auto dec = openDecoder(fd, err);
    if (!dec) return std::string("{\"error\":\"") + (err.empty() ? "no se pudo abrir" : "decodificador") + "\"}";
    Analyzer a(dec->format(), seconds, true);
    const uint32_t ch = std::max<uint32_t>(1, dec->format().channels);
    std::vector<int32_t> buf((size_t)4096 * ch);
    while (!a.done()) {
        const size_t n = dec->readPcm(buf.data(), 4096);
        if (n == 0) break;   // fin del archivo (o del trozo bajado)
        a.feed(buf.data(), n);
    }
    a.finish();
    return a.json();
}

}  // namespace nimbeat
