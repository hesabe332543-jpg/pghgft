package com.sokoon.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.os.Build;
import android.os.Environment;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.text.InputType;
import android.content.Context;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(12, 16, 29);
    private static final int PANEL = Color.rgb(22, 28, 46);
    private static final int PANEL_2 = Color.rgb(32, 40, 62);
    private static final int PURPLE = Color.rgb(177, 160, 255);
    private static final int GOLD = Color.rgb(226, 190, 128);
    private static final int TEXT = Color.rgb(244, 246, 255);
    private static final int MUTED = Color.rgb(159, 170, 194);
    private static final int GREEN = Color.rgb(120, 213, 174);
    private static final int RED = Color.rgb(255, 135, 151);

    private LinearLayout root;
    private LinearLayout content;
    private EditText editor;
    private TextView status;
    private TextView currentTitle;
    private SharedPreferences prefs;
    private final ExecutorService parserExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService exportExecutor = Executors.newSingleThreadExecutor();
    private int selectedTab = 0;
    private String currentScoreTitle = "لم تُحمّل مقطوعة بعد";
    private String pendingExportName = "مقطوعة سكون";
    private static final int REQUEST_WRITE_MUSIC = 81;
    private static final int REQUEST_MIC_RECORD = 82;
    private static final int REQUEST_IMPORT_SAMPLE = 83;
    private static final int REQUEST_IMPORT_SOUNDFONT = 84;
    private static final String RECOMMENDED_SF2_URL = "https://raw.githubusercontent.com/mrbumpy409/GeneralUser-GS/684543d5e5efaef08d02be50dcda8d552478fa60/GeneralUser-GS.sf2";
    private static final String RECOMMENDED_SF2_SOURCE = "https://www.schristiancollins.com/generaluser.php";
    private static final String RECOMMENDED_SF2_SHA256 = "9575028c7a1f589f5770fccc8cff2734566af40cd26ed836944e9a5152688cfe";
    private static final String RECOMMENDED_SF2_DOWNLOAD_KEY = "recommended_sf2_download_id";
    private BroadcastReceiver soundFontDownloadReceiver;
    private boolean soundFontImportInProgress = false;
    private final Handler countInHandler = new Handler(Looper.getMainLooper());
    private MicTakeRecorder micRecorder;
    private ToneGenerator countInTone;
    private boolean pendingMicPermission = false;
    private boolean countInRunning = false;

    private static final String DEMO = "{\n" +
        "  \"title\": \"رحلة المحارب\",\n" +
        "  \"bpm\": 110,\n" +
        "  \"beatsPerBar\": 4,\n" +
        "  \"bars\": 8,\n" +
        "  \"tracks\": [\n" +
        "    {\"instrument\":\"drums\",\"volume\":0.85,\"notes\":[{\"note\":\"kick\",\"beat\":0,\"length\":0.5},{\"note\":\"hat\",\"beat\":1,\"length\":0.25},{\"note\":\"snare\",\"beat\":2,\"length\":0.5},{\"note\":\"hat\",\"beat\":3,\"length\":0.25},{\"note\":\"kick\",\"beat\":4,\"length\":0.5},{\"note\":\"snare\",\"beat\":6,\"length\":0.5},{\"note\":\"crash\",\"beat\":16,\"length\":2}]},\n" +
        "    {\"instrument\":\"guitar\",\"volume\":0.65,\"notes\":[{\"note\":\"E3\",\"beat\":0,\"length\":2},{\"note\":\"G3\",\"beat\":2,\"length\":2},{\"note\":\"A3\",\"beat\":4,\"length\":2},{\"note\":\"B3\",\"beat\":6,\"length\":2},{\"note\":\"E4\",\"beat\":16,\"length\":3},{\"note\":\"G4\",\"beat\":20,\"length\":3},{\"note\":\"A4\",\"beat\":24,\"length\":3},{\"note\":\"E4\",\"beat\":28,\"length\":4}]},\n" +
        "    {\"instrument\":\"bass\",\"volume\":0.6,\"notes\":[{\"note\":\"E2\",\"beat\":0,\"length\":4},{\"note\":\"G2\",\"beat\":4,\"length\":4},{\"note\":\"A2\",\"beat\":8,\"length\":4},{\"note\":\"B2\",\"beat\":12,\"length\":4},{\"note\":\"E2\",\"beat\":16,\"length\":4},{\"note\":\"G2\",\"beat\":20,\"length\":4},{\"note\":\"A2\",\"beat\":24,\"length\":4},{\"note\":\"E2\",\"beat\":28,\"length\":4}]},\n" +
        "    {\"instrument\":\"brass\",\"volume\":0.35,\"notes\":[{\"note\":\"E4\",\"beat\":16,\"length\":3},{\"note\":\"G4\",\"beat\":20,\"length\":3},{\"note\":\"A4\",\"beat\":24,\"length\":3},{\"note\":\"E5\",\"beat\":28,\"length\":4}]}\n" +
        "  ]\n" +
        "}";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        prefs = getSharedPreferences("sokoon_settings", MODE_PRIVATE);
        SampleWavBank.initialize(this);
        registerSoundFontDownloadReceiver();
        restorePreviouslyInstalledSoundFont();
        buildShell();
        long pendingDownload = prefs.getLong(RECOMMENDED_SF2_DOWNLOAD_KEY, -1L);
        if (pendingDownload > 0L) processRecommendedSoundFontDownload(pendingDownload);
        showTab(0);
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 72);
        }
    }

    private void buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(10), dp(16), dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(8), dp(4), dp(12));
        TextView logo = text("♫", 28, GOLD, true);
        header.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(44)));
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.addView(text("سكون", 23, TEXT, true));
        brand.addView(text("استوديو الموسيقى", 11, MUTED, false));
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text("يعمل دون إنترنت", 10, GOLD, true);
        badge.setBackground(round(PANEL_2, 24));
        badge.setPadding(dp(11), dp(8), dp(11), dp(8));
        header.addView(badge);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setBackground(round(PANEL, 20));
        nav.setPadding(dp(4), dp(7), dp(4), dp(7));
        String[] labels = {"المشغّل", "الأكواد", "المكتبة", "الإعدادات"};
        String[] icons = {"♫", "{ }", "▤", "⚙"};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            TextView icon = text(icons[i], 18, i == selectedTab ? GOLD : MUTED, true);
            TextView label = text(labels[i], 10, i == selectedTab ? TEXT : MUTED, i == selectedTab);
            item.addView(icon);
            item.addView(label);
            item.setPadding(dp(8), dp(4), dp(8), dp(4));
            item.setOnClickListener(v -> showTab(tab));
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(54), 1));
        }
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private void showTab(int tab) {
        if (editor != null && tab != 1)
            prefs.edit().putString("last_score", editor.getText().toString()).apply();
        selectedTab = tab;
        status = null;
        currentTitle = null;
        content.removeAllViews();
        if (tab == 0) showPlayer();
        else if (tab == 1) showEditor();
        else if (tab == 2) showLibrary();
        else showSettings();
        rebuildNavigation();
    }

    private void rebuildNavigation() {
        // The bottom navigation is recreated with the same native layout in buildShell.
        // Keep selected tab state stable; button labels remain accessible and tappable.
        View nav = ((ViewGroup)root).getChildAt(2);
        if (!(nav instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout)nav;
        String[] labels = {"المشغّل", "الأكواد", "المكتبة", "الإعدادات"};
        String[] icons = {"♫", "{ }", "▤", "⚙"};
        row.removeAllViews();
        for (int i = 0; i < 4; i++) {
            final int tab = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.addView(text(icons[i], 18, i == selectedTab ? GOLD : MUTED, true));
            item.addView(text(labels[i], 10, i == selectedTab ? TEXT : MUTED, i == selectedTab));
            item.setPadding(dp(8), dp(4), dp(8), dp(4));
            item.setOnClickListener(v -> showTab(tab));
            row.addView(item, new LinearLayout.LayoutParams(0, dp(54), 1));
        }
    }

    private void showPlayer() {
        add(text("المشغّل", 22, TEXT, true), 0, 4);
        add(text("مساحة هادئة للاستماع والتحكم.", 12, MUTED, false), 0, 14);
        LinearLayout hero = card();
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(dp(18), dp(25), dp(18), dp(25));
        TextView emblem = text("♫", 54, GOLD, true);
        emblem.setGravity(Gravity.CENTER);
        hero.addView(emblem, new LinearLayout.LayoutParams(dp(90), dp(90)));
        currentTitle = text(currentScoreTitle, 19, TEXT, true);
        currentTitle.setGravity(Gravity.CENTER);
        hero.addView(currentTitle);
        hero.addView(text("مشغّل سكون الصوتي", 12, MUTED, false));
        String engine = prefs.getString("last_engine_status", "لم يتم تشغيل مقطوعة بعد.");
        TextView engineLabel = text("حالة المحرك: " + engine, 10, GREEN, false);
        engineLabel.setGravity(Gravity.CENTER);
        hero.addView(engineLabel);
        add(hero, 0, 12);
        status = text("اختر مقطوعة من المحرّر ثم شغّلها.", 12, MUTED, false);
        status.setGravity(Gravity.CENTER);
        add(status, 0, 10);
        LinearLayout row = new LinearLayout(this);
        row.addView(actionButton("▶ تشغيل", PURPLE, v -> playScore()),
            new LinearLayout.LayoutParams(0, dp(48), 1));
        row.addView(space(7));
        row.addView(actionButton("Ⅱ إيقاف مؤقت", PANEL_2,
            v -> sendAction(SokoonPlaybackService.ACTION_PAUSE, null)),
            new LinearLayout.LayoutParams(0, dp(48), 1));
        row.addView(space(7));
        row.addView(actionButton("■ إيقاف", PANEL_2,
            v -> sendAction(SokoonPlaybackService.ACTION_STOP, null)),
            new LinearLayout.LayoutParams(0, dp(48), 1));
        add(row, 0, 10);
        add(actionButton("فتح محرّر المقطوعات", PANEL_2, v -> showTab(1)), 0, 8);
        add(actionButton("ضبط الأداء والطبقة", PANEL_2, v -> showPlayerControlsDialog()), 0, 8);
        LinearLayout note = card();
        note.setPadding(dp(14), dp(12), dp(14), dp(12));
        note.addView(text("تشغيل واضح", 14, GOLD, true));
        note.addView(text("حالة المحرك الظاهرة تساعدك على معرفة المحرك الذي شغّل آخر مقطوعة.", 12, MUTED, false));
        add(note, 0, 10);
    }

    private void showPlayerControlsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(4));
        box.addView(text("قوة الاستجابة", 14, TEXT, true));
        TextView energyLabel = text(prefs.getInt("energy", 75) + "%", 12, GOLD, true);
        box.addView(energyLabel);
        SeekBar energy = new SeekBar(this);
        energy.setMax(100);
        energy.setProgress(prefs.getInt("energy", 75));
        box.addView(energy);
        energy.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                energyLabel.setText(p + "%");
                if (user) { prefs.edit().putInt("energy", p).apply(); sendAction(SokoonPlaybackService.ACTION_ENERGY, p / 100f); }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(space(8));
        box.addView(text("تغيير طبقة الصوت", 14, TEXT, true));
        int saved = prefs.getInt("live_transpose", 0);
        TextView label = text((saved > 0 ? "+" : "") + saved + " نصف نغمة", 12, GOLD, true);
        box.addView(label);
        SeekBar transpose = new SeekBar(this);
        transpose.setMax(48);
        transpose.setProgress(saved + 24);
        box.addView(transpose);
        transpose.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                int value = p - 24;
                label.setText((value > 0 ? "+" : "") + value + " نصف نغمة");
                if (user) { prefs.edit().putInt("live_transpose", value).apply(); sendAction(SokoonPlaybackService.ACTION_TRANSPOSE, (float)value); }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("إعدادات التشغيل")
            .setView(box).setPositiveButton("تم", null).create();
        showReadableDialog(dialog);
    }

    private void showEditor() {
        add(text("محرّر المقطوعات", 22, TEXT, true), 0, 4);
        add(text("كود JSON فقط · افحص المقطوعة قبل تشغيلها.", 12, MUTED, false), 0, 12);
        LinearLayout card = card();
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        card.addView(text("كود المقطوعة", 12, GOLD, true));
        editor = new EditText(this);
        editor.setTextColor(TEXT);
        editor.setHintTextColor(MUTED);
        editor.setHint("الصق كود المقطوعة هنا...");
        editor.setTextSize(12);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setGravity(Gravity.TOP | Gravity.LEFT);
        editor.setTextDirection(View.TEXT_DIRECTION_LTR);
        editor.setSingleLine(false);
        editor.setHorizontallyScrolling(false);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setPadding(dp(13), dp(13), dp(13), dp(13));
        editor.setMinLines(12);
        editor.setBackground(round(Color.rgb(10, 14, 25), 15));
        String saved = prefs.getString("last_score", "");
        editor.setText(saved);
        card.addView(editor, new LinearLayout.LayoutParams(-1, dp(260)));
        add(card, 0, 8);
        LinearLayout row1 = new LinearLayout(this);
        row1.addView(actionButton("فحص الكود", PANEL_2, v -> validateEditor()), new LinearLayout.LayoutParams(0, dp(48), 1));
        row1.addView(space(7));
        row1.addView(actionButton("▶ تشغيل", PURPLE, v -> playScore()), new LinearLayout.LayoutParams(0, dp(48), 1));
        add(row1, 0, 7);
        LinearLayout row2 = new LinearLayout(this);
        row2.addView(actionButton("حفظ في المكتبة", PANEL_2, v -> saveScoreDialog()), new LinearLayout.LayoutParams(0, dp(46), 1));
        row2.addView(space(7));
        row2.addView(actionButton("مسح الكود", Color.rgb(118, 48, 66), v -> clearEditorCode()), new LinearLayout.LayoutParams(0, dp(46), 1));
        add(row2, 0, 7);
        LinearLayout row3 = new LinearLayout(this);
        row3.addView(actionButton("تعليمات الذكاء الاصطناعي", PANEL_2, v -> showAiMusicGuide()), new LinearLayout.LayoutParams(0, dp(46), 1));
        row3.addView(space(7));
        row3.addView(actionButton("أدوات إضافية", PANEL_2, v -> showEditorTools()), new LinearLayout.LayoutParams(0, dp(46), 1));
        add(row3, 0, 8);
        status = text(saved.trim().isEmpty() ? "المحرّر فارغ. الصق كودًا أو افتح مثالًا من الأدوات." : "تم استعادة آخر كود محفوظ.", 11, MUTED, false);
        add(status, 0, 12);
    }

    private void clearEditorCode() {
        if (editor == null) return;
        editor.setText("");
        prefs.edit().putString("last_score", "").apply();
        currentScoreTitle = "لم تُحمّل مقطوعة بعد";
        if (status != null) status.setText("تم مسح كود المقطوعة.");
        editor.requestFocus();
        toast("تم مسح كود المقطوعة.");
    }

    private void showEditorTools() {
        final String[] items = {
            "إدراج مثال جاهز", "استيراد عينة WAV", "العينات المستوردة",
            "أمثلة المحركات والإيقاعات", "Cue / Loop", "مقارنة A / B",
            "تسجيل صوت", "تصدير WAV", "التحكم بالمسارات", "قاموس الآلات"
        };
        new AlertDialog.Builder(this).setTitle("أدوات إضافية").setItems(items, (d, which) -> {
            switch (which) {
                case 0: if (editor != null) { editor.setText(DEMO); if (status != null) status.setText("أدرج المثال. افحصه قبل التشغيل."); } break;
                case 1: importWavSample(); break;
                case 2: showImportedSamples(); break;
                case 3: showDemoMenu(); break;
                case 4: showTransportTools(); break;
                case 5: showABControls(); break;
                case 6: toggleVocalTake(); break;
                case 7: exportWavDialog(); break;
                case 8: showTrackControls(); break;
                case 9: showInstrumentCatalog(); break;
            }
        }).setNegativeButton("إغلاق", null).show();
    }

    private void showDemoMenu() {
        final String[] items = {"رحلة المحارب", "الإيقاع الحديث", "المحرك التفاعلي V2", "محرك V3 المتقدم", "اختبار SoundFont"};
        new AlertDialog.Builder(this).setTitle("أمثلة جاهزة").setItems(items, (d, which) -> {
            switch (which) {
                case 0: if (editor != null) { editor.setText(DEMO); if (status != null) status.setText("المثال الأساسي جاهز للفحص."); } break;
                case 1: loadModernDemo(); break;
                case 2: loadAdaptiveDemo(); break;
                case 3: loadAdvancedDemo(); break;
                case 4: loadSoundFontDemo(); break;
            }
        }).setNegativeButton("إغلاق", null).show();
    }

    private void importSoundFontFile() {
        try {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            picker.putExtra(Intent.EXTRA_TITLE, "اختر ملف SoundFont بصيغة SF2");
            startActivityForResult(picker, REQUEST_IMPORT_SOUNDFONT);
        } catch (Exception e) {
            toast("تعذر فتح ملفات الهاتف. جرّب تطبيق الملفات ثم مجلد Downloads.");
        }
    }

    /**
     * Reuse an SF2 bank installed by an earlier version of the app.
     * Respect an explicit engine choice made by the user.
     */
    private void restorePreviouslyInstalledSoundFont() {
        if (prefs.getBoolean("soundfont_choice_made", false)) return;
        // Older versions persisted false only when the user explicitly chose
        // the internal engine. Preserve that choice after upgrading.
        if (prefs.contains("soundfont_only_mode") &&
            !prefs.getBoolean("soundfont_only_mode", false)) {
            prefs.edit().putBoolean("soundfont_choice_made", true).apply();
            return;
        }
        try {
            File selected = null;
            String activePath = SoundFontBank.getActivePath(this);
            if (activePath != null) selected = new File(activePath);
            if (selected == null) {
                ArrayList<File> installed = SoundFontBank.list(this);
                for (File candidate : installed) {
                    if (selected == null || candidate.lastModified() > selected.lastModified())
                        selected = candidate;
                }
            }
            if (selected == null || !selected.isFile()) return;
            if (!FluidSynthEngine.isLibraryAvailable()) {
                prefs.edit().putString("last_engine_status",
                    "تم العثور على " + selected.getName() +
                    " لكن مكتبات FluidSynth غير جاهزة: " +
                    FluidSynthEngine.getLibraryDiagnostic()).apply();
                return;
            }
            SoundFontBank.setActive(this, selected);
            prefs.edit()
                .putBoolean("soundfont_enabled", true)
                .putBoolean("soundfont_choice_made", true)
                .putString("last_engine_status", "تم العثور على مكتبتك السابقة: " +
                    selected.getName() + " وستُستخدم مع التوافق دون إعادة تنزيل.")
                .apply();
        } catch (Exception error) {
            prefs.edit().putString("last_engine_status",
                "تعذر استعادة مكتبة الصوت السابقة: " + error.getMessage()).apply();
        }
    }

    /**
     * Use a bank already copied into the app. If none exists, open Android
     * Files so the user can pick an existing .sf2 from Downloads or any folder.
     */
    private void useExistingSoundFont() {
        if (!FluidSynthEngine.isLibraryAvailable()) {
            toast("محرك FluidSynth غير جاهز: " + FluidSynthEngine.getLibraryDiagnostic());
            return;
        }
        try {
            ArrayList<File> installed = SoundFontBank.list(this);
            File selected = null;
            String activePath = SoundFontBank.getActivePath(this);
            if (activePath != null) selected = new File(activePath);
            if (selected == null) {
                for (File candidate : installed) {
                    if (selected == null || candidate.lastModified() > selected.lastModified())
                        selected = candidate;
                }
            }
            if (selected != null && selected.isFile()) {
                SoundFontBank.setActive(this, selected);
                prefs.edit()
                    .putBoolean("soundfont_enabled", true)
                    .putBoolean("soundfont_only_mode", false)
                    .putBoolean("soundfont_choice_made", true)
                    .putString("last_engine_status", "تم استرجاع المكتبة الموجودة: " +
                        selected.getName() + " وتشغيلها مع التوافق دون تنزيل.")
                    .apply();
                toast("وجدت مكتبتك " + selected.getName() + " وفعّلتها دون تنزيل.");
                if (selectedTab == 3) showTab(3);
                return;
            }
            // Android's document picker lets the user choose an existing
            // SF2 in Downloads, Files, external storage or an SD card.
            importSoundFontFile();
        } catch (Exception error) {
            toast("تعذر البحث عن مكتبة موجودة: " + error.getMessage());
        }
    }

    private void handleImportedSoundFont(Uri uri) {
        handleImportedSoundFont(uri, -1L);
    }

    private void handleImportedSoundFont(Uri uri, long downloadId) {
        if (uri == null) return;
        String displayName = downloadId > 0L ? "GeneralUser-GS.sf2" : "soundfont.sf2";
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) { String n = cursor.getString(index); if (n != null && !n.trim().isEmpty()) displayName = n; }
            }
        } catch (Exception ignored) {
        } finally { if (cursor != null) cursor.close(); }
        final String chosenName = displayName;
        exportExecutor.execute(() -> {
            try {
                if (downloadId > 0L) verifyRecommendedSoundFont(uri);
                File file = SoundFontBank.importFrom(this, uri, chosenName);
                SoundFontBank.setActive(this, file);
                prefs.edit()
                    .putBoolean("soundfont_enabled", true)
                    .putBoolean("soundfont_only_mode", false)
                    .putBoolean("soundfont_choice_made", true)
                    .putString("last_engine_status", (downloadId > 0L ? "تم تنزيل وتثبيت " : "تم استيراد وتثبيت ") +
                        file.getName() + " وتشغيلها عبر FluidSynth مع التوافق الداخلي.")
                    .apply();
                if (downloadId > 0L) {
                    prefs.edit().remove(RECOMMENDED_SF2_DOWNLOAD_KEY).apply();
                    DownloadManager dm = (DownloadManager)getSystemService(DOWNLOAD_SERVICE);
                    if (dm != null) dm.remove(downloadId);
                }
                runOnUiThread(() -> {
                    soundFontImportInProgress = false;
                    toast(downloadId > 0L
                        ? "تم تنزيل بنك الأصوات وتثبيته وتفعيله. شغّل مقطوعة جديدة."
                        : "تم استيراد ملفك الموجود وتفعيله. لم يتم تنزيل شيء.");
                    if (selectedTab == 3) showTab(3);
                });
            } catch (Exception error) {
                String message = error.getMessage();
                runOnUiThread(() -> { soundFontImportInProgress = false; toast("فشل تثبيت المكتبة: " + message); });
            }
        });
    }

    private void verifyRecommendedSoundFont(Uri uri) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("تعذر فتح الملف المنزّل.");
            byte[] buffer = new byte[32768]; int n;
            while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        if (!RECOMMENDED_SF2_SHA256.equals(actual.toString()))
            throw new IllegalArgumentException("لم ينجح التحقق من سلامة مكتبة SF2؛ لن يتم تثبيتها.");
    }

    private void registerSoundFontDownloadReceiver() {
        soundFontDownloadReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                if (id == prefs.getLong(RECOMMENDED_SF2_DOWNLOAD_KEY, -2L)) processRecommendedSoundFontDownload(id);
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(soundFontDownloadReceiver, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(soundFontDownloadReceiver, filter);
    }

    private void confirmRecommendedSoundFontDownload() {
        long pending = prefs.getLong(RECOMMENDED_SF2_DOWNLOAD_KEY, -1L);
        if (pending > 0L) { processRecommendedSoundFontDownload(pending); toast("التنزيل السابق محفوظ؛ راجع إشعار التنزيل."); return; }
        if (SoundFontBank.getActivePath(this) != null) {
            useExistingSoundFont();
            toast("وجدنا مكتبة مثبتة لديك بالفعل؛ سنستخدمها بدل تنزيل نسخة أخرى.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("تنزيل مكتبة GeneralUser GS")
            .setMessage("سينزّل سكون بنك الأصوات SF2 من مصدره، ويتحقق من سلامته، ثم يثبّته داخل التطبيق ويجعله المكتبة النشطة تلقائيًا. يحتاج إلى إنترنت ومساحة كافية. محرك FluidSynth نفسه مضمّن بالفعل في التطبيق.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("تنزيل وتفعيل", (d, w) -> enqueueRecommendedSoundFontDownload()).show();
    }

    private void enqueueRecommendedSoundFontDownload() {
        try {
            DownloadManager dm = (DownloadManager)getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) { toast("خدمة التنزيل في Android غير متاحة."); return; }
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(RECOMMENDED_SF2_URL));
            request.setTitle("مكتبة سكون · GeneralUser GS");
            request.setDescription("تنزيل مكتبة SF2 والتحقق منها وتثبيتها داخل سكون.");
            request.setMimeType("application/octet-stream");
            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(false);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "GeneralUser-GS.sf2");
            long id = dm.enqueue(request);
            prefs.edit().putLong(RECOMMENDED_SF2_DOWNLOAD_KEY, id).apply();
            toast("بدأ التنزيل. سيُثبت التطبيق المكتبة ويفعّلها تلقائيًا عند اكتماله.");
        } catch (Exception e) { toast("تعذر بدء التنزيل: " + e.getMessage()); }
    }

    private void processRecommendedSoundFontDownload(long id) {
        if (soundFontImportInProgress) return;
        DownloadManager dm = (DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        if (dm == null) return;
        try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (c == null || !c.moveToFirst()) return;
            int col = c.getColumnIndex(DownloadManager.COLUMN_STATUS);
            if (col < 0) return;
            int state = c.getInt(col);
            if (state == DownloadManager.STATUS_SUCCESSFUL) {
                Uri uri = dm.getUriForDownloadedFile(id);
                if (uri == null) { toast("اكتمل التنزيل لكن تعذر فتح الملف."); return; }
                soundFontImportInProgress = true;
                handleImportedSoundFont(uri, id);
            } else if (state == DownloadManager.STATUS_FAILED) {
                int rc = c.getColumnIndex(DownloadManager.COLUMN_REASON);
                int reason = rc >= 0 ? c.getInt(rc) : -1;
                prefs.edit().remove(RECOMMENDED_SF2_DOWNLOAD_KEY).apply();
                dm.remove(id);
                toast("فشل تنزيل مكتبة الصوت. رمز الخطأ: " + reason);
            }
        } catch (Exception e) { toast("تعذر التحقق من التنزيل: " + e.getMessage()); }
    }

    private void showSoundFontManager() {
        ArrayList<File> fonts;
        try {
            fonts = SoundFontBank.list(this);
        } catch (Exception error) {
            toast("تعذر قراءة مجلد مكتبات الصوت.");
            return;
        }
        String[] choices = new String[fonts.size() + 1];
        choices[0] = "المحرك الداخلي فقط";
        for (int i = 0; i < fonts.size(); i++) {
            File file = fonts.get(i);
            String active = SoundFontBank.isActive(this, file) ? " ✓ · نشطة" : "";
            choices[i + 1] = file.getName() + active + " · " +
                String.format(java.util.Locale.ROOT, "%.1f MB", file.length() / 1048576.0);
        }
        new AlertDialog.Builder(this)
            .setTitle("مكتبات SoundFont")
            .setItems(choices, (dialog, which) -> {
                if (which == 0) {
                    SoundFontBank.clearActive(this);
                    prefs.edit().putBoolean("soundfont_enabled", false)
                        .putBoolean("soundfont_only_mode", false)
                        .putBoolean("soundfont_choice_made", true).apply();
                    toast("تم اختيار المحرك الداخلي.");
                    showTab(3);
                    return;
                }
                File chosen = fonts.get(which - 1);
                String[] actions = {"تفعيل المكتبة", "حذف المكتبة"};
                new AlertDialog.Builder(this)
                    .setTitle(chosen.getName())
                    .setItems(actions, (actionDialog, action) -> {
                        if (action == 0) {
                            try {
                                SoundFontBank.setActive(this, chosen);
                                prefs.edit().putBoolean("soundfont_enabled", true)
                                    .putBoolean("soundfont_only_mode", false)
                                    .putBoolean("soundfont_choice_made", true)
                                    .putString("last_engine_status", "تم تفعيل المكتبة الموجودة مع التوافق: " + chosen.getName()).apply();
                                toast("تم اختيار " + chosen.getName() + " وتفعيلها مباشرةً.");
                                showTab(3);
                            } catch (Exception error) {
                                toast("تعذر تفعيل المكتبة.");
                            }
                        } else {
                            new AlertDialog.Builder(this)
                                .setTitle("حذف مكتبة الصوت؟")
                                .setMessage("سيتم حذف الملف من مساحة التطبيق.")
                                .setNegativeButton("إلغاء", null)
                                .setPositiveButton("حذف", (confirm, result) -> {
                                    SoundFontBank.delete(this, chosen);
                                    if (SoundFontBank.getActivePath(this) == null)
                                        prefs.edit().putBoolean("soundfont_enabled", false)
                                            .putBoolean("soundfont_only_mode", false).apply();
                                    toast("تم حذف المكتبة.");
                                    showTab(3);
                                }).show();
                        }
                    }).setNegativeButton("إغلاق", null).show();
            }).setNegativeButton("إغلاق", null).show();
    }

    private void importWavSample() {
        try {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("audio/*");
            picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/wav", "audio/x-wav"});
            startActivityForResult(picker, REQUEST_IMPORT_SAMPLE);
        } catch (Exception e) {
            toast("تعذر فتح منتقي ملفات WAV على هذا الهاتف.");
        }
    }

    private void showImportedSamples() {
        ArrayList<String> names = new ArrayList<>(SampleWavBank.listSamples(this));
        if (names.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("مكتبة العينات")
                .setMessage("لم تستورد عينات بعد. اضغط إضافة عينة WAV من الهاتف، ثم استخدم الاسم داخل كود المقطوعة.")
                .setPositiveButton("حسنًا", null).show();
            return;
        }
        StringBuilder message = new StringBuilder("استخدم الآلة instrument=sample ثم اكتب اسم العينة في sample. مثال:\n\n");
        message.append("{\n  \"instrument\": \"sample\",\n  \"sample\": \"")
            .append(names.get(0)).append("\",\n  \"volume\": 0.8,\n  \"notes\": [\n")
            .append("    {\"note\": \"hit\", \"beat\": 0, \"length\": 4}\n  ]\n}");
        new AlertDialog.Builder(this)
            .setTitle("العينات المستوردة · " + names.size())
            .setItems(names.toArray(new String[0]), (dialog, which) ->
                toast("اسم العينة: " + names.get(which) + " · استخدمه في حقل sample داخل الكود."))
            .setMessage(message.toString())
            .setPositiveButton("إغلاق", null)
            .show();
    }

    private void handleImportedSample(Uri uri) {
        if (uri == null) return;
        String displayName = "sample.wav";
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) displayName = cursor.getString(index);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }

        String base = displayName.replaceAll("(?i)\\.wav$", "");
        String key = base.toLowerCase(java.util.Locale.ROOT)
            .replaceAll("[^a-z0-9_-]+", "_")
            .replaceAll("^_+|_+$", "");
        if (key.isEmpty()) key = "sample_" + System.currentTimeMillis();
        if (key.length() > 48) key = key.substring(0, 48);
        File folder = SampleWavBank.sampleFolder(this);
        File destination = new File(folder, key + ".wav");
        File temp = new File(folder, key + ".importing");
        long total = 0;
        try (InputStream input = getContentResolver().openInputStream(uri);
             FileOutputStream output = new FileOutputStream(temp)) {
            if (input == null) throw new IllegalStateException("تعذر فتح ملف الصوت.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > 3L * 1024L * 1024L)
                    throw new IllegalArgumentException("حجم العينة أكبر من 3 MiB. اختر ملفًا أقصر.");
                output.write(buffer, 0, count);
            }
            output.flush();
            File backup = new File(folder, key + ".previous");
            if (backup.exists()) backup.delete();
            if (destination.exists() && !destination.renameTo(backup))
                throw new IllegalStateException("تعذر حفظ النسخة السابقة قبل الاستبدال.");
            if (!temp.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination);
                throw new IllegalStateException("تعذر تثبيت العينة في مكتبة سكون.");
            }
            try {
                SampleWavBank.initialize(this);
                SampleWavBank.clearCache();
                SampleWavBank.get(key, AudioEngine.SAMPLE_RATE);
            } catch (Exception invalidSample) {
                destination.delete();
                if (backup.exists()) backup.renameTo(destination);
                SampleWavBank.clearCache();
                throw invalidSample;
            }
            if (backup.exists()) backup.delete();
            toast("تم استيراد العينة: " + key + ". يمكن استخدامها كمسار sample.");
            if (status != null) status.setText("عينة WAV جاهزة: " + key);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            //noinspection ResultOfMethodCallIgnored
            if (destination.exists() && destination.length() == 0) destination.delete();
            toast("لم يتم استيراد العينة: " + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMPORT_SAMPLE && resultCode == RESULT_OK && data != null)
            handleImportedSample(data.getData());
        else if (requestCode == REQUEST_IMPORT_SOUNDFONT &&
                 resultCode == RESULT_OK && data != null)
            handleImportedSoundFont(data.getData());
    }

    private void loadModernDemo() {
        if (editor == null) return;
        try (InputStream input = getAssets().open("modern-groove.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            String raw = output.toString("UTF-8");
            editor.setText(raw);
            prefs.edit().putString("last_score", raw).apply();
            if (status != null) status.setText("تم تحميل مثال الإيقاع الحديث. افحصه ثم شغّله.");
            toast("تم إدراج مثال Velocity وSidechain وGlide والمقاطع المتكررة");
        } catch (Exception e) {
            toast("تعذر تحميل المثال المضمّن: " + e.getMessage());
        }
    }

    private void loadAdaptiveDemo() {
        if (editor == null) return;
        try (InputStream input = getAssets().open("adaptive-v2-demo.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            String raw = output.toString("UTF-8");
            editor.setText(raw);
            prefs.edit().putString("last_score", raw).apply();
            if (status != null) status.setText("تم تحميل تجربة المحرك التفاعلي V2. افحصها ثم شغّلها.");
            toast("تم تحميل Patterns وSwing وAuto-Fill وEnergy");
        } catch (Exception e) {
            toast("تعذر تحميل تجربة V2: " + e.getMessage());
        }
    }

    private void loadAdvancedDemo() {
        if (editor == null) return;
        try (InputStream input = getAssets().open("advanced-engine-v3.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            String raw = output.toString("UTF-8");
            editor.setText(raw);
            prefs.edit().putString("last_score", raw).apply();
            if (status != null) status.setText("تم تحميل مثال V3: Dynamic EQ وMod Matrix وGroove Maps وScale Lock والطبقات الصوتية.");
            toast("تم تحميل مثال المحرك V3. افحصه ثم شغّله.");
        } catch (Exception e) {
            toast("تعذر تحميل مثال V3: " + e.getMessage());
        }
    }

    private void loadSoundFontDemo() {
        if (editor == null) return;
        try (InputStream input = getAssets().open("soundfont-demo.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            String raw = output.toString("UTF-8");
            editor.setText(raw);
            prefs.edit().putString("last_score", raw).apply();

            boolean hasBank = SoundFontBank.getActivePath(this) != null;
            boolean nativeReady = FluidSynthEngine.isLibraryAvailable();
            if (status != null) {
                if (!hasBank) {
                    status.setText("تم تحميل الاختبار. استورد مكتبة SF2 من الإعدادات ثم شغّله.");
                } else if (!nativeReady) {
                    status.setText("ملف SF2 موجود، لكن فشل تحميل المحرك الأصلي: " +
                        FluidSynthEngine.getLibraryDiagnostic());
                } else {
                    status.setText("مثال SoundFont جاهز. شغّله لسماع البيانو والوتريات والناي والجيتار والـPad.");
                }
            }
            if (!hasBank)
                toast("استورد مكتبة SF2 من الإعدادات أولًا، ثم شغّل المثال.");
            else if (!nativeReady)
                toast("فشل تحميل المحرك الأصلي: " + FluidSynthEngine.getLibraryDiagnostic());
            else
                toast("تم إدراج اختبار مكتبة SoundFont.");
        } catch (Exception error) {
            toast("تعذر تحميل اختبار SoundFont: " + error.getMessage());
        }
    }

    private void showTransportTools() {
        if (editor == null) return;
        try {
            JSONObject root = new JSONObject(editor.getText().toString());
            Set<String> cueNames = new LinkedHashSet<>();
            JSONArray arrangement = root.optJSONArray("arrangement");
            if (arrangement != null) {
                for (int i = 0; i < arrangement.length(); i++) {
                    String cue = arrangement.optString(i, "").trim();
                    if (!cue.isEmpty()) cueNames.add(cue);
                }
            }
            JSONObject custom = root.optJSONObject("cues");
            if (custom != null) {
                java.util.Iterator<String> it = custom.keys();
                while (it.hasNext()) cueNames.add(it.next());
            }
            ArrayList<String> names = new ArrayList<>(cueNames);
            ArrayList<String> options = new ArrayList<>();
            for (String name : names) options.add("انتقل إلى: " + name);
            options.add("تبديل Loop المازورتين التاليتين");
            new AlertDialog.Builder(this)
                .setTitle("Cue Points وLoop")
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which < names.size()) sendCue(names.get(which));
                    else sendLoopBars(2);
                })
                .setNegativeButton("إغلاق", null)
                .show();
        } catch (Exception e) {
            toast("تعذر قراءة نقاط الانتقال: " + e.getMessage());
        }
    }

    private void sendCue(String cueName) {
        try {
            Intent intent = new Intent(this, SokoonPlaybackService.class)
                .setAction(SokoonPlaybackService.ACTION_CUE)
                .putExtra(SokoonPlaybackService.EXTRA_CUE, cueName);
            startService(intent);
            toast("سيتم الانتقال إلى " + cueName + " عند بداية المازورة التالية.");
        } catch (Exception e) { toast("ابدأ تشغيل مقطوعة تحتوي على نقاط انتقال أولًا."); }
    }

    private void sendLoopBars(int bars) {
        try {
            Intent intent = new Intent(this, SokoonPlaybackService.class)
                .setAction(SokoonPlaybackService.ACTION_LOOP_BARS)
                .putExtra(SokoonPlaybackService.EXTRA_LOOP_BARS, bars);
            startService(intent);
            toast("تم إرسال أمر تبديل Loop.");
        } catch (Exception e) { toast("ابدأ تشغيل مقطوعة أولًا."); }
    }

    private void showABControls() {
        if (editor == null) return;
        String[] options = {"حفظ المكس الحالي كنسخة A", "حفظ المكس الحالي كنسخة B",
            "تشغيل النسخة A", "تشغيل النسخة B", "تبديل A / B للمقارنة"};
        new AlertDialog.Builder(this)
            .setTitle("مقارنة نسختين A/B")
            .setMessage("احفظ إعدادين مختلفين للمقطوعة. المقارنة تعيد تشغيل النسخة المختارة من بدايتها.")
            .setItems(options, (dialog, which) -> {
                if (which == 0) saveMixVersion("A");
                else if (which == 1) saveMixVersion("B");
                else if (which == 2) playMixVersion("A");
                else if (which == 3) playMixVersion("B");
                else toggleMixVersion();
            })
            .setNegativeButton("إغلاق", null)
            .show();
    }

    private void saveMixVersion(String slot) {
        String raw = editor.getText().toString();
        try {
            ScoreParser.parse(raw);
            prefs.edit().putString("mix_" + slot.toLowerCase(java.util.Locale.ROOT), raw).apply();
            toast("تم حفظ النسخة " + slot + ". غيّر المكس ثم احفظ النسخة الأخرى.");
        } catch (Exception e) { toast("لا يمكن حفظ نسخة غير صالحة: " + e.getMessage()); }
    }

    private void playMixVersion(String slot) {
        String raw = prefs.getString("mix_" + slot.toLowerCase(java.util.Locale.ROOT), "");
        if (raw.isEmpty()) { toast("احفظ النسخة " + slot + " أولًا."); return; }
        editor.setText(raw);
        prefs.edit().putString("ab_last", slot).apply();
        playJson(raw, "Mix " + slot);
    }

    private void toggleMixVersion() {
        String last = prefs.getString("ab_last", "B");
        String next = "A".equals(last) ? "B" : "A";
        playMixVersion(next);
    }

    private void showTrackControls() {
        if (editor == null) return;
        try {
            JSONObject scoreRoot = new JSONObject(editor.getText().toString());
            JSONArray tracks = scoreRoot.optJSONArray("tracks");
            if (tracks == null || tracks.length() == 0) {
                toast("لا توجد مسارات لإدارتها.");
                return;
            }

            ScrollView scroll = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(dp(6), dp(8), dp(6), dp(8));
            CheckBox[] muteChecks = new CheckBox[tracks.length()];
            CheckBox[] soloChecks = new CheckBox[tracks.length()];

            for (int i = 0; i < tracks.length(); i++) {
                JSONObject track = tracks.optJSONObject(i);
                if (track == null) continue;
                String name = track.optString("name",
                    track.optString("instrument", "المسار " + (i + 1)));
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(5), dp(8), dp(5));
                row.setBackground(round(PANEL, 12));

                TextView label = text((i + 1) + ". " + name, 12, TEXT, true);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

                CheckBox mute = new CheckBox(this);
                mute.setText("كتم");
                mute.setTextColor(MUTED);
                mute.setTextSize(11);
                mute.setMinHeight(dp(44));
                mute.setChecked(track.optBoolean("mute", false));
                row.addView(mute);

                CheckBox solo = new CheckBox(this);
                solo.setText("Solo");
                solo.setTextColor(GOLD);
                solo.setTextSize(11);
                solo.setMinHeight(dp(44));
                solo.setChecked(track.optBoolean("solo", false));
                solo.setOnCheckedChangeListener((button, checked) -> {
                    if (checked) mute.setChecked(false);
                });
                mute.setOnCheckedChangeListener((button, checked) -> {
                    if (checked) solo.setChecked(false);
                });
                row.addView(solo);

                muteChecks[i] = mute;
                soloChecks[i] = solo;
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                params.bottomMargin = dp(7);
                list.addView(row, params);
            }
            scroll.addView(list);

            new AlertDialog.Builder(this)
                .setTitle("كتم وعزل المسارات")
                .setMessage("كتم يمنع المسار من العزف. Solo يعزف المسار المحدد وحده، ويمكن عزل أكثر من مسار.")
                .setView(scroll)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تطبيق", (dialog, which) -> {
                    try {
                        for (int i = 0; i < tracks.length(); i++) {
                            JSONObject track = tracks.optJSONObject(i);
                            if (track == null) continue;
                            if (muteChecks[i] != null) track.put("mute", muteChecks[i].isChecked());
                            if (soloChecks[i] != null) track.put("solo", soloChecks[i].isChecked());
                        }
                        String updated = scoreRoot.toString(2);
                        editor.setText(updated);
                        prefs.edit().putString("last_score", updated).apply();
                        if (status != null) status.setText("تم تحديث كتم وعزل المسارات. شغّل المقطوعة لسماع التغيير.");
                        toast("تم تطبيق إعدادات المسارات");
                    } catch (JSONException e) {
                        toast("تعذر حفظ إعدادات المسارات.");
                    }
                })
                .show();
        } catch (Exception e) {
            toast("افحص كود JSON أولًا قبل إدارة المسارات: " + e.getMessage());
        }
    }

    private void showInstrumentCatalog() {
        StringBuilder rows = new StringBuilder();
        rows.append("برامج General MIDI · بنك 0\\n");
        String[] gmNames = InstrumentCatalog.gmProgramNames();
        for (int i = 0; i < gmNames.length; i++) {
            rows.append(String.format(java.util.Locale.ROOT, "%03d", i))
                .append("  ·  ").append(gmNames[i]).append("\\n");
        }
        rows.append("\\nأسماء الآلات المقبولة في كود سكون\\n");
        for (String name : InstrumentCatalog.names()) {
            rows.append(name).append("   ·   ")
                .append(instrumentFamilyLabel(InstrumentCatalog.family(name))).append("\\n");
        }
        rows.append("\\nلتحديد أي صوت من بنك SF2 النشط، استخدم soundFont.bank وsoundFont.program داخل المسار. افتح كتالوج SoundFont من الإعدادات لمعرفة أرقام البنوك والبرامج الموجودة فعلًا.");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PANEL);
        TextView list = text(rows.toString(), 12, Color.WHITE, false);
        list.setTypeface(Typeface.MONOSPACE);
        list.setTextColor(Color.WHITE);
        list.setTextIsSelectable(true);
        list.setPadding(dp(14), dp(12), dp(14), dp(12));
        list.setBackgroundColor(PANEL);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("كتالوج الآلات · 128 برنامج GM")
            .setView(scroll)
            .setPositiveButton("إغلاق", null)
            .create();
        showReadableDialog(dialog);
    }

    private void showSoundFontPresetCatalog() {
        final String soundFontPath = SoundFontBank.getActivePath(this);
        if (soundFontPath == null) {
            toast("اختر مكتبة SF2 نشطة أولًا.");
            return;
        }
        if (!FluidSynthEngine.isLibraryAvailable()) {
            toast("FluidSynth غير جاهز: " + FluidSynthEngine.getLibraryDiagnostic());
            return;
        }
        toast("جارٍ قراءة جميع الأصوات الموجودة داخل مكتبتك...");
        exportExecutor.execute(() -> {
            try (FluidSynthEngine engine = new FluidSynthEngine(soundFontPath, AudioEngine.SAMPLE_RATE)) {
                String[] presets = engine.getPresetCatalog();
                StringBuilder body = new StringBuilder();
                body.append("المكتبة: ").append(new File(soundFontPath).getName()).append("\\n");
                body.append("عدد البرامج التي عثر عليها: ").append(presets.length).append("\\n\\n");
                body.append("BANK   PROGRAM   PRESET NAME\\n");
                for (String row : presets) {
                    String[] fields = row.split("\\t", 3);
                    if (fields.length != 3) continue;
                    body.append(String.format(java.util.Locale.ROOT, "%-6s %-9s %s\\n",
                        fields[0], fields[1], fields[2]));
                }
                if (presets.length == 0)
                    body.append("لم يعثر FluidSynth على برامج قابلة للعرض في هذا الملف.");
                body.append("\\nاستخدم رقم BANK ورقم PROGRAM في كود المقطوعة لتشغيل صوت محدد من المكتبة.");
                final String report = body.toString();
                runOnUiThread(() -> {
                    ScrollView scroll = new ScrollView(this);
                    scroll.setFillViewport(true);
                    scroll.setBackgroundColor(PANEL);
                    TextView contents = text(report, 11, Color.WHITE, false);
                    contents.setTypeface(Typeface.MONOSPACE);
                    contents.setTextIsSelectable(true);
                    contents.setPadding(dp(14), dp(12), dp(14), dp(12));
                    scroll.addView(contents);
                    AlertDialog dialog = new AlertDialog.Builder(this)
                        .setTitle("أصوات مكتبة SoundFont · " + presets.length)
                        .setView(scroll)
                        .setPositiveButton("إغلاق", null)
                        .setNeutralButton("نسخ القائمة", null)
                        .create();
                    showReadableDialog(dialog);
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                        ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText("SoundFont presets", report));
                            toast("تم نسخ قائمة أصوات SoundFont.");
                        }
                    });
                });
            } catch (Exception | LinkageError error) {
                String message = error.getMessage() == null ? error.toString() : error.getMessage();
                runOnUiThread(() -> toast("تعذر قراءة أصوات SF2: " + message));
            }
        });
    }

    private void testAllSoundFontPresets() {
        final String soundFontPath = SoundFontBank.getActivePath(this);
        if (soundFontPath == null) {
            toast("اختر مكتبة SF2 نشطة قبل فحص جميع الأصوات.");
            return;
        }
        if (!FluidSynthEngine.isLibraryAvailable()) {
            toast("FluidSynth غير جاهز: " + FluidSynthEngine.getLibraryDiagnostic());
            return;
        }

        LinearLayout progressBox = new LinearLayout(this);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setPadding(dp(18), dp(12), dp(18), dp(8));
        TextView progressLabel = text("جارٍ تحميل مكتبة الأصوات...", 12, TEXT, false);
        progressBox.addView(progressLabel);
        ProgressBar progress = new ProgressBar(this, null,
            android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progressBox.addView(progress, new LinearLayout.LayoutParams(-1, dp(34)));
        AlertDialog progressDialog = new AlertDialog.Builder(this)
            .setTitle("فحص أصوات SoundFont")
            .setView(progressBox)
            .setPositiveButton("إغلاق", null)
            .create();
        showReadableDialog(progressDialog);
        progressDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);

        exportExecutor.execute(() -> {
            try (FluidSynthEngine engine = new FluidSynthEngine(soundFontPath, AudioEngine.SAMPLE_RATE)) {
                String[] presets = engine.getPresetCatalog();
                int audibleCount = 0;
                int selectedCount = 0;
                int unavailableCount = 0;
                StringBuilder details = new StringBuilder();
                float[] settle = new float[1024];
                float[] rendered = new float[8192];
                int reportLines = 0;

                for (int index = 0; index < presets.length; index++) {
                    String[] fields = presets[index].split("\\t", 3);
                    if (fields.length != 3) continue;
                    int bank;
                    int program;
                    try {
                        bank = Integer.parseInt(fields[0]);
                        program = Integer.parseInt(fields[1]);
                    } catch (NumberFormatException malformed) {
                        continue;
                    }

                    int channel = bank == 128 ? 9 : 0;
                    int[] keys = bank == 128
                        ? new int[]{36, 38, 42, 46, 49, 51, 54, 56, 60, 62, 64, 67}
                        : new int[]{48, 60, 72, 84};
                    boolean selectedPreset = false;
                    boolean producedSignal = false;

                    for (int key : keys) {
                        engine.allSoundsOff();
                        engine.render(settle, settle.length / 2);
                        boolean started = engine.noteOn(channel, bank, program, key,
                            105, 0.9f, 0f, 0f, 0f);
                        if (!started) continue;
                        selectedPreset = true;
                        engine.render(rendered, rendered.length / 2);
                        float peak = 0f;
                        for (float sample : rendered)
                            peak = Math.max(peak, Math.abs(sample));
                        engine.noteOff(channel, key);
                        engine.allSoundsOff();
                        if (peak > 0.00001f) {
                            producedSignal = true;
                            break;
                        }
                    }

                    String line;
                    if (producedSignal) {
                        audibleCount++;
                        line = "✓ يصدر صوتًا";
                    } else if (selectedPreset) {
                        selectedCount++;
                        line = "⚠ البرنامج موجود لكن لم تظهر إشارة في نغمات الاختبار";
                    } else {
                        unavailableCount++;
                        line = "✕ تعذر اختيار البرنامج";
                    }
                    if (reportLines < 160) {
                        details.append(fields[0]).append("/").append(fields[1])
                            .append(" · ").append(fields[2]).append(" · ")
                            .append(line).append("\\n");
                        reportLines++;
                    }

                    if ((index + 1) % 4 == 0 || index + 1 == presets.length) {
                        final int done = index + 1;
                        final int total = Math.max(1, presets.length);
                        runOnUiThread(() -> {
                            if (!progressDialog.isShowing()) return;
                            progress.setProgress(Math.round(done * 100f / total));
                            progressLabel.setText("تم فحص " + done + " من " + total + " برنامج صوتي...");
                        });
                    }
                }

                final int audible = audibleCount;
                final int selected = selectedCount;
                final int unavailable = unavailableCount;
                final int total = presets.length;
                final String result = "المكتبة: " + new File(soundFontPath).getName() +
                    "\\nإجمالي البرامج المقروءة: " + total +
                    "\\nبرامج أصدرت صوتًا فعليًا: " + audible +
                    "\\nبرامج تم اختيارها دون إشارة واضحة: " + selected +
                    "\\nبرامج تعذر اختيارها: " + unavailable +
                    "\\n\\nتفاصيل أول 160 برنامجًا:\\n" + details +
                    (total > 160 ? "\\nتم اختصار التفاصيل المعروضة لتناسب الهاتف؛ عدد البرامج الكلي أعلاه." : "");
                runOnUiThread(() -> {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    showPresetAuditReport(result, audible, total);
                });
            } catch (Exception | LinkageError error) {
                String message = error.getMessage() == null ? error.toString() : error.getMessage();
                runOnUiThread(() -> {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    toast("تعذر فحص المكتبة: " + message);
                });
            }
        });
    }

    private void showPresetAuditReport(String report, int audible, int total) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PANEL);
        TextView contents = text(report, 11, Color.WHITE, false);
        contents.setTypeface(Typeface.MONOSPACE);
        contents.setTextIsSelectable(true);
        contents.setPadding(dp(14), dp(12), dp(14), dp(12));
        scroll.addView(contents);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("نتيجة فحص الأصوات · " + audible + "/" + total)
            .setView(scroll)
            .setPositiveButton("إغلاق", null)
            .setNeutralButton("نسخ التقرير", null)
            .create();
        showReadableDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("SoundFont audit", report));
                toast("تم نسخ تقرير فحص مكتبة الأصوات.");
            }
        });
    }

    private String instrumentFamilyLabel(int family) {
        switch (family) {
            case 1: return "بيانو";
            case 2: return "وتريات قوسية";
            case 3: return "فلوت وصفير";
            case 4: return "أجراس وآلات مطروقة";
            case 5: return "نفخ خشبي";
            case 6: return "باس";
            case 7: return "أورغن وخلفيات";
            case 8: return "وترية بالنقر";
            case 9: return "نحاسيات";
            case 10: return "سينث إلكتروني";
            case 11: return "مفاتيح كهربائية";
            case 12: return "آلات حرة الريشة";
            case 15: return "أصوات وكورال";
            case 20: return "إيقاع وطبول";
            default: return "صوت مركّب";
        }
    }

    private void showLibrary() {
        add(text("مكتبتي", 21, TEXT, true), 0, 4);
        add(text("المقطوعات التي تحفظها هنا تبقى على هاتفك.", 12, MUTED, false), 0, 14);
        JSONArray items = readLibrary();
        if (items.length() == 0) {
            LinearLayout empty = card();
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(15), dp(28), dp(15), dp(28));
            empty.addView(text("♫", 38, GOLD, true));
            empty.addView(text("مكتبتك ما زالت فارغة", 16, TEXT, true));
            empty.addView(text("افتح محرر الأكواد واحفظ أول مقطوعة.", 12, MUTED, false));
            add(empty, 0, 12);
            add(actionButton("إنشاء مقطوعة", PURPLE, v -> showTab(1)), 0, 8);
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            final String name = item.optString("name", "مقطوعة");
            final String json = item.optString("json", "");
            LinearLayout tile = card();
            tile.setPadding(dp(13), dp(12), dp(13), dp(12));
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(text("♫", 25, GOLD, true), new LinearLayout.LayoutParams(dp(42), -2));
            LinearLayout names = new LinearLayout(this);
            names.setOrientation(LinearLayout.VERTICAL);
            names.addView(text(name, 14, TEXT, true));
            names.addView(text("مقطوعة محفوظة · أكواد JSON", 10, MUTED, false));
            top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            tile.addView(top);
            LinearLayout actions = new LinearLayout(this);
            actions.addView(actionButton("فتح", PANEL_2, v -> { showTab(1); if (editor != null) editor.setText(json); }), new LinearLayout.LayoutParams(0, dp(42), 1));
            actions.addView(space(6));
            actions.addView(actionButton("تشغيل", PURPLE, v -> playJson(json, name)), new LinearLayout.LayoutParams(0, dp(42), 1));
            actions.addView(space(6));
            actions.addView(actionButton("حذف", Color.rgb(94, 39, 58), v -> deleteLibraryItem(name, json)), new LinearLayout.LayoutParams(0, dp(42), 1));
            tile.addView(actions);
            add(tile, 0, 10);
        }
    }

    private void showThirdPartyLicenses() {
        try (InputStream noticeInput = getAssets().open("licenses/THIRD_PARTY_NOTICES.txt");
             ByteArrayOutputStream noticeOutput = new ByteArrayOutputStream();
             InputStream licenseInput = getAssets().open("licenses/FluidSynth-LGPL-2.1.txt");
             ByteArrayOutputStream licenseOutput = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = noticeInput.read(buffer)) != -1) noticeOutput.write(buffer, 0, count);
            while ((count = licenseInput.read(buffer)) != -1) licenseOutput.write(buffer, 0, count);

            String content = noticeOutput.toString("UTF-8") +
                "\n\n---------------- LGPL-2.1 ----------------\n\n" +
                licenseOutput.toString("UTF-8");
            TextView licenseText = text(content, 11, Color.WHITE, false);
            licenseText.setTextColor(Color.WHITE);
            licenseText.setPadding(dp(14), dp(12), dp(14), dp(12));
            licenseText.setTextIsSelectable(true);
            licenseText.setBackgroundColor(PANEL);
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(true);
            scroll.setBackgroundColor(PANEL);
            scroll.addView(licenseText);
            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("التراخيص والمصادر المفتوحة")
                .setView(scroll)
                .setPositiveButton("إغلاق", null)
                .create();
            showReadableDialog(dialog);
        } catch (Exception error) {
            toast("تعذر فتح ملفات التراخيص.");
        }
    }

    private void showAiMusicGuide() {
        try (InputStream input = getAssets().open("AI_MUSIC_PROMPT_AR.txt");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            String guide = output.toString("UTF-8");

            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(14), dp(8), dp(14), dp(4));
            panel.addView(text("اكتب فكرتك بحرية: النوع الموسيقي، الشعور، القصة، الآلات، المدة أو أي تفاصيل أخرى. لا توجد قوالب مفروضة.",
                12, MUTED, false));
            EditText request = new EditText(this);
            request.setTextColor(TEXT);
            request.setHintTextColor(MUTED);
            request.setHint("مثال: أريد راب حزين يتدرج إلى ذروة قوية، مع عود وبيانو وطبول...");
            request.setTextSize(13);
            request.setGravity(Gravity.TOP | Gravity.RIGHT);
            request.setTextDirection(View.TEXT_DIRECTION_RTL);
            request.setSingleLine(false);
            request.setMinLines(4);
            request.setMaxLines(7);
            request.setPadding(dp(12), dp(12), dp(12), dp(12));
            request.setBackground(round(Color.rgb(10, 14, 25), 15));
            request.setText(prefs.getString("last_ai_music_request", ""));
            LinearLayout.LayoutParams requestParams = new LinearLayout.LayoutParams(-1, -2);
            requestParams.topMargin = dp(9);
            panel.addView(request, requestParams);
            panel.addView(space(8));
            panel.addView(text("سيتم نسخ الدليل المختصر مع طلبك في نص واحد جاهز للصقه في أي نموذج ذكاء اصطناعي.",
                11, GREEN, false));
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(true);
            scroll.addView(panel);

            AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("مساعد تأليف سكون")
                .setView(scroll)
                .setPositiveButton("نسخ الدليل + طلبي", null)
                .setNegativeButton("إغلاق", null)
                .create();
            showReadableDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String userRequest = request.getText().toString().trim();
                prefs.edit().putString("last_ai_music_request", userRequest).apply();
                String combined = guide;
                if (!userRequest.isEmpty())
                    combined += "\\n\\nطلب المستخدم للمقطوعة:\\n" + userRequest +
                        "\\n\\nنفّذ هذا الطلب بحرية، مع الالتزام بصيغة JSON المدعومة في الدليل.";
                ClipboardManager clipboard =
                    (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText(
                        "دليل سكون وطلب المقطوعة", combined));
                    toast("تم نسخ الدليل وطلبك. الصقهما في نموذج الذكاء الاصطناعي.");
                } else {
                    toast("تعذر فتح الحافظة على هذا الهاتف.");
                }
            });
        } catch (Exception error) {
            toast("تعذر فتح دليل الذكاء الاصطناعي المرفق بالتطبيق.");
        }
    }

    private void showReadableDialog(AlertDialog dialog) {
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(PANEL));
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        if (titleId != 0) {
            TextView title = dialog.findViewById(titleId);
            if (title != null) title.setTextColor(Color.WHITE);
        }
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) message.setTextColor(Color.WHITE);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (positive != null) positive.setTextColor(GOLD);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (negative != null) negative.setTextColor(GOLD);
        Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neutral != null) neutral.setTextColor(GOLD);
    }

    private void openRecommendedSoundFontSource() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RECOMMENDED_SF2_SOURCE))); }
        catch (Exception e) { toast("تعذر فتح صفحة مصدر المكتبة."); }
    }

    private void showSettings() {
        add(text("الإعدادات", 23, TEXT, true), 0, 4);
        add(text("اضبط الصوت والمحركات ومكتبات الآلات من مكان واحد.", 12, MUTED, false), 0, 13);

        boolean soundFontOnlyMode = prefs.getBoolean("soundfont_only_mode", false);
        boolean soundFontEnabled = prefs.getBoolean("soundfont_enabled", soundFontOnlyMode);
        int selectedMode = !soundFontEnabled ? 0 : (soundFontOnlyMode ? 2 : 1);
        String[] modeNames = {
            "محرك سكون الداخلي",
            "FluidSynth مع التوافق",
            "SoundFont فقط"
        };
        String activeName = SoundFontBank.getActiveName(this);
        String activePath = SoundFontBank.getActivePath(this);
        File activeFile = activePath == null ? null : new File(activePath);

        LinearLayout overview = card();
        overview.setPadding(dp(15), dp(14), dp(15), dp(14));
        overview.addView(text("حالة إعداداتك", 13, GOLD, true));
        TextView currentMode = text(modeNames[selectedMode], 18, TEXT, true);
        overview.addView(currentMode);
        overview.addView(text(activeFile != null && activeFile.isFile()
            ? "المكتبة النشطة: " + activeName + " · " +
                String.format(java.util.Locale.ROOT, "%.1f MB", activeFile.length() / 1048576.0)
            : "لا توجد مكتبة SoundFont نشطة حاليًا.", 11, MUTED, false));
        overview.addView(text("سيتم تطبيق اختيار المحرك عند تشغيل المقطوعة التالية.",
            11, GREEN, false));
        add(overview, 0, 11);

        LinearLayout volumeBox = card();
        volumeBox.setPadding(dp(15), dp(14), dp(15), dp(14));
        volumeBox.addView(text("مستوى الصوت", 15, TEXT, true));
        volumeBox.addView(text("تحكم في مستوى صوت المقطوعة أثناء التشغيل والتصدير.", 11, MUTED, false));
        SeekBar volumeSeek = new SeekBar(this);
        volumeSeek.setMax(100);
        volumeSeek.setProgress(prefs.getInt("volume", 78));
        volumeSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        volumeSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        volumeBox.addView(volumeSeek, new LinearLayout.LayoutParams(-1, dp(42)));
        TextView volumeValue = text(volumeSeek.getProgress() + "%", 13, GOLD, true);
        volumeValue.setGravity(Gravity.CENTER);
        volumeBox.addView(volumeValue);
        volumeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seek, int value, boolean user) {
                volumeValue.setText(value + "%");
                if (user) {
                    prefs.edit().putInt("volume", value).apply();
                    sendAction(SokoonPlaybackService.ACTION_VOLUME, value / 100f);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seek) {}
            @Override public void onStopTrackingTouch(SeekBar seek) {}
        });
        add(volumeBox, 0, 10);

        LinearLayout performanceBox = card();
        performanceBox.setPadding(dp(15), dp(14), dp(15), dp(14));
        performanceBox.addView(text("الأداء والطبقة", 15, TEXT, true));
        performanceBox.addView(text("غيّر قوة التعبير أو ارفع وخفّض طبقة المقطوعة دون تعديل JSON.",
            11, MUTED, false));

        TextView energyTitle = text("قوة الأداء · " + prefs.getInt("energy", 75) + "%",
            12, GOLD, true);
        performanceBox.addView(energyTitle);
        SeekBar energySeek = new SeekBar(this);
        energySeek.setMax(100);
        energySeek.setProgress(prefs.getInt("energy", 75));
        energySeek.setProgressTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        energySeek.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        performanceBox.addView(energySeek, new LinearLayout.LayoutParams(-1, dp(42)));
        energySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seek, int value, boolean user) {
                energyTitle.setText("قوة الأداء · " + value + "%");
                if (user) {
                    prefs.edit().putInt("energy", value).apply();
                    sendAction(SokoonPlaybackService.ACTION_ENERGY, value / 100f);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seek) {}
            @Override public void onStopTrackingTouch(SeekBar seek) {}
        });

        int savedTranspose = prefs.getInt("live_transpose", 0);
        TextView transposeTitle = text("طبقة الصوت · " +
            (savedTranspose > 0 ? "+" : "") + savedTranspose + " نصف نغمة",
            12, GOLD, true);
        performanceBox.addView(space(5));
        performanceBox.addView(transposeTitle);
        SeekBar transposeSeek = new SeekBar(this);
        transposeSeek.setMax(48);
        transposeSeek.setProgress(Math.max(0, Math.min(48, savedTranspose + 24)));
        transposeSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        transposeSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        performanceBox.addView(transposeSeek, new LinearLayout.LayoutParams(-1, dp(42)));
        transposeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seek, int progress, boolean user) {
                int value = progress - 24;
                transposeTitle.setText("طبقة الصوت · " +
                    (value > 0 ? "+" : "") + value + " نصف نغمة");
                if (user) {
                    prefs.edit().putInt("live_transpose", value).apply();
                    sendAction(SokoonPlaybackService.ACTION_TRANSPOSE, (float)value);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seek) {}
            @Override public void onStopTrackingTouch(SeekBar seek) {}
        });
        add(performanceBox, 0, 10);

        LinearLayout engineBox = card();
        engineBox.setPadding(dp(15), dp(14), dp(15), dp(14));
        engineBox.addView(text("اختيار محرك الصوت", 16, GOLD, true));
        engineBox.addView(text("اختر وضعًا واضحًا. الوضع التوافقي هو الأنسب لمعظم المقطوعات؛ لأنه يستخدم مكتبة SF2 عند دعم الآلة، ويكمل البقية بالمحرك الداخلي.",
            11, MUTED, false));
        addEngineModeOption(engineBox, "المحرك الداخلي فقط",
            "يستخدم أصوات سكون الداخلية دون تحميل مكتبة خارجية.", 0, selectedMode);
        addEngineModeOption(engineBox, "FluidSynth مع التوافق الداخلي",
            "يستخدم SoundFont للآلات المتوافقة ويكمل الآلات أو المؤثرات غير المدعومة.", 1, selectedMode);
        addEngineModeOption(engineBox, "SoundFont فقط",
            "لا يسمح بالرجوع للمحرك الداخلي؛ وقد يرفض أي مقطوعة تحتوي عناصر غير مدعومة.", 2, selectedMode);
        add(engineBox, 0, 10);

        LinearLayout libraryBox = card();
        libraryBox.setPadding(dp(15), dp(14), dp(15), dp(14));
        libraryBox.addView(text("مكتبات الآلات الواقعية", 16, GOLD, true));
        ArrayList<File> installedSoundFonts = SoundFontBank.list(this);
        long installedBytes = 0L;
        for (File bank : installedSoundFonts) installedBytes += bank.length();
        libraryBox.addView(text("المكتبة النشطة: " + activeName, 13, TEXT, true));
        libraryBox.addView(text("المكتبات المثبتة: " + installedSoundFonts.size() +
            " · المساحة المستخدمة: " +
            String.format(java.util.Locale.ROOT, "%.1f MB", installedBytes / 1048576.0),
            11, MUTED, false));
        boolean nativeReady = FluidSynthEngine.isLibraryAvailable();
        libraryBox.addView(text(nativeReady
            ? "حالة FluidSynth: جاهز للعمل على هذا الجهاز."
            : "حالة FluidSynth: غير جاهز · " + FluidSynthEngine.getLibraryDiagnostic(),
            11, nativeReady ? GREEN : RED, false));
        libraryBox.addView(text("استورد ملفًا بصيغة SF2. إذا كان داخل ZIP ففك ضغطه أولًا. الحد 64 MB لكل مكتبة و128 MB لإجمالي المكتبات.",
            11, MUTED, false));

        LinearLayout libraryRowOne = new LinearLayout(this);
        libraryRowOne.setOrientation(LinearLayout.HORIZONTAL);
        libraryRowOne.addView(actionButton("استخدام المكتبة الموجودة", PANEL_2,
            v -> useExistingSoundFont()), new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryRowOne.addView(space(7));
        libraryRowOne.addView(actionButton("＋ استيراد SF2", PURPLE,
            v -> importSoundFontFile()), new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryBox.addView(space(7));
        libraryBox.addView(libraryRowOne);

        LinearLayout libraryRowTwo = new LinearLayout(this);
        libraryRowTwo.setOrientation(LinearLayout.HORIZONTAL);
        libraryRowTwo.addView(actionButton("تنزيل بنك أصوات", PANEL_2,
            v -> confirmRecommendedSoundFontDownload()),
            new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryRowTwo.addView(space(7));
        libraryRowTwo.addView(actionButton("إدارة المكتبات", PANEL_2,
            v -> showSoundFontManager()), new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryBox.addView(space(7));
        libraryBox.addView(libraryRowTwo);

        LinearLayout libraryRowThree = new LinearLayout(this);
        libraryRowThree.setOrientation(LinearLayout.HORIZONTAL);
        libraryRowThree.addView(actionButton("عرض كل أصوات المكتبة", PANEL_2,
            v -> showSoundFontPresetCatalog()), new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryRowThree.addView(space(7));
        libraryRowThree.addView(actionButton("فحص كل الأصوات", GOLD,
            v -> testAllSoundFontPresets()), new LinearLayout.LayoutParams(0, dp(48), 1));
        libraryBox.addView(space(7));
        libraryBox.addView(libraryRowThree);

        libraryBox.addView(space(7));
        libraryBox.addView(actionButton("اختبار بيانو FluidSynth الأساسي",
            PANEL_2, v -> testSoundFontEngine()), new LinearLayout.LayoutParams(-1, dp(46)));
        libraryBox.addView(space(7));
        libraryBox.addView(actionButton("فتح مقطوعة اختبار الآلات والإيقاع",
            PANEL_2, v -> {
                showTab(1);
                loadSoundFontDemo();
            }), new LinearLayout.LayoutParams(-1, dp(46)));
        add(libraryBox, 0, 10);

        LinearLayout moreBox = card();
        moreBox.setPadding(dp(15), dp(14), dp(15), dp(14));
        moreBox.addView(text("المساعدة ومعلومات التطبيق", 15, GOLD, true));
        moreBox.addView(actionButton("تعليمات إنشاء المقطوعات بالذكاء الاصطناعي",
            PANEL_2, v -> showAiMusicGuide()), new LinearLayout.LayoutParams(-1, dp(46)));
        moreBox.addView(space(7));
        moreBox.addView(actionButton("التراخيص والمصادر المفتوحة",
            PANEL_2, v -> showThirdPartyLicenses()), new LinearLayout.LayoutParams(-1, dp(46)));
        moreBox.addView(space(8));
        moreBox.addView(text("سكون · استوديو المقطوعات الصوتية",
            12, TEXT, true));
        moreBox.addView(text("كتالوج GM يتيح 128 برنامجًا قياسيًا، وكتالوج SoundFont يقرأ أسماء البنوك والبرامج الموجودة داخل ملفك الفعلي. قد تختلف الأصوات بحسب محتوى كل مكتبة.",
            11, MUTED, false));
        add(moreBox, 0, 12);
    }

    private void addEngineModeOption(LinearLayout parent, String title,
                                    String description, int mode, int selectedMode) {
        boolean selected = mode == selectedMode;
        LinearLayout option = new LinearLayout(this);
        option.setOrientation(LinearLayout.HORIZONTAL);
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        option.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable background = round(selected
            ? Color.rgb(43, 42, 76) : PANEL_2, 17);
        background.setStroke(dp(1), selected ? PURPLE : Color.rgb(48, 57, 78));
        option.setBackground(background);

        TextView mark = text(selected ? "✓" : "○", 21,
            selected ? GOLD : MUTED, true);
        mark.setGravity(Gravity.CENTER);
        option.addView(mark, new LinearLayout.LayoutParams(dp(34), -1));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(title, 13, selected ? TEXT : TEXT, true));
        labels.addView(text(description, 10, MUTED, false));
        option.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        option.setContentDescription(title + ". " + description +
            (selected ? ". محدد حاليًا" : ". اضغط لاختياره"));
        option.setClickable(true);
        option.setFocusable(true);
        option.setMinimumHeight(dp(64));
        option.setOnClickListener(v -> setSoundFontMode(mode));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(7);
        parent.addView(option, params);
    }

    private void setSoundFontMode(int mode) {
        if (mode < 0 || mode > 2) return;
        if (mode != 0) {
            if (!FluidSynthEngine.isLibraryAvailable()) {
                toast("محرك FluidSynth غير جاهز: " +
                    FluidSynthEngine.getLibraryDiagnostic());
                return;
            }
            if (SoundFontBank.getActivePath(this) == null) {
                toast("استورد مكتبة SF2 واخترها كمكتبة نشطة أولًا.");
                return;
            }
        }

        String description;
        SharedPreferences.Editor edit = prefs.edit()
            .putBoolean("soundfont_choice_made", true);
        if (mode == 0) {
            description = "سيعمل محرك سكون الداخلي فقط في التشغيل التالي.";
            edit.putBoolean("soundfont_enabled", false)
                .putBoolean("soundfont_only_mode", false);
        } else if (mode == 1) {
            description = "سيعمل FluidSynth مع التوافق الداخلي في التشغيل التالي.";
            edit.putBoolean("soundfont_enabled", true)
                .putBoolean("soundfont_only_mode", false);
        } else {
            description = "سيعمل SoundFont فقط دون المحرك الداخلي في التشغيل التالي.";
            edit.putBoolean("soundfont_enabled", true)
                .putBoolean("soundfont_only_mode", true);
        }
        edit.putString("last_engine_status", description).apply();
        toast(description);
        showTab(3);
    }

    private void testSoundFontEngine() {
        final String soundFontPath = SoundFontBank.getActivePath(this);
        if (soundFontPath == null) {
            toast("استورد مكتبة SF2 واجعلها المكتبة النشطة أولًا.");
            return;
        }
        if (!FluidSynthEngine.isLibraryAvailable()) {
            String message = "تعذر تحميل المكتبات الأصلية: " +
                FluidSynthEngine.getLibraryDiagnostic();
            prefs.edit().putString("last_engine_status", message).apply();
            toast(message);
            showTab(3);
            return;
        }

        toast("جارٍ اختبار FluidSynth وتحميل بنك الأصوات...");
        exportExecutor.execute(() -> {
            String result;
            try (FluidSynthEngine test = new FluidSynthEngine(
                    soundFontPath, AudioEngine.SAMPLE_RATE)) {
                // General MIDI program 0 (Acoustic Grand Piano), middle A.
                boolean started = test.noteOn(0, 0, 0, 69, 100,
                    0.75f, 0.0f, 0.08f, 0.08f);
                if (!started) {
                    throw new IllegalStateException(
                        "تم تحميل SF2، لكن البنك 0 والبرنامج 0 غير متاحين فيه. جرّب بنكًا عامًا متوافقًا مع GM.");
                }

                float[] samples = new float[8192];
                test.render(samples, 4096);
                test.noteOff(0, 69);
                float peak = 0f;
                for (float sample : samples)
                    peak = Math.max(peak, Math.abs(sample));

                if (peak < 0.00005f) {
                    throw new IllegalStateException(
                        "تم تحميل الملف، لكن لم تخرج عينات صوتية من الاختبار. افحص سلامة بنك SF2 وتوافقه.");
                }
                result = "نجح الاختبار: تم تحميل " +
                    new File(soundFontPath).getName() +
                    " وتشغيل نغمة فعلية عبر FluidSynth. مستوى الإشارة: " +
                    String.format(java.util.Locale.ROOT, "%.4f", peak);
            } catch (Exception | LinkageError error) {
                String detail = error.getMessage() == null
                    ? error.toString() : error.getMessage();
                result = "فشل اختبار FluidSynth: " + detail;
            }

            final String finalResult = result;
            runOnUiThread(() -> {
                prefs.edit().putString("last_engine_status", finalResult).apply();
                toast(finalResult);
                if (selectedTab == 3) showTab(3);
            });
        });
    }

    private void validateEditor() {
        if (editor == null) return;
        final String raw = editor.getText().toString();
        if (status != null) status.setText("جارٍ فحص الكود...");
        parserExecutor.execute(() -> {
            try {
                ScoreParser.Score score = ScoreParser.parse(raw);
                SampleWavBank.preload(score.events, AudioEngine.SAMPLE_RATE);
                runOnUiThread(() -> {
                    currentScoreTitle = score.title;
                    if (status != null) status.setText("الكود سليم ✓ · " + score.events.size() + " نغمة · " +
                        Math.round(score.durationSeconds) + " ثانية");
                    toast("الكود سليم وجاهز للتشغيل");
                    prefs.edit().putString("last_score", raw).apply();
                });
            } catch (Exception e) {
                runOnUiThread(() -> { if (status != null) status.setText("خطأ: " + e.getMessage()); toast(e.getMessage()); });
            }
        });
    }

    private void playScore() {
        if (editor == null) {
            String raw = prefs.getString("last_score", "");
            if (raw.trim().isEmpty()) { toast("لا توجد مقطوعة. افتح المحرّر والصق كودًا أولًا."); showTab(1); return; }
            playJson(raw, "مقطوعة سكون");
            return;
        }
        playJson(editor.getText().toString(), "مقطوعة جديدة");
    }

    private void playJson(String raw, String fallbackName) {
        if (status != null) status.setText("جارٍ تجهيز الصوت...");
        parserExecutor.execute(() -> {
            try {
                ScoreParser.Score parsed = ScoreParser.parse(raw);
                SampleWavBank.preload(parsed.events, AudioEngine.SAMPLE_RATE);
                prefs.edit().putString("last_score", raw).apply();
                runOnUiThread(() -> {
                    currentScoreTitle = parsed.title.isEmpty() ? fallbackName : parsed.title;
                    Intent intent = new Intent(this, SokoonPlaybackService.class)
                        .setAction(SokoonPlaybackService.ACTION_PLAY)
                        .putExtra(SokoonPlaybackService.EXTRA_SCORE, raw)
                        .putExtra(SokoonPlaybackService.EXTRA_VOLUME, prefs.getInt("volume", 78) / 100f)
                        .putExtra(SokoonPlaybackService.EXTRA_ENERGY, prefs.getInt("energy", 75) / 100f)
                        .putExtra(SokoonPlaybackService.EXTRA_TRANSPOSE, (float)prefs.getInt("live_transpose", 0));
                    startPlaybackService(intent);
                    toast("بدأ تشغيل: " + currentScoreTitle);
                    if (selectedTab == 0 && currentTitle != null) currentTitle.setText(currentScoreTitle);
                    if (status != null) status.setText("يعزف الآن: " + currentScoreTitle);
                });
            } catch (Exception e) {
                runOnUiThread(() -> { if (status != null) status.setText("لم يتم التشغيل: " + e.getMessage()); toast(e.getMessage()); });
            }
        });
    }

    private void toggleVocalTake() {
        if (countInRunning) {
            countInHandler.removeCallbacksAndMessages(null);
            countInRunning = false;
            if (countInTone != null) { countInTone.release(); countInTone = null; }
            toast("تم إلغاء العدّ التمهيدي.");
            return;
        }
        if (micRecorder != null && micRecorder.isRecording()) {
            micRecorder.stop();
            toast("جارٍ إنهاء التسجيل وحفظ المقطع الصوتي...");
            return;
        }
        if (editor == null) { toast("افتح محرر الأكواد أولًا."); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestMicPermissions();
            return;
        }
        if (Build.VERSION.SDK_INT < 29 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestMicPermissions();
            return;
        }
        beginCountIn();
    }

    private void requestMicPermissions() {
        pendingMicPermission = true;
        if (Build.VERSION.SDK_INT < 29) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO,
                Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_MIC_RECORD);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC_RECORD);
        }
    }

    private void beginCountIn() {
        final int bpm;
        try { bpm = ScoreParser.parse(editor.getText().toString()).bpm; }
        catch (Exception e) { toast("افحص المقطوعة قبل التسجيل: " + e.getMessage()); return; }
        final long interval = Math.max(150L, 60000L / bpm);
        countInRunning = true;
        countInTone = new ToneGenerator(AudioManager.STREAM_MUSIC, 75);
        toast("استعد للتسجيل: أربع نبضات.");
        for (int beat = 0; beat < 4; beat++) {
            final int tick = beat;
            countInHandler.postDelayed(() -> {
                if (!countInRunning || countInTone == null) return;
                countInTone.startTone(tick == 0 ? ToneGenerator.TONE_PROP_ACK : ToneGenerator.TONE_PROP_BEEP, 75);
            }, beat * interval);
        }
        countInHandler.postDelayed(() -> {
            if (!countInRunning) return;
            countInRunning = false;
            if (countInTone != null) { countInTone.release(); countInTone = null; }
            beginMicTake();
        }, 4L * interval);
    }

    private void beginMicTake() {
        if (micRecorder != null && micRecorder.isRecording()) { toast("يوجد تسجيل يعمل بالفعل."); return; }
        String title = "Sokoon_Take_" + System.currentTimeMillis();
        micRecorder = new MicTakeRecorder();
        try {
            micRecorder.start(getApplicationContext(), title, new MicTakeRecorder.Listener() {
                @Override public void onSaved(String message) {
                    runOnUiThread(() -> { toast(message); if (status != null) status.setText(message); });
                }
                @Override public void onError(String message) {
                    runOnUiThread(() -> { toast(message); if (status != null) status.setText(message); });
                }
            });
            playJson(editor.getText().toString(), "مرافقة صوتية");
            if (status != null) status.setText("جارٍ تسجيل صوتك فوق الإيقاع. اضغط زر التسجيل مرة أخرى للإيقاف.");
            toast("بدأ التسجيل. الميكروفون يعمل حتى تضغط إيقاف التسجيل.");
        } catch (Exception e) { toast("تعذر بدء التسجيل: " + e.getMessage()); }
    }

    private void startPlaybackService(Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
    }

    private void sendAction(String action, Float value) {
        Intent intent = new Intent(this, SokoonPlaybackService.class).setAction(action);
        if (value != null) {
            if (SokoonPlaybackService.ACTION_ENERGY.equals(action))
                intent.putExtra(SokoonPlaybackService.EXTRA_ENERGY, value);
            else if (SokoonPlaybackService.ACTION_TRANSPOSE.equals(action))
                intent.putExtra(SokoonPlaybackService.EXTRA_TRANSPOSE, value);
            else
                intent.putExtra(SokoonPlaybackService.EXTRA_VOLUME, value);
        }
        try {
            if (SokoonPlaybackService.ACTION_STOP.equals(action)) {
                stopService(new Intent(this, SokoonPlaybackService.class));
            } else {
                startService(intent);
            }
        } catch (Exception e) { toast("افتح مقطوعة أولًا لبدء المشغّل."); }
    }

    private void exportWavDialog() {
        if (editor == null) return;
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("اسم الملف الصوتي");
        name.setTextColor(TEXT);
        name.setHintTextColor(MUTED);
        name.setText("مقطوعة سكون");
        new AlertDialog.Builder(this)
            .setTitle("تصدير المقطوعة إلى WAV")
            .setMessage("سيُنشأ ملف WAV بجودة خفيفة 22.05 kHz ثم يُحفظ في Music/Sokoon ويُفهرس في مكتبة الموسيقى. الحجم التقريبي 5 ميبيبايت لكل دقيقة.")
            .setView(name)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("بدء التحويل", (d, w) -> {
                pendingExportName = name.getText().toString().trim();
                if (pendingExportName.isEmpty()) pendingExportName = "مقطوعة سكون";
                if (Build.VERSION.SDK_INT < 29 && Build.VERSION.SDK_INT >= 23 &&
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_WRITE_MUSIC);
                } else {
                    startWavExport(pendingExportName);
                }
            }).show();
    }

    private void startWavExport(String fileName) {
        if (editor == null) return;
        final String raw = editor.getText().toString();
        if (status != null) status.setText("جارٍ تجهيز التحويل...");
        exportExecutor.execute(() -> {
            try {
                ScoreParser.Score score = ScoreParser.parse(raw);
                String result = WavExporter.exportToMusic(getApplicationContext(), score, fileName,
                    prefs.getInt("volume", 78) / 100f,
                    prefs.getInt("energy", 75) / 100f,
                    prefs.getInt("live_transpose", 0),
                    percent -> runOnUiThread(() -> {
                        if (status != null) status.setText("تحويل الصوت إلى WAV: " + percent + "%");
                    }));
                runOnUiThread(() -> {
                    if (status != null) status.setText(result);
                    toast(result);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (status != null) status.setText("تعذر التصدير: " + e.getMessage());
                    toast("تعذر التصدير: " + e.getMessage());
                });
            }
        });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_WRITE_MUSIC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startWavExport(pendingExportName);
            } else {
                toast("لم تمنح إذن التخزين؛ لم يتم حفظ الملف.");
            }
        } else if (requestCode == REQUEST_MIC_RECORD) {
            boolean micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean storageGranted = Build.VERSION.SDK_INT >= 29 ||
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            if (pendingMicPermission && micGranted && storageGranted) beginCountIn();
            else if (pendingMicPermission) toast("يلزم السماح للميكروفون والتخزين لحفظ التسجيل.");
            pendingMicPermission = false;
        }
    }

    private void saveScoreDialog() {
        if (editor == null) return;
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("اسم المقطوعة");
        name.setTextColor(TEXT);
        name.setHintTextColor(MUTED);
        name.setText("مقطوعة جديدة");
        new AlertDialog.Builder(this)
            .setTitle("حفظ في المكتبة")
            .setView(name)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ", (d, w) -> {
                String json = editor.getText().toString();
                try { ScoreParser.Score parsed = ScoreParser.parse(json); saveLibraryItem(name.getText().toString().trim(), json, parsed.title); }
                catch (Exception e) { toast("افحص الكود أولًا: " + e.getMessage()); }
            }).show();
    }

    private JSONArray readLibrary() {
        try { return new JSONArray(prefs.getString("library", "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    private void saveLibraryItem(String name, String json, String title) {
        JSONArray old = readLibrary();
        JSONArray updated = new JSONArray();
        try {
            for (int i = 0; i < old.length(); i++) {
                JSONObject item = old.optJSONObject(i);
                if (item != null && !item.optString("json").equals(json)) updated.put(item);
            }
            JSONObject added = new JSONObject();
            added.put("name", name.isEmpty() ? title : name);
            added.put("json", json);
            updated.put(added);
            prefs.edit().putString("library", updated.toString()).apply();
            toast("تم حفظ المقطوعة في مكتبتك");
            showTab(2);
        } catch (JSONException e) { toast("تعذر حفظ المقطوعة."); }
    }

    private void deleteLibraryItem(String name, String json) {
        JSONArray old = readLibrary();
        JSONArray updated = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item != null && !(item.optString("name").equals(name) && item.optString("json").equals(json))) updated.put(item);
        }
        prefs.edit().putString("library", updated.toString()).apply();
        showTab(2);
        toast("تم حذف المقطوعة");
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackground(round(PANEL, 21));
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setIncludeFontPadding(true);
        return view;
    }

    private Button actionButton(String label, int color, View.OnClickListener click) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setTextColor((color == GOLD || color == PURPLE) ? BG : TEXT);
        button.setMinHeight(dp(44));
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
        button.setBackground(round(color, 16));
        button.setOnClickListener(click);
        return button;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private View space(int widthDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), dp(1)));
        return v;
    }

    private void add(View view, int bottom, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(bottom);
        p.topMargin = dp(top);
        content.addView(view, p);
    }

    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }

    private void toast(String message) {
        Toast.makeText(this, message == null ? "حدث خطأ" : message, Toast.LENGTH_LONG).show();
    }

    @Override protected void onPause() {
        if (editor != null) prefs.edit().putString("last_score", editor.getText().toString()).apply();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (soundFontDownloadReceiver != null) { try { unregisterReceiver(soundFontDownloadReceiver); } catch (Exception ignored) {} soundFontDownloadReceiver = null; }
        parserExecutor.shutdownNow();
        exportExecutor.shutdownNow();
        countInHandler.removeCallbacksAndMessages(null);
        if (countInTone != null) { countInTone.release(); countInTone = null; }
        if (micRecorder != null && micRecorder.isRecording()) micRecorder.stop();
        super.onDestroy();
    }
}
