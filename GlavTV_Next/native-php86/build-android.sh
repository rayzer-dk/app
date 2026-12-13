#!/usr/bin/env bash
set -euo pipefail
abi="$1"; out="$(realpath -m "$2")"; profile="${3:-minimal}"
case "$profile" in minimal|extensions) ;; *) exit 2 ;; esac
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
mkdir -p "$out/diagnostics"
# Preserve only build logs and generated feature definitions, even on failure.
cleanup() {
    local rc=$?
    for file in configure.log build.log private-resolver-symbols; do
        if [ -f "$work/$file" ]; then cp "$work/$file" "$out/diagnostics/$file" || true; fi
    done
    if [ -f "$work/php-8.6.0/main/php_config.h" ]; then
        grep -E '^#define (HAVE_(RES_NSEARCH|RES_SEARCH|DN_SKIPNAME|DN_EXPAND|DNS_SEARCH)|PHP_VERSION)' "$work/php-8.6.0/main/php_config.h" > "$out/diagnostics/dns-features.txt" || true
    fi
    printf '%s\n' "$rc" > "$out/diagnostics/exit-code.txt"
    rm -rf "$work"
}
trap cleanup EXIT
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
extension_flags=(--without-libxml)
if [ "$profile" = extensions ]; then
    env -u CC -u CXX -u AR -u RANLIB -u STRIP -u CFLAGS -u CXXFLAGS -u CPPFLAGS -u LDFLAGS -u PKG_CONFIG_LIBDIR -u PKG_CONFIG_PATH \
      bash "$here/build-dependencies.sh" "$abi" "$work/deps" 2>&1 | tee "$out/diagnostics/dependencies.log"
    prefix="$(cat "$work/deps/prefix.txt")"
    export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig:$prefix/share/pkgconfig"
    export CPPFLAGS="-I$prefix/include"
    export LDFLAGS="$LDFLAGS -L$prefix/lib"
    # PHP's Autoconf extension checks must resolve the static transitive libs.
    printf '#!/bin/sh\nexec /usr/bin/pkg-config --static "$@"\n' > "$work/pkg-config-static"
    chmod +x "$work/pkg-config-static"
    export PKG_CONFIG="$work/pkg-config-static"
    for package in libcurl openssl libxml-2.0 libzip sqlite3 libpng libjpeg oniguruma zlib; do
        "$PKG_CONFIG" --exists "$package"
        "$PKG_CONFIG" --modversion "$package"
    done
    extension_flags=(--with-libxml --enable-dom --enable-simplexml --enable-xml --enable-xmlreader --enable-xmlwriter
      --enable-mbstring --with-curl --with-openssl --with-sqlite3 --with-zip "--with-iconv=$prefix"
      --enable-gd --with-jpeg)
fi
# Android provides libz in the NDK sysroot but does not ship zlib.pc.
# Explicitly use target headers and the target linker, never host zlib.
export ZLIB_CFLAGS="-I$tc/sysroot/usr/include"
export ZLIB_LIBS="-lz"
if [ "$profile" = extensions ]; then
    export ZLIB_CFLAGS="$("$PKG_CONFIG" --cflags zlib)"
    export ZLIB_LIBS="$("$PKG_CONFIG" --libs zlib)"
fi
printf '#include <zlib.h>\nint main(void) { return zlibVersion() == 0; }\n' > "$work/zlib-probe.c"
"$CC" $ZLIB_CFLAGS "$work/zlib-probe.c" $ZLIB_LIBS -o "$work/zlib-probe"

# Android bionic does not expose the private re-entrant resolver API.
# Follow the Android PHP build convention: do not select res_nsearch.
export ac_cv_func_res_nsearch=no ac_cv_func___res_nsearch=no
export ac_cv_func_dn_skipname=no ac_cv_func___dn_skipname=no
# PHP 8.6 Embed SAPI requires CLI enabled at configure time. The CLI
# executable is a build dependency only and is never packaged in the APK.
# Initial offline ABI probe, not a complete provider runtime.
./configure --build="$(gcc -dumpmachine)" --host="$triplet" \
  --enable-embed=shared --enable-cli --disable-cgi --disable-phpdbg \
  --disable-all --without-pear --without-pcre-jit --disable-opcache-jit --disable-huge-code-pages \
  --enable-ctype --enable-filter --enable-session --enable-tokenizer \
  --with-zlib "${extension_flags[@]}" \
  --with-config-file-path=/nonexistent --with-config-file-scan-dir=/nonexistent \
  2>&1 | tee "$work/configure.log"
