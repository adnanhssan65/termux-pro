package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Termux Mod v166 (feature D) — Favorites + drag sort:
 *  1. BulkFavorites agreed API (isFavorite / toggle /
 *     applyOrder / saveCustomOrder), bulk_mockup prefs me
 *     CSV persistence (run_picker_hidden wala pattern).
 *  2. Projects screen: FAVORITES section hamesha upar,
 *     ALL PROJECTS neeche (favorites dobara nahi), row star
 *     toggle, drag handle se sort persisted. ALL group me
 *     v165 promotion (total >= 2) stable barqarar.
 *  3. Quick Run picker + baqi selection screens par wahi
 *     tartib; v165 List Settings hide rule pehle lagta hai.
 *  4. Top card numbers-only premium (naam + counts +
 *     star, koi image nahi) purani status strip ki jagah;
 *     empty (0/0/0) projects default hidden (favorites
 *     hamesha visible), neeche "Show All Projects" row
 *     (session toggle).
 */
public class BulkV166ProjectsTest {

    private static final String FAVORITES =
        "app/src/main/java/com/termux/app/BulkFavorites.java";
    private static final String PROJECTS_ACT =
        "app/src/main/java/com/termux/app/BulkProjectsActivity.java";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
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
        assertNotNull("source missing: " + relative, f);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static List<Integer> nums(int... values) {
        List<Integer> out = new ArrayList<>();
        for (int v : values) out.add(v);
        return out;
    }

    private static Set<Integer> set(int... values) {
        Set<Integer> out = new HashSet<>();
        for (int v : values) out.add(v);
        return out;
    }

    // ------------------------------------------------------------ agreed API

    @Test
    public void agreedApiSignaturesExist() throws Exception {
        Method isFav = BulkFavorites.class.getMethod(
            "isFavorite", android.content.Context.class, int.class);
        assertEquals(boolean.class, isFav.getReturnType());
        assertTrue(Modifier.isStatic(isFav.getModifiers()));
        Method toggle = BulkFavorites.class.getMethod(
            "toggle", android.content.Context.class, int.class);
        assertEquals(void.class, toggle.getReturnType());
        assertTrue(Modifier.isStatic(toggle.getModifiers()));
        Method apply = BulkFavorites.class.getMethod(
            "applyOrder", android.content.Context.class, List.class);
        assertEquals(List.class, apply.getReturnType());
        assertTrue(Modifier.isStatic(apply.getModifiers()));
        Method save = BulkFavorites.class.getMethod(
            "saveCustomOrder", android.content.Context.class, List.class);
        assertEquals(void.class, save.getReturnType());
        assertTrue(Modifier.isStatic(save.getModifiers()));
    }

    @Test
    public void persistenceKeysAndPrefsFile() throws Exception {
        assertEquals("projects_favorites", BulkFavorites.KEY_FAVORITES);
        assertEquals("projects_custom_order", BulkFavorites.KEY_CUSTOM_ORDER);
        // Wahi prefs file jo run_picker_hidden istemal karta hai
        String src = findSource(FAVORITES);
        assertTrue(src.contains("BulkPanelSettings.PREFS"));
        assertEquals("bulk_mockup", BulkPanelSettings.PREFS);
        assertEquals("run_picker_hidden", BulkPanelSettings.KEY_RUN_PICKER_HIDDEN);
    }

    @Test
    public void nullContextIsSafeDefault() {
        assertFalse(BulkFavorites.isFavorite(null, 1));
        BulkFavorites.toggle(null, 1); // throw nahi karta
        BulkFavorites.saveCustomOrder(null, nums(3, 1)); // throw nahi karta
        assertEquals(nums(1, 2, 3),
            BulkFavorites.applyOrder(null, nums(3, 1, 2)));
    }

    // ------------------------------------------------------------ order core

    @Test
    public void defaultIsNumericOrder() {
        assertEquals(nums(1, 2, 3, 14, 26),
            BulkFavorites.order(nums(26, 3, 1, 14, 2), set(), nums()));
        assertEquals(nums(1, 2, 3),
            BulkFavorites.order(nums(3, 2, 1), null, null));
    }

    @Test
    public void favoritesFirstNumericWithoutCustomOrder() {
        // Preview wali halat: 1, 26, 14 favorites upar,
        // baqi neeche — dono number tartib se
        assertEquals(nums(1, 14, 26, 2, 3),
            BulkFavorites.order(nums(1, 2, 3, 14, 26), set(1, 26, 14), nums()));
    }

    @Test
    public void customOrderInsideBothGroups() {
        // Drag tartib: favorites 26,1,14 — baqi 3,2
        assertEquals(nums(26, 1, 14, 3, 2),
            BulkFavorites.order(nums(1, 2, 3, 14, 26), set(1, 26, 14),
                nums(26, 1, 14, 3, 2)));
        // Custom tartib me favorite neeche likha ho tab bhi
        // favorites group pehle ata hai
        assertEquals(nums(14, 1, 2, 3),
            BulkFavorites.order(nums(1, 2, 3, 14), set(1, 14),
                nums(2, 14, 3, 1)));
    }

