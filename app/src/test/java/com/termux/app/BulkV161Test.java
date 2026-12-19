package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Termux Mod v163 — owner ke do hukm:
 *  1. Gallery bilkul purani (v157 wali) wapas — v158 ki
 *     datemodified SQL tartib, picker ke EXIF thumbnails or
 *     picker ka Gallery Scan icon — teeno gaye. (Rotated
 *     thumbnails wala purana quirk owner ne jaan boojh kar
 *     qabool kiya.)
 *  2. More Settings se teen options mukammal khatam:
 *     Auto Scan (row + har automatic register trigger),
 *     Time Mode (row + .time_mode writing), Scan Waqfa
 *     (row + .scan_waqfa writing). Gallery Scan bilkul
 *     waisa hi baqi hai — sirf manual.
 * Baqi sab v159 wala hi hai (24 bundled folder-system
 * projects, upgrade-refresh, folder pickup, status boxes,
 * Exit Terminals, panel password).
 */
public class BulkV161Test {

    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
    private static final String MORE_SETTINGS =
        "app/src/main/java/com/termux/app/BulkMoreSettingsActivity.java";
    private static final String GALLERY_ACT =
        "app/src/main/java/com/termux/app/BulkGalleryActivity.java";
    private static final String GALLERY_STATE =
        "app/src/main/java/com/termux/app/BulkGalleryState.java";
    private static final String TIME_MODE =
        "app/src/main/java/com/termux/app/BulkTimeMode.java";
    private static final String SCAN_WAQFA =
        "app/src/main/java/com/termux/app/BulkScanWaqfa.java";
    private static final String REGISTER =
        "app/src/main/java/com/termux/app/BulkMediaRegister.java";
    private static final String DROP_FOLDERS =
        "app/src/main/java/com/termux/app/BulkDropFolders.java";
    private static final String RUN_HELPER =
        "app/src/main/java/com/termux/app/BulkRunHelper.java";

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

    private static String region(String src, String start, String end) {
        if (src == null) return "";
        int i = src.indexOf(start);
        if (i < 0) return "";
        int j = src.indexOf(end, i + start.length());
        if (j < 0) j = src.length();
        return src.substring(i, j);
    }

    // ------------------------------------------------------------ version

    @Test
    public void versionIs161() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 165"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
    }

    // ------------------------------------------------------------ Gallery = v157

    @Test
    public void galleryRevertedToV157Form() throws Exception {
        String gallery = findSource(GALLERY_ACT);
        assertNotNull(gallery);
        // Proven sort dono main queries me
        assertTrue(gallery.contains(
            "MediaStore.Images.Media.DATE_ADDED + \" DESC\""));
        // v158 ki cheezein gayab
        assertFalse(gallery.contains("datemodified"));
        assertFalse(gallery.contains("gallerySortOrderSql"));
        assertFalse(gallery.contains("BulkExif"));
        assertFalse(gallery.contains("R.drawable.ic_bulk_scan"));
        assertFalse(gallery.contains("headerButtons()"));
        // v157 wali header shakal: sirf gear
        assertTrue(gallery.contains("gearButton()"));
        String state = findSource(GALLERY_STATE);
        assertNotNull(state);
        assertFalse(state.contains("gallerySortOrderSql"));
        assertFalse(state.contains("MediaRow"));
        assertFalse(state.contains("galleryOrderIds"));
        assertFalse(state.contains("compareGalleryNewest"));
    }

    // ------------------------------------------------------------ More Settings removals

    @Test
    public void removedRowsAreGoneFromMoreSettings() throws Exception {
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertFalse(more.contains("autoScanRow"));
        assertFalse(more.contains("scanWaqfaRow"));
        assertFalse(more.contains("timeModeRow"));
        assertFalse(more.contains("showTimeModePopup"));
        assertFalse(more.contains("BulkTimeMode"));
        assertFalse(more.contains("BulkScanWaqfa"));
        assertFalse(more.contains("BulkStrings.AUTO_SCAN"));
        assertFalse(more.contains("BulkStrings.TIME_MODE"));
        assertFalse(more.contains("BulkStrings.SCAN_WAQFA"));
    }

    @Test
    public void keptRowsAreStillInMoreSettings() throws Exception {
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertTrue(more.contains("body.addView(galleryScanRow());"));
        assertTrue(more.contains("BulkStrings.BACKUP"));
        assertTrue(more.contains("BulkStrings.EXPORT_PROJECT"));
        assertTrue(more.contains("BulkStrings.OUTPUT_FOLDER"));
        // v162: waitTimeRow / runViewRow bhi KHATAM (owner ka
        // hukm) — un ki tests BulkV162Test me hain
        assertTrue(more.contains("moveDeleteRow()"));
        assertTrue(more.contains("pendingDeleteRow()"));
        assertTrue(more.contains("showpieceEditRow()"));
    }

    @Test
    public void markerWriterClassesAreGone() throws Exception {
        // .time_mode / .scan_waqfa likhne wali classes hi
        // nahi rahin — app ab ye markers kahin nahi likhta
        assertNull(findSource(TIME_MODE));
        assertNull(findSource(SCAN_WAQFA));
        String dash = findSource(DASH);
        assertNotNull(dash);
        assertFalse(dash.contains("syncMarker"));
        assertFalse(dash.contains("BulkTimeMode"));
        assertFalse(dash.contains("BulkScanWaqfa"));
    }

    // ------------------------------------------------------------ Auto Scan trigger severed, Gallery Scan intact

    @Test
    public void noAutomaticRegistrationRemains() throws Exception {
        // Run ke baad wala automatic register thread gaya
        String helper = findSource(RUN_HELPER);
        assertNotNull(helper);
        assertFalse(helper.contains("BulkMediaRegister.registerProject"));
        // syncNow ke andar ka automatic pass gaya
        String drop = findSource(DROP_FOLDERS);
        assertNotNull(drop);
        String sync = region(drop, "public static int syncNow",
            "// ------------------------------------------------------------ v154: manual gallery scan");
        assertFalse(sync.contains("registerAllProjects"));
        assertFalse(sync.contains("BulkMediaRegister"));
        // Switch machinery register se bhi gayi
        String reg = findSource(REGISTER);
        assertNotNull(reg);
        assertFalse(reg.contains("KEY_AUTO_SCAN"));
        assertFalse(reg.contains("isAutoScanEnabled"));
        assertFalse(reg.contains("setAutoScanEnabled"));
        assertFalse(reg.contains("resolveAutoScan"));
    }

    @Test
    public void galleryScanManualPathIntact() throws Exception {
        // More Settings ki row -> wahi purana manual action
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertTrue(more.contains("BulkStrings.GALLERY_SCAN"));
        assertTrue(more.contains("BulkDropFolders.galleryScanNow(this)"));
        // DropFolders ka manual pass -> register ki chain poori
        String drop = findSource(DROP_FOLDERS);
        assertNotNull(drop);
        assertTrue(drop.contains("public static int galleryScanNow"));
        assertTrue(drop.contains(
            "BulkMediaRegister.registerAllProjects(ctx, knownNumbers())"));
        String reg = findSource(REGISTER);
        assertNotNull(reg);
        assertTrue(reg.contains(
            "public static int registerProject(Context ctx, int n)"));
        assertTrue(reg.contains(
            "public static int registerAllProjects(Context ctx, java.util.Set<Integer> numbers)"));
        // Folder-system skip (v158) manual scan par bhi baqi
        assertTrue(reg.contains("BulkProjects.isFolderSystem(n)"));
    }
}
