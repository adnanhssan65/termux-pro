package com.termux.app;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** v174: delete pehle jaisa, thumbnail + tez hold preview. */
public class BulkV174Test {

    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test
    public void holdPreviewIsFast() throws Exception {
        String src = read(BASE + "BulkGalleryActivity.java");
        assertTrue(src.contains("HOLD_PREVIEW_MS = 600L"));
    }

    @Test
    public void videoPreviewShowsPosterImmediately() throws Exception {
        String src = read(BASE + "BulkMediaPreview.java");
        assertTrue(src.contains("MediaMetadataRetriever"));
        assertTrue(src.contains("poster.setVisibility(View.GONE)"));
    }

    @Test
    public void thumbnailsRolledBackAfterCrash() throws Exception {
        String src = read(BASE + "BulkGalleryActivity.java");
        // v176: mehdood pool (3) + dedupe, crash guard barqarar
        assertTrue(src.contains("Executors.newFixedThreadPool(3)"));
        assertTrue(src.contains("mThumbLoading"));
        assertTrue(!src.contains("loadThumbnail(uri, new Size(reqSize, reqSize), null)"));
        assertTrue(src.contains("catch (Throwable ignored)"));
    }

    @Test
    public void designDragNeedsOneSecondHold() throws Exception {
        String src = read(BASE + "BulkStageActivity.java");
        assertTrue(src.contains("DRAG_HOLD_MS = 1000L"));
        assertTrue(src.contains("postDelayed(mDragArmRunnable, DRAG_HOLD_MS)"));
        assertTrue(src.contains("boolean commit = mDragActive"));
    }

    @Test
    public void deleteStaysAsBefore() throws Exception {
        String reg = read(BASE + "BulkMediaRegister.java");
        assertTrue(!reg.contains("ghost purge"));
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(!drop.contains("v174 DELETE FIX"));
    }
}
