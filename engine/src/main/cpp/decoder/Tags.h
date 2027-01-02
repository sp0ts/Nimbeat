#pragma once
#include <cstdint>
#include <memory>
#include <string>
#include <vector>
#include "decoder/Decoder.h"

namespace nimbeat {

struct FileTags {
    std::string title, artist, album;
    std::vector<uint8_t> cover;   // la imagen tal como está en el archivo
};

// Lo básico de un archivo suelto, con FFmpeg. No reemplaza al lector de la biblioteca (D-91): es para la app de prueba
// de Windows. En DSD no lee nada, porque FFmpeg se compila sin esos formatos.
FileTags readTags(std::shared_ptr<ByteSource> src, bool withCover);

}  // namespace nimbeat
