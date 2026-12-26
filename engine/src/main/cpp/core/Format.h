#pragma once
#include <cmath>
#include <cstdint>
#include <string>
#include <vector>

namespace nimbeat {

enum class StreamKind { Pcm, Dsd };

// Formato tal como viene en el archivo.
struct SourceFormat {
    StreamKind kind = StreamKind::Pcm;
    uint32_t sampleRate = 0;     // PCM: Hz. DSD: frecuencia de bits por canal (2.822.400 para DSD64).
    uint32_t channels = 0;
    uint32_t bitsPerSample = 0;  // PCM: bits válidos. DSD: 1.
    uint64_t totalFrames = 0;    // PCM: frames. DSD: bytes por canal (8 bits DSD cada uno).
    uint32_t bitrate = 0;        // bits por segundo según el archivo (0 si no se conoce).
    bool floatSource = false;
    bool lossless = true;        // false para MP3, AAC, Opus, Vorbis (el decodificador entrega float: se pasa a 32 bits).
    std::string codec;
    // ReplayGain de las etiquetas (NAN si no hay). Picos lineales (0 si no hay).
    double rgTrackGain = NAN, rgAlbumGain = NAN, rgTrackPeak = 0, rgAlbumPeak = 0;
};

// Cómo se envía DSD al DAC.
enum class DsdMode : int {
    DoP = 0,              // DSD sobre PCM 24 bit (marcadores 0x05/0xFA).
    NativeMsbFirst = 1,   // DSD nativo, palabra de 32 bit, primer byte en el tiempo enviado primero.
    NativeLsbFirst = 2,   // DSD nativo, mismo contenido con el orden de bytes invertido en la palabra.
};

// Formato "de cable": lo que la salida recibe del motor, una palabra int32 por canal y frame.
// PCM y DoP: muestra justificada a la izquierda (los bits válidos arriba).
// DSD nativo: 4 bytes DSD; los 4 bytes de la palabra se envían en orden little-endian.
struct WireFormat {
    uint32_t sampleRate = 0;
    uint32_t channels = 0;
    uint32_t validBits = 0;
    bool dop = false;
    bool nativeDsd = false;
    uint32_t dsdRate = 0;
    // Conversión en el motor (D-15, D-30): la salida no admite el formato original.
    uint32_t sourceRate = 0;     // frecuencia original si se remuestrea (PCM) o frecuencia de bits si es DSD → PCM
    bool resampled = false;
    bool dsdToPcm = false;
    // Con un DAC USB (D-292): los bits del formato que recibe, elegidos junto con la frecuencia. Pueden ser más que validBits
    // (relleno con ceros) o menos que los de la pista (se cuantiza con dither). 0: la salida no se negocia así.
    uint32_t cableBits = 0;
    bool refused = false;        // el DAC no ofrece un formato que sirva sin quitarle bits, y nadie lo permitió; o la pista no dice su frecuencia
};

// Lo más que puede pasar una muestra de 0 dBFS antes del volumen: +12 dB. La música muy fuerte en MP3 llega a 1,2–1,4, y lo
// peor que se pudo fabricar, a 3,9. Más que eso es un archivo dañado, y no puede sonar muy por encima del volumen puesto.
inline constexpr int kMaxPeak = 4;

// De −1…1 a una palabra de cable, con saturación. float32 tiene 24 bits de mantisa: la conversión no pierde nada.
inline int32_t toWire(double v) {
    const double s = std::nearbyint(v * 2147483648.0);
    if (s >= 2147483647.0) return INT32_MAX;
    if (s <= -2147483648.0) return INT32_MIN;
    return (int32_t)s;
}

// Un formato PCM estéreo que el DAC ofrece de verdad: esos bits a esa frecuencia, juntos.
struct PcmFormat { uint32_t rate = 0, bits = 0; };

// Lo que acepta la salida elegida. Sin frecuencias = acepta cualquiera.
struct OutputCaps {
    std::vector<uint32_t> rates;
    bool dsdToPcm = false;       // DSD convertido a PCM en vez de DoP o nativo
    // DAC USB (D-292): `formats` es todo lo que ofrece y `rates` no cuenta.
    bool dac = false;
    std::vector<PcmFormat> formats;
    std::vector<PcmFormat> tight;   // los anuncia y no se pueden usar: no caben en sus paquetes USB. Solo para explicarlo
    bool reduceBits = false;     // se permite quitarle bits, con dither, a una pista sin pérdida que no cabe
    // Nimbeat va a calcular sobre lo que suene (volumen, ecualizador, ReplayGain): con 24 bits o más, si los hay a esa frecuencia,
    // el redondeo queda muy por debajo de la música (D-341). Una pista de 16 que no se toque sale igual, con ceros detrás.
    bool processed = false;
};

}  // namespace nimbeat
