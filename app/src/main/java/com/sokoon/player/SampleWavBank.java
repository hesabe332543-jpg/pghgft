package com.sokoon.player;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small user-imported PCM WAV sample bank.
 * Supports uncompressed 16-bit mono or stereo files, resampled to the engine rate.
 */
final class SampleWavBank {
    private static final int MAX_FILE_BYTES = 3 * 1024 * 1024;
    private static final int MAX_SAMPLE_SECONDS = 5;
    private static final ConcurrentHashMap<String, float[]> CACHE = new ConcurrentHashMap<>();
    private static volatile Context appContext;

    private SampleWavBank() {}

    static void initialize(Context context) {
        if (context != null) appContext = context.getApplicationContext();
    }

    static void clearCache() { CACHE.clear(); }

    static List<String> listSamples(Context context) {
        File folder = sampleFolder(context);
        File[] files = folder.listFiles((dir, name) -> name.toLowerCase(java.util.Locale.ROOT).endsWith(".wav"));
        List<String> names = new ArrayList<>();
        if (files != null) {
            for (File file : files) {
                String name = file.getName();
                names.add(name.substring(0, name.length() - 4));
            }
        }
        java.util.Collections.sort(names);
        return names;
    }

    static void preload(List<ScoreParser.Event> events, int sampleRate) {
        for (ScoreParser.Event event : events) {
            if (event.sampleKey != null && !event.sampleKey.isEmpty())
                get(event.sampleKey, sampleRate);
        }
    }

    static float[] get(String sampleKey, int targetRate) {
        Context context = appContext;
        if (context == null) throw new IllegalStateException("لم تتم تهيئة مكتبة العينات.");
        String key = normalizeKey(sampleKey);
        if (key.isEmpty()) throw new IllegalArgumentException("اسم العينة الصوتية غير صالح.");
        String cacheKey = key + ":" + targetRate;
        float[] cached = CACHE.get(cacheKey);
        if (cached != null) return cached;
        float[] decoded = decode(context, key, targetRate);
        float[] previous = CACHE.putIfAbsent(cacheKey, decoded);
        return previous == null ? decoded : previous;
    }

    private static float[] decode(Context context, String key, int targetRate) {
        File file = new File(sampleFolder(context), key + ".wav");
        if (!file.isFile()) throw new IllegalArgumentException("ملف العينة غير موجود: " + key + ".wav");
        long size = file.length();
        if (size < 44 || size > MAX_FILE_BYTES)
            throw new IllegalArgumentException("حجم العينة غير مدعوم. الحد الأعلى 3 MiB.");

        byte[] bytes = new byte[(int)size];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < bytes.length) {
                int count = input.read(bytes, offset, bytes.length - offset);
                if (count < 0) break;
                offset += count;
            }
            if (offset != bytes.length) throw new IllegalArgumentException("ملف العينة غير مكتمل.");
        } catch (Exception e) {
            throw new IllegalArgumentException("تعذر قراءة العينة: " + e.getMessage(), e);
        }

        if (!ascii(bytes, 0, "RIFF") || !ascii(bytes, 8, "WAVE"))
            throw new IllegalArgumentException("العينة ليست ملف WAV صالحًا.");

        int format = 0, channels = 0, sampleRate = 0, bits = 0, blockAlign = 0;
        int dataOffset = -1, dataLength = 0;
        int cursor = 12;
        while (cursor + 8 <= bytes.length) {
            String chunk = new String(bytes, cursor, 4, StandardCharsets.US_ASCII);
            long chunkLengthLong = uint32(bytes, cursor + 4);
            if (chunkLengthLong > Integer.MAX_VALUE) break;
            int chunkLength = (int)chunkLengthLong;
            int start = cursor + 8;
            // Subtraction-based bounds checks avoid integer overflow on malformed chunks.
            if (start > bytes.length || chunkLength > bytes.length - start) break;
            if ("fmt ".equals(chunk) && chunkLength >= 16) {
                format = uint16(bytes, start);
                channels = uint16(bytes, start + 2);
                sampleRate = (int)uint32(bytes, start + 4);
                blockAlign = uint16(bytes, start + 12);
                bits = uint16(bytes, start + 14);
            } else if ("data".equals(chunk)) {
                dataOffset = start;
                dataLength = chunkLength;
            }
            cursor = start + chunkLength + (chunkLength & 1);
        }

        if (format != 1 || (channels != 1 && channels != 2) || bits != 16 ||
            sampleRate < 8000 || sampleRate > 96000 || dataOffset < 0 ||
            blockAlign != channels * 2)
            throw new IllegalArgumentException("يدعم سكون عينات WAV غير مضغوطة PCM 16-bit mono/stereo فقط.");

        int bytesPerFrame = channels * 2;
        if (dataLength <= 0 || dataLength % bytesPerFrame != 0)
            throw new IllegalArgumentException("بيانات WAV غير مكتملة أو غير محاذية لإطارات الصوت.");
        int sourceFrames = dataLength / bytesPerFrame;
        if (sourceFrames < 1 || sourceFrames > sampleRate * MAX_SAMPLE_SECONDS)
            throw new IllegalArgumentException("مدة العينة يجب ألا تتجاوز 5 ثوانٍ.");

        float[] mono = new float[sourceFrames];
        for (int frame = 0; frame < sourceFrames; frame++) {
            int pos = dataOffset + frame * bytesPerFrame;
            int left = (short)uint16(bytes, pos);
            int value = left;
            if (channels == 2) {
                int right = (short)uint16(bytes, pos + 2);
                value = (left + right) / 2;
            }
            mono[frame] = value / 32768f;
        }

        int targetFrames = Math.max(1, (int)Math.round(sourceFrames * (targetRate / (double)sampleRate)));
        if (targetFrames > targetRate * MAX_SAMPLE_SECONDS)
            throw new IllegalArgumentException("العينة الناتجة طويلة جدًا.");
        float[] output = new float[targetFrames];
        double ratio = sampleRate / (double)targetRate;
        for (int i = 0; i < targetFrames; i++) {
            double sourcePosition = i * ratio;
            int first = Math.min(sourceFrames - 1, (int)sourcePosition);
            int second = Math.min(sourceFrames - 1, first + 1);
            double fraction = sourcePosition - first;
            output[i] = (float)(mono[first] + (mono[second] - mono[first]) * fraction);
        }
        Arrays.fill(mono, 0f);
        return output;
    }

    static File sampleFolder(Context context) {
        File folder = new File(context.getApplicationContext().getFilesDir(), "samples");
        if (!folder.exists()) folder.mkdirs();
        return folder;
    }

    static String normalizeKey(String key) {
        if (key == null) return "";
        String value = key.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.endsWith(".wav")) value = value.substring(0, value.length() - 4);
        return value.matches("[a-z0-9_-]{1,48}") ? value : "";
    }

    private static boolean ascii(byte[] bytes, int offset, String value) {
        if (offset + value.length() > bytes.length) return false;
        for (int i = 0; i < value.length(); i++)
            if (bytes[offset + i] != (byte)value.charAt(i)) return false;
        return true;
    }

    private static int uint16(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8);
    }

    private static long uint32(byte[] bytes, int offset) {
        return (bytes[offset] & 255L) | ((bytes[offset + 1] & 255L) << 8) |
            ((bytes[offset + 2] & 255L) << 16) | ((bytes[offset + 3] & 255L) << 24);
    }
}
