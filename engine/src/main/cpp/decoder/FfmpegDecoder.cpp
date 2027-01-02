// Decodificador PCM con FFmpeg (D-12): FLAC, ALAC, WAV, AIFF, W64, CAF, APE, WavPack, TTA, MP3, AAC, Opus y Vorbis.
// Lee el archivo con un AVIOContext propio sobre FileSource: sirve igual para un archivo que para el streaming.
// Entrega int32 entrelazado y justificado a la izquierda, igual que el resto del motor.
#include <algorithm>
#include <cmath>
#include <cstring>
#include <vector>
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

class FfmpegDecoder final : public Decoder {
public:
    FfmpegDecoder(std::shared_ptr<ByteSource> src, const std::atomic<bool>* hurry) : file_(std::move(src), hurry) {}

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
        if (r < 0) { fmt_ = nullptr; error = failed_ ? readFailure(failed_) : "Formato no reconocido (" + avError(r) + ")"; return false; }
        playFromHere();   // desde aquí lee seguido, y lo que lee es lo primero que va a sonar
        if (blind_) file_.insist(kInsistOpen, false);   // ya faltó algo: probablemente no hay red, y abrir no puede tardar tanto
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
        if (!nextFrame()) { error = failed_ || blind_ ? readFailure(failed_ ? failed_ : blind_) : "El archivo no contiene audio decodificable"; return false; }
        const AVSampleFormat sf = codec_->sample_fmt;
        const bool isFloat = sf == AV_SAMPLE_FMT_FLT || sf == AV_SAMPLE_FMT_FLTP || sf == AV_SAMPLE_FMT_DBL || sf == AV_SAMPLE_FMT_DBLP;
        float_ = av_get_packed_sample_fmt(sf) == AV_SAMPLE_FMT_FLT;
        if (isFloat) {
            fmt.bitsPerSample = 32;   // se entrega en 32 bits para no perder resolución (ver toWire)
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
            fmt.totalFrames = (uint64_t)av_rescale_q(st->duration, st->time_base, AVRational{1, (int)fmt.sampleRate});
        else if (fmt_->duration > 0)
            fmt.totalFrames = (uint64_t)av_rescale(fmt_->duration, fmt.sampleRate, AV_TIME_BASE);
        // MP4/M4A: la duración del contenedor (lista de edición) es exacta; sirve para quitar el relleno
        // final del AAC, que FFmpeg no recorta (gapless). En otros contenedores puede ser una estimación.
        mov_ = strncmp(fmt_->iformat->name, "mov", 3) == 0;
        if (mov_ && !fmt.lossless && st->duration > 0) limit_ = fmt.totalFrames;
        declared_ = declaredFrames(st);
        fragments_ = mov_ && st->nb_frames == 0;
        if (fragments_ && blind_) limit_ = 0;   // le faltan fragmentos: no se sabe dónde termina
        file_.insist(kInsist, true);
        return true;
    }

    // Cuánto audio promete la cabecera (0 = no se sabe, o es una estimación: MP3, Ogg, Opus). Sirve para notar un
    // archivo cortado (D-289), nunca para acortar ni alargar la canción.
    uint64_t declaredFrames(AVStream* st) {
        if (mov_) return st->duration > 0 ? fmt.totalFrames : 0;   // la tabla de muestras (ver finish)
        const std::string box = fmt_->iformat->name;
        if (fmt.lossless && (box == "wav" || box == "w64")) return wavFrames(st->codecpar->block_align, box == "w64");
        if (!fmt.lossless || fmt_->duration_estimation_method == AVFMT_DURATION_FROM_BITRATE) return 0;
        for (const char* exact : {"flac", "aiff", "ape", "wv", "tta"}) if (box == exact) return st->duration > 0 ? fmt.totalFrames : 0;
        return 0;
    }

