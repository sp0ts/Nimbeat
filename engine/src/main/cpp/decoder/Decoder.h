#pragma once
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include "core/Format.h"
#include "engine/Analyzer.h"

namespace nimbeat {

// Lectura de un descriptor de archivo (de SAF) con pread, sin mover el cursor compartido.
class FileSource {
public:
    explicit FileSource(int fd);
    ~FileSource();
    size_t read(void* dst, size_t n);
    bool seek(int64_t offset, int origin);  // origin: 0 inicio, 1 actual, 2 fin
    int64_t tell() const { return pos_; }
    int64_t size() const { return size_; }
    bool ok() const { return fd_ >= 0; }
private:
    int fd_;
    int64_t pos_ = 0;
    int64_t size_ = 0;
};

class Decoder {
public:
    virtual ~Decoder() = default;
    virtual const SourceFormat& format() const = 0;
    // PCM: frames entrelazados, int32 justificado a la izquierda. Devuelve frames leídos (0 = fin).
    virtual size_t readPcm(int32_t* out, size_t frames) { return 0; }
    // DSD: un byte por canal y frame, entrelazado, bit más significativo = primero en el tiempo.
    virtual size_t readDsd(uint8_t* out, size_t frames) { return 0; }
    // Posición exacta en unidades del archivo (PCM: frames; DSD: bytes por canal). false si no se pudo.
    virtual bool seek(uint64_t pos) { return false; }
    // Análisis de la pista (D-140): lo crea y alimenta el motor mientras decodifica.
    std::unique_ptr<Analyzer> analyzer;
};

// Abre el archivo según su contenido (no por extensión). Devuelve nullptr y un mensaje si falla.
std::unique_ptr<Decoder> openDecoder(int fd, std::string& error);

}  // namespace nimbeat
