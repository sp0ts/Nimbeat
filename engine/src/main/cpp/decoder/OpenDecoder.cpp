#include <unistd.h>
#include <cstring>
#include "decoder/Decoder.h"

namespace nimbeat {

std::unique_ptr<Decoder> openDsf(int fd, std::string& error);
std::unique_ptr<Decoder> openDff(int fd, std::string& error);
std::unique_ptr<Decoder> openFfmpeg(int fd, std::string& error);

// DSD va por nuestros lectores para entregar los bits intactos (D-12); todo lo demás, por FFmpeg.
// Se decide por el contenido, no por la extensión.
std::unique_ptr<Decoder> openDecoder(int fd, std::string& error) {
    uint8_t magic[4] = {};
    if (pread(fd, magic, sizeof magic, 0) < 4) { error = "No se pudo leer el archivo"; return nullptr; }
    if (memcmp(magic, "DSD ", 4) == 0) return openDsf(fd, error);
    if (memcmp(magic, "FRM8", 4) == 0) return openDff(fd, error);
    return openFfmpeg(fd, error);
}

}  // namespace nimbeat
