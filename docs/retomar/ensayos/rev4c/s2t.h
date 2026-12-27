// Azar: personalidades x órdenes, con la verdad en cada instante.
int main(int argc, char** argv) {
    const int N = argc > 1 ? atoi(argv[1]) : 20000; const int only = argc > 2 ? atoi(argv[2]) : -1;
    struct St { long n = 0, rej = 0, loud = 0, over = 0; double maxOver = 0, atLevel = 0, ms = 0, maxMs = 0, loudMax = 0; int seedRej = -1, seedLoud = -1, seedOver = -1; long tr = 0; double overMs = 0; double loudHi=-999; };
    std::map<std::string, St> all;
    for (int seed = 0; seed < N; ++seed) {
        if (only >= 0 && seed != only) continue;
        std::mt19937 g(seed); auto U = [&](double a, double b) { return a + (b - a) * (g() / 4294967296.0); }; auto I = [&](int n) { return (int)(g() % n); };
        Dac d; d.uac2 = I(2); d.chans = I(3) == 0 ? 2 : 0; d.mn = -256 * (int[]){127, 100, 60, 80}[I(4)]; d.res = (int[]){1, 64, 128, 256, 512}[I(5)];
        d.start = -U(0, 40); d.ctlMs = U(.3, 2); d.rng.seed(seed);
        std::string name; 
        const int real = I(6);
        if (real == 1) { d.gran = (double[]){.5, 1, 1.5, 2, 3}[I(5)]; d.round = I(3) - 1; name = "gran"; }
        else if (real == 2) { d.floorDb = -U(20, 70); name = "piso"; }
        else if (real == 3) { d.rate = std::pow(10, -U(.5, 3)); name = "rampa"; }
        else if (real == 4) { d.lag = U(5, 600); name = "retraso"; }
        else if (real == 5) { d.floorDb = -U(20, 70); d.rate = std::pow(10, -U(.5, 2)); d.gran = I(2) ? 1 : .5; d.round = I(3) - 1; name = "piso+rampa+gran"; }
        else name = "exacto";
        const int say = I(11); double a = U(.3, 3), b = U(-12, 12), D = U(20, 2000), K = -U(0, 60); long fr = 3 + I(20);
        std::vector<std::pair<double,double>> hist;
        switch (say) {
            case 0: name += "|dice real"; break;
            case 1: name += "|dice lo pedido"; d.say = [](double, double t, double, Dac&) { return t; }; break;
            case 2: name += "|escala"; d.say = [a, b](double r, double, double, Dac&) { return a * r + b; }; break;
            case 3: name += "|desfase"; d.say = [b](double r, double, double, Dac&) { return r + b; }; break;
            case 4: name += "|anterior"; d.say = [](double, double, double, Dac& d) { return d.prevAsked; }; break;
            case 5: name += "|atrasado"; d.say = [D](double r, double, double now, Dac& d) { static double z; d.mem[(int)(now)] = r; auto it = d.mem.upper_bound((int)(now - D)); return it == d.mem.begin() ? d.mem.begin()->second : std::prev(it)->second; }; break;
            case 6: name += "|constante"; d.say = [K](double, double, double, Dac&) { return K; }; break;
            case 7: name += "|basura"; d.say = [](double, double, double, Dac& d) { return -(double)(d.rng() % 60); }; break;
            case 8: name += "|real con ruido"; d.say = [](double r, double, double, Dac& d) { return r + (d.rng() % 3 - 1.) * .5; }; break;
            case 9: name += "|se congela"; d.say = [fr, n = 0L, k = 0.](double r, double, double, Dac&) mutable { if (n++ < fr) k = r; return k; }; break;
            case 10: { double g2 = (double[]){1, 3, 5, 10}[I(4)]; name += "|redondeado"; d.say = [g2](double r, double, double, Dac&) { return std::round(r / g2) * g2; }; break; }
        }
        const bool broken = I(4) == 0; if (broken) { d.stuckFrom = U(0, 20000); name = "ROTO " + name; }
        St& s = all[name]; auto u = plug(d);if(only>=0)printf("%s a %.2f b %.2f lag %.0f piso %.0f res %d chans %d mn %d\n",name.c_str(),a,b,d.lag,d.floorDb,d.res,d.chans,d.mn), d.keep=true; if (!u->hasVolume()) continue;
        double v = -U(0, 60); const int mode = I(3);
        for (int k = 0; k < 40; ++k) {
            const double lvl = v; bool ok; double before = d.real(), t0 = gNow;
            d.peak = before; d.sets = d.gets = 0; d.peakMs = 0;
            double goal = std::max(d.apply(std::min(v, 0.)), std::min(v, 0.)) + 0.0; double lim = std::max(before, goal); for (int q = 0; q < 3; ++q) if ((q > 0) == (d.chans > 0)) lim = std::max(lim, d.c[q].target);
            d.limit = lim; if (d.gran > 0) d.limit += d.round >= 0 ? d.gran : 0;
            ok = u->setVolumeDb(v); double ms = gNow - t0; double overMs = d.peakMs, over = d.peak - d.limit;
            s.n++; s.ms += ms; s.maxMs = std::max(s.maxMs, ms); s.tr += d.sets + d.gets;
            if (over > .01) { s.over++; if (over > s.maxOver) { s.maxOver = over; s.atLevel = d.limit; s.overMs = overMs; s.seedOver = seed; } s.loudHi = std::max(s.loudHi, d.limit); }
            if (only >= 0) printf("%2d pide %.2f antes %.2f pico %.2f (%.0f ms encima) ok %d ms %.0f sets %d gets %d real %.2f %s\n", k, v, before, d.peak, overMs, ok, ms, d.sets, d.gets, d.real(), u->volumeJson().c_str());
            const double wait = mode == 0 ? 0 : mode == 1 ? U(0, 40) : U(0, 3000);
            if (!ok || mode == 2) d.advance(ok ? wait : 3000), 0; else d.advance(wait);
            // el volumen al que se queda
            double fin = 0; for (int q = 0; q < 3; ++q) if ((q > 0) == (d.chans > 0)) fin = q <= 1 ? d.c[q].target : std::max(fin, d.c[q].target);
            if(only>=0&&over>1){double q=0,hi=-99;for(size_t z=1;z<d.trace.size();++z)if(d.trace[z].second>d.limit+1){q+=std::min(1.0,d.trace[z].first-d.trace[z-1].first);hi=std::max(hi,d.trace[z].second);}printf("   trazo: %.0f ms por encima, hasta %.1f\n",q,hi);} d.trace.clear();
const double ex = fin - std::max(std::min(v, 0.), d.floorDb > -999 ? std::max(d.floorDb, v) : v);
            const double lo = d.mn / 256.;
            const double tol = std::max({d.gran, d.res > 1 ? d.res / 256. : 0., .02});
            const bool honest = ex <= tol || fin <= lo + .01;
            if (!ok && honest) { s.rej++; if (s.seedRej < 0) s.seedRej = seed; }
            if (ok && !honest) { s.loud++; if (s.seedLoud < 0) s.seedLoud = seed; s.loudMax = std::max(s.loudMax, ex); }
            if (mode < 2 && I(6)) v = std::clamp(v + (I(5) < 3 ? -U(0, 3) : U(0, 3)), -70., 0.); else v = -std::pow(U(0, 1), 1) * 70;
        }
    }
    printf("%-38s %7s %6s %6s %6s %6s %6s %6s %6s %7s %5s %5s\n", "personalidad", "órdenes", "rechz", "fuerte", "maxdB", "sube", "maxdB", "desde", "durms", "ms/ord", "maxms", "tr/o");
    for (auto& [k, s] : all) printf("%-38s %7ld %6ld %6ld %6.1f %6ld %6.2f %6.1f %6.0f %7.1f %5.0f %5.1f  rej#%d loud#%d over#%d nivelmax %.1f\n", k.c_str(), s.n, s.rej, s.loud, s.loudMax, s.over, s.maxOver, s.atLevel, s.overMs, s.ms / s.n, s.maxMs, (double)s.tr / s.n, s.seedRej, s.seedLoud, s.seedOver, s.loudHi);
}
