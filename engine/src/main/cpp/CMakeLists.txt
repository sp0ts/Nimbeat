cmake_minimum_required(VERSION 3.22)
project(nimbeat_engine C CXX)

# FFmpeg (LGPL, enlazado dinámico, D-12): lo compila engine/ffmpeg/build.sh.
set(FFMPEG_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../ffmpeg/out/${ANDROID_ABI})
if(NOT EXISTS ${FFMPEG_DIR}/lib/libavcodec.so)
    message(FATAL_ERROR "Falta FFmpeg para ${ANDROID_ABI}. Ejecuta: engine/ffmpeg/build.sh android")
endif()
# libsoxr (LGPL, enlazado dinámico, D-15): lo compila engine/soxr/build.sh.
set(SOXR_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../soxr/out/${ANDROID_ABI})
if(NOT EXISTS ${SOXR_DIR}/lib/libsoxr.so)
    message(FATAL_ERROR "Falta libsoxr para ${ANDROID_ABI}. Ejecuta: engine/soxr/build.sh android")
endif()
add_library(soxr SHARED IMPORTED)
set_target_properties(soxr PROPERTIES IMPORTED_LOCATION ${SOXR_DIR}/lib/libsoxr.so)
foreach(lib avutil swresample avcodec avformat)
    add_library(${lib} SHARED IMPORTED)
    set_target_properties(${lib} PROPERTIES IMPORTED_LOCATION ${FFMPEG_DIR}/lib/lib${lib}.so)
endforeach()

add_library(nimbeat_engine SHARED
    decoder/FileSource.cpp
    decoder/FfmpegDecoder.cpp
    decoder/DsdReader.cpp
    decoder/OpenDecoder.cpp
    engine/Engine.cpp engine/Analyzer.cpp
    engine/Converter.cpp
    engine/Transcoder.cpp
    engine/Dsp.cpp
    output/AAudioOutput.cpp
    output/UsbDescriptors.cpp
    output/UsbAudioOutput.cpp
    output/ElfSymbols.cpp
    output/DirectProbe.cpp
    output/DirectOutput.cpp
    output/LegacyTrack.cpp
    jni/NativeEngine.cpp)

target_include_directories(nimbeat_engine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR} ${FFMPEG_DIR}/include ${SOXR_DIR}/include)
target_compile_options(nimbeat_engine PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-fno-exceptions -O2>)
target_link_libraries(nimbeat_engine PRIVATE avformat avcodec swresample avutil soxr aaudio log)
