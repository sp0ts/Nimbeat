// Decodificador PCM con FFmpeg (D-12): FLAC, ALAC, WAV, AIFF, W64, CAF, APE, WavPack, TTA, MP3, AAC, Opus y Vorbis.
// Lee el archivo con un AVIOContext propio sobre FileSource: sirve igual para un archivo que para el streaming.
// Entrega int32 entrelazado y justificado a la izquierda, igual que el resto del motor.
#include <algorithm>
#include <cmath>
#include <cstring>
#include "decoder/Decoder.h"

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libavutil/replaygain.h>
}

namespace nimbeat {

namespace {

struct Friendly { const char* id; const char* name; };
constexpr Friendly kCodecs[] = {
    {"flac", "FLAC"}, {"alac", "ALAC"}, {"ape", "APE"}, {"wavpack", "WavPack"}, {"tta", "TTA"},
    {"mp3float", "MP3"}, {"mp3", "MP3"}, {"aac", "AAC"}, {"opus", "Opus"}, {"vorbis", "Vorbis"},
};

std::string avError(int e) {
    char buf[AV_ERROR_MAX_STRING_SIZE] = {};
    av_strerror(e, buf, sizeof buf);
    return buf;
}

int32_t fromFloat(double v) {
    // Escala a 32 bits con saturación. float32 tiene 24 bits de mantisa: la conversión no pierde nada.
    const double s = std::nearbyint(v * 2147483648.0);
    if (s >= 2147483647.0) return INT32_MAX;
    if (s <= -2147483648.0) return INT32_MIN;
    return (int32_t)s;
}

class FfmpegDecoder final : public Decoder {
public:
    explicit FfmpegDecoder(std::shared_ptr<ByteSource> src) : file_(std::move(src)) {}

    ~FfmpegDecoder() override {
        av_frame_free(&frame_);
        av_packet_free(&packet_);
        avcodec_free_context(&codec_);
        if (fmt_) avformat_close_input(&fmt_);
        if (io_) { av_freep(&io_->buffer); avio_context_free(&io_); }
    }

