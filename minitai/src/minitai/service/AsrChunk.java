package minitai.service;

/**
 * One transcribed chunk of a live recording stream: the RAW text exactly as
 * ILMU ASR returned it (needed as the overlap-dedup reference for the NEXT
 * chunk, which re-hears this chunk's 1s tail) and the final normalized text
 * shown to the user. Plain public final fields — MinitAI uses no
 * java.util collections or fancy wrappers.
 */
public final class AsrChunk {

    /** Raw ASR output for the chunk (empty when the hallucination gate dropped it). */
    public final String raw;

    /** Post-processed text (casing, punctuation, name snapping, dedup applied). */
    public final String text;

    public AsrChunk(String raw, String text) {
        this.raw = raw == null ? "" : raw;
        this.text = text == null ? "" : text;
    }
}
