// Pruebas de nimbeat_engine.dll por su API en C, en Windows o en Wine. Las compila engine/windows.sh prueba.
// Uso: capi_tests.exe <carpeta con tono.wav, tono.flac, otro.flac y silencio.dsf> [--compartido] [--exclusivo] [--cambios=N]
// Las opciones prueban WASAPI: necesitan una salida de audio, aunque sea virtual.
#include <windows.h>
#include <dbghelp.h>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <filesystem>
#include <string>
#include <thread>
#include <vector>
#include "capi/nimbeat.h"

static int failures = 0;
#define CHECK(c) do { if (!(c)) { printf("FALLO %s:%d  %s\n", __FILE__, __LINE__, #c); failures++; } } while (0)

using Bytes = std::vector<uint8_t>;

static std::string take(char* p) { std::string s = p ? p : ""; nb_free(p); return s; }
static bool has(const std::string& s, const char* what) { return s.find(what) != std::string::npos; }
static double number(const std::string& json, const char* key) {
    const size_t at = json.find("\"" + std::string(key) + "\":");
    return at == std::string::npos ? -1 : atof(json.c_str() + at + strlen(key) + 3);
}
static void nap(int ms) { std::this_thread::sleep_for(std::chrono::milliseconds(ms)); }

static Bytes fileBytes(const std::string& path) {
    std::ifstream f(path, std::ios::binary);
    return Bytes(std::istreambuf_iterator<char>(f), {});
}

// Las muestras de un WAV de 24 bits.
static Bytes wavData(const std::string& path) {
    const Bytes b = fileBytes(path);
    for (size_t i = 12; i + 8 <= b.size();) {
        uint32_t n;
        memcpy(&n, &b[i + 4], 4);
        if (memcmp(&b[i], "data", 4) == 0) return Bytes(b.begin() + i + 8, b.begin() + std::min(b.size(), i + 8 + (size_t)n));
        i += 8 + n + (n & 1);
    }
    return {};
}

// Todo lo que recibiría el DAC, hasta el final.
static Bytes drain(nb_engine* e) {
    Bytes out, chunk(6 * 4096);
    for (int n; (n = nb_read(e, chunk.data(), (int)chunk.size())) >= 0;) out.insert(out.end(), chunk.begin(), chunk.begin() + n);
    return out;
}

// Una canción que llega de a poco: read espera hasta que «bajó» lo pedido.
struct SlowSong {
    Bytes data;
    std::chrono::steady_clock::time_point start = std::chrono::steady_clock::now();
    double bytesPerMs;
    std::atomic<int> closed{0}, waits{0};
    static int64_t read(void* ctx, void* dst, int64_t n, int64_t offset) {
        auto* s = static_cast<SlowSong*>(ctx);
        n = std::min<int64_t>(n, (int64_t)s->data.size() - offset);
        if (n <= 0) return 0;
        while (std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - s->start).count() * s->bytesPerMs < offset + n) { s->waits++; nap(2); }
        memcpy(dst, &s->data[offset], n);
        return n;
    }
    static void close(void* ctx) { static_cast<SlowSong*>(ctx)->closed++; }
    nb_source source() { return {this, (int64_t)data.size(), read, close}; }
};

static void testLossless(const std::string& dir) {
    nb_engine* e = nb_create();
    const std::string info = take(nb_open_path(e, (dir + "/tono.flac").c_str(), 1));
    CHECK(has(info, "\"codec\":\"FLAC\"") && number(info, "sampleRate") == 96000 && number(info, "bits") == 24);
    take(nb_prepare(e, 0, 0));
    const Bytes want = wavData(dir + "/tono.wav"), got = drain(e);
    CHECK(!want.empty() && got == want);
    printf("  FLAC 24/96: %zu bytes iguales al original\n", got.size());
    CHECK(has(take(nb_open_path(e, (dir + "/no existe.flac").c_str(), 1)), "\"error\""));
    nb_destroy(e);
}

