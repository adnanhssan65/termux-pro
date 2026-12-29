package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manual-move drop folders (v132): /storage/emulated/0/TermuxMod/Project N/.
 *
 * User file manager se images "TermuxMod/Project N" me daalta hai; app
 * Dashboard / Add Wallpapers / Projects khulte hi unhe khud
 * mockup_project_N/N_wallpapers me MOVE kar deti hai (naam takraye to
 * staging wala _1 suffix, SHA-256 duplicate ho to Duplicates holding,
 * mtime staging commit jesa +1s stagger). Is class ka planning hissa
 * (folder-naam parse, unique naam, fetch plan) PURE hai — unit tests me.
 * IO hissa kabhi delete nahi karta: drop folder se file ya to project me
 * jati hai ya Duplicates holding me; fail ho to wahin rehti hai.
 */
public final class BulkDropFolders {

    private static final String LOG_TAG = "BulkDropFolders";

    public static final String ROOT_NAME = "TermuxMod";

    private static final Pattern DROP_NAME =
        Pattern.compile("(?i)^project\\s+(\\d+)$");

    private BulkDropFolders() {}

    // ------------------------------------------------------------ pure

    /** Drop folder ka naam: "Project 5". */
    public static String dropFolderName(int n) {
        return "Project " + n;
    }

    /** v133: har drop folder me project ki pehchan ke liye preview video ka naam. */
    public static String previewFileName(int n) {
        return "Preview - Project " + n + ".mp4";
    }

    /** Preview video ka bundled asset path. */
    public static String previewAssetPath(int n) {
        return "bulk/previews/p" + n + ".mp4";
    }

    /**
     * "Project N" (case-insensitive, extra spaces ok) se number — sirf
     * jab N known projects me ho, warna -1. Naam kuch aur ho (backup,
     * random folder) to -1: woh folder kabhi nahi chheda jata.
     */
    public static int parseDropFolderName(String name, Set<Integer> knownNumbers) {
        if (name == null || knownNumbers == null) return -1;
        Matcher m = DROP_NAME.matcher(name.trim());
        if (!m.matches()) return -1;
        final int n;
        try {
            n = Integer.parseInt(m.group(1));
        } catch (Exception e) {
            return -1;
        }
        if (n <= 0) return -1;
        return knownNumbers.contains(n) ? n : -1;
    }

    /**
     * Staging commit wala collision rule: naam free ho to wahi, warna
     * base_1.ext, base_2.ext ... (BulkStageActivity.uniqueFile jesa).
     */
    public static String uniqueDestName(String name, Set<String> takenNames) {
        if (name == null || name.isEmpty()) name = "image.jpg";
        if (takenNames == null || !takenNames.contains(name)) return name;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        int i = 1;
        while (true) {
            String candidate = base + "_" + i + ext;
            if (!takenNames.contains(candidate)) return candidate;
            i++;
        }
    }

    /** Fetch plan ki ek entry: source naam -> MOVE (destName) ya DUPLICATE. */
    public static final class FetchAction {
        public static final int MOVE = 0;
        public static final int DUPLICATE = 1;
        public final String sourceName;
        public final int kind;
        public final String destName; // DUPLICATE par null
        FetchAction(String sourceName, int kind, String destName) {
            this.sourceName = sourceName;
            this.kind = kind;
            this.destName = destName;
        }
    }

    /**
     * Fetch plan (pure): source naam naam-order me diye jayen. Jiski
     * SHA-256 destination me pehle se ho -> DUPLICATE (holding me
     * jayegi). Warna MOVE — naam takraye (destination se ya is plan ke
     * pehle wale move se) to uniqueDestName se naya naam. Khaali hash
     * (hash fail) kabhi duplicate nahi gina jata. Inputs mutate nahi hote.
     */
    public static List<FetchAction> planFetch(List<String> sourceNamesInOrder,
                                              Map<String, String> sourceHashes,
                                              Set<String> destNames,
                                              Set<String> destHashes) {
        List<FetchAction> plan = new ArrayList<>();
        if (sourceNamesInOrder == null) return plan;
        Set<String> taken = new HashSet<>();
        if (destNames != null) taken.addAll(destNames);
        Set<String> knownHashes = destHashes != null ? destHashes : new HashSet<>();
        for (String name : sourceNamesInOrder) {
            String hash = sourceHashes != null ? sourceHashes.get(name) : null;
            if (hash != null && !hash.isEmpty() && knownHashes.contains(hash)) {
                plan.add(new FetchAction(name, FetchAction.DUPLICATE, null));
            } else {
                String dest = uniqueDestName(name, taken);
                taken.add(dest);
                plan.add(new FetchAction(name, FetchAction.MOVE, dest));
            }
        }
        return plan;
    }

    /** Recreate jin standard subfolders ko pakka karta hai (naam). */
    public static List<String> standardSubfolderNames(int n) {
        List<String> subs = new ArrayList<>();
        subs.add(BulkProjects.wallpapersDir(n).getName());
        subs.add(BulkProjects.mockupsDir(n).getName());
        subs.add(BulkProjects.readyDir(n).getName());
        return subs;
    }

