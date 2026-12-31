package com.sokoon.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.StatFs;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

/** Stores optional user-owned SF2 banks outside the APK. */
public final class SoundFontBank {
    private static final String PREFS = "sokoon_settings";
    private static final String KEY_PATH = "active_soundfont_path";
    private static final String KEY_NAME = "active_soundfont_name";
    // Keep imports reasonable for mid-range phones; banks stay outside the APK.
    private static final long MAX_BYTES = 64L * 1024L * 1024L;
    private static final long MAX_TOTAL_BYTES = 128L * 1024L * 1024L;
    private static final long MIN_FREE_BYTES = 4L * 1024L * 1024L;

    private SoundFontBank() {}

    public static File folder(Context context) {
        File folder = new File(context.getFilesDir(), "soundfonts");
        if (!folder.exists() && !folder.mkdirs())
            throw new IllegalStateException("تعذر إنشاء مجلد مكتبات الأصوات.");
        return folder;
    }

    public static File importFrom(Context context, Uri uri, String displayName) throws Exception {
        if (uri == null) throw new IllegalArgumentException("لم يتم اختيار ملف.");
        String original = displayName == null ? "soundfont.sf2" : displayName.trim();
        String lower = original.toLowerCase(Locale.ROOT);
        String extension = lower.endsWith(".sf2") ? ".sf2" : "";
        if (extension.isEmpty())
            throw new IllegalArgumentException("اختر ملفًا امتداده .sf2. نسخة FluidSynth المضمنة تدعم SF2 فقط.");

        String base = original.substring(0, original.length() - 4)
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}_-]+", "_")
            .replaceAll("^_+|_+$", "");
        if (base.isEmpty()) base = "soundfont";
        if (base.length() > 48) base = base.substring(0, 48);

        File dir = folder(context);
        File destination = new File(dir, base + extension);
        File temporary = new File(dir, base + extension + ".importing");
        File backup = new File(dir, base + extension + ".previous");
        long total = 0L;
        long nextStorageCheck = 1024L * 1024L;

        try (InputStream input = context.getContentResolver().openInputStream(uri);
             FileOutputStream output = new FileOutputStream(temporary)) {
            if (input == null) throw new IllegalStateException("تعذر فتح ملف SoundFont.");
            byte[] buffer = new byte[32768];
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_BYTES)
                    throw new IllegalArgumentException("حجم مكتبة الصوت الواحدة يتجاوز 64 MB.");
                if (total >= nextStorageCheck) {
                    StatFs storage = new StatFs(dir.getAbsolutePath());
                    if (storage.getAvailableBytes() < MIN_FREE_BYTES)
                        throw new IllegalStateException("المساحة المتاحة في الهاتف لا تكفي لاستيراد المكتبة بأمان.");
                    nextStorageCheck += 1024L * 1024L;
                }
                output.write(buffer, 0, count);
            }
            output.flush();
        } catch (Exception error) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw error;
        }

        if (total < 1024L) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw new IllegalArgumentException("الملف صغير جدًا ولا يبدو SoundFont صالحًا.");
        }

        // A standard SF2 bank is a RIFF container with the "sfbk" form type.
        byte[] header = new byte[12];
        int headerBytes;
        try (FileInputStream check = new FileInputStream(temporary)) {
            headerBytes = 0;
            while (headerBytes < header.length) {
                int read = check.read(header, headerBytes, header.length - headerBytes);
                if (read < 0) break;
                headerBytes += read;
            }
        } catch (Exception error) {
            temporary.delete();
            throw error;
        }
        boolean validHeader = headerBytes == 12 &&
            header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F' &&
            header[8] == 's' && header[9] == 'f' && header[10] == 'b' && header[11] == 'k';
        if (!validHeader) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw new IllegalArgumentException("الملف ليس SoundFont 2 صحيحًا (RIFF/sfbk).");
        }
        long installedBytes = 0L;
        File[] installedBanks = dir.listFiles(file ->
            file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".sf2") &&
            !file.getAbsolutePath().equals(destination.getAbsolutePath()));
        if (installedBanks != null) {
            for (File bank : installedBanks) installedBytes += bank.length();
        }
        if (installedBytes + total > MAX_TOTAL_BYTES) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw new IllegalArgumentException("إجمالي مكتبات SoundFont لا يمكن أن يتجاوز 128 MB. احذف مكتبة قديمة أولًا.");
        }

        if (backup.exists()) backup.delete();
        if (destination.exists() && !destination.renameTo(backup)) {
            temporary.delete();
            throw new IllegalStateException("تعذر استبدال النسخة السابقة من المكتبة.");
        }
        if (!temporary.renameTo(destination)) {
            if (backup.exists()) backup.renameTo(destination);
            throw new IllegalStateException("تعذر تثبيت مكتبة الصوت.");
        }
        if (backup.exists()) backup.delete();
        return destination;
    }

    public static ArrayList<File> list(Context context) {
        File[] files = folder(context).listFiles(file -> {
            String name = file.getName().toLowerCase(Locale.ROOT);
            return file.isFile() && name.endsWith(".sf2");
        });
        ArrayList<File> result = new ArrayList<>();
        if (files != null) result.addAll(Arrays.asList(files));
        Collections.sort(result, (left, right) ->
            left.getName().compareToIgnoreCase(right.getName()));
        return result;
    }

    public static void setActive(Context context, File file) {
        if (file == null || !file.isFile())
            throw new IllegalArgumentException("ملف مكتبة الصوت غير موجود.");
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_PATH, file.getAbsolutePath())
            .putString(KEY_NAME, file.getName()).apply();
    }

    public static String getActivePath(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String path = prefs.getString(KEY_PATH, "");
        if (path == null || path.isEmpty()) return null;
        File file = new File(path);
        return file.isFile() ? file.getAbsolutePath() : null;
    }

    public static String getActiveName(Context context) {
        String path = getActivePath(context);
        if (path == null) return "المحرك الداخلي فقط";
        return new File(path).getName();
    }

    public static void clearActive(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_PATH).remove(KEY_NAME).apply();
    }

    public static void delete(Context context, File file) {
        if (file == null) return;
        String active = getActivePath(context);
        if (active != null && active.equals(file.getAbsolutePath())) clearActive(context);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    public static boolean isActive(Context context, File file) {
        String active = getActivePath(context);
        return active != null && file != null && active.equals(file.getAbsolutePath());
    }
}
