#include "output/UsbDescriptors.h"

namespace nimbeat::usb {

namespace {
uint16_t le16(const uint8_t* p) { return (uint16_t)(p[0] | (p[1] << 8)); }
uint32_t le24(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16); }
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
                        cur->interface = ifNum; cur->alt = ifAlt; cur->uac2 = ifUac2;
                    }
                }
                break;
            case 0x24:  // CS_INTERFACE
                if (ifClass != 1 || len < 3) break;
                if (ifSub == 1) {
                    const uint8_t sub = p[2];
                    if (ifUac2) {
                        if (sub == 0x02 && len >= 8) dev.inputTerminals.push_back({p[3], le16(p + 4), p[7]});
                        else if (sub == 0x0A && len >= 5) dev.clocks.push_back({p[3], 0x0A, {}, p[4]});
                        else if (sub == 0x0B && len >= 5) {
                            ClockEntity c{p[3], 0x0B, {}, 0};
                            for (int k = 0; k < p[4] && 5 + k < len; ++k) c.sources.push_back(p[5 + k]);
                            dev.clocks.push_back(c);
                        } else if (sub == 0x0C && len >= 5) dev.clocks.push_back({p[3], 0x0C, {p[4]}, 0});
                        else if (sub == 0x06 && len >= 10) {
                            FeatureUnit fu{p[3], {}};
                            for (size_t k = 5; k + 4 <= (size_t)len - 1; k += 4) fu.controls.push_back(le32(p + k));
                            dev.featureUnits.push_back(fu);
                        }
                    } else {
                        if (sub == 0x02 && len >= 6) dev.inputTerminals.push_back({p[3], le16(p + 4), 0});
                        else if (sub == 0x06 && len >= 7 && p[5] > 0) {
                            FeatureUnit fu{p[3], {}};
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

}  // namespace nimbeat::usb
