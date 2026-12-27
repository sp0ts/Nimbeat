// Transferencias a DAC sanos, una por una.
int main() {
  for (bool v2 : {true, false}) for (int ch : {0, 2}) for (int res : {1, 64, 128, 256, 512}) for (int gran : {0, 1}) {
    Dac d; d.uac2 = v2; d.chans = ch; d.res = res; d.gran = gran ? .5 : 0; d.round = 0; gNow = 0; for (auto& x : d.c) x.target = x.from = x.askedDb = d.start;
    auto b = desc(v2, ch); UsbAudioOutput u(-1, b.data(), b.size(), [&](uint8_t t, uint8_t r, uint16_t v, uint16_t i, void* p, uint16_t l) { int n = d.io(t, r, v, i, p, l); printf("%02x %02x %04x %04x %d", t, r, v, i, n); for (int k = 0; k < std::max(n, 0); ++k) printf(" %02x", ((uint8_t*)p)[k]); puts(""); return n; });
    std::mt19937 g(res); for (int k = 0; k < 400; ++k) { double v = k % 3 ? -(double)(g() % 280) / 4 : -200.0 * (k % 7 == 0) - (g() % 61); bool ok = u.setVolumeDb(v); printf("%.2f ok %d %s\n", v, ok, u.volumeJson().c_str()); }
  } }
