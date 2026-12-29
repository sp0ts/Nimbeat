#include "output/UsbAudioOutput.h"

#include <linux/usbdevice_fs.h>
#include <linux/usb/ch9.h>
#include <poll.h>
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

#if defined(__SANITIZE_ADDRESS__)
#define NIMBEAT_ASAN 1
#elif defined(__has_feature)
#if __has_feature(address_sanitizer)
#define NIMBEAT_ASAN 1
#endif
#endif
#ifdef NIMBEAT_ASAN
#include <sanitizer/lsan_interface.h>
#endif

#ifndef USBDEVFS_GET_SPEED
#define USBDEVFS_GET_SPEED _IO('U', 31)
#endif

namespace nimbeat {

namespace {
constexpr uint8_t kReqTypeClassIfOut = 0x21, kReqTypeClassIfIn = 0xA1, kReqTypeClassEpOut = 0x22, kReqTypeClassEpIn = 0xA2;
constexpr uint8_t kSetCur = 0x01, kGetCur = 0x81, kUac2Cur = 0x01, kUac2Range = 0x02;
constexpr int kUrbCount = 8;
constexpr double kUrbSeconds = 0.002;   // ~2 ms por URB → ~16 ms en vuelo
constexpr int kWaitMs = 20;             // lo más que espera cada vuelta: así quien detiene no depende de que el DAC conteste
constexpr int kMuteMs = 40, kDeadMs = 2000;   // sin que vuelva ninguna transferencia: el DAC no responde, se da por perdido
constexpr int kRetryMs = 5, kRetries = 200;   // un envío que el kernel no acepta: cada cuánto se repite, y cuántas veces (1 s como mínimo)
constexpr int kFeedbackRetry = 100;     // lo mismo con el feedback, que no hace falta para sonar: vueltas hasta repetirlo, sin límite
constexpr int kCancelMs = 200;          // lo que se espera a que el kernel devuelva lo cancelado

const char* speedName(int s) {
    switch (s) { case USB_SPEED_LOW: return "low"; case USB_SPEED_FULL: return "full (USB 1.1)";
        case USB_SPEED_HIGH: return "high (USB 2.0)"; case USB_SPEED_SUPER: return "super (USB 3)"; default: return "desconocida"; }
}
}  // namespace

UsbAudioOutput::UsbAudioOutput(int fd, const uint8_t* d, size_t n, ControlFn fake) : fd_(fd), fake_(std::move(fake)) {
    dev_ = usb::parseDescriptors(d, n);
    speed_ = fake_ ? -1 : ioctl(fd_, USBDEVFS_GET_SPEED);
    if (speed_ < 0) speed_ = dev_.bcdUsb >= 0x0200 ? USB_SPEED_HIGH : USB_SPEED_FULL;
    buildClocks();
    for (const auto& a : dev_.alts) if (a.hasData) { probeVolume(a); break; }
}

// ---------------------------------------------------------------- volumen del DAC (Feature Unit, D-26 y D-294)

namespace {
constexpr uint8_t kVolumeControl = 0x02;
constexpr uint8_t kUac1GetMin = 0x82, kUac1GetMax = 0x83, kUac1GetRes = 0x84;
constexpr int kDb = 256;
constexpr int kReadMs = 30, kCheckMs = 2000;   // cada cuánto se le pregunta en cuánto quedó, y hasta cuándo, con todas sus unidades
constexpr int kStill = 5, kSure = 20;   // cuántas veces seguidas sin moverse para creer que está quieto, y antes de decir que falló
constexpr int kJitter = kDb / 4;        // lo que puede oscilar su respuesta y seguir quieto
constexpr int kProof = 12 * kDb;        // coincidencias así de separadas (o a 16 pasos) prueban que contesta en la escala en que se le pide
constexpr int kCoarse = 12 * kDb;       // ningún DAC redondea a pasos así de gruesos: más abajo no se busca
constexpr double kSameScale = 0.85;     // lo que tiene que moverse su respuesta por cada dB pedido para que sea la misma escala
constexpr int kLooseStep = 3 * kDb;     // lo que se perdona a uno que declara el paso mínimo (1/256 dB): ninguno lo cumple, y así no dice el suyo
int16_t s16(const uint8_t* p) { return (int16_t)(p[0] | (p[1] << 8)); }
int terminalOf(const usb::AltSetting& a) { return a.control << 8 | a.terminalLink; }
}

int UsbAudioOutput::volumeControl(uint8_t type, uint8_t req, const VolumeControl& v, uint8_t ch, void* data, uint16_t len) {
    return control(type, req, (uint16_t)((kVolumeControl << 8) | ch), (uint16_t)((v.unit << 8) | v.control), data, len);
}

std::vector<UsbAudioOutput::VolumeControl::Range> UsbAudioOutput::volumeRanges(const VolumeControl& v) {
    std::vector<VolumeControl::Range> out;
    const uint8_t ch = v.channels[0];
    if (dev_.uac2) {
        uint8_t b[2 + 6 * 8] = {};
        const int n = volumeControl(kReqTypeClassIfIn, kUac2Range, v, ch, b, sizeof b);
        const int ranges = n >= 2 ? std::min<int>(s16(b), (n - 2) / 6) : 0;
        for (int i = 0; i < ranges; ++i) out.push_back({s16(b + 2 + 6 * i), s16(b + 4 + 6 * i), std::max<int>(1, s16(b + 6 + 6 * i))});
        return out;
    }
    uint8_t lo[2] = {}, hi[2] = {}, res[2] = {};
    if (volumeControl(kReqTypeClassIfIn, kUac1GetMin, v, ch, lo, 2) != 2) return out;
    if (volumeControl(kReqTypeClassIfIn, kUac1GetMax, v, ch, hi, 2) != 2) return out;
    if (volumeControl(kReqTypeClassIfIn, kUac1GetRes, v, ch, res, 2) != 2) res[0] = 1, res[1] = 0;
    out.push_back({s16(lo), s16(hi), std::max<int>(1, s16(res))});
    return out;
}

// Busca el volumen de la reproducción: el de las Feature Units por las que pasa ese alt setting. La del micrófono no sirve. Un DAC
// con dos salidas puede tener una para cada una: cada orden va a todas, o una sonaría a tope (D-294).
void UsbAudioOutput::probeVolume(const usb::AltSetting& a) {
    vols_.clear();
    volFor_ = terminalOf(a);
    std::vector<VolumeControl> found;
    for (const auto& output : usb::playbackVolumes(dev_, a)) {
        const auto ready = [&](const usb::FeatureUnit& fu) {
            return std::any_of(found.begin(), found.end(), [&](const VolumeControl& v) { return v.control == fu.control && v.unit == fu.id; });
        };
        if (std::any_of(output.units.begin(), output.units.end(), ready)) continue;
        const bool any = std::any_of(output.units.begin(), output.units.end(), [&](const usb::FeatureUnit& fu) {
            VolumeControl v;
            if (!openVolume(fu, v)) return false;
            found.push_back(std::move(v));
            return true;
        });
        if (!any && output.analog) return;
    }
    vols_ = std::move(found);
}

// false: esa Feature Unit no dice un rango que sirva.
bool UsbAudioOutput::openVolume(const usb::FeatureUnit& fu, VolumeControl& v) {
    v.control = fu.control;
    v.unit = fu.id;
    if (fu.hasVolume(0, dev_.uac2)) v.channels.push_back(0);
    else for (size_t c = 1; c < fu.controls.size(); ++c) if (fu.hasVolume(c, dev_.uac2)) v.channels.push_back((uint8_t)c);
    v.ranges = volumeRanges(v);
    if (v.ranges.empty() || v.ranges.back().max <= v.ranges.front().min) return false;
    uint8_t cur[2] = {};
    v.answers = volumeControl(kReqTypeClassIfIn, dev_.uac2 ? kUac2Cur : kGetCur, v, v.channels[0], cur, 2) == 2;
    if (v.answers) v.currentDb = s16(cur) / (double)kDb;
    v.each.assign(v.channels.size(), 0);
    readVolume(v);
    return true;
}

int UsbAudioOutput::VolumeControl::atMost(int want, int& step) const {
    int best = INT32_MIN, lowest = INT32_MAX;
    step = ranges[0].step;
    for (const Range& r : ranges) {
        lowest = std::min(lowest, r.min);
        if (r.min > want || r.max < r.min) continue;
        const int v = want >= r.max ? r.max : r.min + (want - r.min) / r.step * r.step;   // el máximo vale aunque no caiga en un paso
        if (v > best) { best = v; step = r.step; }
    }
    return best == INT32_MIN ? lowest : best;
}

// En cuánto quedó, según el DAC: el canal más fuerte, en 1/256 dB. kUnknown: no lo dice, o lo que dice no es un volumen suyo.
int UsbAudioOutput::readVolume(VolumeControl& v) {
    if (!v.answers || leaving()) return VolumeControl::kUnknown;   // quien espera para detener no espera a que se compruebe
    int loudest = INT32_MIN;
    for (size_t c = 0; c < v.channels.size(); ++c) {
        uint8_t b[2] = {};
        if (volumeControl(kReqTypeClassIfIn, dev_.uac2 ? kUac2Cur : kGetCur, v, v.channels[c], b, 2) != 2) return VolumeControl::kUnknown;
        const int now = s16(b);
        if (now != INT16_MIN && (now < v.ranges.front().min || now > v.ranges.back().max)) return VolumeControl::kUnknown;   // −32768: callado
        v.each[c] = now;
        loudest = std::max(loudest, now);
    }
    return v.seen = loudest;
}

bool UsbAudioOutput::orderVolume(VolumeControl& v, int ask) {
    uint8_t b[2] = {(uint8_t)ask, (uint8_t)(ask >> 8)};
    v.sent = ask;
    for (uint8_t ch : v.channels)
        if (volumeControl(kReqTypeClassIfOut, dev_.uac2 ? kUac2Cur : kSetCur, v, ch, b, 2) < 0) return false;
    return true;
}

// Cuentan las esperas y también el reloj: un DAC lento en contestar gasta el mismo tiempo.
int UsbAudioOutput::checkLeft() const {
    const auto spent = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - checkStart_).count();
    return checkMs_ - std::max((int)spent, checkWaits_ * kReadMs);
}

