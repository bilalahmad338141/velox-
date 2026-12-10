#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK r28c directory}"
clang="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
"$clang" --target=wasm32 -O2 -nostdlib -Wl,--no-entry,--strip-all,--allow-undefined,--export=metres android/native/segment.c -o ui/segment.wasm
chmod 644 ui/segment.wasm
