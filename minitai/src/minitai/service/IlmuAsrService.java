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
    public String transcribeText(byte[] audioBytes, String language, String filename) throws InvalidAudioException, AIServiceException {
        AsrChunk chunk = transcribe(audioBytes, language, filename, new String[0], null);
        return chunk.text;
    }

    /**
     * Single-shot transcription of a complete audio payload (no stream
     * overlap reference): silence gate -> ILMU ASR -> hallucination gate ->
     * normalization. Returns the raw+normalized pair so stream callers can
     * feed the raw text into the next chunk's overlap dedup.
     *
     * @param participants canonical attendee names for name snapping
     *                     (may be empty; never null)
     */
    public AsrChunk transcribe(byte[] audioBytes, String language, String filename,
                               String[] participants) throws InvalidAudioException, AIServiceException {
        return transcribe(audioBytes, language, filename, participants, null);
    }

    /**
     * Full accuracy pipeline with overlap dedup against the PREVIOUS chunk's
     * raw text: each browser recorder chunk is self-contained (previous 1s
     * prepended), so the ASR re-hears the tail and returns it twice. Passing
     * the previous raw chunk text here lets the server strip the duplicate
     * with exact suffix/prefix word alignment instead of a positional guess.
     *
     * @param previousRaw raw (un-normalized) text of the previous chunk, or
     *                    null at stream start / after a silent chunk
     */
    public AsrChunk transcribe(byte[] audioBytes, String language, String filename,
                               String[] participants, String previousRaw)
            throws InvalidAudioException, AIServiceException {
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

        // --- accuracy stage 3: hallucination cleanup ---
        // The PCM energy gate already stops near-silent chunks, but when it
        // cannot measure the payload (non-WAV / other fmt) a silent chunk
        // still reaches the API and ILMU ASR answers with fabricated
        // narration. First strip known hallucination phrases tacked onto
        // the tail of otherwise real speech; then drop the chunk entirely
        // when nothing but the hallucination remains.
        raw = AsrTextNormalizer.stripHallucinationTails(raw);
        if (AsrTextNormalizer.isLikelyHallucination(raw)) {
            System.out.println("[ASR] hallucination gate dropped chunk ("
                    + (raw.length() > 60 ? raw.substring(0, 60) + "..." : raw) + ")");
            return new AsrChunk("", "");
        }

        // --- accuracy stage 4: rolling-overlap dedup ---
        // The recorder prepends the previous chunk's 1s tail so boundary
        // words survive; the ASR re-hears that tail and returns it at the
        // head of this chunk. Strip the suffix/prefix overlap on the RAW
        // text, before normalization decorates one copy with punctuation
        // and breaks run equality.
        String deduped = AsrTextNormalizer.stripChunkOverlap(previousRaw, raw);

        // --- accuracy stage 5: text post-processing with participant names ---
        String[] safeParticipants = participants == null ? new String[0] : participants;
        String normalized = AsrTextNormalizer.normalize(deduped, safeParticipants);
        System.out.println("[ASR] normalize: raw=" + (raw.length() > 80 ? raw.substring(0, 80) + "..." : raw)
                + " -> normalized=" + (normalized.length() > 80 ? normalized.substring(0, 80) + "..." : normalized));
        return new AsrChunk(raw, normalized);
    }

    /**
     * Stateful stream transcription: keeps the previous chunk's RAW text in
     * a small bounded table keyed by the client's recording session id, so
     * the rolling 1s overlap the recorder prepends is stripped per stream
     * even when several users record at once. The first chunk of a session
     * (unknown sessionId) is transcribed without a previous reference.
     * Callers that track the previous text themselves should use the
     * {@link #transcribe(byte[], String, String, String[], String)}
     * overload; this method is what the HTTP endpoint uses.
     *
     * @param sessionId client-generated recording session id ("" = stateless)
     */
    public AsrChunk transcribeStream(byte[] audioBytes, String language, String filename,
                                     String[] participants, String sessionId)
            throws InvalidAudioException, AIServiceException {
        String prev = rememberSession(sessionId, null);
        AsrChunk chunk = transcribe(audioBytes, language, filename, participants, prev);
        rememberSession(sessionId, chunk.raw);
        return chunk;
    }

    /** Ends a recording session: the next chunk starts without a reference. */
    public void endStream(String sessionId) {
        if (sessionId == null) return;
        forgetSession(sessionId);
    }

    // ---------------- tiny bounded session table (plain arrays) ----------------
    // Holds the last RAW text per recording session for overlap dedup. A
    // session is any client-chosen id; entries are reused in a ring so the
    // table can never grow unbounded. No java.util collections.

    private static final int SESSION_SLOTS = 16;

    private final String[] sessionIds = new String[SESSION_SLOTS];
    private final String[] sessionRaw = new String[SESSION_SLOTS];
    private int sessionCursor = 0;

    /** Stores (or reads with raw=null) the previous raw text for a session. */
    private synchronized String rememberSession(String sessionId, String raw) {
        if (sessionId == null || sessionId.trim().isEmpty()) return null;
        String key = sessionId.trim();
        for (int i = 0; i < SESSION_SLOTS; i++) {
            if (key.equals(sessionIds[i])) {
                String old = sessionRaw[i];
                if (raw != null) sessionRaw[i] = raw;
                return old;
            }
        }
        if (raw != null) {
            sessionIds[sessionCursor] = key;
            sessionRaw[sessionCursor] = raw;
            sessionCursor = (sessionCursor + 1) % SESSION_SLOTS;
        }
        return null;
    }

    private synchronized void forgetSession(String sessionId) {
        String key = sessionId.trim();
        for (int i = 0; i < SESSION_SLOTS; i++) {
            if (key.equals(sessionIds[i])) {
                sessionIds[i] = null;
                sessionRaw[i] = null;
            }
        }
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
