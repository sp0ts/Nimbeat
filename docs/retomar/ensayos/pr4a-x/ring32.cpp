// En 32 bits: ¿los contadores dan la vuelta?
#include "core/RingBuffer.h"
static_assert(sizeof(size_t)==4);
static_assert(sizeof(decltype(nimbeat::RingBuffer<int>(4).readCount()))==8, "da la vuelta");
static_assert(std::atomic<uint64_t>::is_always_lock_free);
