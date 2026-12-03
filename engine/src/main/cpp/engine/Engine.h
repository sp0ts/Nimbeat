#pragma once
#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "core/Format.h"
#include "core/RingBuffer.h"
#include "decoder/Decoder.h"

namespace nimbeat {

// Contenedores para la salida Android (AudioTrack o AAudio).
enum class Container : int { S16 = 2, S24Packed = 3, S32 = 4, Float = 5 };

inline size_t containerBytes(Container c) { return c == Container::S16 ? 2 : c == Container::S24Packed ? 3 : 4; }
// Convierte muestras de cable (int32 justificado a la izquierda) al contenedor pedido. Devuelve bytes escritos.
size_t convertWire(const int32_t* src, size_t samples, Container c, uint8_t* dst);

// Un hilo decodifica y llena la cola; la salida consume a su ritmo (la salida es el reloj, D-11).
// El mono se duplica a estéreo en el cable; más de 2 canales todavía no se admite.
class Engine {
public:
    ~Engine();

    std::string openFile(int fd);                       // JSON con el formato o {"error":...}
    bool prepare(DsdMode mode, std::string& error);     // arranca el decodificador y pre-carga la cola
    void stop();

    const SourceFormat& source() const { return src_; }
    const WireFormat& wire() const { return wire_; }

    // Para la salida USB: siempre entrega `frames`; rellena con silencio correcto si falta audio.
    // Devuelve cuántos frames eran audio real.
    size_t pull(int32_t* out, size_t frames);
    // Para AudioTrack: bytes escritos, 0 si aún no hay datos, -1 al terminar.
    int readWire(uint8_t* dst, size_t maxBytes, Container c);

    bool finished() const { return eof_.load() && ring_ && ring_->available() == 0; }
    std::string statsJson() const;

private:
    void decodeLoop();
    int32_t applyDop(int32_t v);

    std::unique_ptr<Decoder> dec_;
    SourceFormat src_;
    WireFormat wire_;
    DsdMode dsdMode_ = DsdMode::DoP;
    std::unique_ptr<RingBuffer<int32_t>> ring_;
    std::thread thread_;
    std::atomic<bool> running_{false};
    std::atomic<bool> eof_{false};
    uint8_t dopMarker_ = 0x05;
    std::vector<int32_t> scratch_;

    std::atomic<uint64_t> framesReal_{0};
    std::atomic<uint64_t> framesSilence_{0};
    std::atomic<uint64_t> underruns_{0};
    bool inUnderrun_ = false;
};

}  // namespace nimbeat
