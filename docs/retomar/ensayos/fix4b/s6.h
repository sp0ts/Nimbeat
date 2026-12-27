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
    printf("sesión de 30 arrastres al azar (−3…−60) con el mismo DAC, 40 sesiones\n");
    struct K { std::string n; std::function<void(Dac&)> set; };
    std::vector<K> ks;
    for (double r : {.1, .05, .03, .02, .01, .005}) for (double f : {-1000., -40.}) for (double g : {0., 1.}) ks.push_back({(f > -999 ? "piso -40, " : "sin piso, ") + std::string("rampa ") + std::to_string((int)(r * 1000)) + " dB/s" + (g ? ", pasos reales 1" : ""), [=](Dac& d) { d.rate = r; d.floorDb = f; d.gran = g; }});
    for (int res : {512, 256, 1}) for (auto& k : ks) {
        static int gr=0; static bool reg=(atexit([]{printf("TOTAL subidas %d\n",gr);}),1); int rises = 0, sess = 0, rej = 0; double over = 0, lvl = -99, ms = 0, stick = 0; int most = 0;
        for (int s = 0; s < 40; ++s) {
            std::mt19937 g(s); auto U = [&](double a, double b) { return a + (b - a) * (g() / 4294967296.0); };
            Dac d; d.res = res; k.set(d); auto u = plug(d); double v = -30; int here = 0;
            for (int i = 0; i < 30; ++i) { double to = -U(3, 60), m = U(150, 2500); Out o = drag(*u, d, v, to, m); rej += o.paused; stick = std::max(stick, o.total - m);
                const double q = d.gran > 0 ? d.gran : 0; if (o.over > q + .3) { ++rises, ++gr; ++here; if (o.over > over) over = o.over; lvl = std::max(lvl, std::max(v, to) + o.over); ms = std::max(ms, o.overMs); } v = to; }
            sess += here > 0; most = std::max(most, here);
        }
        printf("paso %5.3f %-48s sube de más: %2d/40 sesiones, hasta %d veces, %4.1f dB, llega a %5.1f, %4.0f ms | rechazos %d/1200 | pegada %4.0f ms\n", res / 256., k.n.c_str(), sess, most, over, lvl, ms, rej, stick);
    }
}
