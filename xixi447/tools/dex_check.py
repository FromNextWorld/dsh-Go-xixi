# SPDX-License-Identifier: AGPL-3.0-only
"""Compare one pair of DEX files or two saved dexdump -d listings offline."""
import argparse
import hashlib
import re
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

DESCRIPTOR = re.compile(rb" +Class descriptor\s*:\s*'(L[^'\s]+;)'")
ADDRESS = re.compile(rb"^[\da-fA-F]{6,}:\s*(?:[\da-fA-F ]+|\.\.\.)?\|(?:\[[\da-fA-F]+\] )?")
POOL = re.compile(rb" // (?:field|type|method|string|proto|method_handle|call_site)@[\da-fA-F]+$")
SOURCE = re.compile(rb"^( +source_file_idx\s*:\s*)-?\d+ (?=\()")


def class_count(path):
    with path.open("rb") as stream:
        header = stream.read(112)
    if len(header) != 112 or not re.fullmatch(rb"dex\n(?:03[5789]|040)\x00", header[:8]):
        raise ValueError("unsupported or truncated DEX")
    size, header_size, endian = struct.unpack_from("<III", header, 32)
    count, offset = struct.unpack_from("<II", header, 96)
    if (size != path.stat().st_size or header_size != 112 or endian != 0x12345678
            or not count or offset < 112 or offset % 4 or offset + 32 * count > size):
        raise ValueError("invalid DEX class table")
    return count


def table(lines, expected):
    """Retain class members, literal values, method-relative offsets and symbolic instructions."""
    if expected <= 0:
        raise ValueError("positive class count required")
    result = {}
    name = None
    for raw in lines:
        line = raw.rstrip(b"\r\n")
        if not line:
            continue
        if line.startswith(b"Class #"):
            if name is not None:
                raise ValueError("incomplete class")
            continue
        if line.lstrip().startswith(b"Class descriptor"):
            match = DESCRIPTOR.fullmatch(line)
            if name is not None or not match or match[1] in result:
                raise ValueError("invalid or duplicate class descriptor")
            name = match[1]
            digest = hashlib.sha256()
            members = 0
        if name is None:
            continue
        address = ADDRESS.match(line)
        if address:
            line = line[address.end():]
            # Do not discard an unresolved numeric operand.
            if b"???" not in line:
                line = POOL.sub(b"", line)
        end = SOURCE.match(line)
        if end:
            line = SOURCE.sub(rb"\1", line)
        digest.update(line + b"\n")
        if end:
            if members < 2:
                raise ValueError("missing class body")
            result[name] = digest.digest()
            name = None
        members += 1
    if name is not None or len(result) != expected:
        raise ValueError("incomplete class listing")
    return result


def disassemble(path, tool):
    count = class_count(path)
    with tempfile.TemporaryFile() as output:
        subprocess.run([str(tool), "-d", str(path.resolve(strict=True))], check=True, timeout=120,
                       stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.DEVNULL)
        output.seek(0)
        return table(output, count)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--dexdump", type=Path, help="trusted local Android build-tools executable")
    mode.add_argument("--dump-count", type=int, help="saved listings only, expected classes per listing")
    parser.add_argument("--tool-sha256", help="optional expected SHA-256 of dexdump")
    parser.add_argument("--expect-change", action="append", default=[], metavar="DESCRIPTOR",
                        help="exact changed class set, repeat once per class (default none)")
    args = parser.parse_args(argv)
    try:
        expected = {s.encode("utf8") for s in args.expect_change}
        if args.dexdump is not None:
            tool = args.dexdump.resolve(strict=True)
            if args.tool_sha256 is not None:
                with tool.open("rb") as stream:
                    actual = hashlib.file_digest(stream, "sha256").hexdigest()
                if actual != args.tool_sha256.lower():
                    raise ValueError("tool digest mismatch")
            old, new = (disassemble(p, tool) for p in (args.before, args.after))
        else:
            if args.tool_sha256 is not None:
                raise ValueError("tool digest requires --dexdump")
            with args.before.open("rb") as left, args.after.open("rb") as right:
                old, new = (table(s, args.dump_count) for s in (left, right))
        if old.keys() != new.keys():
            raise ValueError("class sets differ")
        changed = {name for name in old if old[name] != new[name]}
        if changed != expected:
            raise ValueError(f"unexpected change set ({len(changed)} changed, {len(expected)} expected)")
        print(f"classes={len(old)} changed={len(changed)}")
        return 0
    except ValueError as exc:
        print(exc, file=sys.stderr)
    except (OSError, subprocess.SubprocessError):
        print("cannot read input or run dexdump", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
