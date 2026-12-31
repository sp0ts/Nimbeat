#pragma once
// AAudio de mentira para probar AAudioOutput en el PC: la prueba llama a los callbacks cuando quiere (ver host_tests.cpp).
// Solo lo que usa Nimbeat. Los valores son los del NDK.
#include <cstdint>

typedef int32_t aaudio_result_t, aaudio_format_t, aaudio_direction_t, aaudio_sharing_mode_t, aaudio_performance_mode_t, aaudio_usage_t,
    aaudio_content_type_t, aaudio_stream_state_t, aaudio_data_callback_result_t;
enum : int32_t {
    AAUDIO_OK = 0, AAUDIO_ERROR_DISCONNECTED = -899, AAUDIO_ERROR_INTERNAL = -896, AAUDIO_ERROR_TIMEOUT = -885, AAUDIO_ERROR_UNAVAILABLE = -889,
    AAUDIO_FORMAT_PCM_I16 = 1, AAUDIO_FORMAT_PCM_FLOAT = 2, AAUDIO_FORMAT_PCM_I24_PACKED = 3, AAUDIO_FORMAT_PCM_I32 = 4,
    AAUDIO_DIRECTION_OUTPUT = 0, AAUDIO_SHARING_MODE_SHARED = 1, AAUDIO_PERFORMANCE_MODE_NONE = 10, AAUDIO_USAGE_MEDIA = 1, AAUDIO_CONTENT_TYPE_MUSIC = 2,
    AAUDIO_STREAM_STATE_UNINITIALIZED = 0, AAUDIO_STREAM_STATE_STOPPING = 9, AAUDIO_CALLBACK_RESULT_CONTINUE = 0, AAUDIO_CALLBACK_RESULT_STOP = 1,
};

struct AAudioStream;
typedef aaudio_data_callback_result_t (*AAudioStream_dataCallback)(AAudioStream*, void* user, void* data, int32_t frames);
typedef void (*AAudioStream_errorCallback)(AAudioStream*, void* user, aaudio_result_t error);
struct AAudioStreamBuilder { int32_t rate = 0, channels = 0, format = 0; AAudioStream_dataCallback data = nullptr; AAudioStream_errorCallback error = nullptr; void* user = nullptr; };
struct AAudioStream : AAudioStreamBuilder { int64_t written = 0; };
inline AAudioStream* fakeAAudio = nullptr;   // la salida abierta

inline aaudio_result_t AAudio_createStreamBuilder(AAudioStreamBuilder** b) { *b = new AAudioStreamBuilder; return AAUDIO_OK; }
inline void AAudioStreamBuilder_setDeviceId(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setDirection(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setSharingMode(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setUsage(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setContentType(AAudioStreamBuilder*, int32_t) {}
inline void AAudioStreamBuilder_setSampleRate(AAudioStreamBuilder* b, int32_t v) { b->rate = v; }
inline void AAudioStreamBuilder_setChannelCount(AAudioStreamBuilder* b, int32_t v) { b->channels = v; }
inline void AAudioStreamBuilder_setFormat(AAudioStreamBuilder* b, int32_t v) { b->format = v; }
inline void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder* b, AAudioStream_dataCallback f, void* user) { b->data = f; b->user = user; }
inline void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder* b, AAudioStream_errorCallback f, void* user) { b->error = f; b->user = user; }
inline aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder* b, AAudioStream** s) { *s = fakeAAudio = new AAudioStream{*b}; return AAUDIO_OK; }
inline void AAudioStreamBuilder_delete(AAudioStreamBuilder* b) { delete b; }
inline int32_t AAudioStream_getBufferCapacityInFrames(AAudioStream*) { return 4096; }
inline int32_t AAudioStream_getBufferSizeInFrames(AAudioStream*) { return 1920; }
inline int32_t AAudioStream_getFramesPerBurst(AAudioStream*) { return 480; }
inline int32_t AAudioStream_getXRunCount(AAudioStream*) { return 0; }
inline int32_t AAudioStream_getSampleRate(AAudioStream* s) { return s->rate; }
inline int32_t AAudioStream_getChannelCount(AAudioStream* s) { return s->channels; }
inline int32_t AAudioStream_getFormat(AAudioStream* s) { return s->format; }
inline int32_t AAudioStream_getDeviceId(AAudioStream*) { return 7; }
inline int64_t AAudioStream_getFramesWritten(AAudioStream* s) { return s->written; }
inline int64_t AAudioStream_getFramesRead(AAudioStream* s) { return s->written; }
inline aaudio_result_t AAudioStream_requestStart(AAudioStream*) { return AAUDIO_OK; }
inline aaudio_result_t AAudioStream_requestStop(AAudioStream*) { return AAUDIO_OK; }
inline aaudio_result_t AAudioStream_waitForStateChange(AAudioStream*, int32_t, int32_t*, int64_t) { return AAUDIO_OK; }
inline aaudio_result_t AAudioStream_close(AAudioStream* s) { delete s; fakeAAudio = nullptr; return AAUDIO_OK; }
inline const char* AAudio_convertResultToText(aaudio_result_t r) {
    return r == AAUDIO_OK ? "AAUDIO_OK" : r == AAUDIO_ERROR_DISCONNECTED ? "AAUDIO_ERROR_DISCONNECTED" : r == AAUDIO_ERROR_TIMEOUT ? "AAUDIO_ERROR_TIMEOUT" : "AAUDIO_ERROR_INTERNAL";
}
