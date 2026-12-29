#include "output/UsbDescriptors.h"
#include <algorithm>

namespace nimbeat::usb {

namespace {
uint16_t le16(const uint8_t* p) { return (uint16_t)(p[0] | (p[1] << 8)); }
uint32_t le24(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16); }
// Terminales y unidades, con quién alimenta a cada una. Un descriptor más corto de lo que dice deja la lista incompleta.
void addEntity(Device& dev, const uint8_t* p, uint8_t len, bool uac2) {
    const uint8_t sub = p[2];
    if (len < 5) return;
    Entity e;
    e.control = dev.controlInterface;
    e.id = p[3];
    int first = 0, count = 0;   // dónde están sus entradas
    if (sub == 0x02 && len >= 6) { e.kind = Entity::Input; e.type = le16(p + 4); }
    else if (sub == 0x03 && len >= 8) { e.kind = Entity::Output; e.type = le16(p + 4); first = 7; count = 1; }
    else if (sub == 0x04 || sub == 0x05) { first = 5; count = p[4]; }             // mezclador, selector
    else if (sub == 0x06) { first = 4; count = 1; }                               // Feature Unit
    else if (uac2 && sub == 0x07) { first = 6; count = 1; }                       // efecto
    else if (uac2 && sub == 0x0D) { first = 4; count = 1; }                       // convertidor de frecuencia
    else if (len >= 7 && (uac2 ? sub == 0x08 || sub == 0x09 : sub == 0x07 || sub == 0x08)) { first = 7; count = p[6]; }   // proceso, extensión
    else return;
    for (int k = 0; k < count && first + k < len; ++k) e.sources.push_back(p[first + k]);
    dev.entities.push_back(std::move(e));
}
uint32_t le32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((uint32_t)p[3] << 24); }
}

