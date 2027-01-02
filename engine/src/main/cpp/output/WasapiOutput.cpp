#define INITGUID
#include "output/WasapiOutput.h"
#include <windows.h>
#include <audioclient.h>
#include <avrt.h>
#include <functiondiscoverykeys_devpkey.h>
#include <ksmedia.h>
#include <mmdeviceapi.h>
#include <algorithm>
#include <cmath>
#include <cstring>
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

std::string nameOf(IMMDevice* d) {
    Com<IPropertyStore> props;
    if (FAILED(d->OpenPropertyStore(STGM_READ, props.out()))) return "";
    PROPVARIANT v;
    PropVariantInit(&v);
    std::string s;
    if (SUCCEEDED(props->GetValue(PKEY_Device_FriendlyName, &v)) && v.vt == VT_LPWSTR) s = utf8(v.pwszVal);
    PropVariantClear(&v);
    return s;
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

// Formatos de cable en exclusivo, del preferido al último recurso.
struct Layout { Container container; uint32_t bits; const char* name; };
constexpr Layout kPcm24 = {Container::S24Packed, 24, "PCM 24"};
constexpr Layout kPcm24in32 = {Container::S32, 24, "PCM 24 en 32"};
constexpr Layout kPcm32 = {Container::S32, 32, "PCM 32"};
constexpr Layout kPcm16 = {Container::S16, 16, "PCM 16"};
// Hasta 24 bits todos los de 24 y 32 llevan la señal intacta. El de 16 queda al final: sin él, el volumen y el
// ecualizador tendrían que redondear a 16 bits aunque el DAC pueda más.
constexpr Layout kUpTo24[] = {kPcm24, kPcm24in32, kPcm32, kPcm16};
constexpr Layout kUpTo32[] = {kPcm32, kPcm24, kPcm24in32, kPcm16};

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

const char* reasonOf(HRESULT hr) {
    switch (hr) {
        case AUDCLNT_E_DEVICE_IN_USE: return "busy";
        case AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED: return "forbidden";
        case AUDCLNT_E_UNSUPPORTED_FORMAT: return "format";
        case AUDCLNT_E_DEVICE_INVALIDATED:
        case HRESULT_FROM_WIN32(ERROR_NOT_FOUND): return "gone";
        default: return "error";
    }
}

std::string textOf(HRESULT hr, const std::string& step) {
    const std::string reason = reasonOf(hr);
    if (reason == "busy") return "Otra app está usando el dispositivo en modo exclusivo.";
    if (reason == "forbidden") return "Windows no permite el modo exclusivo en este dispositivo: se activa en sus propiedades de sonido.";
    if (reason == "format") return "El dispositivo no acepta el formato de esta canción en modo exclusivo.";
    if (reason == "gone") return "El dispositivo de audio ya no está conectado.";
    char code[16];
    snprintf(code, sizeof code, "0x%08lX", (unsigned long)hr);
    return "WASAPI: " + step + " (" + code + ").";
}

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
    ComScope com;
    Json j;
    j.begin().beginArray("devices");
    Com<IMMDeviceEnumerator> e;
    Com<IMMDeviceCollection> all;
    if (SUCCEEDED(enumerator(e)) && SUCCEEDED(e->EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE, all.out()))) {
        Com<IMMDevice> def;
        const std::string defId = SUCCEEDED(e->GetDefaultAudioEndpoint(eRender, eMultimedia, def.out())) ? idOf(def.operator->()) : "";
        UINT n = 0;
        all->GetCount(&n);
        for (UINT i = 0; i < n; ++i) {
            Com<IMMDevice> d;
            if (FAILED(all->Item(i, d.out()))) continue;
            const std::string id = idOf(d.operator->());
            j.beginItem().str("id", id).str("name", nameOf(d.operator->())).boolean("default", id == defId).end();
        }
    }
    j.endArray().end();
    return j.text();
}

