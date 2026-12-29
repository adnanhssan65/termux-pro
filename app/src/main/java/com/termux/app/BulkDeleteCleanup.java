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
 * v180 — count/delete ek hi roots, sab designs:
 *  - Asal wajah: card count apne design folder ki shared
 *    copies (Pairs / N_Mockups / N_Ready_Wallpapers) ginta
 *    tha, runner delete sirf engine folders
 *    ($HOME/mockup_project_N/N_Mockups...) dekhta tha.
 *    Engine khaali ho (batch/migration ke baad) to runner
 *    "0/0 koi file nahi mili" kehta tha, aur app ki
 *    pre-cleanup counted copies backup ke baghair
 *    permanently ura deti thi — Restore ke paas kuch
 *    bachta hi nahi tha.
 *  - Ab har Delete option app khud karti hai (Warehouse
 *    wala purana rasta hi): engine + shared/Pairs/legacy/
 *    folder-system + Batches/warehouse, sab apne design
 *    folder ki copies backup me ja kar gallery scan-gone
 *    se saaf hoti hain. Report asal tadaad ki hai, 0/0
 *    wala jhoota message nahi.
 *  - TikTok ya kisi dusre folder ki file kabhi delete
 *    nahi hoti, count me bhi nahi ati — gallery saaf ka
 *    matlab sirf apne folder ki copies + un ki entry.
 *  - Restore bhi app karti hai: backup engine me wapas,
 *    phir shared gallery copies (Pairs/folder/legacy jo
 *    mojood hon) dobara ban kar register hoti hain, taake
 *    count/gallery me wapas dikhen. Live/video bhi sath.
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
     * Delete ka backup rasta (pure, v180): har root ki copy
     * backup ke andar engine wali jagah par jati hai —
     * mockup copies N_Mockups me, ready N_Ready_Wallpapers
     * me, batch Ready_Upload_Batches me, input
     * N_wallpapers me. Ek hi output ki kai copies (engine
     * + Pairs + legacy) ek hi backup jagah par milti hain.
     * Dusre folder (TikTok/DCIM) ka koi rasta nahi (null).
     */
    public static String backupRelFor(int n, String rootName,
                                      String relPath) {
        if (n <= 0 || rootName == null || relPath == null
                || relPath.isEmpty()) return null;
        String rel = relPath.replace('\\', '/');
        String base = rel.substring(rel.lastIndexOf('/') + 1);
        if ("shared".equals(rootName)
                || (n + "_wallpapers").equals(rootName)) {
            return n + "_wallpapers/" + base;
        }
        return oldCopyBackupRel(n, rootName, rel);
    }

    /**
     * Is kind ke delete roots ke naam (pure, v180) — count
     * walay roots (Pairs / N_Mockups / N_Ready_Wallpapers)
     * lazmi shamil hain, sath engine/legacy/batch copies.
     * TikTok/DCIM/other folder kabhi root nahi.
     */
    public static List<String> deleteRootNames(int n, int kind) {
        List<String> out = new ArrayList<>();
        if (n <= 0) return out;
        if (kind == KIND_WAREHOUSE) {
            out.add(BulkMirror.BATCHES_SUB);
            out.add("Ready_Upload_Batches");
            return out;
        }
        if (kind == KIND_INPUT) {
            out.add(n + "_wallpapers");
            out.add("shared");
            return out;
        }
        if (kind == KIND_TAYAAR || kind == KIND_MOCKUPS) {
            out.add(BulkProjects.folderMockupsSub(n));
            out.add(BulkProjects.folderReadySub(n));
            out.add(BulkMirror.PAIRS_SUB);
            out.add(BulkMirror.MOCKUPS_SUB);
            out.add(BulkMirror.READY_SUB);
            out.add(BulkMirror.BATCHES_SUB);
            out.add("Ready_Upload_Batches");
        }
        return out;
    }

    /**
     * Restore par shared gallery copies kin roots me dobara
     * banti hain (pure, v180): folder-system root mojood ho
     * to wohi, warna Pairs; legacy Mockups/Ready folder
     * mojood ho to woh bhi. Koi root na ho to Pairs (count
     * wahi ginta hai, wapas dikhna lazmi hai).
     */
    public static List<String> restoreSharedRootNames(
            int n, boolean mockup,
            boolean folderRootExists, boolean legacyRootExists) {
        List<String> out = new ArrayList<>();
        if (n <= 0) return out;
        if (folderRootExists) {
            out.add(mockup ? BulkProjects.folderMockupsSub(n)
                : BulkProjects.folderReadySub(n));
        } else {
            out.add(BulkMirror.PAIRS_SUB);
        }
        if (legacyRootExists) {
            out.add(mockup ? BulkMirror.MOCKUPS_SUB
                : BulkMirror.READY_SUB);
        }
        return out;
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

    /**
     * Delete roots (v180): sirf apne design folder ki
     * copies — engine ($HOME/mockup_project_N) + shared
     * TermuxMod/Project N (Pairs, legacy Mockups/Ready
     * Wallpapers, folder-system N_Mockups/
     * N_Ready_Wallpapers, Batches, dono warehouse).
     * Count walay roots inhi me hain; TikTok/DCIM/other
     * folder kabhi root nahi. Engine pehle hai taake
     * backup ki asal copy wahi bane, baqi copies usi
     * backup jagah par dedupe ho jayen.
     */
    private static List<Root> rootsFor(int n, int kind) {
        List<Root> roots = new ArrayList<>();
        File shared = BulkProjects.sharedProjectDir(n);
        if (kind == KIND_TAYAAR || kind == KIND_MOCKUPS) {
            roots.add(new Root(BulkProjects.mockupsDir(n),
                BulkProjects.folderMockupsSub(n), true));
            roots.add(new Root(BulkProjects.readyDir(n),
                BulkProjects.folderReadySub(n), true));
            roots.add(new Root(BulkProjects.pairsDir(n),
                BulkMirror.PAIRS_SUB, true));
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
            roots.add(new Root(new File(shared, BulkMirror.BATCHES_SUB),
                BulkMirror.BATCHES_SUB, true));
            roots.add(new Root(new File(shared, "Ready_Upload_Batches"),
                "Ready_Upload_Batches", true));
            roots.add(new Root(BulkProjects.warehouseDir(n),
                "Ready_Upload_Batches", true));
        } else if (kind == KIND_WAREHOUSE) {
            roots.add(new Root(new File(shared, BulkMirror.BATCHES_SUB),
                BulkMirror.BATCHES_SUB, true));
            roots.add(new Root(new File(shared, "Ready_Upload_Batches"),
                "Ready_Upload_Batches", true));
            roots.add(new Root(BulkProjects.warehouseDir(n),
                "Ready_Upload_Batches", true));
        } else if (kind == KIND_INPUT) {
            // Engine input + shared drop ki loose copies +
            // N_wallpapers subfolder. Preview video mehfooz.
            roots.add(new Root(BulkProjects.wallpapersDir(n),
                n + "_wallpapers", false));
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
            // v180: engine copies bhi — count shared se ata
            // hai, engine me pari asal copies design ko
            // Delete list me dikhayen taake saaf ho saken
            roots.add(new Root(BulkProjects.mockupsDir(n),
                BulkProjects.folderMockupsSub(n), true));
            roots.add(new Root(BulkProjects.readyDir(n),
                BulkProjects.folderReadySub(n), true));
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
     * Har Delete option app khud karti hai (v180, Warehouse
     * wala purana rasta hi sab par): apne design folder ki
     * tamam copies — engine, Pairs, legacy, folder-system,
     * Batches/warehouse (kind ke hisab se) — backup
     * (.mockup_backup_N) me ja kar gallery scan-gone se
     * saaf hoti hain. Ek hi output ki kai copies ek hi
     * backup jagah par dedupe hoti hain (naam+size barabar
     * ho tab hi; warna _1 suffix, koi copy zaya nahi).
     * Purana backup nahi urta. TikTok/DCIM/other folder
     * kabhi root nahi, un ki gallery entry bhi nahi
     * chhooti. Caller pehle syncNow kar chuka ho (warehouse
     * copies Batches me aa kar yahin saaf hon) aur
     * background thread par ho.
     * @return saaf hui copies ki asal tadaad
     */
    public static int deleteDesign(Context ctx, int n, int kind) {
        if (ctx == null || n <= 0) return 0;
        if (kind != KIND_TAYAAR && kind != KIND_MOCKUPS
                && kind != KIND_INPUT && kind != KIND_WAREHOUSE) {
            return 0;
        }
        try {
            synchronized (BulkDropFolders.class) {
                List<Root> roots = rootsFor(n, kind);
                List<File> files = new ArrayList<>();
                List<String> backupRels = new ArrayList<>();
                for (Root root : roots) {
                    List<File> rf = new ArrayList<>();
                    List<String> rr = new ArrayList<>();
                    collect(root, n, kind, rf, rr);
                    for (int i = 0; i < rf.size(); i++) {
                        String rel = backupRelFor(n, root.name, rr.get(i));
                        if (rel == null) continue;
                        files.add(rf.get(i));
                        backupRels.add(rel);
                    }
                }
                List<String> ghosts = kind == KIND_INPUT
                    ? new ArrayList<>()
                    : registeredGhosts(ctx, n, kind);
                if (files.isEmpty()) {
                    BulkMediaRegister.pruneRegistered(
                        ctx, n, scanGone(ctx, ghosts));
                    return 0;
                }
                File backup = new File(BulkProjects.STORAGE_ROOT,
                    ".mockup_backup_" + n);
                //noinspection ResultOfMethodCallIgnored
                backup.mkdirs();
                try {
                    File nomedia = new File(backup, ".nomedia");
                    //noinspection ResultOfMethodCallIgnored
                    nomedia.createNewFile();
                } catch (Exception ignored) {}
                List<String> gone = new ArrayList<>(ghosts);
                java.util.Map<String, Long> movedSizes =
                    new java.util.HashMap<>();
                int moved = 0;
                for (int i = 0; i < files.size(); i++) {
                    File src = files.get(i);
                    String rel = backupRels.get(i);
                    long size = src.length();
                    Long already = movedSizes.get(rel);
                    if (already != null && already == size) {
                        // Wohi output ki dusri copy — asal
                        // backup me ja chuki hai, ye copy
                        // gallery samet saaf
                        if (src.delete() || !src.exists()) {
                            gone.add(src.getAbsolutePath());
                            moved++;
                        }
                        continue;
                    }
                    File dst = uniqueFile(new File(backup, rel));
                    if (moveVerified(src, dst)) {
                        movedSizes.put(rel, size);
                        gone.add(src.getAbsolutePath());
                        moved++;
                    }
                }
                // Khaali subfolders saaf, asal roots wapas
                // (folder-system pehchan/count 0 par barqarar)
                for (Root root : roots) {
                    if (root.recursive) pruneEmptyDirs(root.dir);
                    //noinspection ResultOfMethodCallIgnored
                    root.dir.mkdirs();
                }
                BulkMediaRegister.pruneRegistered(
                    ctx, n, scanGone(ctx, gone));
                if (moved > 0) {
                    BulkLog.add("Design " + n + " delete gallery"
                        + " saaf (" + moved + " files backup me)");
                }
                return moved;
            }
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "delete fail Design " + n + ": " + t);
            return 0;
        }
    }

    /** Warehouse / Batch delete — deleteDesign wala hi rasta. */
    public static int warehouseDelete(Context ctx, int n) {
        return deleteDesign(ctx, n, KIND_WAREHOUSE);
    }

    /** Purani copies ka ek-rasta — ab Tayaar Maal wala hi delete. */
    public static int oldCopiesCleanup(Context ctx, int n) {
        return deleteDesign(ctx, n, KIND_TAYAAR);
    }

    /**
     * Backup se Wapas Lao (Restore, v180 app khud):
     * backup ki har file engine wali jagah par wapas
     * (naam takraye to _back suffix, runner wala usool),
     * phir mockup/ready ki shared gallery copies dobara
     * banti hain (folder-system/Pairs/legacy jo mojood
     * hon) aur register hoti hain — count/gallery me
     * wapas dikhti hain, sirf engine me chhupi nahi
     * rehtin. Warehouse wapas aye to batch sync use
     * Batches + gallery me le ata hai. Live/video bhi.
     * Caller background thread par ho.
     * @return wapas ayi files ki tadaad
     */
    public static int restoreBackup(Context ctx, int n) {
        if (ctx == null || n <= 0) return 0;
        try {
            synchronized (BulkDropFolders.class) {
                File backup = new File(BulkProjects.STORAGE_ROOT,
                    ".mockup_backup_" + n);
                if (!backup.isDirectory()) return 0;
                List<File> files = new ArrayList<>();
                List<String> rels = new ArrayList<>();
                collectBackup(backup, "", files, rels);
                if (files.isEmpty()) return 0;
                File engine = BulkProjects.projectDir(n);
                List<File> restoredMockups = new ArrayList<>();
                List<File> restoredReady = new ArrayList<>();
                boolean warehouseBack = false;
                int moved = 0;
                for (int i = 0; i < files.size(); i++) {
                    String rel = rels.get(i);
                    File dst = new File(engine, rel);
                    if (dst.exists()) dst = backFile(dst);
                    if (!moveVerified(files.get(i), dst)) continue;
                    moved++;
                    if (rel.startsWith(
                            BulkProjects.folderMockupsSub(n) + "/")) {
                        restoredMockups.add(dst);
                    } else if (rel.startsWith(
                            BulkProjects.folderReadySub(n) + "/")) {
                        restoredReady.add(dst);
                    } else if (rel.startsWith(
                            "Ready_Upload_Batches/")) {
                        warehouseBack = true;
                    }
                }
                if (moved == 0) return 0;
                // Backup khaali ho gaya ho to folder bhi saaf
                pruneEmptyDirs(backup);
                File[] left = backup.listFiles();
                if (left != null && left.length == 1
                        && ".nomedia".equals(left[0].getName())) {
                    //noinspection ResultOfMethodCallIgnored
                    left[0].delete();
                    //noinspection ResultOfMethodCallIgnored
                    backup.delete();
                }
                // Shared gallery copies dobara (count wahi
                // ginta hai) + register, taake wapas dikhen
                File shared = BulkProjects.sharedProjectDir(n);
                List<String> scanPaths = new ArrayList<>();
                copyRestoredShared(n, shared, restoredMockups, true,
                    scanPaths);
                copyRestoredShared(n, shared, restoredReady, false,
                    scanPaths);
                if (warehouseBack) {
                    try {
                        java.util.Set<Integer> one =
                            new java.util.TreeSet<>();
                        one.add(n);
                        BulkDropFolders.syncBatches(ctx, one, true);
                    } catch (Throwable ignored) {}
                }
                if (!scanPaths.isEmpty()) scanGone(ctx, scanPaths);
                try {
                    BulkMediaRegister.registerProject(ctx, n);
                } catch (Throwable ignored) {}
                BulkLog.add("Design " + n + " backup se wapas ("
                    + moved + " files)");
                return moved;
            }
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "restore fail Design " + n + ": " + t);
            return 0;
        }
    }

    /** Backup tree ki media files (rel path ke sath). */
    private static void collectBackup(File dir, String prefix,
                                      List<File> out,
                                      List<String> rels) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String rel = prefix.isEmpty() ? k.getName()
                : prefix + "/" + k.getName();
            if (k.isDirectory()) {
                if (!k.getName().startsWith(".")) {
                    collectBackup(k, rel, out, rels);
                }
            } else if (k.isFile() && isDeleteMedia(k.getName())) {
                out.add(k);
                rels.add(rel);
            }
        }
    }

    /** Restore naam takrao: 1.jpg -> 1_back1.jpg (runner usool). */
    private static File backFile(File dst) {
        String path = dst.getAbsolutePath();
        int dot = path.lastIndexOf('.');
        String base = dot > 0 ? path.substring(0, dot) : path;
        String ext = dot > 0 ? path.substring(dot) : "";
        int k = 1;
        File cand;
        do {
            cand = new File(base + "_back" + k + ext);
            k++;
        } while (cand.exists());
        return cand;
    }

    /** Restored engine files ki shared gallery copies banao. */
    private static void copyRestoredShared(int n, File shared,
                                           List<File> restored,
                                           boolean mockup,
                                           List<String> scanPaths) {
        if (restored.isEmpty()) return;
        boolean folderRoot = new File(shared, mockup
            ? BulkProjects.folderMockupsSub(n)
            : BulkProjects.folderReadySub(n)).isDirectory();
        boolean legacyRoot = new File(shared, mockup
            ? BulkMirror.MOCKUPS_SUB : BulkMirror.READY_SUB)
            .isDirectory();
        for (String rootName : restoreSharedRootNames(
                n, mockup, folderRoot, legacyRoot)) {
            File dir = new File(shared, rootName);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            for (File src : restored) {
                File dst = new File(dir, src.getName());
                if (dst.isFile() && dst.length() == src.length()) {
                    continue;
                }
                if (dst.exists()) dst = backFile(dst);
                if (copyVerified(src, dst)) {
                    scanPaths.add(dst.getAbsolutePath());
                }
            }
        }
    }

    /** Copy + size verify (source rehta hai, mtime mehfooz). */
    private static boolean copyVerified(File src, File dst) {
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
        return true;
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
