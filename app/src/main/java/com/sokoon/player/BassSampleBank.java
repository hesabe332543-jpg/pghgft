package com.sokoon.player;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny procedural PCM transient layer for the bass voice.
 * It supplements the continuously synthesized bass fundamental without
 * shipping a large sample library or allocating in the audio render loop.
 */
final class BassSampleBank {
    private static final ConcurrentHashMap<String, float[]> CACHE = new ConcurrentHashMap<>();
    private BassSampleBank() {}

    static void preload(int sampleRate, boolean required) {
        if (!required) return;
        for (int variant = 0; variant < 3; variant++) get(sampleRate, variant);
    }

    static float[] get(int sampleRate, int variant) {
        int v = ((variant % 3) + 3) % 3;
        String key = sampleRate + ":" + v;
        float[] cached = CACHE.get(key);
        if (cached != null) return cached;
        float[] created = generate(sampleRate, v);
        float[] previous = CACHE.putIfAbsent(key, created);
        return previous == null ? created : previous;
    }

    private static float[] generate(int sampleRate, int variant) {
        int frames = Math.max(1, (int)(0.105 * sampleRate));
        float[] pcm = new float[frames];
        double phase = 0.0;
        double base = 62.0 + variant * 6.0;
        for (int i = 0; i < frames; i++) {
            double t = i / (double)sampleRate;
            double pitch = base + (variant == 1 ? 88.0 : 72.0) * Math.exp(-t * 32.0);
            phase += 2.0 * Math.PI * pitch / sampleRate;
            if (phase >= 2.0 * Math.PI) phase -= 2.0 * Math.PI;
            double body = Math.sin(phase) * 0.72 + Math.sin(phase * 2.0) * 0.18;
            double click = Math.exp(-t * 72.0) * Math.sin(phase * 5.1) * 0.10;
            double envelope = Math.exp(-t * (variant == 2 ? 17.0 : 21.0));
            pcm[i] = (float)((body + click) * envelope * 0.42);
        }
        return pcm;
    }
}
