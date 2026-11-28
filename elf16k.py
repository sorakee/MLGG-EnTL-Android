"""16 KB page alignment for the libmain.so we patch.

Phones whose kernel uses 16 KB memory pages refuse to load a library with any PT_LOAD segment aligned below the
page size ("program alignment (4096) cannot be smaller than system page size (16384)"), unless Android runs the
app in its 4 KB compatibility mode. The game's own libraries are 16 KB aligned, but LIEF's add_library appends
segments with p_align 0x1000, so the patched copy would crash at startup on such a phone.

LIEF places those segments so that they also work with 16 KB pages; only p_align is too small. align_16k checks
that (offset and address agree modulo 16 KB, no two segments share a 16 KB page) and raises p_align; if the layout
doesn't allow it, it fails instead of shipping a library that can't load.
"""
import struct

PAGE = 0x4000
PT_LOAD = 1


def _load_segments(data: bytes):
    if data[:4] != b'\x7fELF' or data[4] != 2 or data[5] != 1:
        raise ValueError('not a 64-bit little-endian ELF')
    phoff = struct.unpack_from('<Q', data, 0x20)[0]
    phentsize, phnum = struct.unpack_from('<HH', data, 0x36)
    for i in range(phnum):
        at = phoff + i * phentsize
        p_type, _, p_offset, p_vaddr, _, _, p_memsz, p_align = struct.unpack_from('<IIQQQQQQ', data, at)
        if p_type == PT_LOAD:
            yield at, p_offset, p_vaddr, p_memsz, p_align


def min_load_alignment(data: bytes) -> int:
    return min(seg[4] for seg in _load_segments(data))


def align_16k(data: bytes) -> bytes:
    out = bytearray(data)
    pages = []
    for at, offset, vaddr, memsz, align in _load_segments(data):
        if (offset - vaddr) % PAGE:
            raise ValueError(f'segment at {vaddr:#x} (file {offset:#x}) cannot be mapped with 16 KB pages')
        pages.append((vaddr // PAGE, -(-(vaddr + memsz) // PAGE), vaddr))
        if align < PAGE:
            struct.pack_into('<Q', out, at + 0x30, PAGE)  # p_align
    pages.sort()
    for (_, end, a), (start, _, b) in zip(pages, pages[1:]):
        if start < end:
            raise ValueError(f'segments at {a:#x} and {b:#x} share a 16 KB page')
    return bytes(out)