# PHP 8.6's php_dns.h enables HAVE_FULL_DNS_FUNCS only when both
# HAVE_DN_EXPAND and HAVE_DN_SKIPNAME exist. Bionic has private symbols
# but no supported declaration for dn_skipname at API 26.
# Do not invent a function, link private symbols or disable TLS.
sed -i -E '/^#define (HAVE_RES_NSEARCH|HAVE_DN_SKIPNAME)[[:space:]]+1[[:space:]]*$/d' main/php_config.h
if grep -Eq '^#define (HAVE_RES_NSEARCH|HAVE_DN_SKIPNAME)[[:space:]]+1' main/php_config.h; then
    echo "Unexpected Android private resolver selection" >&2; exit 1
fi
printf '#include "main/php_config.h"\n#include "ext/standard/php_dns.h"\n#ifdef HAVE_FULL_DNS_FUNCS\n#error Unsupported advanced DNS functions selected\n#endif\nint main(void){return 0;}\n' > "$work/dns-config-probe.c"
"$CC" -I. "$work/dns-config-probe.c" -o "$work/dns-config-probe"
echo "PHP86_ANDROID_DNS_CONFIG_OK $abi (advanced DNS unavailable; normal hostname resolution retained)"
# PHP 8.6 generated registrations must use the same guards as dns.c.
python3 "$here/fix-dns-registration.py" "$PWD"
# PHP 8.6 includes OPcache by default. Android app processes do not have
# the desktop /tmp lock-file path. Disable it at embed module startup,
# not after php_embed_init(), and enable early startup logging.
python3 - <<'PY'
from pathlib import Path
p=Path("sapi/embed/php_embed.c")
s=p.read_text()
old='static const char HARDCODED_INI[] ='
if s.count(old)!=1:
    raise SystemExit("Unexpected upstream embed INI declaration")
s=s.replace(old,old+'\n\t"opcache.enable=0\\n"\n\t"opcache.enable_cli=0\\n"\n\t"log_errors=1\\n"\n\t"display_errors=0\\n"\n\t"display_startup_errors=0\\n"\n\t"enable_dl=0\\n"',1)
p.write_text(s)
PY
echo "PHP86_ANDROID_EMBED_STARTUP_CONFIG_OK $abi"
# getdtablesize is not declared by Android API 26. Use the POSIX open-file
# limit; dup() still validates the descriptor. Keep upstream non-Android code.
python3 - <<'PY'
from pathlib import Path
p=Path("ext/standard/php_fopen_wrapper.c")
s=p.read_text()
old="#ifdef HAVE_UNISTD_H\n\t\tdtablesize = getdtablesize();\n#else\n\t\tdtablesize = INT_MAX;\n#endif"
new="#if defined(__ANDROID__)\n\t\tlong open_max = sysconf(_SC_OPEN_MAX);\n\t\tdtablesize = (open_max > 0 && open_max < INT_MAX) ? (int)open_max : INT_MAX;\n#elif defined(HAVE_UNISTD_H)\n\t\tdtablesize = getdtablesize();\n#else\n\t\tdtablesize = INT_MAX;\n#endif"
if s.count(old)!=1:
    raise SystemExit("Unexpected upstream descriptor limit implementation")
