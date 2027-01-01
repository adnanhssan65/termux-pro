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
import java.util.List;

/**
 * v179 — folder sort reference walay sirf 8 option
 * (double More/Less nahi), medium sort icon, favorite
 * folder heart se sab se upar, preview swipe/select
 * video andar bhi. Grip/drag nahi. All Images/All
 * Videos sab se upar pakki, boxes fix barqarar.
 */
public class BulkV179Test {
    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    /** Naam+count joray mode se sajao (pure compare ki kasauti). */
    private static List<String> sorted(int mode, String[][] folders) {
        List<String[]> list = new ArrayList<>(Arrays.asList(folders));
        list.sort((a, b) -> BulkFolderOrder.compare(mode,
            a[0], Integer.parseInt(a[1]), b[0], Integer.parseInt(b[1])));
        List<String> out = new ArrayList<>();
        for (String[] f : list) out.add(f[0]);
        return out;
    }

    @Test public void sortSirfReferenceAath() {
        String[][] folders = {
            {"AdobeLightroom", "23"}, {"Camera", "616"},
            {"document", "57"}, {"Eraser", "1"}, {"IMRAN", "37"}};
        assertEquals(
            Arrays.asList("AdobeLightroom", "Camera", "document",
                "Eraser", "IMRAN"),
            sorted(BulkFolderOrder.SORT_NAME, folders));
        // Double More/Less (purane 1/2) Naam par girte hain
        assertEquals(BulkFolderOrder.SORT_NAME,
            BulkFolderOrder.clampMode(1));
        assertEquals(BulkFolderOrder.SORT_NAME,
            BulkFolderOrder.clampMode(2));
        assertEquals(BulkFolderOrder.SORT_NAME,
            BulkFolderOrder.clampMode(99));
    }

    @Test public void favoriteFolderSabSeUpar() {
        // Favorite pehle, chahe sort me baad me ata ho
        assertTrue(BulkFolderOrder.favoriteFirst(true, false, 5) < 0);
        assertTrue(BulkFolderOrder.favoriteFirst(false, true, -5) > 0);
        // Dono favorite ya dono nahi — andar sort wala faisla
        assertEquals(-3, BulkFolderOrder.favoriteFirst(true, true, -3));
        assertEquals(4, BulkFolderOrder.favoriteFirst(false, false, 4));
    }

    @Test public void previewSwipeSelect() throws Exception {
        // Left = agli, right = pichli, kinare wrap nahi
        assertEquals(3, BulkMediaPreview.swipeTarget(2, 5, -100, 5, 56));
        assertEquals(1, BulkMediaPreview.swipeTarget(2, 5, 100, 5, 56));
        assertEquals(4, BulkMediaPreview.swipeTarget(4, 5, -100, 0, 56));
        assertEquals(0, BulkMediaPreview.swipeTarget(0, 5, 100, 0, 56));
        // Chhoti / zyada vertical harkat tap hi hai;
        // halka tirchha (1.2 ratio) swipe chalega (v180)
        assertEquals(2, BulkMediaPreview.swipeTarget(2, 5, -20, 0, 56));
        assertEquals(3, BulkMediaPreview.swipeTarget(2, 5, -100, 80, 56));
        assertEquals(2, BulkMediaPreview.swipeTarget(2, 5, -100, 90, 56));

        String prev = read("app/src/main/java/com/termux/app/"
            + "BulkMediaPreview.java");
        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // Pager grid tartib par, video andar bhi, upar select
        assertTrue(gal.contains("BulkMediaPreview.showPager(this"));
        assertTrue(gal.contains("toggleId(ids.get(pos))"));
        assertTrue(prev.contains("interface Pager"));
        assertTrue(prev.contains("attachSwipeTree("));
        assertTrue(prev.contains("R.drawable.ic_bulk_check"));
        assertTrue(prev.contains("pager.toggle(current[0])"));
        // Swipe par purana video band, tap-pause galti se nahi
        assertTrue(prev.contains("videoView.stopPlayback()"));
        assertTrue(prev.contains("suppressClickUntil"));
        // Back sirf preview band, selection safe
        assertTrue(prev.contains("dialog.dismiss()"));
    }

