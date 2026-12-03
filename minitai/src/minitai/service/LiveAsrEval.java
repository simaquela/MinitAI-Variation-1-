package minitai.service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.FileInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * Live accuracy evaluation: generates fresh TTS samples, sends them
 * through the real ILMU ASR endpoint twice (raw passthrough vs the
 * improved pipeline), and scores both with WER against the known
 * reference text. This complements the 10,000-case synthetic benchmark
 * with real end-to-end numbers.
 */
public class LiveAsrEval {

    public static void main(String[] args) throws Exception {
        String apiKey = readKey();
        if (apiKey == null || apiKey.isEmpty()) {
            System.out.println("No ILMU_API_KEY found; aborting.");
            return;
        }
        String[][] cases = {
            {"nova", "Selamat pagi everyone. Today we need to finalize the Q4 marketing campaign proposal. Ahmad Fariz, please review the client pitch slides before Friday because the client presentation is next Monday. Finance team, the budget allocation for the new advertisement slots must be confirmed by Wednesday."},
            {"marin", "Nurul Aina perlu siapkan laporan kewangan bulanan sebelum Jumaat ini. Pasukan engineering kena settle bug login tu segera esok pagi. Kita akan semak progress minggu depan."},
            {"nova", "The engineering team must fix the login bug reported last week. We need a hotfix deployed by tomorrow morning. Operations please arrange the venue booking for the annual dinner."},
            {"ash", "Engineering, the login bug that users reported last week is still critical, so we need a hotfix deployed by tomorrow. Terima kasih, saya rasa itu saja untuk mesyuarat hari ini."},
        };
        String[] participants = {"Ahmad Fariz", "Nurul Aina"};

        double rawWerSum = 0, impWerSum = 0;
        int n = 0;
        for (int c = 0; c < cases.length; c++) {
            String voice = cases[c][0];
            String reference = cases[c][1];
            byte[] wav = tts(apiKey, voice, reference);
            if (wav == null || wav.length < 100) {
                System.out.println("case " + (c + 1) + ": TTS failed, skipped");
                continue;
            }
            IlmuAsrService raw = new IlmuAsrService();
            String rawText;
            String impText;
            try {
                rawText = raw.transcribeRaw(wav, "en", "chunk.wav");
            } catch (Exception e) {
                rawText = "";
            }
            try {
                impText = raw.transcribe(wav, "en", "chunk.wav", participants);
            } catch (Exception e) {
                impText = "";
            }
            double rawWer = AsrAccuracyBenchmark.wer(reference, rawText);
            double impWer = AsrAccuracyBenchmark.wer(reference, impText);
            rawWerSum += rawWer;
            impWerSum += impWer;
            n++;
            System.out.println("case " + (c + 1) + " (" + voice + "): rawWER="
                    + String.format("%.3f", rawWer) + " improvedWER="
                    + String.format("%.3f", impWer));
            System.out.println("  RAW : " + rawText);
            System.out.println("  IMP : " + impText);
        }
        if (n > 0) {
            System.out.printf("%nLIVE average over %d real TTS samples: raw WER %.2f%% -> improved WER %.2f%%%n",
                    n, 100 * rawWerSum / n, 100 * impWerSum / n);
        }
    }

    static String readKey() throws Exception {
        String key = System.getenv("ILMU_API_KEY");
        if (key != null && !key.trim().isEmpty()) return key.trim();
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(".env"), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("ILMU_API_KEY=")) {
                    String v = line.substring("ILMU_API_KEY=".length()).trim();
                    if (v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
                    return v;
                }
            }
        } finally {
            br.close();
        }
        return null;
    }

    static byte[] tts(String key, String voice, String input) throws Exception {
        String json = "{\"model\":\"ilmu-tts-v2.1\",\"voice\":\"" + voice + "\","
                + "\"input\":" + Json.ofString(input).serialize() + ",\"response_format\":\"wav\"}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.ilmu.ai/v1/audio/speech"))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .timeout(java.time.Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpClient client = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(20)).build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            System.out.println("TTS HTTP " + response.statusCode());
            return null;
        }
        return response.body();
    }
}
