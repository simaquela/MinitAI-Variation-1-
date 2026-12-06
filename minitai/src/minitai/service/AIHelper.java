package minitai.service;

import java.io.ByteArrayOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import minitai.exception.AIServiceException;
import minitai.storage.ConfigLoader;

/**
 * The single gateway for every AI request in MinitAI.
 *
 * - ask(String prompt) sends a prompt to the ILMU AI chat model and returns the reply text.
 * - transcribe(...) sends recorded meeting audio to ILMU ASR and returns the spoken text.
 * - synthesizeSpeech(...) makes test audio with ILMU TTS (accuracy test tool only).
 *
 * Both use java.net.HttpURLConnection. JSON is built and parsed only with
 * String methods (indexOf, substring, charAt) - no JSON libraries.
 * The API key is read from config.txt. When the key or the internet is
 * unavailable, an AIServiceException is thrown so the caller can show a
 * fallback message and keep the program running.
 * Every AI reply is appended to ai_log.txt.
 */
public class AIHelper {

    public static final String LOG_FILE = "ai_log.txt";

    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 90000;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String apiKey;
    private final String chatUrl;
    private final String model;
    private final String asrBaseUrl;
    private final String asrModel;
    private final String ttsModel;

    /** Reads the API key, URLs and model names from config.txt. */
    public AIHelper(ConfigLoader config) {
        this.apiKey = config.get("ILMU_API_KEY", "");
        this.chatUrl = config.get("ILMU_API_URL", "https://api.ilmu.ai/v1/chat/completions");
        this.model = config.get("ILMU_MODEL", "ilmu-v3.1");
        this.asrBaseUrl = config.get("ILMU_ASR_URL", "https://api.ilmu.ai");
        this.asrModel = config.get("ILMU_ASR_MODEL", "ilmu-asr-v4.2");
        this.ttsModel = config.get("ILMU_TTS_MODEL", "ilmu-tts-v2.1");
    }

    /** True when an API key was found in config.txt. */
    public boolean isConfigured() {
        return apiKey.length() > 0;
    }

    public String getModel() { return model; }

    public String getAsrModel() { return asrModel; }

    // =====================================================================
    //  ask(): chat completion
    // =====================================================================

    /**
     * Sends one prompt to ILMU AI and returns the model's reply text.
     *
     * @param prompt the full instruction + data for the model
     * @return the reply text (never empty)
     * @throws AIServiceException when the key is missing, the network fails,
     *                            or the reply cannot be read
     */
    public String ask(String prompt) throws AIServiceException {
        if (!isConfigured()) {
            throw new AIServiceException("No ILMU_API_KEY found in config.txt.");
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new AIServiceException("The AI prompt is empty.");
        }

        // Build the request JSON with plain String concatenation.
        String requestJson = "{"
                + "\"model\":\"" + escapeJson(model) + "\","
                + "\"temperature\":0.2,"
                + "\"messages\":[{\"role\":\"user\",\"content\":\"" + escapeJson(prompt) + "\"}]"
                + "}";

        byte[] body = requestJson.getBytes(StandardCharsets.UTF_8);
        String responseJson = post(chatUrl, "application/json; charset=utf-8", body);

        // Parse: the reply text is the "content" field inside "message".
        int messageIndex = responseJson.indexOf("\"message\"");
        String content = extractStringField(responseJson, "content", messageIndex < 0 ? 0 : messageIndex);
        if (content == null || content.trim().isEmpty()) {
            throw new AIServiceException("ILMU AI returned no reply text.");
        }
        content = content.trim();
        logReply("ask() model=" + model, shorten(prompt, 300), content);
        return content;
    }

    // =====================================================================
    //  transcribe(): speech to text
    // =====================================================================

