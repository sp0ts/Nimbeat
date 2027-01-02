#define INITGUID
#include "output/WasapiOutput.h"
#include <windows.h>
#include <audioclient.h>
#include <avrt.h>
#include <functiondiscoverykeys_devpkey.h>
#include <ksmedia.h>
#include <mmdeviceapi.h>
#include <devicetopology.h>
#include <endpointvolume.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstring>
#include <mutex>
#include "core/Json.h"
#include "core/Log.h"

namespace nimbeat {

namespace {

constexpr uint32_t kRates[] = {44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000};

// Puntero COM que se suelta solo.
template <typename T>
class Com {
public:
    Com() = default;
    Com(const Com&) = delete;
    Com& operator=(const Com&) = delete;
    Com(Com&& o) noexcept : p_(o.p_) { o.p_ = nullptr; }
    ~Com() { reset(); }
    void reset() { if (p_) p_->Release(); p_ = nullptr; }
    T** out() { reset(); return &p_; }
    void** outVoid() { return reinterpret_cast<void**>(out()); }
    T* operator->() const { return p_; }
    explicit operator bool() const { return p_ != nullptr; }
private:
    T* p_ = nullptr;
};

// COM en el hilo que llama. Si el hilo ya lo usa de otra forma (el de la interfaz), sirve igual.
// Una vez usado, COM sigue encendido hasta que la app termina: si se apaga al soltarlo el último hilo, Windows puede
// estar avisando todavía de un dispositivo que se conectó o se fue, y la app se cierra.
class ComScope {
public:
    ComScope() : hr_(CoInitializeEx(nullptr, COINIT_MULTITHREADED)) {
        static const bool kept = [] { CO_MTA_USAGE_COOKIE c; return SUCCEEDED(CoIncrementMTAUsage(&c)); }();
        (void)kept;
    }
    ~ComScope() { if (SUCCEEDED(hr_)) CoUninitialize(); }
private:
    HRESULT hr_;
};

std::string utf8(const wchar_t* w) {
    if (!w) return "";
    const int n = WideCharToMultiByte(CP_UTF8, 0, w, -1, nullptr, 0, nullptr, nullptr);
    std::string s(n > 0 ? n - 1 : 0, '\0');
    if (n > 1) WideCharToMultiByte(CP_UTF8, 0, w, -1, s.data(), n, nullptr, nullptr);
    return s;
}

std::wstring wide(const std::string& s) {
    const int n = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, nullptr, 0);
    std::wstring w(n > 0 ? n - 1 : 0, L'\0');
    if (n > 1) MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, w.data(), n);
    return w;
}

std::string idOf(IMMDevice* d) {
    LPWSTR id = nullptr;
    if (FAILED(d->GetId(&id))) return "";
    std::string s = utf8(id);
    CoTaskMemFree(id);
    return s;
}

// Dos datos que MinGW no trae con nombre: por dónde está conectado («USB», «BTHENUM»…) y qué forma tiene (EndpointFormFactor).
constexpr PROPERTYKEY kBus = {{0xa45c254e, 0xdf1c, 0x4efd, {0x80, 0x20, 0x67, 0xd1, 0x46, 0xa8, 0x50, 0xe0}}, 24};
constexpr PROPERTYKEY kForm = {{0x1da5d803, 0xd492, 0x4edd, {0x8c, 0x23, 0xe0, 0xc0, 0xff, 0xee, 0x7f, 0x0e}}, 0};

struct About { std::string name, bus, form = "other"; uint32_t vid = 0, pid = 0; };

std::string textOfKey(Com<IPropertyStore>& props, const PROPERTYKEY& key) {
    PROPVARIANT v;
    PropVariantInit(&v);
    std::string s;
    if (SUCCEEDED(props->GetValue(key, &v)) && v.vt == VT_LPWSTR) s = utf8(v.pwszVal);
    PropVariantClear(&v);
    return s;
}

std::string nameOf(IMMDevice* d) {
    Com<IPropertyStore> props;
    return FAILED(d->OpenPropertyStore(STGM_READ, props.out())) ? "" : textOfKey(props, PKEY_Device_FriendlyName);
}

