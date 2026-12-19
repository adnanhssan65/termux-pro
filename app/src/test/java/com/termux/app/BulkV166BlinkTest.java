package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Termux Mod v166 — blink fix (feature C).
 * Project select karke Add Wallpapers (gallery) par ane par screen
 * kabhi kabhi blink karti thi. Wajah: Bulk activities ka theme system
 * DayNight hai, lekin rang BulkPalettes se ate hain — window ka apna
 * background (pehla khaali frame) system ke light/dark rang me hota
 * tha, jabke content palette ke rang me. Gallery me content
 * MediaStore scan ke baad async ata hai, is liye khaali frame zyada
 * dair dikhta tha or rang badalna blink lagta tha.
 * Fix: BulkTheme.applyWindow window background ko palette ke appBg
 * par set karta hai — khaali frame or content ka rang ek hi.
 * Baqi sab v165 wala hi hai.
 */
public class BulkV166BlinkTest {

    private static final String THEME =
        "app/src/main/java/com/termux/app/BulkTheme.java";
    private static final String STAGE =
        "app/src/main/java/com/termux/app/BulkStageActivity.java";
    private static final String WALLPAPERS =
        "app/src/main/java/com/termux/app/BulkWallpapersActivity.java";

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

    @Test
    public void windowBackgroundPaletteKeBgParHai() throws Exception {
        String theme = findSource(THEME);
        assertNotNull("BulkTheme.java nahi mili", theme);
        assertTrue(theme.contains("import android.graphics.drawable.ColorDrawable;"));
        assertTrue(theme.contains(
            "w.setBackgroundDrawable(new ColorDrawable(appBg(a)));"));
        // Background applyWindow ke andar, edge-blend se PEHLE lagta
        // hai — pehla frame hi themed ho, baad me rang na badle.
        int apply = theme.indexOf("public static void applyWindow(Activity a)");
        int bg = theme.indexOf("w.setBackgroundDrawable(new ColorDrawable(appBg(a)));");
        int edge = theme.indexOf("installEdgeBlend(a);", apply);
        assertTrue(apply >= 0 && bg > apply && edge > bg);
    }

    @Test
    public void factoryPaletteHalkiHaiWindowBlackNahi() {
        // Factory default palette light hai (bg #F3F8F3) — system dark
        // mode ka kaala windowBackground is se takrata tha, yehi
        // flash ki jad thi. Rang badle to ye test pehle bataye.
        assertEquals(0xFFF3F8F3, BulkPalettes.defaultPalette().bg);
        assertTrue(BulkPalettes.defaultPalette().light);
    }

    @Test
    public void addWallpapersRastaApplyWindowSeGuzartaHai() throws Exception {
        // Project select (Stage picker) or hub — dono screens
        // applyWindow bulati hain, is liye window-bg fix dono par
        // lagta hai; picker select ka rasta waisa hi hai.
        String stage = findSource(STAGE);
        String hub = findSource(WALLPAPERS);
        assertNotNull("BulkStageActivity.java nahi mili", stage);
        assertNotNull("BulkWallpapersActivity.java nahi mili", hub);
        assertTrue(stage.contains("BulkTheme.applyWindow(this);"));
        assertTrue(hub.contains("BulkTheme.applyWindow(this);"));
        assertTrue(stage.contains("selectProjectFromPicker"));
        assertTrue(stage.contains("closeProjectPicker()"));
    }
}
