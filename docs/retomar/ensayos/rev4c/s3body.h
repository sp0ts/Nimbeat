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
