#include "output/AAudioOutput.h"
#include <algorithm>
#include <chrono>
#include "core/Json.h"
#include "core/Log.h"

namespace nimbeat {

namespace {
aaudio_format_t toAAudio(Container c) {
    switch (c) {
        case Container::S16: return AAUDIO_FORMAT_PCM_I16;
        case Container::S24Packed: return AAUDIO_FORMAT_PCM_I24_PACKED;
        case Container::S32: return AAUDIO_FORMAT_PCM_I32;
        case Container::Float: return AAUDIO_FORMAT_PCM_FLOAT;
    }
    return AAUDIO_FORMAT_PCM_FLOAT;
}

const char* formatName(aaudio_format_t f) {
    switch (f) {
        case AAUDIO_FORMAT_PCM_I16: return "PCM 16";
        case AAUDIO_FORMAT_PCM_I24_PACKED: return "PCM 24";
        case AAUDIO_FORMAT_PCM_I32: return "PCM 32";
        case AAUDIO_FORMAT_PCM_FLOAT: return "float";
        default: return "otro";
    }
}

int64_t nowMs() { return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
}  // namespace

bool AAudioOutput::start(Engine* engine, std::string& error) {
    stop();
    const WireFormat& w = engine->wire();
    if (w.dop || w.nativeDsd) {
        error = "El DSD no puede ir tal cual por la salida de Android: hay que convertirlo a PCM.";
        return false;
    }
    engine_ = engine;
    engine->setOutputBits(container_ == Container::S16 ? 16 : 24);   // float y 32 bit: Android mezcla en float (24 bits)
    channels_ = w.channels;
    requestedRate_ = w.sampleRate;
    finished_ = disconnected_ = false;
    lastError_ = 0;
    calledMs_ = nowMs();

    AAudioStreamBuilder* b = nullptr;
    aaudio_result_t r = AAudio_createStreamBuilder(&b);
    if (r != AAUDIO_OK) { error = std::string("AAudio: ") + AAudio_convertResultToText(r); return false; }
    if (deviceId_ > 0) AAudioStreamBuilder_setDeviceId(b, deviceId_);
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(b, AAUDIO_SHARING_MODE_SHARED);
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_NONE);   // camino normal de música
    AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_MEDIA);
    AAudioStreamBuilder_setContentType(b, AAUDIO_CONTENT_TYPE_MUSIC);
    AAudioStreamBuilder_setSampleRate(b, (int32_t)w.sampleRate);
    AAudioStreamBuilder_setChannelCount(b, (int32_t)w.channels);
    AAudioStreamBuilder_setFormat(b, toAAudio(container_));
    AAudioStreamBuilder_setDataCallback(b, &AAudioOutput::dataCb, this);
    AAudioStreamBuilder_setErrorCallback(b, &AAudioOutput::errorCb, this);
    r = AAudioStreamBuilder_openStream(b, &stream_);
    AAudioStreamBuilder_delete(b);
    if (r != AAUDIO_OK) {
        stream_ = nullptr;
        error = std::string("Android no abrió la salida: ") + AAudio_convertResultToText(r);
        return false;
    }
    // Espacio para el callback más grande posible, reservado antes de arrancar (el callback no reserva memoria).
    const int32_t cap = std::max<int32_t>(AAudioStream_getBufferCapacityInFrames(stream_), 8192);
    scratch_.assign((size_t)cap * channels_, 0);
    running_ = true;
    r = AAudioStream_requestStart(stream_);
    if (r != AAUDIO_OK) {
        running_ = false;
        error = std::string("Android no inició la salida: ") + AAudio_convertResultToText(r);
        AAudioStream_close(stream_);
        stream_ = nullptr;
        return false;
    }
    return true;
}

void AAudioOutput::stop() {
    running_ = false;
    if (!stream_) return;
    AAudioStream_requestStop(stream_);
    aaudio_stream_state_t next = AAUDIO_STREAM_STATE_UNINITIALIZED;
    AAudioStream_waitForStateChange(stream_, AAUDIO_STREAM_STATE_STOPPING, &next, 500LL * 1000 * 1000);
    AAudioStream_close(stream_);
    stream_ = nullptr;
}

aaudio_data_callback_result_t AAudioOutput::dataCb(AAudioStream*, void* user, void* data, int32_t frames) {
    auto* self = static_cast<AAudioOutput*>(user);
    auto* dst = static_cast<uint8_t*>(data);
    self->calledMs_.store(nowMs(), std::memory_order_relaxed);
    const size_t ch = self->channels_;
    const size_t bpf = containerBytes(self->container_) * ch;
    const size_t cap = self->scratch_.size() / ch;
    size_t done = 0, real = 0;
    while (done < (size_t)frames) {
        const size_t n = std::min(cap, (size_t)frames - done);
        real += self->engine_->pull(self->scratch_.data(), n);   // rellena con silencio si falta audio
        convertWire(self->scratch_.data(), n * ch, self->container_, dst + done * bpf);
        done += n;
    }
    if (real == 0 && self->engine_->finished()) {
        self->finished_ = true;
        self->running_ = false;
        return AAUDIO_CALLBACK_RESULT_STOP;
    }
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void AAudioOutput::errorCb(AAudioStream*, void* user, aaudio_result_t error) {
    auto* self = static_cast<AAudioOutput*>(user);
    if (self->finished_) return;   // ya había sonado todo
    self->lastError_ = error;
    if (error == AAUDIO_ERROR_DISCONNECTED) self->disconnected_ = true;
    self->running_ = false;   // el stream se cierra desde fuera del callback (stop)
}

std::string AAudioOutput::statsJson() const {
    Json j;
    const bool running = running_.load();
    const int error = lastError_.load();
    j.begin().boolean("running", running).boolean("finished", finished_.load())
        .boolean("disconnected", disconnected_.load()).boolean("died", error != 0).num("sinceCallbackMs", (long long)(nowMs() - calledMs_.load())).num("requestedRate", requestedRate_)
        .str("requestedFormat", formatName(toAAudio(container_)));
    if (stream_) {
        j.num("sampleRate", AAudioStream_getSampleRate(stream_))
            .str("format", formatName(AAudioStream_getFormat(stream_)))
            .num("channels", AAudioStream_getChannelCount(stream_))
            .num("deviceId", AAudioStream_getDeviceId(stream_))
            .num("framesPerBurst", AAudioStream_getFramesPerBurst(stream_))
            .num("bufferFrames", AAudioStream_getBufferSizeInFrames(stream_))
            .num("xruns", AAudioStream_getXRunCount(stream_))
            .num("framesPlayed", (long long)AAudioStream_getFramesRead(stream_));
    }
    if (error != 0) j.str("stage", "callback").num("code", error).str("error", AAudio_convertResultToText(error));
    j.end();
    return j.text();
}

}  // namespace nimbeat
