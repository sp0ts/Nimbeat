#pragma once
#include <atomic>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "core/Format.h"
#include "core/RingBuffer.h"
#include "decoder/Decoder.h"
#include "engine/Converter.h"
#include "engine/Dsp.h"

namespace nimbeat {

// Contenedores para la salida Android (AudioTrack o AAudio).
enum class Container : int { S16 = 2, S24Packed = 3, S32 = 4, Float = 5 };

inline size_t containerBytes(Container c) { return c == Container::S16 ? 2 : c == Container::S24Packed ? 3 : 4; }
// Convierte muestras de cable (int32 justificado a la izquierda) al contenedor pedido. Devuelve bytes escritos.
size_t convertWire(const int32_t* src, size_t samples, Container c, uint8_t* dst);

// Formato de cable que necesita un archivo con el modo DSD dado y lo que acepta la salida
// (canales: siempre 2, el mono se duplica). Si la salida no admite la frecuencia, el motor remuestrea (D-15);
// con caps.dsdToPcm, el DSD se convierte a PCM (D-30).
WireFormat wireFor(const SourceFormat& s, DsdMode mode, const OutputCaps& caps = {});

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

    // Pista actual. JSON con el formato o {"error":...}
    std::string openFile(std::shared_ptr<ByteSource> src, int trackId = 0);
    std::string openFile(int fd, int trackId = 0) { return openFile(fdSource(fd), trackId); }
    // Arranca el decodificador y pre-carga la cola. caps: lo que acepta la salida que se va a abrir.
    bool prepare(DsdMode mode, const OutputCaps& caps, std::string& error);
    bool prepare(DsdMode mode, std::string& error) { return prepare(mode, OutputCaps{}, error); }
    void stop();

    // Pista siguiente, ya abierta. JSON con su formato y "gapless" (si se encadenará sin pausa).
    // Con ifDecoding >= 0 solo se cambia si el decodificador sigue en esa pista (la siguiente no se empezó a
    // leer): si ya la tomó devuelve {"error":"taken"} y no toca nada. Sirve para editar la cola mientras suena.
    std::string setNext(std::unique_ptr<Decoder> dec, int trackId, int ifDecoding = -1);
    bool clearNext(int ifDecoding = -1);
    // Tras terminar en un cambio de formato: la siguiente pasa a ser la actual. Después: prepare().
    std::string advance();
    // Cambia de pista sin cerrar la salida si el formato cabe. false: la app debe reabrir todo.
    bool jump(std::unique_ptr<Decoder>& dec, int trackId);
    // Posición dentro de una pista que esté sonando o en la cola. false: no se puede (la app reabre).
    bool seek(int trackId, double seconds);
    // En pausa la salida recibe el silencio de su formato. Pedida antes de prepare(), la salida arranca callada (D-288):
    // se decide el volumen y, al quitarla, la música empieza ya con él, sin rampa.
    void setPaused(bool paused) { paused_ = paused; }
    bool paused() const { return paused_.load(); }
    // Volumen por software (D-26), ganancia lineal 0..1. Con 1 no se toca la señal (bit-perfect); por debajo se
    // calcula en 64 bits con dither TPDF al nivel de bits de la salida. Los cambios entran con una rampa de 10 ms.
    void setVolume(double gain);
    double volume() const { return volTarget_.load(); }
    // Ecualizador, crossfeed y balance (D-126): entran al instante, con fundido. Solo afectan al PCM.
    void setDsp(const DspConfig& c) { dsp_.set(c); }
    // ReplayGain (D-126): 0 apagado, 1 pista, 2 álbum. untaggedDb: ganancia para archivos sin etiquetas.
    // preventClip: no subir más de lo que permite el pico. Se aplica al decodificar (entra en ~1 s, lo que hay en la cola).
    void setReplayGain(int mode, double untaggedDb, bool preventClip);
    // Bits que realmente llegan al DAC (para el dither). Lo fija la salida al arrancar.
    void setOutputBits(uint32_t bits) { outBits_ = bits; }
    // Descripción de la conversión activa ("" si no hay).
    std::string conversion() const;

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
    std::string analysisJson(int trackId) const;   // D-140: el análisis de esa pista, o "" si todavía no hay

