package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * v176: delete purana tareeka (owner ka hukm) — 3-4 updates
 * pehle wala delete hi rahega, koi naya ghost-purge nahi.
 * v172 wala run-end automatic register + batch sync hata
 * diya; runner ka purana delete + scan chalega, live
 * MP4/live photo samet. Registration sirf manual Gallery
 * Scan se, jaisa v171 tak tha.
 */
public class BulkV176Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    private static File find(String rel) {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("file nahi mili: " + rel, dir != null);
        return new File(dir, rel);
    }

    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test public void noNewGhostPurge() throws Exception {
        String reg = read(BASE + "BulkMediaRegister.java");
        assertFalse(reg.contains("purgeMissingOutputs"));
        assertFalse(reg.contains("ghostPaths"));
        String drop = read(BASE + "BulkDropFolders.java");
        assertFalse(drop.contains("purgeMissingOutputs"));
    }

    @Test public void runEndPuranaDeleteFlow() throws Exception {
        String run = read(BASE + "BulkRunHelper.java");
        // Delete/run ke baad app khud register/sync nahi karega
        assertFalse(run.contains("BulkMediaRegister.registerProject"));
        assertFalse(run.contains("BulkDropFolders.syncBatches"));
        // Manual Gallery Scan waisa hi barqarar
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(drop.contains("registerAllProjects"));
    }

    @Test public void crashGuards() throws Exception {
        // Background sync fail ho to app band na ho
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(drop.contains("syncNow fail (app mehfooz)"));
        assertTrue(drop.contains("catch (Throwable ignored) {}"));
        // Register pass bhi Throwable par rukta hai, crash nahi
        String reg = read(BASE + "BulkMediaRegister.java");
        assertTrue(reg.contains("catch (Throwable t)"));
        // Hold preview dialog show guard
        String prev = read(BASE + "BulkMediaPreview.java");
        assertTrue(prev.contains("CRASH GUARD"));
        assertTrue(prev.contains("!a.isDestroyed()) dialog.show()"));
        // Thumbnail thread guard
        String gal = read(BASE + "BulkGalleryActivity.java");
        assertTrue(gal.contains("newFixedThreadPool(6)"));
        assertTrue(gal.contains("16 * 1024 * 1024"));
        assertFalse(prev.contains("setImageURI"));
        assertTrue(prev.contains("getScaledFrameAtTime"));
        String stage = read(BASE + "BulkStageActivity.java");
        assertTrue(stage.contains("mDragFromIndex - 1"));
    }

    @Test public void liveDeleteRunnerMeHai() throws Exception {
        // Live designs 21/28/30: delete MP4 + live photo dono
        // purane ghost_remove + bulk_scan_gone se hatata hai
        int[] live = {21, 28, 30};
        for (int n : live) {
            File zip = find("app/src/main/assets/bulk/projects/"
                + "mockup_project_" + n + ".zip");
            boolean ok = false;
            try (ZipFile zf = new ZipFile(zip)) {
                java.util.Enumeration<? extends ZipEntry> e = zf.entries();
                while (e.hasMoreElements()) {
                    ZipEntry en = e.nextElement();
                    if (!en.getName().endsWith(".py")) continue;
                    java.io.ByteArrayOutputStream bos =
                        new java.io.ByteArrayOutputStream();
                    java.io.InputStream in = zf.getInputStream(en);
                    byte[] buf = new byte[8192]; int r;
                    while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
                    String s = new String(bos.toByteArray(),
                        StandardCharsets.UTF_8);
                    if (s.contains("def ghost_remove")
                            && s.contains("bulk_scan_gone()")
                            && s.contains("'.mp4'")) ok = true;
                }
            }
            assertTrue("live delete Project " + n, ok);
        }
    }
}
