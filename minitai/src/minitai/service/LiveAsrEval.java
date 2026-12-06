package minitai.service;

import minitai.storage.ConfigLoader;

/**
 * Developer tool (not part of the user-facing app): live speech-recognition
 * accuracy check. Generates fresh ILMU TTS samples, sends them through ILMU
 * ASR twice (raw passthrough vs the improved pipeline) and scores both with
 * WER against the known reference text. All AI calls go through AIHelper.
 *
 * Run from the minitai/ folder: java -cp out minitai.service.LiveAsrEval
 */
public class LiveAsrEval {

    public static void main(String[] args) {
        AIHelper aiHelper = new AIHelper(new ConfigLoader());
        if (!aiHelper.isConfigured()) {
            System.out.println("No ILMU_API_KEY found in config.txt; aborting.");
            return;
        }
        String[][] cases = {
            {"nova", "Selamat pagi everyone. Today we need to finalize the Q4 marketing campaign proposal. Ahmad Fariz, please review the client pitch slides before Friday because the client presentation is next Monday. Finance team, the budget allocation for the new advertisement slots must be confirmed by Wednesday."},
            {"marin", "Nurul Aina perlu siapkan laporan kewangan bulanan sebelum Jumaat ini. Pasukan engineering kena settle bug login tu segera esok pagi. Kita akan semak progress minggu depan."},
            {"nova", "The engineering team must fix the login bug reported last week. We need a hotfix deployed by tomorrow morning. Operations please arrange the venue booking for the annual dinner."},
            {"ash", "Engineering, the login bug that users reported last week is still critical, so we need a hotfix deployed by tomorrow. Terima kasih, saya rasa itu saja untuk mesyuarat hari ini."},
        };
        String[] participants = {"Ahmad Fariz", "Nurul Aina"};
        IlmuAsrService asr = new IlmuAsrService(aiHelper);

        double rawWerSum = 0, impWerSum = 0;
        int n = 0;
        for (int c = 0; c < cases.length; c++) {
            String voice = cases[c][0];
            String reference = cases[c][1];
            byte[] wav;
            try {
                wav = aiHelper.synthesizeSpeech(voice, reference);
            } catch (Exception e) {
                System.out.println("case " + (c + 1) + ": TTS failed (" + e.getMessage() + "), skipped");
                continue;
            }
            String rawText;
            String impText;
            try {
                rawText = asr.transcribeRaw(wav, "en", "chunk.wav");
            } catch (Exception e) {
                rawText = "";
            }
            try {
                impText = asr.transcribe(wav, "en", "chunk.wav", participants).text;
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
}
