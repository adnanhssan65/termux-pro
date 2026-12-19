package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * v168: live-video (.live_video marker) design List Settings
 * toggle list me na aye, hidden set se na chhupe, purana OFF
 * saaf ho. Baqi 1-image toggle pehle jaisa exact.
 */
public class BulkV168Test {

    private static BulkProjects.ProjectInfo proj(int n) {
        return new BulkProjects.ProjectInfo(n, "Design " + n, null, null, null, false);
    }

    @Test
    public void liveVideoDesignNotInListSettingsToggleList() {
        List<BulkProjects.ProjectInfo> all = Arrays.asList(
            proj(21), proj(22), proj(28), proj(3));
        Map<Integer, Integer> counts = new HashMap<>();
        counts.put(21, 1); counts.put(22, 1);
        counts.put(28, 1); counts.put(3, 2);
        Set<Integer> live = new TreeSet<>(Arrays.asList(21, 28));
        List<BulkProjects.ProjectInfo> t =
            BulkProjects.filterRunPickerToggleable(all, counts, live);
        assertEquals(1, t.size());
        assertEquals(22, t.get(0).number);
    }

    @Test
    public void liveVideoDesignNeverHiddenAndOldOffCleared() {
        List<BulkProjects.ProjectInfo> runnable = Arrays.asList(
            proj(21), proj(22));
        Set<Integer> hidden = BulkProjects.parseRunPickerHidden("21,22");
        Set<Integer> live = new TreeSet<>(Arrays.asList(21));
        // Purana OFF live design ka saaf, baqi ka rehta hai
        Map<Integer, Integer> counts = new HashMap<>();
        counts.put(21, 1); counts.put(22, 1);
        Set<Integer> cleared =
            BulkProjects.clearAutoEnabledHidden(hidden, counts, live);
        assertFalse(cleared.contains(21));
        assertTrue(cleared.contains(22));
        // Hidden set me reh bhi jaye to live design show hota hai
        List<BulkProjects.ProjectInfo> vis =
            BulkProjects.filterRunPickerVisible(runnable, hidden, live);
        assertEquals(1, vis.size());
        assertEquals(21, vis.get(0).number);
        // Baqi design 2+ par auto wapas pehle jaisa
        counts.put(22, 2);
        assertFalse(BulkProjects.clearAutoEnabledHidden(
            hidden, counts, live).contains(22));
    }

    @Test
    public void wiringAndVersion() throws Exception {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        String dash = null, gradle = null;
        for (int i = 0; i < 8 && dir != null; i++) {
            File a = new File(dir,
                "app/src/main/java/com/termux/app/BulkDashboardActivity.java");
            File g = new File(dir, "app/build.gradle");
            if (a.isFile()) {
                dash = new String(Files.readAllBytes(a.toPath()),
                    StandardCharsets.UTF_8);
                gradle = new String(Files.readAllBytes(g.toPath()),
                    StandardCharsets.UTF_8);
                break;
            }
            dir = dir.getParentFile();
        }
        assertTrue(dash != null);
        assertTrue(dash.contains("BulkProjects.liveVideoNumbers(allProjects)"));
        assertTrue(dash.contains(
            "filterRunPickerToggleable(allProjects, counts, liveVideo)"));
        assertTrue(gradle.contains("versionCode 168"));
    }

    @Test
    public void favoritesAndSortSeparateSections() {
        // Favorites custom tartib me, baqi custom tartib me —
        // order() favorites ko pehle rakhta hai, picker inhe
        // ALAG sections me dikhata hai (mix nahi)
        List<Integer> nums = Arrays.asList(1, 2, 3, 4, 5);
        Set<Integer> fav = new HashSet<>(Arrays.asList(4, 2));
        List<Integer> custom = Arrays.asList(5, 4, 3, 2, 1);
        List<Integer> out = BulkFavorites.order(nums, fav, custom);
        assertEquals(Arrays.asList(4, 2, 5, 3, 1), out);
        // Unknown design apne group ke aakhir me number tartib se
        List<Integer> out2 = BulkFavorites.order(
            Arrays.asList(1, 9, 4), new HashSet<>(Arrays.asList(9)),
            Arrays.asList(4, 1));
        assertEquals(Arrays.asList(9, 4, 1), out2);
        // Koi favorite/custom na ho to number tartib (purana)
        assertEquals(Arrays.asList(1, 2, 3), BulkFavorites.order(
            Arrays.asList(3, 1, 2), null, null));
        assertEquals("Mock Studio", BulkNotificationBrand.DEFAULT_NAME);
        // Identity logo alag alag, default Mock Studio
        assertTrue(BulkNotificationBrand.smallIconRes(BulkPanelSettings.ICON_MOCKSTUDIO)
            != BulkNotificationBrand.smallIconRes(BulkPanelSettings.ICON_WALLFRAME));
        assertTrue(BulkNotificationBrand.largeIconRes(BulkPanelSettings.ICON_PRO)
            != BulkNotificationBrand.largeIconRes(BulkPanelSettings.ICON_MOCKSTUDIO));
    }