Device parseDescriptors(const uint8_t* d, size_t n) {
    Device dev;
    int ifClass = -1, ifSub = -1;
    bool ifUac2 = false;
    uint8_t ifNum = 0, ifAlt = 0;
    AltSetting* cur = nullptr;
    int configs = 0;
    for (size_t i = 0; i + 2 <= n;) {
        const uint8_t len = d[i], type = d[i + 1];
        if (len < 2 || i + len > n) break;
        const uint8_t* p = d + i;
        switch (type) {
            case 0x01:  // dispositivo
                if (len >= 12) { dev.bcdUsb = le16(p + 2); dev.vendorId = le16(p + 8); dev.productId = le16(p + 10); }
                break;
            case 0x02:  // configuración: solo se analiza la primera
                if (++configs > 1) return dev;
                break;
            case 0x04:  // interfaz
                if (len >= 9) {
                    ifNum = p[2]; ifAlt = p[3]; ifClass = p[5]; ifSub = p[6]; ifUac2 = p[7] == 0x20;
                    cur = nullptr;
                    if (ifClass == 1 && ifSub == 1) { dev.controlInterface = ifNum; dev.uac2 = ifUac2; }
                    if (ifClass == 1 && ifSub == 2 && ifAlt != 0) {
                        dev.alts.push_back({});
                        cur = &dev.alts.back();
                        cur->interface = ifNum; cur->alt = ifAlt; cur->uac2 = ifUac2; cur->control = dev.controlInterface;
                    }
                }
                break;
            case 0x24:  // CS_INTERFACE
                if (ifClass != 1 || len < 3) break;
                if (ifSub == 1) {
                    const uint8_t sub = p[2];
                    addEntity(dev, p, len, ifUac2);
                    if (ifUac2) {
                        if (sub == 0x02 && len >= 8) dev.inputTerminals.push_back({p[3], le16(p + 4), p[7]});
                        else if (sub == 0x0A && len >= 5) dev.clocks.push_back({p[3], 0x0A, {}, p[4]});
                        else if (sub == 0x0B && len >= 5) {
                            ClockEntity c{p[3], 0x0B, {}, 0};
                            for (int k = 0; k < p[4] && 5 + k < len; ++k) c.sources.push_back(p[5 + k]);
                            dev.clocks.push_back(c);
                        } else if (sub == 0x0C && len >= 5) dev.clocks.push_back({p[3], 0x0C, {p[4]}, 0});
                        else if (sub == 0x06 && len >= 10) {
                            FeatureUnit fu{dev.controlInterface, p[3], {}};
                            for (size_t k = 5; k + 4 <= (size_t)len - 1; k += 4) fu.controls.push_back(le32(p + k));
                            dev.featureUnits.push_back(fu);
                        }
                    } else {
                        if (sub == 0x02 && len >= 6) dev.inputTerminals.push_back({p[3], le16(p + 4), 0});
                        else if (sub == 0x06 && len >= 7 && p[5] > 0) {
                            FeatureUnit fu{dev.controlInterface, p[3], {}};
                            const uint8_t size = p[5];
                            for (size_t k = 6; k + size <= (size_t)len - 1; k += size) {
                                uint32_t v = 0;
                                for (uint8_t b = 0; b < size && b < 4; ++b) v |= (uint32_t)p[k + b] << (8 * b);
                                fu.controls.push_back(v);
                            }
                            dev.featureUnits.push_back(fu);
                        }
                    }
                } else if (ifSub == 2 && cur) {
                    const uint8_t sub = p[2];
                    if (cur->uac2) {
                        if (sub == 0x01 && len >= 11) { cur->terminalLink = p[3]; cur->formats = le32(p + 6); cur->channels = p[10]; }
                        else if (sub == 0x02 && len >= 6) { cur->subslot = p[4]; cur->bitResolution = p[5]; }
                    } else {
                        if (sub == 0x01 && len >= 7) { cur->terminalLink = p[3]; cur->formatTag = le16(p + 5); cur->formats = cur->formatTag == 1; }
                        else if (sub == 0x02 && len >= 8) {
                            cur->channels = p[4]; cur->subslot = p[5]; cur->bitResolution = p[6];
                            const uint8_t count = p[7];
                            if (count == 0 && len >= 14) { cur->ratesContinuous = true; cur->rates = {le24(p + 8), le24(p + 11)}; }
                            for (int k = 0; k < count && 8 + 3 * k + 3 <= len; ++k) cur->rates.push_back(le24(p + 8 + 3 * k));
                        }
                    }
                }
                break;
            case 0x05:  // endpoint
                if (cur && len >= 7) {
                    Endpoint e{p[2], p[3], le16(p + 4), p[6], (uint8_t)(len >= 9 ? p[8] : 0)};
                    if (!e.isIso()) break;
                    if (!e.isIn() && !cur->hasData) { cur->data = e; cur->hasData = true; }
                    else if (e.isIn() && (e.usage() == 1 || !cur->hasFeedback)) { cur->feedback = e; cur->hasFeedback = true; }
                }
                break;
            default:
                break;
        }
        i += len;
    }
    return dev;
}

namespace {
using Path = std::vector<const Entity*>;

const Entity* find(const Device& d, uint8_t control, uint8_t id) {
    for (const Entity& e : d.entities) if (e.control == control && e.id == id) return &e;
    return nullptr;
}

// Todo lo que alimenta a una pieza, y ella misma, sin pasar por `without`. whole queda en falso si falta alguna.
Path upstream(const Device& d, const Entity* e, bool& whole, const Entity* without = nullptr) {
    Path p;
    if (e && e != without) p.push_back(e);
    for (size_t i = 0; i < p.size(); ++i) {
        if (p[i]->kind != Entity::Input && p[i]->sources.empty()) whole = false;
        for (uint8_t id : p[i]->sources) {
            const Entity* s = find(d, p[i]->control, id);
            if (!s) whole = false;
            else if (s != without && std::find(p.begin(), p.end(), s) == p.end()) p.push_back(s);
        }
    }
    return p;
}

bool usbInput(const Entity& e) { return e.kind == Entity::Input && e.usb(); }

// Si ahí entra lo que envía Nimbeat: la terminal USB del alt setting. Si dice una que no existe, cualquiera de las USB.
bool playsInto(const Device& d, const AltSetting& a, const Path& p) {
    const Entity* const linked = find(d, a.control, a.terminalLink);
    return std::any_of(p.begin(), p.end(), [&](const Entity* e) { return linked && usbInput(*linked) ? e == linked : usbInput(*e); });
}
}  // namespace

