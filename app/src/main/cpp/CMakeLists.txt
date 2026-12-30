cmake_minimum_required(VERSION 3.22.1)
project(dhakaflix_jni C)

set(BLOOD_LIB_PATH "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libdhakaflix_blood.so")

add_library(dhakaflix_blood SHARED IMPORTED)
set_target_properties(dhakaflix_blood PROPERTIES
    IMPORTED_LOCATION "${BLOOD_LIB_PATH}"
    IMPORTED_NO_SONAME TRUE
)

add_library(dhakaflix_jni SHARED dhakaflix_jni.c)
target_include_directories(dhakaflix_jni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")
target_link_libraries(dhakaflix_jni PRIVATE dhakaflix_blood)
