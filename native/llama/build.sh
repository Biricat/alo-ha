#!/usr/bin/env bash
# Builds libmarumaru_llama (llama.cpp + jni.cpp) from source:
#   Android ABIs into app/src/main/jniLibs, and "desktop" for this computer into core/src/desktopMain/resources/natives.
#   "ios": llama.xcframework (iPhone and simulator, Metal) into iosApp/Frameworks, built by llama.cpp's own script.
# Usage: native/llama/build.sh [abi... | desktop | ios]   (default: arm64-v8a armeabi-v7a x86_64 desktop)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$HERE/../.."
TAG=v0.9.0
COMMIT=cd959bae99ff4bed22bef2604f45241c09bbb8c8 # ggml-org/llama.cpp $TAG
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" 2>/dev/null)}}"
NDK="${ANDROID_NDK:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}"
CMAKE_BIN="$(ls -d "$SDK"/cmake/*/bin | sort -V | tail -1)"
WORK="${LLAMA_WORK:-$HERE/.build}"
# The desktop library needs a full JDK's jni.h (Android Studio's runtime has none): JNI_JDK, else the system's.
JNI_JDK="${JNI_JDK:-$( /usr/libexec/java_home 2>/dev/null || echo "${JAVA_HOME:-}")}"

if [ "$(git -C "$WORK/src" rev-parse HEAD 2>/dev/null)" != "$COMMIT" ]; then
  rm -rf "$WORK/src"
  git clone -q --depth 1 --branch "$TAG" https://github.com/ggml-org/llama.cpp.git "$WORK/src"
  [ "$(git -C "$WORK/src" rev-parse HEAD)" = "$COMMIT" ] || { echo "llama.cpp $TAG isn't $COMMIT" >&2; exit 1; }
fi

TARGETS=("$@")
[ ${#TARGETS[@]} -eq 0 ] && TARGETS=(arm64-v8a armeabi-v7a x86_64 desktop)
for t in "${TARGETS[@]}"; do
  out="$WORK/$t"
  if [ "$t" = ios ]; then
    (cd "$WORK/src" && ./build-xcframework.sh ios-sim ios-device >/dev/null)
    mkdir -p "$ROOT/iosApp/Frameworks"
    rm -rf "$ROOT/iosApp/Frameworks/llama.xcframework"
    cp -R "$WORK/src/build-apple/llama.xcframework" "$ROOT/iosApp/Frameworks/"
  elif [ "$t" = desktop ]; then
    JAVA_HOME="$JNI_JDK" "$CMAKE_BIN/cmake" -S "$HERE" -B "$out" -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE_BIN/ninja" -DCMAKE_BUILD_TYPE=Release \
      -DLLAMA_SRC="$WORK/src" -DGGML_METAL=OFF -DGGML_BLAS=OFF >/dev/null
    "$CMAKE_BIN/ninja" -C "$out" marumaru_llama >/dev/null
    os=$(uname -s | tr '[:upper:]' '[:lower:]'); arch=$(uname -m)
    dest="$ROOT/core/src/desktopMain/resources/natives/$os-$arch"
    mkdir -p "$dest"
    cp "$out"/libmarumaru_llama.* "$dest/"
  else
    "$CMAKE_BIN/cmake" -S "$HERE" -B "$out" -G Ninja -DCMAKE_MAKE_PROGRAM="$CMAKE_BIN/ninja" \
      -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$t" -DANDROID_PLATFORM=26 \
      -DCMAKE_BUILD_TYPE=Release -DLLAMA_SRC="$WORK/src" -DGGML_LLAMAFILE=OFF >/dev/null
    "$CMAKE_BIN/ninja" -C "$out" marumaru_llama >/dev/null
    "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip "$out/libmarumaru_llama.so"
    cp "$out/libmarumaru_llama.so" "$ROOT/app/src/main/jniLibs/$t/"
  fi
  echo "built $t"
done
