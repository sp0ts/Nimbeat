#!/usr/bin/env bash
# Compila FFmpeg solo con lo necesario para decodificar audio (D-12) y, desde la dev40, para convertir las descargas
# a FLAC u Opus (D-148): codificadores flac y libopus, y los contenedores flac, ogg y opus.
# Licencia: LGPL 2.1+ (sin --enable-gpl ni --enable-nonfree). En Android se enlaza de forma dinámica.
# libopus (BSD) se compila estática y queda dentro de libavcodec.
#
# Uso:   engine/ffmpeg/build.sh [android|host|windows|all]     (por defecto: all, que es android y host)
# windows: DLL de 64 bits con MinGW desde Linux (paquete g++-mingw-w64-x86-64-posix) y nasm (D-281).
# Requiere: ANDROID_NDK_HOME (o ANDROID_HOME/ndk/<versión>), git, make y un compilador para el host.
# Resultado: engine/ffmpeg/out/<abi>/{include,lib}  (no se sube al repositorio).
set -euo pipefail

FFMPEG_TAG="n8.0.4"
OPUS_TAG="v1.5.2"
NDK_VERSION="28.2.13676358"
API=28
ABIS=(arm64-v8a armeabi-v7a)

HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/out"
WORK="${FFMPEG_WORK:-$HERE/.build}"
SRC="${FFMPEG_SRC:-$WORK/src}"
OPUS_SRC="${OPUS_SRC:-$WORK/opus-src}"
JOBS="$(nproc 2>/dev/null || echo 4)"
TARGET="${1:-all}"

DECODERS="flac,alac,ape,wavpack,tta,mp3float,mp3,aac,opus,vorbis,pcm_s8,pcm_u8,pcm_s16le,pcm_s16be,pcm_s24le,pcm_s24be,pcm_s32le,pcm_s32be,pcm_f32le,pcm_f32be,pcm_f64le,pcm_f64be"
DEMUXERS="flac,mov,wav,w64,aiff,caf,mp3,aac,ogg,matroska,ape,wv,tta"
PARSERS="flac,mpegaudio,aac,opus,vorbis"
ENCODERS="flac,libopus"
MUXERS="flac,ogg,opus"

COMMON=(
    --disable-everything --disable-autodetect
    --disable-programs --disable-doc --disable-debug
    --disable-avdevice --disable-avfilter --disable-swscale --disable-network
    --enable-avcodec --enable-avformat --enable-avutil --enable-swresample   # swresample: lo exige el decodificador Opus
    --enable-decoder="$DECODERS" --enable-demuxer="$DEMUXERS" --enable-parser="$PARSERS"
    --enable-encoder="$ENCODERS" --enable-muxer="$MUXERS" --enable-libopus
    --enable-pic
)

fetch() {
    if [ ! -f "$SRC/configure" ]; then
        mkdir -p "$(dirname "$SRC")"
        git clone --depth 1 -b "$FFMPEG_TAG" https://github.com/FFmpeg/FFmpeg "$SRC"
    fi
    if [ ! -f "$OPUS_SRC/CMakeLists.txt" ]; then
        mkdir -p "$(dirname "$OPUS_SRC")"
        git clone --depth 1 -b "$OPUS_TAG" https://github.com/xiph/opus "$OPUS_SRC"
    fi
}

# libopus estática en $WORK/opus-<destino>; deja su .pc para que el configure de FFmpeg la encuentre.
build_opus() {
    local name="$1"; shift
    local build="$WORK/opus-$name-build" prefix="$WORK/opus-$name"
    rm -rf "$build" "$prefix"
    cmake -S "$OPUS_SRC" -B "$build" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DOPUS_BUILD_PROGRAMS=OFF -DOPUS_BUILD_TESTING=OFF \
        -DOPUS_INSTALL_PKG_CONFIG_MODULE=ON -DOPUS_INSTALL_CMAKE_CONFIG_MODULE=OFF -DOPUS_DRED=OFF -DOPUS_DEEP_PLC=OFF \
        -DCMAKE_INSTALL_PREFIX="$prefix" -DCMAKE_INSTALL_LIBDIR=lib "$@" > "$WORK/opus-$name.log"
    cmake --build "$build" -j"$JOBS" >> "$WORK/opus-$name.log"
    cmake --install "$build" >> "$WORK/opus-$name.log"
    echo "$prefix"
}

ndk_dir() {
    if [ -n "${ANDROID_NDK_HOME:-}" ]; then echo "$ANDROID_NDK_HOME"; return; fi
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -n "$sdk" ] && [ -d "$sdk/ndk/$NDK_VERSION" ]; then echo "$sdk/ndk/$NDK_VERSION"; return; fi
    echo "No encuentro el NDK $NDK_VERSION: define ANDROID_NDK_HOME o ANDROID_HOME." >&2
    exit 1
}

