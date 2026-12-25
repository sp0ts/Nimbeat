#include "decoder/Decoder.h"
#include <algorithm>
#include <utility>
#ifdef _WIN32
#include <windows.h>
#include <io.h>
#else
#include <sys/stat.h>
#include <unistd.h>
#endif

namespace nimbeat {

namespace {

#ifdef _WIN32
class HandleSource final : public ByteSource {
public:
    explicit HandleSource(HANDLE h) : h_(h) {
        LARGE_INTEGER s{};
        if (GetFileSizeEx(h_, &s)) size_ = s.QuadPart;
    }
    ~HandleSource() override { CloseHandle(h_); }
    int64_t size() const override { return size_; }
    int64_t readAt(void* dst, size_t n, int64_t offset) override {
        OVERLAPPED at{};   // con la posición aquí, la lectura no depende del cursor del archivo
        at.Offset = (DWORD)offset;
        at.OffsetHigh = (DWORD)(offset >> 32);
        DWORD got = 0;
        if (ReadFile(h_, dst, (DWORD)std::min<size_t>(n, 1u << 30), &got, &at)) return got;
        return GetLastError() == ERROR_HANDLE_EOF ? 0 : -1;
    }
private:
    HANDLE h_;
    int64_t size_ = 0;
};
#else
// pread no mueve el cursor, que se comparte con el descriptor original.
class FdSource final : public ByteSource {
public:
    explicit FdSource(int fd) : fd_(fd) {
        struct stat st{};
        if (fstat(fd_, &st) == 0) size_ = st.st_size;
    }
    ~FdSource() override { close(fd_); }
    int64_t size() const override { return size_; }
    int64_t readAt(void* dst, size_t n, int64_t offset) override { return pread(fd_, dst, n, offset); }
private:
    int fd_;
    int64_t size_ = 0;
};
#endif

}  // namespace

#ifdef _WIN32
std::shared_ptr<ByteSource> fdSource(int fd) {
    HANDLE copy = nullptr;
    const HANDLE self = GetCurrentProcess();
    if (fd < 0 || !DuplicateHandle(self, (HANDLE)_get_osfhandle(fd), self, &copy, 0, FALSE, DUPLICATE_SAME_ACCESS)) return nullptr;
    return std::make_shared<HandleSource>(copy);
}

std::shared_ptr<ByteSource> pathSource(const std::string& path) {
    const int n = MultiByteToWideChar(CP_UTF8, 0, path.c_str(), -1, nullptr, 0);
    if (n <= 0) return nullptr;
    std::wstring w(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, path.c_str(), -1, w.data(), n);
    const HANDLE h = CreateFileW(w.c_str(), GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE, nullptr,
                                 OPEN_EXISTING, FILE_FLAG_SEQUENTIAL_SCAN, nullptr);
    if (h == INVALID_HANDLE_VALUE) return nullptr;
    return std::make_shared<HandleSource>(h);
}
#else
std::shared_ptr<ByteSource> fdSource(int fd) {
    const int copy = fd >= 0 ? dup(fd) : -1;
    if (copy < 0) return nullptr;
    return std::make_shared<FdSource>(copy);
}
#endif

FileSource::FileSource(std::shared_ptr<ByteSource> src) : src_(std::move(src)), size_(src_ ? src_->size() : 0) {}

size_t FileSource::read(void* dst, size_t n) {
    if (!src_) return 0;
    size_t done = 0;
    auto* p = static_cast<uint8_t*>(dst);
    while (done < n) {
        const int64_t r = src_->readAt(p + done, n - done, pos_);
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