static void testUnicodeAndRename(const std::string& dir) {
    // Una ruta con acentos y otros alfabetos, y renombrar el archivo mientras suena (así termina una descarga).
    wchar_t base[MAX_PATH];
    MultiByteToWideChar(CP_UTF8, 0, dir.c_str(), -1, base, MAX_PATH);
    const std::wstring from = std::wstring(base) + L"/canci\u00f3n \u97f3\u697d.flac", to = from + L".listo";
    DeleteFileW(to.c_str());
    CHECK(CopyFileW((std::wstring(base) + L"/tono.flac").c_str(), from.c_str(), FALSE));
    char path[MAX_PATH * 3];
    WideCharToMultiByte(CP_UTF8, 0, from.c_str(), -1, path, sizeof path, nullptr, nullptr);
    nb_engine* e = nb_create();
    CHECK(!has(take(nb_open_path(e, path, 1)), "\"error\""));
    take(nb_prepare(e, 0, 0));
    CHECK(MoveFileW(from.c_str(), to.c_str()));
    CHECK(drain(e) == wavData(dir + "/tono.wav"));
    nb_destroy(e);
    CHECK(DeleteFileW(to.c_str()));   // el motor soltó el archivo
}

// Lo que se negocia con el DAC: frecuencia y bits juntos (D-292, D-341).
static void testNegotiation(const std::string& dir) {
    nb_engine* e = nb_create();
    const std::string hires = dir + "/tono.flac", cd = dir + "/otro.flac";
    const Bytes want = wavData(dir + "/tono.wav");
    // Con los bits de la canción, y en un formato más ancho: las muestras llegan intactas desde la primera, también si arranca callada (D-288).
    for (const char* formats : {"96000/16 96000/24 96000/32", "44100/16 96000/32"}) {
        nb_pause(e, 1);
        take(nb_open_path(e, hires.c_str(), 1));
        const std::string s = take(nb_prepare_dac(e, formats, 0, 0, 0));
        CHECK(number(s, "sampleRate") == 96000 && number(s, "validBits") == 24 && has(s, "\"processing\":[]"));
        uint8_t quiet[600];
        nb_read(e, quiet, sizeof quiet);
        nb_volume(e, 1);
        nb_pause(e, 0);
        CHECK(drain(e) == want);
    }
    // Un DAC de 16 bits a esa frecuencia: no suena sin permiso, y se dice por qué con datos.
    take(nb_open_path(e, hires.c_str(), 1));
    const std::string no = take(nb_prepare_dac(e, "44100/24 96000/16", 0, 0, 0));
    printf("  Sin los bits de la canción: %s\n", no.c_str());
    CHECK(has(no, "\"error\"") && has(no, "\"reason\":\"bits\"") && number(no, "rate") == 96000 && number(no, "needBits") == 24 && number(no, "hereBits") == 16);
    CHECK(has(no, "{\"bits\":24,\"maxRate\":44100}") && has(no, "{\"bits\":16,\"maxRate\":96000}"));
    // Con permiso, se redondea y la ruta lo cuenta.
    take(nb_open_path(e, hires.c_str(), 1));
    const std::string less = take(nb_prepare_dac(e, "44100/24 96000/16", 0, 1, 0));
    CHECK(number(less, "sentBits") == 16 && has(less, "\"processing\":[\"bits\"]"));
    const Bytes rounded = drain(e);
    size_t low = 0;
    for (size_t i = 0; i < rounded.size(); i += 3) low += rounded[i] != 0;
    CHECK(rounded.size() == want.size() && low == 0);
    // Una de 16 bits va en 16; si Nimbeat va a calcular, en 24, y sin tocarla sale igual.
    take(nb_open_path(e, cd.c_str(), 1));
    CHECK(number(take(nb_prepare_dac(e, "44100/16 44100/24", 0, 0, 0)), "cableBits") == 16);
    const Bytes as16 = drain(e);
    take(nb_open_path(e, cd.c_str(), 1));
    CHECK(number(take(nb_prepare_dac(e, "44100/16 44100/24", 0, 0, 1)), "cableBits") == 24);
    CHECK(!as16.empty() && drain(e) == as16);
    // El DSD va por DoP solo si caben 24 bits a su frecuencia.
    take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1));
    CHECK(has(take(nb_prepare_dac(e, "176400/24", 0, 0, 0)), "\"carrier\":\"dop\""));
    take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1));
    CHECK(has(take(nb_prepare_dac(e, "96000/24 176400/16", 0, 0, 0)), "\"conversion\":\"dsd\""));
    nb_destroy(e);
}

