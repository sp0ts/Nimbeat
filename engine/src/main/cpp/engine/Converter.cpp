#include "engine/Converter.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <soxr.h>

namespace nimbeat {

namespace {
constexpr double kCutoffHz = 140000;      // −6 dB (pasa banda plano hasta ~90 kHz)
constexpr double kBeta = 8.96;            // Kaiser: ~90 dB de rechazo
constexpr uint32_t kTablesPerByte = 20;   // 160 coeficientes por byte de decimación: transición de ~100 kHz

double besselI0(double x) {
    double sum = 1, term = 1;
    for (int k = 1; k < 64; ++k) {
        term *= (x / (2 * k)) * (x / (2 * k));
        sum += term;
        if (term < sum * 1e-17) break;
    }
    return sum;
}

std::string khz(uint32_t hz) {
    char b[32];
    if (hz % 1000 == 0) snprintf(b, sizeof b, "%u kHz", hz / 1000);
    else snprintf(b, sizeof b, "%.1f kHz", hz / 1000.0);
    std::string s = b;
    for (auto& c : s) if (c == '.') c = ',';
    return s;
}
}  // namespace

// ---------------------------------------------------------------- DSD → PCM (primera etapa)

uint32_t DsdDecimator::rateFor(uint32_t dsdRate) {
    const uint32_t bytesPerSec = dsdRate / 8;
    const uint32_t base = bytesPerSec % 44100 == 0 ? 352800 : bytesPerSec % 48000 == 0 ? 384000 : 352800;
    return bytesPerSec / std::max<uint32_t>(1, bytesPerSec / base);
}

void DsdDecimator::init(uint32_t dsdRate, uint32_t channels) {
    channels_ = std::clamp<uint32_t>(channels, 1, 2);
    outRate_ = rateFor(dsdRate);
    bytesPerOut_ = dsdRate / 8 / outRate_;
    tables_ = kTablesPerByte * bytesPerOut_;
    // Fase lineal: retardo de (L−1)/2 bits. Se descartan esas muestras al principio para que el PCM quede
    // alineado con el DSD (queda medio bit de diferencia: 0,2 µs en DSD64).
    // Cada salida se calcula al llegar el último bit de su bloque, así que su instante es ese bit menos (L−1)/2.
    const double bitsBehind = (tables_ * 8 - 1) / 2.0 - (8.0 * bytesPerOut_ - 1);
    delay_ = (uint32_t)std::lround(bitsBehind / (8.0 * bytesPerOut_));

    // Paso bajo de fase lineal, ventana de Kaiser, diseñado en Hz absolutos (sirve para cualquier DSDxxx).
    const uint32_t L = tables_ * 8;
    const double fc = kCutoffHz / dsdRate;   // ciclos por muestra de 1 bit
    const double mid = (L - 1) / 2.0, i0b = besselI0(kBeta);
    std::vector<double> h(L);
    double sum = 0;
    for (uint32_t t = 0; t < L; ++t) {
        const double x = t - mid;
        const double sinc = x == 0 ? 2 * fc : std::sin(2 * M_PI * fc * x) / (M_PI * x);
        const double r = 2.0 * t / (L - 1) - 1.0;
        h[t] = sinc * besselI0(kBeta * std::sqrt(std::max(0.0, 1 - r * r))) / i0b;
        sum += h[t];
    }
    for (auto& v : h) v /= sum;   // ganancia 1 en continua: modulación del 100 % = fondo de escala

    // Tabla j: aporte del byte j-ésimo más reciente. Bit i del byte (desde el LSB) = coeficiente 8j+i.
    table_.assign((size_t)tables_ * 256, 0.f);
    for (uint32_t j = 0; j < tables_; ++j)
        for (uint32_t v = 0; v < 256; ++v) {
            double acc = 0;
            for (uint32_t i = 0; i < 8; ++i) acc += h[8 * j + i] * (((v >> i) & 1) ? 1.0 : -1.0);
            table_[(size_t)j * 256 + v] = (float)acc;
        }
    uint32_t size = 1;
    while (size < tables_) size <<= 1;
    mask_ = size - 1;
    for (auto& hc : hist_) hc.assign(size, 0x69);
    reset();
}

void DsdDecimator::reset() {
    for (auto& hc : hist_) std::fill(hc.begin(), hc.end(), (uint8_t)0x69);   // silencio DSD (media cero)
    pos_ = 0;
    phase_ = 0;
    skip_ = delay_;
}

void DsdDecimator::flush(std::vector<double>& out) {
    const std::vector<uint8_t> silence((size_t)delay_ * bytesPerOut_ * channels_, 0x69);
    process(silence.data(), delay_ * bytesPerOut_, out);
}

void DsdDecimator::process(const uint8_t* in, size_t frames, std::vector<double>& out) {
    const uint32_t ch = channels_;
    for (size_t f = 0; f < frames; ++f) {
        pos_ = (pos_ + 1) & mask_;
        for (uint32_t c = 0; c < ch; ++c) hist_[c][pos_] = in[f * ch + c];
        if (++phase_ < bytesPerOut_) continue;
        phase_ = 0;
        double y[2];
        for (uint32_t c = 0; c < ch; ++c) {
            const uint8_t* hc = hist_[c].data();
            float acc = 0;
            for (uint32_t j = 0; j < tables_; ++j) acc += table_[(size_t)j * 256 + hc[(pos_ - j) & mask_]];
            y[c] = acc;
        }
        if (skip_ > 0) { --skip_; continue; }
        out.push_back(y[0]);
        out.push_back(ch == 2 ? y[1] : y[0]);
    }
}

// ---------------------------------------------------------------- conversor

Converter::~Converter() {
    if (soxr_) soxr_delete(soxr_);
}

bool Converter::init(const Signature& sig, std::string& error) {
    sig_ = sig;
    inUnits_ = outFrames_ = 0;
    if (soxr_) { soxr_delete(soxr_); soxr_ = nullptr; }
    dsdChannels_ = 0;
    midRate_ = sig.inRate;
    if (sig.dsd) {
        dsd_.init(sig.inRate, 2);
        midRate_ = dsd_.outRate();
    }
    if (midRate_ == sig.outRate) return true;
    soxr_error_t err = nullptr;
    const soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT64_I, SOXR_FLOAT64_I);
    const soxr_quality_spec_t q = soxr_quality_spec(SOXR_VHQ, 0);   // 28 bits de precisión, fase lineal
    soxr_ = soxr_create(midRate_, sig.outRate, 2, &err, &io, &q, nullptr);
    if (err || !soxr_) {
        error = std::string("No se pudo iniciar el remuestreo: ") + (err ? err : "soxr");
        soxr_ = nullptr;
        return false;
    }
    return true;
}

