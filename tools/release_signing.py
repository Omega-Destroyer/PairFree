"""The release key of the desktop apps' updates (docs/DESKTOP.md, section 6): the program checks a downloaded update against it before it
replaces itself, so a release file changed on GitHub is not installed.

ECDSA with P-256 and SHA-256, through the `openssl` command line. The private key lives outside the repo, next to the other release secrets
(never commit it); the public half goes into desktop/shell/.../UpdateKeyData.kt, which the program carries.

    python tools/release_signing.py keygen --private E:\\Builds\\releases\\pairfree-update.pem
    python tools/release_signing.py sign PairFree.exe --private E:\\Builds\\releases\\pairfree-update.pem
        writes PairFree.exe.sig (64 bytes, r then s); upload both to the release.
    python tools/release_signing.py verify PairFree.exe
        checks FILE against FILE.sig and the public key in desktop/shell/.../UpdateKeyData.kt; run it on a signed file, or on one
        downloaded from the published release, before announcing it.
"""
import argparse
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
KEY_FILE = ROOT / "desktop" / "shell" / "src" / "commonMain" / "kotlin" / "UpdateKeyData.kt"


def find_openssl() -> str:
    """The openssl command: on the PATH, else the copy Git for Windows ships (which a plain PowerShell does not have on its PATH)."""
    found = shutil.which("openssl")
    if found:
        return found
    for base in (os.environ.get("ProgramFiles", r"C:\Program Files"), os.environ.get("ProgramFiles(x86)", r"C:\Program Files (x86)")):
        for rel in (r"Git\usr\bin\openssl.exe", r"Git\mingw64\bin\openssl.exe"):
            candidate = pathlib.Path(base) / rel
            if candidate.exists():
                return str(candidate)
    raise SystemExit("openssl was not found: install Git for Windows (it ships one) or put openssl on the PATH")


def openssl(*args, **kw):
    try:
        return subprocess.run([find_openssl(), *args], check=True, capture_output=True, **kw)
    except subprocess.CalledProcessError as e:
        raise SystemExit("openssl failed: " + e.stderr.decode(errors="replace").strip())


def public_coordinates(private: pathlib.Path):
    """The public key's X and Y as 64 hex digits each."""
    der = openssl("ec", "-in", str(private), "-pubout", "-outform", "DER").stdout
    point = der[-65:]
    if point[0] != 4:
        raise SystemExit("not an uncompressed P-256 public key")
    return point[1:33].hex(), point[33:].hex()


def der_to_raw(sig: bytes) -> bytes:
    """An ECDSA signature in DER (what openssl writes) as 64 bytes, r then s, each padded to 32."""
    if sig[0] != 0x30:
        raise ValueError("not a DER signature")
    i = 2 + (sig[1] & 0x7F) if sig[1] & 0x80 else 2
    parts = []
    for _ in range(2):
        if sig[i] != 2:
            raise ValueError("not a DER integer")
        n = sig[i + 1]
        parts.append(sig[i + 2:i + 2 + n].lstrip(b"\0").rjust(32, b"\0"))
        i += 2 + n
    return parts[0] + parts[1]


def raw_to_der(raw: bytes) -> bytes:
    """The 64-byte r||s signature the release uses as the DER form openssl verifies."""
    if len(raw) != 64:
        raise ValueError(f"an ECDSA P-256 signature is 64 bytes, not {len(raw)}")
    parts = []
    for part in (raw[:32], raw[32:]):
        part = part.lstrip(b"\0") or b"\0"
        if part[0] & 0x80:
            part = b"\0" + part
        parts.append(b"\x02" + bytes([len(part)]) + part)
    body = b"".join(parts)
    return b"\x30" + bytes([len(body)]) + body


