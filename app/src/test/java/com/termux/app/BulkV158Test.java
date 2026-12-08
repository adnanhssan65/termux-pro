package com.termux.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * v158 — teen kaam:
 *  1. Folder-system projects: pehchan (TermuxMod/Project N
 *     me 1_Mockups + 1_Ready_Wallpapers) + un ki counts
 *     (BulkProjects.folderCounts/outputCounts) or Ready
 *     Assets/preview ke asal folders (assetsMockupsDir/
 *     assetsReadyDir). Register pass folder-system ko
 *     skip karta hai (source wiring).
 *  2. EXIF orientation: picker thumbnails ab BulkExif se
 *     seedhe bante hain — pure transform (mapPoint) ko
 *     PIL ImageOps.exif_transpose se verify shuda grids
 *     ke khilaf parakha gaya hai (orientations 1–8).
 *  3. Gallery tartib: picker ki query ab system Gallery
 *     wali hai (DATE_MODIFIED DESC, _ID DESC) —
 *     BulkGalleryState.compareGalleryNewest/galleryOrderIds
 *     ko aisi crafted rows par parakha gaya hai jin ke
 *     added/taken/modified aapas me mukhtalif hain
 *     (future-modified runner files samet).
 *  + Picker header ka Gallery Scan icon (wiring) or
 *    versionCode/footer 158.
 */
public class BulkV158Test {

    // ------------------------------------------------ addition 4: status boxes

    @Test
    public void statusBoxWidthShowsExactlyFour() {
        // 1080px screen, 36dp margins (108px @3x), 8dp gaps (24px @3x)
        assertEquals(225, BulkProjectsActivity.statusBoxWidthPx(1080, 108, 24));
        // 4 boxes + 3 gaps + margins = screen width, bilkul
        assertEquals(1080, 4 * 225 + 3 * 24 + 108);
        assertEquals(0, BulkProjectsActivity.statusBoxWidthPx(10, 108, 24));
    }