    @Test
    public void unknownProjectsNumericAtGroupEnd() {
        // Naya project 30 (custom me nahi) ALL ke aakhir me;
        // naya favorite 9 favorites ke aakhir me, magar phir
        // bhi tamam ALL se upar (hamesha upar wala rule)
        assertEquals(nums(26, 1, 9, 3, 2, 30),
            BulkFavorites.order(nums(1, 2, 3, 9, 26, 30), set(26, 1, 9),
                nums(26, 1, 3, 2)));
    }

    @Test
    public void staleAndDuplicateAndInvalidSafe() {
        // Custom/favorites me delete ho chuka 99 ignore;
        // duplicate ek dafa; number <= 0 sab se aakhir
        assertEquals(nums(2, 1, 3, 0, -1),
            BulkFavorites.order(nums(3, 1, 2, 2, 0, -1), set(2, 99),
                nums(99, 2, 1)));
        assertTrue(BulkFavorites.order(null, set(1), nums(1)).isEmpty());
        assertTrue(BulkFavorites.order(nums(), set(), nums()).isEmpty());
    }

    @Test
    public void orderDoesNotMutateInputs() {
        List<Integer> in = nums(3, 1, 2);
        List<Integer> custom = nums(2, 3, 1);
        BulkFavorites.order(in, set(2), custom);
        assertEquals(nums(3, 1, 2), in);
        assertEquals(nums(2, 3, 1), custom);
    }

    // ------------------------------------------------------------ CSV

    @Test
    public void csvRoundTripAndJunkSafe() {
        assertEquals("26,1,14", BulkFavorites.toCsv(nums(26, 1, 14)));
        assertEquals(nums(26, 1, 14), BulkFavorites.parseCsv("26,1,14"));
        assertEquals("", BulkFavorites.toCsv(null));
        assertEquals("", BulkFavorites.toCsv(nums()));
        assertEquals("1,2", BulkFavorites.toCsv(nums(1, 0, -3, 1, 2)));
        assertTrue(BulkFavorites.parseCsv(null).isEmpty());
        assertTrue(BulkFavorites.parseCsv("").isEmpty());
        assertEquals(nums(1, 26, 14),
            BulkFavorites.parseCsv(" 1, 26,,x,-3,14,1 "));
    }

    // ------------------------------------------------------------ promotion stable

    @Test
    public void promoteStableKeepsCustomInsideGroups() {
        // ALL group custom tartib 5,2,9,3 — totals: 5 khaali,
        // 2 total theek 1 (promote NAHI, v165 rule), 9 or 3
        // total >= 2 pehle magar apni custom tartib (9 phir 3)
        assertEquals(nums(9, 3, 5, 2),
            BulkFavorites.promoteStable(
                nums(5, 2, 9, 3), new int[]{0, 1, 6, 2}));
        // Koi promote na ho to tartib waisi ki waisi
        assertEquals(nums(5, 2, 9),
            BulkFavorites.promoteStable(
                nums(5, 2, 9), new int[]{0, 1, 0}));
        assertTrue(BulkFavorites.promoteStable(null, null).isEmpty());
    }

    @Test
    public void promoteStableMatchesV165OnNumericInput() {
        // Number tartib par natija purane
        // orderNumbersByContent jaisa hi hona chahiye
        List<Integer> numbers = nums(1, 2, 3, 14, 21, 26);
        int[] totals = {0, 6, 0, 8, 1, 4};
        int[] old = BulkProjects.orderNumbersByContent(
            new int[]{1, 2, 3, 14, 21, 26}, totals);
        List<Integer> oldList = new ArrayList<>();
        for (int n : old) oldList.add(n);
        assertEquals(oldList,
            BulkFavorites.promoteStable(numbers, totals));
    }

    // ------------------------------------------------------------ drag drop index

    @Test
    public void insertionIndexFromCenters() {
        List<Float> centers = Arrays.asList(50f, 150f, 250f);
        assertEquals(0, BulkFavorites.insertionIndex(centers, 10f));
        assertEquals(1, BulkFavorites.insertionIndex(centers, 100f));
        assertEquals(2, BulkFavorites.insertionIndex(centers, 200f));
        assertEquals(3, BulkFavorites.insertionIndex(centers, 999f));
        assertEquals(0, BulkFavorites.insertionIndex(
            Collections.<Float>emptyList(), 100f));
        assertEquals(0, BulkFavorites.insertionIndex(null, 100f));
    }

    // ------------------------------------------------------------ reorderProjects

