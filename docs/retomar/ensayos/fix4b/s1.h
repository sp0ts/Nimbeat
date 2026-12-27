// Medir 4: arrastres con DAC sanos.
int main() {
    struct K { const char* n; std::function<void(Dac&)> set; };
    std::vector<K> ks = {
        {"sano, paso 1 dB, maestro", [](Dac& d) {}},
        {"sano, paso 1/256 declarado, 0,5 real", [](Dac& d) { d.res = 1; d.gran = .5; }},
        {"sano, 2 canales, 0,5 dB", [](Dac& d) { d.chans = 2; d.res = 128; }},
        {"sano UAC1", [](Dac& d) { d.uac2 = false; }},
        {"rampa 0,1 dB/ms", [](Dac& d) { d.rate = .1; }},
        {"rampa 0,03 dB/ms", [](Dac& d) { d.rate = .03; }},
        {"redondea arriba a 2 dB, declara 0,5", [](Dac& d) { d.res = 128; d.gran = 2; d.round = 1; }},
        {"redondea arriba a 1 dB, declara 0,25", [](Dac& d) { d.res = 64; d.gran = 1; d.round = 1; }},
        {"redondea cerca a 3 dB, declara 0,5", [](Dac& d) { d.res = 128; d.gran = 3; }},
        {"piso real -60 (declara -127)", [](Dac& d) { d.floorDb = -60; d.res = 128; }},
        {"respuesta tarda 100 ms", [](Dac& d) { d.lag = 100; }},
        {"escala x0,5", [](Dac& d) { d.say = [](double r, double, double, Dac&) { return r * .5; }; }},
        {"desfase +6 (tope 0)", [](Dac& d) { d.say = [](double r, double, double, Dac&) { return std::min(0., r + 6); }; }},
        {"constante", [](Dac& d) { d.say = [](double, double, double, Dac&) { return -20.; }; }},
    };
    printf("%-40s %8s %8s %8s %8s %8s %6s %7s %6s\n", "DAC (arrastre 60 pasos -6→-66→-6)", "transf", "x orden", "ms tot", "ms/ord", "ms max", "falla", "exceso", "caida");
    for (auto& k : ks) {
        Dac d; k.set(d); auto u = plug(d);
        order(*u, d, -6);
        int tr = 0, bad = 0, n = 0; double ms = 0, mx = 0, over = 0, dip = 0;
        for (int i = 0; i <= 120; ++i) { double v = -6 - 0.97 * (i <= 60 ? i : 120 - i); Res r = order(*u, d, v); ++n; tr += r.sets + r.gets; ms += r.ms; mx = std::max(mx, r.ms); bad += !r.ok; over = std::max(over, r.over);}
        printf("%-40s %8d %8.1f %8.0f %8.1f %8.0f %6d %7.2f\n", k.n, tr, tr / (double)n, ms, ms / n, mx, bad, over);
    }
}
