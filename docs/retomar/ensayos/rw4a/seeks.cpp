// Saltos, pausas, silencios, cambios de canción al azar, con archivos cortados y lecturas que fallan. Cada muestra dice su pista y su cuadro:
// lo que se oye tiene que ser lo que dice la posición. Mudo: ceros tras la rampa y sin saltos bruscos. DoP: marcadores alternados siempre.
#include "ht.cpp"
#include <random>
static const int kRate = 48000; static const size_t kLen = 48000 * 6;
static std::vector<int32_t> coded(int id) { std::vector<int32_t> v; for (size_t i = 0; i < kLen; ++i) { v.push_back((int32_t)(i % (1 << 22)) + 1); v.push_back((id + 1) * 65536 + (int)(i >> 8 & 0xFFFF) % 60000 + 1); } return v; }
static std::map<int,long> offs;
int main(int argc, char** argv) {
    const int seed = argc > 1 ? atoi(argv[1]) : 1, rounds = argc > 2 ? atoi(argv[2]) : 40;
    std::mt19937 r(seed); char tmpl[] = "/tmp/claude-0/s/419623225895/scratchpad/rw4a/tmps_XXXXXX"; tmpDir = mkdtemp(tmpl);
    const char* fm[] = {"flac -c:a flac", "tta -c:a tta", "wv -c:a wavpack", "aiff -c:a pcm_s24be", "w64 -c:a pcm_s24le", "m4a -c:a alac", "wav"};
    std::vector<std::string> whole, cut; std::vector<std::vector<int32_t>> refs;
    for (int i = 0; i < 7; ++i) { refs.push_back(coded(i)); const std::string wav = tmpDir + "/s" + std::to_string(i) + ".wav"; writeFile(wav, makeWav(refs[i], 2, kRate, 24)); std::string a = fm[i], ext = a.substr(0, a.find(' ')), path = wav; if (i < 6) { path = tmpDir + "/s" + std::to_string(i) + "." + ext; if (!ffmpegConvert(wav, path, a.substr(ext.size() + 1))) printf("no convierte %s\n", ext.c_str()); } whole.push_back(path); cut.push_back(cutFile(path, 0.35, "c" + std::to_string(i))); }
    const size_t dbytes = 4096 * 300; std::string dsd[2] = {tmpDir + "/x.dsf", tmpDir + "/x.dff"}, dsdc[2];
    for (int i = 0; i < 2; ++i) { const int fd = i ? makeDff(dbytes) : makeDsf(dbytes); std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END)); (void)!pread(fd, raw.data(), raw.size(), 0); close(fd); writeFile(dsd[i], raw); dsdc[i] = cutFile(dsd[i], 0.35, "xc" + std::to_string(i)); }
    long checked = 0, bad = 0, seeks = 0, missed = 0, muted = 0, jumps = 0, badMute = 0, badMark = 0, badDsd = 0, badClick = 0, chained = 0, stuck = 0;
    for (int k = 0; k < rounds; ++k) {
        faults.clear(); const bool dsdMode = r() % 3 == 0; std::string err;
        auto pick = [&]() { const int i = r() % (dsdMode ? 2 : 7); const bool c = r() % 2; return std::pair<int, std::string>{i, dsdMode ? (c ? dsdc[i] : dsd[i]) : (c ? cut[i] : whole[i])}; };
        std::map<int, int> kind; int next = 0; auto [i0, p0] = pick(); kind[0] = i0; std::map<int, std::string> pathOf{{0, p0}};
        Engine e; { const int fd = open(p0.c_str(), O_RDONLY); e.openFile(fd, 0); close(fd); } if (r() % 3 == 0) e.setMuted(true); if (r() % 4 == 0) { const double at = (r() % 600) / 100.0; e.seek(0, at); }
        if (!e.prepare(DsdMode::DoP, err)) { printf("no prepara %s: %s\n", p0.c_str(), err.c_str()); continue; } e.setOutputBits(24, 24);
        bool mute = e.muted(), pause = false; long since = 0, sinceMute = 1 << 20; double prevPos = -1; int prevTrack = -1, marker = -1; std::vector<int32_t> last(2, 0); int idle = 0; std::string log = p0;
        for (int step = 0; step < 900; ++step) {
            const int what = r() % 40;
            const std::string now = e.statsJson(); const int heard = (int)statNum(now, "trackId");
            if (what == 0) { const double to = (r() % 620) / 100.0; if (r() % 3 == 0) { faults.read = inodeOf(pathOf[heard]); faults.failRead = 1 + r() % 6; faults.reads = 0; faults.failRun = 1 + r() % 12; faults.slowMs = r() % 4; } if (e.seek(heard, to)) { ++seeks; since = 0; log += " s" + std::to_string(to); } }
            else if (what == 1) { mute = !mute; e.setMuted(mute); sinceMute = 0; log += mute ? " M" : " m"; }
            else if (what == 2) { pause = !pause; e.setPaused(pause); since = 0; log += pause ? " P" : " p"; }
            else if (what == 3 && !has(now, "\"hasNext\":true")) { auto [i, p] = pick(); kind[++next] = i; pathOf[next] = p; e.setNext(decoderFor(p), next); log += " n:" + p.substr(p.rfind('/')); }
            else if (what == 4 && r() % 4 == 0) { auto [i, p] = pick(); auto d = decoderFor(p); kind[++next] = i; pathOf[next] = p; if (e.jump(d, next)) { ++jumps; since = 0; log += " j:" + p.substr(p.rfind('/')); } }
            if (r() % 3 == 0) usleep(r() % 3000); else { for (int t = 0; t < 200; ++t) { const std::string s = e.statsJson(); if (statNum(s, "buffered") > 2000 || has(s, "\"eof\":true")) break; usleep(300); } }
            const size_t n = 32 + r() % 700; std::vector<int32_t> b(n * 2); const std::string pre = e.statsJson(); const size_t got = e.pull(b.data(), n); const std::string st = e.statsJson();
            const int track = (int)statNum(st, "trackId"); const double posf = statNum(st, "position") * kRate; const bool seeking = has(st, "\"seeking\":true") || has(pre, "\"seeking\":true");
            if (track != prevTrack) { if (prevTrack >= 0) ++chained; }
            const double pp = statNum(pre, "position"), ps = statNum(st, "position");
            if (seeking || std::fabs(ps - pp - (dsdMode ? got / 176400.0 : got / (double)kRate)) > 2e-5) since = 0; else since += got; sinceMute += n; prevPos = posf; prevTrack = track;
            if (dsdMode) {
                for (size_t f = 0; f < n; ++f) { const int m = (uint32_t)b[2 * f] >> 24, m2 = (uint32_t)b[2 * f + 1] >> 24; if (m != m2 || (marker >= 0 && m == marker) || (m != 0x05 && m != 0xFA)) ++badMark; marker = m; }
                if (mute) { for (auto v : b) if ((v & 0xFFFFFF) != 0x696900) ++badMute; ++muted; }
                else if (got == n && since >= (long)n && !seeking) { const size_t end = (size_t)std::llround(ps * 176400); ++checked; int best = -9; for (int o = -1; o <= 1 && best == -9; ++o) { bool same = true; for (size_t f = 0; f < got && same; ++f) for (int c = 0; c < 2; ++c) { const size_t q = 2 * (end - got + f + o); same &= ((uint32_t)b[2 * f + c] & 0xFFFFFF) == ((uint32_t)dsdByte(c, q) << 16 | (uint32_t)dsdByte(c, q + 1) << 8); } if (same) best = o; } offs[best]++; if (best == -9) { ++badDsd; if (badDsd < 4) fprintf(stderr, "DSD distinto ronda %d paso %d\n %s\n", k, step, log.c_str()); } }
            } else {
                if (mute && sinceMute > 480 + 2 * (long)n) { ++muted; for (auto v : b) if (v) { ++badMute; break; } }
                if (!mute && sinceMute > 1000 + (long)n && got == n && since > 1000 + (long)n && !seeking) {
                    const long end = std::lround(posf); ++checked; const auto& ref = refs[kind[track]]; bool ok = end >= 0 && end <= (long)kLen;
                    if (ok) for (int c = 0; c < 2 && ok; ++c) ok = std::abs((b[2 * (n - 1) + c] >> 8) - ref[2 * (end - 1) + c]) <= (kind[track] == 2);
                    if (!ok) { ++bad; if (bad < 6) fprintf(stderr, "L %d/%d R %d/%d mute %d vol %s\n", b[2*(n-1)], ref[2*(end-1)]*256, b[2*(n-1)+1], ref[2*(end-1)+1]*256, mute, e.signalJson(e.source()).c_str()), fprintf(stderr, "ronda %d paso %d: pista %d (%s) dice cuadro %ld y suena %d de la pista %d\n %s\n", k, step, track, pathOf[track].c_str(), end, (b[2 * (n - 1)] >> 8) - 1, (b[2 * (n - 1) + 1] >> 24) - 1, log.c_str()); }
                }
            }
            if (has(st, "\"finished\":true") || e.finished()) break;
            if (got == 0 && !pause && !has(st, "\"eof\":true")) { if (++idle > 400) { ++stuck; fprintf(stderr, "atascado %s\n", log.c_str()); break; } usleep(1000); } else idle = 0;
        }
        missed += (long)statNum(e.statsJson(), "missedSeeks"); e.stop();
    }
    printf("semilla %d: comprobados %ld, distintos %ld (DSD %ld), saltos %ld (no logrados %ld), cambios %ld, encadenes %ld, mudo %ld con %ld malos, marcadores malos %ld, atascos %ld, fallas %d\n", seed, checked, bad, badDsd, seeks, missed, jumps, chained, muted, badMute, badMark, stuck, failures);
    for (auto& [o, n] : offs) printf("  DSD corrido %d cuadros: %ld\n", o, n);
    system(("rm -rf '" + tmpDir + "'").c_str());
}
