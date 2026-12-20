# SPDX-License-Identifier: AGPL-3.0-only
"""Small synthetic listings and section tables only. No platform SDK or app required."""
import contextlib
import io
import struct
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import dex_check
import elf_check


def listing(name="Lsample/Cloud;", literal="mist", offset="000120", index="04"):
    return (f"Class #0            -\n"
            f"  Class descriptor  : '{name}'\n"
            f"  Access flags      : 0x0001 (PUBLIC)\n"
            f"    #0              : (in {name})\n"
            f"      name          : 'draw'\n"
            f"      type          : '()V'\n"
            f'{offset}: 1a00 {index}00 |0000: const-string v0, "{literal}" // string@{index}\n'
            f"  source_file_idx   : {index} (Cloud.java)\n").encode()


def dex_header():
    # Just enough structure for the header check. The external disassembler is mocked.
    data = bytearray(144)
    data[:8] = b"dex\n039\0"
    struct.pack_into("<III", data, 32, len(data), 112, 0x12345678)
    struct.pack_into("<II", data, 96, 1, 112)
    return data


def elf(code=b"abcd", version=b"spring", note=b"1234", owner=b"GNU\0"):
    names = b"\0.shstrtab\0.text\0.rodata\0.note.gnu.build-id\0"
    data = bytearray(64)
    rows = [bytes(64)]
    for name, typ, flags, payload in (
            (b".shstrtab", 3, 0, names), (b".text", 1, 6, code),
            (b".rodata", 1, 2, version), (b".note.gnu.build-id", 7, 2,
             struct.pack("<III", 4, len(note), 3) + owner + note + bytes(-len(note) % 4))):
        data.extend(bytes(-len(data) % 4))
        rows.append(struct.pack("<IIQQQQIIQQ", names.index(name), typ, flags, 0,
                                len(data), len(payload), 0, 0, 4, 0))
        data.extend(payload)
    data.extend(bytes(-len(data) % 8))
    struct.pack_into("<16sHHIQQQIHHHHHH", data, 0, b"\x7fELF\x02\x01\x01",
                     3, 183, 1, 0, 0, len(data), 0, 64, 0, 0, 64, len(rows), 1)
    return data + b"".join(rows)


