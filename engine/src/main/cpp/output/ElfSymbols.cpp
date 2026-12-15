#include "output/ElfSymbols.h"

#include <elf.h>
#include <fcntl.h>
#include <link.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdio>
#include <cstring>

namespace nimbeat {

namespace {

struct Wanted {
    const char* soname = nullptr;
    std::string path;
    uintptr_t bias = 0;
    bool found = false;
};

const char* baseName(const char* path) {
    const char* slash = strrchr(path, '/');
    return slash ? slash + 1 : path;
}

int visitLoaded(dl_phdr_info* info, size_t, void* data) {
    auto* w = static_cast<Wanted*>(data);
    if (info->dlpi_name == nullptr || strcmp(baseName(info->dlpi_name), w->soname) != 0) return 0;
    w->path = info->dlpi_name;
    w->bias = info->dlpi_addr;
    w->found = true;
    return 1;
}

// Si dl_iterate_phdr no la muestra: la primera zona de /proc/self/maps de ese archivo (la de desplazamiento 0).
bool fromMaps(Wanted& w, uintptr_t& start) {
    FILE* f = fopen("/proc/self/maps", "re");
    if (f == nullptr) return false;
    char line[1024];
    bool ok = false;
    while (fgets(line, sizeof line, f) != nullptr) {
        unsigned long lo = 0, hi = 0, off = 0;
        char perms[8] = {}, path[768] = {};
        if (sscanf(line, "%lx-%lx %7s %lx %*s %*s %767s", &lo, &hi, perms, &off, path) != 5) continue;
        if (off != 0 || strcmp(baseName(path), w.soname) != 0) continue;
        w.path = path;
        start = lo;
        ok = true;
        break;
    }
    fclose(f);
    return ok;
}

}  // namespace

bool ElfSymbols::open(const char* soname) {
    Wanted w;
    w.soname = soname;
#ifndef NIMBEAT_ELF_MAPS_ONLY  // las pruebas del host fuerzan el camino de /proc/self/maps
    dl_iterate_phdr(visitLoaded, &w);
#endif
    uintptr_t mapStart = 0;
    const bool viaMaps = !w.found && fromMaps(w, mapStart);
    if (!w.found && !viaMaps) { error_ = std::string(soname) + " no está cargada en el proceso"; return false; }
    path_ = w.path;

    int fd = ::open(path_.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) { error_ = "no se pudo leer " + path_; return false; }
    struct stat st{};
    if (fstat(fd, &st) != 0 || st.st_size < (off_t)sizeof(ElfW(Ehdr))) { ::close(fd); error_ = "archivo vacío"; return false; }
    void* m = mmap(nullptr, (size_t)st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    ::close(fd);
    if (m == MAP_FAILED) { error_ = "no se pudo mapear " + path_; return false; }
    map_ = static_cast<const uint8_t*>(m);
    size_ = (size_t)st.st_size;

    const auto* eh = reinterpret_cast<const ElfW(Ehdr)*>(map_);
    if (memcmp(eh->e_ident, ELFMAG, SELFMAG) != 0) { error_ = "no es ELF"; return false; }
#if defined(__LP64__)
    if (eh->e_ident[EI_CLASS] != ELFCLASS64) { error_ = "ELF de otra arquitectura"; return false; }
#else
    if (eh->e_ident[EI_CLASS] != ELFCLASS32) { error_ = "ELF de otra arquitectura"; return false; }
#endif
    if (viaMaps) {
        // Desfase = dónde quedó cargada - dirección virtual del primer segmento (redondeada a página).
        if (eh->e_phoff == 0 || eh->e_phoff + (size_t)eh->e_phnum * sizeof(ElfW(Phdr)) > size_) { error_ = "sin segmentos"; return false; }
        const auto* ph = reinterpret_cast<const ElfW(Phdr)*>(map_ + eh->e_phoff);
        uintptr_t first = 0;
        bool any = false;
        for (int i = 0; i < eh->e_phnum; ++i) {
            if (ph[i].p_type != PT_LOAD) continue;
            first = ph[i].p_vaddr & ~(uintptr_t)(sysconf(_SC_PAGESIZE) - 1);
            any = true;
            break;
        }
        if (!any) { error_ = "sin segmento cargable"; return false; }
        bias_ = mapStart - first;
    } else {
        bias_ = w.bias;
    }

    if (eh->e_shoff == 0 || eh->e_shentsize != sizeof(ElfW(Shdr)) ||
        eh->e_shoff + (size_t)eh->e_shnum * sizeof(ElfW(Shdr)) > size_) { error_ = "sin tabla de secciones"; return false; }
    const auto* sh = reinterpret_cast<const ElfW(Shdr)*>(map_ + eh->e_shoff);
    for (int i = 0; i < eh->e_shnum; ++i) {
        if (sh[i].sh_type != SHT_DYNSYM) continue;
        if (sh[i].sh_link >= eh->e_shnum || sh[i].sh_entsize != sizeof(ElfW(Sym))) break;
        const auto& str = sh[sh[i].sh_link];
        if (sh[i].sh_offset + sh[i].sh_size > size_ || str.sh_offset + str.sh_size > size_) break;
        syms_ = map_ + sh[i].sh_offset;
        symSize_ = sh[i].sh_entsize;
        symCount_ = sh[i].sh_size / sh[i].sh_entsize;
        strs_ = reinterpret_cast<const char*>(map_ + str.sh_offset);
        strSize_ = str.sh_size;
        return true;
    }
    error_ = "sin tabla de símbolos dinámicos";
    return false;
}

void ElfSymbols::each(const std::function<bool(const char*, void*)>& visit) const {
    for (size_t i = 0; i < symCount_; ++i) {
        const auto* s = reinterpret_cast<const ElfW(Sym)*>(syms_ + i * symSize_);
        if ((s->st_info & 0xf) != STT_FUNC || s->st_shndx == SHN_UNDEF || s->st_value == 0) continue;
        if (s->st_name >= strSize_) continue;
        const char* name = strs_ + s->st_name;
        if (memchr(name, 0, strSize_ - s->st_name) == nullptr) continue;
        if (!visit(name, reinterpret_cast<void*>(bias_ + s->st_value))) return;
    }
}

void* ElfSymbols::find(const char* name) const {
    void* found = nullptr;
    each([&](const char* n, void* a) {
        if (strcmp(n, name) != 0) return true;
        found = a;
        return false;
    });
    return found;
}

ElfSymbols::~ElfSymbols() {
    if (map_ != nullptr) munmap(const_cast<uint8_t*>(map_), size_);
}

}  // namespace nimbeat