    bool open(std::string& error) {
        if (!file_.ok()) { error = "No se pudo abrir el archivo"; return false; }
        constexpr int kBuf = 64 * 1024;
        auto* buf = static_cast<uint8_t*>(av_malloc(kBuf));
        io_ = avio_alloc_context(buf, kBuf, 0, this, &FfmpegDecoder::readCb, nullptr, &FfmpegDecoder::seekCb);
        fmt_ = avformat_alloc_context();
        if (!io_ || !fmt_) { error = "Sin memoria"; return false; }
        fmt_->pb = io_;
        fmt_->flags |= AVFMT_FLAG_CUSTOM_IO;
        int r = avformat_open_input(&fmt_, nullptr, nullptr, nullptr);
        if (r < 0) { fmt_ = nullptr; error = "Formato no reconocido (" + avError(r) + ")"; return false; }
        if ((r = avformat_find_stream_info(fmt_, nullptr)) < 0) { error = "No se pudo leer el archivo (" + avError(r) + ")"; return false; }
        const AVCodec* codec = nullptr;
        stream_ = av_find_best_stream(fmt_, AVMEDIA_TYPE_AUDIO, -1, -1, &codec, 0);
        if (stream_ < 0 || !codec) { error = "El archivo no tiene una pista de audio que Nimbeat pueda decodificar"; return false; }
        for (unsigned i = 0; i < fmt_->nb_streams; ++i)
            if ((int)i != stream_) fmt_->streams[i]->discard = AVDISCARD_ALL;   // portadas y otras pistas
        AVStream* st = fmt_->streams[stream_];
        codec_ = avcodec_alloc_context3(codec);
        if (!codec_ || avcodec_parameters_to_context(codec_, st->codecpar) < 0) { error = "Sin memoria"; return false; }
        codec_->pkt_timebase = st->time_base;   // necesario para recortar el retardo del codificador (gapless)
        if ((r = avcodec_open2(codec_, codec, nullptr)) < 0) { error = "No se pudo abrir el decodificador (" + avError(r) + ")"; return false; }
        frame_ = av_frame_alloc();
        packet_ = av_packet_alloc();
        if (!frame_ || !packet_) { error = "Sin memoria"; return false; }

        const int channels = codec_->ch_layout.nb_channels;
        if (codec_->sample_rate <= 0 || channels <= 0) { error = "Formato de audio inválido"; return false; }
        fmt.kind = StreamKind::Pcm;
        fmt.sampleRate = (uint32_t)codec_->sample_rate;
        fmt.channels = (uint32_t)channels;
        fmt.codec = codecName(codec->name);
        if (const AVCodecDescriptor* desc = avcodec_descriptor_get(codec->id))
            fmt.lossless = (desc->props & AV_CODEC_PROP_LOSSLESS) != 0;
        fmt.bitrate = (uint32_t)std::max<int64_t>(0, codec_->bit_rate > 0 ? codec_->bit_rate : fmt_->bit_rate);
        // Decodificar el primer bloque: comprueba que el archivo sirve y algunos decodificadores (WavPack)
        // recién ahí informan los bits reales. El bloque queda pendiente para la reproducción.
        if (!nextFrame()) { error = "El archivo no contiene audio decodificable"; return false; }
        const AVSampleFormat sf = codec_->sample_fmt;
        const bool isFloat = sf == AV_SAMPLE_FMT_FLT || sf == AV_SAMPLE_FMT_FLTP || sf == AV_SAMPLE_FMT_DBL || sf == AV_SAMPLE_FMT_DBLP;
        if (isFloat) {
            fmt.bitsPerSample = 32;   // se entrega en 32 bits para no perder resolución (ver fromFloat)
            fmt.floatSource = true;
        } else {
            // Bits reales: los informa el decodificador o, si no (WavPack), el contenedor.
            const int container = av_get_bytes_per_sample(sf) * 8;
            int bits = codec_->bits_per_raw_sample;
            if (bits <= 0) bits = st->codecpar->bits_per_raw_sample;
            if (bits <= 0 && fmt.lossless) bits = st->codecpar->bits_per_coded_sample;
            fmt.bitsPerSample = (uint32_t)(bits > 0 && bits <= container ? bits : container);
        }
        readReplayGain(st);
        if (st->duration > 0 && st->duration != AV_NOPTS_VALUE)
            fmt.totalFrames = (uint64_t)av_rescale_q(st->duration, st->time_base, AVRational{1, codec_->sample_rate});
        else if (fmt_->duration > 0)
            fmt.totalFrames = (uint64_t)av_rescale(fmt_->duration, codec_->sample_rate, AV_TIME_BASE);
        // MP4/M4A: la duración del contenedor (lista de edición) es exacta; sirve para quitar el relleno
        // final del AAC, que FFmpeg no recorta (gapless). En otros contenedores puede ser una estimación.
        if (strncmp(fmt_->iformat->name, "mov", 3) == 0 && !fmt.lossless && st->duration > 0) limit_ = fmt.totalFrames;
        return true;
    }

