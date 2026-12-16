#pragma once
// android::AudioTrack (la clase nativa del sistema) llamada directamente, para pedir una salida PCM directa en Android 9 a
// 11 (D-137, D-138). No hay forma pública de hacerlo en esas versiones: apps como UAPP o Poweramp lo logran igual.
//
// La clase está en libaudioclient.so, que ya está cargada en el proceso de la app; sus funciones se buscan con ElfSymbols.
// La firma de AudioTrack::set() es la misma en Android 9, 10 y 11 (revisada en AOSP de las tres versiones) y cambia en
// Android 12: por eso solo se usa en Android 9 a 11 y se exige el nombre exacto de cada función. Si algo no calza, no se
// llama a nada y legacy::api().error dice qué faltó.

#include <sys/types.h>
#include <cstdint>
#include <string>

namespace nimbeat::legacy {

// Valores de system/audio.h (iguales en Android 9 a 11).
enum : uint32_t { kFmt16 = 0x1, kFmt32 = 0x3, kFmt8_24 = 0x4, kFmtFloat = 0x5, kFmt24Packed = 0x6 };
enum : uint32_t { kFlagNone = 0x0, kFlagDirect = 0x1, kFlagPrimary = 0x2, kFlagFast = 0x4, kFlagDeepBuffer = 0x8 };

struct Api;
// Carga las funciones la primera vez. ready() == false: no se puede usar (error() dice por qué).
bool ready();
int sdk();
const std::string& error();
std::string symbolsJson();

// Una salida de Android (I/O handle): su frecuencia, tamaño y latencia.
struct OutputInfo { int32_t output = 0; uint32_t rate = 0; size_t frames = 0; uint32_t latencyMs = 0; };
OutputInfo outputInfo(int32_t output);
std::string outputJson(const OutputInfo& o);

// Las salidas del mezclador para música en este momento: las que da Android a una pista normal con búfer grande y a una
// rápida. Se averigua abriendo dos pistas sin sonar y cerrándolas. 0 si no se pudo.
struct Mixers { int32_t deep = 0, fast = 0; bool has(int32_t o) const { return o != 0 && (o == deep || o == fast); } };
Mixers mixers();

// Una android::AudioTrack estéreo de música, en modo de escritura (bloqueante).
class Track {
public:
    Track() = default;
    Track(const Track&) = delete;
    Track& operator=(const Track&) = delete;
    ~Track() { close(); }

    // Estado de set() (0 = bien). doNotReconnect: si se desconecta el dispositivo, la pista muere en vez de pasar a otro.
    int32_t open(uint32_t rate, uint32_t format, uint32_t flags, bool doNotReconnect = false);
    bool isOpen() const { return mem_ != nullptr; }
    int32_t output() const;            // la salida de Android que le tocó (puede cambiar al empezar a sonar)
    int32_t start();
    void stop();                       // también despierta a un write() que esté esperando
    ssize_t write(const void* buffer, size_t bytes);   // bloqueante; < 0: error (DEAD_OBJECT = -32)
    bool position(uint32_t& frames) const;   // frames que ya salieron
    int32_t routedDevice() const;      // -1 si no se sabe
    uint32_t underruns() const;        // 0 si no se sabe
    void close();

private:
    void* mem_ = nullptr;
};

}  // namespace nimbeat::legacy
