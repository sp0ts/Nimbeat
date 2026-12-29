#pragma once
#include <atomic>
#include <chrono>
#include <cstdint>
#include <functional>
#include <memory>
#include <string>
#include <thread>
#include <vector>
#include "core/Format.h"
#include "output/UsbDescriptors.h"

struct usbdevfs_urb;

namespace nimbeat {

class Engine;

// Salida USB directa: habla USB Audio Class 1/2 por usbdevfs, sin pasar por el sistema de audio de Android.
// El descriptor de archivo viene de UsbDeviceConnection (Kotlin), con las interfaces de audio ya reclamadas.
class UsbAudioOutput {
public:
    // Transferencia de control (para las pruebas en el PC, que simulan un DAC). Devuelve bytes o < 0.
    using ControlFn = std::function<int(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len)>;

    UsbAudioOutput(int fd, const uint8_t* descriptors, size_t length, ControlFn fake = nullptr);
    ~UsbAudioOutput();

    // Reloj del DAC (UAC2, D-114). Automático: el de la terminal de reproducción, eligiendo la entrada del selector
    // que admita cada frecuencia y comprobando que el reloj quede válido. Manual (avanzado, D-115): una fuente fija.
    void setClockOverride(int sourceId);    // < 0: automático
    // Elige la fuente, mueve los selectores y fija la frecuencia. Se usa al empezar (y en las pruebas).
    bool prepareClock(const usb::AltSetting& a, uint32_t rate, std::string& error);
    int clockSource() const { return clockId_; }
    int clockValid() const { return clockValid_; }   // 1 válido, 0 no válido, -1 el DAC no lo informa

    std::string reportJson();                         // descriptores, formatos y frecuencias admitidas
    // Los formatos PCM estéreo que de verdad se le pueden enviar, para OutputCaps::formats (D-292): cada alt setting con sus
    // bits y las frecuencias que su reloj admite y que caben en sus paquetes. altOverride >= 0: solo los de ese alt.
    // tight: los que anuncia y no caben (OutputCaps::tight).
    std::vector<PcmFormat> pcmFormats(int altOverride = -1, std::vector<PcmFormat>* tight = nullptr) const;
    // altOverride < 0: el alt del formato que negoció el motor (WireFormat::cableBits), o el que alcance si no negoció.
    // Deja de insistir con un DAC que tarda si mientras tanto alguien espera para detener (Engine::hurryUp).
    bool start(Engine* engine, int altOverride, std::string& error);
    // A un DAC que dejó de contestar lo espera 1 s como mucho (D-293). Se puede repetir.
    void stop();
    std::string statsJson() const;