    // WAV y W64: si el archivo es más corto que lo que dice su cabecera, FFmpeg usa el tamaño real y el corte no se nota.
    // En W64 el nombre de cada parte ocupa 16 bytes y su tamaño 8, cuenta también esos 24 y se redondea a 8.
    uint64_t wavFrames(int align, bool w64) {
        const int64_t back = file_.tell();
        uint64_t frames = 0;
        uint8_t h[24];
        const size_t head = w64 ? 24 : 8;
        file_.seek(w64 ? 40 : 12, 0);
        while (align > 0 && file_.read(h, head) == head) {
            uint64_t size = 0;
            for (size_t i = head; i-- > (w64 ? 16 : 4);) size = size << 8 | h[i];
            if (w64) size = size < 24 ? 0 : size - 24;
            if (memcmp(h, "data", 4) == 0) {
                if (size < (w64 ? 1ull << 40 : 0x7FFF0000u)) frames = size / (uint32_t)align;   // más: el programa que lo escribió no lo sabía
                break;
            }
            if (size > (uint64_t)file_.size() || !file_.seek((int64_t)(w64 ? (size + 7) & ~7ull : size + (size & 1)), 1)) break;
        }
        if (file_.error()) lostAt_ = file_.tell();   // no se sabe cuánto promete
        file_.seek(back, 0);
        return frames;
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
    // Alguna lectura no llegó mientras se abría, así que pudo entender el archivo a medias, y ahora sí llega.
    bool worthReopening() {
        const int64_t at = lostAt_ >= 0 ? lostAt_ : stuck_, back = file_.tell();
        if (at < 0 || file_.hurried()) return false;
        file_.insist(0, false);   // un solo intento
        uint8_t b;
        const bool ok = file_.seek(at, 0) && file_.read(&b, 1) == 1;
        file_.seek(back, 0);
        file_.insist(kInsist, true);
        return ok;
    }

    // Seek exacto a la muestra: el demuxer salta a un punto anterior y se decodifica descartando hasta `pos`.
    bool seek(uint64_t pos) override {
        cutHere(Cut::None, "");
        if (fmt.totalFrames > 0) pos = std::min<uint64_t>(pos, fmt.totalFrames);
        AVStream* st = fmt_->streams[stream_];
        const AVRational samples{1, (int)fmt.sampleRate};
        const int64_t start = st->start_time != AV_NOPTS_VALUE ? st->start_time : 0;
        const int64_t ts = start + av_rescale_q((int64_t)pos, samples, st->time_base);
        phase_ = Phase::Seeking;
        stuck_ = -1;
        failed_ = 0;
        io_->eof_reached = 0;   // FFmpeg lo deja puesto, y donde se quedó sin datos ya no busca
        file_.insist(kInsist, false);
        int r = avformat_seek_file(fmt_, stream_, INT64_MIN, ts, ts, 0);
        if (r < 0) r = av_seek_frame(fmt_, stream_, ts, AVSEEK_FLAG_BACKWARD);
        nowhere_ = r < 0;          // FFmpeg quedó sin saber dónde está, y lo que tenía a medias es de antes: no suena nada hasta otro salto
        if (nowhere_ && failed_) cutHere(Cut::Read, readFailure(failed_));
        playFromHere();
        if (nowhere_) { av_frame_unref(frame_); pos_ = 0; return false; }
        avcodec_flush_buffers(codec_);
        drained_ = false;
        short_ = false;
        readEnd_ = 0;
        delivered_ = pos;
        reached_ = lost_ = 0;
        while (nextFrame()) {
            const int64_t pts = frame_->best_effort_timestamp != AV_NOPTS_VALUE ? frame_->best_effort_timestamp : frame_->pts;
            if (pts == AV_NOPTS_VALUE) return true;   // sin marca de tiempo: se acepta el punto del demuxer
            const int64_t first = av_rescale_q(pts - start, st->time_base, samples);
            const int64_t end = first + frame_->nb_samples;
            if (end <= (int64_t)pos) continue;          // bloque entero antes del destino: se descarta
            if (blind_ && first > (int64_t)(pos + (fmt.lossless ? 0 : fmt.sampleRate / 10))) hole_ = true;   // se pasó (Ogg, un poco, siempre)
            pos_ = (int64_t)pos > first ? (size_t)((int64_t)pos - first) : 0;
            return true;
        }
        return true;   // destino en el final: no queda audio
    }

    size_t readPcm(int32_t* out, size_t frames) override {
        return read(frames, [&](size_t at, size_t from, size_t n) { convert(out + at * fmt.channels, from, n); });
    }

    // Lo fija el primer bloque: la cola guarda cómo viene la pista entera, y uno dañado puede llegar en otro formato.
    bool readsFloat() const override { return float_; }
    size_t readFloat(float* out, size_t frames) override {
        return read(frames, [&](size_t at, size_t from, size_t n) { copyFloat(out + at * fmt.channels, from, n); });
    }

    SourceFormat fmt;

private:
    // Entrega hasta `frames` frames: sink(posición en la salida, posición en el bloque decodificado, cuántos).
    template <typename Sink>
    size_t read(size_t frames, Sink sink) {
        if (limit_ > 0) frames = (size_t)std::min<uint64_t>(frames, limit_ > delivered_ ? limit_ - delivered_ : 0);
        size_t done = 0;
        while (done < frames) {
            if (pos_ < (size_t)frame_->nb_samples && frame_->nb_samples > 0) {
                const size_t n = std::min(frames - done, (size_t)frame_->nb_samples - pos_);
                sink(done, pos_, n);
                pos_ += n;
                done += n;
                delivered_ += n;
                continue;
            }
            if (!nextFrame()) break;
        }
        return done;
    }

    static const char* codecName(const char* id) {
        for (const auto& c : kCodecs) if (strcmp(c.id, id) == 0) return c.name;
        return strncmp(id, "pcm_", 4) == 0 ? "PCM" : id;
    }

    // Trae el siguiente frame decodificado. false cuando no hay más audio: cut() dice si la canción terminó o se cortó.
    bool nextFrame() {
        av_frame_unref(frame_);
        pos_ = 0;
        if (nowhere_) return false;
        while (true) {
            int r = avcodec_receive_frame(codec_, frame_);
            if (r == 0) {
                if (frame_->nb_samples > 0) { track(); return true; }
                av_frame_unref(frame_);
                continue;
            }
            // Un paquete dañado no detiene la reproducción: se salta (el error puede llegar al enviarlo o al recibirlo).
            if (r == AVERROR_EOF || r == AVERROR(ENOMEM) || drained_) { finish(r); return false; }
            r = av_read_frame(fmt_, packet_);
            if (r < 0) {
                drained_ = true;
                readEnd_ = r;
                avcodec_send_packet(codec_, nullptr);   // vaciar lo que quede en el decodificador
                continue;
            }
            if (packet_->stream_index == stream_) {
                if (packet_->flags & AV_PKT_FLAG_CORRUPT) {   // el archivo se acabó a mitad del paquete, o la lectura falló ahí
                    short_ = true;
                } else lost_ = packet_->duration > 0 ? samplesOf(packet_->duration) : 0;
                if (avcodec_send_packet(codec_, packet_) == AVERROR(ENOMEM)) { av_packet_unref(packet_); finish(AVERROR(ENOMEM)); return false; }
            }
            av_packet_unref(packet_);
        }
    }

    int64_t samplesOf(int64_t ts) const { return av_rescale_q(ts, fmt_->streams[stream_]->time_base, AVRational{1, (int)fmt.sampleRate}); }

    // Hasta dónde llega el audio decodificado. Con la marca de tiempo del bloque: así uno dañado que se saltó no resta.
    void track() {
        const AVStream* st = fmt_->streams[stream_];
        const int64_t pts = frame_->best_effort_timestamp != AV_NOPTS_VALUE ? frame_->best_effort_timestamp : frame_->pts;
        mute_ = absurd();
        const int64_t first = pts == AV_NOPTS_VALUE ? 0 : samplesOf(pts - (st->start_time != AV_NOPTS_VALUE ? st->start_time : 0));
        if (blind_ && reached_ > 0 && first > reached_ + fmt.sampleRate / 50) hole_ = true;   // se saltó lo que no pudo mirar
        reached_ = pts == AV_NOPTS_VALUE ? 0 : first + frame_->nb_samples;
        lost_ = 0;
    }

    // MP3, AAC, Opus y Vorbis: un bit dañado puede multiplicar por miles un bloque entero (20 a 50 ms). Eso no es música:
    // el bloque se calla (D-290). Recortarlo a kMaxPeak sonaría 10 dB más fuerte que la canción.
    bool absurd() const {
        const auto sf = (AVSampleFormat)frame_->format;
        if (fmt.lossless || av_get_packed_sample_fmt(sf) != AV_SAMPLE_FMT_FLT) return false;
        const int has = frame_->ch_layout.nb_channels, planes = av_sample_fmt_is_planar(sf) ? has : 1;
        for (int p = 0; p < planes; ++p) {
            const auto* v = reinterpret_cast<const float*>(frame_->extended_data[p]);
            for (int i = 0; i < frame_->nb_samples * (has / planes); ++i) if (!(std::fabs(v[i]) <= kMaxPeak)) return true;   // también NaN
        }
        return false;
    }

    // No hay más audio. ¿Terminó la canción o se cortó? (D-289). Manda la lectura: si falló, se cortó. La duración de la
    // cabecera es la segunda prueba, y perdona 20 ms (cabeceras mal hechas) y el último paquete, si llegó pero no se pudo
    // decodificar: no hay cómo distinguir uno dañado de uno cortado, y hasta ahora sonaba así.
    void finish(int r) {
        const int64_t has = std::max<int64_t>(reached_, (int64_t)delivered_);
        const bool all = declared_ > 0 && has >= (int64_t)declared_ && !(fragments_ && blind_);
        // Lo que no se pudo leer solo se perdona si venía después del audio. Si FFmpeg siguió a ciegas, puede creer que terminó
        // antes de tiempo: se mira la duración y, donde no se sabe, si llegó al final del archivo.
        const bool early = blind_ && !failed_ && !all && (declared_ > 0 && !fragments_ ? has + fmt.sampleRate / 50 < (int64_t)declared_ : !atTheEnd());
        if (hole_ || (failed_ && !all) || early) { cutHere(Cut::Read, readFailure(failed_ ? failed_ : blind_)); return; }
        if (all) return;
        if (r == AVERROR(ENOMEM) || readEnd_ == AVERROR(ENOMEM)) { cutHere(Cut::Read, "Sin memoria para decodificar"); return; }
        if (declared_ == 0) return;
        // En MP4 la duración puede no calzar con las muestras: solo cuenta si además faltaron bytes.
        if (mov_ && !short_ && (readEnd_ == 0 || readEnd_ == AVERROR_EOF)) return;
        if (has + std::max<int64_t>(lost_, fmt.sampleRate / 50) >= (int64_t)declared_) return;
        cutHere(Cut::Short, incomplete((double)has / fmt.sampleRate, (double)declared_ / fmt.sampleRate));
    }

    // FFmpeg consumió el archivo entero, o solo falta el índice que un MP4 por fragmentos lleva al final.
    bool atTheEnd() {
        const int64_t at = avio_tell(io_), back = file_.tell();
        if (at >= file_.size() || !fragments_) return at >= file_.size();
        uint8_t box[8] = {};
        file_.seek(at, 0);
        file_.read(box, sizeof box);
        file_.seek(back, 0);
        return memcmp(box + 4, "mfra", 4) == 0;
    }

    // Aquí y en copyFloat manda el bloque: uno dañado (o un archivo hecho de dos) puede traer otros canales u otro tipo de
    // muestra que los de la pista. Si faltan canales, se repite el último que hay.
    void convert(int32_t* dst, size_t from, size_t n) {
        const int ch = (int)fmt.channels, has = frame_->ch_layout.nb_channels;
        const auto sf = (AVSampleFormat)frame_->format;
        const bool planar = av_sample_fmt_is_planar(sf);
        if (mute_) { std::fill(dst, dst + n * ch, 0); return; }
        auto wire = [](double v) { return std::isfinite(v) ? toWire(v) : 0; };
        for (size_t i = 0; i < n; ++i) {
            const size_t s = from + i;
            for (int c = 0; c < ch; ++c) {
                const int k = std::min(c, has - 1);
                const uint8_t* base = frame_->extended_data[planar ? k : 0];
                const size_t idx = planar ? s : s * has + k;
                int32_t v = 0;
                switch (av_get_packed_sample_fmt(sf)) {
                    case AV_SAMPLE_FMT_U8: v = (int32_t)((uint32_t)(base[idx] ^ 0x80) << 24); break;
                    case AV_SAMPLE_FMT_S16: v = (int32_t)((uint32_t)(uint16_t)reinterpret_cast<const int16_t*>(base)[idx] << 16); break;
                    case AV_SAMPLE_FMT_S32: v = reinterpret_cast<const int32_t*>(base)[idx]; break;
                    case AV_SAMPLE_FMT_FLT: v = wire(reinterpret_cast<const float*>(base)[idx]); break;
                    case AV_SAMPLE_FMT_DBL: v = wire(reinterpret_cast<const double*>(base)[idx]); break;
                    case AV_SAMPLE_FMT_S64: v = (int32_t)(reinterpret_cast<const int64_t*>(base)[idx] >> 32); break;
                    default: break;
                }
                dst[i * ch + c] = v;
            }
        }
    }

    void copyFloat(float* dst, size_t from, size_t n) {
        const int ch = (int)fmt.channels, has = frame_->ch_layout.nb_channels;
        const auto sf = (AVSampleFormat)frame_->format;
        if (av_get_packed_sample_fmt(sf) != AV_SAMPLE_FMT_FLT) {   // leído como float sería ruido a todo volumen
            other_.resize(n * ch);
            convert(other_.data(), from, n);
            for (size_t i = 0; i < n * ch; ++i) dst[i] = (float)(other_[i] / 2147483648.0);
            return;
        }
        if (mute_) { std::fill(dst, dst + n * ch, 0.f); return; }
        constexpr float kLimit = 2 * kMaxPeak;   // el tope lo pone la salida, que además lo cuenta: aquí solo se quita lo que rompería el remuestreo
        const bool planar = av_sample_fmt_is_planar(sf);
        for (size_t i = 0; i < n; ++i)
            for (int c = 0; c < ch; ++c) {
                const int k = std::min(c, has - 1);
                const float v = reinterpret_cast<const float*>(frame_->extended_data[planar ? k : 0])[planar ? from + i : (from + i) * has + k];
                dst[i * ch + c] = std::isfinite(v) ? std::clamp(v, -kLimit, kLimit) : 0;   // un archivo dañado no puede dejar mudo el ecualizador
            }
    }

    // Lecturas que no llegan (D-289). FileSource las repite; si se rinde, para FFmpeg el archivo se acaba ahí (nunca ve un error,
    // que se le queda pegado). Qué significa depende del momento:
    // - Abriendo o buscando un punto, FFmpeg prueba en muchas partes y puede arreglarse sin alguna: no es un corte, pero queda
    //   anotado que siguió a ciegas (blind_). Al abrir, además, dónde fue (lostAt_), para empezar de nuevo si ya se puede leer.
    // - Sonando es el fin: ahí se queda (stuck_) aunque FFmpeg insista. Así ve el archivo entero o cortado en un punto, nunca con
    //   un pedazo menos en medio. Solo si salta a otra parte vuelve a leer: eso es un hueco (hole_).
    enum class Phase { Opening, Seeking, Playing };
    void playFromHere() { phase_ = Phase::Playing; stuck_ = -1; if (failed_) blind_ = failed_; failed_ = 0; hole_ = false; file_.insist(kInsist, true); }

    // Alguien espera y ya falló una lectura: con esa basta, y lo que se lea ya no lo va a oír nadie. Buscar un punto sin red son decenas.
    bool unwanted() const { return file_.hurried() && (failed_ || file_.error()); }

    static int readCb(void* opaque, uint8_t* buf, int size) {
        auto* self = static_cast<FfmpegDecoder*>(opaque);
        if (self->file_.tell() == self->stuck_) return AVERROR_EOF;
        if (self->phase_ != Phase::Opening && self->unwanted()) return AVERROR_EOF;
        const bool playing = self->phase_ == Phase::Playing;
        const size_t n = self->file_.read(buf, (size_t)size);
        if (n > 0) { self->hole_ |= playing && self->failed_; return (int)n; }
        if (self->file_.error()) {
            self->failed_ = self->file_.error();
            if (playing) self->stuck_ = self->file_.tell();
            else if (self->phase_ == Phase::Opening && self->lostAt_ < 0) self->lostAt_ = self->file_.tell();
        }
        return AVERROR_EOF;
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
    bool float_ = false;       // la pista se lee en float (ver readsFloat)
    std::vector<int32_t> other_;
    bool mute_ = false;        // el bloque actual no se puede escuchar (ver absurd)
    uint64_t delivered_ = 0;   // frames entregados
    uint64_t limit_ = 0;       // 0 = sin límite
    // Para saber si la canción terminó o se cortó (ver finish)
    uint64_t declared_ = 0;    // frames que promete la cabecera (0 = no se sabe)
    int64_t reached_ = 0;      // dónde termina el último bloque decodificado
    int64_t lost_ = 0;         // frames del último paquete, si no se pudo decodificar
    int readEnd_ = 0;          // lo que dijo FFmpeg al no poder leer más paquetes
    bool short_ = false;       // el archivo se acabó a mitad de un paquete
    bool mov_ = false;
    bool fragments_ = false;   // MP4 por fragmentos: su duración puede ser solo la de los que ya leyó
    bool nowhere_ = false;     // el último salto no resultó
    // Lecturas que no llegaron ni repitiéndolas (ver readCb)
    Phase phase_ = Phase::Opening;
    int failed_ = 0;           // errno de la última, en este momento
    int64_t lostAt_ = -1;      // abriendo: dónde faltó la primera
    int blind_ = 0;            // errno de la que faltó abriendo o buscando: FFmpeg siguió sin ella, y lo que entendió mal no lo revisa
    int64_t stuck_ = -1;       // sonando: dónde se acabó el archivo para FFmpeg
    bool hole_ = false;        // sonando: falta un pedazo aunque después haya más
};

}  // namespace

std::unique_ptr<Decoder> openFfmpeg(std::shared_ptr<ByteSource> src, std::string& error, const std::atomic<bool>* hurry) {
    av_log_set_level(AV_LOG_ERROR);
    std::unique_ptr<FfmpegDecoder> opened;
    for (int i = 0; i < 3; ++i) {   // si algo no se pudo leer y ahora sí, se abre de nuevo, desde cero: así la canción sale entera
        auto d = std::make_unique<FfmpegDecoder>(src, hurry);
        std::string e;
        const bool ok = d->open(e), again = d->worthReopening();
        if (ok) opened = std::move(d);
        else if (!opened) error = e;
        if (!again) break;
    }
    return opened;
}

}  // namespace nimbeat
