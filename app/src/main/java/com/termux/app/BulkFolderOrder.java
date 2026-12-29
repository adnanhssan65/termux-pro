package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * v179 — Add Wallpapers folder list ka sort. Upar folder
 * icon ke sath sirf ek medium sort icon hai; tap par
 * reference walay sirf 8 sort option milte hain (Naam
 * A-Z/Z-A, Modified newest/oldest, Type A-Z/Z-A, Size
 * largest/smallest), choice save rehti hai. Double
 * More/Less option nahi hain. Favorite folder (heart)
 * sort se pehle, sab se upar rehte hain.
 * Har row par grip/drag nahi hai — design waisa hi hai.
 * "All Images" / "All Videos" is sort me hai hi nahi — woh
 * hamesha sab se upar pakki rehti hai.
 *
 * Pure hissa (compare/clampMode) bina Android ke hai.
 */
public final class BulkFolderOrder {

    static final int SORT_NAME = 0;
    // 1/2 purane double More/Less thay — ab nahi hain,
    // save shuda purani choice Naam par girti hai.
    static final int SORT_NAME_DESC = 3;
    static final int SORT_MODIFIED_NEWEST = 4;
    static final int SORT_MODIFIED_OLDEST = 5;
    static final int SORT_TYPE_ASC = 6;
    static final int SORT_TYPE_DESC = 7;
    static final int SORT_SIZE_LARGEST = 8;
    static final int SORT_SIZE_SMALLEST = 9;

    private static final String PREFS = "bulk_gallery";
    static final String KEY_MODE = "folder_sort_mode";
    static final String KEY_FAV_IMAGE = "folder_favorites_image";
    static final String KEY_FAV_VIDEO = "folder_favorites_video";

    private BulkFolderOrder() {}

    // ------------------------------------------------------------ pure core

    /** Kharab/unknown/double mode hamesha Naam par girta hai. */
    static int clampMode(int mode) {
        return (mode == SORT_NAME || (mode >= SORT_NAME_DESC
            && mode <= SORT_SIZE_SMALLEST)) ? mode : SORT_NAME;
    }

    /** Favorite folder hamesha pehle, andar sort wala muqabla. */
    static int favoriteFirst(boolean favA, boolean favB, int inner) {
        if (favA != favB) return favA ? -1 : 1;
        return inner;
    }

    /**
     * Do folder ka muqabla (pure, naam/count wala chhota
     * rasta). Count sort me nahi hai — reference walay
     * 8 option hi hain.
     */
    static int compare(int mode, String nameA, int countA,
                       String nameB, int countB) {
        return compare(mode, nameA, countA, 0L, 0L, "",
            nameB, countB, 0L, 0L, "");
    }

    /**
     * Reference walay 8 option ka muqabla (pure): Naam
     * A-Z/Z-A, Modified newest/oldest (folder ki sab se
     * nayi file ka waqt), Type A-Z/Z-A (folder ki zyada
     * tar file type), Size largest/smallest (folder ka
     * kul size). Barabar ho to naam A-Z — tartib pakki.
     */
    static int compare(int mode, String nameA, int countA,
                       long modifiedA, long sizeA, String typeA,
                       String nameB, int countB,
                       long modifiedB, long sizeB, String typeB) {
        int byName = safe(nameA).toLowerCase()
            .compareTo(safe(nameB).toLowerCase());
        switch (clampMode(mode)) {
            case SORT_NAME_DESC:
                return byName != 0 ? -byName : 0;
            case SORT_MODIFIED_NEWEST:
                return modifiedA != modifiedB
                    ? Long.compare(modifiedB, modifiedA) : byName;
            case SORT_MODIFIED_OLDEST:
                return modifiedA != modifiedB
                    ? Long.compare(modifiedA, modifiedB) : byName;
            case SORT_TYPE_ASC: {
                int byType = safe(typeA).toLowerCase()
                    .compareTo(safe(typeB).toLowerCase());
                return byType != 0 ? byType : byName;
            }
            case SORT_TYPE_DESC: {
                int byType = safe(typeA).toLowerCase()
                    .compareTo(safe(typeB).toLowerCase());
                return byType != 0 ? -byType : byName;
            }
            case SORT_SIZE_LARGEST:
                return sizeA != sizeB
                    ? Long.compare(sizeB, sizeA) : byName;
            case SORT_SIZE_SMALLEST:
                return sizeA != sizeB
                    ? Long.compare(sizeA, sizeB) : byName;
            default:
                return byName;
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    // ------------------------------------------------------------ prefs IO

    /** Save shuda sort mode (image + video dono par wohi). */
    static int mode(Context c) {
        if (c == null) return SORT_NAME;
        try {
            return clampMode(c.getSharedPreferences(PREFS,
                Context.MODE_PRIVATE).getInt(KEY_MODE, SORT_NAME));
        } catch (Exception e) {
            return SORT_NAME;
        }
    }

    /** Sort choice mehfooz karo. */
    static void saveMode(Context c, int mode) {
        if (c == null) return;
        try {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_MODE, clampMode(mode)).apply();
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------ favorite

    private static String favKey(boolean video) {
        return video ? KEY_FAV_VIDEO : KEY_FAV_IMAGE;
    }

    /** Favorite folder naam (image/video alag). */
    static Set<String> favorites(Context c, boolean video) {
        if (c == null) return new HashSet<>();
        try {
            Set<String> s = c.getSharedPreferences(PREFS,
                Context.MODE_PRIVATE).getStringSet(favKey(video), null);
            return s == null ? new HashSet<>() : new HashSet<>(s);
        } catch (Exception e) {
            return new HashSet<>();
        }
    }

    static boolean isFavorite(Context c, boolean video, String name) {
        return name != null && favorites(c, video).contains(name);
    }

    /** Heart tap: favorite on/off, save. Nayi halat wapas. */
    static boolean toggleFavorite(Context c, boolean video, String name) {
        if (c == null || name == null) return false;
        Set<String> s = favorites(c, video);
        boolean now;
        if (s.contains(name)) { s.remove(name); now = false; }
        else { s.add(name); now = true; }
        try {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(favKey(video), s).apply();
        } catch (Exception ignored) {}
        return now;
    }
}
