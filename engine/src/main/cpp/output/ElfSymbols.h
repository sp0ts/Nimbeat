#pragma once
#include <cstdint>
#include <functional>
#include <string>

namespace nimbeat {

// Busca funciones de una biblioteca del sistema que ya está cargada en el proceso, leyendo su tabla de símbolos del
// archivo (D-137). Desde Android 7 una app no puede abrir con dlopen las bibliotecas privadas del sistema, pero el
// proceso de la app ya las tiene cargadas: basta saber dónde quedó cada una y sumar la posición del símbolo.
class ElfSymbols {
public:
    // [soname]: el nombre del archivo, por ejemplo "libaudioclient.so". false si no está cargada o no se pudo leer.
    bool open(const char* soname);
    // Dirección del símbolo exacto, o nullptr.
    void* find(const char* name) const;
    // Recorre los símbolos de función definidos; [visit] devuelve false para detenerse.
    void each(const std::function<bool(const char* name, void* address)>& visit) const;

    const std::string& path() const { return path_; }
    const std::string& error() const { return error_; }
    ~ElfSymbols();

private:
    std::string path_, error_;
    uintptr_t bias_ = 0;
    const uint8_t* map_ = nullptr;
    size_t size_ = 0;
    const uint8_t* syms_ = nullptr;
    size_t symCount_ = 0, symSize_ = 0;
    const char* strs_ = nullptr;
    size_t strSize_ = 0;
};

}  // namespace nimbeat
