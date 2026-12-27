#include "ht.cpp"
#include <random>
static int db(double v) { return (int)std::lround(v * 256); }
int main() {
    const Parts p{true};
    const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
    auto seq = [&](const char* what, FakeVolumes dac, std::vector<double> asks, int first = -999) {
        if (first != -999) dac.now[7 << 8] = first * 256;
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        printf("%s\n", what);
        for (double a : asks) { dac.sets.clear(); bool ok = out.setVolumeDb(a); printf("   pide %.2f -> %s, de verdad %.2f dB, %d ordenes. %s\n", a, ok ? "ACEPTA" : "RECHAZA", dac.now[7 << 8] / 256.0, dac.sets[7], out.volumeJson().c_str()); }
    };
    for (int res : {1, 16, 128, 256, 512}) {
        FakeVolumes v; v.ranges = {{-60 * 256, 0, (int16_t)res}}; v.says = [](int x) { return x / 2; };
        seq(("GET_CUR en otra escala (la mitad), paso " + std::to_string(res)).c_str(), v, {-30, -10, -2, -1, -0.5, -30, -10}, 0);
    }
    { FakeVolumes v; v.ranges = {{-60 * 256, 0, 1}}; v.says = [](int x) { return x * 3 / 4; }; seq("GET_CUR = 3/4, paso 1", v, {-30, -10, -6, -40, -20}, 0); }
    { FakeVolumes v; v.ranges = {{-60 * 256, 0, 256}}; auto last = std::make_shared<std::pair<int,int>>(0, 0); v.applies = [last](int x) { last->first = last->second; last->second = x; return x; }; v.says = [last](int) { return last->first; }; seq("GET_CUR contesta la orden anterior, paso 1 dB", v, {-20, -21, -22, -23, -10, -40, -39, -30}, 0); }
    { FakeVolumes v; v.ranges = {{-127 * 256, 0, 256}}; v.applies = [](int x) { return std::max(x, -90 * 256); }; seq("El piso real es -90 y declara -127", v, {-30, -40, -89, -95, -127, -200}, 0); }
    { FakeVolumes v; v.ranges = {{-100 * 256, 0, 256}}; v.applies = [](int x) { return -(int)(std::floor(-x / 1024.0) * 1024); }; seq("Paso real 4 dB hacia arriba, declara 1", v, {-30, -33, -47, -99}, 0); }
    // dos salidas, cada una con su volumen
    for (bool v2 : {true, false}) {
        const Parts q{v2};
        const Bytes dd = q.device({q.in(2, 0x0101), q.volume(7, 2), q.volume(9, 2), q.out(8, 0x0301, 7), q.out(10, 0x0302, 9)}, {2});
        FakeVolumes v; v.v2 = v2; UsbAudioOutput out(-1, dd.data(), dd.size(), std::ref(v)); const bool ok = out.hasVolume() && out.setVolumeDb(-40);
        printf("Dos salidas con su propia unidad: volumen=%d ordena a 7:%d (parlante) 9:%d (audifonos). 9 queda en %.1f dB. %s\n", ok, v.sets[7], v.sets[9], v.now[9 << 8] / 256.0, out.volumeJson().c_str());
    }
    // honesto al azar: si acepta, nunca más fuerte que lo pedido + un paso
    std::mt19937 r(7); int n = 0, bad = 0, rej = 0; double worst = -99;
    for (int k = 0; k < 20000; ++k) {
        FakeVolumes v; const int mn = -(int)(r() % 120 + 5) * 256 + (int)(r() % 256), step = r() % 4 ? (int)(r() % 1024 + 1) : 1; int mx = r() % 3 ? 0 : (int)(r() % 4000) - 2000; if (mx <= mn) mx = mn + 100;
        v.ranges = {{(int16_t)mn, (int16_t)mx, (int16_t)step}};
        const int real = r() % 2 ? step : (int)(r() % 1500 + 1); const int mode = r() % 3;
        v.applies = [=](int x) { double q = (double)(x - mn) / real; int y = mn + (int)((mode == 0 ? std::floor(q) : mode == 1 ? std::ceil(q) : std::round(q)) * real); return std::min(y, mx); };
        v.now[7 << 8] = mx; UsbAudioOutput out(-1, d.data(), d.size(), std::ref(v));
        for (int j = 0; j < 6; ++j) { const double a = -(double)(r() % 13000) / 100; ++n; const bool ok = out.setVolumeDb(a); const double got = v.now[7 << 8] / 256.0, lim = std::max(a, mn / 256.0); if (ok) worst = std::max(worst, got - lim); else ++rej; if (ok && has(out.volumeJson(), "\"confirmed\":true") && got > lim + std::max(step, 1) / 256.0 + (step == 1 ? 3 : 0) + 0.01) ++bad; }
    }
    printf("Azar honesto: %d ordenes, %d aceptadas por encima del tope, %d rechazadas, exceso max %.2f dB\n", n, bad, rej, worst);
    // bloqueo: volumen que se mueve despacio mientras alguien detiene
    {
        const std::string t = "/tmp/claude-0/s/419623225895/scratchpad/fix4a/tmpv"; system(("mkdir -p " + t).c_str()); tmpDir = t;
        const std::string song = makeFlac("v16", refSignal(48000 * 20, 2, 16, 48000), 48000, 16);
        FakeModel m{"vol", {{16, 2, {48000}}}, false, false, 1, false, {}, 1, 1, -1, {7}};
        const Parts q{false}; const Bytes dd = q.device({q.in(2, 0x0101), q.volume(7, 2), q.out(8, 0x0302, 7)}, {2});
        FakeVolumes v; v.v2 = false; v.ranges = {{-60 * 256, 0, 256}};
        UsbBench b(song, m); fakeUsb.volume = std::ref(v); fakeUsb.impatient = true;
        b.usb = std::make_unique<UsbAudioOutput>(b.fd, dd.data(), dd.size());
        printf("start %d\n", b.start()); std::mutex lock;
        printf("primera %d %s\n", b.usb->setVolumeDb(-3), b.usb->volumeJson().c_str());
        v.applies = [&](int) { return v.now[7 << 8]; }; v.says = [n = 0](int) mutable { return -3 * 256 + (++n % 2) * 1; };   // se sigue moviendo
        std::atomic<bool> in{false}; std::thread th([&] { std::lock_guard g(lock); in = true; const auto a = std::chrono::steady_clock::now(); const bool ok = b.usb->setVolumeDb(-40); printf("orden: %d en %.2f s\n", ok, std::chrono::duration<double>(std::chrono::steady_clock::now() - a).count()); });
        while (!in) usleep(100); usleep(50000); const auto a = std::chrono::steady_clock::now(); b.e.hurryUp(); { std::lock_guard g(lock); b.usb->stop(); b.e.stop(); } printf("Detener espero %.2f s\n", std::chrono::duration<double>(std::chrono::steady_clock::now() - a).count()); th.join();
        system(("rm -rf " + t).c_str());
    }
}
