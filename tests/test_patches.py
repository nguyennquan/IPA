#!/usr/bin/env python3
"""Kiểm thử vi sai: thực thi mã ARM64 gốc và mã đã vá trong Unicorn, so sánh kết quả.

A. từng lệnh  : mỗi lệnh x18 chạy với trạng thái ngẫu nhiên, gốc vs trampoline.
B. cả hàm     : mỗi hàm dùng x18 chạy với bộ nhớ ngẫu nhiên; ở bản đã vá, x18 bị
                ghi đè bằng rác TRƯỚC MỖI LỆNH (mô phỏng iOS); lời gọi con bị bỏ
                qua và phá luôn red zone. So sánh đường đi, mọi lần ghi bộ nhớ, x0.
Đây là giả lập CPU, KHÔNG phải iPhone và KHÔNG phải chạy game.
"""
import json, random, struct, sys
from unicorn import *
from unicorn.arm64_const import *
sys.path.insert(0, __file__.rsplit('/', 2)[0] + '/tools')
import elf2macho as E

elf = E.Elf(open(sys.argv[1], 'rb').read()); mach = open(sys.argv[2], 'rb').read()
part, parts = (int(x) for x in (sys.argv[3] if len(sys.argv) > 3 else '0/1').split('/'))
segs, o = {}, 32
for _ in range(struct.unpack_from('<I', mach, 16)[0]):
    c, z = struct.unpack_from('<II', mach, o)
    if c == 0x19: segs[mach[o+8:o+24].rstrip(b'\0').decode()] = struct.unpack_from('<4Q', mach, o + 24)
    o += z
X = [UC_ARM64_REG_X0 + i for i in range(29)] + [UC_ARM64_REG_X29, UC_ARM64_REG_X30]
V = [UC_ARM64_REG_V0 + i for i in range(32)]
SP, PC, NZ, X18 = UC_ARM64_REG_SP, UC_ARM64_REG_PC, UC_ARM64_REG_NZCV, X[18]
B = E.BIAS; STACK = 0x7_0000_0000; RET = 0x6_0000_0000; M = 2**64 - 1
tx, st, da = segs['__ELFTX'], segs['__ELFST'], segs['__ELFDA']
patched_text = mach[tx[2]:tx[2] + tx[3]]
t0 = elf.load[0]; orig_text = elf.data[t0[2]:t0[2] + t0[5]].ljust(tx[1], b'\0')

class Vm:
    def __init__(s, patched):
        u = s.u = Uc(UC_ARCH_ARM64, UC_MODE_ARM); s.patched = patched; s.pages = []
        u.mem_map(tx[0], tx[1], UC_PROT_READ | UC_PROT_EXEC); u.mem_write(tx[0], patched_text if patched else orig_text)
        u.mem_map(st[0], st[1], UC_PROT_READ | UC_PROT_EXEC); u.mem_write(st[0], mach[st[2]:st[2] + st[3]])
        u.reg_write(UC_ARM64_REG_CPACR_EL1, 3 << 20)
        u.reg_write(UC_ARM64_REG_TPIDR_EL0, segs['__FKTLS'][0])      # bản gốc đọc cùng trang canary
        u.hook_add(UC_HOOK_MEM_UNMAPPED, s.fault); u.hook_add(UC_HOOK_MEM_WRITE, s.write)
        if not patched: u.hook_add(UC_HOOK_MEM_READ, s.read)
        s.w = []; s.seed = 0; s.below = 0
    def read(s, u, acc, addr, size, val, _):           # code gốc đọc rác dưới SP => input ngẫu nhiên gây UB
        sp = u.reg_read(SP); s.below += sp - 128 <= addr < sp
    def fault(s, u, acc, addr, size, val, _):
        if acc == UC_MEM_FETCH_UNMAPPED: return False
        for p in {addr & ~0xFFF, (addr + size - 1) & ~0xFFF}:
            try: u.mem_map(p, 0x1000)
            except UcError: continue
            s.pages.append(p); u.mem_write(p, random.Random(p ^ s.seed).randbytes(0x1000))
        return True
    def write(s, u, acc, addr, size, val, _):
        if st[0] <= u.reg_read(PC) < st[0] + st[1]:
            if u.reg_read(SP) - 24 <= addr < u.reg_read(SP) - 8: return     # red zone của trampoline
        s.w.append((addr, size, val & M))
    def reset(s, regs, vecs, seed):
        for p in s.pages: s.u.mem_unmap(p, 0x1000)
        s.pages, s.w, s.seed, s.below = [], [], seed, 0
        for r, v in regs.items(): s.u.reg_write(r, v)
        for r, v in zip(V, vecs): s.u.reg_write(r, v)
    def state(s): return [s.u.reg_read(r) for r in X if r != X18] + [s.u.reg_read(SP), s.u.reg_read(NZ)] + [s.u.reg_read(v) for v in V]

rep = json.load(open(sys.argv[2].replace('DespicableMe.dylib', 'report.json')))
a, b = Vm(False), Vm(True); rnd = random.Random(1234)
md = E.Cs(E.CS_ARCH_ARM64, E.CS_MODE_ARM); funcs = E.functions(elf)
s = elf.sec['.text']; lo, hi = s[3], s[3] + s[5]
def spmod(pc):                                          # stub dời ô nhớ: chỉ kiểm tra được ở phần B
    i = next(md.disasm_lite(orig_text[pc:pc + 4], pc)); return not E.R18.search(i[3])