    static std::string formatJson(const SourceFormat& s);

private:
    enum EndState : int { kProducing = 0, kEof = 1, kEnded = 2 };
    enum PauseState { kPlaying, kFadingOut, kPaused };
    struct Segment { uint64_t start; int trackId; uint64_t offset; uint64_t total; };   // en frames de cable
    struct Command { enum Type { None, Seek, Jump } type = None; int trackId = 0; double seconds = 0; std::unique_ptr<Decoder> dec; };

    void decodeLoop();
    size_t decodeChunk(Decoder& d, std::vector<int32_t>& out, bool& eof);
    bool fits(const SourceFormat& s) const;
    bool chainNext();                       // con mu_ tomado
    void handleCommand();
    void startSegment(uint64_t offset, uint64_t delay = 0);     // con mu_ tomado
    void flushRing();
    bool needsConversion(const SourceFormat& s) const;
    bool sameConversion(const SourceFormat& s) const;   // la pista s usaría el conversor actual tal cual
    bool setupConverter(const SourceFormat& s);         // deja el conversor listo y limpio para la pista s
    bool writeOut(const std::vector<int32_t>& v);       // false si un comando interrumpió la escritura
    void endOfTrack();
    void applyVolume(int32_t* out, size_t frames);
    void applyGain(const SourceFormat* s, std::vector<int32_t>& v);   // nullptr: la ganancia ya calculada   // ReplayGain, en el decodificador
    uint64_t wireFrames(const SourceFormat& s, uint64_t srcUnits) const;
    uint64_t sourceUnits(const SourceFormat& s, double seconds) const;
    int32_t applyDop(int32_t v);

    std::unique_ptr<Decoder> cur_, prev_;  // del hilo decodificador mientras corre
    int curId_ = 0, prevId_ = -1;
    SourceFormat src_;
    WireFormat wire_;
    DsdMode dsdMode_ = DsdMode::DoP;
    OutputCaps caps_;
    std::unique_ptr<Converter> conv_;      // del hilo decodificador
    bool eofWait_ = false;                 // del hilo decodificador: fin de pista convertida, esperando la siguiente
    // De decodeChunk, para no pedir memoria en cada bloque. No thread_local: MinGW los destruye mal al cerrar el hilo.
    std::vector<int32_t> pcmBuf_, stereoBuf_;
    std::vector<uint8_t> dsdBuf_;
    mutable std::mutex descMu_;
    std::string convDesc_;
    uint64_t startOffset_ = 0;             // seek pedido antes de prepare(), en unidades del archivo

    mutable std::mutex mu_;                // protege next_, cmd_ y segments_
    std::unique_ptr<Decoder> next_;
    mutable std::mutex anMu_;              // protege analyses_
    std::map<int, std::string> analyses_;  // D-140: por pista (trackId), cuando el análisis terminó
    void analyze(Decoder& d, const int32_t* pcm, size_t frames);   // del hilo decodificador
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
    std::atomic<double> volTarget_{1.0};
    std::atomic<uint32_t> outBits_{24};
    double gain_ = 1.0, gainGoal_ = 1.0, gainInc_ = 0;
    uint32_t gainLeft_ = 0;
    uint64_t rng_ = 0x9E3779B97F4A7C15ull;
    Dsp dsp_;
    std::vector<double> dbuf_;
    std::atomic<uint64_t> clips_{0};

    // ReplayGain
    std::atomic<int> rgMode_{0};
    std::atomic<double> rgUntagged_{0};
    std::atomic<bool> rgClip_{true};
    std::atomic<uint64_t> rgVersion_{0};
    std::atomic<double> rgAppliedDb_{0};
    SourceFormat rgKey_;                    // del hilo decodificador
    uint64_t rgSeen_ = ~0ull;
    double rgGain_ = 1;

    std::atomic<uint64_t> framesReal_{0};
    std::atomic<uint64_t> framesSilence_{0};
    std::atomic<uint64_t> underruns_{0};
    bool inUnderrun_ = false;
};

}  // namespace nimbeat
