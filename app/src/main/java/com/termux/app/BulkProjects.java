package com.termux.app;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Termux Mod — projects ki shared logic (v124).
 *
 * Ye class zyada tar pure Java hai (Android dependency nahi) taake is ki
 * unit tests chal saken: project number pehchanna, main script pehchanna,
 * ZIP ke andar project folder pehchanna, alias / projects.conf lines
 * banana or pehle se mojood hain ya nahi check karna.
 *
 * Convention (owner ki asal, tamam projects ke liye aik jesi):
 *   folder:  $HOME/mockup_project_<N>  (v136: engine app ke andar
 *            chhupa hai — shared storage me sirf TermuxMod/Project N
 *            drop folders dikhte hain, mockup_project_<N> wahan
 *            kabhi nahi banta)
 *   chalana: python <script> process|del|batch <N>
 *   aliases: w<N> = process, b<N> = batch, d<N> = delete
 */
public final class BulkProjects {

    public static final String STORAGE_ROOT = "/storage/emulated/0";

    /**
     * v136: Termux HOME ka path (TermuxConstants.TERMUX_HOME_DIR_PATH
     * ke barabar — ye class pure rehne ke liye literal rakhti hai;
     * BulkV136Test dono ki barabari verify karta hai). Tamam project
     * ENGINE folders ab yahin bante hain: file manager me nazar nahi
     * ate, or shared storage par mockup_project_<N> kabhi nahi banta.
     */
    public static final String HOME_PATH = "/data/data/com.termux/files/home";

    private static final Pattern NAME_NUMBER = Pattern.compile("(?i)project\\s*[-_ ]?\\s*(\\d+)");
    private static final Pattern CMD_NUMBER = Pattern.compile("(?i)^\\s*w\\s*(\\d+)\\s*$");
    private static final Pattern FOLDER_NUMBER = Pattern.compile("(?i)^mockup_project_(\\d+)$");
    private static final Pattern BARE_ALIAS = Pattern.compile("^\\s*([wbd])(\\d+)\\s*$");

    private BulkProjects() {}

    /** Ek project ki mukammal maloomat jo dashboard / chooser me chahiye. */
    public static final class ProjectInfo {
        public final int number;          // -1 = number maloom nahi
        public final String name;         // andar ka naam (conf wala), masalan "Project 8"
        public final String workCmd;      // null = chalane ki command nahi ban saki
        public final String batchCmd;
        public final String deleteCmd;
        public final boolean fromConf;

        ProjectInfo(int number, String name, String workCmd, String batchCmd, String deleteCmd, boolean fromConf) {
            this.number = number;
            this.name = name;
            this.workCmd = workCmd;
            this.batchCmd = batchCmd;
            this.deleteCmd = deleteCmd;
            this.fromConf = fromConf;
        }

        /** Is project ka asal folder (number ho to), warna null. */
        public File dir() {
            return number > 0 ? projectDir(number) : null;
        }

        /** Dikhai dene wala naam — v166 final: "Design 8". */
        public String displayName() {
            return BulkProjects.displayName(name, number);
        }
    }

    // ------------------------------------------------------------ numbers / names

    /**
     * v166 final (pure): dikhai dene wala naam — Project ki jagah
     * Design. Andar ka naam (projects.conf, folder, prefs) bilkul
     * waisa hi rehta hai; sirf UI par "Project 8" ki jagah
     * "Design 8" dikhta hai. Custom naam me bhi Project/Design
     * wala lafz badal jata hai; khaali naam par number se banta hai.
     */
    public static String displayName(String name, int number) {
        String s = name == null ? "" : name.trim();
        if (s.isEmpty()) return number > 0 ? "Design " + number : "";
        s = s.replaceAll("(?i)\\bprojects\\b", "Designs");
        s = s.replaceAll("(?i)\\bproject\\b", "Design");
        return s;
    }

    public static String projectDirName(int n) {
        return "mockup_project_" + n;
    }

    /** v133 wali jagah — TermuxMod folder ke andar (v136 migration ka SOURCE 1). */
    public static File newProjectDir(int n) {
        return new File(new File(STORAGE_ROOT, "TermuxMod"), projectDirName(n));
    }

    /** v134/v135 wali jagah — storage root par (v136 migration ka SOURCE 2). */
    public static File oldProjectDir(int n) {
        return new File(STORAGE_ROOT, projectDirName(n));
    }

    /** v136: ENGINE ki asal jagah — Termux HOME ke andar (chhupa hua). */
    public static File homeProjectDir(int n) {
        return new File(HOME_PATH, projectDirName(n));
    }

    /**
     * Location ka faisla (pure) — v133/v134 wala resolution, ab
     * SIRF ek legacy helper (tests ke liye mehfooz). v136 me
     * projectDir() is ko istemal NAHI karta: engine hamesha $HOME
     * me hota hai, purani jagahen sirf migration ke sources hain.
     */
    public static File pickProjectDir(File newDir, File oldDir,
                                      boolean newExists, boolean oldExists) {
        if (oldExists) return oldDir;
        if (newExists) return newDir;
        return oldDir;
    }

    /**
     * Project ka ASAL (engine) folder — v136: hamesha $HOME ke
     * andar. App ka har kaam (counts, run, batch, delete, staging
     * commit, Ready Assets, drop-fetch) isi ko istemal karta hai.
     * Shared storage par ye folder kabhi nahi banta.
     */
    public static File projectDir(int n) {
        return homeProjectDir(n);
    }

    public static File wallpapersDir(int n) {
        return new File(projectDir(n), n + "_wallpapers");
    }

    /**
     * v167 live-video marker: design folder me ".live_video" file
     * ho to woh video design hai — sirf usi par video input count/
     * show logic chalti hai. Naye video designs ke ZIP me ye file
     * shamil hogi, har dafa app update nahi chahiye. Bina marker
     * walay design me video aa bhi jaye to count/show par koi
     * asar nahi — baqi sab pehle jaisa exact.
     */
    public static final String LIVE_VIDEO_MARKER = ".live_video";
    /** LIVE mode: 0 Sirf Images (default), 1 Sirf Video, 2 Dono. */
    public static volatile int sLiveMode = 0;

    /** Marker pehchan (pure): is folder me .live_video hai? */
    public static boolean hasLiveVideoMarker(File designDir) {
        return designDir != null
            && new File(designDir, LIVE_VIDEO_MARKER).isFile();
    }

