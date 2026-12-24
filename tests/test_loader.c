/* Map dylib vào RAM, chạy loader, đối chiếu từng relocation với file kỳ vọng
 * do tests/expected_relocs.py sinh độc lập (pyelftools). Chỉ kiểm tra dữ liệu,
 * không thực thi mã ARM64. */
#include "../loader/elf_image.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
static unsigned long names;
static void *fake(const char *n, void *c) {            /* địa chỉ giả = FNV-1a(tên) */
    (void)c; uint64_t h = 1469598103934665603ull; while (*n) h = (h ^ (uint8_t)*n++) * 1099511628211ull;
    names++; return (void *)(h | 1);
}
static uint8_t *slurp(const char *p, size_t *n) {
    FILE *f = fopen(p, "rb"); if (!f) { perror(p); exit(2); }
    fseek(f, 0, SEEK_END); *n = ftell(f); rewind(f); uint8_t *b = malloc(*n);
    if (fread(b, 1, *n, f) != *n) exit(2);
    fclose(f); return b;
}
int main(int c, char **v) {
    if (c != 5) return 2;
    size_t n, en; uint8_t *f = slurp(v[1], &n);
    struct { uint64_t off, kind, add, sym; } *e = (void *)slurp(v[2], &en);
    uint64_t lo = strtoull(v[3], 0, 0), hi = strtoull(v[4], 0, 0);
    uint8_t *m = mmap(0, 1 << 26, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0), *base = 0;
    uint32_t nc; memcpy(&nc, f + 16, 4); uint8_t *lc = f + 32;
    for (uint32_t i = 0; i < nc; i++) {
        uint32_t cmd, sz; memcpy(&cmd, lc, 4); memcpy(&sz, lc + 4, 4);
        if (cmd == 0x19) { uint64_t q[4]; memcpy(q, lc + 24, 32); memcpy(m + q[0], f + q[2], q[3]);
            if (!strcmp((char *)lc + 8, "__ELFTX")) base = m + q[0]; }
        lc += sz;
    }
    elf_result r; int rc = elf_image_relocate(base, lo, hi, fake, 0, &r);
    size_t bad = 0, cnt = en / sizeof *e;
    for (size_t i = 0; i < cnt; i++) {
        uint64_t got; memcpy(&got, base + e[i].off, 8);
        uint64_t want = e[i].add + (e[i].kind == 0 ? (uint64_t)base : e[i].sym);
        if (got != want) bad++;
    }
    int neg = elf_image_relocate(base, lo + 0x100000, hi, fake, 0, &(elf_result){0});  /* phải bị từ chối */
    printf("rc=%d relative=%zu symbolic=%zu init=%zu checked=%zu mismatch=%zu lookups=%lu out_of_range_rc=%d\n",
           rc, r.relative, r.symbolic, r.init_count, cnt, bad, names, neg);
    return rc || bad || neg != -4;
}
