package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** v177: Home Run list pehle jaisi — sirf input/ready wale. */
public class BulkV177Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    private static BulkProjects.ProjectInfo project(int n) {
        return new BulkProjects.ProjectInfo(
            n, "Project " + n, "w" + n, "b" + n, "d" + n, true);
    }

    @Test public void runListOnlyInputReadyDesigns() {
        List<BulkProjects.ProjectInfo> all = Arrays.asList(
            project(1), project(2), project(3), project(32));
        Map<Integer, Integer> counts = new HashMap<>();
        counts.put(1, 0);
        counts.put(2, 4);
        counts.put(3, 0);
        counts.put(32, 1);

        List<BulkProjects.ProjectInfo> out =
            BulkProjects.filterRunnable(all, counts);
        assertEquals(2, out.size());
        assertEquals(2, out.get(0).number);
        assertEquals(32, out.get(1).number);
    }

    @Test public void runListEmptyWhenAllZero() {
        List<BulkProjects.ProjectInfo> all = Arrays.asList(
            project(1), project(2), project(3));
        Map<Integer, Integer> counts = new HashMap<>();
        counts.put(1, 0);
        counts.put(2, 0);
        counts.put(3, 0);
        assertTrue(BulkProjects.filterRunnable(all, counts).isEmpty());
    }

    @Test public void dashboardHasNoAllZeroFallback() throws Exception {
        String src = read("app/src/main/java/com/termux/app/"
            + "BulkDashboardActivity.java");
        assertFalse(src.contains(
            "if (runnable.isEmpty()) runnable.addAll(allProjects);"));
        assertTrue(src.contains("BulkProjects.filterRunnable(allProjects, counts)"));
        assertTrue(src.contains("BulkStrings.NO_MATCHING"));
    }

    @Test public void runListScrollsInsideBoundedScrollView() throws Exception {
        String src = read("app/src/main/java/com/termux/app/"
            + "BulkDashboardActivity.java");
        assertTrue(src.contains("final android.widget.ScrollView listScroll"));
        assertTrue(src.contains("listScroll.addView(listBox"));
        assertTrue(src.contains("panel.addView(listScroll)"));
        assertTrue(src.contains("heightPixels * 0.58"));
        assertFalse(src.contains("panel.addView(listBox)"));
    }

    @Test public void livePillOnlyWhenLiveDesignShown() {
        Set<Integer> video = new TreeSet<>(Arrays.asList(21, 28, 30));
        // Sirf image designs samne: pill nahi
        assertFalse(BulkProjects.livePillVisibleForShown(
            Arrays.asList(project(2), project(5), project(6)), video));
        // Live design samne: pill ayega
        assertTrue(BulkProjects.livePillVisibleForShown(
            Arrays.asList(project(2), project(28)), video));
        // Khaali / null: pill nahi
        assertFalse(BulkProjects.livePillVisibleForShown(
            Arrays.asList(), video));
        assertFalse(BulkProjects.livePillVisibleForShown(null, video));
        assertFalse(BulkProjects.livePillVisibleForShown(
            Arrays.asList(project(28)), null));
    }

    @Test public void livePillScreenParSettingMeDoubleNahi() throws Exception {
        String dash = read("app/src/main/java/com/termux/app/"
            + "BulkDashboardActivity.java");
        // Pill Home Run screen par hai (v180 preview pass)
        assertTrue(dash.contains("livePillRow(this,"));
        assertTrue(dash.contains("livePillVisibleForShown("));
        String proj = read("app/src/main/java/com/termux/app/"
            + "BulkProjects.java");
        int gate = proj.indexOf("public static boolean isVideoProject");
        String body = proj.substring(gate,
            proj.indexOf("public static boolean hasCountableVideoInput", gate));
        assertTrue(body.contains("hasLiveVideoMarker(sharedProjectDir(n))"));
        String stage = read("app/src/main/java/com/termux/app/"
            + "BulkStageActivity.java");
        assertTrue(stage.contains("livePillRow(this, null)"));
        assertTrue(stage.contains(
            "BulkProjects.isVideoProject(mSelectedNumber)"));
    }

    @Test public void versionCodeIs182() throws Exception {
        assertTrue(read("app/build.gradle").contains("versionCode 183"));
    }

    // ------------------------------------------------ delete gallery saaf

    @Test public void deleteCleanupKinds() {
        assertEquals(BulkDeleteCleanup.KIND_TAYAAR,
            BulkDeleteMenu.cleanupKind("w32.py", 1));
        assertEquals(BulkDeleteCleanup.KIND_MOCKUPS,
            BulkDeleteMenu.cleanupKind("w32.py", 2));
        assertEquals(BulkDeleteCleanup.KIND_INPUT,
            BulkDeleteMenu.cleanupKind("w32.py", 3));
        assertEquals(BulkDeleteCleanup.KIND_WAREHOUSE,
            BulkDeleteMenu.cleanupKind("w32.py", 4));
        assertEquals(BulkDeleteCleanup.KIND_RESTORE,
            BulkDeleteMenu.cleanupKind("w32.py", 5));
        assertEquals(BulkDeleteCleanup.KIND_INPUT,
            BulkDeleteMenu.cleanupKind("system_core.py", 1));
        assertEquals(BulkDeleteCleanup.KIND_TAYAAR,
            BulkDeleteMenu.cleanupKind("system_core.py", 2));
        assertEquals(BulkDeleteCleanup.KIND_WAREHOUSE,
            BulkDeleteMenu.cleanupKind("system_core.py", 3));
        assertEquals(BulkDeleteCleanup.KIND_NONE,
            BulkDeleteMenu.cleanupKind("w32.py", 9));
    }

    @Test public void batchCopiesDeleteHotiHainRestoreWaliBhi() {
        // Tayaar/Warehouse: mockup, ready, live, restore wali sab
        for (int kind : new int[]{BulkDeleteCleanup.KIND_TAYAAR,
                BulkDeleteCleanup.KIND_WAREHOUSE}) {
            assertTrue(BulkDeleteCleanup.shouldDelete("1.jpg", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("2.jpg", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("3.mp4", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("1_back1.jpg", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("2_1.jpg", kind));
            assertFalse(BulkDeleteCleanup.shouldDelete(".nomedia", kind));
            assertFalse(BulkDeleteCleanup.shouldDelete("notes.txt", kind));
        }
        // Sirf Mockups: odd mockup jaye, even ready rahe,
        // restore wali "_back" naam bhi parity se pehchani jaye
        assertTrue(BulkDeleteCleanup.shouldDelete("1.jpg",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertTrue(BulkDeleteCleanup.shouldDelete("3_back1.jpg",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertFalse(BulkDeleteCleanup.shouldDelete("2.jpg",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertFalse(BulkDeleteCleanup.shouldDelete("4_back1.jpg",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertEquals(1L, BulkDeleteCleanup.leadingNumber("1_back1.jpg"));
        assertEquals(12L, BulkDeleteCleanup.leadingNumber("12_1.jpg"));
        assertEquals(-1L, BulkDeleteCleanup.leadingNumber("abc.jpg"));
    }

    @Test public void videoBatchCopiesBhiDeleteProjectKhali() {
        // Video wale (live 21/28/30): project khali honay ke
        // baad Batches ki mp4 copies gallery me na rahen.
        for (int kind : new int[]{BulkDeleteCleanup.KIND_TAYAAR,
                BulkDeleteCleanup.KIND_WAREHOUSE,
                BulkDeleteCleanup.KIND_INPUT}) {
            assertTrue(BulkDeleteCleanup.shouldDelete("1.mp4", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("2.mp4", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("3_back1.mp4", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("4.MP4", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("5.mov", kind));
            assertTrue(BulkDeleteCleanup.shouldDelete("6.mkv", kind));
        }
        // Sirf Mockups: odd video mockup jaye, even ready rahe
        assertTrue(BulkDeleteCleanup.shouldDelete("1.mp4",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertTrue(BulkDeleteCleanup.shouldDelete("3_back1.mp4",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertFalse(BulkDeleteCleanup.shouldDelete("2.mp4",
            BulkDeleteCleanup.KIND_MOCKUPS));
        assertFalse(BulkDeleteCleanup.shouldDelete("4_back1.mp4",
            BulkDeleteCleanup.KIND_MOCKUPS));
        // Warehouse video backup/restore path bhi waisa hi
        assertEquals("Ready_Upload_Batches/Batch_Gallery/1.mp4",
            BulkDeleteCleanup.warehouseBackupRel("Batches", "1.mp4"));
        assertEquals("Ready_Upload_Batches/MeraBatch/2.mp4",
            BulkDeleteCleanup.warehouseBackupRel(
                "Batches", "MeraBatch/2.mp4"));
        // Registry ghost video bhi scan-gone list me aye,
        // mojooda video aur DCIM mehfooz rahe
        String root = "/storage/emulated/0/TermuxMod/Project 28";
        java.util.Set<String> keys = new java.util.HashSet<>(
            Arrays.asList(
                root + "/Batches/1.mp4|100:200",
                root + "/Batches/2.mp4|100:200",
                root + "/28_Ready_Wallpapers/4.mp4|100:200",
                "/storage/emulated/0/DCIM/v.mp4|1:2"));
        java.util.Set<String> existing = new java.util.HashSet<>(
            Arrays.asList(root + "/Batches/2.mp4"));
        List<String> ghosts = BulkDeleteCleanup.ghostPaths(
            keys, root, existing);
        assertEquals(2, ghosts.size());
        assertTrue(ghosts.contains(root + "/Batches/1.mp4"));
        assertTrue(ghosts.contains(
            root + "/28_Ready_Wallpapers/4.mp4"));
    }

    @Test public void warehouseBackupRestorePath() {
        // Ek Folder ki loose batch file backup me warehouse ke
        // andar jati hai, taake Restore use wapas la sake
        assertEquals("Ready_Upload_Batches/Batch_Gallery/1.jpg",
            BulkDeleteCleanup.warehouseBackupRel("Batches", "1.jpg"));
        // Alag Folder ka naam mehfooz
        assertEquals("Ready_Upload_Batches/MeraBatch/2.jpg",
            BulkDeleteCleanup.warehouseBackupRel(
                "Batches", "MeraBatch/2.jpg"));
        // Warehouse wali waisi hi
        assertEquals("Ready_Upload_Batches/P32_Batch_1/1.jpg",
            BulkDeleteCleanup.warehouseBackupRel(
                "Ready_Upload_Batches", "P32_Batch_1/1.jpg"));
    }

    @Test public void registeredGhostPaths() {
        String root = "/storage/emulated/0/TermuxMod/Project 32";
        java.util.Set<String> keys = new java.util.HashSet<>(
            Arrays.asList(
                root + "/Batches/1.jpg|100:200",
                root + "/Batches/2.jpg|100:200",
                root + "/32_Mockups/3.jpg|100:200",
                "/storage/emulated/0/DCIM/x.jpg|1:2"));
        java.util.Set<String> existing = new java.util.HashSet<>(
            Arrays.asList(root + "/Batches/2.jpg"));
        List<String> ghosts = BulkDeleteCleanup.ghostPaths(
            keys, root, existing);
        assertEquals(2, ghosts.size());
        assertTrue(ghosts.contains(root + "/Batches/1.jpg"));
        assertTrue(ghosts.contains(root + "/32_Mockups/3.jpg"));
    }

    @Test public void deleteGalleryWiringPuranaTareeka() throws Exception {
        String cleanup = read("app/src/main/java/com/termux/app/"
            + "BulkDeleteCleanup.java");
        // Batch copies ke tamam roots
        assertTrue(cleanup.contains("BulkMirror.BATCHES_SUB"));
        assertTrue(cleanup.contains("\"Ready_Upload_Batches\""));
        assertTrue(cleanup.contains("BulkProjects.warehouseDir(n)"));
        assertTrue(cleanup.contains("BulkProjects.pairsDir(n)"));
        // Gallery hatana purane scan-gone se, naya ghost-purge nahi
        assertTrue(cleanup.contains("MediaScannerConnection.scanFile"));
        assertFalse(cleanup.contains("MediaStore"));
        assertFalse(cleanup.contains("purgeMissingOutputs"));
        // Backup runner wala hi folder, restore wapas la sake
        assertTrue(cleanup.contains("\".mockup_backup_\" + n"));
        // Sync ke sath lock — copies wapas na ayen
        assertTrue(cleanup.contains("synchronized (BulkDropFolders.class)"));
        String drop = read("app/src/main/java/com/termux/app/"
            + "BulkDropFolders.java");
        assertTrue(drop.contains("public static synchronized int syncBatches"));
        // v180: har Delete option app khud — runner delete
        // sirf engine dekhta tha (0/0 wala masla), wo rasta gaya
        String run = read("app/src/main/java/com/termux/app/"
            + "BulkRunHelper.java");
        assertFalse(run.contains("cleanupBeforeRunner"));
        assertFalse(run.contains("runDeleteCommand"));
        String act = read("app/src/main/java/com/termux/app/"
            + "BulkProjectsActivity.java");
        assertTrue(act.contains("BulkDeleteCleanup.deleteDesign("));
        assertTrue(act.contains("BulkDeleteCleanup.restoreBackup("));
        assertTrue(act.contains("BulkDropFolders.syncNow(this)"));
        assertFalse(act.contains("runDeleteCommand"));
        assertFalse(act.contains("runInTerminal(delCmd)"));
        // Registry prune taake delete wapas register na ho
        String reg = read("app/src/main/java/com/termux/app/"
            + "BulkMediaRegister.java");
        assertTrue(reg.contains("pruneRegistered"));
        assertFalse(reg.contains("purgeMissingOutputs"));
    }

    @Test public void customMoveDesign3BelowDesign6() {
        List<Integer> section = Arrays.asList(1, 2, 3, 4, 5, 6, 7);
        // Design 3 pakad kar seedha Design 6 ke neeche
        assertEquals(Arrays.asList(1, 2, 4, 5, 6, 3, 7),
            BulkFavorites.movedToOrder(section, 3, 5));
        // Upar bhi seedha muntakhib jagah par
        assertEquals(Arrays.asList(1, 6, 2, 3, 4, 5, 7),
            BulkFavorites.movedToOrder(section, 6, 1));
        // Kinare se bahar target section ke andar rukta hai
        assertEquals(Arrays.asList(2, 3, 4, 5, 6, 7, 1),
            BulkFavorites.movedToOrder(section, 1, 99));
        assertEquals(Arrays.asList(7, 1, 2, 3, 4, 5, 6),
            BulkFavorites.movedToOrder(section, 7, -99));
    }

    @Test public void pickerUsesCustomGripMoveNotArrows() throws Exception {
        String src = read("app/src/main/java/com/termux/app/"
            + "BulkStageActivity.java");
        assertTrue(src.contains("Drag karke sort karein"));
        assertTrue(src.contains("onPickerDragTouch(rowRef, v, p.number, e)"));
        assertTrue(src.contains("BulkFavorites.movedToOrder(section, number, target)"));
        // Scroll touch na chheene: DOWN par hi lock, aur drag
        // foran active (v178: 1-second hold gate khatam, warna
        // 12dp harkat par cancel ho kar design hilta hi nahi tha)
        int down = src.indexOf("case android.view.MotionEvent.ACTION_DOWN:");
        int lock = src.indexOf(
            "mPickerScroll.requestDisallowInterceptTouchEvent(true);", down);
        int active = src.indexOf("mDragActive = true;", down);
        assertTrue(lock > down && lock < active);
        assertFalse(src.contains("DRAG_HOLD_MS"));
        assertFalse(src.contains("mDragArmRunnable"));
        // bringToFront LinearLayout me row ko aakhir me bhej
        // deta hai — drag row layout se gayab ho jati thi
        assertFalse(src.contains("panel.bringToFront()"));
        // Lambi list ke liye kinare par auto-scroll
        assertTrue(src.contains("startPickerDragAutoScroll()"));
        assertTrue(src.contains("mPickerScroll.scrollBy(0, speed)"));
        // Arrow wala ek-qadam tareeka bilkul khatam
        assertFalse(src.contains("movePickerDesign"));
        assertFalse(src.contains("Design upar karo"));
        assertFalse(src.contains("Design neeche karo"));
        assertFalse(src.contains("\\u25b2"));
        assertFalse(src.contains("\\u25bc"));
    }

}
