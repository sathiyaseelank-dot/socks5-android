cmake_minimum_required(VERSION 3.22.1)

project(tun2socks_jni)

# Option to enable real tun2socks integration
option(HAVE_TUN2SOCKS "Build with real tun2socks library" OFF)

add_library(
    tun2socks_jni
    SHARED
    tun2socks_jni.cpp
)

# When integrating real tun2socks, add its include dirs and library targets
if(HAVE_TUN2SOCKS)
    # Example (adjust to your source layout):
    # add_subdirectory(third_party/tun2socks)
    # target_link_libraries(tun2socks_jni PRIVATE tun2socks)
    target_compile_definitions(tun2socks_jni PRIVATE HAVE_TUN2SOCKS=1)
else()
    target_compile_definitions(tun2socks_jni PRIVATE HAVE_TUN2SOCKS=0)
endif()

find_library(log-lib log)
find_library(android-lib android)

# Link Android system libs
 target_link_libraries(
    tun2socks_jni
    ${log-lib}
    ${android-lib}
)