    // ------------------------------------------------------------ known projects

    /** Known project numbers: projects.conf + disk scan (har screen wala source). */
    public static Set<Integer> knownNumbers() {
        Set<Integer> out = new TreeSet<>();
        try {
            List<BulkProjects.ProjectInfo> all = BulkProjects.mergeProjects(
                ProjectsLauncher.readProjectsList(), BulkProjects.scanDiskProjects());
            for (BulkProjects.ProjectInfo p : all) {
                if (p != null && p.number > 0) out.add(p.number);
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "knownNumbers fail: " + e.getMessage());
        }
        return out;
    }

    public static File rootDir() {
        return new File(BulkProjects.STORAGE_ROOT, ROOT_NAME);
    }

    // ------------------------------------------------------------ creation (create-only)

    /**
     * TermuxMod root + har known project ka drop folder banao (jo na ho).
     * @return int[]{created, alreadyPresent}
     */
    public static int[] ensureDropFolders(Set<Integer> knownNumbers) {
        int created = 0, present = 0;
        File root = rootDir();
        if (root.isDirectory()) {
            present++;
        } else if (root.mkdirs() || root.isDirectory()) {
            created++;
        }
        if (knownNumbers != null) {
            for (int n : knownNumbers) {
                if (n <= 0) continue;
                File dir = new File(root, dropFolderName(n));
                if (dir.isDirectory()) {
                    present++;
                } else if (dir.mkdirs() || dir.isDirectory()) {
                    created++;
                }
            }
        }
        return new int[]{created, present};
    }

    /**
     * v136: TermuxMod root + har known project ka drop folder us ke
     * output subfolders (Mockups / Ready Wallpapers) ke SATH banao.
     * Sirf do jagah istemal hota hai: v136 ki pehli-dafa setup
     * (BulkHomeMigration) or Recreate Folders (manual) — aam app
     * flow me kabhi nahi.
     * @return int[]{created, alreadyPresent}
     */
    public static int[] ensureDropFoldersFull(Set<Integer> knownNumbers) {
        int[] counts = ensureDropFolders(knownNumbers);
        int created = counts[0], present = counts[1];
        if (knownNumbers != null) {
            File root = rootDir();
            for (int n : knownNumbers) {
                if (n <= 0) continue;
                File dir = new File(root, dropFolderName(n));
                String[] subs = {BulkMirror.PAIRS_SUB, BulkMirror.BATCHES_SUB};
                for (String sub : subs) {
                    File s = new File(dir, sub);
                    if (s.isDirectory()) {
                        present++;
                    } else if (s.mkdirs() || s.isDirectory()) {
                        created++;
                    }
                }
            }
        }
        return new int[]{created, present};
    }

    /**
     * v155 (Auto Recreate — owner ka hukm: "folder ni tu ye
     * bnaie khud", DEFAULT par): EK project ka poora drop set
     * (root + Project N + Pairs + Batches) jo na ho bana do —
     * sirf create, kabhi delete nahi. Run / scan / restore se
     * pehle har jagah yahi check lagta hai, taake ghayab folder
     * ki wajah se copies ya registration khamoshi se skip na
     * ho (v154 wala phone masla).
     * @return int[]{created, alreadyPresent}
     */
    public static int[] ensureProjectFolders(int n) {
        if (n <= 0) return new int[]{0, 0};
        Set<Integer> one = new TreeSet<>();
        one.add(n);
        return ensureDropFoldersFull(one);
    }

    /**
     * Ek project ka drop folder (ZIP se naya project ane par).
     * v138: poora set (Mockups / Ready Wallpapers ke sath) banta
     * hai or provision record bhi lag jata hai — sync ki provision
     * pass ise dobara kabhi nahi chhedti.
     */
    public static void ensureForProject(Context ctx, int n) {
        if (n <= 0) return;
        Set<Integer> one = new TreeSet<>();
        one.add(n);
        ensureDropFoldersFull(one);
        markProvisioned(ctx, n);
    }

    // ------------------------------------------------------------ v138: one-time provision

    private static final String PREFS = "bulk_mockup";
    private static final String KEY_PROVISION_PREFIX = "dropfolder_provisioned_";

    /**
     * v138 (PURE): drop folder ki one-time provision SIRF tab jab
     * us project ka provision record mojood na ho. Record lag jane
     * ke baad app wo folder dobara KABHI nahi banati — owner delete
     * kare to delete hi rehta hai (wapas lane ka wahid rasta
     * Permissions -> Recreate Folders hai, jo is record ko nahi
     * chhedta).
     */
    public static boolean shouldProvision(boolean provisionRecorded) {
        return !provisionRecorded;
    }

