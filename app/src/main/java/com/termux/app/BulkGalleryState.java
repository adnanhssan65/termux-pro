package com.termux.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Termux Mod (v130) — Gallery (All Images) toolbar ki pure logic.
 *
 * Owner ke apne HTML design (All_Images_Gallery_Manager) ke mutabiq:
 *   - Sort button ka cycle: Newest -> Oldest -> Name -> Newest
 *   - Grid button ka cycle: ek line me 2 -> 3 -> 4 -> 5 -> 6 -> 2 images
 *   - Copy / Move mode (Move = copy verify hone ke baad gallery ka
 *     original delete — asal delete BulkStageActivity commit par karti
 *     hai; yahan sirf mode ki halat hai)
 *
 * Ye class bilkul pure Java hai (Android dependency nahi) — unit tests
 * isi liye chal sakte hain.
 */
public final class BulkGalleryState {

    public static final int SORT_NEWEST = 0;
    public static final int SORT_OLDEST = 1;
    public static final int SORT_NAME = 2;

    public static final int MODE_COPY = 0;
    public static final int MODE_MOVE = 1;
    /** Koi preset mode nahi — Add par popup se poochho (Manual). */
    public static final int MODE_NONE = -1;

    // v132 redesign: Add ka Copy/Move ikhtiyar — persisted setting
    public static final int CHOICE_MANUAL = 0;     // har dafa popup
    public static final int CHOICE_AUTO_COPY = 1;  // hamesha Copy
    public static final int CHOICE_AUTO_MOVE = 2;  // hamesha Move

    /** Setting se asal mode: Auto par preset mode, Manual par MODE_NONE (poochho). */
    public static int resolveMode(int choice) {
        if (choice == CHOICE_AUTO_COPY) return MODE_COPY;
        if (choice == CHOICE_AUTO_MOVE) return MODE_MOVE;
        return MODE_NONE;
    }

    /** Prefs se aya hua choice mehfooz range me rakho.
     *  Ghalat value par factory default (Auto–Move). */
    public static int clampChoice(int choice) {
        return (choice == CHOICE_MANUAL || choice == CHOICE_AUTO_COPY
            || choice == CHOICE_AUTO_MOVE) ? choice : CHOICE_AUTO_MOVE;
    }

    public static final int MIN_COLUMNS = 2;
    public static final int MAX_COLUMNS = 6;

    // v133: Sort + Grid ab bulk_gallery prefs me persist hote hain —
    // Gallery, Preview Added, Ready Assets (tabs + Drop) sab EK hi
    // keys parhte/likhte hain. Factory defaults: Sort Newest, Grid 3.
    public static final String PREFS_NAME = "bulk_gallery";
    public static final String KEY_SORT = "sort_mode";
    public static final String KEY_GRID = "grid_cols";
    public static final int DEFAULT_GRID = 3;
    /** Pref ghayab ho (kabhi save na hui ho) to getInt ka sentinel. */
    public static final int PREF_ABSENT = -1;

    /** Saved sort value ka faisla: valid (0..2) ho to wahi, warna Newest. */
    public static int resolveSortPref(int stored) {
        return (stored >= SORT_NEWEST && stored <= SORT_NAME) ? stored : SORT_NEWEST;
    }

    /** Saved grid value ka faisla: valid (2..6) ho to wahi, warna factory 3. */
    public static int resolveGridPref(int stored) {
        return (stored >= MIN_COLUMNS && stored <= MAX_COLUMNS) ? stored : DEFAULT_GRID;
    }

    private BulkGalleryState() {}

    /** Gallery ki ek image — MediaStore se (id, display name, date added seconds). */
    public static final class Entry {
        public final long id;
        public final String name;
        public final long dateAdded;

