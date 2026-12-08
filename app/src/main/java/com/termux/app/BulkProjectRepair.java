package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import com.termux.shared.logger.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Termux Mod (v147) — BUNDLED projects ki runner files ka
 * upgrade-repair.
 *
 * Masla (owner ki report, 2026-11-25): ek phone par Project 1 ki
 * $HOME copy kisi purani, ajnabi lineage ki thi (hardcoded
 * /storage/emulated/0/mockup_project_1 wala rasta — v136 ke baad
 * wo folder hota hi nahi, run shuru hote hi FileNotFoundError).
 * App mojooda project folders ko kabhi overwrite nahi karta, is
 * liye bundled zips ke andar ke fixes aisi copies tak kabhi
 * pohnchte hi nahi thay.
 *
 * Hal: jab app ko versionCode ka IZAFA nazar aye (pichli run se
 * mehfooz last-seen se zyada), to har BUNDLED project ke liye —
 * jis ka $HOME folder mojood ho — us ki main runner file bundled
 * zip wali se compare hoti hai. Mukhtalif ho to SIRF wahi ek file
 * bundled bytes se badal jati hai; purani file "<script>.bak_app"
 * ke naam se mehfooz rehti hai. Sath project ke standard
 * subfolders (<N>_wallpapers / <N>_Mockups / <N>_Ready_Wallpapers
 * / Ready_Upload_Batches) me jo ghayab hon, wo khaali bana diye
 * jate hain. Is ke ilawa KISI file ya subfolder ke content ko
 * hath nahi lagta. ZIP se add hue (ghair-bundled) projects is
 * repair me kabhi nahi ate.
 *
 * v159 WUSAT: folder-system conversion (projects 1–24) ke baad
 * refresh ka daira main runner se barha kar bundled zip ki
 * SAARI ROOT-LEVEL files kar diya gaya hai (repairProjectDirFiles
 * + readBundledRootFiles) — Project 1 ki helper system_core.py
 * bhi isi conversion me badli thi. Usool wahi hai: sirf bundled
 * list wali files likhi jati hain, user outputs / ledger / state
 * files ko hath nahi lagta, delete kabhi nahi hota.
 *
 * Usool: khamosh, idempotent (bytes barabar hon to kuch nahi
 * hota), har project ki khata alag nigal jati hai — repair app
 * startup ko kabhi nahi rok sakta. Har repaired project par
 * BulkLog me ek line: "Project N file refresh ho gaya".
 *
 * Faisla + file wala hissa pure Java hai (unit tests ke liye);
 * Android glue (assets / PackageManager / prefs) neeche hai.
 */
public final class BulkProjectRepair {

    private static final String LOG_TAG = "BulkProjectRepair";
    private static final String PREFS = "bulk_project_repair";
    private static final String KEY_LAST_SEEN = "last_seen_version_code";
    /** Badli hui purani runner is suffix ke sath mehfooz rehti hai. */
    public static final String BACKUP_SUFFIX = ".bak_app";

    /** Bundled zip ki ek root-level file (naam + bytes) — v159 full refresh ke liye. */
    public static final class RootFile {
        public final String name;
        public final byte[] bytes;
        public RootFile(String name, byte[] bytes) {
            this.name = name;
            this.bytes = bytes;
        }
    }

    private BulkProjectRepair() {}

    // ------------------------------------------------------------ pure: faisla

    /** Repair sirf tab jab current version pichli dafa se BARHA ho. */
    public static boolean shouldRunRepair(int lastSeenVersion, int currentVersion) {
        return currentVersion > lastSeenVersion;
    }

    /** Ek project ke repair ka faisla (pure). */
    public enum Decision { SKIP_NOT_BUNDLED, SKIP_NO_DIR, NOOP_IDENTICAL, REPLACE }

