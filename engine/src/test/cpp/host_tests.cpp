// Pruebas del motor en el PC (sin Android ni hardware): lectores DSD, DoP, DSD nativo, PCM 24 bit y descriptores USB.
// Compilar: ver engine/src/test/cpp/run.sh
#include <fcntl.h>
#include <unistd.h>
#include <cassert>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
#include "output/UsbAudioOutput.h"
#include "output/UsbDescriptors.h"

using namespace nimbeat;

static int failures = 0;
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
    for (int tries = 0; done < frames && tries < 2000; ++tries) {
        size_t avail = 0;
        std::vector<int32_t> tmp(256 * e.wire().channels);
        size_t want = std::min<size_t>(256, frames - done);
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

static void testDescriptors() {
    // Descriptor sintético de un DAC UAC2 típico (XMOS): alt 1 PCM 24/32, alt 2 PCM 16, alt 3 RAW_DATA (DSD nativo).
    std::vector<uint8_t> d = {
        18, 1, 0x00, 0x02, 0xEF, 0x02, 0x01, 64, 0x72, 0x29, 0x31, 0x00, 0x00, 0x01, 1, 2, 3, 1,
        9, 2, 0, 0, 3, 1, 0, 0x80, 50,
        9, 4, 0, 0, 0, 1, 1, 0x20, 0,                         // AudioControl UAC2
        9, 0x24, 1, 0, 2, 8, 0, 0, 0,                         // header
        8, 0x24, 0x0A, 0x29, 0x03, 0x07, 0, 0,                // fuente de reloj 0x29
        17, 0x24, 0x02, 0x02, 0x01, 0x01, 0, 0x29, 2, 3, 0, 0, 0, 0, 0, 0, 0,   // terminal de entrada USB, reloj 0x29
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
    // Sin un DAC real (fd inválido) el informe debe generarse igual.
    UsbAudioOutput out(-1, d.data(), d.size());
    std::string rep = out.reportJson();
    CHECK(rep.find("\"id\":\"2972:0031\"") != std::string::npos);
    CHECK(rep.find("\"rawDsd\":true") != std::string::npos);
    printf("  Descriptores UAC2 sintéticos: 3 alt settings, reloj y feedback reconocidos\n");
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
    testDescriptors();
    close(dsf); close(dff);
    printf(failures ? "\n%d FALLOS\n" : "\nTodo correcto\n", failures);
    return failures ? 1 : 0;
}
