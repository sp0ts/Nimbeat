#include "output/SilentOutput.h"
#include <chrono>
#include "core/Json.h"

namespace nimbeat {

void SilentOutput::stop() {
    running_ = false;
    if (thread_.joinable()) thread_.join();
}

void SilentOutput::loop() {
    const size_t frames = rate_ / 50;   // 20 ms
    std::vector<int32_t> buf(frames * engine_->wire().channels);
    auto next = std::chrono::steady_clock::now();
    while (running_) {
        if (engine_->pull(buf.data(), frames) == 0 && engine_->finished()) { finished_ = true; break; }
        next += std::chrono::milliseconds(20);
        std::this_thread::sleep_until(next);
    }
    running_ = false;
}

std::string SilentOutput::statsJson() const {
    Json j;
    j.begin().str("kind", "silent").boolean("running", running_.load()).boolean("finished", finished_.load())
        .boolean("disconnected", false).num("sampleRate", rate_).end();
    return j.text();
}

}  // namespace nimbeat
