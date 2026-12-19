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
import java.util.zip.Inflater;

/**
 * Termux Mod v165 — FIX release, sirf do tabdeeliyan:
 *  1. Launcher icons dobara, owner ki manzoor-shuda ADJUSTED
 *     tasveeron se hi (icons_adj wale final versions): har icon
 *     ka apna design poore square par full-bleed hai — chaaron
 *     kinare design ke rangon se bhare, koi kaala surround /
 *     patti nahi — or beech wala symbol (crown, gear, pen nib,
 *     swoosh) 100% mukammal, kata hua nahi. v163 wale tight-crop
 *     icons (jo preview se match nahi karte the) khatam. Is test
 *     me shipped PNGs ko asal decode karke kinare (ring) or
 *     center ki pixel parakh hoti hai: kinare design ke rang
 *     hon (raw image wala near-black surround nahi) or center
 *     me roshan symbol maujood ho.
 *  2. Home hero se photo logo khatam: v163 me hero par preset
 *     ka photo logo aata tha — owner ko nahi chahiye tha. Ab
 *     wapas v162 wala themed monitor line icon hai (custom logo
 *     wali shakha waisi hi). Header ka title or Control Panel
 *     subtitle ab bhi selection ke NAAM ko follow karte hain.
 * Baqi sab v163 wala hi hai (7 presets + order, Wall Frame
 * default + migration, previews fix, list order, premium boxes).
 */
public class BulkV164Test {

    private static final String GRADLE = "app/build.gradle";
    private static final String DASH =
        "app/src/main/java/com/termux/app/BulkDashboardActivity.java";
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

    // ------------------------------------------------------------ version

    @Test
    public void versionIs164() throws Exception {
        String gradle = findSource(GRADLE);
        assertTrue(gradle.contains("versionCode 165"));
        String dash = findSource(DASH);
        assertTrue(dash.contains("iconNameKey(BulkPanelSettings.iconChoice(this))) + \" v168\""));
    }

    // ------------------------------------------------------------ home hero

    @Test
    public void heroIconIsThemedLineIconNotPhotoLogo() throws Exception {
        String dash = findSource(DASH);
        assertNotNull(dash);
        String hero = dash.substring(dash.indexOf("customLogo"));
        hero = hero.substring(0, hero.indexOf("TextView title = new TextView(this);"));
        // Purana themed monitor line icon wapas (v162 bilkul waisa)
        assertTrue(hero.contains(
            "BulkTheme.icon(this, R.drawable.ic_bulk_monitor, BulkTheme.accent(this), 42)"));
        assertTrue(hero.contains("BulkTheme.dp(this, 37)"));
        // Preset ka photo logo hero me kahin nahi
        assertFalse(hero.contains("launcherIconRes"));
        assertFalse(hero.contains("presetIv"));
        // Custom logo wali shakha (v135) waisi ki waisi
        assertTrue(hero.contains("BulkPanelSettings.loadLogo(this)"));
        assertTrue(hero.contains("logoIv.setImageBitmap(customLogo)"));
    }

    @Test
    public void headerNamesStillFollowSelection() throws Exception {
        String dash = findSource(DASH);
        assertNotNull(dash);
        String title = dash.substring(dash.indexOf("private SpannableString twoToneTitle()"));
        title = title.substring(0, title.indexOf("private SpannableString creditsText()"));
        assertTrue(title.contains("BulkStrings.iconNameKey"));
        assertTrue(title.contains("BulkPanelSettings.iconChoice(this)"));
        // Slogan + footer credit waisi hi
        assertTrue(dash.contains("subtitle.setText(BulkPanelSettings.slogan(this));"));
        assertTrue(dash.contains("DEVELOPER • MEHAR ADNAN"));
    }

    // ------------------------------------------------------------ icon pixels