// Le pregunta hasta que baje a `enough`, deje de moverse o se acabe el tiempo: algunos llegan de a poco.
UsbAudioOutput::VolumeControl::Answer UsbAudioOutput::settledVolume(VolumeControl& v, int enough, int patience) {
    VolumeControl::Answer a;
    for (int i = 0, still = 0, last = 0, way = 0, turns = 0; !a.still && (i == 0 || checkLeft() >= kReadMs); ++i) {
        checkWaits_ += i > 0;
        if (i && !fake_) std::this_thread::sleep_for(std::chrono::milliseconds(kReadMs));
        const int now = readVolume(v);
        if (now == VolumeControl::kUnknown) return {};
        if (i == 0) for (int x : v.each) a.each.push_back({x, x});
        bool moved = i == 0;
        for (size_t c = 0; c < a.each.size(); ++c) {
            const int x = v.each[c], low = std::min(a.each[c].first, x), high = std::max(a.each[c].second, x);
            a.each[c] = high - low > kJitter ? std::pair{x, x} : std::pair{low, high};
            moved |= high - low > kJitter;
        }
        if (moved && i > 0 && now != last) {
            const int to = now > last ? 1 : -1;
            turns += way && to != way;
            way = to;
        }
        if (moved) last = now;
        still = moved ? 0 : still + 1;
        a.known = true;
        a.enough = now <= enough;
        a.still = a.enough || still >= patience;
        if (turns > 1) { a.erratic = true; break; }   // sube y baja sin que nadie se lo pida: no es un volumen que llega
    }
    return a;
}

bool UsbAudioOutput::setVolumeDb(double db) {
    bool ok = !vols_.empty();
    checkStart_ = std::chrono::steady_clock::now();
    checkWaits_ = checkMs_ = 0;
    for (VolumeControl& v : vols_) {
        // Quien espera para detener no espera a que el DAC conteste por cada unidad: con la primera basta.
        if (&v != &vols_.front() && leaving()) { v.confirmed = false; continue; }
        checkMs_ += kCheckMs / (int)vols_.size();   // a cada una le queda lo suyo y lo que no gastaron las anteriores
        ok &= setVolume(v, db);                     // aunque una falle, las demás bajan
    }
    return ok;
}

bool UsbAudioOutput::setVolume(VolumeControl& v, double db) {
    // Nunca por encima de 0 dB. En 1/256 dB hacia abajo; el margen es el error de la cuenta en dB de la barra.
    const int want = (int)std::clamp(std::floor(db * kDb + 0.02), -200.0 * kDb, (double)std::min(v.ranges.back().max, 0));
    int step = 1;
    const int grid = v.atMost(want, step), slack = step > 1 ? step : kLooseStep;
    // Al bajar, nunca más que lo que ya tenía mandado: a uno que redondea hacia arriba se le había tenido que pedir menos.
    const int ask = want <= v.wanted ? std::min(grid, v.held) : grid;
    // Más bajo que su mínimo, el que declara o el que se le vio, no se puede.
    const int limit = std::max({want, grid, v.bottomed ? v.lowest : INT32_MIN}), before = v.seen;
    v.confirmed = false;
    v.wanted = want;
    v.held = ask;
    if (!orderVolume(v, ask)) return false;
    int now = readVolume(v);
    if (v.tracks && now != VolumeControl::kUnknown && now > limit + slack) {
        const auto a = settledVolume(v, limit + slack, kStill);
        if (a.erratic) v.distrust();
        now = a.known ? v.seen : VolumeControl::kUnknown;
        if (a.known && a.still && !a.enough) return lowerVolume(v, a, want, limit, slack);
    }
    if (now != VolumeControl::kUnknown && before != VolumeControl::kUnknown) v.learn(before, now, slack);
    return v.accept(now, limit, slack);
}

