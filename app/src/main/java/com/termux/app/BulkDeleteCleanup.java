package com.termux.app;

import android.content.Context;
import android.media.MediaScannerConnection;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * v177 — Delete ke baad gallery asal me saaf.
 *
 * Asal masla: runner ka purana delete sirf Mockups/Ready
 * (ya Input, ya Ready_Upload_Batches warehouse) chhoota tha.
 * v171 se batch copies EK shared "Batches" folder me rehti
 * hain aur gallery me register hoti hain — woh copies kisi
 * delete option se delete hi nahi hoti theen. Designs empty
 * (0/0) dikhte thay, gallery bhari rehti thi. Backup restore
 * wali copies bhi isi raste se Batches me aa kar phir delete
 * nahi hoti theen, jabke nayi outputs delete ho jati theen.
 *
 * Hal purana tareeka hi hai, koi naya system nahi:
 *  - Tayaar Maal / Sirf Mockups delete se pehle us design ki
 *    batch copies (Batches + dono warehouse + Pairs) bhi
 *    delete hoti hain; asal tayaar maal ka backup runner
 *    pehle ki tarah banata hai, batch dobara ban sakta hai.
 *  - Warehouse delete ab app khud karti hai: Batches samet
 *    sab batch copies backup (.mockup_backup_N, runner wala
 *    hi folder) me jati hain, taake Restore [5] unhe wapas
 *    la sake. Backup me jagah Ready_Upload_Batches ke andar
 *    rakhi jati hai, is liye restore ke baad purana batch
 *    sync unhe Batches me le ja kar register kar deta hai.
 *  - Input delete se pehle shared drop copies bhi saaf hoti
 *    hain, warna fetch unhe wapas input me le ata tha.
 *  - Gallery entry hatane ka tareeka runner wala hi hai:
 *    delete hue path ko media scan kar do (bulk_scan_gone).
 *    Koi gallery-database query/delete wala naya ghost-purge nahi.
 *  - Registry me reh gaye ghayab paths bhi usi scan se saaf
 *    hote hain aur un ke record prune ho jate hain, taake
 *    delete ki hui tasveer dobara register na ho.
 *
 * v178 — purani pari copies ka saaf rasta (purana tareeka hi):
 *  - Asal gap: counts sirf Wallpapers/Mockups/Ready gintay
 *    hain; Batches/warehouse aur shared "Mockups" /
 *    "Ready Wallpapers" mirror copies (runner ki
 *    gallery_pair_copy) count me nahi ateen. Design 0/0/0
 *    ho kar Delete list se chhup jata tha, gallery bhari
 *    rehti thi aur cleanup tak pohanch hi nahi hoti thi.
 *  - Ab khaali design purani copies ke sath list me dikhta
 *    hai (leftoverCount), aur wahi purane Delete options
 *    saaf karte hain: Tayaar Maal sab copies, Sirf Mockups
 *    sirf mockup copies (Ready mehfooz), Warehouse/Batch
 *    backup me (Restore wapas la sakta hai).
 *  - Input/DCIM in options se kabhi nahi chhoote; live/video
 *    copies bhi media me shamil hain.
 *  - Warehouse delete purana backup NAHI urata — nayi copies
 *    usi backup me mil jati hain, taake pehle delete ka
 *    Restore bhi mehfooz rahe.
 *  - Ek saaf rasta: Delete list ki ek row se tamam khaali
 *    designs ki purani copies ek hi dafa backup me ja kar
 *    gallery se saaf hoti hain (oldCopiesCleanup) — 31
 *    designs alag alag Delete dabana nahi parta.
 *  - Registry prune scan ki kamyabi se bandha hai: jis path
 *    ka scan callback na aye, us ka record rehta hai taake
 *    agli dafa ghost scan dobara ho — saboot pehle nahi urta.
 *  - File manager se delete ki hui files ki ghost gallery
 *    entries BulkMediaRegister.purgeGhostEntries khud saaf
 *    karta hai (sirf TermuxMod scope, file gayab ho tab hi,
 *    DCIM mehfooz) — manual kuch nahi karna parta.
 *
 * Planning hissa PURE hai (unit tests); IO hissa caller ke
 * background thread par chalta hai aur kabhi crash nahi karta.
 */