double Converter::ratio() const {
    const double in = sig_.dsd ? sig_.inRate / 8.0 : sig_.inRate;
    return sig_.outRate / std::max(1.0, in);
}

uint64_t Converter::pending() const {
    const uint64_t expected = (uint64_t)std::llround(inUnits_ * ratio());
    return expected > outFrames_ ? expected - outFrames_ : 0;
}

std::string Converter::describe(const Signature& sig) {
    std::string s;
    const uint32_t mid = sig.dsd ? DsdDecimator::rateFor(sig.inRate) : sig.inRate;
    if (sig.dsd) s = "DSD" + std::to_string(sig.inRate / 44100) + " → PCM " + khz(mid) + " (FIR propio)";
    if (mid != sig.outRate) s += (s.empty() ? "" : " → ") + std::string("soxr muy alta calidad ") + khz(mid) + " → " + khz(sig.outRate);
    return s;
}

void Converter::appendInt(const double* in, size_t frames, std::vector<int32_t>& out) {
    const size_t base = out.size();
    outFrames_ += frames;
    out.resize(base + frames * 2);
    for (size_t i = 0; i < frames * 2; ++i) {
        const double s = std::nearbyint(in[i] * scale_);
        out[base + i] = s >= 2147483647.0 ? INT32_MAX : s <= -2147483648.0 ? INT32_MIN : (int32_t)s;
    }
}

