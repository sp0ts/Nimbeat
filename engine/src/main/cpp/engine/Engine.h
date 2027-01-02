#pragma once
#include <atomic>
#include <list>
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
// con caps.dsdToPcm, el DSD se convierte a PCM (D-30). Con un DAC (caps.dac) elige frecuencia y bits juntos (D-292).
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
    // Ya detenido, cierra los archivos: en Windows, mientras uno está abierto no se puede mover, borrar ni expulsar su disco.
    void closeFiles();
    // Alguien espera al motor (detener, otra canción): si está insistiendo con una lectura que falla, que lo deje (D-289).
    // Lo borra stop(). hurry() es esa señal, para abrir con ella los decodificadores que se le entregan.
    void hurryUp() { leaving_ = true; hurry_ = true; }
    bool leaving() const { return leaving_.load(); }   // también para la salida que se está abriendo
    const std::atomic<bool>* hurry() const { return &hurry_; }

    // Pista siguiente, ya abierta. JSON con su formato y "gapless" (si se encadenará sin pausa).
    // Con ifDecoding >= 0 solo se cambia si el decodificador sigue en esa pista (la siguiente no se empezó a
    // leer): si ya la tomó devuelve {"error":"taken"} y no toca nada. Sirve para editar la cola mientras suena.
    std::string setNext(std::unique_ptr<Decoder> dec, int trackId, int ifDecoding = -1);
    bool clearNext(int ifDecoding = -1);
    // Tras terminar en un cambio de formato: la siguiente pasa a ser la actual. Después: prepare().
    std::string advance();
    // Cambia de pista sin cerrar la salida si el formato cabe. false: la app debe reabrir todo.
    bool jump(std::unique_ptr<Decoder>& dec, int trackId);
    // Posición dentro de una pista que esté sonando o en la cola. false: no se puede (la app reabre). Sonando no espera al
    // archivo: lo hace el hilo decodificador, y si llega otra orden antes de que termine, manda la nueva. Si el punto no se puede
    // alcanzar, la canción sigue donde iba y "missedSeeks" sube en statsJson; antes de prepare() devuelve false y empieza de cero (D-296).
    bool seek(int trackId, double seconds);
    // En pausa la salida recibe el silencio de su formato. Pedida antes de prepare(), la salida arranca callada (D-288):
    // se decide el volumen y, al quitarla, la música empieza ya con él, sin rampa.
    void setPaused(bool paused) { paused_ = paused; }
    bool paused() const { return paused_.load(); }
    // Volumen por software (D-26), ganancia lineal 0..1. Con 1 no se toca la señal (bit-perfect); por debajo se
    // calcula en 64 bits con dither TPDF al nivel de bits de la salida. Los cambios entran con una rampa de 10 ms.
    // ReplayGain, ecualizador, volumen y fundidos se calculan juntos y se redondean una sola vez, al final (D-290).
    void setVolume(double gain);
    double volume() const { return volTarget_.load(); }
    // Callar del todo sin detener ni pausar: la música sigue corriendo y no se oye (D-295). Es para la barra en 0 cuando el volumen
    // no lo lleva el motor (el mínimo de un DAC puede oírse) o va en DSD, que no se puede bajar. PCM: rampa de 10 ms y ceros
    // exactos. DoP y DSD nativo: su silencio desde el cuadro siguiente, como en pausa. Se conserva entre canciones y salidas.
    void setMuted(bool muted) { muted_ = muted; }
    bool muted() const { return muted_.load(); }
    // Ecualizador, crossfeed y balance (D-126): entran al instante, con fundido. Solo afectan al PCM.
    void setDsp(const DspConfig& c) { dsp_.set(c); }
    // ReplayGain (D-126): 0 apagado, 1 pista, 2 álbum. untaggedDb: ganancia para archivos sin etiquetas.
    // preventClip: no subir más de lo que permite el pico. Cada pista lleva la suya desde su primera muestra (D-290);
    // un cambio de ajustes entra al momento, con la misma rampa que el volumen.
    void setReplayGain(int mode, double untaggedDb, bool preventClip);
    // Lo fija la salida al arrancar. bits: donde se redondea lo procesado, con dither. cable: los bits del formato abierto en
    // el DAC; a una pista con más precisión se le quitan ahí, también con dither, aunque no haya nada que procesar (D-292).
    // 0: la salida no es un DAC negociado, y lo que no se procesa pasa tal cual.
    void setOutputBits(uint32_t bits, uint32_t cable = 0) { outBits_ = bits; cable_ = cable; }
    // Descripción de la conversión de la pista que se decodifica ("" si no hay). La de la que se oye: "heard" en statsJson.
    std::string conversion() const;
    // Qué le pasa a una pista en el cable abierto (D-291), con datos y no con textos:
    // {"dsd", "sourceRate", "sourceBits", "sentRate", "sentBits", "carrier":"pcm"|"dop"|"dsd", "conversion":"none"|"resample"|"dsd",
    //  "conversionText", "gainDb", "processing":["conversion","bits","replayGain","equalizer","crossfeed","balance","volume","mute"]}.
    // "bits": no caben todos en el formato del DAC y se cuantiza con dither (D-292).
    // "processing" son los motivos por los que las muestras salen distintas; vacío: salen tal cual.
    std::string signalJson(const SourceFormat& s) const;

    const SourceFormat& source() const { return src_; }
    const WireFormat& wire() const { return wire_; }

    // Para las salidas: siempre entrega `frames`; rellena con silencio correcto si falta audio o en pausa.
    // Devuelve cuántos frames eran audio real.
    size_t pull(int32_t* out, size_t frames);
    // Para AudioTrack: bytes escritos, 0 si aún no hay datos, -1 al terminar.
    int readWire(uint8_t* dst, size_t maxBytes, Container c);

    // true cuando el decodificador terminó y la salida consumió todo (o terminó en un cambio de formato).
    bool finished() const;
    // latencyFrames: lo que la salida tiene pedido pero aún no suena (para calcular la posición audible). Tras un salto,
    // la posición es la pedida hasta que se oiga, y "trackId", "decoderTrack" y "hasNext" cuentan con que ya se cumplió.
    std::string statsJson(int64_t latencyFrames = 0) const;
    std::string analysisJson(int trackId) const;   // D-140: el análisis de esa pista, o "" si todavía no hay

    static std::string formatJson(const SourceFormat& s);
    // Por qué openDecoder no abrió un archivo, en este hilo: {"error"}, y "reason":"read" si fue por no poder leerlo (D-342).
    static std::string openErrorJson(const std::string& error);
    // Por qué un DAC no puede recibir esta pista (wireFor dio `refused`), con datos: {"error", "reason":"bits"|"noPcm"|"packet"|"noRate", "rate",
    // "needBits", "hereBits": lo más que ofrece a esa frecuencia, "offers":[{"bits","maxRate"}]}. "packet": lo que
    // anuncia no cabe en sus propios paquetes USB. "noRate": es el archivo, que no dice su frecuencia.
    static std::string refusalJson(const SourceFormat& s, const OutputCaps& caps);

