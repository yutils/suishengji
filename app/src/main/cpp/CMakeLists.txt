cmake_minimum_required(VERSION 3.22.1)
project(suishengji_tinyasr C)

set(TINYASR_PREBUILT ${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}/libtinyasr.a)
if(NOT EXISTS ${TINYASR_PREBUILT})
    message(FATAL_ERROR "Missing ${TINYASR_PREBUILT}. Run scripts/build-engine.sh first.")
endif()

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION ${TINYASR_PREBUILT})

add_library(suishengji_jni SHARED tinyasr_jni.c)
target_include_directories(suishengji_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(suishengji_jni PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
target_link_libraries(suishengji_jni PRIVATE tinyasr log dl m)
target_link_options(suishengji_jni PRIVATE
    -Wl,-z,max-page-size=16384
    -Wl,-z,common-page-size=16384
    -Wl,--gc-sections
    -Wl,--exclude-libs,ALL)
