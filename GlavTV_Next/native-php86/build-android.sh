#!/usr/bin/env bash
set -euo pipefail
abi="$1"; out="$(realpath -m "$2")"
case "$abi" in
  arm64-v8a) triplet=aarch64-linux-android ;;
  x86_64) triplet=x86_64-linux-android ;;
  *) exit 2 ;;
esac
test -n "$ANDROID_NDK_HOME"
tc="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
test -x "$tc/bin/$triplet"26-clang
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"
version=8.6.0
curl -fL --proto '=https' --proto-redir '=https' --retry 2 -o php.tar.xz "https://www.php.net/distributions/php-$version.tar.xz"
printf '%s  php.tar.xz\n' '5f84beaa3d763aee1e4feed99bf54ec692c383b322e25626807b589238c3a087' | sha256sum -c -
tar -xJf php.tar.xz
cd "php-$version"
export CC="$tc/bin/$triplet"26-clang CXX="$tc/bin/$triplet"26-clang++
export AR="$tc/bin/llvm-ar" RANLIB="$tc/bin/llvm-ranlib" STRIP="$tc/bin/llvm-strip"
export CFLAGS="-O2 -fPIC" CXXFLAGS="-O2 -fPIC" LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
export PKG_CONFIG_LIBDIR="$tc/sysroot/usr/lib/$triplet/26/pkgconfig"
export PKG_CONFIG_PATH=""
# Android provides libz in the NDK sysroot but does not ship zlib.pc.
# Explicitly use target headers and the target linker, never host zlib.
export ZLIB_CFLAGS="-I$tc/sysroot/usr/include"
export ZLIB_LIBS="-lz"
printf '#include <zlib.h>\nint main(void) { return zlibVersion() == 0; }\n' > "$work/zlib-probe.c"
"$CC" $ZLIB_CFLAGS "$work/zlib-probe.c" $ZLIB_LIBS -o "$work/zlib-probe"

# Android bionic does not expose the private re-entrant resolver API.
# Follow the Android PHP build convention: do not select res_nsearch.
export ac_cv_func_res_nsearch=no
# Initial offline ABI probe, not a complete provider runtime.
./configure --build="$(gcc -dumpmachine)" --host="$triplet" \
  --enable-embed=shared --enable-cli --disable-cgi --disable-phpdbg \
  --disable-all --without-pear --without-pcre-jit \
  --enable-ctype --enable-filter --enable-session --enable-tokenizer \
  --with-zlib --without-libxml \
  --with-config-file-path=/nonexistent --with-config-file-scan-dir=/nonexistent \
  2>&1 | tee "$work/configure.log"
# Also guard against cross-configure library probes incorrectly defining the macro.
sed -i '/^#define HAVE_RES_NSEARCH 1$/d' main/php_config.h
make -j"$(nproc)" 2>&1 | tee "$work/build.log"
test -f libs/libphp.so
mkdir -p "$out/$abi" "$out/licenses"
cp -L libs/libphp.so "$out/$abi/libphp.so"
"$CC" $CFLAGS -shared $LDFLAGS -Wl,--no-undefined \
  -I. -Imain -IZend -ITSRM -Isapi/embed \
  "$here/php86_jni.c" -L"$out/$abi" -lphp -o "$out/$abi/libglavtv_php86.so"
for so in "$out/$abi/"*.so; do
    "$tc/bin/llvm-readelf" -lW "$so"
    "$tc/bin/llvm-readelf" -lW "$so" | awk '/^[[:space:]]*LOAD[[:space:]]/ {n++; if ($NF!="0x4000" && $NF!="0x10000" && $NF!="0x200000") bad=1} END{exit (!n||bad)}'
    "$tc/bin/llvm-readelf" -dW "$so" | grep NEEDED || true
done
cp LICENSE "$out/licenses/PHP-LICENSE.txt"
printf '%s\n' "PHP $version; embed SAPI; Android API 26; ABI $abi; 16 KiB ELF alignment; offline probe only" > "$out/$abi/build-info.txt"
echo "PHP86_ANDROID_BUILD_OK $abi"