    // Volumen del propio DAC por USB (Feature Unit, D-26). La señal no se toca.
    bool hasVolume() const { return !vols_.empty(); }
    std::string volumeJson() const;
    // Se ajusta al rango del DAC y a su paso, hacia abajo: nunca más fuerte que lo pedido, y al bajar, nada de lo que manda pasa de
    // lo último que mandó. false: no la aceptó, o quedó más fuerte que lo pedido y se sabe que podía bajar (D-294). Comprobarlo
    // tarda 2 s como mucho; si no alcanza, o alguien espera para detener, queda sin comprobar.
    bool setVolumeDb(double db);

private:
    struct VolumeControl {
        struct Range { int min, max, step; };   // en 1/256 dB, como por USB
        uint8_t control = 0, unit = 0;
        std::vector<uint8_t> channels;   // 0 = maestro; si no hay, cada canal
        std::vector<Range> ranges;
        double currentDb = 0;
        // Lo que contesta el DAC cuando se le pregunta en cuánto quedó
        bool answers = false;            // contestó al conectarlo; si no, no se le pregunta más
        bool tracks = false;             // alguna vez pasó a contestar lo que se le había pedido: su respuesta sigue al volumen
        bool misleads = false;           // y se vio que no: contesta en otra escala o tarde. No se le vuelve a creer
        bool confirmed = false;          // la última orden quedó comprobada
        static constexpr int kUnknown = 1 << 20;
        int seen = kUnknown;             // su última respuesta
        std::vector<int> each;           // y la de cada canal
        int matchLow = INT16_MAX, matchHigh = INT16_MIN;   // entre qué volúmenes contestó siempre lo que se le pedía
        int lowest = INT16_MAX;          // lo más bajo que se le vio
        bool bottomed = false;           // y pidiéndole menos no bajó de ahí: vale como su mínimo, aunque declare otro
        int wanted = INT32_MIN;          // lo último que se pidió
        int sent = 0, held = INT32_MAX;  // lo último que se le mandó, y lo que le deja mandado la orden: buscando, `sent` baja más
        // Lo que contestó a una orden: lo más bajo y lo más alto de cada canal.
        struct Answer { bool known = false, still = false, enough = false, erratic = false; std::vector<std::pair<int, int>> each; };
        int atMost(int want, int& step) const;   // lo más fuerte que admite sin pasar de want
        void learn(int before, int now, int slack);
        bool accept(int now, int limit, int slack);
        void distrust() { misleads = true; tracks = false; }
    };
    void probeVolume(const usb::AltSetting& a);
    bool openVolume(const usb::FeatureUnit& fu, VolumeControl& v);
    std::vector<VolumeControl::Range> volumeRanges(const VolumeControl& v);
    int volumeControl(uint8_t type, uint8_t req, const VolumeControl& v, uint8_t channel, void* data, uint16_t len);
    int readVolume(VolumeControl& v);
    bool orderVolume(VolumeControl& v, int ask);
    VolumeControl::Answer settledVolume(VolumeControl& v, int enough, int patience);
    bool setVolume(VolumeControl& v, double db);
    bool lowerVolume(VolumeControl& v, VolumeControl::Answer was, int want, int limit, int slack);
    // Lo que queda para comprobar la orden, en ms.
    int checkLeft() const;
    std::chrono::steady_clock::time_point checkStart_;
    int checkWaits_ = 0, checkMs_ = 0;
    // Una transferencia. Mientras el kernel la tenga (flying) su memoria no se libera ni se mueve: al devolverla escribe en ella.
    struct Urb {
        Urb(size_t packets, size_t bytes, bool isFeedback);
        ~Urb();
        Urb(const Urb&) = delete;
        Urb& operator=(const Urb&) = delete;
        usbdevfs_urb* urb;
        std::vector<uint8_t> buffer;
        const bool feedback;
        bool flying = false;
        bool lost = false;               // de una reproducción anterior: no volvió al cancelarla
    };
    // Por qué terminó sola la salida, y en qué paso.
    enum class Stage : uint8_t { None, Submit, Reap, Stalled };

    // Una fuente de reloj alcanzable desde la terminal, con los selectores (selector, entrada) que llevan a ella.
    struct ClockLeaf {
        uint8_t source = 0;
        std::vector<std::pair<uint8_t, uint8_t>> path;
        std::vector<std::pair<uint32_t, uint32_t>> ranges;   // [min,max]; vacío = el DAC no respondió
        std::vector<uint32_t> res;
        bool supports(uint32_t rate) const;
    };
    struct ClockTree {
        int root = -1;
        bool guessed = false;            // no se encontró la terminal del alt: se eligió por descarte
        std::vector<ClockLeaf> leaves;
        int current = 0;                 // hoja elegida ahora mismo en los selectores
    };