// Lo que cambia la señal, y que la ruta lo diga (D-291): volumen, silencio, ecualizador y ReplayGain.
static void testProcessing(const std::string& dir) {
    nb_engine* e = nb_create();
    const std::string song = dir + "/tono.flac";
    const Bytes want = wavData(dir + "/tono.wav");
    const double flat[] = {0, 0, 0, 0, 0}, bass[] = {1, -6, 0, 0, 1, 0, 100, 6, 1};
    auto play = [&] { take(nb_open_path(e, song.c_str(), 1)); take(nb_prepare_dac(e, "96000/24", 0, 0, 1)); return take(nb_stats(e)); };
    nb_dsp(e, bass, 9);
    CHECK(has(play(), "\"processing\":[\"equalizer\"]"));
    CHECK(drain(e) != want);
    nb_dsp(e, flat, 5);
    nb_replay_gain(e, 1, -3, 1);
    CHECK(has(play(), "\"processing\":[\"replayGain\"]") && std::abs(number(take(nb_stats(e)), "gainDb") + 3) < 1e-6);
    nb_replay_gain(e, 1, 0, 1);   // encendido, pero a esta canción no le cambia nada
    CHECK(has(play(), "\"processing\":[]"));
    CHECK(drain(e) == want);
    nb_mute(e, 1);
    CHECK(has(play(), "\"processing\":[\"mute\"]"));
    const Bytes silence = drain(e);
    CHECK(silence == Bytes(silence.size(), 0) && silence.size() == want.size());
    nb_mute(e, 0);
    nb_volume(e, 0);
    play();
    const Bytes zero = drain(e);
    CHECK(zero == Bytes(zero.size(), 0) && zero.size() == want.size());
    nb_destroy(e);
}

// Cambiar la siguiente mientras suena, y pasar a otra canción sin cerrar la salida.
static void testQueue(const std::string& dir) {
    nb_engine* e = nb_create();
    take(nb_open_path(e, (dir + "/tono.flac").c_str(), 1));
    take(nb_start(e, "", 2, 0, 0, 0));
    take(nb_next_path(e, (dir + "/otro.flac").c_str(), 2, 1));
    CHECK(nb_next_clear(e, 1) == 1);
    CHECK(has(take(nb_next_path(e, (dir + "/otro.flac").c_str(), 3, 99)), "\"error\":\"taken\""));
    CHECK(has(take(nb_jump_path(e, (dir + "/otro.flac").c_str(), 4)), "\"restart\":true"));
    CHECK(has(take(nb_jump_path(e, (dir + "/no existe.flac").c_str(), 4)), "\"error\""));
    CHECK(has(take(nb_jump_path(e, (dir + "/tono.flac").c_str(), 5)), "\"gapless\":true"));
    nap(200);
    CHECK(number(take(nb_stats(e)), "trackId") == 5);
    // Detenido no queda ningún archivo abierto: si quedara, Windows no dejaría cambiar de nombre su carpeta ni expulsar su disco.
    const std::filesystem::path from = std::filesystem::path(dir) / "carpeta", to = std::filesystem::path(dir) / "otra carpeta";
    std::error_code why;
    std::filesystem::remove_all(to, why);
    std::filesystem::create_directories(from, why);
    std::filesystem::copy_file(std::filesystem::path(dir) / "tono.flac", from / "tono.flac", std::filesystem::copy_options::overwrite_existing, why);
    take(nb_open_path(e, (dir + "/carpeta/tono.flac").c_str(), 6));
    take(nb_start(e, "", 2, 0, 0, 0));
    take(nb_next_path(e, (dir + "/carpeta/tono.flac").c_str(), 7, -1));
    nb_stop(e);
    std::filesystem::rename(from, to, why);
    CHECK(!why);
    CHECK(has(take(nb_start(e, "", 2, 0, 0, 0)), "\"error\""));   // hay que abrirla otra vez
    take(nb_open_path(e, (dir + "/tono.flac").c_str(), 8));
    CHECK(has(take(nb_start(e, "", 2, 0, 0, 0)), "\"wire\""));
    nb_destroy(e);
}

