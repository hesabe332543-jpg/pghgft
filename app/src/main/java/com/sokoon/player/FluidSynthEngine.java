package com.sokoon.player;

import java.util.ArrayList;
/**
 * Small JNI bridge to the FluidSynth SoundFont renderer.
 * All note and render calls are made from the mixer thread.
 */
public final class FluidSynthEngine implements AutoCloseable {
    private static final boolean LIBRARY_AVAILABLE;
    static {
        boolean loaded;
        try {
            System.loadLibrary("sokoon_fluidsynth");
            loaded = true;
        } catch (LinkageError error) {
            loaded = false;
        }
        LIBRARY_AVAILABLE = loaded;
    }

    private long handle;
    private final int soundFontId;

    public static final class Preset {
        public final int bank;
        public final int program;
        public final String name;

        Preset(int bank, int program, String name) {
            this.bank = bank;
            this.program = program;
            this.name = name == null ? "" : name;
        }

        @Override public String toString() {
            return "Bank " + bank + " · Program " + program + " · " + name;
        }
    }

    public static boolean isLibraryAvailable() { return LIBRARY_AVAILABLE; }

    public FluidSynthEngine(String path, int sampleRate) {
        if (!LIBRARY_AVAILABLE)
            throw new IllegalStateException("مكتبة FluidSynth الأصلية غير مهيأة في هذا البناء.");
        if (path == null || path.trim().isEmpty())
            throw new IllegalArgumentException("اختر ملف SoundFont أولًا.");
        handle = nativeCreate(Math.max(22050, Math.min(48000, sampleRate)));
        if (handle == 0L)
            throw new IllegalStateException("تعذر إنشاء محرك FluidSynth.");
        int loadedId = nativeLoadSoundFont(handle, path);
        if (loadedId < 0) {
            close();
            throw new IllegalArgumentException(
                "تعذر تحميل SoundFont. تأكد أن ملف SF2 سليم وغير تالف.");
        }
        soundFontId = loadedId;
    }

    public boolean noteOn(int channel, int bank, int program, int key, int velocity,
                          float volume, float pan, float reverbSend, float chorusSend) {
        return handle != 0L && nativeNoteOn(handle, soundFontId, channel,
            bank, program, key, velocity, volume, pan, reverbSend, chorusSend);
    }

    /** Returns every preset declared by the loaded SF2, including non-GM banks. */
    public Preset[] getPresets() {
        if (handle == 0L) return new Preset[0];
        String[] rows = nativeListPresets(handle);
        if (rows == null || rows.length == 0) return new Preset[0];
        ArrayList<Preset> presets = new ArrayList<>(rows.length);
        for (String row : rows) {
            if (row == null) continue;
            String[] fields = row.split("\\t", 3);
            if (fields.length != 3) continue;
            try {
                int bank = Integer.parseInt(fields[0]);
                int program = Integer.parseInt(fields[1]);
                presets.add(new Preset(bank, program, fields[2]));
            } catch (NumberFormatException ignored) {
                // Skip malformed native rows without breaking the browser.
            }
        }
        return presets.toArray(new Preset[0]);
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
    private static native String[] nativeListPresets(long handle);
    private static native void nativeNoteOff(long handle, int channel, int key);
    private static native void nativeRender(long handle, float[] output, int frames);
    private static native void nativeAllSoundsOff(long handle);
    private static native void nativeDestroy(long handle);
}
