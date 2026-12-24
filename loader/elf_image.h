#ifndef ELF_IMAGE_H
#define ELF_IMAGE_H
#include <stddef.h>
#include <stdint.h>
/* Trả về địa chỉ symbol, hoặc NULL nếu không có. */
typedef void *(*elf_resolver)(const char *name, void *ctx);
typedef struct {
    size_t relative, symbolic, unresolved;
    void (**init_array)(void);
    size_t init_count;
} elf_result;
/* base = địa chỉ của ELF vaddr 0 (đầu segment __ELFTX); dynamic_vaddr = p_vaddr
 * của PT_DYNAMIC. Chỉ ghi vào vùng RW [rw_lo, rw_hi) (ELF vaddr).
 * 0 = OK, <0 = image hỏng hoặc relocation không hỗ trợ. KHÔNG tự chạy init_array. */
int elf_image_relocate(uint8_t *base, uint64_t rw_lo, uint64_t rw_hi,
                       elf_resolver resolve, void *ctx, elf_result *out);
#endif
