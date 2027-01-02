#pragma once
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <vector>

namespace nimbeat {

// Procesado de la señal (fase 5, D-60 a D-64, D-126): preamplificación, ecualizador de filtros biquad,
// crossfeed para audífonos y balance. Todo en doble precisión, en el consumidor (la salida), antes del volumen
// y del dither: los cambios suenan al instante y pasan de la curva vieja a la nueva con un fundido de 20 ms.
// Sin nada activo no se toca la señal (bit-perfect, D-64).

enum class EqType : int { Peak = 0, LowShelf = 1, HighShelf = 2, LowPass = 3, HighPass = 4, Notch = 5, BandPass = 6 };

struct EqBand {
    EqType type = EqType::Peak;
    double freq = 1000;    // Hz
    double gainDb = 0;     // solo pico y shelves
    double q = 0.707;
};

struct DspConfig {
    static constexpr int kMaxBands = 32;
    bool eqOn = false;
    double preampDb = 0;           // ya calculada (la automática la calcula la app con la misma curva)
    int bands = 0;
    EqBand band[kMaxBands];
    double balance = 0;            // −1 (solo izquierda) … 0 … +1 (solo derecha)
    int crossfeed = 0;             // 0 apagado, 1 suave, 2 medio, 3 fuerte
    // Algo de esto cambia la señal.
    bool active() const;
};

// Coeficientes RBJ ("Audio EQ Cookbook", R. Bristow-Johnson) normalizados (a0 = 1).
struct BiquadCoef { double b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0; };
BiquadCoef biquadFor(const EqBand& b, double rate);
// Respuesta en dB de una banda a la frecuencia f (para pruebas; la app tiene su propia copia para la curva).
double biquadDb(const BiquadCoef& c, double f, double rate);

class Dsp {
public:
    Dsp();
    // Cualquier hilo. Entra en el próximo bloque del consumidor, con fundido.
    void set(const DspConfig& c);
    DspConfig config();   // la última que se pidió
    // Consumidor, antes de cada bloque: toma la configuración nueva (si la hay) para `rate` Hz y dice si hay que
    // pasar la señal por process() (algo activo, o fundiendo hacia apagado).
    bool update(uint32_t rate);
    // Consumidor: frames entrelazados en [-1, 1) con `ch` canales. Como mucho kBlock frames.
    void process(double* buf, size_t frames, uint32_t ch);
    // Tras abrir una salida nueva o un salto: filtros limpios.
    void reset();
    static constexpr size_t kBlock = 1024;

private:
    struct Chain {
        bool active = false;
        double pre = 1;
        int n = 0;
        BiquadCoef c[DspConfig::kMaxBands];
        double z[DspConfig::kMaxBands][2][2] = {};   // estado TDF-II por banda y canal
        bool xf = false;
        double xLoA = 0, xLoB = 0, xHiA0 = 1, xHiA1 = 0, xHiB = 0, xGain = 1;
        double xLo[2] = {}, xHi[2] = {}, xPrev[2] = {};
        double balL = 1, balR = 1;
        void build(const DspConfig& c, double rate);
        void clear();
        void run(double* buf, size_t frames, uint32_t ch);
    };

    std::mutex mu_;
    DspConfig pending_;
    std::atomic<uint64_t> version_{0};
    // consumidor
    DspConfig cfg_;
    uint64_t seen_ = 0;
    uint32_t rate_ = 0;
    Chain cur_, next_;
    bool fading_ = false;
    uint32_t fadeLen_ = 0, fadeLeft_ = 0;
    std::vector<double> tmp_;
};

}  // namespace nimbeat
