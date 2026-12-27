#include "ht.cpp"
int main() {
    char t[] = "/tmp/claude-0/s/419623225895/scratchpad/fix4a/tmpx_XXXXXX"; tmpDir = mkdtemp(t);
    const Parts p{true}; const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
    // la misma escala a la mitad de la prueba existente (-24..0, 1 dB, arranca en -20), con otro orden de la barra
    for (int res : {256, 384}) { FakeVolumes v; v.ranges = {{-24 * 256, 0, (int16_t)res}}; v.now[7 << 8] = -20 * 256; v.says = [](int x) { return x / 2; }; UsbAudioOutput out(-1, d.data(), d.size(), std::ref(v));
        for (double a : {-20.0, -8.0, res == 256 ? -1.0 : -1.5, -20.0, -20.0, -12.0, -3.0}) { const bool ok = out.setVolumeDb(a); printf("mitad, paso %.1f: pide %.1f -> %s (de verdad %.1f)\n", res / 256.0, a, ok ? "acepta" : "RECHAZA", v.now[7 << 8] / 256.0); } }
    for (int s : {0}) { FakeVolumes v; v.ranges = {{-127 * 256, 0, 256}}; v.now[7 << 8] = -30 * 256; v.applies = [](int x) { return std::max(x, -90 * 256); }; UsbAudioOutput out(-1, d.data(), d.size(), std::ref(v)); const bool x = out.setVolumeDb(-40), y = out.setVolumeDb(-200), z = out.setVolumeDb(-95); printf("piso real -90: -40 %d, barra en 0 %d, -95 %d\n", x, y, z); return 0; }
    // detener justo después de que el DAC deja de responder, y con uno que solo deja de contestar órdenes
    const std::string song = makeFlac("x16", refSignal(48000 * 20, 2, 16, 48000), 48000, 16);
    for (int waitMs : {0, 10, 25, 60}) { UsbBench b(song); fakeUsb.silentAt = 100; b.start(); until([&] { return fakeUsb.state == FakeUsb::Silent; }); usleep(waitMs * 1000); const auto a = std::chrono::steady_clock::now(); b.usb->stop(); printf("mudo hace %d ms: detener %.0f ms\n", waitMs, std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - a).count()); }
    system(("rm -rf '" + tmpDir + "'").c_str());
}
