#pragma once
#include <aaudio/AAudio.h>
#include <algorithm>
#include <atomic>
#include <string>
#include <vector>
#include "engine/Engine.h"

namespace nimbeat {

// Salida por el sistema de audio de Android con AAudio (D-22). La salida pide el audio al motor desde su
// callback (modelo pull, D-11). Si el dispositivo se desconecta, AAudio corta el stream: no salta al altavoz. Con ese o con
// cualquier otro error la salida murió ("died") y hay que abrir otra; no terminó la canción (D-293).
// La elección del mezclador (frecuencia, bit-perfect) se hace antes, desde Kotlin, con setPreferredMixerAttributes.
class AAudioOutput {
public:
    AAudioOutput(int deviceId, Container container) : deviceId_(deviceId), container_(container) {}
    ~AAudioOutput() { stop(); }

    bool start(Engine* engine, std::string& error);
    void stop();
    bool running() const { return running_.load(); }
    // Frames entregados a Android que todavía no salieron por el dispositivo.
    int64_t latencyFrames() const {
        if (!stream_) return 0;
        return std::max<int64_t>(0, AAudioStream_getFramesWritten(stream_) - AAudioStream_getFramesRead(stream_));
    }
    std::string statsJson() const;

private:
    static aaudio_data_callback_result_t dataCb(AAudioStream* s, void* user, void* data, int32_t frames);
    static void errorCb(AAudioStream* s, void* user, aaudio_result_t error);

    int deviceId_;
    Container container_;
    Engine* engine_ = nullptr;
    AAudioStream* stream_ = nullptr;
    std::vector<int32_t> scratch_;
    uint32_t channels_ = 2;
    uint32_t requestedRate_ = 0;
    std::atomic<bool> running_{false};
    std::atomic<bool> finished_{false};
    std::atomic<bool> disconnected_{false};
    std::atomic<int> lastError_{0};
    std::atomic<int64_t> calledMs_{0};   // cuándo pidió audio por última vez (reloj monótono)
};

}  // namespace nimbeat
