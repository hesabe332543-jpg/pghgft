package com.sokoon.player;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Arrays;

/**
 * Sample-clock based polyphonic synthesizer.
 *
 * All score tracks are flattened and sorted by ScoreParser. Each event is
 * converted to an output-frame position once, then mixed at that exact frame.
 * A fixed voice pool avoids creating thousands of short-lived objects while
 * playback is running.
 */
public final class AudioEngine {
    public interface Listener {
        void onFinished();
        default void onError(String message) {}
        default void onWarning(String message) {}
        default void onEngineReady(String engineStatus) {}
    }

    static final int SAMPLE_RATE = 44100;
    static final int RENDER_BLOCK_FRAMES = 512;
    static final int MAX_POLYPHONY = 64;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean paused = false;
    private volatile float masterVolume = 0.78f;
    private volatile float masterEnergy = 0.75f;
    private volatile float masterTransposeRatio = 1.0f;
    private volatile long renderedFrames = 0;
    private volatile AudioTrack track;
    private volatile String soundFontPath;
    private volatile boolean soundFontOnlyMode = false;
    private volatile Thread worker;
    private volatile Mixer activeMixer;
    private Listener listener;

    public synchronized void setListener(Listener listener) { this.listener = listener; }
    public void setSoundFontPath(String path) { soundFontPath = path; }
    public void setSoundFontOnlyMode(boolean enabled) { soundFontOnlyMode = enabled; }
    public void setVolume(float value) { masterVolume = Math.max(0f, Math.min(1f, value)); }
    public float getVolume() { return masterVolume; }
    public void setEnergy(float value) { masterEnergy = Math.max(0f, Math.min(1f, value)); }
    public float getEnergy() { return masterEnergy; }
    public void setLiveTranspose(float semitones) {
        float clamped = Math.max(-24f, Math.min(24f, semitones));
        masterTransposeRatio = (float)Math.pow(2.0, clamped / 12.0);
    }
    public long getPositionMillis() { return renderedFrames * 1000L / SAMPLE_RATE; }
    public boolean isPlaying() { return running.get() && !paused; }
    public boolean requestCue(String name) {
        Mixer mixer = activeMixer;
        return mixer != null && mixer.requestCue(name);
    }
    public boolean toggleLoopBars(int bars) {
        Mixer mixer = activeMixer;
        return mixer != null && mixer.toggleLoopBars(bars);
    }
    public boolean isLoopEnabled() {
        Mixer mixer = activeMixer;
        return mixer != null && mixer.isLoopEnabled();
    }