// Lo que se sabe de cada dispositivo, su volumen y los avisos. Cuántos hay depende del PC.
static void testDevices() {
    static std::atomic<int> events{0};
    CHECK(nb_watch_devices([](void*, int32_t, const char*) { events++; }, nullptr) == 1);
    const std::string all = take(nb_devices());
    printf("  %s\n", all.c_str());
    CHECK(has(all, "\"devices\":[") && !has(all, "\"error\""));
    printf("  Volumen: %s\n  En exclusivo: %s\n", take(nb_device_volume("")).c_str(), take(nb_caps("", 0)).c_str());
    CHECK(nb_watch_devices(nullptr, nullptr) == 1);
    const std::string none = take(nb_caps("{0.0.0.00000000}.{00000000-0000-0000-0000-000000000000}", 0));
    CHECK(has(none, "\"error\""));
}

static void testSlowSource(const std::string& dir) {
    SlowSong song;
    song.data = fileBytes(dir + "/tono.flac");
    song.bytesPerMs = song.data.size() / 700.0;   // termina de llegar en 0,7 s
    nb_engine* e = nb_create();
    nb_source s = song.source();
    CHECK(!has(take(nb_open_source(e, &s, 1)), "\"error\""));
    take(nb_prepare(e, 0, 0));
    CHECK(drain(e) == wavData(dir + "/tono.wav"));
    CHECK(song.waits > 0);   // de verdad tuvo que esperar
    nb_destroy(e);
    CHECK(song.closed == 1);

    SlowSong bad;   // algo que no es una canción: se avisa y se suelta
    bad.data.assign(5000, 7);
    bad.bytesPerMs = 1e6;
    e = nb_create();
    s = bad.source();
    CHECK(has(take(nb_open_source(e, &s, 1)), "\"error\""));
    CHECK(bad.closed == 1);
    nb_destroy(e);
    printf("  Canción que va llegando: igual al original, con %d esperas\n", song.waits.load());
}

static void testGapless(const std::string& dir) {
    nb_engine* e = nb_create();
    take(nb_open_path(e, (dir + "/tono.flac").c_str(), 1));
    take(nb_prepare(e, 0, 0));
    CHECK(has(take(nb_next_path(e, (dir + "/tono.flac").c_str(), 2, -1)), "\"gapless\":true"));
    Bytes want = wavData(dir + "/tono.wav");
    const Bytes once = want;
    want.insert(want.end(), once.begin(), once.end());
    CHECK(drain(e) == want);
    // Otro formato: el motor termina en el límite y la app sigue con nb_advance.
    take(nb_open_path(e, (dir + "/tono.flac").c_str(), 1));
    take(nb_prepare(e, 0, 0));
    CHECK(has(take(nb_next_path(e, (dir + "/otro.flac").c_str(), 2, -1)), "\"gapless\":false"));
    CHECK(drain(e) == once);
    CHECK(number(take(nb_advance(e)), "sampleRate") == 44100);
    CHECK(number(take(nb_prepare(e, 0, 0)), "sampleRate") == 44100);
    CHECK(!drain(e).empty());
    CHECK(number(take(nb_open_path(e, (dir + "/otro.flac").c_str(), 1)), "sampleRate") == 44100);
    CHECK(has(take(nb_prepare(e, 48000, 0)), "\"resampled\":true"));   // el mezclador de Windows va a 48 kHz
    CHECK(!drain(e).empty());
    nb_destroy(e);
}

