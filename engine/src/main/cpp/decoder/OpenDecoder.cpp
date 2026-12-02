#include <unistd.h>
#include <algorithm>
#include <cstring>
#include "decoder/Decoder.h"

namespace nimbeat {

std::unique_ptr<Decoder> openFlac(int fd);
std::unique_ptr<Decoder> openWav(int fd);
std::unique_ptr<Decoder> openDsf(int fd, std::string& error);
std::unique_ptr<Decoder> openDff(int fd, std::string& error);

std::unique_ptr<Decoder> openDecoder(int fd, std::string& error) {
    uint8_t magic[12] = {};
    if (pread(fd, magic, sizeof magic, 0) < 4) { error = "No se pudo leer el archivo"; return nullptr; }
    if (memcmp(magic, "fLaC", 4) == 0 || memcmp(magic, "ID3", 3) == 0) {
        if (auto d = openFlac(fd)) return d;
    }
    if (memcmp(magic, "DSD ", 4) == 0) return openDsf(fd, error);
    if (memcmp(magic, "FRM8", 4) == 0) return openDff(fd, error);
    if (memcmp(magic, "RIFF", 4) == 0 || memcmp(magic, "RF64", 4) == 0 || memcmp(magic, "FORM", 4) == 0 ||
        memcmp(magic, "riff", 4) == 0) {
        if (auto d = openWav(fd)) return d;
    }
    if (error.empty())
        error = "Formato no admitido en la fase 0 (se aceptan FLAC, WAV, AIFF, DSF y DFF)";
    return nullptr;
}

}  // namespace nimbeat
