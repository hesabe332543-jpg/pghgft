cmake_minimum_required(VERSION 3.22.1)
project(sokoon_fluidsynth LANGUAGES CXX)

find_package(fluidsynth-android REQUIRED CONFIG)

add_library(sokoon_fluidsynth SHARED fluidsynth_jni.cpp)
target_compile_features(sokoon_fluidsynth PRIVATE cxx_std_17)

if(TARGET fluidsynth-android::fluidsynth)
    set(SOKOON_FLUIDSYNTH_TARGET fluidsynth-android::fluidsynth)
elseif(TARGET fluidsynth-android::libfluidsynth)
    set(SOKOON_FLUIDSYNTH_TARGET fluidsynth-android::libfluidsynth)
else()
    message(FATAL_ERROR "FluidSynth Prefab target was not exported by the Android AAR.")
endif()

find_library(ANDROID_LOG_LIBRARY log)
target_link_libraries(sokoon_fluidsynth PRIVATE
    ${SOKOON_FLUIDSYNTH_TARGET}
    ${ANDROID_LOG_LIBRARY}
)
