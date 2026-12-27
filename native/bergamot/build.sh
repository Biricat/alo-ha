#!/usr/bin/env bash
# Builds libmarumaru_bergamot.so (Mozilla's Bergamot translator + jni.cpp; 64-bit only) and libmarumaru_lid.so
# (fastText language ID + lid.cpp) into app/src/main/jniLibs.
# Usage: native/bergamot/build.sh [abi...]   (default: arm64-v8a armeabi-v7a x86_64)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$HERE/../.."
COMMIT=8eada038fd45bbf6fa58a412b22f80c79887fabc # mozilla/translations
FASTTEXT_COMMIT=1142dc4c4ecbc19cc16eee5cdd28472e689267e6 # facebookresearch/fastText
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
NDK="${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}"
CMAKE_BIN="$(ls -d "$SDK"/cmake/*/bin | sort -V | tail -1)"
WORK="${BERGAMOT_WORK:-$HERE/.build}"

if [ ! -d "$WORK/src/inference" ]; then
  rm -rf "$WORK/src"
  git clone -q --filter=blob:none --sparse https://github.com/mozilla/translations.git "$WORK/src"
  git -C "$WORK/src" checkout -q "$COMMIT"
  git -C "$WORK/src" sparse-checkout set inference
  git -C "$WORK/src" submodule update --init --depth 1 \
    inference/3rd_party/ssplit-cpp \
    inference/marian-fork/src/3rd_party/sentencepiece \
    inference/marian-fork/src/3rd_party/intgemm \
    inference/marian-fork/src/3rd_party/ruy \
    inference/marian-fork/src/3rd_party/simd_utils
  (cd "$WORK/src/inference" && patch -p1 < "$HERE/android.patch")
fi

# Also populate existing sparse checkouts created before x86_64 used Ruy.
ruy="$WORK/src/inference/marian-fork/src/3rd_party/ruy"
if [ ! -f "$ruy/third_party/cpuinfo/CMakeLists.txt" ]; then
  git -C "$ruy" submodule update --init --depth 1 third_party/cpuinfo
fi

if [ ! -d "$WORK/fasttext/src" ]; then
  rm -rf "$WORK/fasttext"
  git clone -q https://github.com/facebookresearch/fastText.git "$WORK/fasttext"
  git -C "$WORK/fasttext" checkout -q "$FASTTEXT_COMMIT"
fi

ABIS=("$@")
[ ${#ABIS[@]} -eq 0 ] && ABIS=(arm64-v8a armeabi-v7a x86_64)
for abi in "${ABIS[@]}"; do
  case $abi in
    arm64-v8a) arch=armv8-a; flags="-DARM -DFMA -DSSE -include fenv.h" ;;
    armeabi-v7a) arch=armv7-a; flags="" ;; # fastText only
    # Bionic doesn't pull in the SSE intrinsics header the way glibc does; intgemm picks AVX2 etc. at run time.
    x86_64) arch=x86-64-v2; flags="-include immintrin.h" ;;
  esac
  out="$WORK/$abi"
  "$CMAKE_BIN/cmake" -S "$HERE" -B "$out" -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE_BIN/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=26 \
    -DCMAKE_BUILD_TYPE=Release -DBUILD_ARCH="$arch" -DEXTRA_FLAGS="$flags" \
    -DBERGAMOT_SRC="$WORK/src/inference" -DFASTTEXT_SRC="$WORK/fasttext" -DCOMPILE_TESTS=OFF -DSSPLIT_USE_INTERNAL_PCRE2=ON -DUSE_STATIC_LIBS=ON >/dev/null
  libs=(marumaru_lid); [ "$abi" != armeabi-v7a ] && libs+=(marumaru_bergamot)
  "$CMAKE_BIN/ninja" -C "$out" "${libs[@]}"
  mkdir -p "$ROOT/app/src/main/jniLibs/$abi"
  for lib in "${libs[@]}"; do
    "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip -o "$ROOT/app/src/main/jniLibs/$abi/lib$lib.so" "$out/lib$lib.so"
  done
done
