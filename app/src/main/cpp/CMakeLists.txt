cmake_minimum_required(VERSION 3.22.1)
project(aptaudio C)
include(FetchContent)

# LAME 3.100 (codificador MP3, licencia LGPL)
FetchContent_Declare(lame
    URL https://downloads.sourceforge.net/project/lame/lame/3.100/lame-3.100.tar.gz
    URL_HASH SHA256=ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e)
FetchContent_MakeAvailable(lame)

# DeepFilterNet3: GitHub Actions compila libdf.so antes de este paso
add_library(df SHARED IMPORTED)
set_target_properties(df PROPERTIES
    IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libdf.so
    IMPORTED_NO_SONAME TRUE)

file(GLOB LAME_SRC ${lame_SOURCE_DIR}/libmp3lame/*.c)
# LAME se enlaza como biblioteca compartida aparte (LGPL)
add_library(mp3lame SHARED ${LAME_SRC})
target_include_directories(mp3lame PUBLIC ${lame_SOURCE_DIR}/include
    PRIVATE ${lame_SOURCE_DIR}/libmp3lame)
target_compile_definitions(mp3lame PRIVATE STDC_HEADERS HAVE_STDINT_H HAVE_LIMITS_H ieee754_float32_t=float)
target_compile_options(mp3lame PRIVATE -O3 -w)
target_link_libraries(mp3lame m)

add_library(aptaudio SHARED dsp.c jni.c)
target_compile_options(aptaudio PRIVATE -O3)
target_link_libraries(aptaudio df mp3lame m)

target_link_options(mp3lame PRIVATE "-Wl,-z,max-page-size=16384")
target_link_options(aptaudio PRIVATE "-Wl,-z,max-page-size=16384")