    public static Decision decide(boolean bundled, boolean dirExists, boolean runnerDiffers) {
        if (!bundled) return Decision.SKIP_NOT_BUNDLED;
        if (!dirExists) return Decision.SKIP_NO_DIR;
        return runnerDiffers ? Decision.REPLACE : Decision.NOOP_IDENTICAL;
    }

    /**
     * Runner file ka naam (pure): persisted .main_script marker
     * pehle — basharti ke wo saada file naam ho (koi '/' ya '\'
     * nahi; kharab marker par bundled naam hi sahi hai). Warna
     * bundled zip ki apni main script ka naam.
     */
    public static String resolveRunnerName(String persistedMarker, String bundledScript) {
        if (persistedMarker != null) {
            String m = persistedMarker.trim();
            if (!m.isEmpty() && m.indexOf('/') < 0 && m.indexOf('\\') < 0) return m;
        }
        return bundledScript;
    }

    // ------------------------------------------------------------ pure: file ka kaam

    public static byte[] readAllBytes(File f) throws Exception {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[1 << 15];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            return out.toByteArray();
        }
    }

    private static void writeAllBytes(File f, byte[] data) throws Exception {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(data);
        }
    }

    /**
     * Project ke standard subfolders me jo ghayab hon, khaali bana
     * do. @return kitne subfolders asal me bane.
     */
    public static int ensureSubfolders(File projectDir, int n) {
        if (projectDir == null || n <= 0) return 0;
        int created = 0;
        for (String sub : BulkProjects.subfolderNames(n)) {
            File dir = new File(projectDir, sub);
            if (!dir.isDirectory() && (dir.mkdirs() || dir.isDirectory())) created++;
        }
        return created;
    }

    /**
     * Ek project folder ka repair (pure IO): pehle ghayab
     * subfolders, phir runner compare — mukhtalif (ya ghayab) ho
     * to purani file "<runner>.bak_app" me mehfooz karke bundled
     * bytes likh do. Barabar ho to bilkul kuch nahi badalta
     * (idempotent — dusri dafa bhi yahi natija).
     *
     * @return true agar runner asal me badli gayi ho.
     */
    public static boolean repairProjectDir(File projectDir, int n,
                                           String runnerName, byte[] bundledBytes)
        throws Exception {
        if (projectDir == null || runnerName == null || bundledBytes == null) return false;
        ensureSubfolders(projectDir, n);
        File target = new File(projectDir, runnerName);
        byte[] existing = target.isFile() ? readAllBytes(target) : null;
        if (existing != null && Arrays.equals(existing, bundledBytes)) return false;
        if (existing != null) {
            writeAllBytes(new File(projectDir, runnerName + BACKUP_SUFFIX), existing);
        }
        writeAllBytes(target, bundledBytes);
        return true;
    }

    /**
     * v159 — FULL root refresh (pure IO): bundled zip ki HAR
     * root-level file (main runner + helper scripts + template
     * images + fonts waghera jo root par hon) ko project folder
     * ki copy se compare karo; mukhtalif (ya ghayab) ho to purani
     * copy "<naam>.bak_app" me mehfooz karke bundled bytes likh
     * do. Ye is liye zaroori hua ke folder-system conversion me
     * kuch projects ki helper file bhi badli (masalan Project 1
     * ki system_core.py) — sirf main runner refresh kafi nahi.
     *
     * HIFAZAT: sirf wahi files likhi jati hain jo bundled list me
     * hain. User ke outputs (N_Mockups / N_Ready_Wallpapers /
     * N_wallpapers / batches ke andar ki files) or folder me
     * mojood ghair-bundled files (ledger .pNN_done.json, state
     * files) ko kabhi hath nahi lagta — delete to bilkul nahi.
     * Dot-files (.keep / markers) skip hain. Barabar bytes par
     * kuch nahi badalta (idempotent).
     *
     * @return true agar kam az kam ek file asal me badli ho.
     */
    public static boolean repairProjectDirFiles(File projectDir, int n,
                                                List<RootFile> bundledFiles)
        throws Exception {
        if (projectDir == null || bundledFiles == null) return false;
        ensureSubfolders(projectDir, n);
        boolean changed = false;
        for (RootFile f : bundledFiles) {
            if (f == null || f.name == null || f.bytes == null) continue;
            String name = f.name.trim();
            if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) continue;
            if (name.startsWith(".")) continue;
            File target = new File(projectDir, name);
            if (target.isDirectory()) continue;
            byte[] existing = target.isFile() ? readAllBytes(target) : null;
            if (existing != null && Arrays.equals(existing, f.bytes)) continue;
            if (existing != null) {
                writeAllBytes(new File(projectDir, name + BACKUP_SUFFIX), existing);
            }
            writeAllBytes(target, f.bytes);
            changed = true;
        }
        return changed;
    }

    // ------------------------------------------------------------ Android glue

    /** Is install ka versionCode (PackageManager se); na mile to -1. */
    static int currentVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Upgrade-repair ka pass — BulkProjectBundles ke background
     * thread se, installMissing se PEHLE chalta hai. Version barha
     * hi na ho to foran wapas (har aam Dashboard open par koi kaam
     * nahi). Pass ke aakhir me last-seen = current mehfooz ho jata
     * hai (downgrade par bhi, taake dobara upgrade par repair phir
     * chal sake). Har project ki khata alag nigal jati hai.
     */
    public static void repairOnUpgradeIfNeeded(Context ctx) {
        if (ctx == null) return;
        int current = currentVersionCode(ctx);
        if (current <= 0) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int lastSeen = prefs.getInt(KEY_LAST_SEEN, 0);
        if (current == lastSeen) return;
        if (shouldRunRepair(lastSeen, current)) {
            Set<Integer> bundled = BulkDropFolders.bundledNumbers(ctx);
            for (int n : bundled) {
                try {
                    repairOne(ctx, n);
                } catch (Exception e) {
                    // Ek project atak jaye to baqi rukne nahi chahiye,
                    // or app startup kabhi nahi rukta.
                    Logger.logError(LOG_TAG, "Repair fail Project " + n + ": " + e.getMessage());
                }
            }
        }
        prefs.edit().putInt(KEY_LAST_SEEN, current).apply();
    }

    private static void repairOne(Context ctx, int n) throws Exception {
        File dir = BulkProjects.projectDir(n);
        if (!dir.isDirectory()) return; // ghayab folder installMissing ka kaam hai
        BundledFiles bf = readBundledRootFiles(ctx, n);
        if (bf == null || bf.files == null || bf.files.isEmpty()) return;
        // v159: ab sirf main runner nahi — bundled zip ki saari
        // root files refresh hoti hain (helper scripts bhi).
        if (repairProjectDirFiles(dir, n, bf.files)) {
            BulkLog.add("Project " + n + " file refresh ho gaya");
            Logger.logInfo(LOG_TAG, "Project " + n + " files refreshed (script: " + bf.script + ")");
        }
    }

    /** Bundled zip ke andar ki main runner: naam + bytes. */
    static final class BundledRunner {
        final String script;
        final byte[] bytes;
        BundledRunner(String script, byte[] bytes) {
            this.script = script;
            this.bytes = bytes;
        }
    }

    /** v159: bundled zip ki saari root-level files + main script ka naam. */
    static final class BundledFiles {
        final String script;
        final List<RootFile> files;
        BundledFiles(String script, List<RootFile> files) {
            this.script = script;
            this.files = files;
        }
    }

    /**
     * v159: assets wale bundled zip se project root ki HAR file
     * parho (naam + bytes) — readBundledRunner wala hi tareeqa
     * (zip cache copy, poora extract nahi), bas ab sirf runner
     * nahi, tamam root entries. Subfolder entries (fonts/models/
     * data folders) is list me NAHI atin — wo install ke waqt
     * lagti hain; upgrade par un ke bytes v159 me badle hi nahi
     * (sirf root .py files tabdeel huin — conversion ki
     * verification report yahi kehti hai).
     */
    static BundledFiles readBundledRootFiles(Context ctx, int n) throws Exception {
        String assetName = "mockup_project_" + n + ".zip";
        File tempDir = new File(ctx.getCacheDir(), "repairall_" + assetName + "_" + System.currentTimeMillis());
        try {
            File zipCopy = new File(tempDir, assetName);
            File parent = zipCopy.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (InputStream in = ctx.getAssets().open(BulkProjectBundles.ASSETS_DIR + "/" + assetName);
                 OutputStream out = new FileOutputStream(zipCopy)) {
                byte[] buf = new byte[1 << 16];
                int r;
                while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            }
            List<String> entries = BulkProjectInstaller.listEntries(zipCopy);
            String rootFolder = BulkProjects.findProjectRoot(entries);
            if (rootFolder == null) return null;
            String prefix = rootFolder + "/";
            List<String> rootNames = new ArrayList<>();
            for (String e : entries) {
                String norm = e.replace('\\', '/');
                if (norm.startsWith(prefix)) {
                    String rest = norm.substring(prefix.length());
                    if (!rest.isEmpty() && !rest.contains("/")) rootNames.add(rest);
                }
            }
            String script = BulkProjects.detectMainScript(rootNames, n);
            if (script == null) return null;
            List<RootFile> files = new ArrayList<>();
            try (ZipFile zip = new ZipFile(zipCopy)) {
                for (String name : rootNames) {
                    ZipEntry entry = zip.getEntry(prefix + name);
                    if (entry == null || entry.isDirectory()) continue;
                    try (InputStream in = zip.getInputStream(entry);
                         ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[1 << 15];
                        int r;
                        while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                        files.add(new RootFile(name, out.toByteArray()));
                    }
                }
            }
            if (files.isEmpty()) return null;
            return new BundledFiles(script, files);
        } finally {
            BulkProjectInstaller.deleteRecursive(tempDir);
        }
    }

    /**
     * Assets wale bundled zip se main runner parho: zip cache me
     * copy karke ZipFile se sirf runner wali entry nikali jati hai
     * (poora extract nahi hota). Na mile to null.
     */
    static BundledRunner readBundledRunner(Context ctx, int n) throws Exception {
        String assetName = "mockup_project_" + n + ".zip";
        File tempDir = new File(ctx.getCacheDir(), "repair_" + assetName + "_" + System.currentTimeMillis());
        try {
            File zipCopy = new File(tempDir, assetName);
            File parent = zipCopy.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (InputStream in = ctx.getAssets().open(BulkProjectBundles.ASSETS_DIR + "/" + assetName);
                 OutputStream out = new FileOutputStream(zipCopy)) {
                byte[] buf = new byte[1 << 16];
                int r;
                while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            }
            List<String> entries = BulkProjectInstaller.listEntries(zipCopy);
            String rootFolder = BulkProjects.findProjectRoot(entries);
            if (rootFolder == null) return null;
            List<String> rootFiles = new ArrayList<>();
            String prefix = rootFolder + "/";
            for (String e : entries) {
                String norm = e.replace('\\', '/');
                if (norm.startsWith(prefix)) {
                    String rest = norm.substring(prefix.length());
                    if (!rest.isEmpty() && !rest.contains("/")) rootFiles.add(rest);
                }
            }
            String script = BulkProjects.detectMainScript(rootFiles, n);
            if (script == null) return null;
            try (ZipFile zip = new ZipFile(zipCopy)) {
                ZipEntry entry = zip.getEntry(prefix + script);
                if (entry == null) return null;
                try (InputStream in = zip.getInputStream(entry);
                     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[1 << 15];
                    int r;
                    while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                    return new BundledRunner(script, out.toByteArray());
                }
            }
        } finally {
            BulkProjectInstaller.deleteRecursive(tempDir);
        }
    }
}
