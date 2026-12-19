package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Termux Mod v163 — owner ki approved design ke paanch kaam:
 *  1. Dashboard ki Terminal row wapas "Terminal" — tap par
 *     popup (Open Terminal / Exit Terminals), dono kaam
 *     purane hi.
 *  2. Projects screen: status boxes sirf un projects ke
 *     jin me outputs hain (koi na ho to strip gayab); alag
 *     Remove Project row khatam; neeche "Project" button —
 *     tap par popup (Add Project (ZIP) / Remove Project).
 *  3. All Images picker: chips ab flow (wrap) layout me —
 *     Roman Urdu me bhi har chip poori dikhti hai.
 *  4. More Settings: Wait Time row + setting machinery
 *     khatam (runs hamesha 0 seconds jese).
 *  5. More Settings: Show After Run row khatam — run view
 *     hamesha POPUP (BulkRunSettings me pin).
 * Baqi sab v161 wala hi hai (Gallery v157 wali, 24 bundled
 * folder-system projects, Gallery Scan manual, panel password).
 */
public class BulkV162Test {

    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
    private static final String PROJECTS_ACT =
        "app/src/main/java/com/termux/app/BulkProjectsActivity.java";
    private static final String GALLERY_ACT =
        "app/src/main/java/com/termux/app/BulkGalleryActivity.java";
    private static final String MORE_SETTINGS =
        "app/src/main/java/com/termux/app/BulkMoreSettingsActivity.java";
    private static final String REGISTER =
        "app/src/main/java/com/termux/app/BulkMediaRegister.java";
    private static final String RUN_SETTINGS =
        "app/src/main/java/com/termux/app/BulkRunSettings.java";
    private static final String RUN_HELPER =
        "app/src/main/java/com/termux/app/BulkRunHelper.java";
    private static final String STRINGS =
        "app/src/main/java/com/termux/app/BulkStrings.java";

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
    public void versionIs162() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 165"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
    }

    // ------------------------------------------------------------ 1. Terminal popup

    @Test
    public void dashboardTerminalRowOpensPopup() throws Exception {
        String dash = findSource(DASH);
        assertNotNull(dash);
        String row = region(dash, "case BulkPanelSettings.ROW_TERMINAL:",
            "case BulkPanelSettings.ROW_ADD:");
        // Naam wapas saada "Terminal", tap = popup
        assertTrue(row.contains("BulkStrings.TERMINAL"));
        assertTrue(row.contains("showTerminalPopup()"));
        assertFalse(row.contains("BulkStrings.EXIT_TERMINALS"));
        assertFalse(row.contains("exitAllTerminals()"));
        // Popup: app ki apni choice shakal, dono purane kaam
        String popup = region(dash, "private void showTerminalPopup()",
            "private void exitAllTerminals()");
        assertTrue(popup.contains("BulkTheme.showChoice"));
        assertTrue(popup.contains("BulkStrings.OPEN_TERMINAL"));
        assertTrue(popup.contains("BulkStrings.EXIT_TERMINALS"));
        assertTrue(popup.contains("openTerminal()"));
        assertTrue(popup.contains("exitAllTerminals()"));
        // Dono asal kaam mehfooz hain
        assertTrue(dash.contains("private void openTerminal()"));
        assertTrue(dash.contains("BulkRunHelper.exitAllTerminalSessions()"));
        String strings = findSource(STRINGS);
        assertTrue(strings.contains("OPEN_TERMINAL"));
        assertTrue(BulkStrings.hasBothLanguages(BulkStrings.OPEN_TERMINAL));
    }

    // ------------------------------------------------------------ 2. Projects: boxes filter

    @Test
    public void statusBoxEntriesOnlyProjectsWithOutputs() {
        // P1: sirf ready; P2: sirf mockups; P3: dono; P4: khaali
        List<int[]> e = BulkProjectsActivity.statusBoxEntries(
            new int[]{1, 2, 3, 4},
            new int[]{0, 5, 2, 0},
            new int[]{7, 0, 3, 0});
        assertEquals(3, e.size());
        assertEquals(1, e.get(0)[0]);
        assertEquals(7, e.get(0)[1]); // dikhne wala number = Ready hi
        assertEquals(2, e.get(1)[0]);
        assertEquals(0, e.get(1)[1]); // mockups-only: box hai, number Ready (0)
        assertEquals(3, e.get(2)[0]);
        assertEquals(3, e.get(2)[1]);
    }

    @Test
    public void statusBoxEntriesAllEmptyAndNullSafe() {
        assertTrue(BulkProjectsActivity.statusBoxEntries(
            new int[]{1, 2}, new int[]{0, 0}, new int[]{0, 0}).isEmpty());
        assertTrue(BulkProjectsActivity.statusBoxEntries(null, null, null).isEmpty());
        // number <= 0 kabhi nahi; lambai ka farq mehfooz
        assertTrue(BulkProjectsActivity.statusBoxEntries(
            new int[]{0, -3}, new int[]{9, 9}, new int[]{9, 9}).isEmpty());
        List<int[]> e = BulkProjectsActivity.statusBoxEntries(
            new int[]{5, 6}, new int[]{1}, new int[]{1, 1});
        assertEquals(1, e.size());
        assertEquals(5, e.get(0)[0]);
    }

    @Test
    public void statusStripHidesWhenNothingQualifies() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertNotNull(src);
        String body = region(src, "private void refreshStatusStrip",
            "private View statusBox");
        assertTrue(body.contains("statusBoxEntries(numbers, mockups, ready)"));
        assertTrue(body.contains("mStatusScroller.setVisibility"));
        assertTrue(body.contains("all.isEmpty() ? View.GONE : View.VISIBLE"));
        // Box ki shakal/ginti ka source waisa hi (Ready number)
        assertTrue(src.contains("String.valueOf(ready)"));
        assertTrue(src.contains("BulkProjects.outputCounts(numbers[i])"));
    }

    // ------------------------------------------------------------ 2. Projects: Project button popup

    @Test
    public void projectButtonOpensAddRemovePopup() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertNotNull(src);
        // Alag Remove Project row mukammal gayab
        assertFalse(src.contains("buildRemoveProjectRow"));
        // Neeche wala button ab "Project" hai, tap = popup
        assertTrue(src.contains("BulkStrings.PROJECT_BTN"));
        assertTrue(src.contains("v -> showProjectPopup()"));
        assertFalse(src.contains(
            "plusText.setText(BulkStrings.t(this, BulkStrings.ADD_NEW_PROJECT_ZIP))"));
        // Popup: dono purane flows (add screen + remove picker)
        String popup = region(src, "private void showProjectPopup()",
            "private void openAddProject()");
        assertTrue(popup.contains("BulkTheme.showChoice"));
        assertTrue(popup.contains("BulkStrings.ADD_PROJECT_ZIP"));
        assertTrue(popup.contains("BulkStrings.REMOVE_PROJECT"));
        assertTrue(popup.contains("openAddProject()"));
        assertTrue(popup.contains("showRemoveProjectPicker()"));
        // Add flow bilkul purana: wahi activity, wahi toast
        String add = region(src, "private void openAddProject()",
            "// ------------------------------------------------------------ v155: Status strip");
        assertTrue(add.contains("BulkAddProjectActivity.class"));
        // Remove flow (multi-select + Recycle Bin) mehfooz
        assertTrue(src.contains("private void showRemoveProjectPicker()"));
        String strings = findSource(STRINGS);
        assertTrue(strings.contains("PROJECT_BTN"));
        assertTrue(strings.contains("ADD_PROJECT_ZIP"));
        assertTrue(BulkStrings.hasBothLanguages(BulkStrings.PROJECT_BTN));
        assertTrue(BulkStrings.hasBothLanguages(BulkStrings.ADD_PROJECT_ZIP));
    }

    // ------------------------------------------------------------ 3. Gallery chips wrap

    @Test
    public void chipFlowLineCountWraps() {
        // Sab fit — ek line
        assertEquals(1, BulkGalleryActivity.chipFlowLineCount(
            new int[]{50, 60, 70}, 200));
        // Jagah kam — agli line
        assertEquals(2, BulkGalleryActivity.chipFlowLineCount(
            new int[]{100, 100, 100}, 250));
        assertEquals(3, BulkGalleryActivity.chipFlowLineCount(
            new int[]{100, 100, 100}, 150));
        // Ek chip line se lambi — apni line par akeli, crash nahi
        assertEquals(1, BulkGalleryActivity.chipFlowLineCount(
            new int[]{500}, 200));
        assertEquals(2, BulkGalleryActivity.chipFlowLineCount(
            new int[]{500, 60}, 200));
        // Khaali / null
        assertEquals(0, BulkGalleryActivity.chipFlowLineCount(new int[0], 200));
        assertEquals(0, BulkGalleryActivity.chipFlowLineCount(null, 200));
        // Roman Urdu jese lambe labels (count, Sab Select Karo,
        // Lock, Saaf Karo, Sort, Grid) tang jagah par wrap hote
        // hain — purani fixed row me aakhri chip kat jati thi
        int[] urduWidths = {110, 215, 95, 120, 160, 85};
        assertTrue(BulkGalleryActivity.chipFlowLineCount(urduWidths, 380) >= 3);
        assertEquals(1, BulkGalleryActivity.chipFlowLineCount(urduWidths, 800));
    }

    @Test
    public void galleryToolbarUsesFlowLayout() throws Exception {
        String src = findSource(GALLERY_ACT);
        assertNotNull(src);
        assertTrue(src.contains("static class ChipFlowLayout extends ViewGroup"));
        assertTrue(src.contains("measureChildWithMargins"));
        String bar = region(src, "private View buildToolbarBlock()",
            "private View buildHintBar()");
        assertTrue(bar.contains("new ChipFlowLayout(this)"));
        // Tamam 6 chips flow me hain
        assertTrue(bar.contains("chips.addView(mCountLabel)"));
        assertTrue(bar.contains("chips.addView(mSelectAllBtn)"));
        assertTrue(bar.contains("chips.addView(mLockPill)"));
        assertTrue(bar.contains("chips.addView(clearPill)"));
        assertTrue(bar.contains("chips.addView(sortPill)"));
        assertTrue(bar.contains("chips.addView(gridPill)"));
        // Purani fixed-height rows gayab (46dp wali Row 1)
        assertFalse(bar.contains("BulkTheme.dp(this, 46)"));
        // Chips ke asal kaam mehfooz (listeners wahi)
        assertTrue(bar.contains("BulkStrings.t(this, BulkStrings.SELECT_ALL)"));
        assertTrue(bar.contains("BulkStrings.t(this, BulkStrings.CLEAR)"));
        assertTrue(bar.contains("BulkGalleryState.nextSort(mSortMode)"));
        assertTrue(bar.contains("BulkGalleryState.nextColumns(mCols)"));
        // Frozen query shape ko hath nahi laga (v157 sort baqi)
        assertTrue(src.contains(
            "MediaStore.Images.Media.DATE_ADDED + \" DESC\""));
        assertFalse(src.contains("datemodified"));
    }

    // ------------------------------------------------------------ 4. Wait Time removal

    @Test
    public void waitTimeFullyRemoved() throws Exception {
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertFalse(more.contains("waitTimeRow"));
        assertFalse(more.contains("showWaitTimeEditor"));
        assertFalse(more.contains("BulkStrings.WAIT_TIME"));
        // Setting machinery bhi gayi — koi wait kahin apply nahi
        String reg = findSource(REGISTER);
        assertNotNull(reg);
        assertFalse(reg.contains("waitSeconds"));
        assertFalse(reg.contains("resolveWaitSeconds"));
        assertFalse(reg.contains("setWaitSeconds"));
        assertFalse(reg.contains("register_wait_seconds"));
        // Gallery Scan (manual) mehfooz — usi pass par chalta hai
        assertTrue(reg.contains(
            "public static int registerProject(Context ctx, int n)"));
    }

    // ------------------------------------------------------------ 5. Show After Run removal + popup pin

    @Test
    public void showAfterRunRemovedAndPopupPinned() throws Exception {
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertFalse(more.contains("runViewRow"));
        assertFalse(more.contains("BulkStrings.RUN_VIEW"));
        assertFalse(more.contains("BulkRunSettings.isTerminalView(this)"));
        assertFalse(more.contains("BulkRunSettings.setTerminalView(this, on)"));
        // Pin (pure): stored value jo bhi ho — hamesha popup
        assertFalse(BulkRunSettings.resolveTerminalView(null));
        assertFalse(BulkRunSettings.resolveTerminalView(Boolean.TRUE));
        assertFalse(BulkRunSettings.resolveTerminalView(Boolean.FALSE));
        // Dispatch ab bhi wahi hai: isTerminalView hamesha
        // false dega, is liye popup wala rasta hi chalega —
        // terminal session asal kaam karta rehta hai
        String helper = findSource(RUN_HELPER);
        assertNotNull(helper);
        assertTrue(helper.contains("BulkRunSettings.isTerminalView(a)"));
        assertTrue(helper.contains("executeInTerminalSession(a, pipedCommand)"));
        assertTrue(helper.contains("showRunViewPanel(a, p, pipedCommand, onLaunched)"));
    }

    @Test
    public void moreSettingsKeptRowsIntact() throws Exception {
        String more = findSource(MORE_SETTINGS);
        assertNotNull(more);
        assertTrue(more.contains("BulkStrings.BACKUP"));
        assertTrue(more.contains("BulkStrings.EXPORT_PROJECT"));
        assertTrue(more.contains("BulkStrings.OUTPUT_FOLDER"));
        assertTrue(more.contains("body.addView(galleryScanRow());"));
        assertTrue(more.contains("body.addView(moveDeleteRow());"));
        assertTrue(more.contains("body.addView(pendingDeleteRow());"));
        assertTrue(more.contains("body.addView(showpieceEditRow());"));
        assertTrue(more.contains("BulkDropFolders.galleryScanNow(this)"));
    }
}
