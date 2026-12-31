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
    public interface Listener { void onFinished(); }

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
    private volatile Thread worker;
    private volatile Mixer activeMixer;
    private Listener listener;

    public synchronized void setListener(Listener listener) { this.listener = listener; }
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
        // Keep roughly 90 ms queued to absorb short CPU scheduling delays on modest phones.
        int targetBufferBytes = RENDER_BLOCK_FRAMES * 4 * 8;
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
            mixer = new Mixer(score, SAMPLE_RATE);
            activeMixer = mixer;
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
        } catch (Exception ignored) {
            // Playback errors are contained; the UI/service remains alive.
        } finally {
            running.set(false);
            paused = false;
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
        private final ScoreParser.Score score;
        private final int sampleRate;
        private final long[] eventStartFrames;
        private final Voice[] voices = new Voice[MAX_POLYPHONY];
        private int eventCursor = 0;
        private long framePosition = 0;
        private long voiceSerial = 0;
        private int stolenVoiceCount = 0;
        private double limiterGain = 1.0;
        private double duckGain = 1.0;
        private final double duckReleaseCoefficient;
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
            this.score = score;
            this.sampleRate = sampleRate;
            this.framesPerBar = Math.max(1L, Math.round((60.0 / score.bpm) * score.beatsPerBar * sampleRate));
            for (java.util.Map.Entry<String, Double> cue : score.cuePoints.entrySet())
                cueFrames.put(cue.getKey(), Math.max(0L, Math.round(cue.getValue() * 60.0 / score.bpm * sampleRate)));
            this.duckReleaseCoefficient = score.sidechainEnabled
                ? 1.0 - Math.exp(-1.0 / (Math.max(1, score.sidechainReleaseMs) * sampleRate / 1000.0))
                : 1.0;
            int fxSize = Math.max(256, (int)(sampleRate * 0.22));
            this.fxLeft = new float[fxSize];
            this.fxRight = new float[fxSize];
            this.fxDelayLeft = Math.max(1, (int)(sampleRate * 0.091));
            this.fxDelayRight = Math.max(1, (int)(sampleRate * 0.137));
            DrumSampleBank.preload(score.events, sampleRate);
            SampleWavBank.preload(score.events, sampleRate);
            boolean hasBass = false;
            for (ScoreParser.Event event : score.events) hasBass |= event.bass;
            BassSampleBank.preload(sampleRate, hasBass);
            this.eventStartFrames = new long[score.events.size()];
            for (int i = 0; i < score.events.size(); i++) {
                eventStartFrames[i] = Math.max(0L,
                    Math.round(score.events.get(i).startSeconds * sampleRate));
            }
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
            Arrays.fill(fxLeft, 0f);
            Arrays.fill(fxRight, 0f);
            fxCursor = 0;
            fxTailFrames = 0;
            duckGain = 1.0;
        }

        boolean isFinished() {
            // A live loop or queued cue is still scheduled work, even when the
            // current pass has consumed its final event.
            if (loopEnabled || pendingCueTargetFrame >= 0) return false;
            if (eventCursor < score.events.size()) return false;
            for (Voice voice : voices) if (voice.active) return false;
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
                // One scheduling pass per event boundary, not once per sample.
                while (eventCursor < score.events.size() &&
                       eventStartFrames[eventCursor] <= framePosition) {
                    startVoice(score.events.get(eventCursor), energy);
                    eventCursor++;
                }

                int segmentFrames = frames - outFrame;
                if (eventCursor < score.events.size()) {
                    long untilNextEvent = eventStartFrames[eventCursor] - framePosition;
                    if (untilNextEvent > 0)
                        segmentFrames = (int)Math.min(segmentFrames, untilNextEvent);
                }
                if (pendingCueTargetFrame >= 0 && pendingCueApplyFrame > framePosition)
                    segmentFrames = (int)Math.min(segmentFrames, pendingCueApplyFrame - framePosition);
                if (loopEnabled && loopEndFrame > framePosition)
                    segmentFrames = (int)Math.min(segmentFrames, loopEndFrame - framePosition);
                if (segmentFrames <= 0) continue;

                int segmentEnd = outFrame + segmentFrames;
                while (outFrame < segmentEnd) {
                    double left = 0.0;
                    double right = 0.0;
                    double sendLeft = 0.0;
                    double sendRight = 0.0;
                    for (Voice voice : voices) {
                        if (!voice.active) continue;
                        float sample = voice.nextSample(sampleRate, transposeRatio);
                        double voiceGain = (score.sidechainEnabled && voice.isBass) ? duckGain : 1.0;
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
            }
            return frames;
        }

        private static double softClip(double value) {
            // Fast rational approximation of tanh, suitable for every audio sample.
            double square = value * value;
            return value * (27.0 + square) / (27.0 + 9.0 * square);
        }

        private void startVoice(ScoreParser.Event event, float energy) {
            if (event.muted || event.energyMin > energy) return;
            if (score.sidechainEnabled && event.kick)
                duckGain = Math.min(duckGain, score.sidechainBassGain);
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
        boolean energyResponse;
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
        float[] oneShot;
        float[] bassTransient;

        void start(ScoreParser.Event event, int sampleRate, long serial) {
            this.event = event;
            this.active = true;
            this.pan = event.pan;
            this.eventVolume = event.volume;
            this.serial = serial;
            this.family = InstrumentCatalog.family(event.instrument);
            this.isBass = event.bass;
            this.energyResponse = event.energyResponse;
            this.volumeAutomation = event.volumeAutomation;
            this.cutoffAutomation = event.cutoffAutomation;
            this.reverbSend = (event.kick || event.bass) ? 0f : event.reverbSend;
            this.delaySend = (event.kick || event.bass) ? 0f : event.delaySend;
            this.glideFromHz = event.glideFromHz;
            this.glideFrames = event.glideFromHz > 0.0 && event.glideMs > 0f
                ? Math.max(1L, (long)(event.glideMs * sampleRate / 1000.0)) : 0L;
            this.filterMode = event.filterMode;
            this.filterStartAlpha = 1.0 - Math.exp(-2.0 * Math.PI * event.filterFromHz / sampleRate);
            this.filterEndAlpha = 1.0 - Math.exp(-2.0 * Math.PI * event.filterToHz / sampleRate);
            this.filterStartSeconds = event.filterStartSeconds;
            this.filterEndSeconds = event.filterEndSeconds;
            this.filterState = 0.0;
            this.age = 0L;
            this.phase = 0.0;
            this.phase2 = 0.0;
            this.lfoPhase = 0.0;
            this.baseHz = event.frequency;
            this.randomState = ((long)(event.frequency * 997.0) ^ serial) + 0x1234abcdL;
            if (family >= 20) {
                oneShot = family == 30
                    ? SampleWavBank.get(event.sampleKey, sampleRate)
                    : DrumSampleBank.get(event.instrument, event.note, sampleRate, (int)(serial % 3));
                bassTransient = null;
                long noteFrames = Math.max(1L, (long)(event.durationSeconds * sampleRate));
                totalFrames = Math.max(1L, Math.min(noteFrames, oneShot.length));
            } else {
                oneShot = null;
                bassTransient = family == 6 ? BassSampleBank.get(sampleRate, (int)(serial % 3)) : null;
                totalFrames = Math.max(1L, (long)(event.durationSeconds * sampleRate));
            }
        }

        boolean finished() { return !active; }

        float nextSample(int sampleRate, float transposeRatio) {
            if (!active) return 0f;

            if (family >= 20) {
                float value = (oneShot != null && age < oneShot.length) ? oneShot[(int)age] : 0f;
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

            double hz = baseHz;
            if (glideFrames > 0 && age < glideFrames) {
                double glideProgress = age / (double)glideFrames;
                hz = glideFromHz + (baseHz - glideFromHz) * glideProgress;
            }
            hz *= transposeRatio;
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
                case 8: value = fundamental * .68 + WaveTables.sine(phase * 2.99) * .23 + WaveTables.sine(phase * 5.01) * .09; break;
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

        private float applyFilter(float input, int sampleRate) {
            if (filterMode == 0) return input;
            double time = event.startSeconds + age / (double)sampleRate;
            double progress = filterEndSeconds > filterStartSeconds
                ? Math.max(0.0, Math.min(1.0,
                    (time - filterStartSeconds) / (filterEndSeconds - filterStartSeconds)))
                : 1.0;
            double alpha = filterStartAlpha + (filterEndAlpha - filterStartAlpha) * progress;
            if (cutoffAutomation != null) {
                double cutoff = cutoffAutomation.valueAt(time, 12000f);
                alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoff / sampleRate);
            }
            filterState += alpha * (input - filterState);
            return filterMode == 1 ? (float)filterState : (float)(input - filterState);
        }

        private static double saw(double phase) { return WaveTables.saw(phase); }
        private static double triangle(double phase) { return WaveTables.triangle(phase); }
    }
}
