package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Termux Mod v163 — Launcher identity wali tabdeeliyan:
 *  1. Control Panel ke "Launcher Name & Icon" presets: purane 4
 *     generic options (Termux Mod, Bulk Mockup, Mockup Studio,
 *     Termux Pro) ki jagah owner ke 7 asal logos wale presets,
 *     is order me: Wall Frame, Mock Studio, FrameLab, Termux
 *     Mod, Termux Pro, Mehar Design, Adnan x Designs. Har alias
 *     ka apna icon resource set (legacy + round + adaptive
 *     foreground, tamam densities).
 *  2. DEFAULT ab Wall Frame hai (owner ka hukm): fresh install
 *     Wall Frame se shuru; v163 upgrade par one-time migration
 *     selection ko Wall Frame par reset karti hai (baad me user
 *     jo chune wahi rehta hai); invalid/removed stored value ka
 *     fallback bhi Wall Frame. Khatam shuda "glyph"/"light"
 *     selection sanitize hokar Wall Frame par girti hai, or
 *     update ke baad BulkIconReconcileReceiver migration +
 *     aliases laga deta hai — missing-icon state mumkin nahi.
 *  3. Home header sync: dashboard ka bara title or Control Panel
 *     ke header subtitle — dono mojooda Launcher selection ke
 *     naam se bante hain (naam ka wahid source
 *     BulkStrings.iconNameKey). (Hero icon v163 me preset logo
 *     tha, v164 me owner ke hukm par wapas purana monitor line
 *     icon hai — BulkV164Test dekho.) Slogan, footer credit,
 *     themes or baqi screens bilkul waisi hi.
 *  4. Previews (owner addition #2): har bundled project 1..24
 *     ki preview lazmi dikhe. Asal wajah: install par ZIP ke raw
 *     template (P1/P3/P4/P6/P7/P11/P12/P13/P21 ke khaali frame)
 *     se bani saved preview asal preview par hamesha haavi thi,
 *     or REAL decode fail par BUNDLED fallback list me hi nahi
 *     tha. Fix: template-seed bundled range me band, loadOrder
 *     me REAL ke baad BUNDLED fallback, upgrade par one-time
 *     saved-preview safai. Har project ki preview asset ki
 *     maujoodgi + decode is test me assert hoti hai.
 *  5. Projects list order (owner addition #3): jin projects me
 *     kuch para ho (card wali Wallpapers + Mockups + Ready
 *     ginti > 0) woh list me sab se upar, apas me number
 *     tartib se; khaali neeche apni sequence me. Har refresh
 *     par dobara tartib; search ordered list par hi lagta hai.
 *  6. Status boxes redesign (owner addition #4): premium dark
 *     card (charcoal gradient + theme-accent glow + grain +
 *     glossy edge + soft shadow, BulkPremiumBoxDrawable), text
 *     tartib wahi (naam upar, bara Ready number accent me), or
 *     ADAPTIVE sizing — 1 box full-width, 2 half, 3–4 compact
 *     row, zyada par 4 visible + swipe. Tap rawaiya waisa hi.
 * Baqi sab v162 wala hi hai.
 */
public class BulkV163Test {

    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
    private static final String MANIFEST = "app/src/main/AndroidManifest.xml";
    private static final String PANEL_SETTINGS =
        "app/src/main/java/com/termux/app/BulkPanelSettings.java";
    private static final String CONTROL_PANEL =
        "app/src/main/java/com/termux/app/BulkControlPanelActivity.java";
    private static final String RECEIVER =
        "app/src/main/java/com/termux/app/BulkIconReconcileReceiver.java";
    private static final String STRINGS_XML =
        "app/src/main/res/values/strings.xml";
    private static final String RES = "app/src/main/res";
    private static final String BULK_STRINGS =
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

    private static File resFile(String relative) {
        File f = findFile(RES + "/" + relative);
        assertNotNull("resource missing: " + relative, f);
        return f;
    }

    /** PNG ke IHDR se width/height (bytes 16..23, big-endian). */
    private static int[] pngSize(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        assertTrue(b.length > 24);
        assertEquals((byte) 0x89, b[0]);
        assertEquals((byte) 'P', b[1]);
        int w = ((b[16] & 0xFF) << 24) | ((b[17] & 0xFF) << 16)
            | ((b[18] & 0xFF) << 8) | (b[19] & 0xFF);
        int h = ((b[20] & 0xFF) << 24) | ((b[21] & 0xFF) << 16)
            | ((b[22] & 0xFF) << 8) | (b[23] & 0xFF);
        return new int[]{w, h};
    }

    // ------------------------------------------------------------ version

    @Test
    public void versionIs163() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 165"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
    }

    // ------------------------------------------------------------ 7 presets (pure)

    @Test
    public void sevenPresetsInPopupOrder() {
        assertEquals(
            Arrays.asList("wallframe", "mockstudio", "framelab", "tile",
                "pro", "mehar", "adnanx"),
            BulkPanelSettings.ICON_IDS);
        // v163: default Wall Frame tha; v165: default Mock Studio
        // hai (popup order waisa hi hai)
        assertEquals("mockstudio", BulkPanelSettings.DEFAULT_ICON);
        assertEquals(BulkPanelSettings.ICON_MOCKSTUDIO, BulkPanelSettings.DEFAULT_ICON);
    }

    @Test
    public void aliasTableMatchesIdsAndManifestNames() {
        assertEquals(7, BulkPanelSettings.ICON_ALIASES.length);
        assertEquals(BulkPanelSettings.ICON_IDS.size(),
            BulkPanelSettings.ICON_ALIASES.length);
        assertEquals("com.termux.app.BulkIconWallFrame", BulkPanelSettings.ICON_ALIASES[0]);
        assertEquals("com.termux.app.BulkIconMockStudio", BulkPanelSettings.ICON_ALIASES[1]);
        assertEquals("com.termux.app.BulkIconFrameLab", BulkPanelSettings.ICON_ALIASES[2]);
        assertEquals("com.termux.app.BulkIconTermuxMod", BulkPanelSettings.ICON_ALIASES[3]);
        assertEquals("com.termux.app.BulkIconTermuxPro", BulkPanelSettings.ICON_ALIASES[4]);
        assertEquals("com.termux.app.BulkIconMeharDesign", BulkPanelSettings.ICON_ALIASES[5]);
        assertEquals("com.termux.app.BulkIconAdnanXDesigns", BulkPanelSettings.ICON_ALIASES[6]);
        for (int i = 0; i < BulkPanelSettings.ICON_IDS.size(); i++) {
            assertEquals(i, BulkPanelSettings.iconIndex(BulkPanelSettings.ICON_IDS.get(i)));
        }
    }

    @Test
    public void presetNamesExactInBothLanguages() {
        // Proper nouns — English or Roman Urdu, naam aik hi
        String[][] want = {
            {BulkStrings.CP_ICON_WALLFRAME, "Wall Frame"},
            {BulkStrings.CP_ICON_MOCKSTUDIO, "Mock Studio"},
            {BulkStrings.CP_ICON_FRAMELAB, "FrameLab"},
            {BulkStrings.CP_ICON_TILE, "Termux Mod"},
            {BulkStrings.CP_ICON_PRO, "Termux Pro"},
            {BulkStrings.CP_ICON_MEHAR, "Mehar Design"},
            {BulkStrings.CP_ICON_ADNANX, "Adnan x Designs"},
        };
        for (String[] pair : want) {
            assertTrue(BulkStrings.hasBothLanguages(pair[0]));
            assertEquals(pair[1], BulkStrings.get(pair[0], false));
            assertEquals(pair[1], BulkStrings.get(pair[0], true));
        }
    }

    // ------------------------------------------------------------ removed selection fallback

    @Test
    public void removedSelectionsFallBackToWallFrame() {
        // v165: fallback ab mojooda DEFAULT (Mock Studio) hai
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId("glyph"));
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId("light"));
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId(null));
        assertEquals("mockstudio", BulkPanelSettings.sanitizeIconId("bogus"));
        // Explicit purani selection bhi Mock Studio hi banti hai
        assertEquals("mockstudio", BulkPanelSettings.effectiveIconId("glyph", true));
        assertEquals("mockstudio", BulkPanelSettings.effectiveIconId("light", true));
        assertEquals(1, BulkPanelSettings.iconIndex("glyph"));
        assertEquals(1, BulkPanelSettings.iconIndex("light"));
        // Surviving selections mehfooz
        assertEquals("pro", BulkPanelSettings.effectiveIconId("pro", true));
        assertEquals("tile", BulkPanelSettings.effectiveIconId("tile", true));
        assertEquals("wallframe", BulkPanelSettings.effectiveIconId("wallframe", true));
        assertEquals("adnanx", BulkPanelSettings.effectiveIconId("adnanx", true));
    }

    // ------------------------------------------------------------ v163 migration + fresh default

    @Test
    public void v163UpgradeResetsSelectionToWallFrameOnce() {
        // Migration baqi ho to stored/explicit jo bhi ho -> Wall Frame
        assertEquals("wallframe", BulkPanelSettings.iconAfterV163Upgrade("pro", true, false));
        assertEquals("wallframe", BulkPanelSettings.iconAfterV163Upgrade("tile", true, false));
        assertEquals("wallframe", BulkPanelSettings.iconAfterV163Upgrade("adnanx", true, false));
        assertEquals("wallframe", BulkPanelSettings.iconAfterV163Upgrade(null, false, false));
        // Migration ho jane ke baad aam rule: explicit pasand mehfooz
        assertEquals("pro", BulkPanelSettings.iconAfterV163Upgrade("pro", true, true));
        assertEquals("mehar", BulkPanelSettings.iconAfterV163Upgrade("mehar", true, true));
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV163Upgrade("pro", false, true));
        assertEquals("mockstudio", BulkPanelSettings.iconAfterV163Upgrade("glyph", true, true));
        // Fresh install ke factory defaults v165 se Mock Studio
        java.util.Map<String, String> d = BulkPanelSettings.factoryDefaults();
        assertEquals("s:mockstudio", d.get("bulk_mockup|panel_icon"));
        assertEquals("b:false", d.get("bulk_mockup|panel_icon_explicit"));
        assertEquals("b:false", d.get("bulk_mockup|panel_icon_v163_reset"));
    }

    @Test
    public void reconcileReceiverWired() throws Exception {
        String src = findSource(RECEIVER);
        assertNotNull(src);
        assertTrue(src.contains("ACTION_MY_PACKAGE_REPLACED"));
        assertTrue(src.contains("applyV163IconMigration"));
        assertTrue(src.contains("BulkPanelSettings.iconChoice"));
        assertTrue(src.contains("applyIconAliases"));
        String manifest = findSource(MANIFEST);
        assertTrue(manifest.contains(".app.BulkIconReconcileReceiver"));
        assertTrue(manifest.contains("android.intent.action.MY_PACKAGE_REPLACED"));
    }

    // ------------------------------------------------------------ manifest

    @Test
    public void manifestHasSevenAliasesWithOwnIconsAndLabels() throws Exception {
        String m = findSource(MANIFEST);
        assertNotNull(m);
        String[][] aliases = {
            {".app.BulkIconWallFrame", "@mipmap/ic_launcher_wallframe",
                "@mipmap/ic_launcher_wallframe_round", "@string/launcher_name_wall_frame"},
            {".app.BulkIconMockStudio", "@mipmap/ic_launcher_mockstudio",
                "@mipmap/ic_launcher_mockstudio_round", "@string/launcher_name_mock_studio"},
            {".app.BulkIconFrameLab", "@mipmap/ic_launcher_framelab",
                "@mipmap/ic_launcher_framelab_round", "@string/launcher_name_framelab"},
            {".app.BulkIconTermuxMod", "@mipmap/ic_launcher",
                "@mipmap/ic_launcher_round", "@string/launcher_name_termux_mod"},
            {".app.BulkIconTermuxPro", "@mipmap/ic_launcher_pro",
                "@mipmap/ic_launcher_pro_round", "@string/launcher_name_termux_pro"},
            {".app.BulkIconMeharDesign", "@mipmap/ic_launcher_mehar",
                "@mipmap/ic_launcher_mehar_round", "@string/launcher_name_mehar_design"},
            {".app.BulkIconAdnanXDesigns", "@mipmap/ic_launcher_adnanx",
                "@mipmap/ic_launcher_adnanx_round", "@string/launcher_name_adnan_x_designs"},
        };
        for (String[] a : aliases) {
            int i = m.indexOf("android:name=\"" + a[0] + "\"");
            assertTrue("alias missing: " + a[0], i >= 0);
            String block = m.substring(i, m.indexOf("</activity-alias>", i));
            assertTrue(block.contains("android:icon=\"" + a[1] + "\""));
            assertTrue(block.contains("android:roundIcon=\"" + a[2] + "\""));
            assertTrue(block.contains("android:label=\"" + a[3] + "\""));
            assertTrue(block.contains("android.intent.category.LAUNCHER"));
            // Sirf default (v165: Mock Studio) enabled=true, baqi false
            boolean shouldEnable = a[0].equals(".app.BulkIconMockStudio");
            assertTrue(block.contains("android:enabled=\"" + shouldEnable + "\""));
        }
        // Purane aliases manifest se gayab
        assertFalse(m.contains("BulkIconBulkMockup"));
        assertFalse(m.contains("BulkIconMockupStudio"));
        assertFalse(m.contains("ic_launcher_glyph"));
        assertFalse(m.contains("ic_launcher_light"));
    }

    @Test
    public void launcherNameStringsPresent() throws Exception {
        String s = findSource(STRINGS_XML);
        assertNotNull(s);
        assertTrue(s.contains("<string name=\"launcher_name_wall_frame\">Wall Frame</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_mock_studio\">Mock Studio</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_framelab\">FrameLab</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_termux_mod\">Termux Mod</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_termux_pro\">Termux Pro</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_mehar_design\">Mehar Design</string>"));
        assertTrue(s.contains("<string name=\"launcher_name_adnan_x_designs\">Adnan x Designs</string>"));
        assertFalse(s.contains("launcher_name_bulk_mockup"));
        assertFalse(s.contains("launcher_name_mockup_studio"));
    }

    // ------------------------------------------------------------ icon resources

    @Test
    public void iconResourcesExistForEveryPresetAndDensity() throws Exception {
        String[] stems = {"ic_launcher_wallframe", "ic_launcher_mockstudio",
            "ic_launcher_framelab", "ic_launcher", "ic_launcher_pro",
            "ic_launcher_mehar", "ic_launcher_adnanx"};
        String[] dens = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        int[] legacy = {48, 72, 96, 144, 192};
        int[] fg = {108, 162, 216, 324, 432};
        for (String stem : stems) {
            for (int d = 0; d < dens.length; d++) {
                int[] l = pngSize(resFile("mipmap-" + dens[d] + "/" + stem + ".png"));
                assertEquals(legacy[d], l[0]); assertEquals(legacy[d], l[1]);
                int[] r = pngSize(resFile("mipmap-" + dens[d] + "/" + stem + "_round.png"));
                assertEquals(legacy[d], r[0]); assertEquals(legacy[d], r[1]);
                int[] f = pngSize(resFile("mipmap-" + dens[d] + "/" + stem + "_foreground.png"));
                assertEquals(fg[d], f[0]); assertEquals(fg[d], f[1]);
            }
            for (String suffix : new String[]{"", "_round"}) {
                String xml = findSource(RES + "/mipmap-anydpi-v26/" + stem + suffix + ".xml");
                assertNotNull(xml);
                assertTrue(xml.contains("@mipmap/" + stem + "_foreground"));
                // v165: background ab har icon ki apni image layer
                // hai (@color wala purana rasta khatam)
                assertTrue(xml.contains("@mipmap/" + stem + "_background"));
                assertFalse(xml.contains("@color/ic_launcher_background"));
                assertFalse(xml.contains("monochrome"));
            }
        }
        // Purane glyph/light resources gayab
        assertTrue(findFile(RES + "/mipmap-xxxhdpi/ic_launcher_glyph.png") == null);
        assertTrue(findFile(RES + "/mipmap-xxxhdpi/ic_launcher_light.png") == null);
        assertTrue(findFile(RES + "/mipmap-anydpi-v26/ic_launcher_glyph.xml") == null);
        assertTrue(findFile(RES + "/mipmap-anydpi-v26/ic_launcher_light.xml") == null);
    }

    // ------------------------------------------------------------ control panel wiring

    @Test
    public void controlPanelMapsAllSeven() throws Exception {
        String cp = findSource(CONTROL_PANEL);
        assertNotNull(cp);
        // Naam ab BulkStrings.iconNameKey se (wahid mapping)
        assertTrue(cp.contains("BulkStrings.iconNameKey(id)"));
        String bs = findSource(BULK_STRINGS);
        assertNotNull(bs);
        for (String key : new String[]{"CP_ICON_WALLFRAME", "CP_ICON_MOCKSTUDIO",
                "CP_ICON_FRAMELAB", "CP_ICON_TILE", "CP_ICON_PRO",
                "CP_ICON_MEHAR", "CP_ICON_ADNANX"}) {
            assertTrue(bs.contains(key));
        }
        // Har id apni key par jata hai (pure mapping)
        assertEquals(BulkStrings.CP_ICON_WALLFRAME, BulkStrings.iconNameKey("wallframe"));
        assertEquals(BulkStrings.CP_ICON_MOCKSTUDIO, BulkStrings.iconNameKey("mockstudio"));
        assertEquals(BulkStrings.CP_ICON_FRAMELAB, BulkStrings.iconNameKey("framelab"));
        assertEquals(BulkStrings.CP_ICON_TILE, BulkStrings.iconNameKey("tile"));
        assertEquals(BulkStrings.CP_ICON_PRO, BulkStrings.iconNameKey("pro"));
        assertEquals(BulkStrings.CP_ICON_MEHAR, BulkStrings.iconNameKey("mehar"));
        assertEquals(BulkStrings.CP_ICON_ADNANX, BulkStrings.iconNameKey("adnanx"));
        assertEquals(BulkStrings.CP_ICON_WALLFRAME, BulkStrings.iconNameKey("bogus"));
        // Icon resources ki mapping CP me hi (Home header bhi yahi use karta hai)
        for (String res : new String[]{"R.mipmap.ic_launcher_wallframe",
                "R.mipmap.ic_launcher_mockstudio", "R.mipmap.ic_launcher_framelab",
                "R.mipmap.ic_launcher", "R.mipmap.ic_launcher_pro",
                "R.mipmap.ic_launcher_mehar", "R.mipmap.ic_launcher_adnanx"}) {
            assertTrue(cp.contains(res));
        }
        assertFalse(cp.contains("ic_launcher_glyph"));
        assertFalse(cp.contains("ic_launcher_light"));
        // Popup ab bhi ICON_IDS ki tartib se banta hai (tick selected par)
        assertTrue(cp.contains("for (final String id : BulkPanelSettings.ICON_IDS)"));
    }

    // ------------------------------------------------------------ home header sync

    @Test
    public void homeHeaderFollowsSelection() throws Exception {
        String dash = findSource(DASH);
        assertNotNull(dash);
        // Bara title: mojooda selection ke naam se (iconNameKey wahid source)
        String title = dash.substring(dash.indexOf("private SpannableString twoToneTitle()"));
        title = title.substring(0, title.indexOf("private SpannableString creditsText()"));
        assertTrue(title.contains("BulkStrings.iconNameKey"));
        assertTrue(title.contains("BulkPanelSettings.iconChoice(this)"));
        assertFalse(title.contains("appName(this)"));
        // Hero icon: v164 me tabdeel — preset photo logo khatam,
        // wapas purana themed monitor line icon (owner ka hukm);
        // sirf title ka naam selection ko follow karta hai
        String hero = dash.substring(dash.indexOf("customLogo"));
        hero = hero.substring(0, hero.indexOf("TextView title = new TextView(this);"));
        assertTrue(hero.contains("R.drawable.ic_bulk_monitor"));
        assertTrue(hero.contains("BulkTheme.icon(this, R.drawable.ic_bulk_monitor"));
        assertFalse(hero.contains("launcherIconRes"));
        // Jo nahi badalna tha: slogan line + footer developer credit
        assertTrue(dash.contains("subtitle.setText(BulkPanelSettings.slogan(this));"));
        assertTrue(dash.contains("DEVELOPER • MEHAR ADNAN"));
    }

    @Test
    public void controlPanelSubtitleFollowsSelection() throws Exception {
        String cp = findSource(CONTROL_PANEL);
        assertNotNull(cp);
        String head = cp.substring(cp.indexOf("BulkTheme.subHeader(this,"));
        head = head.substring(0, head.indexOf("));") + 2);
        assertTrue(head.contains("launcherLabel(BulkPanelSettings.iconChoice(this))"));
        assertFalse(head.contains("appName(this)"));
    }

    @Test
    public void defaultHeaderIsWallFrame() {
        // v165: fresh install selection = Mock Studio -> header ke
        // title me "Mock Studio" naam (mapping upar verify hai;
        // hero icon v164 se wapas monitor line icon hai)
        assertEquals("mockstudio", BulkPanelSettings.DEFAULT_ICON);
        assertEquals("Mock Studio",
            BulkStrings.get(BulkStrings.iconNameKey(BulkPanelSettings.DEFAULT_ICON), false));
        assertEquals("Mock Studio",
            BulkStrings.get(BulkStrings.iconNameKey(BulkPanelSettings.DEFAULT_ICON), true));
        // Selection badlo to naam bhi wahi wala (header follow karta hai)
        assertEquals("Mehar Design",
            BulkStrings.get(BulkStrings.iconNameKey("mehar"), false));
        assertEquals("Termux Pro",
            BulkStrings.get(BulkStrings.iconNameKey("pro"), false));
    }

    @Test
    public void panelSettingsHasNoRemovedIds() throws Exception {
        String ps = findSource(PANEL_SETTINGS);
        assertNotNull(ps);
        List<String> ids = BulkPanelSettings.ICON_IDS;
        assertFalse(ids.contains("glyph"));
        assertFalse(ids.contains("light"));
        assertTrue(ps.contains("ICON_WALLFRAME"));
        assertTrue(ps.contains("ICON_ADNANX"));
    }

    // ------------------------------------------------ v163: previews (owner addition #2)

    private static final String PREVIEW_UI =
        "app/src/main/java/com/termux/app/BulkPreviewUi.java";

    /**
     * Har bundled project (1..24) ki preview asset maujood, sahi
     * path par referenced, or asal JPEG (SOI/EOI + asal dimensions)
     * ho — koi project bina preview ke na rahe. (APK taraf CI ka
     * asset check bhi yahi verify karta hai.)
     */
    @Test
    public void everyBundledProjectHasDecodablePreviewAsset() throws Exception {
        assertEquals(31, BulkPreviewSource.LAST_BUNDLED_PROJECT);
        for (int n = 1; n <= 24; n++) {
            assertTrue("bundled range me nahi: " + n,
                BulkPreviewSource.hasBundledRange(n));
            assertEquals("bulk/previews/p" + n + ".jpg",
                BulkPreviewSource.bundledAssetPath(n));
            File f = findFile("app/src/main/assets/bulk/previews/p" + n + ".jpg");
            assertNotNull("preview asset missing: p" + n + ".jpg", f);
            assertTrue("preview asset bohat chhoti: p" + n + ".jpg",
                f.length() >= 10000);
            // Asal JPEG ki structural parakh (SOI/EOI + SOF dimensions) —
            // Android unit-test classpath par java.awt/javax.imageio
            // nahi hote, is liye byte-level check (CI bhi yehi karti hai).
            byte[] data = Files.readAllBytes(f.toPath());
            int[] dims = jpegDimensions(data);
            assertNotNull("preview asset asal JPEG nahi: p" + n + ".jpg", dims);
            assertTrue("preview asset khaali: p" + n + ".jpg",
                dims[0] > 0 && dims[1] > 0);
        }
        assertFalse(BulkPreviewSource.hasBundledRange(29));
    }

    /**
     * JPEG bytes se (width, height) — SOI (FFD8) se shuru, EOI
     * (FFD9) par khatam, beech me SOF0/SOF2 segment se asal
     * dimensions. Kharab ho to null.
     */
    private static int[] jpegDimensions(byte[] d) {
        if (d == null || d.length < 4) return null;
        if ((d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return null;
        if ((d[d.length - 2] & 0xFF) != 0xFF
            || (d[d.length - 1] & 0xFF) != 0xD9) return null;
        int i = 2;
        while (i + 9 < d.length) {
            if ((d[i] & 0xFF) != 0xFF) return null;
            int marker = d[i + 1] & 0xFF;
            if (marker == 0xC0 || marker == 0xC2) {
                int h = ((d[i + 5] & 0xFF) << 8) | (d[i + 6] & 0xFF);
                int w = ((d[i + 7] & 0xFF) << 8) | (d[i + 8] & 0xFF);
                return new int[]{w, h};
            }
            if (marker == 0xD8 || marker == 0x01
                || (marker >= 0xD0 && marker <= 0xD9)) {
                i += 2;
                continue;
            }
            int len = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            if (len < 2) return null;
            i += 2 + len;
        }
        return null;
    }

    /** REAL decode fail ho to BUNDLED par giro — placeholder dead-end khatam. */
    @Test
    public void loadOrderFallsBackToBundledAfterReal() {
        List<Integer> order = BulkPreviewSource.loadOrder(false,
            new BulkPreviewSource.Choice(BulkPreviewSource.KIND_REAL, "9.jpg"),
            true);
        assertEquals(Arrays.asList(BulkPreviewSource.KIND_REAL,
            BulkPreviewSource.KIND_BUNDLED,
            BulkPreviewSource.KIND_PLACEHOLDER), order);
    }

    /**
     * Template-seed guard: bundled projects ki saved preview ZIP
     * ke raw template (khaali frame) se kabhi na bane; purani
     * template-bani saved previews ki one-time safai wired ho.
     */
    @Test
    public void templateSeedNeverShadowsBundledPreview() throws Exception {
        String ui = findSource(PREVIEW_UI);
        assertNotNull(ui);
        int seedAt = ui.indexOf("ensureSavedPreviewFromTemplate");
        assertTrue(seedAt >= 0);
        String seedBody = ui.substring(seedAt,
            Math.min(ui.length(), seedAt + 1600));
        assertTrue("template seed par bundled guard missing",
            seedBody.contains("hasBundledRange"));
        assertTrue(ui.contains("clearSavedPreviewsForBundled"));
        String ps = findSource(PANEL_SETTINGS);
        assertNotNull(ps);
        assertTrue(ps.contains("KEY_PREVIEW_V163_CLEANUP"));
        assertTrue(ps.contains("shouldRunV163PreviewCleanup"));
        String receiver = findSource(RECEIVER);
        assertNotNull(receiver);
        assertTrue(receiver.contains("clearSavedPreviewsForBundled"));
        assertTrue(receiver.contains("markV163PreviewCleanupDone"));
    }

    /** Preview safai sirf ek dafa: flag lag jaye to dobara kabhi nahi. */
    @Test
    public void v163PreviewCleanupRunsOnceOnly() {
        assertTrue(BulkPanelSettings.shouldRunV163PreviewCleanup(false));
        assertFalse(BulkPanelSettings.shouldRunV163PreviewCleanup(true));
    }

    // ------------------------------------------------ v163: list order (owner addition #3)

    private static final String PROJECTS_ACTIVITY =
        "app/src/main/java/com/termux/app/BulkProjectsActivity.java";

    private static void assertOrder(int[] expected, int[] numbers, int[] totals) {
        int[] got = BulkProjects.orderNumbersByContent(numbers, totals);
        assertEquals("order length", expected.length, got.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals("position " + i, expected[i], got[i]);
        }
    }

    /** Mixed: content wale pehle (number tartib), khaali baad me (number tartib). */
    @Test
    public void projectsOrderMixedContentFirst() {
        // v165: total 1 (project 4) ab promote NAHI hota — sirf
        // total >= 2 (project 2) upar, baqi aam sequence me
        assertOrder(new int[]{2, 1, 3, 4, 5},
            new int[]{1, 2, 3, 4, 5},
            new int[]{0, 3, 0, 1, 0});
        // Input tartib jo bhi ho, groups ke andar number tartib hi aati hai
        assertOrder(new int[]{2, 5, 1, 4},
            new int[]{5, 1, 4, 2},
            new int[]{2, 0, 0, 7});
        // Ek hi content wala — wahi sab se upar, baqi sequence
        assertOrder(new int[]{3, 1, 2, 4},
            new int[]{1, 2, 3, 4},
            new int[]{0, 0, 9, 0});
    }

    /** Sab khaali hon to seedhi 1..N sequence — koi tabdeeli nahi. */
    @Test
    public void projectsOrderAllEmptyIsPlainSequence() {
        assertOrder(new int[]{1, 2, 3, 4, 5},
            new int[]{1, 2, 3, 4, 5},
            new int[]{0, 0, 0, 0, 0});
        assertOrder(new int[]{1, 2, 3},
            new int[]{3, 1, 2},
            new int[]{0, 0, 0});
    }

    /** Sab me content ho to bhi seedhi 1..N sequence. */
    @Test
    public void projectsOrderAllNonEmptyIsPlainSequence() {
        // v165: totals sab >= 2 hon tab hi sab promoted = sequence
        assertOrder(new int[]{1, 2, 3, 4, 5},
            new int[]{1, 2, 3, 4, 5},
            new int[]{5, 2, 12, 2, 8});
        assertOrder(new int[]{1, 2, 3},
            new int[]{3, 1, 2},
            new int[]{4, 4, 4});
    }

    /**
     * Wiring: Projects screen refreshList display tartib isi
     * helper se banata hai or totals card wali hi ginti
     * (wallpapers folder + outputCounts) se ate hain; search
     * filter tartib-shuda list par lagta hai.
     */
    @Test
    public void projectsScreenUsesContentOrder() throws Exception {
        String act = findSource(PROJECTS_ACTIVITY);
        assertNotNull(act);
        assertTrue(act.contains("orderForDisplay(projects)"));
        assertTrue(act.contains("BulkProjects.orderNumbersByContent"));
        int totalAt = act.indexOf("contentTotal");
        assertTrue(totalAt >= 0);
        String totalBody = act.substring(totalAt,
            Math.min(act.length(), totalAt + 700));
        assertTrue(totalBody.contains("outputCounts"));
        assertTrue(totalBody.contains("_wallpapers"));
        // Search filter ordered list par: matchesQuery ka call
        // orderForDisplay ke baad ata hai
        assertTrue(act.indexOf("orderForDisplay(projects)")
            < act.indexOf("matchesQuery(p.name, p.number, sQuery)"));
    }

    // ------------------------------------------------ v163: status boxes (owner addition #4)

    /**
     * Adaptive layout selection: 1 box = full width, 2 = aadhi
     * aadhi, 3–4 = compact row (sab fit), 4 se zyada = purani
     * 4-visible chaudi (swipe). Har case me boxes + gaps +
     * margins = screen width bilkul (jo fit hone wale hain).
     * Screen 1080px, margins 108px (36dp @3x), gap 24px (8dp @3x).
     */
    @Test
    public void statusBoxAdaptiveWidths() {
        // 1 box — poori chaudi
        assertEquals(972, BulkProjectsActivity.statusBoxWidthForCount(1, 1080, 108, 24));
        // 2 boxes — aadhi aadhi, beech ka gap nikal kar
        assertEquals(474, BulkProjectsActivity.statusBoxWidthForCount(2, 1080, 108, 24));
        assertEquals(1080, 2 * 474 + 24 + 108);
        // 3 boxes — compact row, teeno fit
        assertEquals(308, BulkProjectsActivity.statusBoxWidthForCount(3, 1080, 108, 24));
        assertEquals(1080, 3 * 308 + 2 * 24 + 108);
        // 4 boxes — compact row, chaaron fit (purani chaudi se barabar)
        assertEquals(225, BulkProjectsActivity.statusBoxWidthForCount(4, 1080, 108, 24));
        // 4 se zyada — wahi 4-visible chaudi, baqi swipe se
        assertEquals(225, BulkProjectsActivity.statusBoxWidthForCount(5, 1080, 108, 24));
        assertEquals(225, BulkProjectsActivity.statusBoxWidthForCount(9, 1080, 108, 24));
        assertEquals(BulkProjectsActivity.statusBoxWidthPx(1080, 108, 24),
            BulkProjectsActivity.statusBoxWidthForCount(7, 1080, 108, 24));
        // Koi box nahi → 0; ghair-mamooli screen par bhi manfi nahi
        assertEquals(0, BulkProjectsActivity.statusBoxWidthForCount(0, 1080, 108, 24));
        assertEquals(0, BulkProjectsActivity.statusBoxWidthForCount(1, 10, 108, 24));
    }

    /** Size tiers: 1 = bara, 2 = darmiyana, 3+ = compact. */
    @Test
    public void statusBoxAdaptiveTiers() {
        assertEquals(0, BulkProjectsActivity.statusBoxTier(1));
        assertEquals(1, BulkProjectsActivity.statusBoxTier(2));
        assertEquals(2, BulkProjectsActivity.statusBoxTier(3));
        assertEquals(2, BulkProjectsActivity.statusBoxTier(4));
        assertEquals(2, BulkProjectsActivity.statusBoxTier(12));
    }

    /**
     * Wiring: boxes ab premium dark drawable se bante hain
     * (accent glow samet), text ki tartib wahi (naam upar,
     * Ready number accent me), tap rawaiya waisa hi.
     */
    @Test
    public void statusBoxPremiumWiring() throws Exception {
        String act = findSource(PROJECTS_ACTIVITY);
        assertNotNull(act);
        assertTrue(act.contains("statusBoxWidthForCount(all.size()"));
        assertTrue(act.contains("statusBoxTier(all.size())"));
        assertTrue(act.contains("new BulkPremiumBoxDrawable("));
        assertTrue(act.contains("BulkTheme.accent(this)"));
        // Tap rawaiya unchanged
        assertTrue(act.contains("openProjectFromStatus(number)"));
        String drawable = findSource(
            "app/src/main/java/com/termux/app/BulkPremiumBoxDrawable.java");
        assertNotNull(drawable);
        // Layered premium background: charcoal gradient + accent
        // glow (radial) + glossy highlight + shadow parat
        assertTrue(drawable.contains("RadialGradient"));
        assertTrue(drawable.contains("LinearGradient"));
        assertTrue(drawable.contains("BitmapShader"));
        assertTrue(drawable.contains("0xFF0A0A0E"));
    }
}