// El fabricante y el modelo de un aparato USB salen de la ruta del aparato al que está conectada la salida:
// {2}.\\?\usb#vid_2972&pid_0047&mi_00#… Son los mismos en cualquier puerto, y con ellos se recuerdan sus ajustes.
void usbIds(IMMDevice* d, About& about) {
    Com<IDeviceTopology> topology;
    Com<IConnector> connector;
    LPWSTR path = nullptr;
    if (FAILED(d->Activate(__uuidof(IDeviceTopology), CLSCTX_ALL, nullptr, topology.outVoid())) || FAILED(topology->GetConnector(0, connector.out())) ||
        FAILED(connector->GetDeviceIdConnectedTo(&path)) || !path) return;
    std::string s = utf8(path);
    CoTaskMemFree(path);
    for (char& c : s) c = (char)tolower((unsigned char)c);
    const size_t vid = s.find("vid_"), pid = s.find("pid_");
    if (vid != std::string::npos) about.vid = (uint32_t)strtoul(s.substr(vid + 4, 4).c_str(), nullptr, 16);
    if (pid != std::string::npos) about.pid = (uint32_t)strtoul(s.substr(pid + 4, 4).c_str(), nullptr, 16);
}

About about(IMMDevice* d) {
    About a;
    Com<IPropertyStore> props;
    if (FAILED(d->OpenPropertyStore(STGM_READ, props.out()))) return a;
    a.name = textOfKey(props, PKEY_Device_FriendlyName);
    a.bus = textOfKey(props, kBus);
    PROPVARIANT v;
    PropVariantInit(&v);
    if (SUCCEEDED(props->GetValue(kForm, &v)) && v.vt == VT_UI4) {
        switch (v.ulVal) {   // EndpointFormFactor
            case 1: a.form = "speakers"; break;
            case 2: a.form = "line"; break;
            case 3: a.form = "headphones"; break;
            case 5: a.form = "headset"; break;
            case 7: case 8: a.form = "spdif"; break;
            case 9: a.form = "hdmi"; break;
            default: break;
        }
    }
    PropVariantClear(&v);
    if (a.bus == "USB") usbIds(d, a);
    return a;
}

HRESULT enumerator(Com<IMMDeviceEnumerator>& e) {
    return CoCreateInstance(__uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL, __uuidof(IMMDeviceEnumerator), e.outVoid());
}

HRESULT openDevice(const std::string& id, Com<IMMDevice>& device) {
    Com<IMMDeviceEnumerator> e;
    const HRESULT hr = enumerator(e);
    if (FAILED(hr)) return hr;
    return id.empty() ? e->GetDefaultAudioEndpoint(eRender, eMultimedia, device.out()) : e->GetDevice(wide(id).c_str(), device.out());
}

HRESULT activate(Com<IMMDevice>& device, Com<IAudioClient>& client) {
    return device->Activate(__uuidof(IAudioClient), CLSCTX_ALL, nullptr, client.outVoid());
}

// Formatos de cable en exclusivo.
struct Layout { Container container; uint32_t bits; const char* name; };
// Con las mismas muestras, el que menos ocupa primero. Un formato más ancho lleva todo lo de uno más angosto, con ceros detrás: si el
// driver dice que acepta uno y después no lo abre, se prueba el que sigue. Nunca uno más angosto: eso quita bits (D-292).
constexpr Layout kLayouts[] = {{Container::S16, 16, "PCM 16"}, {Container::S24Packed, 24, "PCM 24"}, {Container::S32, 24, "PCM 24 en 32"}, {Container::S32, 32, "PCM 32"}};

WAVEFORMATEXTENSIBLE waveFormat(uint32_t rate, const Layout& l) {
    WAVEFORMATEXTENSIBLE f{};
    f.Format.wFormatTag = WAVE_FORMAT_EXTENSIBLE;
    f.Format.nChannels = 2;
    f.Format.nSamplesPerSec = rate;
    f.Format.wBitsPerSample = (WORD)(containerBytes(l.container) * 8);
    f.Format.nBlockAlign = (WORD)(2 * containerBytes(l.container));
    f.Format.nAvgBytesPerSec = rate * f.Format.nBlockAlign;
    f.Format.cbSize = sizeof(WAVEFORMATEXTENSIBLE) - sizeof(WAVEFORMATEX);
    f.Samples.wValidBitsPerSample = (WORD)l.bits;
    f.dwChannelMask = KSAUDIO_SPEAKER_STEREO;
    f.SubFormat = KSDATAFORMAT_SUBTYPE_PCM;
    return f;
}

