package com.sokoon.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Extensible instrument catalogue.
 *
 * The renderer uses lightweight synthesized timbres grouped by acoustic family.
 * This accepts a broad international instrument vocabulary; it does not claim
 * to reproduce every instrument with a sampled, concert-realistic recording.
 */
public final class InstrumentCatalog {
    private static final String[] GM_PROGRAM_NAMES = {
        "acoustic_grand_piano", "bright_acoustic_piano", "electric_grand_piano", "honky_tonk_piano",
        "electric_piano_1", "electric_piano_2", "harpsichord", "clavinet",
        "celesta", "glockenspiel", "music_box", "vibraphone",
        "marimba", "xylophone", "tubular_bells", "dulcimer",
        "drawbar_organ", "percussive_organ", "rock_organ", "church_organ",
        "reed_organ", "accordion", "harmonica", "tango_accordion",
        "acoustic_guitar_nylon", "acoustic_guitar_steel", "electric_guitar_jazz", "electric_guitar_clean",
        "electric_guitar_muted", "overdriven_guitar", "distortion_guitar", "guitar_harmonics",
        "acoustic_bass", "electric_bass_finger", "electric_bass_pick", "fretless_bass",
        "slap_bass_1", "slap_bass_2", "synth_bass_1", "synth_bass_2",
        "violin", "viola", "cello", "contrabass",
        "tremolo_strings", "pizzicato_strings", "orchestral_harp", "timpani",
        "string_ensemble_1", "string_ensemble_2", "synth_strings_1", "synth_strings_2",
        "choir_aahs", "voice_oohs", "synth_voice", "orchestra_hit",
        "trumpet", "trombone", "tuba", "muted_trumpet",
        "french_horn", "brass_section", "synth_brass_1", "synth_brass_2",
        "soprano_sax", "alto_sax", "tenor_sax", "baritone_sax",
        "oboe", "english_horn", "bassoon", "clarinet",
        "piccolo", "flute", "recorder", "pan_flute",
        "blown_bottle", "shakuhachi", "whistle", "ocarina",
        "lead_square", "lead_sawtooth", "lead_calliope", "lead_chiff",
        "lead_charang", "lead_voice", "lead_fifths", "lead_bass_lead",
        "pad_new_age", "pad_warm", "pad_polysynth", "pad_choir",
        "pad_bowed", "pad_metallic", "pad_halo", "pad_sweep",
        "fx_rain", "fx_soundtrack", "fx_crystal", "fx_atmosphere",
        "fx_brightness", "fx_goblins", "fx_echoes", "fx_scifi",
        "sitar", "banjo", "shamisen", "koto",
        "kalimba", "bag_pipe", "fiddle", "shanai",
        "tinkle_bell", "agogo", "steel_drums", "woodblock",
        "taiko_drum", "melodic_tom", "synth_drum", "reverse_cymbal",
        "guitar_fret_noise", "breath_noise", "seashore", "bird_tweet",
        "telephone_ring", "helicopter", "applause", "gunshot"
    };

    private static final Map<String, String> CANONICAL = new HashMap<>();
    private static final Map<String, Integer> FAMILY = new HashMap<>();