    @Test
    public void reorderProjectsNullContextNumericInvalidLast() {
        List<BulkProjects.ProjectInfo> in = Arrays.asList(
            new BulkProjects.ProjectInfo(3, "Project 3", null, null, null, true),
            new BulkProjects.ProjectInfo(-1, "?", null, null, null, false),
            new BulkProjects.ProjectInfo(1, "Project 1", null, null, null, true));
        List<BulkProjects.ProjectInfo> out =
            BulkFavorites.reorderProjects(null, in);
        assertEquals(3, out.size());
        assertEquals(1, out.get(0).number);
        assertEquals(3, out.get(1).number);
        assertEquals(-1, out.get(2).number);
        assertTrue(BulkFavorites.reorderProjects(null, null).isEmpty());
    }

    // ------------------------------------------------------------ screen wiring

    @Test
    public void projectsScreenSectionsStarAndDrag() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertTrue(src.contains("BulkStrings.FAVORITES_HEADER"));
        assertTrue(src.contains("BulkStrings.ALL_PROJECTS_HEADER"));
        assertTrue(src.contains("BulkFavorites.toggle(this, p.number)"));
        assertTrue(src.contains("BulkFavorites.isFavorite(this, p.number)"));
        assertTrue(src.contains("BulkFavorites.saveCustomOrder(this, whole)"));
        assertTrue(src.contains("BulkFavorites.applyOrder(this, numbers)"));
        // Search ke doran drag band (aadhi list save na ho)
        assertTrue(src.contains("mDragEnabled = !searching"));
    }

    @Test
    public void numbersOnlyPremiumCardNoImages() throws Exception {
        // Owner design: top card numbers-only — naam +
        // Wallpapers/Mockups/Ready counts + star badge.
        // Koi mockup image row nahi, blurred bg nahi.
        // Purani status strip shell me nahi rehti.
        String src = findSource(PROJECTS_ACT);
        assertTrue(src.contains("premiumCard(cardProject)"));
        assertTrue(src.contains("statBox(w, \"WALLPAPERS\")"));
        assertTrue(src.contains("statBox(m, \"MOCKUPS\")"));
        assertTrue(src.contains("statBox(r, \"READY\")"));
        assertTrue(src.contains("BulkStrings.LAST_SELECTED_PROJECT"));
        assertFalse(src.contains("root.addView(buildStatusStrip())"));
        // Card wala hissa image load nahi karta
        int cardStart = src.indexOf("private View premiumCard");
        int cardEnd = src.indexOf("private LinearLayout.LayoutParams statLp");
        assertTrue(cardStart >= 0 && cardEnd > cardStart);
        String card = src.substring(cardStart, cardEnd);
        assertFalse(card.contains("loadBitmap"));
        assertFalse(card.contains("dpView"));
        assertFalse(card.contains("ImageView"));
    }

    @Test
    public void emptyProjectsHiddenFavoritesAlwaysVisible() {
        // 2 or 3 empty (0/0/0) — 3 favorite hai is liye
        // dikhta hai, 2 chhupa rehta hai; showAll par sab
        List<Integer> numbers = nums(1, 2, 3, 4);
        int[] totals = {6, 0, 0, 1};
        assertEquals(nums(1, 3, 4),
            BulkFavorites.visibleNumbers(numbers, set(3), totals, false));
        assertEquals(nums(1, 2, 3, 4),
            BulkFavorites.visibleNumbers(numbers, set(3), totals, true));
        // Koi favorite na ho to empty sab chhupe
        assertEquals(nums(1, 4),
            BulkFavorites.visibleNumbers(numbers, set(), totals, false));
        assertTrue(BulkFavorites.visibleNumbers(null, set(), null, false)
            .isEmpty());
    }

    @Test
    public void showAllRowWiring() throws Exception {
        String src = findSource(PROJECTS_ACT);
        assertTrue(src.contains("showAllRow()"));
        assertTrue(src.contains("BulkStrings.SHOW_ALL_PROJECTS"));
        assertTrue(src.contains("BulkStrings.HIDE_EMPTY_PROJECTS"));
        assertTrue(src.contains("R.drawable.ic_bulk_eye"));
        // Session toggle (persist nahi)
        assertTrue(src.contains("private static boolean sShowAllEmpty"));
        String strings = findSource(STRINGS);
        assertTrue(strings.contains("Show All Projects"));
        assertTrue(strings.contains("Hide Empty Projects"));
        assertTrue(strings.contains("Last selected project"));
    }

    @Test
    public void quickRunHideRuleBeforeFavoritesOrder() throws Exception {
        String src = findSource(DASH);
        int hide = src.indexOf("BulkProjects.filterRunPickerVisible(");
        int order = src.indexOf("BulkFavorites.reorderProjects(this,");
        assertTrue(hide >= 0 && order >= 0);
        // Tartib hide-filter ke NATIJE par lagti hai:
        // reorderProjects(filterRunPickerVisible(...))
        assertTrue(order < hide);
        assertTrue(src.contains("clearAutoEnabledHidden"));
    }

    @Test
    public void sectionHeaderStringsExact() throws Exception {
        String src = findSource(STRINGS);
        assertTrue(src.contains("FAVORITES — HAMESHA UPAR"));
        assertTrue(src.contains("ALL PROJECTS — DRAG KARKE SORT KAREIN"));
    }
}
