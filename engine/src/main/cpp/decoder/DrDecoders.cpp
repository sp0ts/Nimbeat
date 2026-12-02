// Decodificadores PCM basados en dr_flac y dr_wav (dominio público / MIT-0, de David Reid).
#include "decoder/Decoder.h"
#include "third_party/dr_flac.h"
#include "third_party/dr_wav.h"

namespace nimbeat {

namespace {

size_t flacRead(void* u, void* out, size_t n) { return static_cast<FileSource*>(u)->read(out, n); }
drflac_bool32 flacSeek(void* u, int off, drflac_seek_origin o) {
    return static_cast<FileSource*>(u)->seek(off, o == DRFLAC_SEEK_SET ? 0 : o == DRFLAC_SEEK_CUR ? 1 : 2);
}
drflac_bool32 flacTell(void* u, drflac_int64* c) { *c = static_cast<FileSource*>(u)->tell(); return DRFLAC_TRUE; }

size_t wavRead(void* u, void* out, size_t n) { return static_cast<FileSource*>(u)->read(out, n); }
drwav_bool32 wavSeek(void* u, int off, drwav_seek_origin o) {
    return static_cast<FileSource*>(u)->seek(off, o == DRWAV_SEEK_SET ? 0 : o == DRWAV_SEEK_CUR ? 1 : 2);
}
drwav_bool32 wavTell(void* u, drwav_int64* c) { *c = static_cast<FileSource*>(u)->tell(); return DRWAV_TRUE; }

class FlacDecoder : public Decoder {
public:
    FlacDecoder(std::unique_ptr<FileSource> src, drflac* f) : src_(std::move(src)), f_(f) {
        fmt_.kind = StreamKind::Pcm;
        fmt_.sampleRate = f->sampleRate;
        fmt_.channels = f->channels;
        fmt_.bitsPerSample = f->bitsPerSample;
        fmt_.totalFrames = f->totalPCMFrameCount;
        fmt_.codec = "FLAC";
    }
    ~FlacDecoder() override { drflac_close(f_); }
    const SourceFormat& format() const override { return fmt_; }
    size_t readPcm(int32_t* out, size_t frames) override {
        return (size_t)drflac_read_pcm_frames_s32(f_, frames, out);
    }
private:
    std::unique_ptr<FileSource> src_;
    drflac* f_;
    SourceFormat fmt_;
};

class WavDecoder : public Decoder {
public:
    WavDecoder(std::unique_ptr<FileSource> src, std::unique_ptr<drwav> w) : src_(std::move(src)), w_(std::move(w)) {
        fmt_.kind = StreamKind::Pcm;
        fmt_.sampleRate = w_->sampleRate;
        fmt_.channels = w_->channels;
        fmt_.bitsPerSample = w_->bitsPerSample;
        fmt_.totalFrames = w_->totalPCMFrameCount;
        bool aiff = w_->container == drwav_container_aiff;
        bool flt = w_->translatedFormatTag == DR_WAVE_FORMAT_IEEE_FLOAT;
        fmt_.codec = std::string(aiff ? "AIFF" : "WAV") + (flt ? " float" : "");
        // Las muestras float se convierten a entero: no es bit-perfect y la ruta de señal debe decirlo.
        if (flt) fmt_.bitsPerSample = 32;
    }
    ~WavDecoder() override { drwav_uninit(w_.get()); }
    const SourceFormat& format() const override { return fmt_; }
    size_t readPcm(int32_t* out, size_t frames) override {
        return (size_t)drwav_read_pcm_frames_s32(w_.get(), frames, out);
    }
private:
    std::unique_ptr<FileSource> src_;
    std::unique_ptr<drwav> w_;
    SourceFormat fmt_;
};

}  // namespace

std::unique_ptr<Decoder> openFlac(int fd) {
    auto src = std::make_unique<FileSource>(fd);
    if (!src->ok()) return nullptr;
    drflac* f = drflac_open(flacRead, flacSeek, flacTell, src.get(), nullptr);
    if (!f) return nullptr;
    return std::make_unique<FlacDecoder>(std::move(src), f);
}

std::unique_ptr<Decoder> openWav(int fd) {
    auto src = std::make_unique<FileSource>(fd);
    if (!src->ok()) return nullptr;
    auto w = std::make_unique<drwav>();
    if (!drwav_init(w.get(), wavRead, wavSeek, wavTell, src.get(), nullptr)) return nullptr;
    return std::make_unique<WavDecoder>(std::move(src), std::move(w));
}

}  // namespace nimbeat
