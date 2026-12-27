// Descriptores al azar contra un oráculo independiente (alcance hacia adelante desde la terminal USB hasta una salida física).
#include "ht.cpp"
#include <random>
#include <set>
int main(int argc, char** argv) {
    std::mt19937 r(argc > 1 ? atoi(argv[1]) : 1); const int N = argc > 2 ? atoi(argv[2]) : 200000;
    long mic = 0, off = 0, chosen = 0, none = 0, nonePossible = 0, partial = 0, mics = 0, crash = 0; 
    for (int k = 0; k < N; ++k) {
        const bool v2 = r() % 2; const Parts p{v2};
        struct U { int id, kind; std::vector<int> src; bool vol; uint16_t type; bool master; };   // kind 0 in 1 out 2 unit
        std::vector<U> u; std::vector<Bytes> parts;
        const int nin = 1 + r() % 4, nun = r() % 8, nout = r() % 4; int id = 1; std::vector<int> ids;
        for (int i = 0; i < nin; ++i) { const bool usb = i == 0 || r() % 4 == 0; u.push_back({id++, 0, {}, false, (uint16_t)(usb ? 0x0101 : r() % 2 ? 0x0201 : 0x0402), false}); }
        const int total = nin + nun + nout; const bool broken = r() % 4 == 0, cyc = r() % 4 == 0;
        auto pick = [&](int below) { if (broken && r() % 5 == 0) return 60 + (int)(r() % 20); return 1 + (int)(r() % (cyc ? nin + nun : below)); };
        for (int i = 0; i < nun; ++i) { const int me = id++; const int t = r() % 6; U x{me, 2, {}, t < 3, (uint16_t)0, r() % 4 != 0}; x.src.push_back(pick(me - 1)); if (t == 3 || t == 4) x.src.push_back(pick(me - 1)); x.type = t; u.push_back(x); }
        for (int i = 0; i < nout; ++i) u.push_back({id++, 1, {pick(nin + nun)}, false, (uint16_t)(r() % 3 == 0 ? 0x0101 : r() % 5 == 0 ? 0x0605 : 0x0302), false});
        std::vector<U> order = u; std::shuffle(order.begin(), order.end(), r);
        for (const U& x : order) parts.push_back(x.kind == 0 ? p.in(x.id, x.type) : x.kind == 1 ? p.out(x.id, x.type, x.src[0]) : x.type < 3 ? p.volume(x.id, x.src[0], x.master) : x.type == 3 ? p.mixer(x.id, x.src[0], x.src[1]) : x.type == 4 ? p.selector(x.id, x.src[0], x.src[1]) : p.extension(x.id, x.src[0]));
        Bytes d = p.device(parts, {1}, r() % 2);
        const bool mangled = r() % 5 == 0;
        if (mangled) { const int n = 1 + r() % 4; for (int i = 0; i < n; ++i) d[18 + r() % (d.size() - 18)] = (uint8_t)r(); if (r() % 2) d.resize(r() % d.size()); }
        Bytes* heap = new Bytes(d); heap->shrink_to_fit();
        FakeVolumes dac; dac.v2 = v2; UsbAudioOutput out(-1, heap->data(), heap->size(), std::ref(dac)); (void)out.reportJson(); (void)out.pcmFormats(); delete heap;
        if (out.hasVolume()) out.setVolumeDb(-20);
        if (mangled) { ++crash; continue; }
        auto by = [&](int i) -> const U* { for (auto& x : u) if (x.id == i) return &x; return nullptr; };
        std::function<bool(int, int, std::set<int>&)> fed = [&](int node, int from, std::set<int>& seen) { if (node == from) return true; if (!seen.insert(node).second) return false; const U* x = by(node); if (!x) return false; for (int s : x->src) if (fed(s, from, seen)) return true; return false; };
        auto feeds = [&](int from, int to) { std::set<int> s; return fed(to, from, s); };
        std::set<int> good; bool physical = false, anyMic = false;
        for (auto& x : u) { if (x.kind == 0 && x.type >> 8 != 1) anyMic = true; if (x.kind != 1 || x.type >> 8 == 1) continue; if (feeds(1, x.id)) physical = true; for (auto& f : u) if (f.vol && feeds(1, f.id) && feeds(f.id, x.id)) good.insert(f.id); }
        const int got = out.hasVolume() ? (int)statNum(out.volumeJson(), "unit") : 0;
        if (got) { ++chosen; const U* f = by(got); bool fromUsb = false, fromMic = false; for (auto& x : u) if (x.kind == 0 && feeds(x.id, got)) (x.type >> 8 == 1 ? fromUsb : fromMic) = true;
            if (!f || !f->vol) { ++off; fprintf(stderr, "unidad inexistente\n"); }
            else if (!good.count(got)) { if (!broken && physical) { ++off; if (off < 6) { fprintf(stderr, "fuera del camino: v2 %d unidad %d\n", v2, got); for (auto& x : u) { fprintf(stderr, "  %d k%d t%04x vol%d src", x.id, x.kind, x.type, x.vol); for (int s : x.src) fprintf(stderr, " %d", s); fprintf(stderr, "\n"); } } } if (fromMic && !fromUsb) ++mic; }
            else { bool all = true; for (auto& x : u) if (x.kind == 1 && x.type == 0x0302 && feeds(1, x.id)) { bool g = false; for (auto& [q, n] : dac.sets) g |= feeds(q, x.id) && good.count(q); if (!g) all = false; } partial += !all; }
            for (auto& [q, n] : dac.sets) if (!good.count(q) && physical && !broken) ++off;
        } else { ++none; if (!good.empty()) { ++nonePossible; } }
    }
    printf("elegidas %ld, fuera del camino %ld, de microfono %ld, sin volumen %ld (habia una en el camino: %ld), manda solo en parte de las salidas %ld, dañados sin caer %ld, fallas %d\n", chosen, off, mic, none, nonePossible, partial, crash, failures);
}