        public Entry(long id, String name, long dateAdded) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.dateAdded = dateAdded;
        }
    }

    // ------------------------------------------------------------ v158: system gallery order

    /**
     * Ek media row ke teenon waqt (seconds) — tartib ke
     * ikhtilaf ki jad yahi hai: teeno aksar alag hote hain.
     */
    public static final class MediaRow {
        public final long id;
        public final long dateAdded;
        public final long dateTaken;
        public final long dateModified;

        public MediaRow(long id, long dateAdded, long dateTaken, long dateModified) {
            this.id = id;
            this.dateAdded = dateAdded;
            this.dateTaken = dateTaken;
            this.dateModified = dateModified;
        }
    }

    /**
     * System Gallery ki asal tartib (Newest pehle): phone ki
     * real Gallery (Vivo — 2026-12-01 ko phone par sabit)
     * files ko DATE_MODIFIED DESC se rakhti hai; tie par
     * bari _ID pehle (usi second me baad wali file upar).
     * DATE_ADDED is liye NAHI: ek batch ki files ek hi
     * DATE_ADDED second share karti hain (tartib wahan
     * provider ke rahem par reh jati hai), or jin files ki
     * modified time baad me stamp hoti hai (hamare runners
     * ki future ladder) wo Gallery me upar ajati hain lekin
     * DATE_ADDED tartib me apni purani jagah par rehti
     * hain — owner ki "sequence Gallery se mukhtalif"
     * wali shikayat bilkul yahi thi. DATE_TAKEN is liye
     * NAHI: wo EXIF par munhasir hai — EXIF na ho to
     * provider use DATE_MODIFIED se hi bharta hai, or
     * hamare outputs par EXIF hai hi nahi.
     */
    public static int compareGalleryNewest(MediaRow a, MediaRow b) {
        int d = Long.compare(b.dateModified, a.dateModified);
        return d != 0 ? d : Long.compare(b.id, a.id);
    }

    /** Rows ko system-gallery tartib me rakh kar sirf ids wapas karo (asal list nahi badalti). */
    public static List<Long> galleryOrderIds(List<MediaRow> rows) {
        List<MediaRow> copy = new ArrayList<>();
        if (rows != null) copy.addAll(rows);
        Collections.sort(copy, BulkGalleryState::compareGalleryNewest);
        List<Long> out = new ArrayList<>();
        for (MediaRow r : copy) out.add(r.id);
        return out;
    }

    /**
     * MediaStore query ki sortOrder string — column ke asal
     * provider naam (datemodified / _id). Query isi string
     * ko istemal karti hai taake SQL tartib or
     * compareGalleryNewest hamesha EK hi usool rahe.
     */
    public static String gallerySortOrderSql() {
        return "datemodified DESC, _id DESC";
    }

    /** Sort button ka cycle: Newest -> Oldest -> Name -> Newest. Ghalat value = Newest se agla (Oldest nahi, seedha cycle mehfooz). */
    public static int nextSort(int mode) {
        switch (mode) {
            case SORT_NEWEST: return SORT_OLDEST;
            case SORT_OLDEST: return SORT_NAME;
            default: return SORT_NEWEST;
        }
    }

    /** Grid button ka cycle: 2 -> 3 -> 4 -> 5 -> 6 -> 2. */
    public static int nextColumns(int cols) {
        int c = clampColumns(cols);
        return c >= MAX_COLUMNS ? MIN_COLUMNS : c + 1;
    }

    /** Columns hamesha 2..6 — is ke ilawa jo bhi ho, 2 par wapas. */
    public static int clampColumns(int cols) {
        return (cols >= MIN_COLUMNS && cols <= MAX_COLUMNS) ? cols : MIN_COLUMNS;
    }

    /** Sort ki hui NAYI list wapas karo (asal list nahi badalti). Ties par id ka faisla — halat hamesha tay shuda. */
    public static List<Entry> sorted(List<Entry> entries, int mode) {
        List<Entry> out = new ArrayList<>();
        if (entries != null) out.addAll(entries);
        Comparator<Entry> cmp;
        switch (mode) {
            case SORT_OLDEST:
                cmp = (a, b) -> {
                    int d = Long.compare(a.dateAdded, b.dateAdded);
                    return d != 0 ? d : Long.compare(a.id, b.id);
                };
                break;
            case SORT_NAME:
                cmp = (a, b) -> {
                    int d = a.name.toLowerCase().compareTo(b.name.toLowerCase());
                    return d != 0 ? d : Long.compare(a.id, b.id);
                };
                break;
            case SORT_NEWEST:
            default:
                cmp = (a, b) -> {
                    int d = Long.compare(b.dateAdded, a.dateAdded);
                    return d != 0 ? d : Long.compare(b.id, a.id);
                };
                break;
        }
        Collections.sort(out, cmp);
        return out;
    }

    /**
     * v131 (Defect 2 fix): gallery ab MediaStore se SIRF ids load karti
     * hai (v129 wala proven query — {_ID}, DATE_ADDED DESC, yani load
     * order = Newest pehle). Display order yahan banta hai:
     *   Newest = load order jesa hai; Oldest = usi ka ulta;
     *   Name = names map se (naam na mile to khaali naam — pehle ata
     *   hai; tie par bara id pehle, yani nayi image pehle).
     * Asal list NAHI badalti; nayi list wapas hoti hai.
     */
    public static List<Long> orderIds(List<Long> loadOrder, int mode,
                                      java.util.Map<Long, String> names) {
        List<Long> out = new ArrayList<>();
        if (loadOrder != null) out.addAll(loadOrder);
        switch (mode) {
            case SORT_OLDEST:
                Collections.reverse(out);
                break;
            case SORT_NAME:
                Collections.sort(out, (a, b) -> {
                    String na = names != null && names.get(a) != null ? names.get(a) : "";
                    String nb = names != null && names.get(b) != null ? names.get(b) : "";
                    int d = na.toLowerCase().compareTo(nb.toLowerCase());
                    return d != 0 ? d : Long.compare(b, a);
                });
                break;
            case SORT_NEWEST:
            default:
                break; // load order hi Newest hai
        }
        return out;
    }

    /** "Select All" kab "Unselect All" banta hai: list khaali na ho or sab select hon. */
    public static boolean isAllSelected(int selectedCount, int totalCount) {
        return totalCount > 0 && selectedCount == totalCount;
    }

    /**
     * File list par wohi gallery wala sort (v130, Preview surfaces ke
     * liye): Newest/Oldest = lastModified, Name = file name. NAYI list
     * wapas hoti hai; asal list nahi badalti.
     */
    public static List<java.io.File> sortFiles(List<java.io.File> files, int mode) {
        List<java.io.File> out = new ArrayList<>();
        if (files == null || files.isEmpty()) return out;
        List<Entry> es = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            java.io.File f = files.get(i);
            es.add(new Entry(i, f.getName(), f.lastModified() / 1000L));
        }
        for (Entry e : sorted(es, mode)) out.add(files.get((int) e.id));
        return out;
    }

    /**
     * Sequence view ke liye jore (v132): mockups[i] ke foran baad
     * ready[i] — dono liston ko di gayi tartib me zip; jo side lambi
     * ho, us ke bache hue files apni tartib me aakhir me ate hain.
     * Nayi list wapas hoti hai; inputs nahi badalte.
     */
    public static List<java.io.File> interleavePairs(List<java.io.File> mockups,
                                                     List<java.io.File> ready) {
        List<java.io.File> out = new ArrayList<>();
        int m = mockups == null ? 0 : mockups.size();
        int r = ready == null ? 0 : ready.size();
        int n = Math.max(m, r);
        for (int i = 0; i < n; i++) {
            if (i < m) out.add(mockups.get(i));
            if (i < r) out.add(ready.get(i));
        }
        return out;
    }

    /**
     * Preview surfaces ke selection toolbar ki halat (pure, v132):
     * default me sirf "Select" button; selection mode me Select All
     * + Done; Delete sirf tab jab kam az kam ek item selected ho.
     */
    public static final class SelectionBar {
        public final boolean showSelect;
        public final boolean showSelectAll;
        public final boolean showDone;
        public final boolean showDelete;

        SelectionBar(boolean showSelect, boolean showSelectAll,
                     boolean showDone, boolean showDelete) {
            this.showSelect = showSelect;
            this.showSelectAll = showSelectAll;
            this.showDone = showDone;
            this.showDelete = showDelete;
        }
    }

    public static SelectionBar selectionBar(boolean selecting, int selectedCount) {
        if (!selecting) return new SelectionBar(true, false, false, false);
        return new SelectionBar(false, true, true, selectedCount > 0);
    }

    /**
     * v134 — scroll-jump pill ka target (pure): uper wali chevron =
     * sab se pehli position; neeche wali = sab se aakhri. Khaali
     * grid par hamesha 0 (koi scroll nahi hoga).
     */
    public static int scrollJumpTarget(boolean toTop, int itemCount) {
        if (toTop) return 0;
        return Math.max(0, itemCount - 1);
    }
}
