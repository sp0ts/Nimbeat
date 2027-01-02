#pragma once
#include <cstdint>
#include <memory>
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
    std::vector<uint32_t> rates;       // exclusivo: las que acepta con algunos bits; compartido: solo la del mezclador
    std::vector<PcmFormat> formats;    // exclusivo: cada frecuencia con cada cantidad de bits que acepta junto con ella (D-292)
};

// Dispositivos de salida conectados: {"devices":[{"id","name","default","bus","form","vid","pid"}]}. bus: "USB", "BTHENUM", "HDAUDIO"…;
// form: "speakers", "headphones", "headset", "line", "spdif", "hdmi" u "other"; vid y pid, solo en USB.
std::string wasapiDevicesJson();
// El concreto que hay detrás de un id vacío. Vacío si no hay ninguno.
std::string wasapiDefault();
// id vacío: el predeterminado de Windows. Si falla, reason dice por qué (ver WasapiOutput::start). leaving: alguien espera; no insistas.
bool wasapiCaps(const std::string& id, WasapiMode mode, WasapiCaps& caps, std::string& error, std::string& reason, const Engine* engine = nullptr);

// El volumen del dispositivo: {"hardware": si lo aplica el aparato y no Windows, "minDb", "maxDb", "stepDb", "db", "muted"} o {"error"}.
// En exclusivo solo cuenta el de hardware: el de Windows vive en el mezclador.
std::string wasapiVolumeJson(const std::string& id);
// Pone el volumen, nunca sobre 0 dB, y lee cómo quedó. false si no lo aceptó o quedó más fuerte.
bool wasapiSetVolume(const std::string& id, double db);

// Avisos de Windows: un dispositivo que apareció (0), que ya no está (1) o que pasó a ser el predeterminado (2). Llegan desde un hilo de
// Windows, que no puede esperar. nullptr los corta: al volver, ya no llega ninguno.
using DeviceEvent = void (*)(void* ctx, int what, const char* id);
bool wasapiWatch(DeviceEvent event, void* ctx);
// Sube cada vez que cambia algún dispositivo: lo que se sabía de él puede haber cambiado.
uint32_t wasapiChanges();

// Salida por WASAPI. Un hilo propio abre el dispositivo y rellena su búfer cada vez que Windows lo pide: el DAC
// marca el ritmo (D-11). Si el dispositivo se desconecta, se detiene: no salta a otro.
// Ninguna orden espera para siempre a un DAC que no responde: su hilo se abandona, sin el motor, y termina cuando el driver lo suelta.
class WasapiOutput final : public Output {
public:
    WasapiOutput(const WasapiCaps& device, WasapiMode mode);
    ~WasapiOutput() override { stop(); }

    // El motor ya tiene que estar preparado para uno de los formatos de WasapiCaps. reason, si falla:
    // "busy" (otra app lo tiene en exclusivo), "forbidden" (Windows no permite el exclusivo en ese dispositivo),
    // "format" (no acepta el formato), "gone" (ya no está), "timeout" (no respondió), "cancelled" (se pidió detener) o "error".
    bool start(Engine* engine, std::string& error, std::string& reason);
    void stop() override;
    int64_t latencyFrames() const override;
    // {"kind","deviceId","device","running","finished","disconnected","died","sampleRate","channels","bits","format","bufferMs","measuredRate","late"}.
    // Si terminó sola por una falla: "died", "stage" (qué hacía), "code" (HRESULT), "reason" y "error". "finished" es solo si sonó todo.
    std::string statsJson() const override;

private:
    struct Line;   // lo que comparten esta clase y su hilo; vive mientras viva cualquiera de los dos
    static void loop(std::shared_ptr<Line> line);
    static int32_t run(Line& l);       // HRESULT con el que terminó
    void abandon();

    std::shared_ptr<Line> line_;
    std::thread thread_;
};

}  // namespace nimbeat
