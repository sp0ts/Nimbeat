#include "output/UsbAudioOutput.h"

#include <linux/usbdevice_fs.h>
#include <linux/usb/ch9.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <unistd.h>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <algorithm>
#include <cstring>

#include "core/Json.h"
#include "core/Log.h"
#include "engine/Engine.h"

#ifndef USBDEVFS_GET_SPEED
#define USBDEVFS_GET_SPEED _IO('U', 31)
#endif

namespace nimbeat {

namespace {
constexpr uint8_t kReqTypeClassIfOut = 0x21, kReqTypeClassIfIn = 0xA1, kReqTypeClassEpOut = 0x22, kReqTypeClassEpIn = 0xA2;
constexpr uint8_t kSetCur = 0x01, kGetCur = 0x81, kUac2Cur = 0x01, kUac2Range = 0x02;
constexpr int kUrbCount = 8;
constexpr double kUrbSeconds = 0.002;   // ~2 ms por URB → ~16 ms en vuelo

const char* speedName(int s) {
    switch (s) { case USB_SPEED_LOW: return "low"; case USB_SPEED_FULL: return "full (USB 1.1)";
        case USB_SPEED_HIGH: return "high (USB 2.0)"; case USB_SPEED_SUPER: return "super (USB 3)"; default: return "desconocida"; }
}
}  // namespace

UsbAudioOutput::UsbAudioOutput(int fd, const uint8_t* d, size_t n) : fd_(fd) {
    dev_ = usb::parseDescriptors(d, n);
    speed_ = ioctl(fd_, USBDEVFS_GET_SPEED);
    if (speed_ < 0) speed_ = dev_.bcdUsb >= 0x0200 ? USB_SPEED_HIGH : USB_SPEED_FULL;
    queryRates();
    probeVolume();
}

// ---------------------------------------------------------------- volumen del DAC (Feature Unit)

namespace {
constexpr uint8_t kVolumeControl = 0x02;
constexpr uint8_t kUac1GetMin = 0x82, kUac1GetMax = 0x83, kUac1GetRes = 0x84;
int16_t s16(const uint8_t* p) { return (int16_t)(p[0] | (p[1] << 8)); }
}

bool UsbAudioOutput::volumeRange(uint8_t unit, uint8_t ch, int16_t& mn, int16_t& mx, int16_t& res) {
    const uint16_t value = (uint16_t)((kVolumeControl << 8) | ch);
    const uint16_t index = (uint16_t)((unit << 8) | dev_.controlInterface);
    if (dev_.uac2) {
        uint8_t b[2 + 6 * 8] = {};
        const int n = control(kReqTypeClassIfIn, kUac2Range, value, index, b, sizeof b);
        const int ranges = n >= 2 ? std::min<int>(s16(b), (n - 2) / 6) : 0;
        if (ranges < 1) return false;
        mn = s16(b + 2);
        mx = s16(b + 2 + 6 * (ranges - 1) + 2);
        res = s16(b + 2 + 4);
        return true;
    }
    uint8_t a[2] = {}, c[2] = {}, r[2] = {};
    if (control(kReqTypeClassIfIn, kUac1GetMin, value, index, a, 2) != 2) return false;
    if (control(kReqTypeClassIfIn, kUac1GetMax, value, index, c, 2) != 2) return false;
    if (control(kReqTypeClassIfIn, kUac1GetRes, value, index, r, 2) != 2) r[0] = 1, r[1] = 0;
    mn = s16(a); mx = s16(c); res = s16(r);
    return true;
}

void UsbAudioOutput::probeVolume() {
    vol_ = {};
    if (dev_.controlInterface == 0xFF) return;
    for (const auto& fu : dev_.featureUnits) {
        std::vector<uint8_t> chans;
        if (fu.hasVolume(0, dev_.uac2)) chans.push_back(0);
        else for (size_t c = 1; c < fu.controls.size(); ++c) if (fu.hasVolume(c, dev_.uac2)) chans.push_back((uint8_t)c);
        if (chans.empty()) continue;
        int16_t mn, mx, res;
        if (!volumeRange(fu.id, chans[0], mn, mx, res) || mx <= mn) continue;
        vol_.available = true;
        vol_.unit = fu.id;
        vol_.channels = chans;
        vol_.minDb = mn / 256.0;
        vol_.maxDb = mx / 256.0;
        vol_.resDb = std::max(1, (int)res) / 256.0;
        uint8_t cur[2] = {};
        const uint16_t value = (uint16_t)((kVolumeControl << 8) | chans[0]);
        const uint16_t index = (uint16_t)((fu.id << 8) | dev_.controlInterface);
        if (control(kReqTypeClassIfIn, dev_.uac2 ? kUac2Cur : kGetCur, value, index, cur, 2) == 2) vol_.currentDb = s16(cur) / 256.0;
        return;
    }
}

bool UsbAudioOutput::setVolumeDb(double db) {
    if (!vol_.available) return false;
    db = std::clamp(db, vol_.minDb, std::min(vol_.maxDb, 0.0));   // nunca por encima de 0 dB
    const int16_t v = (int16_t)std::lround(db * 256.0);
    uint8_t b[2] = {(uint8_t)v, (uint8_t)(v >> 8)};
    bool ok = true;
    for (uint8_t ch : vol_.channels) {
        const uint16_t value = (uint16_t)((kVolumeControl << 8) | ch);
        const uint16_t index = (uint16_t)((vol_.unit << 8) | dev_.controlInterface);
        ok = control(kReqTypeClassIfOut, dev_.uac2 ? kUac2Cur : kSetCur, value, index, b, 2) >= 0 && ok;
    }
    if (ok) vol_.currentDb = db;
    return ok;
}

std::string UsbAudioOutput::volumeJson() const {
    Json j;
    j.begin().boolean("available", vol_.available);
    if (vol_.available)
        j.num("unit", vol_.unit).num("channels", (int)vol_.channels.size()).boolean("master", vol_.channels[0] == 0)
            .num("minDb", vol_.minDb).num("maxDb", vol_.maxDb).num("resDb", vol_.resDb).num("currentDb", vol_.currentDb);
    j.end();
    return j.text();
}

UsbAudioOutput::~UsbAudioOutput() { stop(); }

int UsbAudioOutput::control(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) {
    usbdevfs_ctrltransfer c{};
    c.bRequestType = type; c.bRequest = req; c.wValue = value; c.wIndex = index; c.wLength = len;
    c.timeout = 1000; c.data = data;
    return ioctl(fd_, USBDEVFS_CONTROL, &c);
}

bool UsbAudioOutput::setInterface(uint8_t iface, uint8_t alt) {
    usbdevfs_setinterface s{iface, alt};
    return ioctl(fd_, USBDEVFS_SETINTERFACE, &s) == 0;
}

// Recorre selector y multiplicador hasta llegar a la fuente de reloj (UAC2).
int UsbAudioOutput::resolveClock(uint8_t id, int depth) {
    if (depth > 8) return -1;
    for (auto& c : dev_.clocks) {
        if (c.id != id) continue;
        if (c.type == 0x0A) return c.id;
        if (c.type == 0x0C && !c.sources.empty()) return resolveClock(c.sources[0], depth + 1);
        if (c.type == 0x0B && !c.sources.empty()) {
            uint8_t pin = 1;
            if (control(kReqTypeClassIfIn, kUac2Cur, 0x0100, (uint16_t)((c.id << 8) | dev_.controlInterface), &pin, 1) != 1 ||
                pin == 0 || pin > c.sources.size())
                pin = 1;
            return resolveClock(c.sources[pin - 1], depth + 1);
        }
    }
    return -1;
}

void UsbAudioOutput::queryRates() {
    if (!dev_.uac2 || dev_.alts.empty()) return;
    // El reloj de la reproducción: el de la terminal a la que apunta un alt con endpoint de salida. El primer alt
    // puede ser el del micrófono (DAC con entrada, como el HiMAX), que suele tener su propio reloj.
    uint8_t link = 0;
    for (auto& a : dev_.alts)
        if (a.hasData) { link = a.terminalLink; break; }
    for (auto& t : dev_.inputTerminals)
        if (t.id == link) clockId_ = resolveClock(t.clockSource);
    if (clockId_ < 0 && !dev_.clocks.empty()) clockId_ = resolveClock(dev_.clocks.front().id);
    if (clockId_ < 0) return;
    const uint16_t index = (uint16_t)((clockId_ << 8) | dev_.controlInterface);
    uint8_t head[2] = {};
    if (control(kReqTypeClassIfIn, kUac2Range, 0x0100, index, head, 2) < 2) return;
    const uint16_t count = (uint16_t)(head[0] | (head[1] << 8));
    if (count == 0 || count > 64) return;
    std::vector<uint8_t> buf(2 + 12 * count);
    int got = control(kReqTypeClassIfIn, kUac2Range, 0x0100, index, buf.data(), (uint16_t)buf.size());
    for (int k = 0; k < count && 2 + 12 * k + 12 <= got; ++k) {
        const uint8_t* p = &buf[2 + 12 * k];
        auto rd = [](const uint8_t* q) { return (uint32_t)(q[0] | (q[1] << 8) | (q[2] << 16) | ((uint32_t)q[3] << 24)); };
        clockRanges_.push_back({rd(p), rd(p + 4)});
        clockRes_.push_back(rd(p + 8));
    }
}

std::vector<uint32_t> UsbAudioOutput::ratesFor(const usb::AltSetting& a) const {
    static const uint32_t common[] = {44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000,
                                      1411200, 1536000};
    std::vector<uint32_t> out;
    for (uint32_t r : common)
        if (rateSupported(a, r)) out.push_back(r);
    return out;
}

bool UsbAudioOutput::rateSupported(const usb::AltSetting& a, uint32_t rate) const {
    if (a.uac2) {
        if (clockRanges_.empty()) return true;   // el DAC no respondió: se intenta igual
        for (size_t k = 0; k < clockRanges_.size(); ++k) {
            auto [mn, mx] = clockRanges_[k];
            uint32_t res = clockRes_[k];
            if (rate >= mn && rate <= mx && (res == 0 || (rate - mn) % res == 0)) return true;
        }
        return false;
    }
    if (a.ratesContinuous) return a.rates.size() == 2 && rate >= a.rates[0] && rate <= a.rates[1];
    for (uint32_t r : a.rates) if (r == rate) return true;
    return false;
}

std::string UsbAudioOutput::reportJson() {
    Json j;
    char id[16];
    snprintf(id, sizeof id, "%04x:%04x", dev_.vendorId, dev_.productId);
    j.begin().str("id", id).str("usbAudioClass", dev_.uac2 ? "UAC2" : "UAC1").str("speed", speedName(speed_))
        .num("controlInterface", dev_.controlInterface).num("clockSource", clockId_)
        .num("featureUnits", (int)dev_.featureUnits.size()).raw("volume", volumeJson());
    j.beginArray("clocks");
    for (auto& c : dev_.clocks) {
        j.beginItem().num("id", c.id).str("type", c.type == 0x0A ? "fuente" : c.type == 0x0B ? "selector" : "multiplicador");
        j.beginArray("sources");
        for (uint8_t x : c.sources) j.itemNum(x);
        j.endArray().end();
    }
    j.endArray();
    j.beginArray("inputTerminals");
    for (auto& t : dev_.inputTerminals) {
        char ty[8];
        snprintf(ty, sizeof ty, "%04x", t.type);
        j.beginItem().num("id", t.id).str("type", ty).num("clock", t.clockSource).end();
    }
    j.endArray();
    j.beginArray("clockRanges");
    for (size_t k = 0; k < clockRanges_.size(); ++k)
        j.beginItem().num("min", clockRanges_[k].first).num("max", clockRanges_[k].second).num("res", clockRes_[k]).end();
    j.endArray();
    j.beginArray("alts");
    for (auto& a : dev_.alts) {
        j.beginItem().num("interface", a.interface).num("alt", a.alt).num("terminal", a.terminalLink).num("channels", a.channels)
            .num("subslot", a.subslot).num("bits", a.bitResolution).boolean("pcm", a.isPcm()).boolean("rawDsd", a.isRawDsd())
            .num("formats", (unsigned long long)a.formats);
        if (a.hasData)
            j.num("dataEp", a.data.address).num("maxPacket", a.data.maxBytes()).num("interval", a.data.interval)
                .str("sync", a.data.syncType() == 1 ? "asíncrono" : a.data.syncType() == 2 ? "adaptativo" : a.data.syncType() == 3 ? "síncrono" : "ninguno");
        if (a.hasFeedback) j.num("feedbackEp", a.feedback.address).num("feedbackInterval", a.feedback.interval);
        j.beginArray("rates");
        for (uint32_t r : ratesFor(a)) j.itemNum(r);
        j.endArray().end();
    }
    j.endArray().end();
    return j.text();
}

const usb::AltSetting* UsbAudioOutput::chooseAlt(const WireFormat& w, int altOverride, std::string& error) const {
    const usb::AltSetting* best = nullptr;
    for (auto& a : dev_.alts) {
        if (!a.hasData) continue;
        if (altOverride >= 0) { if (a.alt == altOverride) return &a; continue; }
        if (a.channels != w.channels) continue;
        if (w.nativeDsd) {
            if (!a.isRawDsd() || a.subslot != 4) continue;
        } else {
            if (!a.isPcm() || a.bitResolution < w.validBits) continue;
        }
        if (!rateSupported(a, w.sampleRate)) continue;
        // Preferir la resolución justa (16 bit en 16 bit) y el contenedor más chico.
        if (!best || a.bitResolution < best->bitResolution ||
            (a.bitResolution == best->bitResolution && a.subslot < best->subslot))
            best = &a;
    }
    if (best) return best;
    if (altOverride >= 0) error = "No existe el alt setting " + std::to_string(altOverride);
    else if (w.nativeDsd) error = "El DAC no anuncia DSD nativo estándar (formato RAW_DATA). Prueba DoP o fuerza un alt setting.";
    else error = "El DAC no anuncia " + std::to_string(w.channels) + " canales a " + std::to_string(w.sampleRate) +
                 " Hz con " + std::to_string(w.validBits) + " bits";
    return nullptr;
}

bool UsbAudioOutput::setRate(const usb::AltSetting& a, uint32_t rate, std::string& error) {
    uint8_t v[4] = {(uint8_t)rate, (uint8_t)(rate >> 8), (uint8_t)(rate >> 16), (uint8_t)(rate >> 24)};
    int r;
    if (a.uac2) {
        if (clockId_ < 0) { error = "No se encontró la fuente de reloj del DAC"; return false; }
        r = control(kReqTypeClassIfOut, kUac2Cur, 0x0100, (uint16_t)((clockId_ << 8) | dev_.controlInterface), v, 4);
    } else {
        r = control(kReqTypeClassEpOut, kSetCur, 0x0100, a.data.address, v, 3);
    }
    if (r < 0) { error = std::string("El DAC rechazó la frecuencia: ") + strerror(errno); return false; }
    confirmedRate_ = readRate(a);
    return true;
}

uint32_t UsbAudioOutput::readRate(const usb::AltSetting& a) {
    uint8_t v[4] = {};
    if (a.uac2) {
        if (control(kReqTypeClassIfIn, kUac2Cur, 0x0100, (uint16_t)((clockId_ << 8) | dev_.controlInterface), v, 4) == 4)
            return v[0] | (v[1] << 8) | (v[2] << 16) | ((uint32_t)v[3] << 24);
    } else if (control(kReqTypeClassEpIn, kGetCur, 0x0100, a.data.address, v, 3) == 3) {
        return v[0] | (v[1] << 8) | (v[2] << 16);
    }
    return 0;
}

bool UsbAudioOutput::start(Engine* engine, int altOverride, std::string& error) {
    stop();
    engine_ = engine;
    wire_ = engine->wire();
    alt_ = chooseAlt(wire_, altOverride, error);
    if (!alt_) return false;
    if (alt_->channels != wire_.channels) { error = "El alt setting elegido tiene otro número de canales"; return false; }
    if (alt_->subslot < 2 || alt_->subslot > 4) { error = "Tamaño de muestra USB no admitido"; return false; }
    engine->setOutputBits(std::min<uint32_t>(alt_->bitResolution ? alt_->bitResolution : alt_->subslot * 8, 24));

    // Orden: interfaz en reposo → frecuencia → alt setting → (UAC1) frecuencia en el endpoint.
    setInterface(alt_->interface, 0);
    if (alt_->uac2 && !setRate(*alt_, wire_.sampleRate, error)) return false;
    if (!setInterface(alt_->interface, alt_->alt)) { error = std::string("No se pudo activar el alt setting: ") + strerror(errno); return false; }
    if (!alt_->uac2 && !setRate(*alt_, wire_.sampleRate, error)) return false;
    rateSetAgain_ = false;
    rateBeforeAlt_ = confirmedRate_;
    if (alt_->uac2) {
        // Algunos DAC vuelven a su frecuencia anterior al activar el alt setting: se comprueba y se fija otra vez.
        const uint32_t now = readRate(*alt_);
        if (now != 0 && now != wire_.sampleRate) {
            rateSetAgain_ = true;
            LOGI("USB: el DAC pasó a %u Hz al activar el alt %d; se vuelve a pedir %u Hz", now, alt_->alt, wire_.sampleRate);
            if (!setRate(*alt_, wire_.sampleRate, error)) return false;
        } else if (now != 0) {
            confirmedRate_ = now;
        }
    }
    std::this_thread::sleep_for(std::chrono::milliseconds(50));

    const bool high = speed_ >= USB_SPEED_HIGH;
    const uint32_t unitsPerSecond = high ? 8000 : 1000;
    const uint32_t interval = high ? (1u << std::min<uint32_t>(std::max<uint32_t>(alt_->data.interval, 1) - 1, 3)) : 1;
    fbIntervalUnits_ = interval;
    packetsPerSecond_ = unitsPerSecond / interval;
    bytesPerFrame_ = alt_->subslot * wire_.channels;
    nominalQ16_ = ((uint64_t)wire_.sampleRate << 16) / packetsPerSecond_;
    currentQ16_ = nominalQ16_;
    accQ16_ = 0;
    accExact_ = 0;
    maxFramesPerPacket_ = std::min<uint32_t>((uint32_t)(nominalQ16_ >> 16) + 2, alt_->data.maxBytes() / bytesPerFrame_);
    if (maxFramesPerPacket_ <= (nominalQ16_ >> 16)) {
        error = "El paquete USB máximo del DAC es demasiado chico para esta frecuencia";
        return false;
    }
    packetsPerUrb_ = std::max<uint32_t>(1, (uint32_t)std::lround(packetsPerSecond_ * kUrbSeconds));
    frameScratch_.resize(maxFramesPerPacket_ * wire_.channels);

    urbs_.assign(kUrbCount, {});
    for (auto& u : urbs_) {
        size_t sz = sizeof(usbdevfs_urb) + packetsPerUrb_ * sizeof(usbdevfs_iso_packet_desc);
        u.urb = static_cast<usbdevfs_urb*>(calloc(1, sz));
        u.buffer.resize(packetsPerUrb_ * maxFramesPerPacket_ * bytesPerFrame_);
    }
    if (alt_->hasFeedback && alt_->data.syncType() == 1) {
        fbUrb_ = {};
        fbUrb_.feedback = true;
        fbUrb_.urb = static_cast<usbdevfs_urb*>(calloc(1, sizeof(usbdevfs_urb) + sizeof(usbdevfs_iso_packet_desc)));
        fbUrb_.buffer.resize(std::max<uint32_t>(4, alt_->feedback.maxBytes()));
    }
    urbsDone_ = packetsSent_ = feedbackCount_ = feedbackRejected_ = urbErrors_ = 0;
    fbShift_ = 0;
    lastError_.clear();
    running_ = true;
    thread_ = std::thread(&UsbAudioOutput::streamLoop, this);
    LOGI("USB start: alt %d, %u Hz, %u bytes/frame, %u paquetes/s, %u paquetes/URB", alt_->alt, wire_.sampleRate,
         bytesPerFrame_, packetsPerSecond_, packetsPerUrb_);
    return true;
}

void UsbAudioOutput::fillUrb(Urb& u) {
    auto* urb = u.urb;
    memset(urb, 0, sizeof(usbdevfs_urb) + packetsPerUrb_ * sizeof(usbdevfs_iso_packet_desc));
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = alt_->data.address;
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->number_of_packets = (int)packetsPerUrb_;
    urb->usercontext = &u;
    uint8_t* out = u.buffer.data();
    const uint32_t ch = wire_.channels, ss = alt_->subslot, shift = 8 * (4 - ss);
    const uint64_t perPacket = currentQ16_.load();
    // Sin feedback (adaptativo, síncrono o antes del primer valor): frecuencia exacta, como Linux. 44,1 kHz a
    // 8000 paquetes/s = 5 y 6 frames alternados, 44100 por segundo justos (en Q16.16 faltaban 0,02 por segundo).
    const bool exact = feedbackCount_.load() == 0;
    const uint32_t rate = wire_.sampleRate, pps = packetsPerSecond_;
    size_t total = 0;
    for (uint32_t k = 0; k < packetsPerUrb_; ++k) {
        uint32_t frames;
        if (exact) {
            accExact_ += rate;
            frames = std::min<uint32_t>((uint32_t)(accExact_ / pps), maxFramesPerPacket_);
            accExact_ -= (uint64_t)frames * pps;
        } else {
            accQ16_ += perPacket;
            frames = std::min<uint32_t>((uint32_t)(accQ16_ >> 16), maxFramesPerPacket_);
            accQ16_ -= (uint64_t)frames << 16;
        }
        engine_->pull(frameScratch_.data(), frames);
        for (uint32_t i = 0; i < frames * ch; ++i) {
            uint32_t v = (uint32_t)frameScratch_[i] >> shift;   // los `ss` bytes altos, en little-endian
            for (uint32_t b = 0; b < ss; ++b) *out++ = (uint8_t)(v >> (8 * b));
        }
        urb->iso_frame_desc[k].length = frames * bytesPerFrame_;
        total += frames * bytesPerFrame_;
    }
    urb->buffer = u.buffer.data();
    urb->buffer_length = (int)total;
}

void UsbAudioOutput::handleFeedback(const Urb& u) {
    const auto& d = u.urb->iso_frame_desc[0];
    if (u.urb->status != 0 || d.actual_length < 3) { feedbackRejected_++; return; }
    const uint8_t* b = u.buffer.data();
    uint32_t raw = b[0] | (b[1] << 8) | (b[2] << 16) | (d.actual_length >= 4 ? ((uint32_t)b[3] << 24) : 0);
    lastRawFeedback_ = raw;
    // Formato estándar: alta velocidad Q16.16 por microframe; velocidad completa Q10.14 por frame.
    uint64_t perUnit = speed_ >= USB_SPEED_HIGH ? raw : (uint64_t)raw << 2;
    const uint64_t nominalUnit = nominalQ16_ / fbIntervalUnits_;
    // Algunos DAC usan otro formato: se busca el desplazamiento que deja el valor cerca del nominal (como Linux).
    int bestShift = 0;
    double bestErr = 1e9;
    for (int s = -4; s <= 4; ++s) {
        uint64_t v = s >= 0 ? perUnit << s : perUnit >> -s;
        double err = std::fabs((double)v / (double)nominalUnit - 1.0);
        if (err < bestErr) { bestErr = err; bestShift = s; }
    }
    if (bestErr > 0.125) { feedbackRejected_++; return; }
    fbShift_ = bestShift;
    uint64_t v = bestShift >= 0 ? perUnit << bestShift : perUnit >> -bestShift;
    currentQ16_ = v * fbIntervalUnits_;
    feedbackCount_++;
}

bool UsbAudioOutput::submit(Urb& u) {
    if (u.feedback) {
        memset(u.urb, 0, sizeof(usbdevfs_urb) + sizeof(usbdevfs_iso_packet_desc));
        u.urb->type = USBDEVFS_URB_TYPE_ISO;
        u.urb->endpoint = alt_->feedback.address;
        u.urb->flags = USBDEVFS_URB_ISO_ASAP;
        u.urb->number_of_packets = 1;
        u.urb->iso_frame_desc[0].length = (unsigned)u.buffer.size();
        u.urb->buffer = u.buffer.data();
        u.urb->buffer_length = (int)u.buffer.size();
        u.urb->usercontext = &u;
    } else {
        fillUrb(u);
    }
    if (ioctl(fd_, USBDEVFS_SUBMITURB, u.urb) < 0) {
        lastError_ = std::string("SUBMITURB: ") + strerror(errno);
        return false;
    }
    return true;
}

void UsbAudioOutput::streamLoop() {
    setpriority(PRIO_PROCESS, 0, -19);   // prioridad de audio urgente; si Android la niega, se sigue igual
    int inflight = 0, inflightData = 0;
    bool ok = true;
    for (auto& u : urbs_) { if (!submit(u)) { ok = false; break; } inflight++; inflightData++; }
    bool fbActive = fbUrb_.urb && ok && submit(fbUrb_);
    if (fbActive) inflight++;
    bool draining = false;   // el motor terminó: se deja sonar lo que ya está enviado y se cierra
    while (ok && running_) {
        usbdevfs_urb* done = nullptr;
        if (ioctl(fd_, USBDEVFS_REAPURB, &done) < 0) {
            if (errno == EINTR) continue;
            lastError_ = std::string("REAPURB: ") + strerror(errno);
            break;
        }
        inflight--;
        auto* u = static_cast<Urb*>(done->usercontext);
        if (u->feedback) {
            handleFeedback(*u);
            if (draining) continue;
        } else {
            inflightData--;
            urbsDone_++;
            packetsSent_ += packetsPerUrb_;
            if (done->status != 0) urbErrors_++;
            if (!draining && engine_->finished()) draining = true;
            if (draining) {
                if (inflightData == 0) { running_ = false; break; }
                continue;
            }
        }
        if (!running_) break;
        if (!submit(*u)) break;
        inflight++;
        if (!u->feedback) inflightData++;
    }
    // Cancelar lo pendiente y recoger todo antes de liberar memoria.
    for (auto& u : urbs_) ioctl(fd_, USBDEVFS_DISCARDURB, u.urb);
    if (fbUrb_.urb) ioctl(fd_, USBDEVFS_DISCARDURB, fbUrb_.urb);
    auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(500);
    while (inflight > 0 && std::chrono::steady_clock::now() < deadline) {
        usbdevfs_urb* done = nullptr;
        if (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &done) == 0 && done) inflight--;
        else std::this_thread::sleep_for(std::chrono::milliseconds(2));
    }
    running_ = false;
}

