# Third-party notices

## FluidSynth

This application can dynamically link the FluidSynth Android library:

- Maven coordinate: `net.volcanomobile.fluidsynth-android:fluidsynth-android:2.4.6`
- Upstream project: https://github.com/FluidSynth/fluidsynth
- Android package project: https://github.com/VolcanoMobile/fluidsynth-android
- License: GNU Lesser General Public License, version 2.1 (LGPL-2.1)
- License text: `licenses/FluidSynth-LGPL-2.1.txt`

The app's JNI adapter is in `app/src/main/cpp/fluidsynth_jni.cpp`. FluidSynth itself is consumed as a shared native library from the Android AAR; it is not statically copied into the app's JNI adapter.

SoundFont banks are user-selected data files and are not redistributed by this repository. Each SoundFont has its own terms; users must check those terms independently.
