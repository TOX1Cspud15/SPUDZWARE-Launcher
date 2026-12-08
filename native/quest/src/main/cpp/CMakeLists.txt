cmake_minimum_required(VERSION 3.22.1)
project(spudzware_quest LANGUAGES CXX)
find_package(OpenXR REQUIRED CONFIG)
add_library(spudzware_quest SHARED vr_home.cpp)
target_compile_features(spudzware_quest PRIVATE cxx_std_17)
target_compile_definitions(spudzware_quest PRIVATE XR_USE_PLATFORM_ANDROID XR_USE_GRAPHICS_API_OPENGL_ES)
target_link_libraries(spudzware_quest PRIVATE OpenXR::openxr_loader android log dl EGL GLESv3)

find_package(discord_partner_sdk REQUIRED CONFIG)
add_library(spudzware_discord SHARED discord_presence.cpp)
target_link_libraries(spudzware_discord PRIVATE discord_partner_sdk::discord_partner_sdk log)

add_subdirectory(../../../../shared/src/processor/c forge_deflate)
