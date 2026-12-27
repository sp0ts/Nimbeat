import sys
base='/tmp/claude-0/s/419623225895/scratchpad/pr4a/base/engine/src/test/cpp/host_tests.cpp'
new='/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp'
n=open(new).read(); b=open(base).read()
def cut(s): return s[:s.index('\nint main() {')]
ask=n[n.index('// Android llama al callback pidiendo cuadros'):n.index('static void testAAudioDies()')]
tr=n[n.index('// La pista de Android del Quad DAC, de mentira'):n.index('static void testDirectStumbles()')]
b=cut(b).replace('#include "output/UsbAudioOutput.h"\n','#include "output/AAudioOutput.h"\n#include "output/DirectOutput.h"\n#include "output/UsbAudioOutput.h"\n',1)+'\n'+ask+tr
m=r'''
static uint64_t fnv(const void* p, size_t n, uint64_t h = 1469598103934665603ull) { for (size_t i = 0; i < n; ++i) h = (h ^ ((const uint8_t*)p)[i]) * 1099511628211ull; return h; }
int main() {
  char tmpl[] = "/tmp/nimbeat_cmpXXXXXX"; tmpDir = mkdtemp(tmpl);
  std::map<std::string, std::string> songs;
  for (int rate : {44100, 48000, 96000}) for (int bits : {16, 24}) songs["flac" + std::to_string(bits) + "/" + std::to_string(rate)] = makeFlac("c" + std::to_string(rate) + "_" + std::to_string(bits), refSignal(rate, 2, bits, rate), rate, bits);
  writeFile(tmpDir + "/s.wav", makeWav(refSignal(48000, 2, 16, 48000), 2, 48000, 16));
  if (!ffmpegConvert(tmpDir + "/s.wav", tmpDir + "/s.mp3", "-c:a libmp3lame -b:a 192k")) return 1;
  songs["mp3"] = tmpDir + "/s.mp3";
  { const int fd = makeDsf(4096 * 40); std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END)); if (pread(fd, raw.data(), raw.size(), 0) < 0) return 1; writeFile(tmpDir + "/s.dsf", raw); songs["dsf"] = tmpDir + "/s.dsf"; }
  const std::vector<uint32_t> hi = {44100, 48000, 88200, 96000, 176400};
  const FakeModel q11{"Q11", {{32, 4, hi}, {24, 3, hi}, {16, 2, hi}, {32, 4, {88200}, true}}}, uac1{"UAC1", {{16, 2, kUsual}, {24, 3, kUsual}}, false};
  for (auto& [name, path] : songs) for (const FakeModel* m : {&q11, &uac1}) for (int way = 0; way < 6; ++way) {
    CableWay w; if (way == 1) w.mode = DsdMode::NativeMsbFirst; if (way == 2) w.mode = DsdMode::NativeLsbFirst; if (way == 3) w.volume = 0.5; if (way == 4) w.eq = true; if (way == 5) w.dsdToPcm = true;
    CableRun r = playToDac(*m, {path}, w);
    printf("USB %s %s %d: %d bits %u Hz %zu muestras %016llx cola %zu %s\n", m->name, name.c_str(), way, r.bits, r.rate, r.samples.size(), (unsigned long long)fnv(r.samples.data(), r.samples.size() * 4), r.tail.size(), r.error.c_str());
  }
  { CableRun r = playToDac(q11, {songs["flac24/48000"], songs["mp3"], songs["flac16/48000"]}, {}); printf("USB cadena %zu %016llx\n", r.samples.size(), (unsigned long long)fnv(r.samples.data(), r.samples.size() * 4)); }
  for (auto& [name, path] : songs) for (int way = 0; way < 3; ++way) {
    auto openIt = [&](Engine& e) { int fd = open(path.c_str(), O_RDONLY); e.openFile(fd, 0); close(fd); if (way == 1) e.setVolume(0.3); if (way == 2) { e.setDsp(eqOf({{EqType::Peak, 1000, 3, 1}}, -3)); e.setReplayGain(1, -3, true); }
      std::string err; OutputCaps c; c.rates = {44100, 48000, 88200, 96000, 176400, 192000}; c.dsdToPcm = true; return e.prepare(DsdMode::DoP, c, err); };
    auto ready = [](Engine& e, size_t n) { while (true) { std::string st = e.statsJson(); if (statNum(st, "buffered") >= n || has(st, "\"eof\":true")) return; std::this_thread::sleep_for(std::chrono::microseconds(200)); } };
    for (Container c : {Container::S16, Container::S24Packed, Container::S32, Container::Float}) {
      Engine e; if (!openIt(e)) return 2; AAudioOutput out(0, c); std::string err; if (!out.start(&e, err)) return 3;
      uint64_t h = 1469598103934665603ull; std::vector<uint8_t> b; size_t n = 0; int r = 0, k = 0;
      while (r == 0) {
        if (++k == 20) { e.setPaused(true); } if (k == 23) e.setPaused(false);                       // pausa y vuelta
        if (k == 40) { e.seek(0, 0.25); std::this_thread::sleep_for(std::chrono::milliseconds(80)); }  // salto
        ready(e, 480); r = askAAudio(b, 480); h = fnv(b.data(), b.size(), h); n += b.size(); }
      printf("AAudio %s c%d %d: %zu bytes %016llx\n", name.c_str(), (int)c, way, n, (unsigned long long)h); out.stop();
    }
    fakeTrack.clear(); Engine e; if (!openIt(e)) return 4; fakeTrack.engine = &e; DirectOutput out; std::string err, why; if (!out.start(&e, err, why)) { printf("Quad %s: %s\n", name.c_str(), err.c_str()); continue; }
    while (out.running()) std::this_thread::sleep_for(std::chrono::milliseconds(1)); out.stop();
    printf("Quad %s %d: %zu bytes %016llx\n", name.c_str(), way, fakeTrack.got.size(), (unsigned long long)fnv(fakeTrack.got.data(), fakeTrack.got.size()));
  }
  if (system(("rm -rf '" + tmpDir + "'").c_str())) {} fprintf(stderr, "%d fallos\n", failures); return 0;
}
'''
open('cmpb/main.cpp','w').write(b+m); open('cmpn/main.cpp','w').write(cut(n)+m)