// Lo que enseña una respuesta. Que coincida con lo mandado solo cuenta si cambió y si no es un extremo: en 0, en su máximo o en su
// mínimo también coincide el que contesta en otra escala y el que no sabe.
void UsbAudioOutput::VolumeControl::learn(int before, int now, int slack) {
    if (bottomed && now > sent + slack && now <= lowest + slack) return;
    if (std::abs(now - sent) > slack) {
        if (now != before) { matchLow = INT16_MAX; matchHigh = INT16_MIN; }
        else if (now < sent && matchHigh - matchLow <= slack) tracks = false;   // coincidió una vez, y al subir ni se movió
        return;
    }
    if (misleads || now == before || sent == 0 || now == 0 || now <= ranges.front().min || now >= ranges.back().max) return;
    tracks = true;
    matchLow = std::min(matchLow, sent);
    matchHigh = std::max(matchHigh, sent);
}

// Vale lo último que se le mandó. Está comprobado si el DAC dice que quedó ahí, y se sabe que su respuesta sigue al volumen.
bool UsbAudioOutput::VolumeControl::accept(int now, int limit, int slack) {
    const bool knows = tracks && now != kUnknown;
    if (now != kUnknown) held = sent;
    if (knows) {
        bottomed &= now >= lowest - slack;
        lowest = std::min(lowest, now);
    }
    confirmed = knows && now >= sent - slack && now <= limit + slack;
    currentDb = (knows ? now : sent) / (double)kDb;
    return true;
}

// Un DAC cuya respuesta sigue al volumen dice que quedó más fuerte que lo pedido, y está quieto. Se averigua por qué, porque decir
// que la orden falló pausa la música. Solo se le pide menos, y después otra vez lo pedido: nunca más, porque uno que aplica o
// contesta tarde también parece quieto, y subiría de verdad.
//  · redondea hacia arriba: con un poco menos queda donde debe;
//  · contesta en otra escala, o la orden anterior: se mueve, pero no a la par. Su volumen funciona, y no se le vuelve a creer;
//  · no se mueve, y nunca se le vio más abajo: vale como su mínimo. Uno que se quedó clavado ahí contesta igual, y no se nota;
//  · no se mueve, y ya había llegado más abajo: no hizo caso.
bool UsbAudioOutput::lowerVolume(VolumeControl& v, VolumeControl::Answer was, int want, int limit, int slack) {
    using Answer = VolumeControl::Answer;
    const int ask = v.sent, enough = limit + slack;
    const bool proven = v.matchHigh - v.matchLow >= std::max(16 * slack, kProof);
    const size_t worst = (size_t)(std::max_element(was.each.begin(), was.each.end()) - was.each.begin());   // el canal que quedó más fuerte
    const auto heard = [&](const Answer& a) { return a.each[worst].first; };
    // Hacia dónde se movió ese canal: −1, 0 o 1. Que la respuesta oscile en el mismo sitio no es moverse.
    const auto turn = [&](const Answer& a, const Answer& b) { return b.each[worst].second < a.each[worst].first ? -1 : b.each[worst].first > a.each[worst].second ? 1 : 0; };
    // Queda en lo pedido sin comprobar. Si hay que detener, ni se le pide.
    const auto asIs = [&] { return (v.sent == ask || leaving() || orderVolume(v, ask)) && v.accept(VolumeControl::kUnknown, limit, slack); };
    const auto distrust = [&] { v.distrust(); return asIs(); };
    bool moved = false, obeys = false;   // si alguna vez se movió, y si se movió la última
    int step = 1, drop = std::clamp((heard(was) - limit) / 2, kDb / 2, kCoarse / 2);
    for (int wasAt = ask; drop < kCoarse && checkLeft() > kSure * kReadMs; drop *= 2) {   // se guarda tiempo para la última espera
        const int next = v.atMost(want - drop, step), prior = v.sent;
        if (next >= prior) continue;
        if (!orderVolume(v, next)) return false;
        const Answer now = settledVolume(v, enough, kStill);
        if (now.erratic) return distrust();
        if (!now.known || !now.still) return asIs();
        if (now.enough) return v.seen == prior ? distrust() : v.accept(v.seen, limit, slack);
        const int went = turn(was, now), by = heard(was) - heard(now);
        obeys = went != 0;
        if (!obeys) continue;
        if (went > 0 || (!proven && by + step < kSameScale * (wasAt - next))) return distrust();
        moved = true;
        was = now;
        wasAt = next;
        drop = std::max(drop, (want - next + heard(now) - limit + 1) / 2);
    }
    if (moved && !proven) return distrust();
    if (!moved) {
        if (!orderVolume(v, ask)) return false;   // aunque ya fuera lo último: el que contesta la orden anterior, ahora contesta esta
        const Answer now = settledVolume(v, enough, kSure);   // quieto también vale si se acaba el tiempo sin que se mueva
        if (now.erratic) return distrust();
        if (!now.known) return asIs();
        obeys = turn(was, now) != 0;
        if (now.enough || (obeys && !now.still)) return v.accept(v.seen, limit, slack);   // llegó tarde, o está en camino
        was = now;
    }
    if (drop < kCoarse) return asIs();   // no alcanzó el tiempo para saberlo
    if (v.lowest >= heard(was) - slack) {
        v.lowest = std::min(v.lowest, v.seen);
        v.bottomed = true;
        return v.accept(v.seen, std::max(limit, v.lowest), slack);
    }
    if (!proven) return distrust();
    // Antes de decir que falló, bastante menos y con paciencia: uno que además de tardar redondea hacia arriba recién aquí se mueve.
    if (const int least = v.atMost(want - kCoarse, step); !moved && !obeys && least < ask && checkLeft() > 0) {
        if (!orderVolume(v, least)) return false;
        const Answer now = settledVolume(v, enough, kSure);
        obeys = now.erratic || !now.known || turn(was, now) != 0;
    }
    if (!asIs()) return false;
    if (obeys) return true;
    LOGE("USB: el DAC quedó en %.1f dB y se le pidieron %.1f", v.seen / (double)kDb, want / (double)kDb);
    v.currentDb = v.seen / (double)kDb;
    return false;
}