    // Family IDs consumed by AudioEngine:
    // 1 piano, 2 bowed strings, 3 flute-like, 4 mallet, 5 reed/wind,
    // 6 bass, 7 organ/pad, 8 plucked strings, 9 brass, 10 synth,
    // 11 electric keys, 12 free-reed, 15 voice, 20 percussion.
    static {
        add(1, "piano", "acoustic_piano", "grand_piano", "upright_piano",
            "honky_tonk_piano", "toy_piano", "prepared_piano", "felt_piano");

        add(11, "electric_piano", "rhodes", "wurlitzer", "wurli",
            "digital_piano", "clavinet", "electric_clavinet", "fm_piano");

        add(12, "accordion", "bandoneon", "concertina", "harmonium",
            "melodica", "harmonica", "mouth_organ", "sheng", "shēng");

        add(2, "strings", "string_ensemble", "string_section", "orchestral_strings",
            "violin", "fiddle", "viola", "cello", "violoncello", "contrabass_bowed",
            "nyckelharpa", "erhu", "gaohu", "zhonghu", "sarangi", "rebab",
            "rebec", "hardanger_fiddle", "morin_khuur", "kamancheh", "kokyu",
            "bowed_strings", "tremolo_strings", "pizzicato_strings");

        add(3, "flute", "concert_flute", "piccolo", "alto_flute", "bass_flute",
            "recorder", "soprano_recorder", "pan_flute", "panpipes", "shakuhachi",
            "bansuri", "dizi", "xiao", "ney", "nai", "kawala", "kawala_flute",
            "quena", "quenacho", "siku", "zampona", "tin_whistle", "low_whistle",
            "irish_flute", "ocarina", "fujara", "khlui", "bawu", "hulusi",
            "suling", "seruling", "venu", "venu_flute");

        add(5, "clarinet", "bass_clarinet", "contrabass_clarinet", "eb_clarinet",
            "oboe", "english_horn", "cor_anglais", "bassoon", "contrabassoon",
            "saxophone", "soprano_sax", "alto_sax", "tenor_sax", "baritone_sax",
            "bass_sax", "sopranino_sax", "duduk", "zurna", "mizmar", "shaw",
            "shawm", "bagpipe", "uilleann_pipes", "great_highland_bagpipe",
            "suona", "piri", "taepyeongso", "aulos", "crumhorn", "rauschpfeife",
            "recorder_reed", "harmonic_flute");

        add(9, "brass", "trumpet", "piccolo_trumpet", "bass_trumpet", "cornet",
            "flugelhorn", "french_horn", "horn", "mellophone", "trombone",
            "bass_trombone", "alto_trombone", "tuba", "euphonium", "baritone_horn",
            "sousaphone", "bugle", "natural_trumpet", "serpent", "ophicleide",
            "sackbut", "didgeridoo", "alphorn");

        add(4, "bell", "celesta", "glockenspiel", "vibraphone", "xylophone",
            "marimba", "tubular_bells", "church_bells", "crotales", "music_box",
            "kalimba", "mbira", "thumb_piano", "handpan", "hang_drum", "steelpan",
            "steel_drum", "tongue_drum", "metallophone", "santur",
            "yangqin", "hammered_dulcimer", "dulcimer_mallet", "gamelan_bell",
            "bonang", "gender", "saron", "gambang", "agung_bell");

        add(8, "guitar", "acoustic_guitar", "electric_guitar", "classical_guitar",
            "nylon_guitar", "steel_string_guitar", "steel_guitar", "slide_guitar",
            "resonator_guitar", "twelve_string_guitar", "seven_string_guitar",
            "bass_guitar", "oud", "ud", "lute", "mandolin", "mandola",
            "mandocello", "banjo", "five_string_banjo", "ukulele", "charango",
            "cuatro", "tres", "balalaika", "bouzouki", "saz", "baglama",
            "tambura", "tanbur", "setar", "sitar", "surbahar", "veena",
            "rudra_veena", "saraswati_veena", "koto", "guzheng", "guqin",
            "pipa", "sanxian", "shamisen", "biwa", "gayageum", "geomungo",
            "dan_tranh", "dan_bau", "dan_nguyet", "dan_ty_ba", "qanun",
            "kanun", "zither", "autoharp", "psaltery", "lyre", "harp",
            "lever_harp", "pedal_harp", "arpa", "kora", "ngoni", "berimbau",
            "mbira_plucked", "pizzicato", "plucked_strings", "guzheng_zither");

        add(6, "bass", "electric_bass", "acoustic_bass", "upright_bass",
            "double_bass", "contrabass", "fretless_bass", "synth_bass",
            "sub_bass", "bass_synth", "bass_guitar_low");

        add(7, "pad", "choir_pad", "synth_pad", "warm_pad", "ambient_pad",
            "organ", "pipe_organ", "church_organ", "reed_organ", "electric_organ",
            "hammond_organ", "drawbar_organ", "theatre_organ", "positive_organ",
            "portative_organ", "drone", "ambient", "string_pad");

        add(10, "synth", "synthesizer", "synth_lead", "lead_synth",
            "analog_synth", "digital_synth", "wavetable_synth", "fm_synth",
            "supersaw", "synth_brass", "synth_strings", "arp", "arpeggiator",
            "sequence", "electronic_lead", "chiptune", "chip_lead", "sfx_tone");

        add(15, "voice", "choir", "chorus", "vocal", "vocal_hum",
            "humming", "female_choir", "male_choir", "soprano_voice",
            "alto_voice", "tenor_voice", "bass_voice", "ahh_voice",
            "ooh_voice", "vocal_pad");

        // Family 30 is a user-imported PCM WAV one-shot instrument.
        add(30, "sample", "wav_sample", "audio_sample");

        add(20, "drums", "drum_kit", "percussion", "kick_drum", "bass_drum",
            "snare_drum", "side_snare", "hi_hat", "hihat", "closed_hat",
            "open_hat", "pedal_hat", "ride_cymbal", "crash_cymbal",
            "splash_cymbal", "china_cymbal", "cymbal", "gong", "tam_tam",
            "timpani", "orchestral_percussion", "tabla", "dayan", "bayan",
            "darbuka", "doumbek", "dumbek", "riq", "req", "daf", "dayereh",
            "bendir", "frame_drum", "tar_drum", "kanjira", "ghatam",
            "mridangam", "pakhawaj", "dhol", "dholak", "nagara", "davul",
            "tapan", "taiko", "odaiko", "shime_daiko", "tsuzumi", "conga",
            "bongo", "timbales", "cajon", "cajón", "claves", "shaker",
            "maracas", "guiro", "güiro", "cabasa", "cowbell", "triangle",
            "agogo", "woodblock", "temple_blocks", "vibraslap", "ratchet",
            "tambourine", "jingle_bells", "castanets", "finger_cymbals",
            "zills", "sleigh_bells", "rainstick", "thunder_sheet",
            "whip", "slapstick", "bell_tree", "mark_tree", "anvil",
            "brake_drum", "waterphone", "ocean_drum", "talking_drum",
            "udu", "shekere", "axatse", "rebolo", "surdo", "repinique",
            "pandeiro", "cuica", "caxixi", "berimbau_percussion",
            "steel_kick", "electronic_drums", "taiko_drum", "tubular_drum");

        alias("string", "strings");
        alias("strings_ensemble", "string_ensemble");
        alias("violin_section", "string_section");
        alias("electricpiano", "electric_piano");
        alias("grandpiano", "grand_piano");
        alias("acousticpiano", "acoustic_piano");
        alias("electricguitar", "electric_guitar");
        alias("acousticguitar", "acoustic_guitar");
        alias("classicalguitar", "classical_guitar");
        alias("steelstringguitar", "steel_string_guitar");
        alias("bassguitar", "bass_guitar");
        alias("synthpad", "synth_pad");
        alias("choirpad", "choir_pad");
        alias("hi-hat", "hi_hat");
        alias("highhat", "hi_hat");
        alias("kick", "kick_drum");
        alias("snare", "snare_drum");
        alias("tom", "orchestral_percussion");
        alias("crash", "crash_cymbal");
        alias("ride", "ride_cymbal");
        alias("tamborine", "tambourine");
        alias("oud_arabic", "oud");
        alias("qanun_arabic", "qanun");
        alias("arabic_oud", "oud");
        alias("arabic_qanun", "qanun");
        alias("persian_tar", "tar_drum");
        alias("sax", "saxophone");
        alias("tenorsax", "tenor_sax");
        alias("altosax", "alto_sax");
        alias("sopranosax", "soprano_sax");
        alias("baritonesax", "baritone_sax");
        alias("frenchhorn", "french_horn");
        alias("bassdrum", "bass_drum");
        alias("snaredrum", "snare_drum");
        alias("drumkit", "drum_kit");
        alias("tamtam", "tam_tam");
        alias("steel drum", "steel_drum");
        // Arabic names accepted in score JSON as well.
        alias("بيانو", "piano");
        alias("بيانو كبير", "grand_piano");
        alias("بيانو كهربائي", "electric_piano");
        alias("عود", "oud");
        alias("عود عربي", "oud");
        alias("قانون", "qanun");
        alias("ناي", "ney");
        alias("كمان", "violin");
        alias("فيولا", "viola");
        alias("تشيلو", "cello");
        alias("كونترباص", "double_bass");
        alias("جيتار", "guitar");
        alias("غيتار", "guitar");
        alias("جيتار كهربائي", "electric_guitar");
        alias("غيتار كهربائي", "electric_guitar");
        alias("قيثارة", "harp");
        alias("فلوت", "flute");
        alias("مزمار", "mizmar");
        alias("كلارينيت", "clarinet");
        alias("ساكسفون", "saxophone");
        alias("ساكسوفون", "saxophone");
        alias("ترومبيت", "trumpet");
        alias("ترومبون", "trombone");
        alias("هورن فرنسي", "french_horn");
        alias("بوق", "trumpet");
        alias("أكورديون", "accordion");
        alias("اورغ", "organ");
        alias("أورغ", "organ");
        alias("أرغن", "organ");
        alias("جرس", "bell");
        alias("أجراس", "bell");
        alias("ماريمبا", "marimba");
        alias("كاليمبا", "kalimba");
        alias("سينث", "synth");
        alias("طبول", "drums");
        alias("طبل", "drums");
        alias("طبلة", "tabla");
        alias("دربكة", "darbuka");
        alias("دف", "daf");
        alias("رق", "riq");
        alias("باس", "bass");
        alias("كورس", "choir");
        alias("كورال", "choir");

        // Expose every standard General MIDI melodic program as a selectable
        // SoundFont preset name, even when it has no dedicated internal timbre.
        for (int program = 0; program < GM_PROGRAM_NAMES.length; program++)
            add(gmFamily(program), GM_PROGRAM_NAMES[program]);
    }