void Converter::resample(const double* in, size_t frames, std::vector<int32_t>& out) {
    if (!soxr_) { appendInt(in, frames, out); return; }
    const double r = (double)sig_.outRate / midRate_;
    const size_t cap = (size_t)(frames * r) + 256;
    if (out_.size() < cap * 2) out_.resize(cap * 2);
    size_t left = frames;
    for (int guard = 0; guard < 1000; ++guard) {
        size_t idone = 0, odone = 0;
        soxr_process(soxr_, in, left, &idone, out_.data(), cap, &odone);
        appendInt(out_.data(), odone, out);
        in += idone * 2;
        left -= idone;
        if (left == 0 && odone < cap) break;
        if (idone == 0 && odone == 0) break;
    }
}

void Converter::pushPcm(const int32_t* in, size_t frames, std::vector<int32_t>& out) {
    inUnits_ += frames;
    in_.resize(frames * 2);
    for (size_t i = 0; i < frames * 2; ++i) in_[i] = in[i] / 2147483648.0;
    resample(in_.data(), frames, out);
}

void Converter::pushFloat(const float* in, size_t frames, std::vector<int32_t>& out) {
    inUnits_ += frames;
    in_.assign(in, in + frames * 2);
    resample(in_.data(), frames, out);
}

void Converter::pushDsd(const uint8_t* in, size_t frames, uint32_t channels, std::vector<int32_t>& out) {
    if (channels != dsdChannels_) {   // el decimador se prepara con los canales reales de la pista
        dsd_.init(sig_.inRate, channels);
        dsdChannels_ = channels;
    }
    inUnits_ += frames;
    in_.clear();
    dsd_.process(in, frames, in_);
    resample(in_.data(), in_.size() / 2, out);
}

void Converter::drain(std::vector<int32_t>& out) {
    if (sig_.dsd && dsdChannels_ > 0) {   // lo que el FIR de DSD retuvo
        in_.clear();
        dsd_.flush(in_);
        resample(in_.data(), in_.size() / 2, out);
    }
    if (!soxr_) return;
    const size_t cap = 8192;
    if (out_.size() < cap * 2) out_.resize(cap * 2);
    for (int guard = 0; guard < 1000; ++guard) {
        size_t odone = 0;
        soxr_process(soxr_, nullptr, 0, nullptr, out_.data(), cap, &odone);
        if (odone == 0) break;
        appendInt(out_.data(), odone, out);
    }
}

void Converter::reset() {
    inUnits_ = outFrames_ = 0;
    if (soxr_) soxr_clear(soxr_);
    dsd_.reset();
}

// ---------------------------------------------------------------- frecuencias

uint32_t pcmRateForDsd(uint32_t dsdRate) {
    const uint32_t fam = dsdRate % 44100 == 0 ? 44100 : 48000;
    const uint32_t mult = std::max<uint32_t>(1, dsdRate / (fam * 64));   // DSD64 = 1
    return fam * (mult >= 4 ? 4 : 2);
}

uint32_t pickRate(uint32_t rate, const std::vector<uint32_t>& accepted) {
    if (accepted.empty() || std::find(accepted.begin(), accepted.end(), rate) != accepted.end()) return rate;
    uint32_t best = 0;
    for (uint32_t a : accepted) if (a > rate && a % rate == 0 && (!best || a < best)) best = a;
    if (best) return best;
    for (uint32_t a : accepted) if (a > rate && (!best || a < best)) best = a;
    if (best) return best;
    return *std::max_element(accepted.begin(), accepted.end());
}

}  // namespace nimbeat
