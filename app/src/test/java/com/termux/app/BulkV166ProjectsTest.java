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
 *     "Show All Designs" inhe dikhati hai, phir wahi row
 *     "Hide Empty Designs" ban jati hai (session toggle).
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
 *  6. FINAL scope: Home par Projects row ka label
 *     "Delete & Folder" (purana folder icon/color/layout
 *     hi, sirf text badla; kaam wahi Designs list); home rows
 *     exactly Add Wallpapers / Run / Delete & Folder / Preview
 *     Ready Assets / Terminal. "All Designs" Home par NAHI —
 *     sidebar drawer
 *     me sab se upar hai (sidebar se Home / Add Wallpapers /
 *     Projects khatam; baqi: New Design (ZIP), Preview Ready
 *     Assets, Terminal, Permissions, Control Panel, More
 *     Settings, Check for Updates, About, Contact Admin).
 *     All Designs screen kholti hai (search + list/grid
 *     toggle pill, session-only, default list; list rows
 *     Designs jaisi thumb/naam/counts/chevron, grid 2-column
 *     cards "N mockups - N ready"; tap = dark full preview,
 *     asal ratio FIT_CENTER crop nahi, "Design N" + close +
 *     counts, SIRF show ke liye — koi Run button nahi;
 *     empty designs bhi dikhte hain — preview me hain,
 *     empty-hide yahan nahi). Har visible jagah Project -> Design
 *     ("Design 1", "Designs", "+ Design", "Show All
 *     Designs", "Hide Empty Designs"); andar ke naam
 *     (class/folder/prefs/conf) bilkul waisay hi.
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

    // v167: visibleProjects selection-filter khatam — empty-hide
    // sirf Delete & Folder list (visibleNumbers) me hai


    // ------------------------------------------------------------ v167 video input count

    @Test
    public void videoCountsAsInputLikeWallpaper() throws Exception {
        // Video bhi wallpaper jaisa input: image+video dono gine
        // jate hain, hidden/_temp bahar (poster trick khatam)
        assertTrue(BulkProjects.isCountableInput("photo.jpg"));
        assertTrue(BulkProjects.isCountableInput("clip.mp4"));
        assertTrue(BulkProjects.isCountableInput("clip.MOV"));
        assertFalse(BulkProjects.isCountableInput(".hidden.mp4"));
        assertFalse(BulkProjects.isCountableInput("clip_temp.mp4"));
        assertFalse(BulkProjects.isCountableInput("notes.txt"));
        assertFalse(BulkProjects.isCountableInput(null));
        File dir = Files.createTempDirectory("v167inputs").toFile();
        try {
            for (String name : new String[]{"a.jpg", "b.mp4", "c.mov",
                    ".keep", "d_temp.mp4", "e.txt"}) {
                assertTrue(new File(dir, name).createNewFile());
            }
            assertEquals(3, BulkProjects.countInputFiles(dir, true));
            // Bina marker (video off): sirf image — purani ginti
            assertEquals(1, BulkProjects.countInputFiles(dir, false));
            // Outputs wali ginti image-only hi rehti hai
            assertEquals(1, BulkProjects.countFiles(dir));
        } finally {
            File[] kids = dir.listFiles();
            if (kids != null) for (File k : kids) k.delete();
            dir.delete();
        }
        // Run/Select counts inputCount par hain (video samet)
        assertTrue(findSource(DASH).contains(
            "counts.put(p.number, BulkProjects.inputCount(p.number))"));
        assertTrue(findSource(STAGE).contains(
            "BulkProjects.inputCount(p.number)"));
    }


    @Test
    public void liveVideoMarkerRecognition() throws Exception {
        // Marker wala design = video design; bina marker wala nahi
        File dir = Files.createTempDirectory("v167marker").toFile();
        try {
            assertFalse(BulkProjects.hasLiveVideoMarker(dir));
            assertTrue(new File(dir, BulkProjects.LIVE_VIDEO_MARKER)
                .createNewFile());
            assertTrue(BulkProjects.hasLiveVideoMarker(dir));
            assertEquals(".live_video", BulkProjects.LIVE_VIDEO_MARKER);
            assertFalse(BulkProjects.hasLiveVideoMarker(null));
        } finally {
            File[] kids = dir.listFiles();
            if (kids != null) for (File k : kids) k.delete();
            dir.delete();
        }
        // Scope guard source me: marker na ho to purani ginti
        String src = findSource(
            "app/src/main/java/com/termux/app/BulkProjects.java");
        assertTrue(src.contains("if (!isLiveVideoDesign(n))"));
        assertTrue(src.contains("return countFiles(wallpapersDir(n));"));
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
        assertTrue(src.contains("R.drawable.ic_bulk_menu"));
        assertTrue(src.contains("BulkStrings.EMPTY_DESIGNS_HIDDEN_FMT"));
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
    public void otherSurfacesShowAllDesignsNoEmptyHide() throws Exception {
        // v167 fix: selection surfaces (Add/Run/Preview/Ready/
        // Output/More) par SAARE designs, 0 walay bhi
        for (String path : OTHER_SURFACES) {
            String src = findSource(path);
            assertFalse(path, src.contains("BulkFavorites"));
            assertFalse(path, src.contains("BulkEmptyProjects"));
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
            "BulkProjects.filterRunPickerToggleable(allProjects, counts, liveVideo)"));
        // v167: Run selection par empty-hide nahi
        assertFalse(src.contains("BulkEmptyProjects"));
        // Aakhri chuna hua project record karna khatam
        assertFalse(src.contains("recordSelected"));
    }

    @Test
    public void stagePickerV165OrderVideoIntakeKept() throws Exception {
        String src = findSource(STAGE);
        // Add project-select seedhi mProjects tartib me;
        // v167: saare designs (0 walay bhi) dikhte hain
        assertFalse(src.contains("BulkEmptyProjects"));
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
        assertTrue(src.contains("put(SHOW_ALL_PROJECTS, \"Show All Designs\""));
        assertTrue(src.contains("put(HIDE_EMPTY_PROJECTS, \"Hide Empty Designs\""));
        assertFalse(src.contains("FAVORITES_HEADER"));
        assertFalse(src.contains("ALL_PROJECTS_HEADER"));
        assertFalse(src.contains("LAST_SELECTED_PROJECT"));
        assertFalse(src.contains("FAVORITES — HAMESHA UPAR"));
        assertFalse(src.contains("DRAG KARKE SORT KAREIN"));
    }

    // ------------------------------------------------------------ v166 final: rename

    @Test
    public void displayNameRenamesProjectToDesign() {
        assertEquals("Design 8", BulkProjects.displayName("Project 8", 8));
        assertEquals("Design 26", BulkProjects.displayName("Project 26", 26));
        assertEquals("Design 3", BulkProjects.displayName("", 3));
        assertEquals("Design 3", BulkProjects.displayName(null, 3));
        assertEquals("My Design", BulkProjects.displayName("My Project", 5));
        assertEquals("Designs", BulkProjects.displayName("Projects", -1));
        // Andar ke naam waisay hi — folder/conf kabhi nahi badalte
        assertEquals("mockup_project_8", BulkProjects.projectDirName(8));
        assertEquals("Project 8 | w8 | b8 | d8", BulkProjects.confLine(8));
    }

    @Test
    public void designRenameStringsBothLanguages() {
        assertEquals("Designs", BulkStrings.get(BulkStrings.PROJECTS, false));
        assertEquals("Designs", BulkStrings.get(BulkStrings.PROJECTS, true));
        assertEquals("Design", BulkStrings.get(BulkStrings.PROJECT_BTN, false));
        assertEquals("Add New Design ZIP",
            BulkStrings.get(BulkStrings.ADD_NEW_PROJECT_ZIP, false));
        assertEquals("Design %d", BulkStrings.get(BulkStrings.PROJECT_N, false));
        assertEquals("Show All Designs",
            BulkStrings.get(BulkStrings.SHOW_ALL_PROJECTS, false));
        assertEquals("Hide Empty Designs",
            BulkStrings.get(BulkStrings.HIDE_EMPTY_PROJECTS, false));
        assertEquals("Tap a design for Run, Batch & Delete",
            BulkStrings.get(BulkStrings.PROJECTS_SUBTITLE, false));
        assertEquals("Design search karein...",
            BulkStrings.get(BulkStrings.SEARCH_PROJECT, true));
        assertEquals("Select Design",
            BulkStrings.get(BulkStrings.SELECT_PROJECT, false));
        // Kisi bhi visible string me Project nahi bacha — sirf
        // asal folder path/naam (TermuxMod/Project N,
        // mockup_project_<N>) jahan lafz sach hai
        for (String key : BulkStrings.keys()) {
            for (boolean urdu : new boolean[]{false, true}) {
                String v = BulkStrings.get(key, urdu)
                    .replace("TermuxMod/Project", "")
                    .replace("mockup_project_", "");
                assertFalse(key + " (" + (urdu ? "ur" : "en") + "): " + v,
                    v.contains("Project") || v.contains("project"));
            }
        }
    }

    @Test
    public void searchAliasDesignAndProject() {
        assertTrue(BulkPreviewSource.matchesQuery("Design 7", 7, "design 7"));
        assertTrue(BulkPreviewSource.matchesQuery("Design 7", 7, "project 7"));
        assertTrue(BulkPreviewSource.matchesQuery("Design 7", 7, "proj"));
        assertTrue(BulkPreviewSource.matchesQuery("Design 10", 10, "10"));
        assertFalse(BulkPreviewSource.matchesQuery("Design 7", 7, "xyz"));
    }

    @Test
    public void logStyleParsesDesignAndOldProjectLines() {
        BulkLogStyle.Parsed now =
            BulkLogStyle.parse("Design 13 — 37/100 \u2022 02:15");
        assertEquals(BulkLogStyle.Kind.RUN_PROGRESS, now.kind);
        assertEquals("Design 13", now.project);
        // Purani stored lines bhi styled rehti hain
        BulkLogStyle.Parsed old =
            BulkLogStyle.parse("Project 13 — 37/100 \u2022 02:15");
        assertEquals(BulkLogStyle.Kind.RUN_PROGRESS, old.kind);
    }

    // ------------------------------------------------------------ v166 final: Home rows

    @Test
    public void homeDeleteRowAndSidebarAllDesigns() throws Exception {
        String dash = findSource(DASH);
        // Home Delete & Folder row: SIRF text change — purana folder
        // icon/color/layout exact, kaam wahi Designs list
        int del = dash.indexOf("case BulkPanelSettings.ROW_PROJECTS:");
        int prev = dash.indexOf("case BulkPanelSettings.ROW_PREVIEW:");
        assertTrue(del >= 0 && prev > del);
        String delRow = dash.substring(del, prev);
        assertTrue(delRow.contains("R.drawable.ic_bulk_folder"));
        assertTrue(delRow.contains("BulkStrings.HOME_DELETE"));
        assertFalse(delRow.contains("ic_bulk_trash"));
        assertFalse(delRow.contains("BulkTheme.danger"));
        assertTrue(delRow.contains("BulkProjectsActivity.class"));
        assertEquals("Delete & Folder",
            BulkStrings.get(BulkStrings.HOME_DELETE, false));
        assertEquals("Delete & Folder",
            BulkStrings.get(BulkStrings.HOME_DELETE, true));
        // Home rows exactly 5 — All Designs Home par NAHI
        assertEquals(java.util.Arrays.asList(
                "add", "run", "projects", "preview"),
            BulkPanelSettings.parseOrder(null));
        assertFalse(dash.contains("ROW_ALL_DESIGNS"));
        String panel = findSource(
            "app/src/main/java/com/termux/app/BulkPanelSettings.java");
        assertFalse(panel.contains("ROW_ALL_DESIGNS"));
        assertFalse(panel.contains("all_designs"));
        // Sidebar v167: Home first option wapas; Add
        // Wallpapers / Projects drawer se khatam; All Designs
        // bhi hai; baqi tartib purani wali
        int drawerStart = dash.indexOf("// Nav rows (v167)");
        int drawerEnd = dash.indexOf("drawer.addView(contactAdminRow())");
        assertTrue(drawerStart >= 0 && drawerEnd > drawerStart);
        String drawer = dash.substring(drawerStart, drawerEnd);
        assertTrue(drawer.contains("BulkStrings.HOME)"));
        assertFalse(drawer.contains("BulkStrings.ADD_WALLPAPERS"));
        assertFalse(drawer.contains("BulkStrings.PROJECTS"));
        String[] order = {
            "BulkStrings.HOME", "BulkStrings.ALL_DESIGNS",
            "BulkStrings.NEW_PROJECT_ZIP",
            "BulkStrings.PREVIEW_READY", "BulkStrings.TERMINAL",
            "BulkStrings.EXIT_TERMINALS",
            "BulkStrings.PERMISSIONS", "BulkStrings.CONTROL_PANEL",
            "BulkStrings.MORE_SETTINGS", "BulkStrings.CHECK_FOR_UPDATES",
            "BulkStrings.ABOUT"};
        int at = -1;
        for (String marker : order) {
            int next = drawer.indexOf(marker);
            assertTrue(marker, next > at);
            at = next;
        }
        assertTrue(drawer.contains("BulkAllDesignsActivity.class"));
        assertEquals("All Designs", BulkStrings.get(BulkStrings.ALL_DESIGNS, false));
        assertEquals("New Design (ZIP)",
            BulkStrings.get(BulkStrings.NEW_PROJECT_ZIP, false));
    }


    @Test
    public void v167HomeTerminalRowGoneReadyTextSwipeDefaultOff() throws Exception {
        // Home Terminal row khatam — gol terminal button rehta hai
        assertFalse(BulkPanelSettings.DEFAULT_ORDER
            .contains(BulkPanelSettings.ROW_TERMINAL));
        String dash = findSource(DASH);
        assertTrue(dash.contains("badge.setOnClickListener(v -> openTerminal())"));
        // Ready Wallpapers easy text har jagah (ek hi string)
        assertEquals("Ready Wallpapers",
            BulkStrings.get(BulkStrings.PREVIEW_READY, false));
        assertEquals("Exit Terminal",
            BulkStrings.get(BulkStrings.EXIT_TERMINALS, false));
        // Swipe drawer default OFF + More Settings toggle
        assertTrue(dash.contains("BulkPanelSettings.swipeDrawer(this)"));
        assertTrue(dash.contains("dispatchTouchEvent"));
        String more = findSource(
            "app/src/main/java/com/termux/app/BulkMoreSettingsActivity.java");
        assertTrue(more.contains("BulkStrings.SWIPE_DRAWER"));
        assertTrue(more.contains("setSwipeDrawer"));
        String panel = findSource(
            "app/src/main/java/com/termux/app/BulkPanelSettings.java");
        assertTrue(panel.contains(
            "new Entry(PREFS, KEY_SWIPE_DRAWER, 'b', \"false\")"));
    }

    // ------------------------------------------------------------ v166 final: All Designs

    @Test
    public void allDesignsListGridToggleFullPreview() throws Exception {
        String src = findSource(
            "app/src/main/java/com/termux/app/BulkAllDesignsActivity.java");
        // Header + search preview wale alfaaz se; subtitle me
        // kul designs ki ginti ("28 designs - tap to open")
        assertTrue(src.contains("BulkStrings.ALL_DESIGNS_SUBTITLE"));
        assertTrue(src.contains("BulkStrings.ALL_DESIGNS_SEARCH"));
        assertEquals("%d designs - tap to open",
            BulkStrings.get(BulkStrings.ALL_DESIGNS_SUBTITLE, false));
        assertEquals("Design search karein...",
            BulkStrings.get(BulkStrings.ALL_DESIGNS_SEARCH, false));
        assertTrue(src.contains("BulkPreviewSource.matchesQuery"));
        // List/grid toggle pill (menu | grid icon), session-only
        // (persist nahi), default list
        assertTrue(src.contains("private static boolean sGridMode = false"));
        assertTrue(src.contains("sGridMode = grid"));
        assertTrue(src.contains("R.drawable.ic_bulk_menu"));
        assertTrue(src.contains("R.drawable.ic_bulk_grid"));
        assertTrue(src.contains("togglePill()"));
        assertFalse(src.contains("SharedPreferences"));
        // List rows Designs screen jaisi: thumb + naam + counts
        // + chevron
        assertTrue(src.contains("refreshList(designs)"));
        assertTrue(src.contains("BulkPreviewUi.dpView(this, p.number, 60)"));
        assertTrue(src.contains("BulkStrings.DESIGN_COUNTS_FMT"));
        assertEquals("Wallpapers: %d - Mockups: %d - Ready: %d",
            BulkStrings.get(BulkStrings.DESIGN_COUNTS_FMT, false));
        assertTrue(src.contains("R.drawable.ic_bulk_chevron"));
        // Grid 2-column cards (3 nahi), bari thumbnail DP wale
        // source se, "N mockups - N ready"
        assertTrue(src.contains("COLUMNS = 2"));
        assertFalse(src.contains("COLUMNS = 3"));
        assertTrue(src.contains("refreshGrid(designs)"));
        assertTrue(src.contains("BulkPreviewUi.loadBitmap"));
        assertTrue(src.contains("BulkStrings.MOCKUPS_READY_FMT"));
        assertEquals("%d mockups - %d ready",
            BulkStrings.get(BulkStrings.MOCKUPS_READY_FMT, false));
        assertTrue(src.contains("BulkProjects.outputCounts(number)"));
        assertTrue(src.contains("p.displayName()"));
        // Tap (list row ya grid card) = full preview, purana
        // preview popup nahi
        assertTrue(src.contains("showFullPreview(p)"));
        assertFalse(src.contains("BulkPreviewUi.showPopup"));
        // Full preview: dark, asal ratio FIT_CENTER (crop nahi),
        // "Design N" + Live wallpaper design + close (X) +
        // counts — SIRF show ke liye, koi Run button nahi
        assertTrue(src.contains("ImageView.ScaleType.FIT_CENTER"));
        assertTrue(src.contains("BulkStrings.LIVE_WALLPAPER_DESIGN"));
        assertEquals("Live wallpaper design",
            BulkStrings.get(BulkStrings.LIVE_WALLPAPER_DESIGN, false));
        assertTrue(src.contains("R.drawable.ic_bulk_close"));
        assertFalse(src.contains("RUN_DESIGN"));
        assertFalse(src.contains("Run Design"));
        assertFalse(src.contains("BulkRunHelper"));
        // Preview me empty designs dikhte hain — yahan
        // empty-hide NAHI hai
        assertFalse(src.contains("BulkEmptyProjects"));
        // Manifest me poora naam + CI check line
        String manifest = findSource("app/src/main/AndroidManifest.xml");
        assertTrue(manifest.contains(".app.BulkAllDesignsActivity"));
        assertTrue(manifest.contains("android:label=\"All Designs\""));
        // v166 base/installer icon+naam Mock Studio (download/
        // install screen par purana Termux Mod logo nahi)
        int appTag = manifest.indexOf("<application");
        String appHead = manifest.substring(appTag,
            manifest.indexOf(">", appTag));
        assertTrue(appHead.contains(
            "android:icon=\"@mipmap/ic_launcher_mockstudio\""));
        assertTrue(appHead.contains(
            "android:roundIcon=\"@mipmap/ic_launcher_mockstudio_round\""));
        assertTrue(appHead.contains(
            "android:label=\"@string/launcher_name_mock_studio\""));
        String workflow = findSource(".github/workflows/bulk-build.yml");
        assertTrue(workflow.contains("com.termux.app.BulkAllDesignsActivity"));
    }

    // ------------------------------------------------------------ v166 final: Add Wallpapers hub

    @Test
    public void addWallpapersHubShowMoreOptions() throws Exception {
        String src = findSource(
            "app/src/main/java/com/termux/app/BulkWallpapersActivity.java");
        // Add Wallpapers row hamesha visible — Show More se pehle,
        // mMoreBox ke bahar
        int addRow = src.indexOf("BulkStrings.ADD_WALLPAPERS), null,");
        int showMore = src.indexOf("body.addView(showMoreRow(), rowLp(12));");
        int moreBox = src.indexOf("mMoreBox = new LinearLayout(this);");
        assertTrue(addRow >= 0 && showMore > addRow && moreBox > showMore);
        // Duplicate Check + Preview Added Images mMoreBox ke andar
        String box = src.substring(moreBox, src.indexOf("applyShowMoreState();", moreBox));
        assertTrue(box.contains("BulkStrings.DUPLICATE_CHECK"));
        assertTrue(box.contains("BulkStrings.PREVIEW_ADDED"));
        assertTrue(box.contains("BulkDuplicatesActivity.class"));
        assertTrue(box.contains("BulkPreviewActivity.class"));
        // Default chhupa, tap toggle, label badalta hai (session)
        assertTrue(src.contains("private static boolean sShowMoreOptions = false"));
        assertTrue(src.contains("sShowMoreOptions = !sShowMoreOptions"));
        assertTrue(src.contains(
            "mMoreBox.setVisibility(sShowMoreOptions ? View.VISIBLE : View.GONE)"));
        assertTrue(src.contains("BulkStrings.SHOW_MORE_OPTIONS"));
        assertTrue(src.contains("BulkStrings.HIDE_OPTIONS"));
        assertEquals("Show More Options",
            BulkStrings.get(BulkStrings.SHOW_MORE_OPTIONS, false));
        assertEquals("Hide Options",
            BulkStrings.get(BulkStrings.HIDE_OPTIONS, false));
        // Subtitle Design wala
        assertEquals("Select design first, then pick images",
            BulkStrings.get(BulkStrings.ADD_WALLPAPERS_SUBTITLE, false));
        assertEquals("Pehle design select karo, phir images chuno",
            BulkStrings.get(BulkStrings.ADD_WALLPAPERS_SUBTITLE, true));
    }
}
