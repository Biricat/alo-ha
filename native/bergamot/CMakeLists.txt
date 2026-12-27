cmake_minimum_required(VERSION 3.18)
project(marumaru_bergamot CXX C)
set(CMAKE_CXX_STANDARD 17)

# Per-ABI flags from build.sh. Marian rewrites CMAKE_CXX_FLAGS, so they go in as directory options instead.
separate_arguments(EXTRA_FLAGS)
add_compile_options(${EXTRA_FLAGS})
# Keep the inference kernels optimized, but let the linker discard individual unused functions
# and merge identical ones. Android's packed relocations work on every supported API (26+).
add_compile_options(-ffunction-sections -fdata-sections)
set(ALOHA_JNI_LINK_OPTIONS -Wl,--gc-sections -Wl,--icf=safe -Wl,--pack-dyn-relocs=android
    -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)

# fastText (facebookresearch/fastText, MIT), fetched by build.sh; prediction only.
file(GLOB FASTTEXT_SOURCES ${FASTTEXT_SRC}/src/*.cc)
list(FILTER FASTTEXT_SOURCES EXCLUDE REGEX "main\\.cc$")
add_library(fasttext STATIC ${FASTTEXT_SOURCES})
target_include_directories(fasttext PUBLIC ${FASTTEXT_SRC}/src)

add_library(marumaru_lid SHARED lid.cpp)
target_link_libraries(marumaru_lid fasttext)
target_link_options(marumaru_lid PRIVATE ${ALOHA_JNI_LINK_OPTIONS})

# Mozilla's inference engine (mozilla/translations, inference/), fetched by build.sh. Its ARM code is AArch64-only.
if(NOT ANDROID_ABI STREQUAL "armeabi-v7a")
  # Even quantized models use floating-point products. Marian enables Ruy on
  # ARM by default, but on x86_64 it otherwise runs without a BLAS backend.
  set(USE_RUY ON CACHE BOOL "Build the bundled Ruy library")
  set(USE_RUY_SGEMM ON CACHE BOOL "Use Ruy for floating-point matrix products")
  add_subdirectory(${BERGAMOT_SRC} bergamot EXCLUDE_FROM_ALL)
  add_library(marumaru_bergamot SHARED jni.cpp)
  target_link_libraries(marumaru_bergamot bergamot-translator-source log)
  target_link_options(marumaru_bergamot PRIVATE ${ALOHA_JNI_LINK_OPTIONS})
endif()
