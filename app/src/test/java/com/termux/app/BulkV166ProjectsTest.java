package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Termux Mod v166 simplify — Projects final behavior
 * (owner ne favorites/drag/card supersede kar diya):
 *  1. Koi favorites/star section NAHI, koi drag sort NAHI,
 *     upar koi number/preview card NAHI, purani v165 status
 *     strip bhi NAHI — list seedhi shuru hoti hai.
 *  2. Empty (0/0/0) projects Projects list me default
 *     chhupe rehte hain; neeche chhoti row (icon + naam)
 *     "Show All Projects" inhe dikhati hai, phir wahi row
 *     "Hide Empty Projects" ban jati hai (session toggle).
 *     Search bhi isi hide/show halat ka paband hai.
 *  3. Baqi sab v165 jaisa: rows (thumb/naam/counts/
 *     chevron), Batch/Delete expand, search, theme icon,
 *     + Project button, promotion rule total >= 2.
 *  4. Baqi surfaces (Quick Run, Stage, Preview, Ready,
 *     Output Folder, More Actions) par favorites tartib
 *     khatam — v165 order rules (run_picker_hidden List
 *     Settings samet); empty-hide wahan barqarar hai.
 *  5. BulkFavorites.java delete ho chuka hai; sirf
 *     BulkEmptyProjects empty-hide helper bacha hai — koi
 *     star/favorite prefs ya logic kahin nahi.
 */
public class BulkV166ProjectsTest {

    private static final String EMPTY_HELPER =
        "app/src/main/java/com/termux/app/BulkEmptyProjects.java";
    private static final String FAVORITES =
        "app/src/main/java/com/termux/app/BulkFavorites.java";
    private static final String PROJECTS_ACT =
        "app/src/main/java/com/termux/app/BulkProjectsActivity.java";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
    private static final String STAGE =
        "app/src/main/java/com/termux/app/BulkStageActivity.java";
    private static final String STRINGS =
        "app/src/main/java/com/termux/app/BulkStrings.java";
    private static final String[] OTHER_SURFACES = {
        DASH,
        STAGE,
        "app/src/main/java/com/termux/app/BulkPreviewActivity.java",
        "app/src/main/java/com/termux/app/BulkReadyAssetsActivity.java",
        "app/src/main/java/com/termux/app/BulkOutputFolderActivity.java",
        "app/src/main/java/com/termux/app/BulkMoreActions.java",
    };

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
        assertNotNull("source missing: " + relative, f);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static List<Integer> nums(int... values) {
        List<Integer> out = new ArrayList<>();
        for (int v : values) out.add(v);
        return out;
    }

    // ------------------------------------------------------------ empty-hide core

    @Test
    public void emptyProjectsHiddenByDefault() {
        // 2 or 3 empty (0/0/0) chhupe; total theek 1 wala
        // (4) dikhta hai — sirf 0 chhupta hai
        List<Integer> numbers = nums(1, 2, 3, 4);
        int[] totals = {6, 0, 0, 1};
        assertEquals(nums(1, 4),
            BulkEmptyProjects.visibleNumbers(numbers, totals, false));
        // Show All on ho to sab dikhte hain, tartib wahi
        assertEquals(nums(1, 2, 3, 4),
            BulkEmptyProjects.visibleNumbers(numbers, totals, true));
    }

    @Test
    public void visibleNumbersKeepsOrderAndInvalid() {
        // Tartib input wali hi rehti hai (sort NAHI hota —
        // v165 order rules bahar lagte hain); number <= 0
        // walay hamesha rehte hain
        assertEquals(nums(26, 1, 14),
            BulkEmptyProjects.visibleNumbers(
                nums(26, 3, 1, 14), new int[]{5, 0, 2, 9}, false));
        assertEquals(nums(0, -1, 2),
            BulkEmptyProjects.visibleNumbers(
                nums(0, -1, 2), new int[]{0, 0, 3}, false));
        assertTrue(BulkEmptyProjects.visibleNumbers(null, null, false)
            .isEmpty());
        assertTrue(BulkEmptyProjects.visibleNumbers(nums(), null, true)
            .isEmpty());
        // Totals na milein to sab empty samjhe jate hain
        assertTrue(BulkEmptyProjects.visibleNumbers(nums(1, 2), null, false)
            .isEmpty());
        assertEquals(nums(1, 2),
            BulkEmptyProjects.visibleNumbers(nums(1, 2), null, true));
    }