    /** Project ka provision record laga hai? */
    public static boolean isProvisionRecorded(Context c, int n) {
        if (c == null || n <= 0) return false;
        try {
            return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_PROVISION_PREFIX + n, false);
        } catch (Exception e) {
            return false;
        }
    }

    private static void markProvisioned(Context c, int n) {
        if (c == null || n <= 0) return;
        try {
            SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
            e.putBoolean(KEY_PROVISION_PREFIX + n, true).apply();
        } catch (Exception ignored) {}
    }

    /**
     * v138 — Remove Project par provision record saaf karo:
     * project dobara add ho to us ka TermuxMod folder phir se
     * ek dafa provision ho sakta hai (warna purana record use
     * hamesha ke liye rok deta). Folder khud is se kabhi nahi
     * hatta — TermuxMod/Project N or us ki images Remove
     * Project me hamesha mehfooz rehti hain.
     */
    public static void clearProvisionRecord(Context c, int n) {
        if (c == null || n <= 0) return;
        try {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_PROVISION_PREFIX + n).apply();
        } catch (Exception ignored) {}
    }

    /** Bundled project numbers: assets ke "bulk/projects" zips se. */
    public static Set<Integer> bundledNumbers(Context ctx) {
        Set<Integer> out = new TreeSet<>();
        if (ctx == null) return out;
        try {
            String[] names = ctx.getAssets().list(BulkProjectBundles.ASSETS_DIR);
            if (names != null) {
                for (String name : names) {
                    String base = name;
                    if (base.toLowerCase().endsWith(".zip")) {
                        base = base.substring(0, base.length() - 4);
                    }
                    int n = BulkProjects.parseFolderNumber(base);
                    if (n > 0) out.add(n);
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    /**
     * v138: v136 ki pehli setup (dropfolders_initialized) BUNDLED
     * projects ke folders bana chuki thi — un ke provision records
     * pehle se lagao, taake owner ka delete kiya hua bundled
     * folder provision pass me dobara na ban jaye. Sirf record
     * lagta hai; is step me folder kabhi nahi banta. ZIP-added
     * projects is seeding me NAHI ate (un ka record asal
     * provision ya ZIP-add se hi lagta hai) — yahi wajah hai ke
     * purani ZIP-add wale 15/16/17, jin ke folders v136 init me
     * nahi bane thay, pehli v138 pass me provision ho jate hain.
     */
    public static void seedProvisionRecordsForBundled(Context ctx, Set<Integer> numbers) {
        if (ctx == null || numbers == null) return;
        if (!BulkHomeMigration.isDropInitialized(ctx)) return;
        Set<Integer> bundled = bundledNumbers(ctx);
        for (int n : numbers) {
            if (n > 0 && bundled.contains(n) && !isProvisionRecorded(ctx, n)) {
                markProvisioned(ctx, n);
            }
        }
    }

    /**
     * v138: jin discovered projects ka provision record nahi, un
     * ke liye TermuxMod/Project N (+ Mockups / Ready Wallpapers)
     * EK dafa banao + record lagao. Folder pehle se mojood ho
     * (ZIP-add / Recreate se bana ho) to sirf record lagta hai —
     * kuch dobara nahi banta. Folder ban hi na sake (storage
     * fail) to record NAHI lagta; agli pass me dobara koshish
     * hogi. Record wala project is pass me kabhi nahi chheda
     * jata — owner ka delete kiya folder waisa hi rehta hai.
     * @return is pass me asal me bane (pehle ghayab) folders
     */
    public static int provisionMissing(Context ctx, Set<Integer> numbers) {
        if (ctx == null || numbers == null) return 0;
        int created = 0;
        for (int n : numbers) {
            if (n <= 0 || !shouldProvision(isProvisionRecorded(ctx, n))) continue;
            File dir = new File(rootDir(), dropFolderName(n));
            boolean existed = dir.isDirectory();
            try {
                Set<Integer> one = new TreeSet<>();
                one.add(n);
                ensureDropFoldersFull(one);
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Provision fail Project " + n + ": " + e.getMessage());
                continue;
            }
            if (dir.isDirectory()) {
                if (!existed) created++;
                markProvisioned(ctx, n);
            }
        }
        return created;
    }

    /**
     * Recreate Folders (Permissions): drop folders ka poora set
     * (root + har project ka Project N / Pairs / Batches) —
     * sirf create, kabhi delete nahi.
     * v155 COUNT FIX: pehle yahan ek dusra loop TermuxMod
     * folders ke andar ENGINE-naam wale subfolders (N_wallpapers
     * waghera) bhi gin leta tha — wahi "121 already present"
     * wali phuli hui ghalat count thi (phone par folders asal
     * me ghayab thay, number kuch aur kehta tha). Ab count
     * SIRF wahi hai jo owner ko dikhta hai: is call ke
     * mkdirs/isDirectory ke asal nataij.
     * @return int[]{created, alreadyPresent}
     */
    public static int[] recreateAll(Set<Integer> knownNumbers) {
        return ensureDropFoldersFull(knownNumbers);
    }


    // ------------------------------------------------------------ v171: batch ek folder

    /** File naam ka numeric stem (1.jpg -> 1), warna -1. */
    public static long batchNumericStem(String name) {
        if (name == null || name.startsWith(".")) return -1;
        int dot = name.indexOf('.');
        String stem = dot >= 0 ? name.substring(0, dot) : name;
        if (stem.isEmpty()) return -1;
        try {
            return Long.parseLong(stem);
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * v171 (pure): naye batch ki pehli file ka number EK hi
     * Batches folder me. Folder khaali ho ya mojooda max naye
     * batch ke min se chhota ho to asal number waisay hi
     * (1,2,3...). Warna continuing number — parity wahi jo
     * batch ke min ki hai, taake odd=mockup / even=ready
     * jori kabhi na toote.
     */
    public static long batchBaseNumber(long existingMax, long unitMin) {
        if (unitMin < 0) return -1;
        if (existingMax < unitMin) return unitMin;
        long base = existingMax + 1;
        if ((base % 2) != (unitMin % 2)) base++;
        return base;
    }

    /** v171 (pure): batch file ka EK-folder wala naya naam. */
    public static String batchDestName(long base, long unitMin, String name) {
        long num = batchNumericStem(name);
        if (num < 0 || base < 0 || unitMin < 0) return name;
        int dot = name.indexOf('.');
        String ext = dot >= 0 ? name.substring(dot) : "";
        return (base + (num - unitMin)) + ext;
    }

    // ------------------------------------------------------------ fetch (auto-import)

    /**
     * Har TermuxMod/Project N se images apne project ke wallpapers
     * folder me move karo. Duplicate (SHA-256 destination me mojood) ->
     * Duplicates holding. Har us project ke liye jisne files payin, ek
     * BulkLog line. @return project me move hui kul files.
     */
    public static int fetchAll(Context ctx, Set<Integer> knownNumbers) {
        int totalMoved = 0;
        File root = rootDir();
        if (!root.isDirectory() || knownNumbers == null || knownNumbers.isEmpty()) {
            return 0;
        }
        // Asal drop dirs pehchano (naam case-insensitive mukhtalif ho sakta hai)
        Map<Integer, File> dropDirs = new HashMap<>();
        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!child.isDirectory()) continue;
                int n = parseDropFolderName(child.getName(), knownNumbers);
                if (n > 0 && !dropDirs.containsKey(n)) dropDirs.put(n, child);
            }
        }
        List<Integer> order = new ArrayList<>(dropDirs.keySet());
        Collections.sort(order);
        long anchor = System.currentTimeMillis() / 1000L;
        for (int n : order) {
            try {
                totalMoved += fetchProject(ctx, n, dropDirs.get(n), anchor);
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Fetch fail Project " + n + ": " + e.getMessage());
            }
        }
        return totalMoved;
    }

    /**
     * v159 (pure): ek project ke fetch sources — drop folder ki
     * loose images (hamesha wala rawaj, bilkul waisa hi) AUR —
     * SIRF folder-system project ho to — us ke shared
     * "N_wallpapers" subfolder ki images bhi. Owner ki manzoor
     * shuda sahulat: folder me rakhi images bhi app ke Run se
     * uth jati hain; asal Add Wallpapers → Run flow bilkul
     * waisa hi rehta hai, ye sirf IZAFA hai.
     *
     * Folder-system ki pehchan v158 wali hi hai (BulkProjects.
     * isFolderSystem: N_Mockups + N_Ready_Wallpapers dono
     * mojood). Pairs project par — chahe us ke drop folder me
     * "N_wallpapers" naam ka folder bana bhi ho — subfolder ki
     * files KABHI sources me nahi atin (zero behavior change).
     *
     * Naam takrao: loose file pehle jeet-ti hai; subfolder ki
     * usi naam wali file skip (staging me ek naam ki ek hi file
     * ja sakti hai). Tartib: naam ke hisab se sort (fetchProject
     * pehle se yahi karta hai).
     */
    public static List<File> collectFetchSources(File dropDir, int n) {
        List<File> sources = new ArrayList<>();
        if (dropDir == null || n <= 0 || !dropDir.isDirectory()) return sources;
        Set<String> taken = new HashSet<>();
        File[] files = dropDir.listFiles();
        if (files != null) {
            for (File f : files) {
                // v133: preview video kabhi import nahi hoti (wese bhi
                // video countable nahi — ye check naam se bhi pakka hai)
                if (f.getName().equals(previewFileName(n))) continue;
                if (f.isFile() && BulkProjects.isCountableWallpaper(f.getName())) {
                    sources.add(f);
                    taken.add(f.getName());
                }
            }
        }
        if (BulkProjects.isFolderSystem(dropDir, n)) {
            File inputs = new File(dropDir, n + "_wallpapers");
            File[] sub = inputs.listFiles();
            if (sub != null) {
                for (File f : sub) {
                    if (f.isFile() && BulkProjects.isCountableWallpaper(f.getName())
                        && !taken.contains(f.getName())) {
                        sources.add(f);
                        taken.add(f.getName());
                    }
                }
            }
        }
        sources.sort((a, b) -> a.getName().compareTo(b.getName()));
        return sources;
    }

    private static int fetchProject(Context ctx, int n, File dropDir, long anchor) {
        List<File> sources = collectFetchSources(dropDir, n);
        if (sources.isEmpty()) return 0;

        File destDir = BulkProjects.wallpapersDir(n);
        if (!destDir.exists()) destDir.mkdirs();
        if (!destDir.isDirectory()) return 0;

        Set<String> destNames = new HashSet<>(BulkProjects.listFileNames(destDir));
        Set<String> destHashes = new HashSet<>();
        for (String destName : destNames) {
            if (!BulkProjects.isCountableWallpaper(destName)) continue;
            String h = hashOf(new File(destDir, destName));
            if (!h.isEmpty()) destHashes.add(h);
        }

        List<String> names = new ArrayList<>();
        Map<String, String> sourceHashes = new HashMap<>();
        Map<String, File> byName = new HashMap<>();
        for (File f : sources) {
            names.add(f.getName());
            byName.put(f.getName(), f);
            sourceHashes.put(f.getName(), hashOf(f));
        }

        List<FetchAction> plan = planFetch(names, sourceHashes, destNames, destHashes);
        int moved = 0;
        long step = 0;
        for (FetchAction action : plan) {
            File src = byName.get(action.sourceName);
            if (src == null || !src.exists()) continue;
            if (action.kind == FetchAction.DUPLICATE) {
                // Holding me copy + index; copy pakki ho tab hi source delete
                boolean held = false;
                FileInputStream in = null;
                try {
                    in = new FileInputStream(src);
                    held = BulkDuplicatesStore.addDuplicate(ctx, in,
                        action.sourceName, sourceHashes.get(action.sourceName),
                        System.currentTimeMillis()) != null;
                } catch (Exception e) {
                    Logger.logError(LOG_TAG, "Duplicate divert fail: " + e.getMessage());
                } finally {
                    try { if (in != null) in.close(); } catch (Exception ignored) {}
                }
                if (held) {
                    //noinspection ResultOfMethodCallIgnored
                    src.delete();
                }
            } else {
                File dest = new File(destDir, action.destName);
                if (moveFile(src, dest)) {
                    // Staging commit jesa +1s stagger (order mehfooz rahe)
                    //noinspection ResultOfMethodCallIgnored
                    dest.setLastModified((anchor + step) * 1000L);
                    step++;
                    moved++;
                }
            }
        }
        if (moved > 0) {
            BulkLog.add("Design " + n + " <- " + moved + " wallpapers (manual move)");
        }
        return moved;
    }

    /** renameTo pehle; fail ho to copy + size verify + source delete. */
    private static boolean moveFile(File src, File dest) {
        try {
            if (src.renameTo(dest)) return true;
        } catch (Exception ignored) {}
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(dest);
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            out.flush();
            if (dest.length() != src.length()) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            src.delete();
            return true;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Move fail " + src.getName() + ": " + e.getMessage());
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }
    }

    private static String hashOf(File f) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            return BulkDuplicatesStore.sha256Hex(in);
        } catch (Exception e) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * v133: har drop folder me us project ki ~2s preview video rakho
     * (gallery/file manager me folder ki pehchan ke liye) — SIRF jab
     * file wahan na ho; mojooda file kabhi overwrite nahi hoti.
     * Asset na mile (project bundled na ho) to khamoshi se skip.
     */
    public static void ensurePreviewVideos(Context ctx, Set<Integer> knownNumbers) {
        if (ctx == null || knownNumbers == null) return;
        File root = rootDir();
        for (int n : knownNumbers) {
            if (n <= 0) continue;
            File dropDir = new File(root, dropFolderName(n));
            // v136: video SIRF mojooda drop folder me — folder khud
            // kabhi nahi banta (owner ka delete kiya hua waisa hi)
            if (!dropDir.isDirectory()) continue;
            File dest = new File(dropDir, previewFileName(n));
            if (dest.exists()) continue;
            try (InputStream in = ctx.getAssets().open(previewAssetPath(n));
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[1 << 16];
                int r;
                while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            } catch (Exception e) {
                // Bundled preview na ho to koi baat nahi — video sirf pehchan ke liye hai
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
            }
        }
    }


    // ------------------------------------------------------------ v171: batch sync

    /** Batch abhi likha ja raha ho to itni dair chup rehne par
     *  hi unit uthaya jata hai (manual Gallery Scan force karta hai). */
    static final long BATCH_QUIET_MS = 10000L;

    /**
     * v171 — Batch ka asal masla: runner batch hamesha app-private
     * engine warehouse (Ready_Upload_Batches/<batch-naam>/) me
     * likhta tha, jahan gallery pohanch hi nahi sakti, or shared
     * TermuxMod/Project N/Batches hamesha khaali rehta tha. Ab
     * har sync pass private warehouse ke batch folders ko EK hi
     * shared Batches folder me flatten karke MOVE karta hai —
     * files continuing number 1,2,3... me, alag alag folder
     * nahi — or phir Batches register hota hai taake post
     * gallery album me show ho. Purane private batches bhi isi
     * pass se recover ho jate hain. Caller background thread par ho.
     * @return move hui kul files
     */
    // v177: synchronized — delete cleanup isi lock me batch
    // copies saaf karta hai, sync beech me copies wapas
    // Batches/gallery me nahi la sakta.
    public static synchronized int syncBatches(Context ctx,
                                  Set<Integer> knownNumbers,
                                  boolean force) {
        if (ctx == null || knownNumbers == null || knownNumbers.isEmpty()) {
            return 0;
        }
        int totalMoved = 0;
        java.util.List<Integer> order = new ArrayList<>(knownNumbers);
        Collections.sort(order);
        for (int n : order) {
            if (n <= 0) continue;
            try {
                boolean separate = BulkRunSettings.batchSeparate(
                    BulkRunSettings.batchFolder(ctx),
                    BulkProjects.readBatchFolderChoice(n));
                int moved = syncProjectBatches(n, force, separate);
                totalMoved += moved;
                // v179: batch scan AUTOMATIC FULL — sirf nayi
                // move hui files par nahi. Batches folder me
                // pehle se pari file ki gallery entry miss ho
                // (dost wala case) to ye pass use bhi scan
                // karega, Gallery Scan dabaye baghair.
                if ((moved > 0 || batchesHasMedia(n))
                        && sRegistering.add(n)) {
                    final int fn = n;
                    final Context appCtx = ctx.getApplicationContext();
                    try {
                        new Thread(() -> {
                            try {
                                BulkMediaRegister.registerBatches(appCtx, fn);
                            } catch (Throwable ignored) {
                            } finally {
                                sRegistering.remove(fn);
                            }
                        }).start();
                    } catch (Throwable ignored) {
                        sRegistering.remove(fn);
                    }
                }
                if (!force && batchPendingQuiet(n)) {
                    scheduleBatchRetry(ctx, knownNumbers);
                }
            } catch (Throwable e) {
                Logger.logError(LOG_TAG, "Batch sync fail Project " + n
                    + ": " + e.getMessage());
            }
        }
        return totalMoved;
    }

    /** Batches folder (ya us ke batch subfolder) me media hai? */
    private static boolean batchesHasMedia(int n) {
        File dir = new File(new File(rootDir(), dropFolderName(n)),
            BulkMirror.BATCHES_SUB);
        File[] kids = dir.listFiles();
        if (kids == null) return false;
        for (File k : kids) {
            if (k.isFile() && isBatchMedia(k.getName())) return true;
            if (k.isDirectory()) {
                File[] inner = k.listFiles();
                if (inner != null) {
                    for (File f : inner) {
                        if (f.isFile() && isBatchMedia(f.getName())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Batch abhi bann raha hai (quiet gate par ruka hua)? */
    private static boolean batchPendingQuiet(int n) {
        long now = System.currentTimeMillis();
        File[] warehouses = {
            BulkProjects.warehouseDir(n),
            new File(new File(rootDir(), dropFolderName(n)),
                "Ready_Upload_Batches")};
        for (File w : warehouses) {
            if (w == null || !w.isDirectory()) continue;
            File[] kids = w.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                if (k.isFile() && isBatchMedia(k.getName())
                        && now - k.lastModified() >= 0
                        && now - k.lastModified() < BATCH_QUIET_MS) {
                    return true;
                }
                if (k.isDirectory()) {
                    File[] inner = k.listFiles();
                    if (inner == null) continue;
                    for (File f : inner) {
                        if (f.isFile() && isBatchMedia(f.getName())
                                && now - f.lastModified() >= 0
                                && now - f.lastModified()
                                    < BATCH_QUIET_MS) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean sBatchRetryScheduled = false;
    // v179 crash guard: register thread pile-up na ho —
    // ek project ka ek hi register pass ek waqt me
    private static final java.util.Set<Integer> sRegistering =
        java.util.Collections.synchronizedSet(new HashSet<>());

    /**
     * v179: quiet gate par ruka batch khud uth jaye — ek
     * delayed pass, taake batch bante hi gallery me aye,
     * app dobara kholne ka intezar na ho.
     */
    private static synchronized void scheduleBatchRetry(
            final Context ctx, final Set<Integer> knownNumbers) {
        if (sBatchRetryScheduled) return;
        sBatchRetryScheduled = true;
        final Set<Integer> known = new HashSet<>(knownNumbers);
        final Context appCtx = ctx.getApplicationContext();
        try {
            new Thread(() -> {
                try {
                    Thread.sleep(BATCH_QUIET_MS + 1000L);
                } catch (InterruptedException ignored) {}
                synchronized (BulkDropFolders.class) {
                    sBatchRetryScheduled = false;
                }
                try {
                    syncBatches(appCtx, known, false);
                } catch (Throwable ignored) {}
            }).start();
        } catch (Throwable ignored) {
            sBatchRetryScheduled = false;
        }
    }

    private static int syncProjectBatches(int n, boolean force,
                                          boolean separate) {
        File batchesDir = new File(new File(rootDir(), dropFolderName(n)),
            BulkMirror.BATCHES_SUB);
        if (!batchesDir.exists()) batchesDir.mkdirs();
        if (!batchesDir.isDirectory()) return 0;
        // v172 TESTING FIX: batch do jagah banta hai — kuch
        // runners engine warehouse me, zyada tar shared
        // TermuxMod/Project N/Ready_Upload_Batches me. Dono
        // source sync hon, warna Ek/Alag/Poochho ka asar hi
        // nahi hota or batch gallery me nahi ata.
        int total = 0;
        total += syncBatchWarehouse(n, BulkProjects.warehouseDir(n),
            batchesDir, force, separate);
        File sharedWarehouse = new File(
            new File(rootDir(), dropFolderName(n)),
            "Ready_Upload_Batches");
        total += syncBatchWarehouse(n, sharedWarehouse,
            batchesDir, force, separate);
        return total;
    }

    private static int syncBatchWarehouse(int n, File warehouse,
                                          File batchesDir,
                                          boolean force,
                                          boolean separate) {
        if (warehouse == null || !warehouse.isDirectory()) return 0;

        // Units: har batch subfolder (purana pehle) + warehouse
        // ki loose media ek unit. Naam wala folder gallery me
        // nahi jata — sirf us ki files, ek hi Batches me.
        java.util.List<File> units = new ArrayList<>();
        java.util.List<File> loose = new ArrayList<>();
        File[] kids = warehouse.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.isDirectory()) units.add(k);
                else if (k.isFile() && isBatchMedia(k.getName())) loose.add(k);
            }
        }
        units.sort((a, b) -> {
            int byTime = Long.compare(a.lastModified(), b.lastModified());
            return byTime != 0 ? byTime : a.getName().compareTo(b.getName());
        });

        int moved = 0;
        for (File unit : units) {
            // v171 Batch Folder: Alag ho to batch apne naam ke
            // folder me (Batches/<batch-naam>/, asal 1,2,3 naam);
            // Ek ho to sab ek hi Batches me continuing number.
            File destDir = separate
                ? separateBatchDir(batchesDir, unit.getName()) : batchesDir;
            moved += moveBatchUnit(unit, destDir, force, separate);
            // Khaali batch folder saaf (files ja chuki hon to)
            File[] left = unit.listFiles();
            if (left != null && left.length == 0) unit.delete();
        }
        if (!loose.isEmpty()) {
            File destDir = separate
                ? separateBatchDir(batchesDir,
                    BulkProjects.defaultBatchName(warehouse, n))
                : batchesDir;
            moved += moveBatchFiles(loose, destDir, force, separate);
        }
        if (moved > 0) {
            BulkLog.add("Design " + n + " batch Batches folder me aa gaya ("
                + moved + " files)");
        }
        return moved;
    }

    private static boolean isBatchMedia(String name) {
        if (name == null || name.startsWith(".")) return false;
        String low = name.toLowerCase();
        return low.endsWith(".jpg") || low.endsWith(".jpeg")
            || low.endsWith(".png") || low.endsWith(".mp4")
            || low.endsWith(".webp");
    }

    /** Alag batch folder: Batches/<naam>, naam takraye to -2, -3. */
    private static File separateBatchDir(File batchesDir, String name) {
        String clean = name == null ? "" : name.trim()
            .replaceAll("[^A-Za-z0-9 _-]", "_");
        if (clean.isEmpty()) clean = "Batch";
        File dir = new File(batchesDir, clean);
        int suffix = 2;
        while (dir.isFile()) {
            dir = new File(batchesDir, clean + "-" + suffix++);
        }
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static int moveBatchUnit(File unitDir, File batchesDir,
                                     boolean force, boolean separate) {
        java.util.List<File> files = new ArrayList<>();
        File[] kids = unitDir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (k.isFile() && isBatchMedia(k.getName())) files.add(k);
            }
        }
        return moveBatchFiles(files, batchesDir, force, separate);
    }

    private static int moveBatchFiles(java.util.List<File> files,
                                      File batchesDir, boolean force,
                                      boolean separate) {
        if (files == null || files.isEmpty()) return 0;
        long newest = 0;
        long unitMin = -1;
        for (File f : files) {
            newest = Math.max(newest, f.lastModified());
            long num = batchNumericStem(f.getName());
            if (num >= 0 && (unitMin < 0 || num < unitMin)) unitMin = num;
        }
        // Batch abhi bann raha ho sakta hai — chup honay tak ruko
        if (!force && System.currentTimeMillis() - newest < BATCH_QUIET_MS) {
            return 0;
        }
        files.sort((a, b) -> {
            long na = batchNumericStem(a.getName());
            long nb = batchNumericStem(b.getName());
            if (na >= 0 && nb >= 0 && na != nb) return Long.compare(na, nb);
            if (na >= 0 && nb < 0) return -1;
            if (na < 0 && nb >= 0) return 1;
            return a.getName().compareTo(b.getName());
        });
        long existingMax = 0;
        Set<String> taken = new HashSet<>();
        File[] existing = batchesDir.listFiles();
        if (existing != null) {
            for (File e : existing) {
                taken.add(e.getName());
                long num = batchNumericStem(e.getName());
                if (num > existingMax) existingMax = num;
            }
        }
        long base = batchBaseNumber(existingMax, unitMin);
        int moved = 0;
        for (File f : files) {
            // Alag folder me asal naam (1,2,3) hi rehta hai;
            // ek folder me continuing number lagta hai.
            String destName = separate ? f.getName()
                : batchDestName(base, unitMin, f.getName());
            if (taken.contains(destName)) {
                destName = uniqueDestName(destName, taken);
            }
            File dest = new File(batchesDir, destName);
            if (moveFilePreserve(f, dest)) {
                taken.add(destName);
                moved++;
            }
        }
        return moved;
    }

    /** Move (rename, warna copy-verify-delete), mtime mehfooz. */
    private static boolean moveFilePreserve(File src, File dest) {
        long mtime = src.lastModified();
        try {
            if (src.renameTo(dest)) {
                dest.setLastModified(mtime);
                return true;
            }
        } catch (Exception ignored) {}
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        } catch (Exception e) {
            return false;
        }
        if (dest.length() != src.length()) {
            dest.delete();
            return false;
        }
        dest.setLastModified(mtime);
        return src.delete();
    }

    /**
     * Ek pass: folder check + preview videos (sirf mojooda
     * folders me), phir fetch. Dashboard / Add /
     * Projects ke khulne par background thread se chalaya
     * jata hai. (v161: registration is pass me nahi — sirf
     * manual Gallery Scan se hoti hai.)
     * v155 LIFECYCLE (owner ka naya final rule — v136/v138 wala
     * "delete kiya folder wapas nahi banta" usool khatam):
     * AUTO RECREATE DEFAULT hai — jahan folder chahiye wahan
     * pehle check hota hai, na ho to app KHUD bana leti hai
     * (start/sync, run, scan — har jagah). Is liye ye pass ab
     * BILA SHART tamam known projects ka poora drop set
     * (Project N + Pairs + Batches) ensure karti hai; provision
     * records ab folder banne ko NAHI rokte (wo sirf purani
     * pehchan ke liye rehte hain). Sirf create hota hai —
     * delete kabhi nahi.
     * @return project me move hui kul files
     */
    public static int syncNow(Context ctx) {
        // v176 CRASH GUARD: ye pass Dashboard/Projects/Add ke
        // background thread se chalta hai — yahan koi bhi
        // ghalti poori app band kar deti thi (crash report).
        // Ab fail ho to sirf ye pass rukega, app nahi.
        try {
        Set<Integer> known = knownNumbers();
        if (known.isEmpty()) return 0;
        // v155: Auto Recreate — ghayab drop folders khud bante
        // hain (provision record ka gate khatam)
        ensureDropFoldersFull(known);
        // v135: Preview Video ka master switch (Control Panel) OFF ho
        // to video kabhi copy nahi hoti — Auto ON ho tab bhi nahi.
        // v136: videos bhi sirf MOJOOD drop folders me jati hain.
        if (BulkRecreateSettings.mayCopyVideos(BulkRecreateSettings.videosAuto(ctx),
                BulkRecreateSettings.videosEnabled(ctx))) {
            ensurePreviewVideos(ctx, known);
        }
        int fetched = fetchAll(ctx, known);
        // v171: batch warehouse se EK shared Batches folder me
        // (gallery album) — owner ka hukm, batch show hona chahiye
        try { syncBatches(ctx, known, false); } catch (Exception ignored) {}
        // v161: syncNow me AUTOMATIC registration khatam (Auto
        // Scan option hi owner ne hata di) — registration sirf
        // manual Gallery Scan (galleryScanNow) se hoti hai.
        return fetched;
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "syncNow fail (app mehfooz): " + t);
            return 0;
        }
    }

    // ------------------------------------------------------------ v154: manual gallery scan

    /**
     * v154 — More Settings ke "Gallery Scan" button ka ek-dafa
     * ka manual pass: tamam known projects ki Pairs files jo
     * abhi register nahi huin, ek dafa register ho jati hain.
     * v161 se yehi EK wahid registration rasta hai (automatic
     * Auto Scan khatam). Caller background thread par bulaye.
     * @return register hui kul files
     */
    public static int galleryScanNow(Context ctx) {
        if (ctx == null) return 0;
        // v171: manual scan purane private batches bhi force
        // utha kar EK Batches folder me lata hai, phir register
        try { syncBatches(ctx, knownNumbers(), true); }
        catch (Exception ignored) {}
        return BulkMediaRegister.registerAllProjects(ctx, knownNumbers());
    }
}
