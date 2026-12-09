"""Extract the embedded MSI from the historical Groovio installer, without executing it."""
import pathlib
import struct
import sys

exe = pathlib.Path(sys.argv[1]).read_bytes()
output = pathlib.Path(sys.argv[2])
def u16(offset): return struct.unpack_from("<H", exe, offset)[0]
def u32(offset): return struct.unpack_from("<I", exe, offset)[0]
assert exe[:2] == b"MZ", "Not a PE executable"
pe = u32(0x3c)
assert exe[pe:pe+4] == b"PE\0\0"
optional = pe + 24
directories = optional + (112 if u16(optional) == 0x20b else 96)
resources = u32(directories + 16)
sections = optional + u16(pe + 20)
def offset(rva):
    for i in range(u16(pe+6)):
        pos = sections + i*40
        size, start, raw_size, raw = struct.unpack_from("<IIII", exe, pos+8)
        if start <= rva < start + max(size, raw_size):
            return raw + rva - start
    raise ValueError("Unmapped PE resource")
root = offset(resources)
signature = bytes.fromhex("D0CF11E0A1B11AE1")
matches = []
def visit(relative, depth=0):
    assert depth <= 4, "Unexpected resource hierarchy"
    start = root + relative
    count = u16(start+12) + u16(start+14)
    for i in range(count):
        target = u32(start+16+i*8+4)
        if target & 0x80000000:
            visit(target & 0x7fffffff, depth+1)
        else:
            data = root + target
            rva, length = struct.unpack_from("<II", exe, data)
            begin = offset(rva)
            if exe[begin:begin+8] == signature:
                matches.append((begin,length))
visit(0)
if len(matches) != 1:
    raise RuntimeError(f"Expected exactly one embedded MSI, found {len(matches)}")
start, length = matches[0]
output.write_bytes(exe[start:start+length])
print(f"Extracted original embedded MSI ({length} bytes), without running it")
