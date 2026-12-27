
// ---------------------------------------------------------------- D-293: cómo termina la salida USB cuando algo sale mal

// Un DAC de 16/48 abierto y sonando (o por abrir), con la avería que se le ponga a fakeUsb antes de start().
struct UsbBench {
    FakeModel model;
    int fd;
    Engine e;
    std::unique_ptr<UsbAudioOutput> usb;
    explicit UsbBench(const std::string& song, FakeModel m = kOnly16, DsdMode mode = DsdMode::DoP) : model(std::move(m)), fd(open("/dev/null", O_RDONLY)) {
        fakeUsb.plug(model, fd);
        fakeUsb.engine = &e;
        const auto d = descriptorsOf(model);
        usb = std::make_unique<UsbAudioOutput>(fd, d.data(), d.size());
        load(song, mode);
    }
    ~UsbBench() {
        fakeUsb.release = true;
        usb.reset();
        for (const auto& t : fakeUsb.trouble) { fprintf(stderr, "%s: %s\n", model.name, t.c_str()); failures++; }
        fakeUsb.fd = -1;
        close(fd);
    }
    void load(const std::string& song, DsdMode mode = DsdMode::DoP) {
        const int file = open(song.c_str(), O_RDONLY);
        e.openFile(file, 0);
        close(file);
        std::string err;
        CHECK(e.prepare(mode, capsOf(*usb, {}), err));
    }
    bool start() { std::string err; const bool ok = usb->start(&e, -1, err); error = err; return ok; }
    std::string stats() const { return usb->statsJson(); }
    bool running() const { return has(stats(), "\"running\":true"); }
    std::string error;
};

// Hace [f] y dice cuánto tardó, en ms. Si no vuelve, suelta el REAPURB del kernel simulado para poder seguir.
static double timed(const char* what, double limit, const std::function<void()>& f) {
    const auto from = std::chrono::steady_clock::now();
    std::atomic<bool> done{false};
    std::thread t([&] { f(); done = true; });
    for (int i = 0; i < 8000 && !done; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
    if (!done) fakeUsb.release = true;
    t.join();
    const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - from).count();
    if (ms > limit) { fprintf(stderr, "FALLO: %s tardó %.0f ms (tope %.0f)\n", what, ms, limit); failures++; }
    return ms;
}

