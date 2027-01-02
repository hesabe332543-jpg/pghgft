package com.sokoon.player;

/**
 * JNI bridge to the FluidSynth SoundFont renderer.
 * Load the shared FluidSynth dependency before loading the app's JNI bridge.
 * All note and render calls are made from the mixer thread.
 */
public final class FluidSynthEngine implements AutoCloseable {
    private static final boolean LIBRARY_AVAILABLE;
    private static final String LIBRARY_DIAGNOSTIC;

    static {
        boolean loaded = false;
        String stage = "libfluidsynth.so";
        String diagnostic;
        try {
            // The JNI bridge has a DT_NEEDED dependency on libfluidsynth.so.
            // Loading it explicitly first gives Android's linker a clear,
            // deterministic load order and exposes missing ABI/dependency errors.
            System.loadLibrary("fluidsynth");

            stage = "libsokoon_fluidsynth.so";
            System.loadLibrary("sokoon_fluidsynth");

            loaded = true;
            diagnostic = "تم تحميل libfluidsynth.so وجسر سكون الأصلي بنجاح.";
        } catch (LinkageError | SecurityException error) {
            String detail = error.getMessage();
            if (detail == null || detail.trim().isEmpty())
                detail = error.toString();
            diagnostic = "فشل تحميل " + stage + ": " + detail;
        }
        LIBRARY_AVAILABLE = loaded;
        LIBRARY_DIAGNOSTIC = diagnostic;
    }

    private long handle;
    private final int soundFontId;

    public static boolean isLibraryAvailable() {
        return LIBRARY_AVAILABLE;
    }

    /** Exact native-loader result for the Settings diagnostics screen. */
    public static String getLibraryDiagnostic() {
        return LIBRARY_DIAGNOSTIC;
    }

    public FluidSynthEngine(String path, int sampleRate) {
        if (!LIBRARY_AVAILABLE)
            throw new IllegalStateException(LIBRARY_DIAGNOSTIC);
        if (path == null || path.trim().isEmpty())
            throw new IllegalArgumentException("اختر ملف SoundFont أولًا.");

        try {
            handle = nativeCreate(Math.max(22050, Math.min(48000, sampleRate)));
        } catch (LinkageError error) {
            throw new IllegalStateException(
                "تم تحميل المكتبات، لكن تعذر استدعاء واجهة JNI الخاصة بإنشاء المحرك: " +
                error.getMessage(), error);
        }
        if (handle == 0L)
            throw new IllegalStateException("تعذر إنشاء محرك FluidSynth. تحقق من الذاكرة وتوافق المكتبات.");

        int loadedId;
        try {
            loadedId = nativeLoadSoundFont(handle, path);
        } catch (LinkageError error) {
            close();
            throw new IllegalStateException(
                "تعذر استدعاء واجهة JNI لتحميل ملف SF2: " + error.getMessage(), error);
        }
        if (loadedId < 0) {
            close();
            throw new IllegalArgumentException(
                "رفض FluidSynth ملف SoundFont. تأكد أن ملف SF2 سليم وغير تالف.");
        }
        soundFontId = loadedId;
    }

    public boolean noteOn(int channel, int bank, int program, int key, int velocity,
                          float volume, float pan, float reverbSend, float chorusSend) {
        return handle != 0L && nativeNoteOn(handle, soundFontId, channel,
            bank, program, key, velocity, volume, pan, reverbSend, chorusSend);
    }

    public void noteOff(int channel, int key) {
        if (handle != 0L) nativeNoteOff(handle, channel, key);
    }

    public void render(float[] stereoOutput, int frames) {
        if (handle != 0L && stereoOutput != null && frames > 0 &&
            stereoOutput.length >= frames * 2) {
            nativeRender(handle, stereoOutput, frames);
        }
    }

    public void allSoundsOff() {
        if (handle != 0L) nativeAllSoundsOff(handle);
    }

    /**
     * Returns every preset exposed by the active SF2 as rows:
     * bank<TAB>program<TAB>preset name.
     */
    public String[] getPresetCatalog() {
        if (handle == 0L) return new String[0];
        String[] presets = nativeGetPresetCatalog(handle, soundFontId);
        return presets == null ? new String[0] : presets;
    }

    @Override public void close() {
        long current = handle;
        handle = 0L;
        if (current != 0L) nativeDestroy(current);
    }

    private static native long nativeCreate(int sampleRate);
    private static native int nativeLoadSoundFont(long handle, String path);
    private static native boolean nativeNoteOn(long handle, int soundFontId,
        int channel, int bank, int program, int key, int velocity,
        float volume, float pan, float reverbSend, float chorusSend);
    private static native void nativeNoteOff(long handle, int channel, int key);
    private static native void nativeRender(long handle, float[] output, int frames);
    private static native void nativeAllSoundsOff(long handle);
    private static native String[] nativeGetPresetCatalog(long handle, int soundFontId);
    private static native void nativeDestroy(long handle);
}
