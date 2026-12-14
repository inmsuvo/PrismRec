cmake_minimum_required(VERSION 3.22.1)
project("prismrec_engine")

add_library(prismrec_engine SHARED
    cursor_physics.cpp
    zoom_camera.cpp
    gl_compositor.cpp
    jni_bridge.cpp
)

find_library(log-lib log)
find_library(android-lib android)
find_library(egl-lib EGL)
find_library(gles3-lib GLESv3)

target_link_libraries(prismrec_engine
    ${log-lib}
    ${android-lib}
    ${egl-lib}
    ${gles3-lib}
    m
)
