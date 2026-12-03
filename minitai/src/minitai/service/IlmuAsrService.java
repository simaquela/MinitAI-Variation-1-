package minitai.service;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import minitai.exception.InvalidAudioException;

/**
 * ILMU ASR v4.2 client (YTL AI Labs speech-to-text).
 *
 * Forwards recorded audio to the live ILMU ASR endpoint
 * (POST {base}/v1/audio/transcriptions, multipart/form-data) and returns the
 * recognized text for English and Bahasa Malaysia meetings.
 *
 * Like the rest of MinitAI, this class is 100% standard Java with no
 * java.util collections: the multipart body is assembled with a plain
 * ByteArrayOutputStream and the boundary is generated from Math.random().
 */
public class IlmuAsrService {

    public static final String ENGINE = "ilmu-asr-v4.2";
    public static final String SOURCE_LIVE = "ILMU_ASR_LIVE";
    public static final String SOURCE_OFFLINE = "OFFLINE_FALLBACK";

    private static final String[] SUPPORTED_LANGUAGES = {"en", "ms", "manglish"};

    /**
     * Silence gate thresholds, calibrated against live audio on 2026-12-03:
     * TTS speech measured RMS ~1800 / peak ~10000+; ambient room noise
     * RMS ~79 / peak ~384. A chunk below BOTH thresholds is silence.
     */
    static final double SILENCE_RMS = 100.0;
    static final double SILENCE_PEAK = 500.0;

    private final String apiKey;
    private final String baseUrl; // e.g. https://api.ilmu.ai
    private final String model;

    public IlmuAsrService() {
        String key = System.getenv("ILMU_API_KEY");
        String url = System.getenv("ILMU_ASR_URL");
        String mdl = System.getenv("ILMU_ASR_MODEL");
        if (key == null || url == null || mdl == null
                || key.trim().isEmpty() || url.trim().isEmpty() || mdl.trim().isEmpty()) {
            String[] env = readEnvFile(".env");
            if (key == null || key.trim().isEmpty()) key = env[0];
            if (url == null || url.trim().isEmpty()) url = env[1];
            if (mdl == null || mdl.trim().isEmpty()) mdl = env[2];
        }
        this.apiKey = key == null ? "" : key.trim();
        this.baseUrl = (url == null || url.trim().isEmpty())
                ? "https://api.ilmu.ai" : url.trim();
        this.model = (mdl == null || mdl.trim().isEmpty())
                ? ENGINE : mdl.trim();
    }

    /** Reads ILMU_API_KEY, ILMU_ASR_URL, ILMU_ASR_MODEL from a .env file. */
    private static String[] readEnvFile(String path) {
        String key = "";
        String url = "";
        String mdl = "";
        try {
            BufferedReader br = new BufferedReader(new FileReader(path));
            try {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.length() == 0 || trimmed.charAt(0) == '#') continue;
                    int eq = trimmed.indexOf('=');
                    if (eq <= 0) continue;
                    String k = trimmed.substring(0, eq).trim();
                    String v = trimmed.substring(eq + 1).trim();
                    if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) {
                        v = v.substring(1, v.length() - 1);
                    }
                    if ("ILMU_API_KEY".equals(k)) key = v;
                    else if ("ILMU_ASR_URL".equals(k)) url = v;
                    else if ("ILMU_ASR_MODEL".equals(k)) mdl = v;
                }
            } finally {
                br.close();
}
        } catch (Exception ignored) {
            // .env missing — callers fall back to browser Web Speech API
        }
        return new String[] { key, url, mdl };
    }

    public boolean isLiveConfigured() {
        return apiKey != null && apiKey.length() > 0;
    }

    public String getModel() { return model; }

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
     * @param language   "en", "ms" or "manglish" (mixed BM + EN, auto-detected)
     * @param filename   filename sent to the API (extension steers decoding)
     * @return recognized text
     * @throws InvalidAudioException when the payload is unusable
     * @throws Exception             on network / API failure (caller falls back)
     */
    public String transcribe(byte[] audioBytes, String language, String filename) throws Exception {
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
                             String[] participants) throws Exception {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new InvalidAudioException("Audio payload is empty.");
        }
        String lang = language == null ? "en" : language.trim().toLowerCase();
        if (!isSupportedLanguage(lang)) {
            throw new InvalidAudioException("Unsupported language '" + language
                    + "'. ILMU ASR v4.2 supports English (en), Bahasa Malaysia (ms) and Manglish (manglish).");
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
    public String transcribeRaw(byte[] audioBytes, String language, String filename) throws Exception {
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

    private String callAsr(byte[] audioBytes, String lang, String name) throws Exception {

        String boundary = "minitai-" + Long.toHexString(Double.doubleToLongBits(Math.random()));

        // --- multipart/form-data body, built without any collections ---
        // "manglish" (mixed BM + EN) is not a language code upstream: for it we
        // omit the language field entirely so ILMU ASR auto-detects per-chunk
        // and transcribes both languages in one pass (verified live).
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeField(body, boundary, "model", model);
        if (!"manglish".equals(lang)) {
            writeField(body, boundary, "language", lang);
        }
        writeFileField(body, boundary, "file", name, "application/octet-stream", audioBytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(baseUrl) + "/v1/audio/transcriptions"))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .timeout(Duration.ofSeconds(90))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("ILMU ASR HTTP " + response.statusCode()
                    + ": " + truncate(response.body(), 300));
        }

        Json parsed = Json.parse(response.body());
        if (parsed == null || !parsed.isObject()) {
            throw new IllegalStateException("ILMU ASR returned a non-JSON response.");
        }
        String text = parsed.getString("text");
        if (text == null) {
            // some gateways return segments/alternatives instead of "text"
            Json segments = parsed.get("segments");
            if (segments != null && segments.isArray() && segments.length() > 0) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < segments.length(); i++) {
                    Json seg = segments.get(i);
                    String segText = seg == null ? null : seg.getString("text");
                    if (segText != null) {
                        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') sb.append(' ');
                        sb.append(segText.trim());
                    }
                }
                text = sb.length() == 0 ? null : sb.toString();
            }
        }
        if (text == null) {
            throw new IllegalStateException("ILMU ASR response contained no transcription text.");
        }
        return text.trim();
    }

    private static void writeField(ByteArrayOutputStream out, String boundary,
                                   String name, String value) throws java.io.IOException {
        String header = "\r\n--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n";
        out.write(header.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        out.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void writeFileField(ByteArrayOutputStream out, String boundary,
                                       String name, String filename, String mime, byte[] data) throws java.io.IOException {
        String header = "\r\n--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"\r\n"
                + "Content-Type: " + mime + "\r\n\r\n";
        out.write(header.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        out.write(data, 0, data.length);
    }

    private static String trimTrailingSlash(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.charAt(s.length() - 1) == '/' ? s.substring(0, s.length() - 1) : s;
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

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
