#include "ht.cpp"
static unsigned long long h(const void* p, size_t n) { unsigned long long x = 1469598103934665603ull; auto* b = (const uint8_t*)p; for (size_t i = 0; i < n; ++i) x = (x ^ b[i]) * 1099511628211ull; return x; }
static void usbCase(const char* what, FakeModel m, const std::vector<std::string>& songs, CableWay w = {}, int gone = 0) {
    fakeUsb.packetHash = 0;
    CableRun r = playToDac(m, songs, w);
    // la cola tras el final varía según cuándo se nota el fin: solo se compara la música
    printf("USB %-34s err='%s' bits %d rate %u n %zu hash %016llx tail0 %d %s\n", what, r.error.c_str(), r.bits, r.rate, r.samples.size(), h(r.samples.data(), r.samples.size() * 4),
        (int)std::all_of(r.tail.begin(), r.tail.end(), [](int v) { return v == 0; }), has(r.stats, "\"clips\":0") ? "" : "clips");
}
int main() {
    char tmpl[] = "/tmp/claude-0/s/419623225895/scratchpad/rw4a/tmp_XXXXXX"; tmpDir = mkdtemp(tmpl);
    auto file = [](const char* n, int fd) { std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END)); (void)!pread(fd, raw.data(), raw.size(), 0); close(fd); writeFile(tmpDir + "/" + n, raw); return tmpDir + "/" + n; };
    const std::string dsf = file("a.dsf", makeDsf(4096 * 50 + 1000)), dff = file("a.dff", makeDff(4096 * 50 + 1000));
    std::map<std::string, std::string> f;
    for (int rate : {44100, 48000, 88200, 96000, 192000, 384000}) for (int bits : {16, 24}) f[std::to_string(rate) + "/" + std::to_string(bits)] = makeFlac("b" + std::to_string(rate) + "_" + std::to_string(bits), refSignal(rate, 2, bits, rate), rate, bits);
    writeFile(tmpDir + "/m.wav", makeWav(refSignal(60000, 2, 16, 44100), 2, 44100, 16));
    const std::string mp3 = tmpDir + "/m.mp3", ogg = tmpDir + "/m.ogg", opus = tmpDir + "/m.opus";
    ffmpegConvert(tmpDir + "/m.wav", mp3, "-c:a libmp3lame -b:a 192k"); ffmpegConvert(tmpDir + "/m.wav", ogg, "-c:a libvorbis -q:a 5"); ffmpegConvert(tmpDir + "/m.wav", opus, "-c:a libopus -b:a 128k");
    const std::vector<uint32_t> many = {44100, 48000, 96000, 192000, 384000};
    std::vector<FakeModel> models = {{"16/24/32", {{16, 2, many, false, 248}, {24, 3, many, false, 372}, {32, 4, many, false, 496}}}, {"24/4", {{24, 4, many}}},
        {"uac1", {{16, 2, {44100, 48000, 96000}}, {24, 3, {44100, 48000, 96000}}}, false}, {"asinc", {{24, 3, many}, {32, 4, many}}, true, true}, {"asinc4", {{24, 3, many}, {32, 4, many}}, true, true, 4}};
    for (auto& m : models) {
        for (auto& [n, p] : f) usbCase((std::string(m.name) + " FLAC " + n).c_str(), m, {p}, {.reduce = true});
        usbCase((std::string(m.name) + " MP3").c_str(), m, {mp3}); usbCase((std::string(m.name) + " OGG").c_str(), m, {ogg}); usbCase((std::string(m.name) + " OPUS").c_str(), m, {opus});
        usbCase((std::string(m.name) + " DSD>PCM").c_str(), m, {dsf}, {.dsdToPcm = true});
        usbCase((std::string(m.name) + " vol 0.3").c_str(), m, {f["44100/16"]}, {.volume = 0.3});
        usbCase((std::string(m.name) + " eq").c_str(), m, {f["44100/16"]}, {.eq = true});
        usbCase((std::string(m.name) + " cadena").c_str(), m, {f["48000/24"], f["48000/24"], f["48000/16"]});
    }
    const std::vector<uint32_t> dop = {176400, 352800, 88200};
    for (const std::string& s : {dsf, dff}) {
        usbCase("DoP", {"dop", {{24, 3, dop}}}, {s}); usbCase("DoP async 32", {"dop", {{32, 4, dop}}, true, true}, {s}); usbCase("DoP cadena", {"dop", {{24, 3, dop}}}, {s, s, s});
        usbCase("DSD nativo", {"raw", {{32, 4, dop, true}}}, {s}, {.mode = DsdMode::NativeMsbFirst}); usbCase("DSD nativo cadena", {"raw", {{32, 4, dop, true}}}, {s, s}, {.mode = DsdMode::NativeMsbFirst});
    }
    // AAudio y Quad DAC
    std::vector<std::pair<std::string, std::string>> all(f.begin(), f.end()); all.push_back({"mp3", mp3}); all.push_back({"ogg", ogg}); all.push_back({"dsf", dsf});
    for (auto& [n, p] : all) {
        for (const Container c : {Container::Float, Container::S16, Container::S24Packed, Container::S32}) {
            Engine e; const int fd = open(p.c_str(), O_RDONLY); e.openFile(fd, 0); close(fd); std::string err;
            OutputCaps caps; caps.dsdToPcm = n == "dsf";
            if (!e.prepare(DsdMode::DoP, caps, err)) { printf("AA %s: %s\n", n.c_str(), err.c_str()); continue; }
            AAudioOutput out(0, c);
            if (!out.start(&e, err)) { printf("AA start %s\n", err.c_str()); continue; }
            std::vector<uint8_t> b, sent; 
            for (;;) { until([&] { const std::string st = e.statsJson(); return has(st, "\"eof\":true") || statNum(st, "buffered") > 1000; }); const int r = askAAudio(b, 480); sent.insert(sent.end(), b.begin(), b.end()); if (r != AAUDIO_CALLBACK_RESULT_CONTINUE) break; }
            out.stop();
            printf("AA %s/%d n %zu hash %016llx\n", n.c_str(), (int)c, sent.size(), h(sent.data(), sent.size()));
        }
        fakeTrack.clear(); Engine e; const int fd = open(p.c_str(), O_RDONLY); e.openFile(fd, 0); close(fd); std::string err, reason;
        OutputCaps caps; caps.dsdToPcm = n == "dsf"; caps.rates = {44100, 48000, 96000, 192000};
        if (!e.prepare(DsdMode::DoP, caps, err)) { printf("QD %s: %s\n", n.c_str(), err.c_str()); continue; }
        fakeTrack.engine = &e; until([&] { const std::string st = e.statsJson(); return has(st, "\"eof\":true") || statNum(st, "buffered") > 40000; }); DirectOutput out; if (!out.start(&e, err, reason)) { printf("QD start %s\n", err.c_str()); continue; }
        until([&] { return !out.running(); }); out.stop();
        printf("QD %s n %zu hash %016llx\n", n.c_str(), (size_t)statNum(e.statsJson(), "underruns"), h(fakeTrack.got.data(), fakeTrack.got.size()));
    }
    printf("fallas %d\n", failures);
    system(("rm -rf '" + tmpDir + "'").c_str());
}