    /**
     * Design video wala hai? Engine folder ya shared folder me
     * marker dekho. Purane live designs 21/28 ke liye migration:
     * engine folder mojood ho to marker app khud bana deti hai
     * (poster empty-wallpaper trick khatam) — ye sirf ek-dafa
     * pehchan hai, asal logic marker par hai, number par nahi.
     */
    /** Staging/shared input me video hai? (auto pehchan) */
    public static boolean hasVideoInput(int n) {
        if (n <= 0) return false;
        File[] dirs = {wallpapersDir(n), sharedProjectDir(n),
            new File(sharedProjectDir(n), n + "_wallpapers")};
        for (File d : dirs) {
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                if (k.isFile() && isVideoFile(k.getName())
                        && !k.getName().equals(BulkDropFolders.previewFileName(n))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isVideoProject(int n) {
        // v177: marker engine ya shared folder, dono jagah se —
        // live design select ho to hi Live pill samne aye.
        return n == 21 || n == 28 || hasLiveVideoMarker(projectDir(n))
            || hasLiveVideoMarker(sharedProjectDir(n));
    }

    /**
     * v171: is design me asal countable video input hai?
     * Mode-independent hai (sLiveMode nahi parhta) — Run pill
     * sirf tab show ho jab kisi design me video add ho.
     * Folders wahi jo inputCount ginta hai: staging + shared
     * loose + folder-system ho to shared N_wallpapers.
     * Hidden/_temp/preview video nahi gini jati, warna pill
     * show hoga magar Video-mode count 0 reh jayega.
     */
    public static boolean hasCountableVideoInput(int n) {
        if (n <= 0) return false;
        java.util.List<File> dirs = new ArrayList<>();
        dirs.add(wallpapersDir(n));
        dirs.add(sharedProjectDir(n));
        if (isFolderSystem(sharedProjectDir(n), n)) {
            dirs.add(new File(sharedProjectDir(n), n + "_wallpapers"));
        }
        for (File d : dirs) {
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                String name = k.getName();
                if (k.isFile() && isVideoFile(name)
                        && !name.startsWith(".") && !name.contains("_temp")
                        && !name.equals(BulkDropFolders.previewFileName(n))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** v171: kisi bhi design me video input hai? (Run pill gate) */
    public static boolean anyCountableVideoInput(List<ProjectInfo> projects) {
        if (projects == null) return false;
        for (ProjectInfo p : projects) {
            if (p != null && p.number > 0 && hasCountableVideoInput(p.number)) {
                return true;
            }
        }
        return false;
    }

    /**
     * v177: Live pill sirf tab jab samne (Run list me dikhai
     * dene walay) designs me koi live/video wala design ho.
     * Sirf image designs samne hon, ya live design list/search
     * se bahar ho, to pill nahi ayega (pure).
     */
    public static boolean livePillVisibleForShown(
            List<ProjectInfo> shown,
            java.util.Set<Integer> videoDesignNumbers) {
        if (shown == null || videoDesignNumbers == null) return false;
        for (ProjectInfo p : shown) {
            if (p != null && videoDesignNumbers.contains(p.number)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLiveVideoDesign(int n) {
        if (n <= 0 || sLiveMode == 0) return false;
        if (hasLiveVideoMarker(projectDir(n))
                || hasLiveVideoMarker(sharedProjectDir(n))) {
            return true;
        }
        // v168 FINAL auto: koi switch nahi — input me video
        // pari ho to design khud video wala samjha jata hai
        if (hasVideoInput(n)) return true;
        if ((n == 21 || n == 28) && projectDir(n).isDirectory()) {
            try {
                new File(projectDir(n), LIVE_VIDEO_MARKER).createNewFile();
            } catch (Exception ignored) {}
            return true;
        }
        return false;
    }

    public static File mockupsDir(int n) {
        return new File(projectDir(n), n + "_Mockups");
    }

    public static File readyDir(int n) {
        return new File(projectDir(n), n + "_Ready_Wallpapers");
    }

    /** Naam image file wala hai ya nahi (preview grids ke liye). */
    public static boolean isImageFile(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
            || n.endsWith(".webp") || n.endsWith(".gif") || n.endsWith(".bmp")
            || n.endsWith(".avif") || n.endsWith(".heic");
    }

    /**
     * v129 — COUNT ke liye wallpaper: image file jo hidden (dot se shuru)
     * na ho. Runner scripts khud bhi bilkul yehi usool rakhte hain
     * (masalan adnan_core.py: endswith image ext + not startswith '.'),
     * is liye app ka count aur script ka asal kaam ab ek hi hisaab hai.
     * Hidden files file manager me bhi nazar nahi atin — unhe ginne se
     * badge ka number user ko hamesha ghalat lagta tha (v128 ki shikayat).
     */
    public static boolean isCountableWallpaper(String name) {
        if (name == null || name.startsWith(".")) return false;
        // v137: runner scripts "_temp" wali files ko process nahi
        // karte (un ki apni filter me "_temp" not in f shart hai) —
        // app ka count bhi unhe na gine, warna khali project bhi
        // Run list me "1 Ready" ke sath ajata tha (owner ki report).
        if (name.contains("_temp")) return false;
        return isImageFile(name);
    }

    /**
     * v128: video kabhi wallpaper nahi. Folder scans, counts aur staging
     * intake — har jagah video khamoshi se bahar. (MIME wala check
     * staging intake me is ke sath mil kar lagta hai.)
     */
    public static boolean isVideoFile(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".mov")
            || n.endsWith(".avi") || n.endsWith(".3gp") || n.endsWith(".webm")
            || n.endsWith(".wmv") || n.endsWith(".flv") || n.endsWith(".m4v")
            || n.endsWith(".ts") || n.endsWith(".mpg") || n.endsWith(".mpeg");
    }

    /**
     * v167: INPUT ginti ke liye — wallpaper image YA video, dono
     * ek hi hisaab. Live design me video staging me ho to design
     * Run/Select me show hota hai or count video ka bhi ata hai
     * (poster empty-wallpaper trick khatam). Hidden/_temp bahar.
     */
    public static boolean isCountableInput(String name) {
        if (name == null || name.startsWith(".") || name.contains("_temp")) {
            return false;
        }
        return isImageFile(name) || isVideoFile(name);
    }

    /** Project install par banne wale subfolders (installer inhi ko banata hai). */
    public static List<String> subfolderNames(int n) {
        List<String> subs = new ArrayList<>();
        subs.add(n + "_wallpapers");
        subs.add(n + "_Mockups");
        subs.add(n + "_Ready_Wallpapers");
        subs.add("Ready_Upload_Batches");
        return subs;
    }

    /** "mockup_project_15" se 15; na mile to -1. */
    public static int parseFolderNumber(String folderName) {
        if (folderName == null) return -1;
        Matcher m = FOLDER_NUMBER.matcher(folderName.trim());
        if (!m.matches()) return -1;
        try {
            return Integer.parseInt(m.group(1));
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Project ka number pehchano: pehle naam se ("Project 8"), phir work
     * command se ("w8"). Na mile to -1.
     */
    public static int parseProjectNumber(String name, String workCmd) {
        if (name != null) {
            Matcher m = NAME_NUMBER.matcher(name);
            if (m.find()) {
                try {
                    return Integer.parseInt(m.group(1));
                } catch (Exception ignored) {}
            }
        }
        if (workCmd != null) {
            Matcher m = CMD_NUMBER.matcher(workCmd);
            if (m.matches()) {
                try {
                    return Integer.parseInt(m.group(1));
                } catch (Exception ignored) {}
            }
        }
        return -1;
    }

    // ------------------------------------------------------------ commands

    /**
     * Poori command line (alias par bharosa kiye baghair):
     * cd (resolved dir) + MOCKUP_BASE=<resolved dir> + python.
     * v133: MOCKUP_BASE har app-issued command me jata hai taake
     * env-aware runners hamesha asal folder par kaam karen — project
     * nayi jagah ho ya purani.
     */
    public static String fullCommand(int n, String script, String action) {
        String dir = projectDir(n).getAbsolutePath();
        return "cd " + dir + " && MOCKUP_BASE=" + dir
            + " python " + script + " " + action + " " + n;
    }

    /** Alias ka harf → script ka action: w = process, b = batch, d = del. */
    public static String actionForAliasLetter(char letter) {
        switch (Character.toLowerCase(letter)) {
            case 'w': return "process";
            case 'b': return "batch";
            case 'd': return "del";
            default: return null;
        }
    }

    /**
     * v129 — DEFECT 1 ka asal fix. Command agar BARE ALIAS hai ("w1",
     * "b12", "d3" — jesa projects.conf me likha hota hai) to use us
     * project ki asal script se POORI command me badal do
     * (cd ... && python <script> <action> <N>). Wajah: app ke background
     * run (bash -c) me .bashrc load nahi hota, is liye alias wahan
     * "command not found" deta tha (v128 par asal fail). Poori command
     * kisi bhi shell me chalti hai — alias ho ya na ho.
     * Jo command pehle se poori hai (ya koi aur shakal hai) wo waisi ki
     * waisi rehti hai. Script maloom na ho (diskScripts me na mile) to
     * bhi command nahi badalti — ghalat script invent nahi karni.
     */
    public static String resolveCommand(String cmd, Map<Integer, String> diskScripts) {
        if (cmd == null || diskScripts == null) return cmd;
        Matcher m = BARE_ALIAS.matcher(cmd);
        if (!m.matches()) return cmd;
        int n;
        try {
            n = Integer.parseInt(m.group(2));
        } catch (Exception e) {
            return cmd;
        }
        String action = actionForAliasLetter(m.group(1).charAt(0));
        String script = diskScripts.get(n);
        if (action == null || script == null) return cmd;
        return fullCommand(n, script, action);
    }

    // ------------------------------------------------------------ v138: run-time commands

    /** Command bare alias hai ("w1" / "b12" / "d3")? */
    public static boolean isBareAlias(String cmd) {
        return cmd != null && BARE_ALIAS.matcher(cmd).matches();
    }

    /**
     * v138 — asal command, kisi snapshot par bharosa kiye baghair
     * (PURE): number + script maloom hon to command hamesha
     * {@link #fullCommand} se banti hai (cd $HOME/mockup_project_<N>
     * + MOCKUP_BASE=<wahi dir> + python <script> <action> <N>) —
     * conf ki bare alias ("w1") kabhi execute nahi hoti. Script
     * maloom na ho to snapshot command waisi ki waisi — ghalat
     * script invent nahi karni.
     */
    public static String effectiveCommand(int number, String script,
                                          String snapshotCmd, String action) {
        if (number > 0 && script != null && action != null) {
            return fullCommand(number, script, action);
        }
        return snapshotCmd;
    }

    /**
     * v138 — ProjectInfo ke liye asal command: script TAAZA disk
     * se parhi jati hai (persisted .main_script pehle, warna
     * detection — {@link #resolveScript}). Wajah: v137 par P1 ka
     * popup run "w1: command not found" par fail hua — list-load
     * ke snapshot (mergeProjects) me scan-miss ki wajah se
     * workCmd bare alias reh gayi thi, or popup ka non-interactive
     * bash (bash -c) .bashrc ke aliases nahi janta. Ab har app-run
     * apni command run ke waqt khud banata hai; snapshot sirf tab
     * istemal hoti hai jab script kisi tarah na mile.
     */
    public static String effectiveCommand(ProjectInfo p, String action) {
        if (p == null || action == null) return null;
        final String snapshot;
        switch (action) {
            case "process": snapshot = p.workCmd; break;
            case "batch":   snapshot = p.batchCmd; break;
            case "del":     snapshot = p.deleteCmd; break;
            default:        snapshot = null; break;
        }
        String script = p.number > 0 ? resolveScript(p.number) : null;
        return effectiveCommand(p.number, script, snapshot, action);
    }

    /** .bashrc ke liye ek alias line, masalan: alias w15='cd ... && python w15.py process 15' */
    public static String aliasLine(String aliasName, int n, String script, String action) {
        return "alias " + aliasName + "='" + fullCommand(n, script, action) + "'";
    }

    /** Teenon alias lines: w<N> (process), d<N> (del), b<N> (batch) — isi order me. */
    public static List<String> aliasLines(int n, String script) {
        List<String> lines = new ArrayList<>();
        lines.add(aliasLine("w" + n, n, script, "process"));
        lines.add(aliasLine("d" + n, n, script, "del"));
        lines.add(aliasLine("b" + n, n, script, "batch"));
        return lines;
    }

    /** .bashrc me ye alias pehle se defined hai? ("w1" ko "w15" se confuse nahi karta.) */
    public static boolean aliasAlreadyDefined(String bashrcContent, String aliasName) {
        if (bashrcContent == null || aliasName == null) return false;
        Pattern p = Pattern.compile("(?m)^\\s*alias\\s+" + Pattern.quote(aliasName) + "\\s*=");
        return p.matcher(bashrcContent).find();
    }

    // ------------------------------------------------------------ projects.conf

    /** projects.conf ki line: "Project <N> | w<N> | b<N> | d<N>" */
    public static String confLine(int n) {
        return "Project " + n + " | w" + n + " | b" + n + " | d" + n;
    }

    /** projects.conf me Project <N> ki line pehle se hai? (kharab lines bhi gin lo.) */
    public static boolean confHasProject(String confContent, int n) {
        if (confContent == null) return false;
        String wanted = "Project " + n;
        for (String rawLine : confContent.split("\n", -1)) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String firstCell = line.split("\\|", -1)[0].trim();
            if (firstCell.equals(wanted)) return true;
            ProjectsConf.Project p = ProjectsConf.parseLine(line);
            if (p != null && parseProjectNumber(p.name, p.workCmd) == n) return true;
        }
        return false;
    }

    /**
     * v138 (PURE) — Remove Project: projects.conf ke content se
     * Project <N> ki TAMAM lines hata kar naya content banao.
     * Line usi project ki mani jati hai jab us ka pehla cell
     * "Project <N>" ho, ya parse hue number se match kare
     * (bilkul {@link #confHasProject} wala usool — duplicate
     * lines bhi saaf hoti hain). Comments, khaali lines or
     * doosre projects bilkul waisi ki waisi rehti hain.
     */
    public static String removeConfLines(String confContent, int n) {
        if (confContent == null) return null;
        String wanted = "Project " + n;
        StringBuilder out = new StringBuilder();
        for (String raw : confContent.split("\n", -1)) {
            String line = raw.trim();
            boolean drop = false;
            if (!line.isEmpty() && !line.startsWith("#")) {
                String firstCell = line.split("\\|", -1)[0].trim();
                if (firstCell.equals(wanted)) {
                    drop = true;
                } else {
                    ProjectsConf.Project p = ProjectsConf.parseLine(line);
                    if (p != null && parseProjectNumber(p.name, p.workCmd) == n) drop = true;
                }
            }
            if (drop) continue;
            if (out.length() > 0) out.append("\n");
            out.append(raw);
        }
        return out.toString();
    }

    /**
     * v138 (PURE) — Remove Project: .bashrc ke content se
     * Project <N> ke teenon alias lines (w<N>/d<N>/b<N>) hata
     * kar naya content banao. Sirf wohi lines hat ti hain jo in
     * aliases ko define karti hon ("alias w1=...") — number ke
     * baad '=' (ya space ke baad '=') lazmi hai, is liye w1
     * hatane se w15 ki line kabhi nahi hatti. Baqi tamam
     * content (exports, doosre aliases, comments) bilkul
     * waisa hi rehta hai.
     */
    public static String removeAliasLines(String bashrcContent, int n) {
        if (bashrcContent == null) return null;
        Pattern aliasDef = Pattern.compile("^\\s*alias\\s+(?:w|d|b)" + n + "\\s*=");
        StringBuilder out = new StringBuilder();
        for (String raw : bashrcContent.split("\n", -1)) {
            if (aliasDef.matcher(raw).find()) continue;
            if (out.length() > 0) out.append("\n");
            out.append(raw);
        }
        return out.toString();
    }

    // ------------------------------------------------------------ script detection

    /**
     * Project ki main script pehchano. Tarjeeh (priority) isi order me:
     * w<N>.py, adnan_core.py, dual_core.py, project3_core.py, adnan_core_4.py,
     * warna root me akeli .py file (make_assets.py ko chor kar).
     * Na mile ya do se zyada umeedwar hon to null.
     */
    public static String detectMainScript(List<String> rootFileNames, int n) {
        if (rootFileNames == null) return null;
        List<String> names = new ArrayList<>();
        for (String f : rootFileNames) {
            if (f != null) names.add(f.trim());
        }
        String[] priority = {"w" + n + ".py", "adnan_core.py", "dual_core.py", "project3_core.py", "adnan_core_4.py"};
        for (String candidate : priority) {
            if (names.contains(candidate)) return candidate;
        }
        List<String> py = new ArrayList<>();
        for (String f : names) {
            if (f.toLowerCase().endsWith(".py") && !f.equals("make_assets.py")) py.add(f);
        }
        return py.size() == 1 ? py.get(0) : null;
    }

    /**
     * v136: install ke waqt muntakhib runner script project folder
     * ke andar is marker file me hamesha ke liye mehfooz (persist)
     * rehti hai — Run/Batch/Delete har dafa wahi script istemal
     * karte hain, folder me baad me or .py ajaye to bhi faisla
     * nahi badalta.
     */
    public static final String MAIN_SCRIPT_MARKER = ".main_script";

    /**
     * Script ka faisla (pure): persisted choice pehle — basharti
     * ke wo ab bhi folder ki files me mojood ho; warna fresh
     * detection (detectMainScript).
     */
    public static String chooseScript(String persisted, List<String> rootFileNames, int n) {
        if (persisted != null && rootFileNames != null) {
            String p = persisted.trim();
            if (!p.isEmpty() && p.toLowerCase().endsWith(".py")) {
                for (String f : rootFileNames) {
                    if (f != null && f.trim().equals(p)) return p;
                }
            }
        }
        return detectMainScript(rootFileNames, n);
    }

    /** Marker file ka content parho (na ho / kharab ho to null). */
    public static String readPersistedScript(File projectDir) {
        if (projectDir == null) return null;
        File marker = new File(projectDir, MAIN_SCRIPT_MARKER);
        if (!marker.isFile()) return null;
        try {
            byte[] data = new byte[(int) Math.min(marker.length(), 256)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(marker)) {
                int r = in.read(data);
                if (r <= 0) return null;
                return new String(data, 0, r, "UTF-8").trim();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Ek project ki asal script: persisted pehle, warna detection. */
    public static String resolveScript(int n) {
        File dir = projectDir(n);
        return chooseScript(readPersistedScript(dir), listFileNames(dir), n);
    }

    /**
     * ZIP file ke naam se project number (pure) — fallback jab ZIP
     * ke andar folder na ho lekin file ka naam hi
     * mockup_project_<N> (.zip ke sath ya bagher) ho.
     */
    public static int parseZipBaseNumber(String zipFileName) {
        if (zipFileName == null) return -1;
        String name = zipFileName.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        if (name.toLowerCase().endsWith(".zip")) {
            name = name.substring(0, name.length() - 4);
        }
        return parseFolderNumber(name);
    }

    // ------------------------------------------------------------ ZIP root detection

    /**
     * ZIP ke entries me project folder pehchano. Sirf tab match hota hai jab
     * kisi entry ka PEHLA hissa "mockup_project_<N>" ho (yani folder ZIP ki
     * root par ho). Files seedha root par hon to null — caller wahan saaf
     * error dikhata hai.
     *
     * @return folder ka naam, masalan "mockup_project_15"; na mile to null.
     */
    public static String findProjectRoot(List<String> entryNames) {
        if (entryNames == null) return null;
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String entry : entryNames) {
            if (entry == null) continue;
            String e = entry.replace('\\', '/');
            int slash = e.indexOf('/');
            if (slash <= 0) continue; // root par pari file — folder nahi
            String first = e.substring(0, slash);
            if (first.equals("__MACOSX")) continue;
            if (parseFolderNumber(first) > 0) {
                Integer c = counts.get(first);
                counts.put(first, c == null ? 1 : c + 1);
            }
        }
        String best = null;
        int bestCount = 0;
        for (Map.Entry<String, Integer> en : counts.entrySet()) {
            if (en.getValue() > bestCount) {
                bestCount = en.getValue();
                best = en.getKey();
            }
        }
        return best;
    }

    // ------------------------------------------------------------ merge (conf + disk)

    /**
     * v137: list ko project NUMBER ke hisab se ascending sort karo
     * (owner ka rule: har list 1, 2, 3, ... tartib me ho — conf ki
     * jumbled tartib kabhi na dikhe). Number <= 0 (maloom nahi)
     * wale aakhir me, apni asal tartib me (sort stable hai).
     */
    public static List<ProjectInfo> sortByNumber(List<ProjectInfo> projects) {
        List<ProjectInfo> out = new ArrayList<>();
        if (projects != null) {
            for (ProjectInfo p : projects) {
                if (p != null) out.add(p);
            }
        }
        Collections.sort(out, (x, y) -> {
            int kx = x.number <= 0 ? Integer.MAX_VALUE : x.number;
            int ky = y.number <= 0 ? Integer.MAX_VALUE : y.number;
            return Integer.compare(kx, ky);
        });
        return out;
    }

    /**
     * projects.conf wale projects + disk par mile extra projects mila kar
     * aik list banao. Yehi EK enumeration tamam lists istemal karti hain
     * (Select Project, Projects screen, Run popup, Preview, Ready
     * Assets) — is liye ZIP se add hua project (conf line + $HOME
     * engine folder dono installer likhta hai) har jagah foran nazar
     * ata hai. Duplicate number ki pehli entry jeet ti hai.
     * v137: aakhri list hamesha number ke hisab se ascending hoti
     * hai ({@link #sortByNumber}). Disk-only project ki commands us
     * ki detected script se poori banai jati hain (alias par bharosa
     * nahi); script na mile to us ki commands null hongi.
     *
     * @param diskScripts disk par mile har number ke liye detected script (null ho sakti hai)
     */
    public static List<ProjectInfo> mergeProjects(List<ProjectsConf.Project> confProjects,
                                                  Map<Integer, String> diskScripts) {
        List<ProjectInfo> result = new ArrayList<>();
        TreeSet<Integer> covered = new TreeSet<>();
        if (confProjects != null) {
            for (ProjectsConf.Project p : confProjects) {
                int n = parseProjectNumber(p.name, p.workCmd);
                if (n > 0 && !covered.add(n)) continue; // duplicate line — pehli jeet ti hai
                // v129: conf ki bare aliases (w<N>/b<N>/d<N>) yahin poori
                // commands me badal jati hain — koi bhi run rasta (popup
                // background run, terminal, Batch/Delete) ab alias par
                // depend nahi karta.
                result.add(new ProjectInfo(n, p.name,
                    resolveCommand(p.workCmd, diskScripts),
                    resolveCommand(p.batchCmd, diskScripts),
                    resolveCommand(p.deleteCmd, diskScripts), true));
            }
        }
        if (diskScripts != null) {
            List<Integer> numbers = new ArrayList<>(diskScripts.keySet());
            Collections.sort(numbers);
            for (int n : numbers) {
                if (covered.contains(n)) continue;
                String script = diskScripts.get(n);
                String work = null, batch = null, delete = null;
                if (script != null) {
                    work = fullCommand(n, script, "process");
                    batch = fullCommand(n, script, "batch");
                    delete = fullCommand(n, script, "del");
                }
                result.add(new ProjectInfo(n, "Project " + n, work, batch, delete, false));
            }
        }
        return sortByNumber(result);
    }

    // ------------------------------------------------------------ run filter (v127)

    /**
     * Run ke liye project tab hi eligible hai jab us ke wallpapers
     * folder me kam az kam 1 wallpaper ho (owner ka rule): 0 wallpapers
     * wale project Run list me nahi ate or un ka Run action nahi dikhta.
     * Batch / Delete par is ka koi asar nahi.
     */
    public static boolean canRun(int wallpapersCount) {
        return wallpapersCount > 0;
    }

    /**
     * Sirf wohi projects jo Run ke eligible hain (un ke number ke
     * wallpapers count {@link #canRun(int)} pass kare). Number <= 0 ya
     * count maloom na ho (map me na ho) to project bahar rehta hai.
     */
    public static List<ProjectInfo> filterRunnable(List<ProjectInfo> projects,
                                                   Map<Integer, Integer> wallpapersByNumber) {
        List<ProjectInfo> out = new ArrayList<>();
        if (projects == null) return out;
        for (ProjectInfo p : projects) {
            if (p == null || p.number <= 0 || wallpapersByNumber == null) continue;
            Integer w = wallpapersByNumber.get(p.number);
            if (w != null && canRun(w)) out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------ v165: Quick Run picker visibility (pure)

    /** Quick Run picker me AUTO wapas ane ki had: staged wallpapers >= 2. */
    public static final int RUN_PICKER_AUTO_ENABLE_MIN = 2;

    /** Chhupaye hue project numbers ki CSV ("21,25") -> set (pure). */
    public static java.util.Set<Integer> parseRunPickerHidden(String csv) {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        if (csv == null) return out;
        for (String part : csv.split(",")) {
            try {
                int n = Integer.parseInt(part.trim());
                if (n > 0) out.add(n);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** Chhupaye hue numbers ka set -> CSV (tartib number ki, pure). */
    public static String runPickerHiddenCsv(java.util.Set<Integer> hidden) {
        StringBuilder sb = new StringBuilder();
        if (hidden != null) {
            for (Integer n : new java.util.TreeSet<>(hidden)) {
                if (n == null || n <= 0) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(n.intValue());
            }
        }
        return sb.toString();
    }

    /**
     * AUTO-ENABLE (pure): jin chhupaye hue projects ki staged
     * ginti (picker wali hi ginti — <N>_wallpapers) AUTO_ENABLE
     * had (2) ya zyada ho gayi ho, un ka OFF khud saaf ho jata
     * hai. Baqi hidden waisa hi rehta hai. Naya set return hota
     * hai (input nahi badalta).
     */
    public static java.util.Set<Integer> clearAutoEnabledHidden(
            java.util.Set<Integer> hidden, Map<Integer, Integer> wallpapersByNumber) {
        return clearAutoEnabledHidden(hidden, wallpapersByNumber, null);
    }

    /**
     * v168: live-video (.live_video marker) designs ka purana
     * hidden OFF bhi saaf — un ka Run show sirf video count
     * logic se hai, 1-item toggle se nahi.
     */
    public static java.util.Set<Integer> clearAutoEnabledHidden(
            java.util.Set<Integer> hidden, Map<Integer, Integer> wallpapersByNumber,
            java.util.Set<Integer> liveVideoNumbers) {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        if (hidden == null) return out;
        for (Integer n : hidden) {
            if (n == null) continue;
            if (liveVideoNumbers != null && liveVideoNumbers.contains(n)) continue;
            Integer w = wallpapersByNumber == null ? null : wallpapersByNumber.get(n);
            if (w != null && w >= RUN_PICKER_AUTO_ENABLE_MIN) continue; // auto ON
            out.add(n);
        }
        return out;
    }

    /** Picker list = runnable me se chhupaye hue hata kar (pure). */
    public static List<ProjectInfo> filterRunPickerVisible(List<ProjectInfo> runnable,
                                                             java.util.Set<Integer> hidden) {
        return filterRunPickerVisible(runnable, hidden, null);
    }

    /** v168: live-video design hidden set se kabhi na chhupe. */
    public static List<ProjectInfo> filterRunPickerVisible(List<ProjectInfo> runnable,
                                                             java.util.Set<Integer> hidden,
                                                             java.util.Set<Integer> liveVideoNumbers) {
        List<ProjectInfo> out = new ArrayList<>();
        if (runnable == null) return out;
        for (ProjectInfo p : runnable) {
            if (p == null) continue;
            boolean live = liveVideoNumbers != null
                && liveVideoNumbers.contains(p.number);
            if (!live && hidden != null && hidden.contains(p.number)) continue;
            out.add(p);
        }
        return out;
    }

    /**
     * Settings sheet ki list (pure, owner correction): SIRF woh
     * projects jin ki picker ginti theek 1 hai — OFF toggle sirf
     * unhi ke liye hai. Ginti 2+ ho jaye to project aam picker
     * me khud dikhta hai or is list se bhi nikal jata hai.
     */
    public static List<ProjectInfo> filterRunPickerToggleable(
            List<ProjectInfo> projects, Map<Integer, Integer> wallpapersByNumber) {
        return filterRunPickerToggleable(projects, wallpapersByNumber, null);
    }

    /**
     * v168: live-video (.live_video marker) designs List Settings
     * toggle list me NA ayen — poster logic khatam, un ka show
     * sirf video count se hai. Baqi 1-image toggle pehle jaisa.
     */
    public static List<ProjectInfo> filterRunPickerToggleable(
            List<ProjectInfo> projects, Map<Integer, Integer> wallpapersByNumber,
            java.util.Set<Integer> liveVideoNumbers) {
        List<ProjectInfo> out = new ArrayList<>();
        if (projects == null) return out;
        for (ProjectInfo p : projects) {
            if (p == null || p.number <= 0 || wallpapersByNumber == null) continue;
            if (liveVideoNumbers != null && liveVideoNumbers.contains(p.number)) continue;
            Integer w = wallpapersByNumber.get(p.number);
            if (w != null && w == 1) out.add(p);
        }
        return out;
    }

    /** Marker walay design numbers ka set (disk pehchan). */
    public static java.util.Set<Integer> liveVideoNumbers(
            List<ProjectInfo> projects) {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        if (projects == null) return out;
        for (ProjectInfo p : projects) {
            if (p != null && p.number > 0 && isLiveVideoDesign(p.number)) {
                out.add(p.number);
            }
        }
        return out;
    }

    // ------------------------------------------------------------ disk IO helpers

    /**
     * ENGINE home ($HOME) me jitne mockup_project_<N> folders hain,
     * un ke numbers + scripts. v136: disk scan ka matlab ab sirf
     * $HOME hai — shared storage kabhi scan nahi hoti (wahan ke
     * folders sirf migration ke sources hain, neeche dekho).
     */
    public static Map<Integer, String> scanDiskProjects() {
        Map<Integer, String> map = new LinkedHashMap<>();
        List<Integer> numbers = new ArrayList<>();
        File[] kids = new File(HOME_PATH).listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (!k.isDirectory()) continue;
                int n = parseFolderNumber(k.getName());
                if (n > 0 && !numbers.contains(n)) numbers.add(n);
            }
        }
        Collections.sort(numbers);
        for (int n : numbers) {
            File dir = projectDir(n);
            map.put(n, chooseScript(readPersistedScript(dir), listFileNames(dir), n));
        }
        return map;
    }

    /**
     * v136 migration ke liye: SHARED storage par bache hue purane
     * project folders (root + TermuxMod ke andar) ke numbers +
     * scripts. Script migration-source ki tarjeeh se parhi jati
     * hai: TermuxMod wali copy pehle, warna root wali. Ye scan
     * SIRF migration istemal karti hai — aam app flow kabhi nahi.
     */
    public static Map<Integer, String> scanSharedProjects() {
        Map<Integer, String> map = new LinkedHashMap<>();
        List<Integer> numbers = new ArrayList<>();
        File[] roots = {new File(STORAGE_ROOT), new File(STORAGE_ROOT, "TermuxMod")};
        for (File root : roots) {
            File[] kids = root.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                if (!k.isDirectory()) continue;
                int n = parseFolderNumber(k.getName());
                if (n > 0 && !numbers.contains(n)) numbers.add(n);
            }
        }
        Collections.sort(numbers);
        for (int n : numbers) {
            File src = newProjectDir(n).isDirectory() ? newProjectDir(n) : oldProjectDir(n);
            map.put(n, detectMainScript(listFileNames(src), n));
        }
        return map;
    }

    /** Ek folder ke andar ki files ke naam (sirf files, folders nahi). */
    public static List<String> listFileNames(File dir) {
        List<String> names = new ArrayList<>();
        if (dir == null) return names;
        File[] kids = dir.listFiles();
        if (kids == null) return names;
        for (File k : kids) {
            if (k.isFile()) names.add(k.getName());
        }
        return names;
    }

    /**
     * Ek folder me kitne WALLPAPERS hain (dashboard ki counts line,
     * run filter waghera ke liye). SAKHT USOOL (v129): sirf IMAGE files
     * jo seedha is folder ke ANDAR hon — recursion bilkul nahi,
     * subfolders (masalan backgrounds/) ke andar ki files kabhi nahi,
     * video kabhi nahi, hidden (dot) files nahi (script bhi unhe
     * nahi chalata). Har screen/popup khulne par ye FRESH ginna hai —
     * count kahin cache nahi hota.
     */
    public static int countFiles(File dir) {
        if (dir == null) return 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        int count = 0;
        for (File k : kids) {
            if (k.isFile() && isCountableWallpaper(k.getName())) count++;
        }
        return count;
    }

    /** Ek folder ke INPUTS ki ginti — video sirf live design par. */
    public static int countInputFiles(File dir, boolean includeVideo) {
        if (dir == null) return 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        int count = 0;
        for (File k : kids) {
            if (!k.isFile()) continue;
            if (includeVideo ? isCountableInput(k.getName())
                    : isCountableWallpaper(k.getName())) count++;
        }
        return count;
    }

    /**
     * Design ke kul inputs: staging (N_wallpapers, images+videos)
     * + shared drop folder ke inputs (loose files + folder-system
     * ho to N_wallpapers subfolder, naam se dedupe). Drop folder
     * ki pehchan wali preview video kabhi nahi gini jati.
     * Run/Select counts or 1-item hide/promotion isi ginti par
     * chalte hain — video bhi wallpaper jaisa hi input hai.
     */
    public static boolean countableForLiveMode(String name) {
        if (sLiveMode == 1) {
            return name != null && !name.startsWith(".")
                && !name.contains("_temp") && isVideoFile(name);
        }
        return isCountableInput(name);
    }

    public static int countVideoFiles(File dir) {
        if (dir == null) return 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        int count = 0;
        for (File k : kids) {
            if (k.isFile() && countableForLiveMode(k.getName())) count++;
        }
        return count;
    }

    public static int inputCount(int n) {
        if (n <= 0) return 0;
        if (sLiveMode == 0) return countFiles(wallpapersDir(n));
        int count = sLiveMode == 1
            ? countVideoFiles(wallpapersDir(n))
            : countInputFiles(wallpapersDir(n), true);
        File shared = sharedProjectDir(n);
        if (!shared.isDirectory()) return count;
        java.util.Set<String> taken = new java.util.HashSet<>();
        File[] loose = shared.listFiles();
        if (loose != null) {
            for (File f : loose) {
                if (!f.isFile()) continue;
                if (f.getName().equals(BulkDropFolders.previewFileName(n))) continue;
                if (countableForLiveMode(f.getName()) && taken.add(f.getName())) count++;
            }
        }
        if (isFolderSystem(shared, n)) {
            File[] sub = new File(shared, n + "_wallpapers").listFiles();
            if (sub != null) {
                for (File f : sub) {
                    if (f.isFile() && countableForLiveMode(f.getName())
                            && taken.add(f.getName())) count++;
                }
            }
        }
        return count;
    }

    // ------------------------------------------------------------ v154: Pairs counts + batch name

    /** v154: TermuxMod/Project N ke andar "Pairs" folder (gallery copies ki ek hi jagah). */
    public static File pairsDir(int n) {
        return new File(new File(BulkDropFolders.rootDir(),
            BulkDropFolders.dropFolderName(n)), BulkMirror.PAIRS_SUB);
    }

    /**
     * Pairs folder ki ginti (pure): numbered media files ko
     * number ki parity se — odd = Mockups, even = Ready.
     * Live/video design ki numeric mp4 bhi ginti me hai —
     * delete bhi use hi saaf karta hai, count/delete ek
     * hisaab. Number na ho ya media na ho to ginti me nahi. Folder na
     * ho to {0, 0}.
     * @return int[]{mockups, ready}
     */
    public static int[] pairsCounts(File pairsDir) {
        int[] out = {0, 0};
        if (pairsDir == null || !pairsDir.isDirectory()) return out;
        File[] kids = pairsDir.listFiles();
        if (kids == null) return out;
        for (File k : kids) {
            if (!k.isFile()) continue;
            String name = k.getName();
            if (!isImageFile(name) && !isVideoFile(name)) continue;
            long stem = BulkMediaRegister.numericStem(name);
            if (stem < 0) continue;
            if (stem % 2L == 1L) out[0]++; else out[1]++;
        }
        return out;
    }

    // ------------------------------------------------------------ v158: folder-system projects

    /**
     * v158: folder-system ke shared output folders ke NAAM
     * project-number wale hain — Project N ke liye
     * "N_Mockups" + "N_Ready_Wallpapers" (Project 1 ke liye
     * 1_Mockups / 1_Ready_Wallpapers, Project 20 ke liye
     * 20_Mockups / 20_Ready_Wallpapers). Engine folders wala
     * hi pattern hai (mockupsDir/readyDir dekho) — koi
     * literal "1_" kahin nahi, koi project hardcode nahi.
     */
    public static String folderMockupsSub(int n) {
        return n + "_Mockups";
    }

    /** folderMockupsSub ki jori (Ready wala naam). */
    public static String folderReadySub(int n) {
        return n + "_Ready_Wallpapers";
    }

    /** TermuxMod ke andar is project ka shared folder (Pairs wala hi parent). */
    public static File sharedProjectDir(int n) {
        return new File(BulkDropFolders.rootDir(),
            BulkDropFolders.dropFolderName(n));
    }

    /** Folder-system: shared Mockups folder (odd-numbered outputs). */
    public static File folderMockupsDir(int n) {
        return new File(sharedProjectDir(n), folderMockupsSub(n));
    }

    /** Folder-system: shared Ready Wallpapers folder (even-numbered outputs). */
    public static File folderReadyDir(int n) {
        return new File(sharedProjectDir(n), folderReadySub(n));
    }

    /**
     * Folder-system ki pehchan (pure): project N ke shared
     * folder ke andar USI number ke DONO output folders
     * (N_Mockups + N_Ready_Wallpapers) mojood hon. Aisa
     * project apne outputs seedha in folders me likhta hai
     * or un ki media tartib runner ki apni scans se banti
     * hai — app ke Pairs wale hisaab se ye bilkul alag
     * pehchana jata hai.
     */
    public static boolean isFolderSystem(File sharedDir, int n) {
        if (sharedDir == null || n <= 0 || !sharedDir.isDirectory()) return false;
        return new File(sharedDir, folderMockupsSub(n)).isDirectory()
            && new File(sharedDir, folderReadySub(n)).isDirectory();
    }

    /** Project number se folder-system ki pehchan. */
    public static boolean isFolderSystem(int n) {
        return n > 0 && isFolderSystem(sharedProjectDir(n), n);
    }

    /** Ek folder ki numbered media files ki ginti (pairsCounts wala hi filter). */
    private static int countNumberedMedia(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        int count = 0;
        for (File k : kids) {
            if (!k.isFile()) continue;
            String name = k.getName();
            if (!isImageFile(name) && !isVideoFile(name)) continue;
            if (BulkMediaRegister.numericStem(name) < 0) continue;
            count++;
        }
        return count;
    }

    /**
     * Folder-system counts (pure): Mockups = N_Mockups ki
     * numbered media, Ready = N_Ready_Wallpapers ki numbered
     * media. Parity yahan folder se aati hai (pairsCounts me
     * number se aati thi); file filter bilkul wahi hai.
     * v180: aadha folder-system (sirf ek folder bana ho) bhi
     * gina jata hai — jo folder mojood hai usi ki ginti,
     * dusri taraf 0. Pehle dono lazmi thay, is liye mojooda
     * copies count me ati hi nahi theen magar delete unhe
     * saaf kar deta tha (count/delete alag roots).
     * Koi folder na ho to {0, 0}.
     * @return int[]{mockups, ready}
     */
    public static int[] folderCounts(File sharedDir, int n) {
        int[] out = {0, 0};
        if (sharedDir == null || n <= 0 || !sharedDir.isDirectory()) {
            return out;
        }
        out[0] = countNumberedMedia(new File(sharedDir, folderMockupsSub(n)));
        out[1] = countNumberedMedia(new File(sharedDir, folderReadySub(n)));
        return out;
    }

    /**
     * Har screen ke liye EK output counts source (v158):
     * sirf apne design folder ki ginti — TikTok ya kisi
     * dusre folder ki copies count me kabhi nahi ateen.
     * Folder-system ka jo root mojood ho usi se ginti,
     * jo root ghayab ho us taraf Pairs parity (aadha
     * setup bhi sahi dikhe); koi folder-system root na
     * ho to poori Pairs ginti, bilkul purana rawaj.
     * Delete bhi inhi roots ko saaf karta hai
     * (BulkDeleteCleanup) — count/delete ek hi jagah.
     * @return int[]{mockups, ready}
     */
    public static int[] outputCounts(File sharedDir, int n) {
        if (sharedDir == null || n <= 0) return new int[]{0, 0};
        boolean mockupsRoot =
            new File(sharedDir, folderMockupsSub(n)).isDirectory();
        boolean readyRoot =
            new File(sharedDir, folderReadySub(n)).isDirectory();
        if (!mockupsRoot && !readyRoot) {
            return pairsCounts(new File(sharedDir, BulkMirror.PAIRS_SUB));
        }
        int[] folder = folderCounts(sharedDir, n);
        int[] pairs = pairsCounts(new File(sharedDir, BulkMirror.PAIRS_SUB));
        return new int[]{
            mockupsRoot ? folder[0] : pairs[0],
            readyRoot ? folder[1] : pairs[1]};
    }

    /** Project number se output counts (outputCounts(File, int)). */
    public static int[] outputCounts(int n) {
        if (n <= 0) return new int[]{0, 0};
        return outputCounts(sharedProjectDir(n), n);
    }

    /**
     * v163 (owner addition #3): Projects screen ki list tartib
     * (pure). Jin projects me kuch para ho (card wali Wallpapers
     * + Mockups + Ready ginti ka majmooa) woh list me sab se
     * UPAR, apas me number ki tartib se; khaali projects un ke
     * neeche apni aam number tartib se. Koi project khaali ho
     * jaye to woh khud hi neeche wale group me wapas chala jata
     * hai (har refresh par tartib dobara banti hai). Sort stable
     * hai: barabar key par asal tartib barqarar.
     * v165 (owner fix): promotion ki had ab total >= 2 hai —
     * total theek 1 wala project (maslan Project 21 me folder
     * zinda rakhne ke liye rakhi ek placeholder image) UPAR wale
     * group me NAHI jata, apni aam number jagah par rehta hai.
     * Sirf yehi list tartib badli hai — counts display or
     * status-box strip ki logic waisi hi hai.
     *
     * @param numbers project numbers (kisi bhi tartib me)
     * @param totals  numbers ke parallel content totals
     * @return nayi tartib me numbers (input arrays nahi badalte)
     */
    public static int[] orderNumbersByContent(int[] numbers, int[] totals) {
        if (numbers == null) return new int[0];
        int n = numbers.length;
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> {
            int ta = totals != null && a < totals.length ? totals[a] : 0;
            int tb = totals != null && b < totals.length ? totals[b] : 0;
            int ga = ta >= 2 ? 0 : 1;
            int gb = tb >= 2 ? 0 : 1;
            if (ga != gb) return ga - gb;
            return Integer.compare(numbers[a], numbers[b]);
        });
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = numbers[idx[i]];
        return out;
    }

    /**
     * Ready Assets / previews ke liye ASAL Mockups folder:
     * folder-system ho to shared N_Mockups, warna engine ka
     * <N>_Mockups (purana rawaj bilkul waisa hi).
     */
    public static File assetsMockupsDir(int n) {
        // v180: aadha folder-system bhi — jo root mojood hai wohi
        return folderMockupsDir(n).isDirectory()
            ? folderMockupsDir(n) : mockupsDir(n);
    }

    /** Ready Assets ke liye ASAL Ready folder (assetsMockupsDir ki jori). */
    public static File assetsReadyDir(int n) {
        return folderReadyDir(n).isDirectory()
            ? folderReadyDir(n) : readyDir(n);
    }

    /** Batch naam ki safai (pure): path separators khatam, lambai ki hadd — runner bhi yahi karta hai. */
    public static String sanitizeBatchName(String raw) {
        if (raw == null) return "";
        String nm = raw.replace("/", "_").replace("\\", "_").trim();
        while (nm.startsWith(".")) nm = nm.substring(1).trim();
        if (nm.length() > 60) nm = nm.substring(0, 60).trim();
        return nm;
    }

    /**
     * Batch ka default (auto) naam (pure): warehouse ke mojooda
     * batch folders ki tadaad + 1 — bilkul runner wale hisaab se
     * (P<N>_Batch_<bn>).
     */
    public static String defaultBatchName(File warehouseDir, int n) {
        int count = 0;
        if (warehouseDir != null && warehouseDir.isDirectory()) {
            File[] kids = warehouseDir.listFiles();
            if (kids != null) {
                for (File k : kids) if (k.isDirectory()) count++;
            }
        }
        return "P" + n + "_Batch_" + (count + 1);
    }

    /** Project ke engine warehouse (Ready_Upload_Batches) ka folder. */
    public static File warehouseDir(int n) {
        return new File(projectDir(n), "Ready_Upload_Batches");
    }

    /**
     * Batch popup ka chuna hua naam runner tak pohanchane ka
     * rasta: engine folder ki ".batch_name" file. Naam khaali
     * ho to file hata do — runner apna auto naam istemal
     * karega. Runner parhne ke baad file khud delete kar deta
     * hai (ek dafa ka signal hai).
     */
    public static void writeBatchName(int n, String name) {
        try {
            File f = new File(projectDir(n), ".batch_name");
            String clean = sanitizeBatchName(name);
            if (clean.isEmpty()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                return;
            }
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                out.write(clean.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }

    /**
     * v171: batch folder ka chuna hua jawab engine folder ki
     * ".batch_folder_choice" file me (ONE/SEPARATE) — batch
     * sync isi se faisla karta hai ke batch ek hi Batches
     * folder me jaye ya apne alag folder me. Runner ise
     * nahi parhta, app ka apna signal hai.
     */
    public static void writeBatchFolderChoice(int n, boolean separate) {
        try {
            File f = new File(projectDir(n), ".batch_folder_choice");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                out.write((separate ? "SEPARATE" : "ONE")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }

    /** Saved batch folder jawab; na mile to ONE (ek folder). */
    public static String readBatchFolderChoice(int n) {
        try {
            File f = new File(projectDir(n), ".batch_folder_choice");
            if (!f.isFile()) return "ONE";
            String v = new String(java.nio.file.Files.readAllBytes(f.toPath()),
                java.nio.charset.StandardCharsets.UTF_8).trim();
            return "SEPARATE".equals(v) ? "SEPARATE" : "ONE";
        } catch (Exception e) {
            return "ONE";
        }
    }

    /** Counts wali line: "Wallpapers: 3 · Mockups: 1 · Ready: 2" */
    public static String countsLine(int wallpapers, int mockups, int ready) {
        return "Wallpapers: " + wallpapers + " · Mockups: " + mockups + " · Ready: " + ready;
    }

    /** Ek project ke teenon counts us ke asal folder se parho. */
    public static String countsLineFor(int n) {
        File dir = projectDir(n);
        int w = inputCount(n);
        int m = countFiles(new File(dir, n + "_Mockups"));
        int r = countFiles(new File(dir, n + "_Ready_Wallpapers"));
        return countsLine(w, m, r);
    }
}