    private InstrumentCatalog() {}

    private static void add(int family, String... names) {
        for (String name : names) {
            String key = key(name);
            CANONICAL.put(key, key);
            FAMILY.put(key, family);
        }
    }

    private static void alias(String alias, String canonical) {
        String target = key(canonical);
        if (FAMILY.containsKey(target)) CANONICAL.put(key(alias), target);
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT)
            .replaceAll("[\\s-]+", "_");
    }

    public static String canonical(String requested) {
        return CANONICAL.get(key(requested));
    }

    public static boolean isSupported(String requested) {
        return canonical(requested) != null;
    }

    public static boolean isPercussion(String canonicalName) {
        return family(canonicalName) == 20;
    }

    public static int family(String canonicalName) {
        Integer value = FAMILY.get(key(canonicalName));
        return value == null ? 10 : value;
    }

    private static int gmFamily(int program) {
        if (program <= 3) return 1;
        if (program <= 7) return 11;
        if (program <= 15) return 4;
        if (program <= 20) return 7;
        if (program <= 23) return 12;
        if (program <= 31) return 8;
        if (program <= 39) return 6;
        if (program <= 45) return 2;
        if (program == 46) return 8;
        if (program == 47) return 4;
        if (program <= 51) return 2;
        if (program <= 54) return 15;
        if (program == 55) return 10;
        if (program <= 61) return 9;
        if (program <= 63) return 10;
        if (program <= 71) return 5;
        if (program <= 79) return 3;
        if (program <= 87) return 10;
        if (program <= 95) return 7;
        if (program <= 103) return 10;
        if (program <= 107) return 8;
        if (program == 108) return 4;
        if (program == 109) return 5;
        if (program == 110) return 2;
        if (program == 111) return 5;
        if (program == 112) return 4;
        if (program <= 119) return 4;
        return 10;
    }

    public static String[] gmProgramNames() {
        return GM_PROGRAM_NAMES.clone();
    }

    /** Zero-based General MIDI program used by the optional SoundFont renderer. */
    public static int gmProgram(String instrument) {
        String name = canonical(instrument);
        if (name == null) name = "synth";
        for (int program = 0; program < GM_PROGRAM_NAMES.length; program++) {
            if (GM_PROGRAM_NAMES[program].equals(name)) return program;
        }
        switch (name) {
            case "electric_piano": case "rhodes": return 4;
            case "wurlitzer": case "wurli": return 5;
            case "clavinet": case "electric_clavinet": return 7;
            case "celesta": return 8;
            case "glockenspiel": return 9;
            case "music_box": return 10;
            case "vibraphone": return 11;
            case "marimba": case "kalimba": return 12;
            case "xylophone": return 13;
            case "tubular_bells": case "church_bells": return 14;
            case "drawbar_organ": case "hammond_organ": case "electric_organ": return 16;
            case "percussive_organ": return 17;
            case "church_organ": case "pipe_organ": return 19;
            case "accordion": case "bandoneon": case "concertina": return 21;
            case "harmonica": case "mouth_organ": return 22;
            case "steel_string_guitar": return 25;
            case "acoustic_guitar": case "classical_guitar": case "nylon_guitar": return 24;
            case "electric_guitar": return 27;
            case "muted_guitar": return 28;
            case "overdrive_guitar": return 29;
            case "distortion_guitar": return 30;
            case "banjo": case "five_string_banjo": return 105;
            case "sitar": case "surbahar": return 104;
            case "koto": case "guzheng": return 107;
            case "qanun": case "kanun": return 15;
            case "harp": case "pedal_harp": case "lever_harp": return 46;
            case "violin": case "fiddle": return 40;
            case "viola": return 41;
            case "cello": case "violoncello": return 42;
            case "double_bass": case "contrabass": return 43;
            case "tremolo_strings": return 44;
            case "pizzicato_strings": case "pizzicato": return 45;
            case "strings": case "string_ensemble": case "string_section": case "orchestral_strings": return 48;
            case "choir": case "voice": case "vocal_hum": return 52;
            case "trumpet": case "cornet": return 56;
            case "trombone": case "bass_trombone": return 57;
            case "tuba": case "euphonium": return 58;
            case "french_horn": case "horn": return 60;
            case "saxophone": case "alto_sax": return 65;
            case "tenor_sax": return 66;
            case "baritone_sax": return 67;
            case "oboe": return 68;
            case "english_horn": return 69;
            case "bassoon": return 70;
            case "clarinet": return 71;
            case "piccolo": return 72;
            case "ney": case "nai": case "bansuri": return 75;
            case "flute": case "concert_flute": return 73;
            case "recorder": return 74;
            case "pan_flute": case "panpipes": return 75;
            case "shakuhachi": return 77;
            case "ocarina": return 79;
            case "synth": case "synth_lead": case "lead_synth": return 81;
            case "pad": case "synth_pad": case "warm_pad": case "ambient_pad": return 89;
            case "choir_pad": case "vocal_pad": return 91;
            case "acoustic_bass": case "upright_bass": return 32;
            case "electric_bass": case "bass_guitar": return 33;
            case "fretless_bass": return 35;
            case "synth_bass": case "sub_bass": return 38;
            default:
                switch (family(name)) {
                    case 1: return 0;
                    case 2: return 40;
                    case 3: return 73;
                    case 4: return 11;
                    case 5: return 71;
                    case 6: return 32;
                    case 7: return 16;
                    case 8: return 24;
                    case 9: return 56;
                    case 10: return 81;
                    case 11: return 4;
                    case 12: return 21;
                    case 15: return 52;
                    default: return 0;
                }
        }
    }

    public static int size() {
        return FAMILY.size();
    }

    public static List<String> names() {
        List<String> values = new ArrayList<>(FAMILY.keySet());
        Collections.sort(values);
        return Collections.unmodifiableList(values);
    }
}
