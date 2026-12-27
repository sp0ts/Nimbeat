// Kernel al azar: errores de envío, estados malos, retrasos, desconexiones, paradas y arranques en momentos al azar.
#include "ht.cpp"
#include <random>
int main(int argc, char** argv) {
    const int seed = argc > 1 ? atoi(argv[1]) : 1, rounds = argc > 2 ? atoi(argv[2]) : 200;
    char tmpl[] = "/tmp/claude-0/s/419623225895/scratchpad/rw4a/tmpf_XXXXXX"; tmpDir = mkdtemp(tmpl);
    std::mt19937 r(seed);
    const int rate = 48000; const auto ref = refSignal(rate, 2, 16, rate); const std::string song = makeFlac("f16", ref, rate, 16);
    const size_t bytes = 4096 * 40; std::string dsf = tmpDir + "/f.dsf";
    { const int fd = makeDsf(bytes); std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END)); (void)!pread(fd, raw.data(), raw.size(), 0); close(fd); writeFile(dsf, raw); }
    FakeModel own = kOnly16; own.feedback = true; own.name = "asinc";
    const FakeModel d24{"dop", {{24, 3, {176400}}}}; FakeModel d24f = d24; d24f.feedback = true;
    int ended = 0, stopped = 0, gone = 0, failed = 0, bad = 0; double worstStop = 0;
    for (int k = 0; k < rounds; ++k) {
        const bool dop = r() % 2; const FakeModel m = dop ? (r() % 2 ? d24 : d24f) : r() % 2 ? kOnly16 : own;
        UsbBench b(dop ? dsf : song, m);
        for (int again = 0; again < 1 + (int)(r() % 3); ++again) {
            if (again) { b.load(dop ? dsf : song); }
            fakeUsb.submits = 0; fakeUsb.sent.clear(); fakeUsb.returned = 0; if (fakeUsb.state == FakeUsb::Gone) { fakeUsb.done.clear(); } fakeUsb.revive();
            fakeUsb.silentAt = fakeUsb.goneAt = -1;
            const int total = dop ? (int)(bytes / 2 / 352) : 500, plan = r() % 6;
            fakeUsb.failAt = r() % 3 ? (int)(r() % (total + 10)) : -1; fakeUsb.failTimes = r() % 60; const int errs[] = {ENOMEM, EAGAIN, EHOSTUNREACH, ENOSPC, EINVAL, EINTR}; fakeUsb.failWith = errs[r() % 6];
            fakeUsb.badStatus = r() % 2 ? 1 + r() % 9 : 0; fakeUsb.noFeedback = r() % 5;
            const int fbm = r() % 4; fakeUsb.feedback = [&r, fbm, n = 0]() mutable -> uint32_t { ++n; return fbm == 0 ? 0u : fbm == 1 ? (uint32_t)r() : fbm == 2 ? 6u << 16 : (n % 5 ? 6u << 16 : 0xFFFFFFFFu); };
            if (plan == 0) fakeUsb.goneAt = r() % total; if (plan == 1) fakeUsb.silentAt = r() % total; fakeUsb.keeps = plan == 1 && r() % 2; fakeUsb.old = r() % 2;
            if (!b.start()) { fprintf(stderr, "no abre: %s\n", b.error.c_str()); ++bad; break; }
            if (plan == 1 || plan == 2) { usleep(r() % 60000); const auto a = std::chrono::steady_clock::now(); b.usb->stop(); if (r() % 2) b.usb->stop(); worstStop = std::max(worstStop, std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - a).count()); ++stopped; }
            else until([&] { return !b.running(); });
            const std::string st = b.stats(); const bool err = has(st, "\"error\"");
            if (plan == 0) { ++gone; if (!has(st, "No such device") && !has(st, "\"finished\":true")) { ++bad; fprintf(stderr, "gone sin decirlo %s\n", st.c_str()); } }
            else if (plan > 2) { if (err) { ++failed; ++bad; fprintf(stderr, "error inesperado %s\n", st.c_str()); } else ++ended; }
            // lo enviado es siempre el comienzo exacto de la canción, y si terminó, entera
            size_t wrong = 0; const size_t want = dop ? bytes * 3 : ref.size() * 2;
            if (!dop) for (size_t i = 0; i < fakeUsb.sent.size() / 2; ++i) wrong += (int16_t)(fakeUsb.sent[2 * i] | fakeUsb.sent[2 * i + 1] << 8) != (i < ref.size() ? ref[i] : 0);
            else for (size_t i = 0; i < fakeUsb.sent.size() / 3; ++i) { const uint8_t* p = &fakeUsb.sent[3 * i]; const size_t f = i / 2, c = i % 2; wrong += p[2] != (f % 2 ? 0xFA : 0x05) || p[1] != (2 * f < bytes ? dsdByte((int)c, 2 * f) : 0x69) || p[0] != (2 * f < bytes ? dsdByte((int)c, 2 * f + 1) : 0x69); }
            if (wrong || (has(st, "\"finished\":true") && fakeUsb.sent.size() < want)) { ++bad; fprintf(stderr, "ronda %d plan %d: %zu mal, %zu de %zu. fail %d x%d %d. %s\n", k, plan, wrong, fakeUsb.sent.size(), want, fakeUsb.failAt, fakeUsb.failTimes, fakeUsb.failWith, st.c_str()); }
            b.usb->stop();
            if (fakeUsb.state != FakeUsb::Gone && plan != 1 && (fakeUsb.alt != 0 || !fakeUsb.flying.empty())) { ++bad; fprintf(stderr, "queda abierto\n"); }
        }
    }
    printf("semilla %d: terminaron %d, detenidas %d (peor %.0f ms), desconectadas %d, mal %d, fallas %d\n", seed, ended, stopped, worstStop, gone, bad, failures);
    system(("rm -rf '" + tmpDir + "'").c_str());
}