    @Test
    public void visibleNumbersDoesNotMutateInput() {
        List<Integer> in = nums(3, 1, 2);
        BulkEmptyProjects.visibleNumbers(in, new int[]{0, 5, 0}, false);
        assertEquals(nums(3, 1, 2), in);
    }

    @Test
    public void visibleProjectsNullSafe() {
        assertTrue(BulkEmptyProjects.visibleProjects(null).isEmpty());
        assertTrue(BulkEmptyProjects.visibleProjects(
            new ArrayList<BulkProjects.ProjectInfo>()).isEmpty());
    }

    // ------------------------------------------------------------ v165 promotion

    @Test
    public void promotionRuleTotalAtLeastTwo() {
        // v165: total >= 2 walay upar; total theek 1 wala
        // (P21 placeholder) upar NAHI jata
        int[] ordered = BulkProjects.orderNumbersByContent(
            new int[]{1, 2, 3, 14, 21, 26},
            new int[]{0, 6, 0, 8, 1, 4});
        List<Integer> out = new ArrayList<>();
        for (int n : ordered) out.add(n);
        assertEquals(nums(2, 14, 26, 1, 3, 21), out);
    }

    // ------------------------------------------------------------ Projects screen

    @Test
    public void projectsScreenHasNoCardStripStarOrDrag() throws Exception {
        String src = findSource(PROJECTS_ACT);
        // Upar koi card / status strip nahi — list seedhi hai
        assertFalse(src.contains("premiumCard"));
        assertFalse(src.contains("root.addView(buildStatusStrip())"));
        assertFalse(src.contains("refreshStatusStrip(projects)"));
        // Koi favorites/star section nahi
        assertFalse(src.contains("BulkFavorites"));
        assertFalse(src.contains("FAVORITES_HEADER"));
        assertFalse(src.contains("ALL_PROJECTS_HEADER"));
        assertFalse(src.contains("LAST_SELECTED_PROJECT"));
        assertFalse(src.contains("sectionHeader"));
        assertFalse(src.contains("★"));
        assertFalse(src.contains("☆"));
        // Koi drag sort nahi
        assertFalse(src.contains("onDragTouch"));
        assertFalse(src.contains("saveCustomOrder"));
        assertFalse(src.contains("Drag karke sort"));
        // Rows v165 wali hi: thumb + counts + chevron
        assertTrue(src.contains("R.drawable.ic_bulk_chevron"));
        assertTrue(src.contains("countsSpans(p.number)"));
        assertTrue(src.contains("orderForDisplay(projects)"));
    }