HRESULT supportsExclusive(Com<IAudioClient>& client, uint32_t rate, const Layout& l) {
    const WAVEFORMATEXTENSIBLE f = waveFormat(rate, l);
    return client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, &f.Format, nullptr);
}

constexpr HRESULT kTimeout = HRESULT_FROM_WIN32(ERROR_TIMEOUT), kCancelled = HRESULT_FROM_WIN32(ERROR_CANCELLED);

const char* reasonOf(HRESULT hr) {
    switch (hr) {
        case AUDCLNT_E_DEVICE_IN_USE: return "busy";
        case AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED: return "forbidden";
        case AUDCLNT_E_UNSUPPORTED_FORMAT: return "format";
        case AUDCLNT_E_DEVICE_INVALIDATED:
        case AUDCLNT_E_RESOURCES_INVALIDATED:
        case HRESULT_FROM_WIN32(ERROR_NOT_FOUND): return "gone";
        case kTimeout: return "timeout";
        case kCancelled: return "cancelled";
        default: return "error";
    }
}

std::string codeOf(HRESULT hr) {
    char code[16];
    snprintf(code, sizeof code, "0x%08lX", (unsigned long)hr);
    return code;
}

std::string textOf(HRESULT hr, const std::string& step) {
    const std::string reason = reasonOf(hr);
    if (reason == "busy") return "Otra app está usando el dispositivo en modo exclusivo.";
    if (reason == "forbidden") return "Windows no permite el modo exclusivo en este dispositivo: se activa en sus propiedades de sonido.";
    if (reason == "format") return "El dispositivo no acepta el formato de esta canción en modo exclusivo.";
    if (reason == "gone") return "El dispositivo de audio ya no está conectado.";
    if (reason == "timeout") return "El dispositivo de audio no respondió.";
    if (reason == "cancelled") return "Se canceló.";
    return "WASAPI: " + step + " (" + codeOf(hr) + ").";
}

// Hace algo que puede no volver nunca (un driver colgado) en otro hilo, y lo espera hasta ms. false: se dejó de esperar; ese hilo
// termina solo cuando el driver lo suelta, y lo que traía se pierde.
template <typename T, typename Work>
bool within(int ms, const Engine* engine, T& result, Work work) {
    struct Late { std::mutex mu; std::condition_variable ready; bool done = false; T value{}; };
    auto late = std::make_shared<Late>();
    std::thread([late, work = std::move(work)]() mutable {
        T value{};
        { ComScope com; work(value); }
        std::lock_guard<std::mutex> g(late->mu);
        late->value = std::move(value);
        late->done = true;
        late->ready.notify_all();
    }).detach();
    std::unique_lock<std::mutex> g(late->mu);
    for (int waited = 0; !late->done && waited < ms && !(engine && engine->leaving()); waited += 20) late->ready.wait_for(g, std::chrono::milliseconds(20));
    if (!late->done) return false;
    result = std::move(late->value);
    return true;
}

constexpr int kAskMs = 4000, kOpenMs = 10000, kStopMs = 3000;

struct MixFormat {
    WAVEFORMATEX* f = nullptr;
    ~MixFormat() { CoTaskMemFree(f); }
    bool isFloat() const {
        if (f->wBitsPerSample != 32) return false;
        if (f->wFormatTag == WAVE_FORMAT_IEEE_FLOAT) return true;
        return f->wFormatTag == WAVE_FORMAT_EXTENSIBLE &&
               IsEqualGUID(reinterpret_cast<const WAVEFORMATEXTENSIBLE*>(f)->SubFormat, KSDATAFORMAT_SUBTYPE_IEEE_FLOAT);
    }
};

}  // namespace

