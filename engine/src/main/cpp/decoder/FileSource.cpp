#include "decoder/Decoder.h"
#include <sys/stat.h>
#include <unistd.h>
#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <cstring>

namespace nimbeat {

FileSource::FileSource(int fd) : fd_(dup(fd)) {
    struct stat st{};
    if (fd_ >= 0 && fstat(fd_, &st) == 0) size_ = st.st_size;
}

FileSource::~FileSource() { if (fd_ >= 0) close(fd_); }

int64_t FileSource::readAt(void* dst, size_t n, int64_t offset) {
    ssize_t r;
    do r = pread(fd_, dst, n, offset); while (r < 0 && errno == EINTR);
    return r;
}

size_t FileSource::read(void* dst, size_t n) {
    size_t done = 0;
    auto* p = static_cast<uint8_t*>(dst);
    while (done < n) {
        const int64_t r = readAt(p + done, n - done, pos_);
        if (r < 0 && size_ > 0 && pos_ >= size_) break;   // ya no quedaba nada por leer
        if (r < 0) {
            error_ = errno ? errno : EIO;
            if (std::find(missing_.begin(), missing_.end(), pos_) == missing_.end()) missing_.push_back(pos_);
        }
        if (r <= 0) break;
        std::erase_if(missing_, [&](int64_t at) { return at >= pos_ && at < pos_ + r; });
        done += (size_t)r;
        pos_ += r;
    }
    return done;
}

bool FileSource::seek(int64_t offset, int origin) {
    int64_t base = origin == 0 ? 0 : origin == 1 ? pos_ : size_;
    int64_t np = base + offset;
    if (np < 0 || np > size_) return false;
    pos_ = np;
    return true;
}

std::string readFailure(int error) { return std::string("No se pudo seguir leyendo el archivo (") + strerror(error) + ")"; }

std::string incomplete(double has, double wants) {
    char b[96];
    snprintf(b, sizeof b, "El archivo está incompleto: tiene %.1f de %.1f s", has, wants);
    return b;
}

}  // namespace nimbeat
