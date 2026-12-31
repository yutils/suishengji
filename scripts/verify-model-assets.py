#!/usr/bin/env python3
"""Verifies bundled model assets byte integrity against pinned upstream commit c2e03f2."""
import hashlib
import os
import sys
import gzip

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "models")

EXPECTED_DEC = {
    "zh.tzf": (49852403, "77e634e6b16298862169df056b9f279dc9d4fd13f982eccc4f690c86a35e1bdd"),
    "en-es-it-pt.tzf": (36923569, "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3"),
    "silero_vad.onnx": (2204103, "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31"),
    "tinypar.tpar": (809036, "0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9"),
    "tinylid.bin": (4443098, "fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc"),
}


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main():
    ok = True
    for name, (size, sha) in EXPECTED_DEC.items():
        # Check uncompressed source copy in third_party (if present) and/or packaged .gz
        gz_path = os.path.join(ASSETS, name + ".gz")
        plain_path = os.path.join(ASSETS, name)
        data = None
        if os.path.exists(gz_path):
            raw = open(gz_path, "rb").read()
            try:
                data = gzip.decompress(raw)
            except Exception as e:
                print(f"[FAIL] {name}: invalid gzip container: {e}")
                ok = False
                continue
        elif os.path.exists(plain_path):
            data = open(plain_path, "rb").read()
        else:
            print(f"[MISS] Neither {gz_path} nor {plain_path} exists")
            ok = False
            continue

        h = sha256(data)
        if len(data) != size or h != sha:
            print(f"[FAIL] {name}: size={len(data)} sha256={h} (expected {size}, {sha})")
            ok = False
        else:
            print(f"[OK] {name}: {size} bytes, SHA-256 verified")
    if not ok:
        sys.exit(1)
    print("All bundled model assets verified against Apache-2.0 commit c2e03f2.")


if __name__ == "__main__":
    main()