bool onPlaybackPath(const Device& d, const AltSetting& a, uint8_t control, uint8_t id) {
    const Entity* const unit = find(d, control, id);
    bool whole = true;
    if (!unit || !playsInto(d, a, upstream(d, unit, whole))) return false;
    return std::any_of(d.entities.begin(), d.entities.end(), [&](const Entity& e) {
        if (e.kind != Entity::Output || e.usb()) return false;
        const Path p = upstream(d, &e, whole);
        return std::find(p.begin(), p.end(), unit) != p.end();
    });
}

std::vector<OutputVolume> playbackVolumes(const Device& d, const AltSetting& a) {
    struct Candidate { FeatureUnit unit; const Entity* entity; int serves = 0; bool playback = false, capture = false; };
    std::vector<Candidate> all;
    // Una salida analógica que suena sin que la gobierne ninguna, o que no se sabe si suena: con un volumen que no la baja, quien
    // tenga los audífonos ahí los oiría a tope con la barra casi abajo.
    bool whole = true, reached = false, loose = false, captures = std::any_of(d.alts.begin(), d.alts.end(), [](const AltSetting& x) { return !x.hasData; });
    std::vector<const Entity*> plays;   // las salidas a las que llega la música
    std::vector<Path> analog;
    for (const FeatureUnit& f : d.featureUnits) if (f.coversVolume(a.channels, d.uac2)) all.push_back({f, find(d, f.control, f.id)});
    for (const Entity& e : d.entities) {
        if (e.kind == Entity::Input) captures |= !e.usb();
        if (e.kind != Entity::Output) continue;
        captures |= e.usb();
        bool known = true, ignored = true;
        const Path p = upstream(d, &e, known);
        for (Candidate& c : all) {
            if (std::find(p.begin(), p.end(), c.entity) == p.end()) continue;
            if (e.usb()) { c.capture = true; continue; }
            c.playback = true;
            c.serves += playsInto(d, a, upstream(d, c.entity, ignored));
        }
        if (e.usb()) continue;
        whole &= known;
        if (!e.digital()) analog.push_back(p);
        if (playsInto(d, a, p)) { reached = true; plays.push_back(&e); }
        else loose |= !known && !e.digital();
    }
    std::vector<OutputVolume> out;
    std::stable_sort(all.begin(), all.end(), [](const Candidate& x, const Candidate& y) { return x.serves > y.serves; });
    for (const Entity* e : plays) {
        OutputVolume o{!e->digital(), {}};
        bool ignored = true;
        // La gobierna una si sin ella no llega música. Con un mezclador o un selector puede llegar también por otro lado.
        for (const Candidate& c : all) if (!playsInto(d, a, upstream(d, e, ignored, c.entity))) o.units.push_back(c.unit);
        if (!o.units.empty()) out.push_back(std::move(o));
        else if (o.analog) return {};
    }
    if (!out.empty()) return loose ? std::vector<OutputVolume>{} : out;
    if (reached && whole) return {};

    // El recorrido no se puede seguir entero. Se descartan las que con lo que hay ya se ve que son de la captura: van solo hacia el
    // teléfono, o solo les llega un micrófono. Vale si queda una y, en un DAC que además captura, si algo la ata a la reproducción.
    int left = 0;
    for (const Candidate& c : all) {
        bool ignored = true;
        const Path p = upstream(d, c.entity, ignored);
        const bool fromUsb = std::any_of(p.begin(), p.end(), [](const Entity* e) { return usbInput(*e); }),
                   fromMic = std::any_of(p.begin(), p.end(), [](const Entity* e) { return e->kind == Entity::Input && !e->usb(); });
        if ((c.capture && !c.playback) || (fromMic && !fromUsb)) continue;
        ++left;
        const bool all = analog.size() < 2 || std::all_of(analog.begin(), analog.end(), [&](const Path& x) { return std::find(x.begin(), x.end(), c.entity) != x.end(); });
        if (all && (!captures || c.playback || fromUsb)) out.push_back({true, {c.unit}});
    }
    if (left != 1) out.clear();
    return out;
}

}  // namespace nimbeat::usb
