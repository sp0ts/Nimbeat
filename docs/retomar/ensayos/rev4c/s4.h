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
    // La respuesta se congela en mitad de un arrastre; hasta ahí todo iba bien. Y los de retraso, por niveles.
    printf("--- congelada durante el arrastre, por paso declarado y duración\n");
    for (int res : {256, 128, 512, 1}) for (double ms : {600., 2000., 6000.}) for (double A : {-3., -10., -20., -40.}) {
        Out w; double at = 0; int n = 0, cnt = 0, paus = 0; double span = 0;
        for (double to = A - 5; to >= A - 50; to -= 5) for (int fr = 0; fr < 20; ++fr) {
            Dac d; d.res = res; auto on = std::make_shared<int>(-1); auto k = std::make_shared<double>(0);
            d.say = [on, k](double r, double, double, Dac&) { if (*on < 0) return r; if (*on > 0) { --*on; *k = r; } return *k; };
            auto u = plug(d); drag(*u, d, -45, A, 800); *k = d.real(); *on = 1 + fr * 3;
            Out o = drag(*u, d, A, to, ms); ++n; cnt += o.over > 1; paus += o.paused; if (o.over > w.over) { w = o; at = to; } span = std::max(span, o.overMs);
        }
        printf("paso %5.3f arrastre %4.0f ms desde %3.0f: pasa el nivel de antes en %3d/%d, hasta %4.1f dB (a %.0f), %4.0f ms; pausa %d\n", res / 256., ms, A, cnt, n, w.over, at, span, paus);
    }
    printf("--- retraso (aplica y contesta de verdad, pero tarde)\n");
    for (int res : {256, 1}) for (int L : {140, 155, 170, 250, 400}) for (double A : {0., -3., -10., -20., -40.}) {
        Out w; int n = 0, cnt = 0; double span = 0; int again = 0;
        for (double to = A - 5; to >= A - 50; to -= 5) for (double ms : {150., 600., 2000.}) {
            Dac d; d.res = res; d.lag = L; auto u = plug(d); 
            drag(*u, d, -30, A, 800);
            Out o = drag(*u, d, A, to, ms); ++n; cnt += o.over > 1; if (o.over > w.over) w = o; span = std::max(span, o.overMs);
            drag(*u, d, to, A, ms); again += drag(*u, d, A, to, ms).over > 1;
        }
        printf("paso %5.3f retraso %3d desde %3.0f: %2d/%d, hasta %4.1f dB, %4.0f ms; se repite en %d\n", res / 256., L, A, cnt, n, w.over, span, again);
    }
}
