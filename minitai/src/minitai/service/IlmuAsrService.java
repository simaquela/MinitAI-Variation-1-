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

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