private:
    enum EndState : int { kProducing = 0, kEof = 1, kEnded = 2 };
    enum PauseState { kPlaying, kFadingOut, kPaused };
    // Cómo están las muestras de un segmento en la cola, que es siempre de int32: palabras de cable, los bits de un
    // float32 (decodificadores en float) o palabras divididas por Converter::kHeadroom (convertidas).
    enum class Samples : uint8_t { Wire, Float, Headroom };
    // Un tramo de la cola: una pista, o lo que sigue a un salto. Lo crea el decodificador antes de escribir su primera
    // muestra; el consumidor lo recorre por `next` sin candado y solo le cambia `clips`.
    struct Segment {
        uint64_t start = 0; int trackId = 0; uint64_t offset = 0; uint64_t total = 0;   // en frames de cable
        SourceFormat source;
        Samples samples = Samples::Wire;
        uint32_t bits = 0;                       // precisión de sus muestras en la cola
        bool seek = false;                       // sigue la misma pista en otro punto: conserva su cuenta de recortes
        std::atomic<uint64_t> clips{0};          // muestras recortadas de esta pista
        std::atomic<Segment*> next{nullptr};
        Cut cut = Cut::None;      // la lectura se cortó (D-289): por qué, y en qué punto de la cola deja de sonar
        std::string failure;
        uint64_t failedAt = 0;
    };
    struct Command { enum Type { None, Seek, Jump } type = None; int trackId = 0; double seconds = 0; std::unique_ptr<Decoder> dec; };
    // A dónde manda la última orden (saltar, otra canción). Cumplirla puede tardar, porque hay que leer el archivo, y mientras
    // tanto suena lo que quedaba en la cola: desde que se acepta hasta que se oye, la posición que se informa es esta.
    struct Goal { int trackId = 0; bool seek = false; uint64_t offset = 0, total = 0, from = 0; };   // en frames de cable; from: dónde empieza en la cola
    static constexpr uint64_t kPending = ~0ull;   // Goal::from hasta que el decodificador la cumple

    void decodeLoop();
    size_t decodeChunk(Decoder& d, std::vector<int32_t>& out, bool& eof);
    bool fits(const SourceFormat& s) const;
    bool chainNext();                       // con mu_ tomado
    void markFailure(Decoder& d);           // con mu_ tomado: si d no terminó sino que se cortó, queda en su segmento
    void handleCommand();
    bool order(Command::Type type, int trackId, const SourceFormat& s, uint64_t offset);   // con mu_ tomado. false: la pista ya terminó
    bool reach(Decoder& d, uint64_t to) const;                                              // lleva d a ese punto. false: no se puede
    bool pending() const { return goal_.from == kPending; }                                // con mu_ tomado
    int aim() const { return pending() ? goal_.trackId : curId_; }                         // con mu_ tomado: dónde está, o va a estar, el decodificador
    void startSegment(uint64_t offset, uint64_t delay = 0, bool seek = false);     // con mu_ tomado
    const Segment* segmentAt(int64_t frame) const;              // con mu_ tomado: el que contiene ese frame de la cola
    void flushRing();
    bool needsConversion(const SourceFormat& s) const;
    uint32_t precision(const SourceFormat& s) const;    // bits que ocupan de verdad sus muestras en la cola
    bool sameConversion(const SourceFormat& s) const;   // la pista s usaría el conversor actual tal cual
    bool setupConverter(const SourceFormat& s);         // deja el conversor listo y limpio para la pista s
    bool writeOut(const std::vector<int32_t>& v);       // false si un comando interrumpió la escritura
    void endOfTrack();
    // Consumidor
    Segment* enter(uint64_t frame, uint64_t& end);              // el segmento de ese frame, y dónde empieza el siguiente
    void process(int32_t* out, size_t frames, uint64_t at);
    std::string describe(const SourceFormat& s) const;          // la conversión que necesita esa pista ("" si ninguna)
    double replayGain(const SourceFormat& s) const;             // ganancia lineal de esa pista con los ajustes de ahora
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
    std::vector<float> fltBuf_;
    bool rewind_ = false;                  // del hilo decodificador: cur_ ya se había empezado a leer, y suena desde el principio
    uint64_t startOffset_ = 0;             // seek pedido antes de prepare(), en unidades del archivo

    // Protege next_, cmd_, goal_ y segments_, y los cambios de cur_ y prev_. Nadie lee un archivo con él tomado: sin red serían
    // muchos segundos, y lo piden saltar, los informes y la salida al terminar.
    mutable std::mutex mu_;
    std::unique_ptr<Decoder> next_;
    mutable std::mutex anMu_;              // protege analyses_
    std::map<int, std::string> analyses_;  // D-140: por pista (trackId), cuando el análisis terminó
    void analyze(Decoder& d, const int32_t* pcm, size_t frames);   // del hilo decodificador
    int nextId_ = -1;
    bool rewindNext_ = false;              // next_ ya se había empezado a leer (ver rewind_)
    bool nextIsNew_ = false;               // next_ se cambió con una orden pendiente: es la que sigue a su destino
    Command cmd_;
    Goal goal_;
    std::list<Segment> segments_;
    std::atomic<Segment*> heard_{nullptr};   // por dónde va el consumidor: los anteriores ya no los mira

    std::unique_ptr<RingBuffer<int32_t>> ring_;
    std::thread thread_;
    std::atomic<bool> running_{false};
    std::atomic<bool> hurry_{false};       // también con una orden en cmd_ esperando al decodificador
    std::atomic<bool> leaving_{false};     // hurry_ por hurryUp(), no por una orden
    mutable std::atomic<int> endState_{kProducing};
    std::atomic<int> decoderTrack_{0};
    std::atomic<bool> flushPending_{false};
    std::atomic<uint64_t> flushUpTo_{0};
    std::atomic<bool> paused_{false};

    // Estado del consumidor (solo lo toca pull)
    PauseState pauseState_ = kPlaying;
    uint32_t rampLen_ = 0, rampIn_ = 0, rampOut_ = 0;
    uint8_t dopMarker_ = 0x05;
    std::vector<int32_t> scratch_;
    std::atomic<double> volTarget_{1.0};
    std::atomic<bool> muted_{false};
    double wantedGain() const { return muted_.load(std::memory_order_relaxed) ? 0 : volTarget_.load(std::memory_order_relaxed); }
    std::atomic<uint32_t> outBits_{24}, cable_{0};
    double gain_ = 1.0, gainGoal_ = 1.0, gainInc_ = 0;
    uint32_t gainLeft_ = 0;
    uint64_t rng_ = 0x9E3779B97F4A7C15ull;
    mutable Dsp dsp_;
    std::vector<double> dbuf_;                // un bloque de Dsp::kBlock, reservado en prepare()
    std::atomic<uint64_t> clips_{0};          // desde que se abrió la salida

    // ReplayGain: los ajustes. La ganancia sale de las etiquetas del segmento.
    std::atomic<int> rgMode_{0};
    std::atomic<double> rgUntagged_{0};
    std::atomic<bool> rgClip_{true};
    std::atomic<uint64_t> rgVersion_{0};
    uint64_t rgSeen_ = ~0ull;                 // del consumidor
    double rg_ = 1, rgGoal_ = 1, rgInc_ = 0;
    uint32_t rgLeft_ = 0;

    std::atomic<uint64_t> framesReal_{0};
    std::atomic<uint64_t> framesSilence_{0};
    std::atomic<uint64_t> underruns_{0};
    std::atomic<int> missedSeeks_{0};         // saltos que no se pudieron cumplir
    bool inUnderrun_ = false;
};

}  // namespace nimbeat
