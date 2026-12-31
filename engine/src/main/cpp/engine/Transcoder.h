#pragma once
#include <atomic>
#include <cstdint>
#include <string>
#include <utility>
#include <vector>

namespace nimbeat {

// Calidades de descarga que se convierten en el teléfono (D-148). La "Máxima" no pasa por aquí: guarda el original.
enum class TranscodeTarget : int {
    Flac16 = 1,    // Intermedia: FLAC 16 bits a 44,1 o 48 kHz (88,2/176,4 → 44,1; 96/192 → 48) con dither. DSD → FLAC 24/88,2.
    Opus160 = 2,   // Bajo espacio: Opus 160 kbps a 48 kHz, estéreo.
};

// Estado compartido con quien llama: cancelar desde otro hilo y ver el avance.
struct TranscodeJob {
    std::atomic<bool> cancel{false};
    std::atomic<uint64_t> done{0};    // en unidades del archivo (PCM: frames; DSD: bytes por canal)
    std::atomic<uint64_t> total{0};
};

// Convierte el archivo abierto en `fd` (el descriptor sigue siendo de quien llama) y lo escribe en `outPath`.
// `tags` son las etiquetas que se escriben (TITLE, ARTIST…); la ganancia de ReplayGain se copia del original.
// Devuelve un JSON: {"format":"FLAC","rate":48000,"bits":16,"kbps":…,"seconds":…} o {"error":"…"} (con "cancelled":true
// si se canceló). `outPath` aparece solo si el origen se leyó entero y todo se escribió (D-289); si no, queda como estaba.
std::string transcodeFile(int fd, const std::string& outPath, TranscodeTarget target,
                          const std::vector<std::pair<std::string, std::string>>& tags, TranscodeJob* job);

// Frecuencia de salida de la calidad Intermedia para un PCM de `rate` Hz.
uint32_t intermediateRate(uint32_t rate);

}  // namespace nimbeat
