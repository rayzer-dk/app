#!/usr/bin/env bash
# Build the pinned target-only dependency tree, never use host libraries.
set -euo pipefail
abi="$1"; work="$(realpath -m "$2")"
case "$abi" in
 arm64-v8a) arch=arm64; triplet=aarch64-linux-android ;;
 x86_64) arch=x64; triplet=x86_64-linux-android ;;
 *) exit 2 ;;
esac
test -n "$ANDROID_NDK_HOME"
mkdir -p "$work/triplets"
pin=d07e37a8b507a250a09696253b41e1a82df0240e
git init -q "$work/vcpkg"
git -C "$work/vcpkg" remote add origin https://github.com/microsoft/vcpkg.git
git -C "$work/vcpkg" fetch -q --depth=1 origin "$pin"
git -C "$work/vcpkg" checkout -q --detach FETCH_HEAD
test "$(git -C "$work/vcpkg" rev-parse HEAD)" = "$pin"
cp "$work/vcpkg/triplets/$arch-android.cmake" "$work/triplets/$arch-glavtv-android.cmake"
# Preserve the stock Android cross-compiler configuration, use the app's API 26.
sed -i 's/VCPKG_CMAKE_SYSTEM_VERSION 28/VCPKG_CMAKE_SYSTEM_VERSION 26/' "$work/triplets/$arch-glavtv-android.cmake"
grep -q 'VCPKG_CMAKE_SYSTEM_VERSION 26' "$work/triplets/$arch-glavtv-android.cmake"
grep -q 'VCPKG_LIBRARY_LINKAGE static' "$work/triplets/$arch-glavtv-android.cmake"
export VCPKG_DISABLE_METRICS=1
export VCPKG_MAX_CONCURRENCY="$(nproc)"
"$work/vcpkg/bootstrap-vcpkg.sh" -disableMetrics
cd "$work/vcpkg"
./vcpkg install --classic --triplet "$arch-glavtv-android" \
  --overlay-triplets="$work/triplets" \
  "curl[core,openssl]" openssl libxml2 libzip sqlite3 libiconv libpng libjpeg-turbo oniguruma \
  2>&1 | tee "$work/vcpkg-install.log"
prefix="$work/vcpkg/installed/$arch-glavtv-android"
test -d "$prefix/lib/pkgconfig"
printf '%s\n' "$prefix" > "$work/prefix.txt"
./vcpkg list --triplet "$arch-glavtv-android" > "$work/package-list.txt"
echo "PHP86_ANDROID_DEPENDENCIES_OK $abi"
