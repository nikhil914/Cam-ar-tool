#!/usr/bin/env python3
"""Check that native libraries in an APK or AAB support 16 KB memory pages.

Google Play requires 16 KB page-size support for apps targeting Android 15+ that ship native code.
For every lib/<abi>/*.so in 64-bit ABIs (arm64-v8a, x86_64):
  * every PT_LOAD segment must have p_align >= 16384;
  * in an APK, an uncompressed (STORED) .so must start at a 16 KB-aligned offset in the zip.
32-bit libraries are listed but never fail the check.

Usage: check_16kb.py app.apk [more.apk|.aab ...]   Exit code 1 when any 64-bit library fails.
"""
import struct
import sys
import zipfile

PAGE = 16384
PT_LOAD = 1
ABIS_64 = ("arm64-v8a", "x86_64")


def elf_load_alignments(data: bytes):
    """Returns the p_align of each PT_LOAD segment, or raises ValueError for a non-ELF file."""
    if len(data) < 52 or data[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    cls, endian = data[4], data[5]
    e = "<" if endian == 1 else ">"
    if cls == 2:  # 64-bit
        phoff = struct.unpack_from(e + "Q", data, 0x20)[0]
        phentsize, phnum = struct.unpack_from(e + "HH", data, 0x36)
        type_off, align_off, align_fmt = 0, 48, "Q"
    elif cls == 1:  # 32-bit
        phoff = struct.unpack_from(e + "I", data, 0x1C)[0]
        phentsize, phnum = struct.unpack_from(e + "HH", data, 0x2A)
        type_off, align_off, align_fmt = 0, 28, "I"
    else:
        raise ValueError("unknown ELF class %d" % cls)
    out = []
    for i in range(phnum):
        base = phoff + i * phentsize
        if base + phentsize > len(data):
            raise ValueError("truncated program header table")
        if struct.unpack_from(e + "I", data, base + type_off)[0] == PT_LOAD:
            out.append(struct.unpack_from(e + align_fmt, data, base + align_off)[0])
    return out


def zip_data_offset(zf: zipfile.ZipFile, info: zipfile.ZipInfo) -> int:
    """Offset of the entry's data: local header (30 bytes) + name + extra field."""
    zf.fp.seek(info.header_offset)
    header = zf.fp.read(30)
    name_len, extra_len = struct.unpack_from("<HH", header, 26)
    return info.header_offset + 30 + name_len + extra_len


def check(path: str):
    """Yields (entry, abi, ok, message) for every native library in the archive."""
    is_apk = path.lower().endswith(".apk")
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            name = info.filename
            if not name.endswith(".so"):
                continue
            parts = name.split("/")
            if "lib" not in parts or parts.index("lib") + 1 >= len(parts):
                continue
            abi = parts[parts.index("lib") + 1]
            try:
                aligns = elf_load_alignments(zf.read(name))
            except ValueError as err:
                yield name, abi, abi not in ABIS_64, "unreadable: %s" % err
                continue
            problems = []
            low = [a for a in aligns if a < PAGE]
            if low:
                problems.append("LOAD p_align %s < 16384" % sorted(set(low)))
            if is_apk and info.compress_type == zipfile.ZIP_STORED:
                off = zip_data_offset(zf, info)
                if off % PAGE:
                    problems.append("stored at zip offset %d (not 16 KB aligned)" % off)
            ok = not problems or abi not in ABIS_64
            msg = "; ".join(problems) if problems else "ok (align %s)" % (min(aligns) if aligns else "n/a")
            if problems and abi not in ABIS_64:
                msg += " (32-bit, not required)"
            yield name, abi, ok, msg


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    failed = False
    for path in argv[1:]:
        print("== %s" % path)
        found = False
        for name, abi, ok, msg in check(path):
            found = True
            failed |= not ok
            print("%s %s: %s" % ("PASS" if ok else "FAIL", name, msg))
        if not found:
            print("no native libraries")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