bool wasapiCaps(const std::string& id, WasapiMode mode, WasapiCaps& caps, std::string& error, std::string& reason) {
    ComScope com;
    Com<IMMDevice> device;
    Com<IAudioClient> client;
    auto fail = [&](HRESULT hr, const char* step) { error = textOf(hr, step); reason = reasonOf(hr); return false; };
    HRESULT hr = openDevice(id, device);
    if (FAILED(hr)) {
        error = id.empty() ? "Windows no tiene ningún dispositivo de audio." : "El dispositivo de audio ya no está conectado.";
        reason = "gone";
        return false;
    }
    if (FAILED(hr = activate(device, client))) return fail(hr, "no se pudo abrir el dispositivo");
    caps.id = idOf(device.operator->());
    caps.name = nameOf(device.operator->());
    caps.rates.clear();
    caps.dopRates.clear();
    if (mode == WasapiMode::Shared) {
        MixFormat mix;
        if (FAILED(hr = client->GetMixFormat(&mix.f))) return fail(hr, "no se pudo leer el formato del mezclador");
        caps.rates.push_back(mix.f->nSamplesPerSec);
        return true;
    }
    HRESULT why = AUDCLNT_E_UNSUPPORTED_FORMAT;
    for (uint32_t rate : kRates) {
        for (const Layout& l : kUpTo24) {
            hr = supportsExclusive(client, rate, l);
            if (hr == S_OK) {
                caps.rates.push_back(rate);
                if (l.bits >= 24) caps.dopRates.push_back(rate);
                break;
            }
            if (hr == AUDCLNT_E_DEVICE_IN_USE || hr == AUDCLNT_E_EXCLUSIVE_MODE_NOT_ALLOWED || hr == AUDCLNT_E_DEVICE_INVALIDATED) why = hr;
        }
    }
    if (caps.rates.empty()) return fail(why, "sin formatos en exclusivo");
    return true;
}

bool WasapiOutput::start(Engine* engine, std::string& error, std::string& reason) {
    stop();
    engine_ = engine;
    finished_ = disconnected_ = false;
    result_ = 0;
    latency_ = 0;
    measuredRate_ = 0;
    late_ = 0;
    wake_ = CreateEventW(nullptr, FALSE, FALSE, nullptr);
    const HANDLE ready = CreateEventW(nullptr, TRUE, FALSE, nullptr);
    running_ = true;
    thread_ = std::thread(&WasapiOutput::loop, this, ready);
    WaitForSingleObject(ready, INFINITE);   // abrió, o falló y terminó
    const bool ok = running_;
    if (!ok) {
        thread_.join();
        error = textOf(result_, openStep_);
        reason = reasonOf(result_);
        CloseHandle(wake_);
        wake_ = nullptr;
    }
    CloseHandle(ready);
    return ok;
}

void WasapiOutput::stop() {
    running_ = false;
    if (thread_.joinable()) {
        SetEvent(wake_);
        thread_.join();
    }
    if (wake_) CloseHandle(wake_);
    wake_ = nullptr;
}

void WasapiOutput::loop(void* ready) {
    bool opened = false;
    {
        ComScope com;
        const HRESULT hr = run(ready);
        opened = WaitForSingleObject(ready, 0) == WAIT_OBJECT_0;
        result_ = hr;
        if (FAILED(hr)) {
            LOGE("%s", textOf(hr, openStep_).c_str());
            if (hr == AUDCLNT_E_DEVICE_INVALIDATED) disconnected_ = true;
        }
    }
    running_ = false;
    if (!opened) SetEvent(ready);
}