    @Test public void selectDesignGripShuruJaisa() throws Exception {
        String stage = read("app/src/main/java/com/termux/app/"
            + "BulkStageActivity.java");
        int gripIdx = stage.indexOf("TextView grip = new TextView(this);");
        String gripSeg = stage.substring(gripIdx, gripIdx + 700);
        // Shuru jaisa: plain nishan 20sp, 34x44, box nahi
        assertTrue(gripSeg.contains("grip.setTextSize(20)"));
        assertTrue(gripSeg.contains(
            "BulkTheme.dp(this, 34), BulkTheme.dp(this, 44)"));
        assertFalse(gripSeg.contains("iconBoxBg"));
        // Working waisi hi: wohi drag touch rasta
        assertTrue(gripSeg.contains(
            "onPickerDragTouch(rowRef, v, p.number, e)"));
    }

    /** Folder: naam, count, modified, size, type. */
    private static List<String> sortedFull(int mode, Object[][] folders) {
        List<Object[]> list = new ArrayList<>(Arrays.asList(folders));
        list.sort((a, b) -> BulkFolderOrder.compare(mode,
            (String) a[0], (Integer) a[1], (Long) a[2], (Long) a[3],
            (String) a[4], (String) b[0], (Integer) b[1], (Long) b[2],
            (Long) b[3], (String) b[4]));
        List<String> out = new ArrayList<>();
        for (Object[] f : list) out.add((String) f[0]);
        return out;
    }

    @Test public void sortSabOption() {
        Object[][] folders = {
            {"Camera", 616, 300L, 900L, "image/jpeg"},
            {"AdobeLightroom", 23, 100L, 500L, "image/png"},
            {"document", 57, 200L, 100L, "image/webp"}};
        assertEquals(Arrays.asList("AdobeLightroom", "Camera", "document"),
            sortedFull(BulkFolderOrder.SORT_NAME, folders));
        assertEquals(Arrays.asList("document", "Camera", "AdobeLightroom"),
            sortedFull(BulkFolderOrder.SORT_NAME_DESC, folders));
        assertEquals(Arrays.asList("Camera", "document", "AdobeLightroom"),
            sortedFull(BulkFolderOrder.SORT_MODIFIED_NEWEST, folders));
        assertEquals(Arrays.asList("AdobeLightroom", "document", "Camera"),
            sortedFull(BulkFolderOrder.SORT_MODIFIED_OLDEST, folders));
        assertEquals(Arrays.asList("Camera", "AdobeLightroom", "document"),
            sortedFull(BulkFolderOrder.SORT_TYPE_ASC, folders));
        assertEquals(Arrays.asList("document", "AdobeLightroom", "Camera"),
            sortedFull(BulkFolderOrder.SORT_TYPE_DESC, folders));
        assertEquals(Arrays.asList("Camera", "AdobeLightroom", "document"),
            sortedFull(BulkFolderOrder.SORT_SIZE_LARGEST, folders));
        assertEquals(Arrays.asList("document", "AdobeLightroom", "Camera"),
            sortedFull(BulkFolderOrder.SORT_SIZE_SMALLEST, folders));
        // Sirf reference walay 8 mode clamp me rehte hain
        int[] modes = {0, 3, 4, 5, 6, 7, 8, 9};
        for (int m : modes) {
            assertEquals(m, BulkFolderOrder.clampMode(m));
        }
        assertEquals(BulkFolderOrder.SORT_NAME,
            BulkFolderOrder.clampMode(-1));
    }