    /**
     * Sends one recorded audio chunk to ILMU ASR and returns the recognised text.
     *
     * @param audio    raw audio bytes (a WAV chunk recorded in the browser)
     * @param language "en", "ms", "zh", or "manglish" (no language hint = auto-detect)
     * @param filename file name sent to the API
     * @return the transcribed text (may be empty for silence)
     * @throws AIServiceException when the key is missing or the request fails
     */
    public String transcribe(byte[] audio, String language, String filename) throws AIServiceException {
        if (!isConfigured()) {
            throw new AIServiceException("No ILMU_API_KEY found in config.txt.");
        }
        String boundary = "minitai" + System.currentTimeMillis();
        ByteArrayOutputStream form = new ByteArrayOutputStream();
        try {
            writeFormField(form, boundary, "model", asrModel);
            if (!"manglish".equals(language)) {
                writeFormField(form, boundary, "language", language);
            }
            String fileHeader = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n";
            form.write(fileHeader.getBytes(StandardCharsets.UTF_8));
            form.write(audio);
            form.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AIServiceException("Could not prepare the audio upload.");
        }

        String url = trimTrailingSlash(asrBaseUrl) + "/v1/audio/transcriptions";
        String responseJson = post(url, "multipart/form-data; boundary=" + boundary, form.toByteArray());
        String text = extractTranscript(responseJson);
        if (text == null) {
            throw new AIServiceException("ILMU ASR reply contained no transcription text.");
        }
        text = text.trim();
        logReply("transcribe() model=" + asrModel + " language=" + language,
                audio.length + " bytes of audio", text);
        return text;
    }

    /**
     * Reads the transcript from an ASR reply. Most replies are {"text": "..."};
     * some gateways instead return {"segments": [{"text": "..."}, ...]}. A
     * top-level "text" (outside the segments array) wins; otherwise every
     * segment's text is joined with spaces. Uses only String methods.
     *
     * @return the transcript, or null when the reply has no text at all
     */
    public static String extractTranscript(String json) {
        if (json == null) return null;
        int segIndex = json.indexOf("\"segments\"");
        if (segIndex < 0) {
            return extractStringField(json, "text", 0);
        }
        int arrayStart = json.indexOf('[', segIndex);
        int arrayEnd = arrayStart < 0 ? -1 : findArrayEnd(json, arrayStart);

        // 1. a top-level "text" before or after the segments array
        String before = extractStringField(json.substring(0, segIndex), "text", 0);
        if (before != null) return before;
        if (arrayEnd > 0) {
            String after = extractStringField(json, "text", arrayEnd);
            if (after != null) return after;
        }
        if (arrayStart < 0 || arrayEnd < 0) return null;

        // 2. join the "text" of every segment inside [arrayStart, arrayEnd]
        String segments = json.substring(arrayStart, arrayEnd + 1);
        StringBuilder joined = new StringBuilder();
        int from = 0;
        while (true) {
            int key = segments.indexOf("\"text\"", from);
            if (key < 0) break;
            String part = extractStringField(segments, "text", key);
            if (part != null && !part.trim().isEmpty()) {
                if (joined.length() > 0) joined.append(' ');
                joined.append(part.trim());
            }
            from = key + 6;
        }
        return joined.length() == 0 ? null : joined.toString();
    }

