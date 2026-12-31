#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <new>

typedef struct _fluid_hashtable_t fluid_settings_t;
typedef struct _fluid_synth_t fluid_synth_t;

extern "C" {
fluid_settings_t *new_fluid_settings(void);
void delete_fluid_settings(fluid_settings_t *settings);
int fluid_settings_setnum(fluid_settings_t *settings, const char *name, double value);
int fluid_settings_setint(fluid_settings_t *settings, const char *name, int value);
fluid_synth_t *new_fluid_synth(fluid_settings_t *settings);
void delete_fluid_synth(fluid_synth_t *synth);
int fluid_synth_sfload(fluid_synth_t *synth, const char *filename, int reset_presets);
int fluid_synth_program_select(fluid_synth_t *synth, int channel, int soundfont_id,
                               int bank, int program);
int fluid_synth_cc(fluid_synth_t *synth, int channel, int control, int value);
int fluid_synth_noteon(fluid_synth_t *synth, int channel, int key, int velocity);
int fluid_synth_noteoff(fluid_synth_t *synth, int channel, int key);
int fluid_synth_all_sounds_off(fluid_synth_t *synth, int channel);
int fluid_synth_write_float(fluid_synth_t *synth, int frames,
                            void *left, int left_offset, int left_increment,
                            void *right, int right_offset, int right_increment);
}

struct NativeFluid {
    fluid_settings_t *settings = nullptr;
    fluid_synth_t *synth = nullptr;
    int soundfont_id = -1;
};

static NativeFluid *fromHandle(jlong handle) {
    return reinterpret_cast<NativeFluid *>(static_cast<intptr_t>(handle));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeCreate(JNIEnv *, jclass, jint sampleRate) {
    NativeFluid *state = new (std::nothrow) NativeFluid();
    if (!state) return 0;
    state->settings = new_fluid_settings();
    if (!state->settings) {
        delete state;
        return 0;
    }

    const int rate = std::max(22050, std::min(48000, static_cast<int>(sampleRate)));
    fluid_settings_setnum(state->settings, "synth.sample-rate", rate);
    // Keep headroom for the app's stereo mixer and limiter when many notes overlap.
    fluid_settings_setnum(state->settings, "synth.gain", 0.25);
    fluid_settings_setint(state->settings, "synth.polyphony", 96);
    fluid_settings_setint(state->settings, "synth.reverb.active", 1);
    fluid_settings_setint(state->settings, "synth.chorus.active", 1);
    state->synth = new_fluid_synth(state->settings);
    if (!state->synth) {
        delete_fluid_settings(state->settings);
        delete state;
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(state));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeLoadSoundFont(
    JNIEnv *env, jclass, jlong handle, jstring path) {
    NativeFluid *state = fromHandle(handle);
    if (!state || !state->synth || !path) return -1;
    const char *utf = env->GetStringUTFChars(path, nullptr);
    if (!utf) return -1;
    int id = fluid_synth_sfload(state->synth, utf, 1);
    env->ReleaseStringUTFChars(path, utf);
    state->soundfont_id = id;
    return id;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeNoteOn(
    JNIEnv *, jclass, jlong handle, jint soundFontId, jint channel, jint bank,
    jint program, jint key, jint velocity, jfloat volume, jfloat pan,
    jfloat reverbSend, jfloat chorusSend) {
    NativeFluid *state = fromHandle(handle);
    if (!state || !state->synth || soundFontId < 0 ||
        channel < 0 || channel > 15 || bank < 0 || bank > 16383 ||
        key < 0 || key > 127) return JNI_FALSE;
    int selected = fluid_synth_program_select(state->synth, channel, soundFontId,
        bank, std::max(0, std::min(127, (int)program)));
    if (selected != 0) return JNI_FALSE;
    const int midiVolume = std::max(0, std::min(127, (int)(volume * 127.0f + 0.5f)));
    const int midiPan = std::max(0, std::min(127, (int)(64.0f + pan * 63.0f + 0.5f)));
    const int midiReverb = std::max(0, std::min(127,
        (int)(std::max(0.0f, std::min(0.35f, reverbSend)) * (127.0f / 0.35f) + 0.5f)));
    const int midiChorus = std::max(0, std::min(127,
        (int)(std::max(0.0f, std::min(1.0f, chorusSend)) * 127.0f + 0.5f)));
    fluid_synth_cc(state->synth, channel, 7, midiVolume);
    fluid_synth_cc(state->synth, channel, 10, midiPan);
    fluid_synth_cc(state->synth, channel, 91, midiReverb);
    fluid_synth_cc(state->synth, channel, 93, midiChorus);
    return fluid_synth_noteon(state->synth, channel, key,
        std::max(1, std::min(127, (int)velocity))) == 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeNoteOff(
    JNIEnv *, jclass, jlong handle, jint channel, jint key) {
    NativeFluid *state = fromHandle(handle);
    if (!state || !state->synth || channel < 0 || channel > 15 ||
        key < 0 || key > 127) return;
    fluid_synth_noteoff(state->synth, channel, key);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeRender(
    JNIEnv *env, jclass, jlong handle, jfloatArray output, jint frames) {
    NativeFluid *state = fromHandle(handle);
    if (!state || !state->synth || !output || frames <= 0) return;
    const jsize length = env->GetArrayLength(output);
    if (length < frames * 2) return;
    jfloat *samples = env->GetFloatArrayElements(output, nullptr);
    if (!samples) return;
    std::memset(samples, 0, static_cast<size_t>(frames) * 2U * sizeof(jfloat));
    fluid_synth_write_float(state->synth, frames,
        samples, 0, 2, samples, 1, 2);
    env->ReleaseFloatArrayElements(output, samples, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeAllSoundsOff(
    JNIEnv *, jclass, jlong handle) {
    NativeFluid *state = fromHandle(handle);
    if (!state || !state->synth) return;
    for (int channel = 0; channel < 16; ++channel)
        fluid_synth_all_sounds_off(state->synth, channel);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sokoon_player_FluidSynthEngine_nativeDestroy(
    JNIEnv *, jclass, jlong handle) {
    NativeFluid *state = fromHandle(handle);
    if (!state) return;
    if (state->synth) delete_fluid_synth(state->synth);
    if (state->settings) delete_fluid_settings(state->settings);
    delete state;
}
