package com.termux.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v180 — video select/swipe speed, lag-stuck aur back-folder.
 * Design waisa hi, sirf peeche wala kaam tez.
 */
public class BulkV180Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    @Test public void swipeTargetKinareAurTap() {
        // Left = agli, right = pichli, kinare wrap nahi
        assertEquals(3, BulkMediaPreview.swipeTarget(2, 5, -60, 5, 40));
        assertEquals(1, BulkMediaPreview.swipeTarget(2, 5, 60, 5, 40));
        assertEquals(0, BulkMediaPreview.swipeTarget(0, 5, 60, 5, 40));
        assertEquals(4, BulkMediaPreview.swipeTarget(4, 5, -60, 5, 40));
        // Chhoti / zyada vertical harkat tap hi hai
        assertEquals(2, BulkMediaPreview.swipeTarget(2, 5, -20, 0, 40));
        assertEquals(2, BulkMediaPreview.swipeTarget(2, 5, -60, 60, 40));
        // Halka tirchha swipe bhi aage jaye, rukay nahi
        assertEquals(3, BulkMediaPreview.swipeTarget(2, 20, -60, 40, 40));
        // Bar bar swipe: 3-4 ke baad rukna nahi, tartib chalti rahe
        int pos = 0;
        for (int i = 0; i < 12; i++) {
            pos = BulkMediaPreview.swipeTarget(pos, 20, -80, 10, 40);
        }
        assertEquals(12, pos);
    }

    @Test public void videoEkPassAurForanFolders() throws Exception {
        String g = read("app/src/main/java/com/termux/app/BulkGalleryActivity.java");
        // Video folders pehle dikhte hain, scan peeche
        int show = g.indexOf("video folders foran dikhao");
        int thread = g.indexOf("new Thread(() -> {", show);
        assertTrue(show > 0 && thread > show);
        // Bucket wala ek pass: meta usi query se; purana
        // rasta sirf fallback hai (audit: query fail ho to
        // gallery khaali na ho)
        assertTrue(g.contains("loadVideoBucketsLegacy()"));
        assertTrue(g.contains("missingIds(null, true)"));
        assertTrue(g.contains("loadBucketMeta(map, missing, true)"));
        assertTrue(g.contains("loadVideoIdsLegacy(bucketIds)"));
        // Grid khulne par force purge nahi, throttle wala
        assertFalse(g.contains("purgeGhostEntries(this, false)"));
        assertFalse(g.contains("purgeGhostEntries(this, true);\n            // v179"));
        // Grid header back folder list par, finish nahi
        assertTrue(g.contains("gearButton(), v -> onBackPressed())"));
    }

    @Test public void swipeLiveDragAurPosterTez() throws Exception {
        String p = read("app/src/main/java/com/termux/app/BulkMediaPreview.java");
        assertTrue(p.contains("MotionEvent.ACTION_MOVE"));
        assertTrue(p.contains("MotionEvent.ACTION_CANCEL"));
        assertTrue(p.contains("BulkTheme.dp(a, 40)"));
        assertFalse(p.contains("BulkTheme.dp(a, 56)"));
        assertTrue(p.contains("loadThumbnail("));
        // Page hilne par fasla ghalat na ho: raw number
        assertTrue(p.contains("e.getRawX()"));
        assertFalse(p.contains("down[0] = e.getX()"));
        // Tez swipe par player jama na hon: build waqfa +
        // purana poster kaam cancel
        assertTrue(p.contains("requestBuild"));
        assertTrue(p.contains("posterSignal[0].cancel()"));
    }

    @Test public void deleteRecycleBinConfirmKeSath() throws Exception {
        String g = read("app/src/main/java/com/termux/app/BulkGalleryActivity.java");
        // Gallery mode: Delete ab neeche wali bar me hai,
        // upar wala pill nahi; selected number neeche right
        assertFalse(g.contains("mDeletePill"));
        assertTrue(g.contains("mSelectBar = buildSelectBar()"));
        assertTrue(g.indexOf("chips.addView(gridPill)")
            < g.indexOf("chips.addView(mCountLabel)"));
        assertTrue(g.contains("mCountLabel.setTag(\"alignRight\")"));
        assertTrue(g.contains("case \"delete\": confirmDeleteSelected();"));
        // App confirm pehle, phir system trash confirm;
        // hamesha wala delete rasta bilkul nahi
        assertTrue(g.contains("DELETE_RECYCLE_MSG_FMT"));
        assertTrue(g.contains("MediaStore.createTrashRequest("));
        assertTrue(g.contains("Build.VERSION.SDK_INT < 30"));
        assertFalse(g.contains("createDeleteRequest"));
        // Image + video dono wohi rasta
        assertTrue(g.contains("MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id"));
        assertTrue(g.contains("applyTrashedIds(mTrashPendingIds, mTrashPendingVideo,"));
        assertTrue(g.contains("uriForVideoFlag(id, !video)"));
        // Cancel par kuch nahi badalta: apply sirf RESULT_OK par
        assertTrue(g.contains("resultCode == RESULT_OK && mTrashPendingIds != null"));
        // Confirm center popup, peeche blur, neeche nahi
        String theme = read("app/src/main/java/com/termux/app/BulkTheme.java");
        assertTrue(g.contains("showConfirmCenterBlur"));
        assertTrue(theme.contains("w.setGravity(Gravity.CENTER)"));
        assertTrue(theme.contains("FLAG_BLUR_BEHIND"));
        assertTrue(theme.contains("setBlurBehindRadius"));
    }

    @Test public void wallpaperLivePillChhotaScreenParSettingDoubleNahi() throws Exception {
        String dash = read("app/src/main/java/com/termux/app/BulkDashboardActivity.java");
        String stage = read("app/src/main/java/com/termux/app/BulkStageActivity.java");
        String rh = read("app/src/main/java/com/termux/app/BulkRunHelper.java");
        // Pill screen par hai: Add/Stage + Home Run dono
        assertTrue(stage.contains("livePillRow"));
        assertTrue(dash.contains("livePillRow"));
        assertTrue(stage.contains("BulkProjects.isVideoProject(mSelectedNumber)"));
        assertTrue(dash.contains("livePillVisibleForShown"));
        // Chhota professional segmented: ek dabba, 12sp, kam padding
        int pill = rh.indexOf("public static LinearLayout livePillRow");
        String pillBody = rh.substring(pill,
            rh.indexOf("private static void refreshSettingsSize", pill));
        assertTrue(pillBody.contains("row.setBackground(BulkTheme.pillBg(a))"));
        assertTrue(pillBody.contains("pill.setTextSize(12f)"));
        assertTrue(pillBody.contains("BulkTheme.dp(a, 14), BulkTheme.dp(a, 5)"));
        // Settings me double nahi: LIVE andar sirf Mockup + Sound
        int live = rh.indexOf("public static void refreshLiveSection");
        String body = rh.substring(live,
            rh.indexOf("public static LinearLayout livePillRow", live));
        assertFalse(body.contains("BulkStrings.WALLPAPER_PILL"));
        assertFalse(body.contains("BulkStrings.LIVE_WALLPAPER_PILL"));
        assertFalse(body.contains("BulkStrings.BOTH_OPTION"));
        assertTrue(body.contains("BulkStrings.MOCKUP_MODE"));
        assertTrue(body.contains("BulkStrings.SOUND"));
        // Eye Drop Box header me upar, toolbar/neeche nahi
        assertTrue(stage.contains("dropHeader.addView(eye, dropHeader.getChildCount() - 1)"));
        int tb = stage.indexOf("private LinearLayout buildToolbarNormal()");
        String tbBody = stage.substring(tb,
            stage.indexOf("private LinearLayout buildToolbarSelect()", tb));
        assertFalse(tbBody.contains("ic_bulk_eye"));
        // Baqi options sab upar: toolbar preview row se pehle
        assertTrue(stage.indexOf("panel.addView(mToolbarNormal)")
            < stage.indexOf("panel.addView(mDropPreviewRow)"));
        assertTrue(stage.indexOf("panel.addView(mToolbarSelect)")
            < stage.indexOf("panel.addView(mDropPreviewRow)"));
        // Pill System Picker ke bilkul neeche, box thoda upar
        assertTrue(stage.contains("prp.topMargin = BulkTheme.dp(this, 2)"));
        assertTrue(stage.contains("body.addView(mStep1View, panelLp(8))"));
    }

    @Test public void imageSwipeVideoJaisaTezAtkeNahi() throws Exception {
        String p = read("app/src/main/java/com/termux/app/BulkMediaPreview.java");
        // Waqfa sirf video; image page foran
        assertTrue(p.contains("boolean targetVideo"));
        assertTrue(p.contains("if (!targetVideo)"));
        // Cached thumbnail pehle + agli/pichli prefetch
        assertTrue(p.contains("prefetchImageThumbs"));
        assertTrue(p.contains("loadImageThumb"));
        assertTrue(p.contains("cache.get(uri.toString())"));
        assertTrue(p.contains("newFixedThreadPool(2)"));
        // Purana decode generation dekh kar rukta hai
        assertTrue(p.contains("if (gen != generation[0]) return;"));
        // Bar bar image swipe bhi tartib se chale
        int pos = 0;
        for (int i = 0; i < 12; i++) {
            pos = BulkMediaPreview.swipeTarget(pos, 20, -80, 10, 40);
        }
        assertEquals(12, pos);
        for (int i = 0; i < 12; i++) {
            pos = BulkMediaPreview.swipeTarget(pos, 20, 80, 10, 40);
        }
        assertEquals(0, pos);
    }

    // ------------------------------------------------ delete sab designs

    private static File mkdir(File parent, String name) throws Exception {
        File d = new File(parent, name);
        assertTrue(d.mkdirs() || d.isDirectory());
        return d;
    }

    private static void touch(File dir, String name) throws Exception {
        Files.write(new File(dir, name).toPath(), new byte[]{1, 2, 3});
    }

    @Test public void countSirfApnaFolderTikTokNahi() throws Exception {
        // Folder-system: 12/12 apne roots se; sath para
        // TikTok folder count me bilkul nahi ata
        File shared = Files.createTempDirectory("v180count").toFile();
        File m = mkdir(shared, "1_Mockups");
        File r = mkdir(shared, "1_Ready_Wallpapers");
        for (int i = 1; i <= 23; i += 2) touch(m, i + ".jpg");
        for (int i = 2; i <= 24; i += 2) touch(r, i + ".jpg");
        File tiktok = mkdir(shared, "TikTok");
        for (int i = 1; i <= 10; i++) touch(tiktok, i + ".jpg");
        assertArrayEquals(new int[]{12, 12},
            BulkProjects.outputCounts(shared, 1));

        // Aadha folder-system: sirf mockup root hai, ready
        // Pairs parity se — mojooda copies count me ayen
        File half = Files.createTempDirectory("v180half").toFile();
        File hm = mkdir(half, "7_Mockups");
        touch(hm, "1.jpg"); touch(hm, "3.mp4");
        File pairs = mkdir(half, "Pairs");
        touch(pairs, "2.jpg"); touch(pairs, "4.mp4");
        touch(pairs, "5.jpg");
        assertArrayEquals(new int[]{2, 2},
            BulkProjects.outputCounts(half, 7));

        // Pairs live/video: numeric mp4 bhi count (delete
        // bhi use hi saaf karta hai)
        File live = Files.createTempDirectory("v180live").toFile();
        File lp = mkdir(live, "Pairs");
        touch(lp, "1.mp4"); touch(lp, "2.mp4");
        touch(lp, "3.jpg"); touch(lp, "4.jpg");
        assertArrayEquals(new int[]{2, 2},
            BulkProjects.outputCounts(live, 28));
    }

    /** Ek design ki tamam copies: root -> files (sab type). */
    private static Map<String, List<String>> designLife(int n) {
        Map<String, List<String>> roots = new LinkedHashMap<>();
        roots.put(n + "_Mockups", new ArrayList<>(Arrays.asList(
            "1.jpg", "3.mp4")));                 // engine + folder
        roots.put(n + "_Ready_Wallpapers",
            new ArrayList<>(Arrays.asList("2.jpg", "4.mp4")));
        roots.put("Pairs", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "3.mp4", "4.mp4")));
        roots.put("Mockups", new ArrayList<>(Arrays.asList("1.jpg")));
        roots.put("Ready Wallpapers",
            new ArrayList<>(Arrays.asList("2.jpg")));
        roots.put("Batches", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "3.mp4", "4.mp4")));
        roots.put("Ready_Upload_Batches",
            new ArrayList<>(Arrays.asList("1.jpg", "2.jpg")));
        roots.put(n + "_wallpapers",
            new ArrayList<>(Arrays.asList("input1.jpg")));
        roots.put("shared", new ArrayList<>(Arrays.asList(
            "input2.jpg", "Preview - Project " + n + ".mp4")));
        // Dusre folder — kabhi root nahi, kabhi delete nahi
        roots.put("TikTok", new ArrayList<>(Arrays.asList(
            "1.jpg", "2.jpg", "video.mp4")));
        roots.put("DCIM", new ArrayList<>(Arrays.asList("IMG_1.jpg")));
        return roots;
    }

    private static Map<String, List<String>> simulateDelete(
            int n, int kind) {
        Map<String, List<String>> roots = designLife(n);
        for (String root : BulkDeleteCleanup.deleteRootNames(n, kind)) {
            List<String> files = roots.get(root);
            if (files == null) continue;
            files.removeIf(name -> BulkDeleteCleanup
                .shouldDeleteInRoot(root, name, kind)
                && !(kind == BulkDeleteCleanup.KIND_INPUT
                    && name.equals("Preview - Project " + n + ".mp4")));
        }
        return roots;
    }

    @Test public void harDeleteOptionSabTypeTikTokSafe() {
        for (int n : new int[]{1, 7, 28, 32}) {
            // Tayaar Maal: sab output copies saaf, input/
            // TikTok/DCIM mehfooz
            Map<String, List<String>> t = simulateDelete(n,
                BulkDeleteCleanup.KIND_TAYAAR);
            for (String root : BulkDeleteCleanup.deleteRootNames(
                    n, BulkDeleteCleanup.KIND_TAYAAR)) {
                assertTrue(n + " " + root + " khaali: " + t.get(root),
                    t.get(root).isEmpty());
            }
            assertEquals(1, t.get(n + "_wallpapers").size());
            assertEquals(3, t.get("TikTok").size());
            assertEquals(1, t.get("DCIM").size());

            // Sirf Mockups: ready har root me mehfooz
            Map<String, List<String>> mo = simulateDelete(n,
                BulkDeleteCleanup.KIND_MOCKUPS);
            assertTrue(mo.get(n + "_Mockups").isEmpty());
            assertTrue(mo.get("Mockups").isEmpty());
            assertEquals(Arrays.asList("2.jpg", "4.mp4"),
                mo.get(n + "_Ready_Wallpapers"));
            assertEquals(Arrays.asList("2.jpg", "4.mp4"),
                mo.get("Pairs"));
            assertEquals(Arrays.asList("2.jpg"),
                mo.get("Ready Wallpapers"));
            assertEquals(3, mo.get("TikTok").size());

            // Input: sirf input, preview + outputs mehfooz
            Map<String, List<String>> in = simulateDelete(n,
                BulkDeleteCleanup.KIND_INPUT);
            assertTrue(in.get(n + "_wallpapers").isEmpty());
            assertEquals(Arrays.asList("Preview - Project " + n + ".mp4"),
                in.get("shared"));
            assertEquals(4, in.get("Pairs").size());
            assertEquals(3, in.get("TikTok").size());

            // Warehouse: sirf batch, tayaar maal mehfooz
            Map<String, List<String>> w = simulateDelete(n,
                BulkDeleteCleanup.KIND_WAREHOUSE);
            assertTrue(w.get("Batches").isEmpty());
            assertTrue(w.get("Ready_Upload_Batches").isEmpty());
            assertEquals(4, w.get("Pairs").size());
            assertEquals(3, w.get("TikTok").size());

            // Koi root TikTok/DCIM nahi, har kind par
            for (int kind : new int[]{BulkDeleteCleanup.KIND_TAYAAR,
                    BulkDeleteCleanup.KIND_MOCKUPS,
                    BulkDeleteCleanup.KIND_INPUT,
                    BulkDeleteCleanup.KIND_WAREHOUSE}) {
                for (String root : BulkDeleteCleanup
                        .deleteRootNames(n, kind)) {
                    assertFalse(root.contains("TikTok"));
                    assertFalse(root.contains("DCIM"));
                }
            }
        }
    }

    @Test public void backupRestoreRastaSabType() {
        // Har copy backup me engine wali jagah par
        assertEquals("1_Mockups/1.jpg",
            BulkDeleteCleanup.backupRelFor(1, "Pairs", "1.jpg"));
        assertEquals("1_Ready_Wallpapers/4.mp4",
            BulkDeleteCleanup.backupRelFor(1, "Pairs", "4.mp4"));
        assertEquals("1_Mockups/3.mp4",
            BulkDeleteCleanup.backupRelFor(1, "Mockups", "3.mp4"));
        assertEquals("1_Mockups/1.jpg",
            BulkDeleteCleanup.backupRelFor(1, "1_Mockups", "1.jpg"));
        assertEquals("Ready_Upload_Batches/Batch_Gallery/2.jpg",
            BulkDeleteCleanup.backupRelFor(1, "Batches", "2.jpg"));
        assertEquals("1_wallpapers/input1.jpg",
            BulkDeleteCleanup.backupRelFor(1, "shared", "input1.jpg"));
        assertEquals("1_wallpapers/input1.jpg",
            BulkDeleteCleanup.backupRelFor(
                1, "1_wallpapers", "input1.jpg"));
        // Dusre folder ka backup rasta hi nahi
        assertEquals(null,
            BulkDeleteCleanup.backupRelFor(1, "TikTok", "1.jpg"));
        assertEquals(null,
            BulkDeleteCleanup.backupRelFor(1, "DCIM", "IMG_1.jpg"));
        // Restore shared copies: folder root ho to wohi,
        // warna Pairs; legacy ho to woh bhi
        assertEquals(Arrays.asList("1_Mockups", "Mockups"),
            BulkDeleteCleanup.restoreSharedRootNames(
                1, true, true, true));
        assertEquals(Arrays.asList("Pairs"),
            BulkDeleteCleanup.restoreSharedRootNames(
                1, false, false, false));
        assertEquals(Arrays.asList("Pairs", "Ready Wallpapers"),
            BulkDeleteCleanup.restoreSharedRootNames(
                1, false, false, true));
    }

    @Test public void deleteWiringAppKhudCountRootsHi()
            throws Exception {
        String cleanup = read("app/src/main/java/com/termux/app/"
            + "BulkDeleteCleanup.java");
        // Engine + count roots sab delete me, backup + scan-gone
        assertTrue(cleanup.contains("BulkProjects.mockupsDir(n)"));
        assertTrue(cleanup.contains("BulkProjects.readyDir(n)"));
        assertTrue(cleanup.contains("BulkProjects.wallpapersDir(n)"));
        assertTrue(cleanup.contains("public static int deleteDesign"));
        assertTrue(cleanup.contains("public static int restoreBackup"));
        assertTrue(cleanup.contains("MediaScannerConnection.scanFile"));
        // TikTok/other folder ka path code me hai hi nahi
        assertFalse(cleanup.contains("\"TikTok\""));
        assertFalse(cleanup.contains("\"DCIM\""));
        String act = read("app/src/main/java/com/termux/app/"
            + "BulkProjectsActivity.java");
        assertTrue(act.contains("BulkDeleteCleanup.deleteDesign("));
        assertTrue(act.contains("BulkDeleteCleanup.restoreBackup("));
        assertFalse(act.contains("runDeleteCommand"));
        // Count sirf apna folder: outputCounts me TikTok nahi
        String proj = read("app/src/main/java/com/termux/app/"
            + "BulkProjects.java");
        int oc = proj.indexOf("public static int[] outputCounts(File");
        String body = proj.substring(oc,
            proj.indexOf("public static int[] outputCounts(int n)", oc));
        assertFalse(body.contains("TikTok"));
        assertTrue(body.contains("BulkMirror.PAIRS_SUB"));
    }

    @Test public void auditSwipeLockCountTrash() throws Exception {
        String prev = read("app/src/main/java/com/termux/app/"
            + "BulkMediaPreview.java");
        // ACTION_DOWN par return true — image swipe chale
        int down = prev.indexOf("act == MotionEvent.ACTION_DOWN");
        String downBody = prev.substring(down,
            prev.indexOf("MotionEvent.ACTION_MOVE", down));
        assertTrue(downBody.contains("return true;"));
        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // LOCK on ho to bar ke Move/Delete band
        assertTrue(gal.contains(
            "BulkGalleryOps.actionEnabled(key, n, mLocked)"));
        assertFalse(BulkGalleryOps.actionEnabled("delete", 3, true));
        assertFalse(BulkGalleryOps.actionEnabled("move", 3, true));
        assertTrue(BulkGalleryOps.actionEnabled("share", 3, true));
        assertTrue(gal.contains("if (mLocked || mSelectedIds.isEmpty())"));
        // Selected count Sort/Grid wali line par right
        // (alignRight), jagah na ho to agli line
        assertTrue(gal.contains(
            "\"alignRight\".equals(child.getTag())"));
        // Trash ke baad folder count/cover refresh
        assertTrue(gal.contains("refreshBucketsAfterTrash(video);"));
        assertTrue(gal.contains("private void refreshBucketsAfterTrash"));
        // Video fallback purana rasta
        assertTrue(gal.contains("loadVideoBucketsLegacy()"));
        assertTrue(gal.contains("loadVideoIdsLegacy(bucketIds)"));
    }

    @Test public void galleryModeBarShareCopyMoveDeleteMore()
            throws Exception {
        String g = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // Bar ki tartib pakki: Share Copy Move Delete More
        assertArrayEquals(new String[]{"share", "copy", "move",
            "delete", "more"}, BulkGalleryOps.BAR_ACTIONS);
        assertFalse(BulkGalleryOps.barVisible(0));
        assertTrue(BulkGalleryOps.barVisible(1));
        assertTrue(g.contains("mGalleryMode && BulkGalleryOps.barVisible(n)"));
        // Gallery Mode switch folder screen par NAHI — select
        // grid me Clear ke baad (Delete pill wali jagah), sirf
        // icon + switch, faltu text nahi; choice save, OFF par
        // bar nahi ati
        assertFalse(g.contains("galleryModeRow()"));
        assertTrue(g.contains("galleryModeChip()"));
        int clear = g.indexOf("chips.addView(clearPill);");
        int chip = g.indexOf("chips.addView(galleryChip);");
        int sort = g.indexOf("LinearLayout sortPill");
        assertTrue(clear > 0 && chip > clear && sort > chip);
        // Add ke neeche khaali jagah nahi: toolbar height
        // content jitni, pakki 186dp nahi
        assertFalse(g.contains("BulkTheme.dp(this, 186)"));
        assertTrue(g.contains("root.addView(buildToolbarBlock(),"
            + " new LinearLayout.LayoutParams("));
        assertTrue(g.contains("KEY_GALLERY_MODE"));
        assertTrue(g.contains("BulkStrings.GALLERY_MODE"));
        assertTrue(g.contains("Gravity.BOTTOM"));
        // Paanch action, sab asal kaam par
        assertTrue(g.contains("case \"share\": shareSelected();"));
        assertTrue(g.contains("case \"copy\": showFolderPicker(false);"));
        assertTrue(g.contains("case \"move\": showFolderPicker(true);"));
        assertTrue(g.contains("case \"more\": showMoreMenu();"));
        // Share image/video mime alag, grant ke sath
        assertEquals("image/*", BulkGalleryOps.shareMime(false));
        assertEquals("video/*", BulkGalleryOps.shareMime(true));
        assertTrue(g.contains("Intent.ACTION_SEND_MULTIPLE"));
        assertTrue(g.contains("FLAG_GRANT_READ_URI_PERMISSION"));
        // Folder chunna + New Folder sab se upar
        assertTrue(g.contains("BulkStrings.NEW_FOLDER"));
        assertTrue(g.contains("newBox.setVisibility(open ? View.VISIBLE : View.GONE)"));
        assertTrue(g.contains("loadFolderDests(video)"));
        assertTrue(g.contains("RELATIVE_PATH"));
        // Folder row folder-list jaisi: cover tasveer, naam,
        // neeche count, right heart (favorite toggle, folder
        // choose nahi hota); favorite folder pehle
        assertTrue(g.contains("if (dest.coverId >= 0) loadThumb(dest.coverId, cover);"));
        assertTrue(g.contains("video ? BulkStrings.VIDEOS_COUNT"));
        assertTrue(g.contains("BulkFolderOrder.toggleFavorite(this, video, dest.name)"));
        assertTrue(g.contains("BulkFolderOrder.isFavorite(this, video, b.name)"));
        // Copy naya MediaStore item, Move RELATIVE_PATH badalta
        // hai; ijazat chahiye ho to system write request
        assertTrue(g.contains("IS_PENDING"));
        assertTrue(g.contains("MediaStore.createWriteRequest("));
        assertTrue(g.contains("RecoverableSecurityException"));
        assertFalse(g.contains("createDeleteRequest"));
        // Video bhi image jaisa: selected number + bar + border
        assertTrue(g.contains("SELECTED_COUNT, n"));
        assertTrue(g.contains("border.setVisibility(sel ? View.VISIBLE"));
        // Icons mojood hain
        for (String icon : new String[]{"ic_bulk_share", "ic_bulk_move",
                "ic_bulk_more"}) {
            read("app/src/main/res/drawable/" + icon + ".xml");
        }
    }

    @Test public void galleryModeFolderSimulation() {
        // New Folder naam saaf, path mode ke hisab se
        assertEquals("My Wallpapers",
            BulkGalleryOps.sanitizeFolderName("  My/Wallpapers  "));
        assertEquals("", BulkGalleryOps.sanitizeFolderName(" /// "));
        assertEquals("Pictures/My Wallpapers/",
            BulkGalleryOps.relativePathFor(false, "My Wallpapers"));
        assertEquals("Movies/Live Clips/",
            BulkGalleryOps.relativePathFor(true, "Live Clips"));
        assertEquals("", BulkGalleryOps.relativePathFor(false, "///"));
        // Folder list: ek path ek row, count jama, naam A-Z;
        // ek naam ke alag path alag rows (ghalat folder nahi)
        List<String[]> pairs = new ArrayList<>();
        // Teesra hissa media id: pehli (sab se nayi) file cover
        pairs.add(new String[]{"Camera", "DCIM/Camera/", "91"});
        pairs.add(new String[]{"Camera", "DCIM/Camera", "90"});
        pairs.add(new String[]{"Camera", "Pictures/Camera/", "77"});
        pairs.add(new String[]{"Anime", "Pictures/Anime/"});
        pairs.add(new String[]{"", ""});
        List<BulkGalleryOps.FolderDest> dests =
            BulkGalleryOps.folderDests(pairs);
        assertEquals(3, dests.size());
        assertEquals("Anime", dests.get(0).name);
        assertEquals("DCIM/Camera/", dests.get(1).relativePath);
        assertEquals(2, dests.get(1).count);
        assertEquals(91, dests.get(1).coverId);
        assertEquals("Pictures/Camera/", dests.get(2).relativePath);
        assertEquals(77, dests.get(2).coverId);
        assertEquals(-1, dests.get(0).coverId);
        // Copy naam takraye to (1), (2)
        assertEquals("a.jpg", BulkGalleryOps.copyDisplayName("a.jpg", 0));
        assertEquals("a (1).jpg", BulkGalleryOps.copyDisplayName("a.jpg", 1));
        assertEquals("clip (2).mp4",
            BulkGalleryOps.copyDisplayName("clip.mp4", 2));
        // Details size
        assertEquals("512 B", BulkGalleryOps.formatSize(512));
        assertEquals("3.4 MB",
            BulkGalleryOps.formatSize(3_600_000L));
    }
}
