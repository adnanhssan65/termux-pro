package com.termux.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Termux Mod v168 — Select Design picker ke liye favorite
 * designs + owner ki apni drag-sort (Designs/Delete & Folder
 * list me favorites NAHI — sirf picker me).
 * tartib. EK hi jagah persist hoti hai: BulkPanelSettings wali
 * hi prefs file ("bulk_mockup", run_picker_hidden wala hi
 * pattern), CSV numbers me.
 *
 * Agreed API (doosre workers bhi isi par code karte hain):
 *   isFavorite(ctx, n)      — ye project favorite hai?
 *   toggle(ctx, n)          — favorite on/off (persisted)
 *   applyOrder(ctx, nums)   — favorites pehle (custom tartib
 *                             me), phir baqi (custom tartib
 *                             me); jo projects custom tartib
 *                             me nahi (naye/unknown) woh apne
 *                             group ke aakhir me number
 *                             tartib se
 *   saveCustomOrder(ctx, nums) — drag-sort ki nayi tartib
 *                             mehfooz karo
 *
 * Default halat: koi favorite nahi, koi custom tartib nahi —
 * applyOrder seedha number tartib deta hai (purana rawaiya).
 *
 * Pure hissa (order/parseCsv/toCsv) bina Android ke hai — JVM
 * tests isi par chalte hain. Context wala hissa sirf prefs IO
 * hai or kabhi throw nahi karta (kharab data = default).
 */
public final class BulkFavorites {

    /** Favorites ke project numbers ki CSV ("1,26,14"). */
    public static final String KEY_FAVORITES = "projects_favorites";
    /** Drag-sort custom tartib ki CSV ("26,1,14,2,3,..."). */
    public static final String KEY_CUSTOM_ORDER = "projects_custom_order";
    /** Aakhri chuna hua project number (int) — card design hold hai, sirf record. */
    static final String KEY_LAST_SELECTED = "projects_last_selected";

    private BulkFavorites() {}

    // ------------------------------------------------------------ pure core

