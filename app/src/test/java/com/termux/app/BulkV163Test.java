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
 * Termux Mod v163 — EK hi tabdeeli: Control Panel ke
 * "Launcher Name & Icon" presets. Purane 4 generic options
 * (Termux Mod, Bulk Mockup, Mockup Studio, Termux Pro) ki jagah
 * owner ke 7 asal logos wale presets, is order me: Wall Frame,
 * Mock Studio, FrameLab, Termux Mod, Termux Pro, Mehar Design,
 * Adnan x Designs. Har alias ka apna icon resource set (legacy +
 * round + adaptive foreground, tamam densities). Default ab bhi
 * Termux Mod (naya gear logo). Khatam shuda "glyph"/"light"
 * selection wale installs sanitize hokar Termux Mod par girte
 * hain, or update ke baad BulkIconReconcileReceiver aliases bhi
 * wahi laga deta hai — missing-icon state mumkin nahi.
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
        assertTrue(gradle.contains("versionCode 163"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("Termux Mod v163"));
    }

    // ------------------------------------------------------------ 7 presets (pure)

    @Test
    public void sevenPresetsInPopupOrder() {
        assertEquals(
            Arrays.asList("wallframe", "mockstudio", "framelab", "tile",
                "pro", "mehar", "adnanx"),
            BulkPanelSettings.ICON_IDS);
        assertEquals("tile", BulkPanelSettings.DEFAULT_ICON);
        assertEquals(BulkPanelSettings.ICON_TILE, BulkPanelSettings.DEFAULT_ICON);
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
    public void removedSelectionsFallBackToTermuxMod() {
        assertEquals("tile", BulkPanelSettings.sanitizeIconId("glyph"));
        assertEquals("tile", BulkPanelSettings.sanitizeIconId("light"));
        assertEquals("tile", BulkPanelSettings.sanitizeIconId(null));
        assertEquals("tile", BulkPanelSettings.sanitizeIconId("bogus"));
        // Explicit purani selection bhi Termux Mod hi banti hai
        assertEquals("tile", BulkPanelSettings.effectiveIconId("glyph", true));
        assertEquals("tile", BulkPanelSettings.effectiveIconId("light", true));
        assertEquals(3, BulkPanelSettings.iconIndex("glyph"));
        assertEquals(3, BulkPanelSettings.iconIndex("light"));
        // Surviving selections mehfooz
        assertEquals("pro", BulkPanelSettings.effectiveIconId("pro", true));
        assertEquals("wallframe", BulkPanelSettings.effectiveIconId("wallframe", true));
        assertEquals("adnanx", BulkPanelSettings.effectiveIconId("adnanx", true));
    }

    @Test
    public void reconcileReceiverWired() throws Exception {
        String src = findSource(RECEIVER);
        assertNotNull(src);
        assertTrue(src.contains("ACTION_MY_PACKAGE_REPLACED"));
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
            // Sirf default (Termux Mod) enabled=true, baqi false
            boolean shouldEnable = a[0].equals(".app.BulkIconTermuxMod");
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
                assertTrue(xml.contains("@color/ic_launcher_background"));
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
        for (String key : new String[]{"CP_ICON_WALLFRAME", "CP_ICON_MOCKSTUDIO",
                "CP_ICON_FRAMELAB", "CP_ICON_TILE", "CP_ICON_PRO",
                "CP_ICON_MEHAR", "CP_ICON_ADNANX"}) {
            assertTrue(cp.contains("BulkStrings." + key));
        }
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
}