    @Test
    public void statusBoxesRowReplacesStrip() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertTrue(src.contains("HorizontalScrollView"));
        assertTrue(src.contains("statusBox("));
        assertTrue(src.contains("\"Project \" + number"));
        assertTrue(src.contains("String.valueOf(ready)"));
        assertTrue(src.contains("openProjectFromStatus"));
        assertTrue(src.contains("statusBoxWidthPx("));
        // Ginti wahi source jo cards ki hai (folder-system samet)
        assertTrue(src.contains("BulkProjects.outputCounts(numbers[i])[1]"));
        // Sab boxes bante hain — khaali walay bhi (onlyPositive=false)
        String body = region(src, "private void refreshStatusStrip",
            "private View statusBox");
        assertTrue(body.contains("statusEntries(numbers, ready, false)"));
        // Purani strip + popup + "all empty" text gaya
        assertFalse(src.contains("showStatusPopup"));
        assertFalse(src.contains("STATUS_ALL_EMPTY"));
        // Box tap: card expand + scroll (tag wala nishan)
        assertTrue(src.contains("panel.setTag(p.number)"));
        assertTrue(src.contains("mListScroll.smoothScrollTo"));
    }

    // --------------------------------------- addition 5: per-project Terminal row

    @Test
    public void projectCardTerminalRowRemoved() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertFalse("per-project Terminal row/popup reh gaya",
            src.contains("showTerminalPopup"));
        assertFalse(src.contains("terminalActionRow"));
        assertFalse(src.contains("termRow"));
        // Batch/Delete ke asal flows mehfooz (delete popup ka runInTerminal bhi)
        assertTrue(src.contains("showBatchNamePopup"));
        assertTrue(src.contains("showDeletePopup"));
        assertTrue(src.contains("runInTerminal"));
    }

    // ------------------------------------------ addition 6: fresh-install folders

    @Test
    public void firstRunDropSetupFlagOnlyOnSuccess() throws Exception {
        // Lifecycle gate (pure): setup sirf pehli dafa
        assertTrue(BulkHomeMigration.mayCreateDropFolders(false));
        assertFalse(BulkHomeMigration.mayCreateDropFolders(true));
        // v158 fix ki wiring: flag root ke asal wujood par bandha hai
        String mig = findSource("app/src/main/java/com/termux/app/BulkHomeMigration.java");
        String body = region(mig, "public static Result runFirstRunPass",
            "private static void migrateProject");
        int guard = body.indexOf("BulkDropFolders.rootDir().isDirectory()");
        int mark = body.indexOf("markDropInitialized(context)");
        assertTrue("root guard ghayab", guard >= 0);
        assertTrue("flag guard se pehle lag raha hai", guard < mark);
        assertEquals("flag sirf ek hi jagah lagta hai",
            mark, body.lastIndexOf("markDropInitialized(context)"));
    }

    @Test
    public void sharedWritePointsCreateParentsDefensively() throws Exception {
        // Run start + scan: per-project drop set pehle ensure hota hai
        String helper = findSource(RUN_HELPER);
        assertTrue(helper.contains("BulkDropFolders.ensureProjectFolders(p.number)"));
        String reg = findSource(REGISTER);
        assertTrue(reg.contains("BulkDropFolders.ensureProjectFolders(n)"));
        // Add Project + Recycle Bin restore: poora set ensure
        String add = findSource(
            "app/src/main/java/com/termux/app/BulkAddProjectActivity.java");
        assertTrue(add.contains("BulkDropFolders.ensureForProject(this, n)"));
        String bin = findSource("app/src/main/java/com/termux/app/BulkRecycleBin.java");
        assertTrue(bin.contains("BulkDropFolders.ensureForProject(ctx, n)"));
        // syncNow (shared -> engine): manzil folder pehle banta hai
        String drop = findSource(
            "app/src/main/java/com/termux/app/BulkDropFolders.java");
        String fetch = region(drop, "private static int fetchProject",
            "Set<String> destNames");
        assertTrue(fetch.contains("destDir.mkdirs()"));
        // Settings backup: parent pehle banta hai
        String backup = findSource(
            "app/src/main/java/com/termux/app/BulkSettingsBackup.java");
        assertTrue(backup.contains("getParentFile().mkdirs()"));
    }

    @Test
    public void missingStoragePermissionSurfacesOnDashboard() throws Exception {
        // Fresh install par permission na ho to dashboard khamosh
        // fail nahi karta — design popup Permissions screen ki
        // taraf bhejta hai (v129 se mojood, v158 me tasdeeq)
        String dash = findSource(DASH);
        assertTrue(dash.contains("maybeShowPermissionPopup()"));
        assertTrue(dash.contains("BulkStorageAccess.hasAccess(this)"));
        assertTrue(dash.contains("BulkPermissionsActivity.class"));
    }

    // ------------------------------------- addition 7: panel password = 0000

    @Test
    public void panelPasswordIsNow0000() {
        // Default (kuch save na ho) — naya password qabool, ghalat reject
        assertTrue(BulkPanelSettings.verify(null, "0000"));
        assertTrue(BulkPanelSettings.verify("", "0000"));
        assertTrue(BulkPanelSettings.verify(BulkPanelSettings.defaultStored(), "0000"));
        assertFalse(BulkPanelSettings.verify(null, "0001"));
        assertFalse(BulkPanelSettings.verify(null, "1234"));
        assertFalse(BulkPanelSettings.verify(null, ""));
        assertFalse(BulkPanelSettings.verify(BulkPanelSettings.defaultStored(), "00000"));
    }

    @Test
    public void passwordMigrationOverwritesStoredHashOnce() {
        // Purana custom hash: 0000 qabool NAHI (migration se pehle ki halat)
        String oldStored = BulkPanelSettings.makeStored("oldsalt42", "PuranaPass#1");
        assertFalse(BulkPanelSettings.verify(oldStored, "0000"));
        assertTrue(BulkPanelSettings.verify(oldStored, "PuranaPass#1"));
        // Migration stored ko defaultStored() se badalti hai — us ke baad:
        String migrated = BulkPanelSettings.defaultStored();
        assertTrue(BulkPanelSettings.verify(migrated, "0000"));
        assertFalse(BulkPanelSettings.verify(migrated, "PuranaPass#1"));
        // Migration sirf ek dafa: flag lag jaye to dobara nahi
        assertTrue(BulkPanelSettings.shouldMigratePasswordV158(false));
        assertFalse(BulkPanelSettings.shouldMigratePasswordV158(true));
        // Wiring: dashboard ki pehli launch par migration + flag key
        try {
            String dash = findSource(DASH);
            assertTrue(dash.contains("BulkPanelSettings.applyPasswordMigrationV158(this)"));
            String settings = findSource(
                "app/src/main/java/com/termux/app/BulkPanelSettings.java");
            assertTrue(settings.contains("KEY_PW_MIGRATED_V158"));
            assertTrue(settings.contains("applyPasswordMigrationV158"));
        } catch (Exception e) {
            fail(e.getMessage());
        }
    }

    // ------------------------------------------------------------ helpers

    private static File touch(File dir, String name) throws Exception {
        File f = new File(dir, name);
        Files.write(f.toPath(), new byte[]{1});
        return f;
    }

    private static File mkdir(File dir, String name) {
        File f = new File(dir, name);
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return f;
    }

    private static File findFile(String relative) {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 8 && dir != null; i++) {
            File a = new File(dir, relative);
            if (a.isFile()) return a;
            File b = new File(dir, "bulk_mockup_fork/termux-app/" + relative);
            if (b.isFile()) return b;
            File c = new File(dir, "workspace/bulk_mockup_fork/termux-app/" + relative);
            if (c.isFile()) return c;
            dir = dir.getParentFile();
        }
        return null;
    }

    private static String findSource(String relative) throws Exception {
        File f = findFile(relative);
        if (f == null) return null;
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** Source ka ek hissa (start marker se end marker tak) — na mile to "". */
    private static String region(String src, String start, String end) {
        if (src == null) return "";
        int i = src.indexOf(start);
        if (i < 0) return "";
        int j = src.indexOf(end, i + start.length());
        if (j < 0) j = src.length();
        return src.substring(i, j);
    }

    private static final String PROJECTS =
        "app/src/main/java/com/termux/app/BulkProjects.java";
    private static final String PROJECTS_ACT =
        "app/src/main/java/com/termux/app/BulkProjectsActivity.java";
    private static final String READY_ACT =
        "app/src/main/java/com/termux/app/BulkReadyAssetsActivity.java";
    private static final String PREVIEW_UI =
        "app/src/main/java/com/termux/app/BulkPreviewUi.java";
    private static final String REGISTER =
        "app/src/main/java/com/termux/app/BulkMediaRegister.java";
    private static final String GALLERY_ACT =
        "app/src/main/java/com/termux/app/BulkGalleryActivity.java";
    private static final String STAGE_ACT =
        "app/src/main/java/com/termux/app/BulkStageActivity.java";
    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";

    // ------------------------------------------------------------ 1a. pehchan

    @Test
    public void folderSystemNeedsBothFolders() throws Exception {
        File shared = Files.createTempDirectory("fsboth").toFile();
        assertFalse(BulkProjects.isFolderSystem(shared, 1));
        mkdir(shared, "1_Mockups");
        assertFalse(BulkProjects.isFolderSystem(shared, 1));
        mkdir(shared, "1_Ready_Wallpapers");
        assertTrue(BulkProjects.isFolderSystem(shared, 1));
    }

    @Test
    public void folderNamesFollowProjectNumber() throws Exception {
        // Naam hamesha project number se bante hain — Project 20
        // ke folders 20_Mockups / 20_Ready_Wallpapers hain;
        // kisi aur number ke folders is project ke nahi
        assertEquals("1_Mockups", BulkProjects.folderMockupsSub(1));
        assertEquals("1_Ready_Wallpapers", BulkProjects.folderReadySub(1));
        assertEquals("20_Mockups", BulkProjects.folderMockupsSub(20));
        assertEquals("20_Ready_Wallpapers", BulkProjects.folderReadySub(20));

        File shared20 = Files.createTempDirectory("fs20").toFile();
        File m = mkdir(shared20, "20_Mockups");
        File r = mkdir(shared20, "20_Ready_Wallpapers");
        touch(m, "1.jpg");
        touch(m, "3.jpg");
        touch(r, "2.jpg");
        assertTrue(BulkProjects.isFolderSystem(shared20, 20));
        assertFalse(BulkProjects.isFolderSystem(shared20, 1));
        assertFalse(BulkProjects.isFolderSystem(shared20, 2));
        assertArrayEquals(new int[]{2, 1}, BulkProjects.folderCounts(shared20, 20));
        assertArrayEquals(new int[]{0, 0}, BulkProjects.folderCounts(shared20, 1));
        // Dir paths bhi number-pattern par
        assertTrue(BulkProjects.folderMockupsDir(20).getName().equals("20_Mockups"));
        assertTrue(BulkProjects.folderReadyDir(7).getName().equals("7_Ready_Wallpapers"));
    }

    @Test
    public void folderSystemRejectsFilesAndNull() throws Exception {
        File shared = Files.createTempDirectory("fsfiles").toFile();
        touch(shared, "1_Mockups");            // file hai, folder nahi
        touch(shared, "1_Ready_Wallpapers");
        assertFalse(BulkProjects.isFolderSystem(shared, 1));
        assertFalse(BulkProjects.isFolderSystem((File) null, 1));
        assertFalse(BulkProjects.isFolderSystem(new File("/nonexistent-fs-xyz"), 1));
        assertFalse(BulkProjects.isFolderSystem(0));
        assertFalse(BulkProjects.isFolderSystem(-3));
    }

    // ------------------------------------------------------------ 1b. counts

    @Test
    public void folderCountsReadBothFolders() throws Exception {
        File shared = Files.createTempDirectory("fscount").toFile();
        File m = mkdir(shared, "1_Mockups");
        File r = mkdir(shared, "1_Ready_Wallpapers");
        touch(m, "1.jpg");
        touch(m, "3.jpg");
        touch(m, "5.png");
        touch(m, "notes.txt");                 // image nahi — skip
        touch(m, "cover.jpg");                 // number nahi — skip
        File sub = mkdir(m, "7.jpg");          // directory — skip
        touch(sub, "9.jpg");                   // subfolder ke andar — skip
        touch(r, "2.jpg");
        touch(r, "4.jpg");
        touch(r, "6.webp");
        touch(r, ".hidden.jpg");               // hidden — numericStem -1, skip
        assertArrayEquals(new int[]{3, 3}, BulkProjects.folderCounts(shared, 1));
    }

    @Test
    public void folderCountsEmptyAndNonFolderSystem() throws Exception {
        File shared = Files.createTempDirectory("fsempty").toFile();
        mkdir(shared, "1_Mockups");
        mkdir(shared, "1_Ready_Wallpapers");
        assertArrayEquals(new int[]{0, 0}, BulkProjects.folderCounts(shared, 1));

        File pairsOnly = Files.createTempDirectory("fspairs").toFile();
        File pairs = mkdir(pairsOnly, "Pairs");
        touch(pairs, "1.jpg");
        touch(pairs, "2.jpg");
        // Folder-system nahi — folderCounts kuch nahi ginata,
        // or Pairs wali purani ginti apni jagah bilkul mehfooz
        assertArrayEquals(new int[]{0, 0}, BulkProjects.folderCounts(pairsOnly, 1));
        assertArrayEquals(new int[]{1, 1}, BulkProjects.pairsCounts(pairs));
        assertArrayEquals(new int[]{0, 0}, BulkProjects.folderCounts(null, 1));
    }

    @Test
    public void mixedProjectFolderCountsWinForFolderSystem() throws Exception {
        // Dono systems ke folders ek saath hon (migration ki
        // darmiyani halat): pehchan folder-system ki hai or
        // ginti bhi unhi folders se ayegi
        File shared = Files.createTempDirectory("fsmixed").toFile();
        File m = mkdir(shared, "1_Mockups");
        File r = mkdir(shared, "1_Ready_Wallpapers");
        File pairs = mkdir(shared, "Pairs");
        touch(m, "1.jpg");
        touch(r, "2.jpg");
        touch(r, "4.jpg");
        touch(pairs, "1.jpg");
        touch(pairs, "3.jpg");
        touch(pairs, "5.jpg");
        touch(pairs, "7.jpg");
        assertTrue(BulkProjects.isFolderSystem(shared, 1));
        assertArrayEquals(new int[]{1, 2}, BulkProjects.folderCounts(shared, 1));
    }

    // ------------------------------------------------------------ 1c. wiring

    @Test
    public void countsScreensUseOutputCounts() throws Exception {
        String act = findSource(PROJECTS_ACT);
        String spans = region(act, "private SpannableStringBuilder countsSpans",
            "private void appendCount");
        assertTrue(spans.contains("BulkProjects.outputCounts(n)"));
        assertFalse(spans.contains("pairsCounts"));
        String strip = region(act, "private void refreshStatusStrip",
            "mStatusNumbers = numbers;");
        assertTrue(strip.contains("BulkProjects.outputCounts(numbers[i])"));
        assertFalse(strip.contains("pairsCounts"));
    }

    @Test
    public void readyAssetsAndPreviewUseAssetsDirs() throws Exception {
        String ready = findSource(READY_ACT);
        assertTrue(ready.contains("BulkProjects.assetsMockupsDir("));
        assertTrue(ready.contains("BulkProjects.assetsReadyDir("));
        assertFalse(ready.contains("BulkProjects.mockupsDir("));
        assertFalse(ready.contains("BulkProjects.readyDir("));
        String preview = findSource(PREVIEW_UI);
        assertTrue(preview.contains("BulkProjects.assetsMockupsDir("));
        assertFalse(preview.contains("BulkProjects.mockupsDir("));
    }

    @Test
    public void registerPassSkipsFolderSystem() throws Exception {
        String reg = findSource(REGISTER);
        String body = region(reg,
            "public static int registerProject(Context ctx, int n, boolean force)",
            "BulkDropFolders.ensureProjectFolders(n);");
        assertTrue(body.contains("BulkProjects.isFolderSystem(n)"));
        assertTrue(body.contains("return 0"));
        // Guard collectMedia se pehle hai (poora body yahi parakhta hai)
        String whole = region(reg,
            "public static int registerProject(Context ctx, int n, boolean force)",
            "public static int registerAllProjects");
        assertTrue(whole.indexOf("isFolderSystem") < whole.indexOf("collectMedia"));
        // Register pass ki collection sirf Pairs folder par hai
        assertTrue(whole.contains("BulkMirror.PAIRS_SUB"));
    }

    @Test
    public void folderSystemHasNoProjectNumberHardcoding() throws Exception {
        String src = findSource(PROJECTS);
        String v158 = region(src, "v158: folder-system projects",
            "Batch naam ki safai");
        // Folder naam number se bante hain — literal "1_..." string
        // constant kahin nahi (comment ki misal is test se bahir hai:
        // yahan sirf code wali lines dekhi jati hain)
        assertTrue(v158.contains("n + \"_Mockups\""));
        assertTrue(v158.contains("n + \"_Ready_Wallpapers\""));
        assertFalse(v158.contains("FOLDER_MOCKUPS_SUB"));
        assertFalse(v158.contains("FOLDER_READY_SUB"));
        assertFalse(v158.contains("n == 1"));
        assertFalse(v158.contains("sharedProjectDir(1)"));
        assertTrue(v158.contains("outputCounts(int n)"));
        assertTrue(v158.contains("isFolderSystem(int n)"));
    }

    // ------------------------------------------------------------ 2. EXIF transform

    private static final int[][] STORED = {{10, 20, 30}, {40, 50, 60}};

    /** PIL ImageOps.exif_transpose se verify shuda upright grids (3x2 stored par). */
    private static int[][] expectedGrid(int orientation) {
        switch (orientation) {
            case 1: return new int[][]{{10, 20, 30}, {40, 50, 60}};
            case 2: return new int[][]{{30, 20, 10}, {60, 50, 40}};
            case 3: return new int[][]{{60, 50, 40}, {30, 20, 10}};
            case 4: return new int[][]{{40, 50, 60}, {10, 20, 30}};
            case 5: return new int[][]{{10, 40}, {20, 50}, {30, 60}};
            case 6: return new int[][]{{40, 10}, {50, 20}, {60, 30}};
            case 7: return new int[][]{{60, 30}, {50, 20}, {40, 10}};
            case 8: return new int[][]{{30, 60}, {20, 50}, {10, 40}};
            default: throw new IllegalArgumentException();
        }
    }

    private static int[][] transformedGrid(int orientation) {
        int w = 3, h = 2;
        int ow = BulkExif.orientedWidth(orientation, w, h);
        int oh = BulkExif.orientedHeight(orientation, w, h);
        int[][] out = new int[oh][ow];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int[] p = BulkExif.mapPoint(orientation, w, h, x, y);
                out[p[1]][p[0]] = STORED[y][x];
            }
        }
        return out;
    }

    @Test
    public void exifTransformMatchesReferenceAllOrientations() {
        for (int o = 1; o <= 8; o++) {
            int[][] got = transformedGrid(o);
            int[][] want = expectedGrid(o);
            assertEquals("orientation " + o + " rows", want.length, got.length);
            for (int y = 0; y < want.length; y++) {
                assertArrayEquals("orientation " + o + " row " + y, want[y], got[y]);
            }
        }
    }

    @Test
    public void exifTransformKeyOrientations() {
        // Owner ki report wali teen haalatein alag se pakki
        assertEquals(180, BulkExif.rotationDegrees(3));
        assertEquals(90, BulkExif.rotationDegrees(6));
        assertEquals(270, BulkExif.rotationDegrees(8));
        assertFalse(BulkExif.needsTransform(1));
        assertTrue(BulkExif.needsTransform(3));
        assertTrue(BulkExif.needsTransform(6));
        assertTrue(BulkExif.needsTransform(8));
        // Transpose jori — yahi sab se aam ghalti hai
        assertEquals(270, BulkExif.rotationDegrees(5));
        assertEquals(90, BulkExif.rotationDegrees(7));
        assertTrue(BulkExif.flipHorizontal(5));
        assertTrue(BulkExif.flipHorizontal(7));
        assertTrue(BulkExif.swapsAxes(5));
        assertTrue(BulkExif.swapsAxes(6));
        assertFalse(BulkExif.swapsAxes(3));
    }

    @Test
    public void exifWiredIntoPickerAndStageLoaders() throws Exception {
        String gallery = findSource(GALLERY_ACT);
        String decode = region(gallery, "private Bitmap decodeThumb",
            "private static int sampleSize");
        assertTrue(decode.contains("BulkExif.orientationOf"));
        assertTrue(decode.contains("BulkExif.applyOrientation"));
        String stage = findSource(STAGE_ACT);
        String decode2 = region(stage, "private Bitmap decodeUriThumb",
            "private static int sampleSize");
        assertTrue(decode2.contains("BulkExif.orientationOf"));
        assertTrue(decode2.contains("BulkExif.applyOrientation"));
    }

    // ------------------------------------------------------------ 3. gallery tartib

    @Test
    public void galleryOrderUsesModifiedDescThenIdDesc() {
        long future = 4102444800L; // 2100-01-01 — runner ki future ladder wali file
        List<BulkGalleryState.MediaRow> rows = new ArrayList<>(Arrays.asList(
            // id, added, taken, modified
            new BulkGalleryState.MediaRow(11, 5000, 800, 500),     // abhi scan hui purani file: added sab se naya, modified sab se purana
            new BulkGalleryState.MediaRow(14, 2000, 9999, 2000),   // taken aage, modified darmiyana
            new BulkGalleryState.MediaRow(12, 3000, 3000, future), // future-modified runner output
            new BulkGalleryState.MediaRow(10, 1000, 900, 1000),    // aam purani photo
            new BulkGalleryState.MediaRow(13, 3100, 3100, future)  // wohi future modified, bari id — tie par pehle
        ));
        List<Long> order = BulkGalleryState.galleryOrderIds(rows);
        assertEquals(Arrays.asList(13L, 12L, 14L, 10L, 11L), order);

        // Purani picker tartib (DATE_ADDED DESC, _ID DESC) is
        // set par mukhtalif thi — yahi owner ki shikayat thi
        List<BulkGalleryState.MediaRow> byAdded = new ArrayList<>(rows);
        byAdded.sort((a, b) -> {
            int d = Long.compare(b.dateAdded, a.dateAdded);
            return d != 0 ? d : Long.compare(b.id, a.id);
        });
        List<Long> addedOrder = new ArrayList<>();
        for (BulkGalleryState.MediaRow r : byAdded) addedOrder.add(r.id);
        assertEquals(Arrays.asList(11L, 13L, 12L, 14L, 10L), addedOrder);
        assertFalse(order.equals(addedOrder));
    }

    @Test
    public void gallerySortSqlMatchesComparatorRule() throws Exception {
        assertEquals("datemodified DESC, _id DESC",
            BulkGalleryState.gallerySortOrderSql());
        String gallery = findSource(GALLERY_ACT);
        assertTrue(gallery.contains("BulkGalleryState.gallerySortOrderSql()"));
        // Projection v130 wale sabak par bilkul waisa hi — sirf sort badla
        String loadIds = region(gallery, "private List<Long> loadIds",
            "private void fetchNamesAsync");
        assertTrue(loadIds.contains("GALLERY_SORT"));
        assertFalse(loadIds.contains("DATE_ADDED"));
    }

    // ------------------------------------------------------------ picker scan icon + version

    @Test
    public void pickerHeaderHasGalleryScanIconWiredToExistingAction() throws Exception {
        String gallery = findSource(GALLERY_ACT);
        assertTrue(gallery.contains("R.drawable.ic_bulk_scan"));
        assertTrue(gallery.contains("BulkDropFolders.galleryScanNow(this)"));
        assertTrue(gallery.contains("headerButtons()"));
        // Header me scan + gear dono — sirf ek right button nahi
        String head = region(gallery, "private View headerButtons",
            "private void runGalleryScan");
        assertTrue(head.contains("ic_bulk_scan"));
        assertTrue(head.contains("gearButton()"));
    }

    // ------------------------------------------------------------ 4. sessions pile-up + Exit Terminals

    private static final String SERVICE_CLIENT =
        "app/src/main/java/com/termux/app/terminal/TermuxTerminalSessionServiceClient.java";
    private static final String RUN_HELPER =
        "app/src/main/java/com/termux/app/BulkRunHelper.java";
    private static final String STRINGS =
        "app/src/main/java/com/termux/app/BulkStrings.java";

    @Test
    public void finishedSessionsAreFinishedInServiceClient() throws Exception {
        String src = findSource(SERVICE_CLIENT);
        String body = region(src, "public void onSessionFinished",
            "public void setTerminalShellPid");
        // Khatam shuda session ka lifecycle poora hota hai —
        // yahi qadam ghayab tha, is liye sessions jama hote thay
        assertTrue(body.contains("getTermuxSessionForTerminalSession(finishedSession)"));
        assertTrue(body.contains("termuxSession.finish()"));
        // v153 wala BulkRun exit-0 note rasta mehfooz hai
        assertTrue(body.contains("noteBulkRunSessionFinishedBeforeBind(finishedSession)"));
    }

    @Test
    public void exitAllUsesCancelKillAndSweep() throws Exception {
        String helper = findSource(RUN_HELPER);
        String body = region(helper, "public static int exitAllTerminalSessions",
            "terminal launch nishan");
        assertTrue(body.contains("mTermuxSessions"));
        assertTrue(body.contains("killSessionTree(s)"));
        assertTrue(body.contains("s.finish()"));
    }

    @Test
    public void dashboardTerminalRowIsExitAll() throws Exception {
        String dash = findSource(DASH);
        String row = region(dash, "case BulkPanelSettings.ROW_TERMINAL:",
            "case BulkPanelSettings.ROW_ADD:");
        assertTrue(row.contains("BulkStrings.EXIT_TERMINALS"));
        assertTrue(row.contains("exitAllTerminals()"));
        assertFalse(row.contains("openTerminal()"));
        // Terminal kholne ka rasta baqi hai (badge waghera)
        assertTrue(dash.contains("private void openTerminal()"));
        String strings = findSource(STRINGS);
        assertTrue(strings.contains("EXIT_TERMINALS"));
        assertTrue(strings.contains("\"Exit Terminals\""));
    }

    @Test
    public void versionIs158() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 159"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("Termux Mod v159"));
    }
}