p.write_text(s.replace(old,new))
PY
printf '#include <unistd.h>\n#include <limits.h>\nint main(void){long n=sysconf(_SC_OPEN_MAX);return (n>0 && n<INT_MAX)?0:1;}\n' > "$work/descriptor-probe.c"
"$CC" -Werror=implicit-function-declaration "$work/descriptor-probe.c" -o "$work/descriptor-probe"
echo "PHP86_ANDROID_DESCRIPTOR_CONFIG_OK $abi"
# PHP itself compiles with -D_GNU_SOURCE; the JNI translation unit must
# use the same feature-test macros, otherwise Bionic hides mempcpy.
# Compile the actual JNI file before the expensive full engine build.
"$CC" $CFLAGS -D_GNU_SOURCE -DZEND_SIGNALS -DZEND_ENABLE_STATIC_TSRMLS_CACHE=1 \
  -Werror=implicit-function-declaration \
  -I. -Imain -IZend -ITSRM -Isapi/embed -Iext -Iext/date/lib \
  -c "$here/php86_jni.c" -o "$work/php86_jni.o" 2>&1 | tee "$out/diagnostics/jni-compile.log"
echo "PHP86_ANDROID_JNI_COMPILE_OK $abi"
make -j"$(nproc)" 2>&1 | tee "$work/build.log"
# Ensure both the C implementation and registration table were linked consistently.
"$tc/bin/llvm-nm" --undefined-only ext/standard/basic_functions.o > "$out/diagnostics/basic-functions-undefined.txt"
if grep -E "zif_dns_get_(record|mx)$" "$out/diagnostics/basic-functions-undefined.txt"; then
    echo "Unexpected registration of unavailable advanced DNS functions" >&2; exit 1
fi
test -f libs/libphp.so
mkdir -p "$out/$abi" "$out/licenses"
cp -L libs/libphp.so "$out/$abi/libphp.so"
"$CC" -shared $LDFLAGS -Wl,--no-undefined -Wl,-soname,libglavtv_php86.so \
  "$work/php86_jni.o" -L"$out/$abi" -lphp -llog -o "$out/$abi/libglavtv_php86.so" 2>&1 | tee "$out/diagnostics/jni-link.log"
"$tc/bin/llvm-readelf" -dW "$out/$abi/libglavtv_php86.so" > "$out/diagnostics/jni-dynamic.txt"
grep -Eq 'NEEDED.*\[libphp.so\]' "$out/diagnostics/jni-dynamic.txt"
"$tc/bin/llvm-nm" -D --defined-only "$out/$abi/libglavtv_php86.so" > "$out/diagnostics/jni-exports.txt"
grep -Eq 'Java_com_glavtvnext_player_NativePhp86_probe$' "$out/diagnostics/jni-exports.txt"
echo "PHP86_ANDROID_JNI_LINK_OK $abi"
# Check the actual dynamic symbol table without a grep/SIGPIPE false pass.
"$tc/bin/llvm-readelf" --dyn-syms -W "$out/$abi/libphp.so" > "$out/diagnostics/php-dynamic-symbols.txt"
if grep -E " UND .*(__res_nsearch|__dn_skipname|dn_skipname)(@|$)" "$out/diagnostics/php-dynamic-symbols.txt" > "$work/private-resolver-symbols"; then
    cat "$work/private-resolver-symbols" >&2; exit 1
fi
for so in "$out/$abi/"*.so; do
    "$tc/bin/llvm-readelf" -lW "$so" > "$out/diagnostics/$(basename "$so").segments.txt"
    python3 "$here/check-elf-alignment.py" "$out/diagnostics/$(basename "$so").segments.txt"
    "$tc/bin/llvm-readelf" -dW "$so" > "$out/diagnostics/$(basename "$so").dynamic.txt"
    cat "$out/diagnostics/$(basename "$so").dynamic.txt"
done
cp LICENSE "$out/licenses/PHP-LICENSE.txt"
if [ "$profile" = extensions ]; then
    cp "$work/deps/package-list.txt" "$out/licenses/dependency-versions.txt"
    for license in "$prefix"/share/*/copyright; do
        [ -f "$license" ] || continue
        cp "$license" "$out/licenses/$(basename "$(dirname "$license")")-COPYRIGHT.txt"
    done
fi
printf '%s\n' "PHP $version; embed SAPI; Android API 26; ABI $abi; 16 KiB ELF alignment; profile $profile; runtime test only; advanced DNS functions unavailable" > "$out/$abi/build-info.txt"
echo "PHP86_ANDROID_BUILD_OK $abi"