    @Test
    public void showAllRowWiringAndSearchRespectsHide() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertTrue(src.contains("showAllRow(hiddenEmpty)"));
        assertTrue(src.contains("BulkStrings.SHOW_ALL_PROJECTS"));
        assertTrue(src.contains("BulkStrings.HIDE_EMPTY_PROJECTS"));
        assertTrue(src.contains("R.drawable.ic_bulk_eye"));
        // Session toggle (persist nahi)
        assertTrue(src.contains("private static boolean sShowAllEmpty = false"));
        assertTrue(src.contains("sShowAllEmpty = !sShowAllEmpty"));
        // Hide/show faisla search filter se PEHLE lagta hai:
        // chhupa empty project search me bhi nahi ata jab
        // tak Show All on na ho
        int start = src.indexOf("private void refreshList()");
        int end = src.indexOf("private LinearLayout showAllRow");
        assertTrue(start >= 0 && end > start);
        String body = src.substring(start, end);
        assertTrue(body.contains(
            "BulkEmptyProjects.visibleNumbers(numbers, totals, sShowAllEmpty)"));
        int visibleCheck = body.indexOf("if (!visible.contains(p.number)) continue;");
        int queryCheck = body.indexOf("BulkPreviewSource.matchesQuery");
        assertTrue(visibleCheck >= 0 && queryCheck > visibleCheck);
        // Row sirf search ke bahar, or sirf jab chhupe hue
        // empty hon ya Show All on ho
        assertTrue(body.contains(
            "if (!searching && (hiddenEmpty > 0 || sShowAllEmpty))"));
    }

    // ------------------------------------------------------------ other surfaces

    @Test
    public void otherSurfacesEmptyHideNoFavoritesOrder() throws Exception {
        for (String path : OTHER_SURFACES) {
            String src = findSource(path);
            assertFalse(path, src.contains("BulkFavorites"));
            assertTrue(path,
                src.contains("BulkEmptyProjects.visibleProjects("));
        }
    }

    @Test
    public void quickRunKeepsV165HideRules() throws Exception {
        String src = findSource(DASH);
        // run_picker_hidden List Settings wala v165 rule
        // barqarar; empty-hide us ke natije par lagta hai
        assertTrue(src.contains("clearAutoEnabledHidden"));
        assertTrue(src.contains("BulkProjects.filterRunPickerVisible("));
        assertTrue(src.contains(
            "BulkProjects.filterRunPickerToggleable(allProjects, counts)"));
        int emptyHide = src.indexOf("BulkEmptyProjects.visibleProjects(");
        int pickerVisible = src.indexOf("BulkProjects.filterRunPickerVisible(");
        assertTrue(emptyHide >= 0 && pickerVisible > emptyHide);
        // Aakhri chuna hua project record karna khatam
        assertFalse(src.contains("recordSelected"));
    }

    @Test
    public void stagePickerV165OrderVideoIntakeKept() throws Exception {
        String src = findSource(STAGE);
        // Add project-select seedhi mProjects tartib me
        // (loadProjects me empty-hide pehle lag chuka hai)
        int start = src.indexOf("private void refreshPickerList()");
        assertTrue(start >= 0);
        String body = src.substring(start,
            Math.min(src.length(), start + 1200));
        assertTrue(body.contains(
            "for (BulkProjects.ProjectInfo p : mProjects)"));
        // Video intake bilkul waisa hi
        assertTrue(src.contains("BulkGalleryActivity.EXTRA_VIDEO"));
        assertTrue(src.contains("handlePicked(uris, move, video)"));
        assertTrue(src.contains("if (!video && isVideoPick(uri, info[0])) continue;"));
    }

    // ------------------------------------------------------------ helper + strings

    @Test
    public void favoritesClassDeletedHelperHasNoPrefsLogic() throws Exception {
        assertNull("BulkFavorites.java delete hona chahiye",
            findFile(FAVORITES));
        String helper = findSource(EMPTY_HELPER);
        assertFalse(helper.contains("SharedPreferences"));
        assertFalse(helper.contains("isFavorite"));
        assertFalse(helper.contains("void toggle"));
        assertFalse(helper.contains("KEY_"));
        assertFalse(helper.contains("applyOrder"));
    }

    @Test
    public void stringsShowAllKeptCardStringsGone() throws Exception {
        String src = findSource(STRINGS);
        assertTrue(src.contains("SHOW_ALL_PROJECTS = \"show_all_projects\""));
        assertTrue(src.contains("HIDE_EMPTY_PROJECTS = \"hide_empty_projects\""));
        assertTrue(src.contains("put(SHOW_ALL_PROJECTS, \"Show All Projects\""));
        assertTrue(src.contains("put(HIDE_EMPTY_PROJECTS, \"Hide Empty Projects\""));
        assertFalse(src.contains("FAVORITES_HEADER"));
        assertFalse(src.contains("ALL_PROJECTS_HEADER"));
        assertFalse(src.contains("LAST_SELECTED_PROJECT"));
        assertFalse(src.contains("FAVORITES — HAMESHA UPAR"));
        assertFalse(src.contains("DRAG KARKE SORT KAREIN"));
    }
}
