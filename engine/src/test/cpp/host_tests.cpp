// Pruebas del motor en el PC (sin Android ni hardware): lectores DSD, DoP, DSD nativo, decodificación con FFmpeg
// (bit a bit en los formatos sin pérdida, duración exacta en los con pérdida), mono a estéreo, descriptores USB y los
// bytes que recibe un DAC USB, con el kernel simulado.
// Los archivos de prueba se generan con el programa ffmpeg del sistema.
// Compilar: ver engine/src/test/cpp/run.sh
#include <fcntl.h>
#include <poll.h>
#include <linux/usbdevice_fs.h>
#include <linux/usb/ch9.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <unistd.h>
#include <array>
#include <atomic>
#include <cassert>
#include <cerrno>
#include <cstdarg>
#include <cmath>
#include <cstdlib>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <deque>
#include <filesystem>
#include <string>
#include <thread>
#include <vector>
#include <map>
#include <functional>
#include <random>
#include <set>
#include "engine/Engine.h"
#include "engine/Analyzer.h"
#include "engine/Transcoder.h"
#include "output/AAudioOutput.h"
#include "output/DirectOutput.h"
#include "output/UsbAudioOutput.h"
#include "output/UsbDescriptors.h"
#include "output/ElfSymbols.h"
#include <dlfcn.h>

using namespace nimbeat;

static int failures = 0;
static bool until(const std::function<bool()>& done);
static bool has(const std::string& j, const char* s);
#define CHECK(c) do { if (!(c)) { fprintf(stderr, "FALLO %s:%d  %s\n", __FILE__, __LINE__, #c); failures++; } } while (0)

static void put32le(std::vector<uint8_t>& v, uint32_t x) { for (int i = 0; i < 4; ++i) v.push_back((x >> (8 * i)) & 0xFF); }
static void put64le(std::vector<uint8_t>& v, uint64_t x) { for (int i = 0; i < 8; ++i) v.push_back((x >> (8 * i)) & 0xFF); }
static void put32be(std::vector<uint8_t>& v, uint32_t x) { for (int i = 3; i >= 0; --i) v.push_back((x >> (8 * i)) & 0xFF); }
static void put64be(std::vector<uint8_t>& v, uint64_t x) { for (int i = 7; i >= 0; --i) v.push_back((x >> (8 * i)) & 0xFF); }
static void put16be(std::vector<uint8_t>& v, uint16_t x) { v.push_back(x >> 8); v.push_back(x & 0xFF); }
static uint8_t rev(uint8_t b) { uint8_t r = 0; for (int i = 0; i < 8; ++i) if (b & (1 << i)) r |= 0x80 >> i; return r; }

static int writeTemp(const std::vector<uint8_t>& data) {
    char path[] = "/tmp/nimbeat_testXXXXXX";
    int fd = mkstemp(path);
    unlink(path);
    if (write(fd, data.data(), data.size()) != (ssize_t)data.size()) return -1;
    return fd;
}

// Byte DSD "en el tiempo" para el canal c, posición i (MSB primero).
static uint8_t dsdByte(int c, size_t i) { return (uint8_t)(i * 7 + c * 101 + 13); }

static int makeDsf(size_t bytesPerChannel) {
    const uint32_t block = 4096, ch = 2;
    const size_t groups = (bytesPerChannel + block - 1) / block;
    std::vector<uint8_t> f;
    f.insert(f.end(), {'D', 'S', 'D', ' '}); put64le(f, 28); put64le(f, 0); put64le(f, 0);
    f.insert(f.end(), {'f', 'm', 't', ' '}); put64le(f, 52); put32le(f, 1); put32le(f, 0); put32le(f, 2); put32le(f, ch);
    put32le(f, 2822400); put32le(f, 1); put64le(f, bytesPerChannel * 8); put32le(f, block); put32le(f, 0);
    f.insert(f.end(), {'d', 'a', 't', 'a'}); put64le(f, 12 + groups * block * ch);
    for (size_t g = 0; g < groups; ++g)
        for (uint32_t c = 0; c < ch; ++c)
            for (uint32_t k = 0; k < block; ++k) {
                size_t i = g * block + k;
                f.push_back(i < bytesPerChannel ? rev(dsdByte(c, i)) : 0);   // DSF: LSB primero
            }
    return writeTemp(f);
}

static int makeDff(size_t bytesPerChannel) {
    std::vector<uint8_t> prop;
    prop.insert(prop.end(), {'S', 'N', 'D', ' '});
    prop.insert(prop.end(), {'F', 'S', ' ', ' '}); put64be(prop, 4); put32be(prop, 2822400);
    prop.insert(prop.end(), {'C', 'H', 'N', 'L'}); put64be(prop, 10); put16be(prop, 2);
    prop.insert(prop.end(), {'S', 'L', 'F', 'T', 'S', 'R', 'G', 'T'});
    prop.insert(prop.end(), {'C', 'M', 'P', 'R'}); put64be(prop, 4); prop.insert(prop.end(), {'D', 'S', 'D', ' '});
    std::vector<uint8_t> body;
    body.insert(body.end(), {'D', 'S', 'D', ' '});
    body.insert(body.end(), {'F', 'V', 'E', 'R'}); put64be(body, 4); put32be(body, 0x01050000);
    body.insert(body.end(), {'P', 'R', 'O', 'P'}); put64be(body, prop.size()); body.insert(body.end(), prop.begin(), prop.end());
    body.insert(body.end(), {'D', 'S', 'D', ' '}); put64be(body, bytesPerChannel * 2);
    for (size_t i = 0; i < bytesPerChannel; ++i) { body.push_back(dsdByte(0, i)); body.push_back(dsdByte(1, i)); }
    std::vector<uint8_t> f = {'F', 'R', 'M', '8'};
    put64be(f, body.size());
    f.insert(f.end(), body.begin(), body.end());
    return writeTemp(f);
}

static std::vector<int32_t> drain(Engine& e, size_t frames) {
    std::vector<int32_t> out(frames * e.wire().channels);
    size_t done = 0;
    for (int tries = 0; done < frames && tries < 20000; ++tries) {
        size_t avail = 0;
        std::vector<int32_t> tmp(4096 * e.wire().channels);
        size_t want = std::min<size_t>(4096, frames - done);
        // pull() rellena con silencio: esperamos a que haya datos reales.
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
        avail = e.pull(tmp.data(), want);
        std::copy(tmp.begin(), tmp.begin() + avail * e.wire().channels, out.begin() + done * e.wire().channels);
        done += avail;
        if (avail == 0 && e.finished()) break;
    }
    out.resize(done * e.wire().channels);
    return out;
}

static void testDop(int fd, const char* name, size_t bytesPerChannel) {
    Engine e;
    std::string info = e.openFile(fd);
    CHECK(info.find("\"kind\":\"DSD\"") != std::string::npos);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    CHECK(e.wire().sampleRate == 176400 && e.wire().dop && e.wire().validBits == 24);
    auto v = drain(e, bytesPerChannel / 2);
    CHECK(v.size() == bytesPerChannel);   // 2 canales × bytes/2 frames
    uint8_t expectMarker = 0x05;
    bool ok = true;
    for (size_t f = 0; f < v.size() / 2 && ok; ++f) {
        for (int c = 0; c < 2; ++c) {
            uint32_t w = (uint32_t)v[f * 2 + c];
            if ((w >> 24) != expectMarker || ((w >> 16) & 0xFF) != dsdByte(c, 2 * f) || ((w >> 8) & 0xFF) != dsdByte(c, 2 * f + 1) || (w & 0xFF)) {
                fprintf(stderr, "%s DoP frame %zu canal %d: %08x\n", name, f, c, w);
                ok = false;
            }
        }
        expectMarker = expectMarker == 0x05 ? 0xFA : 0x05;
    }
    CHECK(ok);
    printf("  %s → DoP 176,4 kHz: %zu frames verificados\n", name, v.size() / 2);
}

static void testNative(int fd, DsdMode mode, const char* name) {
    Engine e;
    e.openFile(fd);
    std::string err;
    CHECK(e.prepare(mode, err));
    CHECK(e.wire().sampleRate == 88200 && e.wire().nativeDsd);
    auto v = drain(e, 1000);
    bool ok = v.size() == 2000;
    for (size_t f = 0; f < 1000 && ok; ++f)
        for (int c = 0; c < 2; ++c) {
            uint32_t w = (uint32_t)v[f * 2 + c];
            uint8_t wireBytes[4] = {(uint8_t)w, (uint8_t)(w >> 8), (uint8_t)(w >> 16), (uint8_t)(w >> 24)};  // orden en el cable
            for (int b = 0; b < 4; ++b) {
                uint8_t expected = mode == DsdMode::NativeMsbFirst ? dsdByte(c, 4 * f + b) : dsdByte(c, 4 * f + 3 - b);
                if (wireBytes[b] != expected) { ok = false; fprintf(stderr, "%s nativo f%zu c%d b%d\n", name, f, c, b); break; }
            }
        }
    CHECK(ok);
    printf("  %s → DSD nativo (%s): 1000 palabras verificadas\n", name, mode == DsdMode::NativeMsbFirst ? "A" : "B");
}

static void testWav24() {
    // WAV 24 bit / 96 kHz estéreo con valores conocidos, incluidos extremos.
    const int frames = 5000;
    std::vector<uint8_t> f;
    auto tag = [&](const char* t) { f.insert(f.end(), t, t + 4); };
    tag("RIFF"); put32le(f, 36 + frames * 6); tag("WAVE");
    tag("fmt "); put32le(f, 16); f.push_back(1); f.push_back(0); f.push_back(2); f.push_back(0);
    put32le(f, 96000); put32le(f, 96000 * 6); f.push_back(6); f.push_back(0); f.push_back(24); f.push_back(0);
    tag("data"); put32le(f, frames * 6);
    std::vector<int32_t> ref;
    for (int i = 0; i < frames * 2; ++i) {
        int32_t s = i == 0 ? 8388607 : i == 1 ? -8388608 : (int32_t)((i * 2654435761u) & 0xFFFFFF) - 8388608;
        ref.push_back(s);
        f.push_back(s & 0xFF); f.push_back((s >> 8) & 0xFF); f.push_back((s >> 16) & 0xFF);
    }
    int fd = writeTemp(f);
    Engine e;
    std::string info = e.openFile(fd);
    CHECK(info.find("\"bits\":24") != std::string::npos);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    std::vector<uint8_t> out;
    std::vector<uint8_t> buf(6 * 512);
    for (int tries = 0; tries < 5000; ++tries) {
        int n = e.readWire(buf.data(), buf.size(), Container::S24Packed);
        if (n < 0) break;
        out.insert(out.end(), buf.begin(), buf.begin() + n);
    }
    bool ok = out.size() == (size_t)frames * 6;
    for (int i = 0; ok && i < frames * 2; ++i) {
        int32_t s = out[3 * i] | (out[3 * i + 1] << 8) | ((int8_t)out[3 * i + 2] << 16);
        if (s != ref[i]) { ok = false; fprintf(stderr, "WAV muestra %d: %d != %d\n", i, s, ref[i]); }
    }
    CHECK(ok);
    // Float: debe ser exacto para 24 bits.
    Engine e2;
    e2.openFile(fd);
    e2.prepare(DsdMode::DoP, err);
    std::vector<float> fl;
    for (int tries = 0; tries < 5000; ++tries) {
        int n = e2.readWire(buf.data(), buf.size(), Container::Float);
        if (n < 0) break;
        const float* p = reinterpret_cast<const float*>(buf.data());
        fl.insert(fl.end(), p, p + n / 4);
    }
    bool fok = fl.size() == (size_t)frames * 2;
    for (int i = 0; fok && i < frames * 2; ++i)
        if ((int32_t)(fl[i] * 8388608.0f) != ref[i]) { fok = false; fprintf(stderr, "float %d\n", i); }
    CHECK(fok);
    close(fd);
    printf("  WAV 24/96 → PCM 24 empaquetado y float32: %d muestras idénticas\n", frames * 2);
}


// ---- Formatos por FFmpeg ----

static std::string tmpDir;

static void writeFile(const std::string& path, const std::vector<uint8_t>& data) {
    FILE* f = fopen(path.c_str(), "wb");
    fwrite(data.data(), 1, data.size(), f);
    fclose(f);
}

// WAV PCM entero con las muestras dadas (bits = 16 o 24).
static std::vector<uint8_t> makeWav(const std::vector<int32_t>& s, int channels, int rate, int bits) {
    const int bps = bits / 8;
    const uint32_t dataBytes = (uint32_t)s.size() * bps;
    std::vector<uint8_t> f;
    auto tag = [&](const char* t) { f.insert(f.end(), t, t + 4); };
    tag("RIFF"); put32le(f, 36 + dataBytes); tag("WAVE");
    tag("fmt "); put32le(f, 16); f.push_back(1); f.push_back(0); f.push_back(channels); f.push_back(0);
    put32le(f, rate); put32le(f, rate * channels * bps); f.push_back(channels * bps); f.push_back(0); f.push_back(bits); f.push_back(0);
    tag("data"); put32le(f, dataBytes);
    for (int32_t v : s) for (int b = 0; b < bps; ++b) f.push_back((v >> (8 * b)) & 0xFF);
    return f;
}

static bool ffmpegConvert(const std::string& in, const std::string& out, const std::string& args) {
    std::string cmd = "ffmpeg -hide_banner -loglevel error -y -i '" + in + "' " + args + " '" + out + "'";
    return system(cmd.c_str()) == 0;
}

static std::vector<int32_t> decodeFile(const std::string& path, std::string& info, std::string* prepError = nullptr) {
    int fd = open(path.c_str(), O_RDONLY);
    Engine e;
    info = e.openFile(fd);
    close(fd);   // el motor duplica el descriptor
    std::string err;
    if (info.find("\"error\"") != std::string::npos) return {};
    if (!e.prepare(DsdMode::DoP, err)) { if (prepError) *prepError = err; return {}; }
    return drain(e, 1u << 24);
}

static std::vector<int32_t> refSignal(size_t frames, int channels, int bits, int rate) {
    // Seno + ruido pseudoaleatorio + extremos: ejercita todos los bits.
    std::vector<int32_t> v;
    const int32_t maxv = (1 << (bits - 1)) - 1;
    uint32_t r = 12345;
    for (size_t i = 0; i < frames; ++i)
        for (int c = 0; c < channels; ++c) {
            r = r * 1664525u + 1013904223u;
            double sine = 0.5 * sin(2 * M_PI * (440.0 + 110 * c) * i / rate);
            int32_t s = (int32_t)(sine * maxv) + (int32_t)((r >> 8) % 2001) - 1000;
            if (i == 10) s = maxv;
            if (i == 11) s = -maxv - 1;
            v.push_back(std::max(-maxv - 1, std::min(maxv, s)));
        }
    return v;
}

static void testLossless() {
    struct Case { const char* name; const char* ext; const char* args; int bits; };
    const Case cases[] = {
        {"FLAC 24/96", "flac", "-c:a flac", 24}, {"ALAC 24/96 (m4a)", "m4a", "-c:a alac", 24},
        {"WavPack 24/96", "wv", "-c:a wavpack -bits_per_raw_sample 24", 24}, {"AIFF 24/96", "aiff", "-c:a pcm_s24be", 24},
        {"W64 24/96", "w64", "-c:a pcm_s24le", 24}, {"TTA 24/96", "tta", "-c:a tta", 24},
        {"WAV 24/96", "wav", "-c:a copy", 24}, {"FLAC 16/44,1", "flac", "-c:a flac", 16},
    };
    for (const auto& c : cases) {
        const int rate = c.bits == 24 ? 96000 : 44100;
        const size_t frames = 30000;
        auto ref = refSignal(frames, 2, c.bits, rate);
        std::string src = tmpDir + "/ref" + std::to_string(c.bits) + ".wav";
        writeFile(src, makeWav(ref, 2, rate, c.bits));
        std::string out = tmpDir + "/test_" + std::to_string(c.bits) + "." + c.ext;
        if (!ffmpegConvert(src, out, c.args)) { fprintf(stderr, "No se pudo generar %s\n", c.name); failures++; continue; }
        std::string info;
        auto v = decodeFile(out, info);
        bool ok = v.size() == ref.size();
        for (size_t i = 0; ok && i < ref.size(); ++i)
            if (v[i] != (int32_t)((uint32_t)ref[i] << (32 - c.bits))) {
                ok = false;
                fprintf(stderr, "%s muestra %zu: %08x != %08x\n", c.name, i, v[i], ref[i] << (32 - c.bits));
            }
        CHECK(ok);
        if (info.find("\"bits\":" + std::to_string(c.bits)) == std::string::npos) { fprintf(stderr, "%s informa otros bits: %s\n", c.name, info.c_str()); failures++; }
        CHECK(info.find("\"lossless\":true") != std::string::npos);
        printf("  %-18s → %zu muestras idénticas bit a bit\n", c.name, ref.size());
    }
}

static void testMonoAndChannels() {
    auto mono = refSignal(20000, 1, 16, 44100);
    std::string src = tmpDir + "/mono.wav", out = tmpDir + "/mono.flac";
    writeFile(src, makeWav(mono, 1, 44100, 16));
    CHECK(ffmpegConvert(src, out, "-c:a flac"));
    std::string info;
    auto v = decodeFile(out, info);
    bool ok = v.size() == mono.size() * 2;
    for (size_t i = 0; ok && i < mono.size(); ++i)
        if (v[2 * i] != (int32_t)((uint32_t)mono[i] << 16) || v[2 * i + 1] != v[2 * i]) ok = false;
    CHECK(ok);
    printf("  FLAC mono          → duplicado a estéreo, %zu frames idénticos\n", mono.size());

    auto six = refSignal(4000, 6, 16, 48000);
    src = tmpDir + "/six.wav"; out = tmpDir + "/six.flac";
    writeFile(src, makeWav(six, 6, 48000, 16));
    CHECK(ffmpegConvert(src, out, "-c:a flac"));
    std::string prepError;
    decodeFile(out, info, &prepError);
    CHECK(prepError.find("6 canales") != std::string::npos);
    printf("  FLAC 6 canales     → error claro: %s\n", prepError.c_str());
}

static void testLossy() {
    struct Case { const char* name; const char* ext; const char* args; int rate; };
    const Case cases[] = {
        {"MP3 (LAME)", "mp3", "-c:a libmp3lame -b:a 256k", 44100}, {"AAC (m4a)", "m4a", "-c:a aac -b:a 256k", 44100},
        {"Opus", "opus", "-c:a libopus -b:a 160k", 48000}, {"Vorbis", "ogg", "-c:a libvorbis -q:a 6", 44100},
    };
    for (const auto& c : cases) {
        const size_t frames = (size_t)c.rate * 2 + 123;   // 2 s y un poco: no coincide con tamaños de bloque
        auto ref = refSignal(frames, 2, 16, c.rate);
        std::string src = tmpDir + "/lossy" + std::to_string(c.rate) + ".wav";
        writeFile(src, makeWav(ref, 2, c.rate, 16));
        std::string out = tmpDir + "/lossy." + std::string(c.ext);
        if (!ffmpegConvert(src, out, c.args)) { fprintf(stderr, "No se pudo generar %s\n", c.name); failures++; continue; }
        std::string info;
        auto v = decodeFile(out, info);
        const long got = (long)v.size() / 2, diff = got - (long)frames;
        CHECK(info.find("\"lossless\":false") != std::string::npos);
        CHECK(info.find("\"sampleRate\":" + std::to_string(c.rate)) != std::string::npos);
        // Gapless: con los retardos del codificador recortados la duración debe ser exacta. Excepción: el
        // muxer MP4 de ffmpeg guarda la duración en milisegundos, así que en AAC se tolera 1 ms.
        const long tol = strcmp(c.ext, "m4a") == 0 ? c.rate / 1000 : 0;
        CHECK(labs(diff) <= tol);
        printf("  %-18s → %ld frames de %zu (%s)\n", c.name, got, frames,
               diff == 0 ? "duración exacta" : labs(diff) <= tol ? "dentro de 1 ms" : "DIFERENCIA");
    }
}

// ---- Cola, gapless, seek y pausa (fase 1b) ----

static std::string makeFlac(const std::string& name, const std::vector<int32_t>& s, int rate, int bits) {
    std::string wav = tmpDir + "/" + name + ".wav", flac = tmpDir + "/" + name + ".flac";
    writeFile(wav, makeWav(s, 2, rate, bits));
    if (!ffmpegConvert(wav, flac, "-c:a flac")) { fprintf(stderr, "No se pudo generar %s\n", flac.c_str()); failures++; }
    return flac;
}

static std::unique_ptr<Decoder> decoderFor(const std::string& path) {
    int fd = open(path.c_str(), O_RDONLY);
    std::string e;
    auto d = openDecoder(fd, e);
    close(fd);
    return d;
}

static std::vector<int32_t> slice(const std::vector<int32_t>& v, size_t fromFrame, size_t frames) {
    return std::vector<int32_t>(v.begin() + fromFrame * 2, v.begin() + (fromFrame + frames) * 2);
}

// Compara el cable con muestras de `bits` bits; ignora `skip` frames al principio (rampa de entrada).
static bool sameWire(const std::vector<int32_t>& wire, const std::vector<int32_t>& ref, int bits, size_t skip, const char* what) {
    if (wire.size() != ref.size()) { fprintf(stderr, "%s: %zu frames, se esperaban %zu\n", what, wire.size() / 2, ref.size() / 2); return false; }
    for (size_t i = skip * 2; i < ref.size(); ++i)
        if (wire[i] != (int32_t)((uint32_t)ref[i] << (32 - bits))) {
            fprintf(stderr, "%s: muestra %zu distinta (%08x != %08x)\n", what, i, wire[i], ref[i] << (32 - bits));
            return false;
        }
    return true;
}

static std::string stats(Engine& e) { return e.statsJson(); }

static double statNum(const std::string& j, const char* key) {
    size_t p = j.find(std::string("\"") + key + "\":");
    return p == std::string::npos ? -1 : atof(j.c_str() + p + strlen(key) + 3);
}

static void testGapless() {
    // Una señal continua partida en un punto que no coincide con ningún bloque: al encadenar las dos pistas,
    // el cable debe ser idéntico a la señal original, sin una muestra de más ni de menos.
    const size_t total = 100000, cut = 37777;
    auto ref = refSignal(total, 2, 24, 96000);
    std::string a = makeFlac("gap_a", slice(ref, 0, cut), 96000, 24);
    std::string b = makeFlac("gap_b", slice(ref, cut, total - cut), 96000, 24);
    Engine e;
    int fd = open(a.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    std::string next = e.setNext(decoderFor(b), 2);
    CHECK(next.find("\"gapless\":true") != std::string::npos);
    auto v = drain(e, total + 10);
    CHECK(sameWire(v, ref, 24, 0, "Gapless FLAC 24/96"));
    std::string st = stats(e);
    CHECK(statNum(st, "trackId") == 2);
    CHECK(fabs(statNum(st, "position") - (double)(total - cut) / 96000) < 1e-6);
    printf("  Gapless FLAC 24/96 → %zu frames idénticos a la señal continua (corte en %zu)\n", total, cut);

    // Una pista de 16 bits después de una de 24 a la misma frecuencia también se encadena (cabe en el cable).
    auto r16 = refSignal(20000, 2, 16, 96000);
    std::string c = makeFlac("gap_c16", r16, 96000, 16);
    std::string d = makeFlac("gap_d24", slice(ref, 0, 30000), 96000, 24);
    Engine e2;
    fd = open(d.c_str(), O_RDONLY);
    e2.openFile(fd, 1);
    close(fd);
    CHECK(e2.prepare(DsdMode::DoP, err));
    CHECK(e2.setNext(decoderFor(c), 2).find("\"gapless\":true") != std::string::npos);
    auto w = drain(e2, 60000);
    bool ok = w.size() == 100000;
    for (size_t i = 0; ok && i < 60000; ++i) ok = w[i] == (int32_t)((uint32_t)ref[i] << 8);
    for (size_t i = 0; ok && i < 40000; ++i) ok = w[60000 + i] == (int32_t)((uint32_t)r16[i] << 16);
    CHECK(ok);
    printf("  Gapless 24 → 16 bit → encadenado en el mismo cable, bit a bit\n");
}

// Repetir una canción: la app entrega la misma, con el mismo número, cada vez que el motor empieza la que tenía. Lo que ve la app
// después de cada vuelta es "decoderTrack" igual y "hasNext" en falso: eso es lo que le dice que tiene que entregarla otra vez.
static void testRepeatOne() {
    const int rate = 48000;
    const auto ref = refSignal(9000, 2, 16, rate);
    const std::string path = makeFlac("rep", ref, rate, 16);
    Engine e;
    const int fd = open(path.c_str(), O_RDONLY);
    e.openFile(fd, 0);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    int given = 0;
    std::vector<int32_t> all, buf(512 * 2);
    for (const auto end = std::chrono::steady_clock::now() + std::chrono::seconds(30); std::chrono::steady_clock::now() < end && !e.finished();) {
        if (given < 5 && !has(stats(e), "\"hasNext\":true")) {
            CHECK(statNum(stats(e), "decoderTrack") == 0);
            CHECK(has(e.setNext(decoderFor(path), 0), "\"gapless\":true"));
            ++given;
        }
        // Una salida de verdad no vacía la cola más rápido que el tiempo real: se espera a que el motor tome la que tiene.
        if (has(stats(e), "\"hasNext\":true") && statNum(stats(e), "buffered") < 2048) { std::this_thread::sleep_for(std::chrono::milliseconds(1)); continue; }
        const size_t n = e.pull(buf.data(), 512);
        all.insert(all.end(), buf.begin(), buf.begin() + n * 2);
        if (n < 512) std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    std::vector<int32_t> want;
    for (int i = 0; i < 6; ++i) want.insert(want.end(), ref.begin(), ref.end());
    CHECK(given == 5 && sameWire(all, want, 16, 0, "repetir una"));
    printf("  Repetir una canción: 6 vueltas seguidas, sin una muestra de más ni de menos\n");
}

static void testReplaceNext() {
    // Cola editable (D-123): la app cambia la siguiente mientras suena la actual. Si el decodificador sigue en la
    // pista 1, el reemplazo vale y el cable sale a → c sin corte; si ya pasó a la siguiente, se rechaza ("taken").
    const size_t total = 60000, cut = 21111;
    auto ref = refSignal(total, 2, 24, 96000);
    std::string a = makeFlac("rn_a", slice(ref, 0, cut), 96000, 24);
    std::string b = makeFlac("rn_b", refSignal(30000, 2, 16, 44100), 44100, 16);
    std::string c = makeFlac("rn_c", slice(ref, cut, total - cut), 96000, 24);
    Engine e;
    int fd = open(a.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    CHECK(e.setNext(decoderFor(b), 2).find("\"gapless\":false") != std::string::npos);
    CHECK(e.setNext(decoderFor(c), 3, 1).find("\"gapless\":true") != std::string::npos);
    auto v = drain(e, total + 10);
    CHECK(sameWire(v, ref, 24, 0, "Siguiente reemplazada"));
    CHECK(statNum(stats(e), "trackId") == 3);
    CHECK(e.setNext(decoderFor(b), 4, 1).find("taken") != std::string::npos);
    CHECK(!e.clearNext(1));
    printf("  Cola editable: la siguiente se reemplaza antes de leerla (a → c sin corte) y se rechaza después\n");

    // Quitar la siguiente: la pista 1 es más larga que el anillo para que el hilo decodificador no pueda alcanzar
    // el EOF (y encadenar la siguiente) antes de clearNext(1); sin esta pista larga la prueba dependía del timing.
    const size_t longTotal = 300000;
    auto longRef = refSignal(longTotal, 2, 24, 96000);
    std::string longA = makeFlac("clear_a", longRef, 96000, 24);
    Engine e2;
    fd = open(longA.c_str(), O_RDONLY);
    e2.openFile(fd, 1);
    close(fd);
    CHECK(e2.prepare(DsdMode::DoP, err));
    CHECK(e2.setNext(decoderFor(c), 2).find("\"gapless\":true") != std::string::npos);
    CHECK(e2.clearNext(1));
    auto w = drain(e2, longTotal + 10);
    CHECK(sameWire(w, longRef, 24, 0, "Siguiente quitada"));
    CHECK(e2.finished());
    CHECK(stats(e2).find("\"hasNext\":false") != std::string::npos);
    printf("  Cola editable: quitar la siguiente termina en el límite exacto de la pista 1\n");
}

static void testFormatChange() {
    auto r96 = refSignal(20000, 2, 24, 96000), r44 = refSignal(15000, 2, 16, 44100);
    std::string a = makeFlac("fc_a", r96, 96000, 24), b = makeFlac("fc_b", r44, 44100, 16);
    Engine e;
    int fd = open(a.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    CHECK(e.setNext(decoderFor(b), 2).find("\"gapless\":false") != std::string::npos);
    auto v = drain(e, 100000);
    CHECK(sameWire(v, r96, 24, 0, "Cambio de formato, pista 1"));
    CHECK(e.finished());
    CHECK(stats(e).find("\"hasNext\":true") != std::string::npos);
    std::string info = e.advance();
    CHECK(info.find("\"sampleRate\":44100") != std::string::npos);
    CHECK(e.prepare(DsdMode::DoP, err));
    CHECK(e.wire().sampleRate == 44100);
    auto w = drain(e, 100000);
    CHECK(sameWire(w, r44, 16, 0, "Cambio de formato, pista 2"));
    CHECK(statNum(stats(e), "trackId") == 2);
    printf("  Cambio 96 → 44,1 kHz → termina en el límite exacto y la pista 2 sale completa\n");
}

static void testSeekPauseJump() {
    const int rate = 96000;
    auto ref = refSignal(120000, 2, 24, rate);
    std::string a = makeFlac("seek_a", ref, rate, 24);
    const size_t ramp = rate / 100;
    std::string err;

    // Seek antes de reproducir: empieza exacto en la muestra pedida.
    {
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 7);
        close(fd);
        CHECK(e.seek(7, 0.5));
        CHECK(e.prepare(DsdMode::DoP, err));
        auto v = drain(e, 200000);
        CHECK(sameWire(v, slice(ref, 48000, 120000 - 48000), 24, 0, "Seek inicial a 0,5 s"));
        printf("  Seek antes de reproducir → empieza en la muestra 48000 exacta\n");
    }
    // Seek con la cola llena: se descarta lo pendiente y sigue exacto (después de la rampa de 10 ms).
    {
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 7);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, err));
        auto first = drain(e, 5000);
        CHECK(sameWire(first, slice(ref, 0, 5000), 24, 0, "Antes del seek"));
        CHECK(e.seek(7, 1.0));
        CHECK(!e.seek(99, 1.0));   // otra pista: la app debe reabrir
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        auto v = drain(e, 200000);
        CHECK(sameWire(v, slice(ref, 96000, 120000 - 96000), 24, ramp, "Seek a 1 s"));
        printf("  Seek durante la reproducción → exacto en la muestra 96000 (rampa de %zu frames)\n", ramp);
    }
    // Pausa: la salida recibe silencio sin perder audio; al reanudar sigue donde iba.
    {
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, err));
        auto before = drain(e, 20000);
        e.setPaused(true);
        std::vector<int32_t> buf(4096 * 2);
        size_t faded = 0;
        for (int i = 0; i < 10; ++i) faded += e.pull(buf.data(), 4096);
        CHECK(faded == ramp);
        bool silent = true;
        for (int32_t x : buf) silent &= x == 0;
        CHECK(silent);
        CHECK(fabs(statNum(stats(e), "position") - (20000.0 + ramp) / rate) < 1e-6);
        e.setPaused(false);
        auto after = drain(e, 200000);
        CHECK(before.size() / 2 + ramp + after.size() / 2 == 120000);
        CHECK(sameWire(after, slice(ref, 20000 + ramp, 120000 - 20000 - ramp), 24, ramp, "Después de la pausa"));
        printf("  Pausa y reanudación → rampa de 10 ms, silencio en pausa, sin perder muestras\n");
    }
    // Salto a otra pista con el mismo formato: la salida no se cierra.
    {
        auto r2 = refSignal(30000, 2, 16, rate);
        std::string b = makeFlac("jump_b", r2, rate, 16);
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, 3000);
        auto dec = decoderFor(b);
        CHECK(e.jump(dec, 5));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        auto v = drain(e, 200000);
        CHECK(sameWire(v, r2, 16, ramp, "Salto a otra pista"));
        CHECK(statNum(stats(e), "trackId") == 5);
        auto other = decoderFor(makeFlac("jump_c", refSignal(1000, 2, 16, 44100), 44100, 16));
        Engine e3;
        fd = open(a.c_str(), O_RDONLY);
        e3.openFile(fd, 1);
        close(fd);
        CHECK(e3.prepare(DsdMode::DoP, err));
        CHECK(!e3.jump(other, 6));   // otra frecuencia: hay que reabrir la salida
        printf("  Salto de pista → sin cerrar la salida si el formato cabe; si no, se pide reabrir\n");
    }
}

static void testSeekDsdAndLossy(int dsf) {
    // DSD: el seek cae en un byte alineado y los datos siguen siendo los del archivo.
    Engine e;
    e.openFile(dsf, 1);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    drain(e, 100);
    const double sec = 4100.0 * 8 / 2822400;   // byte 4100 por canal: dentro del segundo bloque DSF
    CHECK(e.seek(1, sec));
    std::this_thread::sleep_for(std::chrono::milliseconds(60));
    auto v = drain(e, 100000);
    const size_t startByte = 4100 - 4100 % 4;
    bool ok = !v.empty();
    for (size_t f = 0; ok && f < v.size() / 2; ++f)
        for (int c = 0; c < 2; ++c) {
            uint32_t w = (uint32_t)v[f * 2 + c];
            ok = ((w >> 16) & 0xFF) == dsdByte(c, startByte + 2 * f) && ((w >> 8) & 0xFF) == dsdByte(c, startByte + 2 * f + 1);
            if (!ok) fprintf(stderr, "DSF seek: frame %zu canal %d %08x\n", f, c, w);
        }
    CHECK(ok);
    printf("  Seek en DSF (DoP)  → continúa en el byte %zu, datos intactos\n", startByte);

    // Con pérdida: después del seek queda exactamente lo que falta del archivo.
    auto ref = refSignal(44100 * 3, 2, 16, 44100);
    std::string wav = tmpDir + "/seek_lossy.wav", mp3 = tmpDir + "/seek_lossy.mp3";
    writeFile(wav, makeWav(ref, 2, 44100, 16));
    CHECK(ffmpegConvert(wav, mp3, "-c:a libmp3lame -b:a 256k"));
    Engine m;
    int fd = open(mp3.c_str(), O_RDONLY);
    m.openFile(fd, 1);
    close(fd);
    CHECK(m.seek(1, 1.5));
    CHECK(m.prepare(DsdMode::DoP, err));
    auto rest = drain(m, 1u << 20);
    const long diff = (long)rest.size() / 2 - (long)(44100 * 3 - 66150);
    CHECK(labs(diff) <= 1152);   // dentro de un bloque MP3
    printf("  Seek en MP3        → quedan %zu frames (esperados %d, diferencia %ld)\n", rest.size() / 2, 44100 * 3 - 66150, diff);
}

static void testDescriptors() {
    // Descriptor sintético de un DAC UAC2 típico (XMOS): alt 1 PCM 24/32, alt 2 PCM 16, alt 3 RAW_DATA (DSD nativo).
    std::vector<uint8_t> d = {
        18, 1, 0x00, 0x02, 0xEF, 0x02, 0x01, 64, 0x72, 0x29, 0x31, 0x00, 0x00, 0x01, 1, 2, 3, 1,
        9, 2, 0, 0, 3, 1, 0, 0x80, 50,
        9, 4, 0, 0, 0, 1, 1, 0x20, 0,                         // AudioControl UAC2
        9, 0x24, 1, 0, 2, 8, 0, 0, 0,                         // header
        8, 0x24, 0x0A, 0x29, 0x03, 0x07, 0, 0,                // fuente de reloj 0x29
        17, 0x24, 0x02, 0x02, 0x01, 0x01, 0, 0x29, 2, 3, 0, 0, 0, 0, 0, 0, 0,   // terminal de entrada USB, reloj 0x29
        18, 0x24, 0x06, 0x0A, 0x02, 0x0F, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,    // Feature Unit 0x0A: mute y volumen maestro
        9, 4, 1, 0, 0, 1, 2, 0x20, 0,                         // AS alt 0
        9, 4, 1, 1, 2, 1, 2, 0x20, 0,                         // AS alt 1
        16, 0x24, 1, 0x02, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0,  // AS_GENERAL PCM, 2 ch
        6, 0x24, 2, 1, 4, 32,                                 // 4 bytes, 32 bits
        7, 5, 0x01, 0x05, 0x00, 0x04, 1,                      // OUT iso async, 1024 bytes
        8, 0x25, 1, 0, 0, 0, 0, 0,
        7, 5, 0x81, 0x11, 0x04, 0x00, 4,                      // feedback IN
        9, 4, 1, 2, 2, 1, 2, 0x20, 0,                         // AS alt 2
        16, 0x24, 1, 0x02, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0,
        6, 0x24, 2, 1, 2, 16,
        7, 5, 0x01, 0x05, 0x00, 0x04, 1,
        7, 5, 0x81, 0x11, 0x04, 0x00, 4,
        9, 4, 1, 3, 2, 1, 2, 0x20, 0,                         // AS alt 3: RAW_DATA
        16, 0x24, 1, 0x02, 0, 1, 0, 0, 0, 0x80, 2, 3, 0, 0, 0, 0,
        6, 0x24, 2, 1, 4, 32,
        7, 5, 0x01, 0x05, 0x00, 0x04, 1,
        7, 5, 0x81, 0x11, 0x04, 0x00, 4,
    };
    auto dev = usb::parseDescriptors(d.data(), d.size());
    CHECK(dev.vendorId == 0x2972 && dev.uac2 && dev.controlInterface == 0);
    CHECK(dev.alts.size() == 3);
    CHECK(dev.alts[0].isPcm() && dev.alts[0].subslot == 4 && dev.alts[0].bitResolution == 32);
    CHECK(dev.alts[0].hasData && dev.alts[0].data.syncType() == 1 && dev.alts[0].data.maxBytes() == 1024);
    CHECK(dev.alts[0].hasFeedback && dev.alts[0].feedback.address == 0x81);
    CHECK(dev.alts[1].bitResolution == 16 && dev.alts[1].subslot == 2);
    CHECK(dev.alts[2].isRawDsd() && !dev.alts[2].isPcm());
    CHECK(dev.clocks.size() == 1 && dev.clocks[0].id == 0x29);
    CHECK(dev.inputTerminals.size() == 1 && dev.inputTerminals[0].clockSource == 0x29);
    CHECK(dev.featureUnits.size() == 1 && dev.featureUnits[0].id == 0x0A && dev.featureUnits[0].controls.size() == 3);
    CHECK(dev.featureUnits[0].hasVolume(0, true) && !dev.featureUnits[0].hasVolume(1, true));
    // Sin un DAC real (fd inválido) el informe debe generarse igual.
    UsbAudioOutput out(-1, d.data(), d.size());
    std::string rep = out.reportJson();
    CHECK(rep.find("\"id\":\"2972:0031\"") != std::string::npos);
    CHECK(rep.find("\"rawDsd\":true") != std::string::npos);
    printf("  Descriptores UAC2 sintéticos: 3 alt settings, reloj y feedback reconocidos\n");
}

// DAC con micrófono (como el HiMAX): la interfaz de captura va primero y tiene su propio reloj, que además es el
// primero de la lista. La frecuencia se debe fijar en el reloj de la reproducción.
static void testDescriptorsWithMic() {
    std::vector<uint8_t> d = {
        18, 1, 0x00, 0x02, 0xEF, 0x02, 0x01, 64, 0x02, 0x33, 0xCA, 0x12, 0x00, 0x01, 1, 2, 3, 1,
        9, 2, 0, 0, 3, 1, 0, 0x80, 50,
        9, 4, 0, 0, 0, 1, 1, 0x20, 0,                         // AudioControl UAC2
        9, 0x24, 1, 0, 2, 8, 0, 0, 0,
        8, 0x24, 0x0A, 0x1A, 0x03, 0x07, 0, 0,                // reloj 26: micrófono
        8, 0x24, 0x0A, 0x1B, 0x03, 0x07, 0, 0,                // reloj 27: reproducción
        17, 0x24, 0x02, 0x01, 0x01, 0x02, 0, 0x1A, 1, 0, 0, 0, 0, 0, 0, 0, 0,   // terminal de entrada: micrófono
        17, 0x24, 0x02, 0x02, 0x01, 0x01, 0, 0x1B, 2, 3, 0, 0, 0, 0, 0, 0, 0,   // terminal de entrada USB (reproducción)
        12, 0x24, 0x03, 0x05, 0x01, 0x01, 0, 0x01, 0x1A, 0, 0, 0,               // terminal de salida USB (captura)
        9, 4, 1, 0, 0, 1, 2, 0x20, 0,                         // captura: alt 0
        9, 4, 1, 1, 1, 1, 2, 0x20, 0,                         // captura: alt 1, mono 16 bit
        16, 0x24, 1, 0x05, 0, 1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 0,
        6, 0x24, 2, 1, 2, 16,
        7, 5, 0x81, 0x05, 0x64, 0x00, 1,                      // IN iso
        8, 0x25, 1, 0, 0, 0, 0, 0,
        9, 4, 2, 0, 0, 1, 2, 0x20, 0,                         // reproducción: alt 0
        9, 4, 2, 1, 1, 1, 2, 0x20, 0,                         // reproducción: alt 1, estéreo 24 bit
        16, 0x24, 1, 0x02, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0,
        6, 0x24, 2, 1, 3, 24,
        7, 5, 0x07, 0x09, 0x74, 0x01, 1,                      // OUT iso adaptativo, 372 bytes
        8, 0x25, 1, 0, 0, 0, 0, 0,
    };
    auto dev = usb::parseDescriptors(d.data(), d.size());
    CHECK(dev.alts.size() == 2 && !dev.alts[0].hasData && dev.alts[1].hasData && dev.alts[1].channels == 2);
    UsbAudioOutput out(-1, d.data(), d.size());
    std::string rep = out.reportJson();
    CHECK(rep.find("\"clockSource\":27") != std::string::npos);
    printf("  DAC con micrófono: la frecuencia se fija en el reloj de la reproducción (27), no en el del micrófono\n");
}

// DAC simulado para las peticiones de reloj UAC2: fuentes con sus frecuencias, selectores y validez.
struct FakeDac {
    std::map<int, std::vector<uint32_t>> rates;   // fuente → frecuencias
    std::map<int, uint32_t> freq;
    std::map<int, bool> valid;                   // si falta, el DAC no informa la validez
    std::map<int, int> pin;                      // selector → entrada actual
    int operator()(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) {
        const int ent = index >> 8, cs = value >> 8;
        auto* b = static_cast<uint8_t*>(data);
        if (type == 0xA1 && req == 0x02) {
            auto it = rates.find(ent);
            if (it == rates.end()) return -1;
            std::vector<uint8_t> o;
            o.push_back(it->second.size() & 0xFF); o.push_back(it->second.size() >> 8);
            for (uint32_t r : it->second) { put32le(o, r); put32le(o, r); put32le(o, 0); }
            const size_t n = std::min<size_t>(len, o.size());
            memcpy(b, o.data(), n);
            return (int)n;
        }
        if (type == 0xA1 && req == 0x01) {
            if (pin.count(ent)) { b[0] = (uint8_t)pin[ent]; return 1; }
            if (cs == 1 && len >= 4) { uint32_t f = freq[ent]; for (int i = 0; i < 4; ++i) b[i] = f >> (8 * i); return 4; }
            if (cs == 2) { if (!valid.count(ent)) return -1; b[0] = valid[ent] ? 1 : 0; return 1; }
        }
        if (type == 0x21 && req == 0x01) {
            if (pin.count(ent)) { pin[ent] = b[0]; return 1; }
            if (cs == 1) {
                const uint32_t f = b[0] | (b[1] << 8) | (b[2] << 16) | ((uint32_t)b[3] << 24);
                auto& r = rates[ent];
                if (std::find(r.begin(), r.end(), f) == r.end()) return -1;
                freq[ent] = f;
                return 4;
            }
        }
        return -1;
    }
};

// DAC UAC2 de reproducción con el reloj dado en la terminal 0x02 (o un alt que apunta a `link`), más entidades extra.
static std::vector<uint8_t> uac2Dac(const std::vector<uint8_t>& entities, uint8_t itClock, uint8_t link, bool usbTerminal) {
    std::vector<uint8_t> d = {
        18, 1, 0x00, 0x02, 0xEF, 0x02, 0x01, 64, 0x01, 0x00, 0x02, 0x00, 0x00, 0x01, 1, 2, 3, 1,
        9, 2, 0, 0, 2, 1, 0, 0x80, 50,
        9, 4, 0, 0, 0, 1, 1, 0x20, 0,
        9, 0x24, 1, 0, 2, 8, 0, 0, 0,
    };
    d.insert(d.end(), entities.begin(), entities.end());
    if (usbTerminal) d.insert(d.end(), {17, 0x24, 0x02, 0x02, 0x01, 0x01, 0, itClock, 2, 3, 0, 0, 0, 0, 0, 0, 0});
    d.insert(d.end(), {
        9, 4, 1, 0, 0, 1, 2, 0x20, 0,
        9, 4, 1, 1, 1, 1, 2, 0x20, 0,
        16, 0x24, 1, link, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0,
        6, 0x24, 2, 1, 3, 24,
        7, 5, 0x01, 0x09, 0x00, 0x02, 1,
        8, 0x25, 1, 0, 0, 0, 0, 0,
    });
    return d;
}

static void testClockSelector() {
    // Dos cristales detrás de un selector (0x12): 0x10 para 44,1 kHz y múltiplos, 0x11 para 48 kHz. Empieza en 48.
    const std::vector<uint8_t> ents = {
        8, 0x24, 0x0A, 0x10, 0x03, 0x07, 0, 0,
        8, 0x24, 0x0A, 0x11, 0x03, 0x07, 0, 0,
        9, 0x24, 0x0B, 0x12, 2, 0x10, 0x11, 0x03, 0,
    };
    auto d = uac2Dac(ents, 0x12, 0x02, true);
    FakeDac dac;
    dac.rates = {{0x10, {44100, 88200, 176400}}, {0x11, {48000, 96000, 192000}}};
    dac.valid = {{0x10, true}, {0x11, true}};
    dac.pin = {{0x12, 2}};
    UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
    const auto alt = usb::parseDescriptors(d.data(), d.size()).alts.at(0);
    std::string rep = out.reportJson(), err;
    CHECK(rep.find("\"clockSource\":17") != std::string::npos);   // ahora en el cristal de 48
    CHECK(rep.find("\"rates\":[44100,48000,88200,96000,176400,192000]") != std::string::npos);
    CHECK(out.prepareClock(alt, 44100, err) && dac.pin[0x12] == 1 && dac.freq[0x10] == 44100);
    CHECK(out.clockSource() == 0x10 && out.clockValid() == 1);
    CHECK(out.prepareClock(alt, 96000, err) && dac.pin[0x12] == 2 && dac.freq[0x11] == 96000 && out.clockSource() == 0x11);
    CHECK(!out.prepareClock(alt, 32000, err));
    // Reloj que no queda válido: se usa igual y se avisa.
    dac.valid[0x10] = false;
    CHECK(out.prepareClock(alt, 88200, err) && out.clockSource() == 0x10 && out.clockValid() == 0);
    dac.valid[0x10] = true;
    // Manual (avanzado): se fuerza el cristal de 48 aunque se pida una frecuencia de 44,1.
    out.setClockOverride(0x11);
    CHECK(out.reportJson().find("\"clockMode\":\"manual\"") != std::string::npos);
    CHECK(out.prepareClock(alt, 48000, err) && dac.pin[0x12] == 2 && out.clockSource() == 0x11);
    CHECK(!out.prepareClock(alt, 44100, err));
    out.setClockOverride(-1);
    CHECK(out.prepareClock(alt, 44100, err) && out.clockSource() == 0x10);
    printf("  Selector de reloj con dos cristales: 44,1 → cristal 16, 96 → cristal 17; reloj no válido avisado; modo manual\n");
}

static void testClockGuess() {
    // El alt apunta a una terminal que no existe. Hay un micrófono con el reloj 26 y otro reloj (27) sin terminal:
    // se elige el 27 (el del micrófono se descarta) y el informe lo marca como deducido.
    const std::vector<uint8_t> ents = {
        8, 0x24, 0x0A, 0x1A, 0x03, 0x07, 0, 0,
        8, 0x24, 0x0A, 0x1B, 0x03, 0x07, 0, 0,
        17, 0x24, 0x02, 0x01, 0x01, 0x02, 0, 0x1A, 1, 0, 0, 0, 0, 0, 0, 0, 0,
    };
    auto d = uac2Dac(ents, 0, 0x09, false);
    FakeDac dac;
    dac.rates = {{0x1A, {48000}}, {0x1B, {44100, 48000, 96000}}};
    UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
    std::string rep = out.reportJson();
    CHECK(rep.find("\"clockSource\":27") != std::string::npos && rep.find("\"guessed\":true") != std::string::npos);
    const auto alt = usb::parseDescriptors(d.data(), d.size()).alts.at(0);
    std::string err;
    CHECK(out.prepareClock(alt, 96000, err) && dac.freq[0x1B] == 96000 && out.clockValid() == -1);
    printf("  Terminal inexistente: se deduce el reloj de la reproducción (27), no el del micrófono\n");
}

// Volumen del DAC (D-26): el motor dice si el DAC aceptó la orden (D-288) y nunca pide más de 0 dB.
static void testUsbVolume() {
    auto d = uac2Dac({
        8, 0x24, 0x0A, 0x10, 0x03, 0x07, 0, 0,
        18, 0x24, 0x06, 0x0A, 0x02, 0x0F, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
    }, 0x10, 0x02, true);
    bool accepts = true;
    int16_t now = 0;
    auto fake = [&](uint8_t type, uint8_t req, uint16_t, uint16_t index, void* data, uint16_t len) {
        if (index >> 8 != 0x0A) return -1;
        auto* b = static_cast<uint8_t*>(data);
        if (type == 0xA1 && req == 0x02) {   // un rango: de −100 dB a +10 dB, de a 0,5 dB
            const int16_t v[4] = {1, -100 * 256, 10 * 256, 128};
            memcpy(b, v, sizeof v);
            return (int)sizeof v;
        }
        if (type == 0xA1) { memcpy(b, &now, 2); return 2; }
        if (!accepts) return -1;
        memcpy(&now, b, 2);
        return (int)len;
    };
    UsbAudioOutput out(-1, d.data(), d.size(), fake);
    CHECK(out.hasVolume());
    CHECK(out.setVolumeDb(-30) && now == -30 * 256);
    accepts = false;
    CHECK(!out.setVolumeDb(-20) && now == -30 * 256);
    CHECK(out.volumeJson().find("\"currentDb\":-30") != std::string::npos);
    accepts = true;
    CHECK(out.setVolumeDb(6) && now == 0);
    CHECK(out.setVolumeDb(-200) && now == -100 * 256);
    printf("  Volumen del DAC: se sabe si aceptó la orden; tope de 0 dB\n");
}

// ---------------------------------------------------------------- 1c: conversión y volumen

// Ajuste por mínimos cuadrados de a·sin + b·cos + c a la frecuencia f: amplitud, fase y SNR del residuo.
struct Tone { double amp, phase, snrDb; };
static Tone fitTone(const std::vector<int32_t>& wire, int ch, size_t from, size_t to, double f, double rate) {
    double ss = 0, cc = 0, sc = 0, xs = 0, xc = 0, sx = 0, s1 = 0, c1 = 0, n = 0;
    for (size_t i = from; i < to; ++i) {
        const double x = wire[i * 2 + ch] / 2147483648.0, w = 2 * M_PI * f * i / rate, sn = sin(w), cs = cos(w);
        ss += sn * sn; cc += cs * cs; sc += sn * cs; xs += x * sn; xc += x * cs; sx += x; s1 += sn; c1 += cs; n++;
    }
    // Sistema 3×3 (sin, cos, constante) resuelto por Cramer.
    const double A[3][3] = {{ss, sc, s1}, {sc, cc, c1}, {s1, c1, n}}, B[3] = {xs, xc, sx};
    auto det = [](const double m[3][3]) {
        return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
               m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    };
    double sol[3];
    const double d = det(A);
    for (int k = 0; k < 3; ++k) {
        double M[3][3];
        for (int r = 0; r < 3; ++r) for (int c = 0; c < 3; ++c) M[r][c] = c == k ? B[r] : A[r][c];
        sol[k] = det(M) / d;
    }
    double err = 0, sig = 0;
    for (size_t i = from; i < to; ++i) {
        const double x = wire[i * 2 + ch] / 2147483648.0, w = 2 * M_PI * f * i / rate;
        const double fit = sol[0] * sin(w) + sol[1] * cos(w) + sol[2];
        err += (x - fit) * (x - fit);
        sig += fit * fit;
    }
    return {hypot(sol[0], sol[1]), atan2(sol[1], sol[0]), 10 * log10(sig / std::max(err, 1e-300))};
}

static std::vector<int32_t> sine(size_t frames, int rate, double f, double amp, int bits) {
    std::vector<int32_t> v;
    const double full = (double)((1 << (bits - 1)) - 1);
    for (size_t i = 0; i < frames; ++i) {
        const int32_t x = (int32_t)lrint(amp * full * sin(2 * M_PI * f * i / rate));
        v.push_back(x); v.push_back(x);
    }
    return v;
}

static std::vector<int32_t> play(const std::string& path, const OutputCaps& caps, Engine& e, size_t max = 1u << 24) {
    int fd = open(path.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, caps, err));
    return drain(e, max);
}

static void testRates() {
    const std::vector<uint32_t> s24 = {44100, 48000, 96000, 192000, 384000};
    CHECK(pickRate(44100, s24) == 44100);
    CHECK(pickRate(88200, s24) == 96000);     // el S24 no ofrece 88,2 ni 176,4
    CHECK(pickRate(176400, s24) == 192000);
    CHECK(pickRate(88200, {44100, 48000, 176400, 192000}) == 176400);   // múltiplo entero primero
    CHECK(pickRate(768000, {44100, 96000}) == 96000);
    CHECK(pickRate(96000, {}) == 96000);
    CHECK(pcmRateForDsd(2822400) == 88200 && pcmRateForDsd(5644800) == 88200);
    CHECK(pcmRateForDsd(11289600) == 176400 && pcmRateForDsd(3072000) == 96000);
    printf("  Elección de frecuencias: 88,2 → 96 kHz en el S24, múltiplos enteros primero, DSD64 → 88,2 kHz\n");
}

static void testResample() {
    const int rate = 88200;
    const size_t frames = 2 * rate;
    auto ref = sine(frames, rate, 1000, 0.5, 24);
    std::string path = makeFlac("rs_full", ref, rate, 24);
    const OutputCaps caps{{44100, 48000, 96000, 192000}, false};
    Engine e;
    auto v = play(path, caps, e);
    CHECK(e.wire().sampleRate == 96000 && e.wire().resampled && e.wire().sourceRate == 88200);
    const size_t n = v.size() / 2;
    CHECK(n >= 191998 && n <= 192002);
    const Tone t = fitTone(v, 0, 9600, n - 9600, 1000, 96000);
    CHECK(fabs(t.amp - 0.5) < 0.0005);
    CHECK(fabs(t.phase) < 0.002);            // sin retardo: la salida queda alineada en el tiempo
    CHECK(t.snrDb > 110);
    CHECK(fabs(statNum(stats(e), "duration") - 2.0) < 1e-3);
    CHECK(e.conversion().find("soxr") != std::string::npos);
    printf("  Remuestreo 88,2 → 96 kHz: %zu frames, %.4f de amplitud, fase %.1e rad, SNR %.0f dB\n", n, t.amp, t.phase, t.snrDb);

    // Gapless con remuestreo: las dos mitades pasan por el mismo conversor y salen como la señal continua.
    // Con 300 ms de espera, la primera pista ya terminó de decodificarse cuando llega la segunda (pista corta).
    const size_t cut = 77777;
    std::string a = makeFlac("rs_a", slice(ref, 0, cut), rate, 24), b = makeFlac("rs_b", slice(ref, cut, frames - cut), rate, 24);
    std::string err;
    int fd;
    for (int late = 0; late < 2; ++late) {
        Engine g;
        fd = open(a.c_str(), O_RDONLY);
        g.openFile(fd, 1);
        close(fd);
        CHECK(g.prepare(DsdMode::DoP, caps, err));
        if (late) std::this_thread::sleep_for(std::chrono::milliseconds(300));
        CHECK(g.setNext(decoderFor(b), 2).find("\"gapless\":true") != std::string::npos);
        auto w = drain(g, 1u << 22);
        int64_t worst = w.size() == v.size() ? 0 : INT64_MAX;
        for (size_t i = 0; worst != INT64_MAX && i < v.size(); ++i) worst = std::max<int64_t>(worst, llabs((int64_t)w[i] - v[i]));
        CHECK(worst < 256);   // por debajo del bit menos significativo de 24 bits
        printf("  Gapless remuestreado%s: %zu frames, diferencia máxima con la señal continua %lld (de 2^31)\n",
               late ? " (la siguiente llega tarde)" : "", w.size() / 2, (long long)worst);
    }

    // Seek con remuestreo: el filtro empieza limpio y el seno sigue en fase en el punto pedido.
    Engine k;
    fd = open(path.c_str(), O_RDONLY);
    k.openFile(fd, 1);
    close(fd);
    CHECK(k.seek(1, 1.0));
    CHECK(k.prepare(DsdMode::DoP, caps, err));
    auto z = drain(k, 1u << 22);
    CHECK(z.size() / 2 >= 95998 && z.size() / 2 <= 96002);
    const Tone tz = fitTone(z, 1, 4800, z.size() / 2 - 4800, 1000, 96000);   // 1 s = ciclos enteros: fase 0
    CHECK(fabs(tz.phase) < 0.002 && fabs(tz.amp - 0.5) < 0.0005);
    printf("  Seek a 1,0 s con remuestreo: %zu frames, fase %.1e rad\n", z.size() / 2, tz.phase);

    // Cambio de conversión en el límite: 88,2 (remuestreada) → 96 kHz original. Cabe en el mismo cable: la cola
    // del filtro se escribe entera y la segunda pista sale bit a bit.
    auto r96 = refSignal(30000, 2, 24, 96000);
    std::string c = makeFlac("rs_96", r96, 96000, 24);
    Engine m;
    fd = open(path.c_str(), O_RDONLY);
    m.openFile(fd, 1);
    close(fd);
    CHECK(m.prepare(DsdMode::DoP, caps, err));
    CHECK(m.setNext(decoderFor(c), 2).find("\"gapless\":true") != std::string::npos);
    auto x = drain(m, 1u << 22);
    const size_t first = x.size() / 2 - 30000;
    CHECK(first >= 191998 && first <= 192002);
    CHECK(sameWire(std::vector<int32_t>(x.end() - 60000, x.end()), r96, 24, 0, "Pista 96 kHz tras una remuestreada"));
    CHECK(m.conversion().empty());
    printf("  88,2 remuestreada → 96 kHz original: %zu + 30000 frames, la segunda bit a bit\n", first);
}

// DSF de DSD64 con un seno de 1 kHz al 50 % de modulación (modulador sigma-delta de 2.º orden).
static int makeDsfSine(double seconds) {
    const uint32_t rate = 2822400, block = 4096, ch = 2;
    const size_t bytes = (size_t)(seconds * rate / 8);
    std::vector<uint8_t> msb(bytes);
    double i1 = 0, i2 = 0, y = 1;
    for (size_t k = 0; k < bytes; ++k) {
        uint8_t b = 0;
        for (int bit = 0; bit < 8; ++bit) {
            const double x = 0.5 * sin(2 * M_PI * 1000.0 * (k * 8 + bit) / rate);
            i1 += x - y;
            i2 += i1 - y;
            y = i2 >= 0 ? 1 : -1;
            b = (uint8_t)((b << 1) | (y > 0));
        }
        msb[k] = b;
    }
    const size_t groups = (bytes + block - 1) / block;
    std::vector<uint8_t> f;
    f.insert(f.end(), {'D', 'S', 'D', ' '}); put64le(f, 28); put64le(f, 0); put64le(f, 0);
    f.insert(f.end(), {'f', 'm', 't', ' '}); put64le(f, 52); put32le(f, 1); put32le(f, 0); put32le(f, 2); put32le(f, ch);
    put32le(f, rate); put32le(f, 1); put64le(f, bytes * 8); put32le(f, block); put32le(f, 0);
    f.insert(f.end(), {'d', 'a', 't', 'a'}); put64le(f, 12 + groups * block * ch);
    for (size_t g = 0; g < groups; ++g)
        for (uint32_t c = 0; c < ch; ++c)
            for (uint32_t k = 0; k < block; ++k) {
                const size_t i = g * block + k;
                f.push_back(i < bytes ? rev(msb[i]) : 0x69);
            }
    return writeTemp(f);
}

static void testDsdToPcm() {
    int fd = makeDsfSine(1.0);
    for (int variant = 0; variant < 2; ++variant) {
        const OutputCaps caps = variant == 0 ? OutputCaps{{}, true} : OutputCaps{{44100, 48000, 96000, 192000}, true};
        const uint32_t expect = variant == 0 ? 88200 : 96000;
        Engine e;
        lseek(fd, 0, SEEK_SET);
        e.openFile(fd, 1);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        CHECK(e.wire().dsdToPcm && e.wire().sampleRate == expect && !e.wire().dop);
        auto v = drain(e, 1u << 22);
        const size_t n = v.size() / 2;
        CHECK(n + 2 >= expect && n <= expect + 2);
        const Tone t = fitTone(v, 0, expect / 10, n - expect / 10, 1000, expect);
        CHECK(fabs(t.amp - 0.5) < 0.005);   // nivel 0 dB: 50 % de modulación = −6 dBFS
        CHECK(fabs(t.phase) < 0.003);   // retardo del FIR compensado
        CHECK(t.snrDb > 50);   // el límite es el modulador de 2.º orden de la prueba, no el conversor
        printf("  DSD64 → PCM %u kHz: %zu frames, amplitud %.4f, fase %.1e rad, SNR %.0f dB (%s)\n", expect / 1000 * (expect % 1000 ? 1 : 1),
               n, t.amp, t.phase, t.snrDb, e.conversion().c_str());
    }
    close(fd);
}

// PCM convertido → DSD convertido en el mismo cable (88,2 → 96 kHz y DSD64 → 96 kHz): gapless y salto.
// Antes se usaba el formato del cable abierto por la pista PCM y el DSD salía crudo como ruido blanco.
static void testPcmThenDsdSameWire() {
    const OutputCaps caps{{44100, 48000, 96000, 192000}, true};
    auto ref = sine(44100, 88200, 1000, 0.5, 24);
    std::string pcm = makeFlac("mix_pcm", ref, 88200, 24);
    int dsf = makeDsfSine(1.0);
    std::string err;
    for (int variant = 0; variant < 2; ++variant) {
        Engine e;
        int fd = open(pcm.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        lseek(dsf, 0, SEEK_SET);
        auto dec = openDecoder(dsf, err);
        CHECK(dec != nullptr);
        std::vector<int32_t> v;
        if (variant == 0) {
            CHECK(e.setNext(std::move(dec), 2).find("\"gapless\":true") != std::string::npos);
            v = drain(e, 1u << 22);
            CHECK(v.size() / 2 > 48000 + 90000);
            v.erase(v.begin(), v.begin() + 2 * 48000);   // la pista PCM (0,5 s a 96 kHz)
        } else {
            drain(e, 4800);
            CHECK(e.jump(dec, 2));
            std::this_thread::sleep_for(std::chrono::milliseconds(60));
            v = drain(e, 1u << 22);
        }
        const size_t n = v.size() / 2;
        CHECK(n > 90000);
        const Tone t = fitTone(v, 0, 9600, n - 9600, 1000, 96000);
        CHECK(fabs(t.amp - 0.5) < 0.005 && t.snrDb > 50);
        printf("  FLAC 88,2 remuestreado → DSD64 convertido, mismo cable de 96 kHz (%s): amplitud %.4f, SNR %.0f dB\n",
               variant == 0 ? "gapless" : "salto", t.amp, t.snrDb);
    }
    close(dsf);
}

static void testVolume() {
    const int rate = 96000;
    auto ref = refSignal(96000, 2, 24, rate);
    std::string path = makeFlac("vol", ref, rate, 24);
    Engine e;
    e.setVolume(0.5);
    int fd = open(path.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    e.setOutputBits(24);
    auto half = drain(e, 48000);
    // Mitad exacta más el dither TPDF (±1 LSB de 24 bits): el error medio debe ser ~0 y el máximo ≤ 2 LSB.
    double sum = 0, worst = 0;
    for (size_t i = 0; i < half.size(); ++i) {
        const double got = (half[i] >> 8), want = ref[i] * 0.5;
        sum += got - want;
        worst = std::max(worst, fabs(got - want));
    }
    CHECK(half.size() == 96000);
    CHECK(worst <= 2.0 && fabs(sum / half.size()) < 0.05);
    // De vuelta al 100 %: tras la rampa de 10 ms, la señal vuelve a ser idéntica (bit-perfect).
    e.setVolume(1.0);
    auto rest = drain(e, 48000);
    CHECK(rest.size() == 96000);
    bool exact = true;
    size_t bad = 0;
    for (size_t i = 2 * 2000; exact && i < rest.size(); ++i) { exact = rest[i] == (int32_t)((uint32_t)ref[96000 + i] << 8); bad = i; }
    if (!exact) fprintf(stderr, "volumen: muestra %zu: %08x vs %08x\n", bad, rest[bad], (uint32_t)ref[96000 + bad] << 8);
    CHECK(exact);
    printf("  Volumen al 50 %%: error máximo %.0f LSB con dither, medio %.3f; al volver al 100 %% es bit a bit\n", worst, sum / half.size());
}

// D-288: la salida se abre callada (en pausa), se decide el volumen y recién entonces se suelta la música. El primer
// cuadro ya va con la ganancia pedida, aunque la salida anterior sonara a 0 dB o a otro volumen.
static void testArmedStart(int dsf) {
    const int rate = 48000;
    const size_t burst = 480;   // 10 ms, lo que antes sonaba al volumen viejo
    const double gain = pow(10.0, -30.0 / 20);
    auto tone = sine(rate, rate, 1000, 0.8, 24);
    std::string path = makeFlac("armed", tone, rate, 24), err;
    auto peak = [](const std::vector<int32_t>& v) {
        double m = 0;
        for (int32_t x : v) m = std::max(m, fabs(x / 2147483648.0));
        return m;
    };
    auto isZero = [](const std::vector<int32_t>& v) { return std::all_of(v.begin(), v.end(), [](int32_t x) { return x == 0; }); };
    auto openArmed = [&](Engine& e, int fd, DsdMode mode) {
        e.setPaused(true);
        e.openFile(fd, 1);
        CHECK(e.prepare(mode, err));
        e.setOutputBits(24);
    };
    std::vector<int32_t> buf(burst * 2, 1);
    int fd = open(path.c_str(), O_RDONLY);

    // De 0 dB (la pista anterior) a −30 dB, y al revés: de −30 dB a −6 dB. Ni un cuadro de música antes de soltar.
    for (const auto& [before, after] : {std::pair{1.0, gain}, std::pair{gain, 0.5}}) {
        Engine e;
        e.setVolume(before);
        lseek(fd, 0, SEEK_SET);
        openArmed(e, fd, DsdMode::DoP);
        for (int i = 0; i < 5; ++i) CHECK(e.pull(buf.data(), burst) == 0 && isZero(buf));
        CHECK(statNum(stats(e), "framesReal") == 0);
        e.setVolume(after);
        CHECK(e.pull(buf.data(), burst) == 0 && isZero(buf));   // ajustar el volumen no la suelta
        e.setPaused(false);
        CHECK(e.pull(buf.data(), burst) == burst);
        double worst = 0;
        for (size_t i = 0; i < buf.size(); ++i) worst = std::max(worst, fabs((buf[i] >> 8) - tone[i] * after));
        CHECK(worst <= 2.0);   // dither: ±2 LSB de 24 bits desde el primer cuadro
        printf("  Arranque armado: volumen anterior %.4f, pedido %.4f → pico de los primeros 10 ms %.4f (error máximo %.0f LSB)\n",
               before, after, peak(buf), worst);
    }
    // Al 100 % y sin procesamiento sigue siendo bit a bit desde la primera muestra: soltar no agrega un fundido.
    {
        Engine e;
        e.setVolume(gain);
        lseek(fd, 0, SEEK_SET);
        openArmed(e, fd, DsdMode::DoP);
        e.pull(buf.data(), burst);
        e.setVolume(1.0);
        e.setPaused(false);
        CHECK(sameWire(drain(e, rate), tone, 24, 0, "Arranque armado al 100 %"));
    }
    // Bajar el volumen en pausa: al reanudar no se oye el anterior (la reanudación conserva su fundido de 10 ms, D-29).
    {
        Engine e;
        lseek(fd, 0, SEEK_SET);
        e.openFile(fd, 1);
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, 4800);
        e.setPaused(true);
        for (int i = 0; i < 3; ++i) e.pull(buf.data(), burst);
        e.setVolume(gain);
        e.pull(buf.data(), burst);
        e.setPaused(false);
        CHECK(e.pull(buf.data(), burst) == burst);
        CHECK(peak(buf) <= 0.8 * gain + 1e-6);
        printf("  Volumen bajado en pausa → al reanudar, pico %.4f (tope %.4f)\n", peak(buf), 0.8 * gain);
    }
    close(fd);
    // DoP: silencio 0x69 con los marcadores alternados, que siguen sin saltos al soltar. DSD nativo: 0x69.
    {
        Engine e;
        openArmed(e, dsf, DsdMode::DoP);
        auto all = std::vector<int32_t>();
        for (int i = 0; i < 3; ++i) {
            CHECK(e.pull(buf.data(), burst - 1) == 0);   // impar: el marcador no vuelve a empezar en cada pedido
            all.insert(all.end(), buf.begin(), buf.begin() + (burst - 1) * 2);
        }
        bool quiet = true, marks = true;
        for (int32_t x : all) quiet &= (x & 0x00FFFFFF) == 0x00696900;
        const size_t silent = all.size();
        e.setPaused(false);
        CHECK(e.pull(buf.data(), burst) == burst);
        all.insert(all.end(), buf.begin(), buf.end());
        for (size_t i = 0; i < all.size(); ++i) marks &= ((uint32_t)all[i] >> 24) == (i / 2 % 2 ? 0xFAu : 0x05u);
        CHECK(quiet && marks);
        CHECK((((uint32_t)all[silent] >> 16) & 0xFF) == dsdByte(0, 0) && (((uint32_t)all[silent] >> 8) & 0xFF) == dsdByte(0, 1));
    }
    {
        Engine e;
        openArmed(e, dsf, DsdMode::NativeMsbFirst);
        CHECK(e.pull(buf.data(), burst) == 0);
        CHECK(std::all_of(buf.begin(), buf.end(), [](int32_t x) { return x == 0x69696969; }));
        e.setPaused(false);
        CHECK(e.pull(buf.data(), burst) == burst && ((uint32_t)buf[0] & 0xFF) == dsdByte(0, 0));
        printf("  Armado en DoP y DSD nativo → silencio 0x69 (con marcadores en DoP) y la música entra desde su primer byte\n");
    }
}

// Posición que ve la app (D-11): siempre en tiempo de la pista, aunque el cable vaya a otra frecuencia
// (remuestreo, DSD → PCM), al pasar a la siguiente pista sin pausa, tras un seek y descontando la latencia de la salida.
static double posAfter(Engine& e, size_t frames, int64_t latency = 0) {
    drain(e, frames);
    return statNum(e.statsJson(latency), "position");
}

static void testPosition() {
    const OutputCaps caps{{44100, 48000, 96000, 192000}, true};
    const int rate = 88200;
    auto ref = sine(2 * rate, rate, 1000, 0.5, 24);
    const size_t cut = 77777;
    std::string a = makeFlac("pos_a", slice(ref, 0, cut), rate, 24), b = makeFlac("pos_b", slice(ref, cut, 2 * rate - cut), rate, 24);
    std::string err;
    double worst = 0;
    auto near = [&](double got, double want, double tol, const char* what) {
        worst = std::max(worst, fabs(got - want));
        if (fabs(got - want) > tol) { fprintf(stderr, "%s: posición %.6f, se esperaba %.6f\n", what, got, want); ++failures; }
    };
    // 88,2 → 96 kHz con gapless: la posición de cada pista va en su propio tiempo.
    {
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        CHECK(e.setNext(decoderFor(b), 2).find("\"gapless\":true") != std::string::npos);
        near(posAfter(e, 48000), 0.5, 1e-6, "Remuestreo, pista 1");
        CHECK(statNum(stats(e), "trackId") == 1);
        CHECK(fabs(statNum(stats(e), "duration") - (double)cut / rate) < 1e-4);
        near(posAfter(e, 42000), 90000.0 / 96000 - (double)cut / rate, 1e-4, "Remuestreo, pista 2 tras el gapless");
        CHECK(statNum(stats(e), "trackId") == 2);
        CHECK(fabs(statNum(stats(e), "duration") - (double)(2 * rate - cut) / rate) < 1e-4);
        near(posAfter(e, 9600, 4800), 99600.0 / 96000 - (double)cut / rate - 0.05, 1e-4, "Remuestreo, con 50 ms de latencia");
    }
    // Seek con remuestreo: la posición arranca en el punto pedido.
    {
        Engine e;
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.seek(1, 0.25));
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        near(posAfter(e, 9600), 0.35, 1e-6, "Seek a 0,25 s remuestreado");
        CHECK(e.seek(1, 0.6));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        near(posAfter(e, 4800), 0.65, 1e-3, "Seek a 0,6 s en marcha");
    }
    // DSD64 → PCM 96 kHz: un segundo de DSD es un segundo en la barra.
    {
        int dsf = makeDsfSine(1.0);
        Engine e;
        e.openFile(dsf, 1);
        close(dsf);
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        CHECK(e.wire().dsdToPcm && e.wire().sampleRate == 96000);
        CHECK(fabs(statNum(stats(e), "duration") - 1.0) < 1e-4);
        near(posAfter(e, 24000), 0.25, 1e-6, "DSD → PCM");
        CHECK(e.seek(1, 0.5));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        near(posAfter(e, 9600), 0.6, 1e-3, "DSD → PCM tras un seek");
    }
    printf("  Posición en tiempo de la pista (remuestreo, gapless, seek, DSD → PCM, latencia): error máximo %.2f ms\n", worst * 1000);
}

// ---------------------------------------------------------------- fase 5: ecualizador, crossfeed, balance y ReplayGain

static std::string makeFlacMeta(const std::string& name, const std::vector<int32_t>& s, int rate, int bits, const std::string& meta) {
    std::string wav = tmpDir + "/" + name + ".wav", flac = tmpDir + "/" + name + ".flac";
    writeFile(wav, makeWav(s, 2, rate, bits));
    if (!ffmpegConvert(wav, flac, "-c:a flac " + meta)) { fprintf(stderr, "No se pudo generar %s\n", flac.c_str()); failures++; }
    return flac;
}

static DspConfig eqOf(std::initializer_list<EqBand> bands, double preamp) {
    DspConfig c;
    c.eqOn = true;
    c.preampDb = preamp;
    for (const EqBand& b : bands) c.band[c.bands++] = b;
    return c;
}

static std::vector<int32_t> playWith(const std::string& path, Engine& e) {
    int fd = open(path.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    e.setOutputBits(24);
    return drain(e, 1u << 24);
}

static void testEqResponse() {
    const int rate = 48000;
    const EqBand peak{EqType::Peak, 1000, 6, 1.41}, shelf{EqType::LowShelf, 120, -4, 0.7}, hp{EqType::HighPass, 30, 0, 0.707};
    const DspConfig cfg = eqOf({peak, shelf, hp}, -6);
    double worst = 0;
    for (double f : {60.0, 250.0, 1000.0, 2500.0, 9000.0}) {
        const double amp = 0.25;
        std::string path = makeFlac("eq" + std::to_string((int)f), sine(rate, rate, f, amp, 24), rate, 24);
        Engine e;
        e.setDsp(cfg);
        auto out = playWith(path, e);
        CHECK(out.size() == (size_t)rate * 2);
        if (out.size() != (size_t)rate * 2) return;
        const Tone t = fitTone(out, 0, rate / 4, rate, f, rate);
        const double got = 20 * log10(t.amp / amp);
        double want = cfg.preampDb;
        for (int i = 0; i < cfg.bands; ++i) want += biquadDb(biquadFor(cfg.band[i], rate), f, rate);
        worst = std::max(worst, fabs(got - want));
        if (fabs(got - want) > 0.02) fprintf(stderr, "ecualizador a %.0f Hz: %.3f dB, se esperaba %.3f\n", f, got, want);
    }
    CHECK(worst <= 0.02);
    printf("  Ecualizador (pico, shelf y paso alto, preamp −6): la curva medida coincide con la calculada (error máx. %.4f dB)\n", worst);
}

static void testEqFlatIsBitPerfect() {
    const int rate = 96000;
    auto ref = refSignal(48000, 2, 24, rate);
    std::string path = makeFlac("eqflat", ref, rate, 24);
    Engine e;
    e.setDsp(eqOf({{EqType::Peak, 100, 0, 1}, {EqType::Peak, 1000, 0, 1}, {EqType::LowShelf, 80, 0, 0.7}}, 0));
    auto out = playWith(path, e);
    bool exact = out.size() == ref.size();
    for (size_t i = 0; exact && i < out.size(); ++i) exact = out[i] == (int32_t)((uint32_t)ref[i] << 8);
    CHECK(exact);
    printf("  Ecualizador en plano: no toca la señal (bit a bit)\n");
}

static void testEqChangeWithoutClick() {
    const int rate = 48000;
    const double f = 200, amp = 0.4;
    std::string path = makeFlac("eqclick", sine(rate, rate, f, amp, 24), rate, 24);
    Engine e;
    int fd = open(path.c_str(), O_RDONLY);
    e.openFile(fd, 1);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    e.setOutputBits(24);
    auto a = drain(e, rate * 3 / 10);
    e.setDsp(eqOf({{EqType::Peak, f, 6, 1}}, 0));   // +6 dB justo donde está el tono, a mitad de la canción
    auto b = drain(e, rate * 4 / 10);
    e.setDsp(DspConfig{});                           // y de vuelta a apagado
    auto c = drain(e, rate);
    std::vector<int32_t> all = a;
    all.insert(all.end(), b.begin(), b.end());
    all.insert(all.end(), c.begin(), c.end());
    CHECK(all.size() == (size_t)rate * 2);
    // Pendiente máxima de un seno de amplitud 2·amp: un salto (clic) la superaría con creces.
    const double limit = 2 * amp * 2 * M_PI * f / rate * 1.15;
    double worst = 0;
    for (size_t i = 2; i < all.size(); i += 2) worst = std::max(worst, fabs((all[i] - all[i - 2]) / 2147483648.0));
    CHECK(worst <= limit);
    const Tone mid = fitTone(all, 0, rate * 4 / 10, rate * 7 / 10, f, rate);
    CHECK(fabs(20 * log10(mid.amp / amp) - 6) < 0.05);
    printf("  Cambiar la curva sonando: sin clics (pendiente máx. %.4f, límite %.4f) y +6 dB exactos tras el fundido\n", worst, limit);
}

static void testBalanceAndCrossfeed() {
    const int rate = 48000;
    {   // balance a la derecha: la izquierda baja a la mitad
        std::string path = makeFlac("bal", sine(rate, rate, 440, 0.3, 24), rate, 24);
        Engine e;
        DspConfig c; c.balance = 0.5;
        e.setDsp(c);
        auto out = playWith(path, e);
        const Tone l = fitTone(out, 0, 4800, rate, 440, rate), r = fitTone(out, 1, 4800, rate, 440, rate);
        CHECK(fabs(l.amp / r.amp - 0.5) < 0.001 && fabs(r.amp - 0.3) < 0.001);
        printf("  Balance 50 %% a la derecha: izquierda %.3f, derecha %.3f\n", l.amp, r.amp);
    }
    // Crossfeed medio (Chu Moy, 6 dB): una señal solo en la izquierda llega a la derecha −6 dB en graves y casi nada en agudos.
    for (double f : {80.0, 8000.0}) {
        std::vector<int32_t> s;
        const double full = (double)((1 << 23) - 1);
        for (int i = 0; i < rate; ++i) { s.push_back((int32_t)lrint(0.3 * full * sin(2 * M_PI * f * i / rate))); s.push_back(0); }
        std::string path = makeFlac("xf" + std::to_string((int)f), s, rate, 24);
        Engine e;
        DspConfig c; c.crossfeed = 2;
        e.setDsp(c);
        auto out = playWith(path, e);
        const Tone l = fitTone(out, 0, 9600, rate, f, rate), r = fitTone(out, 1, 9600, rate, f, rate);
        const double cross = 20 * log10(r.amp / l.amp);
        if (f < 100) CHECK(cross > -7.0 && cross < -5.0); else CHECK(cross < -14.0);
        printf("  Crossfeed medio a %.0f Hz: el canal opuesto recibe %.1f dB\n", f, cross);
    }
}

static void testReplayGain() {
    const int rate = 44100;
    const double amp = 0.2;
    auto tone = sine(rate, rate, 1000, amp, 24);
    std::string tagged = makeFlacMeta("rg", tone, rate, 24,
        "-metadata REPLAYGAIN_TRACK_GAIN='-6.02 dB' -metadata REPLAYGAIN_TRACK_PEAK=0.2 "
        "-metadata REPLAYGAIN_ALBUM_GAIN='-12.04 dB' -metadata REPLAYGAIN_ALBUM_PEAK=0.25");
    std::string loud = makeFlacMeta("rgloud", tone, rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+12 dB' -metadata REPLAYGAIN_TRACK_PEAK=0.4");
    std::string plain = makeFlac("rgplain", tone, rate, 24);
    {
        int fd = open(tagged.c_str(), O_RDONLY);
        Engine e;
        const std::string info = e.openFile(fd, 1);
        close(fd);
        CHECK(info.find("\"rgTrack\":-6.02") != std::string::npos && info.find("\"rgAlbum\":-12.04") != std::string::npos);
    }
    struct Case { const std::string* path; int mode; double untagged; double want; const char* what; };
    const Case cases[] = {
        {&tagged, 1, 0, -6.02, "pista"}, {&tagged, 2, 0, -12.04, "álbum"},
        {&loud, 1, 0, 20 * log10(1 / 0.4), "pista +12 dB limitada por el pico"},
        {&plain, 1, -3, -3, "sin etiquetas (−3 dB)"},
    };
    for (const Case& k : cases) {
        Engine e;
        e.setReplayGain(k.mode, k.untagged, true);
        auto out = playWith(*k.path, e);
        const double got = 20 * log10(fitTone(out, 0, 4410, rate, 1000, rate).amp / amp);
        CHECK(fabs(got - k.want) < 0.01);
        printf("  ReplayGain %s: %.2f dB (se esperaba %.2f)\n", k.what, got, k.want);
    }
    {   // apagado: bit a bit
        Engine e;
        e.setReplayGain(0, -3, true);
        auto out = playWith(tagged, e);
        bool exact = out.size() == tone.size();
        for (size_t i = 0; exact && i < out.size(); ++i) exact = out[i] == (int32_t)((uint32_t)tone[i] << 8);
        CHECK(exact);
    }
}

// D-137: el lector de símbolos encuentra una función de una biblioteca ya cargada en la misma dirección que dlsym.
static void testElfSymbols() {
    int e = 0;
    volatile double y = frexp(0.75, &e);
    (void)y;
    ElfSymbols lib;
    CHECK(lib.open("libm.so.6"));
    void* mine = lib.find("frexp");
    void* sys = dlsym(dlopen("libm.so.6", RTLD_NOW | RTLD_NOLOAD), "frexp");
    CHECK(mine != nullptr && mine == sys);
    CHECK(lib.find("no_existe_esta_funcion") == nullptr);
    ElfSymbols missing;
    CHECK(!missing.open("libnoexiste.so") && !missing.error().empty());
}

// ---------------------------------------------------------------- D-140: análisis (MQA, bits reales, corte)

static std::vector<int32_t> noise(size_t frames, int bits, uint32_t seed, double amp = 0.3) {
    std::vector<int32_t> v;
    const double maxv = (double)((1 << (bits - 1)) - 1);
    uint32_t r = seed;
    for (size_t i = 0; i < frames * 2; ++i) {
        r = r * 1664525u + 1013904223u;
        v.push_back((int32_t)(((double)(r >> 8) / 16777216.0 * 2 - 1) * amp * maxv));
    }
    return v;
}

// Pasa un archivo entero por un analizador (como lo hace el motor) y devuelve su JSON.
static std::string analyzeFile(const std::string& path) {
    auto d = decoderFor(path);
    if (!d) return "";
    Analyzer a(d->format());
    std::vector<int32_t> buf(4096 * d->format().channels);
    size_t got;
    while (!a.done() && (got = d->readPcm(buf.data(), 4096)) > 0) a.feed(buf.data(), got);
    a.finish();
    return a.json();
}

static bool has(const std::string& j, const char* s) { return j.find(s) != std::string::npos; }

static void testAnalyzer() {
    const int sec = 12;
    // 1) Ruido 24/96 de banda completa: bien, sin corte ni MQA.
    std::string full = makeFlac("an_full", noise(96000 * sec, 24, 7), 96000, 24);
    std::string j = analyzeFile(full);
    printf("  análisis 24/96 banda completa: %s\n", j.c_str());
    CHECK(has(j, "\"verdict\":\"ok\"") && has(j, "\"cutoffHz\":0") && has(j, "\"realBits\":24") && has(j, "\"mqa\":0"));

    // 2) Un 44,1 kHz llevado a 96 kHz: corte cerca de 22 kHz.
    std::string cd = makeFlac("an_cd", noise(44100 * sec, 24, 9), 44100, 24);
    std::string up = tmpDir + "/an_up.flac";
    CHECK(ffmpegConvert(cd, up, "-ar 96000 -c:a flac -sample_fmt s32"));
    j = analyzeFile(up);
    printf("  análisis 44,1 → 96: %s\n", j.c_str());
    CHECK(has(j, "\"upsampled\":true") && has(j, "\"verdict\":\"suspect\""));

    // 3) Un CD que salió de un MP3 de 128 kbps: corte bajo (con pérdida).
    std::string mp3 = tmpDir + "/an.mp3", fromMp3 = tmpDir + "/an_mp3.flac";
    CHECK(ffmpegConvert(cd, mp3, "-c:a libmp3lame -b:a 128k"));
    CHECK(ffmpegConvert(mp3, fromMp3, "-c:a flac -sample_fmt s16"));
    j = analyzeFile(fromMp3);
    printf("  análisis CD desde MP3: %s\n", j.c_str());
    CHECK(has(j, "\"lossy\":true") && has(j, "\"upsampled\":false"));

    // 4) 24 bits rellenado desde 16: los 8 bits de abajo siempre en cero.
    std::vector<int32_t> pad = noise(48000 * sec, 16, 11);
    for (int32_t& v : pad) v *= 256;
    j = analyzeFile(makeFlac("an_pad", pad, 48000, 24));
    printf("  análisis 24 rellenado: %s\n", j.c_str());
    CHECK(has(j, "\"padded\":true") && has(j, "\"realBits\":16"));

    // 5) Firma MQA en el bit 4 de (izq XOR der), varias veces.
    std::vector<int32_t> mqa = noise(44100 * sec, 24, 13);
    const uint64_t sync = 0xBE0498C88ull;
    // Después de la firma: frecuencia original 96 kHz (código 9: base 48 kHz, múltiplo 2) y origen 12 (Studio).
    auto after = [](int m) -> int {
        const unsigned c = 9, prov = 12;
        if (m >= 3 && m <= 6) return (c >> (6 - m)) & 1;
        if (m >= 29 && m <= 33) return (prov >> (33 - m)) & 1;
        return 0;
    };
    for (size_t start = 5000; start + 80 < 44100 * (size_t)sec; start += 20000)
        for (int b = 0; b < 36 + 34; ++b) {
            const int bit = b < 36 ? (int)((sync >> (35 - b)) & 1) : after(b - 35);
            int32_t& l = mqa[(start + b) * 2];
            int32_t& r = mqa[(start + b) * 2 + 1];
            if ((((l ^ r) >> 4) & 1) != bit) r ^= 1 << 4;
        }
    j = analyzeFile(makeFlac("an_mqa", mqa, 44100, 24));
    printf("  análisis con firma MQA: %s\n", j.c_str());
    CHECK(has(j, "\"mqaBit\":4") && !has(j, "\"mqa\":0") && !has(j, "\"mqa\":1,"));
    CHECK(has(j, "\"mqaRate\":96000") && has(j, "\"mqaStudio\":true"));

    // 5b) D-145: lo mismo sin reproducir, solo MQA, desde el archivo (y uno sin firma).
    {
        std::string f = makeFlac("an_mqa2", mqa, 44100, 24);
        int fd = open(f.c_str(), O_RDONLY);
        std::string m = analyzeMqaFile(fd, 10.0);
        close(fd);
        printf("  solo MQA, desde el archivo: %s\n", m.c_str());
        CHECK(has(m, "\"mqaBit\":4") && has(m, "\"mqaRate\":96000") && !has(m, "\"mqa\":0") && !has(m, "\"mqa\":1,"));
        fd = open(full.c_str(), O_RDONLY);
        m = analyzeMqaFile(fd, 10.0);
        close(fd);
        printf("  solo MQA, sin firma: %s\n", m.c_str());
        CHECK(has(m, "\"mqa\":0"));
    }

    // 6) El motor publica el análisis de la pista que suena (en las estadísticas).
    Engine e;
    OutputCaps caps;
    play(up, caps, e);
    const std::string st = e.statsJson();
    CHECK(has(st, "\"analysis\":{") && has(st, "\"upsampled\":true"));
}

// D-148: conversión de descargas a FLAC 16 (Intermedia) y Opus 160 (Bajo espacio).
static std::string probeTag(const std::string& path, const char* tag) {
    std::string cmd = std::string("ffprobe -v error -show_entries format_tags=") + tag + ":stream_tags=" + tag +
        " -of default=nw=1:nk=1 '" + path + "' 2>/dev/null";
    std::string out;
    if (FILE* f = popen(cmd.c_str(), "r")) {
        char b[256];
        while (fgets(b, sizeof b, f)) out += b;
        pclose(f);
    }
    while (!out.empty() && (out.back() == '\n' || out.back() == '\r')) out.pop_back();
    return out.substr(0, out.find('\n'));
}

static std::string transcode(const std::string& in, const std::string& out, TranscodeTarget t, TranscodeJob* job = nullptr) {
    int fd = open(in.c_str(), O_RDONLY);
    std::string r = transcodeFile(fd, out, t, {{"TITLE", "Canción de prueba"}, {"ARTIST", "Nimbeat"}}, job);
    close(fd);
    return r;
}

static double peakOf(const std::vector<int32_t>& v, size_t from) {
    double p = 0;
    for (size_t i = from; i < v.size(); ++i) p = std::max(p, std::fabs(v[i] / 2147483648.0));
    return p;
}

static void testTranscode() {
    CHECK(intermediateRate(44100) == 44100 && intermediateRate(48000) == 48000 && intermediateRate(88200) == 44100);
    CHECK(intermediateRate(96000) == 48000 && intermediateRate(176400) == 44100 && intermediateRate(192000) == 48000);
    CHECK(intermediateRate(32000) == 32000);

    // Un seno de 1 kHz a −6 dBFS, 3 s en 24/96, con ReplayGain en las etiquetas.
    const int rate = 96000;
    const size_t frames = 3 * rate;
    std::vector<int32_t> ref;
    for (size_t i = 0; i < frames; ++i) {
        const int32_t v = (int32_t)std::lround(0.5 * 8388607 * sin(2 * M_PI * 1000.0 * i / rate));
        ref.push_back(v); ref.push_back(v);
    }
    const std::string src = makeFlacMeta("tc_src", ref, rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='-3.50 dB' -metadata REPLAYGAIN_TRACK_PEAK=0.5");

    // Intermedia: 24/96 → FLAC 16/48 con dither.
    const std::string mid = tmpDir + "/tc_mid.flac";
    std::string j = transcode(src, mid, TranscodeTarget::Flac16);
    printf("  24/96 → Intermedia: %s\n", j.c_str());
    CHECK(has(j, "\"format\":\"FLAC\"") && has(j, "\"rate\":48000") && has(j, "\"bits\":16"));
    std::string info;
    auto v = decodeFile(mid, info);
    CHECK(has(info, "\"sampleRate\":48000") && has(info, "\"bits\":16") && has(info, "\"lossless\":true"));
    const size_t outFrames = v.size() / 2;
    CHECK(outFrames >= 3 * 48000 - 4 && outFrames <= 3 * 48000 + 4);   // misma duración
    const double p = peakOf(v, 1000);
    CHECK(std::fabs(p - 0.5) < 0.01);                                      // mismo nivel
    CHECK(probeTag(mid, "TITLE") == "Canción de prueba" && probeTag(mid, "ARTIST") == "Nimbeat");
    CHECK(probeTag(mid, "REPLAYGAIN_TRACK_GAIN") == "-3.50 dB");

    // Bajo espacio: Opus 160 a 48 kHz.
    const std::string low = tmpDir + "/tc_low.opus";
    j = transcode(src, low, TranscodeTarget::Opus160);
    printf("  24/96 → Bajo espacio: %s\n", j.c_str());
    CHECK(has(j, "\"format\":\"Opus\"") && has(j, "\"rate\":48000"));
    v = decodeFile(low, info);
    CHECK(has(info, "\"sampleRate\":48000") && has(info, "\"lossless\":false"));
    const double secs = v.size() / 2 / 48000.0;
    CHECK(std::fabs(secs - 3.0) < 0.03);                                   // sin relleno de más (pre-skip respetado)
    CHECK(std::fabs(peakOf(v, 4000) - 0.5) < 0.03);
    CHECK(probeTag(low, "TITLE") == "Canción de prueba");
    CHECK(probeTag(low, "REPLAYGAIN_TRACK_GAIN") == "-3.50 dB");
    struct stat a{}, b{};
    stat(mid.c_str(), &a); stat(low.c_str(), &b);
    printf("  tamaños: original %lld B, Intermedia %lld B, Bajo espacio %lld B\n", (long long)[&] { struct stat c{}; stat(src.c_str(), &c); return c.st_size; }(), (long long)a.st_size, (long long)b.st_size);
    CHECK(b.st_size < a.st_size);

    // 16/44,1 mono → Intermedia queda 16/44,1 (estéreo).
    auto mono = refSignal(44100, 1, 16, 44100);
    const std::string monoWav = tmpDir + "/tc_mono.wav", monoOut = tmpDir + "/tc_mono.flac";
    writeFile(monoWav, makeWav(mono, 1, 44100, 16));
    j = transcode(monoWav, monoOut, TranscodeTarget::Flac16);
    CHECK(has(j, "\"rate\":44100") && has(j, "\"bits\":16"));
    v = decodeFile(monoOut, info);
    CHECK(v.size() == mono.size() * 2);

    // DSD64 → Intermedia: FLAC 24/88,2.
    {
        const std::string dsf = tmpDir + "/tc.dsf";
        int fd = makeDsf(2822400 / 8);   // 1 s
        std::vector<uint8_t> data;
        lseek(fd, 0, SEEK_SET);
        uint8_t buf[65536];
        for (ssize_t n; (n = read(fd, buf, sizeof buf)) > 0;) data.insert(data.end(), buf, buf + n);
        close(fd);
        writeFile(dsf, data);
        const std::string out = tmpDir + "/tc_dsd.flac";
        j = transcode(dsf, out, TranscodeTarget::Flac16);
        printf("  DSD64 → Intermedia: %s\n", j.c_str());
        CHECK(has(j, "\"rate\":88200") && has(j, "\"bits\":24"));
        v = decodeFile(out, info);
        CHECK(has(info, "\"sampleRate\":88200") && has(info, "\"bits\":24"));
        CHECK(std::fabs(v.size() / 2 / 88200.0 - 1.0) < 0.01);
    }

    // Cancelar: error y sin archivo a medias.
    TranscodeJob job;
    job.cancel = true;
    const std::string cancelled = tmpDir + "/tc_cancel.flac";
    j = transcode(src, cancelled, TranscodeTarget::Flac16, &job);
    CHECK(has(j, "\"error\":\"cancelado\"") && access(cancelled.c_str(), F_OK) != 0);

    // Un archivo que no es audio: error claro.
    const std::string junk = tmpDir + "/tc_junk.flac";
    writeFile(junk, std::vector<uint8_t>(1000, 7));
    j = transcode(junk, tmpDir + "/tc_junk_out.flac", TranscodeTarget::Opus160);
    CHECK(has(j, "\"error\"") && access((tmpDir + "/tc_junk_out.flac").c_str(), F_OK) != 0);
}

// ---------------------------------------------------------------- D-289: archivos incompletos y errores de lectura

// Fallos de disco simulados. El ejecutable define pread y write: el motor los usa sin saberlo. Solo afectan al archivo
// que se diga (el motor duplica el descriptor, así que se reconoce por su inodo).
static struct Faults {
    std::atomic<ino_t> read{0}, write{0};
    std::atomic<int64_t> readFrom{0};      // las lecturas que pasan de aquí fallan con readError
    std::atomic<int64_t> readTo{INT64_MAX};
    std::atomic<int> readTimes{1 << 30};   // ... tantas veces, y después ya no
    std::atomic<int> readError{0};         // 0: no fallan
    std::atomic<int> reads{0}, failRead{0}, failRun{1};   // fallan failRun lecturas seguidas desde la número failRead
    std::atomic<bool> half{false};         // antes de fallar, una entrega la mitad
    std::atomic<int> failed{0};            // cuántas fallaron
    std::atomic<int> slowMs{0};            // lo que tarda en fallar cada una (la nube reintentando)
    std::atomic<int> failEvery{0};         // falla una de cada tantas, y la siguiente ya no
    std::atomic<bool> hang{false};         // las que pasan de readFrom no contestan (conexión colgada) hasta quitarlo
    std::atomic<int> hung{0};              // cuántas están así ahora
    std::atomic<int> release{0};           // al subirlo se sueltan las que ya estaban colgadas; las nuevas se cuelgan igual
    std::atomic<bool> interrupt{false};    // cada lectura se interrumpe una vez (EINTR) y además devuelve la mitad
    std::atomic<int64_t> writeRoom{-1};    // bytes que caben en el disco (−1: sin límite)
    std::atomic<int> syncError{0};         // 0: fsync no falla
    std::atomic<int> writes{0}, failWrite{-1};   // falla la escritura número failWrite
    void clear() { read = 0; write = 0; readFrom = 0; readTo = INT64_MAX; readTimes = 1 << 30; readError = 0; hang = false; failEvery = 0; reads = 0; failRead = 0; failRun = 1; half = false; failed = 0; slowMs = 0; interrupt = false; writeRoom = -1; syncError = 0; writes = 0; failWrite = -1; }
} faults;

static ino_t inodeOf(int fd) { struct stat st{}; return fstat(fd, &st) == 0 ? st.st_ino : 0; }
static ino_t inodeOf(const std::string& path) { struct stat st{}; return stat(path.c_str(), &st) == 0 ? st.st_ino : 0; }

extern "C" ssize_t pread(int fd, void* dst, size_t n, off_t at) {
    if (faults.read && inodeOf(fd) == faults.read) {
        thread_local bool again = false;
        if (faults.interrupt && !(again = !again)) { errno = EINTR; return -1; }
        if (faults.interrupt && n > 1) n /= 2;
        auto fail = [](int e) {
            ++faults.failed;
            if (faults.slowMs) std::this_thread::sleep_for(std::chrono::milliseconds(faults.slowMs));
            errno = e;
            return (ssize_t)-1;
        };
        if (const int k = ++faults.reads - faults.failRead; faults.failRead && k >= 0) {
            if (k == 0 && faults.half) n = std::max<size_t>(1, n / 2);
            else if (k - faults.half < faults.failRun) return fail(EIO);
        }
        if (faults.failEvery && faults.reads % faults.failEvery == 0) return fail(EIO);
        if (faults.hang && at >= faults.readFrom) {
            const int released = faults.release;
            ++faults.hung;
            while (faults.hang && faults.release == released) std::this_thread::sleep_for(std::chrono::milliseconds(1));
            --faults.hung;
        }
        if (faults.readError && faults.readTimes > 0) {
            if (at >= faults.readFrom && at < faults.readTo && faults.readTimes > 0) { --faults.readTimes; return fail(faults.readError); }
            if (at < faults.readFrom) n = std::min<size_t>(n, (size_t)(faults.readFrom - at));   // lo que alcanzó a llegar
        }
    }
    return syscall(SYS_pread64, fd, dst, n, at);
}

extern "C" int fsync(int fd) {
    if (faults.syncError) { errno = faults.syncError; return -1; }
    return (int)syscall(SYS_fsync, fd);
}

extern "C" ssize_t write(int fd, const void* src, size_t n) {
    // La salida es un archivo que todavía no existe: se reconoce por no ser la terminal ni una tubería.
    struct stat st{};
    if ((faults.writeRoom >= 0 || faults.failWrite >= 0) && fd > 2 && fstat(fd, &st) == 0 && S_ISREG(st.st_mode)) {
        if (faults.writes++ == faults.failWrite) { errno = EIO; return -1; }
        if (faults.writeRoom >= 0) {
            if (faults.writeRoom == 0) { errno = ENOSPC; return -1; }
            n = std::min<size_t>(n, (size_t)faults.writeRoom);
            faults.writeRoom -= (int64_t)n;
        }
    }
    return syscall(SYS_write, fd, src, n);
}

static std::vector<uint8_t> readAll(const std::string& path) {
    std::vector<uint8_t> v;
    if (FILE* f = fopen(path.c_str(), "rb")) {
        uint8_t b[65536];
        for (size_t n; (n = fread(b, 1, sizeof b, f)) > 0;) v.insert(v.end(), b, b + n);
        fclose(f);
    }
    return v;
}

static std::string cutFile(const std::string& path, double part, const std::string& name) {
    auto v = readAll(path);
    v.resize((size_t)(v.size() * part));
    const std::string out = tmpDir + "/" + name + path.substr(path.rfind('.'));
    writeFile(out, v);
    return out;
}

// Lo que informa el motor al terminar de sonar [path]: vacío si la pista terminó; si no, el objeto "interrupted".
static std::string interruptedIn(const std::string& st) {
    const size_t p = st.find("\"interrupted\":{");
    return p == std::string::npos ? "" : st.substr(p + 14, st.find('}', p) - p - 13);
}
struct Heard { size_t frames; bool finished; std::string cut; };
static Heard hear(const std::string& path, std::vector<int32_t>* wire = nullptr) {
    std::string info;
    int fd = open(path.c_str(), O_RDONLY);
    Engine e;
    info = e.openFile(fd, 7);
    close(fd);
    std::string err;
    if (has(info, "\"error\"") || !e.prepare(DsdMode::DoP, err)) return {0, false, info + err};
    auto v = drain(e, 1u << 24);
    if (wire) *wire = v;
    return {v.size() / 2, e.finished(), interruptedIn(stats(e))};
}

static std::vector<std::string> filesIn(const std::string& dir) {
    std::vector<std::string> v;
    for (const auto& f : std::filesystem::directory_iterator(dir)) v.push_back(f.path().filename().string());
    std::sort(v.begin(), v.end());
    return v;
}

static void testInterruptedReads() {
    const int rate = 48000;
    const size_t frames = 3 * rate;
    auto ref = refSignal(frames, 2, 24, rate);
    const std::string whole = makeFlac("in_whole", ref, rate, 24);
    const std::string cut = cutFile(whole, 0.55, "in_cut");

    // Íntegro: termina y no se avisa nada.
    std::vector<int32_t> wire;
    Heard h = hear(whole, &wire);
    CHECK(h.finished && h.cut.empty() && sameWire(wire, ref, 24, 0, "FLAC íntegro"));

    // Truncado al 55 %: suena lo que hay, la salida termina igual, y se distingue de una pista terminada.
    h = hear(cut);
    printf("  FLAC truncado al 55 %%: %zu de %zu frames · %s\n", h.frames, frames, h.cut.c_str());
    CHECK(h.finished && h.frames > frames / 3 && h.frames < frames * 2 / 3);
    CHECK(has(h.cut, "\"trackId\":7") && has(h.cut, "\"reason\":\"short\""));
    CHECK(fabs(statNum(h.cut, "position") - (double)h.frames / rate) < 0.001);

    // Error de lectura a mitad (la nube no respondió, la tarjeta falló): igual, con el motivo del sistema.
    faults.read = inodeOf(whole);
    faults.readFrom = (int64_t)readAll(whole).size() / 2;
    faults.readError = EIO;
    h = hear(whole);
    faults.clear();
    printf("  FLAC con error de lectura a mitad: %zu frames · %s\n", h.frames, h.cut.c_str());
    CHECK(h.finished && h.frames > frames / 3 && has(h.cut, "\"reason\":\"read\"") && has(h.cut, strerror(EIO)));

    // Lecturas interrumpidas por una señal (EINTR) y cortas: no son un error, la canción sale idéntica.
    faults.read = inodeOf(whole);
    faults.interrupt = true;
    h = hear(whole, &wire);
    faults.clear();
    CHECK(h.finished && h.cut.empty() && sameWire(wire, ref, 24, 0, "FLAC con EINTR"));

    // Un error al abrir dice que no se pudo leer, no que el archivo no tenga audio.
    faults.read = inodeOf(whole);
    faults.readError = EIO;
    h = hear(whole);
    CHECK(has(h.cut, "\"error\":") && has(h.cut, "leer"));
    faults.clear();

    // Tras un corte se puede volver atrás y la canción sigue, sin el aviso viejo.
    {
        int fd = open(whole.c_str(), O_RDONLY);
        Engine e;
        e.openFile(fd, 7);
        close(fd);
        std::string err;
        faults.read = inodeOf(whole);
        faults.readFrom = (int64_t)readAll(whole).size() / 2;
        faults.readError = EIO;
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, rate / 2);
        std::this_thread::sleep_for(std::chrono::milliseconds(200));   // el decodificador ya chocó con el error
        CHECK(interruptedIn(stats(e)).empty());                        // pero todavía suena lo anterior
        faults.clear();
        CHECK(e.seek(7, 1.0));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        auto v = drain(e, 1u << 24);
        CHECK(sameWire(v, slice(ref, rate, frames - rate), 24, rate / 100, "Volver atrás tras un error"));
        CHECK(e.finished() && interruptedIn(stats(e)).empty());
    }

    // En gapless la siguiente sale completa, y el aviso llega cuando se deja de oír la cortada, no antes.
    {
        const size_t heard = hear(cut).frames;
        auto second = refSignal(40000, 2, 24, rate);
        const std::string b = makeFlac("in_second", second, rate, 24);
        int fd = open(cut.c_str(), O_RDONLY);
        Engine e;
        e.openFile(fd, 7);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        CHECK(has(e.setNext(decoderFor(b), 8), "\"gapless\":true"));
        const int64_t latency = 4800;
        drain(e, heard);
        CHECK(interruptedIn(e.statsJson(latency)).empty());
        auto v = drain(e, 4800);
        CHECK(has(interruptedIn(e.statsJson(latency)), "\"trackId\":7"));
        auto rest = drain(e, 1u << 24);
        v.insert(v.end(), rest.begin(), rest.end());
        CHECK(sameWire(v, second, 24, 0, "Pista que sigue a una cortada"));
    }
    printf("  EINTR, volver atrás tras un error y gapless después de una pista cortada: correcto\n");
}

// Lo que hoy suena sigue sonando sin avisos: daños aislados, basura o etiquetas al final y cabeceras con la medida mal puesta.
static void testDamagedButWhole() {
    const int rate = 44100;
    const size_t frames = 3 * rate;
    auto ref = refSignal(frames, 2, 16, rate);
    const std::string flac = makeFlac("dm", ref, rate, 16), wav = tmpDir + "/dm.wav";
    auto whole = [](const std::string& path, size_t want, size_t missing, const char* what) {
        const Heard h = hear(path);
        const bool ok = h.finished && h.cut.empty() && h.frames <= want + 4608 && h.frames + missing >= want;
        if (!ok) { fprintf(stderr, "%s: %zu de %zu frames, terminó %d, %s\n", what, h.frames, want, h.finished, h.cut.c_str()); failures++; }
        const std::string out = tmpDir + "/dm_out.flac";
        const std::string j = transcode(path, out, TranscodeTarget::Flac16);
        if (has(j, "\"error\"")) { fprintf(stderr, "%s: al convertir, %s\n", what, j.c_str()); failures++; }
        unlink(out.c_str());
    };
    const std::vector<uint8_t> good = readAll(flac);
    auto zeros = [&](double at, const char* name) {   // 300 bytes dañados: un bloque de audio ilegible
        auto v = good;
        memset(v.data() + (size_t)(v.size() * at), 0xFF, 300);
        writeFile(tmpDir + "/" + name, v);
        return tmpDir + "/" + name;
    };
    whole(zeros(0.5, "dm_mid.flac"), frames, 4096 * 2, "FLAC con un bloque dañado en medio");
    whole(zeros(0.995, "dm_last.flac"), frames, 4096 * 2, "FLAC con el último bloque dañado");
    auto with = [&](std::vector<uint8_t> v, size_t junk, bool id3, const std::string& name) {
        uint32_t r = 99;
        for (size_t i = 0; i < junk; ++i) { r = r * 1664525u + 1013904223u; v.push_back((uint8_t)(r >> 13)); }
        if (id3) { v.insert(v.end(), {'T', 'A', 'G'}); v.resize(v.size() + 125, ' '); }
        writeFile(tmpDir + "/" + name, v);
        return tmpDir + "/" + name;
    };
    whole(with(good, 0, true, "dm_id3.flac"), frames, 0, "FLAC con etiqueta ID3v1 al final");
    for (const auto& [ext, args] : {std::pair<std::string, std::string>{"mp3", "-c:a libmp3lame -b:a 192k"}, {"ogg", "-c:a libvorbis"}, {"m4a", "-c:a aac"}}) {
        const std::string f = tmpDir + "/dm_src." + ext;
        CHECK(ffmpegConvert(wav, f, args));
        const auto v = readAll(f);
        whole(f, frames, 100, (ext + " íntegro").c_str());
        whole(with(v, 300, true, "dm_junk." + ext), frames, 100, (ext + " con basura y etiqueta al final").c_str());
        whole(with(v, 200000, false, "dm_much." + ext), frames, 100, (ext + " con mucha basura al final").c_str());
        if (ext == "m4a") continue;
        auto hole = v;
        memset(hole.data() + hole.size() / 2, 0x11, 500);
        writeFile(tmpDir + "/dm_hole." + ext, hole);
        whole(tmpDir + "/dm_hole." + ext, frames, 60000, (ext + " con un tramo dañado").c_str());
    }
    // FLAC dentro de un MP4 por fragmentos, como llega Tidal (D-132).
    const std::string frag = tmpDir + "/dm_frag.mp4";
    CHECK(ffmpegConvert(wav, frag, "-c:a flac -strict -2 -movflags +frag_keyframe+empty_moov+default_base_moof+global_sidx -frag_duration 500000"));
    whole(frag, frames, 0, "FLAC en MP4 por fragmentos");
    // WAV: el tamaño declarado con el de la cabecera sumado (común en programas viejos) y los que lo dejan sin escribir.
    auto w = readAll(wav);
    const uint32_t data = (uint32_t)frames * 4;
    for (uint32_t declared : {data + 44, data + 2000, 0u, 0xFFFFFFFFu, 0x7FFFFFFFu, 0x7FFFF000u}) {
        for (int b = 0; b < 4; ++b) w[40 + b] = (uint8_t)(declared >> (8 * b));
        writeFile(tmpDir + "/dm_head.wav", w);
        whole(tmpDir + "/dm_head.wav", frames, 0, ("WAV que declara " + std::to_string(declared) + " bytes").c_str());
    }
    // W64: con otra parte antes del audio, sin el tamaño escrito y con basura al final.
    const std::string w64 = tmpDir + "/dm.w64";
    CHECK(ffmpegConvert(wav, w64, "-c:a copy -metadata title=Prueba"));
    const auto good64 = readAll(w64);
    whole(w64, frames, 0, "W64");
    whole(with(good64, 5001, true, "dm_junk.w64"), frames, 0, "W64 con basura al final");
    const uint8_t dataGuid[] = {'d', 'a', 't', 'a', 0xF3, 0xAC, 0xD3, 0x11};
    const size_t at = (size_t)(std::search(good64.begin(), good64.end(), dataGuid, dataGuid + 8) - good64.begin());
    CHECK(at < 1000);
    for (uint64_t declared : {(uint64_t)1 << 60, (uint64_t)data + 24 + 2000}) {
        auto v = good64;
        for (int b = 0; b < 8; ++b) v[at + 16 + b] = (uint8_t)(declared >> (8 * b));
        writeFile(tmpDir + "/dm_head.w64", v);
        whole(tmpDir + "/dm_head.w64", frames, 0, ("W64 que declara " + std::to_string(declared) + " bytes").c_str());
    }
    auto extra = good64;   // una parte desconocida de 29 bytes, que ocupa 32
    std::vector<uint8_t> part(32, 0x42);
    part[16] = 29;
    std::fill(part.begin() + 17, part.begin() + 24, 0);
    extra.insert(extra.begin() + (long)at, part.begin(), part.end());
    writeFile(tmpDir + "/dm_part.w64", extra);
    whole(tmpDir + "/dm_part.w64", frames, 0, "W64 con otra parte antes");
    CHECK(has(hear(cutFile(tmpDir + "/dm_part.w64", 0.7, "dm_partcut")).cut, "short"));
    printf("  Daños aislados, basura al final y cabeceras de WAV mal puestas (WAV y W64): suenan y se convierten como siempre\n");
}

// Cuánto se nota un archivo cortado, formato por formato.
static void testTruncatedFormats() {
    struct Case { const char* name; const char* ext; const char* args; bool noticed; };
    const Case cases[] = {
        {"FLAC", "flac", "-c:a flac", true}, {"WAV", "wav", "-c:a copy", true}, {"W64", "w64", "-c:a copy", true}, {"AIFF", "aiff", "-c:a pcm_s24be", true},
        {"WavPack", "wv", "-c:a wavpack", true}, {"TTA", "tta", "-c:a tta", true},
        {"ALAC (m4a)", "m4a", "-c:a alac -movflags +faststart", true}, {"AAC (m4a)", "m4a", "-c:a aac -movflags +faststart", true},
        {"MP3", "mp3", "-c:a libmp3lame -b:a 192k", false}, {"Opus", "opus", "-c:a libopus", false},   // su duración es estimada: no se acusa
    };
    const int rate = 48000;
    const std::string src = tmpDir + "/tr_src.wav";
    writeFile(src, makeWav(refSignal(4 * rate, 2, 24, rate), 2, rate, 24));
    for (const Case& c : cases) {
        const std::string f = tmpDir + "/tr_full." + c.ext;
        CHECK(ffmpegConvert(src, f, c.args));
        CHECK(hear(f).cut.empty());
        for (double part : {0.4, 0.9}) {
            const Heard h = hear(cutFile(f, part, "tr_cut"));
            if (h.cut.empty() == c.noticed || !h.finished) {
                fprintf(stderr, "%s cortado al %.0f %%: %zu frames, terminó %d, aviso \"%s\"\n", c.name, part * 100, h.frames, h.finished, h.cut.c_str());
                failures++;
            }
        }
    }
    // DSD: el tamaño lo dice la cabecera. El último bloque incompleto se rellena con silencio, como siempre.
    const size_t bytes = 4096 * 40 + 1000;
    for (int dff = 0; dff < 2; ++dff) {
        int fd = dff ? makeDff(bytes) : makeDsf(bytes);
        const std::string full = tmpDir + (dff ? "/tr.dff" : "/tr.dsf");
        std::vector<uint8_t> v(1 << 20);
        v.resize((size_t)pread(fd, v.data(), v.size(), 0));
        close(fd);
        writeFile(full, v);
        CHECK(hear(full).cut.empty());
        const Heard h = hear(cutFile(full, 0.5, "tr_dsd"));
        CHECK(h.finished && !h.cut.empty() && h.frames < bytes / 2 * 0.55 && h.frames > bytes / 2 * 0.4);
        // Solo falta el relleno del final (DSF) o unos bytes: suena entero.
        auto tail = v;
        tail.resize(v.size() - (dff ? 100 : 3000));
        writeFile(full, tail);
        std::vector<int32_t> wire;
        const Heard t = hear(full, &wire);
        CHECK(t.finished && t.cut.empty() && t.frames + 50 >= bytes / 2);
        bool same = true;
        for (size_t f = 0; f < bytes / 2 - 50; ++f) for (int ch = 0; ch < 2; ++ch) same &= (((uint32_t)wire[f * 2 + ch] >> 16) & 0xFF) == dsdByte(ch, 2 * f);
        CHECK(same);
    }
    printf("  Archivos cortados: se nota en FLAC, WAV, W64, AIFF, WavPack, TTA, M4A, DSF y DFF; MP3 y Opus terminan como siempre\n");
}

// Solo una conversión completa deja un archivo, y nunca pisa uno bueno con uno a medias.
static void testTranscodeOnlyPublishesWhole() {
    const int rate = 96000;
    const std::string src = makeFlac("pu_src", refSignal(3 * rate, 2, 24, rate), rate, 24);
    const std::string dir = tmpDir + "/publish", out = dir + "/song.flac";
    std::filesystem::create_directory(dir);
    const std::vector<uint8_t> previous(1234, 0x5A);
    auto refused = [&](const std::string& j, const char* what) {
        const bool ok = has(j, "\"error\":\"") && filesIn(dir) == std::vector<std::string>{"song.flac"} && readAll(out) == previous;
        if (!ok) { fprintf(stderr, "%s: %s · quedan %zu archivos, la copia anterior %s\n", what, j.c_str(), filesIn(dir).size(), readAll(out) == previous ? "sigue" : "CAMBIÓ"); failures++; }
        return j;
    };
    for (TranscodeTarget t : {TranscodeTarget::Flac16, TranscodeTarget::Opus160}) {
        writeFile(out, previous);
        std::string j = refused(transcode(cutFile(src, 0.55, "pu_cut"), out, t), "Origen truncado");
        CHECK(!has(j, "\"cancelled\":true"));
        printf("  Convertir un FLAC truncado: %s\n", j.c_str());
        refused(transcode(cutFile(src, 0.99, "pu_cut99"), out, t), "Origen truncado al 99 %");

        faults.read = inodeOf(src);
        faults.readFrom = (int64_t)readAll(src).size() / 2;
        faults.readError = EIO;
        refused(transcode(src, out, t), "Error de lectura");
        faults.clear();

        TranscodeJob job;
        std::thread stopper([&] { while (job.done == 0) std::this_thread::yield(); job.cancel = true; });
        CHECK(has(refused(transcode(src, out, t, &job), "Cancelada a mitad"), "\"cancelled\":true"));
        stopper.join();

        // Disco lleno en distintos puntos, también al volver al principio a completar la cabecera.
        faults.writeRoom = 0;
        refused(transcode(src, out, t), "Disco lleno desde el principio");
        faults.writeRoom = 30000;
        refused(transcode(src, out, t), "Disco lleno a mitad");
        faults.clear();
        faults.failWrite = 1 << 30;   // solo contar
        const std::string okOut = dir + "/count";
        CHECK(!has(transcode(src, okOut, t), "\"error\""));
        const int writes = faults.writes;
        unlink(okOut.c_str());
        CHECK(writes > 2);
        for (int k : {1, writes / 2, writes - 1}) {
            faults.writes = 0;
            faults.failWrite = k;
            refused(transcode(src, out, t), ("Falla la escritura " + std::to_string(k)).c_str());
        }
        faults.clear();

        // El disco que acepta todo y falla recién al guardar.
        for (int e : {EIO, ENOSPC}) {
            faults.syncError = e;
            CHECK(has(refused(transcode(src, out, t), "Falla fsync"), strerror(e)));
        }
        faults.syncError = EINVAL;   // hay sistemas de archivos sin fsync: no es un fallo

        // Y la íntegra sí reemplaza a la anterior.
        j = transcode(src, out, t);
        faults.clear();
        CHECK(!has(j, "\"error\"") && filesIn(dir) == std::vector<std::string>{"song.flac"});
        std::string info;
        CHECK(labs((long)decodeFile(out, info).size() / 2 - 3 * 48000) <= 4);
    }
    printf("  Convertir: truncado, error de lectura, cancelación y fallo de escritura no dejan archivo ni tocan el anterior\n");
}

// ---------------------------------------------------------------- D-290: margen hasta el final y contadores

// Un campo de lo que se está oyendo ("heard").
static double heardNum(Engine& e, const char* key, int64_t latency = 0) {
    const std::string st = e.statsJson(latency);
    const size_t p = st.find("\"heard\":{");
    return p == std::string::npos ? -1 : statNum(st.substr(p, st.find('}', p) - p), key);
}

static void testHeadroom() {
    const int rate = 48000;
    const double g = pow(10, 6 / 20.0);
    // FLAC con pico 0,8, ReplayGain de +6 dB sin etiqueta de pico y volumen lineal de 0,5: caben 0,798.
    auto tone = sine(rate, rate, 1000, 0.8, 24);
    const std::string hot = makeFlacMeta("hr_hot", tone, rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+6 dB'");
    {
        Engine e;
        e.setReplayGain(1, 0, true);
        e.setVolume(0.5);
        auto v = playWith(hot, e);
        const Tone t = fitTone(v, 0, 480, rate, 1000, rate);
        printf("  ReplayGain +6 dB y volumen 0,5: pico %.4f (se esperaba %.4f), seno %.0f dB, recortes %.0f\n", peakOf(v, 0), 0.8 * g / 2, t.snrDb, statNum(stats(e), "clips"));
        CHECK(fabs(peakOf(v, 0) - 0.8 * g / 2) < 1e-4 && t.snrDb > 120);
        CHECK(statNum(stats(e), "clips") == 0 && heardNum(e, "clips") == 0);
    }
    {   // Sin margen: se recorta y se cuenta, ni de más ni de menos.
        Engine e;
        e.setReplayGain(1, 0, true);
        auto v = playWith(hot, e);
        double over = 0;
        for (int32_t x : tone) over += fabs(x / 8388608.0 * g) > 1.00001;
        printf("  Lo mismo al 100 %%: %.0f muestras recortadas (debían ser %.0f)\n", statNum(stats(e), "clips"), over);
        CHECK(over > 1000 && fabs(statNum(stats(e), "clips") - over) <= over * 0.001 && heardNum(e, "clips") == statNum(stats(e), "clips"));
    }
    {   // Limitada por el pico justo a 0 dBFS: el dither no se cuenta como recorte.
        const std::string limited = makeFlacMeta("hr_lim", tone, rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+12 dB' -metadata REPLAYGAIN_TRACK_PEAK=0.8");
        Engine e;
        e.setReplayGain(1, 0, true);
        auto v = playWith(limited, e);
        CHECK(peakOf(v, 0) > 0.9999 && statNum(stats(e), "clips") == 0);
    }
    // Remuestreo: entre muestras la señal pasa de 0 dBFS (un seno a fs/4 desfasado 45°: +3 dB). El conversor no la recorta.
    std::vector<int32_t> inter;
    for (int i = 0; i < 44100; ++i) { const int32_t x = (i / 2) % 2 ? -8388607 : 8388607; inter.push_back(x); inter.push_back(x); }
    const std::string isp = makeFlac("hr_isp", inter, 44100, 24);
    for (double vol : {0.5, 1.0}) {
        Engine e;
        e.setVolume(vol);
        auto v = play(isp, OutputCaps{{48000}, false}, e);
        const Tone t = fitTone(v, 0, 4800, 43200, 11025, 48000);
        printf("  44,1 → 48 kHz con picos entre muestras de %.3f y volumen %.1f: amplitud %.4f, seno %.0f dB, recortes %.0f\n", sqrt(2), vol, t.amp, t.snrDb, statNum(stats(e), "clips"));
        if (vol < 1) CHECK(fabs(t.amp - sqrt(2) / 2) < 0.001 && t.snrDb > 110 && statNum(stats(e), "clips") == 0);
        else CHECK(statNum(stats(e), "clips") > 10000);
    }
    // MP3 muy fuerte: el decodificador entrega más de 0 dBFS. Con volumen sale completo; al 100 % sale como siempre y se cuenta.
    {
        std::vector<int32_t> loud;
        for (int i = 0; i < 2 * rate; ++i) {   // un máster apretado contra el tope, como tantos
            const double w = 2 * M_PI * i / rate;
            const int32_t x = (int32_t)(32767 * std::clamp(2 * sin(200 * w) + 2 * sin(3100 * w) + sin(7300 * w), -1.0, 1.0));
            loud.push_back(x); loud.push_back(x);
        }
        const std::string wav = tmpDir + "/hr_loud.wav", mp3 = tmpDir + "/hr_loud.mp3";
        writeFile(wav, makeWav(loud, 2, rate, 16));
        CHECK(ffmpegConvert(wav, mp3, "-c:a libmp3lame -b:a 128k"));
        auto d = decoderFor(mp3);
        std::vector<float> ref(4 * rate + 8192);
        CHECK(d->readsFloat());
        size_t n = 0;
        while (const size_t k = d->readFloat(ref.data() + n * 2, std::min<size_t>(4096, ref.size() / 2 - n))) n += k;
        double top = 0, over = 0;
        for (size_t i = 0; i < n * 2; ++i) { top = std::max(top, fabs((double)ref[i])); over += fabs(ref[i]) > 1.00001; }
        CHECK(top > 1.02);
        Engine half, full;
        half.setVolume(0.5);
        auto v = playWith(mp3, half);
        double worst = v.size() == n * 2 ? 0 : 1e9;
        for (size_t i = 0; worst < 1e9 && i < v.size(); ++i) worst = std::max(worst, fabs((v[i] >> 8) - ref[i] * 0.5 * 8388608));
        CHECK(worst <= 2.0 && statNum(stats(half), "clips") == 0);
        v = playWith(mp3, full);
        bool same = v.size() == n * 2;
        for (size_t i = 0; same && i < v.size(); ++i) same = v[i] == (int32_t)std::clamp(std::nearbyint((double)ref[i] * 2147483648.0), -2147483648.0, 2147483647.0);
        CHECK(same && statNum(stats(full), "clips") == over);
        printf("  MP3 con picos de %.3f: con volumen 0,5 error máximo %.0f LSB; al 100 %% igual que siempre y %.0f recortes contados\n", top, worst, over);
    }
}

// Cada pista con su ganancia, cambiando en la muestra exacta del límite; y los contadores, cuando se oye.
static void testGainPerTrack() {
    const int rate = 48000;
    auto ref = refSignal(100000, 2, 24, rate);
    for (int32_t& x : ref) x = std::clamp(x * 3LL / 2, -8000000LL, 8000000LL);   // pico cerca de 0,75
    const size_t cut1 = 33333, cut2 = 60001;
    auto part = [&](const char* name, size_t from, size_t to, const std::string& meta) { return makeFlacMeta(name, slice(ref, from, to - from), rate, 24, meta); };
    const std::string a = part("gt_a", 0, cut1, "-metadata REPLAYGAIN_TRACK_GAIN='-6 dB' -metadata REPLAYGAIN_ALBUM_GAIN='-9 dB'");
    const std::string b = part("gt_b", cut1, cut2, "-metadata REPLAYGAIN_TRACK_GAIN='+6 dB' -metadata REPLAYGAIN_ALBUM_GAIN='-3 dB'");   // satura en pista
    const std::string c = part("gt_c", cut2, 100000, "");
    for (int mode : {1, 2}) {   // por pista, y por álbum con cambio de álbum en cada límite
        const double ga = pow(10, (mode == 1 ? -6 : -9) / 20.0), gb = pow(10, (mode == 1 ? 6 : -3) / 20.0);
        Engine e;
        e.setReplayGain(mode, 0, true);
        int fd = open(a.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        e.setOutputBits(24);
        CHECK(has(e.setNext(decoderFor(b), 2), "\"gapless\":true"));
        std::vector<int32_t> v;
        const int64_t latency = 2400;
        auto take = [&](size_t n) { auto x = drain(e, n); v.insert(v.end(), x.begin(), x.end()); };
        take(cut1 + 1000);
        CHECK(heardNum(e, "trackId", latency) == 1 && heardNum(e, "clips", latency) == 0);   // la 2 ya se entregó, pero todavía no se oye
        CHECK(fabs(heardNum(e, "gainDb", latency) - 20 * log10(ga)) < 1e-6 && fabs(heardNum(e, "gainDb") - 20 * log10(gb)) < 1e-6);
        while (!has(e.setNext(decoderFor(c), 3, 2), "gapless")) std::this_thread::sleep_for(std::chrono::milliseconds(5));
        take(cut2 - cut1 - 1001);   // hasta la penúltima muestra de la 2
        const double clips = heardNum(e, "clips");
        CHECK(heardNum(e, "trackId") == 2 && (mode == 1 ? clips > 100 : clips == 0));
        take(1001);
        CHECK(heardNum(e, "trackId", latency) == 2 && heardNum(e, "clips", latency) - clips <= 2);
        CHECK(heardNum(e, "trackId") == 3 && heardNum(e, "clips") == 0 && statNum(stats(e), "clips") == heardNum(e, "clips", latency));   // el de la sesión sigue
        take(1u << 20);
        CHECK(v.size() == ref.size());
        double worst = 0;
        for (size_t i = 0; i < std::min(v.size(), ref.size()); ++i) {
            const size_t f = i / 2;
            const double want = std::clamp(ref[i] * (f < cut1 ? ga : f < cut2 ? gb : 1.0), -8388608.0, 8388607.0);
            if (f < cut2) worst = std::max(worst, fabs((v[i] >> 8) - want));
            else if (v[i] != (int32_t)((uint32_t)ref[i] << 8)) { fprintf(stderr, "La pista sin ganancia cambió en %zu\n", f); failures++; break; }
        }
        CHECK(worst <= 2.0);
        printf("  Gapless con %s y sin ganancia: error máximo %.0f LSB en todo el recorrido, la última bit a bit, %.0f recortes solo en la 2\n",
               mode == 1 ? "−6, +6 dB" : "álbumes de −9, −3 dB", worst, clips);
        // Volver a abrir la salida empieza la cuenta de nuevo.
        fd = open(c.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, err) && statNum(stats(e), "clips") == 0 && heardNum(e, "clips") == 0);
    }
    // Un salto dentro de la misma canción no borra su cuenta; volver a la anterior tampoco la mezcla.
    {
        const std::string loud = makeFlacMeta("gt_loud", sine(3 * rate, rate, 1000, 0.8, 24), rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+6 dB'");
        Engine e;
        e.setReplayGain(1, 0, true);
        int fd = open(loud.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, 4800);
        const double before = heardNum(e, "clips");
        CHECK(before > 100 && e.seek(1, 2.0));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        drain(e, 4800);
        CHECK(heardNum(e, "clips") > before && heardNum(e, "clips") == statNum(stats(e), "clips"));
    }
    // Cambiar ReplayGain sonando entra al momento, con una rampa: sin escalón. Se cambia en la cresta de un tono de 100 Hz,
    // donde un salto de ganancia se nota más. En pausa no hay qué suavizar: al reanudar ya vale el ajuste nuevo.
    {
        const std::string slow = makeFlacMeta("gt_slow", sine(3 * rate, rate, 100, 0.4, 24), rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+6 dB'");
        Engine e;
        e.setReplayGain(1, 0, true);
        int fd = open(slow.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        auto x = drain(e, 4800 + 120);
        CHECK(x.back() / 2147483648.0 > 0.79);
        e.setReplayGain(0, 0, true);
        const auto y = drain(e, 4800);
        x.insert(x.end(), y.begin(), y.end());
        double step = 0;
        for (size_t i = 2; i < x.size(); i += 2) step = std::max(step, fabs((x[i] - (double)x[i - 2]) / 2147483648.0));
        CHECK(step < 2 * M_PI * 100 / rate * 0.8 * 1.05);   // lo que sube el tono solo, sin ganancia que salte
        CHECK(fabs(peakOf(y, 960) - 0.4) < 0.001);           // pasados los 10 ms, la ganancia nueva entera
    }
    {
        const std::string plain = makeFlac("gt_plain", sine(rate, rate, 100, 0.8, 24), rate, 24);
        Engine e;
        int fd = open(plain.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, 4800);
        std::vector<int32_t> buf(480 * 2);
        e.setPaused(true);
        for (int i = 0; i < 3; ++i) e.pull(buf.data(), 480);
        e.setReplayGain(1, -40, true);   // sin etiquetas: −40 dB
        e.setPaused(false);
        CHECK(e.pull(buf.data(), 480) == 480 && peakOf(buf, 0) <= 0.8 * 0.01 + 1e-6 && peakOf(buf, 0) > 0.001);
    }
    // Muchos saltos seguidos sin que la salida pida nada: el tramo por el que va no se borra, y al volver encuentra el último.
    {
        auto ref = refSignal(2 * rate, 2, 24, rate);
        const std::string many = makeFlac("gt_many", ref, rate, 24);
        Engine e;
        int fd = open(many.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        for (int i = 0; i < 40; ++i) {
            CHECK(e.seek(1, 1 + i / 100.0));
            std::this_thread::sleep_for(std::chrono::milliseconds(8));
        }
        const size_t at = (size_t)(1.39 * rate);
        CHECK(sameWire(drain(e, rate / 4), slice(ref, at, rate / 4), 24, rate / 100, "Tras 40 saltos sin pedir audio"));
    }
}

// La salida recorre los segmentos sin candado mientras otros hilos saltan, cambian ajustes, encadenan y piden informes.
static void testChangesWhilePlaying() {
    const int rate = 48000;
    const std::string a = makeFlacMeta("cc_a", sine(rate * 3 / 4, rate, 1000, 0.8, 24), rate, 24, "-metadata REPLAYGAIN_TRACK_GAIN='+6 dB'");
    const std::string b = makeFlac("cc_b", sine(rate / 2, rate, 1000, 0.8, 24), rate, 24);
    Engine e;
    int fd = open(a.c_str(), O_RDONLY);
    e.openFile(fd, 0);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, err));
    std::atomic<bool> stop{false};
    std::atomic<uint64_t> music{0};
    std::thread out([&] {
        std::vector<int32_t> buf(1024 * 2);
        while (!stop) {
            music += e.pull(buf.data(), 512 + music % 512);
            std::this_thread::sleep_for(std::chrono::microseconds(500));
        }
    });
    int next = 0;
    const auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(1500);
    for (int i = 1; std::chrono::steady_clock::now() < end; ++i) {
        const std::string st = e.statsJson(i % 5000);
        if (!has(st, "\"hasNext\":true")) e.setNext(decoderFor(i % 2 ? a : b), ++next);
        if (i % 7 == 0) e.seek((int)statNum(st, "trackId"), (i % 10) * 0.01);
        if (i % 11 == 0) e.setReplayGain(i % 3, 0, i % 2);
        if (i % 13 == 0) e.setVolume(i % 2 ? 1.0 : 0.5);
        if (i % 31 == 0) { e.setPaused(true); e.setPaused(false); }
        std::this_thread::sleep_for(std::chrono::microseconds(300));
    }
    stop = true;
    out.join();
    CHECK(next > 0 && music > (uint64_t)rate);
    printf("  Saltos, ganancias, cola e informes mientras suena: %d pistas encadenadas, %.0f s de audio\n", next, (double)music / rate);
}

// ---------------------------------------------------------------- D-291: la etiqueta es de la pista que se oye

// 44,1 → 48 → 44,1 con la salida fija a 48 kHz, 100 ms de retraso en la salida y las siguientes ya decodificadas: lo que
// se informa cambia en el cuadro exacto en que se empieza a oír la otra pista.
static void testHeardSignal() {
    const OutputCaps caps{{48000}, false};
    const std::string a = makeFlacMeta("hs_a", sine(22050, 44100, 1000, 0.3, 16), 44100, 16, "-metadata REPLAYGAIN_TRACK_GAIN='-4 dB'");
    const std::string b = makeFlac("hs_b", refSignal(24000, 2, 24, 48000), 48000, 24);
    const std::string c = makeFlac("hs_c", sine(22050, 44100, 1000, 0.3, 24), 44100, 24);
    Engine e;
    e.setReplayGain(1, 0, true);
    int fd = open(a.c_str(), O_RDONLY);
    e.openFile(fd, 0);
    close(fd);
    std::string err;
    CHECK(e.prepare(DsdMode::DoP, caps, err));
    CHECK(has(e.setNext(decoderFor(b), 1), "\"gapless\":true"));
    auto decoding = [&](int track) {
        for (int i = 0; i < 2000 && statNum(stats(e), "decoderTrack") != track; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        return statNum(stats(e), "decoderTrack") == track;
    };
    // Precarga: con la 1 sin empezar a sonar, el decodificador ya va por la 3.
    CHECK(decoding(1));
    printf("  Precarga: se oye la pista %.0f, se decodifica la %.0f, no sonó nada (%.0f cuadros) y la conversión informada es \"%s\"\n",
           statNum(stats(e), "trackId"), statNum(stats(e), "decoderTrack"), statNum(stats(e), "framesReal"),
           has(stats(e), "\"conversion\":\"soxr") ? "soxr…" : "");
    CHECK(has(stats(e), "\"conversion\":\"soxr"));
    CHECK(has(e.setNext(decoderFor(c), 2), "\"gapless\":true"));
    CHECK(decoding(2));

    struct Want { int rate, bits; const char* conversion; const char* processing; };
    const Want want[] = {{44100, 16, "resample", "[\"conversion\",\"replayGain\"]"}, {48000, 24, "none", "[]"},
                         {44100, 24, "resample", "[\"conversion\"]"}};
    const int64_t latency = 4800;
    const size_t step = 480, frames = 24000;   // cada pista dura medio segundo a 48 kHz
    std::vector<int32_t> buf(step * 2);
    int64_t pulled = 0, changes = 0;
    int before = -1;
    // El límite es de tiempo y holgado: sin procesador para el decodificador, muchas vueltas seguidas no traen nada.
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(30);
    while (pulled < (int64_t)(3 * frames) && std::chrono::steady_clock::now() < deadline) {
        const int64_t heard = std::max<int64_t>(0, pulled - latency);
        const int track = (int)std::min<int64_t>(2, heard / (int64_t)frames);
        const std::string st = e.statsJson(latency);
        const size_t p = st.find("\"heard\":{");
        const std::string h = p == std::string::npos ? st : st.substr(p, st.find('}', p) - p);
        const Want& w = want[track];
        const bool ok = statNum(h, "trackId") == track && statNum(h, "sourceRate") == w.rate && statNum(h, "sourceBits") == w.bits &&
            statNum(h, "sentRate") == 48000 && has(h, (std::string("\"conversion\":\"") + w.conversion + "\"").c_str()) &&
            has(h, (std::string("\"processing\":") + w.processing).c_str()) && fabs(statNum(h, "gainDb") - (track == 0 ? -4 : 0)) < 1e-9 &&
            has(st, "\"conversion\":\"soxr") == (w.rate == 44100);
        if (!ok) { fprintf(stderr, "Cuadro %lld (se oye la pista %d): %s\n", (long long)heard, track, st.c_str()); failures++; break; }
        changes += track != before;
        before = track;
        const size_t n = e.pull(buf.data(), step);
        pulled += (int64_t)n;
        if (!n) std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    CHECK(changes == 3);
    printf("  44,1 → 48 → 44,1 con salida a 48 kHz, 100 ms de retraso y precarga: el estado cambia con la pista que se oye (%lld veces)\n", (long long)changes);

    // Lo mismo se sabe de una pista antes de que suene, y del procesado de ahora.
    const std::string next = e.signalJson(decoderFor(a)->format());
    CHECK(has(next, "\"conversion\":\"resample\"") && has(next, "\"conversionText\":\"soxr muy alta calidad 44,1 kHz → 48 kHz\""));
    DspConfig eq = eqOf({{EqType::Peak, 1000, 3, 1}}, -3);
    eq.crossfeed = 1;
    eq.balance = 0.2;
    e.setDsp(eq);
    e.setVolume(0.5);
    CHECK(has(stats(e), "\"processing\":[\"conversion\",\"equalizer\",\"crossfeed\",\"balance\",\"volume\"]"));
    // DSD: tal cual no se procesa, aunque haya ecualizador; convertido, sí.
    int dsf = makeDsf(4096 * 20);
    for (bool toPcm : {false, true}) {
        Engine d;
        d.setDsp(eq);
        d.setReplayGain(1, -6, true);
        d.openFile(dsf, 5);
        CHECK(d.prepare(DsdMode::DoP, OutputCaps{{}, toPcm}, err));
        const std::string st = stats(d);
        CHECK(has(st, toPcm ? "\"carrier\":\"pcm\"" : "\"carrier\":\"dop\"") && has(st, toPcm ? "\"conversion\":\"dsd\"" : "\"conversion\":\"none\""));
        CHECK(has(st, toPcm ? "\"processing\":[\"conversion\",\"replayGain\",\"equalizer\",\"crossfeed\",\"balance\"]" : "\"processing\":[]"));
        CHECK(statNum(st, "sourceRate") == 2822400 && statNum(st, "sentRate") == (toPcm ? 88200 : 176400));
    }
    close(dsf);
}

// ---------------------------------------------------------------- archivos dañados: lo que cambia o explota a mitad

static std::string joined(const std::string& name, std::initializer_list<std::string> parts) {
    std::vector<uint8_t> v;
    for (const auto& p : parts) { const auto x = readAll(p); v.insert(v.end(), x.begin(), x.end()); }
    writeFile(tmpDir + "/" + name, v);
    return tmpDir + "/" + name;
}

// Un archivo que cambia de tipo de muestra, canales o frecuencia a mitad: cada bloque se lee como lo que es, o se calla.
static void testShapeChangesMidFile() {
    const int rate = 44100;
    const size_t frames = 30000;
    const std::string dir = tmpDir + "/sh_";
    auto enc = [&](const std::string& name, int channels, int r, const std::string& args) {
        const std::string wav = dir + "src.wav";
        writeFile(wav, makeWav(refSignal(frames, channels, 16, r), channels, r, 16));
        CHECK(ffmpegConvert(wav, dir + name, args));
        return dir + name;
    };
    auto rmsOf = [](const std::vector<int32_t>& v, size_t from, size_t to) {
        double a = 0;
        for (size_t i = from * 2; i < to * 2; ++i) a += pow(v[i] / 2147483648.0, 2);
        return sqrt(a / ((to - from) * 2));
    };
    // WavPack dice en cada bloque el total y por dónde va: al unir dos archivos hay que ponerlos de acuerdo.
    auto follow = [&](const std::string& name, const std::string& a, const std::string& b) {
        auto v = readAll(a), w = readAll(b);
        // Tras los bloques va la etiqueta que pone ffmpeg, y su largo cambia con la versión: se corta donde acaban los bloques.
        size_t second = 0;
        while (second + 32 <= v.size() && memcmp(&v[second], "wvpk", 4) == 0) {
            uint32_t size;
            memcpy(&size, &v[second + 4], 4);
            second += size + 8;
        }
        CHECK(second > 0 && second <= v.size());
        v.resize(second);
        v.insert(v.end(), w.begin(), w.end());
        for (size_t at = 0; at + 32 <= v.size() && memcmp(&v[at], "wvpk", 4) == 0;) {
            uint32_t size, index, total = (uint32_t)frames * 2;
            memcpy(&size, &v[at + 4], 4);
            memcpy(&index, &v[at + 16], 4);
            if (at >= second) index += (uint32_t)frames;
            memcpy(&v[at + 12], &total, 4);
            memcpy(&v[at + 16], &index, 4);
            at += size + 8;
        }
        writeFile(tmpDir + "/" + name, v);
        return tmpDir + "/" + name;
    };
    // Enteros leídos como float (y al revés) son ruido a fondo de escala. Las dos partes son la misma música y suenan igual.
    const std::string whole = enc("i.wv", 2, rate, "-sample_fmt s32p -c:a wavpack"), real = enc("f.wv", 2, rate, "-sample_fmt fltp -c:a wavpack");
    for (const auto& [name, path] : {std::pair<const char*, std::string>{"float y después enteros", follow("sh_fi.wv", real, whole)},
                                     {"enteros y después float", follow("sh_if.wv", whole, real)}}) {
        for (const OutputCaps& caps : {OutputCaps{}, OutputCaps{{96000}, false}}) {   // directo y convertido
            Engine e;
            const auto v = play(path, caps, e);
            const size_t n = v.size() / 2, half = n / 2;
            const double a = rmsOf(v, 0, half - 2000), b = rmsOf(v, half + 2000, n);
            if (!(n > frames * 2 * 0.95 && a > 0.05 && fabs(b - a) < 0.01)) { fprintf(stderr, "WavPack %s: %zu frames, rms %.3f y %.3f\n", name, n, a, b); failures++; }
        }
    }
    // Canales y frecuencia: suena todo lo que se decodifica, el mono por los dos lados, sin leer memoria ajena.
    struct Codec { const char* ext; const char* args; };
    for (const Codec& c : {Codec{"mp3", "-c:a libmp3lame"}, {"aac", "-c:a aac"}, {"opus", "-c:a libopus"}, {"ogg", "-c:a libvorbis"}, {"flac", "-c:a flac"}, {"wv", "-c:a wavpack"}, {"tta", "-c:a tta"}}) {
        const std::string ext = std::string(".") + c.ext;
        const std::string st = enc("st" + ext, 2, rate, c.args), mono = enc("mono" + ext, 1, rate, c.args), other = enc("other" + ext, 2, 48000, c.args);
        const std::string files[] = {joined("sh_sm" + ext, {st, mono}), joined("sh_ms" + ext, {mono, st}), joined("sh_rate" + ext, {st, other}), joined("sh_all" + ext, {mono, other, st, mono})};
        for (const std::string& path : files) {
            Engine e;
            const auto v = play(path, OutputCaps{}, e);
            CHECK(v.size() / 2 > frames * 0.9 && e.finished());
            Engine conv;
            play(path, OutputCaps{{96000}, false}, conv);
            const std::string out = dir + "out.flac";
            transcode(path, out, TranscodeTarget::Flac16);
            unlink(out.c_str());
        }
        if (ext == ".mp3" || ext == ".aac") {   // los que de verdad cambian a mitad de la misma pista
            Engine e;
            const auto v = play(files[0], OutputCaps{}, e);
            const size_t n = v.size() / 2;
            bool same = n > frames * 1.9;
            for (size_t i = n - 20000; same && i < n - 4000; ++i) same = v[i * 2] == v[i * 2 + 1];
            CHECK(same && rmsOf(v, n - 20000, n - 4000) > 0.05);
        }
    }
    printf("  Cambios de tipo de muestra, canales y frecuencia a mitad de archivo: sin ruido y sin cierres\n");
}

static std::vector<uint8_t> makeFloatWav(const std::vector<float>& s, int channels, int rate) {
    auto v = makeWav({}, channels, rate, 32);
    v[20] = 3;   // IEEE float
    const uint32_t bytes = (uint32_t)(s.size() * 4), riff = 36 + bytes;
    memcpy(&v[4], &riff, 4);
    memcpy(&v[40], &bytes, 4);
    v.resize(44 + bytes);
    memcpy(&v[44], s.data(), bytes);
    return v;
}

// Con el volumen por software bajo, un archivo dañado no suena a todo volumen: nada pasa de kMaxPeak veces lo que marca la barra.
static void testDamageStaysNearTheVolume() {
    const int rate = 44100;
    const double vol = 0.01, top = kMaxPeak * vol + 1e-6;   // −40 dB; el dither de 24 bits cabe en el margen
    struct Way { const char* name; OutputCaps caps; int rg; bool eq; };
    const Way ways[] = {{"directo", {}, 0, false}, {"convertido", OutputCaps{{48000}, false}, 0, false}, {"ReplayGain +20 dB", {}, 1, false},
                        {"convertido con ReplayGain", OutputCaps{{48000}, false}, 1, false}, {"ecualizador", {}, 0, true}};
    auto listen = [&](const std::string& path, const Way& w, Engine& e) {
        e.setVolume(vol);
        e.setReplayGain(w.rg, 20, false);   // ganancia para archivos sin etiquetas
        if (w.eq) e.setDsp(eqOf({EqBand{EqType::Peak, 1000, -6, 1}}, 0));
        return play(path, w.caps, e);
    };
    // MP3: un bloque del medio con la ganancia global al máximo, que es un byte cambiado. El decodificador entrega más de 1000 veces el tope.
    const std::string mp3 = tmpDir + "/dv.mp3", wav = tmpDir + "/dv.wav";
    writeFile(wav, makeWav(sine(2 * rate, rate, 1000, 0.5, 16), 2, rate, 16));
    CHECK(ffmpegConvert(wav, mp3, "-c:a libmp3lame -b:a 128k"));
    auto v = readAll(mp3);
    size_t at = v.size() / 2;
    while (!(v[at] == 0xFF && v[at + 1] == 0xFB && v[at + 417 + (v[at + 2] >> 1 & 1)] == 0xFF)) ++at;
    for (int bit = 73; bit < 81; ++bit) v[at + bit / 8] |= 0x80 >> (bit % 8);
    writeFile(tmpDir + "/dv_bad.mp3", v);
    for (const Way& w : ways) {
        Engine good, bad;
        const auto a = listen(mp3, w, good), b = listen(tmpDir + "/dv_bad.mp3", w, bad);
        size_t changed = 0;
        for (size_t i = 0; i < std::min(a.size(), b.size()); i += 2) changed += fabs((double)a[i] - b[i]) > 4 * 256;
        const double p = peakOf(b, 0);
        const bool eased = p <= std::max(top * 0.5, peakOf(a, 0) * 1.5);   // ese bloque se calla: nada más fuerte que la música
        if (!(a.size() == b.size() && changed > 100 && changed < 6000 && eased)) { fprintf(stderr, "MP3 dañado, %s: pico %.5f (la barra marca %.2f), cambian %zu cuadros\n", w.name, p, vol, changed); failures++; }
    }
    // Float: valores imposibles sueltos (un bit del exponente), infinitos y NaN. Lo legítimo hasta el tope sale sin tocar.
    std::vector<float> f;
    for (int32_t x : sine(2 * rate, rate, 1000, 0.5, 24)) f.push_back((float)(x / 8388608.0));
    const std::vector<float> clean = f;
    size_t huge = 0;
    for (size_t i = 20000; i < 60000; i += 1000) { f[i] = i % 3000 ? -5e30f : 9.f; ++huge; }
    for (size_t i = 60001; i < 80000; i += 1000) f[i] = i % 3 ? NAN : i % 2 ? INFINITY : -INFINITY;
    f[90000] = 3.9f;
    const std::string bad = tmpDir + "/dv_float.wav";
    writeFile(bad, makeFloatWav(f, 2, rate));
    CHECK(ffmpegConvert(bad, tmpDir + "/dv_float.wv", "-c:a wavpack"));
    for (const std::string& path : {bad, tmpDir + "/dv_float.wv"})
        for (const Way& w : ways) {
            Engine e;
            const auto b = listen(path, w, e);
            const double p = peakOf(b, 0), clips = statNum(stats(e), "clips");
            const bool alive = peakOf(b, b.size() - 8000) > vol * 0.2;   // un NaN no deja mudo lo que sigue
            if (!(p <= top * (w.eq ? 1.3 : 1) && clips >= huge && alive && b.size() > rate * 3)) { fprintf(stderr, "%s, %s: pico %.5f (tope %.5f), recortes %.0f, sigue sonando %d\n", path.c_str(), w.name, p, top, clips, alive); failures++; }
            if (&w == ways + 1) {   // un valor imposible no arruina todo el bloque que remuestrea soxr, solo su alrededor
                size_t loud = 0;
                for (int32_t x : b) loud += fabs(x / 2147483648.0) > vol * 0.5 * 1.2;
                CHECK(loud > huge / 2 && loud < b.size() / 50);
            }
            if (&w != ways) continue;
            CHECK(clips == huge);
            double worst = 0;
            for (size_t i = 0; i < f.size(); ++i) worst = std::max(worst, fabs(b[i] / 2147483648.0 - (std::isfinite(f[i]) ? std::clamp(f[i], -(float)kMaxPeak, (float)kMaxPeak) : 0) * vol));
            CHECK(worst < 3e-7);
        }
    // En una copia convertida, un NaN también es silencio.
    CHECK(!has(transcode(bad, tmpDir + "/dv_out.flac", TranscodeTarget::Flac16), "\"error\""));
    std::string info;
    const auto copy = decodeFile(tmpDir + "/dv_out.flac", info);
    CHECK(copy.size() == f.size());
    for (size_t i = 60001; i < std::min(copy.size(), (size_t)80000); i += 1000) CHECK(abs(copy[i] >> 16) <= 2);
    printf("  Archivos dañados con el volumen a −40 dB: MP3, WAV y WavPack float nunca pasan de %d veces lo que marca la barra\n", kMaxPeak);
}

// Lecturas que fallan y luego responden (una nube lenta), empezando por cada una de las del archivo, en cada formato. Una o dos
// seguidas no quitan nada ni avisan. Muchas cortan la canción, y eso siempre se avisa.
// D-342: al no poder abrir una canción se sabe si fue por no poder leerla (vale la pena reintentar) o porque el archivo no sirve.
static void testWhyItDidNotOpen() {
    const int rate = 44100;
    const auto ref = refSignal(rate, 2, 16, rate);
    std::vector<uint8_t> junk(200000);
    for (size_t i = 0; i < junk.size(); ++i) junk[i] = (uint8_t)(i * 2654435761u >> 13);
    const std::string bad = tmpDir + "/why_bad.flac", nothing = tmpDir + "/why_empty.flac", dsf = tmpDir + "/why.dsf";
    writeFile(bad, junk);
    writeFile(nothing, {0});
    std::vector<uint8_t> head = {'D', 'S', 'D', ' '};
    head.resize(100);
    writeFile(dsf, head);
    auto open = [](const std::string& path) {
        Engine e;
        const int fd = ::open(path.c_str(), O_RDONLY);
        const std::string j = e.openFile(fd, 0);
        close(fd);
        return j;
    };
    for (const std::string& path : {bad, nothing, dsf}) CHECK(has(open(path), "\"error\"") && !has(open(path), "\"reason\""));
    const std::string good = makeFlac("why", ref, rate, 16);
    for (const std::string& path : {good, dsf})
        for (const int64_t from : {(int64_t)0, (int64_t)4}) {
            faults.read = inodeOf(path);
            faults.readFrom = from;
            faults.readError = EIO;
            CHECK(has(open(path), "\"reason\":\"read\""));
            faults.clear();
        }
    CHECK(!has(open(good), "\"error\""));                              // y al volver la red, abre
    CHECK(!has(open(bad), "\"reason\""));                              // el fallo de antes no se le pega a la siguiente
    printf("  Por qué no se abrió: un archivo que no sirve y uno que no se pudo leer se distinguen\n");
}

static void testPassingReadErrors() {
    const int rate = 44100;
    const std::string wav = tmpDir + "/pr.wav";
    writeFile(wav, makeWav(noise(7 * rate, 16, 5, 0.6), 2, rate, 16));   // que ocupe muchas lecturas
    struct Case { const char* name; const char* ext; const char* args; };
    const Case cases[] = {{"MP3", "mp3", "-c:a libmp3lame -b:a 320k"}, {"AAC", "aac", "-c:a aac -b:a 320k"}, {"Opus", "opus", "-c:a libopus -b:a 320k"},
        {"Vorbis", "ogg", "-c:a libvorbis -q:a 9"}, {"AAC en M4A", "m4a", "-c:a aac -b:a 320k"}, {"ALAC en M4A", "alac.m4a", "-c:a alac"}, {"FLAC", "flac", "-c:a flac"},
        {"WavPack", "wv", "-c:a wavpack"}, {"TTA", "tta", "-c:a tta"}, {"WAV", "wav", "-c:a copy"}, {"AIFF", "aiff", "-c:a pcm_s16be"}, {"CAF", "caf", "-c:a pcm_s16le"},
        {"W64", "w64", "-c:a copy"}, {"FLAC en MP4", "mp4", "-c:a flac -strict -2 -movflags +frag_keyframe+empty_moov+default_base_moof -frag_duration 500000"},
        {"FLAC en MP4 con bloques de 60 KB", "big.mp4", "-c:a flac -strict -2 -frame_size 16384"}, {"FLAC en MP4 con bloques de 128 KB", "huge.mp4", "-c:a flac -strict -2 -frame_size 32768"}};   // tan grandes que FFmpeg pierde uno y sigue con el que viene
    // Lo mismo que hace una conversión: todo el audio seguido, y al final si se cortó.
    auto decodeAll = [](const std::string& path, std::vector<int32_t>& out, std::string& why) {
        out.clear();
        auto d = decoderFor(path);
        if (!d) { why = "no abre"; return false; }
        std::vector<int32_t> b(4096 * d->format().channels);
        while (const size_t n = d->readPcm(b.data(), 4096)) out.insert(out.end(), b.begin(), b.begin() + (long)(n * d->format().channels));
        why = d->failure();
        return true;
    };
    int recovered = 0, noticed = 0, refused = 0;
    constexpr int kForever = 1 << 20;
    struct Fault { const char* name; int run; bool half; };
    const Fault failures_[] = {{"una vez", 1, false}, {"una vez, a mitad de un bloque", 1, true}, {"dos veces", 2, false}, {"para siempre", kForever, false}};
    for (const Case& c : cases) {
        const std::string f = tmpDir + "/pr_file." + c.ext;
        CHECK(ffmpegConvert(wav, f, c.args));
        std::vector<int32_t> good, v;
        std::string why;
        faults.read = inodeOf(f);
        faults.reads = 0;
        CHECK(decodeAll(f, good, why) && why.empty());
        const int reads = faults.reads;
        faults.reads = 0;
        decoderFor(f);
        const int opening = faults.reads;
        CHECK(reads > 6);
        for (int k = 1; k <= reads; ++k)
            for (const Fault& w : failures_) {
                faults.reads = 0;
                faults.failRead = k;
                faults.failRun = w.run;
                faults.half = w.half;
                const bool opened = decodeAll(f, v, why), same = v == good;
                faults.failRead = 0;
                ++(!opened ? refused : why.empty() ? recovered : noticed);
                const bool passing = w.run == 1 || (w.run == 2 && k > opening);   // dos fallos antes de saber qué archivo es: puede no abrir, como siempre
                const char* wrong = passing && !opened ? "no abre" : passing && !same ? "faltan datos, y ya se podía leer" : !opened ? nullptr
                    : !same && why.empty() ? "faltan datos y no se avisa" : same && !why.empty() ? "suena entera y se avisa"
                    : !why.empty() && !has(why, "leyendo") ? "se le echa la culpa al archivo" : nullptr;
                if (wrong) { fprintf(stderr, "%s, falla %s la lectura %d de %d (%d al abrir): %s (%zu de %zu, «%s»)\n", c.name, w.name, k, reads, opening, wrong, v.size(), good.size(), why.c_str()); failures++; }
            }
        // Lo mismo sonando en el motor, con el fallo al leer el final del archivo mientras se abre (etiquetas, duración de un Ogg).
        faults.reads = 0;
        faults.failRun = 1;
        faults.half = false;
        faults.failRead = opening;
        const Heard h = hear(f);
        faults.failRead = 0;
        if (!(h.finished && h.cut.empty() && h.frames == good.size() / 2)) { fprintf(stderr, "%s, falla la lectura %d mientras se abre en el motor: %zu de %zu cuadros, terminó %d, «%s»\n", c.name, opening, h.frames, good.size() / 2, h.finished, h.cut.c_str()); failures++; }
        faults.clear();
    }
    printf("  Una lectura que falla y se recupera: %d canciones enteras sin aviso, %d cortadas con aviso, %d que no abren\n", recovered, noticed, refused);
    CHECK(recovered > 700 && noticed > 150);
    // Lo que no se puede leer viene después del audio (una etiqueta enorme): la canción está entera.
    const std::string tagged = tmpDir + "/pr_file.flac";
    auto junk = readAll(tagged);
    const size_t audio = junk.size();
    junk.resize(audio + 300000, 0x20);
    writeFile(tagged, junk);
    faults.read = inodeOf(tagged);
    faults.readFrom = (int64_t)audio + 100000;
    faults.readError = EIO;
    const Heard h = hear(tagged);
    faults.clear();
    CHECK(h.finished && h.cut.empty() && h.frames == 7 * rate);
    // DFF: cuando se rinde no sigue, aunque ya se pueda leer: el fallo pudo dejar un canal corrido.
    int fd = makeDff(400000);
    std::string err;
    auto d = openDecoder(fd, err);
    std::vector<uint8_t> bits(8192);
    faults.read = inodeOf(fd);
    faults.failRead = 3;
    faults.failRun = kInsist + 1;
    size_t got = 0;
    while (const size_t n = d->readDsd(bits.data(), 4096)) got += n;
    faults.clear();
    CHECK(d->readDsd(bits.data(), 4096) == 0);
    close(fd);
    CHECK(got == 8192 && d->cut() == Cut::Read && d->seek(0) && d->readDsd(bits.data(), 4096) == 4096 && d->cut() == Cut::None);
}

// D-289, la regla completa: suena entera y no hay aviso, o falta audio y lo hay. Por formato, por el momento en que empieza a fallar
// (al abrir, a mitad, buscando el punto de un salto, cerca del final) y por cuántas lecturas seguidas fallan.
static void testReadFailureMatrix() {
    const int rate = 44100;
    const std::string wav = tmpDir + "/mx.wav";
    writeFile(wav, makeWav(noise(7 * rate, 16, 5, 0.6), 2, rate, 16));
    struct Case { const char* name; const char* ext; const char* args; };
    const std::string frag = "-movflags +frag_keyframe+empty_moov+default_base_moof -frag_duration 500000";
    const std::string fragFlac = "-c:a flac -strict -2 " + frag, fragSidx = "-c:a flac -strict -2 -movflags +frag_keyframe+empty_moov+default_base_moof+global_sidx -frag_duration 500000", fragAac = "-c:a aac -b:a 320k " + frag;
    const Case cases[] = {{"FLAC", "flac", "-c:a flac"}, {"WAV", "wav", "-c:a copy"}, {"WAV 24 bits", "24.wav", "-c:a pcm_s24le"}, {"W64", "w64", "-c:a copy"}, {"AIFF", "aiff", "-c:a pcm_s16be"},
        {"CAF", "caf", "-c:a pcm_s16le"}, {"MP3", "mp3", "-c:a libmp3lame -b:a 320k"}, {"AAC", "aac", "-c:a aac -b:a 320k"}, {"Ogg", "ogg", "-c:a libvorbis -q:a 9"},
        {"Opus", "opus", "-c:a libopus -b:a 320k"}, {"M4A", "m4a", "-c:a aac -b:a 320k"}, {"ALAC", "alac.m4a", "-c:a alac"}, {"FLAC en MP4 por fragmentos", "frag.mp4", fragFlac.c_str()},
        {"FLAC en MP4 por fragmentos, con índice", "sidx.mp4", fragSidx.c_str()}, {"AAC en MP4 por fragmentos", "frag.m4a", fragAac.c_str()}, {"WavPack", "wv", "-c:a wavpack"},
        {"DSF", "dsf", nullptr}, {"DFF", "dff", nullptr}};
    enum When { Opening, Middle, Seeking, Ending };
    const char* const whens[] = {"al abrir", "a mitad", "en un salto", "cerca del final"};
    constexpr int kForever = 1 << 20;
    int whole = 0, cut = 0, refused = 0, worstOpening = 0, worstPlaying = 0;
    for (const Case& c : cases) {
        const std::string f = tmpDir + "/mx_file." + c.ext;
        if (c.args) CHECK(ffmpegConvert(wav, f, c.args));
        else {
            const int fd = c.ext[1] == 's' ? makeDsf(400000) : makeDff(400000);
            std::vector<uint8_t> v(1 << 20);
            v.resize((size_t)pread(fd, v.data(), v.size(), 0));
            close(fd);
            writeFile(f, v);
        }
        const bool dsd = !c.args;
        struct Result { bool opened = false, sought = true; std::vector<int32_t> audio; std::string why; int before = 0, opening = 0, failedOpening = 0; };
        // El mismo recorrido siempre; las lecturas empiezan a fallar en la número k de su momento.
        auto listen = [&](When when, int k, int run) {
            Result r;
            faults.clear();
            faults.read = inodeOf(f);
            auto arm = [&] { r.before = faults.reads; faults.failRun = run; faults.failRead = k > 0 ? faults.reads + k : 0; };
            if (when == Opening) arm();
            std::string err;
            const int fd = open(f.c_str(), O_RDONLY);
            auto d = openDecoder(fd, err);
            close(fd);
            r.opening = faults.reads;
            r.failedOpening = faults.failed;
            if (!d) { r.why = err; return r; }
            r.opened = true;
            const uint64_t total = dsd ? 400000 : 7 * rate;
            std::vector<int32_t> pcm(4096 * 2);
            std::vector<uint8_t> bits(4096 * 2);
            auto read = [&](uint64_t frames) {
                for (uint64_t done = 0; done < frames;) {
                    const size_t n = dsd ? d->readDsd(bits.data(), 4096) : d->readPcm(pcm.data(), 4096);
                    if (n == 0) return;
                    if (dsd) r.audio.insert(r.audio.end(), bits.begin(), bits.begin() + (long)n * 2);
                    else r.audio.insert(r.audio.end(), pcm.begin(), pcm.begin() + (long)n * 2);
                    done += n;
                }
            };
            read(when == Middle ? total / 2 : when == Ending ? total * 9 / 10 : 4096);
            if (when == Seeking) {
                arm();
                r.audio.clear();
                r.sought = d->seek(total / 5 * 3);
            } else if (when != Opening) arm();
            read(total * 2);
            r.why = d->failure();
            return r;
        };
        for (const When when : {Opening, Middle, Seeking, Ending}) {
            const Result good = listen(when, 0, 0);
            const int reads = faults.reads - good.before;
            CHECK(good.opened && good.sought && good.why.empty() && good.audio.size() > 10000);
            for (int k = 1; k <= (when == Opening ? good.opening : std::min(reads, 6)); ++k)
                for (const int run : {1, 2, kInsist + 1, 2 * kInsist + 2, kForever}) {
                    if (run > kInsist && run < kForever && (when == Middle || when == Ending)) continue;   // sonando, a esa altura ya se rindió
                    const Result r = listen(when, k, run);
                    const int failed = faults.failed;
                    ++(!r.opened ? refused : r.why.empty() ? whole : cut);
                    // Tras un salto, el primer bloque de un MP3 o un AAC cambia un poco según desde cuál se empezó a decodificar.
                    const long skip = when == Seeking && c.args && (has(c.args, "aac") || has(c.args, "mp3")) ? 9216 : 0;
                    const bool same = r.audio.size() == good.audio.size() && std::equal(good.audio.begin() + skip, good.audio.end(), r.audio.begin() + skip), again = when == Seeking && k <= 3 && (!strcmp(c.name, "FLAC") || !strcmp(c.name, "Ogg") || !strcmp(c.name, "Opus"));   // leen para buscar el punto: si ya se puede, lo buscan de nuevo
                    const bool passing = run == 1 || (run == 2 && when != Opening) || (run == kInsist + 1 && again);
                    const char* wrong = passing && !same ? "faltan datos, y ya se podía leer" : !r.opened ? nullptr : !same && r.why.empty() ? "faltan datos y no se avisa"
                        : same && !r.why.empty() ? "suena entera y se avisa" : !r.why.empty() && !has(r.why, "leyendo") ? "se le echa la culpa al archivo" : nullptr;
                    if (wrong) {
                        fprintf(stderr, "%s, %d lecturas fallan %s (la %d): %s (%zu de %zu, «%s»)\n", c.name, run, whens[when], k, wrong, r.audio.size(), good.audio.size(), r.why.c_str());
                        failures++;
                    }
                    if (run != kForever) continue;
                    if (when == Opening) worstOpening = std::max(worstOpening, r.failedOpening);
                    else if (when != Seeking && !dsd) worstPlaying = std::max(worstPlaying, failed);
                }
        }
        faults.clear();
    }
    // Un punto que tarda más en volver de lo que se insiste, en cada parte del archivo, al abrir o al saltar. El decodificador se
    // las arregla sin él, a veces con un índice incompleto: si no recupera todo, lo dice.
    int patched = 0;
    const std::string brief = tmpDir + "/mx_brief.wav";
    writeFile(brief, makeWav(noise(3 * rate, 16, 5, 0.6), 2, rate, 16));
    for (const Case& c : cases) {
        const bool fragments = has(c.name, "fragmentos");
        if (!fragments && strcmp(c.name, "FLAC") && strcmp(c.name, "Ogg")) continue;   // los que leen en muchas partes
        const std::string f = tmpDir + "/mx_short." + c.ext;
        CHECK(ffmpegConvert(brief, f, c.args));
        const int64_t size = (int64_t)readAll(f).size();
        std::vector<int32_t> good[5];
        for (int i = -1; i < 24; ++i)
            for (const int times : {kInsist + 1, kInsist + 2, kInsist + 5, kForever})
                for (const int seeking : {0, 1, 2, 3, 4}) {   // 2 y 4: otro salto antes (a poco menos, o más allá), que es el que falla. 3: falla al abrir, y después se salta
                    auto arm = [&] {
                        if (i < 0) return;
                        faults.read = inodeOf(f);
                        faults.readFrom = size * i / 24 + 5;
                        faults.readTo = faults.readFrom + (seeking == 4 || times == kForever ? 65536 : 4096);
                        faults.readTimes = times;
                        faults.readError = EIO;
                    };
                    if (seeking == 0 || seeking == 3) arm();
                    std::string err;
                    const int fd = open(f.c_str(), O_RDONLY);
                    auto d = openDecoder(fd, err);
                    close(fd);
                    if (seeking == 1 || seeking == 2 || seeking == 4) arm();
                    if (!d) { faults.clear(); continue; }
                    if (times == kForever && seeking != 1) { faults.clear(); continue; }   // un salto que nunca puede leer por donde pasa
                    if (seeking == 2 || seeking == 4) d->seek(rate * (seeking == 2 ? 19 : 26) / 10);
                    if ((seeking == 2 || seeking == 4) && !fragments) faults.clear();
                    if (seeking) d->seek(seeking == 3 ? rate / 10 : seeking == 4 ? rate * 17 / 10 : rate * 2);
                    std::vector<int32_t> b(4096 * 2), v;
                    while (const size_t n = d->readPcm(b.data(), 4096)) v.insert(v.end(), b.begin(), b.begin() + (long)n * 2);
                    faults.clear();
                    if (i < 0) { good[seeking] = v; continue; }
                    // Sin saber dónde termina, un AAC puede sonar además con el relleno del último bloque. Y tras un salto, su
                    // primer bloque cambia un poco según desde cuál se empezó a decodificar.
                    const std::vector<int32_t>& g = good[seeking];
                    const long skip = seeking && has(c.args, "aac") ? 4096 : 0;
                    const bool same = v.size() >= g.size() && v.size() < g.size() + 2 * 2048 && std::equal(g.begin() + skip, g.end(), v.begin() + skip), quiet = d->cut() == Cut::None;
                    patched += same && quiet;
                    if (same != quiet) { fprintf(stderr, "%s, el punto %d de 24 falla %d veces %s: %zu de %zu, «%s»\n", c.name, i, times, seeking == 1 ? "al saltar" : seeking == 2 || seeking == 4 ? "en el salto anterior" : seeking ? "al abrir, y después se salta" : "al abrir", v.size(), g.size(), d->failure().c_str()); failures++; }
                }
    }
    CHECK(patched > 200);
    // Estaba en el final y el salto hacia atrás no resulta porque no se puede leer: no suena nada más, y no es que terminara.
    {
        const std::string f = tmpDir + "/mx_short.flac";
        auto d = decoderFor(f);
        std::vector<int32_t> b(4096 * 2);
        CHECK(d->seek(3 * rate) && d->readPcm(b.data(), 4096) == 0 && d->cut() == Cut::None);
        faults.read = inodeOf(f);
        faults.readFrom = 5000;
        faults.readError = EIO;
        CHECK(!d->seek(rate) && d->readPcm(b.data(), 4096) == 0 && d->cut() == Cut::Read);
        faults.clear();
        CHECK(d->seek(rate) && d->readPcm(b.data(), 4096) == 4096 && d->cut() == Cut::None);
    }
    // Un WAV incompleto se nota aunque lo que falle sea leer cuánto promete su cabecera.
    {
        const std::string half = cutFile(brief, 0.55, "mx_half");
        for (int k = 1; k <= 16; ++k) {
            faults.read = inodeOf(half);
            faults.failRead = k;
            faults.failRun = kInsist + 1;
            const Heard h = hear(half);
            faults.clear();
            CHECK(has(h.cut, "\"error\":"));
        }
    }
    // Un punto ilegible para siempre (tarjeta dañada) en un MP4 con bloques enormes: FFmpeg pierde uno y sigue. Es un hueco y se
    // avisa; tras volver al principio, ya sano, el aviso viejo no vuelve.
    {
        const std::string f = tmpDir + "/mx_huge.mp4";
        CHECK(ffmpegConvert(wav, f, "-c:a flac -strict -2 -frame_size 32768"));
        std::vector<int32_t> b(4096 * 2);
        auto rest = [&](Decoder& d) { size_t n = 0; while (const size_t got = d.readPcm(b.data(), 4096)) n += got; return n; };
        int holes = 0;
        const int64_t size = (int64_t)readAll(f).size();
        for (int64_t at = size / 5; at < size * 4 / 5; at += 20000) {
            auto d = decoderFor(f);
            faults.read = inodeOf(f);
            faults.readFrom = at;
            faults.readTo = at + 4096;
            faults.readError = EIO;
            const size_t got = rest(*d);
            faults.clear();
            CHECK(got < (size_t)7 * rate && d->cut() == Cut::Read && has(d->failure(), strerror(EIO)));
            holes += got > (size_t)(7 * rate * at / size) + 32768;
            CHECK(d->seek(0) && rest(*d) == (size_t)7 * rate && d->cut() == Cut::None);
        }
        CHECK(holes > 2);
    }
    printf("  Lecturas que fallan, %zu formatos: %d veces entera sin aviso, %d cortada con aviso, %d no abre. Sin red se rinde tras %d lecturas al abrir y %d sonando\n",
           std::size(cases), whole, cut, refused, worstOpening, worstPlaying);
    CHECK(whole > 700 && cut > 200);
    CHECK(worstOpening <= 9 && worstPlaying <= kInsist + 2);
}

// Hace [what] en otro hilo y dice si terminó sin esperar a la lectura colgada. Si no termina, la suelta para poder seguir.
static bool promptly(const char* what, const std::function<void()>& f) {
    std::atomic<bool> done{false};
    std::thread t([&] { f(); done = true; });
    for (int i = 0; i < 10000 && !done; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
    const bool ok = done;
    if (!ok) { fprintf(stderr, "FALLO: %s espera a una lectura colgada\n", what); failures++; faults.hang = false; }
    t.join();
    return ok;
}

static void untilHung(Engine& e) {
    int32_t none[2];
    // La salida pide 0 cuadros: no gasta nada, pero descarta la cola que un salto ya resuelto (DFF) dejó llena.
    for (int i = 0; i < 10000 && !faults.hung; ++i) { e.pull(none, 0); std::this_thread::sleep_for(std::chrono::milliseconds(1)); }
    CHECK(faults.hung == 1);
}

// Insistir no hace esperar a nadie: detener, saltar, cambiar de canción o cancelar una conversión solo aguardan la lectura en curso.
static void testNobodyWaitsForRetries() {
    const int rate = 48000;
    const size_t frames = 6 * rate;
    auto ref = refSignal(frames, 2, 24, rate);
    const std::string song = makeFlac("nw_song", ref, rate, 24), other = makeFlac("nw_other", refSignal(rate, 2, 24, rate), rate, 24);
    const int64_t half = (int64_t)readAll(song).size() / 2;
    auto now = [] { return std::chrono::steady_clock::now(); };
    auto ms = [&](std::chrono::steady_clock::time_point t0) { return std::chrono::duration<double, std::milli>(now() - t0).count(); };
    constexpr int kSlow = 300;
    // Suena la primera mitad y el decodificador queda insistiendo con una lectura que tarda en fallar.
    auto stuckEngine = [&](Engine& e) {
        const int fd = open(song.c_str(), O_RDONLY);
        e.openFile(fd, 7);
        close(fd);
        std::string err;
        faults.read = inodeOf(song);
        faults.readFrom = half;
        faults.readError = EIO;
        faults.slowMs = kSlow;
        CHECK(e.prepare(DsdMode::DoP, err));
        std::vector<int32_t> b(4096);
        for (int i = 0; faults.failed == 0 && i < 20000; ++i) { e.pull(b.data(), 2048); std::this_thread::sleep_for(std::chrono::microseconds(500)); }
        CHECK(faults.failed == 1);
    };
    {
        Engine e;
        stuckEngine(e);
        const auto t0 = now();
        e.stop();
        CHECK(faults.failed <= 2 && ms(t0) < kSlow * 1.8);
        faults.clear();
    }
    {   // la app avisa que va a detener antes de poder hacerlo: rendirse por eso no es un corte, ni el final
        Engine e;
        stuckEngine(e);
        std::vector<int32_t> b(4096);
        while (e.pull(b.data(), 2048) > 0) {}
        e.hurryUp();
        std::this_thread::sleep_for(std::chrono::milliseconds(kSlow + 50));
        CHECK(!e.finished() && interruptedIn(stats(e)).empty());
        e.stop();
        faults.clear();
    }
    {   // saltar a lo que sí se puede leer, y después a otra canción: suenan enseguida, y de un corte que no llegó a ser no se avisa
        Engine e;
        stuckEngine(e);
        std::vector<int32_t> b(4096);
        while (e.pull(b.data(), 2048) > 0) {}   // la cola se vació y sigue insistiendo
        CHECK(!e.finished());
        CHECK(e.seek(7, 1.0));
        const auto t0 = now();
        while (e.pull(b.data(), 2048) == 0 && ms(t0) < 5000) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        CHECK(ms(t0) < kSlow * 1.8);
        CHECK(interruptedIn(stats(e)).empty());
        std::unique_ptr<Decoder> next = decoderFor(other);
        faults.failed = 0;
        for (int i = 0; faults.failed == 0 && i < 20000; ++i) { e.pull(b.data(), 2048); std::this_thread::sleep_for(std::chrono::microseconds(500)); }
        CHECK(e.jump(next, 8));
        std::this_thread::sleep_for(std::chrono::milliseconds(kSlow + 100));
        auto v = drain(e, 1u << 24);
        CHECK(v.size() / 2 == (size_t)rate && interruptedIn(stats(e)).empty());
        faults.clear();
    }
    {   // buscar un punto sin red son decenas de lecturas: tampoco se esperan
        Engine e;
        stuckEngine(e);
        CHECK(e.seek(7, 5.0));
        std::this_thread::sleep_for(std::chrono::milliseconds(kSlow * 2));   // ya está buscando
        const int before = faults.failed;
        const auto t0 = now();
        e.stop();
        CHECK(before > 1 && faults.failed <= before + 1 && ms(t0) < kSlow * 1.8);
        faults.clear();
    }
    {   // convertir: se cancela, no «falla»
        faults.read = inodeOf(song);
        faults.readFrom = half;
        faults.readError = EIO;
        faults.slowMs = kSlow;
        TranscodeJob job;
        std::chrono::steady_clock::time_point t0;
        std::thread stopper([&] { while (faults.failed == 0) std::this_thread::sleep_for(std::chrono::milliseconds(1)); t0 = now(); job.cancel = true; });
        const std::string j = transcode(song, tmpDir + "/nw_out.flac", TranscodeTarget::Flac16, &job);
        const double waited = ms(t0);
        stopper.join();
        CHECK(has(j, "\"cancelled\":true") && faults.failed <= 2 && waited < kSlow * 1.8);
        faults.clear();
    }
    {   // Un DFF no guarda nada por entregar: cuando deja de insistir, lo siguiente que entrega es el final. No es un corte.
        const int fd = makeDff(400000);
        std::vector<uint8_t> v(1 << 20);
        v.resize((size_t)pread(fd, v.data(), v.size(), 0));
        const int64_t audio = (int64_t)v.size() - 800000;
        auto offline = [&] { faults.read = inodeOf(fd); faults.readFrom = audio + 8192 * 20; faults.readError = EIO; faults.slowMs = kSlow; };
        offline();
        // La lectura queda colgada hasta que llegue el salto, así no se agotan antes los intentos por lenta que vaya la máquina.
        faults.slowMs = 0;
        faults.failed = 0;
        faults.hang = true;
        Engine e;
        e.openFile(fd, 7);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        untilHung(e);
        std::vector<int32_t> b(4096);
        while (e.pull(b.data(), 2048) > 0) {}
        CHECK(!e.finished() && e.seek(7, 0.1));
        // Termina en error solo la que estaba colgada: una repetición se colgaría otra vez y el salto no llegaría a sonar.
        ++faults.release;
        const auto t0 = now();
        size_t got = 0;
        while ((got = e.pull(b.data(), 2048)) == 0 && ms(t0) < 10000) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        CHECK(got > 0 && faults.failed == 1);
        CHECK(!e.finished() && interruptedIn(stats(e)).empty());
        faults.hang = false;
        e.stop();
        faults.clear();
        // Y convertirlo: se cancela, no «falla».
        offline();
        TranscodeJob job;
        std::thread stopper([&] { while (faults.failed == 0) std::this_thread::sleep_for(std::chrono::milliseconds(1)); job.cancel = true; });
        const std::string j = transcodeFile(fd, tmpDir + "/nw_out.flac", TranscodeTarget::Flac16, {}, &job);
        stopper.join();
        faults.clear();
        close(fd);
        CHECK(has(j, "\"cancelled\":true"));
    }
    // Lo que no se arregla solo (un descriptor cerrado) no se repite, y una tarjeta dañada termina.
    for (const int e : {EBADF, EIO}) {
        faults.read = inodeOf(song);
        faults.readFrom = half;
        faults.readError = e;
        const Heard h = hear(song);
        const int failed = faults.failed;
        faults.clear();
        if (!(h.finished && has(h.cut, strerror(e)) && failed <= (e == EBADF ? 2 : kInsist + 2))) { fprintf(stderr, "%s: %d lecturas, terminó %d, %s\n", strerror(e), failed, h.finished, h.cut.c_str()); failures++; }
    }
    printf("  Detener, saltar, cambiar de canción y cancelar mientras se insiste con una lectura: nadie espera las repeticiones\n");
}

// Una orden que llega mientras otro salto todavía lee el archivo (D-289): nadie espera, manda la última y no queda rastro de la
// primera. Con una lectura que no contesta hasta que se la suelta, así que no depende de tiempos.
static void testOrdersDuringASlowSeek() {
    const int rate = 48000;
    const size_t frames = 6 * rate, ramp = rate / 100;
    auto ref = refSignal(frames, 2, 24, rate), refB = refSignal(rate, 2, 16, rate), refC = refSignal(rate / 2, 2, 24, rate);
    const std::string song = makeFlac("os_song", ref, rate, 24), b = makeFlac("os_b", refB, rate, 16), c = makeFlac("os_c", refC, rate, 24);
    const int64_t half = (int64_t)readAll(song).size() / 2;
    auto from = [&](double s) { return slice(ref, (size_t)(s * rate), frames - (size_t)(s * rate)); };
    auto openSong = [&](Engine& e) {
        const int fd = open(song.c_str(), O_RDONLY);
        e.openFile(fd, 7);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
    };
    // La segunda mitad deja de contestar, se pide el segundo 5 y ese salto se queda esperando su lectura.
    auto hangSeek = [&](Engine& e, double seconds = 5) {
        faults.read = inodeOf(song);
        faults.readFrom = half;
        faults.readError = EIO;
        faults.hang = true;
        faults.failed = 0;
        promptly("Saltar", [&] { CHECK(e.seek(7, seconds)); });
        untilHung(e);
        promptly("Los informes", [&] { CHECK(fabs(statNum(stats(e), "position") - seconds) < 1e-6); });   // la barra se queda donde se pidió, aunque suene lo de antes
    };
    // Vuelve la red: la lectura colgada termina en error y las que sigan ya resultan.
    auto release = [&] {
        faults.readTimes = 1;
        faults.hang = false;
    };
    auto position = [&](Engine& e, int track, double seconds) {
        const std::string st = stats(e);
        const bool ok = statNum(st, "trackId") == track && statNum(st, "decoderTrack") == track && fabs(statNum(st, "position") - seconds) < 1e-6;
        if (!ok) { fprintf(stderr, "Se esperaba la pista %d en %.3f: %s\n", track, seconds, st.c_str()); failures++; }
    };
    auto whole = [&](Engine& e, const std::vector<int32_t>& want, int bits, const char* what) {
        auto v = drain(e, 1u << 20);
        const std::string cut = interruptedIn(stats(e));
        CHECK(sameWire(v, want, bits, ramp, what) && e.finished());
        if (!cut.empty()) { fprintf(stderr, "%s: avisa de un corte que no hubo: %s\n", what, cut.c_str()); failures++; }
    };
    std::vector<int32_t> buf(8192);
    {   // Saltar muchas veces: ninguna espera y suena solo la última. Lo que quedaba en la cola sigue sonando mientras tanto.
        Engine e;
        openSong(e);
        auto before = drain(e, 5000);
        for (int i = 0; i < 5000 && statNum(stats(e), "buffered") < rate; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        hangSeek(e);
        while (const size_t n = e.pull(buf.data(), 4096)) before.insert(before.end(), buf.begin(), buf.begin() + (long)n * 2);
        CHECK(before.size() / 2 > (size_t)rate && sameWire(before, slice(ref, 0, before.size() / 2), 24, 0, "Lo que ya estaba en la cola"));
        promptly("Saltar otra vez, los informes, la pausa o el volumen", [&] {
            for (double s = 0.1; s < 5.9; s += 0.1) { CHECK(e.seek(7, s)); position(e, 7, s); }
            e.setPaused(true);
            e.setPaused(false);
            e.setVolume(0.5);
            e.setVolume(1);
            CHECK(e.seek(7, 1.0));
        });
        CHECK(faults.hung == 1 && faults.failed == 0 && !e.finished());
        CHECK(e.pull(buf.data(), 4096) == 0);
        release();
        auto v = drain(e, 2400);
        CHECK(fabs(statNum(e.statsJson(4800), "position") - 1) < 1e-6);   // a la salida todavía le queda por sonar lo de antes: la barra no vuelve
        CHECK(fabs(statNum(e.statsJson(480), "position") - 1.04) < 1e-6);
        CHECK(sameWire(v, slice(ref, rate, 2400), 24, ramp, "Dos saltos seguidos"));
        whole(e, slice(ref, rate + 2400, frames - rate - 2400), 24, "Dos saltos seguidos, hasta el final");
        position(e, 7, 6.0);
    }
    {   // Con la red todavía caída: del salto abandonado solo se espera la lectura en curso, y el nuevo suena.
        Engine e;
        openSong(e);
        hangSeek(e);
        promptly("Saltar otra vez", [&] { CHECK(e.seek(7, 1.0)); });
        while (e.pull(buf.data(), 4096) > 0) {}
        faults.hang = false;
        auto v = drain(e, rate / 4);
        CHECK(sameWire(v, slice(ref, rate, rate / 4), 24, ramp, "Saltar sin red a lo ya bajado"));
        faults.clear();
    }
    {   // Otra canción: suena entera, con la siguiente que se le entregó mientras esperaba, y la siguiente vieja no.
        Engine e;
        openSong(e);
        e.setNext(decoderFor(song), 99);
        hangSeek(e);
        auto db = decoderFor(b);
        promptly("Cambiar de canción", [&] {
            CHECK(e.jump(db, 8));
            CHECK(has(stats(e), "\"hasNext\":false") && statNum(stats(e), "position") == 0 && fabs(statNum(stats(e), "duration") - 1) < 1e-6);
            CHECK(statNum(stats(e), "decoderTrack") == 8 && !e.seek(7, 1.0));
            CHECK(has(e.setNext(decoderFor(b), 10, 7), "taken") && has(e.setNext(decoderFor(c), 9, 8), "\"gapless\":true"));
        });
        while (e.pull(buf.data(), 4096) > 0) {}
        release();
        auto v = drain(e, rate);
        CHECK(sameWire(v, refB, 16, ramp, "Otra canción durante un salto"));
        whole(e, refC, 24, "La que sigue a la nueva");
    }
    {   // La prisa no se queda puesta: a la canción nueva se le repiten las lecturas que fallan.
        Engine e;
        openSong(e);
        hangSeek(e);
        auto db = decoderFor(b);
        CHECK(e.jump(db, 8));
        while (e.pull(buf.data(), 4096) > 0) {}
        faults.readError = 0;
        faults.failRun = kInsist;
        faults.hang = false;   // desde aquí falla la nueva, cada vez que lee
        faults.read = inodeOf(b);
        faults.failRead = 1;
        whole(e, refB, 16, "Tropiezos en la canción nueva");
        faults.clear();
    }
    {   // Detener: solo aguarda la lectura en curso.
        Engine e;
        openSong(e);
        hangSeek(e);
        std::thread stopper([&] { e.stop(); });
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
        faults.hang = false;
        stopper.join();
        CHECK(faults.failed == 1 && statNum(stats(e), "position") == 0);   // la orden que no se cumplió se olvida
        faults.clear();
        openSong(e);   // y el motor queda limpio para la siguiente
        whole(e, from(0), 24, "Abrir después de detener un salto");
    }
    {   // Cambiar la siguiente mientras se espera: vale, y sale pegada.
        Engine e;
        openSong(e);
        e.setNext(decoderFor(b), 8);
        hangSeek(e);
        promptly("Cambiar la siguiente", [&] {
            CHECK(has(e.setNext(decoderFor(b), 9, 99), "taken") && !e.clearNext(99));
            CHECK(e.clearNext(7) && has(stats(e), "\"hasNext\":false"));
            CHECK(has(e.setNext(decoderFor(c), 9, 7), "\"gapless\":true") && has(stats(e), "\"hasNext\":true"));
        });
        while (e.pull(buf.data(), 4096) > 0) {}
        release();
        auto v = drain(e, rate);
        CHECK(sameWire(v, slice(ref, 5 * rate, rate), 24, ramp, "Salto que por fin resulta"));
        whole(e, refC, 24, "La siguiente cambiada durante un salto");
    }
    // Volver a la que todavía suena cuando el decodificador ya lee la siguiente: esa vuelve a ser la siguiente, desde el principio.
    enum { Nothing, Replace, Clear, SeekAgain, SeekNext, Late };
    for (const int then : {Nothing, Replace, Clear, SeekAgain, SeekNext, Late}) {
        Engine e;
        openSong(e);
        e.setNext(decoderFor(b), 8);
        drain(e, frames - rate / 2);
        for (int i = 0; i < 5000 && statNum(stats(e), "decoderTrack") != 8; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
        CHECK(statNum(stats(e), "decoderTrack") == 8 && statNum(stats(e), "trackId") == 7);
        if (then == Late) e.setNext(decoderFor(c), 9);   // la que iba después de la siguiente ya no va pegada a esta
        hangSeek(e, 4.5);
        position(e, 7, 4.5);
        CHECK(has(stats(e), "\"hasNext\":true,\"nextId\":8"));
        promptly("Una orden al volver a la canción anterior", [&] {
            if (then == Replace) CHECK(has(e.setNext(decoderFor(c), 9, 7), "\"gapless\":true") && has(stats(e), "\"nextId\":9"));
            if (then == Clear) CHECK(e.clearNext(7) && has(stats(e), "\"hasNext\":false"));
            if (then == SeekAgain) { CHECK(e.seek(7, 5.5)); position(e, 7, 5.5); }
            if (then == SeekNext) { CHECK(e.setNext(decoderFor(c), 9, 7) != "" && e.seek(8, 0.5)); position(e, 8, 0.5); CHECK(has(stats(e), "\"hasNext\":false")); }
        });
        while (e.pull(buf.data(), 4096) > 0) {}
        CHECK(!e.finished());
        release();
        if (then == SeekNext) { whole(e, slice(refB, rate / 2, rate / 2), 16, "Saltar en la siguiente"); continue; }
        const double at = then == SeekAgain ? 5.5 : 4.5;
        auto v = drain(e, (size_t)((6 - at) * rate));
        CHECK(sameWire(v, from(at), 24, ramp, "Volver a la canción anterior"));
        if (then == Replace) whole(e, refC, 24, "La siguiente cambiada al volver");
        else if (then == Clear) whole(e, {}, 24, "La siguiente quitada al volver");
        else whole(e, refB, 16, "La siguiente, otra vez desde el principio");
    }
    {   // El decodificador ya había terminado, o se había cortado, y la cola se vacía mientras el salto espera: ni termina ni se avisa.
        Engine e;
        openSong(e);
        drain(e, 1000);
        faults.read = inodeOf(song);
        faults.readFrom = half;
        faults.readError = EIO;
        for (int i = 0; i < 20000 && !has(stats(e), "\"eof\":true"); ++i) { e.pull(buf.data(), 1024); std::this_thread::sleep_for(std::chrono::microseconds(200)); }
        CHECK(has(stats(e), "\"eof\":true") && interruptedIn(stats(e)).empty());
        hangSeek(e);
        while (e.pull(buf.data(), 4096) > 0) {}
        CHECK(!e.finished() && has(stats(e), "\"finished\":false") && interruptedIn(stats(e)).empty());
        release();
        whole(e, from(5), 24, "Saltar cuando ya se había cortado");
        CHECK(!e.seek(7, 1.0));   // ya terminó: la app la vuelve a abrir
        faults.clear();
    }
    // En cada formato: se deja un salto a medias, sin red, y el siguiente suena igual que si el primero no hubiera existido.
    const std::string wav = tmpDir + "/os.wav";
    writeFile(wav, makeWav(noise(20 * 44100, 16, 5, 0.6), 2, 44100, 16));
    struct Case { const char* name; const char* ext; const char* args; };
    const Case cases[] = {{"FLAC", "flac", "-c:a flac"}, {"MP3", "mp3", "-c:a libmp3lame -b:a 320k"}, {"MP3 VBR", "vbr.mp3", "-c:a libmp3lame -q:a 0"}, {"AAC", "aac", "-c:a aac -b:a 320k"},
        {"M4A", "m4a", "-c:a aac -b:a 320k"}, {"ALAC", "alac.m4a", "-c:a alac"}, {"Opus", "opus", "-c:a libopus -b:a 320k"}, {"Vorbis", "ogg", "-c:a libvorbis -q:a 9"}, {"WAV", "wav2.wav", "-c:a copy"},
        {"WavPack", "wv", "-c:a wavpack"}, {"MP4 por fragmentos", "mp4", "-c:a aac -b:a 320k -movflags +frag_keyframe+empty_moov+default_base_moof -frag_duration 500000"}, {"DSF", "", ""}, {"DFF", "dff", ""}};
    for (const Case& k : cases) {
        const bool dsd = !*k.args;
        int fd = -1;
        if (dsd) fd = *k.ext ? makeDff(20 * 352800) : makeDsf(20 * 352800);
        else { const std::string f = tmpDir + "/os_file." + k.ext; CHECK(ffmpegConvert(wav, f, k.args)); fd = open(f.c_str(), O_RDONLY); }
        struct stat st{};
        fstat(fd, &st);
        // Buscar el segundo 2 sin la segunda mitad del archivo puede fallar lecturas por sí solo: se compara con ese salto sin otro antes.
        std::vector<int32_t> alone, v;
        int own = 0;
        for (const bool after : {false, true}) {
            Engine e;
            e.openFile(fd, 7);
            faults.read = st.st_ino;
            faults.readFrom = st.st_size / 2;
            std::string err;
            if (!after) { faults.readError = EIO; CHECK(e.seek(7, 2)); own = faults.failed; }
            CHECK(e.prepare(DsdMode::DoP, err));
            const size_t n = e.wire().sampleRate / 4;
            if (after) {
                faults.readError = EIO;
                faults.hang = true;
                promptly(k.name, [&] { CHECK(e.seek(7, 16)); });
                untilHung(e);
                promptly(k.name, [&] { CHECK(e.seek(7, 2)); });
                while (e.pull(buf.data(), 4096) > 0) {}
                faults.hang = false;
            }
            (after ? v : alone) = drain(e, n);
            const int failed = faults.failed;
            const long skip = 4 * 2048;   // la rampa, y el primer bloque de AAC, que depende de lo que sonaba antes
            if (after && (failed > own + 1 || v.size() != 2 * n || !std::equal(v.begin() + skip, v.end(), alone.begin() + skip))) {
                fprintf(stderr, "%s: tras un salto abandonado fallaron %d lecturas (solas, %d) y salieron %zu cuadros%s\n", k.name, failed, own, v.size() / 2, v.size() == alone.size() ? " distintos" : "");
                failures++;
            }
            faults.clear();
        }
        close(fd);
    }
    printf("  Saltar, cambiar de canción, la siguiente o detener mientras otro salto lee sin red: nadie espera y manda la última orden (%zu formatos)\n", std::size(cases));
}

// Cuánto se insiste con una lectura que falla (D-289): FileSource y los decodificadores, sin el motor.
static void testInsistence() {
    const int rate = 44100;
    const std::string wav = tmpDir + "/is.wav";
    writeFile(wav, makeWav(noise(10 * rate, 16, 5, 0.6), 2, rate, 16));
    auto decodeAll = [](Decoder& d) {
        std::vector<int32_t> out, b(4096 * 2);
        std::vector<uint8_t> bits(4096 * 2);
        const bool dsd = d.format().kind == StreamKind::Dsd;
        while (const size_t n = dsd ? d.readDsd(bits.data(), 4096) : d.readPcm(b.data(), 4096)) {
            if (dsd) out.insert(out.end(), bits.begin(), bits.begin() + (long)n * 2);
            else out.insert(out.end(), b.begin(), b.begin() + (long)n * 2);
        }
        return out;
    };
    auto openFd = [](int fd, const std::atomic<bool>* hurry = nullptr) { std::string err; return openDecoder(fd, err, hurry); };
    const std::string flac = tmpDir + "/is.flac", mp3 = tmpDir + "/is.mp3";
    CHECK(ffmpegConvert(wav, flac, "-c:a flac") && ffmpegConvert(wav, mp3, "-c:a libmp3lame -b:a 320k -id3v2_version 0 -write_id3v1 1 -metadata title=x"));
    struct Song { const char* name; int fd; int patience; };
    const Song songs[] = {{"FLAC", open(flac.c_str(), O_RDONLY), 3}, {"MP3", open(mp3.c_str(), O_RDONLY), 3}, {"DSF", makeDsf(400000), 9}, {"DFF", makeDff(400000), 3}};
    for (const Song& s : songs) {
        const auto good = decodeAll(*openFd(s.fd));
        // Muchos tropiezos sueltos no se suman: cada lectura que resulta devuelve las repeticiones.
        auto d = openFd(s.fd);
        faults.read = inodeOf(s.fd);
        faults.failEvery = 2;
        CHECK(decodeAll(*d) == good && d->cut() == Cut::None && faults.failed > s.patience + 1);
        faults.clear();
        // Fallos seguidos: con los justos sigue entera, con dos más se corta. Con cualquiera de los que se arreglan solos.
        // (Dos más: si el primero corta una lectura a la mitad, FFmpeg pide el resto y es un intento aparte.)
        for (const int error : {EIO, EAGAIN, ETIMEDOUT})
            for (const int run : {s.patience, s.patience + 2}) {
                d = openFd(s.fd);
                struct stat st{};
                fstat(s.fd, &st);
                faults.read = st.st_ino;
                faults.readFrom = st.st_size / 2;
                faults.readTimes = run;
                faults.readError = error;
                const bool whole = decodeAll(*d) == good, cut = d->cut() == Cut::Read;
                if (faults.failed < s.patience || whole != (run == s.patience) || cut == whole) {
                    fprintf(stderr, "%s, %d fallos seguidos (%s): fallaron %d, entera %d, cortada %d\n", s.name, run, strerror(error), faults.failed.load(), whole, cut);
                    failures++;
                }
                faults.clear();
            }
    }
    // Buscando el punto de un salto se insiste en total, no en cada una de las lecturas: sin red serían minutos.
    // FFmpeg vuelve por su cuenta a algunos puntos: eso se mide con un error que no se repite.
    for (const char* ext : {"flac", "ogg", "opus"}) {
        const std::string f = tmpDir + "/is_seek." + ext;
        CHECK(ffmpegConvert(wav, f, *ext == 'f' ? "-c:a flac" : ext[1] == 'g' ? "-c:a libvorbis -q:a 9" : "-c:a libopus -b:a 320k"));
        int count[2] = {};
        for (const int k : {0, 1}) {
            auto d = decoderFor(f);
            faults.read = inodeOf(f);
            faults.readFrom = (int64_t)readAll(f).size() / 4;
            faults.readError = k ? EIO : EBADF;
            d->seek(d->format().totalFrames * 9 / 10);
            count[k] = faults.failed;
            faults.clear();
        }
        CHECK(count[0] > 2);
        if (count[1] > count[0] + 2 * kInsist) { fprintf(stderr, "%s: buscar sin red son %d lecturas, y repitiendo %d\n", ext, count[0], count[1]); failures++; }   // las del salto, y las de donde se queda
    }
    // Lo que falló al abrir y sigue sin contestar no quita la paciencia después: aquí, la etiqueta del final de un MP3.
    {
        const int fd = songs[1].fd;
        const auto good = decodeAll(*openFd(fd));
        const int64_t size = (int64_t)readAll(mp3).size();
        faults.read = inodeOf(fd);
        faults.readFrom = size - 128;
        faults.readError = EIO;
        auto d = openFd(fd);
        CHECK(d && faults.failed > 0);
        faults.readFrom = size / 2;
        faults.readTimes = kInsist;
        CHECK(decodeAll(*d) == good && d->cut() == Cut::None);
        faults.clear();
        // Y si alguien espera, lo que se abrió a medias no se abre otra vez.
        faults.read = inodeOf(fd);
        d = openFd(fd);
        const int once = faults.reads;
        std::atomic<bool> hurry{true};
        for (int k = 2; k <= once; ++k) {
            faults.reads = 0;
            faults.failRead = k;
            d = openFd(fd, &hurry);
            if (faults.reads > once + 1) { fprintf(stderr, "Abrir con prisa, falla la lectura %d: %d lecturas en vez de %d\n", k, faults.reads.load(), once); failures++; }
        }
        faults.clear();
    }
    for (const Song& s : songs) close(s.fd);
    printf("  Repeticiones: 3 en cada tropiezo (9 en DSF) por muchos que haya; al buscar un punto, en total\n");
}

// Cabeceras DSD dañadas: ni cierran la app ni la dejan en un bucle.
static void testLyingDsdHeaders() {
    auto bytesOf = [](int fd) { std::vector<uint8_t> v(1 << 20); v.resize((size_t)pread(fd, v.data(), v.size(), 0)); close(fd); return v; };
    const auto dsf = bytesOf(makeDsf(20000)), dff = bytesOf(makeDff(20000));
    auto tryIt = [](const std::vector<uint8_t>& v) {
        const int fd = writeTemp(v);
        std::string err;
        auto d = openDecoder(fd, err);
        close(fd);
        std::vector<uint8_t> b(4096 * 8);
        size_t n = 0;
        while (const size_t got = d && n < (1u << 24) ? d->readDsd(b.data(), 4096) : 0) n += got;
        return n;
    };
    CHECK(tryIt(dsf) == 20000 && tryIt(dff) == 20000);
    for (const uint32_t block : {0x7FFFFFFFu, 0x80000000u, 0xFFFFFFFFu, 1u << 28}) {
        auto v = dsf;
        for (int b = 0; b < 4; ++b) v[28 + 44 + b] = (uint8_t)(block >> (8 * b));
        CHECK(tryIt(v) == 0);
    }
    for (const size_t at : {(size_t)4, (size_t)12, (size_t)32, (size_t)64, (size_t)84})   // tamaños y cuenta de muestras
        for (const uint64_t size : {0ull, 1ull, ~0ull, 1ull << 63, (1ull << 63) - 1, (1ull << 63) - 20}) {
            auto v = dsf;
            for (int b = 0; b < 8; ++b) v[at + b] = (uint8_t)(size >> (8 * b));
            tryIt(v);
        }
    // Cada parte del DFF con un tamaño que lleva hacia atrás o fuera del archivo.
    int parts = 0;
    for (const char* name : {"FRM8", "FVER", "PROP", "FS  ", "CHNL", "CMPR"}) {
        const size_t at = (size_t)(std::search(dff.begin(), dff.end(), name, name + 4) - dff.begin());
        CHECK(at < 200);
        for (const uint64_t size : {~0ull, ~0ull - 11, ~0ull - 15, ~0ull - 23, 1ull << 63, (1ull << 63) - 1, 1ull << 40}) {
            auto v = dff;
            for (int b = 0; b < 8; ++b) v[at + 4 + b] = (uint8_t)(size >> (56 - 8 * b));
            tryIt(v);   // basta con que vuelva
            ++parts;
        }
    }
    printf("  Cabeceras DSF y DFF dañadas: %d tamaños mentirosos, sin cierres ni bucles\n", parts + 34);
}

// Saltar casi al final de un FLAC: FFmpeg no encuentra a dónde ir y la canción termina ahí. No está incompleta.
static void testSeekNearTheEnd() {
    const int rate = 44100;
    const size_t frames = 20 * rate;
    const std::string whole = makeFlac("se_whole", refSignal(frames, 2, 16, rate), rate, 16);
    int failed = 0;
    for (double back = 0.02; back < 0.4; back += 0.02) {
        Engine e;
        int fd = open(whole.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        drain(e, 4096);
        CHECK(e.seek(1, 20 - back));
        std::this_thread::sleep_for(std::chrono::milliseconds(20));
        drain(e, 1u << 24);
        const std::string cut = interruptedIn(stats(e));
        if (!e.finished() || !cut.empty()) { fprintf(stderr, "FLAC íntegro, salto a %.2f s del final: %s\n", back, cut.c_str()); failures++; }
        auto d = decoderFor(whole);
        failed += !d->seek(frames - (uint64_t)(back * rate));
    }
    // Y un salto que sí resulta vuelve a mirar la duración.
    const std::string cut = cutFile(whole, 0.55, "se_cut");
    auto d = decoderFor(cut);
    std::vector<int32_t> b(8192);
    d->seek(frames - rate / 6);
    while (d->readPcm(b.data(), 4096)) {}
    CHECK(d->seek(rate));
    while (d->readPcm(b.data(), 4096)) {}
    CHECK(d->cut() == Cut::Short);
    printf("  Saltos cerca del final de un FLAC íntegro: sin aviso (FFmpeg no pudo con %d de 19)\n", failed);
}

// ---------------------------------------------------------------- D-292: un DAC USB completo, con el kernel simulado

// Lo que ofrece un DAC simulado: cada alt setting con sus bits, sus bytes por muestra y sus propias frecuencias.
struct FakeAlt { int bits, subslot; std::vector<uint32_t> rates; bool raw = false; int packet = 0; int channels = 2; };
// feedback (UAC2): el DAC tiene su propio reloj y pide cuántos cuadros quiere. interval: un paquete cada 2^(interval−1) microframes.
// mic: además tiene un micrófono, con su propia interfaz y su reloj, que van primero en el descriptor.
// raw: el descriptor de un DAC de verdad, con su interfaz y su endpoint de reproducción, su reloj (uno para todos los alts) y las
// unidades que tienen volumen.
struct FakeModel { const char* name; std::vector<FakeAlt> alts; bool uac2 = true, feedback = false; int interval = 1; bool mic = false;
    std::vector<uint8_t> raw; int interface = 1, endpoint = 0x01, clock = -1; std::vector<uint8_t> volumes; };

static std::vector<uint8_t> descriptorsOf(const FakeModel& m) {
    if (!m.raw.empty()) return m.raw;
    const uint8_t v = m.uac2 ? 0x20 : 0;
    std::vector<uint8_t> d = {
        18, 1, 0x00, (uint8_t)(m.uac2 ? 0x02 : 0x01), 0xEF, 0x02, 0x01, 64, 0x09, 0x12, 0x02, 0x00, 0x00, 0x01, 1, 2, 3, 1,
        9, 2, 0, 0, 2, 1, 0, 0x80, 50,
        9, 4, 0, 0, 0, 1, 1, v, 0,
    };
    auto add = [&](std::initializer_list<int> b) { for (int x : b) d.push_back((uint8_t)x); };
    if (m.mic) {
        if (m.uac2) add({8, 0x24, 0x0A, 0x3F, 0x03, 0x07, 0, 0, 17, 0x24, 0x02, 0x1F, 0x01, 0x02, 0, 0x3F, 1, 0, 0, 0, 0, 0, 0, 0, 0, 12, 0x24, 0x03, 0x1E, 0x01, 0x01, 0, 0x1F, 0x3F, 0, 0, 0});
        else add({12, 0x24, 0x02, 0x1F, 0x01, 0x02, 0, 1, 0, 0, 0, 0, 9, 0x24, 0x03, 0x1E, 0x01, 0x01, 0, 0x1F, 0});
    }
    // UAC2: la frecuencia es del reloj. Cada alt tiene su terminal con el suyo, así puede ofrecer otras frecuencias.
    for (size_t i = 0; m.uac2 && i < m.alts.size(); ++i) {
        add({8, 0x24, 0x0A, 0x40 + (int)i, 0x03, 0x07, 0, 0});
        add({17, 0x24, 0x02, 0x20 + (int)i, 0x01, 0x01, 0, 0x40 + (int)i, 2, 3, 0, 0, 0, 0, 0, 0, 0});
    }
    if (m.mic) {
        add({9, 4, 2, 0, 0, 1, 2, v, 0, 9, 4, 2, 1, 1, 1, 2, v, 0});
        if (m.uac2) add({16, 0x24, 1, 0x1E, 0, 1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 6, 0x24, 2, 1, 2, 16, 7, 5, 0x82, 0x05, 96, 0, 4});
        else add({7, 0x24, 1, 0x1E, 1, 1, 0, 11, 0x24, 2, 1, 1, 2, 16, 1, 0x80, 0xBB, 0, 9, 5, 0x82, 0x05, 96, 0, 1, 0, 0});
    }
    add({9, 4, 1, 0, 0, 1, 2, v, 0});
    for (size_t i = 0; i < m.alts.size(); ++i) {
        const FakeAlt& a = m.alts[i];
        add({9, 4, 1, (int)i + 1, m.feedback ? 2 : 1, 1, 2, v, 0});
        if (m.uac2) {
            add({16, 0x24, 1, 0x20 + (int)i, 0, 1, a.raw ? 0 : 1, 0, 0, a.raw ? 0x80 : 0, a.channels, 3, 0, 0, 0, 0});
            add({6, 0x24, 2, 1, a.subslot, a.bits});
        } else {
            add({7, 0x24, 1, 1, 1, 1, 0});
            add({8 + 3 * (int)a.rates.size(), 0x24, 2, 1, a.channels, a.subslot, a.bits, (int)a.rates.size()});
            for (uint32_t r : a.rates) add({(int)(r & 0xFF), (int)(r >> 8 & 0xFF), (int)(r >> 16)});
        }
        const int packet = a.packet ? a.packet : m.uac2 ? 1024 : 1023;
        add({m.uac2 ? 7 : 9, 5, 0x01, m.feedback ? 0x05 : 0x09, packet & 0xFF, packet >> 8, m.interval});   // OUT iso asíncrono o adaptativo
        if (!m.uac2) add({0, 0});
        if (m.feedback) add({7, 5, 0x81, 0x11, 4, 0, 4});
    }
    return d;
}

// El ejecutable define ioctl: con el descriptor del DAC simulado hace de kernel y de DAC; con los demás, nada cambia.
static struct FakeUsb {
    std::atomic<int> fd{-1};
    const FakeModel* model = nullptr;
    FakeDac clock;                          // UAC2
    uint32_t endpointRate = 0;              // UAC1
    int alt = 0;                            // el alt setting activo, y el que llevó la música
    std::vector<uint8_t> sent;              // todo lo que salió por el cable, en orden
    std::vector<std::string> trouble;       // cosas que un DAC de verdad no perdona
    std::deque<usbdevfs_urb*> flying, done;
    // Lo que puede salir mal. Los fallos empiezan solos en la transferencia que se diga: así caen siempre en el mismo punto.
    enum State { Healthy, Silent, Gone };   // Silent: las transferencias no vuelven. Gone: se desconectó el cable
    std::atomic<int> state{Healthy};
    std::atomic<int> submits{0};
    int returned = 0, silentAt = -1, goneAt = -1;
    bool old = false;                       // un kernel viejo: sin DAC, recoger contesta EAGAIN y solo poll dice la verdad
    size_t most = 0;                        // transferencias a la vez
    std::atomic<bool> keeps{false};         // cancelar una transferencia tampoco la trae de vuelta
    std::deque<usbdevfs_urb*> kept;         // las que el kernel se quedó
    std::atomic<bool> release{false};       // suelta a quien espera para siempre en REAPURB
    std::atomic<int> calls{0}, rests{0};    // llamadas al kernel, y veces que se dejó la interfaz en reposo
    std::atomic<int> idle{0}, changes{0}, controls{0};   // esperas que se agotaron desde que calló; cambios de alt y órdenes de control que se le pidieron
    std::atomic<bool> deaf{false};          // recibe la música, pero dejó de contestar órdenes
    bool stalls = false;                    // contesta con un error a lo que no conoce
    int failAt = -1, failTimes = 0, failWith = 0;   // desde esa transferencia, el kernel rechaza tantos envíos con ese errno
    int badStatus = 0;                      // una de cada tantas transferencias vuelve con error
    std::atomic<int> noFeedback{0};         // envíos del feedback que se rechazan
    std::function<uint32_t()> feedback;     // lo que pide el DAC, en Q16.16 por microframe
    std::function<void(int)> consumed;      // cuadros que llegaron en una transferencia que ya sonó
    bool keepBytes = true, impatient = false;   // impatient: consume a su ritmo, tenga el motor audio o no
    std::function<int(uint8_t, uint8_t, uint16_t, uint16_t, void*, uint16_t)> volume;   // quién atiende las órdenes de volumen
    int slowMs = 0;                         // lo que tarda en contestar cada orden de control
    Engine* engine = nullptr;
    std::atomic<bool> more{false};          // faltan canciones por entregar: el final de una no es el final

    void plug(const FakeModel& m, int newFd) {
        model = &m;
        clock = {};
        for (size_t i = 0; i < m.alts.size(); ++i) clock.rates[m.clock >= 0 ? m.clock : 0x40 + (int)i] = m.alts[i].rates;
        endpointRate = 0; alt = 0; sent.clear(); trouble.clear(); flying.clear(); done.clear(); kept.clear();
        state = Healthy; submits = 0; silentAt = goneAt = -1; keeps = release = deaf = stalls = false; calls = rests = idle = changes = controls = 0; slowMs = 0;
        failAt = -1; failTimes = badStatus = 0; noFeedback = 0; feedback = nullptr; consumed = nullptr; volume = nullptr; old = false; most = 0; keepBytes = true; impatient = false;
        fd = newFd;
    }
    uint32_t rate() { return model->uac2 ? clock.freq[model->clock >= 0 ? model->clock : 0x40 + alt - 1] : endpointRate; }
    // El DAC consume al instante: antes de pedir más se espera a que el motor lo tenga, o a que no quede nada por venir.
    void wait() {
        if (impatient) { std::this_thread::sleep_for(std::chrono::microseconds(200)); return; }
        const auto until = std::chrono::steady_clock::now() + std::chrono::seconds(20);
        while (std::chrono::steady_clock::now() < until) {
            const std::string st = engine->statsJson();
            if ((!more && st.find("\"eof\":true") != std::string::npos) || statNum(st, "buffered") >= statNum(st, "wireRate") / 200) return;
            std::this_thread::sleep_for(std::chrono::microseconds(200));
        }
        trouble.push_back("el motor no entregó audio");
    }
    // Al desconectar, el kernel da por terminadas todas las transferencias.
    void unplug() { state = Gone; done.insert(done.end(), flying.begin(), flying.end()); flying.clear(); }
    bool ready() const { return !done.empty() || (state == Healthy && !flying.empty()); }
    int call(unsigned long req, void* p) {
        ++calls;
        if (state == Gone && req != USBDEVFS_REAPURB && req != USBDEVFS_REAPURBNDELAY) { errno = ENODEV; return -1; }
        switch (req) {
            case USBDEVFS_GET_SPEED: return model->uac2 ? USB_SPEED_HIGH : USB_SPEED_FULL;
            case USBDEVFS_SETINTERFACE: {
                const auto* s = static_cast<usbdevfs_setinterface*>(p);
                if ((int)s->interface != model->interface || s->altsetting > model->alts.size()) { errno = EINVAL; return -1; }
                ++changes;
                if (state == Silent || deaf) { std::this_thread::sleep_for(std::chrono::seconds(5)); errno = ETIMEDOUT; return -1; }   // lo que espera el kernel
                alt = (int)s->altsetting;
                if (!alt) ++rests;
                if (alt) wait();   // la salida está por pedir el primer audio
                return 0;
            }
            case USBDEVFS_CONTROL: {
                const auto* c = static_cast<usbdevfs_ctrltransfer*>(p);
                auto* b = static_cast<uint8_t*>(c->data);
                int r = -1;
                ++controls;
                const bool mute = state == Silent || deaf || slowMs > (int)c->timeout;
                if (mute || slowMs) std::this_thread::sleep_for(std::chrono::milliseconds(mute ? c->timeout : slowMs));
                if (mute) { errno = ETIMEDOUT; return -1; }
                if (c->bRequestType == 0x80 && c->bRequest == USB_REQ_GET_STATUS) {   // cómo está: lo contesta cualquier aparato USB
                    if (stalls || c->wLength != 2 || c->wValue || c->wIndex) { errno = EPIPE; return -1; }
                    b[0] = b[1] = 0;
                    return 2;
                }
                if (volume && std::count(model->volumes.begin(), model->volumes.end(), c->wIndex >> 8)) r = volume(c->bRequestType, c->bRequest, c->wValue, c->wIndex, b, c->wLength);
                else if (model->uac2) r = clock(c->bRequestType, c->bRequest, c->wValue, c->wIndex, b, c->wLength);
                else if (alt > 0 && c->wIndex == 0x01 && c->wValue == 0x0100) {
                    const auto& rates = model->alts[alt - 1].rates;
                    if (c->bRequestType == 0x22 && c->bRequest == 0x01) {
                        const uint32_t f = b[0] | (b[1] << 8) | (b[2] << 16);
                        if (std::find(rates.begin(), rates.end(), f) != rates.end()) { endpointRate = f; r = 3; }
                    } else if (c->bRequestType == 0xA2 && c->bRequest == 0x81) { for (int i = 0; i < 3; ++i) b[i] = endpointRate >> (8 * i); r = 3; }
                }
                if (r < 0) errno = EPIPE;
                return r;
            }
            case USBDEVFS_SUBMITURB: {
                auto* u = static_cast<usbdevfs_urb*>(p);
                if (u->endpoint == 0x81) {
                    if (noFeedback > 0) { --noFeedback; errno = ENOMEM; return -1; }
                    if (u->buffer_length < 4 || u->number_of_packets != 1) trouble.push_back("feedback mal pedido");
                    flying.push_back(u);
                    return 0;
                }
                if (submits == goneAt) { unplug(); errno = ENODEV; return -1; }
                if (submits == failAt && failTimes > 0) { --failTimes; errno = failWith; return -1; }
                if (submits++ == silentAt) state = Silent;
                if (std::find(flying.begin(), flying.end(), u) != flying.end()) trouble.push_back("transferencia enviada dos veces");
                const FakeAlt& a = model->alts[alt - 1];
                int total = 0;
                for (int k = 0; k < u->number_of_packets; ++k) {
                    const int n = (int)u->iso_frame_desc[k].length;
                    if (n > (a.packet ? a.packet : 1024) || n % (a.subslot * a.channels)) trouble.push_back("paquete de " + std::to_string(n) + " bytes");
                    total += n;
                }
                if (total != u->buffer_length || u->endpoint != model->endpoint) trouble.push_back("transferencia mal armada");
                if (keepBytes) sent.insert(sent.end(), static_cast<uint8_t*>(u->buffer), static_cast<uint8_t*>(u->buffer) + total);
                flying.push_back(u);
                most = std::max(most, flying.size());
                wait();
                return 0;
            }
            case USBDEVFS_REAPURB: case USBDEVFS_REAPURBNDELAY: {
                while (req == USBDEVFS_REAPURB && !ready() && state != Gone) {   // espera sin límite, como el kernel
                    if (release) { errno = EINTR; return -1; }
                    std::this_thread::sleep_for(std::chrono::milliseconds(1));
                }
                if (!ready()) { errno = state == Gone && !old ? ENODEV : EAGAIN; return -1; }
                auto& from = done.empty() ? flying : done;
                usbdevfs_urb* u = from.front();
                from.pop_front();
                u->status = state == Gone ? -ESHUTDOWN : badStatus && ++returned % badStatus == 0 ? -EPROTO : 0;   // el kernel escribe aquí recién ahora
                if (u->endpoint == 0x81) {
                    const uint32_t f = feedback ? feedback() : 0;
                    for (int b = 0; b < 4; ++b) static_cast<uint8_t*>(u->buffer)[b] = (uint8_t)(f >> (8 * b));
                    u->iso_frame_desc[0].actual_length = 4;
                } else if (consumed) consumed(u->buffer_length / (model->alts[alt - 1].subslot * 2));
                *static_cast<usbdevfs_urb**>(p) = u;
                return 0;
            }
            case USBDEVFS_DISCARDURB: {
                const auto it = std::find(flying.begin(), flying.end(), static_cast<usbdevfs_urb*>(p));
                if (it == flying.end()) { errno = EINVAL; return -1; }
                (keeps ? kept : done).push_back(*it);
                flying.erase(it);
                return 0;
            }
        }
        errno = ENOTTY;
        return -1;
    }
    // Las transferencias que el kernel se había quedado terminan por fin, y el DAC vuelve a responder.
    void revive() { done.insert(done.end(), kept.begin(), kept.end()); kept.clear(); keeps = false; silentAt = -1; state = Healthy; }
} fakeUsb;

#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wmaybe-uninitialized"   // glibc declara poll como si solo escribiera en p
extern "C" int poll(struct pollfd* p, nfds_t n, int ms) noexcept {
    if (n != 1 || p->fd < 0 || p->fd != fakeUsb.fd) return (int)syscall(SYS_poll, p, n, ms);
    const auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(ms);
    ++fakeUsb.calls;
    while (true) {
        p->revents = (short)((fakeUsb.ready() ? p->events & (POLLOUT | POLLWRNORM) : 0) | (fakeUsb.state == FakeUsb::Gone ? POLLHUP | POLLERR : 0));
        if (p->revents) return 1;
        if (ms >= 0 && std::chrono::steady_clock::now() >= end) { fakeUsb.idle += fakeUsb.state == FakeUsb::Silent; return 0; }
        std::this_thread::sleep_for(std::chrono::microseconds(500));
    }
}
extern "C" int __poll_chk(struct pollfd* p, nfds_t n, int ms, size_t) { return poll(p, n, ms); }   // así la llama glibc al compilar con optimización
#pragma GCC diagnostic pop

extern "C" int ioctl(int fd, unsigned long req, ...) noexcept {
    va_list ap;
    va_start(ap, req);
    void* p = va_arg(ap, void*);
    va_end(ap);
    return fd >= 0 && fd == fakeUsb.fd ? fakeUsb.call(req, p) : (int)syscall(SYS_ioctl, fd, req, p);
}

// Lo que salió por el cable en una reproducción completa, y lo que el motor dijo de ella.
struct CableRun {
    std::string error;                      // no abrió: por qué
    int bits = 0, subslot = 0;              // del alt activo mientras sonaba
    uint32_t rate = 0;                      // la que quedó puesta en el DAC
    std::vector<int32_t> samples;           // justificadas a la izquierda, solo música
    std::vector<int32_t> tail;              // lo que siguió, hasta cerrar
    std::vector<bool> chained;              // si cada canción que sigue a la primera entró sin reabrir
    std::vector<std::string> signals;       // Engine::signalJson de cada una
    std::string stats;
};
struct CableWay { bool reduce = false, dsdToPcm = false; DsdMode mode = DsdMode::DoP; int alt = -1; double volume = 1; bool eq = false, processed = false; };

static bool until(const std::function<bool()>& done) {
    const auto end = std::chrono::steady_clock::now() + std::chrono::seconds(30);
    while (!done()) {
        if (std::chrono::steady_clock::now() > end) return false;
        std::this_thread::sleep_for(std::chrono::microseconds(300));
    }
    return true;
}

static OutputCaps capsOf(const UsbAudioOutput& usb, const CableWay& way) {
    OutputCaps c;
    c.dsdToPcm = way.dsdToPcm;
    c.dac = true;
    c.formats = usb.pcmFormats(way.alt, &c.tight);
    c.reduceBits = way.reduce || way.alt >= 0;   // como nativePrepareUsb
    c.processed = way.processed;
    return c;
}

static CableRun playToDac(const FakeModel& m, const std::vector<std::string>& songs, const CableWay& way = {}) {
    CableRun r;
    const int fd = open("/dev/null", O_RDONLY);
    const auto d = descriptorsOf(m);
    fakeUsb.plug(m, fd);
    {
        Engine e;
        fakeUsb.engine = &e;
        UsbAudioOutput usb(fd, d.data(), d.size());
        const int file = open(songs[0].c_str(), O_RDONLY);
        e.openFile(file, 0);
        close(file);
        e.setVolume(way.volume);
        if (way.eq) e.setDsp(eqOf({{EqType::Peak, 1000, 3, 1}}, -3));
        const OutputCaps caps = capsOf(usb, way);
        if (!e.prepare(way.mode, caps, r.error)) {
            if (wireFor(e.source(), way.mode, caps).refused) r.error = Engine::refusalJson(e.source(), caps);
        } else if (fakeUsb.more = songs.size() > 1; usb.start(&e, way.alt, r.error)) {
            r.error.clear();
            r.signals.push_back(e.signalJson(e.source()));
            const FakeAlt& a = m.alts[fakeUsb.alt - 1];
            r.bits = a.bits; r.subslot = a.subslot; r.rate = fakeUsb.rate();
            for (size_t i = 1; i < songs.size(); ++i) {
                auto next = decoderFor(songs[i]);
                r.signals.push_back(e.signalJson(next->format()));
                r.chained.push_back(has(e.setNext(std::move(next), (int)i), "\"gapless\":true"));
                if (!r.chained.back()) break;
                CHECK(until([&] { return statNum(e.statsJson(), "decoderTrack") == (double)i; }));
            }
            fakeUsb.more = false;
            CHECK(until([&] { return !has(usb.statsJson(), "\"running\":true"); }));
            r.stats = e.statsJson();
            CHECK(statNum(usb.statsJson(), "confirmedRate") == r.rate && statNum(usb.statsJson(), "wireRate") == r.rate);
            CHECK(statNum(r.stats, "underruns") == 0);
            usb.stop();
            const size_t music = (size_t)statNum(r.stats, "framesReal") * 2, all = fakeUsb.sent.size() / a.subslot;
            CHECK(all >= music);
            for (size_t i = 0; i < all; ++i) {
                uint32_t v = 0;
                for (int b = 0; b < a.subslot; ++b) v |= (uint32_t)fakeUsb.sent[i * a.subslot + b] << (8 * (4 - a.subslot + b));
                (i < music ? r.samples : r.tail).push_back((int32_t)v);
            }
        } else CHECK(!r.error.empty() && fakeUsb.sent.empty());   // si no abre, no sale nada
    }
    for (const auto& t : fakeUsb.trouble) { fprintf(stderr, "%s: %s\n", m.name, t.c_str()); failures++; }
    fakeUsb.fd = -1;
    close(fd);
    return r;
}

// Qué relación hay entre el cable y el original (en −1…1): el error, en LSB de los bits del cable.
struct CableError { bool same; double worst, mean, rms; };
static CableError cableError(const std::vector<int32_t>& wire, const std::vector<double>& ref, int bits, double gain = 1) {
    CableError e{wire.size() == ref.size(), 0, 0, 0};
    if (!e.same) { fprintf(stderr, "%zu muestras por el cable, se esperaban %zu\n", wire.size(), ref.size()); return {false, 1e9, 1e9, 1e9}; }
    const double lsb = std::ldexp(1.0, bits - 1);
    size_t n = 0;
    for (size_t i = 0; i < ref.size(); ++i) {
        const double want = ref[i] * gain;
        if (wire[i] & ((1ll << (32 - bits)) - 1)) e.worst = 1e9;   // bits que el DAC no declaró
        e.same &= wire[i] == toWire(want);
        if (std::fabs(want) > 1 - 3 / lsb) continue;   // en el tope no hay lugar para el dither
        const double x = (wire[i] / 2147483648.0 - want) * lsb;
        e.worst = std::max(e.worst, std::fabs(x)); e.mean += x; e.rms += x * x; ++n;
    }
    e.mean /= std::max<size_t>(1, n);
    e.rms = std::sqrt(e.rms / std::max<size_t>(1, n));
    return e;
}
// Dither TPDF bien hecho: nunca a más de 1,5 LSB, sin desvío (truncar da −0,5) y con 0,5 LSB de error RMS (redondear sin dither da 0,29).
static bool dithered(const CableError& e) { return !e.same && e.worst <= 1.501 && std::fabs(e.mean) < 0.03 && std::fabs(e.rms - 0.5) < 0.03; }

static std::vector<double> scaled(const std::vector<int32_t>& v, int bits) {
    std::vector<double> o;
    for (int32_t x : v) o.push_back(std::ldexp((double)x, 1 - bits));
    return o;
}

// Lo que entrega el decodificador de un archivo en float, en estéreo.
static std::vector<double> floatsOf(const std::string& path) {
    auto d = decoderFor(path);
    std::vector<float> buf(4096 * d->format().channels);
    std::vector<double> o;
    while (const size_t n = d->readFloat(buf.data(), 4096)) o.insert(o.end(), buf.begin(), buf.begin() + n * d->format().channels);
    return o;
}

static const std::vector<uint32_t> kUsual = {44100, 48000, 96000};
static const FakeModel kOnly16{"solo 16", {{16, 2, kUsual}}}, kOnly24{"solo 24", {{24, 3, kUsual}}}, kOnly32{"solo 32", {{32, 4, kUsual}}},
    k24in32{"24 en 4 bytes", {{24, 4, kUsual}}}, k16and24{"16 y 24", {{16, 2, kUsual}, {24, 3, kUsual}}}, k16and32{"16 y 32", {{32, 4, kUsual}, {16, 2, kUsual}}},
    kAll{"16, 24 y 32", {{32, 4, kUsual}, {24, 4, kUsual}, {24, 3, kUsual}, {16, 2, kUsual}}},
    kByDepth{"96 solo a 16", {{24, 3, {44100, 48000}}, {16, 2, kUsual}}};   // más bits, menos frecuencia

// Fuente × DAC × clase de audio USB × ajuste: qué formato se abre y qué bytes salen por el cable.
static void testUsbFormatMatrix() {
    const int rate = 48000;
    const size_t frames = 9000;
    auto wide = refSignal(frames, 2, 24, rate);
    for (size_t i = 0; i < wide.size(); ++i) wide[i] = (int32_t)(((uint32_t)wide[i] << 8) | (i * 37 & 0xFF));
    std::vector<float> fl;
    for (int32_t x : refSignal(frames, 2, 24, rate)) fl.push_back((float)(x / 8388608.0 * 0.9));
    const std::string dir = tmpDir + "/uf_";
    writeFile(dir + "i32.wav", makeWav(wide, 2, rate, 32));
    writeFile(dir + "f32.wav", makeFloatWav(fl, 2, rate));
    writeFile(dir + "src.wav", makeWav(refSignal(rate / 2, 2, 16, rate), 2, rate, 16));
    const auto r16 = refSignal(frames, 2, 16, rate), r24 = refSignal(frames, 2, 24, rate);
    // Lo primero es la canción de la auditoría: un MP3 de 48 kHz contra un DAC que solo ofrece 24 bits.
    struct Lossy { const char* name; const char* file; const char* args; };
    const Lossy lossy[] = {{"MP3", "s.mp3", "-c:a libmp3lame -b:a 192k"}, {"AAC", "s.m4a", "-c:a aac -b:a 192k"},
                           {"Opus", "s.opus", "-c:a libopus -b:a 128k"}, {"Vorbis", "s.ogg", "-c:a libvorbis -q:a 5"}};
    struct Song { const char* name; std::string path; int bits; std::vector<double> ref; };
    std::vector<Song> songs;
    for (const Lossy& l : lossy) {
        CHECK(ffmpegConvert(dir + "src.wav", dir + l.file, l.args));
        songs.push_back({l.name, dir + l.file, 32, floatsOf(dir + l.file)});
        CHECK(songs.back().ref.size() > (size_t)rate / 2);
    }
    songs.push_back({"WAV float", dir + "f32.wav", 32, floatsOf(dir + "f32.wav")});
    songs.push_back({"FLAC 16", makeFlac("uf_16", r16, rate, 16), 16, scaled(r16, 16)});
    songs.push_back({"FLAC 24", makeFlac("uf_24", r24, rate, 24), 24, scaled(r24, 24)});
    songs.push_back({"WAV 32", dir + "i32.wav", 32, scaled(wide, 32)});

    // Los bits que recibe el DAC. Negativo: solo si el ajuste lo permite (sin él no abre).
    struct Row { const FakeModel* dac; int lossy, wavFloat, flac16, flac24, wav32; };
    const Row rows[] = {{&kOnly24, 24, 24, 24, 24, -24}, {&kOnly16, 16, -16, 16, -16, -16}, {&kOnly32, 32, 32, 32, 32, 32},
                        {&k24in32, 24, 24, 24, 24, -24}, {&k16and24, 24, 24, 16, 24, -24}, {&k16and32, 32, 32, 16, 32, 32},
                        {&kAll, 32, 32, 16, 24, 32}};
    int runs = 0, refused = 0;
    for (const bool uac2 : {true, false})
        for (const Row& row : rows) {
            FakeModel m = *row.dac;
            m.uac2 = uac2;
            std::string line;
            for (const Song& s : songs) {
                const bool isLossy = &s < &songs[4];
                const int cell = isLossy ? row.lossy : s.bits == 16 ? row.flac16 : s.bits == 24 ? row.flac24 : !strcmp(s.name, "WAV 32") ? row.wav32 : row.wavFloat;
                const std::string what = std::string(uac2 ? "UAC2 " : "UAC1 ") + m.name + ", " + s.name;
                for (const bool reduce : {false, true}) {
                    const CableRun r = playToDac(m, {s.path}, {.reduce = reduce});
                    ++runs;
                    bool ok;
                    if (cell < 0 && !reduce) {
                        ++refused;
                        ok = has(r.error, "\"reason\":\"bits\"") && statNum(r.error, "needBits") == (s.bits == 32 && strcmp(s.name, "WAV 32") ? 24 : s.bits) &&
                             statNum(r.error, "hereBits") == -cell && statNum(r.error, "rate") == rate;
                    } else {
                        const int bits = std::abs(cell);
                        const bool fewer = bits < s.bits;
                        const CableError e = cableError(r.samples, s.ref, bits);
                        const std::string& sig = r.signals.empty() ? r.error : r.signals[0];
                        ok = r.error.empty() && r.bits == bits && r.rate == (uint32_t)rate && (fewer ? dithered(e) : e.same) &&
                             statNum(sig, "sentBits") == bits && has(sig, "\"conversion\":\"none\"") &&
                             has(sig, fewer ? "\"processing\":[\"bits\"]" : "\"processing\":[]");
                        for (int32_t x : r.tail) ok &= x == 0;
                        if (!ok) fprintf(stderr, "error máx %.3f, medio %.3f, RMS %.3f LSB\n", e.worst, e.mean, e.rms);
                    }
                    if (!ok) { fprintf(stderr, "%s, ajuste %d: %d bits a %u Hz (tocaban %d). %s %s\n", what.c_str(), reduce, r.bits, r.rate, cell,
                                       r.error.c_str(), r.signals.empty() ? "" : r.signals[0].c_str()); failures++; }
                }
                if (uac2) line += std::string(line.empty() ? "" : " · ") + s.name + " " + (cell < 0 ? "no (" + std::to_string(-cell) + ")" : std::to_string(cell));
            }
            if (uac2) printf("  DAC %-14s → %s\n", m.name, line.c_str());
        }
    printf("  Formato USB: %d reproducciones completas, bytes del cable revisados; %d rechazadas con su motivo\n", runs, refused);
}

// Un DAC que ofrece otras frecuencias según los bits, y todo lo que se convierte.
static void testUsbRateAndDepthTogether() {
    auto cable = [&](const FakeModel& m, const std::string& path, const CableWay& way, int bits, uint32_t rate, const char* processing, const char* what) {
        const CableRun r = playToDac(m, {path}, way);
        const std::string sig = r.signals.empty() ? "" : r.signals[0];
        if (!(r.error.empty() && r.bits == bits && r.rate == rate && statNum(sig, "sentRate") == rate && statNum(sig, "sentBits") == bits &&
              has(sig, (std::string("\"processing\":[") + processing + "]").c_str()))) {
            fprintf(stderr, "%s en \"%s\": %d bits a %u Hz (tocaban %d a %u). %s%s\n", what, m.name, r.bits, r.rate, bits, rate, r.error.c_str(), sig.c_str());
            failures++;
        }
        return r;
    };
    const auto r16 = refSignal(12000, 2, 16, 96000), r24 = refSignal(12000, 2, 24, 96000);
    const std::string hi16 = makeFlac("ur_16", r16, 96000, 16), hi24 = makeFlac("ur_24", r24, 96000, 24);
    const std::string wav = tmpDir + "/ur.wav", ogg = tmpDir + "/ur.ogg";
    writeFile(wav, makeWav(refSignal(48000, 2, 16, 96000), 2, 96000, 16));
    CHECK(ffmpegConvert(wav, ogg, "-c:a libvorbis -q:a 6"));
    for (const bool uac2 : {true, false}) {
        FakeModel m = kByDepth;
        m.uac2 = uac2;
        // 96 kHz solo existe a 16 bits: el de 16 sale igual; el de 24 no se reduce sin permiso, y el rechazo lo cuenta todo.
        CHECK(cableError(cable(m, hi16, {}, 16, 96000, "", "FLAC 16/96").samples, scaled(r16, 16), 16).same);
        const CableRun no = playToDac(m, {hi24});
        CHECK(has(no.error, "\"reason\":\"bits\",\"rate\":96000,\"needBits\":24,\"hereBits\":16,\"offers\":[{\"bits\":16,\"maxRate\":96000},{\"bits\":24,\"maxRate\":48000}]"));
        CHECK(dithered(cableError(cable(m, hi24, {.reduce = true}, 16, 96000, "\"bits\"", "FLAC 24/96 con permiso").samples, scaled(r24, 24), 16)));
        // Con pérdida: a su frecuencia, con lo que haya. No se remuestrea por ganar bits.
        CHECK(dithered(cableError(cable(m, ogg, {}, 16, 96000, "\"bits\"", "Vorbis 96").samples, floatsOf(ogg), 16)));
    }
    // Lo que se remuestrea va a una frecuencia con 24 bits si hay alguna, y también se cuantiza con dither.
    const FakeModel split{"48 a 24, 96 a 16", {{16, 2, {48000, 96000}}, {24, 3, {48000}}}}, plain16{"48 a 16", {{16, 2, {48000}}}};
    const std::string tone = makeFlac("ur_tone", sine(22050, 44100, 1000, 0.3, 24), 44100, 24), tone88 = makeFlac("ur_88", sine(44100, 88200, 1000, 0.3, 16), 88200, 16);
    for (const FakeModel* m : {&split, &plain16}) {
        const int bits = m == &split ? 24 : 16;
        for (const std::string& path : {tone, tone88}) {
            const CableRun r = cable(*m, path, {}, bits, 48000, "\"conversion\",\"bits\"", "Remuestreado");
            const size_t n = r.samples.size() / 2;
            const Tone t = n > 9600 ? fitTone(r.samples, 0, 2400, n - 2400, 1000, 48000) : Tone{};
            // Ruido de un TPDF: 0,5 LSB RMS. Con 0,3 de pico, 104,5 dB a 16 bits sobre el original de 24 (el FLAC de 16 trae el suyo).
            const double noise = 20 * log10(0.3 / sqrt(2)) + 20 * log10(std::ldexp(1.0, bits - 1) * 2);
            CHECK(fabs(t.amp - 0.3) < 1e-4);
            if (path == tone) CHECK(fabs(t.snrDb - noise) < (bits == 16 ? 0.5 : 2));
        }
    }
    // DSD → PCM: antes un DAC de 16 bits se quedaba sin sonido.
    {
        const int fd = makeDsf(4096 * 40);
        std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END));
        CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
        close(fd);
        const std::string dsf = tmpDir + "/ur.dsf";
        writeFile(dsf, raw);
        cable(kOnly24, dsf, {.dsdToPcm = true}, 24, 96000, "\"conversion\",\"bits\"", "DSD a PCM");
        cable(kOnly16, dsf, {.dsdToPcm = true}, 16, 96000, "\"conversion\",\"bits\"", "DSD a PCM");
        cable(kOnly32, dsf, {.dsdToPcm = true}, 32, 96000, "\"conversion\"", "DSD a PCM");
        cable(kByDepth, dsf, {.dsdToPcm = true}, 24, 48000, "\"conversion\",\"bits\"", "DSD a PCM");
    }
    // Un alt que anuncia una frecuencia que no cabe en sus paquetes no la ofrece de verdad (con un reloj común, UAC2 las anuncia todas).
    // A 96 kHz son 12 cuadros por paquete, y con feedback hace falta uno de margen. Sin él (adaptativo) caben justos (D-297).
    FakeModel narrow{"32 bits con paquetes chicos", {{32, 4, kUsual, false, 100}, {24, 3, kUsual, false, 100}}};
    cable(narrow, ogg, {}, 32, 96000, "", "Vorbis 96, paquete justo");
    narrow.feedback = true;
    cable(narrow, ogg, {}, 24, 96000, "\"bits\"", "Vorbis 96");
    CHECK(cableError(cable(narrow, makeFlac("ur_48", r16, 48000, 16), {}, 24, 48000, "", "FLAC 16/48").samples, scaled(r16, 16), 24).same);
    // Dos alts con los mismos bits y solo uno con lugar en sus paquetes: se abre ese, aunque su muestra ocupe más.
    const FakeModel twins{"24 bits dos veces", {{24, 3, kUsual, false, 60}, {24, 4, kUsual}}};
    const CableRun wide = cable(twins, hi24, {}, 24, 96000, "", "FLAC 24/96");
    CHECK(wide.subslot == 4 && cableError(wide.samples, scaled(r24, 24), 24).same);
    // Muestras de 2 bytes que dicen tener 24 bits: son 16, y los otros 8 no se pierden en silencio.
    const FakeModel liar{"24 bits en 2 bytes", {{24, 2, kUsual}}};
    CHECK(has(playToDac(liar, {hi24}).error, "\"hereBits\":16"));
    // Sin salida estéreo PCM.
    const FakeModel mono{"mono", {{16, 2, kUsual, false, 0, 1}}};
    CHECK(has(playToDac(mono, {hi16}).error, "\"reason\":\"noPcm\""));
    // UAC1 con frecuencias raras: antes sonaba solo lo que ya venía así, y sigue sonando.
    const FakeModel odd{"UAC1 a 32 kHz", {{16, 2, {32000}}}, false};
    cable(odd, makeFlac("ur_32", refSignal(9000, 2, 16, 32000), 32000, 16), {}, 16, 32000, "", "FLAC 16/32");
    printf("  Frecuencia y bits juntos: 96 kHz solo a 16 bits, conversiones a la mejor salida, paquetes que no alcanzan y descriptores raros\n");
}

// El dither no trunca: un tono de un cuarto de LSB de 16 bits, que redondeado sin más desaparece, sigue ahí y sin armónicos.
static void testUsbDitherSpectrum() {
    const int rate = 48000;
    const double lsb = 1 / 32768.0, amp = 0.25 * lsb;
    std::vector<int32_t> quiet;
    for (int i = 0; i < 10 * rate; ++i) { const int32_t x = (int32_t)lrint(amp * 8388608 * sin(2 * M_PI * 1000 * i / rate)); quiet.push_back(x); quiet.push_back(x); }
    const CableRun r = playToDac(kOnly16, {makeFlac("ud_quiet", quiet, rate, 24)}, {.reduce = true});
    CHECK(r.samples.size() == quiet.size());
    if (r.samples.size() != quiet.size()) return;
    const size_t n = quiet.size() / 2;
    const double first = fitTone(r.samples, 0, 0, n, 1000, rate).amp / lsb;
    double worst = 0;
    for (int k = 2; k <= 9; ++k) worst = std::max(worst, fitTone(r.samples, 0, 0, n, 1000 * k, rate).amp / lsb);
    // Los dos canales llevan dither propio: su diferencia es ruido y no cero.
    size_t differ = 0;
    for (size_t i = 0; i < n; ++i) differ += r.samples[2 * i] != r.samples[2 * i + 1];
    CHECK(fabs(first - 0.25) < 0.01 && worst < 0.01 && differ > n / 4);
    printf("  Dither a 16 bits: un tono de 0,25 LSB sale de %.3f LSB; el armónico más fuerte, %.4f\n", first, worst);
}

// DoP y DSD nativo no pasan por nada de esto: los mismos bytes con cualquier ajuste, y si el formato no sirve, no se abre.
static void testUsbDsdUntouched() {
    const size_t bytes = 4096 * 20;
    std::vector<uint8_t> raw;
    {
        const int fd = makeDsf(bytes);
        raw.resize((size_t)lseek(fd, 0, SEEK_END));
        CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
        close(fd);
    }
    const std::string dsf = tmpDir + "/uu.dsf";
    writeFile(dsf, raw);
    const std::vector<uint32_t> hi = {44100, 88200, 176400};
    const FakeModel d24{"24 bits", {{16, 2, hi}, {24, 3, hi}}}, d2432{"24 en 4 bytes", {{24, 4, hi}}}, d32{"32 bits", {{32, 4, hi}}},
        native{"con DSD nativo", {{16, 2, hi}, {24, 3, hi}, {32, 4, hi}, {32, 4, {88200}, true}}}, d16{"solo 16", {{16, 2, hi}}};
    auto intact = [&](const CableRun& r, bool dop) {
        size_t bad = r.samples.size() == (dop ? bytes : bytes / 2) ? 0 : 1;
        for (size_t f = 0; !bad && f < r.samples.size() / 2; ++f)
            for (int c = 0; c < 2; ++c) {
                const uint32_t v = (uint32_t)r.samples[2 * f + c];
                bad += dop ? v != ((uint32_t)(f % 2 ? 0xFA : 0x05) << 24 | dsdByte(c, 2 * f) << 16 | dsdByte(c, 2 * f + 1) << 8)
                           : v != (uint32_t)(dsdByte(c, 4 * f) | dsdByte(c, 4 * f + 1) << 8 | dsdByte(c, 4 * f + 2) << 16 | (uint32_t)dsdByte(c, 4 * f + 3) << 24);
            }
        // Después de la música, el silencio de cada formato, con los marcadores en su turno.
        for (size_t i = 0; !bad && i < r.tail.size(); ++i)
            bad += (uint32_t)r.tail[i] != (dop ? (((r.samples.size() + i) / 2 % 2 ? 0xFAu : 0x05u) << 24 | 0x696900u) : 0x69696969u);
        return bad == 0 && r.signals.size() == 1 && has(r.signals[0], "\"processing\":[]");
    };
    int runs = 0;
    for (const bool reduce : {false, true})
        for (const double volume : {1.0, 0.25})
            for (const FakeModel* m : {&d24, &d2432, &d32, &native}) {
                const CableRun r = playToDac(*m, {dsf}, {.reduce = reduce, .volume = volume, .eq = volume < 1});
                if (!(r.error.empty() && r.rate == 176400 && r.bits == (m == &d32 ? 32 : 24) && r.subslot == (m == &d24 || m == &native ? 3 : 4) && intact(r, true)))
                    { fprintf(stderr, "DoP en \"%s\" (ajuste %d, volumen %.2f): %d bits. %s\n", m->name, reduce, volume, r.bits, r.error.c_str()); failures++; }
                ++runs;
            }
    for (const bool reduce : {false, true}) {
        const CableRun r = playToDac(native, {dsf}, {.reduce = reduce, .mode = DsdMode::NativeMsbFirst, .volume = 0.25, .eq = true});
        CHECK(r.error.empty() && r.rate == 88200 && r.subslot == 4 && intact(r, false));
        // Un DAC sin sitio para DoP o sin DSD nativo: error, y ni un byte (playToDac lo comprueba).
        CHECK(!playToDac(d16, {dsf}, {.reduce = reduce}).error.empty());
        CHECK(!playToDac(d24, {dsf}, {.reduce = reduce, .mode = DsdMode::NativeMsbFirst}).error.empty());
    }
    // Con el alt forzado a mano: el que sirve suena igual, y el que cortaría los marcadores o las palabras no se abre.
    const CableRun by32 = playToDac(native, {dsf}, {.alt = 3});
    CHECK(by32.error.empty() && by32.bits == 32 && intact(by32, true));
    CHECK(has(playToDac(native, {dsf}, {.alt = 1}).error, "DoP necesita 3 o 4"));
    CHECK(has(playToDac(native, {dsf}, {.mode = DsdMode::NativeMsbFirst, .alt = 2}).error, "DSD nativo necesita 4"));
    CHECK(playToDac(native, {dsf}, {.mode = DsdMode::NativeMsbFirst, .alt = 3}).error.empty());   // un DAC que no anuncia RAW_DATA
    printf("  DoP y DSD nativo: marcadores, orden y silencio intactos en %d casos con volumen, ecualizador y el ajuste; un alt que no sirve no se abre\n", runs + 2);
}

// Un alt forzado a mano: el cable lleva lo de ese alt, y lo que no cabe se reduce con dither y se dice.
static void testUsbForcedAlt() {
    const auto r24 = refSignal(12000, 2, 24, 48000);
    const std::string flac = makeFlac("ua_24", r24, 48000, 24);
    const auto ref = scaled(r24, 24);
    const CableRun as32 = playToDac(kAll, {flac}, {.alt = 1}), as16 = playToDac(kAll, {flac}, {.alt = 4});
    CHECK(as32.error.empty() && as32.bits == 32 && cableError(as32.samples, ref, 32).same && statNum(as32.signals.front(), "sentBits") == 32);
    CHECK(as16.error.empty() && as16.bits == 16 && dithered(cableError(as16.samples, ref, 16)) && has(as16.signals.front(), "\"processing\":[\"bits\"]"));
    CHECK(!playToDac(kAll, {flac}, {.alt = 9}).error.empty());
    // Un alt que no declara sus bits no se elige solo; a mano, cuentan los que caben en su muestra.
    const FakeModel shy{"sin declarar", {{0, 3, kUsual}}};
    CHECK(has(playToDac(shy, {flac}).error, "noPcm"));
    CHECK(cableError(playToDac(shy, {flac}, {.alt = 1}).samples, ref, 24).same);
    printf("  Alt forzado a mano: 24 → 32 sin tocar, 24 → 16 con dither y dicho\n");
}

// Cadenas: qué se une sin reabrir, y con qué bytes sale cada canción.
static void testUsbChains() {
    const int rate = 48000;
    const size_t frames = 9000;
    struct Song { std::string path; int bits; std::vector<double> ref; };   // ref vacío: se remuestrea
    std::map<std::string, Song> songs;
    const auto a16 = refSignal(frames, 2, 16, rate), a24 = refSignal(frames, 2, 24, rate);
    songs["16"] = {makeFlac("uc_16", a16, rate, 16), 16, scaled(a16, 16)};
    songs["24"] = {makeFlac("uc_24", a24, rate, 24), 24, scaled(a24, 24)};
    auto w32 = a24;
    for (auto& x : w32) x = (int32_t)((uint32_t)x << 8 | 0x5A);
    writeFile(tmpDir + "/uc_32.wav", makeWav(w32, 2, rate, 32));
    songs["32"] = {tmpDir + "/uc_32.wav", 32, scaled(w32, 32)};
    std::vector<float> fl;
    for (int32_t x : a24) fl.push_back((float)(x / 8388608.0 * 0.7));
    writeFile(tmpDir + "/uc_f.wav", makeFloatWav(fl, 2, rate));
    songs["float"] = {tmpDir + "/uc_f.wav", 32, floatsOf(tmpDir + "/uc_f.wav")};
    writeFile(tmpDir + "/uc_src.wav", makeWav(refSignal(rate / 4, 2, 16, rate), 2, rate, 16));
    CHECK(ffmpegConvert(tmpDir + "/uc_src.wav", tmpDir + "/uc.mp3", "-c:a libmp3lame -b:a 192k"));
    songs["mp3"] = {tmpDir + "/uc.mp3", 32, floatsOf(tmpDir + "/uc.mp3")};
    songs["44"] = {makeFlac("uc_44", refSignal(frames, 2, 16, 44100), 44100, 16), 16, {}};

    const FakeModel all48{"16, 24 y 32 a 48", {{16, 2, {48000}}, {24, 3, {48000}}, {32, 4, {48000}}}}, only48{"24 a 48", {{24, 3, {48000}}}},
        small48{"16 a 48", {{16, 2, {48000}}}};
    // joins: 's' entra sin reabrir, 'n' no. Los bits del cable son los de la primera.
    struct Chain { const FakeModel* dac; bool reduce; std::vector<const char*> songs; int bits; const char* joins; };
    const Chain chains[] = {
        {&all48, false, {"24", "mp3", "24", "16", "mp3"}, 24, "ssss"},      // el MP3 cabe en el cable de 24; los FLAC, intactos
        {&all48, false, {"mp3", "24", "mp3", "16", "32"}, 32, "ssss"},
        {&all48, false, {"44", "mp3", "44", "24", "mp3"}, 24, "ssss"},      // remuestreada y MP3, en los dos sentidos
        {&all48, false, {"mp3", "44", "mp3"}, 32, "ss"},
        {&all48, false, {"16", "mp3"}, 16, "n"}, {&all48, false, {"16", "24"}, 16, "n"}, {&all48, false, {"16", "44"}, 16, "n"},
        {&all48, false, {"24", "32"}, 24, "n"}, {&all48, false, {"24", "float"}, 24, "n"},   // sin pérdida y el DAC ofrece más: se reabre
        {&all48, true, {"16", "24"}, 16, "n"}, {&all48, true, {"24", "32"}, 24, "n"},         // el permiso no es para ahorrarse reabrir
        {&only48, false, {"16", "24", "mp3", "float", "44", "16"}, 24, "sssss"},              // en 24 bits cabe todo, sin reabrir de más
        {&only48, false, {"24", "32"}, 24, "n"}, {&only48, true, {"24", "32", "16"}, 24, "ss"},
        {&small48, false, {"16", "mp3", "44", "16"}, 16, "sss"},
        {&small48, false, {"16", "24"}, 16, "n"}, {&small48, false, {"mp3", "float"}, 16, "n"},   // ni encadenadas se reducen a escondidas
        {&small48, true, {"16", "24", "16", "32", "float", "mp3"}, 16, "sssss"},
    };
    int joined = 0;
    for (const Chain& c : chains) {
        std::string what = c.dac->name;
        std::vector<std::string> paths;
        for (const char* s : c.songs) { paths.push_back(songs[s].path); what += std::string(" › ") + s; }
        const CableRun r = playToDac(*c.dac, paths, {.reduce = c.reduce});
        std::string joins;
        for (const bool j : r.chained) joins += j ? 's' : 'n';
        size_t at = 0;
        bool ok = r.error.empty() && r.bits == c.bits && r.rate == (uint32_t)rate && joins == c.joins;
        for (size_t i = 0; ok && i <= r.chained.size() && (i == 0 || r.chained[i - 1]); ++i) {
            const Song& s = songs[c.songs[i]];
            const bool converted = s.ref.empty(), fewer = converted ? c.bits < 32 : s.bits > c.bits;
            const size_t n = converted ? (size_t)llround(frames * 48000.0 / 44100) * 2 : s.ref.size();
            ok = r.samples.size() >= at + n;
            if (!ok) break;
            const CableError e = converted ? CableError{} : cableError({r.samples.begin() + at, r.samples.begin() + at + n}, s.ref, c.bits);
            ok = (converted || (fewer ? dithered(e) : e.same)) && has(r.signals[i], "\"bits\"") == fewer && statNum(r.signals[i], "sentBits") == c.bits;
            if (!ok) fprintf(stderr, "La %zu: máx %.3f, media %.3f, RMS %.3f LSB; %s\n", i + 1, e.worst, e.mean, e.rms, r.signals[i].c_str());
            at += n;
            joined += i > 0;
        }
        ok = ok && at == r.samples.size();   // ni una muestra de más entre canciones
        if (!ok) { fprintf(stderr, "Cadena \"%s\", ajuste %d: %d bits, \"%s\" (tocaba \"%s\"), %zu muestras. %s\n", what.c_str(), c.reduce, r.bits, joins.c_str(), c.joins, r.samples.size(), r.error.c_str()); failures++; }
    }
    // Por Android no cambia lo que sale, pero un MP3 también se une a una remuestreada; tras una de 16 bits (se abre a 16) sigue sin caber.
    const OutputCaps android{{48000}, false};
    for (const auto& [first, fits] : std::vector<std::pair<const char*, bool>>{{"44", true}, {"24", true}, {"16", false}}) {
        Engine e;
        const int fd = open(songs[first].path.c_str(), O_RDONLY);
        e.openFile(fd, 0);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, android, err));
        const std::string next = e.setNext(decoderFor(songs["mp3"].path), 1);
        CHECK(has(next, "\"gapless\":true") == fits);
        // Sin pérdida en float: sola se abriría a 32, así que se reabre. Da igual si el MP3 ya se empezó a leer.
        CHECK(has(e.setNext(decoderFor(songs["float"].path), 2), "\"gapless\":false"));
    }
    // Saltar a mano a otra canción sigue la misma regla.
    {
        Engine e;
        const int fd = open(songs["16"].path.c_str(), O_RDONLY);
        e.openFile(fd, 0);
        close(fd);
        std::string err;
        OutputCaps caps;
        caps.dac = true;
        caps.formats = {{48000, 16}, {48000, 24}};
        CHECK(e.prepare(DsdMode::DoP, caps, err));
        for (const char* s : {"mp3", "24"}) { auto d = decoderFor(songs[s].path); CHECK(!e.jump(d, 1)); }
        auto d = decoderFor(songs["16"].path);
        CHECK(e.jump(d, 1));
    }
    printf("  Cadenas: %zu colas mezcladas, %d canciones unidas sin una muestra de más ni de menos y con sus bytes correctos\n", std::size(chains), joined);
}

// Con volumen o ecualizador, una canción a la que le faltan bits se redondea una sola vez, y sin ellos la siguiente vuelve a salir intacta.
static void testUsbReducedWithVolume() {
    const auto r24 = refSignal(24000, 2, 24, 48000);
    const std::string flac = makeFlac("uv_24", r24, 48000, 24);
    const CableRun r = playToDac(kOnly16, {flac}, {.reduce = true, .volume = 0.5});
    CHECK(r.bits == 16 && dithered(cableError(r.samples, scaled(r24, 24), 16, 0.5)));
    CHECK(r.signals.size() == 1 && has(r.signals[0], "\"processing\":[\"bits\",\"volume\"]"));
    CHECK(statNum(r.stats, "clips") == 0);
    printf("  Con volumen 0,5, 24 → 16 bits: un solo redondeo con dither\n");
}

// D-341: si Nimbeat va a procesar, el DAC se abre con 24 bits o más donde los ofrece. Lo que no se toca sale igual; lo demás se
// redondea a 24, y sin el aviso (o en un DAC de 16) no cambia nada.
static void testUsbProcessed() {
    const int rate = 48000;
    const auto r16 = refSignal(12000, 2, 16, rate), r24 = refSignal(12000, 2, 24, rate);
    const std::string s16 = makeFlac("up_16", r16, rate, 16), s24 = makeFlac("up_24", r24, rate, 24);
    const auto ref16 = scaled(r16, 16), ref24 = scaled(r24, 24);
    struct Row { const FakeModel* dac; int plain, wide; };   // los bits que se abren para la de 16, sin aviso y con él
    int runs = 0;
    for (const bool uac2 : {true, false})
        for (const Row& row : {Row{&kAll, 16, 24}, {&k16and24, 16, 24}, {&k16and32, 16, 32}, {&kOnly16, 16, 16}, {&kOnly24, 24, 24}, {&kOnly32, 32, 32}}) {
            FakeModel m = *row.dac;
            m.uac2 = uac2;
            for (const double volume : {1.0, 0.0625, 0.5}) {
                const CableRun plain = playToDac(m, {s16}, {.volume = volume}), wide = playToDac(m, {s16}, {.volume = volume, .processed = true});
                ++runs;
                bool ok = plain.error.empty() && wide.error.empty() && plain.bits == row.plain && wide.bits == row.wide &&
                          statNum(wide.signals.at(0), "sentBits") == row.wide && !has(wide.signals.at(0), "\"bits\"");
                if (volume == 1) ok &= plain.samples == wide.samples && cableError(wide.samples, ref16, row.wide).same && has(wide.signals.at(0), "\"processing\":[]");
                else ok &= dithered(cableError(wide.samples, ref16, std::min(row.wide, 24), volume)) && dithered(cableError(plain.samples, ref16, std::min(row.plain, 24), volume));
                if (!ok) { fprintf(stderr, "%s, volumen %.4f: %d y %d bits (tocaban %d y %d). %s%s\n", m.name, volume, plain.bits, wide.bits, row.plain, row.wide,
                                   plain.error.c_str(), wide.error.c_str()); failures++; }
            }
            // La de 24 se abre como siempre: con lo justo.
            const CableRun a = playToDac(m, {s24}, {.reduce = true, .volume = 0.5}), b = playToDac(m, {s24}, {.reduce = true, .volume = 0.5, .processed = true});
            CHECK(a.bits == b.bits && dithered(cableError(b.samples, ref24, std::min(b.bits, 24), 0.5)));
            CHECK(playToDac(m, {s24}, {.processed = true}).error == playToDac(m, {s24}).error);   // el aviso no es un permiso para quitar bits
        }
    // Donde a esa frecuencia no hay 24, los de siempre: no se cambia de frecuencia por ganar bits.
    const CableRun hi = playToDac(kByDepth, {makeFlac("up_96", r16, 96000, 16)}, {.volume = 0.5, .processed = true});
    CHECK(hi.error.empty() && hi.bits == 16 && hi.rate == 96000 && dithered(cableError(hi.samples, ref16, 16, 0.5)));
    // 16 y 24 se encadenan sin reabrir, y cada una sale intacta al 100 %. Sin el aviso se sigue reabriendo.
    for (const FakeModel* m : {&k16and24, &kAll, &k16and32}) {
        const CableRun r = playToDac(*m, {s16, s24, s16}, {.processed = true});
        std::vector<double> all = ref16;
        all.insert(all.end(), ref24.begin(), ref24.end());
        all.insert(all.end(), ref16.begin(), ref16.end());
        CHECK(r.chained == std::vector<bool>({true, true}) && cableError(r.samples, all, r.bits).same);
        CHECK(playToDac(*m, {s16, s24}).chained == std::vector<bool>({false}));
    }
    CHECK(playToDac(kOnly16, {s16, s24}, {.processed = true}).chained == std::vector<bool>({false}));
    // DoP y DSD nativo: los mismos bytes, con el aviso y sin él.
    const int fd = makeDsf(4096 * 20);
    std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END));
    CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
    close(fd);
    const std::string dsf = tmpDir + "/up.dsf";
    writeFile(dsf, raw);
    const FakeModel dsd{"con DSD nativo", {{16, 2, {176400}}, {24, 3, {176400}}, {32, 4, {176400}}, {32, 4, {88200}, true}}};
    for (const DsdMode mode : {DsdMode::DoP, DsdMode::NativeMsbFirst}) {
        const CableRun a = playToDac(dsd, {dsf}, {.mode = mode}), b = playToDac(dsd, {dsf}, {.mode = mode, .processed = true});
        CHECK(a.error.empty() && b.error.empty() && a.bits == b.bits && a.subslot == b.subslot && a.samples == b.samples && !a.samples.empty());
    }
    printf("  Con volumen o ecualizador, 16 bits en un cable de 24 o más: %d formatos revisados, intactos al 100 %% y con dither a 24\n", runs);
}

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

// Hace [f] y dice cuánto tardó, en ms. Los topes son holgados, para una máquina cargada: sin D-293 son 5 s o no termina nunca. Si no vuelve, suelta el REAPURB del kernel simulado para poder seguir.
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
        timed("Detener tras desconectar", 2000, [&] { for (int i = 0; i < 3; ++i) b.usb->stop(); });
    }
    // Se desconecta con todo entregado y sin nada por entregar: se nota al recoger.
    for (const bool old : {false, true}) {
        UsbBench b(song);
        fakeUsb.old = old;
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
    for (const int quiet : {3, 8}) {   // esperas de 20 ms sin que vuelva nada: con 2 ya se sabe que calló
        UsbBench b(song);
        fakeUsb.silentAt = 100;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.idle >= quiet; }));
        CHECK(b.running());
        const int changes = fakeUsb.changes, controls = fakeUsb.controls;
        slowest = std::max(slowest, timed("Detener un DAC que no responde", 2000, [&] { b.usb->stop(); b.usb->stop(); }));
        CHECK(fakeUsb.changes == changes && fakeUsb.controls == controls);   // ni una orden más
    }
    // Todavía no se sabe que calló, o recibe la música y lo que dejó de contestar son las órdenes: se le pregunta antes de pedirle el
    // reposo, y si no contesta en 1 s no se le pide, que serían 5.
    double asking = 0;
    for (const bool deaf : {false, true}) {
        UsbBench b(song);
        if (!deaf) fakeUsb.silentAt = 100;
        CHECK(b.start());
        CHECK(until([&] { return deaf ? fakeUsb.submits > 100 : fakeUsb.state == FakeUsb::Silent; }));
        fakeUsb.deaf = deaf;
        const int changes = fakeUsb.changes;
        asking = std::max(asking, timed("Detener un DAC que no contesta órdenes", 3500, [&] { b.usb->stop(); b.usb->stop(); }));
        CHECK(fakeUsb.changes == changes);
    }
    // A uno sano se lo deja en reposo siempre: aunque tarde en cada orden, y aunque la pregunta la conteste con un error.
    for (const bool stalls : {false, true}) {
        UsbBench b(song);
        CHECK(b.start());
        fakeUsb.slowMs = 700;
        fakeUsb.stalls = stalls;
        const int rests = fakeUsb.rests;
        b.usb->stop();
        CHECK(fakeUsb.rests == rests + 1 && fakeUsb.alt == 0);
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
        timed("Detener después", 2000, [&] { b.usb->stop(); });
    }
    // El kernel se queda con las transferencias aun canceladas: su memoria sigue viva, y si aparecen en la reproducción siguiente no estorban.
    {
        UsbBench b(song);
        fakeUsb.silentAt = 100;
        fakeUsb.keeps = true;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.state == FakeUsb::Silent; }));
        slowest = std::max(slowest, timed("Detener sin que vuelvan", 2000, [&] { b.usb->stop(); }));
        CHECK(fakeUsb.kept.size() == 8);
        b.load(song);
        fakeUsb.revive();
        fakeUsb.sent.clear();
        CHECK(b.start());
        CHECK(until([&] { return !b.running(); }));
        CHECK(fakeUsb.sent.size() >= 48000 * 4 * 4 && !has(b.stats(), "\"error\""));
        CHECK(fakeUsb.most == 8);   // las viejas no entran en la rueda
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
        fakeUsb.slowMs = 1000;
        bool ok = true;
        std::thread t([&] { ok = b.start(); });
        std::this_thread::sleep_for(std::chrono::milliseconds(100));
        b.e.hurryUp();   // lo que hace nativeStop antes de pedir el candado
        slowest = std::max(slowest, timed("Detener durante el arranque", 2000, [&] { t.join(); }));
        CHECK(!ok && !b.error.empty());
        b.usb->stop();
    }
    printf("  Salida USB que falla: desconectado, mudo o arrancando, se detiene en %.0f ms como mucho (%.0f si hay que preguntarle) y dice por qué; la memoria en curso no se libera\n", slowest, asking);
}

// Un tropiezo pasajero no corta la música (D-293), y uno definitivo termina enseguida.
static void testUsbStumbles() {
    const int rate = 48000;
    const auto ref = refSignal(rate * 2, 2, 16, rate);
    const std::string song = makeFlac("us_16", ref, rate, 16);
    const std::string dsf = tmpDir + "/us.dsf";
    const size_t bytes = 4096 * 60;
    {
        const int fd = makeDsf(bytes);
        std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END));
        CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
        close(fd);
        writeFile(dsf, raw);
    }
    FakeModel own = kOnly16;
    own.name = "con feedback";
    own.feedback = true;
    const int total = rate * 2 / 96;   // transferencias de la canción
    struct Case { const char* what; int at, times, with; };
    for (const FakeModel& m : {kOnly16, own})
        for (const Case& c : {Case{"la primera", 0, 1, ENOMEM}, Case{"una vez", 100, 1, EAGAIN}, Case{"varias seguidas", 100, 40, ENOMEM},
                              Case{"las últimas", total - 1, 20, EHOSTUNREACH}, Case{"nunca", -1, 0, 0}}) {
            UsbBench b(song, m);
            fakeUsb.failAt = c.at; fakeUsb.failTimes = c.times; fakeUsb.failWith = c.with;
            fakeUsb.badStatus = 7;   // y de paso, una de cada siete vuelve con error
            fakeUsb.noFeedback = 2;
            fakeUsb.feedback = [n = 0]() mutable { ++n; return n % 3 == 0 ? 0u : n % 3 == 1 ? 0xFFFFFFFFu : 6u << 16; };   // y a veces pide cualquier cosa
            CHECK(b.start());
            CHECK(until([&] { return !b.running(); }));
            const std::string st = b.stats();
            size_t bad = fakeUsb.sent.size() < ref.size() * 2;
            for (size_t i = 0; !bad && i < fakeUsb.sent.size() / 2; ++i) bad += (int16_t)(fakeUsb.sent[2 * i] | fakeUsb.sent[2 * i + 1] << 8) != (i < ref.size() ? ref[i] : 0);
            const bool ok = !has(st, "\"error\"") && has(st, "\"finished\":true") && !bad && statNum(st, "urbRetries") == (c.times > 0) && statNum(st, "urbErrors") > 50 &&
                            (statNum(st, "feedbackPackets") > 0) == m.feedback;
            if (!ok) { fprintf(stderr, "%s, un envío rechazado %s: %zu bytes. %s\n", m.name, c.what, fakeUsb.sent.size(), st.c_str()); failures++; }
        }
    // Pide un rato más de lo que cabe en sus paquetes: se le da lo que cabe, y después no se le debe nada.
    {
        FakeModel tight = own;
        tight.interval = 4;                 // 48 cuadros por paquete, y caben 49
        tight.alts[0].packet = 49 * 4;
        UsbBench b(song, tight);
        int transfers = 0, most = 0, after = 0;
        fakeUsb.keepBytes = false;
        fakeUsb.feedback = [&] { return (transfers < 200 ? 50u : 48u) << 13; };   // por microframe
        fakeUsb.consumed = [&](int n) { ++transfers; if (transfers < 200) most = std::max(most, n); else if (transfers > 240) after = std::max(after, n); };
        CHECK(b.start());
        CHECK(until([&] { return !b.running(); }));
        CHECK(most == 98 && after == 96 && has(b.stats(), "\"finished\":true"));
    }
    // En DoP los marcadores siguen alternados y no falta ni se repite un cuadro.
    {
        const FakeModel d24{"24 bits", {{24, 3, {176400}}}};
        UsbBench b(dsf, d24);
        fakeUsb.failAt = 200; fakeUsb.failTimes = 30; fakeUsb.failWith = ENOMEM;
        CHECK(b.start());
        CHECK(until([&] { return !b.running(); }));
        size_t bad = fakeUsb.sent.size() < bytes * 3;
        for (size_t i = 0; !bad && i < fakeUsb.sent.size() / 3; ++i) {
            const uint8_t* p = &fakeUsb.sent[3 * i];
            const size_t f = i / 2, c = i % 2;
            bad += p[2] != (f % 2 ? 0xFA : 0x05) || p[1] != (2 * f < bytes ? dsdByte((int)c, 2 * f) : 0x69) || p[0] != (2 * f < bytes ? dsdByte((int)c, 2 * f + 1) : 0x69);
        }
        CHECK(!bad && !has(b.stats(), "\"error\""));
    }
    // Lo que no se arregla: se rinde al cabo de un rato, con pocas llamadas. Sin DAC, en el acto.
    for (const auto& [with, least, most] : {std::tuple{ENOMEM, 0.9, 10.0}, std::tuple{ENODEV, 0.0, 5.0}, std::tuple{ESHUTDOWN, 0.0, 5.0}}) {
        UsbBench b(song);
        fakeUsb.failAt = 100; fakeUsb.failTimes = 1 << 30; fakeUsb.failWith = with;
        CHECK(b.start());
        CHECK(until([&] { return fakeUsb.submits == 100 || !b.running(); }));
        const auto from = std::chrono::steady_clock::now();
        CHECK(until([&] { return !b.running(); }));
        const double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - from).count();
        CHECK(s >= least && s <= most && (1 << 30) - fakeUsb.failTimes <= (with == ENOMEM ? 201 : 1));
        CHECK(has(b.stats(), strerror(with)) && has(b.stats(), "\"stage\":\"submit\"") && statNum(b.stats(), "code") == with && has(b.stats(), "\"finished\":false"));
    }
    // Sin red un rato: la cola se vacía, sale silencio y la canción sigue donde iba. Quedarse sin audio no es terminar.
    {
        const auto ref = refSignal(rate * 6, 2, 16, rate);
        const std::string longer = makeFlac("us_long", ref, rate, 16);
        UsbBench b(longer);
        faults.clear();
        faults.readFrom = (int64_t)(std::filesystem::file_size(longer) * 6 / 10);
        faults.hang = true;
        faults.read = inodeOf(longer);
        fakeUsb.impatient = true;   // el DAC no espera al decodificador
        CHECK(b.start());
        CHECK(until([&] { return faults.hung > 0 && statNum(b.e.statsJson(), "framesSilence") > rate; }));
        CHECK(b.running() && !b.e.finished());
        faults.hang = false;
        CHECK(until([&] { return !b.running(); }));
        faults.clear();
        std::vector<int16_t> heard;
        for (size_t f = 0; f < fakeUsb.sent.size() / 4; ++f) {
            const uint8_t* p = &fakeUsb.sent[4 * f];
            const int16_t l = (int16_t)(p[0] | p[1] << 8), r = (int16_t)(p[2] | p[3] << 8);
            if (l || r) { heard.push_back(l); heard.push_back(r); }
        }
        std::vector<int16_t> want;
        for (size_t f = 0; f < ref.size() / 2; ++f) if (ref[2 * f] || ref[2 * f + 1]) { want.push_back((int16_t)ref[2 * f]); want.push_back((int16_t)ref[2 * f + 1]); }
        CHECK(heard == want && !has(b.stats(), "\"error\"") && has(b.stats(), "\"finished\":true"));
    }
    printf("  Tropiezos USB: un envío rechazado se repite con el mismo audio, y ni un error suelto, ni el feedback, ni quedarse sin red cortan la música\n");
}

// Muchas canciones seguidas en un DAC con su propio reloj, un poco más rápido o más lento que el del teléfono: nada se acumula.
// Con NIMBEAT_HOURS se alarga la prueba (por defecto, seis minutos de música por reloj, a velocidad acelerada).
static void testUsbLongListening() {
    const char* env = getenv("NIMBEAT_HOURS");
    const double hours = env ? atof(env) : 0.1;
    struct Clock { double ppm; int interval, rate; };
    for (const Clock& c : {Clock{200, 1, 44100}, Clock{-200, 4, 48000}}) {
        const int rate = c.rate;
        const size_t each = rate * 20;
        const std::string song = makeFlac("ul_" + std::to_string(rate), refSignal(each, 2, 16, rate), rate, 16);
        FakeModel m = kOnly16;
        m.name = "reloj propio";
        m.feedback = true;
        m.interval = c.interval;
        UsbBench b(song, m);
        const double perUframe = rate / 8000.0 * (1 + c.ppm * 1e-6);
        // El búfer del DAC: entra lo que llega y sale lo que marca su reloj. Pide más o menos para dejarlo en la mitad (4 ms).
        double level = 192, least = 1e9, most = 0;
        uint64_t frames = 0, uframes = 0;
        fakeUsb.keepBytes = false;
        fakeUsb.consumed = [&](int n) {
            frames += (uint64_t)n;
            level += n - perUframe * 16;
            uframes += 16;
            if (frames > (uint64_t)rate) { least = std::min(least, level); most = std::max(most, level); }
        };
        fakeUsb.feedback = [&] { return (uint32_t)((perUframe + (192 - level) / 8000) * 65536); };
        fakeUsb.more = true;
        CHECK(b.start());
        const int songs = std::max(2, (int)(hours * 3600 / 20));
        int given = 0;
        double lastAt = -1;
        int lastTrack = 0, back = 0;
        while (b.running()) {
            const std::string st = b.e.statsJson();
            if (given < songs - 1 && !has(st, "\"hasNext\":true")) {
                b.e.setNext(decoderFor(song), ++given);
                if (given == songs - 1) fakeUsb.more = false;
            }
            const int track = (int)statNum(st, "trackId");
            const double at = statNum(st, "position");
            back += track < lastTrack || (track == lastTrack && at < lastAt - 1e-9) || at > 20;
            lastTrack = track; lastAt = at;
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
        }
        const std::string st = b.stats(), es = b.e.statsJson();
        const bool ok = has(st, "\"finished\":true") && !has(st, "\"error\"") && statNum(es, "framesReal") == (double)each * songs && frames >= each * songs &&
                        frames < each * songs + rate / 10 && statNum(es, "underruns") == 0 && back == 0 && least > 96 && most < 288 && statNum(st, "feedbackRejected") == 0;
        if (!ok) { fprintf(stderr, "%s\n%s\n%d saltos atrás, búfer del DAC entre %.1f y %.1f, %llu cuadros\n", st.c_str(), es.c_str(), back, least, most, (unsigned long long)frames); failures++; }
        printf("  %.1f h seguidas a %d Hz en un DAC con el reloj corrido %+.0f ppm: %d canciones enteras; su búfer, entre %.0f y %.0f cuadros de 384\n",
               uframes / 8000.0 / 3600, rate, c.ppm, songs, least, most);
    }
}

// ---------------------------------------------------------------- D-293: las salidas de Android que mueren solas

// Android llama al callback pidiendo cuadros, como en el teléfono. Devuelve lo que contestó y deja los bytes en [out].
static int askAAudio(std::vector<uint8_t>& out, int frames) {
    const size_t bpf = (fakeAAudio->format == AAUDIO_FORMAT_PCM_I16 ? 2 : fakeAAudio->format == AAUDIO_FORMAT_PCM_I24_PACKED ? 3 : 4) * (size_t)fakeAAudio->channels;
    out.assign((size_t)frames * bpf, 0xEE);
    const int r = fakeAAudio->data(fakeAAudio, fakeAAudio->user, out.data(), frames);
    fakeAAudio->written += frames;
    return r;
}

static void testAAudioDies() {
    const int rate = 48000;
    const std::string song = makeFlac("aa_16", refSignal(rate, 2, 16, rate), rate, 16);
    for (const int code : {0, (int)AAUDIO_ERROR_DISCONNECTED, (int)AAUDIO_ERROR_TIMEOUT, (int)AAUDIO_ERROR_INTERNAL}) {
        Engine e;
        const int fd = open(song.c_str(), O_RDONLY);
        e.openFile(fd, 0);
        close(fd);
        std::string err;
        CHECK(e.prepare(DsdMode::DoP, err));
        AAudioOutput out(0, Container::Float);
        CHECK(out.start(&e, err));
        std::vector<uint8_t> b;
        for (int i = 0; i < 10; ++i) CHECK(askAAudio(b, 480) == AAUDIO_CALLBACK_RESULT_CONTINUE);
        CHECK(has(out.statsJson(), "\"died\":false") && !has(out.statsJson(), "\"error\""));
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
        CHECK(statNum(out.statsJson(), "sinceCallbackMs") >= 50);
        if (code) fakeAAudio->error(fakeAAudio, fakeAAudio->user, code);
        else while (askAAudio(b, 480) == AAUDIO_CALLBACK_RESULT_CONTINUE) {}
        const std::string st = out.statsJson();
        CHECK(!out.running() && has(st, "\"died\":true") == (code != 0) && has(st, "\"finished\":true") == (code == 0));
        CHECK(has(st, "\"disconnected\":true") == (code == AAUDIO_ERROR_DISCONNECTED));
        if (code) CHECK(statNum(st, "code") == code && has(st, "\"stage\":\"callback\"") && has(st, AAudio_convertResultToText(code)));
        if (!code) {   // un error cuando ya había terminado no la convierte en un fallo
            fakeAAudio->error(fakeAAudio, fakeAAudio->user, AAUDIO_ERROR_DISCONNECTED);
            CHECK(has(out.statsJson(), "\"died\":false"));
        }
        out.stop();
    }
    printf("  AAudio: un error que no es desconexión también dice que la salida murió, con su código\n");
}

// La pista de Android del Quad DAC, de mentira: escribe a un vector, y a veces no acepta.
static struct FakeTrack {
    std::vector<uint8_t> got;
    std::vector<int> answers;     // lo que contesta en vez de aceptar, en orden, desde la escritura número [from]
    size_t from = 5, calls = 0, used = 0;
    bool half = false;            // acepta la mitad cada vez
    Engine* engine = nullptr;     // antes de aceptar más se espera a que el motor lo tenga: el DAC de verdad va más lento
    void clear() { got.clear(); answers.clear(); calls = used = 0; from = 5; half = false; }
} fakeTrack;
namespace nimbeat::legacy {
bool ready() { return true; }
int sdk() { return 30; }
const std::string& error() { static const std::string none; return none; }
OutputInfo outputInfo(int32_t output) { return {output, 48000, 1024, 20}; }
Mixers mixers() { return {1, 2}; }
int32_t Track::open(uint32_t, uint32_t, uint32_t, bool) { mem_ = &fakeTrack; return 0; }
int32_t Track::output() const { return 9; }
int32_t Track::start() { return 0; }
void Track::stop() {}
ssize_t Track::write(const void* p, size_t n) {
    if (fakeTrack.calls++ >= fakeTrack.from && fakeTrack.used < fakeTrack.answers.size()) return fakeTrack.answers[fakeTrack.used++];
    for (int i = 0; i < 5000; ++i) {
        const std::string st = fakeTrack.engine->statsJson();
        if (has(st, "\"eof\":true") || statNum(st, "buffered") > 480) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    if (fakeTrack.half && n > 6) n = n / 12 * 6;
    fakeTrack.got.insert(fakeTrack.got.end(), (const uint8_t*)p, (const uint8_t*)p + n);
    return (ssize_t)n;
}
bool Track::position(uint32_t&) const { return false; }
int32_t Track::routedDevice() const { return 3; }
uint32_t Track::underruns() const { return 0; }
void Track::close() { mem_ = nullptr; }
}

static void testDirectStumbles() {
    const int rate = 48000;
    const auto ref = refSignal(rate / 2, 2, 24, rate);
    const std::string song = makeFlac("di_24", ref, rate, 24);
    struct Case { const char* what; std::vector<int> answers; bool half; int dies; };
    for (const Case& c : {Case{"sin tropiezos", {}, false, 0}, Case{"a medias", {}, true, 0}, Case{"no acepta un momento", {-11, -11, 0, -4}, true, 0},
                          Case{"no acepta nunca", std::vector<int>(100000, -11), false, -11}, Case{"murió", {-32}, false, -32}, Case{"otro error", {-38}, false, -38}}) {
        fakeTrack.clear();
        fakeTrack.answers = c.answers;
        fakeTrack.half = c.half;
        Engine e;
        const int fd = open(song.c_str(), O_RDONLY);
        e.openFile(fd, 0);
        close(fd);
        std::string err, reason;
        CHECK(e.prepare(DsdMode::DoP, err));
        fakeTrack.engine = &e;
        DirectOutput out;
        const auto from = std::chrono::steady_clock::now();
        CHECK(out.start(&e, err, reason));
        CHECK(until([&] { return !out.running(); }));
        const double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - from).count();
        const std::string st = out.statsJson();
        out.stop();
        bool ok = s < 10 && has(st, "\"finished\":true") == (c.dies == 0) && has(st, "\"disconnected\":true") == (c.dies == -32);
        if (c.dies) ok &= statNum(st, "writeError") == c.dies && statNum(st, "code") == c.dies && has(st, "\"stage\":\"write\"");
        else {
            ok &= !has(st, "\"error\"") && fakeTrack.got.size() >= ref.size() * 3;
            for (size_t i = 0; ok && i < ref.size(); ++i) ok = (((int32_t)((uint32_t)fakeTrack.got[3 * i] << 8 | (uint32_t)fakeTrack.got[3 * i + 1] << 16 | (uint32_t)fakeTrack.got[3 * i + 2] << 24)) >> 8) == ref[i];
        }
        if (!ok) { fprintf(stderr, "Quad DAC, %s (%.1f s): %zu bytes. %s\n", c.what, s, fakeTrack.got.size(), st.c_str()); failures++; }
    }
    printf("  Quad DAC: una escritura que no entra se repite sin perder audio; la que no se arregla dice su código\n");
}

// ---------------------------------------------------------------- D-294: el volumen de la reproducción

// Piezas de un descriptor de audio, para armar el camino que se quiera. v2: UAC2.
using Bytes = std::vector<uint8_t>;
struct Parts {
    bool v2;
    Bytes in(uint8_t id, uint16_t type) const {
        const uint8_t lo = (uint8_t)type, hi = (uint8_t)(type >> 8);
        return v2 ? Bytes{17, 0x24, 2, id, lo, hi, 0, 0x10, 2, 3, 0, 0, 0, 0, 0, 0, 0} : Bytes{12, 0x24, 2, id, lo, hi, 0, 2, 3, 0, 0, 0};
    }
    Bytes out(uint8_t id, uint16_t type, uint8_t from) const {
        const uint8_t lo = (uint8_t)type, hi = (uint8_t)(type >> 8);
        return v2 ? Bytes{12, 0x24, 3, id, lo, hi, 0, from, 0x10, 0, 0, 0} : Bytes{9, 0x24, 3, id, lo, hi, 0, from, 0};
    }
    Bytes volume(uint8_t id, uint8_t from, bool master = true) const {
        const uint8_t m = master ? (v2 ? 0x0F : 3) : 0, c = master ? 0 : (v2 ? 0x0F : 3);
        return v2 ? Bytes{18, 0x24, 6, id, from, m, 0, 0, 0, c, 0, 0, 0, c, 0, 0, 0, 0} : Bytes{10, 0x24, 6, id, from, 1, m, c, c, 0};
    }
    Bytes mixer(uint8_t id, uint8_t a, uint8_t b) const {
        return v2 ? Bytes{15, 0x24, 4, id, 2, a, b, 2, 3, 0, 0, 0, 0, 0, 0} : Bytes{13, 0x24, 4, id, 2, a, b, 2, 3, 0, 0, 0, 0};
    }
    Bytes selector(uint8_t id, uint8_t a, uint8_t b) const { return v2 ? Bytes{9, 0x24, 5, id, 2, a, b, 0, 0} : Bytes{8, 0x24, 5, id, 2, a, b, 0}; }
    Bytes process(uint8_t id, uint8_t from) const {
        return v2 ? Bytes{17, 0x24, 8, id, 1, 0, 1, from, 2, 3, 0, 0, 0, 0, 0, 0, 0} : Bytes{15, 0x24, 7, id, 1, 0, 1, from, 2, 3, 0, 0, 1, 1, 0};
    }
    Bytes extension(uint8_t id, uint8_t from) const {
        return v2 ? Bytes{16, 0x24, 9, id, 1, 0, 1, from, 2, 3, 0, 0, 0, 0, 0, 0} : Bytes{14, 0x24, 8, id, 1, 0, 1, from, 2, 3, 0, 0, 0, 0};
    }
    Bytes effect(uint8_t id, uint8_t from) const { return {16, 0x24, 7, id, 1, 0, from, 0, 0, 0, 0, 0, 0, 0, 0, 0}; }   // solo UAC2
    // El DAC entero: con esas piezas y un alt de 16/48 por cada terminal de entrada.
    Bytes device(const std::vector<Bytes>& parts, const std::vector<uint8_t>& links, bool mic = false) const {
        const uint8_t v = v2 ? 0x20 : 0;
        Bytes d = {18, 1, 0x00, (uint8_t)(v2 ? 2 : 1), 0xEF, 2, 1, 64, 9, 0x12, 5, 0, 0, 1, 1, 2, 3, 1, 9, 2, 0, 0, 2, 1, 0, 0x80, 50, 9, 4, 0, 0, 0, 1, 1, v, 0};
        auto add = [&](const Bytes& b) { d.insert(d.end(), b.begin(), b.end()); };
        if (v2) add({8, 0x24, 0x0A, 0x10, 3, 7, 0, 0});
        for (const Bytes& p : parts) add(p);
        auto stream = [&](uint8_t iface, uint8_t alt, uint8_t link, uint8_t ep) {
            add({9, 4, iface, alt, 1, 1, 2, v, 0});
            if (v2) { add({16, 0x24, 1, link, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0}); add({6, 0x24, 2, 1, 2, 16}); add({7, 5, ep, 0x09, 0, 2, 1}); }
            else { add({7, 0x24, 1, link, 1, 1, 0}); add({11, 0x24, 2, 1, 2, 2, 16, 1, 0x80, 0xBB, 0}); add({9, 5, ep, 0x09, 0, 2, 1, 0, 0}); }
        };
        if (mic) stream(1, 1, 0x7F, 0x82);   // la captura va primero, como en los DAC con micrófono de verdad
        for (size_t i = 0; i < links.size(); ++i) stream(mic ? 2 : 1, (uint8_t)(i + 1), links[i], 0x01);
        return d;
    }
};

// Las unidades de volumen de un DAC de mentira: qué rango dicen, qué hacen con una orden y qué contestan.
struct FakeVolumes {
    bool v2 = true;
    struct Range { int16_t min, max, res; };
    std::vector<Range> ranges = {{-60 * 256, 0, 128}};
    std::map<int, int> now;             // (unidad, canal) → 1/256 dB
    std::map<int, int> sets;            // órdenes por unidad
    int gets = 0;
    std::function<int(int)> applies = [](int v) { return v; };          // en cuánto queda de verdad
    std::function<int(int)> says = [](int v) { return v; };             // lo que contesta GET_CUR
    int getBytes = 2;                   // bytes que contesta (menos de 0: error)
    int late = 0, wait = 0, target = 0; // lecturas que tarda en llegar al volumen pedido
    int operator()(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) {
        const int unit = index >> 8, key = unit << 8 | (value & 0xFF);
        auto* b = static_cast<uint8_t*>(data);
        if (value >> 8 != 2) return -1;
        if (type == 0x21) {
            const int v = applies((int16_t)(b[0] | b[1] << 8));
            ++sets[unit];
            if (late) { wait = late; target = v; } else now[key] = v;
            return len;
        }
        if (v2 && req == 2) {
            Bytes o = {(uint8_t)ranges.size(), 0};
            for (const Range& r : ranges) for (int16_t x : {r.min, r.max, r.res}) { o.push_back((uint8_t)x); o.push_back((uint8_t)(x >> 8)); }
            memcpy(b, o.data(), std::min<size_t>(len, o.size()));
            return (int)std::min<size_t>(len, o.size());
        }
        int v = 0;
        if (!v2 && req >= 0x82) v = req == 0x82 ? ranges[0].min : req == 0x83 ? ranges[0].max : ranges[0].res;
        else {
            ++gets;
            if (getBytes < 0) return -1;
            if (wait > 0 && --wait == 0) now[key] = target;
            v = says(now[key]);
        }
        b[0] = (uint8_t)v; b[1] = (uint8_t)(v >> 8);
        return req == 1 || req == 0x81 ? getBytes : 2;
    }
};

static void testPlaybackVolumeUnit() {
    int checked = 0;
    for (const bool v2 : {true, false}) {
        const Parts p{v2};
        // unit: la que tiene que elegir; 0: ninguna, y entonces no se dice que hay volumen en el DAC.
        auto expect = [&](const char* what, const std::vector<Bytes>& parts, int unit, bool mic = false, uint8_t link = 2) {
            const Bytes d = p.device(parts, {link}, mic);
            FakeVolumes dac;
            dac.v2 = v2;
            UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
            const int got = out.hasVolume() ? (int)statNum(out.volumeJson(), "unit") : 0;
            if (out.hasVolume()) CHECK(out.setVolumeDb(-20) && dac.sets.size() == 1 && dac.sets.count(unit)); else CHECK(!out.setVolumeDb(-20) && dac.sets.empty());
            if (got != unit) { fprintf(stderr, "%s, %s: unidad %d (tocaba %d)\n", v2 ? "UAC2" : "UAC1", what, got, unit); failures++; }
            ++checked;
        };
        const auto usbIn = p.in(2, 0x0101), micIn = p.in(1, 0x0201), phones = p.out(8, 0x0302, 7), capture = p.out(6, 0x0101, 5);
        const auto play = p.volume(7, 2), mic = p.volume(5, 1);
        expect("un DAC normal", {usbIn, play, phones}, 7);
        expect("sin salida en el descriptor, una sola unidad", {usbIn, play}, 7);
        expect("con micrófono, su unidad primero", {micIn, usbIn, mic, play, capture, phones}, 7, true);
        expect("la única unidad es la del micrófono", {micIn, usbIn, mic, capture, p.out(8, 0x0302, 2)}, 0, true);
        // Lo que entra por el micrófono se oye en los audífonos: esa unidad llega a la salida, pero no la atraviesa la música.
        expect("con retorno del micrófono", {micIn, usbIn, p.volume(9, 1), mic, play, p.mixer(10, 9, 7), capture, p.out(8, 0x0302, 10)}, 7, true);
        expect("volumen después de la mezcla", {micIn, usbIn, p.volume(5, 1), p.mixer(10, 5, 2), p.volume(11, 10), p.out(8, 0x0302, 11)}, 11, true);
        expect("por un selector, un proceso y una extensión", {usbIn, micIn, mic, p.selector(20, 1, 2), p.process(21, 20), p.extension(22, 21), p.volume(7, 22), phones}, 7, true);
        if (v2) expect("por un efecto", {usbIn, p.effect(20, 2), p.volume(7, 20), phones}, 7);
        expect("una salida digital sin volumen", {usbIn, p.out(9, 0x0605, 2), play, phones}, 7);
        expect("dos salidas: la que manda en las dos", {usbIn, play, p.volume(12, 13), p.volume(13, 2), p.out(8, 0x0302, 12), p.out(9, 0x0301, 13)}, 13);
        expect("el alt dice una terminal que no existe", {micIn, usbIn, mic, play, capture, phones}, 7, true, 0x55);
        expect("un descriptor en círculo", {usbIn, p.mixer(10, 7, 2), p.volume(7, 10), phones}, 7);
        // Sin recorrido: solo si no hay duda.
        expect("roto, una sola y sin captura", {usbIn, p.volume(7, 99), phones}, 7);
        // En un adaptador con micrófono, lo que ata la unidad a la reproducción basta aunque el recorrido esté roto por un lado.
        expect("con micrófono, falta quién la alimenta", {micIn, usbIn, p.volume(7, 99), phones}, 7, true);
        expect("con micrófono, falta a quién alimenta", {micIn, usbIn, mic, play, capture, p.out(8, 0x0302, 99)}, 7, true);
        expect("con micrófono, sin ninguna salida", {micIn, usbIn, mic, play}, 7, true);
        expect("con micrófono, sin su terminal de entrada", {usbIn, p.volume(5, 98), capture, p.volume(7, 99), phones}, 7, true);
        expect("con micrófono, una sola y suelta", {micIn, usbIn, p.volume(7, 99), p.out(8, 0x0302, 98)}, 0, true);
        expect("con micrófono, una sola y es la suya", {micIn, usbIn, mic, p.out(8, 0x0302, 99)}, 0, true);
        expect("roto, dos unidades", {usbIn, p.volume(7, 99), p.volume(5, 98), phones}, 0);
        // Un adaptador de audífonos con micrófono en el mismo conector, con el retorno por un selector de captura.
        const auto headset = p.out(8, 0x0402, 7), headsetMic = p.in(1, 0x0402);
        expect("adaptador de manos libres", {usbIn, headsetMic, play, mic, headset, capture}, 7, true);
        expect("adaptador de manos libres, el micrófono sin volumen", {headsetMic, usbIn, play, headset, p.out(6, 0x0101, 1)}, 7, true);
        expect("adaptador con dos micrófonos", {micIn, p.in(3, 0x0201), usbIn, p.volume(5, 1), p.volume(9, 3), p.selector(20, 5, 9), p.out(6, 0x0101, 20), play, phones}, 7, true);
        expect("la reproducción llega sin pasar por ninguna", {usbIn, p.volume(7, 99), p.out(8, 0x0302, 2)}, 0);
        // Dos salidas: tiene que bajar todo lo que suena, o no se dice que hay volumen en el DAC (D-294).
        auto both = [&](const char* what, const std::vector<Bytes>& parts, std::set<int> units, std::set<int> deaf = {}) {
            const Bytes d = p.device(parts, {2});
            FakeVolumes dac;
            dac.v2 = v2;
            auto ctl = [&](uint8_t t, uint8_t r, uint16_t v, uint16_t i, void* b, uint16_t l) { return deaf.count(i >> 8) ? -1 : dac(t, r, v, i, b, l); };
            UsbAudioOutput out(-1, d.data(), d.size(), ctl);
            bool ok = out.hasVolume() == !units.empty() && out.setVolumeDb(-20) == !units.empty() && dac.sets.size() == units.size();
            for (int u : units) ok &= dac.sets[u] == 1 && dac.now[u << 8] == -20 * 256 && has(out.volumeJson(), std::to_string(u).c_str());
            if (!ok) { fprintf(stderr, "%s, %s: %zu unidades con órdenes. %s\n", v2 ? "UAC2" : "UAC1", what, dac.sets.size(), out.volumeJson().c_str()); failures++; }
            ++checked;
        };
        const auto speaker = p.out(9, 0x0301, 12), other = p.volume(12, 2);
        both("parlante y audífonos, cada uno con su volumen", {usbIn, play, other, phones, speaker}, {7, 12});
        both("los audífonos sin volumen", {usbIn, other, p.out(8, 0x0302, 2), speaker}, {});
        both("la unidad de una no dice su rango", {usbIn, play, other, phones, speaker}, {}, {12});
        both("una digital con su volumen", {usbIn, play, other, phones, p.out(9, 0x0605, 12)}, {7, 12});
        both("una digital con un volumen que no contesta", {usbIn, play, other, phones, p.out(9, 0x0605, 12)}, {7}, {12});
        for (const uint16_t type : {0x0602, 0x0605, 0x0606, 0x060A}) both("una digital sin volumen", {usbIn, play, phones, p.out(9, type, 2)}, {7});
        for (const uint16_t type : {0x0301, 0x0302, 0x0402, 0x0601, 0x0603}) both("otra analógica sin volumen", {usbIn, play, phones, p.out(9, type, 2)}, {});
        both("solo una salida digital", {usbIn, play, p.out(9, 0x0605, 7)}, {7});
        both("tres salidas, dos con la misma unidad", {usbIn, play, other, phones, speaker, p.out(14, 0x0603, 12)}, {7, 12});
        both("no se sabe si la otra suena", {usbIn, play, phones, p.out(9, 0x0301, 99)}, {});
        both("roto, y la única unidad solo llega a una de las dos", {usbIn, p.volume(7, 99), phones, p.out(9, 0x0301, 98)}, {});
        both("roto, y la única unidad llega a las dos", {usbIn, p.volume(7, 99), phones, p.out(9, 0x0301, 7)}, {7});
        for (const uint8_t from : {98, 2}) both("roto, y la otra salida es digital", {usbIn, p.volume(7, 99), phones, p.out(9, 0x0605, from)}, {7});
        // Un mezclador o un selector por donde la música llega también sin pasar por la unidad: bajarla no baja todo.
        both("rodea la unidad por un mezclador", {usbIn, play, p.mixer(10, 7, 2), p.out(8, 0x0302, 10)}, {});
        both("rodea la unidad por un selector", {usbIn, play, p.selector(10, 7, 2), p.out(8, 0x0302, 10)}, {});
        both("dos caminos, cada uno con su unidad", {usbIn, play, other, p.mixer(10, 7, 12), p.out(8, 0x0302, 10)}, {});
        both("rodea una, y otra después de la mezcla", {usbIn, play, p.mixer(10, 7, 2), p.volume(12, 10), p.out(8, 0x0302, 12)}, {12});
        both("rodea una, y otra antes de separarse", {usbIn, p.volume(12, 2), p.volume(7, 12), p.mixer(10, 7, 12), p.out(8, 0x0302, 10)}, {12});
        both("la rodea hacia una digital", {usbIn, play, p.mixer(10, 7, 2), p.out(9, 0x0605, 10), phones}, {7});
        both("lo que la rodea es un micrófono", {p.in(1, 0x0201), usbIn, play, p.mixer(10, 7, 1), p.out(8, 0x0302, 10)}, {7});
        both("se separa y se junta después de la unidad", {usbIn, play, p.process(21, 7), p.mixer(10, 7, 21), p.out(8, 0x0302, 10)}, {7});
        // Una de las dos no obedece: la orden falla aunque la otra sí, y la otra baja igual.
        {
            const Bytes d = p.device({usbIn, play, other, phones, speaker}, {2});
            for (const int bad : {7, 12}) {
                FakeVolumes dac;
                dac.v2 = v2;
                bool stuck = false;
                auto ctl = [&](uint8_t t, uint8_t r, uint16_t v, uint16_t i, void* b, uint16_t l) { return stuck && i >> 8 == bad && t == 0x21 ? (int)l : dac(t, r, v, i, b, l); };
                UsbAudioOutput out(-1, d.data(), d.size(), ctl);
                CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-20) && has(out.volumeJson(), "\"confirmed\":true"));
                stuck = true;
                CHECK(!out.setVolumeDb(-40) && dac.now[(7 + 12 - bad) << 8] == -40 * 256 && statNum(out.volumeJson(), "currentDb") == -20);
            }
        }
        {   // Las dos: el tope de 2 s es para la orden entera, y alcanza para notarlo.
            const Bytes d = p.device({usbIn, play, other, phones, speaker}, {2});
            FakeVolumes dac;
            dac.v2 = v2;
            UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
            CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-20));
            dac.applies = [](int) { return -20 * 256; };
            dac.gets = 0;
            CHECK(!out.setVolumeDb(-45) && dac.gets <= 2000 / 30 + 10);   // 30 ms entre preguntas, menos las que van enseguida de una orden
        }
        // Dos entradas de reproducción (juego y chat), cada una con su volumen: manda el de la que suena.
        {
            const Bytes d = p.device({usbIn, p.in(3, 0x0101), p.volume(7, 2), p.volume(9, 3), p.mixer(10, 7, 9), p.out(8, 0x0302, 10)}, {3, 2});
            FakeVolumes dac;
            dac.v2 = v2;
            UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
            CHECK(statNum(out.volumeJson(), "unit") == 9);
            if (!v2) {
                const std::string song = makeFlac("pv_16", refSignal(9000, 2, 16, 48000), 48000, 16);
                const FakeModel two{"juego y chat", {{16, 2, {48000}}, {16, 2, {48000}}}, false, false, 1, false, {}, 1, 1, -1, {7, 9}};
                UsbBench b(song, two);
                fakeUsb.volume = std::ref(dac);
                b.usb = std::make_unique<UsbAudioOutput>(b.fd, d.data(), d.size());
                CHECK(statNum(b.usb->volumeJson(), "unit") == 9);
                std::string err;
                CHECK(b.usb->start(&b.e, 2, err) && statNum(b.usb->volumeJson(), "unit") == 7);
                b.usb->stop();
                b.load(song);
                CHECK(b.usb->start(&b.e, 1, err) && statNum(b.usb->volumeJson(), "unit") == 9);
            }
        }
    }
    printf("  Volumen del DAC: la unidad de la reproducción en %d caminos (micrófono, retorno, mezcla, selector…); con dudas, ninguna\n", checked);
}

static void testUsbVolumeSteps() {
    const Parts p{true};
    const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
    const Bytes stereo = p.device({p.in(2, 0x0101), p.volume(7, 2, false), p.out(8, 0x0302, 7)}, {2});
    auto db = [](double v) { return (int)std::lround(v * 256); };
    // Al paso del DAC, hacia abajo.
    struct Step { std::vector<FakeVolumes::Range> ranges; double ask, gets; };
    for (const Step& c : {Step{{{-60 * 256, 0, 128}}, -30, -30}, Step{{{-60 * 256, 0, 128}}, -30.1, -30.5}, Step{{{-60 * 256, 0, 128}}, -30.49, -30.5},
                          Step{{{-60 * 256, 0, 128}}, 0, 0}, Step{{{-60 * 256, 0, 128}}, 5, 0}, Step{{{-60 * 256, 0, 128}}, -200, -60},
                          Step{{{-127 * 256, 0, 1}}, -30.25, -30.25}, Step{{{-100 * 256, 10 * 256, 128}}, 0, 0}, Step{{{-60 * 256, -64, 128}}, 0, -0.25},
                          Step{{{-60 * 256, -64, 128}}, -0.3, -0.5}, Step{{{-80 * 256, -40 * 256, 512}, {-40 * 256, 0, 64}}, -41, -42},
                          Step{{{-80 * 256, -40 * 256, 512}, {-40 * 256, 0, 64}}, -10.3, -10.5}, Step{{{-32768, 0, 256}}, -200, -128},
                          Step{{{-60 * 256, 0, 256}}, (double)(-60.f * (1.f - 0.5f)) - 1e-6, -30}}) {
        FakeVolumes dac;
        dac.ranges = c.ranges;
        dac.now[7 << 8] = db(-50);
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        const bool ok = out.setVolumeDb(c.ask);
        if (!ok || dac.now[7 << 8] != db(c.gets)) { fprintf(stderr, "Se pidieron %.2f dB: quedó en %.2f (tocaba %.2f)\n", c.ask, dac.now[7 << 8] / 256.0, c.gets); failures++; }
        CHECK(statNum(out.volumeJson(), "currentDb") == c.gets);
    }
    // Un DAC que acepta la orden y no la cumple, después de haber llegado más abajo: la orden falló, y se dice en cuánto está.
    {
        FakeVolumes dac;
        UsbAudioOutput out(-1, stereo.data(), stereo.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-20) && dac.now[7 << 8 | 1] == db(-20) && dac.now[7 << 8 | 2] == db(-20) && has(out.volumeJson(), "\"confirmed\":true"));
        dac.applies = [&](int) { return db(-20); };
        CHECK(!out.setVolumeDb(-40) && statNum(out.volumeJson(), "currentDb") == -20 && has(out.volumeJson(), "\"confirmed\":false"));
        CHECK(out.setVolumeDb(-20.4));   // quedó a menos de un paso
        CHECK(out.setVolumeDb(-10));     // más bajo que lo pedido no es un fallo
        dac.applies = [](int v) { return v; };
        CHECK(out.setVolumeDb(-40) && dac.now[7 << 8 | 1] == db(-40));
    }
    // Un canal que se queda atrás también cuenta, sea cual sea.
    for (const int behind : {0, 1}) {
        FakeVolumes dac;
        UsbAudioOutput out(-1, stereo.data(), stereo.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-20));
        dac.says = [n = 0, behind](int v) mutable { return n++ % 2 == behind ? -20 * 256 : v; };
        CHECK(!out.setVolumeDb(-40));
    }
    // Los que no contesta o contesta cualquier cosa: su volumen funciona hoy y sigue funcionando.
    struct Odd { const char* what; int bytes; int says; };
    for (const Odd& o : {Odd{"no contesta", -1, 0}, Odd{"contesta un byte", 1, 0}, Odd{"siempre 0", 2, 0}, Odd{"siempre lo mismo", 2, -5 * 256},
                         Odd{"0x7FFF", 2, 0x7FFF}, Odd{"siempre −1/256", 2, -1}, Odd{"fuera de rango", 2, -90 * 256}}) {
        FakeVolumes dac;
        dac.getBytes = o.bytes;
        if (o.bytes == 2) dac.says = [&](int) { return o.says; };
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        for (const double v : {-10.0, -5.0, -30.0, -50.0, -20.0}) {
            const bool ok = out.setVolumeDb(v) && dac.now[7 << 8] == db(v) && statNum(out.volumeJson(), "currentDb") == v && has(out.volumeJson(), "\"confirmed\":false");
            if (!ok) { fprintf(stderr, "GET_CUR %s: %.0f dB no se dio por bueno. %s\n", o.what, v, out.volumeJson().c_str()); failures++; }
        }
        if (o.bytes != 2) CHECK(dac.gets == 1);   // no se le vuelve a preguntar: cada pregunta sin respuesta cuesta 1 s
    }
    // Uno que contesta bien y un día contesta cualquier cosa: tampoco pierde el volumen.
    {
        FakeVolumes dac;
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-20) && has(out.volumeJson(), "\"confirmed\":true"));
        dac.says = [](int) { return 0x7FFF; };
        CHECK(out.setVolumeDb(-40) && dac.now[7 << 8] == db(-40) && has(out.volumeJson(), "\"confirmed\":false"));
    }
    // Contesta en otra escala (la mitad, el doble, corrido): se mueve, pero nunca es lo que se le pidió. Su volumen tampoco se pierde.
    for (const auto& scale : std::vector<std::function<int(int)>>{[](int v) { return v / 2; }, [](int v) { return v / 256; }, [](int v) { return std::min(0, v + 12 * 256); }}) {
        FakeVolumes dac;
        dac.ranges = {{-24 * 256, 0, 256}};
        dac.now[7 << 8] = db(-20);
        dac.says = scale;
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        for (const double v : {0.0, -8.0, -20.0, -16.0, 0.0, -24.0}) CHECK(out.setVolumeDb(v) && dac.now[7 << 8] == db(v));
    }
    // Un adaptador de −24 a 0 dB en pasos gruesos: por debajo de −24 se queda en su mínimo, y ninguna posición de la barra falla.
    for (const int real : {256, 512, 768}) for (const int declared : {real, 1}) {
        FakeVolumes dac;
        dac.ranges = {{-24 * 256, 0, (int16_t)declared}};
        dac.applies = [real](int v) { return (int)std::lround((double)v / real) * real; };   // al paso más cercano, como muchos
        dac.now[7 << 8] = db(-12);
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        for (int k = 0; k <= 120; ++k) {
            const double v = -60 + k / 2.0;
            const bool ok = out.setVolumeDb(v);
            const int got = dac.now[7 << 8], today = std::clamp((int)std::lround(std::max(v, -24.0) * 256 / real) * real, -24 * 256, 0);
            // Nunca más de un paso por debajo de lo que daba la versión anterior, ni más fuerte.
            if (!ok || got > today || got < today - real || dac.sets[7] != k + 1) { fprintf(stderr, "Pasos de %d (dice %d): %.1f dB → %.2f, antes %.2f\n", real, declared, v, got / 256.0, today / 256.0); failures++; break; }
        }
    }
    // Uno que redondea hacia arriba a un paso que no declara: se le pide menos hasta que no quede más fuerte.
    for (const auto& [declared, real] : {std::pair{128, 512}, std::pair{256, 512}, std::pair{1, 256}}) {
        FakeVolumes dac;
        dac.ranges = {{-60 * 256, 0, (int16_t)declared}};
        dac.applies = [real = real](int v) { return -(-v / real * real); };
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-50));
        for (double v = -49.7; v < 0; v += 1.3)
            if (!out.setVolumeDb(v) || dac.now[7 << 8] > db(v) + std::max(declared, declared == 1 ? 768 : 0)) { fprintf(stderr, "Pasos de %d que son de %d: %.1f dB → %.2f\n", declared, real, v, dac.now[7 << 8] / 256.0); failures++; }
    }
    // Uno que llega de a poco: al preguntarle enseguida todavía dice el de antes.
    {
        FakeVolumes dac;
        dac.late = 3;
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        for (const double v : {-10.0, -30.0, -50.0}) CHECK(out.setVolumeDb(v) && dac.sets[7] <= 3);
    }
    {   // baja 1 dB por lectura: en un cambio grande tarda, y no se le pide otra cosa mientras tanto
        FakeVolumes dac;
        double real = -10;
        dac.applies = [&](int v) { dac.target = v; return v; };
        dac.says = [&](int) { real += std::clamp(dac.target / 256.0 - real, -1.0, 1.0); return db(real); };
        dac.target = db(-10);
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        for (const double v : {-11.0, -12.0, -50.0, -20.0, -55.0}) CHECK(out.setVolumeDb(v));
        CHECK(dac.sets[7] == 5);
    }
    printf("  Volumen del DAC: al paso de abajo; si acepta y no cumple, la orden falla; y uno que no contesta o contesta cualquier cosa sigue igual\n");
}

// Cuándo se le cree al DAC (D-294): el que obedece no se rechaza nunca, conteste lo que conteste; el que no obedece y lo dice, sí.
static void testUsbVolumeTrust() {
    const Parts p{true};
    const Bytes mono = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2}), stereo = p.device({p.in(2, 0x0101), p.volume(7, 2, false), p.out(8, 0x0302, 7)}, {2});
    const int key = 7 << 8;
    // Los dos casos que la comprobación anterior rechazaba: contesta la mitad, y su piso de verdad es más alto que el que declara.
    for (const int res : {256, 384}) {
        FakeVolumes dac;
        dac.ranges = {{-24 * 256, 0, (int16_t)res}};
        dac.now[key] = -20 * 256;
        dac.says = [](int v) { return v / 2; };
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        for (const double v : {-20.0, -8.0, res == 256 ? -1.0 : -1.5, -20.0, -20.0, -12.0, -3.0}) {
            const int grid = -24 * 256 + (int)std::floor((v + 24) * 256 / res) * res;
            if (!out.setVolumeDb(v) || dac.now[key] != grid) { fprintf(stderr, "Contesta la mitad, pasos de %d: %.1f dB → %.2f. %s\n", res, v, dac.now[key] / 256.0, out.volumeJson().c_str()); failures++; }
        }
    }
    for (const int floor : {-90, -50, -20}) for (const double first : {-10.0, (double)floor}) {
        FakeVolumes dac;
        dac.ranges = {{-127 * 256, 0, 256}};
        dac.now[key] = -5 * 256;
        int loudest = INT32_MIN;
        dac.applies = [&](int v) { loudest = std::max(loudest, v); return std::max(v, floor * 256); };
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        CHECK(out.setVolumeDb(first));
        loudest = INT32_MIN;
        for (const double v : {-200.0, -95.0, -200.0}) CHECK(out.setVolumeDb(v) && dac.now[key] == floor * 256 && statNum(out.volumeJson(), "currentDb") == floor);
        CHECK(loudest <= -95 * 256);   // para saberlo no lo sube: ni un paso
        const int orders = dac.sets[7];
        CHECK(out.setVolumeDb(-100) && dac.sets[7] == orders + 1);   // y se averigua una vez
        CHECK(out.setVolumeDb(floor + 1) && out.setVolumeDb(-1) && dac.now[key] == -1 * 256);
        dac.applies = [](int) { return -1 * 256; };   // con el piso ya sabido, uno que se queda más arriba falla igual
        CHECK(!out.setVolumeDb(-100));
    }

    // Contesta algo raro y obedece: queda justo en lo pedido, y si se descubrió que no se le puede creer, ya no se lo investiga.
    struct Odd { const char* what; std::function<int(int)> says; std::vector<double> asks; };
    for (const Odd& o : {Odd{"la mitad", [](int v) { return v / 2; }, {-2, -20, -2, -24}},
                         Odd{"la mitad, y se le pide poco menos", [](int v) { return v / 2; }, {-2, -8, -3, -24}},
                         Odd{"corrido, y en 0 coincide", [](int v) { return std::min(0, v + 12 * 256); }, {-1, -20, -1, -30}},
                         Odd{"la orden anterior", [last = 0, before = 0](int v) mutable { if (v != last) { before = last; last = v; } return before; }, {-20, -21, -22, -40, -10, -50}},
                         Odd{"cambia una vez, justo a lo pedido, y nunca más", [n = 0](int) mutable { return ++n <= 2 ? 0 : -20 * 256; }, {-20, -5, -40, -50}},
                         Odd{"la verdad en dos puntos y nada más", [](int v) { return v == -10 * 256 || v == -30 * 256 ? v : v == -20 * 256 ? -50 * 256 : v / 16 - 20 * 256; }, {-10, -30, -20, -40, -45}}}) {
        FakeVolumes dac;
        dac.ranges = {{-60 * 256, 0, 256}};
        dac.says = o.says;
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        for (const double v : o.asks) {
            dac.sets.clear();
            if (!out.setVolumeDb(v) || dac.now[key] != v * 256 || (v == o.asks.back() && dac.sets[7] != 1)) { fprintf(stderr, "Contesta %s: %.0f dB → %.2f, %d órdenes. %s\n", o.what, v, dac.now[key] / 256.0, dac.sets[7], out.volumeJson().c_str()); failures++; }
        }
    }
    {   // sube y baja sin que nadie se lo pida: se deja de creer enseguida, sin esperar a que se quede quieto
        FakeVolumes dac;
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-10) && has(out.volumeJson(), "\"confirmed\":true"));
        dac.says = [n = 0](int) mutable { return (++n % 2 ? -5 : -15) * 256; };
        dac.gets = 0;
        CHECK(out.setVolumeDb(-40) && dac.now[key] == -40 * 256 && dac.gets < 10);
    }
    {   // clavado de verdad, y su respuesta tiembla un poco: se nota igual
        FakeVolumes dac;
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-40) && out.setVolumeDb(-10));
        dac.applies = [](int) { return -10 * 256; };
        dac.says = [n = 0](int v) mutable { return v + ++n % 3 - 1; };
        CHECK(!out.setVolumeDb(-40));
    }
    for (const int floor : {-60, -40}) {   // de pronto tarda en llegar, y con eso no se mueve en ninguna comprobación menos la última
        FakeVolumes dac;
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-10) && out.setVolumeDb(0));
        dac.late = 12;
        dac.applies = [&](int v) { return std::max(v, floor * 256); };
        CHECK(out.setVolumeDb(-50) && dac.now[key] == std::max(-50, floor) * 256 && statNum(out.volumeJson(), "currentDb") == std::max(-50, floor));
    }

    // Órdenes al azar. `slack` es lo que se perdona: un paso, o 3 dB en el que no lo dice.
    std::mt19937 r(294);
    const auto rnd = [&](int a, int b) { return a + (int)(r() % (unsigned)(b - a + 1)); };
    const auto next = [&](double& a) { const int how = rnd(0, 5); return a = how == 0 ? -200 : how == 1 ? -rnd(0, 127) : how == 2 ? a : std::clamp(a + rnd(-24, 24) / 2.0, -127.0, 0.0); };
    const auto rounded = [](int v, int q, int way) { return (int)(way > 0 ? std::ceil((double)v / q) : way < 0 ? std::floor((double)v / q) : std::round((double)v / q)) * q; };
    long orders = 0;
    // Obedece y contesta cualquier cosa: nunca se rechaza, y nunca queda más fuerte que lo pedido.
    const char* const answers[] = {"la mitad", "3/4", "el doble", "en 1/256", "corrido", "siempre lo mismo", "satura abajo", "satura arriba", "satura en los dos", "redondea arriba", "redondea abajo", "la orden anterior", "revuelto", "ruido", "oscila", "tarda"};
    for (int k = 0; k < 6400; ++k) {
        const int kind = k % 16, min = -rnd(10, 127) * 256, step = std::array{256, 128, 384, 1, 512}[r() % 5], low = rnd(min, -256), high = rnd(low, 0), off = rnd(-20, 20) * 256, q = rnd(256, 12 * 256);
        const bool master = k % 3 || kind == 15;   // el que tarda, solo con volumen maestro: el DAC de mentira lleva una cuenta para todos
        const Bytes& d = master ? mono : stereo;
        FakeVolumes dac;
        dac.ranges = {{(int16_t)min, 0, (int16_t)step}};
        for (int c : {0, 1, 2}) dac.now[key | c] = high;
        int before = high, loudest = INT32_MIN;
        std::string log;
        dac.applies = [&](int v) { before = dac.now[key | (master ? 0 : 1)]; loudest = std::max(loudest, v); return v; };
        dac.says = [&, bounce = 0](int v) mutable {
            const int out[] = {v / 2, v * 3 / 4, v * 2, v / 256, v + off, high, std::max(v, low), std::min(v, high), std::clamp(v, low, high), rounded(v, q, 1), rounded(v, q, -1), before,
                               min + (int)((unsigned)v * 2654435761u >> 8) % (1 - min), rnd(min, 0), v + ++bounce % 3 - 1, v};
            return std::clamp(out[kind], min, 0);
        };
        if (kind == 15) dac.late = rnd(1, 15);
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        double a = -20;
        for (int i = 0; i < 12; ++i, ++orders) {
            next(a);
            loudest = INT32_MIN;
            const bool ok = out.setVolumeDb(a);
            const int real = kind == 15 ? dac.target : dac.now[key | (master ? 0 : 1)], limit = std::max({(int)std::floor(a * 256 + 0.02), min});
            log += " " + std::to_string(a) + "→" + std::to_string(real / 256.0);
            if (!ok || real > limit || loudest > limit) { fprintf(stderr, "Obedece y contesta %s, desde %.0f de a %d: %s%s\n", answers[kind], min / 256.0, step, ok ? "quedó más fuerte" : "rechazado", log.c_str()); failures++; break; }
        }
    }
    // Contesta la verdad y redondea a pasos que no declara, o no baja de cierto punto: tampoco, y una vez comprobado queda donde se pidió.
    for (int k = 0; k < 4000; ++k) {
        const int min = -rnd(20, 127) * 256, step = std::array{256, 128, 384, 1, 512}[r() % 5], real = rnd(1, 6 * 256), way = k % 3 - 1, floor = k % 2 ? min : rnd(min, -10 * 256);
        FakeVolumes dac;
        dac.ranges = {{(int16_t)min, 0, (int16_t)step}};
        dac.applies = [&](int v) { return std::clamp(rounded(v, real, way), floor, 0); };
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        double a = -20;
        std::string log;
        for (int i = 0; i < 12; ++i, ++orders) {
            next(a);
            const bool ok = out.setVolumeDb(a);
            const int slack = step == 1 ? 768 : step, limit = std::max({(int)std::floor(a * 256 + 0.02), min, dac.applies(min)}) + slack;
            log += " " + std::to_string(a) + "→" + std::to_string(dac.now[key] / 256.0);
            if (!ok || (has(out.volumeJson(), "\"confirmed\":true") && dac.now[key] > limit)) { fprintf(stderr, "Pasos de %d que son de %d (%d), piso %.1f:%s %s\n", step, real, way, floor / 256.0, log.c_str(), out.volumeJson().c_str()); failures++; break; }
        }
    }
    // Contesta la verdad, obedece un rato y se queda clavado, entero o en un canal. Si ya había llegado más abajo y mostró de sobra que
    // contesta la verdad, se dice. Si está en lo más bajo que se le vio, no se distingue de su mínimo sin subirlo: no se avisa, queda
    // donde estaba y se informa en cuánto. En ningún caso se le manda más que lo pedido.
    int caught = 0, silent = 0;
    for (int k = 0; k < 800; ++k) {
        const int step = std::array{256, 128, 1}[k % 3], slack = step == 1 ? 768 : step;
        const bool lowest = k % 2;
        FakeVolumes dac;
        dac.ranges = {{-100 * 256, 0, (int16_t)step}};
        for (int c : {0, 1, 2}) dac.now[key | c] = 0;
        UsbAudioOutput out(-1, stereo.data(), stereo.size(), std::ref(dac));
        bool stuck = false;
        const int channel = k % 8 < 6 ? 0 : 1 + rnd(0, 1);   // 0: los dos
        dac.applies = [&, n = 0](int v) mutable { const int c = 1 + n++ % 2; return stuck && (!channel || c == channel) ? dac.now[key | c] : v; };
        if (!lowest) CHECK(out.setVolumeDb(-3) && out.setVolumeDb(-58));
        double a = 0;
        for (int i = 0, good = rnd(1, 6); i < good; ++i) CHECK(out.setVolumeDb(a = lowest ? a - rnd(1, 9) - 0.5 : -rnd(5, 50) - 0.5 * i));
        stuck = true;
        const int held = std::max(dac.now[key | 1], dac.now[key | 2]), want = held - slack - rnd(1, 40 * 256);
        int loudest = INT32_MIN;
        dac.applies = [&, still = dac.applies](int v) { loudest = std::max(loudest, v); return still(v); };
        const bool ok = out.setVolumeDb(want / 256.0);
        const int real = std::max(dac.now[key | 1], dac.now[key | 2]);
        if (ok != lowest || real != held || loudest > want || statNum(out.volumeJson(), "currentDb") != real / 256.0) { fprintf(stderr, "Clavado en %.1f dB (canal %d%s), se pidió %.1f y se le mandó hasta %.1f: %s\n", held / 256.0, channel, lowest ? ", lo más bajo visto" : "", want / 256.0, loudest / 256.0, out.volumeJson().c_str()); failures++; }
        ++(ok ? silent : caught);
        stuck = false;
        CHECK(out.setVolumeDb(-70) && dac.now[key | 1] == -70 * 256 && has(out.volumeJson(), "\"confirmed\":true"));   // y si se recupera, sigue sirviendo
    }
    // Uno que ya bajó más y ahora no pasa de ahí no está en su piso: falla, si antes demostró de sobra que contesta la verdad.
    {
        FakeVolumes dac;
        UsbAudioOutput out(-1, mono.data(), mono.size(), std::ref(dac));
        dac.applies = [](int v) { return std::max(v, -56 * 256); };
        for (const double v : {-10.0, -50.0, -200.0, -10.0, -200.0, -25.0}) CHECK(out.setVolumeDb(v));   // haber llegado a su piso no le quita crédito
        dac.applies = [](int v) { return std::max(v, -25 * 256); };
        CHECK(!out.setVolumeDb(-45));
    }
    printf("  Volumen del DAC al azar: en %ld órdenes ninguno que obedece se rechaza ni recibe más que lo pedido; %d clavados se notan, y %d en su punto más bajo se quedan ahí\n", orders, caught, silent);
}

// Lo que se oye, en cada instante: un DAC con reloj propio, que aplica tarde, en rampa o a pasos, y contesta congelado, atrasado o en
// otra escala. Entre dos preguntas seguidas pasan 30 ms, lo que Nimbeat espera.
struct SlowVolume {
    int min = -127 * 256, step = 256, lagMs = 0, grain = 0, floor = INT16_MIN;
    double ramp = 0;                    // dB por segundo; 0: de golpe
    bool restarts = false;              // cada orden le vuelve a empezar la espera; si no, las cumple todas en fila
    int freeze = INT32_MAX;             // pregunta desde la que su respuesta no cambia más
    std::function<double(double)> says = [](double v) { return v; };
    bool asked = false;
    double real = -30 * 256, target = real, frozen = 0;
    int now = 0, gets = 0, spent = 0;
    std::deque<std::pair<int, double>> queue;
    std::vector<int> sent;              // lo que se le mandó en esta orden
    double loudest = -1e9;              // y lo más fuerte que sonó
    double lands(double v) const { return std::min(0.0, std::max<double>(floor, grain ? std::ceil(v / grain) * grain : v)); }
    double coming() const { double v = std::max(real, target); for (const auto& q : queue) v = std::max(v, q.second); return v; }
    void run(int ms) {
        for (int i = 0; i < ms; ++i, ++now) {
            while (!queue.empty() && queue.front().first <= now) { target = queue.front().second; queue.pop_front(); }
            real = ramp ? real + std::clamp(target - real, -ramp * 0.256, ramp * 0.256) : target;
            loudest = std::max(loudest, real);
        }
    }
    int operator()(uint8_t type, uint8_t req, uint16_t value, uint16_t, void* data, uint16_t len) {
        if (value >> 8 != 2) return -1;
        auto* b = static_cast<uint8_t*>(data);
        const auto put = [&](int at, int v) { b[at] = (uint8_t)v; b[at + 1] = (uint8_t)(v >> 8); };
        if (type == 0x21) {
            sent.push_back((int16_t)(b[0] | b[1] << 8));
            asked = false;
            if (restarts) queue.clear();
            queue.push_back({now + lagMs, lands(sent.back())});
            run(1);
            return len;
        }
        if (req == 2) { put(0, 1); put(2, min); put(4, 0); put(6, step); return 8; }
        if (asked) { spent += 30; run(30); }
        if (gets++ < freeze) frozen = real;
        put(0, (int)std::clamp(std::round(says(frozen)), (double)min, 0.0));
        asked = true;
        return 2;
    }
};

// La regla de seguridad de D-294: al bajar la barra no se manda nunca más que lo último que se mandó, ni al subirla más que lo pedido,
// y el volumen de verdad no pasa del que había en ningún momento, conteste lo que conteste el DAC. Y una orden no tarda más de 2 s.
static void testUsbVolumeNeverRises() {
    const Parts p{true};
    const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
    std::mt19937 r(2940);
    const auto rnd = [&](int a, int b) { return a + (int)(r() % (unsigned)(b - a + 1)); };
    long orders = 0, transfers = 0, late = 0;
    int slowest = 0, refused = 0;
    const int kSlowest = 2030;   // 2 s, y la primera pregunta de una comprobación, que va enseguida de otra
    const char* const kinds[] = {"tarda", "se congela", "rampa y piso", "tarda y contesta en otra escala", "tarda, en rampa, con piso y a pasos", "se congela y tarda"};
    for (int k = 0; k < 3000; ++k) {
        const int kind = k % 6;
        SlowVolume dac;
        dac.step = std::array{256, 128, 1, 512}[r() % 4];
        dac.restarts = r() % 2;
        if (kind != 1 && kind != 2) dac.lagMs = std::array{170, 250, 400}[r() % 3];
        if (kind == 1 || kind == 5) dac.freeze = rnd(5, 150);
        if (kind == 2 || kind == 4) dac.ramp = rnd(5, 30), dac.floor = -rnd(25, 55) * 256;
        if (kind == 3) { const double scale = std::array{0.5, 1.0, 1.5}[r() % 3], off = rnd(0, 12) * 256; dac.says = [=](double v) { return v * scale + off; }; }
        if (kind == 4) dac.grain = rnd(1, 4) * 128;
        dac.real = dac.target = dac.lands(dac.real);
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        double at = -30;
        int last = INT32_MAX;
        std::string log;
        const auto order = [&](double db) {
            const bool down = db <= at;
            const double before = dac.coming(), allowed = std::max(before, dac.lands(db * 256));
            if (log.size() > 400) log.erase(0, 100);
            const int cap = std::min((int)std::floor(db * 256), down ? last : INT32_MAX);
            dac.sent.clear();
            dac.spent = 0;
            dac.loudest = -1e9;
            const bool ok = out.setVolumeDb(db);
            slowest = std::max(slowest, dac.spent);
            const int most = dac.sent.empty() ? INT32_MAX : *std::max_element(dac.sent.begin(), dac.sent.end());
            log += " " + std::to_string(db) + "→" + std::to_string(most / 256.0);
            const bool safe = most <= cap && dac.loudest <= allowed + 0.01 && dac.spent <= kSlowest;
            if (!safe) { fprintf(stderr, "%s (paso %d, tarda %d ms): de más fuerte %.1f a %.1f dB; %d ms.%s\n", kinds[kind], dac.step, dac.lagMs, allowed / 256, dac.loudest / 256, dac.spent, log.c_str()); failures++; }
            // Lo que aún no aplicó de una orden tampoco puede ser más fuerte.
            if (dac.coming() > allowed + 0.01) { fprintf(stderr, "%s: le queda por aplicar %.1f dB, más que %.1f\n", kinds[kind], dac.coming() / 256, allowed / 256); failures++; }
            last = dac.sent.back();
            at = db;
            ++orders;
            transfers += (long)dac.sent.size();
            late += dac.sent.size() > 1;
            refused += !ok;
            // El que obedece no se rechaza; de uno que se congela no se puede saber.
            if (!ok && dac.freeze == INT32_MAX) { fprintf(stderr, "%s (paso %d, tarda %d ms, %.0f dB/s, piso %.0f): rechazado.%s\n", kinds[kind], dac.step, dac.lagMs, dac.ramp, dac.floor / 256.0, log.c_str()); failures++; }
            return safe;
        };
        bool safe = true;
        for (int i = 0; safe && i < 8; ++i) {   // arrastres: la barra corre mientras se atiende la orden anterior, y gana la última
            const double from = at, to = -rnd(0, 260) / 4.0;
            const int start = dac.now, length = rnd(150, 2500);
            for (bool end = false; safe && !end;) {
                dac.run(8);
                end = dac.now - start >= length;
                safe = order(end ? to : std::round((from + (to - from) * (dac.now - start) / length) * 4) / 4);
            }
            dac.run(rnd(0, 1) ? rnd(0, 3000) : 0);
        }
    }
    {   // Un envío que falla mientras se busca no deja el volumen más bajo que lo pedido: al repetir la orden vuelve a pedirse entero.
        SlowVolume dac;
        int fail = -1;
        UsbAudioOutput out(-1, d.data(), d.size(), [&](uint8_t t, uint8_t q, uint16_t v, uint16_t i, void* x, uint16_t l) { return t == 0x21 && fail-- == 0 ? -1 : dac(t, q, v, i, x, l); });
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-10));
        dac.freeze = 0;
        fail = 1;
        CHECK(!out.setVolumeDb(-20));
        dac.freeze = INT32_MAX;
        dac.sent.clear();
        CHECK(out.setVolumeDb(-20) && dac.sent.front() == -20 * 256 && dac.sent.back() == -20 * 256);
    }
    // Dos salidas se reparten los 2 s: la primera no se lleva el tiempo de la segunda, y con poco tiempo no se saca una conclusión.
    const Bytes two = p.device({p.in(2, 0x0101), p.volume(7, 2), p.volume(12, 2), p.out(8, 0x0302, 7), p.out(9, 0x0301, 12)}, {2});
    const auto pair = [](SlowVolume& a, SlowVolume& b) { return [&](uint8_t t, uint8_t q, uint16_t v, uint16_t i, void* x, uint16_t l) { return i >> 8 == 7 ? a(t, q, v, i, x, l) : b(t, q, v, i, x, l); }; };
    {   // la primera baja muy despacio, y la segunda se quedó clavada
        SlowVolume slow, stuck;
        UsbAudioOutput out(-1, two.data(), two.size(), pair(slow, stuck));
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-10));
        slow.ramp = 5;
        stuck.freeze = 0;
        CHECK(!out.setVolumeDb(-45) && slow.sent.back() == -45 * 256 && stuck.sent.back() == -45 * 256);
    }
    {   // las dos tardan 400 ms: se guarda tiempo para esperarlas
        SlowVolume a, b;
        for (SlowVolume* x : {&a, &b}) x->step = 128;
        UsbAudioOutput out(-1, two.data(), two.size(), pair(a, b));
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-20));
        for (SlowVolume* x : {&a, &b}) x->lagMs = 400, x->restarts = true;
        CHECK(out.setVolumeDb(-21.5) && has(out.volumeJson(), "\"confirmed\":true") && a.real == -21.5 * 256 && b.real == a.real);
    }
    {   // redondean hacia arriba a 6 dB: no alcanza para saberlo en −31, y no se toma −30 por su mínimo
        SlowVolume a, b;
        for (SlowVolume* x : {&a, &b}) x->step = 128, x->grain = 6 * 256;
        UsbAudioOutput out(-1, two.data(), two.size(), pair(a, b));
        for (const double v : {-12.0, -24.0, -31.0, -33.0}) CHECK(out.setVolumeDb(v));
        CHECK(a.real == -36 * 256);
    }
    {   // Se tomó por mínimo un punto en el que se había quedado clavado; al llegar más abajo se olvida, y se le vuelve a buscar.
        SlowVolume dac;
        dac.step = 128;
        dac.grain = 6 * 256;
        UsbAudioOutput out(-1, d.data(), d.size(), std::ref(dac));
        CHECK(out.setVolumeDb(-6) && out.setVolumeDb(-12));
        dac.freeze = 0;
        CHECK(out.setVolumeDb(-20) && statNum(out.volumeJson(), "currentDb") == -12);
        dac.freeze = INT32_MAX;
        CHECK(out.setVolumeDb(-30) && out.setVolumeDb(-31) && dac.real == -36 * 256);
    }
    CHECK(slowest <= kSlowest && late > 0 && refused < orders / 100);
    printf("  Volumen del DAC en cada instante: %ld órdenes y %ld transferencias a DAC lentos, en rampa, congelados o en otra escala; ninguna pasa de lo que había ni de lo pedido, y la más larga tarda %.1f s\n", orders, transfers, slowest / 1000.0);
}

// Detener no espera a que se termine de comprobar el volumen (D-293).
static void testStopCutsTheVolumeCheck() {
    const std::string song = makeFlac("sv_16", refSignal(48000 * 20, 2, 16, 48000), 48000, 16);
    const Parts p{false};
    const Bytes d = p.device({p.in(2, 0x0101), p.volume(7, 2, false), p.out(8, 0x0302, 7)}, {2});
    const FakeModel m{"volumen", {{16, 2, {48000}}}, false, false, 1, false, {}, 1, 1, -1, {7}};
    double slowest = 0;
    for (const bool stuck : {true, false}) {   // clavado, o moviéndose sin parar
        FakeVolumes dac;
        dac.v2 = false;
        for (int c : {1, 2}) dac.now[7 << 8 | c] = -30 * 256;
        UsbBench b(song, m);
        fakeUsb.volume = std::ref(dac);
        fakeUsb.impatient = true;
        b.usb = std::make_unique<UsbAudioOutput>(b.fd, d.data(), d.size());
        CHECK(b.start() && b.usb->setVolumeDb(-3) && has(b.usb->volumeJson(), "\"confirmed\":true"));
        std::atomic<int> reads{0};
        dac.applies = [&](int) { return -3 * 256; };
        dac.says = [&](int) { const int n = ++reads; return stuck ? -3 * 256 : -4 * 256 - std::min(n, 400) * 8; };
        std::mutex lock;   // el de nativeStop
        std::atomic<bool> ok{false};
        std::thread t([&] { std::lock_guard<std::mutex> g(lock); ok = b.usb->setVolumeDb(-60); });
        CHECK(until([&] { return reads >= 12; }));
        b.e.hurryUp();   // lo que hace nativeStop antes de pedir el candado
        slowest = std::max(slowest, timed("Detener mientras se comprueba el volumen", 1000, [&] { std::lock_guard<std::mutex> g(lock); b.usb->stop(); }));
        t.join();
        CHECK(ok);   // no es un rechazo: nadie llegó a saber en cuánto quedó
        CHECK(has(b.usb->volumeJson(), "\"confirmed\":false"));
        // Una orden que entra con Detener ya pedido se manda, y no se comprueba.
        const int before = reads;
        dac.sets.clear();
        CHECK(b.usb->setVolumeDb(-50) && dac.sets[7] == 2 && reads == before);
        b.e.stop();
    }
    {   // Con dos salidas y Detener ya pedido, la segunda ni se manda: cada orden a un DAC mudo cuesta 1 s.
        const Bytes two = p.device({p.in(2, 0x0101), p.volume(7, 2), p.volume(12, 2), p.out(8, 0x0302, 7), p.out(9, 0x0301, 12)}, {2});
        const FakeModel m2{"dos salidas", {{16, 2, {48000}}}, false, false, 1, false, {}, 1, 1, -1, {7, 12}};
        FakeVolumes dac;
        dac.v2 = false;
        UsbBench b(song, m2);
        fakeUsb.volume = std::ref(dac);
        b.usb = std::make_unique<UsbAudioOutput>(b.fd, two.data(), two.size());
        CHECK(b.start() && b.usb->setVolumeDb(-3) && has(b.usb->volumeJson(), "\"confirmed\":true") && dac.sets[7] == 1 && dac.sets[12] == 1);
        b.e.hurryUp();
        CHECK(b.usb->setVolumeDb(-20) && dac.sets[7] == 2 && dac.sets[12] == 1 && has(b.usb->volumeJson(), "\"confirmed\":false"));
        b.usb->stop();
        b.e.stop();
    }
    {   // Detener mientras se busca más abajo: ni siquiera se le vuelve a mandar lo pedido, que con un DAC mudo cuesta otro segundo.
        const Bytes one = p.device({p.in(2, 0x0101), p.volume(7, 2), p.out(8, 0x0302, 7)}, {2});
        FakeVolumes dac;
        dac.v2 = false;
        UsbBench b(song, m);
        fakeUsb.volume = std::ref(dac);
        b.usb = std::make_unique<UsbAudioOutput>(b.fd, one.data(), one.size());
        CHECK(b.start() && b.usb->setVolumeDb(-50) && b.usb->setVolumeDb(-3));
        dac.applies = [&](int v) { if (v < -20 * 256) b.e.hurryUp(); return -3 * 256; };
        CHECK(b.usb->setVolumeDb(-20) && dac.sets[7] == 4);   // las dos de antes, la pedida y la más baja
        b.usb->stop();
        b.e.stop();
    }
    {   // Uno lento en contestar y que se congela: el tope de 2 s es de reloj, no de preguntas.
        SlowVolume dac;
        const auto slow = [&](uint8_t t, uint8_t q, uint16_t v, uint16_t i, void* x, uint16_t l) { std::this_thread::sleep_for(std::chrono::milliseconds(100)); return dac(t, q, v, i, x, l); };
        const Parts p2{true};
        const Bytes one = p2.device({p2.in(2, 0x0101), p2.volume(7, 2), p2.out(8, 0x0302, 7)}, {2});
        UsbAudioOutput out(-1, one.data(), one.size(), slow);
        CHECK(out.setVolumeDb(-50) && out.setVolumeDb(-10));
        dac.freeze = 0;
        timed("Comprobar el volumen de un DAC lento", 2600, [&] { CHECK(!out.setVolumeDb(-40)); });   // y alcanza para notar que no se movió
        CHECK(dac.sent.back() == -40 * 256 && has(out.volumeJson(), "\"confirmed\":false"));
    }
    printf("  Detener mientras se comprueba el volumen del DAC: %.0f ms\n", slowest);
}

// ---------------------------------------------------------------- D-295: callado es callado

static void testSilence(int dsf) {
    const int rate = 48000;
    const auto ref = refSignal(rate * 3, 2, 24, rate);
    const std::string song = makeFlac("mu_24", ref, rate, 24);
    std::string err;
    auto openIt = [&](Engine& e, const std::string& path) {
        const int fd = open(path.c_str(), O_RDONLY);
        e.openFile(fd, 1);
        close(fd);
        CHECK(e.prepare(DsdMode::DoP, err));
        e.setOutputBits(24);
    };
    auto pull = [](Engine& e, size_t frames) {
        CHECK(until([&] { const std::string st = e.statsJson(); return statNum(st, "buffered") >= frames || has(st, "\"eof\":true"); }));
        std::vector<int32_t> v(frames * 2, 1); 
        v.resize(e.pull(v.data(), frames) * 2);
        return v;
    };
    auto zeros = [](const std::vector<int32_t>& v, size_t from = 0) { return std::count_if(v.begin() + (long)std::min(from, v.size()), v.end(), [](int32_t x) { return x != 0; }); };
    const size_t ramp = rate / 100;

    // El hallazgo de la auditoría: con el volumen en 0 el dither dejaba una de cada cuatro muestras distinta de cero.
    for (const bool eq : {false, true}) {
        Engine e;
        openIt(e, song);
        if (eq) { e.setDsp(eqOf({{EqType::Peak, 1000, 6, 1}}, -3)); e.setReplayGain(1, -4, false); }
        pull(e, 4800);
        e.setVolume(0);
        const auto fade = pull(e, ramp);
        CHECK(zeros(fade) > (long)ramp);   // baja de a poco, sin un clic
        CHECK(zeros(pull(e, rate)) == 0);
    }
    {   // desde el primer cuadro
        Engine e;
        openIt(e, song);
        Engine quiet;
        quiet.setVolume(0);
        openIt(quiet, song);
        CHECK(zeros(pull(quiet, rate)) == 0);
    }
    // setMuted con el volumen al 100 % (el que lleva el DAC): baja en 10 ms, ceros, la música sigue corriendo y al volver sale intacta.
    {
        Engine e;
        openIt(e, song);
        CHECK(sameWire(pull(e, 4800), slice(ref, 0, 4800), 24, 0, "Antes de callar"));
        CHECK(has(e.signalJson(e.source()), "\"processing\":[]"));
        e.setMuted(true);
        CHECK(has(e.signalJson(e.source()), "\"processing\":[\"mute\"]") && has(e.statsJson(), "\"muted\":true"));
        const auto fade = pull(e, ramp);
        double jump = 0;
        for (size_t i = 0; i < fade.size(); ++i) jump = std::max(jump, fabs(fade[i] / 2147483648.0) - fabs(ref[4800 * 2 + i] / 8388608.0) * (1 - (i / 2) / (double)ramp));
        CHECK(jump < 1e-3);
        CHECK(zeros(pull(e, 9600)) == 0);
        CHECK(fabs(statNum(e.statsJson(), "position") - (4800.0 + ramp + 9600) / rate) < 1e-9);
        e.setPaused(true);          // pausar y seguir no lo despierta
        pull(e, 480);
        e.setPaused(false);
        CHECK(zeros(pull(e, 4800)) == 0);
        CHECK(e.seek(1, 1.0));      // ni un salto
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
        CHECK(zeros(pull(e, 4800)) == 0);
        e.setMuted(false);
        const size_t back = rate + 4800;
        const auto rise = pull(e, ramp);
        CHECK(abs(rise[0]) < abs(ref[2 * back] * 256) / 100 + 1024);
        CHECK(sameWire(pull(e, 9600), slice(ref, back + ramp, 9600), 24, 0, "Al volver"));
    }
    // Callado antes de abrir: ni un cuadro de música.
    {
        Engine e;
        e.setMuted(true);
        openIt(e, song);
        CHECK(zeros(pull(e, 9600)) == 0);
        e.setVolume(0.5);           // el volumen que se ponga mientras tanto espera
        CHECK(zeros(pull(e, 4800)) == 0);
    }
    // DSD: el silencio de su formato, con los marcadores DoP en su turno. Al volver sigue donde iba, desde un cuadro entero.
    for (const DsdMode mode : {DsdMode::DoP, DsdMode::NativeMsbFirst}) {
        const bool dop = mode == DsdMode::DoP;
        Engine e;
        lseek(dsf, 0, SEEK_SET);
        e.openFile(dsf, 1);
        CHECK(e.prepare(mode, err));
        std::vector<int32_t> all;
        const size_t parts[] = {101, 203, 97};
        for (int k = 0; k < 3; ++k) {
            e.setMuted(k == 1);
            CHECK(has(e.signalJson(e.source()), "\"mute\"") == (k == 1));
            const auto v = pull(e, parts[k]);
            CHECK(v.size() == parts[k] * 2);
            all.insert(all.end(), v.begin(), v.end());
        }
        CHECK(has(e.signalJson(e.source()), "\"processing\":[]"));
        size_t bad = 0;
        for (size_t f = 0; f < all.size() / 2; ++f)
            for (int c = 0; c < 2; ++c) {
                const bool quiet = f >= 101 && f < 304;
                const uint32_t v = (uint32_t)all[2 * f + c];
                bad += dop ? v != ((uint32_t)(f % 2 ? 0xFA : 0x05) << 24 | (quiet ? 0x696900u : (uint32_t)dsdByte(c, 2 * f) << 16 | (uint32_t)dsdByte(c, 2 * f + 1) << 8))
                           : v != (quiet ? 0x69696969u : (uint32_t)(dsdByte(c, 4 * f) | dsdByte(c, 4 * f + 1) << 8 | dsdByte(c, 4 * f + 2) << 16 | (uint32_t)dsdByte(c, 4 * f + 3) << 24));
            }
        CHECK(bad == 0);
    }
    printf("  Silencio: con ganancia 0 y al callar, ceros exactos tras 10 ms; en DoP y DSD nativo, su silencio con los marcadores en orden\n");
}

// ---------------------------------------------------------------- D-296: un salto que no se logra

// Lo que se oye después de un salto es siempre lo de la posición que se informa, llegue el archivo hasta ahí o no.
static void testPositionTellsTheTruth() {
    const int rate = 44100;
    const size_t frames = rate * 12;
    const auto ref = refSignal(frames, 2, 16, rate);
    writeFile(tmpDir + "/pt.wav", makeWav(ref, 2, rate, 16));
    std::map<std::string, std::string> files;
    for (const char* args : {"flac -c:a flac", "tta -c:a tta", "wv -c:a wavpack", "aiff -f aiff", "w64 -f w64"}) {
        const std::string a = args, ext = a.substr(0, a.find(' '));
        CHECK(ffmpegConvert(tmpDir + "/pt.wav", tmpDir + "/pt." + ext, a.substr(ext.size() + 1)));
        files[ext] = tmpDir + "/pt." + ext;
    }
    files["wav"] = tmpDir + "/pt.wav";
    for (const auto& [name, fd] : {std::pair{"dsf", makeDsf(4096 * 1000)}, std::pair{"dff", makeDff(4096 * 1000)}}) {
        std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END));
        CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
        close(fd);
        files[name] = tmpDir + "/pt." + name;
        writeFile(files[name], raw);
    }
    int missed = 0, heard = 0, ended = 0;
    for (const auto& [ext, whole] : files) {
        const bool dsd = ext[0] == 'd', stays = ext != "flac" && ext != "wv";   // esos dos, cortados, llegan al punto y avisan que están incompletos
        for (const bool cut : {false, true}) {
            const std::string path = cut ? cutFile(whole, 0.55, "pt_cut." + ext) : whole;
            for (const double to : {0.2, 0.7, 0.9, 0.97, 0.99}) for (const bool before : {false, true}) {
                Engine e;
                const int fd = open(path.c_str(), O_RDONLY);
                e.openFile(fd, 1);
                close(fd);
                const double total = dsd ? e.source().totalFrames * 8.0 / e.source().sampleRate : (double)e.source().totalFrames / rate;
                const double asked = total * to + 0.0137;   // el patrón de los DSD se repite: que no caiga en el mismo punto
                std::string err;
                bool said = true;
                std::vector<int32_t> b(2048);
                const auto ready = [&] { CHECK(until([&] { const std::string st = e.statsJson(); return statNum(st, "buffered") >= 1024 || has(st, "\"eof\":true"); })); };
                if (before) said = e.seek(1, asked);
                CHECK(e.prepare(DsdMode::DoP, err));
                if (!before) {
                    ready();
                    e.pull(b.data(), 1024);
                    CHECK(e.seek(1, asked));
                    CHECK(until([&] { e.pull(b.data(), 0); return has(e.statsJson(), "\"seeking\":false"); }));
                    e.pull(b.data(), 0);   // lo de antes del salto se descarta
                }
                // Un bloque y los que siguen: lo que se oye es lo de la posición que se dice, y no se acaba enseguida.
                size_t got = 0, bad = 0, first = 0;
                std::string st;
                for (int block = 0; block < 12; ++block) {
                    ready();
                    const size_t n = e.pull(b.data(), 1024), from = got;
                    const std::string now = e.statsJson();
                    const size_t start = (size_t)std::llround(statNum(now, "position") * statNum(now, "wireRate") - (double)n);
                    if (!block) { first = start; st = now; }
                    bad += n && start != first + from;
                    for (size_t f = 0; f < n; ++f)
                        for (int c = 0; c < 2; ++c) {
                            const uint32_t v = (uint32_t)b[2 * f + c];
                            const size_t k = start + f;
                            if (dsd) bad += (v & 0xFFFFFF) != ((uint32_t)dsdByte(c, 2 * k) << 16 | (uint32_t)dsdByte(c, 2 * k + 1) << 8);
                            else if (from + f >= (size_t)rate / 100) bad += (int32_t)v >> 16 != ref[2 * k + c];   // antes, la rampa del salto
                        }
                    got += n;
                    if (n < 1024) break;
                }
                const double wire = statNum(st, "wireRate");
                const double landed = first / wire;
                const bool there = std::fabs(asked - landed) < 1e-3;
                missed += !there; heard += got > 0; ended += got == 0;
                // Quedarse sin audio solo vale en los últimos 2 s, o en uno que ya se sabe cortado ahí y lo avisa.
                const bool plays = got == 12 * 1024 || (there && (asked >= total - 2 || (cut && !stays && interruptedIn(st) != "")));
                // Si no quedó donde se pidió: antes de abrir se dice, y sonando se cuenta y la canción sigue donde iba.
                bool ok = !bad && (there || (before ? !said && landed < 1e-3 : statNum(st, "missedSeeks") == 1 && landed < 1)) && plays && (cut || there);
                if (!ok) { fprintf(stderr, "%s%s, salto al %.0f %% %s: se pidió %.3f s, dice %.3f s; %zu cuadros, %zu distintos\n", ext.c_str(), cut ? " cortado" : "", to * 100, before ? "antes de abrir" : "sonando", asked, landed, got, bad); failures++; }
            }
        }
    }
    printf("  Saltos: lo que se oye es lo de la posición que se dice, en %zu formatos enteros y cortados (%d con audio); %d no se lograron y la canción siguió donde iba, y %d terminaron cerca del final o avisando\n", files.size(), heard, missed, ended);
}

// Un DAC viejo que declara el paquete justo (192 bytes: 48 cuadros de 16 bits por milisegundo). Si no pide ajustes de ritmo, cabe.
static void testUsbTightPacket() {
    const auto ref = refSignal(9000, 2, 16, 48000);
    const std::string at48 = makeFlac("tp_48", ref, 48000, 16), at44 = makeFlac("tp_44", refSignal(9000, 2, 16, 44100), 44100, 16);
    for (const bool uac2 : {false, true}) for (const bool mic : {false, true}) {   // también un adaptador con micrófono
        const int packet = uac2 ? 24 : 192;
        FakeModel m{"paquete justo", {{16, 2, {48000}, false, packet}}, uac2, false, 1, mic};
        const CableRun r = playToDac(m, {at48});
        if (!(r.error.empty() && r.rate == 48000 && cableError(r.samples, scaled(ref, 16), 16).same)) { fprintf(stderr, "UAC%d, micrófono %d: %s\n", 1 + uac2, mic, r.error.c_str()); failures++; }
        // 44,1 kHz da 44 y 45 cuadros por paquete: con sitio para 44 no cabe, y con 45 sí.
        FakeModel k{"44,1 kHz", {{16, 2, {44100}, false, uac2 ? 20 : 176}}, uac2, false, 1, mic};
        const std::string no = playToDac(k, {at44}).error;
        k.alts[0].packet = uac2 ? 24 : 180;
        CHECK(!no.empty() && playToDac(k, {at44}).error.empty());
        // El motivo dice la verdad: lo anuncia, y lo que no alcanza es el paquete.
        if (!has(no, "\"reason\":\"packet\"") || !has(no, "44100") || has(no, "no anuncia")) { fprintf(stderr, "Motivo: %s\n", no.c_str()); failures++; }
    }
    // Uno con reloj propio puede pedir un cuadro de más: ahí el paquete justo no alcanza.
    FakeModel own{"paquete justo con reloj propio", {{16, 2, {48000}, false, 24}}};
    own.feedback = true;
    const std::string e = playToDac(own, {at48}).error;
    CHECK(has(e, "\"reason\":\"packet\"") && has(e, "48000"));
    // Con otra frecuencia que sí cabe, se convierte a esa.
    own.alts[0].rates = {44100, 48000};
    CHECK(playToDac(own, {at48}).error.empty() && playToDac(own, {at48}).rate == 44100);
    CHECK(has(playToDac(FakeModel{"nada", {}}, {at48}).error, "noPcm"));
    // Un archivo sin frecuencia no divide por cero.
    SourceFormat odd;
    odd.channels = 2;
    odd.bitsPerSample = 16;
    OutputCaps caps;
    CHECK(wireFor(odd, DsdMode::DoP, caps).refused);
    caps.dac = true;
    caps.formats = {{44100, 16}, {48000, 24}};
    CHECK(wireFor(odd, DsdMode::DoP, caps).refused);
    caps.dac = false;
    caps.rates = {44100, 48000};
    CHECK(wireFor(odd, DsdMode::DoP, caps).refused);
    CHECK(has(Engine::refusalJson(odd, caps), "no dice su frecuencia"));
    odd.kind = StreamKind::Dsd;
    caps.dsdToPcm = true;
    CHECK(wireFor(odd, DsdMode::DoP, caps).refused);
    printf("  Paquete USB justo: suena si el DAC no pide ajustes de ritmo, y si no alcanza el motivo es ese\n");
}

// El adaptador TTGK Hi-MAX (3302:12ca) con el que prueba el usuario, según el informe de su teléfono: dos micrófonos y la
// reproducción por la terminal 14. Tiene tres unidades de volumen; de la 3 se sabe que es de un solo canal, −24 a 0 dB de a 1,5, y
// que Nimbeat la usaba. De las otras dos no se sabe nada: `playback` y `other` son las que se quieran probar.
static FakeModel hiMax(const Bytes& playback, const Bytes& other, uint8_t from, std::vector<uint8_t> volumes, bool micFirst = true) {
    const Bytes mic = {14, 0x24, 6, 3, 1, 0, 0, 0, 0, 0x0F, 0, 0, 0, 0};   // canal 1 y nada más
    const std::vector<uint32_t> rates = {44100, 48000, 96000, 192000, 384000};
    FakeModel m{"Hi-MAX", {{16, 2, rates, false, 248}, {24, 3, rates, false, 372}, {32, 4, rates, false, 496}}};
    Bytes& d = m.raw;
    auto add = [&](const Bytes& b) { d.insert(d.end(), b.begin(), b.end()); };
    add({18, 1, 0, 2, 0xEF, 2, 1, 64, 0x02, 0x33, 0xCA, 0x12, 0, 1, 1, 2, 3, 1, 9, 2, 0, 0, 3, 1, 0, 0x80, 50, 9, 4, 0, 0, 0, 1, 1, 0x20, 0, 9, 0x24, 1, 0, 2, 4, 0, 0, 0});
    add({8, 0x24, 0x0A, 27, 1, 7, 0, 0, 8, 0x24, 0x0A, 30, 1, 7, 0, 0});
    add({17, 0x24, 2, 1, 0x01, 0x02, 0, 27, 1, 0, 0, 0, 0, 0, 0, 0, 0});
    if (micFirst) add(mic);
    add({17, 0x24, 2, 34, 0x01, 0x02, 0, 27, 1, 0, 0, 0, 0, 0, 0, 0, 0});
    add(other);
    add({17, 0x24, 2, 14, 0x01, 0x01, 0, 30, 2, 3, 0, 0, 0, 0, 0, 0, 0});
    add(playback);
    if (!micFirst) add(mic);
    add({12, 0x24, 3, 2, 0x01, 0x01, 0, 3, 27, 0, 0, 0});                    // hacia el teléfono: la terminal 2 de la captura
    add({12, 0x24, 3, 16, 0x02, 0x03, 0, from, 30, 0, 0, 0});               // los audífonos
    add({9, 4, 1, 0, 0, 1, 2, 0x20, 0});
    for (int a : {1, 2}) add({9, 4, 1, (uint8_t)a, 1, 1, 2, 0x20, 0, 16, 0x24, 1, 2, 0, 1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 6, 0x24, 2, 1, (uint8_t)(a + 1), (uint8_t)(8 * a + 8),
                              7, 5, 0x81, 0x05, 100, 0, 4, 8, 0x25, 1, 0, 0, 0, 0, 0});
    add({9, 4, 2, 0, 0, 1, 2, 0x20, 0});
    for (int a : {1, 2, 3}) add({9, 4, 2, (uint8_t)a, 1, 1, 2, 0x20, 0, 16, 0x24, 1, 14, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0, 6, 0x24, 2, 1, (uint8_t)(a + 1), (uint8_t)(8 * a + 8),
                                 7, 5, 0x07, 0x09, (uint8_t)(124 * (a + 1)), (uint8_t)(124 * (a + 1) >> 8), 1, 8, 0x25, 1, 0, 0, 0, 0, 0});
    m.interface = 2; m.endpoint = 7; m.clock = 30; m.volumes = std::move(volumes);
    return m;
}

static void testHiMax() {
    // Una unidad con volumen maestro, por canal (los que se digan) o sin volumen (solo silencio).
    auto unit = [](uint8_t id, uint8_t from, bool master, bool left, bool right) {
        auto c = [](bool on) { return (uint8_t)(on ? 0x0F : 0x03); };
        return Bytes{18, 0x24, 6, id, from, c(master), 0, 0, 0, c(left), 0, 0, 0, c(right), 0, 0, 0, 0};
    };
    const Bytes mic2 = {14, 0x24, 6, 4, 34, 0, 0, 0, 0, 0x0F, 0, 0, 0, 0};
    struct Case { const char* what; FakeModel m; int unit, channels; };
    std::vector<Case> cases;
    for (const bool micFirst : {true, false}) {
        cases.push_back({"reproducción sin volumen", hiMax(unit(15, 14, false, false, false), mic2, 15, {3, 4, 15}, micFirst), 0, 0});
        cases.push_back({"reproducción con maestro", hiMax(unit(15, 14, true, false, false), mic2, 15, {3, 4, 15}, micFirst), 15, 1});
        cases.push_back({"reproducción por canal", hiMax(unit(15, 14, false, true, true), mic2, 15, {3, 4, 15}, micFirst), 15, 2});
        cases.push_back({"reproducción con volumen en un solo canal", hiMax(unit(15, 14, false, true, false), mic2, 15, {3, 4, 15}, micFirst), 0, 0});
        cases.push_back({"la salida no pasa por ninguna", hiMax(mic2, unit(15, 34, false, false, false), 14, {3, 4, 15}, micFirst), 0, 0});
        cases.push_back({"dos en fila, la primera de un canal", hiMax(unit(15, 14, false, true, false), unit(17, 15, true, false, false), 17, {3, 15, 17}, micFirst), 17, 1});
        cases.push_back({"el recorrido roto, y solo la del micrófono tiene volumen", hiMax(unit(15, 99, false, false, false), mic2, 15, {3, 4, 15}, micFirst), 0, 0});
        cases.push_back({"el recorrido roto, y la de reproducción con maestro", hiMax(unit(15, 99, true, false, false), mic2, 15, {3, 4, 15}, micFirst), 15, 1});
    }
    for (const Case& c : cases) {
        const int fd = open("/dev/null", O_RDONLY);
        fakeUsb.plug(c.m, fd);
        FakeVolumes dac;
        dac.ranges = {{-24 * 256, 0, 384}};
        fakeUsb.volume = std::ref(dac);
        UsbAudioOutput out(fd, c.m.raw.data(), c.m.raw.size());
        const std::string v = out.volumeJson(), rep = out.reportJson();
        bool ok = out.hasVolume() == (c.unit != 0) && (!c.unit || (statNum(v, "unit") == c.unit && statNum(v, "channels") == c.channels));
        for (const double db : {0.0, -10.0, -30.0, -200.0}) ok &= out.setVolumeDb(db) == (c.unit != 0);
        for (const auto& [u, n] : dac.sets) ok &= u == c.unit;   // ni una orden a otra: menos que nunca a un micrófono
        ok &= !c.unit || dac.now[c.unit << 8 | (c.channels == 1 ? 0 : 1)] == -24 * 256;
        // El informe de Diagnóstico trae el recorrido entero, para poder ver un caso así sin tener el DAC.
        ok &= has(rep, "{\"id\":3,\"source\":1,\"volumeChannels\":[1],\"playback\":false}") && has(rep, "\"outputTerminals\":[{\"id\":2,\"type\":\"0101\",\"source\":3},{\"id\":16,\"type\":\"0302\",\"source\":");
        if (c.unit) ok &= has(rep, ("{\"id\":" + std::to_string(c.unit) + ",").c_str()) && has(rep, "\"playback\":true") == !strstr(c.what, "roto");
        if (!ok) { fprintf(stderr, "Hi-MAX, %s: %s\n%s\n", c.what, v.c_str(), rep.c_str()); failures++; }
        fakeUsb.fd = -1;
        close(fd);
    }
    // Qué formato recibe cada canción (D-292): no tiene 88,2 ni 176,4 kHz.
    const FakeModel dac = hiMax(unit(15, 14, false, false, false), mic2, 15, {});
    const std::string dsf = tmpDir + "/hm.dsf", mp3 = tmpDir + "/hm.mp3";
    {
        const int fd = makeDsf(4096 * 40);
        std::vector<uint8_t> raw((size_t)lseek(fd, 0, SEEK_END));
        CHECK(pread(fd, raw.data(), raw.size(), 0) == (ssize_t)raw.size());
        close(fd);
        writeFile(dsf, raw);
        writeFile(tmpDir + "/hm.wav", makeWav(refSignal(22050, 2, 16, 44100), 2, 44100, 16));
        CHECK(ffmpegConvert(tmpDir + "/hm.wav", mp3, "-c:a libmp3lame -b:a 192k"));
    }
    struct Row { const char* what; std::string path; CableWay way; int bits; uint32_t rate; const char* processing; };
    std::vector<Row> rows = {{"MP3 44,1", mp3, {}, 32, 44100, ""}, {"DSD64 a PCM", dsf, {.dsdToPcm = true}, 24, 96000, "\"conversion\",\"bits\""}};
    std::map<std::string, std::vector<int32_t>> refs;
    for (const uint32_t rate : {44100u, 48000u, 88200u, 96000u, 176400u, 192000u, 384000u}) for (const int bits : {16, 24}) {
        const bool has = rate != 88200 && rate != 176400;
        const std::string name = "hm_" + std::to_string(rate) + "_" + std::to_string(bits);
        const auto ref = refSignal(9000, 2, bits, (int)rate);
        rows.push_back({"FLAC", makeFlac(name, ref, (int)rate, bits), {}, has ? bits : 24, has ? rate : rate == 88200 ? 96000 : 192000, has ? "" : "\"conversion\",\"bits\""});
        if (has) refs[rows.back().path] = ref;
    }
    for (const Row& r : rows) {
        const CableRun c = playToDac(dac, {r.path}, r.way);
        const std::string sig = c.signals.empty() ? "" : c.signals[0];
        bool ok = c.error.empty() && c.bits == r.bits && c.rate == r.rate && has(sig, (std::string("\"processing\":[") + r.processing + "]").c_str());
        if (const auto it = refs.find(r.path); it != refs.end()) ok &= cableError(c.samples, scaled(it->second, r.bits), r.bits).same;
        if (!ok) { fprintf(stderr, "Hi-MAX, %s %s: %d bits a %u Hz (tocaban %d a %u). %s %s\n", r.what, r.path.c_str(), c.bits, c.rate, r.bits, r.rate, c.error.c_str(), sig.c_str()); failures++; }
    }
    // DoP de DSD64 necesita 176,4 kHz y DSD nativo no hay: no se abre ni sale un byte. La app lo pide en PCM (D-113).
    for (const DsdMode mode : {DsdMode::DoP, DsdMode::NativeMsbFirst}) CHECK(!playToDac(dac, {dsf}, {.mode = mode}).error.empty());
    printf("  Hi-MAX del usuario: nunca la unidad de un micrófono, en %zu variantes; %zu canciones con su formato, y 88,2, 176,4 y DSD convertidos\n", cases.size(), rows.size());
}

int main() {
    printf("Pruebas del motor Nimbeat (host)\n");
    const size_t bytes = 4096 * 3 + 1000;   // 3 bloques DSF completos más uno parcial
    int dsf = makeDsf(bytes), dff = makeDff(bytes);
    testDop(dsf, "DSF", bytes);
    testDop(dff, "DFF", bytes);
    testNative(dsf, DsdMode::NativeMsbFirst, "DSF");
    testNative(dff, DsdMode::NativeLsbFirst, "DFF");
    testWav24();
    char tmpl[] = "/tmp/nimbeat_testXXXXXX";
    tmpDir = mkdtemp(tmpl);
    testLossless();
    testMonoAndChannels();
    testLossy();
    testGapless();
    testFormatChange();
    testReplaceNext();
    testRepeatOne();
    testSeekPauseJump();
    testSeekDsdAndLossy(dsf);
    testRates();
    testResample();
    testDsdToPcm();
    testPcmThenDsdSameWire();
    testPosition();
    testVolume();
    testArmedStart(dsf);
    testSilence(dsf);
    testEqResponse();
    testEqFlatIsBitPerfect();
    testEqChangeWithoutClick();
    testBalanceAndCrossfeed();
    testReplayGain();
    testAnalyzer();
    testTranscode();
    testInterruptedReads();
    testDamagedButWhole();
    testTruncatedFormats();
    testTranscodeOnlyPublishesWhole();
    testHeadroom();
    testGainPerTrack();
    testChangesWhilePlaying();
    testHeardSignal();
    testShapeChangesMidFile();
    testDamageStaysNearTheVolume();
    testPassingReadErrors();
    testWhyItDidNotOpen();
    testReadFailureMatrix();
    testNobodyWaitsForRetries();
    testOrdersDuringASlowSeek();
    testInsistence();
    testLyingDsdHeaders();
    testSeekNearTheEnd();
    testPositionTellsTheTruth();
    testUsbFormatMatrix();
    testUsbRateAndDepthTogether();
    testUsbDitherSpectrum();
    testUsbDsdUntouched();
    testUsbForcedAlt();
    testUsbChains();
    testUsbReducedWithVolume();
    testUsbProcessed();
    testUsbTightPacket();
    testHiMax();
    testUsbEndings();
    testUsbStumbles();
    testUsbLongListening();
    testAAudioDies();
    testDirectStumbles();
    testPlaybackVolumeUnit();
    testUsbVolumeSteps();
    testUsbVolumeTrust();
    testUsbVolumeNeverRises();
    testStopCutsTheVolumeCheck();
    if (system(("rm -rf '" + tmpDir + "'").c_str()) != 0) fprintf(stderr, "No se pudo borrar %s\n", tmpDir.c_str());
    testDescriptors();
    testDescriptorsWithMic();
    testClockSelector();
    testClockGuess();
    testUsbVolume();
    testElfSymbols();
    close(dsf); close(dff);
    printf(failures ? "\n%d FALLOS\n" : "\nTodo correcto\n", failures);
    return failures ? 1 : 0;
}
