#include "output/DirectOutput.h"
#include <algorithm>
#include <chrono>
#include "core/Json.h"
#include "core/Log.h"

namespace nimbeat {

namespace {
constexpr int32_t kDeadObject = -32;   // el sistema de audio cerró la pista (audífonos desconectados, audioserver reiniciado)
// Android no aceptó audio en este momento, pero la pista sigue viva: se le ofrece el mismo otra vez (D-293).
constexpr int32_t kInterrupted = -4, kWouldBlock = -11, kTimedOut = -110;
constexpr int kRetryMs = 5, kPatienceMs = 2000;
}

bool DirectOutput::start(Engine* engine, std::string& error, std::string& reason) {
    stop();
    const WireFormat& w = engine->wire();
    if (!legacy::ready()) { reason = "unavailable"; error = legacy::error(); return false; }
    if (w.dop || w.nativeDsd) { reason = "rejected"; error = "El DSD tiene que llegar convertido a PCM."; return false; }
    if (w.channels != 2) { reason = "rejected"; error = "Solo estéreo."; return false; }
    if (std::find(std::begin(kRates), std::end(kRates), w.sampleRate) == std::end(kRates)) {
        reason = "rate";
        error = "La salida directa no admite " + std::to_string(w.sampleRate) + " Hz.";
        return false;
    }
    engine_ = engine;
    rate_ = w.sampleRate;
    finished_ = disconnected_ = false;
    writeError_ = 0;
    written_ = 0;

    // Primero, cuáles son las salidas del mezclador ahora (pistas sin sonar, se cierran enseguida).
    mixers_ = legacy::mixers();
    const int32_t status = track_.open(rate_, legacy::kFmt24Packed, legacy::kFlagDirect, /*doNotReconnect=*/true);
    if (status != 0) {
        reason = "rejected";
        error = "Android no aceptó la salida directa (código " + std::to_string(status) + ").";
        return false;
    }
    out_ = legacy::outputInfo(track_.output());
    if (out_.output == 0 || mixers_.has(out_.output)) {
        track_.close();
        reason = "busy";
        error = "Android la mandó al mezclador (salida " + std::to_string(out_.output) + ").";
        return false;
    }
    if (out_.rate != rate_) {
        track_.close();
        reason = "rate";
        error = "La salida " + std::to_string(out_.output) + " corre a " + std::to_string(out_.rate) + " Hz, no a " +
                std::to_string(rate_) + ".";
        return false;
    }
    engine->setOutputBits(24);
    const size_t chunk = std::max<size_t>(rate_ / 100, 256);   // 10 ms por escritura
    scratch_.assign(chunk * 2, 0);
    bytes_.assign(chunk * 2 * 3, 0);
    const int32_t st = track_.start();
    if (st != 0) {
        track_.close();
        reason = "rejected";
        error = "Android no inició la salida directa (código " + std::to_string(st) + ").";
        return false;
    }
    running_ = true;
    thread_ = std::thread([this] { loop(); });
    return true;
}

void DirectOutput::loop() {
    const size_t chunk = scratch_.size() / 2;
    while (running_.load()) {
        const size_t real = engine_->pull(scratch_.data(), chunk);   // rellena con silencio si falta audio o en pausa
        if (real == 0 && engine_->finished()) { finished_ = true; break; }
        convertWire(scratch_.data(), chunk * 2, Container::S24Packed, bytes_.data());
        size_t off = 0;
        int waited = 0;
        while (off < bytes_.size() && running_.load()) {
            const ssize_t n = track_.write(bytes_.data() + off, bytes_.size() - off);
            if (n <= 0) {
                if (!running_.load()) return;   // stop() interrumpió la escritura
                if ((n == 0 || n == kInterrupted || n == kWouldBlock) && waited < kPatienceMs) {
                    std::this_thread::sleep_for(std::chrono::milliseconds(kRetryMs));
                    waited += kRetryMs;
                    continue;
                }
                writeError_ = n ? (int)n : kTimedOut;
                if (n == kDeadObject) disconnected_ = true;
                running_ = false;
                LOGE("salida directa: write %d", (int)n);
                return;
            }
            off += (size_t)n;
            waited = 0;
        }
        written_ += (int64_t)(off / 6);
    }
    running_ = false;
}

void DirectOutput::stop() {
    running_ = false;
    if (!track_.isOpen()) return;
    track_.stop();   // despierta a write()
    if (thread_.joinable()) thread_.join();
    track_.close();
}

int64_t DirectOutput::latencyFrames() const {
    uint32_t played = 0;
    if (!track_.isOpen() || !track_.position(played)) return 0;
    // La posición de Android es de 32 bits y da la vuelta: se compara con los 32 bits bajos de lo escrito.
    const uint32_t diff = (uint32_t)written_.load() - played;
    return diff < 0x80000000u ? (int64_t)diff : 0;
}

std::string DirectOutput::statsJson() const {
    Json j;
    uint32_t played = 0;
    const bool hasPos = track_.isOpen() && track_.position(played);
    j.begin().boolean("direct", true).boolean("running", running_.load()).boolean("finished", finished_.load())
        .boolean("disconnected", disconnected_.load()).num("requestedRate", rate_).str("requestedFormat", "PCM 24")
        .num("sampleRate", out_.rate).str("format", "PCM 24").num("channels", 2).num("output", out_.output)
        .num("bufferFrames", (unsigned long long)out_.frames).num("latencyMs", out_.latencyMs)
        .num("mixerDeep", mixers_.deep).num("mixerFast", mixers_.fast)
        .num("deviceId", track_.isOpen() ? track_.routedDevice() : -1)
        .num("xruns", track_.isOpen() ? track_.underruns() : 0)
        .num("framesPlayed", hasPos ? (long long)played : (long long)written_.load());
    if (const int e = writeError_.load())
        j.num("writeError", e).str("stage", "write").num("code", e)
            .str("error", e == kDeadObject ? "Android cerró la salida directa" : "Android dejó de aceptar audio en la salida directa");
    j.end();
    return j.text();
}

}  // namespace nimbeat
