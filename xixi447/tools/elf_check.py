# SPDX-License-Identifier: AGPL-3.0-only
"""Compare local ARM64 shared objects, allowing only explicitly selected differences."""
import argparse
import hashlib
import struct
import sys
from pathlib import Path

HEADER = struct.Struct("<16sHHIQQQIHHHHHH")
SECTION = struct.Struct("<IIQQQQIIQQ")


def sections(data):
    if len(data) < HEADER.size:
        raise ValueError("truncated ELF")
    ident, kind, arch, version, _, ph, sh, _, size, phsize, phnum, stride, count, names = HEADER.unpack_from(data)
    if (ident[:7] != b"\x7fELF\x02\x01\x01" or (kind, arch, version) != (3, 183, 1)
            or size != HEADER.size or stride != SECTION.size or not 0 < names < count
            or sh < size or sh + stride * count > len(data)):
        raise ValueError("invalid ELF64 ARM64 section table")
    spans = [(0, size), (sh, sh + stride * count)]
    if phnum:
        if phsize != 56 or ph < size or ph + phsize * phnum > len(data):
            raise ValueError("invalid program header table")
        spans.append((ph, ph + phsize * phnum))
    rows = [SECTION.unpack_from(data, sh + stride * i) for i in range(count)]
    _, typ, _, _, offset, length, *_ = rows[names]
    if typ != 3 or not length or offset + length > len(data):
        raise ValueError("invalid section names")
    strings = bytes(data[offset:offset + length])
    if strings[0] or strings[-1]:
        raise ValueError("unterminated section names")
    result = {}
    for index, typ, flags, _, start, length, *_ in rows[1:]:
        if index >= len(strings):
            raise ValueError("invalid section name index")
        name = strings[index:strings.index(b"\0", index)]
        if typ == 8:  # SHT_NOBITS occupies no file bytes.
            continue
        if start + length > len(data):
            raise ValueError("section outside file")
        if length:
            spans.append((start, start + length))
        if name in (b".text", b".rodata", b".note.gnu.build-id"):
            if name in result or not length:
                raise ValueError("duplicate or empty comparison section")
            if name == b".note.gnu.build-id":
                if typ != 7:
                    raise ValueError("invalid build ID section type")
            elif typ != 1 or (name == b".text" and not flags & 4):
                raise ValueError("invalid code or data section")
            result[name] = (start, start + length)
    spans.sort()
    if any(end > following for (_, end), (following, _) in zip(spans, spans[1:])):
        raise ValueError("overlapping ELF sections")
    if b".text" not in result:
        raise ValueError("missing text section")
    return result


def section(data, offsets, name):
    if name not in offsets:
        raise ValueError("missing comparison section")
    return memoryview(data)[slice(*offsets[name])]


def without_id(data, offsets):
    note = section(data, offsets, b".note.gnu.build-id")
    if len(note) < 16:
        raise ValueError("truncated build ID")
    namesz, descsz, typ = struct.unpack_from("<III", note)
    if (namesz != 4 or typ != 3 or note[12:16] != b"GNU\0" or not descsz
            or len(note) != 16 + ((descsz + 3) & ~3)):
        raise ValueError("invalid GNU build ID")
    start = offsets[b".note.gnu.build-id"][0] + 16
    # Keep the note header, alignment padding and every other byte.
    digest = hashlib.sha256(memoryview(data)[:start])
    digest.update(bytes(descsz))
    digest.update(memoryview(data)[start + descsz:])
    return digest.digest()


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--ignore-build-id", action="store_true", help="ignore only the GNU note descriptor")
    mode.add_argument("--aot-source", type=Path, help="compare candidate .text against this unstripped build")
    parser.add_argument("--stripped", type=Path, help="also match the complete candidate against this build")
    parser.add_argument("--version", help="require this version literal in the candidate")
    parser.add_argument("--previous-version", help="reject this old version literal in the candidate")
    args = parser.parse_args(argv)
    try:
        old, new = args.before.read_bytes(), args.after.read_bytes()
        left, right = sections(old), sections(new)
        if args.aot_source is not None:
            source = args.aot_source.read_bytes()
            if section(source, sections(source), b".text") != section(new, right, b".text"):
                raise ValueError("AOT code differs from source build")
            for name in (b".text", b".rodata"):
                a, b = (hashlib.sha256(section(d, offsets, name)).hexdigest()
                        for d, offsets in ((old, left), (new, right)))
                print(f"{name.decode()} before={a} after={b}")
        elif args.ignore_build_id:
            if without_id(old, left) != without_id(new, right):
                raise ValueError("differences outside GNU build ID")
        elif old != new:
            raise ValueError("ELF bytes differ")
        if args.stripped is not None and args.stripped.read_bytes() != new:
            raise ValueError("candidate differs from stripped build")
        if args.version is not None and (not args.version or args.version.encode() not in new):
            raise ValueError("missing version literal")
        if args.previous_version is not None and args.previous_version.encode() in new:
            raise ValueError("previous version present")
        print("ELF checks passed")
        return 0
    except ValueError as exc:
        print(exc, file=sys.stderr)
    except OSError:
        print("cannot read input", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
