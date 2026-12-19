package com.termux.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * STUB (v166-video worker) — asal BulkFavorites dusra worker likh
 * raha hai; ye sirf agreed API ke sath compile-check ke liye hai.
 * Coordinator merge par is file ko asal wali se badal dega.
 * Agreed API:
 *   isFavorite(Context,int) / toggle(Context,int) /
 *   applyOrder(Context,List<Integer>) / saveCustomOrder(Context,List<Integer>)
 * Stub rawaiya: koi favorite nahi, applyOrder input waisa hi wapas.
 */
public final class BulkFavorites {

    private BulkFavorites() {}

    public static boolean isFavorite(Context context, int projectNumber) {
        return false;
    }

    public static void toggle(Context context, int projectNumber) {
        // stub: asal implementation merge par ayegi
    }

    public static List<Integer> applyOrder(Context context, List<Integer> projectNumbers) {
        return projectNumbers != null ? new ArrayList<>(projectNumbers) : new ArrayList<>();
    }

    public static void saveCustomOrder(Context context, List<Integer> projectNumbers) {
        // stub: asal implementation merge par ayegi
    }
}
