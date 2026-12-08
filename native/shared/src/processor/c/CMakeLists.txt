cmake_minimum_required(VERSION 3.22.1)
project(spudzware_forge_deflate LANGUAGES C)

add_library(spudzware_forge_deflate SHARED
    forge_deflate.c zlib/adler32.c zlib/crc32.c zlib/deflate.c zlib/trees.c zlib/zutil.c)
target_include_directories(spudzware_forge_deflate PRIVATE zlib)
target_compile_definitions(spudzware_forge_deflate PRIVATE Z_SOLO Z_PREFIX)
set_target_properties(spudzware_forge_deflate PROPERTIES C_VISIBILITY_PRESET hidden)
if(ANDROID)
    target_link_options(spudzware_forge_deflate PRIVATE -Wl,-z,max-page-size=16384)
else()
    find_package(JNI REQUIRED)
    target_include_directories(spudzware_forge_deflate PRIVATE ${JNI_INCLUDE_DIRS})
endif()
