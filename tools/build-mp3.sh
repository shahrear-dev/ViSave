#!/usr/bin/env bash
# Build the small LAME encoder only. No FFmpeg, native decoder or CLI.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
ndk=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
if [[ -z "$ndk" ]]; then
    ndk=$(find "$ANDROID_HOME/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
fi
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$bin/clang"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
curl -fsSL --retry 3 https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz -o lame.tar.gz
echo 'ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  lame.tar.gz' | sha256sum -c -
tar xzf lame.tar.gz
mkdir -p "$root/app/src/main/assets"
cp lame-3.100/COPYING "$root/app/src/main/assets/LAME-COPYING.txt"
build() (
    abi=$1
    triple=$2
    target=$3
    cp -r lame-3.100 "$abi"
    cd "$abi"
    export CC="$bin/${triple}24-clang" AR="$bin/llvm-ar" RANLIB="$bin/llvm-ranlib" NM="$bin/llvm-nm" STRIP="$bin/llvm-strip"
    export CFLAGS="-O2 -fPIC -fno-strict-aliasing -Wno-error=implicit-function-declaration -Wno-error=incompatible-function-pointer-types -Wno-error=incompatible-pointer-types -Wno-error=int-conversion"
    ./configure --host="$target" --build="$(gcc -dumpmachine)" --disable-frontend --disable-decoder \
        --disable-shared --enable-static --disable-gtktest --disable-asm --disable-analyzer-hooks \
        --with-pic --disable-dependency-tracking > configure.log || { tail -70 config.log; exit 1; }
    make -C libmp3lame -j2 > build.log || { tail -30 build.log; exit 1; }
    out="$root/app/src/main/jniLibs/$abi"
    mkdir -p "$out"
    "$CC" -fPIC -shared -O2 -Wl,-z,max-page-size=16384,-z,defs -Wl,-soname,libvisavemp3.so \
        -Iinclude "$root/tools/mp3_bridge.c" libmp3lame/.libs/libmp3lame.a -lm -o "$out/libvisavemp3.so"
    "$STRIP" --strip-unneeded "$out/libvisavemp3.so"
    ls -lh "$out/libvisavemp3.so"
)
build arm64-v8a aarch64-linux-android aarch64-linux-android & p1=$!
build armeabi-v7a armv7a-linux-androideabi arm-linux-androideabi & p2=$!
build x86_64 x86_64-linux-android x86_64-linux-android & p3=$!
failed=0
for pid in "$p1" "$p2" "$p3"; do wait "$pid" || failed=1; done
exit "$failed"
