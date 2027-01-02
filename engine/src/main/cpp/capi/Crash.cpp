#include "capi/nimbeat.h"
#include <windows.h>

// Anota en un archivo dónde se cayó la app: el módulo, la función y las llamadas que llevaron ahí. Corre con el proceso ya dañado, así
// que no reserva memoria, no usa la biblioteca de C++ ni espera a nadie: solo memoria propia y llamadas directas a Windows.
//
// Va primera en la fila de manejadores porque una caída en un hilo de Windows no llega al de «excepción sin atender». Por eso ve también
// fallas que alguien atiende después: la app solo las cree si además se cerró sola (Nimbeat.Core/Diagnostics/Sessions.cs). Las del propio
// .exe se dejan pasar: son excepciones de C#, que .NET convierte y la app ya anota.

namespace {

wchar_t path[1024];
HMODULE app = nullptr;
volatile LONG records = 0;      // cuántas se anotaron: unas pocas bastan
volatile DWORD busy = 0;        // el hilo que está anotando: si falla al recorrer la pila, no vuelve a entrar
char text[512];
int length = 0;

void put(const char* s) { while (*s && length < (int)sizeof text - 1) text[length++] = *s++; }

void hex(DWORD64 n) {
    char digits[17];
    int i = 16;
    digits[16] = 0;
    do { digits[--i] = "0123456789abcdef"[n & 15]; n >>= 4; } while (n && i > 0);
    put("0x");
    put(digits + i);
}

void flush(HANDLE file) {
    DWORD done = 0;
    WriteFile(file, text, (DWORD)length, &done, nullptr);
    length = 0;
}

// «audioses.dll+0x1a2b AudioClientStart+0x20»: el módulo y la función exportada más cercana. El motor exporta todas las suyas.
void address(DWORD64 at) {
    void* base = nullptr;
    RtlPcToFileHeader(reinterpret_cast<void*>(at), &base);
    if (!base) { hex(at); put(" sin módulo"); return; }
    const auto* start = static_cast<const BYTE*>(base);
    const auto* nt = reinterpret_cast<const IMAGE_NT_HEADERS64*>(start + reinterpret_cast<const IMAGE_DOS_HEADER*>(start)->e_lfanew);
    const IMAGE_DATA_DIRECTORY& dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    const DWORD rva = (DWORD)(at - (DWORD64)start);
    const auto* exports = dir.Size ? reinterpret_cast<const IMAGE_EXPORT_DIRECTORY*>(start + dir.VirtualAddress) : nullptr;
    put(base == app ? "la app" : exports ? reinterpret_cast<const char*>(start + exports->Name) : "módulo sin nombre");
    put("+"); hex(rva);
    if (!exports) return;
    const auto* functions = reinterpret_cast<const DWORD*>(start + exports->AddressOfFunctions);
    const auto* names = reinterpret_cast<const DWORD*>(start + exports->AddressOfNames);
    const auto* ordinals = reinterpret_cast<const WORD*>(start + exports->AddressOfNameOrdinals);
    const char* best = nullptr;
    DWORD from = 0;
    for (DWORD i = 0; i < exports->NumberOfNames; ++i) {
        const DWORD f = functions[ordinals[i]];
        const bool forwarded = f >= dir.VirtualAddress && f < dir.VirtualAddress + dir.Size;
        if (!forwarded && f <= rva && f >= from) { from = f; best = reinterpret_cast<const char*>(start + names[i]); }
    }
    if (best) { put(" "); put(best); put("+"); hex(rva - from); }
}

bool fatal(DWORD code) {
    return code == EXCEPTION_ACCESS_VIOLATION || code == EXCEPTION_ILLEGAL_INSTRUCTION || code == EXCEPTION_INT_DIVIDE_BY_ZERO || code == EXCEPTION_PRIV_INSTRUCTION
        || code == EXCEPTION_IN_PAGE_ERROR || code == EXCEPTION_STACK_OVERFLOW || code == 0xC0000374 /* memoria dañada */ || code == 0xC0000409 /* pila dañada */;
}

LONG CALLBACK crashed(EXCEPTION_POINTERS* p) {
    const EXCEPTION_RECORD* e = p->ExceptionRecord;
    if (!fatal(e->ExceptionCode) || busy == GetCurrentThreadId()) return EXCEPTION_CONTINUE_SEARCH;
    void* base = nullptr;
    RtlPcToFileHeader(e->ExceptionAddress, &base);
    if (base == app || InterlockedIncrement(&records) > 3) return EXCEPTION_CONTINUE_SEARCH;
    const HANDLE file = CreateFileW(path, FILE_APPEND_DATA, FILE_SHARE_READ, nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return EXCEPTION_CONTINUE_SEARCH;   // otro hilo está anotando la suya
    busy = GetCurrentThreadId();
    length = 0;
    hex(e->ExceptionCode); put(" en "); address((DWORD64)e->ExceptionAddress);
    if (e->NumberParameters > 1) { put(e->ExceptionInformation[0] ? " al escribir en " : " al leer "); hex(e->ExceptionInformation[1]); }
    put(", hilo "); hex(busy); put("\n");
    flush(file);   // lo principal queda escrito aunque lo que sigue falle

    CONTEXT c = *p->ContextRecord;
    for (int i = 0; i < 40 && c.Rip; ++i) {
        put("  "); address(c.Rip); put("\n");
        flush(file);
        DWORD64 image = 0, frame = 0;
        void* data = nullptr;
        if (auto* f = RtlLookupFunctionEntry(c.Rip, &image, nullptr)) RtlVirtualUnwind(UNW_FLAG_NHANDLER, image, c.Rip, f, &c, &data, &frame, nullptr);
        else if (c.Rsp) { c.Rip = *reinterpret_cast<const DWORD64*>(c.Rsp); c.Rsp += 8; }   // una función sin datos: se sigue desde quien la llamó
        else break;
    }
    CloseHandle(file);
    busy = 0;
    return EXCEPTION_CONTINUE_SEARCH;
}

}  // namespace

int32_t nb_crash_file(const char* file) {
    if (!MultiByteToWideChar(CP_UTF8, 0, file, -1, path, (int)(sizeof path / sizeof path[0]))) return 0;
    app = GetModuleHandleW(nullptr);
    static void* handler = nullptr;
    if (!handler) handler = AddVectoredExceptionHandler(1, crashed);
    return handler != nullptr;
}
