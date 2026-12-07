package minitai.service;

/** A view of 16-bit PCM samples in a WAV payload. */
final class PcmWav {
    final int rate;
    final int channels;
    final int sampleCount;
    private final byte[] data;
    private final int start;

    private PcmWav(byte[] data, int start, int length, int rate, int channels) {
        this.data = data;
        this.start = start;
        this.rate = rate;
        this.channels = channels;
        this.sampleCount = length / 2;
    }

    short sample(int index) {
        return (short) shortLE(data, start + index * 2);
    }

    /** Finds the format and sample chunks without reading beyond the payload. */
    static PcmWav parse(byte[] wav) {
        if (wav == null || wav.length < 44 || !matches(wav, 0, "RIFF") || !matches(wav, 8, "WAVE")) return null;
        int format = 0, bits = 0, channels = 0, rate = 0;
        for (int offset = 12; offset <= wav.length - 8; ) {
            int body = offset + 8;
            int size = intLE(wav, offset + 4);
            if (size < 0 || size > wav.length - body) return null;
            if (matches(wav, offset, "fmt ")) {
                if (size < 16) return null;
                format = shortLE(wav, body);
                channels = shortLE(wav, body + 2);
                rate = intLE(wav, body + 4);
                bits = shortLE(wav, body + 14);
            } else if (matches(wav, offset, "data")) {
                if (format != 1 || bits != 16 || channels <= 0 || rate <= 0 || size < 2) return null;
                return new PcmWav(wav, body, size, rate, channels);
            }
            offset = body + size;
            if ((size & 1) != 0 && offset < wav.length) offset++;
        }
        return null;
    }

    private static boolean matches(byte[] bytes, int offset, String tag) {
        for (int i = 0; i < tag.length(); i++) {
            if (bytes[offset + i] != tag.charAt(i)) return false;
        }
        return true;
    }

    private static int shortLE(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8);
    }

    private static int intLE(byte[] bytes, int offset) {
        return shortLE(bytes, offset) | (shortLE(bytes, offset + 2) << 16);
    }
}
