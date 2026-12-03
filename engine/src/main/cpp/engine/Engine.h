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

// Formato de cable que necesita un archivo con el modo DSD dado (canales: siempre 2, el mono se duplica).
WireFormat wireFor(const SourceFormat& s, DsdMode mode);

// Un hilo decodifica y llena la cola; la salida consume a su ritmo y es el reloj (D-11).
//
// Cola de pistas (D-13): la app entrega la pista siguiente con setNext(). Si su formato de cable cabe en el
// actual (misma frecuencia y tipo, bits iguales o menores), el decodificador la encadena en la misma cola:
// gapless. Si no cabe, el motor termina en el límite exacto de la pista ("ended" con siguiente pendiente) y la
// app llama advance() + prepare() y vuelve a abrir la salida con el formato nuevo.
//
// La posición se deriva de lo que la salida leyó de la cola: cada pista (o cada seek) abre un "segmento" que
// empieza en un punto del contador acumulado de escritura.
class Engine {
public:
    ~Engine();

    std::string openFile(int fd, int trackId = 0);      // pista actual. JSON con el formato o {"error":...}
    bool prepare(DsdMode mode, std::string& error);     // arranca el decodificador y pre-carga la cola
    void stop();

    // Pista siguiente, ya abierta. JSON con su formato y "gapless" (si se encadenará sin pausa).
    std::string setNext(std::unique_ptr<Decoder> dec, int trackId);
    void clearNext();
    // Tras terminar en un cambio de formato: la siguiente pasa a ser la actual. Después: prepare().
    std::string advance();
    // Cambia de pista sin cerrar la salida si el formato cabe. false: la app debe reabrir todo.
    bool jump(std::unique_ptr<Decoder>& dec, int trackId);
    // Posición dentro de una pista que esté sonando o en la cola. false: no se puede (la app reabre).
    bool seek(int trackId, double seconds);
    void setPaused(bool paused) { paused_ = paused; }
    bool paused() const { return paused_.load(); }

    const SourceFormat& source() const { return src_; }
    const WireFormat& wire() const { return wire_; }

    // Para las salidas: siempre entrega `frames`; rellena con silencio correcto si falta audio o en pausa.
    // Devuelve cuántos frames eran audio real.
    size_t pull(int32_t* out, size_t frames);
    // Para AudioTrack: bytes escritos, 0 si aún no hay datos, -1 al terminar.
    int readWire(uint8_t* dst, size_t maxBytes, Container c);

    // true cuando el decodificador terminó y la salida consumió todo (o terminó en un cambio de formato).
    bool finished() const;
    // latencyFrames: lo que la salida tiene pedido pero aún no suena (para calcular la posición audible).
    std::string statsJson(int64_t latencyFrames = 0) const;

    static std::string formatJson(const SourceFormat& s);

private:
    enum EndState : int { kProducing = 0, kEof = 1, kEnded = 2 };
    enum PauseState { kPlaying, kFadingOut, kPaused };
    struct Segment { uint64_t start; int trackId; uint64_t offset; uint64_t total; };   // en frames de cable
    struct Command { enum Type { None, Seek, Jump } type = None; int trackId = 0; double seconds = 0; std::unique_ptr<Decoder> dec; };

    void decodeLoop();
    size_t decodeChunk(Decoder& d, int32_t* out, size_t frames);
    bool fits(const SourceFormat& s) const;
    bool chainNext();                       // con mu_ tomado
    void handleCommand();
    void startSegment(uint64_t offset);     // con mu_ tomado
    void flushRing();
    uint64_t wireFrames(const SourceFormat& s, uint64_t srcUnits) const;
    uint64_t sourceUnits(const SourceFormat& s, double seconds) const;
    int32_t applyDop(int32_t v);

    std::unique_ptr<Decoder> cur_, prev_;  // del hilo decodificador mientras corre
    int curId_ = 0, prevId_ = -1;
    SourceFormat src_;
    WireFormat wire_;
    DsdMode dsdMode_ = DsdMode::DoP;
    uint64_t startOffset_ = 0;             // seek pedido antes de prepare(), en unidades del archivo

    mutable std::mutex mu_;                // protege next_, cmd_ y segments_
    std::unique_ptr<Decoder> next_;
    int nextId_ = -1;
    Command cmd_;
    std::vector<Segment> segments_;

    std::unique_ptr<RingBuffer<int32_t>> ring_;
    std::thread thread_;
    std::atomic<bool> running_{false};
    mutable std::atomic<int> endState_{kProducing};
    std::atomic<int> decoderTrack_{0}, prevTrack_{-1};
    std::atomic<bool> flushPending_{false};
    std::atomic<size_t> flushUpTo_{0};
    std::atomic<bool> paused_{false};

    // Estado del consumidor (solo lo toca pull)
    PauseState pauseState_ = kPlaying;
    uint32_t rampLen_ = 0, rampIn_ = 0, rampOut_ = 0;
    uint8_t dopMarker_ = 0x05;
    std::vector<int32_t> scratch_;

    std::atomic<uint64_t> framesReal_{0};
    std::atomic<uint64_t> framesSilence_{0};
    std::atomic<uint64_t> underruns_{0};
    bool inUnderrun_ = false;
};

}  // namespace nimbeat
