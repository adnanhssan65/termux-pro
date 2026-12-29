package com.termux.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Termux Mod v166 simplify — empty (0/0/0) projects chhupana.
 *
 * Owner ka final faisla: koi favorites/star section nahi, koi
 * drag sort nahi, koi top card nahi. Sirf ye rule bacha hai:
 * jis project ke teeno counts (Wallpapers + Mockups + Ready)
 * ka majmooa 0 ho, woh SIRF Delete & Folder wali Designs
 * list me default chhupa rehta hai; neeche wali
 * "Show All Designs" row inhe dikha deti hai (session
 * toggle). v167 fix: baqi har selection surface (Add
 * Wallpapers Select Design, Run, Preview, Ready, Output,
 * More) par SAARE designs dikhte hain, 0 walay bhi — add
 * karne ke liye design chunna lazmi hai. Tartib kabhi
 * nahi badalti — input wali hi rehti hai (v165 order).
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
        return visibleNumbers(numbers, totals, null, showAll);
    }

    /**
     * v178: khaali (0/0/0) design bhi dikhta hai agar us ki
     * purani gallery copies (Batches/mirror — counts me nahi
     * ateen) pari hon, warna Delete cleanup tak pohanch hi
     * nahi hoti thi aur gallery bhari rehti thi. Bilkul
     * khaali design pehle ki tarah chhupa rehta hai.
     */
    static List<Integer> visibleNumbers(List<Integer> numbers,
                                        int[] totals, int[] leftovers,
                                        boolean showAll) {
        List<Integer> out = new ArrayList<>();
        if (numbers == null) return out;
        for (int i = 0; i < numbers.size(); i++) {
            Integer n = numbers.get(i);
            if (n == null) continue;
            int total = totals != null && i < totals.length ? totals[i] : 0;
            int left = leftovers != null && i < leftovers.length
                ? leftovers[i] : 0;
            if (showAll || total > 0 || left > 0 || n <= 0) out.add(n);
        }
        return out;
    }
}