    /** Index of the ']' that closes the array starting at '[' (skips brackets inside strings). */
    private static int findArrayEnd(String json, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    // =====================================================================
    //  HTTP (java.net.HttpURLConnection)
    // =====================================================================

    // =====================================================================
    //  synthesizeSpeech(): text to speech (only used by the LiveAsrEval test tool)
    // =====================================================================

    /**
     * Generates a WAV recording of the given text with ILMU TTS. Used to
     * create known test audio when measuring speech-recognition accuracy.
     *
     * @throws AIServiceException when the key is missing or the request fails
     */
    public byte[] synthesizeSpeech(String voice, String text) throws AIServiceException {
        if (!isConfigured()) {
            throw new AIServiceException("No ILMU_API_KEY found in config.txt.");
        }
        String requestJson = "{\"model\":\"" + escapeJson(ttsModel) + "\","
                + "\"voice\":\"" + escapeJson(voice) + "\","
                + "\"input\":\"" + escapeJson(text) + "\","
                + "\"response_format\":\"wav\"}";
        String url = trimTrailingSlash(asrBaseUrl) + "/v1/audio/speech";
        byte[] audio = postForBytes(url, "application/json; charset=utf-8",
                requestJson.getBytes(StandardCharsets.UTF_8));
        logReply("synthesizeSpeech() model=" + ttsModel + " voice=" + voice,
                shorten(text, 300), audio.length + " bytes of WAV audio");
        return audio;
    }

    /** POSTs a body and returns the response as text. */
    private String post(String url, String contentType, byte[] body) throws AIServiceException {
        return new String(postForBytes(url, contentType, body), StandardCharsets.UTF_8);
    }

    /** POSTs a body and returns the raw response bytes; any failure becomes AIServiceException. */
    private byte[] postForBytes(String url, String contentType, byte[] body) throws AIServiceException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            conn.setRequestProperty("Content-Type", contentType);
            conn.setRequestProperty("Accept", "application/json");

            try (OutputStream out = conn.getOutputStream()) {
                out.write(body);
            }

            int status = conn.getResponseCode();
            boolean ok = status >= 200 && status < 300;
            byte[] data = readBytes(ok ? conn.getInputStream() : conn.getErrorStream());
            if (!ok) {
                String text = new String(data, StandardCharsets.UTF_8);
                throw new AIServiceException("ILMU AI server answered HTTP " + status
                        + (text.isEmpty() ? "" : ": " + shorten(text, 200)));
            }
            return data;
        } catch (IOException | IllegalArgumentException e) {
            throw new AIServiceException("Cannot reach ILMU AI (" + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage())
                    + "). Check the internet connection.");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Reads a whole stream into a byte array. */
    private static byte[] readBytes(InputStream in) throws IOException {
        if (in == null) return new byte[0];
        try (InputStream stream = in) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = stream.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        }
    }

    private static void writeFormField(ByteArrayOutputStream form, String boundary,
                                       String name, String value) throws IOException {
        String part = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n";
        form.write(part.getBytes(StandardCharsets.UTF_8));
    }

    // =====================================================================
    //  JSON with String methods only
    // =====================================================================

    /** Escapes quotes, backslashes and control characters for a JSON string value. */
    public static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        sb.append("\\u");
                        for (int p = hex.length(); p < 4; p++) sb.append('0');
                        sb.append(hex);
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    /**
     * Finds "field": "value" at or after fromIndex using indexOf and
     * returns the unescaped value, or null when absent / not a string.
     */
    public static String extractStringField(String json, String field, int fromIndex) {
        if (json == null) return null;
        int keyIndex = json.indexOf("\"" + field + "\"", fromIndex);
        if (keyIndex < 0) return null;
        int colon = json.indexOf(':', keyIndex + field.length() + 2);
        if (colon < 0) return null;
        int start = colon + 1;
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
        if (start >= json.length() || json.charAt(start) != '"') return null; // null or non-string

        // find the closing quote that is not escaped
        int end = start + 1;
        while (end < json.length()) {
            char c = json.charAt(end);
            if (c == '\\') { end += 2; continue; }
            if (c == '"') break;
            end++;
        }
        if (end >= json.length()) return null;
        return unescapeJson(json.substring(start + 1, end));
    }

    /** Turns JSON escape sequences (\n, \", \\, A ...) back into characters. */
    public static String unescapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                sb.append(c);
                i++;
                continue;
            }
            char next = s.charAt(i + 1);
            switch (next) {
                case 'n': sb.append('\n'); i += 2; break;
                case 'r': sb.append('\r'); i += 2; break;
                case 't': sb.append('\t'); i += 2; break;
                case 'b': sb.append('\b'); i += 2; break;
                case 'f': sb.append('\f'); i += 2; break;
                case 'u':
                    if (i + 6 <= s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                        } catch (NumberFormatException e) {
                            sb.append('?');
                        }
                        i += 6;
                    } else {
                        i = s.length();
                    }
                    break;
                default: sb.append(next); i += 2; // \" \\ \/
            }
        }
        return sb.toString();
    }

    // =====================================================================
    //  ai_log.txt
    // =====================================================================

    /** Appends one AI reply that is shown to a user to ai_log.txt. */
    private static synchronized void logReply(String source, String request, String reply) {
        writeLog("AI REPLY | " + source, "REQUEST: " + request + "\nREPLY:\n" + reply);
    }

    /**
     * Logs AI output that was produced outside ILMU AI but shown to the user
     * (the optional browser speech-recognition fallback), so ai_log.txt still
     * holds every AI reply a user saw.
     */
    public static synchronized void logExternalReply(String source, String reply) {
        writeLog("AI REPLY | " + source, "REPLY:\n" + reply);
    }

    /** Records that a fallback message was shown instead of an AI reply. */
    public static synchronized void logFallback(String feature, String message) {
        writeLog("FALLBACK | " + feature, message);
    }

    private static void writeLog(String header, String body) {
        try (PrintWriter pw = new PrintWriter(new FileWriter(LOG_FILE, true))) {
            pw.println("[" + LocalDateTime.now().format(TIME_FORMAT) + "] " + header);
            pw.println(body);
            pw.println("------------------------------------------------------------");
        } catch (IOException e) {
            System.err.println("AIHelper: could not write " + LOG_FILE + ": " + e.getMessage());
        }
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private static String trimTrailingSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
