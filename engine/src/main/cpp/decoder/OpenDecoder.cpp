#include <cstring>
#include "decoder/Decoder.h"

namespace nimbeat {

std::unique_ptr<Decoder> openDsf(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry);
std::unique_ptr<Decoder> openDff(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry);
std::unique_ptr<Decoder> openFfmpeg(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry);
void forgetReadErrors();   // de FileSource.cpp: ver openReadError

// DSD va por nuestros lectores para entregar los bits intactos (D-12); todo lo demás, por FFmpeg.
// Se decide por el contenido, no por la extensión.
std::unique_ptr<Decoder> openDecoder(std::shared_ptr<ByteSource> bytes, std::string& error, const std::atomic<bool>* hurry) {
    uint8_t magic[4] = {};
    forgetReadErrors();
    FileSource src(bytes, hurry);
    if (src.read(magic, sizeof magic) < sizeof magic) {
        error = "No se pudo leer el archivo" + (src.error() ? std::string(" (") + strerror(src.error()) + ")" : "");
        return nullptr;
    }
    if (memcmp(magic, "DSD ", 4) == 0) return openDsf(std::move(bytes), error, hurry);
    if (memcmp(magic, "FRM8", 4) == 0) return openDff(std::move(bytes), error, hurry);
    return openFfmpeg(std::move(bytes), error, hurry);
}

}  // namespace nimbeat
