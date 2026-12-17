# TV Mirror native code: UxPlay's AirPlay library (lib/ only, no GStreamer renderers), libplist, Apple's ALAC
# decoder (music-only AirPlay), and the JNI bridge.
# OpenSSL's libcrypto is prebuilt by scripts/build-openssl.sh. Sources come from scripts/fetch-sources.sh.
cmake_minimum_required(VERSION 3.22)
project(tvmirror C CXX)

set(TP ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party)
set(UX ${TP}/uxplay/lib)
set(PL ${TP}/libplist-2.8.1)
set(PREFIX ${TP}/prefix/${ANDROID_ABI})
set(ALAC ${TP}/alac/codec)

if(NOT EXISTS ${PREFIX}/lib/libcrypto.a)
  message(FATAL_ERROR "Missing ${PREFIX}/lib/libcrypto.a: run scripts/fetch-sources.sh and scripts/build-openssl.sh")
endif()

set(CMAKE_C_STANDARD 11)
add_compile_options(-O2 -Wall -Wno-unused-function -Wno-unused-variable -Wno-unused-but-set-variable)

# OpenSSL libcrypto (static, prebuilt)
add_library(crypto_static STATIC IMPORTED)
set_target_properties(crypto_static PROPERTIES
  IMPORTED_LOCATION ${PREFIX}/lib/libcrypto.a
  INTERFACE_INCLUDE_DIRECTORIES ${PREFIX}/include)

# libplist (static): its C sources only; the C++ wrapper is not needed
file(GLOB PLIST_SRC ${PL}/src/*.c ${PL}/libcnary/*.c)
add_library(plist STATIC ${PLIST_SRC})
target_include_directories(plist PUBLIC ${PL}/include PRIVATE ${PL}/src ${PL}/libcnary/include)
target_compile_definitions(plist PUBLIC LIBPLIST_STATIC
  PRIVATE HAVE_STRPTIME HAVE_TM_TM_GMTOFF HAVE_TM_TM_ZONE HAVE_MEMMEM HAVE_STRNDUP PACKAGE_VERSION="2.8.1")

# UxPlay's AirPlay library with its built-in mDNS responder (lib/mdnsd), as UxPlay builds it on Linux
file(GLOB UX_SRC ${UX}/*.c)
file(GLOB UX_PLAYFAIR ${UX}/playfair/*.c)
file(GLOB UX_FAIRPLAY2 ${UX}/fairplay_v2/*.c)
file(GLOB UX_LLHTTP ${UX}/llhttp/*.c)
file(GLOB UX_MDNSD ${UX}/mdnsd/*.c)
add_library(airplay STATIC ${UX_SRC} ${UX_PLAYFAIR} ${UX_FAIRPLAY2} ${UX_LLHTTP} ${UX_MDNSD})
target_include_directories(airplay PUBLIC ${UX} PRIVATE ${UX}/playfair ${UX}/fairplay_v2 ${UX}/llhttp ${UX}/mdnsd)
target_compile_definitions(airplay PRIVATE
  NOHOLD PLIST_210 PLIST_230 STANDALONE TARGET_POSIX _LINUX _REENTRANT
  __STDC_CONSTANT_MACROS __STDC_LIMIT_MACROS
  OPENSSL_API_COMPAT=0x10101000L)
# Android's gethostname() returns "localhost": name the mDNS host from the JNI bridge instead.
set_source_files_properties(${UX}/mdnsd/dnssd_mdnsd.c PROPERTIES COMPILE_DEFINITIONS "gethostname=tvmirror_gethostname")
target_link_libraries(airplay PUBLIC plist crypto_static)

# Apple's Apple Lossless decoder (decoder half only). Every Android ABI is little-endian; the library's own check
# only knows x86.
add_library(alac STATIC ${ALAC}/ALACDecoder.cpp ${ALAC}/ALACBitUtilities.c ${ALAC}/EndianPortable.c
  ${ALAC}/ag_dec.c ${ALAC}/dp_dec.c ${ALAC}/matrix_dec.c)
target_include_directories(alac PUBLIC ${ALAC})
target_compile_definitions(alac PRIVATE TARGET_RT_LITTLE_ENDIAN=1)
target_compile_options(alac PRIVATE -Wno-everything)
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -fno-exceptions -fno-rtti")

# The JNI bridge
add_library(tvmirror SHARED tvmirror_jni.c link_check.c alac_glue.cpp)
target_link_libraries(tvmirror airplay alac log)