int32_t WasapiOutput::run(void* ready) {
    Com<IMMDevice> device;
    Com<IAudioClient> client;
    Com<IAudioRenderClient> render;
    Com<IAudioClock> clock;
    HRESULT hr;
    openStep_ = "no se pudo abrir el dispositivo";
    if (FAILED(hr = openDevice(id_, device)) || FAILED(hr = activate(device, client))) return hr;

    const WireFormat& w = engine_->wire();
    const bool exclusive = mode_ == WasapiMode::Exclusive;
    rate_ = w.sampleRate;
    Container container = Container::Float;
    UINT32 frames = 0;
    if (exclusive) {
        openStep_ = "no se pudo iniciar el modo exclusivo";
        REFERENCE_TIME usual = 0, least = 0;
        client->GetDevicePeriod(&usual, &least);
        hr = AUDCLNT_E_UNSUPPORTED_FORMAT;
        bool done = false;
        for (const Layout& l : w.validBits > 24 ? kUpTo32 : kUpTo24) {
            if (done || (w.dop && l.bits < 24)) continue;
            const HRESULT ok = supportsExclusive(client, rate_, l);
            if (ok != S_OK) { if (FAILED(ok) && ok != AUDCLNT_E_UNSUPPORTED_FORMAT) hr = ok; continue; }
            const WAVEFORMATEXTENSIBLE f = waveFormat(rate_, l);
            // 30 ms dan margen; si el driver no los acepta, su periodo de siempre.
            for (REFERENCE_TIME period : {std::max<REFERENCE_TIME>(usual, 300000), usual}) {
                hr = client->Initialize(AUDCLNT_SHAREMODE_EXCLUSIVE, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, period, period, &f.Format, nullptr);
                if (hr == AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED && SUCCEEDED(client->GetBufferSize(&frames))) {
                    // El driver pide un tamaño alineado: se vuelve a abrir con el que propone.
                    period = (REFERENCE_TIME)std::llround(1e7 * frames / rate_);
                    client.reset();
                    if (FAILED(hr = activate(device, client))) return hr;
                    hr = client->Initialize(AUDCLNT_SHAREMODE_EXCLUSIVE, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, period, period, &f.Format, nullptr);
                }
                if (SUCCEEDED(hr)) { done = true; break; }
                const HRESULT failed = hr;
                client.reset();   // un Initialize fallido no se puede repetir en el mismo cliente
                if (FAILED(hr = activate(device, client))) return hr;
                hr = failed;
            }
            if (done) { container = l.container; bits_ = l.bits; format_ = l.name; }
        }
        if (!done) return FAILED(hr) ? hr : AUDCLNT_E_UNSUPPORTED_FORMAT;
        channels_ = 2;
    } else {
        openStep_ = "no se pudo iniciar el modo compartido";
        MixFormat mix;
        if (FAILED(hr = client->GetMixFormat(&mix.f))) return hr;
        if (!mix.isFloat() || mix.f->nSamplesPerSec != rate_ || mix.f->nChannels == 0) return AUDCLNT_E_UNSUPPORTED_FORMAT;
        if (FAILED(hr = client->Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_EVENTCALLBACK, 1000000, 0, mix.f, nullptr))) return hr;
        channels_ = mix.f->nChannels;
        bits_ = 24;   // float de 32: 24 bits exactos
        format_ = "float";
    }
    openStep_ = "no se pudo preparar el búfer";
    if (FAILED(hr = client->GetBufferSize(&frames)) || FAILED(hr = client->SetEventHandle(wake_)) ||
        FAILED(hr = client->GetService(__uuidof(IAudioRenderClient), render.outVoid()))) return hr;
    UINT64 clockHz = 0;
    if (SUCCEEDED(client->GetService(__uuidof(IAudioClock), clock.outVoid()))) clock->GetFrequency(&clockHz);
    bufferFrames_ = frames;
    engine_->setOutputBits(bits_, exclusive ? bits_ : 0);   // en exclusivo, lo que no quepa se redondea con dither y la ruta lo dice (D-292)

    std::vector<int32_t> wire((size_t)frames * 2);
    std::vector<float> stereo(exclusive ? 0 : (size_t)frames * 2);
    int64_t written = 0;
    auto fill = [&](UINT32 n, size_t& real) -> HRESULT {
        BYTE* dst = nullptr;
        const HRESULT r = render->GetBuffer(n, &dst);
        if (FAILED(r)) return r;
        real = engine_->pull(wire.data(), n);   // rellena con silencio si falta audio
        if (exclusive || channels_ == 2) {
            convertWire(wire.data(), (size_t)n * 2, container, dst);
        } else {   // el mezclador tiene más canales (o uno): la música va en los frontales
            convertWire(wire.data(), (size_t)n * 2, Container::Float, reinterpret_cast<uint8_t*>(stereo.data()));
            auto* out = reinterpret_cast<float*>(dst);
            for (UINT32 i = 0; i < n; ++i) {
                float* o = out + (size_t)i * channels_;
                std::fill(o, o + channels_, 0.0f);
                if (channels_ == 1) o[0] = (stereo[2 * i] + stereo[2 * i + 1]) / 2;
                else { o[0] = stereo[2 * i]; o[1] = stereo[2 * i + 1]; }
            }
        }
        written += n;
        return render->ReleaseBuffer(n, 0);
    };

    DWORD task = 0;
    const HANDLE priority = AvSetMmThreadCharacteristicsW(L"Pro Audio", &task);
    size_t real = 0;
    openStep_ = "no se pudo empezar a reproducir";
    hr = fill(frames, real);
    if (SUCCEEDED(hr)) hr = client->Start();
    if (FAILED(hr)) { if (priority) AvRevertMmThreadCharacteristics(priority); return hr; }
    SetEvent(ready);

    UINT64 firstPos = 0, firstAt = 0;
    int64_t drainUntil = -1;   // terminó la música: hasta dónde hay que dejar sonar lo que queda en el búfer
    openStep_ = "se cortó la reproducción";
    while (running_) {
        if (WaitForSingleObject(wake_, 2000) != WAIT_OBJECT_0) { hr = HRESULT_FROM_WIN32(ERROR_TIMEOUT); break; }
        if (!running_) break;
        UINT32 n = frames;
        if (!exclusive) {
            UINT32 waiting = 0;
            if (FAILED(hr = client->GetCurrentPadding(&waiting))) break;
            n = frames - waiting;
            if (n == 0) continue;
            if (waiting == 0) late_++;
        }
        if (FAILED(hr = fill(n, real))) break;
        UINT64 pos = 0, at = 0;
        if (clockHz && SUCCEEDED(clock->GetPosition(&pos, &at))) {
            const int64_t played = (int64_t)((double)pos * rate_ / clockHz);
            latency_ = std::max<int64_t>(0, written - played);
            if (firstAt == 0) { if (played > rate_ / 2) { firstPos = pos; firstAt = at; } }   // el arranque no cuenta
            else if (at - firstAt > 10000000) measuredRate_ = (double)(pos - firstPos) / clockHz * rate_ / ((at - firstAt) * 1e-7);
            if (exclusive && played > written) late_++;
        } else {
            latency_ = frames;
        }
        if (drainUntil < 0) {
            if (real == 0 && engine_->finished()) drainUntil = written;
        } else if (written - latency_ >= drainUntil || written - drainUntil >= 4 * (int64_t)frames) {
            latency_ = 0;   // ya sonó todo
            finished_ = true;
            break;
        }
    }
    client->Stop();
    if (priority) AvRevertMmThreadCharacteristics(priority);
    return SUCCEEDED(hr) ? S_OK : hr;
}

std::string WasapiOutput::statsJson() const {
    Json j;
    j.begin().str("kind", mode_ == WasapiMode::Exclusive ? "exclusive" : "shared").str("deviceId", id_).str("device", name_)
        .boolean("running", running_.load()).boolean("finished", finished_.load()).boolean("disconnected", disconnected_.load())
        .num("sampleRate", rate_).num("channels", channels_).num("bits", bits_).str("format", format_)
        .num("bufferMs", rate_ ? 1000.0 * bufferFrames_ / rate_ : 0).num("measuredRate", measuredRate_.load())
        .num("late", (unsigned long long)late_.load());
    const HRESULT hr = result_.load();
    if (FAILED(hr)) j.str("error", textOf(hr, openStep_)).str("reason", reasonOf(hr));
    j.end();
    return j.text();
}

}  // namespace nimbeat
