package minitai.service;

import java.util.Locale;

/** Opt-in speaker labels from name cues and temporary, per-recording pitch profiles. */
final class SpeakerTracker {
    private static final double TOLERANCE_HZ = 45;
    private static final int CONFIRM_FRAMES = 30;
    private static final String[] INTRODUCTIONS = {"nama saya ", "saya ", "ini ", "i'm ", "i’m ", "i am ", "我是", "我叫"};

    private String[] names;
    private double[] profiles;
    private double candidatePitch;
    private int candidateFrames;

    SpeakerTracker(String[] names) {
        this.names = names.clone();
        profiles = new double[names.length];
    }

    boolean matches(String[] attendees) {
        if (names.length != attendees.length) return false;
        for (int i = 0; i < names.length; i++) {
            if (!names[i].equals(attendees[i])) return false;
        }
        return true;
    }

    /** Resolves the current chunk's speaker. A manual choice takes precedence. */
    int identify(byte[] audio, int overlapSamples, String text, int selected, boolean manual) {
        int speaker = selected >= 0 && selected < names.length ? selected : -1;
        if (!manual) {
            int named = identifyName(text);
            if (named >= 0) speaker = named;
            else return identifyPitch(audio, overlapSamples, speaker);
        }
        double[] pitch = estimatePitch(audio, overlapSamples);
        if (speaker >= 0 && pitch[0] > 0) profiles[speaker] = pitch[0];
        candidateFrames = 0;
        return speaker;
    }

    private int identifyName(String text) {
        String cue = text.stripLeading().replaceFirst("^[\\p{P}\\s]+", "").toLowerCase(Locale.ROOT);
        for (String intro : INTRODUCTIONS) {
            if (cue.startsWith(intro)) {
                cue = cue.substring(intro.length()).stripLeading();
                break;
            }
        }
        int best = -1;
        int length = 0;
        for (int i = 0; i < names.length; i++) {
            String name = names[i].toLowerCase(Locale.ROOT);
            if (name.length() > length && startsWithName(cue, name)) {
                best = i;
                length = name.length();
            }
        }
        if (best >= 0) return best;
        for (int i = 0; i < names.length; i++) {
            String first = names[i].split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
            if (first.length() < 3 || !startsWithName(cue, first)) continue;
            if (best >= 0) return -1;
            best = i;
        }
        return best;
    }

    private static boolean startsWithName(String cue, String name) {
        return !name.isEmpty() && cue.startsWith(name)
                && (cue.length() == name.length() || !Character.isLetterOrDigit(cue.codePointAt(name.length())));
    }

    private int identifyPitch(byte[] audio, int overlapSamples, int selected) {
        double[] estimate = estimatePitch(audio, overlapSamples);
        double hz = estimate[0];
        if (hz == 0) return selected;
        if (selected >= 0 && profiles[selected] > 0 && Math.abs(hz - profiles[selected]) <= TOLERANCE_HZ) {
            profiles[selected] = profiles[selected] * 0.85 + hz * 0.15;
            candidateFrames = 0;
            return selected;
        }
        int closest = -1;
        int unprofiled = -1;
        double distance = TOLERANCE_HZ;
        for (int i = 0; i < profiles.length; i++) {
            if (profiles[i] == 0) {
                if (unprofiled < 0) unprofiled = i;
                continue;
            }
            double delta = Math.abs(hz - profiles[i]);
            if (delta < distance) {
                closest = i;
                distance = delta;
            }
        }
        if (closest >= 0) {
            candidateFrames = 0;
            return closest;
        }
        if (selected < 0 || profiles[selected] == 0) {
            int initial = selected >= 0 ? selected : unprofiled;
            if (initial >= 0) profiles[initial] = hz;
            return initial;
        }
        if (Math.abs(hz - candidatePitch) > TOLERANCE_HZ) candidateFrames = 0;
        candidatePitch = hz;
        candidateFrames += (int) estimate[1];
        if (unprofiled < 0 || candidateFrames < CONFIRM_FRAMES) return selected;
        profiles[unprofiled] = hz;
        candidateFrames = 0;
        return unprofiled;
    }

    /** Estimates pitch from short voiced frames, skipping the previous chunk's overlap. */
    static double[] estimatePitch(byte[] audio, int overlapSamples) {
        PcmWav pcm = PcmWav.parse(audio);
        if (pcm == null || pcm.channels != 1 || pcm.rate < 4000 || pcm.rate > 192000) return new double[2];
        int stride = Math.max(1, Math.round(pcm.rate / 8000f));
        double rate = (double) pcm.rate / stride;
        int skip = Math.min(Math.max(0, overlapSamples), pcm.sampleCount);
        int count = (pcm.sampleCount - skip) / stride;
        double[] samples = new double[count];
        for (int i = 0; i < count; i++) samples[i] = pcm.sample(skip + i * stride) / 32768.0;
        int frame = (int) (rate * 0.04);
        int minLag = (int) (rate / 500);
        int maxLag = (int) (rate / 80);
        double[] centered = new double[frame];
        double[] scores = new double[maxLag + 1];
        double sum = 0;
        int voiced = 0;
        for (int offset = 0; offset + frame + maxLag <= count; offset += frame / 2) {
            double mean = 0;
            for (int i = 0; i < frame; i++) mean += samples[offset + i];
            mean /= frame;
            double energy = 0;
            for (int i = 0; i < frame; i++) {
                centered[i] = samples[offset + i] - mean;
                energy += centered[i] * centered[i];
            }
            if (energy / frame < 1e-5) continue;
            double peak = 0;
            for (int lag = minLag; lag <= maxLag; lag++) {
                double correlation = 0;
                for (int i = 0; i < frame; i++) correlation += centered[i] * samples[offset + lag + i];
                scores[lag] = correlation / energy;
                peak = Math.max(peak, scores[lag]);
            }
            if (peak < 0.30) continue;
            for (int lag = minLag; lag <= maxLag; lag++) {
                if (scores[lag] >= peak * 0.9 && (lag == minLag || scores[lag] >= scores[lag - 1])
                        && (lag == maxLag || scores[lag] >= scores[lag + 1])) {
                    sum += rate / lag;
                    voiced++;
                    break;
                }
            }
        }
        return voiced >= 6 ? new double[] {sum / voiced, voiced} : new double[2];
    }
}
