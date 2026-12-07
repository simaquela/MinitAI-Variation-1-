package minitai.storage;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** Stages workspace file replacements and replays a committed batch after interruption. */
final class WorkspaceWrites {
    private static final String[] FILES = {
        FileManager.MEETINGS_FILE, FileManager.TASKS_FILE, FileManager.UPCOMING_FILE,
        FileManager.HISTORY_FILE, FileManager.MESSAGES_FILE, FileManager.SUBMISSIONS_FILE,
        FileManager.REVIEWS_FILE, FileManager.COMMIT_RECEIPTS_FILE
    };
    private static final String MANIFEST = "commit.txt";
    private final Path directory;
    private final Path journal;
    private final String[][] staged = new String[FILES.length][];
    private final int[] counts = new int[FILES.length];

    WorkspaceWrites(Path directory) {
        this.directory = directory;
        journal = directory.resolve(".minitai-pending");
    }

    /** Keeps only the final state for each file touched in a transaction. */
    void stage(String filename, String[] lines, int count) {
        int index = indexOf(filename);
        staged[index] = lines;
        counts[index] = count;
    }

    /** Writes all staged files before publishing the durable commit marker. */
    void commit() throws IOException {
        Files.createDirectories(journal);
        String[] manifest = new String[FILES.length];
        int count = 0;
        for (int i = 0; i < FILES.length; i++) {
            if (staged[i] == null) continue;
            checkTarget(directory.resolve(FILES[i]));
            replaceText(journal.resolve(FILES[i]), staged[i], counts[i]);
            manifest[count++] = FILES[i];
        }
        replaceText(journal.resolve(MANIFEST), manifest, count);
        recover();
    }

    boolean isCommitted() {
        return Files.isRegularFile(journal.resolve(MANIFEST));
    }

    /** Copies staged files so a crash halfway through publication can replay all of them. */
    void recover() throws IOException {
        Path manifest = journal.resolve(MANIFEST);
        if (Files.exists(manifest, LinkOption.NOFOLLOW_LINKS)) {
            try (BufferedReader reader = Files.newBufferedReader(manifest, StandardCharsets.UTF_8)) {
                String filename;
                while ((filename = reader.readLine()) != null) {
                    indexOf(filename);
                    Path target = directory.resolve(filename);
                    checkTarget(target);
                    Path temp = Files.createTempFile(directory, filename, ".tmp");
                    try {
                        Files.copy(journal.resolve(filename), temp, StandardCopyOption.REPLACE_EXISTING);
                        moveIntoPlace(temp, target);
                    } finally {
                        Files.deleteIfExists(temp);
                    }
                }
            }
            Files.delete(manifest);
        }
        cleanStagedFiles();
    }

    /** Any files left without a marker are safe to discard. */
    void discard() {
        cleanStagedFiles();
    }

    private void cleanStagedFiles() {
        if (!Files.isDirectory(journal, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            for (String filename : FILES) Files.deleteIfExists(journal.resolve(filename));
            Files.deleteIfExists(journal);
        } catch (IOException e) {
            System.err.println("MinitAI: could not clear a workspace save journal.");
        }
    }

    static void replaceText(Path target, String[] lines, int count) throws IOException {
        Files.createDirectories(target.getParent());
        checkTarget(target);
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (int i = 0; i < count; i++) {
                    writer.write(lines[i]);
                    writer.newLine();
                }
            }
            moveIntoPlace(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void moveIntoPlace(Path temp, Path target) throws IOException {
        try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void checkTarget(Path file) throws IOException {
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                && (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.isWritable(file))) {
            throw new IOException("Cannot replace " + file.getFileName());
        }
    }

    private static int indexOf(String filename) {
        for (int i = 0; i < FILES.length; i++) {
            if (FILES[i].equals(filename)) return i;
        }
        throw new IllegalArgumentException("Unknown workspace transaction file.");
    }
}
