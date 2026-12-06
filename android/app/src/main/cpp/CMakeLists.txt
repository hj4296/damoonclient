cmake_minimum_required(VERSION 3.22.1)
project(damoon C)

# libdamoon.so: 게임 실행 엔진 + GLFW 구현 (LWJGL 이 -Dorg.lwjgl.glfw.libname 으로 이 파일을 불러 씀)
add_library(damoon SHARED
    bridge.c
    glfw.c
    jvm.c
    log.c
)

target_compile_options(damoon PRIVATE -Wall -Wextra -Wno-unused-parameter -fvisibility=hidden -O2)
target_link_libraries(damoon android log EGL dl m)
# 16KB 페이지 기기 대응
target_link_options(damoon PRIVATE "-Wl,-z,max-page-size=16384")
