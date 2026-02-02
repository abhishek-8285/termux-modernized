#!/bin/bash
# Build Rust library for Android and copy to jniLibs
set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

# Ensure cargo is available
source ~/.cargo/env 2>/dev/null || true

echo "Building Rust library for Android..."

# Build for all architectures
for target in aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android; do
    echo "  Building for $target..."
    cargo build --target $target --release
done

echo "Copying libraries to jniLibs..."

# Map Rust targets to Android ABI folders
mkdir -p jniLibs/arm64-v8a jniLibs/armeabi-v7a jniLibs/x86 jniLibs/x86_64

cp target/aarch64-linux-android/release/libtermux_native.so jniLibs/arm64-v8a/
cp target/armv7-linux-androideabi/release/libtermux_native.so jniLibs/armeabi-v7a/
cp target/i686-linux-android/release/libtermux_native.so jniLibs/x86/
cp target/x86_64-linux-android/release/libtermux_native.so jniLibs/x86_64/

echo "Done! Libraries copied to jniLibs/"
ls -la jniLibs/*/libtermux_native.so