std::string wasapiDevicesJson() {
    std::string all;
    const bool answered = within(kAskMs, nullptr, all, [](std::string& out) {
        Json j;
        j.begin().beginArray("devices");
        Com<IMMDeviceEnumerator> e;
        Com<IMMDeviceCollection> list;
        if (SUCCEEDED(enumerator(e)) && SUCCEEDED(e->EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE, list.out()))) {
            Com<IMMDevice> def;
            const std::string defId = SUCCEEDED(e->GetDefaultAudioEndpoint(eRender, eMultimedia, def.out())) ? idOf(def.operator->()) : "";
            UINT n = 0;
            list->GetCount(&n);
            for (UINT i = 0; i < n; ++i) {
                Com<IMMDevice> d;
                if (FAILED(list->Item(i, d.out()))) continue;
                const std::string id = idOf(d.operator->());
                const About a = about(d.operator->());
                j.beginItem().str("id", id).str("name", a.name).boolean("default", id == defId).str("bus", a.bus).str("form", a.form);
                if (a.vid) j.num("vid", a.vid).num("pid", a.pid);
                j.end();
            }
        }
        j.endArray().end();
        out = j.text();
    });
    return answered ? all : "{\"devices\":[],\"error\":\"Windows no respondió qué salidas de audio hay.\",\"reason\":\"timeout\"}";
}

std::string wasapiDefault() {
    std::string id;
    within(kAskMs, nullptr, id, [](std::string& out) {
        Com<IMMDevice> d;
        if (SUCCEEDED(openDevice("", d))) out = idOf(d.operator->());
    });
    return id;
}

namespace {

struct Asked { HRESULT hr = S_OK; const char* step = ""; WasapiCaps caps; };

void ask(const std::string& id, WasapiMode mode, Asked& a) {
    Com<IMMDevice> device;
    Com<IAudioClient> client;
    a.step = "no se pudo abrir el dispositivo";
    if (FAILED(a.hr = openDevice(id, device)) || FAILED(a.hr = activate(device, client))) return;
    a.caps.id = idOf(device.operator->());
    a.caps.name = nameOf(device.operator->());
    if (mode == WasapiMode::Shared) {
        MixFormat mix;
        a.step = "no se pudo leer el formato del mezclador";
        if (SUCCEEDED(a.hr = client->GetMixFormat(&mix.f))) a.caps.rates.push_back(mix.f->nSamplesPerSec);
        return;
    }
    HRESULT why = AUDCLNT_E_UNSUPPORTED_FORMAT;
    for (uint32_t rate : kRates) {
        uint32_t last = 0;
        for (const Layout& l : kLayouts) {
            if (l.bits == last) continue;   // 24 en 3 bytes y en 4 son la misma cantidad de bits
            const HRESULT hr = supportsExclusive(client, rate, l);
            if (hr == S_OK) { a.caps.formats.push_back({rate, l.bits}); last = l.bits; }
            else if (hr == AUDCLNT_E_DEVICE_IN_USE || hr == AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED || hr == AUDCLNT_E_DEVICE_INVALIDATED) why = hr;
        }
        if (last) a.caps.rates.push_back(rate);
    }
    a.step = "sin formatos en exclusivo";
    a.hr = a.caps.formats.empty() ? why : S_OK;
}

}  // namespace

bool wasapiCaps(const std::string& id, WasapiMode mode, WasapiCaps& caps, std::string& error, std::string& reason, const Engine* engine) {
    Asked a;
    if (!within(kAskMs, engine, a, [id, mode](Asked& out) { ask(id, mode, out); })) a.hr = engine && engine->leaving() ? kCancelled : kTimeout;
    if (SUCCEEDED(a.hr)) { caps = std::move(a.caps); return true; }
    error = id.empty() && a.hr == HRESULT_FROM_WIN32(ERROR_NOT_FOUND) ? "Windows no tiene ningún dispositivo de audio." : textOf(a.hr, a.step);
    reason = reasonOf(a.hr);
    return false;
}

// ---------------------------------------------------------------- volumen del dispositivo

namespace {

HRESULT volumeOf(const std::string& id, Com<IAudioEndpointVolume>& volume) {
    Com<IMMDevice> device;
    const HRESULT hr = openDevice(id, device);
    return FAILED(hr) ? hr : device->Activate(__uuidof(IAudioEndpointVolume), CLSCTX_ALL, nullptr, volume.outVoid());
}

}  // namespace