// DSD por DoP: cada muestra de 24 bits lleva arriba una marca que alterna 05 y FA. Con ella el DAC reconoce el DSD.
static void testDop(const std::string& dir, bool device) {
    nb_engine* e = nb_create();
    CHECK(has(take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1)), "\"kind\":\"DSD\""));
    const std::string wire = take(nb_prepare(e, 0, 0));
    CHECK(has(wire, "\"dop\":true") && number(wire, "sampleRate") == 176400);
    const Bytes b = drain(e);
    size_t wrong = 0;
    for (size_t f = 0; f * 6 + 5 < b.size(); ++f)
        for (int c = 0; c < 2; ++c) wrong += b[f * 6 + c * 3 + 2] != (f % 2 ? 0xFA : 0x05);
    CHECK(b.size() > 1000000 && wrong == 0);
    CHECK(has(take(nb_prepare(e, 0, 1)), "\"dsdToPcm\":true"));
    if (device) {
        take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1));
        const std::string s = take(nb_start(e, "", 0, 0, 0, 0));
        printf("  DSD64 en exclusivo: %s\n", s.c_str());
        CHECK(has(s, "\"running\":true"));
        // Un dispositivo que no llega a 176,4 kHz (el virtual de GitHub) no puede llevar DoP: ahí va convertido a PCM.
        if (has(s.substr(s.find("\"rates\"")), "176400")) CHECK(has(s, "\"dop\":true") && has(s, "\"sampleRate\":176400"));
        else { printf("  Sin 176,4 kHz en este dispositivo: DoP solo se probó sin salida\n"); CHECK(has(s, "\"dsdToPcm\":true")); }
        nap(500);
        CHECK(number(take(nb_stats(e)), "underruns") == 0);
        take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1));
        CHECK(has(take(nb_start(e, "", 1, 0, 0, 0)), "\"dsdToPcm\":true"));   // el mezclador no puede llevar DoP
    }
    nb_destroy(e);
}

static void testTags(const std::string& dir) {
    const std::string t = take(nb_tags((dir + "/tono.flac").c_str()));
    CHECK(has(t, "\"title\":\"Tono de prueba\"") && has(t, "\"artist\":\"Nimbeat\"") && has(t, "\"album\":\"Pruebas\""));
    int32_t n = 0;
    uint8_t* cover = nb_cover((dir + "/tono.flac").c_str(), &n);
    CHECK(cover && n > 100 && memcmp(cover, "\x89PNG", 4) == 0);
    nb_free(cover);
    CHECK(nb_cover((dir + "/otro.flac").c_str(), &n) == nullptr && n == 0);
}

// Una salida real (o la silenciosa): suena, cuenta bien el tiempo, pausa, salta y termina.
static void testOutput(const std::string& dir, int mode, const char* name) {
    nb_engine* e = nb_create();
    take(nb_open_path(e, (dir + "/tono.flac").c_str(), 7));
    nb_volume(e, 0.05);
    const std::string started = take(nb_start(e, "", mode, 0, 0, 0));
    printf("  %s: %s\n", name, started.c_str());
    if (has(started, "\"error\"")) { CHECK(!"no empezó a sonar"); nb_destroy(e); return; }
    nap(700);
    std::string s = take(nb_stats(e));
    const double at = number(s, "position");
    printf("  %s a los 0,7 s: posición %.3f\n", name, at);
    CHECK(at > 0.3 && at < 1.0);
    CHECK(number(s, "trackId") == 7 && number(s, "underruns") == 0 && has(s, "\"running\":true"));
    nb_pause(e, 1);
    nap(300);
    const double paused = number(take(nb_stats(e)), "position");
    nap(300);
    CHECK(number(take(nb_stats(e)), "position") - paused < 0.02);
    nb_pause(e, 0);
    CHECK(nb_seek(e, 7, 1.6) == 1);
    for (int i = 0; i < 40 && !has(s, "\"finished\":true,\"disconnected\""); ++i) { nap(50); s = take(nb_stats(e)); }
    CHECK(has(s, "\"finished\":true,\"disconnected\":false"));
    printf("  %s al terminar: %s\n", name, s.c_str());
    nb_destroy(e);
}

