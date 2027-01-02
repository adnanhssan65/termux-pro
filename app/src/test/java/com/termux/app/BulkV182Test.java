package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * v182 — v181 ignore. Add/Video loading rasta v177 wala
 * (perfect), baqi feature v180 walay. Live dono taraf show,
 * delete dono taraf saaf.
 */
public class BulkV182Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    @Test public void addVideoRastaV177Wala() throws Exception {
        String g = read(
            "app/src/main/java/com/termux/app/BulkGalleryActivity.java");
        int load = g.indexOf("ok = loadBuckets();");
        int purge = g.indexOf(
            "BulkMediaRegister.purgeGhostEntries(this, true);");
        assertTrue(load > 0 && purge > load);
        assertTrue(g.indexOf("purgeGhostEntries", purge + 20) < 0);
        int preload = g.indexOf("try { loadVideoBuckets(); }", load);
        assertTrue(preload > load && preload < purge);
        String buckets = g.substring(g.indexOf("private boolean loadBuckets()"),
            g.indexOf("private boolean loadVideoBuckets()"));
        assertFalse(buckets.contains("missingIds("));
        assertFalse(buckets.contains("loadBucketMeta(map"));
        assertTrue(buckets.contains("applyBucketMeta(map"));
        assertTrue(g.contains("mMissingImageIds = missing;"));
        assertTrue(g.contains("mMissingImageIds != null ? mMissingImageIds"));
        assertFalse(g.contains("sCachedBuckets"));
        assertFalse(g.contains("loadBucketsLegacy"));
        assertTrue(read("app/build.gradle").contains("versionCode 183"));
    }

    @Test public void liveDonoShowDeleteDonoTaraf() throws Exception {
        String g = read(
            "app/src/main/java/com/termux/app/BulkGalleryActivity.java");
        assertFalse(g.contains("isRealVideoMime"));
        assertTrue(g.contains("counterpartIds(ids, video)"));
        assertTrue(g.contains("uriForVideoFlag(id, !video)"));
        assertTrue(g.contains("refreshBucketsAfterTrash(!video)"));
    }
}