    // ReplayGain (D-126): lo que FFmpeg ya interpretó de las etiquetas (FLAC/Vorbis, ID3 TXXX, APE, MP4) o, si no,
    // las etiquetas tal cual. Opus usa R128_*_GAIN (Q7.8, referencia −23 LUFS: +5 dB para llevarlo a la de ReplayGain).
    void readReplayGain(AVStream* st) {
        const AVPacketSideData* sd = av_packet_side_data_get(st->codecpar->coded_side_data, st->codecpar->nb_coded_side_data, AV_PKT_DATA_REPLAYGAIN);
        if (sd && sd->size >= (int)sizeof(AVReplayGain)) {
            const AVReplayGain* g = (const AVReplayGain*)sd->data;
            if (g->track_gain != INT32_MIN) fmt.rgTrackGain = g->track_gain / 100000.0;
            if (g->album_gain != INT32_MIN) fmt.rgAlbumGain = g->album_gain / 100000.0;
            if (g->track_peak) fmt.rgTrackPeak = g->track_peak / 100000.0;
            if (g->album_peak) fmt.rgAlbumPeak = g->album_peak / 100000.0;
        }
        auto tag = [&](const char* k) -> const char* {
            const AVDictionaryEntry* e = av_dict_get(st->metadata, k, nullptr, 0);
            if (!e) e = av_dict_get(fmt_->metadata, k, nullptr, 0);
            return e ? e->value : nullptr;
        };
        auto num = [](const char* v, double& out) {
            if (!v) return false;
            char* end = nullptr;
            const double d = strtod(v, &end);
            if (end == v || !std::isfinite(d)) return false;
            out = d;
            return true;
        };
        double d;
        if (std::isnan(fmt.rgTrackGain) && num(tag("REPLAYGAIN_TRACK_GAIN"), d)) fmt.rgTrackGain = d;
        if (std::isnan(fmt.rgAlbumGain) && num(tag("REPLAYGAIN_ALBUM_GAIN"), d)) fmt.rgAlbumGain = d;
        if (fmt.rgTrackPeak == 0 && num(tag("REPLAYGAIN_TRACK_PEAK"), d) && d > 0) fmt.rgTrackPeak = d;
        if (fmt.rgAlbumPeak == 0 && num(tag("REPLAYGAIN_ALBUM_PEAK"), d) && d > 0) fmt.rgAlbumPeak = d;
        if (std::isnan(fmt.rgTrackGain) && num(tag("R128_TRACK_GAIN"), d)) fmt.rgTrackGain = d / 256.0 + 5.0;
        if (std::isnan(fmt.rgAlbumGain) && num(tag("R128_ALBUM_GAIN"), d)) fmt.rgAlbumGain = d / 256.0 + 5.0;
        // Valores absurdos (etiquetas rotas): se ignoran.
        if (!std::isnan(fmt.rgTrackGain) && std::fabs(fmt.rgTrackGain) > 60) fmt.rgTrackGain = NAN;
        if (!std::isnan(fmt.rgAlbumGain) && std::fabs(fmt.rgAlbumGain) > 60) fmt.rgAlbumGain = NAN;
    }

    const SourceFormat& format() const override { return fmt; }

    // Seek exacto a la muestra: el demuxer salta a un punto anterior y se decodifica descartando hasta `pos`.
    bool seek(uint64_t pos) override {
        if (fmt.totalFrames > 0) pos = std::min<uint64_t>(pos, fmt.totalFrames);
        AVStream* st = fmt_->streams[stream_];
        const AVRational samples{1, codec_->sample_rate};
        const int64_t start = st->start_time != AV_NOPTS_VALUE ? st->start_time : 0;
        const int64_t ts = start + av_rescale_q((int64_t)pos, samples, st->time_base);
        int r = avformat_seek_file(fmt_, stream_, INT64_MIN, ts, ts, 0);
        if (r < 0) r = av_seek_frame(fmt_, stream_, ts, AVSEEK_FLAG_BACKWARD);
        if (r < 0) return false;
        avcodec_flush_buffers(codec_);
        drained_ = false;
        delivered_ = pos;
        while (nextFrame()) {
            const int64_t pts = frame_->best_effort_timestamp != AV_NOPTS_VALUE ? frame_->best_effort_timestamp : frame_->pts;
            if (pts == AV_NOPTS_VALUE) return true;   // sin marca de tiempo: se acepta el punto del demuxer
            const int64_t first = av_rescale_q(pts - start, st->time_base, samples);
            const int64_t end = first + frame_->nb_samples;
            if (end <= (int64_t)pos) continue;          // bloque entero antes del destino: se descarta
            pos_ = (int64_t)pos > first ? (size_t)((int64_t)pos - first) : 0;
            return true;
        }
        return true;   // destino en el final: no queda audio
    }

    size_t readPcm(int32_t* out, size_t frames) override {
        if (limit_ > 0) frames = (size_t)std::min<uint64_t>(frames, limit_ > delivered_ ? limit_ - delivered_ : 0);
        size_t done = 0;
        while (done < frames) {
            if (pos_ < (size_t)frame_->nb_samples && frame_->nb_samples > 0) {
                const size_t n = std::min(frames - done, (size_t)frame_->nb_samples - pos_);
                convert(out + done * fmt.channels, pos_, n);
                pos_ += n;
                done += n;
                delivered_ += n;
                continue;
            }
            if (!nextFrame()) break;
        }
        return done;
    }