static void testUsbEndings() {
    const std::string song = makeFlac("ue_16", refSignal(48000 * 4, 2, 16, 48000), 48000, 16);
    // El cable se desconecta mientras suena: la salida termina sola, dice por qué y no insiste.
    {
        UsbBench b(song);
        fakeUsb.goneAt = 100;
        CHECK(b.start());
        CHECK(until([&] { return !b.running(); }));
        const std::string st = b.stats();
        CHECK(has(st, "No such device") && has(st, "\"stage\":\"submit\""));
        CHECK(fakeUsb.submits == 100);   // ni una transferencia más
        const int calls = fakeUsb.calls;
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
        CHECK(fakeUsb.calls == calls);
        timed("Detener tras desconectar", 500, [&] { for (int i = 0; i < 3; ++i) b.usb->stop(); });
    }
    // Se desconecta con todo entregado y sin nada por entregar: se nota al recoger.
    {
        UsbBench b(song);
        fakeUsb.silentAt = 60;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        std::this_thread::sleep_for(std::chrono::milliseconds(30));
        fakeUsb.state = FakeUsb::Gone;
        CHECK(until([&] { return !b.running(); }));
        CHECK(has(b.stats(), "No such device"));
    }
    // El DAC deja de responder: detener no lo espera, ni a él ni a sus órdenes de control, y repetirlo tampoco.
    double slowest = 0;
    for (const int quiet : {0, 100}) {
        UsbBench b(song);
        fakeUsb.silentAt = 100;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        std::this_thread::sleep_for(std::chrono::milliseconds(100 + quiet));
        CHECK(b.running());
        slowest = std::max(slowest, timed("Detener un DAC que no responde", 500, [&] { b.usb->stop(); b.usb->stop(); }));
    }
    // Y si nadie lo detiene, se rinde sola, con su motivo y sin girar en vacío mientras tanto.
    {
        UsbBench b(song);
        fakeUsb.silentAt = 100;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        const int calls = fakeUsb.calls;
        const auto from = std::chrono::steady_clock::now();
        const auto limit = from + std::chrono::seconds(5);
        while (b.running() && std::chrono::steady_clock::now() < limit) std::this_thread::sleep_for(std::chrono::milliseconds(5));
        const double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - from).count();
        CHECK(!b.running() && s > 1 && has(b.stats(), "dejó de responder") && has(b.stats(), "\"stage\":\"stalled\""));
        CHECK(fakeUsb.calls - calls < 400);
        timed("Detener después", 500, [&] { b.usb->stop(); });
    }
    // El kernel se queda con las transferencias aun canceladas: su memoria sigue viva, y si aparecen en la reproducción siguiente no estorban.
    {
        UsbBench b(song);
        fakeUsb.silentAt = 100;
        fakeUsb.keeps = true;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        slowest = std::max(slowest, timed("Detener sin que vuelvan", 700, [&] { b.usb->stop(); }));
        CHECK(fakeUsb.kept.size() == 8);
        b.load(song);
        fakeUsb.revive();
        fakeUsb.sent.clear();
        CHECK(b.start());
        CHECK(until([&] { return !b.running(); }));
        CHECK(fakeUsb.sent.size() >= 48000 * 4 * 4 && !has(b.stats(), "\"error\""));
        const auto ref = refSignal(48000 * 4, 2, 16, 48000);
        size_t bad = 0;
        for (size_t i = 0; i < ref.size() && 2 * i + 1 < fakeUsb.sent.size(); ++i) bad += (int16_t)(fakeUsb.sent[2 * i] | fakeUsb.sent[2 * i + 1] << 8) != ref[i];
        CHECK(bad == 0);
        // Y si se cierra la conexión con ellas todavía fuera, nadie toca memoria liberada.
        b.load(song);
        fakeUsb.submits = 0; fakeUsb.silentAt = 20; fakeUsb.keeps = true;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        b.usb.reset();
        usbdevfs_urb* late = nullptr;
        fakeUsb.revive();
        while (ioctl(b.fd, USBDEVFS_REAPURBNDELAY, &late) == 0) CHECK(late != nullptr);
    }
    // Detener recién arrancada, muchas veces: la interfaz queda siempre en reposo y no se pierde ninguna transferencia.
    {
        UsbBench b(song);
        for (int i = 0; i < 20; ++i) {
            CHECK(b.start());
            if (i % 2) std::this_thread::sleep_for(std::chrono::microseconds(i * 50));
            b.usb->stop();
            CHECK(fakeUsb.alt == 0 && fakeUsb.flying.empty());
        }
        const int rests = fakeUsb.rests;
        b.usb->stop();
        CHECK(fakeUsb.rests == rests);   // ya estaba en reposo: no se le pide otra vez
    }
    // Detener mientras el DAC tarda en contestar cada orden del arranque: no espera a que se las pida todas.
    {
        UsbBench b(song);
        fakeUsb.slowMs = 300;
        bool ok = true;
        std::thread t([&] { ok = b.start(); });
        std::this_thread::sleep_for(std::chrono::milliseconds(100));
        b.e.hurryUp();   // lo que hace nativeStop antes de pedir el candado
        slowest = std::max(slowest, timed("Detener durante el arranque", 500, [&] { t.join(); }));
        CHECK(!ok && !b.error.empty());
        b.usb->stop();
    }
    printf("  Salida USB que falla: desconectado, mudo o arrancando, se detiene en %.0f ms como mucho y dice por qué; la memoria en curso no se libera\n", slowest);
}
