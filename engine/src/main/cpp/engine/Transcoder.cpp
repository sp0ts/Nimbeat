// Conversión de las descargas (D-148): decodifica con los mismos decodificadores del motor, remuestrea y pasa DSD a
// PCM con el Converter (soxr muy alta calidad, FIR propio para DSD), aplica dither al reducir bits y codifica con
// libavcodec (FLAC o libopus) dentro de un contenedor de libavformat (FLAC u Ogg Opus).
#include "engine/Transcoder.h"
#include <fcntl.h>
#include <unistd.h>
#include <algorithm>
#include <cmath>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <sys/stat.h>
#include <memory>
#include "core/Json.h"
#include "decoder/Decoder.h"
#include "engine/Converter.h"

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
}

namespace nimbeat {

uint32_t intermediateRate(uint32_t rate) {
    if (rate <= 48000) return rate;
    if (rate % 44100 == 0) return 44100;
    if (rate % 48000 == 0 || rate % 8000 == 0) return 48000;
    return 48000;
}

namespace {

std::string fail(const std::string& msg) { return Json().begin().str("error", msg).end().text(); }

std::string averr(const char* what, int e) {
    char b[AV_ERROR_MAX_STRING_SIZE] = {0};
    av_strerror(e, b, sizeof b);
    return std::string(what) + ": " + b;
}

// Dither triangular (TPDF) de ±1 LSB del formato de destino, con un generador propio (rápido y determinista).
class Dither {
public:
    // `shift`: bits que se quitan de la palabra de 32 (16 para 16 bits, 8 para 24).
    explicit Dither(int shift) : shift_(shift), scale_(std::ldexp(1.0, shift)) {}
    int32_t apply(int32_t s) {
        const double tpdf = (next() - next());   // −1 … 1 LSB
        double v = std::floor(s / scale_ + tpdf + 0.5);
        const double maxv = std::ldexp(1.0, 31 - shift_) - 1, minv = -std::ldexp(1.0, 31 - shift_);
        return (int32_t)std::clamp(v, minv, maxv);
    }
private:
    double next() { state_ = state_ * 6364136223846793005ULL + 1442695040888963407ULL; return (state_ >> 11) * (1.0 / 9007199254740992.0); }
    int shift_;
    double scale_;
    uint64_t state_ = 0x9E3779B97F4A7C15ULL;
};

// Escritura propia (FFmpeg se compila sin protocolos): un descriptor con write/lseek. FLAC necesita volver al
// principio al terminar para completar su cabecera.
int writeOut(void* opaque, const uint8_t* buf, int size) {
    const int fd = (int)(intptr_t)opaque;
    int done = 0;
    while (done < size) {
        const ssize_t n = ::write(fd, buf + done, size - done);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return n < 0 ? AVERROR(errno) : AVERROR(EIO);
        done += (int)n;
    }
    return size;
}

int64_t seekOut(void* opaque, int64_t offset, int whence) {
    const int fd = (int)(intptr_t)opaque;
    if (whence == AVSEEK_SIZE) {
        struct stat st{};
        return fstat(fd, &st) == 0 ? (int64_t)st.st_size : AVERROR(errno);
    }
    const off_t r = lseek(fd, offset, whence & ~AVSEEK_FORCE);
    return r < 0 ? AVERROR(errno) : (int64_t)r;
}

struct Ctx {
    AVFormatContext* oc = nullptr;
    int fd = -1;
    AVCodecContext* c = nullptr;
    AVFrame* frame = nullptr;
    AVPacket* pkt = nullptr;
    bool opened = false;
    void close() {
        av_packet_free(&pkt);
        av_frame_free(&frame);
        avcodec_free_context(&c);
        if (oc) {
            if (opened && oc->pb) {
                avio_flush(oc->pb);
                av_freep(&oc->pb->buffer);
                avio_context_free(&oc->pb);
            }
            avformat_free_context(oc);
            oc = nullptr;
        }
        opened = false;
        if (fd >= 0) { ::close(fd); fd = -1; }
    }
    ~Ctx() { close(); }
};

std::string gain(double db) { char b[32]; snprintf(b, sizeof b, "%.2f dB", db); return b; }
std::string peak(double p) { char b[32]; snprintf(b, sizeof b, "%.6f", p); return b; }

}  // namespace

std::string transcodeFile(int fd, const std::string& outPath, TranscodeTarget target,
                          const std::vector<std::pair<std::string, std::string>>& tags, TranscodeJob* job) {
    std::string err;
    auto dec = openDecoder(fd, err, job ? &job->cancel : nullptr);
    const std::string cancelledJson = Json().begin().str("error", "cancelado").boolean("cancelled", true).end().text();
    if (job && job->cancel) return cancelledJson;
    if (!dec) return fail(err.empty() ? "no se pudo abrir" : err);
    const SourceFormat fmt = dec->format();
    if (fmt.channels == 0 || fmt.channels > 2) return fail("solo mono o estéreo (" + std::to_string(fmt.channels) + " canales)");
    const bool dsd = fmt.kind == StreamKind::Dsd;
    const bool opus = target == TranscodeTarget::Opus160;

    // Formato de salida.
    uint32_t outRate, outBits;
    if (opus) { outRate = 48000; outBits = 0; }
    else if (dsd) { outRate = fmt.sampleRate % 44100 == 0 ? 88200 : 96000; outBits = 24; }
    else { outRate = intermediateRate(fmt.sampleRate); outBits = 16; }

    Converter conv;
    if (!conv.init(Converter::Signature{dsd, fmt.sampleRate, outRate}, err)) return fail(err);

    Ctx x;
    const AVCodec* codec = avcodec_find_encoder_by_name(opus ? "libopus" : "flac");
    if (!codec) return fail(opus ? "falta el codificador Opus" : "falta el codificador FLAC");
    int e = avformat_alloc_output_context2(&x.oc, nullptr, opus ? "opus" : "flac", outPath.c_str());
    if (e < 0 || !x.oc) return fail(averr("contenedor", e));
    x.c = avcodec_alloc_context3(codec);
    x.c->sample_rate = (int)outRate;
    av_channel_layout_default(&x.c->ch_layout, 2);
    x.c->time_base = AVRational{1, (int)outRate};
    if (opus) {
        x.c->sample_fmt = AV_SAMPLE_FMT_FLT;
        x.c->bit_rate = 160000;
        av_opt_set(x.c->priv_data, "application", "audio", 0);
    } else {
        x.c->sample_fmt = outBits == 16 ? AV_SAMPLE_FMT_S16 : AV_SAMPLE_FMT_S32;
        x.c->bits_per_raw_sample = (int)outBits;
        x.c->compression_level = 8;
    }
    if (x.oc->oformat->flags & AVFMT_GLOBALHEADER) x.c->flags |= AV_CODEC_FLAG_GLOBAL_HEADER;
    if ((e = avcodec_open2(x.c, codec, nullptr)) < 0) return fail(averr("codificador", e));
    AVStream* st = avformat_new_stream(x.oc, nullptr);
    if (!st) return fail("no se pudo crear la pista");
    avcodec_parameters_from_context(st->codecpar, x.c);
    st->time_base = x.c->time_base;

    // Etiquetas: las que manda la app y la ganancia de ReplayGain del original (el motor la lee de ahí).
    AVDictionary** md = opus ? &st->metadata : &x.oc->metadata;   // Ogg las toma de la pista; FLAC, del archivo
    for (const auto& [k, v] : tags) if (!k.empty() && !v.empty()) av_dict_set(md, k.c_str(), v.c_str(), 0);
    if (!std::isnan(fmt.rgTrackGain)) av_dict_set(md, "REPLAYGAIN_TRACK_GAIN", gain(fmt.rgTrackGain).c_str(), 0);
    if (!std::isnan(fmt.rgAlbumGain)) av_dict_set(md, "REPLAYGAIN_ALBUM_GAIN", gain(fmt.rgAlbumGain).c_str(), 0);
    if (fmt.rgTrackPeak > 0) av_dict_set(md, "REPLAYGAIN_TRACK_PEAK", peak(fmt.rgTrackPeak).c_str(), 0);
    if (fmt.rgAlbumPeak > 0) av_dict_set(md, "REPLAYGAIN_ALBUM_PEAK", peak(fmt.rgAlbumPeak).c_str(), 0);
    av_dict_set(md, "ENCODER", nullptr, 0);

    // Se escribe en un temporal al lado y se publica al final, si todo salió bien (D-289): outPath nunca queda a medias.
    const std::string tmpPath = outPath + ".tmp";
    x.fd = ::open(tmpPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (x.fd < 0) return fail(std::string("no se pudo crear el archivo: ") + strerror(errno));
    {
        const int bufSize = 64 * 1024;
        auto* buf = (unsigned char*)av_malloc(bufSize);
        x.oc->pb = avio_alloc_context(buf, bufSize, 1, (void*)(intptr_t)x.fd, nullptr, writeOut, seekOut);
        if (!x.oc->pb) { av_free(buf); unlink(tmpPath.c_str()); return fail("sin memoria"); }
        x.oc->flags |= AVFMT_FLAG_CUSTOM_IO;
    }
    x.opened = true;
    auto bail = [&](const std::string& msg) {
        x.close();
        unlink(tmpPath.c_str());
        return fail(msg);
    };
    auto cancelled = [&] {
        bail("");
        return cancelledJson;
    };
    if ((e = avformat_write_header(x.oc, nullptr)) < 0) return bail(averr("cabecera", e));

    x.frame = av_frame_alloc();
    x.pkt = av_packet_alloc();
    const int frameSize = x.c->frame_size > 0 ? x.c->frame_size : 4096;
    const bool smallLast = codec->capabilities & AV_CODEC_CAP_SMALL_LAST_FRAME;
    Dither dither(outBits == 16 ? 16 : 8);
    int64_t pts = 0;
    uint64_t outFrames = 0;

    auto drainPackets = [&]() -> int {
        for (;;) {
            int r = avcodec_receive_packet(x.c, x.pkt);
            if (r == AVERROR(EAGAIN) || r == AVERROR_EOF) return 0;
            if (r < 0) return r;
            av_packet_rescale_ts(x.pkt, x.c->time_base, st->time_base);
            x.pkt->stream_index = st->index;
            if ((r = av_interleaved_write_frame(x.oc, x.pkt)) < 0) return r;
        }
    };
    // Codifica `frames` frames estéreo int32 (justificados a la izquierda) desde `pcm`.
    auto encode = [&](const int32_t* pcm, int frames) -> int {
        x.frame->nb_samples = frames;
        x.frame->format = x.c->sample_fmt;
        x.frame->sample_rate = x.c->sample_rate;
        av_channel_layout_copy(&x.frame->ch_layout, &x.c->ch_layout);
        int r = av_frame_get_buffer(x.frame, 0);
        if (r < 0) return r;
        const int n = frames * 2;
        if (opus) {
            float* d = (float*)x.frame->data[0];
            for (int i = 0; i < n; ++i) d[i] = (float)(pcm[i] / 2147483648.0);
        } else if (outBits == 16) {
            int16_t* d = (int16_t*)x.frame->data[0];
            for (int i = 0; i < n; ++i) d[i] = (int16_t)dither.apply(pcm[i]);
        } else {
            int32_t* d = (int32_t*)x.frame->data[0];
            for (int i = 0; i < n; ++i) d[i] = (int32_t)((uint32_t)dither.apply(pcm[i]) << 8);   // 24 bits, arriba
        }
        x.frame->pts = pts;
        pts += frames;
        outFrames += frames;
        r = avcodec_send_frame(x.c, x.frame);
        av_frame_unref(x.frame);
        if (r < 0) return r;
        return drainPackets();
    };

    std::vector<int32_t> pending;   // estéreo, esperando completar un bloque del codificador
    size_t used = 0;
    auto flushBlocks = [&](bool last) -> int {
        while (pending.size() - used >= (size_t)frameSize * 2) {
            int r = encode(pending.data() + used, frameSize);
            if (r < 0) return r;
            used += (size_t)frameSize * 2;
        }
        if (last && pending.size() > used) {
            int frames = (int)((pending.size() - used) / 2);
            if (!smallLast) { pending.resize(used + (size_t)frameSize * 2, 0); frames = frameSize; }
            int r = encode(pending.data() + used, frames);
            if (r < 0) return r;
            used = pending.size();
        }
        if (used > 0 && used * 2 > pending.size()) { pending.erase(pending.begin(), pending.begin() + (long)used); used = 0; }
        return 0;
    };

    if (job) job->total = fmt.totalFrames;
    const size_t chunk = 4096;
    std::vector<int32_t> in(chunk * 2), stereo(chunk * 2);
    std::vector<uint8_t> bits(chunk * 2);
    for (;;) {
        if (job && job->cancel) return cancelled();
        size_t got;
        if (dsd) {
            got = dec->readDsd(bits.data(), chunk);
            if (got == 0) break;
            conv.pushDsd(bits.data(), got, fmt.channels, pending);
        } else {
            got = dec->readPcm(in.data(), chunk);
            if (got == 0) break;
            const int32_t* src = in.data();
            if (fmt.channels == 1) {
                for (size_t f = 0; f < got; ++f) stereo[2 * f] = stereo[2 * f + 1] = in[f];
                src = stereo.data();
            }
            conv.pushPcm(src, got, pending);
        }
        if (job) job->done += got;
        if (int r = flushBlocks(false); r < 0) return bail(averr("codificando", r));
    }
    if (job && job->cancel) return cancelled();   // antes que el corte: al cancelar ya no se insiste con una lectura que falla
    if (dec->cut() != Cut::None) return bail(dec->failure());   // se cortó: lo convertido no es la canción entera
    conv.drain(pending);
    if (int r = flushBlocks(true); r < 0) return bail(averr("codificando", r));
    if ((e = avcodec_send_frame(x.c, nullptr)) < 0 || (e = drainPackets()) < 0) return bail(averr("cerrando", e));
    if ((e = av_write_trailer(x.oc)) < 0) return bail(averr("cerrando", e));
    avio_flush(x.oc->pb);
    if (x.oc->pb->error < 0) return bail(averr("cerrando", x.oc->pb->error));
    const int64_t size = avio_size(x.oc->pb);
    const double seconds = outFrames / (double)outRate;
    // El disco puede fallar recién al vaciar lo pendiente. Hay sistemas de archivos sin fsync: ahí responde EINVAL.
    if (fsync(x.fd) != 0 && errno != EINVAL) return bail(std::string("no se pudo guardar: ") + strerror(errno));
    const int closed = ::close(x.fd);
    x.fd = -1;
    if (closed != 0 && errno != EINTR) return bail(std::string("no se pudo guardar: ") + strerror(errno));
    if (job && job->cancel) return cancelled();
    if (rename(tmpPath.c_str(), outPath.c_str()) != 0) return bail(std::string("no se pudo guardar: ") + strerror(errno));

    Json j;
    j.begin().str("format", opus ? "Opus" : "FLAC").num("rate", outRate).num("bits", outBits)
        .num("kbps", seconds > 0 && size > 0 ? (int)std::lround(size * 8 / seconds / 1000) : 0)
        .num("seconds", seconds).num("size", (long long)size).str("from", conv.describe()).end();
    return j.text();
}

}  // namespace nimbeat