    /** CSV ("1, 26,,x,-3,14") -> numbers (sirf > 0, duplicate ek dafa, tartib wahi). */
    static List<Integer> parseCsv(String csv) {
        List<Integer> out = new ArrayList<>();
        if (csv == null) return out;
        Set<Integer> seen = new HashSet<>();
        for (String part : csv.split(",")) {
            try {
                int n = Integer.parseInt(part.trim());
                if (n > 0 && seen.add(n)) out.add(n);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** Numbers -> CSV (sirf > 0, duplicate ek dafa, tartib wahi). Null = "". */
    static String toCsv(List<Integer> numbers) {
        StringBuilder sb = new StringBuilder();
        if (numbers != null) {
            Set<Integer> seen = new HashSet<>();
            for (Integer n : numbers) {
                if (n == null || n <= 0 || !seen.add(n)) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(n.intValue());
            }
        }
        return sb.toString();
    }

    /**
     * Asal tartib ka faisla (pure):
     *   1. Favorites jo custom tartib me hain — custom tartib se.
     *   2. Favorites jo custom tartib me nahi (naye favorite) —
     *      number tartib se, magar phir bhi favorites group me
     *      hi (favorites hamesha upar).
     *   3. Baqi projects jo custom tartib me hain — custom se.
     *   4. Baqi unknown projects — number tartib se aakhir me.
     *   5. Number <= 0 wale (parse-na-hone wale) sab se aakhir,
     *      asal input tartib me — gayab kabhi nahi hote.
     * Input me duplicate ek dafa; custom/favorites me mojood
     * magar input me na hone wale (delete ho chuke) ignore.
     * Inputs kabhi badalte nahi; null mehfooz hai.
     */
    static List<Integer> order(List<Integer> numbers, Set<Integer> favorites,
                               List<Integer> customOrder) {
        List<Integer> out = new ArrayList<>();
        if (numbers == null) return out;
        Set<Integer> present = new LinkedHashSet<>();
        List<Integer> invalid = new ArrayList<>();
        for (Integer n : numbers) {
            if (n == null) continue;
            if (n <= 0) {
                if (!invalid.contains(n)) invalid.add(n);
            } else {
                present.add(n);
            }
        }
        Set<Integer> fav = favorites == null
            ? Collections.<Integer>emptySet() : favorites;
        List<Integer> custom = customOrder == null
            ? Collections.<Integer>emptyList() : customOrder;
        Set<Integer> inCustom = new HashSet<>(custom);

        // 1 + 3: custom tartib walay, pehle favorites phir baqi
        for (boolean favGroup : new boolean[]{true, false}) {
            for (Integer n : custom) {
                if (n == null || !present.contains(n)) continue;
                if (fav.contains(n) != favGroup) continue;
                if (!out.contains(n)) out.add(n);
            }
            // 2 + 4: is group ke unknown — number tartib se
            List<Integer> unknown = new ArrayList<>();
            for (Integer n : present) {
                if (inCustom.contains(n)) continue;
                if (fav.contains(n) != favGroup) continue;
                unknown.add(n);
            }
            Collections.sort(unknown);
            out.addAll(unknown);
        }
        out.addAll(invalid);
        return out;
    }

    /**
     * v165 promotion ka stable roop (pure): total >= 2 walay
     * pehle, baqi baad me, dono groups ke ANDAR asal (custom)
     * tartib barqarar. Number tartib par ye bilkul
     * BulkProjects.orderNumbersByContent jaisa hi natija deta
     * hai; custom tartib par owner ki drag tartib group ke
     * andar mehfooz rehti hai. Projects screen ke ALL group
     * par lagta hai (favorites par nahi — woh hamesha upar).
     */
    static List<Integer> promoteStable(List<Integer> numbers, int[] totals) {
        List<Integer> out = new ArrayList<>();
        if (numbers == null) return out;
        for (boolean promoted : new boolean[]{true, false}) {
            for (int i = 0; i < numbers.size(); i++) {
                int total = totals != null && i < totals.length ? totals[i] : 0;
                if ((total >= 2) == promoted) out.add(numbers.get(i));
            }
        }
        return out;
    }

    /**
     * Drag drop ki jagah (pure): baqi panels ke markazon
     * (upar se neeche tartib me) me dragged markaz kahan
     * girta hai — pehle us panel se pehle jis ka markaz
     * dragged markaz se neeche ho; sab se neeche ho to aakhir.
     */
    static int insertionIndex(List<Float> centers, float centerY) {
        if (centers == null) return 0;
        for (int i = 0; i < centers.size(); i++) {
            Float c = centers.get(i);
            if (c != null && centerY < c) return i;
        }
        return centers.size();
    }

    /**
     * Custom move (pure): design ko section ke andar seedha
     * muntakhib jagah par rakho — masalan Design 3 ko
     * Design 6 ke neeche. Baqi ek ek karke shift hote hain.
     */
    static List<Integer> movedToOrder(List<Integer> section, int number,
                                      int targetIndex) {
        List<Integer> out = section == null ? new ArrayList<>() : new ArrayList<>(section);
        int from = out.indexOf(number);
        if (from < 0 || out.isEmpty()) return out;
        int target = Math.max(0, Math.min(out.size() - 1, targetIndex));
        out.remove(from);
        out.add(target, number);
        return out;
    }

    // ------------------------------------------------------------ prefs IO

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(BulkPanelSettings.PREFS,
            Context.MODE_PRIVATE);
    }

    /** Persisted favorites ka set (kharab/missing data = khaali). */
    static Set<Integer> favoritesSet(Context c) {
        try {
            return new LinkedHashSet<>(parseCsv(
                prefs(c).getString(KEY_FAVORITES, "")));
        } catch (Exception e) {
            return new LinkedHashSet<>();
        }
    }

    /** Persisted custom tartib (kharab/missing data = khaali). */
    static List<Integer> customOrder(Context c) {
        try {
            return parseCsv(prefs(c).getString(KEY_CUSTOM_ORDER, ""));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    // ------------------------------------------------------------ agreed API

    /** Ye project favorite hai? Number <= 0 / null context = false. */
    public static boolean isFavorite(Context c, int number) {
        if (c == null || number <= 0) return false;
        return favoritesSet(c).contains(number);
    }

    /** Favorite on/off karo (persisted). Number <= 0 par kuch nahi hota. */
    public static void toggle(Context c, int number) {
        if (c == null || number <= 0) return;
        try {
            List<Integer> fav = new ArrayList<>(favoritesSet(c));
            if (fav.contains(number)) {
                fav.remove(Integer.valueOf(number));
            } else {
                fav.add(number);
            }
            prefs(c).edit().putString(KEY_FAVORITES, toCsv(fav)).apply();
        } catch (Exception ignored) {}
    }

    /**
     * Diye gaye project numbers ko favorites + custom tartib se
     * sort karo (upar order() wala rule). Nayi list return hoti
     * hai; input nahi badalta. Null context = number tartib
     * (koi favorite/custom nahi samjha jata).
     */
    public static List<Integer> applyOrder(Context c, List<Integer> numbers) {
        if (c == null) return order(numbers, null, null);
        return order(numbers, favoritesSet(c), customOrder(c));
    }

    /**
     * Drag-sort ki nayi tartib mehfooz karo. Sirf > 0 numbers,
     * duplicate ek dafa. Khaali/null list = custom tartib saaf
     * (wapas number tartib).
     */
    public static void saveCustomOrder(Context c, List<Integer> numbers) {
        if (c == null) return;
        try {
            prefs(c).edit().putString(KEY_CUSTOM_ORDER, toCsv(numbers)).apply();
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------ helpers (package)

    /**
     * ProjectInfo list ko applyOrder wali tartib me dobara sajao
     * (nayi list; number <= 0 walay aakhir me asal tartib se).
     * Run picker / selection screens ka mushtarka rasta.
     */
    static List<BulkProjects.ProjectInfo> reorderProjects(
            Context c, List<BulkProjects.ProjectInfo> projects) {
        List<BulkProjects.ProjectInfo> out = new ArrayList<>();
        if (projects == null) return out;
        List<Integer> numbers = new ArrayList<>();
        java.util.Map<Integer, BulkProjects.ProjectInfo> byNumber =
            new java.util.HashMap<>();
        List<BulkProjects.ProjectInfo> invalid = new ArrayList<>();
        for (BulkProjects.ProjectInfo p : projects) {
            if (p == null) continue;
            if (p.number > 0 && !byNumber.containsKey(p.number)) {
                byNumber.put(p.number, p);
                numbers.add(p.number);
            } else if (p.number <= 0) {
                invalid.add(p);
            }
        }
        for (Integer n : applyOrder(c, numbers)) {
            BulkProjects.ProjectInfo p = byNumber.get(n);
            if (p != null) out.add(p);
        }
        out.addAll(invalid);
        return out;
    }

    /**
     * Empty project ka faisla (pure): teeno counts
     * (Wallpapers + Mockups + Ready) ka majmooa 0 ho or
     * project favorite na ho to woh default chhupa rehta
     * hai. Favorite hamesha dikhta hai, counts 0 hon tab
     * bhi. showAll ho to sab dikhte hain. Tartib barqarar.
     */
    static List<Integer> visibleNumbers(List<Integer> numbers,
                                        Set<Integer> favorites,
                                        int[] totals, boolean showAll) {
        List<Integer> out = new ArrayList<>();
        if (numbers == null) return out;
        for (int i = 0; i < numbers.size(); i++) {
            Integer n = numbers.get(i);
            if (n == null) continue;
            int total = totals != null && i < totals.length ? totals[i] : 0;
            boolean fav = favorites != null && favorites.contains(n);
            if (showAll || fav || total > 0 || n <= 0) out.add(n);
        }
        return out;
    }

    /** Ek project ke teeno counts ka majmooa (card wali hi ginti). */
    static int contentTotal(int number) {
        if (number <= 0) return 0;
        java.io.File dir = BulkProjects.projectDir(number);
        int w = BulkProjects.countFiles(
            new java.io.File(dir, number + "_wallpapers"));
        int[] pairs = BulkProjects.outputCounts(number);
        return w + pairs[0] + pairs[1];
    }

    /**
     * Selection surfaces ke liye: empty (0/0/0) projects
     * default chhupaye hue, favorites hamesha dikhte hain.
     * Tartib input wali hi rehti hai (pehle reorderProjects
     * laga lo). Number <= 0 walay hamesha rehte hain.
     */
    static List<BulkProjects.ProjectInfo> visibleProjects(
            Context c, List<BulkProjects.ProjectInfo> projects) {
        List<BulkProjects.ProjectInfo> out = new ArrayList<>();
        if (projects == null) return out;
        for (BulkProjects.ProjectInfo p : projects) {
            if (p == null) continue;
            if (p.number <= 0 || isFavorite(c, p.number)
                    || contentTotal(p.number) > 0) {
                out.add(p);
            }
        }
        return out;
    }

    /** Aakhri chuna hua project record karo (top card isi ko dikhata hai). */
    static void recordSelected(Context c, int number) {
        if (c == null || number <= 0) return;
        try {
            prefs(c).edit().putInt(KEY_LAST_SELECTED, number).apply();
        } catch (Exception ignored) {}
    }

    /** Aakhri chuna hua project number; kabhi chuna na ho to 0. */
    static int lastSelected(Context c) {
        try {
            return c == null ? 0 : prefs(c).getInt(KEY_LAST_SELECTED, 0);
        } catch (Exception e) {
            return 0;
        }
    }
}