// Abrir y cerrar la salida muchas veces, de exclusivo a compartido: un error entre hilos solo aparece a veces.
static void testSwitches(const std::string& dir, int times) {
    for (int i = 0; i < times; ++i) {
        nb_engine* e = nb_create();
        for (int mode = 0; mode < 2; ++mode) {
            take(nb_open_path(e, (dir + "/silencio.dsf").c_str(), 1));
            const std::string s = take(nb_start(e, "", mode, 0, 0, 0));
            if (!has(s, "\"running\":true")) printf("  Cambio %d, modo %d: %s\n", i, mode, s.c_str());
            CHECK(has(s, "\"running\":true"));
            nap(i % 7 * 5);
        }
        nb_destroy(e);
        if (i % 100 == 99) printf("  %d cambios de salida\n", i + 1);
    }
}

// Si algo se cae, dice dónde: módulo y función de cada llamada, y si ese código ya no estaba cargado.
static void printAddress(DWORD64 at) {
    HMODULE m = nullptr;
    char name[MAX_PATH] = "";
    if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT, (LPCSTR)at, &m)) {
        GetModuleFileNameA(m, name, sizeof name);
        const char* file = strrchr(name, '\\');
        alignas(SYMBOL_INFO) char room[sizeof(SYMBOL_INFO) + 256] = {};
        auto* symbol = reinterpret_cast<SYMBOL_INFO*>(room);
        symbol->SizeOfStruct = sizeof(SYMBOL_INFO);
        symbol->MaxNameLen = 255;
        DWORD64 past = 0;
        const bool named = SymFromAddr(GetCurrentProcess(), at, &past, symbol);
        printf("    %s+0x%llx  %s+0x%llx\n", file ? file + 1 : name, at - (DWORD64)m, named ? symbol->Name : "?", past);
        return;
    }
    struct Unloaded { PVOID base; SIZE_T size; ULONG sequence, stamp, sum; WCHAR name[32]; };   // RTL_UNLOAD_EVENT_TRACE
    using Trace = Unloaded* (WINAPI*)();
    const auto trace = reinterpret_cast<Trace>(reinterpret_cast<void*>(GetProcAddress(GetModuleHandleA("ntdll"), "RtlGetUnloadEventTrace")));
    const Unloaded* list = trace ? trace() : nullptr;
    for (int i = 0; list && i < 16; ++i)
        if (at >= (DWORD64)list[i].base && at < (DWORD64)list[i].base + list[i].size) {
            printf("    %ls+0x%llx  YA DESCARGADO\n", list[i].name, at - (DWORD64)list[i].base);
            return;
        }
    printf("    0x%llx  sin módulo\n", at);
}

// Va primero en la fila de manejadores: una caída en un hilo de Windows no llega al de «excepción sin atender».
static LONG WINAPI crashed(EXCEPTION_POINTERS* p) {
    if (p->ExceptionRecord->ExceptionCode != EXCEPTION_ACCESS_VIOLATION) return EXCEPTION_CONTINUE_SEARCH;
    printf("SE CAYÓ: 0x%08lX, hilo %lu, dato 0x%llx\n", p->ExceptionRecord->ExceptionCode, GetCurrentThreadId(),
           (DWORD64)(p->ExceptionRecord->NumberParameters > 1 ? p->ExceptionRecord->ExceptionInformation[1] : 0));
    SymInitialize(GetCurrentProcess(), nullptr, TRUE);
    CONTEXT c = *p->ContextRecord;
    printAddress(c.Rip);
    if (!SymGetModuleBase64(GetCurrentProcess(), c.Rip)) {   // código que ya no está: se sigue desde quien lo llamó
        c.Rip = *reinterpret_cast<DWORD64*>(c.Rsp);
        c.Rsp += 8;
        printAddress(c.Rip);
    }
    STACKFRAME64 f{};
    f.AddrPC = {c.Rip, 0, AddrModeFlat};
    f.AddrFrame = {c.Rbp, 0, AddrModeFlat};
    f.AddrStack = {c.Rsp, 0, AddrModeFlat};
    for (int i = 0; i < 30 && StackWalk64(IMAGE_FILE_MACHINE_AMD64, GetCurrentProcess(), GetCurrentThread(), &f, &c, nullptr,
                                          SymFunctionTableAccess64, SymGetModuleBase64, nullptr) && f.AddrPC.Offset; ++i) printAddress(f.AddrPC.Offset);
    return EXCEPTION_CONTINUE_SEARCH;
}

