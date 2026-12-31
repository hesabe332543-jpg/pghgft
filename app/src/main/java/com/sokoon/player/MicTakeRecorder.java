package com.sokoon.player;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/**
 * User-started mono PCM vocal take recorder.
 * The microphone is active only between start() and stop().
 */
public final class MicTakeRecorder {
    public interface Listener {
        void onSaved(String message);
        void onError(String message);
    }

    private static final int SAMPLE_RATE = 22050;
    private static final int CHANNELS = 1;
    private static final int BITS = 16;

    private volatile boolean active = false;
    private volatile boolean recording = false;
    private volatile AudioRecord recorder;
    private volatile Thread worker;

    public synchronized boolean isRecording() { return active; }

    public synchronized void start(Context context, String requestedName, Listener listener) throws Exception {
        if (active) throw new IllegalStateException("يوجد تسجيل صوتي يعمل بالفعل.");
        if (Build.VERSION.SDK_INT >= 23 &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("يلزم السماح باستخدام الميكروفون أولًا.");

        int minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuffer <= 0) throw new IllegalStateException("تعذر تهيئة تسجيل الصوت على هذا الهاتف.");

        int bufferBytes = Math.max(minBuffer * 2, 4096);
        recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes);
        if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
            recorder.release();
            recorder = null;
            throw new IllegalStateException("تعذر تهيئة الميكروفون.");
        }

        final Context app = context.getApplicationContext();
        final String name = safeName(requestedName);
        final File temp;
        try {
            temp = File.createTempFile("sokoon_take_", ".wav", app.getCacheDir());
        } catch (Exception e) {
            AudioRecord failed = recorder;
            recorder = null;
            if (failed != null) {
                try { failed.release(); } catch (Exception ignored) {}
            }
            throw e;
        }
        final int shortCount = Math.max(1024, bufferBytes / 2);
        final short[] samples = new short[shortCount];
        final byte[] pcm = new byte[shortCount * 2];

        active = true;
        recording = true;
        worker = new Thread(() -> {
            String result = null;
            String error = null;
            long dataBytes = 0;
            try (FileOutputStream raw = new FileOutputStream(temp);
                 BufferedOutputStream output = new BufferedOutputStream(raw, 32768)) {
                output.write(new byte[44]);
                recorder.startRecording();
                while (recording) {
                    int count = recorder.read(samples, 0, samples.length, AudioRecord.READ_BLOCKING);
                    if (count > 0) {
                        int byteCount = count * 2;
                        for (int i = 0; i < count; i++) {
                            int value = samples[i];
                            pcm[i * 2] = (byte)(value & 0xff);
                            pcm[i * 2 + 1] = (byte)((value >>> 8) & 0xff);
                        }
                        output.write(pcm, 0, byteCount);
                        dataBytes += byteCount;
                    } else if (count < 0 && recording) {
                        throw new IllegalStateException("انقطع تدفق الميكروفون: " + count);
                    }
                }
                output.flush();
            } catch (Exception e) {
                error = e.getMessage() == null ? "تعذر تسجيل الصوت." : e.getMessage();
            } finally {
                recording = false;
                AudioRecord current = recorder;
                recorder = null;
                if (current != null) {
                    try { if (current.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) current.stop(); }
                    catch (Exception ignored) {}
                    try { current.release(); } catch (Exception ignored) {}
                }
            }

            if (error == null) {
                try {
                    if (dataBytes <= 0) throw new IllegalStateException("لم يتم تسجيل صوت.");
                    writeWaveHeader(temp, dataBytes);
                    result = publish(app, temp, name);
                } catch (Exception e) {
                    error = e.getMessage() == null ? "تعذر حفظ التسجيل." : e.getMessage();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            synchronized (MicTakeRecorder.this) {
                active = false;
                worker = null;
            }
            if (listener != null) {
                final String saved = result;
                final String failed = error;
                if (failed != null) listener.onError("تعذر حفظ التسجيل: " + failed);
                else listener.onSaved(saved);
            }
        }, "Sokoon-Mic-Take");
        try {
            worker.start();
        } catch (RuntimeException e) {
            recording = false;
            active = false;
            worker = null;
            AudioRecord failed = recorder;
            recorder = null;
            if (failed != null) {
                try { failed.release(); } catch (Exception ignored) {}
            }
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw e;
        }
    }

    public synchronized void stop() {
        if (!active) return;
        recording = false;
        AudioRecord current = recorder;
        if (current != null) {
            try { current.stop(); } catch (Exception ignored) {}
        }
    }

    private static void writeWaveHeader(File file, long dataBytes) throws Exception {
        if (dataBytes > 0xffffffffL - 36L)
            throw new IllegalArgumentException("التسجيل طويل جدًا لملف WAV واحد.");
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            raf.seek(0);
            raf.writeBytes("RIFF");
            writeIntLE(raf, (int)(36L + dataBytes));
            raf.writeBytes("WAVE");
            raf.writeBytes("fmt ");
            writeIntLE(raf, 16);
            writeShortLE(raf, 1);
            writeShortLE(raf, CHANNELS);
            writeIntLE(raf, SAMPLE_RATE);
            writeIntLE(raf, SAMPLE_RATE * CHANNELS * BITS / 8);
            writeShortLE(raf, CHANNELS * BITS / 8);
            writeShortLE(raf, BITS);
            raf.writeBytes("data");
            writeIntLE(raf, (int)dataBytes);
        }
    }

    private static String publish(Context context, File temp, String name) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name + ".wav");
            values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_MUSIC + "/Sokoon/Takes");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            values.put(MediaStore.Audio.Media.TITLE, name);
            values.put(MediaStore.Audio.Media.ARTIST, "Sokoon");
            values.put(MediaStore.Audio.Media.ALBUM, "Sokoon Vocal Takes");
            Uri uri = context.getContentResolver().insert(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("تعذر إنشاء ملف التسجيل في مكتبة الموسيقى.");
            try {
                OutputStream stream = context.getContentResolver().openOutputStream(uri, "w");
                if (stream == null) throw new IllegalStateException("تعذر فتح ملف التسجيل.");
                try (OutputStream output = new BufferedOutputStream(stream, 32768);
                     FileInputStream input = new FileInputStream(temp)) {
                    copy(input, output);
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(uri, done, null, null);
                return "تم حفظ التسجيل في Music/Sokoon/Takes/" + name + ".wav";
            } catch (Exception e) {
                try { context.getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
                throw e;
            }
        }

        if (Build.VERSION.SDK_INT >= 23 &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("يلزم إذن التخزين لحفظ التسجيل على Android 9 والأقدم.");

        File folder = new File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_MUSIC), "Sokoon/Takes");
        if (!folder.exists() && !folder.mkdirs())
            throw new IllegalStateException("تعذر إنشاء Music/Sokoon/Takes.");
        File destination = new File(folder, name + ".wav");
        int index = 2;
        while (destination.exists()) destination = new File(folder, name + " (" + index++ + ").wav");
        try (FileInputStream input = new FileInputStream(temp);
             FileOutputStream raw = new FileOutputStream(destination);
             OutputStream output = new BufferedOutputStream(raw, 32768)) {
            copy(input, output);
        }
        MediaScannerConnection.scanFile(context, new String[]{destination.getAbsolutePath()},
            new String[]{"audio/wav"}, null);
        return "تم حفظ التسجيل في Music/Sokoon/Takes/" + destination.getName();
    }

    private static void copy(FileInputStream input, OutputStream output) throws Exception {
        byte[] buffer = new byte[32768];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        output.flush();
    }

    private static void writeIntLE(RandomAccessFile raf, int value) throws Exception {
        raf.write(value & 255);
        raf.write((value >>> 8) & 255);
        raf.write((value >>> 16) & 255);
        raf.write((value >>> 24) & 255);
    }

    private static void writeShortLE(RandomAccessFile raf, int value) throws Exception {
        raf.write(value & 255);
        raf.write((value >>> 8) & 255);
    }

    private static String safeName(String value) {
        String name = value == null ? "Sokoon_Vocal_Take" : value.trim();
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            clean.append((c < 32 || c == '/' || c == '\\' || c == ':' ||
                c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') ? '_' : c);
        }
        name = clean.toString().trim();
        if (name.isEmpty()) name = "Sokoon_Vocal_Take";
        return name.length() > 70 ? name.substring(0, 70) : name;
    }
}