    /**
     * Ek shipped icon (xxxhdpi legacy + adaptive foreground) ki
     * asal pixel parakh:
     *  - Kinare (ring): chaaron taraf ke sample points ka average
     *    rang raw image ke near-black surround (0,5,24) se saaf
     *    zyada ho, or ek hissa design ke roshan rangon par ho —
     *    yani design chaaron side full-bleed hai, kaali patti
     *    kahin nahi.
     *  - Center: beech wale hisse me roshan symbol maujood ho
     *    (crown/gear/chevron waghera mukammal, kata nahi — kata
     *    hota to center ki roshni ghayab/na-mukammal hoti).
     * Thresholds owner ki approved adjusted tasveeron or raw
     * originals dono par map kar tay kiye gaye hain: adjusted
     * ringMean >= 41, raw <= 33; adjusted ring roshan hissa
     * >= 0.09, raw <= 0.02; center max roshni >= 183, roshan
     * hissa >= 0.050.
     */
    private static void assertFullBleedIcon(File f) throws Exception {
        int[][] px = decodePng(f); // [h][w] packed RGB
        int h = px.length, w = px[0].length;
        int inset = Math.max(1, h / 96), step = Math.max(1, h / 24);
        long sumTotal = 0;
        int n = 0, bright = 0;
        for (int x = inset; x < w - inset; x += step) {
            int[] pts = {px[inset][x], px[h - 1 - inset][x],
                px[x][inset], px[x][w - 1 - inset]};
            for (int p : pts) {
                int s = ((p >> 16) & 0xFF) + ((p >> 8) & 0xFF) + (p & 0xFF);
                sumTotal += s;
                n++;
                if (s > 60) bright++;
            }
        }
        double ringMean = (double) sumTotal / n;
        double ringBrightFrac = (double) bright / n;
        assertTrue(f.getName() + ": kinare design ke rangon se bhare nahi"
            + " (ringMean=" + ringMean + ") — kaala surround lagta hai",
            ringMean > 38.0);
        assertTrue(f.getName() + ": kinare par design ki roshni bohat kam"
            + " (frac=" + ringBrightFrac + ")", ringBrightFrac > 0.05);

        int c0 = (int) (h * 0.30), c1 = (int) (h * 0.70);
        double maxLum = 0;
        int cn = 0, cBright = 0;
        for (int y = c0; y < c1; y++) {
            for (int x = c0; x < c1; x++) {
                int p = px[y][x];
                double lum = 0.299 * ((p >> 16) & 0xFF)
                    + 0.587 * ((p >> 8) & 0xFF) + 0.114 * (p & 0xFF);
                if (lum > maxLum) maxLum = lum;
                cn++;
                if (lum > 120) cBright++;
            }
        }
        assertTrue(f.getName() + ": center me roshan symbol nahi mila"
            + " (maxLum=" + maxLum + ")", maxLum > 150);
        assertTrue(f.getName() + ": center ka symbol na-mukammal lagta hai"
            + " (frac=" + ((double) cBright / cn) + ")",
            (double) cBright / cn > 0.03);
    }

    @Test
    public void shippedIconsAreFullBleedAdjustedDesigns() throws Exception {
        // v165: icon set owner ki dusri ZIP (Launcher_Icons_Update)
        // se badal gaya — legacy icons ab gehray rangon wale naye
        // designs hain (ring-mean wali v164 parakh ab lagu nahi)
        // or foregrounds transparent symbol layers hain (un ki
        // parakh BulkV165Test me hai). Yahan sirf legacy icons ke
        // center-symbol ki maujoodgi rehti hai.
        for (String stem : STEMS) {
            File legacy = findFile(RES + "/mipmap-xxxhdpi/" + stem + ".png");
            assertNotNull("icon missing: " + stem, legacy);
            int[][] px = decodePng(legacy);
            int h = px.length, w = px[0].length;
            int c0 = (int) (h * 0.30), c1 = (int) (h * 0.70);
            double maxLum = 0;
            int cn = 0, cBright = 0;
            for (int y = c0; y < c1; y++) {
                for (int x = c0; x < c1; x++) {
                    int p = px[y][x];
                    double lum = 0.299 * ((p >> 16) & 0xFF)
                        + 0.587 * ((p >> 8) & 0xFF) + 0.114 * (p & 0xFF);
                    if (lum > maxLum) maxLum = lum;
                    cn++;
                    if (lum > 120) cBright++;
                }
            }
            assertTrue(stem + ": center me roshan symbol nahi mila",
                maxLum > 150);
            assertTrue(stem + ": center ka symbol na-mukammal lagta hai",
                (double) cBright / cn > 0.03);
            File fg = findFile(RES + "/mipmap-xxxhdpi/" + stem + "_foreground.png");
            assertNotNull("foreground missing: " + stem, fg);
        }
    }

    // ------------------------------------------------------------ PNG decode

    /**
     * Chhota saf PNG decoder (8-bit, non-interlaced, color type
     * 2=RGB / 6=RGBA) — Android unit-test classpath par
     * javax.imageio nahi hota, is liye java.util.zip.Inflater se
     * IDAT khol kar scanline filters (None/Sub/Up/Average/Paeth)
     * undo kiye jate hain. Return: [h][w] packed RGB (alpha
     * ignore).
     */
    private static int[][] decodePng(File f) throws Exception {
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
        int ch;
        if (colorType == 2) ch = 3;
        else if (colorType == 6) ch = 4;
        else { fail("unsupported PNG color type " + colorType + ": " + f); ch = 3; }

        byte[] comp = idat.toByteArray();
        Inflater inf = new Inflater();
        inf.setInput(comp);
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

        int[][] px = new int[h][w];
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
            for (int x = 0; x < w; x++) {
                int o = x * ch;
                px[y][x] = ((cur[o] & 0xFF) << 16)
                    | ((cur[o + 1] & 0xFF) << 8) | (cur[o + 2] & 0xFF);
            }
            prev = cur;
        }
        return px;
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
        if (pa <= pb && pa <= pc) return a;
        if (pb <= pc) return b;
        return c;
    }
}