std::string UsbAudioOutput::volumeJson() const {
    Json j;
    j.begin().boolean("available", hasVolume());
    if (hasVolume()) {
        // Con varias unidades, el rango en que mandan todas y el volumen de la que quedó más fuerte.
        const VolumeControl& first = vols_.front();
        int min = INT32_MIN, max = INT32_MAX;
        double current = -1000;
        bool confirmed = true;
        for (const VolumeControl& v : vols_) {
            min = std::max(min, v.ranges.front().min);
            max = std::min(max, v.ranges.back().max);
            current = std::max(current, v.currentDb);
            confirmed &= v.confirmed;
        }
        j.num("unit", first.unit).num("channels", (int)first.channels.size()).boolean("master", first.channels[0] == 0)
            .num("minDb", min / (double)kDb).num("maxDb", max / (double)kDb).num("resDb", first.ranges.front().step / (double)kDb)
            .num("currentDb", current).boolean("confirmed", confirmed);   // el DAC dijo que quedó en ese volumen, y se sabe que su respuesta lo sigue
        if (vols_.size() > 1) {
            j.beginArray("units");
            for (const VolumeControl& v : vols_) j.itemNum(v.unit);
            j.endArray();
        }
    }
    j.end();
    return j.text();
}

// Alguien espera para detener. Mientras se abre, no se le pide nada más al DAC, que si no contesta tarda 1 s en cada orden.
bool UsbAudioOutput::leaving() const { return engine_ && engine_->leaving(); }
bool UsbAudioOutput::stopping() const { return opening_ && leaving(); }

int UsbAudioOutput::control(uint8_t type, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len) {
    if (stopping()) { errno = ECANCELED; return -1; }
    if (fake_) return fake_(type, req, value, index, data, len);
    usbdevfs_ctrltransfer c{};
    c.bRequestType = type; c.bRequest = req; c.wValue = value; c.wIndex = index; c.wLength = len;
    c.timeout = 1000; c.data = data;
    return ioctl(fd_, USBDEVFS_CONTROL, &c);
}

// Si contesta órdenes. Se le pregunta cómo está, que cualquier aparato USB tiene que saber decirlo; un error también es una respuesta.
// Uno que tarda más de 1 s, el tope de todas las órdenes, no habría llegado a sonar.
bool UsbAudioOutput::answers() {
    uint8_t status[2] = {};
    return control(USB_DIR_IN, USB_REQ_GET_STATUS, 0, 0, status, sizeof status) >= 0 || errno != ETIMEDOUT;
}

bool UsbAudioOutput::setInterface(uint8_t iface, uint8_t alt) {
    usbdevfs_setinterface s{iface, alt};
    return ioctl(fd_, USBDEVFS_SETINTERFACE, &s) == 0;
}

// ---------------------------------------------------------------- reloj del DAC (UAC2, D-114)
//
// Cada alt de reproducción apunta a una terminal de entrada USB, y la terminal a una entidad de reloj: una fuente,
// un multiplicador o un selector entre varias fuentes (DAC con un cristal para 44,1 kHz y otro para 48 kHz). Se
// recorre ese árbol para cada raíz, se piden las frecuencias de cada fuente y, al reproducir, se elige la fuente que
// admite la frecuencia, se mueven los selectores hasta ella, se fija la frecuencia y se comprueba que quede válida.

namespace {
constexpr uint8_t kClockFreqControl = 0x01, kClockValidControl = 0x02, kSelectorControl = 0x01;
uint32_t rd32(const uint8_t* q) { return (uint32_t)(q[0] | (q[1] << 8) | (q[2] << 16) | ((uint32_t)q[3] << 24)); }
}

bool UsbAudioOutput::ClockLeaf::supports(uint32_t rate) const {
    if (ranges.empty()) return true;   // el DAC no respondió: se intenta igual
    for (size_t k = 0; k < ranges.size(); ++k) {
        auto [mn, mx] = ranges[k];
        if (rate >= mn && rate <= mx && (res[k] == 0 || (rate - mn) % res[k] == 0)) return true;
    }
    return false;
}

// Raíz de reloj de un alt: la de su terminal. Si el descriptor no la tiene, se elige por descarte (guessRoot).
int UsbAudioOutput::rootFor(const usb::AltSetting& a, bool& guessed) const {
    guessed = false;
    for (auto& t : dev_.inputTerminals)
        if (t.id == a.terminalLink && t.clockSource) return t.clockSource;
    guessed = true;
    return guessRoot();
}

// Sin terminal: el reloj de una terminal de streaming USB (0x0101, la reproducción); si no hay, una entidad de reloj
// que no cuelgue de otra y que no usen solo las entradas físicas (micrófono, línea); y en último caso la primera.
int UsbAudioOutput::guessRoot() const {
    for (auto& t : dev_.inputTerminals)
        if (t.type == 0x0101 && t.clockSource) return t.clockSource;
    for (auto& c : dev_.clocks) {
        bool child = false, physicalOnly = false, usb = false;
        for (auto& o : dev_.clocks)
            if (std::find(o.sources.begin(), o.sources.end(), c.id) != o.sources.end()) child = true;
        for (auto& t : dev_.inputTerminals)
            if (t.clockSource == c.id) { if ((t.type >> 8) == 0x01) usb = true; else physicalOnly = true; }
        if (!child && (usb || !physicalOnly)) return c.id;
    }
    return dev_.clocks.empty() ? -1 : dev_.clocks.front().id;
}

void UsbAudioOutput::collectLeaves(uint8_t id, std::vector<std::pair<uint8_t, uint8_t>>& path, int depth,
                                   std::vector<ClockLeaf>& out) {
    if (depth > 8) return;
    for (auto& c : dev_.clocks) {
        if (c.id != id) continue;
        if (c.type == 0x0A) {
            ClockLeaf l;
            l.source = c.id;
            l.path = path;
            readRanges(l);
            out.push_back(std::move(l));
        } else if (c.type == 0x0C && !c.sources.empty()) {
            collectLeaves(c.sources[0], path, depth + 1, out);   // multiplicador: la frecuencia se fija en su fuente (como Linux)
        } else if (c.type == 0x0B) {
            for (size_t pin = 1; pin <= c.sources.size(); ++pin) {
                path.push_back({c.id, (uint8_t)pin});
                collectLeaves(c.sources[pin - 1], path, depth + 1, out);
                path.pop_back();
            }
        }
        return;
    }
}