sites = [pc for pc in range(lo, hi, 4) if orig_text[pc:pc+4] != patched_text[pc:pc+4]
         and struct.unpack_from('<I', orig_text, pc)[0] & 0xFFFFFFE0 != E.MRS_TPIDR]
fail = []
def regs():
    r = {x: (0x2_0000_0000 + rnd.randrange(1 << 28) & ~15) if rnd.random() < .6 else rnd.randrange(256) for x in X}
    r[SP] = STACK + (rnd.randrange(1 << 16) & ~15); r[NZ] = rnd.randrange(16) << 28; return r

# --- A ---
nA = 0
for pc in [p for p in sites if not spmod(p)][part::parts]:
    for _ in range(2):
        r = regs(); vec = [rnd.getrandbits(128) for _ in V]; seed = rnd.getrandbits(32)
        a.reset(r, vec, seed); r2 = dict(r); r2[X18] = 0xDEAD18DEAD18; b.reset(r2, vec, seed)
        a.fault(a.u, 0, r[SP] - 16, 16, 0, 0); b.fault(b.u, 0, r[SP] - 16, 16, 0, 0); b.fault(b.u, 0, r[SP] - 32, 16, 0, 0)
        b.u.mem_write(r[SP] - 16, struct.pack('<Q', r[X18])); nA += 1
        try:
            a.u.emu_start(pc + B, 0, count=1); nxt = a.u.reg_read(PC)
            b.u.emu_start(pc + B, nxt, count=16)
        except UcError as e: fail.append(f'A {pc:#x} {e}'); break
        v18 = struct.unpack('<Q', b.u.mem_read(r[SP] - 16, 8))[0]
        if b.u.reg_read(PC) != nxt or a.state() != b.state() or a.w != b.w or v18 != a.u.reg_read(X18):
            fail.append(f'A {pc:#x}'); break

# --- B ---
fs = sorted({f for f in funcs for pc in ()}); import bisect
starts = [f[0] for f in funcs]; fs = sorted({funcs[bisect.bisect_right(starts, p) - 1] for p in sites})
skip = set()
for k in ('x18_unsupported',): skip |= {funcs[bisect.bisect_right(starts, int(x.split(':')[0], 16)) - 1] for x in rep[k]}
nB = ninsn = nstub = nUB = 0
def step(vm):
    trace = []; cnt = [0, 0]
    def code(u, addr, size, _):
        if st[0] <= addr < st[0] + st[1]: cnt[1] += 1; return
        trace.append(addr)
        if vm.patched: u.reg_write(X18, 0xBAD0000 + len(trace))
        w = struct.unpack_from('<I', orig_text, addr - B)[0] if B <= addr < B + tx[1] else 0
        if w >> 26 == 0x25 or w & 0xFFFFFC1F == 0xD63F0000:                 # bl / blr: bỏ qua callee
            q = random.Random(len(trace)); sp = u.reg_read(SP)
            for i in range(18): u.reg_write(X[i], 0x2_0000_0000 + q.randrange(1 << 28) & ~15 if q.random() < .5 else q.randrange(4))
            u.reg_write(X18, 0x5A5A); u.reg_write(X[30], addr + 4)
            if vm.patched: vm.w_off = True; u.mem_write(sp - 128, b'\xA5' * 128)
            u.reg_write(PC, addr + 4)
        if len(trace) >= 1500: u.emu_stop()
    h = vm.u.hook_add(UC_HOOK_CODE, code); err = None
    try: vm.u.emu_start(f[0] + B, RET)
    except UcError as e: err = e.errno
    vm.u.hook_del(h); return trace, err, cnt[1]
for f in fs[part::parts]:
    if f in skip: continue
    for _ in range(3):
        r = regs(); r[X[30]] = RET; r[SP] = STACK; vec = [rnd.getrandbits(128) for _ in V]; seed = rnd.getrandbits(32)
        for vm in (a, b):
            vm.reset(r, vec, seed)
            for p in range(STACK - 0x8000, STACK + 0x1000, 0x1000): vm.fault(vm.u, 0, p, 8, 0, 0)
        ta, ea, _ = step(a); tb, eb, ns = step(b); nB += 1; ninsn += len(ta); nstub += ns
        if a.below: nUB += 1; continue
        if ta != tb or ea != eb or a.w != b.w or a.u.reg_read(X[0]) != b.u.reg_read(X[0]):
            d = next((x for x, y in zip(ta, tb) if x != y), (ta or [0])[-1]); 
            wd = next((f'{x[0]:#x}:{x[2]:#x}/{y[2]:#x}' for x, y in zip(a.w, b.w) if x != y), f'{len(a.w)}/{len(b.w)}')
            fail.append(f'B {f[0]:#x} cuối/lệch {d - B:#x} trace={ta == tb} err={ea}/{eb} ghi={wd}'); break
print(json.dumps(dict(part=part, A_runs=nA, B_runs=nB, B_excluded_UB=nUB, B_functions=len({f for f in fs[part::parts] if f not in skip}),
                      B_insns=ninsn, stub_insns=nstub, failures=len(fail), sample=fail[:12]), ensure_ascii=False))
sys.exit(bool(fail))
