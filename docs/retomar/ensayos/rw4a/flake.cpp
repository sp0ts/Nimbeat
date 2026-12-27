#include "ht.cpp"
int main(int c, char** v) { char t[] = "/tmp/claude-0/s/419623225895/scratchpad/rw4a/tmpk_XXXXXX"; tmpDir = mkdtemp(t);
    const std::string song = makeFlac("ue_16", refSignal(48000 * 4, 2, 16, 48000), 48000, 16); double worst = 0; int over = 0; const int n = atoi(v[1]);
    for (int i = 0; i < n; ++i) { UsbBench b(song); fakeUsb.silentAt = 100; b.start(); until([&] { return fakeUsb.state == FakeUsb::Silent; }); std::this_thread::sleep_for(std::chrono::milliseconds(100));
        const auto a = std::chrono::steady_clock::now(); b.usb->stop(); const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - a).count(); worst = std::max(worst, ms); over += ms > 2000; }
    printf("espera de 100 ms como en la prueba: %d de %d pasan de 2 s, peor %.0f ms\n", over, n, worst); system(("rm -rf '" + tmpDir + "'").c_str()); }
