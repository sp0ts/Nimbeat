#include "decoder/Tags.h"
#include <cstdio>
#include <utility>

extern "C" {
#include <libavformat/avformat.h>
#include <libavutil/mem.h>
}

namespace nimbeat {

namespace {

int readCb(void* opaque, uint8_t* buf, int size) {
    const size_t n = static_cast<FileSource*>(opaque)->read(buf, (size_t)size);
    return n > 0 ? (int)n : AVERROR_EOF;
}

int64_t seekCb(void* opaque, int64_t offset, int whence) {
    auto* f = static_cast<FileSource*>(opaque);
    if (whence & AVSEEK_SIZE) return f->size();
    whence &= ~AVSEEK_FORCE;
    return f->seek(offset, whence == SEEK_SET ? 0 : whence == SEEK_CUR ? 1 : 2) ? f->tell() : -1;
}

}  // namespace

FileTags readTags(std::shared_ptr<ByteSource> src, bool withCover) {
    FileTags t;
    FileSource file(std::move(src));
    if (!file.ok()) return t;
    constexpr int kBuf = 32 * 1024;
    auto* buf = static_cast<uint8_t*>(av_malloc(kBuf));
    AVIOContext* io = avio_alloc_context(buf, kBuf, 0, &file, readCb, nullptr, seekCb);
    AVFormatContext* fmt = avformat_alloc_context();
    if (io && fmt) {
        fmt->pb = io;
        fmt->flags |= AVFMT_FLAG_CUSTOM_IO;
        if (avformat_open_input(&fmt, nullptr, nullptr, nullptr) >= 0) {   // si falla, libera fmt
            // Ogg guarda las etiquetas en la pista; los demás, en el archivo.
            auto tag = [&](const char* key) -> std::string {
                const AVDictionaryEntry* e = av_dict_get(fmt->metadata, key, nullptr, 0);
                for (unsigned i = 0; !e && i < fmt->nb_streams; ++i) e = av_dict_get(fmt->streams[i]->metadata, key, nullptr, 0);
                return e ? e->value : "";
            };
            t.title = tag("title");
            t.artist = tag("artist");
            t.album = tag("album");
            for (unsigned i = 0; withCover && i < fmt->nb_streams; ++i) {
                const AVStream* st = fmt->streams[i];
                if (!(st->disposition & AV_DISPOSITION_ATTACHED_PIC) || st->attached_pic.size <= 0) continue;
                t.cover.assign(st->attached_pic.data, st->attached_pic.data + st->attached_pic.size);
                break;
            }
        }
    }
    avformat_close_input(&fmt);
    if (io) { av_freep(&io->buffer); avio_context_free(&io); }
    return t;
}

}  // namespace nimbeat