def verify_bytes(data: bytes, signature: bytes, x: str, y: str) -> bool:
    """Checks [signature] against the public key coordinates the program carries."""
    if len(signature) != 64 or len(x) != 64 or len(y) != 64:
        return False
    with tempfile.TemporaryDirectory() as d:
        folder = pathlib.Path(d)
        data_file = folder / "data"
        sig_file = folder / "sig.der"
        key_file = folder / "key.der"
        data_file.write_bytes(data)
        sig_file.write_bytes(raw_to_der(signature))
        key_conf = folder / "key.conf"
        key_conf.write_text(
            "asn1=SEQUENCE:spki\n[spki]\nalg=SEQUENCE:alg\nkey=FORMAT:HEX,BITSTRING:04" + x + y + "\n" +
            "[alg]\noid1=OID:id-ecPublicKey\noid2=OID:prime256v1\n",
            encoding="utf-8",
        )
        generated = subprocess.run(
            [find_openssl(), "asn1parse", "-genconf", str(key_conf), "-noout", "-out", str(key_file)],
            capture_output=True,
        )
        if generated.returncode != 0:
            return False
        verified = subprocess.run(
            [find_openssl(), "dgst", "-sha256", "-verify", str(key_file), "-keyform", "DER",
             "-signature", str(sig_file), str(data_file)],
            capture_output=True,
        )
        return verified.returncode == 0


def committed_key(path: pathlib.Path = KEY_FILE) -> tuple[str, str]:
    text = path.read_text(encoding="utf-8")
    x = re.search(r'UPDATE_KEY_X = "([0-9a-f]*)"', text)
    y = re.search(r'UPDATE_KEY_Y = "([0-9a-f]*)"', text)
    if not x or not y or len(x.group(1)) != 64 or len(y.group(1)) != 64:
        raise SystemExit(f"{path} does not carry a complete public key")
    return x.group(1), y.group(1)


def sign_bytes(private: pathlib.Path, data: bytes) -> bytes:
    with tempfile.TemporaryDirectory() as d:
        f = pathlib.Path(d) / "data"
        f.write_bytes(data)
        return der_to_raw(openssl("dgst", "-sha256", "-sign", str(private), str(f)).stdout)


def key_source(x: str, y: str) -> str:
    return (
        "// Written by tools/release_signing.py keygen. The release key's public half, as two 32-byte coordinates in hex; empty until a key was made.\n"
        "package io.github.omegadestroyer.pairfree.shell\n\n"
        f'internal const val UPDATE_KEY_X = "{x}"\n'
        f'internal const val UPDATE_KEY_Y = "{y}"\n'
    )


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    k = sub.add_parser("keygen", help="make the release key and write its public half into the program's source")
    k.add_argument("--private", required=True, type=pathlib.Path)
    s = sub.add_parser("sign", help="write FILE.sig")
    s.add_argument("file", type=pathlib.Path)
    s.add_argument("--private", required=True, type=pathlib.Path)
    v = sub.add_parser("verify", help="check FILE against FILE.sig and the public key the program carries")
    v.add_argument("file", type=pathlib.Path)
    v.add_argument("--signature", type=pathlib.Path)
    v.add_argument("--key", type=pathlib.Path, default=KEY_FILE, help="the Kotlin file holding UPDATE_KEY_X and UPDATE_KEY_Y")
    a = ap.parse_args()
    if a.cmd == "keygen":
        if a.private.exists():
            sys.exit(f"{a.private} exists: not overwritten")
        a.private.parent.mkdir(parents=True, exist_ok=True)
        openssl("ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(a.private))
        x, y = public_coordinates(a.private)
        KEY_FILE.write_text(key_source(x, y), encoding="utf-8", newline="\n")
        print("wrote", a.private, "(keep it outside the repo, and keep a copy)")
        print("public half written to", KEY_FILE.relative_to(ROOT), ": every release from now on needs a signature made with it")
    elif a.cmd == "sign":
        sig = sign_bytes(a.private, a.file.read_bytes())
        out = a.file.with_name(a.file.name + ".sig")
        out.write_bytes(sig)
        print("wrote", out)
    else:
        signature = a.signature or a.file.with_name(a.file.name + ".sig")
        if not signature.is_file():
            sys.exit(f"signature not found: {signature}")
        x, y = committed_key(a.key)
        if not verify_bytes(a.file.read_bytes(), signature.read_bytes(), x, y):
            sys.exit(f"signature does not match {a.file} and {a.key}")
        print(f"signature verified: {a.file}")


if __name__ == "__main__":
    main()
