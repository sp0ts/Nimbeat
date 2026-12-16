#pragma once
#include <atomic>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
#include "output/LegacyTrack.h"

namespace nimbeat {

// Salida directa del teléfono (D-138): el DAC interno sin el mezclador de Android, pensada para el Quad DAC de LG
// (G7, V50; Android 9 a 11). Una android::AudioTrack con AUDIO_OUTPUT_FLAG_DIRECT en PCM 24 bit a la frecuencia del
// cable; un hilo le pide el audio al motor y lo escribe (la escritura bloquea: el DAC marca el ritmo, D-11).
//
// Solo se acepta si Android de verdad dio una salida directa: no es ninguna de las del mezclador de música y corre a la
// frecuencia pedida. Si no, start() falla con un motivo y la app vuelve a la salida normal. Si se desconectan los
// audífonos, la pista muere (no salta al altavoz) y se informa "disconnected".
class DirectOutput {
public:
    ~DirectOutput() { stop(); }

    // reason (si falla): "unavailable" (no se puede usar en este teléfono), "busy" (Android la mandó al mezclador:
    // otra app tiene la salida directa o hay un efecto activo), "rate" (la salida no corre a la frecuencia pedida),
    // "rejected" (Android no aceptó el formato).
    bool start(Engine* engine, std::string& error, std::string& reason);
    void stop();
    bool running() const { return running_.load(); }
    int64_t latencyFrames() const;
    std::string statsJson() const;

    static constexpr uint32_t kRates[] = {44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000};

private:
    void loop();

    Engine* engine_ = nullptr;
    legacy::Track track_;
    legacy::OutputInfo out_;
    legacy::Mixers mixers_;
    std::thread thread_;
    std::vector<int32_t> scratch_;
    std::vector<uint8_t> bytes_;
    uint32_t rate_ = 0;
    std::atomic<bool> running_{false};
    std::atomic<bool> finished_{false};
    std::atomic<bool> disconnected_{false};
    std::atomic<int> writeError_{0};
    std::atomic<int64_t> written_{0};   // frames entregados a Android
};

}  // namespace nimbeat
