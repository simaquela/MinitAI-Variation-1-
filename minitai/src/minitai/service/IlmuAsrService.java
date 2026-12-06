package minitai.service;

import minitai.exception.AIServiceException;
import minitai.exception.InvalidAudioException;

/**
 * ILMU ASR v4.2 speech-to-text for meetings (English, Bahasa Malaysia, Manglish, Chinese).
 * Chinese (zh) was checked live on 2026-12-06: ILMU ASR returns punctuated
 * Simplified Chinese both with the zh hint and with auto-detect.
 *
 * This class validates the audio and runs the MinitAI accuracy pipeline
 * (silence gate + AsrTextNormalizer); the actual AI request is always sent
 * through AIHelper.transcribe(), so every AI call goes through AIHelper.
 * When AIHelper throws AIServiceException the caller shows a fallback message.
 */
public class IlmuAsrService {

    public static final String ENGINE = "ilmu-asr-v4.2";
    public static final String SOURCE_LIVE = "ILMU_ASR_LIVE";
    public static final String SOURCE_OFFLINE = "OFFLINE_FALLBACK";

    private static final String[] SUPPORTED_LANGUAGES = {"en", "ms", "manglish", "zh"};

    /**
     * Silence gate thresholds, calibrated against live audio on 2026-12-03:
     * TTS speech measured RMS ~1800 / peak ~10000+; ambient room noise
     * RMS ~79 / peak ~384. A chunk below BOTH thresholds is silence.
     */
    static final double SILENCE_RMS = 100.0;
    static final double SILENCE_PEAK = 500.0;

    private final AIHelper aiHelper;

    /** @param aiHelper the single gateway used for every AI request */
    public IlmuAsrService(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    /** True when config.txt holds an API key. */
    public boolean isLiveConfigured() {
        return aiHelper.isConfigured();
    }

    public String getModel() { return aiHelper.getAsrModel(); }

    public boolean isSupportedLanguage(String language) {
        if (language == null) return false;
        String lang = language.trim().toLowerCase();
        for (int i = 0; i < SUPPORTED_LANGUAGES.length; i++) {
            if (SUPPORTED_LANGUAGES[i].equals(lang)) return true;
        }
        return false;
    }

    /**
     * Transcribes one recorded audio chunk with ILMU ASR v4.2.
     *
     * @param audioBytes raw audio bytes (self-contained WAV from the browser)
     * @param language   "en", "ms", "manglish" (mixed BM + EN, auto-detected) or "zh"
     * @param filename   filename sent to the API (extension steers decoding)
     * @return recognized text
     * @throws InvalidAudioException when the payload is unusable
     * @throws AIServiceException   when ILMU ASR cannot be reached (caller shows a fallback message)
     */
    public String transcribe(byte[] audioBytes, String language, String filename) throws InvalidAudioException, AIServiceException {
        return transcribe(audioBytes, language, filename, new String[0]);
    }

    /**
     * Full transcription pass with the MinitAI accuracy pipeline:
     *
     *   1. PCM energy gate: near-silent chunks are dropped BEFORE the API
     *      call, so ILMU ASR never hallucinates narration over room noise
     *      (observed live: "the bird chirps" on a silent 5s chunk).
     *   2. Raw ILMU ASR v4.2 call.
     *   3. AsrTextNormalizer post-processing with the meeting's participant
     *      list: casing, punctuation, and snapping name drift ("amir faris"
     *      -> "Ahmad Fariz") back to the attendee spellings.
     *
     * @param participants canonical attendee names for name snapping
     *                     (may be empty; never null)
     */
    public String transcribe(byte[] audioBytes, String language, String filename,
                             String[] participants) throws InvalidAudioException, AIServiceException {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new InvalidAudioException("Audio payload is empty.");
        }
        String lang = language == null ? "en" : language.trim().toLowerCase();
        if (!isSupportedLanguage(lang)) {
            throw new InvalidAudioException("Unsupported language '" + language
                    + "'. ILMU ASR v4.2 supports English (en), Bahasa Malaysia (ms), Manglish (manglish) and Chinese (zh).");
        }
        String name = (filename == null || filename.trim().isEmpty())
                ? "audio.webm" : filename.trim();

        // --- accuracy stage 1: silence gate (skips the API call entirely) ---
        double[] levels = pcmLevels(audioBytes);
        double rms = levels[0];
        double peak = levels[1];
        if (rms >= 0 && rms < SILENCE_RMS && peak < SILENCE_PEAK) {
            throw new InvalidAudioException("Chunk is silent (rms " + Math.round(rms)
                    + ", peak " + Math.round(peak) + ") - no speech to transcribe.");
        }

        String raw = callAsr(audioBytes, lang, name);

        // --- accuracy stage 2: text post-processing with participant names ---
        String[] safeParticipants = participants == null ? new String[0] : participants;
        String normalized = AsrTextNormalizer.normalize(raw, safeParticipants);
        System.out.println("[ASR] normalize: raw=" + (raw.length() > 80 ? raw.substring(0, 80) + "..." : raw)
                + " -> normalized=" + (normalized.length() > 80 ? normalized.substring(0, 80) + "..." : normalized));
        return normalized;
    }

