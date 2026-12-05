"""Tests for check_16kb.py with synthetic ELF files. Run: python3 -m unittest scripts/test_check_16kb.py"""
import os
import struct
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, os.path.dirname(__file__))
import check_16kb  # noqa: E402


def elf64(aligns):
    phoff, phentsize = 64, 56
    header = bytearray(64)
    header[:4] = b"\x7fELF"
    header[4], header[5], header[6] = 2, 1, 1
    struct.pack_into("<Q", header, 0x20, phoff)
    struct.pack_into("<HH", header, 0x36, phentsize, len(aligns) + 1)
    phdrs = bytearray()
    for a in aligns:
        ph = bytearray(phentsize)
        struct.pack_into("<I", ph, 0, 1)  # PT_LOAD
        struct.pack_into("<Q", ph, 48, a)
        phdrs += ph
    note = bytearray(phentsize)
    struct.pack_into("<I", note, 0, 4)  # PT_NOTE, ignored
    struct.pack_into("<Q", note, 48, 4)
    return bytes(header + phdrs + note)


def elf32(aligns):
    phoff, phentsize = 52, 32
    header = bytearray(52)
    header[:4] = b"\x7fELF"
    header[4], header[5], header[6] = 1, 1, 1
    struct.pack_into("<I", header, 0x1C, phoff)
    struct.pack_into("<HH", header, 0x2A, phentsize, len(aligns))
    phdrs = bytearray()
    for a in aligns:
        ph = bytearray(phentsize)
        struct.pack_into("<I", ph, 0, 1)
        struct.pack_into("<I", ph, 28, a)
        phdrs += ph
    return bytes(header + phdrs)


class Check16kTest(unittest.TestCase):
    def archive(self, suffix, entries):
        fd, path = tempfile.mkstemp(suffix=suffix)
        os.close(fd)
        self.addCleanup(os.remove, path)
        with zipfile.ZipFile(path, "w") as zf:
            for name, data, method in entries:
                zf.writestr(zipfile.ZipInfo(name), data, compress_type=method)
        return path

    def test_parses_alignments(self):
        self.assertEqual(check_16kb.elf_load_alignments(elf64([16384, 65536])), [16384, 65536])
        self.assertEqual(check_16kb.elf_load_alignments(elf32([4096])), [4096])
        with self.assertRaises(ValueError):
            check_16kb.elf_load_alignments(b"not elf" * 10)

    def test_aab_pass_and_fail(self):
        path = self.archive(".aab", [
            ("base/lib/arm64-v8a/libgood.so", elf64([16384, 16384]), zipfile.ZIP_DEFLATED),
            ("base/lib/arm64-v8a/libbad.so", elf64([4096]), zipfile.ZIP_DEFLATED),
            ("base/lib/armeabi-v7a/libold.so", elf32([4096]), zipfile.ZIP_DEFLATED),
        ])
        res = {n.split("/")[-1]: ok for n, _, ok, _ in check_16kb.check(path)}
        self.assertEqual(res, {"libgood.so": True, "libbad.so": False, "libold.so": True})
        self.assertEqual(check_16kb.main(["x", path]), 1)

    def test_apk_stored_misaligned(self):
        path = self.archive(".apk", [("lib/arm64-v8a/libx.so", elf64([16384]), zipfile.ZIP_STORED)])
        (_, _, ok, msg), = list(check_16kb.check(path))
        self.assertFalse(ok)
        self.assertIn("zip offset", msg)

    def test_apk_compressed_is_fine(self):
        path = self.archive(".apk", [("lib/x86_64/libx.so", elf64([16384]), zipfile.ZIP_DEFLATED)])
        self.assertEqual(check_16kb.main(["x", path]), 0)


if __name__ == "__main__":
    unittest.main()
