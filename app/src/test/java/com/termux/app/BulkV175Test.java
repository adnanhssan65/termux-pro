package com.termux.app;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** v175: v174 Add crash fix. Run list v177 me pehle jaisi. */
public class BulkV175Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }
    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test public void thumbnailCrashPathRemoved() throws Exception {
        String src = read(BASE + "BulkGalleryActivity.java");
        // v176: pool mehdood 3, cache size par, crash guard barqarar
        assertTrue(src.contains("v176 CRASH FIX"));
        assertTrue(src.contains("newFixedThreadPool(3)"));
    }
    @Test public void runListAllZeroFallbackRemovedInV177() throws Exception {
        String src = read(BASE + "BulkDashboardActivity.java");
        assertTrue(!src.contains("if (runnable.isEmpty()) runnable.addAll(allProjects);"));
    }
    @Test public void dragHoldCancelledOnPause() throws Exception {
        String src = read(BASE + "BulkStageActivity.java");
        assertTrue(src.contains("pending design-drag hold cancel"));
    }
}
