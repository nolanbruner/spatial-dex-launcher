cmake_minimum_required(VERSION 3.22.1)
project(viture_jni)

option(USE_MOCK_IMU "Compile without libglasses.so" OFF)
set(VITURE_SDK_DIR "" CACHE PATH "Root of VITURE Gen2 Android SDK (include/ + android/)")

add_library(viture_jni SHARED
    viture_jni_bridge.cpp
    thread_priority.cpp
)

target_compile_options(viture_jni PRIVATE -Wall -Wextra)
target_link_options(viture_jni PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(viture_jni android log)

if(USE_MOCK_IMU)
    target_sources(viture_jni PRIVATE mock_imu.cpp)
    target_compile_definitions(viture_jni PRIVATE USE_MOCK_IMU=1)
else()
    set(_viture_lib "${VITURE_SDK_DIR}/android/${ANDROID_ABI}/libglasses.so")
    set(_viture_include "${VITURE_SDK_DIR}/include")
    if(NOT EXISTS "${_viture_lib}")
        message(FATAL_ERROR
            "libglasses.so not found at ${_viture_lib}\n"
            "Set viture.sdk.dir in local.properties (expected layout: "
            "<sdk>/android/arm64-v8a/libglasses.so, not libs/arm64-v8a).")
    endif()
    add_library(glasses SHARED IMPORTED)
    set_target_properties(glasses PROPERTIES IMPORTED_LOCATION "${_viture_lib}")
    target_include_directories(viture_jni PRIVATE "${_viture_include}")
    target_link_libraries(viture_jni glasses)
endif()