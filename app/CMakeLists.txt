cmake_minimum_required(VERSION 3.10.2)
project("tun2socks")

# Add tun2socks library
add_library(tun2socks STATIC IMPORTED)
set_target_properties(tun2socks PROPERTIES IMPORTED_LOCATION
        ${CMAKE_SOURCE_DIR}/src/main/jniLibs/${ANDROID_ABI}/libtun2socks.a)

# Add your native library
add_library(
        tun2socks-jni
        SHARED
        src/main/cpp/tun2socks_jni.cpp)

# Include directories
include_directories(
        src/main/cpp/include
        ${CMAKE_SOURCE_DIR}/src/main/jniLibs/include)

find_library(
        log-lib
        log)

target_link_libraries(
        tun2socks-jni
        tun2socks
        android
        ${log-lib})