    @Test public void deleteKhaliBoxesGridSeBahar() throws Exception {
        List<Long> ids = Arrays.asList(10L, 11L, 12L, 13L);
        // Delete wali (11, 13) bahar, baqi tartib waisi hi
        assertEquals(Arrays.asList(10L, 12L),
            BulkGalleryState.visibleIds(ids,
                new HashSet<>(Arrays.asList(11L, 13L))));
        // Koi delete nahi — sab waisay hi
        assertEquals(ids, BulkGalleryState.visibleIds(ids,
            new HashSet<>()));
        // Check fail (null) — andaze par kuch nahi chhupta
        assertEquals(ids, BulkGalleryState.visibleIds(ids, null));
        assertTrue(BulkGalleryState.visibleIds(null, null).isEmpty());

        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // Grid se pehle gayab-file wali id filter hoti hai,
        // frozen {_ID} query waisi hi hai
        assertTrue(gal.contains("BulkGalleryState.visibleIds("));
        assertTrue(gal.contains("missingIds(bucketSnapshot, false)"));
        assertTrue(gal.contains(
            "new String[]{MediaStore.Images.Media._ID}"));
        // Folder count/cover me bhi delete wali nahi ginti
        assertTrue(gal.contains("mMissingImageIds = missing;"));
        assertTrue(gal.contains("missingIds(null, true)"));
        // Jo tasveer khul na sakay us ka box bhi bahar,
        // selection/count sath theek
        assertTrue(gal.contains("mIds.remove(Long.valueOf(id))"));
        assertTrue(gal.contains("mSelectedIds.remove(id)"));
        // Loading sahi: cached thumbnail pehle, chhoti retry,
        // stale skip kisi bhi intezar walay cell par
        assertTrue(gal.contains("loadThumbnail("));
        assertTrue(gal.contains("decodeThumb(uriFor(id), 96)"));
        assertTrue(gal.contains("boolean wanted = false;"));
        // Folder sort icon barqarar
        assertTrue(gal.contains("subRow.addView(folderSortButton());"));
    }

    @Test public void wiringSirfSortIconGripNahi() throws Exception {
        String gal = read("app/src/main/java/com/termux/app/"
            + "BulkGalleryActivity.java");
        // Upar folder icon ke sath sort icon, wohi gol button style
        assertTrue(gal.contains("subRow.addView(folderSortButton());"));
        assertTrue(gal.contains("subRow.addView(systemPickerFolderButton());"));
        assertTrue(gal.indexOf("subRow.addView(folderSortButton());")
            < gal.indexOf("subRow.addView(systemPickerFolderButton());"));
        assertTrue(gal.contains("R.drawable.ic_bulk_sort"));
        assertTrue(gal.contains("v -> showFolderSortMenu()"));
        // Tap menu: sirf reference walay aath, save, wahin sort
        assertTrue(gal.contains("BulkFolderOrder.saveMode(this, mode)"));
        assertTrue(gal.contains("BulkStrings.SORT_NAME_ASC"));
        assertTrue(gal.contains("BulkStrings.SORT_NAME_DESC"));
        assertTrue(gal.contains("BulkStrings.SORT_MODIFIED_NEWEST"));
        assertTrue(gal.contains("BulkStrings.SORT_MODIFIED_OLDEST"));
        assertTrue(gal.contains("BulkStrings.SORT_TYPE_ASC"));
        assertTrue(gal.contains("BulkStrings.SORT_TYPE_DESC"));
        assertTrue(gal.contains("BulkStrings.SORT_SIZE_LARGEST"));
        assertTrue(gal.contains("BulkStrings.SORT_SIZE_SMALLEST"));
        // Double More/Less bilkul nahi
        assertFalse(gal.contains("SORT_COUNT"));
        assertFalse(read("app/src/main/java/com/termux/app/"
            + "BulkStrings.java").contains("More First"));
        // Favorite heart folder row par, favorite upar
        assertTrue(gal.contains("BulkFolderOrder.toggleFavorite("));
        assertTrue(gal.contains("BulkFolderOrder.favoriteFirst("));
        assertTrue(gal.contains("heart.setTextSize(18)"));
        assertTrue(gal.contains("android.widget.ScrollView scroll"));
        // Sort icon medium: 36dp gol, 18dp nishan
        int sortIdx = gal.indexOf("private View folderSortButton()");
        String sortSeg = gal.substring(sortIdx, sortIdx + 900);
        assertTrue(sortSeg.contains(
            "BulkTheme.dp(this, 36), BulkTheme.dp(this, 36)"));
        assertTrue(sortSeg.contains(
            "BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)"));
        // Modified/Type/Size maloomat alag query se, delete wali bahar
        assertTrue(gal.contains("applyBucketMeta(map, c.getString(2), \"Images\","));
        assertTrue(gal.contains("loadBucketMeta(map, missing, true)"));
        assertTrue(gal.contains("DATE_MODIFIED"));
        assertTrue(gal.contains("MIME_TYPE"));
        assertTrue(gal.contains("sortBuckets(buckets, false);"));
        assertTrue(gal.contains("sortBuckets(buckets, true);"));
        // Grip/drag bilkul nahi — har row waisi hi
        assertFalse(gal.contains("Folder pakad kar jagah badlo"));
        assertFalse(gal.contains("onFolderDragTouch"));
        assertFalse(gal.contains("mFolderDrag"));
        // Design waisa hi: folder row tap = grid, cover 48dp
        assertTrue(gal.contains(
            "row.setOnClickListener(v -> openGrid(bucketIds, name))"));
        assertTrue(gal.contains(
            "BulkTheme.dp(this, 48), BulkTheme.dp(this, 48)"));
        // All Images row pehle, phir buckets — sab se upar pakki
        int allIdx = gal.indexOf("body.addView(folderRow(null,");
        int bucketIdx = gal.indexOf(
            "for (Bucket b : (mVideoMode ? mVideoBuckets : mBuckets))");
        assertTrue(allIdx >= 0 && bucketIdx > allIdx);
        // versionCode 182
        assertTrue(read("app/build.gradle").contains("versionCode 182"));
    }