void UsbAudioOutput::readRanges(ClockLeaf& l) {
    const uint16_t index = (uint16_t)((l.source << 8) | dev_.controlInterface);
    uint8_t head[2] = {};
    if (control(kReqTypeClassIfIn, kUac2Range, kClockFreqControl << 8, index, head, 2) < 2) return;
    const uint16_t count = (uint16_t)(head[0] | (head[1] << 8));
    if (count == 0 || count > 64) return;
    std::vector<uint8_t> buf(2 + 12 * count);
    const int got = control(kReqTypeClassIfIn, kUac2Range, kClockFreqControl << 8, index, buf.data(), (uint16_t)buf.size());
    for (int k = 0; k < count && 2 + 12 * k + 12 <= got; ++k) {
        const uint8_t* p = &buf[2 + 12 * k];
        l.ranges.push_back({rd32(p), rd32(p + 4)});
        l.res.push_back(rd32(p + 8));
    }
}

void UsbAudioOutput::buildClocks() {
    trees_.clear();
    clockId_ = -1;
    if (!dev_.uac2) return;
    for (auto& a : dev_.alts) {
        if (!a.hasData) continue;
        bool guessed;
        const int root = rootFor(a, guessed);
        if (root < 0 || std::any_of(trees_.begin(), trees_.end(), [&](const ClockTree& t) { return t.root == root; })) continue;
        ClockTree t;
        t.root = root;
        t.guessed = guessed;
        std::vector<std::pair<uint8_t, uint8_t>> path;
        collectLeaves((uint8_t)root, path, 0, t.leaves);
        // La hoja elegida ahora: la que coincide con la entrada actual de cada selector del camino.
        for (size_t k = 0; k < t.leaves.size(); ++k) {
            bool match = true;
            for (auto [sel, pin] : t.leaves[k].path) {
                uint8_t cur = 0;
                const uint16_t index = (uint16_t)((sel << 8) | dev_.controlInterface);
                if (control(kReqTypeClassIfIn, kUac2Cur, kSelectorControl << 8, index, &cur, 1) != 1 || cur != pin) { match = false; break; }
            }
            if (match) { t.current = (int)k; break; }
        }
        trees_.push_back(std::move(t));
    }
    if (const ClockTree* t = trees_.empty() ? nullptr : &trees_.front(); t && !t->leaves.empty())
        clockId_ = t->leaves[t->current].source;
    if (clockOverride_ >= 0) setClockOverride(clockOverride_);
}

void UsbAudioOutput::setClockOverride(int id) {
    clockOverride_ = id;
    overrideTree_ = {};
    if (id < 0) {
        if (!trees_.empty() && !trees_.front().leaves.empty()) clockId_ = trees_.front().leaves[trees_.front().current].source;
        return;
    }
    // Si la fuente cuelga de un selector de la reproducción, se usa ese camino; si no, se toma tal cual.
    for (auto& t : trees_)
        for (auto& l : t.leaves)
            if (l.source == id && overrideTree_.leaves.empty()) overrideTree_.leaves.push_back(l);
    if (overrideTree_.leaves.empty()) {
        ClockLeaf l;
        l.source = (uint8_t)id;
        readRanges(l);
        overrideTree_.leaves.push_back(l);
    }
    overrideTree_.root = id;
    clockId_ = id;
}

const UsbAudioOutput::ClockTree* UsbAudioOutput::treeFor(const usb::AltSetting& a) const {
    if (clockOverride_ >= 0) return &overrideTree_;
    bool guessed;
    const int root = rootFor(a, guessed);
    for (auto& t : trees_) if (t.root == root) return &t;
    return nullptr;
}

int UsbAudioOutput::readClockValid(uint8_t source) {
    uint8_t v = 0;
    const uint16_t index = (uint16_t)((source << 8) | dev_.controlInterface);
    if (control(kReqTypeClassIfIn, kUac2Cur, kClockValidControl << 8, index, &v, 1) != 1) return -1;
    return v ? 1 : 0;
}

