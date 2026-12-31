#pragma once
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <utility>
#include "core/Format.h"
#include "engine/Analyzer.h"

namespace nimbeat {

// Repeticiones de una lectura que falla. Con la nube cada intento dura unos 3 s sin red.
constexpr int kInsist = 3;        // sonando, en cada tropiezo; buscando el punto de un salto, en total
constexpr int kInsistOpen = 1;    // al abrir, en total: se lee en muchas partes, y sin red no se espera de más

// Lectura de un descriptor de archivo (de SAF) con pread, sin mover el cursor compartido. Una lectura que falla se repite
// en el mismo punto, porque la nube suele volver en segundos (D-289): quien lee solo se entera si no volvió.
class FileSource {
public:
    // hurry: mientras valga true, alguien espera (detener, otra canción, cancelar) y las lecturas que fallan no se repiten.
    explicit FileSource(int fd, const std::atomic<bool>* hurry = nullptr);
    ~FileSource();
    // Bytes leídos: menos de n si se acabó el archivo o si no se pudo leer más; error() dice cuál de las dos.
    size_t read(void* dst, size_t n);
    bool seek(int64_t offset, int origin);  // origin: 0 inicio, 1 actual, 2 fin
    int error() const { return error_; }    // errno si la última lectura se rindió; 0 si llegó todo o se acabó el archivo
    // Cuántas veces se repite lo que falla: en cada tropiezo (each) o en total desde aquí. Al crearlo, kInsistOpen en total.
    void insist(int times, bool each) { spare_ = times; each_ = each ? times : 0; }
    bool hurried() const { return hurry_ && hurry_->load(); }
    int64_t tell() const { return pos_; }
    int64_t size() const { return size_; }
    bool ok() const { return fd_ >= 0; }
private:
    int64_t readAt(void* dst, size_t n, int64_t offset);   // 0 = fin; negativo = error
    int fd_;
    int64_t pos_ = 0;
    int64_t size_ = 0;
    const std::atomic<bool>* hurry_;
    int error_ = 0;
    int each_ = 0, spare_ = 0;   // repeticiones que devuelve cada lectura que resulta, y las que quedan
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
    // Posición exacta en unidades del archivo (PCM: frames; DSD: bytes por canal). false si no se pudo: entonces no entrega más
    // audio hasta otro salto, porque no sería el de esa posición (D-296). Si fue por no poder leer, lo dice cut().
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

// Abre el archivo según su contenido (no por extensión). Devuelve nullptr y un mensaje si falla. hurry: ver FileSource.
std::unique_ptr<Decoder> openDecoder(int fd, std::string& error, const std::atomic<bool>* hurry = nullptr);
// Tras un openDecoder que falló en este hilo: el errno de una lectura que no llegó (sin red, tarjeta), o 0 si todo se leyó y el
// problema es el archivo. Con lo primero vale la pena volver a intentarlo (D-342).
int openReadError();

}  // namespace nimbeat