build_android() {
    local abi="$1" ndk tc arch cpu cc extra=()
    ndk="$(ndk_dir)"
    tc="$ndk/toolchains/llvm/prebuilt/linux-x86_64"
    case "$abi" in
        arm64-v8a)   arch=aarch64; cpu=armv8-a;  cc="aarch64-linux-android$API-clang" ;;
        armeabi-v7a) arch=arm;     cpu=armv7-a;  cc="armv7a-linux-androideabi$API-clang"
                     extra=(--enable-neon --extra-cflags="-mfpu=neon -mfloat-abi=softfp") ;;
    esac
    local opus
    opus="$(build_opus "$abi" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM="android-$API")"
    local build="$WORK/$abi" prefix="$OUT/$abi"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    (cd "$build" && PKG_CONFIG_LIBDIR="$opus/lib/pkgconfig" "$SRC/configure" --prefix="$prefix" --pkg-config=pkg-config --pkg-config-flags=--static \
        --target-os=android --enable-cross-compile --arch="$arch" --cpu="$cpu" \
        --cc="$tc/bin/$cc" --cxx="$tc/bin/$cc++" --ar="$tc/bin/llvm-ar" --nm="$tc/bin/llvm-nm" \
        --ranlib="$tc/bin/llvm-ranlib" --strip="$tc/bin/llvm-strip" --sysroot="$tc/sysroot" \
        --enable-shared --disable-static \
        --extra-cflags="-O2" --extra-ldflags="-Wl,-z,max-page-size=16384 -Wl,--build-id=sha1" \
        "${extra[@]}" "${COMMON[@]}" > configure.log)
    make -C "$build" -j"$JOBS" install > "$build/make.log"
    for lib in "$prefix"/lib/*.so; do "$tc/bin/llvm-strip" --strip-unneeded "$lib"; done
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "FFmpeg $FFMPEG_TAG para $abi: $(du -ch "$prefix"/lib/*.so | tail -1 | cut -f1)"
}

build_host() {
    local opus
    opus="$(build_opus host)"
    local build="$WORK/host" prefix="$OUT/host"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    (cd "$build" && PKG_CONFIG_LIBDIR="$opus/lib/pkgconfig" "$SRC/configure" --prefix="$prefix" --pkg-config=pkg-config --pkg-config-flags=--static \
        --enable-static --disable-shared \
        --disable-asm "${COMMON[@]}" > configure.log)
    make -C "$build" -j"$JOBS" install > "$build/make.log"
    cp "$opus/lib/libopus.a" "$prefix/lib/"   # las pruebas enlazan estático: libavcodec.a la necesita
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "FFmpeg $FFMPEG_TAG para el host (pruebas): listo"
}

build_windows() {
    local tool=x86_64-w64-mingw32 opus
    opus="$(build_opus windows-x64 -DCMAKE_SYSTEM_NAME=Windows -DCMAKE_SYSTEM_PROCESSOR=x86_64 -DCMAKE_C_COMPILER="$tool-gcc-posix" \
        -DCMAKE_C_FLAGS="-U_FORTIFY_SOURCE" -DOPUS_STACK_PROTECTOR=OFF -DOPUS_FORTIFY_SOURCE=OFF)"
    local build="$WORK/windows-x64" prefix="$OUT/windows-x64"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    (cd "$build" && PKG_CONFIG_LIBDIR="$opus/lib/pkgconfig" "$SRC/configure" --prefix="$prefix" --pkg-config=pkg-config --pkg-config-flags=--static \
        --target-os=mingw32 --enable-cross-compile --arch=x86_64 --cross-prefix="$tool-" --cc="$tool-gcc-posix" --cxx="$tool-g++-posix" \
        --enable-w32threads --disable-pthreads --enable-shared --disable-static --extra-ldflags="-static-libgcc" --extra-libs="-Wl,-Bstatic -lwinpthread" "${COMMON[@]}" > configure.log)
    make -C "$build" -j"$JOBS" install > "$build/make.log"
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "FFmpeg $FFMPEG_TAG para windows-x64: $(du -ch "$prefix"/bin/*.dll | tail -1 | cut -f1)"
}

fetch
case "$TARGET" in
    android) for abi in "${ABIS[@]}"; do build_android "$abi"; done ;;
    host) build_host ;;
    windows) build_windows ;;
    all) for abi in "${ABIS[@]}"; do build_android "$abi"; done; build_host ;;
    *) echo "Uso: $0 [android|host|windows|all]" >&2; exit 1 ;;
esac
echo "$FFMPEG_TAG + opus $OPUS_TAG" > "$OUT/VERSION"
