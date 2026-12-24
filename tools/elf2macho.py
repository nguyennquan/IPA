#!/usr/bin/env python3
"""Chuyển một shared library ELF AArch64 (Android) thành Mach-O dylib arm64 (iOS).

Dylib giữ nguyên khoảng cách text<->data của ELF nên mọi ADRP/ADR vẫn đúng.
Relocation ELF KHÔNG được áp dụng ở đây: loader/elf_image.c làm việc đó lúc
runtime trong vùng RW. Hai loại lệnh không hợp lệ trên iOS được vá tĩnh:

  * mrs xN, tpidr_el0  -> adrp xN, <trang TLS giả>  (canary của bionic ở +0x28)
  * lệnh dùng x18/w18  -> nhảy sang trampoline; giá trị "x18 ảo" nằm ở [sp,#-16]
                          (red zone 128 byte của iOS). Hợp lệ vì x18 là thanh ghi
                          caller-saved; liveness được kiểm tra, ngoại lệ được báo cáo.

Script không ký code, không cung cấp shim libc/JNI/EGL. Output CHƯA chạy được
nếu thiếu các phần đó (xem docs/KNOWN_ISSUES.md).
"""
import argparse, bisect, hashlib, itertools, json, re, struct, sys
import numpy as np
from capstone import Cs, CS_ARCH_ARM64, CS_MODE_ARM

PAGE = 0x4000
BIAS = 0x10000                 # vmaddr của ELF vaddr 0 bên trong dylib
MRS_TPIDR = 0xD53BD040
FIELDS = (0, 5, 10, 16)        # vị trí các trường thanh ghi trong lệnh A64
R18 = re.compile(r'\b([xw])18\b')
up = lambda v, a=PAGE: (v + a - 1) & ~(a - 1)
down = lambda v, a=PAGE: v & ~(a - 1)


class Elf:
    def __init__(self, data):
        if data[:4] != b'\x7fELF' or data[4] != 2 or struct.unpack_from('<H', data, 18)[0] != 183:
            raise SystemExit('Không phải ELF64 AArch64')
        self.data = data
        phoff, shoff = struct.unpack_from('<QQ', data, 32)
        phn, _, shn, shstr = struct.unpack_from('<HHHH', data, 56)
        ph = [struct.unpack_from('<IIQQQQQQ', data, phoff + i * 56) for i in range(phn)]
        self.load = [p for p in ph if p[0] == 1]
        self.ehhdr = next((p for p in ph if p[0] == 0x6474E550), None)
        sh = [struct.unpack_from('<IIQQQQIIQQ', data, shoff + i * 64) for i in range(shn)]
        names = sh[shstr][4]
        self.sec = {}
        for s in sh:
            a = names + s[0]
            self.sec[data[a:data.index(b'\0', a)].decode()] = s


def functions(elf):
    """(start, end) của từng hàm, đọc từ bảng .eh_frame_hdr."""
    d, h = elf.data, elf.sec['.eh_frame_hdr']
    base, off = h[3], h[4]
    if d[off:off + 4] != b'\x01\x1b\x03\x3b':
        raise SystemExit('Encoding .eh_frame_hdr không được hỗ trợ')
    n = struct.unpack_from('<I', d, off + 8)[0]
    out = []
    for i in range(n):
        loc, fde = struct.unpack_from('<ii', d, off + 12 + 8 * i)
        out.append((base + loc, base + loc + struct.unpack_from('<I', d, base + fde + 12)[0]))
    return sorted(out)