// Una caída dentro del motor queda anotada, con su función. Se prueba en otro proceso, porque ese se cierra de verdad.
static void testCrashFile(const std::string& dir) {
    printf("Anotar una caída\n");
    const std::string file = dir + "/caída.txt";
    wchar_t wide[1024], line[2048];
    MultiByteToWideChar(CP_UTF8, 0, file.c_str(), -1, wide, 1024);
    DeleteFileW(wide);
    wchar_t exe[1024];
    GetModuleFileNameW(nullptr, exe, 1024);
    swprintf(line, 2048, L"\"%ls\" --caer \"%ls\"", exe, wide);
    STARTUPINFOW start{};
    start.cb = sizeof start;
    PROCESS_INFORMATION child{};
    CHECK(CreateProcessW(exe, line, nullptr, nullptr, FALSE, 0, nullptr, nullptr, &start, &child));
    WaitForSingleObject(child.hProcess, 20000);
    DWORD code = 0;
    GetExitCodeProcess(child.hProcess, &code);
    CHECK(code != 0);
    CloseHandle(child.hProcess);
    CloseHandle(child.hThread);
    char text[4096] = "";
    DWORD got = 0;
    const HANDLE h = CreateFileW(wide, GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, 0, nullptr);
    CHECK(h != INVALID_HANDLE_VALUE);
    if (h == INVALID_HANDLE_VALUE) return;
    ReadFile(h, text, sizeof text - 1, &got, nullptr);
    CloseHandle(h);
    const std::string s(text, got);
    printf("%s\n", s.substr(0, 300).c_str());
    CHECK(s.rfind("0xc0000005 en nimbeat_engine.dll+", 0) == 0);
    CHECK(has(s, "Engine"));
    CHECK(has(s, "la app+"));   // y quién la llamó
}

// El proceso que se cae a propósito: un motor que no existe.
static int fall() {
    int args = 0;
    wchar_t** wide = CommandLineToArgvW(GetCommandLineW(), &args);
    char file[2048];
    WideCharToMultiByte(CP_UTF8, 0, wide[2], -1, file, sizeof file, nullptr, nullptr);
    SetErrorMode(SEM_NOGPFAULTERRORBOX | SEM_FAILCRITICALERRORS);
    if (!nb_crash_file(file)) return 0;
    nb_volume(reinterpret_cast<nb_engine*>(16), 0.5);
    return 0;
}

int main(int argc, char** argv) {
    if (argc > 2 && !strcmp(argv[1], "--caer")) return fall();
    AddVectoredExceptionHandler(1, crashed);
    SetConsoleOutputCP(CP_UTF8);
    setvbuf(stdout, nullptr, _IONBF, 0);   // si algo se cae, que se vea hasta dónde llegó
    if (argc < 2) { printf("Uso: capi_tests.exe <carpeta> [--compartido] [--exclusivo] [--cambios=N]\n"); return 2; }
    const std::string dir = argv[1];
    printf("Pruebas de nimbeat_engine.dll\n");
    testLossless(dir);
    testUnicodeAndRename(dir);
    testSlowSource(dir);
    testNegotiation(dir);
    testProcessing(dir);
    testQueue(dir);
    testGapless(dir);
    testTags(dir);
    testDop(dir, false);
    testOutput(dir, 2, "Sin sonido");
    testCrashFile(dir);
    testDevices();
    for (int i = 2; i < argc; ++i) {
        if (!strncmp(argv[i], "--cambios=", 10)) testSwitches(dir, atoi(argv[i] + 10));
        if (!strcmp(argv[i], "--compartido")) testOutput(dir, 1, "Compartido");
        if (!strcmp(argv[i], "--exclusivo")) { testOutput(dir, 0, "Exclusivo"); testDop(dir, true); }
    }
    printf(failures ? "\n%d FALLOS\n" : "\nTodo correcto\n", failures);
    return failures ? 1 : 0;
}