    public synchronized void play(ScoreParser.Score score) {
        stop();
        renderedFrames = 0;
        paused = false;

        int minBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        // AudioTrack's streaming queue absorbs short scheduling delays; keep roughly 140 ms queued.
        int targetBufferBytes = RENDER_BLOCK_FRAMES * 4 * 12;
        if (minBytes <= 0) minBytes = targetBufferBytes;
        int bufferBytes = Math.max(minBytes, targetBufferBytes);

        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();
        AudioFormat format = new AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build();

        AudioTrack created = new AudioTrack(attributes, format, bufferBytes,
            AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
        if (created.getState() != AudioTrack.STATE_INITIALIZED) {
            created.release();
            throw new IllegalStateException("تعذر تهيئة محرك الصوت في الهاتف.");
        }

        track = created;
        running.set(true);
        worker = new Thread(() -> renderLoop(score, created), "Sokoon-Audio");
        worker.setPriority(Thread.MAX_PRIORITY);
        worker.start();
    }

    public synchronized void pause() {
        if (!running.get() || paused) return;
        paused = true;
        try { if (track != null) track.pause(); } catch (Exception ignored) {}
    }

    public synchronized void resume() {
        if (!running.get() || !paused) return;
        paused = false;
        try { if (track != null) track.play(); } catch (Exception ignored) {}
    }

    public synchronized void stop() {
        running.set(false);
        paused = false;
        AudioTrack current = track;
        if (current != null) {
            // pause interrupts a blocking write; the render thread owns final release.
            try { current.pause(); } catch (Exception ignored) {}
        }
        Thread oldWorker = worker;
        worker = null;
        if (oldWorker != null && oldWorker != Thread.currentThread()) {
            try { oldWorker.join(900); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        if (oldWorker == null && current != null) {
            try { current.release(); } catch (Exception ignored) {}
            if (track == current) track = null;
        }
    }

    private void renderLoop(ScoreParser.Score score, AudioTrack local) {
        short[] pcm = new short[RENDER_BLOCK_FRAMES * 2];
        boolean completedNaturally = false;
        Mixer mixer = null;
        try {
            // Build and preload the mixer on the audio worker, never on the UI thread.
            mixer = new Mixer(score, SAMPLE_RATE, soundFontPath, soundFontOnlyMode);
            activeMixer = mixer;
            Listener callback = listener;
            if (callback != null) {
                callback.onEngineReady(mixer.getEngineStatus());
                if (mixer.getSoundFontWarning() != null)
                    callback.onWarning(mixer.getSoundFontWarning());
            }
            local.play();
            while (running.get()) {
                if (paused) {
                    sleepBriefly();
                    continue;
                }

                int frames = mixer.render(pcm, RENDER_BLOCK_FRAMES, masterVolume, masterEnergy, masterTransposeRatio);
                if (frames <= 0) break;

                // Keep a partially written block until it has been fully queued.
                // AudioTrack may return a short write when pause() interrupts WRITE_BLOCKING.
                int totalSamples = frames * 2;
                int offset = 0;
                while (offset < totalSamples && running.get()) {
                    if (paused) {
                        sleepBriefly();
                        continue;
                    }
                    int written = local.write(pcm, offset, totalSamples - offset, AudioTrack.WRITE_BLOCKING);
                    if (written < 0) {
                        if (written == AudioTrack.ERROR_DEAD_OBJECT)
                            throw new IllegalStateException("انقطع مسار الصوت في Android.");
                        throw new IllegalStateException("تعذرت كتابة الصوت: " + written);
                    }
                    if (written == 0) {
                        sleepBriefly();
                    } else {
                        offset += written;
                    }
                }

                if (!running.get()) break;
                renderedFrames = mixer.getFramePosition();
                if (mixer.isFinished()) {
                    completedNaturally = true;
                    break;
                }
            }
        } catch (Exception error) {
            // Keep the player process alive, but surface native/SoundFont failures clearly.
            Listener callback = listener;
            if (callback != null) {
                String message = error.getMessage() == null
                    ? "تعذر تشغيل الصوت." : error.getMessage();
                callback.onError(message);
            }
        } finally {
            running.set(false);
            paused = false;
            if (mixer != null) mixer.close();
            try { local.pause(); } catch (Exception ignored) {}
            try { local.flush(); } catch (Exception ignored) {}
            try { local.stop(); } catch (Exception ignored) {}
            try { local.release(); } catch (Exception ignored) {}
            if (track == local) track = null;
            if (activeMixer == mixer) activeMixer = null;
            if (worker == Thread.currentThread()) worker = null;
            Listener callback = listener;
            if (completedNaturally && callback != null) callback.onFinished();
        }
    }

    private static void sleepBriefly() {
        try { Thread.sleep(4); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /**
     * Shared offline/real-time mixer. The event queue is flattened, sorted and
     * frame-quantized once. Events with identical startFrame are all activated
     * before that output frame is mixed, so they begin sample-synchronously.
     */
    static final class Mixer {
        private static final long SOUNDFONT_RELEASE_TAIL_SECONDS = 3L;

        private static final class SoundFontNoteOff {
            final long frame;
            final int eventIndex;
            final int channel;
            SoundFontNoteOff(long frame, int eventIndex, int channel) {
                this.frame = frame;
                this.eventIndex = eventIndex;
                this.channel = channel;
            }
        }

        private final ScoreParser.Score score;
        private final int sampleRate;
        private final FluidSynthEngine soundFontEngine;
        private final String soundFontWarning;
        private final boolean soundFontOnlyMode;
        private final String engineStatus;
        private final int[] soundFontPitchByEvent;
        private final int[] soundFontChannelByEvent;
        private final SoundFontNoteOff[] soundFontNoteOffs;
        private final float[] soundFontBuffer = new float[RENDER_BLOCK_FRAMES * 2];
        private int soundFontNoteOffCursor = 0;
        private int activeSoundFontNotes = 0;
        private long soundFontTailFrames = 0;
        private final long[] eventStartFrames;
        private final Voice[] voices = new Voice[MAX_POLYPHONY];
        private int eventCursor = 0;
        private long framePosition = 0;
        private long voiceSerial = 0;
        private int stolenVoiceCount = 0;
        private double limiterGain = 1.0;
        private double duckGain = 1.0;
        private final double duckReleaseCoefficient;
        private double maskDuckGain = 1.0;
        private double subBassDuckGain = 1.0;
        private long maskHoldFrames = 0;
        private long subBassHoldFrames = 0;
        private final double dynamicEqReleaseCoefficient;
        private final float[] fxLeft;
        private final float[] fxRight;
        private final int fxDelayLeft;
        private final int fxDelayRight;
        private int fxCursor = 0;
        private long fxTailFrames = 0;
        private final long framesPerBar;
        private final java.util.Map<String, Long> cueFrames = new java.util.HashMap<>();
        private volatile long pendingCueTargetFrame = -1;
        private volatile long pendingCueApplyFrame = -1;
        private volatile boolean loopEnabled = false;
        private long loopStartFrame = -1;
        private long loopEndFrame = -1;

        Mixer(ScoreParser.Score score, int sampleRate) {
            this(score, sampleRate, null, false);
        }

        Mixer(ScoreParser.Score score, int sampleRate, String soundFontPath) {
            this(score, sampleRate, soundFontPath, false);
        }

        Mixer(ScoreParser.Score score, int sampleRate, String soundFontPath,
              boolean soundFontOnlyMode) {
            this.score = score;
            this.sampleRate = sampleRate;
            this.soundFontOnlyMode = soundFontOnlyMode;
            FluidSynthEngine loadedSoundFont = null;
            String loadWarning = null;

            if (soundFontOnlyMode) {
                if (soundFontPath == null || soundFontPath.trim().isEmpty())
                    throw new IllegalStateException("وضع SoundFont فقط مفعّل، لكن لم يتم اختيار مكتبة SF2. استورد مكتبة ثم فعّلها.");
                if (!FluidSynthEngine.isLibraryAvailable())
                    throw new IllegalStateException("مكتبة FluidSynth الأصلية غير متاحة في هذا البناء. لن يتم تشغيل المحرك الداخلي بدلًا منها.");
                String unsupportedInstrument = firstUnsupportedSoundFontEvent(score);
                if (unsupportedInstrument != null)
                    throw new IllegalArgumentException("وضع SoundFont فقط لا يستطيع تشغيل الآلة «" +
                        unsupportedInstrument + "» أو إحدى ميزاتها الحالية. أزل مؤثرات Glide / Filter / Automation / Modulation عنها، أو أوقف وضع SoundFont فقط.");
                if (!usesSoundFont(score))
                    throw new IllegalArgumentException("لا توجد نغمات قابلة للتشغيل في هذه المقطوعة عبر SoundFont.");
                try {
                    loadedSoundFont = new FluidSynthEngine(soundFontPath, sampleRate);
                } catch (RuntimeException error) {
                    throw new IllegalStateException("تعذر تحميل SoundFont: " +
                        (error.getMessage() == null ? "ملف غير صالح" : error.getMessage()) +
                        ". لم يتم الرجوع إلى المحرك الداخلي لأن وضع SoundFont فقط مفعّل.", error);
                }
            } else if (soundFontPath != null && !soundFontPath.trim().isEmpty() && usesSoundFont(score)) {
                try {
                    loadedSoundFont = new FluidSynthEngine(soundFontPath, sampleRate);
                } catch (RuntimeException error) {
                    loadWarning = "تعذر تحميل مكتبة SoundFont (" +
                        (error.getMessage() == null ? "ملف غير صالح" : error.getMessage()) +
                        "). تم الرجوع تلقائيًا إلى محرك سكون الداخلي.";
                }
            }
            this.soundFontEngine = loadedSoundFont;
            this.soundFontWarning = loadWarning;
            String bankName = soundFontPath == null ? "" : new java.io.File(soundFontPath).getName();
            this.engineStatus = loadedSoundFont == null
                ? "محرك سكون الداخلي"
                : (soundFontOnlyMode ? "SoundFont فقط · " : "FluidSynth مع التوافق الداخلي · ") + bankName;
            this.framesPerBar = Math.max(1L, Math.round((60.0 / score.bpm) * score.beatsPerBar * sampleRate));
            for (java.util.Map.Entry<String, Double> cue : score.cuePoints.entrySet())
                cueFrames.put(cue.getKey(), Math.max(0L, Math.round(cue.getValue() * 60.0 / score.bpm * sampleRate)));
            this.duckReleaseCoefficient = score.sidechainEnabled
                ? 1.0 - Math.exp(-1.0 / (Math.max(1, score.sidechainReleaseMs) * sampleRate / 1000.0))
                : 1.0;
            this.dynamicEqReleaseCoefficient = score.dynamicEqEnabled
                ? 1.0 - Math.exp(-1.0 / (Math.max(1, score.dynamicEqReleaseMs) * sampleRate / 1000.0))
                : 1.0;
            int fxSize = Math.max(256, (int)(sampleRate * 0.22));
            this.fxLeft = new float[fxSize];
            this.fxRight = new float[fxSize];
            this.fxDelayLeft = Math.max(1, (int)(sampleRate * 0.091));
            this.fxDelayRight = Math.max(1, (int)(sampleRate * 0.137));
            if (!soundFontOnlyMode) {
                DrumSampleBank.preload(score.events, sampleRate);
                SampleWavBank.preload(score.events, sampleRate);
                boolean hasBass = false;
                for (ScoreParser.Event event : score.events) hasBass |= event.bass;
                BassSampleBank.preload(sampleRate, hasBass);
            }
            this.eventStartFrames = new long[score.events.size()];
            for (int i = 0; i < score.events.size(); i++) {
                eventStartFrames[i] = Math.max(0L,
                    Math.round(score.events.get(i).startSeconds * sampleRate));
            }

            soundFontPitchByEvent = new int[score.events.size()];
            soundFontChannelByEvent = new int[score.events.size()];
            Arrays.fill(soundFontPitchByEvent, -1);
            Arrays.fill(soundFontChannelByEvent, -1);
            java.util.ArrayList<SoundFontNoteOff> noteOffs = new java.util.ArrayList<>();
            if (soundFontEngine != null) {
                for (int i = 0; i < score.events.size(); i++) {
                    ScoreParser.Event event = score.events.get(i);
                    int channel = midiChannelForEvent(event);
                    if (channel >= 0 && canUseSoundFont(event)) {
                        long endFrame = eventStartFrames[i] +
                            Math.max(1L, Math.round(event.durationSeconds * sampleRate));
                        noteOffs.add(new SoundFontNoteOff(endFrame, i, channel));
                    }
                }
            }
            noteOffs.sort(java.util.Comparator.comparingLong(item -> item.frame));
            soundFontNoteOffs = noteOffs.toArray(new SoundFontNoteOff[0]);

            for (int i = 0; i < voices.length; i++) voices[i] = new Voice();
        }

        long getFramePosition() { return framePosition; }
        boolean isLoopEnabled() { return loopEnabled; }
        int getStolenVoiceCount() { return stolenVoiceCount; }

        boolean requestCue(String name) {
            Long target = cueFrames.get(name);
            if (target == null) return false;
            long applyAt = ((framePosition / framesPerBar) + 1L) * framesPerBar;
            long durationFrames = Math.round(score.durationSeconds * sampleRate);
            if (applyAt >= durationFrames) return false;
            pendingCueTargetFrame = target;
            pendingCueApplyFrame = applyAt;
            return true;
        }

        boolean toggleLoopBars(int bars) {
            if (loopEnabled) { loopEnabled = false; return false; }
            if (bars < 1 || bars > 16) return false;
            long start = ((framePosition / framesPerBar) + 1L) * framesPerBar;
            long end = start + framesPerBar * bars;
            long durationFrames = Math.round(score.durationSeconds * sampleRate);
            if (end > durationFrames) end = durationFrames;
            if (end - start < framesPerBar) return false;
            loopStartFrame = start;
            loopEndFrame = end;
            loopEnabled = true;
            return true;
        }

        private int firstEventAtOrAfter(long frame) {
            int low = 0, high = eventStartFrames.length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (eventStartFrames[mid] < frame) low = mid + 1; else high = mid;
            }
            return low;
        }

        private void jumpToFrame(long frame) {
            if (loopEnabled && (frame < loopStartFrame || frame >= loopEndFrame))
                loopEnabled = false;
            framePosition = Math.max(0L, frame);
            eventCursor = firstEventAtOrAfter(framePosition);
            for (Voice voice : voices) voice.active = false;
            if (soundFontEngine != null) soundFontEngine.allSoundsOff();
            Arrays.fill(soundFontPitchByEvent, -1);
            Arrays.fill(soundFontChannelByEvent, -1);
            activeSoundFontNotes = 0;
            soundFontTailFrames = 0;
            soundFontNoteOffCursor = firstSoundFontNoteOffAtOrAfter(framePosition);
            Arrays.fill(fxLeft, 0f);
            Arrays.fill(fxRight, 0f);
            fxCursor = 0;
            fxTailFrames = 0;
            duckGain = 1.0;
            maskDuckGain = 1.0;
            subBassDuckGain = 1.0;
            maskHoldFrames = 0;
            subBassHoldFrames = 0;
        }

        boolean isFinished() {
            // A live loop or queued cue is still scheduled work, even when the
            // current pass has consumed its final event.
            if (loopEnabled || pendingCueTargetFrame >= 0) return false;
            if (eventCursor < score.events.size()) return false;
            for (Voice voice : voices) if (voice.active) return false;
            if (activeSoundFontNotes > 0 || soundFontTailFrames > 0) return false;
            return fxTailFrames <= 0;
        }

        int render(short[] output, int requestedFrames, float volume) {
            return render(output, requestedFrames, volume, 0.75f, 1.0f);
        }

        int render(short[] output, int requestedFrames, float volume, float energy) {
            return render(output, requestedFrames, volume, energy, 1.0f);
        }

        int render(short[] output, int requestedFrames, float volume, float energy,
                   float transposeRatio) {
            int frames = Math.max(0, Math.min(requestedFrames, output.length / 2));
            int outFrame = 0;

            while (outFrame < frames) {
                if (loopEnabled && framePosition >= loopEndFrame) jumpToFrame(loopStartFrame);
                if (pendingCueTargetFrame >= 0 && framePosition >= pendingCueApplyFrame) {
                    long target = pendingCueTargetFrame;
                    pendingCueTargetFrame = -1;
                    pendingCueApplyFrame = -1;
                    jumpToFrame(target);
                }
                // Release due SoundFont notes before starting notes on the same frame.
                while (soundFontNoteOffCursor < soundFontNoteOffs.length &&
                       soundFontNoteOffs[soundFontNoteOffCursor].frame <= framePosition) {
                    SoundFontNoteOff noteOff = soundFontNoteOffs[soundFontNoteOffCursor++];
                    int pitch = soundFontPitchByEvent[noteOff.eventIndex];
                    if (pitch >= 0 && soundFontEngine != null) {
                        soundFontEngine.noteOff(noteOff.channel, pitch);
                        soundFontPitchByEvent[noteOff.eventIndex] = -1;
                        soundFontChannelByEvent[noteOff.eventIndex] = -1;
                        if (activeSoundFontNotes > 0) activeSoundFontNotes--;
                        if (activeSoundFontNotes == 0)
                            soundFontTailFrames = sampleRate * SOUNDFONT_RELEASE_TAIL_SECONDS;
                    }
                }

                // One scheduling pass per event boundary, not once per sample.
                while (eventCursor < score.events.size() &&
                       eventStartFrames[eventCursor] <= framePosition) {
                    startVoice(score.events.get(eventCursor), energy, eventCursor, transposeRatio);
                    eventCursor++;
                }

                int segmentFrames = frames - outFrame;
                if (eventCursor < score.events.size()) {
                    long untilNextEvent = eventStartFrames[eventCursor] - framePosition;
                    if (untilNextEvent > 0)
                        segmentFrames = (int)Math.min(segmentFrames, untilNextEvent);
                }
                if (soundFontNoteOffCursor < soundFontNoteOffs.length) {
                    long untilSoundFontOff = soundFontNoteOffs[soundFontNoteOffCursor].frame - framePosition;
                    if (untilSoundFontOff > 0)
                        segmentFrames = (int)Math.min(segmentFrames, untilSoundFontOff);
                }
                if (pendingCueTargetFrame >= 0 && pendingCueApplyFrame > framePosition)
                    segmentFrames = (int)Math.min(segmentFrames, pendingCueApplyFrame - framePosition);
                if (loopEnabled && loopEndFrame > framePosition)
                    segmentFrames = (int)Math.min(segmentFrames, loopEndFrame - framePosition);
                if (segmentFrames <= 0) continue;

                if (!hasActiveVoice() && activeSoundFontNotes == 0 &&
                    soundFontTailFrames <= 0 && fxTailFrames <= 0) {
                    int firstSample = outFrame * 2;
                    int endSample = (outFrame + segmentFrames) * 2;
                    Arrays.fill(output, firstSample, endSample, (short)0);
                    advanceSilentState(segmentFrames);
                    framePosition += segmentFrames;
                    outFrame += segmentFrames;
                    continue;
                }

                int segmentStartFrame = outFrame;
                boolean renderSoundFont = soundFontEngine != null &&
                    (activeSoundFontNotes > 0 || soundFontTailFrames > 0);
                if (renderSoundFont) soundFontEngine.render(soundFontBuffer, segmentFrames);

                int segmentEnd = outFrame + segmentFrames;
                while (outFrame < segmentEnd) {
                    double left = 0.0;
                    double right = 0.0;
                    double sendLeft = 0.0;
                    double sendRight = 0.0;
                    for (Voice voice : voices) {
                        if (!voice.active) continue;
                        float sample = voice.nextSample(sampleRate, transposeRatio);
                        if (score.dynamicEqEnabled && voice.maskable)
                            sample = voice.applyDynamicMask(sample, maskDuckGain, score.dynamicLowMidCutHz, sampleRate);
                        double voiceGain = (score.sidechainEnabled && voice.isBass) ? duckGain : 1.0;
                        if (score.dynamicEqEnabled && voice.isSubBass) voiceGain *= subBassDuckGain;
                        if (voice.energyResponse) voiceGain *= 0.55 + 0.45 * energy;
                        double leftPan = voice.pan > 0 ? 1.0 - voice.pan : 1.0;
                        double rightPan = voice.pan < 0 ? 1.0 + voice.pan : 1.0;
                        left += sample * leftPan * voiceGain;
                        right += sample * rightPan * voiceGain;

                        double send = voice.reverbSend * 0.55 + voice.delaySend;
                        if (send > 0.0) {
                            sendLeft += sample * leftPan * send * voiceGain;
                            sendRight += sample * rightPan * send * voiceGain;
                        }
                    }

                    if (renderSoundFont) {
                        int sfIndex = (outFrame - segmentStartFrame) * 2;
                        left += soundFontBuffer[sfIndex];
                        right += soundFontBuffer[sfIndex + 1];
                    }

                    int readLeft = fxCursor - fxDelayLeft;
                    int readRight = fxCursor - fxDelayRight;
                    if (readLeft < 0) readLeft += fxLeft.length;
                    if (readRight < 0) readRight += fxRight.length;
                    double echoLeft = fxLeft[readLeft];
                    double echoRight = fxRight[readRight];
                    left += echoLeft * 0.20;
                    right += echoRight * 0.20;
                    fxLeft[fxCursor] = (float)(sendLeft + echoRight * 0.16);
                    fxRight[fxCursor] = (float)(sendRight + echoLeft * 0.16);
                    fxCursor++;
                    if (fxCursor >= fxLeft.length) fxCursor = 0;
                    if (Math.abs(sendLeft) + Math.abs(sendRight) > 0.00001)
                        fxTailFrames = Math.max(fxTailFrames, (long)(sampleRate * 0.36));
                    else if (fxTailFrames > 0) fxTailFrames--;

                    if (score.sidechainEnabled && duckGain < 0.99999) {
                        duckGain += (1.0 - duckGain) * duckReleaseCoefficient;
                        if (duckGain > 0.99999) duckGain = 1.0;
                    }
                    if (score.dynamicEqEnabled) {
                        if (maskHoldFrames > 0) maskHoldFrames--;
                        else if (maskDuckGain < 0.99999) {
                            maskDuckGain += (1.0 - maskDuckGain) * dynamicEqReleaseCoefficient;
                            if (maskDuckGain > 0.99999) maskDuckGain = 1.0;
                        }
                        if (subBassHoldFrames > 0) subBassHoldFrames--;
                        else if (subBassDuckGain < 0.99999) {
                            subBassDuckGain += (1.0 - subBassDuckGain) * dynamicEqReleaseCoefficient;
                            if (subBassDuckGain > 0.99999) subBassDuckGain = 1.0;
                        }
                    }

                    double outputPeak = Math.max(Math.abs(left), Math.abs(right)) *
                        Math.max(0.0, volume) * 1.22;
                    double targetGain = outputPeak > 0.88 ? 0.88 / outputPeak : 1.0;
                    double coefficient = targetGain < limiterGain ? 0.24 : 0.0018;
                    limiterGain += (targetGain - limiterGain) * coefficient;

                    double gain = Math.max(0.0, volume) * 1.22 * limiterGain;
                    left = softClip(left * gain);
                    right = softClip(right * gain);
                    output[outFrame * 2] = (short)(Math.max(-1.0, Math.min(1.0, left)) * 32767.0);
                    output[outFrame * 2 + 1] = (short)(Math.max(-1.0, Math.min(1.0, right)) * 32767.0);

                    outFrame++;
                    framePosition++;
                }
                if (soundFontTailFrames > 0)
                    soundFontTailFrames = Math.max(0L, soundFontTailFrames - segmentFrames);
            }
            return frames;
        }

        private boolean hasActiveVoice() {
            for (Voice voice : voices) if (voice.active) return true;
            return false;
        }

        private int firstSoundFontNoteOffAtOrAfter(long frame) {
            int low = 0, high = soundFontNoteOffs.length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (soundFontNoteOffs[mid].frame < frame) low = mid + 1;
                else high = mid;
            }
            return low;
        }

        static boolean usesSoundFont(ScoreParser.Score score) {
            if (score == null || !FluidSynthEngine.isLibraryAvailable()) return false;
            for (ScoreParser.Event event : score.events) {
                if (midiChannelForEvent(event) >= 0 &&
                    canUseSoundFont(score, event)) return true;
            }
            return false;
        }

        private static String firstUnsupportedSoundFontEvent(ScoreParser.Score score) {
            if (score == null) return "المقطوعة فارغة";
            for (ScoreParser.Event event : score.events) {
                if (event.muted || event.volume <= 0.00001f) continue;
                if (midiChannelForEvent(event) < 0 || !canUseSoundFont(score, event))
                    return event.instrument == null ? "آلة غير معروفة" : event.instrument;
            }
            return null;
        }

        private boolean canUseSoundFont(ScoreParser.Event event) {
            return canUseSoundFont(score, event);
        }

        private static boolean canUseSoundFont(ScoreParser.Score score, ScoreParser.Event event) {
            int family = InstrumentCatalog.family(event.instrument);
            if (event.muted || event.volume <= 0.00001f || family == 30 ||
                event.glideMs > 0f || event.filterMode != 0 ||
                event.volumeAutomation != null || event.cutoffAutomation != null ||
                event.delaySend > 0.00001f ||
                (event.modulations != null && event.modulations.length > 0))
                return false;
            // GM percussion is routed to MIDI channel 10 only when the chosen
            // SF2 explicitly exposes a drum bank (normally bank 128).
            if (family == 20 && event.soundFontProgram >= 0 &&
                event.soundFontBank < 128) return false;
            if (score.sidechainEnabled && (event.bass || event.kick)) return false;
            if (score.dynamicEqEnabled &&
                (event.bass || event.kick || event.leadRole ||
                 family == 2 || family == 7 || family == 15))
                return false;
            return true;
        }

        private static int midiChannelForEvent(ScoreParser.Event event) {
            if (InstrumentCatalog.family(event.instrument) == 20) return 9;
            return midiChannelForTrack(event.trackIndex);
        }

        private static int midiChannelForTrack(int trackIndex) {
            if (trackIndex < 0 || trackIndex >= 15) return -1;
            return trackIndex < 9 ? trackIndex : trackIndex + 1; // reserve MIDI channel 10 for drums
        }

        private static int midiKeyForEvent(ScoreParser.Event event, float transposeRatio) {
            if (InstrumentCatalog.family(event.instrument) == 20) {
                String drum = event.note == null ? "" :
                    event.note.toLowerCase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_');
                if (drum.matches("^[a-g][#b]?-?\\d+$"))
                    return midiKeyFromFrequency(event.frequency);
                switch (drum) {
                    case "kick": case "kick_drum": case "bass_drum": case "bassdrum":
                    case "steel_kick": case "hit": return 36;
                    case "kick2": case "bass_drum_2": return 35;
                    case "rim": case "side_stick": case "side_snare": return 37;
                    case "snare": case "snare_drum": case "ghost_snare": return 38;
                    case "clap": return 39;
                    case "electric_snare": return 40;
                    case "closed_hat": case "hat": case "hihat": case "hi_hat":
                    case "closed_hi_hat": return 42;
                    case "pedal_hat": case "pedal_hi_hat": return 44;
                    case "open_hat": case "open_hi_hat": return 46;
                    case "low_floor_tom": return 43;
                    case "low_tom": return 45;
                    case "tom": case "low_mid_tom": return 47;
                    case "hi_mid_tom": return 48;
                    case "high_tom": return 50;
                    case "crash": case "crash_cymbal": return 49;
                    case "ride": case "ride_cymbal": return 51;
                    case "china": case "china_cymbal": return 52;
                    case "ride_bell": return 53;
                    case "tambourine": return 54;
                    case "splash": case "splash_cymbal": return 55;
                    case "cowbell": return 56;
                    case "crash2": return 57;
                    case "vibraslap": return 58;
                    case "bongo": case "bongo_high": return 60;
                    case "bongo_low": return 61;
                    case "conga_mute": return 62;
                    case "conga_open": return 63;
                    case "conga": return 64;
                    case "timbales_high": return 65;
                    case "timbales_low": return 66;
                    case "agogo_high": return 67;
                    case "agogo": case "agogo_low": return 68;
                    case "cabasa": return 69;
                    case "maracas": return 70;
                    case "whistle_low": return 71;
                    case "whistle_high": return 72;
                    case "guiro_short": return 73;
                    case "guiro": case "guiro_long": return 74;
                    case "claves": return 75;
                    case "woodblock_high": return 76;
                    case "woodblock": case "woodblock_low": return 77;
                    case "cuica_mute": return 78;
                    case "cuica": case "cuica_open": return 79;
                    case "triangle_mute": return 80;
                    case "triangle": case "triangle_open": return 81;
                    default: return 36;
                }
            }
            return midiKeyFromFrequency(event.frequency *
                Math.max(0.25, Math.min(4.0, transposeRatio)), event.scaleMask);
        }

        private static int midiKeyFromFrequency(double frequency) {
            return midiKeyFromFrequency(frequency, 0);
        }

        private static int midiKeyFromFrequency(double frequency, int scaleMask) {
            int midi = (int)Math.round(69.0 + 12.0 *
                (Math.log(frequency / 440.0) / Math.log(2.0)));
            if (scaleMask == 0) return Math.max(0, Math.min(127, midi));
            int best = midi;
            int bestDistance = Integer.MAX_VALUE;
            for (int candidate = midi - 12; candidate <= midi + 12; candidate++) {
                if ((scaleMask & (1 << Math.floorMod(candidate, 12))) == 0) continue;
                int distance = Math.abs(candidate - midi);
                if (distance < bestDistance || (distance == bestDistance && candidate < best)) {
                    best = candidate;
                    bestDistance = distance;
                }
            }
            return Math.max(0, Math.min(127, best));
        }

        String getSoundFontWarning() { return soundFontWarning; }
        String getEngineStatus() { return engineStatus; }

        void close() {
            if (soundFontEngine != null) soundFontEngine.close();
        }

        private void advanceSilentState(int frames) {
            if (frames <= 0) return;
            if (score.sidechainEnabled && duckGain < 0.99999)
                duckGain = 1.0 - (1.0 - duckGain) *
                    Math.pow(1.0 - duckReleaseCoefficient, frames);
            if (!score.dynamicEqEnabled) return;
            long maskHeld = Math.min(maskHoldFrames, (long)frames);
            maskHoldFrames -= maskHeld;
            long maskReleaseFrames = frames - maskHeld;
            if (maskReleaseFrames > 0 && maskDuckGain < 0.99999)
                maskDuckGain = 1.0 - (1.0 - maskDuckGain) *
                    Math.pow(1.0 - dynamicEqReleaseCoefficient, maskReleaseFrames);
            long subHeld = Math.min(subBassHoldFrames, (long)frames);
            subBassHoldFrames -= subHeld;
            long subReleaseFrames = frames - subHeld;
            if (subReleaseFrames > 0 && subBassDuckGain < 0.99999)
                subBassDuckGain = 1.0 - (1.0 - subBassDuckGain) *
                    Math.pow(1.0 - dynamicEqReleaseCoefficient, subReleaseFrames);
        }

        private static double softClip(double value) {
            // Fast rational approximation of tanh, suitable for every audio sample.
            double square = value * value;
            return value * (27.0 + square) / (27.0 + 9.0 * square);
        }

        private void startVoice(ScoreParser.Event event, float energy,
                                int eventIndex, float transposeRatio) {
            if (event.muted || event.volume <= 0.00001f || event.energyMin > energy) return;
            if (score.sidechainEnabled && event.kick)
                duckGain = Math.min(duckGain, score.sidechainBassGain);
            if (score.dynamicEqEnabled && event.leadRole) {
                maskDuckGain = Math.min(maskDuckGain, score.dynamicMaskGain);
                maskHoldFrames = Math.max(maskHoldFrames,
                    Math.max(1L, (long)(event.durationSeconds * sampleRate)));
            }
            if (score.dynamicEqEnabled && event.kick) {
                subBassDuckGain = Math.min(subBassDuckGain, score.dynamicSubBassGain);
                subBassHoldFrames = Math.max(subBassHoldFrames, sampleRate / 8L);
            }

            if (soundFontEngine != null && canUseSoundFont(event)) {
                int channel = midiChannelForEvent(event);
                int family = InstrumentCatalog.family(event.instrument);
                int bank = event.soundFontProgram >= 0
                    ? event.soundFontBank : (family == 20 ? 128 : 0);
                int program = event.soundFontProgram >= 0
                    ? event.soundFontProgram : (family == 20 ? 0 : InstrumentCatalog.gmProgram(event.instrument));
                int key = midiKeyForEvent(event, transposeRatio);
                float energyGain = event.energyResponse ? (0.55f + 0.45f * energy) : 1.0f;
                // event.volume already includes note velocity; keep velocity
                // for SoundFont layer selection without multiplying it twice.
                float trackGain = event.velocity > 0.0001f
                    ? event.volume / event.velocity : event.volume;
                boolean started = channel >= 0 && soundFontEngine.noteOn(channel,
                    bank, program, key,
                    Math.max(1, Math.min(127, Math.round(event.velocity * 127f))),
                    Math.max(0f, Math.min(1f, trackGain * energyGain)),
                    event.pan, event.reverbSend, event.chorusSend);
                if (started) {
                    soundFontPitchByEvent[eventIndex] = key;
                    soundFontChannelByEvent[eventIndex] = channel;
                    activeSoundFontNotes++;
                    return;
                }
                if (soundFontOnlyMode)
                    throw new IllegalStateException("مكتبة SoundFont لا تحتوي الصوت المطلوب للآلة «" +
                        event.instrument + "» (بنك " + bank + "، برنامج " + program + "). لم يتم استخدام المحرك الداخلي.");
            }

            if (soundFontOnlyMode)
                throw new IllegalStateException("تعذّر إرسال الآلة «" + event.instrument +
                    "» إلى محرك SoundFont. لم يتم استخدام المحرك الداخلي.");

            Voice selected = null;
            for (Voice voice : voices) {
                if (!voice.active) { selected = voice; break; }
            }
            if (selected == null) {
                // Steal the quietest voice; for ties, replace the oldest one.
                selected = voices[0];
                for (int i = 1; i < voices.length; i++) {
                    Voice candidate = voices[i];
                    if (candidate.eventVolume < selected.eventVolume ||
                        (candidate.eventVolume == selected.eventVolume && candidate.serial < selected.serial)) {
                        selected = candidate;
                    }
                }
                stolenVoiceCount++;
            }
            selected.start(event, sampleRate, ++voiceSerial);
        }
    }

    /** Reusable voice slot; triggering a new note resets it instead of allocating. */
    static final class Voice {
        ScoreParser.Event event;
        boolean active = false;
        float pan;
        float eventVolume;
        long totalFrames;
        long age;
        long serial;
        int family;
        boolean isBass;
        boolean isSubBass;
        boolean maskable;
        boolean energyResponse;
        float velocity;
        double secondsPerBeat;
        ScoreParser.ModulationRoute[] modulations;
        double baseReverbSend;
        double modPitchRatio = 1.0;
        double modCutoffMultiplier = 1.0;
        double dynamicMaskLowState;
        float[] oneShotSecondary;
        double oneShotBlend;
        ScoreParser.AutomationCurve volumeAutomation;
        ScoreParser.AutomationCurve cutoffAutomation;
        float reverbSend;
        float delaySend;
        double glideFromHz;
        long glideFrames;
        int filterMode;
        double filterStartAlpha;
        double filterEndAlpha;
        double filterStartSeconds;
        double filterEndSeconds;
        double filterState;
        double phase;
        double phase2;
        double lfoPhase;
        long randomState;
        double baseHz;
        double currentPitchHz;
        float[] oneShot;
        float[] bassTransient;

        void start(ScoreParser.Event event, int sampleRate, long serial) {
            this.event = event;
            this.active = true;
            this.pan = event.pan;
            this.eventVolume = event.volume;
            this.velocity = event.velocity;
            this.secondsPerBeat = event.secondsPerBeat;
            this.modulations = event.modulations;
            this.baseReverbSend = (event.kick || event.bass) ? 0.0 : event.reverbSend;
            this.modPitchRatio = 1.0;
            this.modCutoffMultiplier = 1.0;
            this.dynamicMaskLowState = 0.0;
            this.serial = serial;
            this.family = InstrumentCatalog.family(event.instrument);
            this.isBass = event.bass;
            this.isSubBass = event.bass && event.frequency <= 120.0;
            this.maskable = family == 2 || family == 7 || family == 15;
            this.energyResponse = event.energyResponse;
            this.volumeAutomation = event.volumeAutomation;
            this.cutoffAutomation = event.cutoffAutomation;
            this.reverbSend = (event.kick || event.bass) ? 0f : event.reverbSend;
            this.delaySend = (event.kick || event.bass) ? 0f : event.delaySend;
            this.glideFromHz = event.glideFromHz;
            this.glideFrames = event.glideFromHz > 0.0 && event.glideMs > 0f
                ? Math.max(1L, (long)(event.glideMs * sampleRate / 1000.0)) : 0L;
            this.filterMode = event.filterMode;
            boolean hasCutoffMod = false;
            for (ScoreParser.ModulationRoute route : event.modulations)
                if (route.target == 1) { hasCutoffMod = true; break; }
            if (hasCutoffMod && this.filterMode == 0) this.filterMode = 1;
            float initialCutoff = hasCutoffMod && event.filterMode == 0 ? 12000f : event.filterFromHz;
            float endingCutoff = hasCutoffMod && event.filterMode == 0 ? 12000f : event.filterToHz;
            this.filterStartAlpha = 1.0 - Math.exp(-2.0 * Math.PI * initialCutoff / sampleRate);
            this.filterEndAlpha = 1.0 - Math.exp(-2.0 * Math.PI * endingCutoff / sampleRate);
            this.filterStartSeconds = event.filterStartSeconds;
            this.filterEndSeconds = event.filterEndSeconds;
            this.filterState = 0.0;
            this.age = 0L;
            this.phase = 0.0;
            this.phase2 = 0.0;
            this.lfoPhase = 0.0;
            this.baseHz = event.frequency;
            this.currentPitchHz = event.frequency;
            this.randomState = ((long)(event.frequency * 997.0) ^ serial) + 0x1234abcdL;
            if (family >= 20) {
                oneShotSecondary = null;
                oneShotBlend = 0.0;
                if (family == 30) {
                    oneShot = SampleWavBank.get(event.sampleKey, sampleRate);
                } else {
                    double layerPosition = Math.max(0.0, Math.min(1.0, event.velocity)) * 2.0;
                    int lowerLayer = Math.min(2, (int)Math.floor(layerPosition));
                    int upperLayer = Math.min(2, lowerLayer + 1);
                    oneShotBlend = layerPosition - lowerLayer;
                    oneShot = DrumSampleBank.get(event.instrument, event.note, sampleRate,
                        (int)(serial % 3), lowerLayer);
                    oneShotSecondary = upperLayer == lowerLayer ? null :
                        DrumSampleBank.get(event.instrument, event.note, sampleRate,
                            (int)(serial % 3), upperLayer);
                }
                bassTransient = null;
                long noteFrames = Math.max(1L, (long)(event.durationSeconds * sampleRate));
                totalFrames = Math.max(1L, Math.min(noteFrames, oneShot.length));
            } else {
                oneShot = null;
                oneShotSecondary = null;
                oneShotBlend = 0.0;
                bassTransient = family == 6 ? BassSampleBank.get(sampleRate, (int)(serial % 3)) : null;
                totalFrames = Math.max(1L, (long)(event.durationSeconds * sampleRate));
            }
        }

        boolean finished() { return !active; }

        float nextSample(int sampleRate, float transposeRatio) {
            if (!active) return 0f;
            if ((age & 31L) == 0L) {
                updateModulation(sampleRate);
                double targetHz = baseHz;
                if (glideFrames > 0 && age < glideFrames) {
                    double glideProgress = age / (double)glideFrames;
                    targetHz = glideFromHz + (baseHz - glideFromHz) * glideProgress;
                }
                targetHz *= transposeRatio * modPitchRatio;
                if (event.scaleMask != 0) targetHz = quantizeToScale(targetHz, event.scaleMask);
                currentPitchHz = targetHz;
            }

            if (family >= 20) {
                float value = (oneShot != null && age < oneShot.length) ? oneShot[(int)age] : 0f;
                if (oneShotSecondary != null && age < oneShotSecondary.length)
                    value += (oneShotSecondary[(int)age] - value) * oneShotBlend;
                value = applyFilter(value, sampleRate);
                double remaining = (totalFrames - age) / (double)sampleRate;
                double release = Math.min(1.0, remaining / .009);
                age++;
                if (age >= totalFrames) active = false;
                return (float)(value * release * event.volume * .42 * automationVolume(sampleRate));
            }

            double seconds = age / (double)sampleRate;
            double progress = age / (double)totalFrames;
            double envelope;
            if (family == 1 || family == 11) {
                envelope = Math.exp(-seconds * (family == 1 ? 3.4 : 2.1));
            } else if (family == 2 || family == 7 || family == 12 || family == 15) {
                double attack = Math.min(1.0, seconds /
                    Math.min(.7, Math.max(.035, event.durationSeconds * .22)));
                envelope = attack * (0.82 - 0.28 * progress);
            } else if (family == 3) {
                envelope = Math.min(1.0, seconds / .055) * (0.9 - .12 * progress);
            } else if (family == 4 || family == 8) {
                envelope = Math.min(1.0, seconds / .006) * Math.exp(-seconds * (family == 4 ? 2.8 : 3.8));
            } else if (family == 6) {
                envelope = Math.min(1.0, seconds / .012) * (0.92 - .18 * progress);
            } else {
                envelope = Math.min(1.0, seconds / .035) * (0.95 - .2 * progress);
            }

            double remaining = (totalFrames - age) / (double)sampleRate;
            envelope *= Math.min(1.0, remaining / .035);

            double hz = currentPitchHz;
            if (family == 2 || family == 5 || family == 9 || family == 12) {
                lfoPhase += 2.0 * Math.PI * 5.0 / sampleRate;
                if (lfoPhase >= 2.0 * Math.PI) lfoPhase -= 2.0 * Math.PI;
                hz *= 1.0 + 0.0035 * WaveTables.sine(lfoPhase);
            }

            phase += 2.0 * Math.PI * hz / sampleRate;
            if (phase >= 2.0 * Math.PI) phase -= 2.0 * Math.PI;
            phase2 += 2.0 * Math.PI * hz * 2.01 / sampleRate;
            if (phase2 >= 2.0 * Math.PI) phase2 -= 2.0 * Math.PI;
            double fundamental = WaveTables.sine(phase);
            double harmonic = WaveTables.sine(phase2);
            double value;
            switch (family) {
                case 1: value = fundamental * .78 + harmonic * .16 + WaveTables.sine(phase * 3.01) * .06; break;
                case 2: value = saw(phase) * .48 + fundamental * .35 + harmonic * .17; break;
                case 3: value = fundamental * .88 + WaveTables.sine(phase * 3.0) * .09 + WaveTables.sine(phase * 4.0) * .03; break;
                case 4: value = fundamental * .58 + WaveTables.sine(phase * 2.76) * .27 + WaveTables.sine(phase * 4.1) * .15; break;
                case 5: value = saw(phase) * .26 + fundamental * .57 + WaveTables.sine(phase * 3.0) * .17; break;
                case 6: value = triangle(phase) * .72 + fundamental * .28; break;
                case 7: value = saw(phase) * .34 + fundamental * .48 + harmonic * .18; break;
                case 8: {
                    double second = WaveTables.sine(phase * 2.99);
                    double fifth = WaveTables.sine(phase * 5.01);
                    double soft = fundamental * .78 + second * .17 + fifth * .05;
                    double medium = fundamental * .68 + second * .23 + fifth * .09;
                    double hard = fundamental * .54 + second * .27 + fifth * .19;
                    double layerPosition = Math.max(0.0, Math.min(1.0, velocity)) * 2.0;
                    if (layerPosition < 1.0)
                        value = soft + (medium - soft) * layerPosition;
                    else
                        value = medium + (hard - medium) * (layerPosition - 1.0);
                    break;
                }
                case 9: value = saw(phase) * .55 + triangle(phase) * .3 + fundamental * .15; break;
                case 10: value = saw(phase) * .42 + fundamental * .58; break;
                case 11: value = fundamental * .65 + WaveTables.sine(phase * 3.93) * .24 + WaveTables.sine(phase * 6.1) * .11; break;
                case 12: value = saw(phase) * .45 + WaveTables.sine(phase * 1.99) * .4 + WaveTables.sine(phase * 3.01) * .15; break;
                case 15: value = fundamental * .48 + WaveTables.sine(phase * 2.0) * .27 + WaveTables.sine(phase * 3.0) * .17 + WaveTables.sine(phase * 5.0) * .08; break;
                default: value = fundamental; break;
            }

            if (family == 6 && bassTransient != null && age < bassTransient.length)
                value = value * 0.84 + bassTransient[(int)age] * 0.16;
            value = applyFilter((float)value, sampleRate);
            age++;
            if (age >= totalFrames) active = false;
            return (float)(value * envelope * event.volume * .42 * automationVolume(sampleRate));
        }

        private double automationVolume(int sampleRate) {
            if (volumeAutomation == null) return 1.0;
            double time = event.startSeconds + age / (double)sampleRate;
            return Math.max(0.0, Math.min(1.0, volumeAutomation.valueAt(time, 1f)));
        }

        private void updateModulation(int sampleRate) {
            double seconds = event.startSeconds + age / (double)sampleRate;
            double panValue = event.pan;
            double pitchSemitones = 0.0;
            double cutoffOctaves = 0.0;
            double reverbValue = baseReverbSend;
            for (ScoreParser.ModulationRoute route : modulations) {
                double source;
                if (route.source == 1) source = Math.sin(2.0 * Math.PI * route.rateHz * seconds + route.phaseRadians);
                else if (route.source == 2) source = velocity;
                else source = Math.sin(2.0 * Math.PI * seconds / Math.max(0.001, secondsPerBeat) + route.phaseRadians);
                double amount = source * route.amount;
                if (route.target == 1) cutoffOctaves += amount;
                else if (route.target == 2) panValue += amount;
                else if (route.target == 3) pitchSemitones += amount;
                else if (route.target == 4) reverbValue += amount;
            }
            pan = (float)Math.max(-1.0, Math.min(1.0, panValue));
            pitchSemitones = Math.max(-24.0, Math.min(24.0, pitchSemitones));
            modPitchRatio = Math.pow(2.0, pitchSemitones / 12.0);
            modCutoffMultiplier = Math.pow(2.0, Math.max(-4.0, Math.min(4.0, cutoffOctaves)));
            reverbSend = (float)Math.max(0.0, Math.min(0.35, reverbValue));
        }

        float applyDynamicMask(float input, double maskGain, float lowMidCutHz, int sampleRate) {
            if (maskGain >= 0.99999) return input;
            double alpha = 1.0 - Math.exp(-2.0 * Math.PI * lowMidCutHz / sampleRate);
            dynamicMaskLowState += alpha * (input - dynamicMaskLowState);
            // A gentle low-mid carve plus a small level tuck gives the lead space.
            return (float)((input - dynamicMaskLowState * 0.28) * maskGain);
        }

        private static double quantizeToScale(double frequency, int scaleMask) {
            if (!(frequency > 0.0) || Double.isInfinite(frequency) || Double.isNaN(frequency))
                return 440.0;
            int midi = (int)Math.round(69.0 + 12.0 * (Math.log(frequency / 440.0) / Math.log(2.0)));
            int best = midi;
            int bestDistance = Integer.MAX_VALUE;
            for (int candidate = midi - 6; candidate <= midi + 6; candidate++) {
                if ((scaleMask & (1 << Math.floorMod(candidate, 12))) == 0) continue;
                int distance = Math.abs(candidate - midi);
                if (distance < bestDistance || (distance == bestDistance && candidate < best)) {
                    best = candidate; bestDistance = distance;
                }
            }
            return 440.0 * Math.pow(2.0, (best - 69) / 12.0);
        }

        private float applyFilter(float input, int sampleRate) {
            if (filterMode == 0) return input;
            double time = event.startSeconds + age / (double)sampleRate;
            double progress = filterEndSeconds > filterStartSeconds
                ? Math.max(0.0, Math.min(1.0,
                    (time - filterStartSeconds) / (filterEndSeconds - filterStartSeconds)))
                : 1.0;
            double alpha = filterStartAlpha + (filterEndAlpha - filterStartAlpha) * progress;
            double cutoff = -1.0;
            if (cutoffAutomation != null) cutoff = cutoffAutomation.valueAt(time, 12000f);
            if (cutoff > 0.0)
                alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoff * modCutoffMultiplier / sampleRate);
            else if (modCutoffMultiplier != 1.0)
                alpha = Math.min(0.9999, Math.max(0.0001,
                    1.0 - Math.pow(1.0 - alpha, modCutoffMultiplier)));
            filterState += alpha * (input - filterState);
            return filterMode == 1 ? (float)filterState : (float)(input - filterState);
        }

        private static double saw(double phase) { return WaveTables.saw(phase); }
        private static double triangle(double phase) { return WaveTables.triangle(phase); }
    }
}
