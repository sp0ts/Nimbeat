#include <cstring>
#include "decoder/Decoder.h"

namespace nimbeat {

std::unique_ptr<Decoder> openDsf(std::shared_ptr<ByteSource> src, std::string& error);
std::unique_ptr<Decoder> openDff(std::shared_ptr<ByteSource> src, std::string& error);
std::unique_ptr<Decoder> openFfmpeg(std::shared_ptr<ByteSource> src, std::string& error);

// DSD va por nuestros lectores para entregar los bits intactos (D-12); todo lo demás, por FFmpeg.
// Se decide por el contenido, no por la extensión.
std::unique_ptr<Decoder> openDecoder(std::shared_ptr<ByteSource> src, std::string& error) {
    uint8_t magic[4] = {};
    if (!src || FileSource(src).read(magic, sizeof magic) < sizeof magic) { error = "No se pudo leer el archivo"; return nullptr; }
    if (memcmp(magic, "DSD ", 4) == 0) return openDsf(std::move(src), error);
    if (memcmp(magic, "FRM8", 4) == 0) return openDff(std::move(src), error);
    return openFfmpeg(std::move(src), error);
}

}  // namespace nimbeat