    @Test
    public void batchWiring() throws Exception {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        String root = null;
        for (int i = 0; i < 8 && dir != null; i++) {
            if (new File(dir, "app/build.gradle").isFile()) {
                root = dir.getPath();
                break;
            }
            dir = dir.getParentFile();
        }
        assertTrue(root != null);
        final String rootF = root;
        java.util.function.Function<String, String> read = rel -> {
            try {
                return new String(Files.readAllBytes(
                    new File(rootF, rel).toPath()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        String base = "app/src/main/java/com/termux/app/";
        // Notification Mock Studio
        String svc = read.apply(base + "TermuxService.java");
        assertTrue(svc.contains("BulkNotificationBrand.name(this)"));
        assertTrue(svc.contains("BulkNotificationBrand.channelName(this)"));
        assertFalse(svc.contains("ic_service_notification"));
        // Delete/Add: bundled removed design wapas na aye,
        // Add par bin entry saaf
        assertTrue(read.apply(base + "BulkProjectBundles.java")
            .contains("BulkRecycleBin.hasEntry(n)"));
        assertTrue(read.apply(base + "BulkProjectInstaller.java")
            .contains("BulkRecycleBin.deleteForever(n)"));
        // Home Add seedha gallery, hub skip
        String dash = read.apply(base + "BulkDashboardActivity.java");
        assertTrue(dash.contains("EXTRA_OPEN_GALLERY"));
        assertFalse(dash.contains("BulkWallpapersActivity.class"));
        // Gallery par Show More Options
        String gal = read.apply(base + "BulkGalleryActivity.java");
        assertTrue(gal.contains("showMoreRow()"));
        assertTrue(gal.contains("BulkDuplicatesActivity.class"));
        assertTrue(gal.contains("BulkPreviewActivity.class"));
        // Select Design picker: favorites/sort alag sections
        String stage = read.apply(base + "BulkStageActivity.java");
        assertTrue(stage.contains("splitPickerForDisplay"));
        assertTrue(stage.contains("FAVORITES_HEADER"));
        assertTrue(stage.contains("ALL_DESIGNS_HEADER"));
        assertTrue(stage.contains("BulkFavorites.toggle"));
        assertTrue(stage.contains("onPickerDragTouch"));
        // Video design HD/Normal asal mode file me
        String rh = read.apply(base + "BulkRunHelper.java");
        assertTrue(rh.contains("writeLiveMode(p.number"));
        assertTrue(rh.contains("\".p\" + number + \"_mode\""));
        // Video switch global default OFF, do jagah sync
        assertTrue(read.apply(base + "BulkRunSettings.java")
            .contains("KEY_VIDEO_SWITCH"));
        assertTrue(read.apply(base + "BulkRunHelper.java")
            .contains("refreshSettingsVideo"));
        assertTrue(read.apply(base + "BulkDashboardActivity.java")
            .contains("VIDEO_DESIGN"));
        // Designs header: moon ki jagah eye toggle, neeche row sync
        String proj = read.apply(base + "BulkProjectsActivity.java");
        assertTrue(proj.contains("ic_bulk_eye"));
        assertTrue(proj.contains("syncEmptyToggleIcon()"));
        assertFalse(proj.contains("BulkTheme.themeButton(this)"));
        // Designs (Delete & Folder) + All Designs me favorites NAHI
        assertFalse(read.apply(base + "BulkProjectsActivity.java")
            .contains("BulkFavorites"));
        assertFalse(read.apply(base + "BulkAllDesignsActivity.java")
            .contains("BulkFavorites"));
        // Asal app naam Mock Studio: sidebar footer + default naam,
        // purana "Termux Mod v165" kahin visible nahi
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
        assertFalse(dash.contains("\"Mock Studio v168\""));
        assertFalse(dash.contains("Termux Mod v165"));
        assertEquals("Mock Studio", BulkPanelSettings.DEFAULT_NAME);
        assertTrue(read.apply("app/src/main/res/values/strings.xml")
            .contains("<!ENTITY TERMUX_APP_NAME \"Mock Studio\">"));
    }

    @Test
    public void mockupModeDefaultTikTokAndWiring() throws Exception {
        // Default TikTok; sirf THREADS/STATIC apni jagah,
        // khaali/ghalat value bhi default par girti hai
        assertEquals("TIKTOK", BulkRunSettings.MOCKUP_TIKTOK);
        assertEquals("THREADS", BulkRunSettings.MOCKUP_THREADS);
        assertEquals("STATIC", BulkRunSettings.MOCKUP_STATIC);
        assertEquals(BulkRunSettings.MOCKUP_TIKTOK,
            BulkRunSettings.normalizeMockupMode(null));
        assertEquals(BulkRunSettings.MOCKUP_TIKTOK,
            BulkRunSettings.normalizeMockupMode(""));
        assertEquals(BulkRunSettings.MOCKUP_TIKTOK,
            BulkRunSettings.normalizeMockupMode("kuch-bhi"));
        assertEquals(BulkRunSettings.MOCKUP_THREADS,
            BulkRunSettings.normalizeMockupMode("THREADS"));
        assertEquals(BulkRunSettings.MOCKUP_STATIC,
            BulkRunSettings.normalizeMockupMode("STATIC"));

        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        String root = null;
        for (int i = 0; i < 8 && dir != null; i++) {
            if (new File(dir, "app/build.gradle").isFile()) {
                root = dir.getPath();
                break;
            }
            dir = dir.getParentFile();
        }
        assertTrue(root != null);
        final String rootF = root;
        java.util.function.Function<String, String> read = rel -> {
            try {
                return new String(Files.readAllBytes(
                    new File(rootF, rel).toPath()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        String base = "app/src/main/java/com/termux/app/";
        // Pref save + default TikTok
        String rs = read.apply(base + "BulkRunSettings.java");
        assertTrue(rs.contains("\"run_mockup_mode\""));
        assertTrue(rs.contains("getString(KEY_MOCKUP_MODE, MOCKUP_TIKTOK)"));
        assertTrue(rs.contains("setMockupMode"));
        assertTrue(read.apply(base + "BulkPanelSettings.java")
            .contains("\"run_mockup_mode\", 's', \"TIKTOK\""));
        // Run Settings me Mockup Mode ki teen chhoti rows
        String rh = read.apply(base + "BulkRunHelper.java");
        assertTrue(rh.contains("BulkStrings.MOCKUP_MODE"));
        assertTrue(rh.contains("TIKTOK_MODE_OPTION"));
        assertTrue(rh.contains("THREADS_MODE_OPTION"));
        assertTrue(rh.contains("STATIC_MODE_OPTION"));
        assertTrue(rh.contains("setMockupMode(a, BulkRunSettings.MOCKUP_TIKTOK)"));
        assertTrue(rh.contains("setMockupMode(a, BulkRunSettings.MOCKUP_THREADS)"));
        assertTrue(rh.contains("setMockupMode(a, BulkRunSettings.MOCKUP_STATIC)"));
        String strings = read.apply(base + "BulkStrings.java");
        assertTrue(strings.contains("\"Mockup Mode\""));
        assertTrue(strings.contains("\"TikTok Mode\""));
        assertTrue(strings.contains("\"Threads Mode\""));
        assertTrue(strings.contains("\"Static Mode\""));
        // .mockup_mode sirf writeLiveMode ke andar (live marker
        // guard ke baad) likhti hai — baqi designs par asar nahi
        assertTrue(rh.contains("new java.io.File(dir, \".mockup_mode\")"));
        assertTrue(rh.contains(
            "normalizeMockupMode(mockupMode)"));
        int guard = rh.indexOf("isLiveVideoDesign(number)) return false");
        int write = rh.indexOf("\".mockup_mode\"");
        assertTrue(guard >= 0 && write > guard);
        // Sab run paths (auto/manual/terminal) saved mode bhejte
        // hain: 3 writeLiveMode calls, har ek ke sath mockupMode(a)
        // (chotha mockupMode(a) Run Settings ki refresh ka hai)
        int calls = 0, idx = 0;
        while ((idx = rh.indexOf("writeLiveMode(p.number", idx)) >= 0) {
            calls++;
            idx++;
        }
        assertEquals(3, calls);
        int reads = 0;
        idx = 0;
        while ((idx = rh.indexOf("BulkRunSettings.mockupMode(a)", idx)) >= 0) {
            reads++;
            idx++;
        }
        assertEquals(4, reads);
    }

    @Test
    public void soundToggleDefaultOnAndWiring() throws Exception {
        // File value ON/OFF hi jati hai
        assertEquals("ON", BulkRunSettings.SOUND_ON);
        assertEquals("OFF", BulkRunSettings.SOUND_OFF);
        assertEquals(BulkRunSettings.SOUND_ON,
            BulkRunSettings.mockupSoundValue(true));
        assertEquals(BulkRunSettings.SOUND_OFF,
            BulkRunSettings.mockupSoundValue(false));

        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        String root = null;
        for (int i = 0; i < 8 && dir != null; i++) {
            if (new File(dir, "app/build.gradle").isFile()) {
                root = dir.getPath();
                break;
            }
            dir = dir.getParentFile();
        }
        assertTrue(root != null);
        final String rootF = root;
        java.util.function.Function<String, String> read = rel -> {
            try {
                return new String(Files.readAllBytes(
                    new File(rootF, rel).toPath()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        String base = "app/src/main/java/com/termux/app/";
        // Pref save + default ON
        String rs = read.apply(base + "BulkRunSettings.java");
        assertTrue(rs.contains("\"run_mockup_sound\""));
        assertTrue(rs.contains("getBoolean(KEY_MOCKUP_SOUND, true)"));
        assertTrue(rs.contains("setMockupSound"));
        assertTrue(read.apply(base + "BulkPanelSettings.java")
            .contains("\"run_mockup_sound\", 'b', \"true\""));
        // Run Settings me Mockup Mode ke neeche alag Sound toggle row
        String rh = read.apply(base + "BulkRunHelper.java");
        assertTrue(rh.contains("BulkStrings.SOUND)"));
        assertTrue(rh.contains("SOUND_ON_OPTION"));
        assertTrue(rh.contains("SOUND_OFF_OPTION"));
        assertTrue(rh.contains("setMockupSound(a, !on)"));
        int mockupSection = rh.indexOf("refreshSettingsMockup(mockupGroup, a);");
        int soundSection = rh.indexOf("refreshSettingsSound(soundGroup, a);");
        assertTrue(mockupSection >= 0 && soundSection > mockupSection);
        String strings = read.apply(base + "BulkStrings.java");
        assertTrue(strings.contains("\"Sound\""));
        assertTrue(strings.contains("\"Sound On\""));
        assertTrue(strings.contains("\"Sound Off\""));
        // .mockup_sound sirf writeLiveMode ke andar (live marker
        // guard ke baad) likhti hai — baqi designs par asar nahi
        assertTrue(rh.contains("new java.io.File(dir, \".mockup_sound\")"));
        assertTrue(rh.contains("mockupSoundValue(soundOn)"));
        int guard = rh.indexOf("isLiveVideoDesign(number)) return false");
        int write = rh.indexOf("\".mockup_sound\"");
        assertTrue(guard >= 0 && write > guard);
        // Sab run paths (auto/manual/terminal) saved sound bhejte
        // hain: 3 writeLiveMode calls, har ek ke sath mockupSound(a)
        // (chotha mockupSound(a) Run Settings ki refresh ka hai)
        int calls = 0, idx = 0;
        while ((idx = rh.indexOf("writeLiveMode(p.number", idx)) >= 0) {
            calls++;
            idx++;
        }
        assertEquals(3, calls);
        int reads = 0;
        idx = 0;
        while ((idx = rh.indexOf("BulkRunSettings.mockupSound(a)", idx)) >= 0) {
            reads++;
            idx++;
        }
        assertEquals(4, reads);
    }

    @Test
    public void listSettingsRunRowAndLiveWallpaperSection() throws Exception {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        String root = null;
        for (int i = 0; i < 8 && dir != null; i++) {
            if (new File(dir, "app/build.gradle").isFile()) {
                root = dir.getPath();
                break;
            }
            dir = dir.getParentFile();
        }
        assertTrue(root != null);
        final String rootF = root;
        java.util.function.Function<String, String> read = rel -> {
            try {
                return new String(Files.readAllBytes(
                    new File(rootF, rel).toPath()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        String base = "app/src/main/java/com/termux/app/";
        String dash = read.apply(base + "BulkDashboardActivity.java");
        // Upar screenshot wala hissa: Run Settings row (tap par
        // Run Settings) + hidden design note hamesha + toggles
        assertTrue(dash.contains("BulkStrings.RUN_SETTINGS"));
        assertTrue(dash.contains("BulkRunHelper.showRunSettings(this,"));
        assertTrue(dash.contains("RUN_PICKER_AUTO_NOTE"));
        assertTrue(dash.contains("panel.addView(note);"));
        assertFalse(dash.contains("if (!toggleable.isEmpty()) panel.addView(note)"));
        assertTrue(dash.contains("filterRunPickerToggleable(allProjects, counts, liveVideo)"));
        // Neeche LIVE WALLPAPER section: Mockup Mode radio rows
        // + Sound alag toggle, tartib Run row ke baad
        assertTrue(dash.contains("LIVE_WALLPAPER_SECTION"));
        assertTrue(read.apply(base + "BulkStrings.java")
            .contains("\"LIVE WALLPAPER\""));
        assertTrue(dash.indexOf("BulkRunHelper.showRunSettings(this,")
            < dash.indexOf("refreshLiveWallpaperSection(liveGroup);\n        panel.addView(liveGroup);"));
        // Wahi prefs jo Run Settings istemal karta hai (sync):
        // yahan ke getter/setter Run Settings walay hi hain
        assertTrue(dash.contains("BulkRunSettings.mockupMode(this)"));
        assertTrue(dash.contains(
            "setMockupMode(this, BulkRunSettings.MOCKUP_TIKTOK)"));
        assertTrue(dash.contains(
            "setMockupMode(this, BulkRunSettings.MOCKUP_THREADS)"));
        assertTrue(dash.contains(
            "setMockupMode(this, BulkRunSettings.MOCKUP_STATIC)"));
        assertTrue(dash.contains("BulkRunSettings.mockupSound(this)"));
        assertTrue(dash.contains("setMockupSound(this, on)"));
        // Run Settings me badla hua band hote hi yahan refresh
        String rh = read.apply(base + "BulkRunHelper.java");
        assertTrue(rh.contains(
            "showRunSettings(final Activity a, final Runnable onDismiss)"));
        assertTrue(rh.contains("setOnDismissListener"));
        assertTrue(dash.contains(
            "() -> refreshLiveWallpaperSection(liveGroup)"));
    }

    @Test
    public void bundledRangeNowOneToTwentyEight() {
        assertEquals(28, BulkPreviewSource.LAST_BUNDLED_PROJECT);
        for (int n = 1; n <= 28; n++) {
            assertTrue("bundled p" + n, BulkPreviewSource.isBundledProject(n));
            assertTrue("range p" + n, BulkPreviewSource.hasBundledRange(n));
        }
        assertFalse(BulkPreviewSource.isBundledProject(29));
        assertFalse(BulkPreviewSource.hasBundledRange(0));
    }

    @Test
    public void newBundledPromptProfiles() {
        // w25/w27: Mode + Size (ADNAN); w26: sirf Mode (SINGLE);
        // w28: live automatic, koi sawal nahi (NONE, w21 jaisa)
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileForScript("w25.py"));
        assertEquals(BulkRunSettings.PromptProfile.SINGLE,
            BulkRunSettings.profileForScript("w26.py"));
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileForScript("w27.py"));
        assertEquals(BulkRunSettings.PromptProfile.NONE,
            BulkRunSettings.profileForScript("w28.py"));
    }
}
