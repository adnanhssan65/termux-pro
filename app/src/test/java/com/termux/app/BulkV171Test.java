package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * v171 batch (RELEASE HOLD):
 * 1) Run pill shuru me nahi — sirf jab kisi design me video
 *    add ho tab show; warna hidden or list seedhi images ki.
 *    LIVE choice Settings me waisi hi rehti hai.
 * 2) Batch EK hi shared Batches folder me continuing number
 *    1,2,3... me ata hai or gallery me register hota hai —
 *    folder-system samet.
 * 3) Batch Folder setting: Ek Folder (default) / Alag Folder
 *    (har batch apne naam ke folder me) / Har Dafa Poochho
 *    (batch popup par Ek/Alag sawal).
 */
public class BulkV171Test {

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
    public void batchBaseNumberPure() {
        // Khaali folder: asal number waisay hi 1,2,3
        assertEquals(1, BulkDropFolders.batchBaseNumber(0, 1));
        // Mojooda max chhota: asal number barqarar
        assertEquals(5, BulkDropFolders.batchBaseNumber(4, 5));
        // Takrao: continuing, parity wahi (odd=mockup)
        assertEquals(11, BulkDropFolders.batchBaseNumber(10, 1));
        assertEquals(13, BulkDropFolders.batchBaseNumber(11, 1));
        // Even min (ready se shuru unit) parity even
        assertEquals(12, BulkDropFolders.batchBaseNumber(10, 2));
        assertEquals(-1, BulkDropFolders.batchBaseNumber(10, -1));
    }

    @Test
    public void batchDestNamePure() {
        assertEquals("11.jpg", BulkDropFolders.batchDestName(11, 1, "1.jpg"));
        assertEquals("12.jpg", BulkDropFolders.batchDestName(11, 1, "2.jpg"));
        assertEquals("14.mp4", BulkDropFolders.batchDestName(11, 1, "4.mp4"));
        assertEquals("1.jpg", BulkDropFolders.batchDestName(1, 1, "1.jpg"));
        assertEquals("cover.jpg",
            BulkDropFolders.batchDestName(11, 1, "cover.jpg"));
    }

    @Test
    public void runPillOnlyWhenVideoAdded() throws Exception {
        String dash = read(BASE + "BulkDashboardActivity.java");
        int run = dash.indexOf("private void showQuickRun()");
        assertTrue(run >= 0);
        String body = dash.substring(run,
            dash.indexOf("private void showRunPickerSheet", run));
        // Pill default hidden, video ho to hi visible
        assertTrue(body.contains("pillRow.setVisibility(View.GONE)"));
        assertTrue(body.contains("livePillVisibleForShown("));
        assertTrue(body.contains("shownProjects, videoDesigns"));
        assertTrue(body.contains("pillRow.setVisibility(View.VISIBLE)"));
        // Video na ho to counts images par, Settings choice mehfooz
        assertTrue(body.contains("BulkProjects.sLiveMode = 0"));
        assertTrue(body.contains("BulkProjects.sLiveMode = savedMode"));
    }

    @Test
    public void videoGateModeIndependent() throws Exception {
        String proj = read(BASE + "BulkProjects.java");
        int gate = proj.indexOf("public static boolean hasCountableVideoInput");
        assertTrue(gate >= 0);
        String body = proj.substring(gate,
            proj.indexOf("public static boolean anyCountableVideoInput", gate));
        // sLiveMode par nirbhar nahi, hidden/_temp/preview bahar
        assertTrue(!body.contains("sLiveMode"));
        assertTrue(body.contains("_temp"));
        assertTrue(body.contains("previewFileName"));
    }

    @Test
    public void batchSyncsToOneSharedFolder() throws Exception {
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(drop.contains("public static synchronized int syncBatches"));
        assertTrue(drop.contains("BulkMirror.BATCHES_SUB"));
        assertTrue(drop.contains("batchBaseNumber(existingMax, unitMin)"));
        // syncNow + manual Gallery Scan dono se chalta hai
        assertTrue(drop.contains("syncBatches(ctx, known, false)"));
        assertTrue(drop.contains("syncBatches(ctx, knownNumbers(), true)"));
        // Move ke baad register — gallery album show ho
        assertTrue(drop.contains("BulkMediaRegister.registerBatches"));
    }

    @Test
    public void batchesRegisterAllProjects() throws Exception {
        String reg = read(BASE + "BulkMediaRegister.java");
        assertTrue(reg.contains("public static int registerBatches"));
        int rp = reg.indexOf("public static int registerProject");
        String body = reg.substring(rp,
            reg.indexOf("public static int registerBatches", rp));
        // Batches sab ke liye; v172 se folder-system ke
        // Mockups/Ready bhi, Pairs sirf purane projects par
        assertTrue(body.contains("BulkMirror.BATCHES_SUB"));
        assertTrue(body.contains("BulkProjects.folderMockupsSub(n)"));
        assertTrue(body.contains("BulkProjects.folderReadySub(n)"));
        assertTrue(!body.contains("if (BulkProjects.isFolderSystem(n)) return 0;"));
    }

    @Test
    public void batchFolderChoicePure() {
        assertEquals(BulkRunSettings.BATCH_FOLDER_ONE,
            BulkRunSettings.normalizeBatchFolder(null));
        assertEquals(BulkRunSettings.BATCH_FOLDER_ONE,
            BulkRunSettings.normalizeBatchFolder("ghalat"));
        assertEquals(BulkRunSettings.BATCH_FOLDER_SEPARATE,
            BulkRunSettings.normalizeBatchFolder("SEPARATE"));
        assertEquals(BulkRunSettings.BATCH_FOLDER_ASK,
            BulkRunSettings.normalizeBatchFolder("ASK"));
        // Ek: hamesha ek folder; Alag: hamesha alag;
        // Poochho: popup wala jawab chalega
        assertTrue(!BulkRunSettings.batchSeparate("ONE", "SEPARATE"));
        assertTrue(BulkRunSettings.batchSeparate("SEPARATE", "ONE"));
        assertTrue(BulkRunSettings.batchSeparate("ASK", "SEPARATE"));
        assertTrue(!BulkRunSettings.batchSeparate("ASK", "ONE"));
        assertTrue(!BulkRunSettings.batchSeparate(null, null));
    }

    @Test
    public void batchFolderSettingAndAskPopup() throws Exception {
        String helper = read(BASE + "BulkRunHelper.java");
        assertTrue(helper.contains("refreshBatchFolderGroup"));
        assertTrue(helper.contains("BulkStrings.BATCH_FOLDER_ASK"));
        String act = read(BASE + "BulkProjectsActivity.java");
        assertTrue(act.contains("BATCH_FOLDER_ASK"));
        assertTrue(act.contains("writeBatchFolderChoice"));
        String drop = read(BASE + "BulkDropFolders.java");
        assertTrue(drop.contains("batchSeparate("));
        assertTrue(drop.contains("separateBatchDir"));
        String reg = read(BASE + "BulkMediaRegister.java");
        assertTrue(reg.contains("BulkMirror.BATCHES_SUB.equals(d.getName())"));
    }
}