    @Test public void dropBoxEyeAurGridBackFix() throws Exception {
        String stage = read("app/src/main/java/com/termux/app/"
            + "BulkStageActivity.java");
        // v180: eye Drop Box header me hai, toolbar me nahi
        int header = stage.indexOf("ImageView eye = toolbarButton(");
        assertTrue(header > 0);
        String seg = stage.substring(header, header + 700);
        assertTrue(seg.contains("R.drawable.ic_bulk_eye"));
        assertTrue(seg.contains("mDropExpanded = !mDropExpanded"));
        assertTrue(stage.contains(
            "dropHeader.addView(eye, dropHeader.getChildCount() - 1)"));
        int tb = stage.indexOf("private LinearLayout buildToolbarNormal()");
        String tbSeg = stage.substring(tb,
            stage.indexOf("private LinearLayout buildToolbarSelect()", tb));
        assertFalse(tbSeg.contains("ic_bulk_eye"));
        // Toolbar compact me bhi dikhe
        assertTrue(stage.contains(
            "mToolbarNormal.setVisibility(has && !mSelectMode"));
        // Neeche wala View less duplicate nahi
        assertTrue(stage.contains("mDropCollapseRow.setVisibility(View.GONE)"));
        // Grid click back/crash fix: tiles pehle hatao, phir columns
        int rm = stage.indexOf("mStagedGrid.removeAllViews();");
        int cc = stage.indexOf("mStagedGrid.setColumnCount(mCols);", rm);
        assertTrue(rm >= 0 && cc > rm);
    }