std::string wasapiVolumeJson(const std::string& id) {
    std::string answer;
    const bool answered = within(kAskMs, nullptr, answer, [id](std::string& out) {
        Com<IAudioEndpointVolume> v;
        float least = 0, most = 0, step = 0, now = 0;
        DWORD hardware = 0;
        BOOL muted = FALSE;
        HRESULT hr;
        Json j;
        if (FAILED(hr = volumeOf(id, v)) || FAILED(hr = v->GetVolumeRange(&least, &most, &step)) || FAILED(hr = v->GetMasterVolumeLevel(&now))) {
            j.begin().str("error", textOf(hr, "no se pudo leer el volumen")).str("reason", reasonOf(hr)).end();
        } else {
            v->QueryHardwareSupport(&hardware);
            v->GetMute(&muted);
            j.begin().boolean("hardware", (hardware & ENDPOINT_HARDWARE_SUPPORT_VOLUME) && most > least).num("minDb", (double)least).num("maxDb", (double)most)
                .num("stepDb", (double)step).num("db", (double)now).boolean("muted", muted).end();
        }
        out = j.text();
    });
    return answered ? answer : "{\"error\":\"El dispositivo de audio no respondió.\",\"reason\":\"timeout\"}";
}

bool wasapiSetVolume(const std::string& id, double db) {
    bool ok = false;
    within(kAskMs, nullptr, ok, [id, db](bool& out) {
        Com<IAudioEndpointVolume> v;
        float least = 0, most = 0, step = 0, now = 0;
        if (FAILED(volumeOf(id, v)) || FAILED(v->GetVolumeRange(&least, &most, &step))) return;
        const float wanted = std::clamp((float)db, least, std::min(most, 0.0f) > least ? std::min(most, 0.0f) : most);
        if (FAILED(v->SetMasterVolumeLevel(wanted, nullptr)) || FAILED(v->GetMasterVolumeLevel(&now))) return;
        out = now <= wanted + std::max(1.0f, step);   // más bajo de lo pedido no es un peligro
    });
    return ok;
}

// ---------------------------------------------------------------- avisos de dispositivos

namespace {

std::atomic<uint32_t> changes{0};

// Uno solo, que vive lo que la app. Windows no recibe órdenes desde aquí: esto corre en un hilo suyo y lo trabaría.
class Watcher final : public IMMNotificationClient {
public:
    ULONG STDMETHODCALLTYPE AddRef() override { return 2; }
    ULONG STDMETHODCALLTYPE Release() override { return 1; }
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (iid != __uuidof(IUnknown) && iid != __uuidof(IMMNotificationClient)) { *out = nullptr; return E_NOINTERFACE; }
        *out = static_cast<IMMNotificationClient*>(this);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnDeviceStateChanged(LPCWSTR id, DWORD state) override { return tell(state == DEVICE_STATE_ACTIVE ? 0 : 1, id); }
    HRESULT STDMETHODCALLTYPE OnDeviceAdded(LPCWSTR) override { return S_OK; }   // después llega el cambio de estado
    HRESULT STDMETHODCALLTYPE OnDeviceRemoved(LPCWSTR id) override { return tell(1, id); }
    HRESULT STDMETHODCALLTYPE OnDefaultDeviceChanged(EDataFlow flow, ERole role, LPCWSTR id) override { return flow == eRender && role == eMultimedia ? tell(2, id) : S_OK; }
    HRESULT STDMETHODCALLTYPE OnPropertyValueChanged(LPCWSTR, const PROPERTYKEY) override { changes++; return S_OK; }

    bool set(DeviceEvent event, void* ctx) {
        {
            std::lock_guard<std::mutex> g(mu_);
            event_ = event;
            ctx_ = ctx;
        }
        if (!event || registered_) return true;
        bool ok = false;
        within(kAskMs, nullptr, ok, [this](bool& out) {
            Com<IMMDeviceEnumerator> e;
            out = SUCCEEDED(enumerator(e)) && SUCCEEDED(e->RegisterEndpointNotificationCallback(this));
            if (out) keep_ = new Com<IMMDeviceEnumerator>(std::move(e));   // se queda: si se suelta, los avisos se cortan
        });
        return registered_ = ok;
    }

private:
    HRESULT tell(int what, LPCWSTR id) {
        changes++;
        const std::string s = utf8(id);
        std::lock_guard<std::mutex> g(mu_);
        if (event_) event_(ctx_, what, s.c_str());
        return S_OK;
    }
    std::mutex mu_;
    DeviceEvent event_ = nullptr;
    void* ctx_ = nullptr;
    bool registered_ = false;
    Com<IMMDeviceEnumerator>* keep_ = nullptr;
};

}  // namespace

bool wasapiWatch(DeviceEvent event, void* ctx) {
    static auto* watcher = new Watcher();   // nunca se destruye: Windows puede llamarlo hasta el último momento
    return watcher->set(event, ctx);
}

