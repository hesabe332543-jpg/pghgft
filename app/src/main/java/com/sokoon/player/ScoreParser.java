package com.sokoon.player;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ScoreParser {
    private ScoreParser() {}

    public static final class AutomationCurve {
        public final double[] timesSeconds;
        public final float[] values;
        AutomationCurve(double[] timesSeconds, float[] values) {
            this.timesSeconds = timesSeconds;
            this.values = values;
        }
        public float valueAt(double seconds, float fallback) {
            if (timesSeconds.length == 0) return fallback;
            if (seconds <= timesSeconds[0]) return values[0];
            int last = timesSeconds.length - 1;
            if (seconds >= timesSeconds[last]) return values[last];
            int lo = 0, hi = last;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (timesSeconds[mid] <= seconds) lo = mid; else hi = mid;
            }
            double span = timesSeconds[hi] - timesSeconds[lo];
            double t = span <= 0 ? 1.0 : (seconds - timesSeconds[lo]) / span;
            return (float)(values[lo] + (values[hi] - values[lo]) * t);
        }
    }

    public static final class ModulationRoute {
        public final int source; // 1=LFO, 2=velocity, 3=beat phase
        public final int target; // 1=cutoff, 2=pan, 3=pitch, 4=reverb send
        public final float amount;
        public final float rateHz;
        public final float phaseRadians;
        ModulationRoute(int source, int target, float amount, float rateHz, float phaseRadians) {
            this.source = source; this.target = target; this.amount = amount;
            this.rateHz = rateHz; this.phaseRadians = phaseRadians;
        }
    }

    public static final class Event {
        public final String instrument;
        public final String note;
        public final String sampleKey;
        public final double frequency;
        public final double startSeconds;
        public final double durationSeconds;
        public final float volume;
        public final float pan;
        public final float velocity;
        public final int trackIndex;
        public final boolean muted;
        public final boolean bass;
        public final boolean kick;
        public final float reverbSend;
        public final float chorusSend;
        public final int soundFontBank;
        public final int soundFontProgram;
        public final float delaySend;
        public final double glideFromHz;
        public final float glideMs;
        public final int filterMode;
        public final float filterFromHz;
        public final float filterToHz;
        public final double filterStartSeconds;
        public final double filterEndSeconds;
        public final float energyMin;
        public final boolean energyResponse;
        public final AutomationCurve volumeAutomation;
        public final AutomationCurve cutoffAutomation;
        public final ModulationRoute[] modulations;
        public final double secondsPerBeat;
        public final boolean leadRole;
        public final int scaleMask;

        Event(String instrument, String note, String sampleKey, double frequency, double startSeconds,
              double durationSeconds, float volume, float pan, float velocity, int trackIndex,
              boolean muted, boolean bass, boolean kick, float reverbSend,
              float delaySend, double glideFromHz, float glideMs, int filterMode,
              float filterFromHz, float filterToHz, double filterStartSeconds,
              double filterEndSeconds, float energyMin, boolean energyResponse,
              AutomationCurve volumeAutomation, AutomationCurve cutoffAutomation,
              ModulationRoute[] modulations, double secondsPerBeat, boolean leadRole,
              int scaleMask, int soundFontBank, int soundFontProgram,
              float chorusSend) {
            this.instrument = instrument;
            this.note = note;
            this.sampleKey = sampleKey;
            this.frequency = frequency;
            this.startSeconds = startSeconds;
            this.durationSeconds = durationSeconds;
            this.volume = volume;
            this.pan = pan;
            this.velocity = velocity;
            this.trackIndex = trackIndex;
            this.muted = muted;
            this.bass = bass;
            this.kick = kick;
            this.reverbSend = reverbSend;
            this.chorusSend = chorusSend;
            this.soundFontBank = soundFontBank;
            this.soundFontProgram = soundFontProgram;
            this.delaySend = delaySend;
            this.glideFromHz = glideFromHz;
            this.glideMs = glideMs;
            this.filterMode = filterMode;
            this.filterFromHz = filterFromHz;
            this.filterToHz = filterToHz;
            this.filterStartSeconds = filterStartSeconds;
            this.filterEndSeconds = filterEndSeconds;
            this.energyMin = energyMin;
            this.energyResponse = energyResponse;
            this.volumeAutomation = volumeAutomation;
            this.cutoffAutomation = cutoffAutomation;
            this.modulations = modulations == null ? new ModulationRoute[0] : modulations;
            this.secondsPerBeat = secondsPerBeat;
            this.leadRole = leadRole;
            this.scaleMask = scaleMask;
        }
    }

    private static final class ScaleConfig {
        final int root;
        final boolean[] allowed = new boolean[12];
        final boolean enabled;
        final boolean preserveChromaticFills;
        ScaleConfig(int root, int[] intervals, boolean enabled, boolean preserveChromaticFills) {
            this.root = root; this.enabled = enabled; this.preserveChromaticFills = preserveChromaticFills;
            for (int interval : intervals) allowed[(root + interval + 120) % 12] = true;
        }
        int toMask() {
            int mask = 0;
            for (int i = 0; i < 12; i++) if (allowed[i]) mask |= (1 << i);
            return enabled ? mask : 0;
        }
    }

    public static final class Score {
        public final String title;
        public final int bpm;
        public final int beatsPerBar;
        public final int bars;
        public final double durationSeconds;
        public final List<Event> events;
        public final String rawJson;
        public final boolean sidechainEnabled;
        public final boolean dynamicEqEnabled;
        public final float dynamicMaskGain;
        public final float dynamicSubBassGain;
        public final int dynamicEqReleaseMs;
        public final float dynamicLowMidCutHz;
        public final float sidechainBassGain;
        public final int sidechainReleaseMs;
        public final int trackCount;
        public final Map<String, Double> cuePoints;

        Score(String title, int bpm, int beatsPerBar, int bars, double durationSeconds,
              List<Event> events, String rawJson, boolean sidechainEnabled,
              boolean dynamicEqEnabled, float dynamicMaskGain, float dynamicSubBassGain,
              int dynamicEqReleaseMs, float dynamicLowMidCutHz,
              float sidechainBassGain, int sidechainReleaseMs, int trackCount,
              Map<String, Double> cuePoints) {
            this.title = title;
            this.bpm = bpm;
            this.beatsPerBar = beatsPerBar;
            this.bars = bars;
            this.durationSeconds = durationSeconds;
            this.events = Collections.unmodifiableList(events);
            this.rawJson = rawJson;
            this.sidechainEnabled = sidechainEnabled;
            this.dynamicEqEnabled = dynamicEqEnabled;
            this.dynamicMaskGain = dynamicMaskGain;
            this.dynamicSubBassGain = dynamicSubBassGain;
            this.dynamicEqReleaseMs = dynamicEqReleaseMs;
            this.dynamicLowMidCutHz = dynamicLowMidCutHz;
            this.sidechainBassGain = sidechainBassGain;
            this.sidechainReleaseMs = sidechainReleaseMs;
            this.trackCount = trackCount;
            this.cuePoints = Collections.unmodifiableMap(new HashMap<>(cuePoints));
        }
    }

    private static final class SectionOccurrence {
        final String name;
        final double offsetBeat;
        final double lengthBeats;
        SectionOccurrence(String name, double offsetBeat, double lengthBeats) {
            this.name = name;
            this.offsetBeat = offsetBeat;
            this.lengthBeats = lengthBeats;
        }
    }

    private static final class TrackSettings {
        String instrument;
        String sampleKey;
        int family;
        double volume;
        double pan;
        float reverb;
        float chorusSend;
        int soundFontBank;
        int soundFontProgram = -1;
        float delay;
        float humanizeMs;
        float strumMs;
        float glideMs;
        boolean muted;
        boolean solo;
        int filterMode;
        float filterFromHz;
        float filterToHz;
        double filterStartSeconds;
        double filterEndSeconds;
        double swing;
        int transpose;
        int autoFillEveryBars;
        float energyMin;
        boolean energyResponse;
        AutomationCurve volumeAutomation;
        AutomationCurve cutoffAutomation;
        double[] grooveMap;
        ModulationRoute[] modulations = new ModulationRoute[0];
        boolean leadRole;
    }

    public static Score parse(String raw) throws JSONException {
        if (raw == null || raw.trim().isEmpty())
            throw new JSONException("الصق كود المقطوعة أولًا.");

        JSONObject root = new JSONObject(raw.trim());
        String title = root.optString("title", "مقطوعة جديدة").trim();
        if (title.isEmpty()) title = "مقطوعة جديدة";

        int bpm = root.has("bpm") ? root.getInt("bpm") : root.optInt("tempo", 80);
        int beatsPerBar = root.optInt("beatsPerBar", 4);
        if (bpm < 30 || bpm > 220)
            throw new JSONException("سرعة bpm يجب أن تكون بين 30 و220.");
        if (beatsPerBar < 1 || beatsPerBar > 16)
            throw new JSONException("beatsPerBar غير صالح.");

        JSONArray tracks = root.optJSONArray("tracks");
        if (tracks == null || tracks.length() == 0 || tracks.length() > 16)
            throw new JSONException("يجب أن تحتوي المقطوعة على مسار واحد على الأقل، وبحد أقصى 16 مسارًا.");

        double secondsPerBeat = 60.0 / bpm;
        float defaultHumanizeMs = (float)root.optDouble("humanizeMs", 0.0);
        if (Float.isNaN(defaultHumanizeMs) || Float.isInfinite(defaultHumanizeMs) ||
            defaultHumanizeMs < 0 || defaultHumanizeMs > 20)
            throw new JSONException("humanizeMs يجب أن يكون بين 0 و20 ms.");
        double defaultSwing = root.optDouble("swing", 0.0);
        int defaultTranspose = root.optInt("transpose", 0);
        if (Double.isNaN(defaultSwing) || Double.isInfinite(defaultSwing) ||
            defaultSwing < 0 || defaultSwing > 0.45)
            throw new JSONException("swing يجب أن يكون بين 0 و0.45.");
        if (defaultTranspose < -24 || defaultTranspose > 24)
            throw new JSONException("transpose يجب أن يكون بين -24 و24 نصف نغمة.");
        JSONObject patterns = root.optJSONObject("patterns");
        ScaleConfig scale = parseScale(root.optJSONObject("scale"));

        List<SectionOccurrence> arrangement = parseArrangement(root, beatsPerBar);
        boolean arranged = !arrangement.isEmpty();
        int arrangedBars = 0;
        double arrangementBeats = 0;
        for (SectionOccurrence occurrence : arrangement) {
            arrangedBars += (int)Math.round(occurrence.lengthBeats / beatsPerBar);
            arrangementBeats += occurrence.lengthBeats;
        }

        TrackSettings[] settings = new TrackSettings[tracks.length()];
        boolean anySolo = false;
        for (int ti = 0; ti < tracks.length(); ti++) {
            JSONObject track = tracks.getJSONObject(ti);
            TrackSettings config = parseTrackSettings(track, ti, secondsPerBeat, defaultHumanizeMs, defaultSwing, defaultTranspose);
            settings[ti] = config;
            anySolo |= config.solo;
        }

        JSONObject sidechain = root.optJSONObject("sidechain");
        boolean sidechainEnabled = sidechain != null && sidechain.optBoolean("enabled", true);
        float sidechainBassGain = sidechain == null ? 0.58f :
            (float)sidechain.optDouble("bassGain", 0.58);
        int sidechainReleaseMs = sidechain == null ? 125 : sidechain.optInt("releaseMs", 125);
        JSONObject dynamicEq = root.optJSONObject("dynamicEq");
        boolean dynamicEqEnabled = dynamicEq != null && dynamicEq.optBoolean("enabled", true);
        float dynamicMaskGain = dynamicEq == null ? 0.84f : (float)dynamicEq.optDouble("maskGain", 0.84);
        float dynamicSubBassGain = dynamicEq == null ? 0.58f : (float)dynamicEq.optDouble("subBassGain", 0.58);
        int dynamicEqReleaseMs = dynamicEq == null ? 180 : dynamicEq.optInt("releaseMs", 180);
        float dynamicLowMidCutHz = dynamicEq == null ? 180f : (float)dynamicEq.optDouble("lowMidCutHz", 180);
        if (Float.isNaN(dynamicMaskGain) || Float.isInfinite(dynamicMaskGain) ||
            Float.isNaN(dynamicSubBassGain) || Float.isInfinite(dynamicSubBassGain) ||
            Float.isNaN(dynamicLowMidCutHz) || Float.isInfinite(dynamicLowMidCutHz) ||
            dynamicMaskGain < 0.5f || dynamicMaskGain > 1.0f ||
            dynamicSubBassGain < 0.25f || dynamicSubBassGain > 1.0f ||
            dynamicEqReleaseMs < 40 || dynamicEqReleaseMs > 600 ||
            dynamicLowMidCutHz < 80f || dynamicLowMidCutHz > 600f)
            throw new JSONException("إعدادات dynamicEq خارج الحدود المسموحة.");
        if (Float.isNaN(sidechainBassGain) || Float.isInfinite(sidechainBassGain) ||
            sidechainBassGain < 0.25f || sidechainBassGain > 1.0f)
            throw new JSONException("sidechain.bassGain يجب أن يكون بين 0.25 و1.");
        if (sidechainReleaseMs < 40 || sidechainReleaseMs > 400)
            throw new JSONException("sidechain.releaseMs يجب أن يكون بين 40 و400 ms.");

        List<Event> events = new ArrayList<>();
        double maxBeat = 0;
        int totalNotes = 0;

        for (int ti = 0; ti < tracks.length(); ti++) {
            JSONObject track = tracks.getJSONObject(ti);
            TrackSettings config = settings[ti];
            boolean muted = config.muted || (anySolo && !config.solo);
            int notesInTrack = 0;
            double previousBassFrequency = 0.0;
            Map<Long, Integer> chordPositions = new HashMap<>();

            if (arranged) {
                JSONObject sectionNotes = track.optJSONObject("sections");
                if (sectionNotes == null)
                    throw new JSONException("المسار " + (ti + 1) + " يحتاج إلى sections عند استخدام arrangement.");
                for (SectionOccurrence occurrence : arrangement) {
                    JSONArray notes = sectionNotes.optJSONArray(occurrence.name);
                    if (notes == null && patterns != null) {
                        String patternName = sectionNotes.optString(occurrence.name, "").trim();
                        JSONObject patternRef = sectionNotes.optJSONObject(occurrence.name);
                        if (patternRef != null) patternName = patternRef.optString("pattern", "").trim();
                        notes = patterns.optJSONArray(patternName);
                    }
                    if (notes == null) continue;
                    int added = appendNotes(events, notes, config, ti, muted,
                        occurrence.offsetBeat, occurrence.lengthBeats, secondsPerBeat,
                        chordPositions, previousBassFrequency, totalNotes, maxBeat, beatsPerBar, scale);
                    previousBassFrequency = lastBassFrequency(events, ti, previousBassFrequency);
                    notesInTrack += added;
                    totalNotes += added;
                    for (int i = 0; i < notes.length(); i++) {
                        JSONObject note = notes.optJSONObject(i);
                        if (note != null) {
                            double beat = note.optDouble("beat", -1);
                            double length = note.optDouble("length", -1);
                            if (beat >= 0 && length > 0)
                                maxBeat = Math.max(maxBeat, occurrence.offsetBeat + beat + length);
                        }
                    }
                    if (totalNotes > 5000)
                        throw new JSONException("الحد الأقصى هو 5000 نغمة بعد تكرار المقاطع.");
                }
            } else {
                JSONArray notes = track.optJSONArray("notes");
                if (notes == null && patterns != null) {
                    String patternName = track.optString("pattern", track.optString("notes", "")).trim();
                    notes = patterns.optJSONArray(patternName);
                }
                if (notes == null || notes.length() == 0)
                    throw new JSONException("المسار " + (ti + 1) + " لا يحتوي على نغمات.");
                int added = appendNotes(events, notes, config, ti, muted,
                    0.0, Double.POSITIVE_INFINITY, secondsPerBeat,
                    chordPositions, previousBassFrequency, totalNotes, maxBeat, beatsPerBar, scale);
                notesInTrack += added;
                totalNotes += added;
                for (int i = 0; i < notes.length(); i++) {
                    JSONObject note = notes.optJSONObject(i);
                    if (note != null) {
                        double beat = note.optDouble("beat", -1);
                        double length = note.optDouble("length", -1);
                        if (beat >= 0 && length > 0) maxBeat = Math.max(maxBeat, beat + length);
                    }
                }
                if (totalNotes > 5000)
                    throw new JSONException("الحد الأقصى هو 5000 نغمة في المقطوعة.");
            }

            if (notesInTrack == 0)
                throw new JSONException("المسار " + (ti + 1) + " لا يحتوي على نغمات مستخدمة.");
        }

        int bars;
        double totalBeats;
        if (arranged) {
            bars = arrangedBars;
            totalBeats = arrangementBeats;
            if (bars < 1 || bars > 512)
                throw new JSONException("مجموع المقاطع يجب أن يكون بين 1 و512 مازورة.");
            if (maxBeat > totalBeats + 0.0001)
                throw new JSONException("هناك نغمات تتجاوز ترتيب المقاطع.");
        } else {
            bars = root.has("bars") ? root.getInt("bars") : (int)Math.ceil(maxBeat / beatsPerBar);
            if (bars < 1 || bars > 512)
                throw new JSONException("قيمة bars يجب أن تكون بين 1 و512.");
            totalBeats = (double)bars * beatsPerBar;
            if (maxBeat > totalBeats + 0.0001)
                throw new JSONException("هناك نغمات تتجاوز طول المقطوعة. زد قيمة bars.");
        }

        double duration = totalBeats * secondsPerBeat;
        if (duration > 900)
            throw new JSONException("مدة المقطوعة تتجاوز 15 دقيقة.");

        // Optional fills are inserted at musical bar boundaries, not by a timer.
        for (int ti = 0; ti < settings.length; ti++) {
            TrackSettings config = settings[ti];
            if (config.autoFillEveryBars <= 0 || config.family != 20) continue;
            boolean muted = config.muted || (anySolo && !config.solo);
            for (int completedBars = config.autoFillEveryBars;
                 completedBars < bars; completedBars += config.autoFillEveryBars) {
                double fillBeat = completedBars * (double)beatsPerBar - 1.0;
                for (int hit = 0; hit < 4; hit++) {
                    double beat = fillBeat + hit * 0.25;
                    events.add(new Event(config.instrument, "snare", config.sampleKey, 110.0,
                        beat * secondsPerBeat, 0.16 * secondsPerBeat,
                        (float)(config.volume * (0.42 + hit * 0.16)), 0f, 0.7f, ti,
                        muted, false, false, config.reverb, config.delay,
                        0.0, 0f, config.filterMode, config.filterFromHz,
                        config.filterToHz, config.filterStartSeconds,
                        config.filterEndSeconds, config.energyMin, config.energyResponse,
                        config.volumeAutomation, config.cutoffAutomation,
                        config.modulations, secondsPerBeat, false, 0,
                        config.soundFontBank, config.soundFontProgram, config.chorusSend));
                }
            }
        }
        if (events.size() > 5000)
            throw new JSONException("تجاوزت المقطوعة حد 5000 حدث بعد إضافة Auto-Fill.");

        Map<String, Double> cuePoints = new HashMap<>();
        if (arranged) {
            for (SectionOccurrence occurrence : arrangement)
                cuePoints.putIfAbsent(occurrence.name, occurrence.offsetBeat);
        }
        JSONObject customCues = root.optJSONObject("cues");
        if (customCues != null) {
            java.util.Iterator<String> keys = customCues.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                double cueBeat = customCues.optDouble(key, -1);
                if (cueBeat < 0 || cueBeat >= totalBeats)
                    throw new JSONException("نقطة القفز " + key + " خارج مدة المقطوعة.");
                cuePoints.put(key, cueBeat);
            }
        }
        events.sort(Comparator.comparingDouble(e -> e.startSeconds));
        return new Score(title, bpm, beatsPerBar, bars, duration, events, raw,
            sidechainEnabled, dynamicEqEnabled, dynamicMaskGain, dynamicSubBassGain,
            dynamicEqReleaseMs, dynamicLowMidCutHz,
            sidechainBassGain, sidechainReleaseMs, tracks.length(), cuePoints);
    }

    private static List<SectionOccurrence> parseArrangement(JSONObject root, int beatsPerBar)
            throws JSONException {
        JSONArray sequence = root.optJSONArray("arrangement");
        if (sequence == null || sequence.length() == 0) return Collections.emptyList();

        JSONObject definitions = root.optJSONObject("sections");
        if (definitions == null || definitions.length() == 0)
            throw new JSONException("أضف sections لتعريف طول كل مقطع مستخدم في arrangement.");

        List<SectionOccurrence> result = new ArrayList<>();
        double offset = 0;
        if (sequence.length() > 128)
            throw new JSONException("ترتيب المقاطع لا يمكن أن يتجاوز 128 مقطعًا.");
        for (int i = 0; i < sequence.length(); i++) {
            String name = sequence.optString(i, "").trim();
            if (name.isEmpty())
                throw new JSONException("اسم مقطع فارغ في arrangement.");
            int sectionBars = definitions.optInt(name, 0);
            if (sectionBars < 1 || sectionBars > 64)
                throw new JSONException("عرّف عدد الموازير للمقطع " + name + " داخل sections (من 1 إلى 64).");
            double length = (double)sectionBars * beatsPerBar;
            result.add(new SectionOccurrence(name, offset, length));
            offset += length;
        }
        return result;
    }

    private static TrackSettings parseTrackSettings(JSONObject track, int trackIndex,
            double secondsPerBeat, float defaultHumanizeMs, double defaultSwing,
            int defaultTranspose) throws JSONException {
        TrackSettings config = new TrackSettings();
        String requested = track.optString("instrument", "").toLowerCase(Locale.ROOT).trim();
        config.instrument = InstrumentCatalog.canonical(requested);
        // Unknown names use a stable synth fallback instead of terminating playback.
        if (config.instrument == null) config.instrument = "synth";
        config.family = InstrumentCatalog.family(config.instrument);
        config.sampleKey = track.optString("sample", "").trim().toLowerCase(Locale.ROOT);
        if (config.family == 30) {
            if (config.sampleKey.endsWith(".wav"))
                config.sampleKey = config.sampleKey.substring(0, config.sampleKey.length() - 4);
            if (!config.sampleKey.matches("[a-z0-9_-]{1,48}"))
                throw new JSONException("مسار sample يحتاج اسم عينة WAV صالحًا داخل sample.");
        }

        config.volume = track.optDouble("volume", 0.5);
        config.pan = track.optDouble("pan", 0.0);
        config.reverb = (float)track.optDouble("reverb",
            config.family == 3 || config.family == 4 || config.family == 8 ? 0.08 : 0.0);
        config.chorusSend = (float)track.optDouble("chorusSend", 0.0);
        JSONObject soundFontSelection = track.optJSONObject("soundFont");
        if (soundFontSelection != null) {
            config.soundFontBank = soundFontSelection.optInt("bank", -1);
            config.soundFontProgram = soundFontSelection.optInt("program", -1);
            if (config.soundFontBank < 0 || config.soundFontBank > 16383 ||
                config.soundFontProgram < 0 || config.soundFontProgram > 127)
                throw new JSONException("soundFont يحتاج bank من 0 إلى 16383 وprogram من 0 إلى 127.");
        }
        config.delay = (float)track.optDouble("delay", config.family == 8 ? 0.035 : 0.0);
        config.humanizeMs = (float)track.optDouble("humanizeMs", defaultHumanizeMs);
        config.strumMs = (float)track.optDouble("strumMs", 0.0);
        config.glideMs = (float)track.optDouble("glideMs", 0.0);
        config.swing = track.optDouble("swing", defaultSwing);
        config.transpose = track.optInt("transpose", defaultTranspose);
        config.autoFillEveryBars = track.optInt("autoFillEveryBars", 0);
        config.energyMin = (float)track.optDouble("energyMin", 0.0);
        config.energyResponse = track.optBoolean("energyResponse", false);
        config.leadRole = track.optBoolean("lead", config.family == 8 || config.family == 10);
        config.modulations = parseModMatrix(track.optJSONArray("modMatrix"));
        config.grooveMap = parseGrooveMap(track);
        config.muted = track.optBoolean("mute", false);
        config.solo = track.optBoolean("solo", false);

        if (Double.isNaN(config.volume) || Double.isInfinite(config.volume) ||
            Double.isNaN(config.pan) || Double.isInfinite(config.pan) ||
            Float.isNaN(config.reverb) || Float.isInfinite(config.reverb) ||
            Float.isNaN(config.delay) || Float.isInfinite(config.delay) ||
            Float.isNaN(config.chorusSend) || Float.isInfinite(config.chorusSend) ||
            Float.isNaN(config.humanizeMs) || Float.isInfinite(config.humanizeMs) ||
            Float.isNaN(config.strumMs) || Float.isInfinite(config.strumMs) ||
            Float.isNaN(config.glideMs) || Float.isInfinite(config.glideMs) ||
            Double.isNaN(config.swing) || Double.isInfinite(config.swing) ||
            Float.isNaN(config.energyMin) || Float.isInfinite(config.energyMin))
            throw new JSONException("إعدادات المسار تحتوي قيمة رقمية غير صالحة.");
        if (config.volume < 0 || config.volume > 1)
            throw new JSONException("قيمة volume يجب أن تكون بين 0 و1.");
        if (config.pan < -1 || config.pan > 1)
            throw new JSONException("قيمة pan يجب أن تكون بين -1 و1.");
        if (config.reverb < 0 || config.reverb > 0.35f ||
            config.delay < 0 || config.delay > 0.35f)
            throw new JSONException("reverb وdelay يجب أن يكونا بين 0 و0.35.");
        if (config.chorusSend < 0f || config.chorusSend > 1f)
            throw new JSONException("chorusSend يجب أن يكون بين 0 و1.");
        if (config.humanizeMs < 0 || config.humanizeMs > 20)
            throw new JSONException("humanizeMs للمسار يجب أن يكون بين 0 و20 ms.");
        if (config.strumMs < 0 || config.strumMs > 35)
            throw new JSONException("strumMs يجب أن يكون بين 0 و35 ms.");
        if (config.glideMs < 0 || config.glideMs > 300)
            throw new JSONException("glideMs يجب أن يكون بين 0 و300 ms.");
        if (config.swing < 0 || config.swing > 0.45)
            throw new JSONException("swing للمسار يجب أن يكون بين 0 و0.45.");
        if (config.transpose < -24 || config.transpose > 24)
            throw new JSONException("transpose للمسار يجب أن يكون بين -24 و24.");
        if (config.autoFillEveryBars < 0 || config.autoFillEveryBars > 32)
            throw new JSONException("autoFillEveryBars يجب أن يكون بين 0 و32.");
        if (config.energyMin < 0f || config.energyMin > 1f)
            throw new JSONException("energyMin يجب أن يكون بين 0 و1.");

        JSONObject automation = track.optJSONObject("automation");
        if (automation != null) {
            config.volumeAutomation = parseAutomationCurve(automation.optJSONArray("volume"),
                secondsPerBeat, 0f, 1f, "automation.volume");
            config.cutoffAutomation = parseAutomationCurve(automation.optJSONArray("filterCutoff"),
                secondsPerBeat, 40f, 18000f, "automation.filterCutoff");
            if (config.cutoffAutomation != null && config.filterMode == 0) config.filterMode = 1;
        }

        JSONObject filter = track.optJSONObject("filter");
        config.filterMode = 0;
        config.filterFromHz = 18000;
        config.filterToHz = 18000;
        config.filterStartSeconds = 0;
        config.filterEndSeconds = 0;
        if (filter != null) {
            String type = filter.optString("type", "lowpass").toLowerCase(Locale.ROOT);
            if ("lowpass".equals(type)) config.filterMode = 1;
            else if ("highpass".equals(type)) config.filterMode = 2;
            else throw new JSONException("filter.type يجب أن يكون lowpass أو highpass.");

            config.filterFromHz = (float)filter.optDouble("fromHz", 500);
            config.filterToHz = (float)filter.optDouble("toHz", 12000);
            double startBeat = filter.optDouble("startBeat", 0);
            double endBeat = filter.optDouble("endBeat", 0);
            if (Float.isNaN(config.filterFromHz) || Float.isInfinite(config.filterFromHz) ||
                Float.isNaN(config.filterToHz) || Float.isInfinite(config.filterToHz) ||
                Double.isNaN(startBeat) || Double.isInfinite(startBeat) ||
                Double.isNaN(endBeat) || Double.isInfinite(endBeat) ||
                config.filterFromHz < 40 || config.filterFromHz > 18000 ||
                config.filterToHz < 40 || config.filterToHz > 18000 ||
                startBeat < 0 || endBeat < startBeat || endBeat > 2048)
                throw new JSONException("قيم فلتر المسار غير صالحة. تحقق من cutoff وstartBeat وendBeat.");
            config.filterStartSeconds = startBeat * secondsPerBeat;
            config.filterEndSeconds = endBeat * secondsPerBeat;
            if (config.filterEndSeconds <= config.filterStartSeconds)
                throw new JSONException("filter.endBeat يجب أن يكون أكبر من startBeat.");
        }
        if (config.cutoffAutomation != null && config.filterMode == 0) {
            config.filterMode = 1;
            config.filterFromHz = 12000f;
            config.filterToHz = 12000f;
        }
        return config;
    }

    private static AutomationCurve parseAutomationCurve(JSONArray points,
            double secondsPerBeat, float min, float max, String label) throws JSONException {
        if (points == null) return null;
        if (points.length() < 2 || points.length() > 64)
            throw new JSONException(label + " يحتاج من نقطتين إلى 64 نقطة.");
        double[] times = new double[points.length()];
        float[] values = new float[points.length()];
        double previousBeat = -1;
        for (int i = 0; i < points.length(); i++) {
            JSONObject point = points.getJSONObject(i);
            double beat = point.optDouble("beat", -1);
            double value = point.optDouble("value", Double.NaN);
            if (Double.isNaN(beat) || Double.isInfinite(beat) ||
                beat < 0 || beat <= previousBeat || Double.isNaN(value) ||
                Double.isInfinite(value) || value < min || value > max)
                throw new JSONException("نقاط " + label + " غير مرتبة أو تحتوي قيمة خارج المجال.");
            previousBeat = beat;
            times[i] = beat * secondsPerBeat;
            values[i] = (float)value;
        }
        return new AutomationCurve(times, values);
    }

    private static int appendNotes(List<Event> events, JSONArray notes,
            TrackSettings config, int trackIndex, boolean muted,
            double sectionOffsetBeat, double sectionLengthBeats, double secondsPerBeat,
            Map<Long, Integer> chordPositions, double previousBassFrequency,
            int totalNotesBefore, double maxBeatBefore, int beatsPerBar,
            ScaleConfig scale) throws JSONException {
        int added = 0;
        double maxBeat = maxBeatBefore;
        for (int ni = 0; ni < notes.length(); ni++) {
            JSONObject note = notes.getJSONObject(ni);
            boolean percussion = InstrumentCatalog.isPercussion(config.instrument);
            boolean sampledOneShot = config.family == 30;
            String noteName = note.optString("note", "").trim();
            if (noteName.isEmpty()) noteName = (percussion || sampledOneShot) ? "hit" : "C4";
            boolean pitchedPercussion = percussion &&
                noteName.matches("(?i)^[A-G][#b]?-?\\d+$");
            double frequency;
            if (sampledOneShot || (percussion && !pitchedPercussion)) frequency = 110.0;
            else {
                try { frequency = noteFrequency(noteName); }
                catch (JSONException invalidNote) { noteName = "C4"; frequency = noteFrequency("C4"); }
            }
            if (!percussion && !sampledOneShot && config.transpose != 0)
                frequency *= Math.pow(2.0, config.transpose / 12.0);
            boolean noteScaleLock = !percussion && !sampledOneShot && scale != null && scale.enabled &&
                !(scale.preserveChromaticFills && note.optBoolean("chromatic", false));
            if (noteScaleLock) frequency = quantizeToScale(frequency, scale);
            int eventScaleMask = noteScaleLock ? scale.toMask() : 0;

            double beat = note.optDouble("beat", -1);
            double length = note.optDouble("length", -1);
            if (beat < 0 || length <= 0 || length > 256 ||
                Double.isNaN(beat) || Double.isInfinite(beat) ||
                Double.isNaN(length) || Double.isInfinite(length))
                throw new JSONException("موضع أو مدة نغمة غير صالحين في المسار " + (trackIndex + 1) + ".");
            if (beat + length > sectionLengthBeats + 0.0001)
                throw new JSONException("نغمة تتجاوز نهاية المقطع في المسار " + (trackIndex + 1) + ".");

            double velocity = note.optDouble("velocity", 1.0);
            double panValue = note.has("pan") ? note.optDouble("pan", config.pan) : config.pan;
            if (Double.isNaN(velocity) || Double.isInfinite(velocity) ||
                Double.isNaN(panValue) || Double.isInfinite(panValue) ||
                velocity < 0 || velocity > 1 || panValue < -1 || panValue > 1)
                throw new JSONException("velocity يجب أن يكون بين 0 و1 وpan بين -1 و1.");

            double absoluteBeat = sectionOffsetBeat + beat;
            long beatKey = Math.round(absoluteBeat * 100000.0);
            int chordPosition = chordPositions.containsKey(beatKey) ? chordPositions.get(beatKey) : 0;
            chordPositions.put(beatKey, chordPosition + 1);

            double startSeconds = absoluteBeat * secondsPerBeat;
            // Swing delays every second eighth-note subdivision.
            double eighthGrid = absoluteBeat * 2.0;
            long eighthIndex = Math.round(eighthGrid);
            if ((eighthIndex & 1L) == 1L && Math.abs(eighthGrid - eighthIndex) < 0.0001)
                startSeconds += config.swing * secondsPerBeat * 0.5;
            if (config.grooveMap != null && percussion &&
                !isKickName(noteName) && (isHatName(noteName) || isSnareName(noteName))) {
                double beatInBar = absoluteBeat % Math.max(1, beatsPerBar);
                int step = (int)Math.round(beatInBar * config.grooveMap.length / Math.max(1, beatsPerBar));
                step = Math.floorMod(step, config.grooveMap.length);
                startSeconds += config.grooveMap[step] * secondsPerBeat;
            }
            if (config.family == 8 && config.strumMs > 0)
                startSeconds += chordPosition * config.strumMs / 1000.0;

            if ((config.family == 8 || (percussion && isHatName(noteName))) &&
                config.humanizeMs > 0) {
                double random = deterministicUnit(trackIndex, ni, absoluteBeat);
                startSeconds += ((random * 2.0) - 1.0) * config.humanizeMs / 1000.0;
            }
            startSeconds = Math.max(0.0, startSeconds);

            boolean isKick = (percussion || sampledOneShot) && isKickName(noteName);
            boolean isBass = config.family == 6;
            float pan = (isKick || isBass) ? 0f : (float)panValue;

            double glideFrom = (isBass && config.glideMs > 0) ? previousBassFrequency : 0.0;
            if (isBass) previousBassFrequency = frequency;

            events.add(new Event(config.instrument, noteName.toLowerCase(Locale.ROOT),
                config.sampleKey, frequency, startSeconds, length * secondsPerBeat,
                (float)(config.volume * velocity), pan, (float)velocity, trackIndex, muted,
                isBass, isKick, config.reverb, config.delay, glideFrom,
                config.glideMs, config.filterMode, config.filterFromHz,
                config.filterToHz, config.filterStartSeconds,
                config.filterEndSeconds, config.energyMin, config.energyResponse,
                config.volumeAutomation, config.cutoffAutomation,
                config.modulations, secondsPerBeat, config.leadRole, eventScaleMask,
                config.soundFontBank, config.soundFontProgram, config.chorusSend));
            added++;
            if (totalNotesBefore + added > 5000)
                throw new JSONException("الحد الأقصى هو 5000 نغمة بعد تكرار المقاطع.");
        }
        return added;
    }

    private static double lastBassFrequency(List<Event> events, int trackIndex, double fallback) {
        for (int i = events.size() - 1; i >= 0; i--) {
            Event event = events.get(i);
            if (event.trackIndex == trackIndex && event.bass) return event.frequency;
        }
        return fallback;
    }

    private static boolean isSnareName(String note) {
        String value = note.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return value.equals("snare") || value.equals("clap") || value.equals("rim") ||
            value.equals("side_stick") || value.equals("ghost_snare");
    }

    private static double[] parseGrooveMap(JSONObject track) throws JSONException {
        JSONArray custom = track.optJSONArray("grooveMap");
        String template = track.optString("groove", "").trim().toLowerCase(Locale.ROOT);
        if (custom == null && template.isEmpty()) return null;
        double[] map;
        if (custom != null) {
            if (custom.length() != 4 && custom.length() != 8 &&
                custom.length() != 16 && custom.length() != 32)
                throw new JSONException("grooveMap يحتاج 4 أو 8 أو 16 أو 32 خطوة.");
            map = new double[custom.length()];
            for (int i = 0; i < custom.length(); i++) {
                double value = custom.optDouble(i, Double.NaN);
                if (Double.isNaN(value) || Double.isInfinite(value) || value < -0.20 || value > 0.20)
                    throw new JSONException("كل قيمة في grooveMap يجب أن تكون بين -0.20 و0.20 نبضة.");
                map[i] = value;
            }
            return map;
        }
        if (!"mpc".equals(template) && !"drill".equals(template))
            throw new JSONException("groove يجب أن يكون mpc أو drill أو استخدم grooveMap مخصصًا.");
        map = new double[16];
        if ("mpc".equals(template)) {
            for (int i = 2; i < 16; i += 4) map[i] = 0.105;
            for (int i = 0; i < 16; i++) if ((i & 3) == 3) map[i] = 0.018;
        } else {
            map[2] = 0.055; map[6] = 0.095; map[10] = 0.045; map[14] = 0.11;
            map[3] = -0.012; map[11] = -0.008;
        }
        return map;
    }

    private static ModulationRoute[] parseModMatrix(JSONArray routes) throws JSONException {
        if (routes == null) return new ModulationRoute[0];
        if (routes.length() > 8) throw new JSONException("modMatrix يسمح بثمانية روابط كحد أقصى لكل مسار.");
        ModulationRoute[] result = new ModulationRoute[routes.length()];
        for (int i = 0; i < routes.length(); i++) {
            JSONObject route = routes.getJSONObject(i);
            String sourceName = route.optString("source", "lfo").toLowerCase(Locale.ROOT);
            String targetName = route.optString("target", "cutoff").toLowerCase(Locale.ROOT);
            int source = "lfo".equals(sourceName) ? 1 :
                ("velocity".equals(sourceName) ? 2 : ("beatphase".equals(sourceName) ? 3 : 0));
            int target = "cutoff".equals(targetName) ? 1 :
                ("pan".equals(targetName) ? 2 : ("pitch".equals(targetName) ? 3 :
                ("reverb".equals(targetName) || "reverbsend".equals(targetName) ? 4 : 0)));
            float amount = (float)route.optDouble("amount", 0.0);
            float rate = (float)route.optDouble("rateHz", 0.2);
            double phaseDegrees = route.optDouble("phase", 0.0);
            float phase = (float)Math.toRadians(phaseDegrees);
            float targetLimit = target == 1 ? 2f : (target == 2 ? 1f : (target == 3 ? 12f : 0.35f));
            if (source == 0 || target == 0 || Float.isNaN(amount) || Float.isInfinite(amount) ||
                Float.isNaN(rate) || Float.isInfinite(rate) ||
                Double.isNaN(phaseDegrees) || Double.isInfinite(phaseDegrees) ||
                Math.abs(amount) > targetLimit || rate < 0.01f || rate > 8f ||
                phase < -6.284f || phase > 6.284f)
                throw new JSONException("إعداد modMatrix غير صالح: تحقق من source وtarget وamount وrateHz.");
            result[i] = new ModulationRoute(source, target, amount, rate, phase);
        }
        return result;
    }

    private static ScaleConfig parseScale(JSONObject scale) throws JSONException {
        if (scale == null || !scale.optBoolean("enabled", true))
            return new ScaleConfig(0, new int[]{0,2,4,5,7,9,11}, false, false);
        String root = scale.optString("root", "C").trim().toUpperCase(Locale.ROOT);
        int rootPitch = pitchClass(root);
        String mode = scale.optString("mode", "major").toLowerCase(Locale.ROOT);
        int[] intervals;
        switch (mode) {
            case "major": intervals = new int[]{0,2,4,5,7,9,11}; break;
            case "minor": case "aeolian": intervals = new int[]{0,2,3,5,7,8,10}; break;
            case "dorian": intervals = new int[]{0,2,3,5,7,9,10}; break;
            case "phrygian": intervals = new int[]{0,1,3,5,7,8,10}; break;
            case "lydian": intervals = new int[]{0,2,4,6,7,9,11}; break;
            case "mixolydian": intervals = new int[]{0,2,4,5,7,9,10}; break;
            case "locrian": intervals = new int[]{0,1,3,5,6,8,10}; break;
            case "pentatonic_major": intervals = new int[]{0,2,4,7,9}; break;
            case "pentatonic_minor": intervals = new int[]{0,3,5,7,10}; break;
            default: throw new JSONException("scale.mode غير معروف.");
        }
        return new ScaleConfig(rootPitch, intervals, true, scale.optBoolean("preserveChromaticFills", true));
    }

    private static int pitchClass(String note) throws JSONException {
        if (note.length() < 1) throw new JSONException("scale.root غير صالح.");
        char c = note.charAt(0);
        int pitch;
        switch (c) {
            case 'C': pitch = 0; break; case 'D': pitch = 2; break;
            case 'E': pitch = 4; break; case 'F': pitch = 5; break;
            case 'G': pitch = 7; break; case 'A': pitch = 9; break;
            case 'B': pitch = 11; break;
            default: throw new JSONException("scale.root يجب أن يكون نغمة مثل C أو F#.");
        }
        if (note.length() > 2)
            throw new JSONException("scale.root يجب أن يكون نغمة مثل C أو F#.");
        if (note.length() == 2) {
            if (note.charAt(1) == '#') pitch++;
            else if (note.charAt(1) == 'B') pitch--;
            else throw new JSONException("scale.root يجب أن يكون نغمة مثل C أو F#.");
        }
        return Math.floorMod(pitch, 12);
    }

    private static double quantizeToScale(double frequency, ScaleConfig scale) {
        int midi = (int)Math.round(69.0 + 12.0 * (Math.log(frequency / 440.0) / Math.log(2.0)));
        int best = midi;
        int bestDistance = Integer.MAX_VALUE;
        for (int candidate = midi - 6; candidate <= midi + 6; candidate++) {
            if (!scale.allowed[Math.floorMod(candidate, 12)]) continue;
            int distance = Math.abs(candidate - midi);
            if (distance < bestDistance || (distance == bestDistance && candidate < best)) {
                best = candidate; bestDistance = distance;
            }
        }
        return 440.0 * Math.pow(2.0, (best - 69) / 12.0);
    }

    private static boolean isHatName(String note) {
        String value = note.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return value.equals("hat") || value.equals("hi_hat") || value.equals("hihat") ||
            value.equals("closed_hat") || value.equals("open_hat") || value.equals("pedal_hat");
    }

    private static boolean isKickName(String note) {
        String value = note.toLowerCase(Locale.ROOT);
        return value.equals("kick") || value.equals("bass") || value.equals("dum") ||
            value.equals("doom") || value.equals("boom") || value.equals("low_boom");
    }

    private static double deterministicUnit(int trackIndex, int noteIndex, double beat) {
        long value = 0x9E3779B97F4A7C15L ^ ((long)trackIndex * 0xBF58476D1CE4E5B9L);
        value ^= ((long)noteIndex * 0x94D049BB133111EBL);
        value ^= Double.doubleToLongBits(beat);
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return (value & 0x7fffffffL) / (double)0x7fffffffL;
    }

    private static double noteFrequency(String name) throws JSONException {
        if (name.length() < 2) throw new JSONException("اسم النغمة غير صحيح: " + name);
        char letter = Character.toUpperCase(name.charAt(0));
        int semitone;
        switch (letter) {
            case 'C': semitone = 0; break; case 'D': semitone = 2; break;
            case 'E': semitone = 4; break; case 'F': semitone = 5; break;
            case 'G': semitone = 7; break; case 'A': semitone = 9; break;
            case 'B': semitone = 11; break;
            default: throw new JSONException("نغمة غير معروفة: " + name);
        }
        int index = 1;
        if (name.charAt(index) == '#') { semitone++; index++; }
        else if (name.charAt(index) == 'b') { semitone--; index++; }
        int octave;
        try { octave = Integer.parseInt(name.substring(index)); }
        catch (Exception e) { throw new JSONException("صيغة النغمة يجب أن تكون مثل C4 أو F#5."); }
        int midi = (octave + 1) * 12 + semitone;
        if (midi < 12 || midi > 119) throw new JSONException("النغمة خارج المجال: " + name);
        return 440.0 * Math.pow(2.0, (midi - 69) / 12.0);
    }
}