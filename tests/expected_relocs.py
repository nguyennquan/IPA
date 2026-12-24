"""Sinh giá trị kỳ vọng của mọi relocation bằng pyelftools, độc lập với loader C."""
import struct, sys
from elftools.elf.elffile import ELFFile
def fnv(s):
    h = 1469598103934665603
    for b in s.encode(): h = (h ^ b) * 1099511628211 % 2**64
    return h | 1
e = ELFFile(open(sys.argv[1], 'rb')); syms = e.get_section_by_name('.dynsym'); names = list(syms.iter_symbols())
with open(sys.argv[2], 'wb') as o:
    for sec in ('.rela.dyn', '.rela.plt'):
        for r in e.get_section_by_name(sec).iter_relocations():
            s = names[r['r_info_sym']]; add = r['r_addend'] % 2**64
            if r['r_info_type'] == 1027: k, v = 0, 0
            elif s['st_shndx'] != 'SHN_UNDEF': k, v, add = 0, 0, (add + s['st_value']) % 2**64
            else: k, v = 1, fnv(s.name)
            o.write(struct.pack('<4Q', r['r_offset'], k, add, v))
rw = [p for p in e.iter_segments() if p['p_type'] == 'PT_LOAD'][1]
print(hex(rw['p_vaddr']), hex(rw['p_vaddr'] + rw['p_memsz']))
