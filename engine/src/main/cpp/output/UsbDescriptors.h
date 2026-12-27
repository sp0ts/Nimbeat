#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace nimbeat::usb {

struct Endpoint {
    uint8_t address = 0;
    uint8_t attributes = 0;
    uint16_t maxPacket = 0;      // wMaxPacketSize completo (bits 11-12 = transacciones extra en alta velocidad)
    uint8_t interval = 0;
    uint8_t syncAddress = 0;     // UAC1: endpoint de sincronización
    bool isIn() const { return address & 0x80; }
    bool isIso() const { return (attributes & 0x03) == 0x01; }
    int syncType() const { return (attributes >> 2) & 0x03; }   // 1 asíncrono, 2 adaptativo, 3 síncrono
    int usage() const { return (attributes >> 4) & 0x03; }      // 0 datos, 1 feedback, 2 feedback implícito
    uint32_t maxBytes() const { return (uint32_t)(maxPacket & 0x7FF) * (((maxPacket >> 11) & 0x3) + 1); }
};

struct AltSetting {
    uint8_t interface = 0;
    uint8_t alt = 0;
    bool uac2 = false;
    uint8_t terminalLink = 0;
    uint8_t control = 0xFF;      // la interfaz de control de su función de audio
    uint32_t formats = 0;        // UAC2 bmFormats (bit 0 PCM, bit 31 RAW_DATA). UAC1: 1 si es PCM.
    uint16_t formatTag = 0;      // UAC1 wFormatTag
    uint8_t channels = 0;
    uint8_t subslot = 0;         // bytes por muestra en el cable
    uint8_t bitResolution = 0;
    std::vector<uint32_t> rates; // UAC1 (lista o [min,max] si continuo)
    bool ratesContinuous = false;
    Endpoint data;
    bool hasData = false;
    Endpoint feedback;
    bool hasFeedback = false;
    bool isPcm() const { return uac2 ? (formats & 1u) : formatTag == 1; }
    bool isRawDsd() const { return uac2 && (formats & 0x80000000u); }
};

struct ClockEntity {
    uint8_t id = 0;
    uint8_t type = 0;            // 0x0A fuente, 0x0B selector, 0x0C multiplicador
    std::vector<uint8_t> sources;
    uint8_t attributes = 0;
};

struct Terminal {
    uint8_t id = 0;
    uint16_t type = 0;
    uint8_t clockSource = 0;
};

// Una pieza del camino del audio dentro del DAC, terminal o unidad: de quién recibe la señal. Con esto se sabe qué volumen es
// el de la reproducción y cuál el del micrófono (D-294).
struct Entity {
    enum Kind : uint8_t { Input, Output, Unit } kind = Unit;
    uint8_t control = 0xFF, id = 0;     // los números se repiten entre funciones de audio: solo valen dentro de su interfaz
    uint16_t type = 0;                  // terminales: 0x01xx es USB; lo demás, algo físico
    std::vector<uint8_t> sources;
    bool usb() const { return type >> 8 == 0x01; }
    // Una salida que lleva números a otro aparato (S/PDIF, ADAT, AES…), no a unos audífonos ni a un parlante.
    bool digital() const { return type == 0x0602 || (type >= 0x0605 && type <= 0x060A); }
};

// Feature Unit: controles por canal (índice 0 = maestro). Solo interesa Volumen (D-26).
struct FeatureUnit {
    uint8_t control = 0xFF, id = 0;
    std::vector<uint32_t> controls;
    // UAC2: 2 bits por control, volumen en los bits 3..2 (0b11 = programable). UAC1: bit 1.
    bool hasVolume(size_t ch, bool uac2) const {
        if (ch >= controls.size()) return false;
        return uac2 ? ((controls[ch] >> 2) & 3) == 3 : (controls[ch] & 2) != 0;
    }
    // Se puede cambiar el volumen de los `channels` canales que suenan: con el maestro, o con el de cada uno. Con menos bajaría un solo lado.
    bool coversVolume(size_t channels, bool uac2) const {
        if (hasVolume(0, uac2)) return true;
        for (size_t c = 1; c <= channels; ++c) if (!hasVolume(c, uac2)) return false;
        return channels > 0;
    }
};

struct Device {
    uint16_t vendorId = 0, productId = 0, bcdUsb = 0;
    uint8_t controlInterface = 0xFF;
    bool uac2 = false;
    std::vector<AltSetting> alts;
    std::vector<ClockEntity> clocks;
    std::vector<Terminal> inputTerminals;
    std::vector<FeatureUnit> featureUnits;
    std::vector<Entity> entities;
};

Device parseDescriptors(const uint8_t* d, size_t n);

// Una salida a la que llega la música, y las Feature Units que la gobiernan: con volumen para todos los canales, y ningún camino que
// las rodee. Primero las que llegan a más salidas. Basta una por salida, pero hacen falta todas las salidas analógicas.
struct OutputVolume { bool analog = true; std::vector<FeatureUnit> units; };
// El volumen de lo que se reproduce con ese alt setting, salida por salida; las digitales sin volumen no cuentan. Vacío: alguna
// salida analógica se quedaría sin bajar, o el descriptor no deja saberlo.
std::vector<OutputVolume> playbackVolumes(const Device& d, const AltSetting& a);
// Si lo que se reproduce con ese alt setting pasa por esa pieza hasta una salida física.
bool onPlaybackPath(const Device& d, const AltSetting& a, uint8_t control, uint8_t id);

}  // namespace nimbeat::usb