    SourceFormat fmt;

private:
    static const char* codecName(const char* id) {
        for (const auto& c : kCodecs) if (strcmp(c.id, id) == 0) return c.name;
        return strncmp(id, "pcm_", 4) == 0 ? "PCM" : id;
    }

    // Trae el siguiente frame decodificado. false al terminar o ante un error definitivo.
    bool nextFrame() {
        av_frame_unref(frame_);
        pos_ = 0;
        while (true) {
            int r = avcodec_receive_frame(codec_, frame_);
            if (r == 0) {
                if (frame_->nb_samples > 0) return true;
                av_frame_unref(frame_);
                continue;
            }
            if (r == AVERROR_EOF) return false;
            if (r != AVERROR(EAGAIN)) return false;
            if (drained_) return false;
            r = av_read_frame(fmt_, packet_);
            if (r < 0) {
                drained_ = true;
                avcodec_send_packet(codec_, nullptr);   // vaciar lo que quede en el decodificador
                continue;
            }
            if (packet_->stream_index == stream_) {
                // Un paquete dañado no detiene la reproducción: se salta.
                avcodec_send_packet(codec_, packet_);
            }
            av_packet_unref(packet_);
        }
    }

    void convert(int32_t* dst, size_t from, size_t n) {
        const int ch = (int)fmt.channels;
        const auto sf = (AVSampleFormat)frame_->format;
        const bool planar = av_sample_fmt_is_planar(sf);
        for (size_t i = 0; i < n; ++i) {
            const size_t s = from + i;
            for (int c = 0; c < ch; ++c) {
                const uint8_t* base = planar ? frame_->extended_data[c] : frame_->extended_data[0];
                const size_t idx = planar ? s : s * ch + c;
                int32_t v = 0;
                switch (av_get_packed_sample_fmt(sf)) {
                    case AV_SAMPLE_FMT_U8: v = (int32_t)((uint32_t)(base[idx] ^ 0x80) << 24); break;
                    case AV_SAMPLE_FMT_S16: v = (int32_t)((uint32_t)(uint16_t)reinterpret_cast<const int16_t*>(base)[idx] << 16); break;
                    case AV_SAMPLE_FMT_S32: v = reinterpret_cast<const int32_t*>(base)[idx]; break;
                    case AV_SAMPLE_FMT_FLT: v = fromFloat(reinterpret_cast<const float*>(base)[idx]); break;
                    case AV_SAMPLE_FMT_DBL: v = fromFloat(reinterpret_cast<const double*>(base)[idx]); break;
                    case AV_SAMPLE_FMT_S64: v = (int32_t)(reinterpret_cast<const int64_t*>(base)[idx] >> 32); break;
                    default: break;
                }
                dst[i * ch + c] = v;
            }
        }
    }

    static int readCb(void* opaque, uint8_t* buf, int size) {
        auto* self = static_cast<FfmpegDecoder*>(opaque);
        size_t n = self->file_.read(buf, (size_t)size);
        return n == 0 ? AVERROR_EOF : (int)n;
    }

    static int64_t seekCb(void* opaque, int64_t offset, int whence) {
        auto* self = static_cast<FfmpegDecoder*>(opaque);
        if (whence & AVSEEK_SIZE) return self->file_.size();
        whence &= ~AVSEEK_FORCE;
        if (!self->file_.seek(offset, whence == SEEK_SET ? 0 : whence == SEEK_CUR ? 1 : 2)) return -1;
        return self->file_.tell();
    }

    FileSource file_;
    AVIOContext* io_ = nullptr;
    AVFormatContext* fmt_ = nullptr;
    AVCodecContext* codec_ = nullptr;
    AVFrame* frame_ = nullptr;
    AVPacket* packet_ = nullptr;
    int stream_ = -1;
    size_t pos_ = 0;
    bool drained_ = false;
    uint64_t delivered_ = 0;   // frames entregados
    uint64_t limit_ = 0;       // 0 = sin límite
};

}  // namespace

std::unique_ptr<Decoder> openFfmpeg(std::shared_ptr<ByteSource> src, std::string& error) {
    av_log_set_level(AV_LOG_ERROR);
    auto d = std::make_unique<FfmpegDecoder>(std::move(src));
    if (!d->open(error)) return nullptr;
    return d;
}

}  // namespace nimbeat