    /** Raw, un-normalized ILMU ASR call (used by the benchmark harness). */
    public String transcribeRaw(byte[] audioBytes, String language, String filename) throws InvalidAudioException, AIServiceException {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new InvalidAudioException("Audio payload is empty.");
        }
        String lang = language == null ? "en" : language.trim().toLowerCase();
        if (!isSupportedLanguage(lang)) {
            throw new InvalidAudioException("Unsupported language '" + language + "'.");
        }
        String name = (filename == null || filename.trim().isEmpty())
                ? "audio.webm" : filename.trim();
        double[] levels = pcmLevels(audioBytes);
        if (levels[0] >= 0 && levels[0] < SILENCE_RMS && levels[1] < SILENCE_PEAK) {
            throw new InvalidAudioException("Chunk is silent - no speech to transcribe.");
        }
        return callAsr(audioBytes, lang, name);
    }

    /** Sends the audio through AIHelper (the only class allowed to call the AI). */
    private String callAsr(byte[] audioBytes, String lang, String name) throws AIServiceException {
        return aiHelper.transcribe(audioBytes, lang, name);
    }

    /**
     * Measures the loudness of a RIFF/WAVE PCM16 payload for the silence
     * gate. Returns {rms, peak}; {-1,-1} when the bytes are not a parseable
     * WAV (gate then falls through and lets the API decide).
     */
    static double[] pcmLevels(byte[] wav) {
        if (wav == null || wav.length < 44) return new double[]{-1, -1};
        if (wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F'
                || wav[8] != 'W' || wav[9] != 'A' || wav[10] != 'V' || wav[11] != 'E') {
            return new double[]{-1, -1};
        }
        int idx = 12;
        int dataStart = -1, dataLen = 0, bits = 16, fmt = 1;
        while (idx + 8 <= wav.length) {
            int len = intLE(wav, idx + 4);
            if (wav[idx] == 'f' && wav[idx + 1] == 'm' && wav[idx + 2] == 't' && wav[idx + 3] == ' ') {
                fmt = (wav[idx + 8] & 0xff) | ((wav[idx + 9] & 0xff) << 8);
                bits = (wav[idx + 22] & 0xff) | ((wav[idx + 23] & 0xff) << 8); // wBitsPerSample: fmt body offset 14
            } else if (wav[idx] == 'd' && wav[idx + 1] == 'a' && wav[idx + 2] == 't' && wav[idx + 3] == 'a') {
                dataStart = idx + 8;
                dataLen = len;
                break;
            }
            idx += 8 + len + (len & 1);
        }
        if (dataStart < 0 || dataLen <= 0 || fmt != 1 || bits != 16) {
            return new double[]{-1, -1};
        }
        int end = Math.min(dataStart + dataLen, wav.length);
        int frames = (end - dataStart) / 2;
        if (frames <= 0) return new double[]{-1, -1};
        double sumSq = 0;
        double peak = 0;
        for (int i = 0; i < frames; i++) {
            int s = (short) ((wav[dataStart + 2 * i] & 0xff) | ((wav[dataStart + 2 * i + 1] & 0xff) << 8));
            sumSq += (double) s * s;
            double ab = Math.abs((double) s);
            if (ab > peak) peak = ab;
        }
        return new double[]{Math.sqrt(sumSq / frames), peak};
    }

    private static int intLE(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
    }

}
