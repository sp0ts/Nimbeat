#pragma once
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

#include "core/Format.h"

namespace nimbeat {

// Análisis de una pista PCM mientras se decodifica (D-140). Mira los primeros 30 s que suenan (sin contar el silencio)
// y no cambia el audio. Tres cosas:
//  - MQA (D-31): la firma de sincronía de 36 bits que MQA esconde en los bits bajos de (izquierdo XOR derecho), y en
//    los bits que siguen, la frecuencia original y si es MQA Studio. Solo se detecta; no se decodifica.
//  - Bits reales: si un archivo de 24 bits tiene siempre en cero los bits de abajo, es un 16 bits rellenado.
//  - Corte de frecuencia: un espectro promedio (FFT) y el "acantilado" más marcado. Un 96 kHz con corte en ~22 kHz viene
//    de un CD (o de 48 kHz); un archivo sin pérdida con corte en 16 kHz viene probablemente de un MP3 o AAC.
// Se usa desde el hilo decodificador; json() se pide desde otro hilo a través de Engine (con su propio mutex).
class Analyzer {
public:
    explicit Analyzer(const SourceFormat& s);
    // Solo MQA (D-145): sin espectro, mira [seconds] con sonido y para apenas encuentra la firma.
    Analyzer(const SourceFormat& s, double seconds, bool mqaOnly);
    // Frames entrelazados de la pista, int32 justificado a la izquierda (como los entrega el decodificador).
    void feed(const int32_t* pcm, size_t frames);
    bool done() const { return done_; }
    // Termina con lo que haya (fin de la pista). Sin suficiente audio, el veredicto queda "short".
    void finish();
    std::string json() const;

    static constexpr int kFft = 4096;

private:
    void window();
    void verdict();

    SourceFormat fmt_;
    uint32_t ch_;
    bool enabled_;
    bool mqaOnly_ = false;
    bool done_ = false;
    uint64_t limit_;            // frames a analizar (30 s)
    uint64_t seen_ = 0;         // frames con sonido analizados
    uint64_t fed_ = 0;          // frames recibidos (con silencio)

    // MQA: un registro de 36 bits por cada posición de bit (de las 24 de abajo).
    uint64_t mqaReg_[24] = {};
    int mqaHits_[24] = {};
    int mqaPos_ = -1;
    // Tras una firma, los 34 bits siguientes de esa posición traen la frecuencia original y si es "Studio".
    int tailPos_ = -1, tailN_ = 0;
    uint64_t tail_ = 0;
    uint32_t mqaRate_ = 0;
    bool mqaStudio_ = false;
    void mqaTail();

    // Bits: OR de todas las muestras (justificadas a la izquierda).
    uint32_t orBits_ = 0;

    // Espectro.
    std::vector<double> buf_;   // ventana en curso (mono)
    std::vector<double> power_; // potencia acumulada por bin
    int windows_ = 0;

    // Resultado.
    int realBits_ = 0;
    int cutoffHz_ = 0;
    double dropDb_ = 0;
    bool upsampled_ = false, lossy_ = false, padded_ = false;
    std::string verdict_ = "pending";
};

// Revisa MQA en un archivo sin reproducirlo (D-145): decodifica hasta [seconds] con sonido. JSON del análisis, o
// {"error":...} si no se pudo abrir.
std::string analyzeMqaFile(int fd, double seconds);

}  // namespace nimbeat
