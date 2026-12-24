#pragma once
#include <atomic>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
#include "output/Output.h"

namespace nimbeat {

enum class WasapiMode : int {
    Exclusive = 0,   // sin el mezclador de Windows, a la frecuencia de la canción
    Shared = 1,      // por el mezclador de Windows, junto a otras apps
};

// Lo que acepta un dispositivo en un modo.
struct WasapiCaps {
    std::string id;                    // el dispositivo concreto, también si se pidió el predeterminado
    std::string name;
    std::vector<uint32_t> rates;       // exclusivo: las que acepta; compartido: solo la del mezclador
    std::vector<uint32_t> dopRates;    // de esas, las que llevan 24 bits enteros (DoP)
};

// Dispositivos de salida conectados: {"devices":[{"id","name","default"}]}.
std::string wasapiDevicesJson();
// id vacío: el predeterminado de Windows. Si falla, reason dice por qué (ver WasapiOutput::start).
bool wasapiCaps(const std::string& id, WasapiMode mode, WasapiCaps& caps, std::string& error, std::string& reason);

// Salida por WASAPI. Un hilo propio abre el dispositivo y rellena su búfer cada vez que Windows lo pide: el DAC
// marca el ritmo (D-11). Si el dispositivo se desconecta, se detiene: no salta a otro.
class WasapiOutput final : public Output {
public:
    WasapiOutput(const WasapiCaps& device, WasapiMode mode) : id_(device.id), name_(device.name), mode_(mode) {}
    ~WasapiOutput() override { stop(); }

    // El motor ya tiene que estar preparado para una de las frecuencias de WasapiCaps. reason, si falla:
    // "busy" (otra app lo tiene en exclusivo), "forbidden" (Windows no permite el exclusivo en ese dispositivo),
    // "format" (no acepta el formato), "gone" (ya no está) o "error".
    bool start(Engine* engine, std::string& error, std::string& reason);
    void stop() override;
    int64_t latencyFrames() const override { return latency_.load(); }
    std::string statsJson() const override;

private:
    void loop(void* ready);
    int32_t run(void* ready);          // HRESULT con el que terminó

    std::string id_, name_;
    WasapiMode mode_;
    Engine* engine_ = nullptr;
    std::thread thread_;
    void* wake_ = nullptr;             // evento: Windows pide audio, o hay que detenerse
    std::string openStep_;             // qué se estaba abriendo, para el mensaje de error
    // Los fija el hilo antes de avisar que abrió.
    uint32_t rate_ = 0, channels_ = 0, bits_ = 0, bufferFrames_ = 0;
    const char* format_ = "";
    std::atomic<bool> running_{false};
    std::atomic<bool> finished_{false};
    std::atomic<bool> disconnected_{false};
    std::atomic<int32_t> result_{0};
    std::atomic<int64_t> latency_{0};
    std::atomic<double> measuredRate_{0};   // frecuencia real del dispositivo según su reloj (0: midiendo)
    std::atomic<uint64_t> late_{0};         // veces que el búfer se pidió tarde
};

}  // namespace nimbeat
