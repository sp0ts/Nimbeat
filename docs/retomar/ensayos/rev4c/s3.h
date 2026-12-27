// Arrastre real como lo manda SoundGate: de a una orden, gana la última; un fallo solo cuenta si la barra ya no se movió.
struct Out { double over = -99, reb = 0, rebTo = -99, overMs = 0, total = 0; int orders = 0; bool paused = false; double fin = 0; };
Out drag(UsbAudioOutput& u, Dac& d, double from, double to, double ms) {
    Out o; const double t0 = gNow; auto want = [&](double t) { double x = std::clamp((t - t0) / ms, 0., 1.); return std::round((from + (to - from) * x) * 4) / 4; };
    d.trace.clear(); d.keep = true; const double start = d.real();
    for (;;) { double w = want(gNow); bool ok = u.setVolumeDb(w); ++o.orders; if (want(gNow) != w) continue; if (gNow - t0 < ms) { d.advance(8); if (want(gNow) != w) continue; d.advance(1); continue; } o.paused = !ok; break; }
    o.total = gNow - t0; if (!o.paused) d.advance(3000);
    double low = start; const double ref = std::max(start, std::max(from, to)); 
    for (size_t k = 0; k < d.trace.size(); ++k) { double r = d.trace[k].second; low = std::min(low, r); o.over = std::max(o.over, r - ref); if (r - low > o.reb) { o.reb = r - low; o.rebTo = r; } if (r > ref + .01) o.overMs += k ? std::min(1.0, d.trace[k].first - d.trace[k-1].first) : 0; }
    d.keep = false; o.fin = d.real(); return o;
}
int main() {
    struct K { std::string n; std::function<void(Dac&)> set; };
    std::vector<K> ks;
    for (int L : {0, 60, 120, 160, 200, 300, 500}) ks.push_back({"aplica y contesta con retraso " + std::to_string(L) + " ms", [L](Dac& d) { d.lag = L; }});
    for (int L : {160, 300, 600, 1000}) ks.push_back({"obedece ya; contesta atrasado " + std::to_string(L) + " ms", [L](Dac& d) { d.keep = true; auto h = std::make_shared<std::vector<std::pair<double,double>>>(); d.say = [L, h](double r, double, double now, Dac& d) {
        // el valor real que había hace L ms, de la historia completa
        static std::map<double,double> all; if (now < 5) all.clear(); for (auto& p : d.trace) all[p.first] = p.second; all[now] = r; auto it = all.upper_bound(now - L); return it == all.begin() ? it->second : std::prev(it)->second; }; }});
    ks.push_back({"obedece; contesta la orden anterior", [](Dac& d) { d.say = [](double, double, double, Dac& d) { return d.prevAsked; }; }});
    for (int n : {8, 12}) ks.push_back({"obedece; su respuesta se congela a las " + std::to_string(n), [n](Dac& d) { d.say = [n, c = 0, k = 0.](double r, double, double, Dac&) mutable { if (c++ < n) k = r; return k; }; }});
    ks.push_back({"obedece; contesta cada 10 dB", [](Dac& d) { d.say = [](double r, double, double, Dac&) { return std::round(r / 10) * 10; }; }});
    ks.push_back({"piso real -50", [](Dac& d) { d.floorDb = -50; }});
    ks.push_back({"piso real -50, pasos reales de 6", [](Dac& d) { d.floorDb = -48; d.gran = 6; d.round = 1; }});
    ks.push_back({"redondea arriba a 2, declara 0,5", [](Dac& d) { d.gran = 2; d.round = 1; d.res = 128; }});
    ks.push_back({"rampa 0,03 dB/ms", [](Dac& d) { d.rate = .03; }});
    ks.push_back({"rampa 0,01 dB/ms", [](Dac& d) { d.rate = .01; }});
    printf("%-46s | %-44s | %s\n", "DAC (paso 1 dB; -20 → destino en 0,6 s)", "peor destino: sube sobre -20 / rebote→hasta dB", "ms de más, dura, órdenes, pausada");
    for (int res : {256, 1}) for (auto& k : ks) {
        Out w; double at = 0; int paus = 0, n = 0, reb = 0; double maxT = 0; Out wr; 
        for (double to = -25; to >= -70; to -= 2.5) for (double ms : {150., 600., 2000.}) {
            Dac d; d.res = res; k.set(d); auto u = plug(d);
            // uso previo: unos arrastres suaves
            drag(*u, d, -10, -30, 1500); drag(*u, d, -30, -20, 1000);
            Out o = drag(*u, d, -20, to, ms); ++n; paus += o.paused; reb += o.reb > 3; maxT = std::max(maxT, o.total - ms);
            if (o.over > w.over) { w = o; at = to; } if (o.reb > wr.reb) wr = o;
        }
        printf("%-46s | sobre -20: %5.1f dB %5.0f ms (a %.0f) | rebote %5.1f dB hasta %5.1f en %d/%d | pausa %d | sigue tras soltar %5.0f ms\n", (k.n + (res == 1 ? " [1/256]" : "")).c_str(), w.over, w.overMs, at, wr.reb, wr.rebTo, reb, n, paus, maxT);
    }
}