bool UsbAudioOutput::prepareClock(const usb::AltSetting& a, uint32_t rate, std::string& error) {
    const ClockTree* t = treeFor(a);
    if (!t || t->leaves.empty()) { error = "No se encontró la fuente de reloj del DAC"; return false; }
    // Orden: la fuente elegida ahora si admite la frecuencia (no se toca el selector), después las que la anuncian,
    // y al final las que no informaron sus frecuencias.
    std::vector<int> order;
    auto add = [&](int k) { if (std::find(order.begin(), order.end(), k) == order.end()) order.push_back(k); };
    const int cur = std::min<int>(t->current, (int)t->leaves.size() - 1);
    if (!t->leaves[cur].ranges.empty() && t->leaves[cur].supports(rate)) add(cur);
    for (int k = 0; k < (int)t->leaves.size(); ++k) if (!t->leaves[k].ranges.empty() && t->leaves[k].supports(rate)) add(k);
    if (t->leaves[cur].ranges.empty()) add(cur);
    for (int k = 0; k < (int)t->leaves.size(); ++k) if (t->leaves[k].ranges.empty()) add(k);
    if (order.empty()) { error = "Ninguna fuente de reloj del DAC admite " + std::to_string(rate) + " Hz"; return false; }

    int fallback = -1;
    for (int k : order) {
        const ClockLeaf& l = t->leaves[k];
        bool ok = true;
        for (auto [sel, pin] : l.path) {
            uint8_t cur8 = 0, want = pin;
            const uint16_t index = (uint16_t)((sel << 8) | dev_.controlInterface);
            if (control(kReqTypeClassIfIn, kUac2Cur, kSelectorControl << 8, index, &cur8, 1) == 1 && cur8 == pin) continue;
            if (control(kReqTypeClassIfOut, kUac2Cur, kSelectorControl << 8, index, &want, 1) < 0) { ok = false; break; }
            LOGI("USB: selector de reloj %u → entrada %u", sel, pin);
        }
        if (!ok) continue;
        uint8_t v[4] = {(uint8_t)rate, (uint8_t)(rate >> 8), (uint8_t)(rate >> 16), (uint8_t)(rate >> 24)};
        const uint16_t index = (uint16_t)((l.source << 8) | dev_.controlInterface);
        if (control(kReqTypeClassIfOut, kUac2Cur, kClockFreqControl << 8, index, v, 4) < 0) continue;
        clockId_ = l.source;
        // El reloj puede tardar en engancharse: se espera hasta ~100 ms (Linux hace algo parecido).
        int valid = readClockValid(l.source);
        for (int i = 0; valid == 0 && i < 10; ++i) {
            if (!fake_) std::this_thread::sleep_for(std::chrono::milliseconds(10));
            valid = readClockValid(l.source);
        }
        clockValid_ = valid;
        if (valid != 0) {   // válido, o el DAC no lo informa
            const_cast<ClockTree*>(t)->current = k;   // t apunta a trees_ u overrideTree_ (no constantes)
            return true;
        }
        LOGI("USB: la fuente de reloj %u no quedó válida a %u Hz", l.source, rate);
        if (fallback < 0) fallback = k;
    }
    if (fallback >= 0) {   // ninguna quedó válida: se usa la primera que aceptó la frecuencia y se avisa
        const ClockLeaf& l = t->leaves[fallback];
        for (auto [sel, pin] : l.path) {
            uint8_t want = pin;
            control(kReqTypeClassIfOut, kUac2Cur, kSelectorControl << 8, (uint16_t)((sel << 8) | dev_.controlInterface), &want, 1);
        }
        uint8_t v[4] = {(uint8_t)rate, (uint8_t)(rate >> 8), (uint8_t)(rate >> 16), (uint8_t)(rate >> 24)};
        control(kReqTypeClassIfOut, kUac2Cur, kClockFreqControl << 8, (uint16_t)((l.source << 8) | dev_.controlInterface), v, 4);
        clockId_ = l.source;
        clockValid_ = 0;
        const_cast<ClockTree*>(t)->current = fallback;
        return true;
    }
    error = "El DAC rechazó la frecuencia " + std::to_string(rate) + " Hz en todas sus fuentes de reloj";
    return false;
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
        const ClockTree* t = treeFor(a);
        if (!t || t->leaves.empty()) return true;   // sin datos del reloj: se intenta igual
        for (auto& l : t->leaves) if (l.supports(rate)) return true;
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
    j.beginArray("outputTerminals");
    for (auto& e : dev_.entities) {
        if (e.kind != usb::Entity::Output) continue;
        char ty[8];
        snprintf(ty, sizeof ty, "%04x", e.type);
        j.beginItem().num("id", e.id).str("type", ty).num("source", e.sources.empty() ? 0 : e.sources[0]).end();
    }
    j.endArray();
    // Las unidades de volumen: qué canales pueden cambiar y si la música pasa por ellas (D-294).
    const auto play = std::find_if(dev_.alts.begin(), dev_.alts.end(), [](const auto& a) { return a.hasData; });
    j.beginArray("volumeUnits");
    for (auto& f : dev_.featureUnits) {
        const auto e = std::find_if(dev_.entities.begin(), dev_.entities.end(), [&](const auto& x) { return x.control == f.control && x.id == f.id; });
        j.beginItem().num("id", f.id).num("source", e == dev_.entities.end() || e->sources.empty() ? 0 : e->sources[0]).beginArray("volumeChannels");
        for (size_t c = 0; c < f.controls.size(); ++c) if (f.hasVolume(c, dev_.uac2)) j.itemNum((long long)c);   // 0: maestro
        j.endArray().boolean("playback", play != dev_.alts.end() && usb::onPlaybackPath(dev_, *play, f.control, f.id)).end();
    }
    j.endArray();
    // Árbol de reloj de la reproducción: cada fuente alcanzable, el camino de selectores y sus frecuencias.
    j.str("clockMode", clockOverride_ >= 0 ? "manual" : "automático");
    j.beginArray("clockTrees");
    auto leafJson = [&](const ClockLeaf& l, bool current) {
        j.beginItem().num("source", l.source).boolean("current", current);
        j.beginArray("path");
        for (auto [sel, pin] : l.path) j.beginItem().num("selector", sel).num("pin", pin).end();
        j.endArray();
        j.beginArray("ranges");
        for (size_t k = 0; k < l.ranges.size(); ++k)
            j.beginItem().num("min", l.ranges[k].first).num("max", l.ranges[k].second).num("res", l.res[k]).end();
        j.endArray().end();
    };
    for (auto& t : trees_) {
        j.beginItem().num("root", t.root).boolean("guessed", t.guessed);
        j.beginArray("sources");
        for (size_t k = 0; k < t.leaves.size(); ++k) leafJson(t.leaves[k], (int)k == t.current);
        j.endArray().end();
    }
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

namespace {
// Bits que de verdad viajan en ese alt: los que declara, sin pasar de los que caben en su muestra. 0: no los declara.
uint32_t altBits(const usb::AltSetting& a) { return std::min<uint32_t>(a.bitResolution, a.subslot * 8u); }
}

uint32_t UsbAudioOutput::packetInterval(const usb::AltSetting& a) const {
    return speed_ >= USB_SPEED_HIGH ? (1u << std::min<uint32_t>(std::max<uint32_t>(a.data.interval, 1) - 1, 3)) : 1;
}

uint32_t UsbAudioOutput::packetRate(const usb::AltSetting& a) const {
    return (speed_ >= USB_SPEED_HIGH ? 8000 : 1000) / packetInterval(a);
}

// Un paquete lleva los frames nominales y tiene que quedar lugar para uno más: el DAC pide de más o de menos (feedback), o la
// frecuencia no da frames enteros. Uno adaptativo o síncrono sigue el ritmo del teléfono y no pide nada: si da enteros, basta con
// los justos (los DAC viejos de 48 kHz y 16 bits declaran 192 bytes, D-297).
bool UsbAudioOutput::fitsPacket(const usb::AltSetting& a, uint32_t rate) const {
    const uint32_t frame = a.subslot * a.channels, perSecond = packetRate(a);
    const bool steady = (a.data.syncType() == 2 || a.data.syncType() == 3) && rate % perSecond == 0;
    return frame > 0 && a.data.maxBytes() / frame >= rate / perSecond + (steady ? 0 : 1);
}

std::vector<PcmFormat> UsbAudioOutput::pcmFormats(int altOverride, std::vector<PcmFormat>* tight) const {
    std::vector<PcmFormat> out;
    for (auto& a : dev_.alts) {
        if (!a.hasData || a.channels != 2 || a.subslot < 2 || a.subslot > 4) continue;
        if (altOverride >= 0 ? a.alt != altOverride : !a.isPcm() || altBits(a) == 0) continue;
        const uint32_t bits = altBits(a) ? altBits(a) : a.subslot * 8u;
        std::vector<uint32_t> rates = ratesFor(a);
        if (rates.empty() && !a.ratesContinuous) rates = a.rates;   // UAC1 que solo ofrece frecuencias poco comunes
        for (uint32_t r : rates) {
            if (fitsPacket(a, r)) out.push_back({r, bits});
            else if (tight) tight->push_back({r, bits});
        }
        if (altOverride >= 0) break;   // el mismo que toma chooseAlt
    }
    return out;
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
            if (!a.isPcm() || altBits(a) < w.validBits) continue;
            // Lo que negoció el motor, exacto: con otros bits el cable no llevaría lo que el motor cree (D-292).
            if (w.cableBits && (altBits(a) != w.cableBits || !fitsPacket(a, w.sampleRate))) continue;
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
        if (!prepareClock(a, rate, error)) return false;
        r = 0;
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

UsbAudioOutput::Urb::Urb(size_t packets, size_t bytes, bool isFeedback)
    : urb(static_cast<usbdevfs_urb*>(calloc(1, sizeof(usbdevfs_urb) + packets * sizeof(usbdevfs_iso_packet_desc)))),
      buffer(bytes), feedback(isFeedback) {}
UsbAudioOutput::Urb::~Urb() { free(urb); }

bool UsbAudioOutput::start(Engine* engine, int altOverride, std::string& error) {
    stop();
    engine_ = engine;
    fault_ = 0;
    opening_ = true;
    const bool ok = open(altOverride, error);
    opening_ = false;
    if (ok) return true;
    if (engine->leaving()) error = "Se detuvo antes de empezar";
    stop();   // no dejar al DAC con el alt setting puesto
    return false;
}

bool UsbAudioOutput::open(int altOverride, std::string& error) {
    wire_ = engine_->wire();
    alt_ = chooseAlt(wire_, altOverride, error);
    if (!alt_) return false;
    if (alt_->channels != wire_.channels) { error = "El alt setting elegido tiene otro número de canales"; return false; }
    if (alt_->subslot < 2 || alt_->subslot > 4) { error = "Tamaño de muestra USB no admitido"; return false; }
    // Con un alt forzado a mano: cortar los marcadores de DoP o una palabra de DSD nativo suena como ruido a todo volumen.
    if (wire_.nativeDsd ? alt_->subslot != 4 : wire_.dop && alt_->subslot < 3) {
        error = "El alt setting " + std::to_string(alt_->alt) + " lleva muestras de " + std::to_string(alt_->subslot) +
                (wire_.nativeDsd ? " bytes: el DSD nativo necesita 4" : " bytes: DoP necesita 3 o 4");
        return false;
    }
    if (terminalOf(*alt_) != volFor_) {   // un DAC con dos entradas de reproducción: el volumen de la que suena
        probeVolume(*alt_);
        if (stopping()) { volFor_ = -1; return false; }   // no alcanzó a contestar: se busca la próxima vez
    }
    const uint32_t bits = altBits(*alt_) ? altBits(*alt_) : alt_->subslot * 8u;
    engine_->setOutputBits(std::min<uint32_t>(bits, 24), wire_.dop || wire_.nativeDsd ? 0 : bits);

    // Orden: interfaz en reposo → frecuencia → alt setting → (UAC1) frecuencia en el endpoint.
    setInterface(alt_->interface, 0);
    if (alt_->uac2 && !setRate(*alt_, wire_.sampleRate, error)) return false;
    if (stopping()) return false;
    active_ = true;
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
    for (int i = 0; i < 5; ++i) {
        if (stopping()) return false;
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }

    fbIntervalUnits_ = packetInterval(*alt_);
    packetsPerSecond_ = packetRate(*alt_);
    bytesPerFrame_ = alt_->subslot * wire_.channels;
    nominalQ16_ = ((uint64_t)wire_.sampleRate << 16) / packetsPerSecond_;
    currentQ16_ = nominalQ16_;
    accQ16_ = 0;
    accExact_ = 0;
    maxFramesPerPacket_ = std::min<uint32_t>((uint32_t)(nominalQ16_ >> 16) + 2, alt_->data.maxBytes() / bytesPerFrame_);
    if (!fitsPacket(*alt_, wire_.sampleRate)) {
        error = "El paquete USB máximo del DAC es demasiado chico para esta frecuencia";
        return false;
    }
    packetsPerUrb_ = std::max<uint32_t>(1, (uint32_t)std::lround(packetsPerSecond_ * kUrbSeconds));
    frameScratch_.resize(maxFramesPerPacket_ * wire_.channels);

    for (int i = 0; i < kUrbCount; ++i)
        urbs_.push_back(std::make_unique<Urb>(packetsPerUrb_, packetsPerUrb_ * maxFramesPerPacket_ * bytesPerFrame_, false));
    if (alt_->hasFeedback && alt_->data.syncType() == 1) fbUrb_ = std::make_unique<Urb>(1, std::max<uint32_t>(4, alt_->feedback.maxBytes()), true);
    urbsDone_ = packetsSent_ = feedbackCount_ = feedbackRejected_ = urbErrors_ = 0;
    fbShift_ = 0;
    silenceMs_ = 0;
    finished_ = false;
    retries_ = 0;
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
            accQ16_ &= 0xFFFF;   // lo que no cabe en el paquete no se debe después (como Linux)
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

void UsbAudioOutput::fillFeedback() {
    Urb& u = *fbUrb_;
    memset(u.urb, 0, sizeof(usbdevfs_urb) + sizeof(usbdevfs_iso_packet_desc));
    u.urb->type = USBDEVFS_URB_TYPE_ISO;
    u.urb->endpoint = alt_->feedback.address;
    u.urb->flags = USBDEVFS_URB_ISO_ASAP;
    u.urb->number_of_packets = 1;
    u.urb->iso_frame_desc[0].length = (unsigned)u.buffer.size();
    u.urb->buffer = u.buffer.data();
    u.urb->buffer_length = (int)u.buffer.size();
    u.urb->usercontext = &u;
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

// Entrega al kernel una transferencia ya llena. 0, o errno.
int UsbAudioOutput::submit(Urb& u) {
    if (ioctl(fd_, USBDEVFS_SUBMITURB, u.urb) < 0) return errno;
    u.flying = true;
    return 0;
}

// Recoge la próxima transferencia terminada; espera como mucho waitMs. 1: vino una. 0: todavía no. −1: ya no habrá más, y errno
// dice por qué. Con REAPURB la espera no tiene límite, y un DAC que deja de responder no la termina nunca (D-293).
int UsbAudioOutput::reap(Urb*& done, int waitMs) {
    pollfd p{fd_, POLLOUT, 0};
    const bool nothing = poll(&p, 1, waitMs) == 0;
    usbdevfs_urb* urb = nullptr;
    if (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &urb) == 0 && urb) {
        silenceMs_ = 0;
        done = static_cast<Urb*>(urb->usercontext);
        done->flying = false;
        return 1;
    }
    if (errno != EAGAIN && errno != EINTR) return -1;
    if (p.revents & (POLLHUP | POLLERR | POLLNVAL)) { errno = ENODEV; return -1; }   // los kernel viejos responden EAGAIN también sin DAC
    if (nothing) silenceMs_ += waitMs;
    return 0;
}

void UsbAudioOutput::streamLoop() {
    setpriority(PRIO_PROCESS, 0, -19);   // prioridad de audio urgente; si Android la niega, se sigue igual
    const auto gone = [](int e) { return e == ENODEV || e == ESHUTDOWN || e == EBADF; };   // el DAC ya no está: insistir no sirve
    // Las que están llenas y sin entregar, en orden. Un envío que el kernel no acepta se repite con el mismo audio: no se pierde
    // ni se repite un cuadro, y los marcadores DoP siguen alternados (D-293).
    Urb* waiting[kUrbCount];
    int queued = 0, tries = 0, inflight = 0, feedbackIn = 1;   // vueltas hasta (volver a) pedir el feedback; 0: está pedido
    bool draining = false;   // el motor terminó: se deja sonar lo que ya está lleno y se cierra
    for (auto& u : urbs_) { fillUrb(*u); waiting[queued++] = u.get(); }
    while (running_) {
        int error = 0;
        while (queued > 0 && (error = submit(*waiting[0])) == 0) {
            std::copy(waiting + 1, waiting + queued, waiting);
            --queued;
            ++inflight;
            tries = 0;
        }
        if (error && (gone(error) || ++tries > kRetries)) { failed(Stage::Submit, error); break; }
        if (error && tries == 1) retries_++;
        if (fbUrb_ && !draining && feedbackIn > 0 && --feedbackIn == 0) {
            fillFeedback();
            if (submit(*fbUrb_)) feedbackIn = kFeedbackRetry;
        }
        if (inflight == 0) silenceMs_ = 0;   // no se espera nada del DAC
        Urb* u = nullptr;
        const int r = reap(u, queued > 0 ? kRetryMs : kWaitMs);
        if (r < 0) { failed(Stage::Reap, errno); break; }
        if (r == 0) {
            if (silenceMs_ < kDeadMs) continue;
            failed(Stage::Stalled, ETIMEDOUT);
            break;
        }
        if (u->lost) continue;
        if (u->feedback) {
            handleFeedback(*u);
            feedbackIn = 1;
            continue;
        }
        --inflight;
        urbsDone_++;
        packetsSent_ += packetsPerUrb_;
        if (u->urb->status != 0) urbErrors_++;
        if (!draining && engine_->finished()) draining = true;
        if (!draining) { fillUrb(*u); waiting[queued++] = u; }
        else if (inflight == 0 && queued == 0) { finished_ = true; break; }
    }
    // Cancelar lo pendiente y recogerlo, sin quedarse esperando a un DAC que no responde: lo que no vuelva pasa a lost_.
    int silence = silenceMs_;
    const auto pending = [&] { return (fbUrb_ && fbUrb_->flying) || std::any_of(urbs_.begin(), urbs_.end(), [](const auto& u) { return u->flying; }); };
    for (auto& u : urbs_) if (u->flying) ioctl(fd_, USBDEVFS_DISCARDURB, u->urb);
    if (fbUrb_ && fbUrb_->flying) ioctl(fd_, USBDEVFS_DISCARDURB, fbUrb_->urb);
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(kCancelMs);
    while (pending()) {
        Urb* u = nullptr;
        if (reap(u, 5) < 0) break;
        if (std::chrono::steady_clock::now() > deadline) { silence = kMuteMs; break; }
    }
    silenceMs_ = silence;
    running_ = false;
}

// Libera las transferencias que ya volvieron y guarda las que no.
void UsbAudioOutput::drop() {
    if (fbUrb_) urbs_.push_back(std::move(fbUrb_));
    for (auto& u : urbs_) if (u->flying) { u->lost = true; lost_.push_back(std::move(u)); }
    urbs_.clear();
    std::erase_if(lost_, [](const auto& u) { return !u->flying; });
}

void UsbAudioOutput::stop() {
    running_ = false;
    if (thread_.joinable()) thread_.join();
    // El kernel espera 5 s a que el DAC acepte esa orden, y no se le puede pedir menos. A uno que no responde no se le manda: al abrir
    // otra vez se hace de todos modos.
    if (active_ && silenceMs_ < kMuteMs && answers()) setInterface(alt_->interface, 0);
    active_ = false;
    drop();
}

UsbAudioOutput::~UsbAudioOutput() {
    stop();
    Urb* u = nullptr;
    while (!lost_.empty() && reap(u, 0) > 0) drop();
    for (auto& l : lost_) {   // el kernel todavía las tiene: unas decenas de KB, a cambio de no escribir en memoria ajena
        Urb* kept = l.release();
#ifdef NIMBEAT_ASAN
        __lsan_ignore_object(kept);   // fuga a propósito: LeakSanitizer salta este bloque y lo que cuelga de él, nada más
#else
        (void)kept;
#endif
    }
}

std::string UsbAudioOutput::statsJson() const {
    Json j;
    j.begin().boolean("running", running_.load()).boolean("finished", finished_.load());   // finished: sonó todo lo que había
    if (alt_) {
        const double fpp = feedbackCount_.load() == 0 ? (double)wire_.sampleRate / std::max(1u, packetsPerSecond_)
                                                      : (double)currentQ16_.load() / 65536.0;
        j.num("alt", alt_->alt).num("wireRate", wire_.sampleRate).num("confirmedRate", confirmedRate_)
            .num("rateBeforeAlt", rateBeforeAlt_).boolean("rateSetAgain", rateSetAgain_)
            .num("clockSource", clockId_).num("clockValid", clockValid_)
            .num("subslot", alt_->subslot).num("bits", alt_->bitResolution)
            .str("mode", wire_.nativeDsd ? "DSD nativo" : wire_.dop ? "DoP" : "PCM")
            .num("packetsPerSecond", packetsPerSecond_).num("framesPerPacket", fpp)
            .num("measuredRate", fpp * packetsPerSecond_)
            .boolean("asyncFeedback", fbUrb_ != nullptr).num("feedbackPackets", (unsigned long long)feedbackCount_.load())
            .num("feedbackRejected", (unsigned long long)feedbackRejected_.load()).num("feedbackShift", fbShift_.load())
            .num("urbs", (unsigned long long)urbsDone_.load()).num("urbErrors", (unsigned long long)urbErrors_.load())
            .num("urbRetries", (unsigned long long)retries_.load());
    }
    if (const uint32_t f = fault_.load()) {   // terminó sola: el paso, el código y el texto
        const auto stage = (Stage)(f >> 16);
        const int code = (int)(f & 0xFFFF);
        j.str("stage", stage == Stage::Submit ? "submit" : stage == Stage::Reap ? "reap" : "stalled").num("code", code)
            .str("error", stage == Stage::Stalled ? "El DAC dejó de responder"
                                                  : std::string(stage == Stage::Submit ? "SUBMITURB: " : "REAPURB: ") + strerror(code));
    }
    j.end();
    return j.text();
}

}  // namespace nimbeat