class Flow:
    """CFG mức lệnh của một hàm. `br xN` (jump table) được coi là có thể nhảy tới mọi lệnh."""
    def __init__(self, md, code, start):
        self.ins = list(md.disasm(code, start)); self.start = start
        self.complete = len(self.ins) * 4 == len(code)
        n = len(self.ins); self.succ = []; self.acc = []
        for k, i in enumerate(self.ins):
            m = i.mnemonic; nxt = [k + 1] if k + 1 < n else []
            if m == 'ret': sc = []
            elif m == 'br': sc = None
            elif m == 'b' or m.startswith('b.') or m in ('cbz', 'cbnz', 'tbz', 'tbnz'):
                t = (int(i.op_str.split('#')[-1], 16) - start) // 4
                sc = ([t] if 0 <= t < n else []) + ([] if m == 'b' else nxt)
            else: sc = nxt
            self.succ.append(sc)
            r, w = i.regs_access()
            nm = lambda x: {'fp': 'x29', 'lr': 'x30'}.get(i.reg_name(x), re.sub(r'^w(?=\d)', 'x', i.reg_name(x)))
            r, w = {nm(x) for x in r}, {nm(x) for x in w}
            # Capstone 5 báo sai toán hạng đầu của các alias so sánh là "ghi"
            if m in ('cmp', 'cmn', 'tst', 'ccmp', 'ccmn'): r, w = r | w - {'nzcv'}, {'nzcv'}
            self.acc.append((r, w))

    def live_out(self, reg):
        n = len(self.ins); inn = [False] * n; anyin = False; ch = True; out = [False] * n
        while ch:
            ch = False
            for k in range(n - 1, -1, -1):
                o = anyin if self.succ[k] is None else any(inn[t] for t in self.succ[k])
                r, w = self.acc[k]; v = reg in r or (o and reg not in w)
                if o != out[k] or v != inn[k]: out[k], inn[k], ch = o, v, True
                anyin |= v
        return out

    def reaching(self, reg):
        """True tại k nếu reg có thể đã được hàm này gán, kể từ đầu hàm / lời gọi gần nhất.
        Theo AAPCS64, x18 vào hàm hoặc ngay sau bl/blr là rác nên không cần bảo toàn."""
        n = len(self.ins); inn = [False] * n; todo = list(range(n)); br = False
        while todo:
            k = todo.pop(); m = self.ins[k].mnemonic
            o = reg in self.acc[k][1] or (inn[k] and m not in ('bl', 'blr'))
            if not o: continue
            sc = self.succ[k]
            if sc is None:
                if br: continue
                br, sc = True, range(n)
            for t in sc:
                if not inn[t]: inn[t] = True; todo.append(t)
        return inn

    def uses_from(self, k, reg):
        """Các lệnh đọc giá trị mà lệnh k ghi vào reg."""
        seen, todo, res = set(), list(self.succ[k] or ()), []
        while todo:
            j = todo.pop()
            if j in seen: continue
            seen.add(j); r, w = self.acc[j]
            if reg in r: res.append(self.ins[j])
            if reg in w: continue
            todo += range(len(self.ins)) if self.succ[j] is None else self.succ[j]
        return res


