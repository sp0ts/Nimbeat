#!/usr/bin/env bash
# Compila libsoxr (remuestreo de alta calidad, D-15). Licencia: LGPL 2.1+; en Android se enlaza de forma dinámica (D-85).
#
# Uso:   engine/soxr/build.sh [android|host|windows|all]     (por defecto: all, que es android y host)
# windows: DLL de 64 bits con MinGW desde Linux (paquete g++-mingw-w64-x86-64-posix, D-281).
# Requiere: ANDROID_NDK_HOME (o ANDROID_HOME/ndk/<versión>), git, cmake y un compilador para el host.
# Resultado: engine/soxr/out/<abi>/{include,lib}  (no se sube al repositorio).
set -euo pipefail

SOXR_TAG="0.1.3"
NDK_VERSION="28.2.13676358"
API=28
ABIS=(arm64-v8a armeabi-v7a)

HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/out"
WORK="${SOXR_WORK:-$HERE/.build}"
SRC="${SOXR_SRC:-$WORK/src}"
JOBS="$(nproc 2>/dev/null || echo 4)"
TARGET="${1:-all}"

COMMON=(
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5
    -DBUILD_TESTS=OFF -DBUILD_EXAMPLES=OFF -DWITH_OPENMP=OFF -DWITH_LSR_BINDINGS=OFF -DWITH_AVFFT=OFF
)

fetch() {
    if [ ! -f "$SRC/CMakeLists.txt" ]; then
        mkdir -p "$(dirname "$SRC")"
        git clone --depth 1 -b "$SOXR_TAG" https://github.com/chirlu/soxr "$SRC"
    fi
}

ndk_dir() {
    if [ -n "${ANDROID_NDK_HOME:-}" ]; then echo "$ANDROID_NDK_HOME"; return; fi
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -n "$sdk" ] && [ -d "$sdk/ndk/$NDK_VERSION" ]; then echo "$sdk/ndk/$NDK_VERSION"; return; fi
    echo "No encuentro el NDK $NDK_VERSION: define ANDROID_NDK_HOME o ANDROID_HOME." >&2
    exit 1
}

build_android() {
    local abi="$1" ndk build="$WORK/$abi" prefix="$OUT/$abi"
    ndk="$(ndk_dir)"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    cmake -S "$SRC" -B "$build" "${COMMON[@]}" \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" \
        -DANDROID_PLATFORM="android-$API" -DBUILD_SHARED_LIBS=ON -DCMAKE_INSTALL_PREFIX="$prefix" \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384 -Wl,--build-id=sha1" > "$build/configure.log"
    cmake --build "$build" -j"$JOBS" > "$build/make.log"
    cmake --install "$build" > /dev/null
    "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$prefix/lib/libsoxr.so"
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "libsoxr $SOXR_TAG para $abi: $(du -h "$prefix/lib/libsoxr.so" | cut -f1)"
}

build_host() {
    local build="$WORK/host" prefix="$OUT/host"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    cmake -S "$SRC" -B "$build" "${COMMON[@]}" -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DCMAKE_INSTALL_PREFIX="$prefix" > "$build/configure.log"
    cmake --build "$build" -j"$JOBS" > "$build/make.log"
    cmake --install "$build" > /dev/null
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "libsoxr $SOXR_TAG para el host (pruebas): listo"
}

build_windows() {
    local tool=x86_64-w64-mingw32 build="$WORK/windows-x64" prefix="$OUT/windows-x64"
    rm -rf "$build" "$prefix"; mkdir -p "$build"
    cmake -S "$SRC" -B "$build" "${COMMON[@]}" -DBUILD_SHARED_LIBS=ON -DCMAKE_SYSTEM_NAME=Windows -DCMAKE_SYSTEM_PROCESSOR=x86_64 \
        -DCMAKE_C_COMPILER="$tool-gcc-posix" -DCMAKE_RC_COMPILER="$tool-windres" -DCMAKE_SHARED_LINKER_FLAGS=-static-libgcc \
        -DCMAKE_INSTALL_PREFIX="$prefix" > "$build/configure.log"
    cmake --build "$build" -j"$JOBS" > "$build/make.log"
    cmake --install "$build" --strip > /dev/null
    rm -rf "$prefix/lib/pkgconfig" "$prefix/share"
    echo "libsoxr $SOXR_TAG para windows-x64: listo"
}

fetch
case "$TARGET" in
    android) for abi in "${ABIS[@]}"; do build_android "$abi"; done ;;
    host) build_host ;;
    windows) build_windows ;;
    all) for abi in "${ABIS[@]}"; do build_android "$abi"; done; build_host ;;
    *) echo "Uso: $0 [android|host|windows|all]" >&2; exit 1 ;;
esac
echo "$SOXR_TAG" > "$OUT/VERSION"
