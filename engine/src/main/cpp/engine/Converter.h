#pragma once
#include <cstdint>
#include <string>
#include <vector>
#include "core/Format.h"

typedef struct soxr* soxr_t;

namespace nimbeat {

// DSD → PCM, primera etapa (D-30): FIR de fase lineal sobre el flujo de 1 bit, aplicado con tablas por byte, que
// decima a 352,8 kHz (familia 44,1) o 384 kHz (familia 48). El nivel es 0 dB: modulación del 100 % = fondo de escala
// PCM, así nunca recorta (el 0 dB de un SACD queda a −6 dBFS, como en la mayoría de los DAC con DSD nativo).
// Pasa banda plana (±0,001 dB) hasta 90 kHz; rechazo ≥ 83 dB desde 190 kHz y ≥ 90 dB desde 200 kHz. El ruido de DSD por encima del
// audio lo quita después el filtro de soxr al bajar a la frecuencia final.
class DsdDecimator {
public:
    void init(uint32_t dsdRate, uint32_t channels);
    static uint32_t rateFor(uint32_t dsdRate);   // a qué frecuencia decima
    uint32_t outRate() const { return outRate_; }
    uint32_t bytesPerOutput() const { return bytesPerOut_; }
    // in: un byte por canal y frame, entrelazado (MSB primero en el tiempo). Añade a out muestras estéreo.
    void process(const uint8_t* in, size_t frames, std::vector<double>& out);
    // Al final: empuja silencio para sacar las muestras que el retardo del filtro retuvo.
    void flush(std::vector<double>& out);
    void reset();

private:
    uint32_t channels_ = 2, bytesPerOut_ = 1, outRate_ = 0, tables_ = 0, mask_ = 0;
    std::vector<float> table_;               // tables_ × 256
    std::vector<uint8_t> hist_[2];           // últimos bytes por canal (potencia de dos)
    uint32_t pos_ = 0, phase_ = 0;
    uint32_t delay_ = 0, skip_ = 0;          // retardo de grupo del FIR en muestras de salida (se descarta al empezar)
};

// Convierte el audio de una pista al formato de cable cuando la salida no admite el original:
// remuestreo con soxr (D-15, calidad muy alta, fase lineal) y DSD → PCM. Trabaja siempre en estéreo.
class Converter {
public:
    struct Signature {
        bool dsd = false;
        uint32_t inRate = 0;    // PCM: Hz. DSD: frecuencia de bits.
        uint32_t outRate = 0;
        bool operator==(const Signature& o) const { return dsd == o.dsd && inRate == o.inRate && outRate == o.outRate; }
    };

    ~Converter();
    bool init(const Signature& sig, std::string& error);
    const Signature& signature() const { return sig_; }
    // Las muestras salen divididas por kHeadroom (D-290): remuestrear puede pasar de 0 dBFS entre muestras, y recortar
    // aquí no deja que el volumen lo salve. Quien las usa las multiplica. Sin esto salen a escala completa, saturadas.
    static constexpr int kHeadroom = 8;      // +18 dB; el redondeo queda a −179 dBFS
    void leaveHeadroom() { scale_ = 2147483648.0 / kHeadroom; }

    // PCM estéreo int32 justificado → añade a out frames estéreo int32 a outRate.
    void pushPcm(const int32_t* in, size_t frames, std::vector<int32_t>& out);
    // Lo mismo desde float, sin recortar lo que pase de 0 dBFS.
    void pushFloat(const float* in, size_t frames, std::vector<int32_t>& out);
    // DSD: un byte por canal y frame (channels 1 o 2) → añade a out frames estéreo int32.
    void pushDsd(const uint8_t* in, size_t frames, uint32_t channels, std::vector<int32_t>& out);
    // Fin real del audio: entrega lo que queda dentro del filtro.
    void drain(std::vector<int32_t>& out);
    // Tras un seek: empieza de nuevo sin arrastrar audio anterior.
    void reset();

    double ratio() const;   // frames de salida por frame de entrada (DSD: por byte por canal)
    // Frames de salida que todavía están dentro del filtro (lo ya entregado que aún no salió).
    uint64_t pending() const;
    std::string describe() const { return describe(sig_); }
    static std::string describe(const Signature& sig);   // lo que haría, sin prepararlo

private:
    void resample(const double* in, size_t frames, std::vector<int32_t>& out);
    void appendInt(const double* in, size_t frames, std::vector<int32_t>& out);

    Signature sig_;
    double scale_ = 2147483648.0;
    soxr_t soxr_ = nullptr;
    uint32_t midRate_ = 0;                   // frecuencia que entra a soxr
    DsdDecimator dsd_;
    uint32_t dsdChannels_ = 0;
    std::vector<double> in_, out_;
    uint64_t inUnits_ = 0, outFrames_ = 0;   // desde init o reset
};

// Frecuencia PCM de destino para convertir DSD: 88,2 kHz (DSD64 y DSD128) o 176,4 kHz (DSD256 en adelante);
// familia de 48 kHz si el DSD lo es.
uint32_t pcmRateForDsd(uint32_t dsdRate);
// Elige la frecuencia de salida para `rate` entre las que acepta la salida (vacío = todas).
// Igual si está; si no, el menor múltiplo entero disponible, luego la menor mayor, y si no la mayor que haya.
uint32_t pickRate(uint32_t rate, const std::vector<uint32_t>& accepted);

}  // namespace nimbeat
