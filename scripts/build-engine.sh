#!/usr/bin/env bash
# Cross-compiles dkaraush/tinyasr (Apache-2.0, pinned commit) for Android arm64-v8a.
# Produces app/src/main/cpp/prebuilt/arm64-v8a/libtinyasr.a and headers.
#
# Usage (Git Bash on Windows / bash on macOS or Linux):
#   ANDROID_HOME=/path/to/sdk ./scripts/build-engine.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REV="c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
SRC_DIR="$ROOT/third_party/tinyasr-src"

# Locate SDK
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_DIR" ] && [ -n "${LOCALAPPDATA:-}" ]; then
    SDK_DIR="$LOCALAPPDATA/Android/Sdk"
fi
NDK_DIR="${NDK_HOME:-$SDK_DIR/ndk/27.0.12077973}"

if [ ! -d "$NDK_DIR/toolchains/llvm" ]; then
    echo "ERROR: Android NDK 27 not found at $NDK_DIR" >&2
    exit 1
fi

# Locate cargo / rustup
export CARGO_HOME="${CARGO_HOME:-$ROOT/.toolchains/cargo}"
export RUSTUP_HOME="${RUSTUP_HOME:-$ROOT/.toolchains/rustup}"
if [ -x "$CARGO_HOME/bin/rustup.exe" ]; then
    export PATH="$CARGO_HOME/bin:$PATH"
elif [ -d "$CARGO_HOME/bin" ]; then
    export PATH="$CARGO_HOME/bin:$PATH"
elif ! command -v cargo >/dev/null 2>&1; then
    if [ -x "$HOME/.cargo/bin/cargo" ]; then
        export PATH="$HOME/.cargo/bin:$PATH"
    else
        echo "ERROR: cargo not found. Install Rust via https://rustup.rs and run: rustup target add aarch64-linux-android" >&2
        exit 1
    fi
fi

RUSTUP_BIN="$(command -v rustup || true)"
if [ -n "$RUSTUP_BIN" ]; then
    "$RUSTUP_BIN" target add aarch64-linux-android
fi

# Ensure source snapshot exists (offline snapshot is included in this repo at third_party/tinyasr-src)
if [ ! -f "$SRC_DIR/Cargo.toml" ]; then
    echo "Source snapshot missing at $SRC_DIR. Restoring from pinned commit $REV ..."
    python3 - "$SRC_DIR" "$REV" <<'PY'
import sys, os, json, urllib.request
root, rev = sys.argv[1], sys.argv[2]
os.makedirs(root, exist_ok=True)
files = ['Cargo.toml', 'LICENSE', 'README.md', 'include/tinyasr.h', 'include/tinylid.h']
for sub in ('src', 'src/lid'):
    req = urllib.request.Request(f'https://api.github.com/repos/dkaraush/tinyasr/contents/{sub}?ref={rev}', headers={'User-Agent':'soundtrace-build'})
    d = json.load(urllib.request.urlopen(req, timeout=45))
    for x in d:
        if x['type'] == 'file': files.append(x['path'])
for p in files:
    out = os.path.join(root, p)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    url = f'https://cdn.jsdelivr.net/gh/dkaraush/tinyasr@{rev}/{p}'
    open(out, 'wb').write(urllib.request.urlopen(url, timeout=60).read())
open(os.path.join(root, 'UPSTREAM_COMMIT'), 'w').write(rev + '\n')
PY
fi

LLVM_BIN="$NDK_DIR/toolchains/llvm/prebuilt"
HOST_PREBUILT="$(ls "$LLVM_BIN" | head -1)"
LLVM_BIN="$LLVM_BIN/$HOST_PREBUILT/bin"

# On Windows pass Windows-style paths to Rust AR/LINKER if under Git Bash
if command -v cygpath >/dev/null 2>&1; then
    AR_BIN="$(cygpath -w "$LLVM_BIN/llvm-ar.exe")"
    LINKER_BIN="$(cygpath -w "$LLVM_BIN/aarch64-linux-android26-clang.cmd")"
else
    AR_BIN="$LLVM_BIN/llvm-ar"
    LINKER_BIN="$LLVM_BIN/aarch64-linux-android26-clang"
fi

export CARGO_TARGET_AARCH64_LINUX_ANDROID_AR="$AR_BIN"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$LINKER_BIN"

cargo build --manifest-path "$SRC_DIR/Cargo.toml" --release --features c-api --target aarch64-linux-android

OUT_DIR="$ROOT/app/src/main/cpp/prebuilt/arm64-v8a"
mkdir -p "$OUT_DIR"
cp "$SRC_DIR/target/aarch64-linux-android/release/libtinyasr.a" "$OUT_DIR/libtinyasr.a"
cp "$SRC_DIR/include/tinyasr.h" "$SRC_DIR/include/tinylid.h" "$ROOT/app/src/main/cpp/"
echo "Built TinyASR ARM64 static library -> $OUT_DIR/libtinyasr.a"