public final class BulkDeleteCleanup {

    private static final String LOG_TAG = "BulkDeleteCleanup";

    public static final int KIND_NONE = 0;
    public static final int KIND_TAYAAR = 1;
    public static final int KIND_MOCKUPS = 2;
    public static final int KIND_INPUT = 3;
    public static final int KIND_WAREHOUSE = 4;
    public static final int KIND_RESTORE = 5;

    private BulkDeleteCleanup() {}

    // ------------------------------------------------------------ pure

    /** Delete ke qabil media (runner wali img_exts + live video). */
    public static boolean isDeleteMedia(String name) {
        if (name == null || name.startsWith(".")) return false;
        String n = name.toLowerCase();
        return n.endsWith(".jpg") || n.endsWith(".jpeg")
            || n.endsWith(".png") || n.endsWith(".webp")
            || n.endsWith(".heic") || n.endsWith(".avif")
            || n.endsWith(".mp4") || n.endsWith(".mov")
            || n.endsWith(".m4v") || n.endsWith(".mkv")
            || n.endsWith(".avi") || n.endsWith(".3gp")
            || n.endsWith(".webm") || n.endsWith(".wmv")
            || n.endsWith(".flv") || n.endsWith(".ts")
            || n.endsWith(".mpg") || n.endsWith(".mpeg");
    }