def patch(elf, text, tls_page, stub_base):
    """Vá segment text (bytearray, index = ELF vaddr). Trả về (báo cáo, code stub)."""
    md = Cs(CS_ARCH_ARM64, CS_MODE_ARM); mdd = Cs(CS_ARCH_ARM64, CS_MODE_ARM); mdd.detail = True
    def dis(word, pc=0):
        i = next(md.disasm_lite(struct.pack('<I', word), pc), None)
        return f'{i[2]} {i[3]}' if i else None
    word = lambda pc: struct.unpack_from('<I', text, pc)[0]

    s = elf.sec['.text']; lo, hi = s[3], s[3] + s[5]
    words = np.frombuffer(bytes(text[lo:hi]), dtype='<u4')
    funcs = functions(elf); starts = [f[0] for f in funcs]
    def func_of(pc):
        i = bisect.bisect_right(starts, pc) - 1
        return funcs[i] if i >= 0 and pc < funcs[i][1] else None
    flows = {}
    def flow(f):
        if f not in flows: flows[f] = Flow(mdd, bytes(text[f[0]:f[1]]), f[0])
        return flows[f]
    rep = dict(functions=len(funcs), mrs_tpidr=0, mrs_spilled=0, mrs_review=[], x18_insns=0, x18_functions=0,
               x18_stubbed=0, x18_sp_stubbed=0, x18_sp_unsupported=[], x18_unsupported=[], x18_outside_fde=[], svc=[])

    # --- tìm x18 (trước khi vá bất cứ thứ gì) ---------------------------------
    mask = np.zeros(len(words), bool)
    for b in FIELDS: mask |= ((words >> b) & 31) == 18
    hit = {}
    for i in np.flatnonzero(mask):
        pc = lo + 4 * int(i); t = dis(int(words[i]), pc)
        if t and R18.search(t):
            rep['x18_insns'] += 1; f = func_of(pc)
            if f: hit.setdefault(f, []).append(pc)
            else: rep['x18_outside_fde'].append(f'{pc:#x}: {t}')
    rep['x18_functions'] = len(hit)

    # --- TPIDR_EL0 -------------------------------------------------------------
    for i in np.flatnonzero((words & 0xFFFFFFE0) == MRS_TPIDR):
        pc = lo + 4 * int(i); rd = int(words[i]) & 31; f = func_of(pc)
        if not f: rep['mrs_review'].append([hex(pc), 'ngoài FDE']); continue
        us = flow(f).uses_from((pc - f[0]) // 4, f'x{rd}')
        bad = [u for u in us if not (u.mnemonic == 'ldr' and u.op_str.endswith(f'[x{rd}, #0x28]'))]
        # cất con trỏ ra stack (spill) là vô hại: giá trị vẫn trỏ tới trang TLS giả
        sp = [u for u in bad if re.match(r'st[pu]?r?$', u.mnemonic) and '[sp' in u.op_str]
        rep['mrs_spilled'] += bool(sp); bad = [u for u in bad if u not in sp]
        if bad or not (us or sp): rep['mrs_review'].append([hex(pc)] + [f'{u.address:#x}: {u.mnemonic} {u.op_str}' for u in bad[:2]])
        delta = (tls_page - ((pc + BIAS) & ~0xFFF)) >> 12
        if not -(1 << 20) <= delta < (1 << 20): raise SystemExit('ADRP ngoài tầm')
        struct.pack_into('<I', text, pc, 0x90000000 | (delta & 3) << 29 | ((delta >> 2) & 0x7FFFF) << 5 | rd)
        rep['mrs_tpidr'] += 1

    # --- x18 -> trampoline -------------------------------------------------------
    stub = bytearray()
    def rename(w, pc, reg):
        want = R18.sub(lambda m: m[1] + str(reg), dis(w, pc))
        cand = [b for b in FIELDS if (w >> b) & 31 == 18]
        for n in range(1, len(cand) + 1):
            for sub in itertools.combinations(cand, n):
                v = w
                for b in sub: v = v & ~(31 << b) | reg << b
                if dis(v, pc) == want: return v
    stur = lambda r, o: 0xF8000000 | (o & 0x1FF) << 12 | 31 << 5 | r      # str xr,[sp,#o]
    ldur = lambda r, o: 0xF8400000 | (o & 0x1FF) << 12 | 31 << 5 | r
    V, S = -16, -24                                                        # x18 ảo, chỗ cứu T
    def br(frm, to):
        d = (to - frm) >> 2
        if not -(1 << 25) <= d < (1 << 25): raise SystemExit('B ngoài tầm')
        return 0x14000000 | d & 0x3FFFFFF
    for f, pcs in hit.items():
        fl = flow(f); lo18 = fl.live_out('x18'); rd18 = fl.reaching('x18')
        if not fl.complete: rep['x18_unsupported'] += [f'{p:#x}: data lẫn trong hàm' for p in pcs]; continue
        for k, i in enumerate(fl.ins):
            # x18 còn sống khi SP đổi: phải dời ô nhớ x18 ảo sang [sp mới,#-16].
            # (bl/blr không cần xử lý: theo AAPCS64 x18 sau lời gọi là rác.)
            if not (lo18[k] and rd18[k] and 'sp' in fl.acc[k][1]): continue
            pc = i.address; m = i.mnemonic; imm = re.search(r'#(-?)(0x[0-9a-f]+|\d+)(\]!)?$', i.op_str)
            where = f'{f[0]:#x} @ {pc:#x}: {m} {i.op_str}'
            plain = m in ('add', 'sub') and i.op_str.startswith('sp, sp, #') or \
                m in ('stp', 'ldp', 'str', 'ldr') and '[sp' in i.op_str and (imm and imm[3] or '], #' in i.op_str)
            if not plain or not imm or 'x18' in fl.acc[k][0] | fl.acc[k][1]: rep['x18_sp_unsupported'].append(where); continue
            delta = int(imm[2], 16 if imm[2].startswith('0x') else 10) * (-1 if imm[1] or m == 'sub' else 1)
            if m in ('add', 'sub'):                       # imm12 có thể kèm LSL #12
                w = word(pc); delta = ((w >> 10) & 0xFFF) << (12 * (w >> 22 & 1))
                delta = -delta if m == 'sub' else delta
            busy = {int(x) for x in re.findall(r'\b[xw](\d+)\b', i.op_str)}
            T = next(r_ for r_ in range(9, 16) if r_ not in busy)
            sv, ld = (S, S - delta) if delta <= -40 or delta > 0 else (S + delta, S)   # tránh vùng lệnh push ghi vào
            if ld < -256 or ld > 32760: rep['x18_sp_unsupported'].append(where); continue
            a = stub_base + len(stub)
            c = [stur(T, sv), ldur(T, V), word(pc), stur(T, V),
                 ldur(T, ld) if ld < 256 else 0xF94003E0 | (ld // 8) << 10 | T]
            c.append(br(a + 4 * len(c), pc + 4 + BIAS))
            stub += struct.pack(f'<{len(c)}I', *c); struct.pack_into('<I', text, pc, br(pc + BIAS, a))
            rep['x18_sp_stubbed'] += 1
        for pc in pcs:
            w = word(pc); i = fl.ins[(pc - f[0]) // 4]; m = i.mnemonic
            r, wr = fl.acc[(pc - f[0]) // 4]
            busy = {int(x) for x in re.findall(r'\b[xw](\d+)\b', i.op_str)}
            T = next(r_ for r_ in range(9, 16) if r_ not in busy)
            a = stub_base + len(stub); nxt = pc + 4 + BIAS
            if 'sp' in wr or m in ('br', 'blr', 'ret', 'ldr') and '[' not in i.op_str or 'x' in m[2:4] and m[:2] in ('ld', 'st'):
                rep['x18_unsupported'].append(f'{pc:#x}: {m} {i.op_str}'); continue
            c = [stur(T, S)] + ([ldur(T, V)] if 'x18' in r else [])
            if m in ('cbz', 'cbnz', 'tbz', 'tbnz'):
                tgt = int(i.op_str.split('#')[-1], 16) + BIAS
                keep = 0xFFF8001F if m[0] == 't' else 0xFF00001F
                c += [w & keep & ~31 | 3 << 5 | T, ldur(T, S)]
                c += [br(a + 4 * len(c), nxt), ldur(T, S)]; c += [br(a + 4 * len(c), tgt)]
            else:
                if m in ('adr', 'adrp'):
                    val = int(i.op_str.split('#')[-1], 16) + BIAS
                    d = (val >> 12) - ((a + 4 * len(c)) >> 12)
                    c += [0x90000000 | (d & 3) << 29 | ((d >> 2) & 0x7FFFF) << 5 | T,
                          0x91000000 | (val & 0xFFF) << 10 | T << 5 | T]
                else:
                    v = rename(w, pc, T)
                    if v is None: rep['x18_unsupported'].append(f'{pc:#x}: {m} {i.op_str}'); continue
                    c.append(v)
                c += ([stur(T, V)] if 'x18' in wr else []) + [ldur(T, S)]; c += [br(a + 4 * len(c), nxt)]
            stub += struct.pack(f'<{len(c)}I', *c)
            struct.pack_into('<I', text, pc, br(pc + BIAS, a)); rep['x18_stubbed'] += 1

    for i in np.flatnonzero((words & 0xFFE0001F) == 0xD4000001):
        pc = lo + 4 * int(i); rep['svc'].append(hex(pc) + ('' if func_of(pc) else ' (ngoài FDE, có thể là data)'))
    return rep, bytes(stub)


def convert(data, install_name):
    elf = Elf(data)
    if len(elf.load) != 2 or elf.load[0][3] != 0: raise SystemExit('Chỉ hỗ trợ ELF 2 PT_LOAD, base 0')
    t, d = elf.load
    dstart = down(d[3]); dlead = d[3] - dstart
    if up(t[6]) > dstart: raise SystemExit('Segment text/data chồng nhau ở trang 16K')
    text = bytearray(data[t[2]:t[2] + t[5]])
    dfile = bytes(dlead) + data[d[2]:d[2] + d[5]]
    dvm = up(dlead + d[6]); tls = BIAS + dstart + dvm
    stubs = tls + PAGE; rep, sc = patch(elf, text, tls, stubs)
    sc += bytes(up(len(sc)) - len(sc))
    text += bytes(up(len(text)) - len(text)); dfile += bytes(up(len(dfile)) - len(dfile))

    segs, body, off = [], b'', PAGE
    def seg(name, vm, vmsize, blob, prot, sects=()):
        nonlocal off, body
        segs.append((name, vm, vmsize, off if blob else 0, len(blob), prot, sects)); body += blob; off += len(blob)
    segs.append(('__TEXT', 0, PAGE, 0, PAGE, 5, ()))
    seg('__ELFTX', BIAS, len(text), bytes(text), 5, (('__elf', BIAS, len(text), PAGE, 0x80000400),))
    seg('__ELFDA', BIAS + dstart, dvm, dfile, 3)
    seg('__FKTLS', tls, PAGE, b'', 3)
    if sc: seg('__ELFST', stubs, len(sc), sc, 5, (('__stubs18', stubs, len(sc), PAGE, 0x80000400),))
    link = stubs + len(sc)
    segs.append(('__LINKEDIT', link, PAGE, off, 16, 1, ())); body += bytes(16)

    lc = []
    for name, vm, vms, fo, fs, prot, sects in segs:
        c = struct.pack('<16sQQQQiiII', name.encode(), vm, vms, fo, fs, prot, prot, len(sects), 0)
        for sn, sa, ss, so, fl in sects:
            c += struct.pack('<16s16sQQIIIIIIII', sn.encode(), name.encode(), sa, ss, so, 14, 0, 0, fl, 0, 0, 0)
        lc.append((0x19, c))
    def dylib(cmd, n, v):
        s = n.encode() + b'\0'; s += bytes(-len(s) % 8)
        lc.append((cmd, struct.pack('<IIII', 24, 2 if cmd == 0xD else 2, v, 0x10000) + s))
    dylib(0xD, install_name, 0x10000)
    lc.append((0x80000022, bytes(40)))                               # LC_DYLD_INFO_ONLY rỗng
    lc.append((0x2, struct.pack('<IIII', off, 0, off, 16)))          # LC_SYMTAB rỗng
    lc.append((0xB, bytes(72)))                                      # LC_DYSYMTAB
    lc.append((0x1B, hashlib.sha256(data).digest()[:16]))            # LC_UUID
    lc.append((0x32, struct.pack('<IIII', 2, 16 << 16, 16 << 16, 0)))  # iOS, minos 16.0
    dylib(0xC, '/usr/lib/libSystem.B.dylib', 0x10000)
    blob = b''.join(struct.pack('<II', c, len(b) + 8) + b for c, b in lc)
    hdr = struct.pack('<IiiIIIII', 0xFEEDFACF, 0x0100000C, 0, 6, len(lc), len(blob), 0x100085, 0) + blob
    if len(hdr) > PAGE - 0x400: raise SystemExit('Header quá lớn')
    rep.update(elf_sha256=hashlib.sha256(data).hexdigest(), bias=BIAS, tls_page=tls)
    return hdr + bytes(PAGE - len(hdr)) + body, rep


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('elf'); ap.add_argument('dylib'); ap.add_argument('--report')
    a = ap.parse_args()
    out, rep = convert(open(a.elf, 'rb').read(), '@rpath/' + a.dylib.rsplit('/', 1)[-1])
    open(a.dylib, 'wb').write(out)
    if a.report: json.dump(rep, open(a.report, 'w'), indent=1, ensure_ascii=False)
    for k, v in rep.items(): print(f'{k:18} {len(v) if isinstance(v, list) else v}' + (f'  vd: {v[:4]}' if isinstance(v, list) and v else ''))