    @Test public void homeRunSettingsEkChhotiRows() throws Exception {
        String base = "app/src/main/java/com/termux/app/";
        String rh = read(base + "BulkRunHelper.java");
        String dash = read(base + "BulkDashboardActivity.java");
        String gal = read(base + "BulkGalleryActivity.java");
        // EK setting: har cheez ek chhoti row icon + naam,
        // tap par option andar, ek waqt me ek khula
        assertTrue(rh.contains("public static void addSettingsRow("));
        assertTrue(rh.contains("body.setVisibility(View.GONE);"));
        assertTrue(rh.contains("boolean open = body.getVisibility()"));
        for (String row : new String[] {
                "R.drawable.ic_bulk_plus", "BulkStrings.ADD_MODE",
                "R.drawable.ic_bulk_check", "BulkStrings.ANSWER_MODE",
                "R.drawable.ic_bulk_monitor", "BulkStrings.SELECT_MODE",
                "R.drawable.ic_bulk_phone", "BulkStrings.SELECT_SIZE",
                "R.drawable.ic_bulk_folder", "BulkStrings.BATCH_FOLDER",
                "R.drawable.ic_bulk_video", "BulkStrings.LIVE_OPTION"}) {
            assertTrue(row, rh.contains(row));
        }
        // Home Run double khatam: List Settings sheet nahi,
        // Run Settings row nahi, LIVE dobara nahi
        assertTrue(dash.contains("BulkRunHelper.showSettings(this,"));
        assertFalse(dash.contains("showRunPickerSheet"));
        assertFalse(dash.contains("RUN_PICKER_LIST_SETTINGS"));
        assertFalse(dash.contains("refreshLiveWallpaperSection"));
        // Show in this list sirf jab 1-item design ho, row andar
        assertTrue(dash.contains("if (toggleable.isEmpty()) return;"));
        assertTrue(dash.contains("R.drawable.ic_bulk_eye"));
        // Gallery Sort/Grid/Scroll bhi chhoti rows andar
        assertTrue(gal.contains("R.drawable.ic_bulk_sort"));
        assertTrue(gal.contains("R.drawable.ic_bulk_grid"));
        assertTrue(gal.contains("BulkStrings.SCROLL_BUTTON"));
        assertFalse(gal.contains("gearSectionLabel"));
    }

    @Test public void batchScanAutomaticFullGalleryScanRow() throws Exception {
        String base = "app/src/main/java/com/termux/app/";
        String drop = read(base + "BulkDropFolders.java");
        String reg = read(base + "BulkMediaRegister.java");
        String rh = read(base + "BulkRunHelper.java");
        // Automatic full: sirf moved par nahi, Batches me pari
        // file par bhi har pass register
        assertTrue(drop.contains("moved > 0 || batchesHasMedia(n)"));
        assertTrue(drop.contains("private static boolean batchesHasMedia(int n)"));
        // Quiet gate par ruka batch khud delayed pass se uthay
        assertTrue(drop.contains("batchPendingQuiet(n)"));
        assertTrue(drop.contains("scheduleBatchRetry(ctx, knownNumbers)"));
        // Row-verify har dafa, sirf .nomedia par nahi
        assertTrue(reg.contains(
            "return registerDirs(ctx, n, dirs, KEY_PREFIX, true);"));
        assertFalse(reg.contains("KEY_PREFIX, healed > 0"));
        // Settings me Gallery Scan row dost ke liye
        assertTrue(rh.contains("R.drawable.ic_bulk_scan"));
        assertTrue(rh.contains("BulkStrings.GALLERY_SCAN"));
        assertTrue(rh.contains("BulkDropFolders.galleryScanNow("));
    }

    @Test public void crashAuditGuards() throws Exception {
        String base = "app/src/main/java/com/termux/app/";
        String gal = read(base + "BulkGalleryActivity.java");
        String prev = read(base + "BulkMediaPreview.java");
        String rh = read(base + "BulkRunHelper.java");
        // Preview: buildPage guard, decode cap, purana page skip
        assertTrue(prev.contains("v179 crash guard: page na bane"));
        assertTrue(prev.contains("Math.min(1280"));
        assertTrue(prev.contains("if (gen != generation[0]) return;"));
        // Gallery: thread guard, UI swap, pool band, bounds
        assertTrue(gal.contains("mThumbPool.shutdownNow()"));
        assertTrue(gal.contains("gridGen != mGridGeneration"));
        assertTrue(gal.contains("position < 0 || position >= mIds.size()) return cell;"));
        assertTrue(gal.contains("pos < 0 || pos >= ids.size()) return null;"));
        // Settings Gallery Scan thread guard
        assertTrue(rh.contains("scanned = BulkDropFolders.galleryScanNow("));
        assertTrue(rh.contains("a.isFinishing() || a.isDestroyed()"));
        String drop = read(base + "BulkDropFolders.java");
        assertTrue(drop.contains("sRegistering.add(n)"));
        assertTrue(drop.contains("now - k.lastModified() >= 0"));
        assertTrue(rh.contains("sScanRunning.compareAndSet"));
    }
}
