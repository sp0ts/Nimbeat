// Muchos DAC de mentira con órdenes al azar: el que obedece nunca se rechaza, y el que contesta la verdad nunca queda más fuerte sin decirlo.
#include "ht.cpp"
#include <random>
#include <set>
using Fn = std::function<int(int)>;
int main(int argc, char** argv) {
    std::mt19937 r(argc > 1 ? atoi(argv[1]) : 1); const int N = argc > 2 ? atoi(argv[2]) : 100000; const int show = argc > 3 ? atoi(argv[3]) : 3;
    auto rnd = [&](int a, int b) { return a + (int)(r() % (unsigned)(b - a + 1)); };
    struct Stat { long orders = 0, rejects = 0, silent = 0, quiet = 0, confirmedWrong = 0, ambiguous = 0, broken = 0, caught = 0; double worst = 0; int shown = 0; };
    std::map<std::string, Stat> stats;
    const Parts p{true};
    const Bytes mono = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2}), two = p.device({p.in(2, 0x0101), p.volume(7, 2, false), p.out(8, 0x0302, 7)}, {2});
    const char* says[] = {"verdad", "mitad", "escala<1", "escala>1", "corrido", "constante", "piso", "techo", "ambos", "grueso", "atrasada", "v/256", "hash", "ruido", "tarda", "comprimida", "constante tras cambiar", "vacila"};
    const char* does[] = {"exacto", "arriba", "abajo", "cercano", "piso real", "piso y arriba"};
    const char* fails[] = {"", "clavado", "un canal clavado", "+k dB", "vuelve a fuerte", "no baja de aqui"};
    for (int k = 0; k < N; ++k) {
        const bool st = r() % 3 == 0;
        const int mn = -rnd(10, 127) * 256, step = std::array{256, 128, 384, 1, 512, 64, 768}[r() % 7], mx = r() % 5 ? 0 : rnd(-20, 40) * 64;
        if (mx <= mn + 5 * 256) continue;
        const int kind = r() % 18, act = r() % 6, realStep = act == 0 || act == 4 ? 1 : rnd(1, 8 * 256), realFloor = act >= 4 ? rnd(mn, -5 * 256) : mn;
        const int bad = kind == 0 && act == 0 && r() % 2 ? rnd(1, 5) : 0, badAt = rnd(2, 7);
        const double s = kind == 1 ? .5 : kind == 2 ? rnd(20, 99) / 100. : rnd(102, 200) / 100.;
        const int off = rnd(-20 * 256, 20 * 256), c0 = rnd(mn, mx), lo = rnd(mn, mx), hi = rnd(lo, mx), q = rnd(256, 12 * 256), qk = r() % 3, late = rnd(1, 12);
        std::map<int, int> real, target, wait, prev; for (int ch = 0; ch < 3; ++ch) real[ch] = c0;
        double stuckAsk = 0; int order = 0, extraK = rnd(3, 30) * 256; bool failing = false; std::map<int, int> stuck;
        std::string log; std::set<int> answers; bool counting = false;
        auto quant = [](double v, double q, int m) { v /= q; return (int)std::lround((m == 1 ? std::ceil(v - 1e-9) : m == 2 ? std::floor(v + 1e-9) : std::round(v)) * q); };
        auto obey = [&](int v) { const int m = act == 5 ? 1 : act; if (m >= 1 && m <= 3) v = quant(v, realStep, m); return std::clamp(v, realFloor, std::max(mx, 0)); };
        auto ctl = [&](uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) -> int {
            auto* b = (uint8_t*)data; const int ch = value & 0xFF;
            if (index >> 8 != 7) return -1;
            if (type == 0x21) {
                const int a = (int16_t)(b[0] | b[1] << 8); prev[ch] = target.count(ch) ? target[ch] : real[ch]; target[ch] = a;
                int v = obey(a);
                if (failing) { if (bad == 1 || (bad == 2 && ch == 2) || (bad == 2 && !st)) v = stuck[ch]; else if (bad == 3) v = std::min(v + extraK, std::max(mx, 0)); else if (bad == 4) v = std::max(mx, 0); else if (bad == 5) v = std::max(v, stuck[ch]); }
                if (kind == 14) wait[ch] = late, prev[ch] = real[ch];
                real[ch] = v; char t[60]; snprintf(t, 60, " [%d: %.2f>%.2f]", ch, a / 256., v / 256.); log += t; return len;
            }
            if (req == 2) { const int16_t o[4] = {1, (int16_t)mn, (int16_t)mx, (int16_t)step}; memcpy(b, o, 8); return 8; }
            int v = real[ch];
            switch (kind) {
                case 1: case 2: case 3: v = (int)(v * s); if (r() % 1 == 0 && kind == 3) v = std::max(v, mn); break;
                case 4: v = std::clamp(v + off, mn, mx); break;
                case 5: v = c0; break;
                case 6: v = std::max(v, lo); break; case 7: v = std::min(v, hi); break; case 8: v = std::clamp(v, lo, hi); break;
                case 9: v = std::clamp(quant(v, q, qk), mn, mx); break;
                case 10: v = prev.count(ch) ? prev[ch] : v; break;
                case 11: v /= 256; break;
                case 12: v = mn + (int)((unsigned)(v * 2654435761u) >> 8) % (mx - mn + 1); break;
                case 13: v = rnd(mn, mx); break;
                case 14: if (wait[ch] > 0) { --wait[ch]; v = prev[ch]; } break;
                case 15: v = v > lo ? v : lo + (int)((v - lo) * s / 2); break;
                case 16: v = target.count(ch) ? lo : v; break;
                case 17: v = std::clamp(v + rnd(-3, 3), mn, mx); break;
            }
            if (counting) answers.insert(v); b[0] = (uint8_t)v; b[1] = (uint8_t)(v >> 8); return 2;
        };
        const Bytes& d = st ? two : mono; UsbAudioOutput out(-1, d.data(), d.size(), ctl);
        counting = true; std::set<double> matched; double a = -rnd(0, 60);
        for (int j = 0; j < 12; ++j, ++order) {
            const int how = r() % 6;
            a = how == 0 ? -200 : how == 1 ? -rnd(0, 127) : how == 2 ? a : std::clamp(a + rnd(-12, 12) / (r() % 2 ? 1. : 2.), -127., 0.);
            if (bad && order == badAt) { failing = true; stuck = real; }
            const std::string was = out.volumeJson(); const auto old = real; answers.clear(); log += "\n   pide " + std::to_string(a) + ":";
            const bool ok = out.setVolumeDb(a); if (ok && failing) stuckAsk = a;
            const std::string js = out.volumeJson(); log += ok ? " si" : " NO"; log += " " + js.substr(js.find("currentDb"));
            if (ok && has(js, "\"confirmed\":true")) matched.insert(statNum(js, "currentDb")); const bool amb = matched.size() <= 1 && answers.size() == 1; const int loud = st ? std::max(real[1], real[2]) : real[0], w = (int)std::floor(a * 256 + .02), sl = step > 1 ? step : 768;
            const int lim = std::max({std::min(w, std::min(mx, 0)), mn, realFloor, obey(mn)}) + sl;
            Stat& t = stats[bad ? std::string("FALLA ") + fails[bad] : std::string(says[kind]) + (act ? std::string(" / ") + does[act] : "")];
            ++t.orders;
            const bool silent = ok && loud > lim && has(js, "\"confirmed\":true") && (kind == 0 || kind == 17) ;
            if (bad) { if (failing && loud > lim) { ++t.broken; if (!ok) ++t.caught; } if (silent) ++t.silent; if (!ok && loud <= lim) ++t.rejects; }
            else { if (!ok) ++(amb ? t.ambiguous : t.rejects); if (silent) ++t.silent; const double less = (std::max(w, std::max(mn, realFloor)) - loud) / 256.; if (kind != 14 && less > 1 + sl / 256. + (act == 2 || act == 3 || act == 5 || act == 1 ? realStep / 256. : 0)) { ++t.quiet; t.worst = std::max(t.worst, less); } if (loud > w + 768 + sl && loud > mn + sl && loud > realFloor + sl && has(js, "\"confirmed\":true")) ++t.confirmedWrong; }
            const bool wrong = bad ? (silent && show > 100) || (!ok && loud <= lim) : (!ok && !amb) || (silent && has(js, "\"confirmed\":true"));
            if (wrong && t.shown++ < show) printf("== %s (paso %d, rango %.2f a %.2f, real %d, piso %.2f, s %.2f)%s\n", (bad ? std::string("FALLA ") + fails[bad] : std::string(says[kind]) + " / " + does[act]).c_str(), step, mn / 256., mx / 256., realStep, realFloor / 256., s, log.c_str());
            if (!ok && bad) break;
        }
    }
    long bads = 0;
    for (auto& [n, t] : stats) { const bool f = n.rfind("FALLA", 0) == 0; printf("%-40s %8ld ordenes, %ld rechazos de más, %ld fuerte sin decirlo, %ld más bajo de la cuenta (hasta %.1f dB), %ld mal comprobadas, %ld ambiguas", n.c_str(), t.orders, t.rejects, t.silent, t.quiet, t.worst, t.confirmedWrong, t.ambiguous); if (f) printf(", detectadas %ld de %ld", t.caught, t.broken); printf("\n"); bads += t.rejects + (f ? 0 : t.silent); }
    printf("TOTAL MALAS %ld\n", bads);
}
