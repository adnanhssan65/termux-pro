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
            } else if (k.isFile() && shouldDelete(k.getName(), kind)) {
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
                if (kind == KIND_TAYAAR) {
                    gone.addAll(registeredGhosts(ctx, n));
                }
                scanGone(ctx, gone);
                BulkMediaRegister.pruneRegistered(ctx, n, gone);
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
                List<String> ghosts = registeredGhosts(ctx, n);
                if (files.isEmpty()) {
                    scanGone(ctx, ghosts);
                    BulkMediaRegister.pruneRegistered(ctx, n, ghosts);
                    return 0;
                }
                File backup = new File(BulkProjects.STORAGE_ROOT,
                    ".mockup_backup_" + n);
                deleteRecursive(backup);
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
                scanGone(ctx, gone);
                BulkMediaRegister.pruneRegistered(ctx, n, gone);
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

    /** Registry ke ghayab shared paths (asal file nahi hai). */
    private static List<String> registeredGhosts(Context ctx, int n) {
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
            return ghostPaths(keys, sharedRoot, existing);
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    /**
     * Purana bulk_scan_gone tareeka: delete hue paths ko media
     * scan kar do, gallery entry khud hat jati hai. 50 ke
     * chunk, jaisa runner karta aya hai.
     */
    private static void scanGone(Context ctx, List<String> paths) {
        if (ctx == null || paths == null || paths.isEmpty()) return;
        List<String> uniq = new ArrayList<>(new HashSet<>(paths));
        for (int i = 0; i < uniq.size(); i += 50) {
            List<String> chunk = uniq.subList(
                i, Math.min(uniq.size(), i + 50));
            try {
                MediaScannerConnection.scanFile(ctx,
                    chunk.toArray(new String[0]), null, null);
            } catch (Throwable ignored) {}
        }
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

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteRecursive(k);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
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