    void buildClocks();
    int rootFor(const usb::AltSetting& a, bool& guessed) const;
    int guessRoot() const;
    void collectLeaves(uint8_t entity, std::vector<std::pair<uint8_t, uint8_t>>& path, int depth, std::vector<ClockLeaf>& out);
    void readRanges(ClockLeaf& leaf);
    const ClockTree* treeFor(const usb::AltSetting& a) const;
    int readClockValid(uint8_t source);
    std::vector<uint32_t> ratesFor(const usb::AltSetting& a) const;
    bool rateSupported(const usb::AltSetting& a, uint32_t rate) const;
    uint32_t packetInterval(const usb::AltSetting& a) const;     // en (micro)frames
    uint32_t packetRate(const usb::AltSetting& a) const;         // paquetes por segundo
    bool fitsPacket(const usb::AltSetting& a, uint32_t rate) const;
    const usb::AltSetting* chooseAlt(const WireFormat& w, int altOverride, std::string& error) const;
    bool setRate(const usb::AltSetting& a, uint32_t rate, std::string& error);
    uint32_t readRate(const usb::AltSetting& a);
    int control(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len);
    bool setInterface(uint8_t iface, uint8_t alt);
    bool open(int altOverride, std::string& error);
    bool leaving() const;
    bool stopping() const;
    bool answers();
    void streamLoop();
    int reap(Urb*& done, int waitMs);
    void failed(Stage stage, int code) { fault_ = (uint32_t)stage << 16 | (uint32_t)code; }
    void drop();
    void fillUrb(Urb& u);
    void handleFeedback(const Urb& u);
    void fillFeedback();
    int submit(Urb& u);

    int fd_;
    usb::Device dev_;
    int speed_ = 0;                       // USB_SPEED_* del kernel
    ControlFn fake_;
    std::vector<ClockTree> trees_;        // UAC2: uno por raíz de reloj usada por algún alt de reproducción
    ClockTree overrideTree_;              // fuente elegida a mano (avanzado)
    int clockOverride_ = -1;
    int clockId_ = -1;                    // fuente de reloj en uso (o la que se usaría)
    int clockValid_ = -1;

    // Estado del streaming
    Engine* engine_ = nullptr;
    const usb::AltSetting* alt_ = nullptr;
    WireFormat wire_;
    uint32_t bytesPerFrame_ = 0;
    uint32_t maxFramesPerPacket_ = 0;
    uint32_t packetsPerUrb_ = 0;
    uint32_t packetsPerSecond_ = 0;
    uint32_t fbIntervalUnits_ = 1;       // (micro)frames por paquete de datos
    uint64_t nominalQ16_ = 0;            // frames por paquete, Q16.16
    std::atomic<uint64_t> currentQ16_{0};
    uint64_t accQ16_ = 0;
    uint64_t accExact_ = 0;              // sin feedback: frames exactos (resto de rate / paquetes por segundo)
    std::vector<std::unique_ptr<Urb>> urbs_;
    std::unique_ptr<Urb> fbUrb_;
    std::vector<std::unique_ptr<Urb>> lost_;   // las que el kernel no devolvió: esperan a que lo haga
    int silenceMs_ = 0;                  // cuánto lleva sin volver ninguna transferencia (del hilo USB)
    bool opening_ = false;
    bool active_ = false;                // la interfaz lleva un alt setting con ancho de banda
    std::vector<int32_t> frameScratch_;
    std::thread thread_;
    std::atomic<bool> running_{false}, finished_{false};
    std::atomic<uint64_t> urbsDone_{0}, packetsSent_{0}, feedbackCount_{0}, feedbackRejected_{0}, urbErrors_{0}, retries_{0};
    std::atomic<uint32_t> lastRawFeedback_{0};
    std::atomic<int> fbShift_{0};
    std::atomic<uint32_t> fault_{0};     // Stage y errno juntos: lo escribe el hilo USB; el texto lo arma quien lo lee
    uint32_t confirmedRate_ = 0;
    uint32_t rateBeforeAlt_ = 0;         // UAC2: lo que dijo el DAC antes de activar el alt setting
    bool rateSetAgain_ = false;          // el DAC cambió de frecuencia al activar el alt: se volvió a fijar
    std::vector<VolumeControl> vols_;    // las unidades que hay que mandar para que baje todo lo que suena; casi siempre, una
    int volFor_ = -1;                    // la terminal del alt para el que se buscó vols_
};

}  // namespace nimbeat
