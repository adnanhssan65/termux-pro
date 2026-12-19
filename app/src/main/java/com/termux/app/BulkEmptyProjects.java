package com.termux.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Termux Mod v166 simplify — empty (0/0/0) projects chhupana.
 *
 * Owner ka final faisla: koi favorites/star section nahi, koi
 * drag sort nahi, koi top card nahi. Sirf ye rule bacha hai:
 * jis project ke teeno counts (Wallpapers + Mockups + Ready)
 * ka majmooa 0 ho, woh Projects list or baqi selection
 * surfaces par default chhupa rehta hai. Projects screen par
 * neeche wali "Show All Projects" row inhe dikha deti hai
 * (session toggle); baqi surfaces par hamesha chhupe rehte
 * hain. Tartib kabhi nahi badalti — input wali hi rehti hai
 * (v165 order rules apni jagah).
 *
 * Pure hissa (visibleNumbers) bina Android ke hai — JVM tests
 * isi par chalte hain.
 */
public final class BulkEmptyProjects {

    private BulkEmptyProjects() {}

    /**
     * Empty-hide ka faisla (pure): total 0 wala project
     * chhupa rehta hai, showAll ho to sab dikhte hain.
     * Number <= 0 walay hamesha rehte hain (parse-na-hone
     * walay gayab nahi hote). Tartib barqarar; inputs kabhi
     * badalte nahi; null mehfooz hai.
     */
    static List<Integer> visibleNumbers(List<Integer> numbers,
                                        int[] totals, boolean showAll) {
        List<Integer> out = new ArrayList<>();
        if (numbers == null) return out;
        for (int i = 0; i < numbers.size(); i++) {
            Integer n = numbers.get(i);
            if (n == null) continue;
            int total = totals != null && i < totals.length ? totals[i] : 0;
            if (showAll || total > 0 || n <= 0) out.add(n);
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
     * chhupaye hue, tartib input wali hi (v165 order).
     * Number <= 0 walay hamesha rehte hain.
     */
    static List<BulkProjects.ProjectInfo> visibleProjects(
            List<BulkProjects.ProjectInfo> projects) {
        List<BulkProjects.ProjectInfo> out = new ArrayList<>();
        if (projects == null) return out;
        for (BulkProjects.ProjectInfo p : projects) {
            if (p == null) continue;
            if (p.number <= 0 || contentTotal(p.number) > 0) {
                out.add(p);
            }
        }
        return out;
    }
}