class Checks(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.files = [Path(work.name) / name for name in ("before", "after", "source", "stripped")]

    def compare(self, script, before, after, *options, ok=False):
        left, right = self.files[:2]
        left.write_bytes(before)
        right.write_bytes(after)
        cmd = [sys.executable, "-IB", str(ROOT / "tools" / script), str(left), str(right), *map(str, options)]
        proc = subprocess.run(cmd, capture_output=True, timeout=10)
        self.assertEqual(proc.returncode, 0 if ok else 1, proc.stderr)
        self.assertNotIn(b"Traceback", proc.stderr)
        if ok:
            self.assertTrue(proc.stdout)
        else:
            self.assertTrue(proc.stderr)

    def compare_listing(self, before, after, *args, ok=False):
        self.compare("dex_check.py", before, after, "--dump-count", 1, *args, ok=ok)

    def native(self, before, after, *args, ok=False):
        self.compare("elf_check.py", before, after, *args, ok=ok)

    def test_pool_and_address_relocation(self):
        self.compare_listing(listing(), listing(index="09", offset="000320"), ok=True)

    def test_literal_change(self):
        self.compare_listing(listing(), listing(literal="sunset"))

    def test_declared_change(self):
        self.compare_listing(listing(), listing(literal="sunset"), "--expect-change", "Lsample/Cloud;", ok=True)

    def test_missing_change(self):
        self.compare_listing(listing(), listing(), "--expect-change", "Lsample/Cloud;")

    def test_changed_method(self):
        self.compare_listing(listing(), listing().replace(b"'draw'", b"'paint'"))

    def test_changed_instruction(self):
        self.compare_listing(listing(), listing().replace(b"v0,", b"v1,"))

    def test_unresolved_pool_entry(self):
        self.compare_listing(listing(literal="???"), listing(literal="???", index="06"))

    def test_different_class_set(self):
        self.compare_listing(listing(), listing(name="Lsample/Sky;"))

    def test_duplicate(self):
        self.compare_listing(listing(), listing() * 2)

    def test_truncated(self):
        self.compare_listing(listing(), listing().split(b"source_file_idx")[0])

    def test_count_mismatch(self):
        self.compare_listing(listing(), listing() + listing(name="Lsample/Sky;"))

    def test_broken_descriptor(self):
        self.compare_listing(listing(), listing(name="invalid"))

    def test_empty(self):
        self.compare_listing(b"", b"")

    def test_tool_digest(self):
        self.compare("dex_check.py", dex_header(), dex_header(), "--dexdump", __file__, "--tool-sha256", "0" * 64)

    def test_bad_header(self):
        self.compare("dex_check.py", b"short", b"short", "--dexdump", __file__)

    def test_bad_class_offset(self):
        data = dex_header()
        struct.pack_into("<I", data, 100, 120)
        self.compare("dex_check.py", data, data, "--dexdump", __file__)

    def test_disassembler_stub(self):
        def output(args, **options):
            self.assertEqual(args[1], "-d")
            options["stdout"].write(listing())
        left, right = self.files[:2]
        for path in (left, right):
            path.write_bytes(dex_header())
        args = [str(left), str(right), "--dexdump", __file__]
        with patch.object(subprocess, "run", side_effect=output) as run, contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(dex_check.main(args), 0)
            self.assertEqual(run.call_count, 2)

    def test_disassembler_failure(self):
        left, right = self.files[:2]
        for path in (left, right):
            path.write_bytes(dex_header())
        with patch.object(subprocess, "run", side_effect=OSError()), contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(dex_check.main([str(left), str(right), "--dexdump", __file__]), 1)

    def test_identical(self):
        self.native(elf(), elf(), ok=True)

    def test_id_strict_by_default(self):
        self.native(elf(), elf(note=b"5678"))

    def test_id_only(self):
        self.native(elf(), elf(note=b"5678"), "--ignore-build-id", ok=True)

    def test_code_changed(self):
        self.native(elf(), elf(code=b"abce"), "--ignore-build-id")

    def test_wrong_note_owner(self):
        data = elf(owner=b"XYZ\0")
        self.native(data, data, "--ignore-build-id")

    def test_note_padding_is_significant(self):
        data = elf(note=b"id1")
        self.native(data, data.replace(b"id1\0", b"id1!"), "--ignore-build-id")

    def test_empty_note(self):
        data = elf(note=b"")
        self.native(data, data, "--ignore-build-id")

    def test_wrong_arch(self):
        data = elf()
        data[18] = 62
        self.native(data, data)

    def test_incomplete_elf(self):
        self.native(elf(), elf()[:-1])

    def test_wrong_name_index(self):
        data = elf()
        struct.pack_into("<I", data, len(data) - 64, len(data))
        self.native(data, data)

    def test_overlapping_sections(self):
        data = elf()
        offsets = elf_check.sections(data)
        struct.pack_into("<Q", data, len(data) - 64 + 24, offsets[b".text"][0])
        self.native(data, data, "--ignore-build-id")

    def test_aot(self):
        source, stripped = self.files[2:]
        source.write_bytes(elf(code=b"wxyz", version=b"longer"))
        stripped.write_bytes(elf(code=b"wxyz", version=b"summer"))
        self.native(elf(), stripped.read_bytes(), "--aot-source", source, "--stripped", stripped,
                    "--version", "summer", "--previous-version", "spring", ok=True)

    def test_wrong_aot(self):
        self.files[2].write_bytes(elf(code=b"wxyz"))
        self.native(elf(), elf(), "--aot-source", self.files[2])

    def test_wrong_stripped(self):
        self.files[3].write_bytes(elf(note=b"5678"))
        self.native(elf(), elf(), "--stripped", self.files[3])

    def test_old_version(self):
        self.native(elf(), elf(), "--previous-version", "spring")

    def test_missing_version(self):
        self.native(elf(), elf(), "--version", "summer")

    def test_release_metadata(self):
        attrs = ET.parse(ROOT / "src/android/AndroidManifest.xml").getroot().attrib
        version = next(v for k, v in attrs.items() if k.endswith("}versionName"))
        build = next(v for k, v in attrs.items() if k.endswith("}versionCode"))
        full = version + "+" + build
        assemble = (ROOT / "tools/assemble.py").read_text("utf8")
        verify = (ROOT / "tools/verify_apk.py").read_text("utf8")
        java = (ROOT / "tools/build.py").read_text("utf8")
        self.assertIn("DSH_APP_VERSION=" + full, assemble)
        self.assertIn(r"flutter.versionName=" + version + r"\nflutter.versionCode=" + build + r"\n", assemble)
        self.assertIn("version='" + full + "'", verify)
        self.assertIn(f"versionCode='{build}' versionName='{version}'", verify)
        self.assertIn(f"versionCode='{build}'", java)
        self.assertIn(f"versionCode={build},", java)
        self.assertIn(full, (ROOT.parent / "CHANGELOG.md").read_text("utf8").splitlines()[0])


if __name__ == "__main__":
    unittest.main()