uint32_t wasapiChanges() { return changes.load(); }

// ---------------------------------------------------------------- la salida

struct WasapiOutput::Line {
    std::string id, name;
    WasapiMode mode = WasapiMode::Shared;
    WireFormat wire;
    HANDLE wake = CreateEventW(nullptr, FALSE, FALSE, nullptr);    // Windows pide audio, o hay que detenerse
    HANDLE ready = CreateEventW(nullptr, TRUE, FALSE, nullptr);    // abrió, o falló y terminó
    HANDLE over = CreateEventW(nullptr, TRUE, FALSE, nullptr);     // el hilo ya no toca el dispositivo
    ~Line() { CloseHandle(wake); CloseHandle(ready); CloseHandle(over); }

    std::mutex use;            // del motor: solo compite con abandonar el hilo
    Engine* engine = nullptr;  // nullptr: el hilo quedó solo
    std::atomic<const char*> stage{"open"};
    std::atomic<const char*> step{""};   // lo mismo, para el mensaje
    void at(const char* s, const char* text) { stage = s; step = text; }

    // Los fija el hilo antes de avisar que abrió.
    uint32_t rate = 0, channels = 0, bits = 0, bufferFrames = 0;
    const char* format = "";
    std::atomic<bool> running{true}, opened{false}, finished{false}, disconnected{false};
    std::atomic<int32_t> result{0};
    std::atomic<int64_t> latency{0};
    std::atomic<double> measuredRate{0};   // frecuencia real del dispositivo según su reloj (0: midiendo)
    std::atomic<uint64_t> late{0};         // veces que el búfer se pidió tarde
};

WasapiOutput::WasapiOutput(const WasapiCaps& device, WasapiMode mode) : line_(std::make_shared<Line>()) {
    line_->id = device.id;
    line_->name = device.name;
    line_->mode = mode;
}

bool WasapiOutput::start(Engine* engine, std::string& error, std::string& reason) {
    Line& l = *line_;
    l.engine = engine;
    l.wire = engine->wire();
    thread_ = std::thread(&WasapiOutput::loop, line_);
    bool answered = false;
    for (int waited = 0; !answered && waited < kOpenMs && !engine->leaving(); waited += 20) answered = WaitForSingleObject(l.ready, 20) == WAIT_OBJECT_0;
    if (answered && l.opened) return true;
    const HRESULT hr = answered ? (HRESULT)l.result.load() : engine->leaving() ? kCancelled : kTimeout;
    error = textOf(hr, l.step.load());
    reason = reasonOf(hr);
    stop();
    return false;
}

void WasapiOutput::stop() {
    if (!thread_.joinable()) return;
    line_->running = false;
    SetEvent(line_->wake);
    if (WaitForSingleObject(line_->over, kStopMs) == WAIT_OBJECT_0) thread_.join();
    else abandon();
}

// El driver no suelta al hilo. Se le quita el motor, que va a cambiar de canción o a cerrarse, y se lo deja.
void WasapiOutput::abandon() {
    LOGE("El dispositivo de audio no terminó de cerrarse (%s): se deja", line_->stage.load());
    { std::lock_guard<std::mutex> g(line_->use); line_->engine = nullptr; }
    thread_.detach();
}

int64_t WasapiOutput::latencyFrames() const { return line_->latency.load(); }

void WasapiOutput::loop(std::shared_ptr<Line> line) {
    Line& l = *line;
    {
        ComScope com;
        const HRESULT hr = run(l);
        l.result = hr;
        if (FAILED(hr)) {
            LOGE("%s", textOf(hr, l.step.load()).c_str());
            if (!strcmp(reasonOf(hr), "gone")) l.disconnected = true;
        }
    }
    l.running = false;
    SetEvent(l.ready);
    SetEvent(l.over);
}

