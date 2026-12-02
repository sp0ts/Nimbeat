cmake_minimum_required(VERSION 3.22)
project(nimbeat_engine C CXX)

add_library(nimbeat_engine SHARED
    third_party/dr_impl.c
    decoder/FileSource.cpp
    decoder/DrDecoders.cpp
    decoder/DsdReader.cpp
    decoder/OpenDecoder.cpp
    engine/Engine.cpp
    output/UsbDescriptors.cpp
    output/UsbAudioOutput.cpp
    jni/NativeEngine.cpp)

target_include_directories(nimbeat_engine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(nimbeat_engine PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-fno-exceptions -O2>)
target_link_libraries(nimbeat_engine PRIVATE log)