void UsbAudioOutput::stop() {
    running_ = false;
    if (thread_.joinable()) thread_.join();
    if (alt_) setInterface(alt_->interface, 0);
    for (auto& u : urbs_) free(u.urb);
    urbs_.clear();
    free(fbUrb_.urb);
    fbUrb_ = {};
}

std::string UsbAudioOutput::statsJson() const {
    Json j;
    j.begin().boolean("running", running_.load());
    if (alt_) {
        const double fpp = feedbackCount_.load() == 0 ? (double)wire_.sampleRate / std::max(1u, packetsPerSecond_)
                                                      : (double)currentQ16_.load() / 65536.0;
        j.num("alt", alt_->alt).num("wireRate", wire_.sampleRate).num("confirmedRate", confirmedRate_)
            .num("rateBeforeAlt", rateBeforeAlt_).boolean("rateSetAgain", rateSetAgain_)
            .num("subslot", alt_->subslot).num("bits", alt_->bitResolution)
            .str("mode", wire_.nativeDsd ? "DSD nativo" : wire_.dop ? "DoP" : "PCM")
            .num("packetsPerSecond", packetsPerSecond_).num("framesPerPacket", fpp)
            .num("measuredRate", fpp * packetsPerSecond_)
            .boolean("asyncFeedback", fbUrb_.urb != nullptr).num("feedbackPackets", (unsigned long long)feedbackCount_.load())
            .num("feedbackRejected", (unsigned long long)feedbackRejected_.load()).num("feedbackShift", fbShift_.load())
            .num("urbs", (unsigned long long)urbsDone_.load()).num("urbErrors", (unsigned long long)urbErrors_.load());
    }
    if (!lastError_.empty()) j.str("error", lastError_);
    j.end();
    return j.text();
}

}  // namespace nimbeat
