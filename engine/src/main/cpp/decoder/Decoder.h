#pragma once
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <utility>
#include <vector>
#include "core/Format.h"
#include "engine/Analyzer.h"

namespace nimbeat {

// Lectura de un descriptor de archivo (de SAF) con pread, sin mover el cursor compartido.
class FileSource {
public:
    explicit FileSource(int fd);
    ~FileSource();
    // Bytes leídos: menos de n si se acabó el archivo o si la lectura falló; error() dice cuál de las dos.
    size_t read(void* dst, size_t n);
    bool seek(int64_t offset, int origin);  // origin: 0 inicio, 1 actual, 2 fin
    // errno de una lectura que falló, mientras esos bytes sigan sin llegar. Si después se leen, el error quedó superado.
    int error() const { return missing_.empty() ? 0 : error_; }
    void clearError() { error_ = 0; missing_.clear(); }
    int64_t tell() const { return pos_; }
    int64_t size() const { return size_; }
    bool ok() const { return fd_ >= 0; }
private:
    int64_t readAt(void* dst, size_t n, int64_t offset);   // 0 = fin; negativo = error
    int fd_;
    int64_t pos_ = 0;
    int64_t size_ = 0;
    int error_ = 0;
    std::vector<int64_t> missing_;   // dónde falló cada lectura que todavía no se recupera
};

// Por qué se cortó una canción (D-289): la lectura falló (tarjeta, nube, memoria) o al archivo le falta audio.
enum class Cut { None, Read, Short };

class Decoder {
public:
    virtual ~Decoder() = default;
    virtual const SourceFormat& format() const = 0;
    // PCM: frames entrelazados, int32 justificado a la izquierda. Devuelve frames leídos (0 = fin).
    virtual size_t readPcm(int32_t* out, size_t frames) { return 0; }
    // Los formatos con pérdida se decodifican en float y pueden pasar de 0 dBFS: así se leen sin recortar (D-290).
    virtual bool readsFloat() const { return false; }
    virtual size_t readFloat(float* out, size_t frames) { return 0; }
    // DSD: un byte por canal y frame, entrelazado, bit más significativo = primero en el tiempo.
    virtual size_t readDsd(uint8_t* out, size_t frames) { return 0; }
    // Cuando readPcm o readDsd devuelven 0: None si la canción terminó; si no, se cortó, y failure() lo explica.
    // Un salto lo borra.
    Cut cut() const { return cut_; }
    const std::string& failure() const { return failure_; }
    // Posición exacta en unidades del archivo (PCM: frames; DSD: bytes por canal). false si no se pudo.
    virtual bool seek(uint64_t pos) { return false; }
    // Análisis de la pista (D-140): lo crea y alimenta el motor mientras decodifica.
    std::unique_ptr<Analyzer> analyzer;
protected:
    void cutHere(Cut cut, std::string why) { cut_ = cut; failure_ = std::move(why); }
private:
    Cut cut_ = Cut::None;
    std::string failure_;
};

// «No se pudo seguir leyendo el archivo (motivo del sistema)».
std::string readFailure(int error);
// «El archivo está incompleto: tiene 1,5 de 3,0 s».
std::string incomplete(double has, double wants);

// Abre el archivo según su contenido (no por extensión). Devuelve nullptr y un mensaje si falla.
std::unique_ptr<Decoder> openDecoder(int fd, std::string& error);

}  // namespace nimbeat
