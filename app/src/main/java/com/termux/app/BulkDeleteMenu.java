package com.termux.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Termux Mod (v133) — Projects screen ke Delete popup ke options
 * (PURE Java, unit tests ke liye).
 *
 * Options asal runner scripts ke apne delete-menu se liye gaye
 * hain — alfaaz dono zubano me wohi (scripts ke apne menu words):
 *
 *   system_core.py (Project 16 wala khandan):
 *     1 Input (Images Only) · 2 Tayaar Maal (Images Only) ·
 *     3 Warehouse
 *   baqi tamam (adnan_core / dual_core / project3_core /
 *   adnan_core_4 / w-family):
 *     1 Tayaar Maal (Mockups + Ready) · 2 Sirf Mockups ·
 *     3 Input Wallpapers · 4 Warehouse · 5 Backup Restore
 *
 * v177: Warehouse wala choice ab app khud karti hai
 * (BulkDeleteCleanup) — Batches folder wali copies bhi
 * gallery samet saaf hoti hain, backup me jati hain.
 * Tayaar Maal ke sath batch copies bhi saaf hoti hain,
 * warna designs empty aur gallery bhari rehti thi.
 */
public final class BulkDeleteMenu {

    private BulkDeleteMenu() {}

    /** Ek delete option: menu digit + label + warehouse hai ya nahi. */
    public static final class Option {
        public final int digit;
        public final String label;
        public final boolean warehouse;

        Option(int digit, String label, boolean warehouse) {
            this.digit = digit;
            this.label = label;
            this.warehouse = warehouse;
        }
    }

    public static boolean isSystemCore(String script) {
        return "system_core.py".equals(script);
    }

    /** Detected main script ke hisab se delete menu (tartib = script ki menu tartib). */
    public static List<Option> optionsFor(String script) {
        List<Option> out = new ArrayList<>();
        if (isSystemCore(script)) {
            out.add(new Option(1, "Input (Images Only)", false));
            out.add(new Option(2, "Tayaar Maal + Batch (Gallery Saaf)", false));
            out.add(new Option(3, "Warehouse / Batch (Gallery Saaf)", true));
        } else {
            out.add(new Option(1, "Tayaar Maal + Batch (Gallery Saaf)", false));
            out.add(new Option(2, "Sirf Mockups (Ready Safe)", false));
            out.add(new Option(3, "Input Wallpapers", false));
            out.add(new Option(4, "Warehouse / Batch (Gallery Saaf)", true));
            out.add(new Option(5, "Backup se Wapas Lao (Restore)", false));
        }
        return out;
    }

    /** Digit ka option; na mile to null. */
    public static Option optionFor(String script, int digit) {
        for (Option o : optionsFor(script)) {
            if (o.digit == digit) return o;
        }
        return null;
    }

    /** Ye choice Warehouse hai? (app khud gallery samet saaf karti hai) */
    public static boolean isWarehouse(String script, int digit) {
        Option o = optionFor(script, digit);
        return o != null && o.warehouse;
    }

    /**
     * v177: is choice ki cleanup qisam (pure) —
     * BulkDeleteCleanup ke KIND_* me se ek. Script ke menu
     * digit ka matlab script ke hisab se hai.
     */
    public static int cleanupKind(String script, int digit) {
        if (isSystemCore(script)) {
            if (digit == 1) return BulkDeleteCleanup.KIND_INPUT;
            if (digit == 2) return BulkDeleteCleanup.KIND_TAYAAR;
            if (digit == 3) return BulkDeleteCleanup.KIND_WAREHOUSE;
            return BulkDeleteCleanup.KIND_NONE;
        }
        if (digit == 1) return BulkDeleteCleanup.KIND_TAYAAR;
        if (digit == 2) return BulkDeleteCleanup.KIND_MOCKUPS;
        if (digit == 3) return BulkDeleteCleanup.KIND_INPUT;
        if (digit == 4) return BulkDeleteCleanup.KIND_WAREHOUSE;
        if (digit == 5) return BulkDeleteCleanup.KIND_RESTORE;
        return BulkDeleteCleanup.KIND_NONE;
    }
}
