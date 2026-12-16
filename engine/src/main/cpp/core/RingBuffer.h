#pragma once
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <vector>

namespace nimbeat {

// Cola de un productor y un consumidor, sin bloqueos. Capacidad en elementos (potencia de dos).
// Los contadores de escritura y lectura son acumulados: sirven como "reloj" de la posición (D-11).
template <typename T>
class RingBuffer {
public:
    explicit RingBuffer(size_t capacityPow2) : buf_(capacityPow2), mask_(capacityPow2 - 1) {}

    size_t capacity() const { return buf_.size(); }
    size_t available() const { return w_.load(std::memory_order_acquire) - r_.load(std::memory_order_acquire); }
    size_t space() const { return capacity() - available(); }
    size_t writeCount() const { return w_.load(std::memory_order_acquire); }
    size_t readCount() const { return r_.load(std::memory_order_acquire); }

    size_t write(const T* src, size_t n) {
        const size_t w = w_.load(std::memory_order_relaxed);
        const size_t r = r_.load(std::memory_order_acquire);
        n = std::min(n, capacity() - (w - r));
        for (size_t i = 0; i < n; ++i) buf_[(w + i) & mask_] = src[i];
        w_.store(w + n, std::memory_order_release);
        return n;
    }

    size_t read(T* dst, size_t n) {
        const size_t r = r_.load(std::memory_order_relaxed);
        const size_t w = w_.load(std::memory_order_acquire);
        n = std::min(n, w - r);
        for (size_t i = 0; i < n; ++i) dst[i] = buf_[(r + i) & mask_];
        r_.store(r + n, std::memory_order_release);
        return n;
    }

    // Solo el consumidor: descarta todo lo anterior a `index` (contador acumulado de escritura).
    void skipTo(size_t index) {
        const size_t r = r_.load(std::memory_order_relaxed);
        const size_t w = w_.load(std::memory_order_acquire);
        if (index > r) r_.store(std::min(index, w), std::memory_order_release);
    }

private:
    std::vector<T> buf_;
    size_t mask_;
    std::atomic<size_t> w_{0};
    std::atomic<size_t> r_{0};
};

}  // namespace nimbeat
