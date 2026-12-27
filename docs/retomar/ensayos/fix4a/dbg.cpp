#include "ht.cpp"
int main() { const Parts p{true}; const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
 for (int late = 1; late < 19; ++late) for (int h = -60; h < 0; ++h) { FakeVolumes v; v.ranges = {{-57 * 256, 0, 256}}; v.now[7 << 8] = h * 256; v.late = late; std::string log; auto f = [&](uint8_t a, uint8_t b, uint16_t c, uint16_t i, void* x, uint16_t l) { const int r = v(a, b, c, i, x, l); int16_t q; memcpy(&q, x, 2); if (b != 2) { log += (a == 0x21 ? " SET " : " ") + std::to_string(q / 256.0).substr(0, 6); } return r; };
  UsbAudioOutput out(-1, d.data(), d.size(), f); bool a = out.setVolumeDb(-24.5), b = out.setVolumeDb(-31.5); if (!a || !b) { printf("tarda %d desde %d:%s\n", late, h, log.c_str()); break; } } }
