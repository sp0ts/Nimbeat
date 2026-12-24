#pragma once
#include <atomic>
#include <thread>
#include <vector>
#include "engine/Engine.h"
#include "output/Output.h"

namespace nimbeat {

// Consume el audio a la velocidad real sin hacerlo sonar: para probar la app donde no hay un dispositivo de audio.
class SilentOutput final : public Output {
public:
    explicit SilentOutput(Engine* engine) : engine_(engine), rate_(engine->wire().sampleRate), thread_(&SilentOutput::loop, this) {}
    ~SilentOutput() override { stop(); }

    void stop() override;
    int64_t latencyFrames() const override { return 0; }
    std::string statsJson() const override;

private:
    void loop();

    Engine* engine_;
    uint32_t rate_;
    std::atomic<bool> running_{true};
    std::atomic<bool> finished_{false};
    std::thread thread_;
};

}  // namespace nimbeat
