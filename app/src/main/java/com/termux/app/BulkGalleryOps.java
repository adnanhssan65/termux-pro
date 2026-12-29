package com.termux.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gallery mode (preview, uncommitted): All Images / All Videos
 * grid me selection par neeche wali professional bar ke PURE
 * faislay — bar kab dikhe, Share ka mime, Move/Copy ke folder
 * naam/path, copy naam takraye to naya naam. Android/MediaStore
 * wala asal kaam BulkGalleryActivity karti hai; yahan sirf
 * hisaab hai taake test/simulation me sab sabit ho.
 */
public final class BulkGalleryOps {

    /** Neeche wali bar ki tartib — bilkul yehi, dono modes me. */
    public static final String[] BAR_ACTIONS = {
        "share", "copy", "move", "delete", "more"
    };

    private BulkGalleryOps() {}

    /** Bar sirf selection ho tab — khaali grid par kabhi nahi. */
    public static boolean barVisible(int selectedCount) {
        return selectedCount > 0;
    }

    /**
     * LOCK on ho to Move/Delete band (selection se kuch hatna
     * nahi chahiye — v132 wala usool); Share/Copy/More chalte
     * hain kyunke wo selection ko nahi chhedte.
     */
    public static boolean actionEnabled(String action, int selectedCount,
                                        boolean locked) {
        if (selectedCount <= 0 || action == null) return false;
        if (locked && ("move".equals(action) || "delete".equals(action))) {
            return false;
        }
        for (String a : BAR_ACTIONS) {
            if (a.equals(action)) return true;
        }
        return false;
    }

    /** Share intent ka mime — image grid image, video grid video. */
    public static String shareMime(boolean video) {
        return video ? "video/*" : "image/*";
    }

    /**
     * New Folder ka naam saaf karo: kinare ki khaali jagah khatam,
     * path walay nishan (/ \ : * ? " < > |) hat jayen, lagataar
     * khaali jagah ek. Khaali reh jaye to "" (caller rokega).
     */
    public static String sanitizeFolderName(String raw) {
        if (raw == null) return "";
        String s = raw.trim().replaceAll("[/\\\\:*?\"<>|]", " ");
        s = s.replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s;
    }

    /**
     * Naye folder ka MediaStore RELATIVE_PATH: images
     * Pictures/<naam>/, videos Movies/<naam>/ — gallery apps
     * yahin naye album banate hain, folder foran dikhta hai.
     */
    public static String relativePathFor(boolean video, String folderName) {
        String name = sanitizeFolderName(folderName);
        if (name.isEmpty()) return "";
        return (video ? "Movies/" : "Pictures/") + name + "/";
    }

    /** RELATIVE_PATH ek shakal me: aakhir me ek hi "/". */
    public static String normalizeRelativePath(String path) {
        if (path == null) return "";
        String p = path.trim().replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        p = p.replaceAll("/+", "/");
        if (!p.isEmpty() && !p.endsWith("/")) p += "/";
        return p;
    }

    /** Path se folder ka naam (aakhri hissa) — row label ke liye. */
    public static String folderNameOf(String relativePath) {
        String p = normalizeRelativePath(relativePath);
        if (p.isEmpty()) return "";
        String[] parts = p.split("/");
        return parts.length == 0 ? "" : parts[parts.length - 1];
    }

    /**
     * Copy ka naam takraye to "name (1).jpg", "name (2).jpg" —
     * attempt 0 = asal naam hi. Extension na ho to aakhir me jod.
     */
    public static String copyDisplayName(String original, int attempt) {
        String name = original == null || original.trim().isEmpty()
            ? "file" : original.trim();
        if (attempt <= 0) return name;
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            return name.substring(0, dot) + " (" + attempt + ")"
                + name.substring(dot);
        }
        return name + " (" + attempt + ")";
    }

    /**
     * Ek destination folder: naam + path + kitni files pehle se
     * + cover media id (folder list wali row jaisi asal tasveer;
     * -1 = cover nahi, khaali box).
     */
    public static final class FolderDest {
        public final String name;
        public final String relativePath;
        public int count;
        public long coverId = -1;

        FolderDest(String name, String relativePath) {
            this.name = name;
            this.relativePath = relativePath;
        }
    }

    /**
     * Folder list banana (PURE): har file ka (bucket naam,
     * relative path[, media id]) jama karo — ek path = ek row,
     * count jama. Media id diya ho to pehli (sab se nayi, query
     * nayi-pehle tartib me hai) file cover banti hai, baad wali
     * cover nahi badaltin. Ek hi naam ke alag path alag rows
     * rehte hain (ghalat folder me file nahi jati).
     * Tartib: naam A-Z, phir path.
     */
    public static List<FolderDest> folderDests(List<String[]> nameAndPath) {
        Map<String, FolderDest> byPath = new LinkedHashMap<>();
        if (nameAndPath != null) {
            for (String[] pair : nameAndPath) {
                if (pair == null || pair.length < 2) continue;
                String path = normalizeRelativePath(pair[1]);
                if (path.isEmpty()) continue;
                FolderDest d = byPath.get(path);
                if (d == null) {
                    String name = pair[0] == null || pair[0].trim().isEmpty()
                        ? folderNameOf(path) : pair[0].trim();
                    d = new FolderDest(name, path);
                    byPath.put(path, d);
                }
                if (d.coverId < 0 && pair.length >= 3
                        && pair[2] != null) {
                    try {
                        d.coverId = Long.parseLong(pair[2].trim());
                    } catch (NumberFormatException ignored) {
                        // cover id kharab ho to cover khaali rahe,
                        // folder row phir bhi bane
                    }
                }
                d.count++;
            }
        }
        List<FolderDest> out = new ArrayList<>(byPath.values());
        out.sort((a, b) -> {
            int c = a.name.toLowerCase(Locale.US)
                .compareTo(b.name.toLowerCase(Locale.US));
            return c != 0 ? c : a.relativePath.compareTo(b.relativePath);
        });
        return out;
    }

    /** Size ka chhota label (More > Details): 512 B / 3.4 MB. */
    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double v = bytes;
        String[] units = {"KB", "MB", "GB"};
        int u = -1;
        while (v >= 1024 && u < units.length - 1) {
            v /= 1024;
            u++;
        }
        return String.format(Locale.US, "%.1f %s", v, units[u]);
    }
}
