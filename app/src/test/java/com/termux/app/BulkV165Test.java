package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.zip.Inflater;

/**
 * Termux Mod v165 — teen tabdeeliyan:
 *  1. Launcher icons owner ki dusri AI wali ZIP
 *     (Launcher_Icons_Update) se: har preset ki apni
 *     background + foreground layers, adaptive XMLs unhi ko
 *     point karti hain, monochrome tag khatam. Do presets —
 *     Termux Mod (ic_launcher) or Termux Pro (ic_launcher_pro)
 *     — par halki safe-zone fix: artwork ~95% par markaz me,
 *     apna hi background chaaron konon tak phaila hua (koi
 *     kaali patti nahi, design wohi).
 *  2. DEFAULT identity ab Mock Studio hai: fresh install,
 *     invalid value ka fallback, or v165 upgrade ki one-time
 *     migration (apna alag flag, v163 wale ke baad chalta hai).
 *  3. Projects list order ki promotion had total >= 2: total
 *     theek 1 wala project (maslan P21 ki placeholder image)
 *     upar wale group me nahi jata.
 * Baqi sab v164 wala hi hai.
 */
public class BulkV165Test {

    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
    private static final String PANEL_SETTINGS =
        "app/src/main/java/com/termux/app/BulkPanelSettings.java";
    private static final String RECEIVER =
        "app/src/main/java/com/termux/app/BulkIconReconcileReceiver.java";
    private static final String MANIFEST = "app/src/main/AndroidManifest.xml";
    private static final String RES = "app/src/main/res";

    private static final String[] STEMS = {
        "ic_launcher_wallframe", "ic_launcher_mockstudio",
        "ic_launcher_framelab", "ic_launcher", "ic_launcher_pro",
        "ic_launcher_mehar", "ic_launcher_adnanx"};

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

    private static int[] pngSize(File f) throws Exception {
        assertNotNull("PNG missing", f);
        byte[] d = Files.readAllBytes(f.toPath());
        assertTrue(d.length > 24 && (d[0] & 0xFF) == 0x89 && d[1] == 'P');
        int w = ((d[16] & 0xFF) << 24) | ((d[17] & 0xFF) << 16)
            | ((d[18] & 0xFF) << 8) | (d[19] & 0xFF);
        int h = ((d[20] & 0xFF) << 24) | ((d[21] & 0xFF) << 16)
            | ((d[22] & 0xFF) << 8) | (d[23] & 0xFF);
        return new int[]{w, h};
    }

    // ------------------------------------------------------------ version

