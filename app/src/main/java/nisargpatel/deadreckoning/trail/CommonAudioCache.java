package nisargpatel.deadreckoning.trail;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;

public final class CommonAudioCache {

    public interface Downloader {
        byte[] download() throws Exception;
    }

    private static final ConcurrentHashMap<String, Object> DOWNLOAD_LOCKS = new ConcurrentHashMap<>();
    private final File directory;

    public CommonAudioCache(File directory) {
        this.directory = directory;
    }

    public File getValid(String phraseId) {
        File file = fileFor(phraseId);
        if (!file.exists()) {
            return null;
        }
        if (!isValidWav(file)) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return null;
        }
        return file;
    }

    public File getOrDownload(String phraseId, Downloader downloader) throws Exception {
        File cached = getValid(phraseId);
        if (cached != null) {
            return cached;
        }
        String key = stableKey(phraseId);
        Object lock = DOWNLOAD_LOCKS.computeIfAbsent(key, ignored -> new Object());
        try {
            synchronized (lock) {
                cached = getValid(phraseId);
                if (cached != null) {
                    return cached;
                }
                byte[] wav = downloader.download();
                if (!isValidWav(wav)) {
                    throw new IllegalStateException("Downloaded common audio is not a valid WAV.");
                }
                ensureDirectory();
                File target = fileFor(phraseId);
                File temporary = File.createTempFile(target.getName(), ".tmp", directory);
                try {
                    try (FileOutputStream output = new FileOutputStream(temporary)) {
                        output.write(wav);
                        output.getFD().sync();
                    }
                    moveAtomically(temporary, target);
                    return target;
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    temporary.delete();
                }
            }
        } finally {
            DOWNLOAD_LOCKS.remove(key, lock);
        }
    }

    public int clearCorrupted() {
        int removed = 0;
        File[] files = directory.listFiles(
                (dir, name) -> name.endsWith(".wav") || name.endsWith(".tmp"));
        if (files == null) {
            return 0;
        }
        for (File file : files) {
            if ((file.getName().endsWith(".tmp") || !isValidWav(file)) && file.delete()) {
                removed++;
            }
        }
        return removed;
    }

    public int clearAll() {
        int removed = 0;
        File[] files = directory.listFiles();
        if (files == null) {
            return 0;
        }
        for (File file : files) {
            if (file.delete()) {
                removed++;
            }
        }
        return removed;
    }

    public File getDirectory() {
        return directory;
    }

    File fileFor(String phraseId) {
        return new File(directory, "phrase-" + stableKey(phraseId) + ".wav");
    }

    static boolean isValidWav(byte[] data) {
        return data != null
                && data.length > 44
                && matches(data, 0, "RIFF")
                && matches(data, 8, "WAVE");
    }

    static boolean isValidWav(File file) {
        if (file == null || !file.isFile() || file.length() <= 44) {
            return false;
        }
        byte[] header = new byte[12];
        try (FileInputStream input = new FileInputStream(file)) {
            return input.read(header) == header.length
                    && matches(header, 0, "RIFF")
                    && matches(header, 8, "WAVE");
        } catch (Exception ignored) {
            return false;
        }
    }

    private void ensureDirectory() {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IllegalStateException("Unable to create common audio cache: " + directory);
        }
    }

    private static void moveAtomically(File source, File target) throws Exception {
        try {
            Files.move(source.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String stableKey(String phraseId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    String.valueOf(phraseId).getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder();
            for (byte value : digest) {
                key.append(String.format("%02x", value));
            }
            return key.toString();
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static boolean matches(byte[] data, int offset, String expected) {
        byte[] bytes = expected.getBytes(StandardCharsets.US_ASCII);
        if (offset + bytes.length > data.length) {
            return false;
        }
        for (int index = 0; index < bytes.length; index++) {
            if (data[offset + index] != bytes[index]) {
                return false;
            }
        }
        return true;
    }
}
