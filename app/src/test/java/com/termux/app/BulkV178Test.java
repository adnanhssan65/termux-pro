package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v178 — purani pari copies ka saaf rasta (purana tareeka hi).
 * Delete-life simulation: har root ki files par wahi pure plan
 * chalaya jata hai jo asal cleanup chalata hai
 * (shouldDeleteInRoot), phir bachi hui files check hoti hain.
 */
public class BulkV178Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    /** Ek design ki poori delete-life: root -> files. */
    private static Map<String, List<String>> life() {
        Map<String, List<String>> roots = new LinkedHashMap<>();
        roots.put("Batches", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "3.mp4", "4.mp4", "1_back1.jpg")));
        roots.put("Ready_Upload_Batches", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg")));
        roots.put("Pairs", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "3.mp4", "4.mp4")));
        roots.put("Mockups", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "5.mp4")));
        roots.put("Ready Wallpapers", new ArrayList<>(Arrays.asList(
            "2.jpg", "4.jpg", "6.mp4")));
        roots.put("28_Mockups", new ArrayList<>(Arrays.asList("1.jpg")));
        roots.put("28_Ready_Wallpapers",
            new ArrayList<>(Arrays.asList("2.jpg")));
        // Ye roots cleanup ke plan me kabhi nahi aate:
        roots.put("shared", new ArrayList<>(Arrays.asList(
            "input1.jpg", "Preview - Project 28.mp4")));
        roots.put("DCIM", new ArrayList<>(Arrays.asList(
            "IMG_0001.jpg", "VID_0002.mp4")));
        return roots;
    }

    /** Cleanup roots (asal rootsFor wale naam, kind ke hisab se). */
    private static List<String> cleanupRoots(int kind) {
        if (kind == BulkDeleteCleanup.KIND_WAREHOUSE) {
            return Arrays.asList("Batches", "Ready_Upload_Batches");
        }
        if (kind == BulkDeleteCleanup.KIND_INPUT) {
            return Arrays.asList("shared", "28_wallpapers");
        }
        return Arrays.asList("Batches", "Ready_Upload_Batches", "Pairs",
            "Mockups", "28_Mockups", "Ready Wallpapers",
            "28_Ready_Wallpapers");
    }

    private static Map<String, List<String>> simulate(int kind) {
        Map<String, List<String>> roots = life();
        for (String root : cleanupRoots(kind)) {
            List<String> files = roots.get(root);
            if (files == null) continue;
            files.removeIf(name ->
                BulkDeleteCleanup.shouldDeleteInRoot(root, name, kind));
        }
        return roots;
    }

    @Test public void khaaliDesignPuraniCopiesKeSathDikhtaHai() {
        List<Integer> numbers = Arrays.asList(1, 2, 3, 28, 32);
        int[] totals = {0, 5, 0, 0, 0};
        int[] leftovers = {0, 0, 12, 7, 0};
        // 1 aur 32 bilkul khaali: chhupe. 3 aur 28 khaali magar
        // purani copies pari hain: Delete list me dikhte hain.
        assertEquals(Arrays.asList(2, 3, 28),
            BulkEmptyProjects.visibleNumbers(
                numbers, totals, leftovers, false));
        // Show All par sab, purana rawaj waisa hi
        assertEquals(numbers,
            BulkEmptyProjects.visibleNumbers(
                numbers, totals, leftovers, true));
        assertEquals(Arrays.asList(2),
            BulkEmptyProjects.visibleNumbers(numbers, totals, false));
    }

    @Test public void tayaarMaalSabPuraniCopiesSaafInputDcimSafe() {
        Map<String, List<String>> after =
            simulate(BulkDeleteCleanup.KIND_TAYAAR);
        for (String root : cleanupRoots(BulkDeleteCleanup.KIND_TAYAAR)) {
            assertTrue(root + " khaali hona chahiye: " + after.get(root),
                after.get(root).isEmpty());
        }
        // Input aur DCIM bilkul mehfooz
        assertEquals(2, after.get("shared").size());
        assertEquals(2, after.get("DCIM").size());
    }

    @Test public void sirfMockupsReadyMehfoozLiveBhi() {
        Map<String, List<String>> after =
            simulate(BulkDeleteCleanup.KIND_MOCKUPS);
        // Ready roots bilkul mehfooz (image + live video)
        assertEquals(Arrays.asList("2.jpg", "4.jpg", "6.mp4"),
            after.get("Ready Wallpapers"));
        assertEquals(Arrays.asList("2.jpg"),
            after.get("28_Ready_Wallpapers"));
        // Mockup roots poori saaf, parity jo bhi ho
        assertTrue(after.get("Mockups").isEmpty());
        assertTrue(after.get("28_Mockups").isEmpty());
        // Batches/Pairs me sirf odd mockup gaya, even ready bacha
        assertEquals(Arrays.asList("2.jpg", "4.mp4"), after.get("Batches"));
        assertEquals(Arrays.asList("2.jpg", "4.mp4"), after.get("Pairs"));
        assertEquals(Arrays.asList("2.jpg"),
            after.get("Ready_Upload_Batches"));
        // Input/DCIM mehfooz
        assertEquals(2, after.get("shared").size());
        assertEquals(2, after.get("DCIM").size());
    }

    @Test public void warehouseSirfBatchPairsMirrorMehfooz() {
        Map<String, List<String>> after =
            simulate(BulkDeleteCleanup.KIND_WAREHOUSE);
        assertTrue(after.get("Batches").isEmpty());
        assertTrue(after.get("Ready_Upload_Batches").isEmpty());
        // Tayaar maal (Pairs + mirror) warehouse se nahi urta
        assertEquals(4, after.get("Pairs").size());
        assertEquals(3, after.get("Mockups").size());
        assertEquals(3, after.get("Ready Wallpapers").size());
        assertEquals(2, after.get("DCIM").size());
    }

    @Test public void warehouseBackupRestoreAurPuranaBackupMehfooz()
            throws Exception {
        // Backup ke andar jagah: Restore [5] wapas warehouse me
        // rakhta hai, batch sync Batches + gallery me le ata hai
        assertEquals("Ready_Upload_Batches/Batch_Gallery/3.mp4",
            BulkDeleteCleanup.warehouseBackupRel("Batches", "3.mp4"));
        assertEquals("Ready_Upload_Batches/MeraBatch/2.jpg",
            BulkDeleteCleanup.warehouseBackupRel(
                "Batches", "MeraBatch/2.jpg"));
        // Purana backup nahi urta: warehouse delete backup folder
        // ko recursive delete nahi karta, copies usi me milti hain
        String cleanup = read("app/src/main/java/com/termux/app/"
            + "BulkDeleteCleanup.java");
        assertFalse(cleanup.contains("deleteRecursive(backup)"));
        assertTrue(cleanup.contains("uniqueFile(new File(backup, rel))"));
        assertTrue(cleanup.contains("\".mockup_backup_\" + n"));
    }

    @Test public void ghostSirfMockupsParReadyEntryMehfooz() {
        String root = "/storage/emulated/0/TermuxMod/Project 28";
        Set<String> keys = new HashSet<>(Arrays.asList(
            root + "/Batches/1.jpg|1:2",
            root + "/Batches/2.jpg|1:2",
            root + "/Pairs/3.mp4|1:2",
            root + "/Pairs/4.mp4|1:2",
            "/storage/emulated/0/DCIM/x.jpg|1:2"));
        List<String> mockups = BulkDeleteCleanup.ghostPathsForKind(
            keys, root, new HashSet<>(),
            BulkDeleteCleanup.KIND_MOCKUPS);
        assertEquals(2, mockups.size());
        assertTrue(mockups.contains(root + "/Batches/1.jpg"));
        assertTrue(mockups.contains(root + "/Pairs/3.mp4"));
        List<String> tayaar = BulkDeleteCleanup.ghostPathsForKind(
            keys, root, new HashSet<>(),
            BulkDeleteCleanup.KIND_TAYAAR);
        assertEquals(4, tayaar.size());
    }

    @Test public void leftoverRootsInputDcimNahi() {
        List<String> roots = BulkDeleteCleanup.leftoverRootNames(28);
        assertTrue(roots.contains("Batches"));
        assertTrue(roots.contains("Ready_Upload_Batches"));
        assertTrue(roots.contains("Pairs"));
        assertTrue(roots.contains("Mockups"));
        assertTrue(roots.contains("Ready Wallpapers"));
        assertTrue(roots.contains("28_Mockups"));
        assertTrue(roots.contains("28_Ready_Wallpapers"));
        for (String r : roots) {
            assertFalse(r.contains("DCIM"));
            assertFalse(r.equals("shared"));
            assertFalse(r.endsWith("_wallpapers")
                && !r.contains("Ready"));
        }
    }

    @Test public void ekRastaBackupRestoreJagah() {
        // Mirror copies asal engine folders me wapas (Restore)
        assertEquals("28_Mockups/1.jpg",
            BulkDeleteCleanup.oldCopyBackupRel(28, "Mockups", "1.jpg"));
        assertEquals("28_Ready_Wallpapers/6.mp4",
            BulkDeleteCleanup.oldCopyBackupRel(
                28, "Ready Wallpapers", "6.mp4"));
        // Pairs parity se, live video bhi
        assertEquals("28_Mockups/3.mp4",
            BulkDeleteCleanup.oldCopyBackupRel(28, "Pairs", "3.mp4"));
        assertEquals("28_Ready_Wallpapers/4.mp4",
            BulkDeleteCleanup.oldCopyBackupRel(28, "Pairs", "4.mp4"));
        // Folder-system copies waisi hi, batch warehouse me
        assertEquals("28_Mockups/1.jpg",
            BulkDeleteCleanup.oldCopyBackupRel(28, "28_Mockups", "1.jpg"));
        assertEquals("Ready_Upload_Batches/Batch_Gallery/1.jpg",
            BulkDeleteCleanup.oldCopyBackupRel(28, "Batches", "1.jpg"));
        // Input/DCIM ka koi backup rasta hi nahi
        assertEquals(null,
            BulkDeleteCleanup.oldCopyBackupRel(28, "shared", "1.jpg"));
        assertEquals(null,
            BulkDeleteCleanup.oldCopyBackupRel(28, "DCIM", "1.jpg"));
    }

    @Test public void pruneScanKamyabiSeBandha() throws Exception {
        String cleanup = read("app/src/main/java/com/termux/app/"
            + "BulkDeleteCleanup.java");
        // Fire-forget scan nahi: callback + latch, sirf kamyab
        // paths prune hote hain
        assertTrue(cleanup.contains("CountDownLatch"));
        assertTrue(cleanup.contains("(scannedPath, uri) ->"));
        assertTrue(cleanup.contains(
            "BulkMediaRegister.pruneRegistered("));
        assertTrue(cleanup.contains("ctx, n, scanGone(ctx, gone))"));
        assertFalse(cleanup.contains(
            "chunk.toArray(new String[0]), null, null)"));
        assertFalse(cleanup.contains(
            "pruneRegistered(ctx, n, gone)"));
        // Ghost-purge query/delete bilkul nahi
        assertFalse(cleanup.contains("MediaStore"));
        assertFalse(cleanup.contains("getContentResolver"));
        // Ek saaf rasta: tamam khaali designs ek row se
        assertTrue(cleanup.contains(
            "public static int oldCopiesCleanup"));
        String act = read("app/src/main/java/com/termux/app/"
            + "BulkProjectsActivity.java");
        assertTrue(act.contains("oldCopiesRow()"));
        assertTrue(act.contains("showOldCopiesPopup()"));
        assertTrue(act.contains(
            "BulkDeleteCleanup.oldCopiesCleanup("));
    }

    @Test public void wiringPuranaTareekaHi() throws Exception {
        String cleanup = read("app/src/main/java/com/termux/app/"
            + "BulkDeleteCleanup.java");
        // Mirror copies bhi roots me, gallery scan-gone purana hi
        assertTrue(cleanup.contains("BulkMirror.MOCKUPS_SUB"));
        assertTrue(cleanup.contains("BulkMirror.READY_SUB"));
        assertTrue(cleanup.contains("folderMockupsSub(n)"));
        assertTrue(cleanup.contains("folderReadySub(n)"));
        assertTrue(cleanup.contains("MediaScannerConnection.scanFile"));
        assertFalse(cleanup.contains("MediaStore"));
        assertTrue(cleanup.contains("public static int leftoverCount"));
        String act = read("app/src/main/java/com/termux/app/"
            + "BulkProjectsActivity.java");
        assertTrue(act.contains("BulkDeleteCleanup.leftoverCount"));
        assertTrue(act.contains("OLD_COPIES_FMT"));
        assertTrue(act.contains(
            "numbers, totals, leftovers, sShowAllEmpty"));
        // Copies har hal me count/show: khaali gate nahi
        assertFalse(act.contains(
            "totals[i] == 0\n                ? BulkDeleteCleanup.leftoverCount"));
        assertTrue(act.contains("mEmptyLeftoverCounts"));
        // Delete options wahi purane, sirf label wazeh
        assertEquals("Sirf Mockups (Ready Safe)",
            BulkDeleteMenu.optionsFor("w28.py").get(1).label);
        assertEquals("Tayaar Maal + Batch (Gallery Saaf)",
            BulkDeleteMenu.optionsFor("w28.py").get(0).label);
        assertEquals("Warehouse / Batch (Gallery Saaf)",
            BulkDeleteMenu.optionsFor("w28.py").get(3).label);
    }

    // ---- v178 dost batch gallery heal (manual Gallery Scan) ----

    @Test public void batchCollectHarMediaPairsNumericHi() {
        // Batches (Ek/Alag): ghair-number + webp bhi register
        assertTrue(BulkMediaRegister.collectableInRoot(true, "1.jpg"));
        assertTrue(BulkMediaRegister.collectableInRoot(true, "batch_final.jpg"));
        assertTrue(BulkMediaRegister.collectableInRoot(true, "7.webp"));
        assertTrue(BulkMediaRegister.collectableInRoot(true, "clip.mp4"));
        assertFalse(BulkMediaRegister.collectableInRoot(true, ".hidden.jpg"));
        assertFalse(BulkMediaRegister.collectableInRoot(true, "notes.txt"));
        // Pairs/Mockups/Ready: purana numeric gate bilkul waisa
        assertTrue(BulkMediaRegister.collectableInRoot(false, "1.jpg"));
        assertFalse(BulkMediaRegister.collectableInRoot(false, "mockup.png"));
        assertFalse(BulkMediaRegister.collectableInRoot(false, "7.webp"));
    }

    @Test public void manualPlanSignatureRokRowVerifySeTooti() {
        List<String> ordered = Arrays.asList(
            "/Batches/1.jpg", "/Batches/2.jpg", "/Batches/3.jpg");
        Map<String, String> sigs = new LinkedHashMap<>();
        for (String path : ordered) sigs.put(path, "10:100");
        Set<String> registered = new HashSet<>(Arrays.asList(
            BulkMediaRegister.entryKey("/Batches/1.jpg", "10:100"),
            BulkMediaRegister.entryKey("/Batches/2.jpg", "10:100")));
        // 1: row hai -> still. 2: signature hai lekin row gayab
        // (dost wala case) -> dobara scan. 3: row hai, signature
        // nahi (runner scan) -> signature apnao, rescan nahi.
        Set<String> rows = new HashSet<>(Arrays.asList(
            "/Batches/1.jpg", "/Batches/3.jpg"));
        BulkMediaRegister.Plan plan = BulkMediaRegister.planManual(
            ordered, sigs, registered, rows);
        assertEquals(Arrays.asList("/Batches/2.jpg"), plan.toRegister);
        assertEquals(2, plan.stillRegistered.size());
        // Query fail (rows null): purana signature plan hi
        BulkMediaRegister.Plan fallback = BulkMediaRegister.planManual(
            ordered, sigs, registered, null);
        assertEquals(Arrays.asList("/Batches/3.jpg"),
            fallback.toRegister);
    }

    @Test public void nomediaHealBackupHiddenKabhiNahi() {
        List<String> paths = BulkMediaRegister.nomediaHealPaths(
            Arrays.asList(
                "/storage/emulated/0/TermuxMod",
                "/storage/emulated/0/TermuxMod/Project 5",
                "/storage/emulated/0/TermuxMod/Project 5/Batches",
                "/storage/emulated/0/TermuxMod/Project 5/Batches/Batch 1",
                "/storage/emulated/0/.mockup_backup_5",
                "/storage/emulated/0/TermuxMod/Project 5/.last_delete_backup"));
        assertEquals(4, paths.size());
        assertTrue(paths.contains(
            "/storage/emulated/0/TermuxMod/Project 5/Batches/.nomedia"));
        for (String path : paths) {
            assertFalse(path.contains("backup"));
        }
    }

    @Test public void outputRootsAadhaFolderSystemBhi() {
        assertEquals(Arrays.asList("MOCKUPS", "READY"),
            BulkMediaRegister.outputRoots(true, true));
        assertEquals(Arrays.asList("MOCKUPS"),
            BulkMediaRegister.outputRoots(true, false));
        assertEquals(Arrays.asList("READY"),
            BulkMediaRegister.outputRoots(false, true));
        assertEquals(Arrays.asList("PAIRS"),
            BulkMediaRegister.outputRoots(false, false));
    }

    @Test public void manualHealWiringAutoPuranaHi() throws Exception {
        String reg = read("app/src/main/java/com/termux/app/"
            + "BulkMediaRegister.java");
        // Manual = row verify + .nomedia heal; auto batch = purana
        assertTrue(reg.contains(
            "registerDirs(ctx, n, dirs, KEY_PREFIX, true)"));
        assertTrue(reg.contains(
            "registerDirs(ctx, n, dirs, KEY_PREFIX, healed > 0)"));
        assertTrue(reg.contains("planManual(ordered, sigs, registered,"));
        assertTrue(reg.contains("nomediaHealPaths(healDirs)"));
        // All Images query frozen: gallery activity hath nahi lagi
        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        assertTrue(gal.contains(
            "MediaStore.Images.Media.EXTERNAL_CONTENT_URI"));
    }

    @Test public void ghostScopeSirfTermuxMod() {
        assertTrue(BulkMediaRegister.ghostInScope(
            "/storage/emulated/0/TermuxMod/Project 28/Batches/1.jpg"));
        assertTrue(BulkMediaRegister.ghostInScope(
            "/storage/emulated/0/TermuxMod/Project 21/Pairs/3.mp4"));
        // DCIM / Camera / backup kabhi nahi
        assertFalse(BulkMediaRegister.ghostInScope(
            "/storage/emulated/0/DCIM/Camera/IMG_1.jpg"));
        assertFalse(BulkMediaRegister.ghostInScope(
            "/storage/emulated/0/.mockup_backup_28/1.jpg"));
        assertFalse(BulkMediaRegister.ghostInScope(null));
        assertFalse(BulkMediaRegister.ghostInScope(
            "/storage/emulated/0/TermuxMod/Project 28/.hidden.jpg"));
    }

    @Test public void ghostPurgeWiringKhudChaltaHai() throws Exception {
        String reg = read("app/src/main/java/com/termux/app/"
            + "BulkMediaRegister.java");
        assertTrue(reg.contains("purgeGhostEntries"));
        assertTrue(reg.contains("!new File(data).exists()"));
        String dash = read("app/src/main/java/com/termux/app/"
            + "BulkDashboardActivity.java");
        assertTrue(dash.contains(
            "BulkMediaRegister.purgeGhostEntries(this)"));
    }

    @Test public void batchScanHarHalHealWiring() throws Exception {
        String reg = read("app/src/main/java/com/termux/app/"
            + "BulkMediaRegister.java");
        // Automatic batch pass bhi .nomedia heal + heal par
        // row-verify; warna purana signature plan
        assertTrue(reg.contains("int healed = healNomedia(dirs);"));
        assertTrue(reg.contains(
            "registerDirs(ctx, n, dirs, KEY_PREFIX, healed > 0)"));
    }

    @Test public void thumbnailBlankBoxFixWiring() throws Exception {
        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // Waiting targets: dedupe par blank box nahi
        assertTrue(gal.contains("mThumbWaiting"));
        // Stale skip: scroll par visible pehle
        assertTrue(gal.contains("Stale skip"));
        // Mehdood pool, crash guard barqarar
        assertTrue(gal.contains("newFixedThreadPool(6)"));
        // Gallery khulte hi ghost saaf, count sahi
        assertTrue(gal.contains(
            "BulkMediaRegister.purgeGhostEntries(this, true);"));
    }
}