int32_t WasapiOutput::run(Line& l) {
    Com<IMMDevice> device;
    Com<IAudioClient> client;
    Com<IAudioRenderClient> render;
    Com<IAudioClock> clock;
    HRESULT hr;
    l.at("open", "no se pudo abrir el dispositivo");
    if (FAILED(hr = openDevice(l.id, device)) || FAILED(hr = activate(device, client))) return hr;

    const WireFormat& w = l.wire;
    const bool exclusive = l.mode == WasapiMode::Exclusive;
    l.rate = w.sampleRate;
    Container container = Container::Float;
    UINT32 frames = 0;
    if (exclusive) {
        l.at("exclusive", "no se pudo iniciar el modo exclusivo");
        REFERENCE_TIME usual = 0, least = 0;
        client->GetDevicePeriod(&usual, &least);
        hr = AUDCLNT_E_UNSUPPORTED_FORMAT;
        bool done = false;
        const uint32_t bits = w.dop ? 24 : w.cableBits;   // los que eligió el motor junto con la frecuencia (D-292)
        for (const Layout& f : kLayouts) {
            if (done || f.bits < bits || !l.running) continue;
            const HRESULT ok = supportsExclusive(client, l.rate, f);
            if (ok != S_OK) { if (FAILED(ok) && ok != AUDCLNT_E_UNSUPPORTED_FORMAT) hr = ok; continue; }
            const WAVEFORMATEXTENSIBLE wave = waveFormat(l.rate, f);
            // 30 ms dan margen; si el driver no los acepta, su periodo de siempre.
            for (REFERENCE_TIME period : {std::max<REFERENCE_TIME>(usual, 300000), usual}) {
                hr = client->Initialize(AUDCLNT_SHAREMODE_EXCLUSIVE, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, period, period, &wave.Format, nullptr);
                if (hr == AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED && SUCCEEDED(client->GetBufferSize(&frames))) {
                    // El driver pide un tamaño alineado: se vuelve a abrir con el que propone.
                    period = (REFERENCE_TIME)std::llround(1e7 * frames / l.rate);
                    client.reset();
                    if (FAILED(hr = activate(device, client))) return hr;
                    hr = client->Initialize(AUDCLNT_SHAREMODE_EXCLUSIVE, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, period, period, &wave.Format, nullptr);
                }
                if (SUCCEEDED(hr)) { done = true; break; }
                const HRESULT failed = hr;
                client.reset();   // un Initialize fallido no se puede repetir en el mismo cliente
                if (FAILED(hr = activate(device, client))) return hr;
                hr = failed;
            }
            if (done) { container = f.container; l.bits = f.bits; l.format = f.name; }
        }
        if (!done) return FAILED(hr) ? hr : AUDCLNT_E_UNSUPPORTED_FORMAT;
        l.channels = 2;
    } else {
        l.at("shared", "no se pudo iniciar el modo compartido");
        MixFormat mix;
        if (FAILED(hr = client->GetMixFormat(&mix.f))) return hr;
        if (!mix.isFloat() || mix.f->nSamplesPerSec != l.rate || mix.f->nChannels == 0) return AUDCLNT_E_UNSUPPORTED_FORMAT;
        if (FAILED(hr = client->Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, 1000000, 0, mix.f, nullptr))) return hr;
        l.channels = mix.f->nChannels;
        l.bits = 24;   // float de 32: 24 bits exactos
        l.format = "float";
    }
    l.at("buffer", "no se pudo preparar el búfer");
    if (FAILED(hr = client->GetBufferSize(&frames)) || FAILED(hr = client->SetEventHandle(l.wake)) ||
        FAILED(hr = client->GetService(__uuidof(IAudioRenderClient), render.outVoid()))) return hr;
    UINT64 clockHz = 0;
    if (SUCCEEDED(client->GetService(__uuidof(IAudioClock), clock.outVoid()))) clock->GetFrequency(&clockHz);
    l.bufferFrames = frames;
    {
        std::lock_guard<std::mutex> g(l.use);
        if (!l.engine) return kCancelled;
        l.engine->setOutputBits(l.bits, exclusive ? l.bits : 0);   // en exclusivo, lo que no quepa se redondea con dither y la ruta lo dice (D-292)
    }

    std::vector<int32_t> wire((size_t)frames * 2);
    std::vector<float> stereo(exclusive ? 0 : (size_t)frames * 2);
    int64_t written = 0;
    bool musicOver = false;
    auto fill = [&](UINT32 n, size_t& real) -> HRESULT {
        BYTE* dst = nullptr;
        const HRESULT r = render->GetBuffer(n, &dst);
        if (FAILED(r)) return r;
        {
            std::lock_guard<std::mutex> g(l.use);
            real = l.engine ? l.engine->pull(wire.data(), n) : 0;   // rellena con silencio si falta audio
            musicOver = l.engine && real == 0 && l.engine->finished();
            if (!l.engine) std::fill(wire.begin(), wire.end(), 0);
        }
        if (exclusive || l.channels == 2) {
            convertWire(wire.data(), (size_t)n * 2, container, dst);
        } else {   // el mezclador tiene más canales (o uno): la música va en los frontales
            convertWire(wire.data(), (size_t)n * 2, Container::Float, reinterpret_cast<uint8_t*>(stereo.data()));
            auto* out = reinterpret_cast<float*>(dst);
            for (UINT32 i = 0; i < n; ++i) {
                float* o = out + (size_t)i * l.channels;
                std::fill(o, o + l.channels, 0.0f);
                if (l.channels == 1) o[0] = (stereo[2 * i] + stereo[2 * i + 1]) / 2;
                else { o[0] = stereo[2 * i]; o[1] = stereo[2 * i + 1]; }
            }
        }
        written += n;
        return render->ReleaseBuffer(n, 0);
    };

    DWORD task = 0;
    const HANDLE priority = AvSetMmThreadCharacteristicsW(L"Pro Audio", &task);
    size_t real = 0;
    l.at("start", "no se pudo empezar a reproducir");
    hr = l.running ? fill(frames, real) : kCancelled;
    if (SUCCEEDED(hr)) hr = client->Start();
    if (FAILED(hr)) { if (priority) AvRevertMmThreadCharacteristics(priority); return hr; }
    l.opened = true;
    SetEvent(l.ready);

    UINT64 firstPos = 0, firstAt = 0;
    int64_t drainUntil = -1;   // terminó la música: hasta dónde hay que dejar sonar lo que queda en el búfer
    l.at("play", "se cortó la reproducción");
    while (l.running) {
        if (WaitForSingleObject(l.wake, 2000) != WAIT_OBJECT_0) { hr = kTimeout; break; }
        if (!l.running) break;
        UINT32 n = frames;
        if (!exclusive) {
            UINT32 waiting = 0;
            if (FAILED(hr = client->GetCurrentPadding(&waiting))) break;
            n = frames - waiting;
            if (n == 0) continue;
            if (waiting == 0) l.late++;
        }
        if (FAILED(hr = fill(n, real))) break;
        UINT64 pos = 0, at = 0;
        if (clockHz && SUCCEEDED(clock->GetPosition(&pos, &at))) {
            const int64_t played = (int64_t)((double)pos * l.rate / clockHz);
            l.latency = std::max<int64_t>(0, written - played);
            if (firstAt == 0) { if (played > l.rate / 2) { firstPos = pos; firstAt = at; } }   // el arranque no cuenta
            else if (at - firstAt > 10000000) l.measuredRate = (double)(pos - firstPos) / clockHz * l.rate / ((at - firstAt) * 1e-7);
            if (exclusive && played > written) l.late++;
        } else {
            l.latency = frames;
        }
        if (drainUntil < 0) {
            if (musicOver) drainUntil = written;
        } else if (written - l.latency >= drainUntil || written - drainUntil >= 4 * (int64_t)frames) {
            l.latency = 0;   // ya sonó todo
            l.finished = true;
            break;
        }
    }
    client->Stop();
    if (priority) AvRevertMmThreadCharacteristics(priority);
    return SUCCEEDED(hr) ? S_OK : hr;
}

std::string WasapiOutput::statsJson() const {
    const Line& l = *line_;
    const HRESULT hr = l.result.load();
    Json j;
    j.begin().str("kind", l.mode == WasapiMode::Exclusive ? "exclusive" : "shared").str("deviceId", l.id).str("device", l.name)
        .boolean("running", l.running.load()).boolean("finished", l.finished.load()).boolean("disconnected", l.disconnected.load()).boolean("died", FAILED(hr))
        .num("sampleRate", l.rate).num("channels", l.channels).num("bits", l.bits).str("format", l.format)
        .num("bufferMs", l.rate ? 1000.0 * l.bufferFrames / l.rate : 0).num("measuredRate", l.measuredRate.load())
        .num("late", (unsigned long long)l.late.load());
    if (FAILED(hr)) j.str("stage", l.stage.load()).str("code", codeOf(hr)).str("error", textOf(hr, l.step.load())).str("reason", reasonOf(hr));
    j.end();
    return j.text();
}

}  // namespace nimbeat