    /**
     * Naam ke shuru ka number: "1.jpg" -> 1, restore wala
     * "1_back1.jpg" -> 1, backup wala "1_1.jpg" -> 1.
     * Number se shuru na ho to -1.
     */
    public static long leadingNumber(String name) {
        if (name == null || name.isEmpty()) return -1;
        int i = 0;
        while (i < name.length() && Character.isDigit(name.charAt(i))) i++;
        if (i == 0) return -1;
        try {
            return Long.parseLong(name.substring(0, i));
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Is kind ke delete me ye file jayegi? (pure)
     * Sirf Mockups par batch/Pairs me se sirf odd number
     * (mockup) wali; restore wali "_back" naam bhi odd/even
     * se pehchani jati hai. Baqi kinds par sab media.
     */
    public static boolean shouldDelete(String name, int kind) {
        if (!isDeleteMedia(name)) return false;
        if (kind == KIND_MOCKUPS) {
            long num = leadingNumber(name);
            return num > 0 && num % 2L == 1L;
        }
        return kind == KIND_TAYAAR || kind == KIND_INPUT
            || kind == KIND_WAREHOUSE;
    }

    /** Sirf-mockup wala root (shared mirror / folder-system). */
    public static boolean isMockupOnlyRoot(String rootName) {
        return rootName != null
            && (BulkMirror.MOCKUPS_SUB.equals(rootName)
                || rootName.endsWith("_Mockups"));
    }

    /** Sirf-ready wala root (shared mirror / folder-system). */
    public static boolean isReadyOnlyRoot(String rootName) {
        return rootName != null
            && (BulkMirror.READY_SUB.equals(rootName)
                || rootName.endsWith("_Ready_Wallpapers"));
    }

    /** Batch/warehouse wala root. */
    public static boolean isBatchRoot(String rootName) {
        return BulkMirror.BATCHES_SUB.equals(rootName)
            || "Ready_Upload_Batches".equals(rootName);
    }

    /**
     * Root ke hisab se delete faisla (pure, v178):
     *  - Sirf Mockups: mockup-only root ki har media (naam
     *    parity jo bhi ho), ready-only root bilkul mehfooz,
     *    Batches/Pairs/warehouse me sirf odd (mockup) wali.
     *  - Tayaar Maal: tamam copy roots ki sab media.
     *  - Warehouse: sirf batch roots; Pairs/mirror Ready
     *    aur Mockups mehfooz.
     *  - Input: sirf shared drop roots; DCIM kabhi root nahi.
     */
    public static boolean shouldDeleteInRoot(String rootName,
                                             String name, int kind) {
        if (!isDeleteMedia(name) || rootName == null) return false;
        if (kind == KIND_INPUT) {
            return "shared".equals(rootName)
                || (rootName.endsWith("_wallpapers")
                    && !rootName.contains("Ready"));
        }
        if (kind == KIND_WAREHOUSE) return isBatchRoot(rootName);
        if (kind == KIND_MOCKUPS) {
            if (isReadyOnlyRoot(rootName)) return false;
            if (isMockupOnlyRoot(rootName)) return true;
            long num = leadingNumber(name);
            return num > 0 && num % 2L == 1L;
        }
        return kind == KIND_TAYAAR;
    }

    /**
     * Purani copies walay roots ke naam (pure, v178): ye
     * copies card counts me nahi ateen, is liye in ki mojoodgi
     * khaali design ko Delete list me dikhati hai.
     */
    public static List<String> leftoverRootNames(int n) {
        List<String> out = new ArrayList<>();
        out.add(BulkMirror.BATCHES_SUB);
        out.add("Ready_Upload_Batches");
        out.add(BulkMirror.PAIRS_SUB);
        out.add(BulkMirror.MOCKUPS_SUB);
        out.add(BulkMirror.READY_SUB);
        out.add(BulkProjects.folderMockupsSub(n));
        out.add(BulkProjects.folderReadySub(n));
        return out;
    }

    /**
     * Warehouse backup ke andar jagah (pure): har batch copy
     * Ready_Upload_Batches ke andar jati hai taake runner ka
     * Restore [5] use wapas warehouse me rakhe aur purana
     * batch sync use Batches + gallery me le aye.
     *  - Batches ki loose file (Ek Folder) -> Batch_Gallery/
     *  - Batches/<naam>/file (Alag Folder) -> <naam>/file
     *  - Ready_Upload_Batches/<naam>/file -> <naam>/file
     *  - engine warehouse ki file bhi waisi hi
     */
    public static String warehouseBackupRel(String rootName, String relPath) {
        if (relPath == null || relPath.isEmpty()) return null;
        String rel = relPath.replace('\\', '/');
        if (BulkMirror.BATCHES_SUB.equals(rootName)
                && !rel.contains("/")) {
            return "Ready_Upload_Batches/Batch_Gallery/" + rel;
        }
        return "Ready_Upload_Batches/" + rel;
    }

    /**
     * Ek-rasta purani copies ka backup rasta (pure): mirror
     * copies asal engine folders me wapas (Restore wahi se
     * lata hai), Pairs parity se, batch warehouse me.
     * Input/DCIM ka koi rasta nahi (null).
     */
    public static String oldCopyBackupRel(int n, String rootName,
                                          String relPath) {
        if (n <= 0 || rootName == null || relPath == null
                || relPath.isEmpty()) return null;
        String rel = relPath.replace('\\', '/');
        String base = rel.substring(rel.lastIndexOf('/') + 1);
        if (BulkMirror.MOCKUPS_SUB.equals(rootName)
                || BulkProjects.folderMockupsSub(n).equals(rootName)) {
            return BulkProjects.folderMockupsSub(n) + "/" + base;
        }
        if (BulkMirror.READY_SUB.equals(rootName)
                || BulkProjects.folderReadySub(n).equals(rootName)) {
            return BulkProjects.folderReadySub(n) + "/" + base;
        }
        if (BulkMirror.PAIRS_SUB.equals(rootName)) {
            long num = leadingNumber(base);
            if (num <= 0) return null;
            return (num % 2L == 1L
                ? BulkProjects.folderMockupsSub(n)
                : BulkProjects.folderReadySub(n)) + "/" + base;
        }
        if (BulkMirror.BATCHES_SUB.equals(rootName)
                || "Ready_Upload_Batches".equals(rootName)) {
            return warehouseBackupRel(rootName, rel);
        }
        return null;
    }

    /**
     * Registry ke ghayab paths (pure): registered entryKeys
     * ("path|signature") me se woh paths jo shared project
     * folder ke andar hain lekin asal file ghayab hai.
     * Inhe purane bulk_scan_gone tareeke se scan karke
     * gallery entry hatayi jati hai.
     */
    public static List<String> ghostPaths(Set<String> registeredKeys,
                                          String sharedRoot,
                                          Set<String> existingPaths) {
        List<String> out = new ArrayList<>();
        if (registeredKeys == null || sharedRoot == null) return out;
        Set<String> existing = existingPaths != null
            ? existingPaths : new HashSet<>();
        Set<String> seen = new HashSet<>();
        for (String key : registeredKeys) {
            if (key == null) continue;
            int bar = key.lastIndexOf('|');
            String path = bar > 0 ? key.substring(0, bar) : key;
            if (!path.startsWith(sharedRoot + "/")) continue;
            if (existing.contains(path)) continue;
            if (seen.add(path)) out.add(path);
        }
        out.sort(String::compareTo);
        return out;
    }

    /**
     * Kind ke hisab se ghost paths (pure, v178): Tayaar /
     * Warehouse par sab ghayab registered paths; Sirf Mockups
     * par sirf odd-number (mockup) walay — Ready ki gallery
     * entry mehfooz rehti hai.
     */
    public static List<String> ghostPathsForKind(
            Set<String> registeredKeys, String sharedRoot,
            Set<String> existingPaths, int kind) {
        List<String> all = ghostPaths(
            registeredKeys, sharedRoot, existingPaths);
        if (kind != KIND_MOCKUPS) return all;
        List<String> out = new ArrayList<>();
        for (String path : all) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            long num = leadingNumber(name);
            if (num > 0 && num % 2L == 1L) out.add(path);
        }
        return out;
    }

    // ------------------------------------------------------------ roots

    private static final class Root {
        final File dir;
        final String name;
        final boolean recursive;
        Root(File dir, String name, boolean recursive) {
            this.dir = dir;
            this.name = name;
            this.recursive = recursive;
        }
    }

    private static List<Root> rootsFor(int n, int kind) {
        List<Root> roots = new ArrayList<>();
        File shared = BulkProjects.sharedProjectDir(n);
        if (kind == KIND_TAYAAR || kind == KIND_MOCKUPS
                || kind == KIND_WAREHOUSE) {
            roots.add(new Root(new File(shared, BulkMirror.BATCHES_SUB),
                BulkMirror.BATCHES_SUB, true));
            roots.add(new Root(new File(shared, "Ready_Upload_Batches"),
                "Ready_Upload_Batches", true));
            roots.add(new Root(BulkProjects.warehouseDir(n),
                "Ready_Upload_Batches", true));
            if (kind != KIND_WAREHOUSE) {
                roots.add(new Root(BulkProjects.pairsDir(n),
                    BulkMirror.PAIRS_SUB, true));
                // v178: runner ki gallery_pair_copy wali shared
                // mirror copies + folder-system copies — v177
                // inhe chhoota hi nahi tha, gallery bhari rehti
                // thi. Sirf Mockups par ready roots plan me
                // mehfooz hain (shouldDeleteInRoot).
                roots.add(new Root(new File(shared,
                    BulkMirror.MOCKUPS_SUB),
                    BulkMirror.MOCKUPS_SUB, true));
                roots.add(new Root(new File(shared,
                    BulkProjects.folderMockupsSub(n)),
                    BulkProjects.folderMockupsSub(n), true));
                roots.add(new Root(new File(shared,
                    BulkMirror.READY_SUB),
                    BulkMirror.READY_SUB, true));
                roots.add(new Root(new File(shared,
                    BulkProjects.folderReadySub(n)),
                    BulkProjects.folderReadySub(n), true));
            }
        } else if (kind == KIND_INPUT) {
            // Shared drop ki loose copies + N_wallpapers subfolder.
            // Engine input runner khud backup karke delete karta hai.
            roots.add(new Root(shared, "shared", false));
            roots.add(new Root(new File(shared, n + "_wallpapers"),
                n + "_wallpapers", false));
        }
        return roots;
    }

    private static void collect(Root root, int n, int kind,
                                List<File> out, List<String> rels) {
        collectInto(root.dir, root, "", n, kind, out, rels);
    }

    private static void collectInto(File dir, Root root, String prefix,
                                    int n, int kind,
                                    List<File> out, List<String> rels) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String rel = prefix.isEmpty() ? k.getName()
                : prefix + "/" + k.getName();
            if (k.isDirectory()) {
                if (root.recursive && !k.getName().startsWith(".")) {
                    collectInto(k, root, rel, n, kind, out, rels);
                }
            } else if (k.isFile() && shouldDeleteInRoot(
                    root.name, k.getName(), kind)) {
                // Drop folder ki preview video pehchan hai, delete nahi
                if (kind == KIND_INPUT
                        && k.getName().equals(
                            BulkDropFolders.previewFileName(n))) {
                    continue;
                }
                out.add(k);
                rels.add(rel);
            }
        }
    }

    /**
     * Is design ki purani gallery copies ki tadaad (v178):
     * Batches + dono warehouse + shared mirror/folder copies.
     * Card counts (Wallpapers/Mockups/Ready) se alag hisaab
     * hai — har design in copies ke sath
     * Delete list me dikhta hai taake purane Delete options
     * se saaf ho sake. Input/DCIM is ginti me kabhi nahi.
     * Caller list refresh par hai; sirf folder listing hai.
     */
    public static int leftoverCount(int n) {
        if (n <= 0) return 0;
        try {
            File shared = BulkProjects.sharedProjectDir(n);
            List<Root> roots = new ArrayList<>();
            roots.add(new Root(new File(shared, BulkMirror.BATCHES_SUB),
                BulkMirror.BATCHES_SUB, true));
            roots.add(new Root(new File(shared, "Ready_Upload_Batches"),
                "Ready_Upload_Batches", true));
            roots.add(new Root(BulkProjects.warehouseDir(n),
                "Ready_Upload_Batches", true));
            roots.add(new Root(BulkProjects.pairsDir(n),
                BulkMirror.PAIRS_SUB, true));
            roots.add(new Root(new File(shared, BulkMirror.MOCKUPS_SUB),
                BulkMirror.MOCKUPS_SUB, true));
            roots.add(new Root(new File(shared, BulkMirror.READY_SUB),
                BulkMirror.READY_SUB, true));
            roots.add(new Root(new File(shared,
                BulkProjects.folderMockupsSub(n)),
                BulkProjects.folderMockupsSub(n), true));
            roots.add(new Root(new File(shared,
                BulkProjects.folderReadySub(n)),
                BulkProjects.folderReadySub(n), true));
            List<File> files = new ArrayList<>();
            List<String> rels = new ArrayList<>();
            for (Root root : roots) {
                collect(root, n, KIND_TAYAAR, files, rels);
            }
            return files.size();
        } catch (Throwable t) {
            return 0;
        }
    }

    // ------------------------------------------------------------ glue

    /**
     * Runner delete se PEHLE ki safai (Tayaar / Mockups /
     * Input): batch/shared copies delete + scan-gone +
     * registry prune. Caller background thread par ho;
     * dispatch ka syncNow is se pehle ho chuka hota hai taake
     * warehouse ki bachi copies Batches me aa kar yahin saaf
     * hon, baad me wapas na ayen.
     * @return delete hui copies ki tadaad
     */
    public static int cleanupBeforeRunner(Context ctx, int n, int kind) {
        if (ctx == null || n <= 0) return 0;
        if (kind != KIND_TAYAAR && kind != KIND_MOCKUPS
                && kind != KIND_INPUT) {
            return 0;
        }
        try {
            synchronized (BulkDropFolders.class) {
                List<File> files = new ArrayList<>();
                List<String> rels = new ArrayList<>();
                for (Root root : rootsFor(n, kind)) {
                    collect(root, n, kind, files, rels);
                }
                List<String> gone = new ArrayList<>();
                int deleted = 0;
                for (File f : files) {
                    String path = f.getAbsolutePath();
                    try {
                        if (f.delete() || !f.exists()) {
                            gone.add(path);
                            deleted++;
                        }
                    } catch (Exception ignored) {}
                }
                if (kind == KIND_TAYAAR || kind == KIND_MOCKUPS) {
                    gone.addAll(registeredGhosts(ctx, n, kind));
                }
                BulkMediaRegister.pruneRegistered(
                    ctx, n, scanGone(ctx, gone));
                if (deleted > 0) {
                    BulkLog.add("Design " + n + " batch/gallery copies"
                        + " saaf (" + deleted + " files)");
                }
                return deleted;
            }
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "cleanup fail Design " + n + ": " + t);
            return 0;
        }
    }

    /**
     * Warehouse / Batch delete (app khud): Batches samet sab
     * batch copies backup me, gallery scan-gone se saaf.
     * Backup runner wala hi folder hai aur sirf aakhri delete
     * ka rehta hai — Restore [5] inhe wapas la sakta hai.
     * @return backup me gayi files ki tadaad
     */
    public static int warehouseDelete(Context ctx, int n) {
        if (ctx == null || n <= 0) return 0;
        try {
            synchronized (BulkDropFolders.class) {
                List<Root> roots = rootsFor(n, KIND_WAREHOUSE);
                List<File> files = new ArrayList<>();
                List<String> backupRels = new ArrayList<>();
                for (Root root : roots) {
                    List<File> rf = new ArrayList<>();
                    List<String> rr = new ArrayList<>();
                    collect(root, n, KIND_WAREHOUSE, rf, rr);
                    for (int i = 0; i < rf.size(); i++) {
                        files.add(rf.get(i));
                        backupRels.add(
                            warehouseBackupRel(root.name, rr.get(i)));
                    }
                }
                List<String> ghosts =
                    registeredGhosts(ctx, n, KIND_WAREHOUSE);
                if (files.isEmpty()) {
                    BulkMediaRegister.pruneRegistered(
                        ctx, n, scanGone(ctx, ghosts));
                    return 0;
                }
                File backup = new File(BulkProjects.STORAGE_ROOT,
                    ".mockup_backup_" + n);
                // v178: purana backup NAHI urta — nayi batch
                // copies usi me mil jati hain (uniqueFile naam
                // takraye to _1 lagata hai), taake pehle delete
                // ka Restore bhi mehfooz rahe.
                //noinspection ResultOfMethodCallIgnored
                backup.mkdirs();
                try {
                    File nomedia = new File(backup, ".nomedia");
                    //noinspection ResultOfMethodCallIgnored
                    nomedia.createNewFile();
                } catch (Exception ignored) {}
                List<String> gone = new ArrayList<>(ghosts);
                int moved = 0;
                for (int i = 0; i < files.size(); i++) {
                    File src = files.get(i);
                    String rel = backupRels.get(i);
                    if (rel == null) continue;
                    File dst = uniqueFile(new File(backup, rel));
                    if (moveVerified(src, dst)) {
                        gone.add(src.getAbsolutePath());
                        moved++;
                    }
                }
                // Khaali batch subfolders bhi saaf, asal folders wapas
                for (Root root : roots) {
                    pruneEmptyDirs(root.dir);
                    //noinspection ResultOfMethodCallIgnored
                    root.dir.mkdirs();
                }
                BulkMediaRegister.pruneRegistered(
                    ctx, n, scanGone(ctx, gone));
                if (moved > 0) {
                    BulkLog.add("Design " + n + " warehouse/batch"
                        + " gallery saaf (" + moved + " files backup me)");
                }
                return moved;
            }
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "warehouse delete fail Design "
                + n + ": " + t);
            return 0;
        }
    }

    /**
     * Ek saaf rasta (v178): khaali design ki tamam purani
     * copies — Batches, dono warehouse, Pairs, shared mirror
     * (Mockups / Ready Wallpapers) aur folder-system copies,
     * live/video samet — backup me ja kar gallery se saaf.
     * Purana backup nahi urta, Restore [5] sab wapas la sakta
     * hai. Input/DCIM kabhi root nahi. Caller sirf khaali
     * (0/0/0) designs par bulata hai; background thread par ho.
     * @return backup me gayi files ki tadaad
     */
    public static int oldCopiesCleanup(Context ctx, int n) {
        if (ctx == null || n <= 0) return 0;
        try {
            synchronized (BulkDropFolders.class) {
                File shared = BulkProjects.sharedProjectDir(n);
                List<Root> roots = new ArrayList<>();
                roots.add(new Root(new File(shared,
                    BulkMirror.BATCHES_SUB), BulkMirror.BATCHES_SUB, true));
                roots.add(new Root(new File(shared,
                    "Ready_Upload_Batches"), "Ready_Upload_Batches", true));
                roots.add(new Root(BulkProjects.warehouseDir(n),
                    "Ready_Upload_Batches", true));
                roots.add(new Root(BulkProjects.pairsDir(n),
                    BulkMirror.PAIRS_SUB, true));
                roots.add(new Root(new File(shared,
                    BulkMirror.MOCKUPS_SUB), BulkMirror.MOCKUPS_SUB, true));
                roots.add(new Root(new File(shared,
                    BulkMirror.READY_SUB), BulkMirror.READY_SUB, true));
                roots.add(new Root(new File(shared,
                    BulkProjects.folderMockupsSub(n)),
                    BulkProjects.folderMockupsSub(n), true));
                roots.add(new Root(new File(shared,
                    BulkProjects.folderReadySub(n)),
                    BulkProjects.folderReadySub(n), true));
                List<File> files = new ArrayList<>();
                List<String> backupRels = new ArrayList<>();
                for (Root root : roots) {
                    List<File> rf = new ArrayList<>();
                    List<String> rr = new ArrayList<>();
                    collect(root, n, KIND_TAYAAR, rf, rr);
                    for (int i = 0; i < rf.size(); i++) {
                        String rel = oldCopyBackupRel(
                            n, root.name, rr.get(i));
                        if (rel == null) continue;
                        files.add(rf.get(i));
                        backupRels.add(rel);
                    }
                }
                List<String> gone = new ArrayList<>(
                    registeredGhosts(ctx, n, KIND_TAYAAR));
                if (!files.isEmpty()) {
                    File backup = new File(BulkProjects.STORAGE_ROOT,
                        ".mockup_backup_" + n);
                    //noinspection ResultOfMethodCallIgnored
                    backup.mkdirs();
                    try {
                        File nomedia = new File(backup, ".nomedia");
                        //noinspection ResultOfMethodCallIgnored
                        nomedia.createNewFile();
                    } catch (Exception ignored) {}
                    int moved = 0;
                    for (int i = 0; i < files.size(); i++) {
                        File src = files.get(i);
                        File dst = uniqueFile(
                            new File(backup, backupRels.get(i)));
                        if (moveVerified(src, dst)) {
                            gone.add(src.getAbsolutePath());
                            moved++;
                        }
                    }
                    for (Root root : roots) {
                        pruneEmptyDirs(root.dir);
                        //noinspection ResultOfMethodCallIgnored
                        root.dir.mkdirs();
                    }
                    BulkMediaRegister.pruneRegistered(
                        ctx, n, scanGone(ctx, gone));
                    if (moved > 0) {
                        BulkLog.add("Design " + n + " purani gallery"
                            + " copies saaf (" + moved
                            + " files backup me)");
                    }
                    return moved;
                }
                BulkMediaRegister.pruneRegistered(
                    ctx, n, scanGone(ctx, gone));
                return 0;
            }
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "old copies cleanup fail Design "
                + n + ": " + t);
            return 0;
        }
    }

    /** Registry ke ghayab shared paths (asal file nahi hai). */
    private static List<String> registeredGhosts(
            Context ctx, int n, int kind) {
        try {
            Set<String> keys = BulkMediaRegister.registeredKeys(ctx, n);
            String sharedRoot =
                BulkProjects.sharedProjectDir(n).getAbsolutePath();
            Set<String> existing = new HashSet<>();
            for (String key : keys) {
                int bar = key.lastIndexOf('|');
                String path = bar > 0 ? key.substring(0, bar) : key;
                if (new File(path).exists()) existing.add(path);
            }
            return ghostPathsForKind(keys, sharedRoot, existing, kind);
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    /**
     * Purana bulk_scan_gone tareeka: delete hue paths ko media
     * scan kar do, gallery entry khud hat jati hai. 50 ke
     * chunk, jaisa runner karta aya hai. v178: fire-forget
     * nahi — har path ke scan callback ka intezar hota hai
     * (chunk par mehdood waqt), aur sirf kamyab scan walay
     * paths wapas milte hain. Registry prune sirf inhi par
     * hota hai; scan fail/timeout ho to record rehta hai aur
     * agli dafa ghost scan dobara hota hai — saboot nahi urta.
     * Koi gallery-database query/delete (ghost-purge) nahi.
     * @return jin paths ka scan callback aa gaya
     */
    private static List<String> scanGone(Context ctx,
                                         List<String> paths) {
        List<String> done = new ArrayList<>();
        if (ctx == null || paths == null || paths.isEmpty()) return done;
        List<String> uniq = new ArrayList<>(new HashSet<>(paths));
        Set<String> succeeded = new HashSet<>();
        for (int i = 0; i < uniq.size(); i += 50) {
            List<String> chunk = uniq.subList(
                i, Math.min(uniq.size(), i + 50));
            CountDownLatch latch = new CountDownLatch(chunk.size());
            try {
                MediaScannerConnection.scanFile(ctx,
                    chunk.toArray(new String[0]), null,
                    (scannedPath, uri) -> {
                        synchronized (succeeded) {
                            succeeded.add(scannedPath);
                        }
                        latch.countDown();
                    });
                latch.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable ignored) {}
        }
        for (String path : uniq) {
            if (succeeded.contains(path)) done.add(path);
        }
        return done;
    }

    private static File uniqueFile(File dst) {
        if (!dst.exists()) return dst;
        String path = dst.getAbsolutePath();
        int dot = path.lastIndexOf('.');
        String base = dot > 0 ? path.substring(0, dot) : path;
        String ext = dot > 0 ? path.substring(dot) : "";
        int k = 1;
        File cand;
        do {
            cand = new File(base + "_" + k + ext);
            k++;
        } while (cand.exists());
        return cand;
    }

    /** Copy + size verify, phir source delete (mtime mehfooz). */
    private static boolean moveVerified(File src, File dst) {
        long mtime = src.lastModified();
        File parent = dst.getParentFile();
        if (parent != null) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
            return false;
        }
        if (dst.length() != src.length()) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        dst.setLastModified(mtime);
        return src.delete() || !src.exists();
    }


    private static void pruneEmptyDirs(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.isDirectory()) {
                    pruneEmptyDirs(k);
                    //noinspection ResultOfMethodCallIgnored
                    k.delete();
                }
            }
        }
    }
}
