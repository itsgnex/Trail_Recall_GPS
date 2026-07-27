package nisargpatel.deadreckoning.trail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CommonAudioCacheTest {

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void phraseIdLocalCacheHitReusesSavedWav() throws Exception {
        CommonAudioCache cache = cache();
        AtomicInteger downloads = new AtomicInteger();
        File saved = cache.getOrDownload("return-start", () -> {
            downloads.incrementAndGet();
            return validWav();
        });

        File hit = cache.getOrDownload("return-start", () -> {
            downloads.incrementAndGet();
            return validWav();
        });

        assertEquals(saved, hit);
        assertEquals(1, downloads.get());
        assertTrue(CommonAudioCache.isValidWav(hit));
    }

    @Test
    public void phraseIdCacheMissDownloadsAndStoresValidWav() throws Exception {
        CommonAudioCache cache = cache();

        File downloaded = cache.getOrDownload("decision-point", CommonAudioCacheTest::validWav);

        assertNotNull(downloaded);
        assertTrue(downloaded.isFile());
        assertTrue(downloaded.getParentFile().getName().equals("common_audio"));
        assertEquals(downloaded, cache.getValid("decision-point"));
    }

    @Test
    public void corruptedCacheFileIsDeletedAutomatically() throws Exception {
        CommonAudioCache cache = cache();
        assertTrue(cache.getDirectory().mkdirs());
        File corrupt = cache.fileFor("arrival");
        try (FileOutputStream output = new FileOutputStream(corrupt)) {
            output.write("not-a-wave".getBytes(StandardCharsets.UTF_8));
        }

        assertNull(cache.getValid("arrival"));
        assertFalse(corrupt.exists());
    }

    @Test
    public void duplicateConcurrentRequestsDownloadPhraseOnce() throws Exception {
        CommonAudioCache cache = cache();
        AtomicInteger downloads = new AtomicInteger();
        CountDownLatch downloadStarted = new CountDownLatch(1);
        CountDownLatch releaseDownload = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CommonAudioCache.Downloader downloader = () -> {
            downloads.incrementAndGet();
            downloadStarted.countDown();
            assertTrue(releaseDownload.await(2, TimeUnit.SECONDS));
            return validWav();
        };
        try {
            Future<File> first = executor.submit(() -> cache.getOrDownload("straight", downloader));
            assertTrue(downloadStarted.await(2, TimeUnit.SECONDS));
            Future<File> second = executor.submit(() -> cache.getOrDownload("straight", downloader));
            releaseDownload.countDown();

            assertEquals(first.get(2, TimeUnit.SECONDS), second.get(2, TimeUnit.SECONDS));
            assertEquals(1, downloads.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private CommonAudioCache cache() throws Exception {
        return new CommonAudioCache(new File(temporaryFolder.newFolder(), "common_audio"));
    }

    private static byte[] validWav() {
        byte[] wav = new byte[48];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, wav, 0, 4);
        System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, wav, 8, 4);
        return wav;
    }
}