    @Test
    public void versionIs165() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 165"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
    }

    // ------------------------------------------------------------ default = Mock Studio

    @Test
    public void defaultIconIsMockStudio() {
        assertEquals("mockstudio", BulkPanelSettings.DEFAULT_ICON);
        assertEquals(BulkPanelSettings.ICON_MOCKSTUDIO, BulkPanelSettings.DEFAULT_ICON);
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId(null));
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId("bogus"));
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId("glyph"));
        assertEquals("mockstudio", BulkPanelSettings.effectiveIconId(null, false));
        assertEquals("mockstudio", BulkPanelSettings.effectiveIconId("pro", false));
        // Explicit pasand mehfooz rehti hai
        assertEquals("wallframe", BulkPanelSettings.effectiveIconId("wallframe", true));
        assertEquals("pro", BulkPanelSettings.effectiveIconId("pro", true));
        assertEquals(1, BulkPanelSettings.iconIndex("bogus"));
        Map<String, String> d = BulkPanelSettings.factoryDefaults();
        assertEquals("s:mockstudio", d.get("bulk_mockup|panel_icon"));
        assertEquals("b:false", d.get("bulk_mockup|panel_icon_v165_reset"));
    }

    @Test
    public void v165UpgradeMigrationResetsToMockStudioOnce() throws Exception {
        // Migration baqi ho to stored/explicit jo bhi ho -> Mock Studio
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV165Upgrade("wallframe", true, false));
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV165Upgrade("pro", true, false));
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV165Upgrade(null, false, false));
        // Migration ke baad aam rule: explicit pasand mehfooz
        assertEquals("pro", BulkPanelSettings.iconAfterV165Upgrade("pro", true, true));
        assertEquals("wallframe", BulkPanelSettings.iconAfterV165Upgrade("wallframe", true, true));
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV165Upgrade("pro", false, true));
        // Wiring: alag flag + receiver v163 ke BAAD v165 chalata hai
        String ps = findSource(PANEL_SETTINGS);
        assertNotNull(ps);
        assertTrue(ps.contains("KEY_ICON_V165_RESET = \"panel_icon_v165_reset\""));
        assertTrue(ps.contains("applyV165IconMigration"));
        String receiver = findSource(RECEIVER);
        assertNotNull(receiver);
        assertTrue(receiver.contains("applyV165IconMigration"));
        assertTrue(receiver.indexOf("applyV163IconMigration")
            < receiver.indexOf("applyV165IconMigration"));
    }

    @Test
    public void manifestDefaultEnabledAliasIsMockStudio() throws Exception {
        String m = findSource(MANIFEST);
        assertNotNull(m);
        String[][] aliases = {
            {".app.BulkIconWallFrame", "false"},
            {".app.BulkIconMockStudio", "true"},
            {".app.BulkIconFrameLab", "false"},
            {".app.BulkIconTermuxMod", "false"},
            {".app.BulkIconTermuxPro", "false"},
            {".app.BulkIconMeharDesign", "false"},
            {".app.BulkIconAdnanXDesigns", "false"},
        };
        for (String[] a : aliases) {
            int i = m.indexOf("android:name=\"" + a[0] + "\"");
            assertTrue("alias missing: " + a[0], i >= 0);
            String block = m.substring(i, m.indexOf("</activity-alias>", i));
            assertTrue(a[0] + " enabled=" + a[1],
                block.contains("android:enabled=\"" + a[1] + "\""));
        }
    }

    // ------------------------------------------------------------ ZIP icon resources

    @Test
    public void zipIconResourcesCompleteWithOwnBackgrounds() throws Exception {
        String[] dens = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        int[] legacy = {48, 72, 96, 144, 192};
        int[] adapt = {108, 162, 216, 324, 432};
        for (String stem : STEMS) {
            for (int d = 0; d < dens.length; d++) {
                String dir = RES + "/mipmap-" + dens[d] + "/";
                int[] l = pngSize(findFile(dir + stem + ".png"));
                assertEquals(legacy[d], l[0]); assertEquals(legacy[d], l[1]);
                int[] r = pngSize(findFile(dir + stem + "_round.png"));
                assertEquals(legacy[d], r[0]); assertEquals(legacy[d], r[1]);
                int[] b = pngSize(findFile(dir + stem + "_background.png"));
                assertEquals(adapt[d], b[0]); assertEquals(adapt[d], b[1]);
                int[] f = pngSize(findFile(dir + stem + "_foreground.png"));
                assertEquals(adapt[d], f[0]); assertEquals(adapt[d], f[1]);
            }
            for (String suffix : new String[]{"", "_round"}) {
                String xml = findSource(RES + "/mipmap-anydpi-v26/" + stem + suffix + ".xml");
                assertNotNull(xml);
                assertTrue(xml.contains("@mipmap/" + stem + "_background"));
                assertTrue(xml.contains("@mipmap/" + stem + "_foreground"));
                assertFalse(xml.contains("@color/ic_launcher_background"));
                assertFalse(xml.contains("monochrome"));
            }
        }
    }

    // ------------------------------------------------------------ two fixed presets: safe zone

    /**
     * Termux Mod / Termux Pro ki foreground (xxxhdpi, 432) ke
     * ghair-transparent hisse ka bounding box: ZIP asal bbox ko
     * markaz ke gird 95% par kichne se jo hona chahiye, usi ke
     * aas paas (±3px). Is se saabit hota hai ke artwork kinaron
     * se andar aaya hai or konon me kuch nahi hai.
     * ZIP asal: Mod x[102,329] y[123,323]; Pro x[94,334] y[106,295].
     * 95% ke baad: Mod x[108,324] y[128,318]; Pro x[100,328] y[112,291].
     */
    @Test
    public void fixedPresetsForegroundsArePulledIntoSafeZone() throws Exception {
        assertFgBBox("ic_launcher", 108, 324, 128, 318);
        assertFgBBox("ic_launcher_pro", 100, 328, 112, 291);
    }

    private static void assertFgBBox(String stem, int x0, int x1, int y0, int y1)
            throws Exception {
        File f = findFile(RES + "/mipmap-xxxhdpi/" + stem + "_foreground.png");
        assertNotNull(f);
        int[][] alpha = decodeAlpha(f);
        int h = alpha.length, w = alpha[0].length;
        int minX = w, maxX = -1, minY = h, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (alpha[y][x] > 10) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        assertTrue(stem + ": foreground khaali hai", maxX >= 0);
        assertTrue(stem + " minX=" + minX, Math.abs(minX - x0) <= 3);
        assertTrue(stem + " maxX=" + maxX, Math.abs(maxX - x1) <= 3);
        assertTrue(stem + " minY=" + minY, Math.abs(minY - y0) <= 3);
        assertTrue(stem + " maxY=" + maxY, Math.abs(maxY - y1) <= 3);
        // Konon me lazmi shaffaf (safe zone)
        int n = Math.max(2, w / 20);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                assertEquals(stem + " top-left corner", 0, alpha[y][x]);
                assertEquals(stem + " top-right corner", 0, alpha[y][w - 1 - x]);
                assertEquals(stem + " bottom-left corner", 0, alpha[h - 1 - y][x]);
                assertEquals(stem + " bottom-right corner", 0, alpha[h - 1 - y][w - 1 - x]);
            }
        }
    }

    // ------------------------------------------------------------ run picker visibility (fix #2, corrected)

    private static BulkProjects.ProjectInfo proj(int n) {
        return new BulkProjects.ProjectInfo(n, "Project " + n, null, null, null, false);
    }

    @Test
    public void runPickerSheetListsOnlyExactlyOneItemProjects() {
        java.util.List<BulkProjects.ProjectInfo> all = java.util.Arrays.asList(
            proj(1), proj(3), proj(7), proj(21), proj(22));
        java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        counts.put(1, 5); counts.put(3, 2); counts.put(7, 0);
        counts.put(21, 1); counts.put(22, 1);
        java.util.List<BulkProjects.ProjectInfo> t =
            BulkProjects.filterRunPickerToggleable(all, counts);
        assertEquals(2, t.size());
        assertEquals(21, t.get(0).number);
        assertEquals(22, t.get(1).number);
    }

    @Test
    public void runPickerHiddenOffProjectExcludedAndAutoReenableAtTwo() {
        java.util.List<BulkProjects.ProjectInfo> runnable = java.util.Arrays.asList(
            proj(1), proj(21));
        java.util.Set<Integer> hidden = BulkProjects.parseRunPickerHidden("21");
        // OFF kiya hua 1-item project picker se bahar
        java.util.List<BulkProjects.ProjectInfo> vis =
            BulkProjects.filterRunPickerVisible(runnable, hidden);
        assertEquals(1, vis.size());
        assertEquals(1, vis.get(0).number);
        // Ginti 1 par auto-enable NAHI hota
        java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        counts.put(21, 1);
        assertTrue(BulkProjects.clearAutoEnabledHidden(hidden, counts).contains(21));
        // Ginti 2+ par OFF khud saaf — project picker me wapas
        counts.put(21, 2);
        java.util.Set<Integer> cleared = BulkProjects.clearAutoEnabledHidden(hidden, counts);
        assertFalse(cleared.contains(21));
        vis = BulkProjects.filterRunPickerVisible(runnable, cleared);
        assertEquals(2, vis.size());
        // CSV round-trip (persistence format)
        assertEquals("3,21", BulkProjects.runPickerHiddenCsv(
            BulkProjects.parseRunPickerHidden("21, 3, bogus, 0")));
        assertTrue(BulkProjects.parseRunPickerHidden("").isEmpty());
        assertTrue(BulkProjects.parseRunPickerHidden(null).isEmpty());
    }

    @Test
    public void runPickerWiringPresent() throws Exception {
        String dash = findSource(DASH);
        assertNotNull(dash);
        assertTrue(dash.contains("showRunPickerSheet"));
        assertTrue(dash.contains("filterRunPickerToggleable"));
        assertTrue(dash.contains("filterRunPickerVisible"));
        assertTrue(dash.contains("clearAutoEnabledHidden"));
        // v168 (Adnan screenshot): Run Settings row List Settings
        // sheet ke upar wapas hai — tap par Run Settings khulta
        // hai, band hone par LIVE WALLPAPER section refresh.
        assertTrue(dash.contains("BulkRunHelper.showRunSettings(this,"));
        String ps = findSource(PANEL_SETTINGS);
        assertTrue(ps.contains("KEY_RUN_PICKER_HIDDEN = \"run_picker_hidden\""));
        assertTrue(ps.contains("setRunPickerProjectHidden"));
    }

    // ------------------------------------------------------------ list order threshold >= 2

    private static void assertOrder(int[] expected, int[] numbers, int[] totals) {
        int[] got = BulkProjects.orderNumbersByContent(numbers, totals);
        assertEquals("order length", expected.length, got.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals("position " + i, expected[i], got[i]);
        }
    }

    @Test
    public void listOrderPromotionNeedsTotalAtLeastTwo() {
        // Owner ka asal case: P21 me sirf 1 placeholder image —
        // woh promote NAHI hota, apni number jagah (21) par rehta
        // hai; total 2 wala P3 or total 5 wala P1 upar ate hain
        assertOrder(new int[]{1, 3, 7, 21},
            new int[]{21, 3, 7, 1},
            new int[]{1, 2, 0, 5});
        // Theek 1 vs theek 2 ki sarhad
        assertOrder(new int[]{22, 21},
            new int[]{21, 22},
            new int[]{1, 2});
        assertOrder(new int[]{21, 22},
            new int[]{21, 22},
            new int[]{1, 0});
        assertOrder(new int[]{21, 22},
            new int[]{22, 21},
            new int[]{0, 1});
        // 2+ wale sab promote — aam sequence
        assertOrder(new int[]{2, 4, 1, 3},
            new int[]{1, 2, 3, 4},
            new int[]{0, 2, 1, 3});
    }

    // ------------------------------------------------------------ PNG alpha decode

    /** RGBA PNG (8-bit, non-interlaced) ka alpha plane (BulkV164Test wali tarz). */
    private static int[][] decodeAlpha(File f) throws Exception {
        byte[] d = Files.readAllBytes(f.toPath());
        assertTrue("PNG signature ghalat: " + f, d.length > 8
            && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G');
        int w = 0, h = 0, bitDepth = 0, colorType = 0, interlace = 0;
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        int i = 8;
        while (i + 12 <= d.length) {
            int len = ((d[i] & 0xFF) << 24) | ((d[i + 1] & 0xFF) << 16)
                | ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            String type = new String(d, i + 4, 4, StandardCharsets.US_ASCII);
            if (type.equals("IHDR")) {
                w = ((d[i + 8] & 0xFF) << 24) | ((d[i + 9] & 0xFF) << 16)
                    | ((d[i + 10] & 0xFF) << 8) | (d[i + 11] & 0xFF);
                h = ((d[i + 12] & 0xFF) << 24) | ((d[i + 13] & 0xFF) << 16)
                    | ((d[i + 14] & 0xFF) << 8) | (d[i + 15] & 0xFF);
                bitDepth = d[i + 16] & 0xFF;
                colorType = d[i + 17] & 0xFF;
                interlace = d[i + 20] & 0xFF;
            } else if (type.equals("IDAT")) {
                idat.write(d, i + 8, len);
            } else if (type.equals("IEND")) {
                break;
            }
            i += 12 + len;
        }
        assertEquals("sirf 8-bit PNG: " + f, 8, bitDepth);
        assertEquals("interlaced PNG nahi chalega: " + f, 0, interlace);
        assertEquals("foreground RGBA hona chahiye: " + f, 6, colorType);
        int ch = 4;
        Inflater inf = new Inflater();
        inf.setInput(idat.toByteArray());
        int rowBytes = w * ch;
        byte[] raw = new byte[h * (rowBytes + 1)];
        int off = 0;
        while (off < raw.length) {
            int got = inf.inflate(raw, off, raw.length - off);
            if (got == 0) break;
            off += got;
        }
        inf.end();
        assertEquals("IDAT adhoora: " + f, raw.length, off);
        int[][] alpha = new int[h][w];
        byte[] prev = new byte[rowBytes];
        for (int y = 0; y < h; y++) {
            int ro = y * (rowBytes + 1);
            int filter = raw[ro] & 0xFF;
            byte[] cur = new byte[rowBytes];
            for (int x = 0; x < rowBytes; x++) {
                int a = x >= ch ? cur[x - ch] & 0xFF : 0;
                int b = prev[x] & 0xFF;
                int c = x >= ch ? prev[x - ch] & 0xFF : 0;
                int v = raw[ro + 1 + x] & 0xFF;
                switch (filter) {
                    case 0: break;
                    case 1: v = (v + a) & 0xFF; break;
                    case 2: v = (v + b) & 0xFF; break;
                    case 3: v = (v + (a + b) / 2) & 0xFF; break;
                    case 4: v = (v + paeth(a, b, c)) & 0xFF; break;
                    default: fail("PNG filter " + filter + ": " + f);
                }
                cur[x] = (byte) v;
            }
            for (int x = 0; x < w; x++) alpha[y][x] = cur[x * ch + 3] & 0xFF;
            prev = cur;
        }
        return alpha;
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
        if (pa <= pb && pa <= pc) return a;
        if (pb <= pc) return b;
        return c;
    }
}
