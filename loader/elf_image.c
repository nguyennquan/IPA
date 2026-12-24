/* Áp dụng relocation của ELF AArch64 đã được map sẵn trong một Mach-O dylib.
 * C thuần, không phụ thuộc SDK: biên dịch được cho iOS lẫn Linux (để test). */
#include "elf_image.h"
#include <string.h>

typedef struct { uint32_t type, flags; uint64_t off, vaddr, paddr, filesz, memsz, align; } Phdr;
typedef struct { int64_t tag; uint64_t val; } Dyn;
typedef struct { uint64_t off, info; int64_t addend; } Rela;
typedef struct { uint32_t name; uint8_t info, other; uint16_t shndx; uint64_t value, size; } Sym;

enum { DT_PLTRELSZ = 2, DT_STRTAB = 5, DT_SYMTAB = 6, DT_RELA = 7, DT_RELASZ = 8,
       DT_JMPREL = 23, DT_INIT_ARRAY = 25, DT_INIT_ARRAYSZ = 27 };
enum { R_ABS64 = 257, R_GLOB_DAT = 1025, R_JUMP_SLOT = 1026, R_RELATIVE = 1027 };

int elf_image_relocate(uint8_t *base, uint64_t rw_lo, uint64_t rw_hi,
                       elf_resolver resolve, void *ctx, elf_result *out)
{
    memset(out, 0, sizeof *out);
    if (memcmp(base, "\177ELF\2\1", 6)) return -1;
    uint64_t phoff; uint16_t phnum;
    memcpy(&phoff, base + 32, 8); memcpy(&phnum, base + 56, 2);
    const Phdr *ph = (const Phdr *)(base + phoff);
    const Dyn *dyn = NULL;
    for (int i = 0; i < phnum; i++) if (ph[i].type == 2) dyn = (const Dyn *)(base + ph[i].vaddr);
    if (!dyn) return -2;

    const char *str = NULL; const Sym *sym = NULL;
    uint64_t tab[2] = {0}, size[2] = {0};
    for (; dyn->tag; dyn++) switch (dyn->tag) {
        case DT_STRTAB: str = (const char *)base + dyn->val; break;
        case DT_SYMTAB: sym = (const Sym *)(base + dyn->val); break;
        case DT_RELA: tab[0] = dyn->val; break;
        case DT_RELASZ: size[0] = dyn->val; break;
        case DT_JMPREL: tab[1] = dyn->val; break;
        case DT_PLTRELSZ: size[1] = dyn->val; break;
        case DT_INIT_ARRAY: out->init_array = (void (**)(void))(base + dyn->val); break;
        case DT_INIT_ARRAYSZ: out->init_count = dyn->val / 8; break;
    }
    if (!str || !sym) return -3;

    for (int t = 0; t < 2; t++) {
        const Rela *r = (const Rela *)(base + tab[t]);
        for (uint64_t n = size[t] / sizeof *r; n--; r++) {
            if (r->off < rw_lo || r->off > rw_hi - 8 || (r->off & 7)) return -4;
            uint64_t v = (uint64_t)r->addend;
            switch ((uint32_t)r->info) {
            case R_RELATIVE: v += (uint64_t)base; out->relative++; break;
            case R_ABS64: case R_GLOB_DAT: case R_JUMP_SLOT: {
                const Sym *s = sym + (r->info >> 32);
                if (s->shndx) v += (uint64_t)base + s->value;
                else {
                    void *p = resolve(str + s->name, ctx);
                    if (p) v += (uint64_t)p;
                    else { v = 0; if ((s->info >> 4) != 2) out->unresolved++; } /* 2 = weak */
                }
                out->symbolic++; break;
            }
            default: return -5;
            }
            memcpy(base + r->off, &v, 8);
        }
    }
    return 0;
}
