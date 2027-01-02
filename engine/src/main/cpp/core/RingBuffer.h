#pragma once
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <vector>

namespace nimbeat {

// Cola de un productor y un consumidor, sin bloqueos. Capacidad en elementos (potencia de dos).
// Los contadores de escritura y lectura son acumulados: sirven como "reloj" de la posición (D-11). De 64 bits siempre: con
// size_t, en un teléfono de 32 bits darían la vuelta y la posición con ellos (13 h a 44,1 kHz, menos de 1 h en DSD256 por DoP).
template <typename T>
class RingBuffer {
public:
    explicit RingBuffer(size_t capacityPow2) : buf_(capacityPow2), mask_(capacityPow2 - 1) {}

    size_t capacity() const { return buf_.size(); }
    size_t available() const { return (size_t)(w_.load(std::memory_order_acquire) - r_.load(std::memory_order_acquire)); }
    size_t space() const { return capacity() - available(); }
    uint64_t writeCount() const { return w_.load(std::memory_order_acquire); }
    uint64_t readCount() const { return r_.load(std::memory_order_acquire); }

    size_t write(const T* src, size_t n) {
        const uint64_t w = w_.load(std::memory_order_relaxed);
        const uint64_t r = r_.load(std::memory_order_acquire);
        n = std::min(n, capacity() - (size_t)(w - r));
        for (size_t i = 0; i < n; ++i) buf_[(w + i) & mask_] = src[i];
        w_.store(w + n, std::memory_order_release);
        return n;
    }

    size_t read(T* dst, size_t n) {
        const uint64_t r = r_.load(std::memory_order_relaxed);
        const uint64_t w = w_.load(std::memory_order_acquire);
        n = (size_t)std::min<uint64_t>(n, w - r);
        for (size_t i = 0; i < n; ++i) dst[i] = buf_[(r + i) & mask_];
        r_.store(r + n, std::memory_order_release);
        return n;
    }

    // Solo el consumidor: descarta todo lo anterior a `index` (contador acumulado de escritura).
    void skipTo(uint64_t index) {
        const uint64_t r = r_.load(std::memory_order_relaxed);
        const uint64_t w = w_.load(std::memory_order_acquire);
        if (index > r) r_.store(std::min(index, w), std::memory_order_release);
    }

private:
    std::vector<T> buf_;
    size_t mask_;
    std::atomic<uint64_t> w_{0};
    std::atomic<uint64_t> r_{0};
};

}  // namespace nimbeat
