import re,sys
src=open('/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp').read()
i=src.index('int main() {\n    printf("Pruebas del motor')
s=src[:i]
# base/new compat
s=s.replace('''    c.dac = true;
    c.formats = usb.pcmFormats(way.alt);
    c.reduceBits = way.reduce || way.alt >= 0;   // como nativePrepareUsb
''','''#ifndef BASE
    c.dac = true;
    c.formats = usb.pcmFormats(way.alt);
    c.reduceBits = way.reduce || way.alt >= 0;
#else
    c.rates = baseRates(const_cast<UsbAudioOutput&>(usb).reportJson());
#endif
''')
s=s.replace('static OutputCaps capsOf(','''static std::vector<uint32_t> baseRates(const std::string& j) {   // como dacRates() de Player.kt en 5bcde41
    std::set<uint32_t> out; size_t p = j.find("\\"alts\\":[");
    while ((p = j.find("\\"interface\\":", p + 1)) != std::string::npos) {
        size_t e = j.find("\\"interface\\":", p + 1); std::string a = j.substr(p, e == std::string::npos ? e : e - p);
        if (a.find("\\"pcm\\":true") == std::string::npos) continue;
        size_t q = a.find("\\"rates\\":[") + 9; while (a[q] != ']' ) { if (isdigit(a[q])) { char* n; out.insert(strtoul(&a[q], &n, 10)); q = n - a.data(); } else ++q; }
    }
    return {out.begin(), out.end()};
}
static OutputCaps capsOf(''')
s=s.replace('            if (wireFor(e.source(), way.mode, caps).refused) r.error = Engine::refusalJson(e.source(), caps);','''#ifndef BASE
            if (wireFor(e.source(), way.mode, caps).refused) r.error = Engine::refusalJson(e.source(), caps);
#endif''')
s=s.replace('            r.error.clear();\n            r.signals','            r.raw=true; r.error.clear();\n            r.signals')
s=s.replace('struct CableRun {','struct CableRun { bool raw=false; std::vector<uint8_t> sent; int alt=0;')
s=s.replace('            const FakeAlt& a = m.alts[fakeUsb.alt - 1];\n            r.bits','            const FakeAlt& a = m.alts[fakeUsb.alt - 1]; r.alt = fakeUsb.alt;\n            r.bits')
s=s.replace('            usb.stop();\n            const size_t music','            usb.stop(); r.sent = fakeUsb.sent;\n            const size_t music')
# modelos con reloj compartido y rangos
s=s.replace('struct FakeModel { const char* name; std::vector<FakeAlt> alts; bool uac2 = true; };','struct FakeModel { const char* name; std::vector<FakeAlt> alts; bool uac2 = true; bool shared = false; bool cont = false; };')
s=s.replace('0x20 + (int)i, 0x01, 0x01, 0, 0x40 + (int)i,','0x20 + (int)i, 0x01, 0x01, 0, 0x40 + (m.shared ? 0 : (int)i),')
s=s.replace('''            add({8 + 3 * (int)a.rates.size(), 0x24, 2, 1, a.channels, a.subslot, a.bits, (int)a.rates.size()});''','''            if (m.cont) add({14, 0x24, 2, 1, a.channels, a.subslot, a.bits, 0}); else
            add({8 + 3 * (int)a.rates.size(), 0x24, 2, 1, a.channels, a.subslot, a.bits, (int)a.rates.size()});''')
s=s.replace('model->uac2 ? clock.freq[0x40 + alt - 1]','model->uac2 ? clock.freq[0x40 + (model->shared ? 0 : alt - 1)]')
s=s.replace('if (std::find(rates.begin(), rates.end(), f) != rates.end()) {','if (model->cont ? f >= rates[0] && f <= rates[1] : std::find(rates.begin(), rates.end(), f) != rates.end()) {')
s=s.replace('#include <deque>','#include <deque>\n#include <set>\n#include <random>')
s=s.replace('static void testUsbChains() {','#ifndef BASE\nstatic void testUsbChains() {').replace('// Con volumen o ecualizador, una canción a la que le faltan','#endif\n// Con volumen o ecualizador, una canción a la que le faltan')
assert s.count('BASE')==3 and 'r.sent = fakeUsb' in s and 'm.cont) add' in s and 'm.shared ? 0' in s
open(sys.argv[1],'w').write(s+open(sys.argv[2]).read())
