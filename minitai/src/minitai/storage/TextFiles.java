package minitai.storage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opens UTF-8 text and accepts older files written with the host's native encoding. */
public final class TextFiles {
    private TextFiles() { }

    /** Decode the whole file before returning lines, so fallback never mixes encodings. */
    public static BufferedReader read(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException invalidUtf8) {
            Charset legacy = Charset.forName(System.getProperty("minitai.legacyCharset",
                    System.getProperty("native.encoding", Charset.defaultCharset().name())));
            text = legacy.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        return new BufferedReader(new StringReader(text));
    }
}
