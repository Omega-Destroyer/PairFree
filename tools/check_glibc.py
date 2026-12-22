#!/usr/bin/env python3
"""Fails when an ELF file needs a newer glibc than the oldest system a release supports.

    python tools/check_glibc.py squashfs-root --max 2.35

The AppImage is built on Ubuntu 22.04, whose glibc is 2.35. A bundled library that was built on a newer distribution would still run on
the build machine but not on the oldest supported one; this check catches that before the file is published.
"""
import argparse
import pathlib
import re
import subprocess
import sys

VERSION = re.compile(r"GLIBC_(\d+)\.(\d+)")


def elf_files(root: pathlib.Path):
    if root.is_file():
        yield root
        return
    for path in sorted(root.rglob("*")):
        try:
            with open(path, "rb") as f:
                if path.is_file() and f.read(4) == b"\x7fELF":
                    yield path
        except OSError:
            continue


def required_versions(text: str) -> set[tuple[int, int]]:
    return {(int(major), int(minor)) for major, minor in VERSION.findall(text)}


def file_versions(path: pathlib.Path) -> set[tuple[int, int]]:
    try:
        output = subprocess.check_output(["readelf", "--version-info", str(path)], text=True, errors="replace")
    except (OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"readelf cannot read {path}: install binutils") from error
    return required_versions(output)


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("path", type=pathlib.Path)
    parser.add_argument("--max", default="2.35", help="highest allowed GLIBC_x.y, for example 2.35")
    args = parser.parse_args(argv)
    try:
        allowed = tuple(int(part) for part in args.max.split("."))
    except ValueError as error:
        raise SystemExit(f"--max must look like 2.35, not {args.max!r}") from error
    if len(allowed) != 2:
        raise SystemExit(f"--max must look like 2.35, not {args.max!r}")

    files = list(elf_files(args.path))
    if not files:
        raise SystemExit(f"no ELF file under {args.path}")
    highest = (0, 0)
    failures = []
    for path in files:
        versions = file_versions(path)
        if not versions:
            continue
        newest = max(versions)
        highest = max(highest, newest)
        if newest > allowed:
            failures.append((path, newest))
    print(f"highest GLIBC requirement: {highest[0]}.{highest[1]} (allowed {allowed[0]}.{allowed[1]}, {len(files)} ELF files)")
    for path, version in failures:
        print(f"FAIL {path}: needs GLIBC_{version[0]}.{version[1]}", file=sys.stderr)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
