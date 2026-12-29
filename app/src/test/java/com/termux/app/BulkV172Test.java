package com.termux.app;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * v172 gallery fix (RELEASE HOLD — build sirf owner ke word par):
 * Project 5 ka folder dost ke phone par gallery me show nahi
 * hota tha. Wajah: folder-system outputs (N_Mockups /
 * N_Ready_Wallpapers) sirf runner ki termux-media-scan par
 * thay; wo scan miss ho to folder kabhi gallery me nahi ata
 * tha, or manual Gallery Scan bhi in folders ko skip karta
 * tha. Fix SAB folder-system projects par hai:
 * 1) registerProject ab Mockups + Ready + Batches register
 *    karta hai (signature plan — sirf nayi files).
 * 2) Run khatam honay par app khud us project ki nayi files
 *    register kar deta hai.
 */
public class BulkV172Test {

    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) {
            dir = dir.getParentFile();
        }
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(
            new File(dir, rel).toPath()), StandardCharsets.UTF_8);
    }

    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test
    public void registerProjectCoversFolderSystemOutputs() throws Exception {
        String src = read(BASE + "BulkMediaRegister.java");
        assertTrue(src.contains("BulkProjects.folderMockupsSub(n)"));
        assertTrue(src.contains("BulkProjects.folderReadySub(n)"));
        assertTrue(src.contains("BulkMirror.BATCHES_SUB"));
        assertTrue(src.contains("BulkMirror.PAIRS_SUB"));
    }

    @Test
    public void batchSyncSharedWarehouseAndOneRegistry() throws Exception {
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(drop.contains("syncBatchWarehouse"));
        assertTrue(drop.contains("\"Ready_Upload_Batches\""));
        String reg = read(BASE + "BulkMediaRegister.java");
        assertTrue(reg.contains("REGISTER_LOCK"));
        assertTrue(reg.contains("registerDirs(ctx, n, dirs, KEY_PREFIX, true)"));
        assertTrue(reg.contains("registerDirs(ctx, n, dirs, KEY_PREFIX, healed > 0)"));
        assertTrue(!reg.contains(
            "registerDirs(ctx, n, dirs, \"batches_registered_\")"));
    }

    @Test
    public void runEndRegistersNewFiles() throws Exception {
        // v176 owner ka hukm: delete purana tareeka — v172
        // wala run-end automatic register hata diya gaya.
        String src = read(BASE + "BulkRunHelper.java");
        assertTrue(!src.contains(
            "BulkMediaRegister.registerProject(fCtx, fNum)"));
    }
}
