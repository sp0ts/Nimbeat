#include "decoder/Decoder.h"
#include <sys/stat.h>
#include <unistd.h>
#include <algorithm>

namespace nimbeat {

FileSource::FileSource(int fd) : fd_(dup(fd)) {
    struct stat st{};
    if (fd_ >= 0 && fstat(fd_, &st) == 0) size_ = st.st_size;
}

FileSource::~FileSource() { if (fd_ >= 0) close(fd_); }

size_t FileSource::read(void* dst, size_t n) {
    size_t done = 0;
    auto* p = static_cast<uint8_t*>(dst);
    while (done < n) {
        ssize_t r = pread(fd_, p + done, n - done, pos_);
        if (r <= 0) break;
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

}  // namespace nimbeat
