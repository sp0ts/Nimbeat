#include "engine/Dsp.h"
#include <algorithm>
#include <cmath>
#include <complex>
#include <cstring>

namespace nimbeat {

bool DspConfig::active() const {
    if (balance != 0 || crossfeed > 0) return true;
    if (!eqOn) return false;
    if (preampDb != 0) return true;
    for (int i = 0; i < bands; ++i) {
        const EqBand& b = band[i];
        const bool hasGain = b.type == EqType::Peak || b.type == EqType::LowShelf || b.type == EqType::HighShelf;
        if (!hasGain || b.gainDb != 0) return true;
    }
    return false;
}

BiquadCoef biquadFor(const EqBand& b, double rate) {
    BiquadCoef r;
    const double nyq = rate * 0.5;
    const bool hasGain = b.type == EqType::Peak || b.type == EqType::LowShelf || b.type == EqType::HighShelf;
    if (hasGain && b.gainDb == 0) return r;
    double f = b.freq;
    if (!(f > 0)) return r;
    // Por encima de lo que la frecuencia de muestreo puede representar: un pico, notch o paso banda no tiene
    // efecto, y paso bajo tampoco; el resto se acerca al límite.
    if (f >= nyq * 0.98) {
        if (b.type == EqType::Peak || b.type == EqType::Notch || b.type == EqType::BandPass || b.type == EqType::LowPass) return r;
        f = nyq * 0.98;
    }
    f = std::max(f, 1.0);
    const double q = std::clamp(b.q, 0.025, 100.0);
    const double A = std::pow(10.0, b.gainDb / 40.0);
    const double w0 = 2 * M_PI * f / rate;
    const double cs = std::cos(w0), sn = std::sin(w0);
    const double alpha = sn / (2 * q);
    const double sA = 2 * std::sqrt(A) * alpha;
    double b0, b1, b2, a0, a1, a2;
    switch (b.type) {
        case EqType::Peak:
            b0 = 1 + alpha * A; b1 = -2 * cs; b2 = 1 - alpha * A;
            a0 = 1 + alpha / A; a1 = -2 * cs; a2 = 1 - alpha / A;
            break;
        case EqType::LowShelf:
            b0 = A * ((A + 1) - (A - 1) * cs + sA); b1 = 2 * A * ((A - 1) - (A + 1) * cs); b2 = A * ((A + 1) - (A - 1) * cs - sA);
            a0 = (A + 1) + (A - 1) * cs + sA; a1 = -2 * ((A - 1) + (A + 1) * cs); a2 = (A + 1) + (A - 1) * cs - sA;
            break;
        case EqType::HighShelf:
            b0 = A * ((A + 1) + (A - 1) * cs + sA); b1 = -2 * A * ((A - 1) + (A + 1) * cs); b2 = A * ((A + 1) + (A - 1) * cs - sA);
            a0 = (A + 1) - (A - 1) * cs + sA; a1 = 2 * ((A - 1) - (A + 1) * cs); a2 = (A + 1) - (A - 1) * cs - sA;
            break;
        case EqType::LowPass:
            b0 = (1 - cs) / 2; b1 = 1 - cs; b2 = (1 - cs) / 2;
            a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha;
            break;
        case EqType::HighPass:
            b0 = (1 + cs) / 2; b1 = -(1 + cs); b2 = (1 + cs) / 2;
            a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha;
            break;
        case EqType::Notch:
            b0 = 1; b1 = -2 * cs; b2 = 1;
            a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha;
            break;
        case EqType::BandPass:
        default:
            b0 = alpha; b1 = 0; b2 = -alpha;
            a0 = 1 + alpha; a1 = -2 * cs; a2 = 1 - alpha;
            break;
    }
    r.b0 = b0 / a0; r.b1 = b1 / a0; r.b2 = b2 / a0; r.a1 = a1 / a0; r.a2 = a2 / a0;
    return r;
}

double biquadDb(const BiquadCoef& c, double f, double rate) {
    const std::complex<double> z1 = std::polar(1.0, -2 * M_PI * f / rate), z2 = z1 * z1;
    const std::complex<double> h = (c.b0 + c.b1 * z1 + c.b2 * z2) / (1.0 + c.a1 * z1 + c.a2 * z2);
    return 20 * std::log10(std::max(std::abs(h), 1e-12));
}

// ---------------------------------------------------------------- cadena

void Dsp::Chain::build(const DspConfig& c, double rate) {
    active = c.active();
    pre = c.eqOn ? std::pow(10.0, c.preampDb / 20.0) : 1.0;
    n = 0;
    if (c.eqOn) {
        for (int i = 0; i < std::min(c.bands, DspConfig::kMaxBands); ++i) {
            const BiquadCoef k = biquadFor(c.band[i], rate);
            if (k.b0 == 1 && k.b1 == 0 && k.b2 == 0 && k.a1 == 0 && k.a2 == 0) continue;   // sin efecto
            this->c[n++] = k;
        }
    }
    // Crossfeed: el método de Bauer en la forma de bs2b (B. Bauer 1961; libbs2b, licencia MIT): al canal opuesto le
    // llega una copia filtrada paso bajo, y al propio se le resta lo mismo en graves con un realce de agudos, así
    // el nivel total queda parejo. Niveles de bs2b: suave 700 Hz / 4,5 dB, medio (Chu Moy) 700 / 6, fuerte (Jan Meier) 650 / 9,5.
    xf = c.crossfeed > 0;
    if (xf) {
        static const double kFc[] = {0, 700, 700, 650}, kFeed[] = {0, 4.5, 6.0, 9.5};
        const int l = std::clamp(c.crossfeed, 1, 3);
        const double fcLo = kFc[l], feed = kFeed[l];
        const double gbLo = feed * -5.0 / 6.0 - 3.0, gbHi = feed / 6.0 - 3.0;
        const double gLo = std::pow(10.0, gbLo / 20.0), gHi = 1.0 - std::pow(10.0, gbHi / 20.0);
        const double fcHi = fcLo * std::pow(2.0, (gbLo - 20.0 * std::log10(gHi)) / 12.0);
        double x = std::exp(-2 * M_PI * fcLo / rate);
        xLoB = x; xLoA = gLo * (1 - x);
        x = std::exp(-2 * M_PI * fcHi / rate);
        xHiB = x; xHiA0 = 1 - gHi * (1 - x); xHiA1 = -x;
        xGain = 1.0 / (1.0 - gHi + gLo);
    }
    const double b = std::clamp(c.balance, -1.0, 1.0);
    balL = b > 0 ? 1 - b : 1;
    balR = b < 0 ? 1 + b : 1;
}

void Dsp::Chain::clear() {
    std::memset(z, 0, sizeof z);
    xLo[0] = xLo[1] = xHi[0] = xHi[1] = xPrev[0] = xPrev[1] = 0;
}

void Dsp::Chain::run(double* buf, size_t frames, uint32_t ch) {
    if (!active) return;
    const uint32_t cn = std::min<uint32_t>(ch, 2);
    for (size_t f = 0; f < frames; ++f) {
        double* s = buf + f * ch;
        for (uint32_t k = 0; k < cn; ++k) {
            double v = s[k] * pre;
            for (int i = 0; i < n; ++i) {
                const BiquadCoef& q = c[i];
                double* zz = z[i][k];
                const double y = q.b0 * v + zz[0];
                zz[0] = q.b1 * v - q.a1 * y + zz[1];
                zz[1] = q.b2 * v - q.a2 * y;
                v = y;
            }
            s[k] = v;
        }
        if (xf && ch >= 2) {
            for (int k = 0; k < 2; ++k) {
                xLo[k] = xLoA * s[k] + xLoB * xLo[k];
                xHi[k] = xHiA0 * s[k] + xHiA1 * xPrev[k] + xHiB * xHi[k];
                xPrev[k] = s[k];
            }
            s[0] = (xHi[0] + xLo[1]) * xGain;
            s[1] = (xHi[1] + xLo[0]) * xGain;
        }
        if (ch >= 2) { s[0] *= balL; s[1] *= balR; }
    }
}

// ---------------------------------------------------------------- Dsp

Dsp::Dsp() { tmp_.resize(kBlock * 2); }

void Dsp::set(const DspConfig& c) {
    std::lock_guard<std::mutex> g(mu_);
    pending_ = c;
    version_.fetch_add(1);
}

void Dsp::reset() {
    cur_.clear();
    next_.clear();
    fading_ = false;
    rate_ = 0;   // obliga a recalcular con la frecuencia de la salida nueva
}

DspConfig Dsp::config() {
    std::lock_guard<std::mutex> g(mu_);
    return pending_;
}

bool Dsp::update(uint32_t rate) {
    const uint64_t v = version_.load(std::memory_order_acquire);
    if (rate != rate_) {
        // Salida nueva: sin fundido, los filtros empiezan limpios.
        if (v != seen_ && mu_.try_lock()) { cfg_ = pending_; seen_ = v; mu_.unlock(); }
        rate_ = rate;
        cur_.build(cfg_, rate);
        cur_.clear();
        fading_ = false;
    } else if (v != seen_ && mu_.try_lock()) {
        cfg_ = pending_;
        seen_ = v;
        mu_.unlock();
        const Chain from = fading_ ? next_ : cur_;
        if (fading_) cur_ = next_;   // un cambio en medio de otro fundido: parte de la curva más reciente
        next_.build(cfg_, rate);
        if (!from.active && !next_.active) {   // de plano a plano: nada que fundir
            cur_ = next_;
            fading_ = false;
        } else {
            // Curva nueva: la anterior sigue sonando y se funde con la nueva en 20 ms. Si la nueva tiene las mismas
            // bandas, hereda su estado (sin transitorio); si no, arranca limpia y el fundido lo tapa.
            if (next_.n == from.n) std::memcpy(next_.z, from.z, sizeof next_.z); else std::memset(next_.z, 0, sizeof next_.z);
            std::memcpy(next_.xLo, from.xLo, sizeof next_.xLo);
            std::memcpy(next_.xHi, from.xHi, sizeof next_.xHi);
            std::memcpy(next_.xPrev, from.xPrev, sizeof next_.xPrev);
            fadeLen_ = fadeLeft_ = std::max<uint32_t>(1, rate / 50);
            fading_ = true;
        }
    }
    return cur_.active || fading_;
}

void Dsp::process(double* buf, size_t frames, uint32_t ch) {
    if (!fading_) { cur_.run(buf, frames, ch); return; }
    // Fundido: las dos curvas procesan la misma entrada.
    const size_t n = frames * ch;
    if (tmp_.size() < n) tmp_.resize(n);   // no pasa con bloques de kBlock frames estéreo
    std::copy(buf, buf + n, tmp_.begin());
    cur_.run(buf, frames, ch);
    next_.run(tmp_.data(), frames, ch);
    for (size_t f = 0; f < frames; ++f) {
        const double t = fadeLeft_ > 0 ? 1.0 - (double)fadeLeft_ / fadeLen_ : 1.0;
        if (fadeLeft_ > 0) --fadeLeft_;
        for (uint32_t k = 0; k < ch; ++k) buf[f * ch + k] = buf[f * ch + k] * (1 - t) + tmp_[f * ch + k] * t;
    }
    if (fadeLeft_ == 0) {
        cur_ = next_;
        fading_ = false;
    }
}

}  // namespace nimbeat
