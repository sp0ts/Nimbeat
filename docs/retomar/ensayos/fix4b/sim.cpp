// Simulador propio: DAC con volumen real en el tiempo, y lo que contesta. Un modelo por proceso; reloj virtual.
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <functional>
#include <map>
#include <random>
#include <vector>
#include <string>
#include <algorithm>
#include "output/UsbAudioOutput.h"
using namespace nimbeat;
double gNow = 0;                    // ms
std::function<void(double)> gAdvance;
void simSleep(int ms) { if (gAdvance) gAdvance(ms); else gNow += ms; }

static std::vector<uint8_t> desc(bool uac2, int chans /*0 = maestro*/) {
    std::vector<uint8_t> d;
    auto a = [&](std::initializer_list<int> l) { d.push_back((uint8_t)(l.size() + 1)); for (int x : l) d.push_back((uint8_t)x); };
    a({1, 0, 2, 0xEF, 2, 1, 64, 0x34, 0x12, 1, 0, 0, 1, 0, 0, 0, 1});
    a({2, 0, 0, 2, 1, 0, 0x80, 50});
    const int pr = uac2 ? 0x20 : 0;
    a({4, 0, 0, 0, 1, 1, pr, 0});
    if (uac2) {
        a({0x24, 1, 0, 2, 1, 0, 0, 0});
        a({0x24, 0x0A, 9, 3, 7, 0, 0});
        a({0x24, 2, 1, 1, 1, 0, 9, 2, 3, 0, 0, 0, 0, 0, 0, 0});
        if (chans) a({0x24, 6, 2, 1, 0, 0, 0, 0, 0xC, 0, 0, 0, 0xC, 0, 0, 0, 0}); else a({0x24, 6, 2, 1, 0xC, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        a({0x24, 3, 3, 2, 3, 0, 2, 9, 0, 0, 0});
    } else {
        a({0x24, 1, 0, 1, 40, 0, 1, 1});
        a({0x24, 2, 1, 1, 1, 0, 2, 3, 0, 0, 0});
        if (chans) a({0x24, 6, 2, 1, 1, 0, 2, 2, 0}); else a({0x24, 6, 2, 1, 1, 2, 0, 0, 0});
        a({0x24, 3, 3, 2, 3, 0, 2, 0});
    }
    a({4, 1, 0, 0, 1, 2, pr, 0});
    a({4, 1, 1, 1, 1, 2, pr, 0});
    if (uac2) { a({0x24, 1, 1, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0}); a({0x24, 2, 1, 4, 24}); a({5, 1, 5, 0, 2, 1}); }
    else { a({0x24, 1, 1, 1, 1, 0}); a({0x24, 2, 1, 2, 2, 16, 2, 0x44, 0xAC, 0, 0x80, 0xBB, 0}); a({5, 1, 9, 200, 0, 1, 0, 0}); }
    return d;
}

struct Dac {
    int mn = -127 * 256, mx = 0, res = 256; bool uac2 = true; int chans = 0;
    double ctlMs = 1;                         // lo que tarda una transferencia
    double start = -10;                       // volumen real al conectar, dB
    // lo que aplica
    double gran = 0; int round = 0;           // paso real en dB (0: el declarado) y cómo redondea: 0 cercano, 1 arriba, −1 abajo
    double floorDb = -1000, rate = 0, lag = 0;   // piso real; dB/ms de rampa (0 al instante); retraso
    double stuckFrom = 1e18; double stuckBelow = -1000;  // desde qué orden no hace caso; de dónde no baja (fallo)
    // lo que contesta
    std::function<double(double real, double target, double now, Dac&)> say;
    // estado
    struct C { double target = -10, from = -10, t0 = 0, askedDb = -10; } c[3];
    int sets = 0, gets = 0; double peak = -1e9, peakMs = 0, above = -1e9; double limit = 1e9;
    std::vector<std::pair<double,double>> trace; bool keep = false;
    std::mt19937 rng{1};
    std::map<int, double> mem;
    double realC(int k) { auto& x = c[k]; double t = gNow - x.t0 - lag; if (t <= 0) return x.from; if (rate <= 0) return x.target;
        double d = x.target - x.from; double m = rate * t; return std::fabs(d) <= m ? x.target : x.from + (d > 0 ? m : -m); }
    double real() { if (!chans) return realC(0); return std::max(realC(1), realC(2)); }
    void look() { double r = real(); peak = std::max(peak, r); if (r > limit + 0.01) { peakMs += dt; } if (keep) trace.push_back({gNow, r}); }
    double dt = 0;
    void advance(double ms) { while (ms > 0) { dt = std::min(1.0, ms); gNow += dt; ms -= dt; look(); } }
    double apply(double ask) {
        double g = gran > 0 ? gran : 0, v = ask;
        if (g > 0) v = round == 0 ? std::round(v / g) * g : round > 0 ? std::ceil(v / g - 1e-9) * g : std::floor(v / g + 1e-9) * g;
        return std::min(std::max(v, floorDb), mx / 256.0);
    }
    int io(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) {
        const int ch = value & 0xFF, cs = value >> 8; auto* b = (uint8_t*)data;
        if ((index >> 8) != 2 || cs != 2) return -1;
        advance(ctlMs);
        auto put = [&](int off, int v) { b[off] = (uint8_t)v; b[off + 1] = (uint8_t)(v >> 8); };
        if (type == 0xA1) {
            if (uac2 && req == 2) { put(0, 1); put(2, mn); put(4, mx); put(6, res); return 8; }
            if (!uac2 && req >= 0x82 && req <= 0x84) { put(0, req == 0x82 ? mn : req == 0x83 ? mx : res); return 2; }
            if (req != (uac2 ? 1 : 0x81)) return -1;
            ++gets;
            double s = say ? say(realC(ch), c[ch].askedDb, gNow, *this) : realC(ch);
            put(0, (int)std::lround(std::clamp(s, -127.99, 127.0) * 256)); return 2;
        }
        const double ask = (int16_t)(b[0] | b[1] << 8) / 256.0; auto& x = c[ch];
        ++sets;
        double r = realC(ch); prevAsked = x.askedDb; x.askedDb = ask; 
        if (gNow >= stuckFrom) return 2;
        double t = apply(ask); if (t < stuckBelow) return 2;
        x.from = r; x.target = t; x.t0 = gNow; look();
        return 2;
    }
    double prevAsked = 0;
};
struct Res { bool ok; double before, after, peak, over, overMs, ms; int sets, gets; bool confirmed; };
Res order(UsbAudioOutput& u, Dac& d, double db) {
    Res r; r.before = d.real(); d.peak = r.before; d.sets = d.gets = 0; d.peakMs = 0;
    double goal = std::min(0.0, std::max(d.apply(db), db)); d.limit = std::max(r.before, goal);
    // si había una rampa en marcha hacia arriba, su destino cuenta como «antes»
    for (int k = 0; k < 3; ++k) if ((k > 0) == (d.chans > 0)) d.limit = std::max(d.limit, d.c[k].target);
    double t = gNow; r.ok = u.setVolumeDb(db); r.ms = gNow - t; r.sets = d.sets; r.gets = d.gets;
    r.over = d.peak - d.limit; 
    d.advance(3000); r.after = d.real(); r.overMs = d.peakMs;
    r.peak = d.peak; r.confirmed = u.volumeJson().find("\"confirmed\":true") != std::string::npos; return r;
}
std::unique_ptr<UsbAudioOutput> plug(Dac& d) {
    gNow = 0; for (auto& x : d.c) x.target = x.from = x.askedDb = d.start;
    gAdvance = [&d](double ms) { d.advance(ms); };
    auto b = desc(d.uac2, d.chans);
    return std::make_unique<UsbAudioOutput>(-1, b.data(), b.size(), [&d](uint8_t t, uint8_t r, uint16_t v, uint16_t i, void* p, uint16_t l) { return d.io(t, r, v, i, p, l); });
}
#include SCENARIOS
