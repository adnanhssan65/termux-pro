package com.termux.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Termux Mod (v127, v130 me toolbar dobara) — App ki apni Gallery
 * (picking ka primary route). MediaStore se device ki images, pehle
 * FOLDER list, folder tap karne par us ki images grid me ("All Images"
 * view bhi hai).
 *
 * v131 (Defect 2 fix): loading v129 wale proven raste par wapas —
 * MediaStore query SIRF {_ID} (DATE_ADDED DESC); v130 ka barhaya
 * hua projection (DISPLAY_NAME/DATE_ADDED wali Entry list) owner ke
 * phone par gallery khaali kar gaya tha. Naam ab Name-sort ke liye
 * alag lazy query se ate hain. Toolbar EK block me header ke neeche,
 * har row ki height pakki (46/42/30dp).
 *
 * TOOLBAR (owner ke apne HTML design — All Images Gallery
 * Manager — ke mutabiq, rows + hint bar):
 *   Row 1: "N selected" | Select All / Unselect All | Lock toggle
 *          (on ho to selection se kuch hataya nahi ja sakta) |
 *          Clear (poori selection khaali — lock on ho tab bhi;
 *          yehi unselect ka asal rasta hai)
 *   Row 2: Sort (Newest -> Oldest -> Name cycle) | Grid (ek line me
 *          2 -> 3 -> 4 -> 5 -> 6 images cycle)
 *   Add row (v132 redesign): full-width Add (n) button. Dabane par
 *          persisted Add Mode setting: Manual ho to
 *          Copy/Move popup, Auto–Copy/Auto–Move ho to seedha wohi
 *          mode. Factory default Auto–Move hai. Setting header ke
 *          gear icon se badalti hai (is screen par theme icon ki
 *          jagah gear hai).
 *   Hint bar: swipe tip + kul items count.
 * Selection IMAGE ID par hoti hai (sort badalne se selection nahi
 * tutti). Move confirm par EXTRA_MOVE=true jata hai — asal
 * original-delete BulkStageActivity commit (copy verify) ke baad
 * karti hai.
 *
 * Selection FAST hai: tap = ek toggle; SWIPE (paint-style, v129) ya
 * LONG-PRESS + DRAG = poora swept range select (BulkGallerySelect);
 * drag ke doran kinare par grid auto-scroll bhi hota hai. Confirm par
 * tamam selected URIs BulkStageActivity ko wapas — wahan se wohi
 * purana staging + Duplicates SHA-256 flow chalta hai.
 *
 * Performance: grid me sirf chhote sampled thumbnails (LruCache +
 * background decode, full-size kabhi nahi).
 *
 * Permission: app ke paas first-run chain se storage/media access hota
 * hai; MediaStore parhna na ho sake to screen band ho jati hai or
 * Stage par System Picker secondary option ke tor par mojood rehta hai.
 */
public class BulkGalleryActivity extends Activity {

    private static final String LOG_TAG = "BulkGallery";
    public static final String EXTRA_URIS = "gallery_uris";
    /** v130: confirm ke waqt mode Move tha — Stage in URIs par move-intent lagati hai. */
    public static final String EXTRA_MOVE = "gallery_move";
    /** v166: confirm Video Picker se aya — Stage in URIs ko video samajh kar staging me le (v128 wala video-skip sirf is flag ke baghair lagta hai). */
    public static final String EXTRA_VIDEO = "gallery_video";
    /** v166: Stage ka select-shuda project number (video grid subtitle ke liye; -1 = koi nahi). */
    public static final String EXTRA_PROJECT_NUMBER = "gallery_project_number";

    // v170: ek display name = EK row. Ek hi naam ke alag
    // BUCKET_ID (masalan AdobeLightroom 1 + 22, alag jagah par
    // pare folder) ids list me merge ho jate hain; count jama,
    // cover sab se nayi media (neeche addToBucket).
    static final class Bucket {
        final List<String> ids = new ArrayList<>();
        final String name;
        int count;
        long coverId;
        // v179 folder sort: sab se nayi file ka modified waqt,
        // kul size, zyada tar file type (Modified/Type/Size sort)
        long modified;
        long totalSize;
        String type = "";
        final Map<String, Integer> typeCounts = new LinkedHashMap<>();
        Bucket(String name) { this.name = name; }
    }

    /**
     * v170 (PURE): DATE_ADDED DESC scan ki ek row ko naam walay
     * bucket me jama karo. Bucket pehli dafa banta hai to wohi
     * row us naam ki sab se nayi media hai (poora scan nayi se
     * purani taraf hai) — cover wohi rehta hai, baad wali rows
     * (chahe dusre BUCKET_ID ki hon) cover nahi badaltin.
     */
    static Bucket addToBucket(Map<String, Bucket> byName, String bucketId,
            String name, String fallbackName, long mediaId) {
        if (bucketId == null) bucketId = "";
        if (name == null || name.isEmpty()) name = fallbackName;
        Bucket b = byName.get(name);
        if (b == null) {
            b = new Bucket(name);
            b.coverId = mediaId;
            byName.put(name, b);
        }
        if (!b.ids.contains(bucketId)) b.ids.add(bucketId);
        b.count++;
        return b;
    }

    /**
     * v179 (PURE): ek file ki sort maloomat folder me jama karo
     * — modified sab se nayi file ka, size kul jama, type wohi
     * jo folder me sab se zyada ho. Folder na mile to kuch nahi.
     */
    static void applyBucketMeta(Map<String, Bucket> byName, String name,
            String fallbackName, long modified, long size, String mime) {
        if (name == null || name.isEmpty()) name = fallbackName;
        Bucket b = byName.get(name);
        if (b == null) return;
        if (modified > b.modified) b.modified = modified;
        if (size > 0) b.totalSize += size;
        String t = mime == null ? "" : mime.trim().toLowerCase();
        if (!t.isEmpty()) {
            int n = b.typeCounts.containsKey(t)
                ? b.typeCounts.get(t) + 1 : 1;
            b.typeCounts.put(t, n);
            int best = b.typeCounts.containsKey(b.type)
                ? b.typeCounts.get(b.type) : 0;
            if (n > best) b.type = t;
        }
    }

    /**
     * v170 (PURE): bucket selection — null = All (koi selection
     * nahi, purana rawaiya), ek id = purani "BUCKET_ID=?" shakal,
     * merged ids = "BUCKET_ID IN (?,?,...)". Sirf selection
     * badalta hai; projection/order (DATE_ADDED DESC) frozen hai.
     * Khaali list kabhi nahi ati (bucket me kam az kam ek id
     * hota hai) — phir bhi "1=0" (kuch nahi) All se mehfooz hai.
     */
    static String bucketSelection(String column, List<String> bucketIds) {
        if (bucketIds == null) return null;
        if (bucketIds.isEmpty()) return "1=0";
        if (bucketIds.size() == 1) return column + "=?";
        StringBuilder sb = new StringBuilder(column).append(" IN (");
        for (int i = 0; i < bucketIds.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('?');
        }
        return sb.append(')').toString();
    }

    /** v170 (PURE): bucketSelection ke args, wohi tartib. */
    static String[] bucketSelectionArgs(List<String> bucketIds) {
        if (bucketIds == null) return null;
        return bucketIds.toArray(new String[0]);
    }

    private final List<Bucket> mBuckets = new ArrayList<>();
    private int mTotalCount = 0;
    // v182: folder load ke waqt mila ghost set yaad — bara
    // folder khulne par wahi check dobara poora scan nahi
    // karta (chhota folder foran, bara late isi liye tha)
    private java.util.Set<Long> mMissingImageIds = null;
    // v132: "All Images" row ka cover — gallery ki sab se pehli
    // (sab se nayi) image; buckets query DATE_ADDED DESC hai, is
    // liye pehli row hi asal cover hai
    private long mAllCoverId = -1;

    // v166 Video Picker: image mode se BILKUL alag state — apne
    // buckets/count/cover/durations/thumb-cache, taake image query
    // or image selection kabhi na chhue. Grid/selection/toolbar
    // ka code mushtarka hai (mIds/mSelectedIds dono modes me).
    private boolean mVideoMode = false;
    private final List<Bucket> mVideoBuckets = new ArrayList<>();
    private int mVideoTotalCount = 0;
    private long mVideoAllCoverId = -1;
    private java.util.Map<Long, Long> mVideoDurations = new java.util.HashMap<>();
    // v166: video grid factory 4x (preview) — image wali grid
    // setting se alag persisted, cycle wohi 2-6
    private int mVideoCols = 4;
    private int mProjectNumber = -1;

    // Grid state — v131 (Defect 2 fix): ids LOAD order me (Newest
    // pehle) + DISPLAY order ki alag list; selection image ID par.
    // Naam sirf Name-sort ke liye alag se (lazy) ate hain.
    private boolean mInGrid = false;
    private int mGridGeneration = 0;
    private String mGridTitle = "";
    // v170: khulay folder ke bucket ids (merged naam par 2+); null = All
    private List<String> mBucketIds = null;
    private List<Long> mLoadOrder = new ArrayList<>();
    private List<Long> mIds = new ArrayList<>();
    private java.util.Map<Long, String> mNames = null;
    private final Set<Long> mSelectedIds = new HashSet<>();
    private GridView mGrid;
    private GalleryAdapter mAdapter;
    // v134: scroll handle (right edge, scroll fraction ke sath
    // chalti hui, drag = scrub) — BulkScrollHandle khud sambhalta hai
    private BulkScrollHandle mScrollHandle;
    private int mCols = BulkGalleryState.DEFAULT_GRID;
    private int mSortMode = BulkGalleryState.SORT_NEWEST;
    // v132 redesign: Add Mode setting (persisted) — factory default
    // Auto–Move; gear icon se badalti hai (header, theme ki jagah)
    private static final String PREFS_GALLERY = "bulk_gallery";
    private static final String KEY_ADD_CHOICE = "add_choice";
    private static final String KEY_GALLERY_MODE = "gallery_mode";
    // Gallery Mode switch (folder screen upar): ON = select par
    // neeche Share/Copy/Move/Delete/More bar; OFF = purana Add
    // wala tareeka, bar nahi ati. Choice save rehti hai.
    private boolean mGalleryMode = true;
    private int mAddChoice = BulkGalleryState.CHOICE_AUTO_MOVE;

    // Toolbar refs (refresh ke liye)
    private TextView mCountLabel;
    private TextView mSelectAllBtn;
    private TextView mConfirmBtn;
    private TextView mSortLabel;
    private TextView mGridLabel;
    private TextView mTotalLabel;
    // v132: Lock / Clear (toolbar row 1)
    private LinearLayout mLockPill;
    private ImageView mLockIcon;
    private TextView mLockLabel;
    // Gallery mode: selection par neeche wali professional bar
    // (Share / Copy / Move / Delete / More) — image aur video
    // dono grid me ek jaisi. Delete yahin se wohi Recycle Bin
    // center-blur confirm kholta hai jo v180 me tha.
    private LinearLayout mSelectBar;
    private final List<View> mBarActionViews = new ArrayList<>();
    private Set<Long> mTrashPendingIds;
    private Set<Long> mTrashCounterpartIds;
    private boolean mTrashPendingVideo;
    // Move par system write-ijazat chahiye ho to pending kaam
    private Set<Long> mWritePendingIds;
    private boolean mWritePendingVideo;
    private String mWritePendingPath;
    private String mWritePendingFolder;

    // Drag-select state (positions — display order par hisaab)
    private boolean mDragging = false;
    private int mDragAnchor = -1;
    private int mDragCurrent = -1;
    private Set<Integer> mDragBase = new HashSet<>();
    // v129: paint-style swipe select — ungli ghaseetne ki shuruaat
    private int mDownPos = -1;
    private float mDownX = -1;
    private float mDownY = -1;
    // v132: paint (swipe) drag hai ya long-press wala range drag;
    // paint ka target state (anchor ki toggled halat, lock-aware);
    // or ye gesture scroll-qarar paya (is me paint kabhi nahi banta)
    private boolean mDragPaint = false;
    private boolean mDragPaintState = true;
    private boolean mGestureScroll = false;
    // v132: LOCK — on ho to selection se kuch hataya nahi ja sakta
    // (tap/drag/Select-All sab par); Clear hi wahid unselect rasta
    // hai. Screen ki had tak — persist nahi hota, default OFF.
    private boolean mLocked = false;
    // v173/v174: hold-preview — ungli thodi dair ruki rahe to full screen (600ms, 2s bohat slow tha)
    // preview; hile to purana drag/range-select hi chalta hai.
    private final Handler mHoldHandler = new Handler(Looper.getMainLooper());
    private Runnable mHoldRunnable;
    private boolean mHoldPendingRange = false;
    private boolean mHoldPreviewShown = false;
    static final long HOLD_PREVIEW_MS = 600L;

    // v176 CRASH FIX: cache ginti par nahi, size par hai —
    // 240 bari tasveerein memory bhar kar app band kar sakti
    // theen. Har cache zyada se zyada 16 MB.
    private final LruCache<Long, Bitmap> mThumbCache =
        new LruCache<Long, Bitmap>(16 * 1024 * 1024) {
            @Override protected int sizeOf(Long k, Bitmap b) {
                return b.getByteCount();
            }
        };
    // v166: video ids image ids se takra sakti hain — alag cache
    private final LruCache<Long, Bitmap> mVideoThumbCache =
        new LruCache<Long, Bitmap>(16 * 1024 * 1024) {
            @Override protected int sizeOf(Long k, Bitmap b) {
                return b.getByteCount();
            }
        };
    // v176 crash guard: mehdood pool — pehle har khaali box
    // apna thread banata tha. v178: 6 worker + stale skip +
    // waiting targets, taake 3701 items par blank green box
    // na rahen aur load tez ho, crash bhi na ho.
    private final java.util.concurrent.ExecutorService mThumbPool =
        java.util.concurrent.Executors.newFixedThreadPool(3);
    private final java.util.Map<String,
            java.util.List<java.lang.ref.WeakReference<ImageView>>>
        mThumbWaiting = java.util.Collections.synchronizedMap(
            new java.util.HashMap<>());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BulkRunSettings.liveMode(this);
        BulkTheme.applyWindow(this);
        // v177 wala rasta: koi loading/spinner screen nahi.
        // Themed khaali root sirf blink rokne ke liye, folder
        // scan khatam hotay hi foran showFolders().
        View blank = new View(this);
        blank.setBackgroundColor(BulkTheme.appBg(this));
        setContentView(blank);
        // v132 redesign: Add Mode setting load (factory default Auto–Move)
        mAddChoice = BulkGalleryState.clampChoice(getSharedPreferences(
            PREFS_GALLERY, MODE_PRIVATE).getInt(KEY_ADD_CHOICE,
                BulkGalleryState.CHOICE_AUTO_MOVE));
        // v133: Sort + Grid bhi persisted (factory: Newest / Grid 3) —
        // Preview surfaces bhi yahi keys parhte hain
        android.content.SharedPreferences gp = getSharedPreferences(PREFS_GALLERY, MODE_PRIVATE);
        mSortMode = BulkGalleryState.resolveSortPref(
            gp.getInt(BulkGalleryState.KEY_SORT, BulkGalleryState.PREF_ABSENT));
        mCols = BulkGalleryState.resolveGridPref(
            gp.getInt(BulkGalleryState.KEY_GRID, BulkGalleryState.PREF_ABSENT));
        // v166: video grid alag pref, factory 4x
        mGalleryMode = gp.getBoolean(KEY_GALLERY_MODE, true);
        mVideoCols = Math.max(BulkGalleryState.MIN_COLUMNS,
            Math.min(BulkGalleryState.MAX_COLUMNS, gp.getInt("video_grid", 4)));
        if (getIntent() != null) {
            mProjectNumber = getIntent().getIntExtra(EXTRA_PROJECT_NUMBER, -1);
        }
        new Thread(() -> {
            boolean ok = false;
            try {
                // v182: ghost-purge folder screen ke rastay me
                // nahi — pehle purge (TermuxMod ki har file
                // check) khatam honay tak blank screen rehti
                // thi. Folders pehle, purge peeche. Count/cover
                // par asar nahi: loadBuckets ghost pehle hi
                // count se bahar rakhta hai.
                ok = loadBuckets();
            } catch (Throwable ignored) {}
            final boolean loaded = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!loaded) {
                    BulkTheme.showToast(this, BulkStrings.t(this, BulkStrings.GALLERY_EMPTY));
                    finish();
                    return;
                }
                // v132: gallery khaali ho tab bhi folder screen
                // dikhti hai — System Picker wala rasta wahan bhi
                // mojood rehta hai (pehle screen band ho jati thi)
                showFolders();
            });
            if (!loaded) return;
            // v182: video folders peeche pehle se load — Video
            // Picker dabane tak list tayyar, 0/blank der nahi.
            // Ek ke baad ek (image load se takrao nahi), design
            // aur rawaiya v180 wala hi hai.
            try { loadVideoBuckets(); } catch (Throwable ignored) {}
            try {
                BulkMediaRegister.purgeGhostEntries(this, true);
            } catch (Throwable ignored) {}
        }).start();
    }

    private android.widget.ProgressBar loadingSpinner() {
        android.widget.ProgressBar spinner =
            new android.widget.ProgressBar(this);
        try {
            spinner.setIndeterminateTintList(
                android.content.res.ColorStateList.valueOf(
                    BulkTheme.accent(this)));
        } catch (Throwable ignored) {}
        return spinner;
    }

    // Delete/refresh ke doran loading overlay (counter: dono
    // taraf refresh ek sath chale to pehla khatam honay par
    // overlay waqt se pehle na hate).
    private View mLoadingOverlay;
    private int mLoadingCount;

    private void showLoadingOverlay() {
        runOnUiThread(() -> {
            mLoadingCount++;
            try {
                ViewGroup content = findViewById(android.R.id.content);
                if (content == null) return;
                if (mLoadingOverlay == null) {
                    FrameLayout overlay = new FrameLayout(this);
                    overlay.setBackgroundColor(0x59000000);
                    overlay.setClickable(true);
                    overlay.addView(loadingSpinner(),
                        new FrameLayout.LayoutParams(
                            BulkTheme.dp(this, 44), BulkTheme.dp(this, 44),
                            Gravity.CENTER));
                    mLoadingOverlay = overlay;
                }
                if (mLoadingOverlay.getParent() == null) {
                    content.addView(mLoadingOverlay,
                        new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                }
            } catch (Throwable ignored) {}
        });
    }

    private void hideLoadingOverlay() {
        runOnUiThread(() -> {
            if (mLoadingCount > 0) mLoadingCount--;
            if (mLoadingCount == 0 && mLoadingOverlay != null
                    && mLoadingOverlay.getParent() != null) {
                ((ViewGroup) mLoadingOverlay.getParent())
                    .removeView(mLoadingOverlay);
            }
        });
    }

    @Override
    protected void onDestroy() {
        mGridGeneration++;
        try { mThumbPool.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (mInGrid) {
            mInGrid = false;
            mSelectedIds.clear();
            showFolders();
            return;
        }
        // v166: video folders se back = image folders (screen band nahi)
        if (mVideoMode) {
            switchMode(false);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // v132: gesture beech me ruk jaye (notification shade, call,
        // focus change) to painting state atka na rahe — agli dafa
        // screen par aane par drag saaf halat se shuru hota hai.
        resetDrag();
    }

    /** Har drag/paint state ko saaf karo — stuck "painting" mumkin hi nahi rehta. */
    private void resetDrag() {
        if (mHoldRunnable != null) {
            mHoldHandler.removeCallbacks(mHoldRunnable);
            mHoldRunnable = null;
        }
        mHoldPendingRange = false;
        mDragging = false;
        mDragPaint = false;
        mDragAnchor = -1;
        mDragCurrent = -1;
        mDownPos = -1;
        mGestureScroll = false;
    }

    // ------------------------------------------------------------ MediaStore

    /**
     * v179: favorite folder sab se upar, andar folder sort
     * icon wali choice (reference walay 8 option).
     */
    private void sortBuckets(List<Bucket> buckets) {
        sortBuckets(buckets, mVideoMode);
    }

    private void sortBuckets(List<Bucket> buckets, boolean video) {
        final int mode = BulkFolderOrder.mode(this);
        final java.util.Set<String> favs =
            BulkFolderOrder.favorites(this, video);
        buckets.sort((a, b) -> BulkFolderOrder.favoriteFirst(
            favs.contains(a.name), favs.contains(b.name),
            BulkFolderOrder.compare(mode,
                a.name, a.count, a.modified, a.totalSize, a.type,
                b.name, b.count, b.modified, b.totalSize, b.type)));
    }

    /**
     * v179: delete ho chuki tasveeron ki entries — file gayab
     * ya size 0. Alag query hai, frozen {_ID} wali asal query
     * nahi badalti. DATA khaali mile to entry mehfooz rehti
     * hai (kuch device par path chhupa hota hai, asal tasveer
     * chhupana nahi). Query fail ho to null — purana rawaiya,
     * andaze par kuch nahi chhupta.
     */
    private java.util.Set<Long> missingIds(List<String> bucketIds,
                                           boolean video) {
        java.util.Set<Long> missing = new HashSet<>();
        Cursor c = null;
        try {
            String column = video
                ? MediaStore.Video.Media.BUCKET_ID
                : MediaStore.Images.Media.BUCKET_ID;
            c = getContentResolver().query(
                video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE},
                bucketSelection(column, bucketIds),
                bucketSelectionArgs(bucketIds), null);
            if (c == null) return null;
            while (c.moveToNext()) {
                String data = c.isNull(1) ? null : c.getString(1);
                long size = c.isNull(2) ? -1L : c.getLong(2);
                boolean gone = data != null && !data.isEmpty()
                    && !new java.io.File(data).exists();
                if (gone || size == 0L) missing.add(c.getLong(0));
            }
            return missing;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Ghost check fail: " + e);
            return null;
        } finally {
            if (c != null) c.close();
        }
    }

    /**
     * v179: folder sort ki maloomat (Modified/Type/Size) alag
     * query se — asal bucket query aur frozen {_ID} grid query
     * dono waisi hi rehti hain. Delete wali entry is me bhi
     * nahi ginti. Fail ho to purana rawaiya (naam/count sort
     * chalega, baqi naam par girenge) — gallery nahi rukti.
     */
    private void loadBucketMeta(Map<String, Bucket> map,
            java.util.Set<Long> missing, boolean video) {
        Cursor c = null;
        try {
            c = getContentResolver().query(
                video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.MIME_TYPE},
                null, null, null);
            if (c == null) return;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                if (missing != null && missing.contains(id)) continue;
                applyBucketMeta(map, c.getString(1),
                    video ? "Videos" : "Images",
                    c.isNull(2) ? 0L : c.getLong(2),
                    c.isNull(3) ? 0L : c.getLong(3),
                    c.getString(4));
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Folder sort maloomat nahi mili: " + e);
        } finally {
            if (c != null) c.close();
        }
    }

    private boolean loadBuckets() {
        Cursor c = null;
        try {
            // EK hi scan, cursor-only: har row par File.exists
            // nahi (v177 me bhi nahi tha — hazaron files par
            // wahi blank/lag ki asal wajah thi). Size 0 yahin
            // bahar; file-gayab ghost check folders ke baad
            // peeche hota hai (onCreate), count phir taaza.
            c = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.BUCKET_ID,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.MIME_TYPE},
                null, null, MediaStore.Images.Media.DATE_ADDED + " DESC");
            if (c == null) return false;
            java.util.Set<Long> missing = new HashSet<>();
            Map<String, Bucket> map = new LinkedHashMap<>();
            int total = 0;
            long allCover = -1;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                long size = c.isNull(3) ? -1L : c.getLong(3);
                if (size == 0L) {
                    missing.add(id);
                    continue;
                }
                if (allCover < 0) allCover = id;
                addToBucket(map, c.getString(1), c.getString(2), "Images", id);
                applyBucketMeta(map, c.getString(2), "Images",
                    c.isNull(4) ? 0L : c.getLong(4), size, c.getString(5));
                total++;
            }
            mMissingImageIds = missing;
            // v180 audit: local list pehle, UI thread par swap —
            // trash ke baad dobara load par count/cover taaza,
            // purani list me jama nahi hota
            List<Bucket> buckets = new ArrayList<>(map.values());
            sortBuckets(buckets, false);
            final int totalFinal = total;
            final long allCoverFinal = allCover;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mBuckets.clear();
                mBuckets.addAll(buckets);
                mTotalCount = totalFinal;
                mAllCoverId = allCoverFinal;
            });
            return true;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "MediaStore buckets nahi mile: " + e);
            return false;
        } finally {
            if (c != null) c.close();
        }
    }

    /**
     * v166 Video Picker buckets — image query se BILKUL alag
     * (MediaStore.Video, DATE_ADDED DESC: sab se nayi video pehle,
     * wahi pehli row "All Videos" ka cover hai). Image wali
     * v157-frozen query ko ye kabhi nahi chhoota.
     */
    private boolean loadVideoBuckets() {
        Cursor c = null;
        try {
            c = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.BUCKET_ID,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.MIME_TYPE},
                null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c == null) return loadVideoBucketsLegacy();
            // EK hi pass, cursor-only (har video par
            // File.exists nahi — image wali hi wajah).
            Map<String, Bucket> map = new LinkedHashMap<>();
            List<Bucket> buckets = new ArrayList<>();
            int total = 0;
            long allCover = -1;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                long size = c.isNull(3) ? -1L : c.getLong(3);
                if (size == 0L) continue;
                if (allCover < 0) allCover = id;
                // v170: video buckets bhi naam par merge (image jaisa)
                addToBucket(map, c.getString(1), c.getString(2), "Videos", id);
                applyBucketMeta(map, c.getString(2), "Videos",
                    c.isNull(4) ? 0L : c.getLong(4), Math.max(0L, size),
                    c.getString(5));
                total++;
            }
            buckets.addAll(map.values());
            sortBuckets(buckets, true);
            // v179 crash guard: list UI thread par hi badlo,
            // background se clear/addAll par tap-sort se
            // ConcurrentModification crash ho sakta tha
            final int totalFinal = total;
            final long allCoverFinal = allCover;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mVideoBuckets.clear();
                mVideoBuckets.addAll(buckets);
                mVideoTotalCount = totalFinal;
                mVideoAllCoverId = allCoverFinal;
            });
            return true;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "MediaStore video buckets nahi mile: " + e);
            // v180 audit: one-pass query fail ho to purana
            // rasta — gallery khaali nahi hoti
            return loadVideoBucketsLegacy();
        } finally {
            if (c != null) c.close();
        }
    }

    /**
     * v180 audit fallback: purani video bucket query
     * (bucket + missingIds + loadBucketMeta alag pass) —
     * sirf tab jab one-pass query fail ho jaye.
     */
    private boolean loadVideoBucketsLegacy() {
        Cursor c = null;
        try {
            c = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.BUCKET_ID,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE},
                null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c == null) return false;
            java.util.Set<Long> missing = missingIds(null, true);
            Map<String, Bucket> map = new LinkedHashMap<>();
            int total = 0;
            long allCover = -1;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                if (missing != null && missing.contains(id)) continue;
                if (allCover < 0) allCover = id;
                addToBucket(map, c.getString(1), c.getString(2),
                    "Videos", id);
                total++;
            }
            loadBucketMeta(map, missing, true);
            List<Bucket> buckets = new ArrayList<>(map.values());
            sortBuckets(buckets, true);
            final int totalFinal = total;
            final long allCoverFinal = allCover;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mVideoBuckets.clear();
                mVideoBuckets.addAll(buckets);
                mVideoTotalCount = totalFinal;
                mVideoAllCoverId = allCoverFinal;
            });
            return true;
        } catch (Exception e) {
            Logger.logError(LOG_TAG,
                "MediaStore video buckets fallback fail: " + e);
            return false;
        } finally {
            if (c != null) c.close();
        }
    }

    /** v166: video folder ke ids + durations (DATE_ADDED DESC, Newest pehle). v170: merged naam par bucketIds 2+ (IN selection). */
    private List<Long> loadVideoIds(List<String> bucketIds) {
        List<Long> out = new ArrayList<>();
        java.util.Map<Long, Long> durations = new java.util.HashMap<>();
        Cursor c = null;
        try {
            String sel = bucketSelection(MediaStore.Video.Media.BUCKET_ID, bucketIds);
            String[] args = bucketSelectionArgs(bucketIds);
            c = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.MIME_TYPE},
                sel, args, MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c != null) {
                while (c.moveToNext()) {
                    // v180: ghost (delete ho chuki) video isi
                    // pass me bahar — alag missingIds scan nahi
                    String data = c.isNull(2) ? null : c.getString(2);
                    long size = c.isNull(3) ? -1L : c.getLong(3);
                    if (size == 0L || (data != null && !data.isEmpty()
                            && !new java.io.File(data).exists())) continue;
                    long id = c.getLong(0);
                    out.add(id);
                    durations.put(id, c.isNull(1) ? 0L : c.getLong(1));
                }
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "MediaStore videos nahi mili: " + e);
            // v180 audit: one-pass fail ho to purani query —
            // folder khaali nahi dikhta
            return loadVideoIdsLegacy(bucketIds);
        } finally {
            if (c != null) c.close();
        }
        if (c == null) return loadVideoIdsLegacy(bucketIds);
        mVideoDurations = durations;
        return out;
    }

    /** Purani video ids query (fallback): {_ID, DURATION} + missingIds. */
    private List<Long> loadVideoIdsLegacy(List<String> bucketIds) {
        List<Long> out = new ArrayList<>();
        java.util.Map<Long, Long> durations = new java.util.HashMap<>();
        Cursor c = null;
        try {
            String sel = bucketSelection(
                MediaStore.Video.Media.BUCKET_ID, bucketIds);
            String[] args = bucketSelectionArgs(bucketIds);
            c = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.MediaColumns.MIME_TYPE},
                sel, args, MediaStore.Video.Media.DATE_ADDED + " DESC");
            java.util.Set<Long> missing = missingIds(bucketIds, true);
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    if (missing != null && missing.contains(id)) {
                        continue;
                    }
                    out.add(id);
                    durations.put(id, c.isNull(1) ? 0L : c.getLong(1));
                }
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG,
                "MediaStore videos fallback fail: " + e);
        } finally {
            if (c != null) c.close();
        }
        mVideoDurations = durations;
        return out;
    }

    /**
     * v166: Image <-> Video Picker switch. Selection saaf, grid
     * band; video mode me buckets taaza load hote hain (khaali
     * hon tab bhi folder screen dikhti hai — All Videos 0 ke sath).
     */
    private void switchMode(final boolean video) {
        if (mVideoMode == video) return;
        mVideoMode = video;
        mInGrid = false;
        mSelectedIds.clear();
        resetDrag();
        if (!video) {
            showFolders();
            return;
        }
        // v180: video folders foran dikhao (cache/All Videos),
        // taaza list peeche load ho kar wahin refresh hogi —
        // pehle poora scan khatam honay tak purani screen
        // atki rehti thi, video select sust lagta tha.
        // v182: list pehle se load hai to asal count ke sath
        // foran ayegi, 0 wala flash nahi; taaza load phir bhi
        // peeche chal kar wahin refresh kar dega.
        showFolders();
        new Thread(() -> {
            try { loadVideoBuckets(); } catch (Throwable ignored) {}
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (mVideoMode && !mInGrid) showFolders();
            });
        }).start();
    }

    /** v166 (PURE): duration badge — 0:18 / 1:05 / 1:02:03; 0 ya negative = 0:00. */
    static String formatDuration(long ms) {
        if (ms <= 0) return "0:00";
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
        return m + ":" + (s < 10 ? "0" : "") + s;
    }

    /**
     * v131 (Defect 2 fix): v129 wala PROVEN query bilkul waisa hi —
     * projection SIRF {_ID}, order DATE_ADDED DESC (load order =
     * Newest pehle). v130 ne projection me DISPLAY_NAME/DATE_ADDED
     * jor kar Entry list bana di thi; owner ke phone par usi tabdeeli
     * ke baad gallery khaali ho gayi (v129 me yahi screen bhari hui
     * chalti thi). Display order BulkGalleryState.orderIds se banta
     * hai; naam Name-sort ke waqt alag query se ate hain (fetchNames).
     */
    private List<Long> loadIds(List<String> bucketIds) {
        // v166: video mode apni alag query par jata hai — neeche
        // wali image query (v157 frozen) bilkul nahi badalti.
        // v170: sirf selection merged ids par IN (...) hota hai;
        // projection {_ID} or DATE_ADDED DESC order wohi frozen.
        if (mVideoMode) return loadVideoIds(bucketIds);
        List<Long> out = new ArrayList<>();
        Cursor c = null;
        try {
            String sel = bucketSelection(MediaStore.Images.Media.BUCKET_ID, bucketIds);
            String[] args = bucketSelectionArgs(bucketIds);
            c = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID},
                sel, args, MediaStore.Images.Media.DATE_ADDED + " DESC");
            if (c != null) {
                while (c.moveToNext()) {
                    out.add(c.getLong(0));
                }
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "MediaStore images nahi mili: " + e);
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    /**
     * Name-sort ke liye display names — alag, lazy query. Fail ho to
     * mNames null rehta hai aur Name-sort load order par gir jata hai
     * (gallery ka main rasta is par munhasir NAHI hai).
     */
    private void fetchNamesAsync() {
        final List<String> bucketIds = mBucketIds;
        new Thread(() -> {
            java.util.Map<Long, String> names = new java.util.HashMap<>();
            Cursor c = null;
            try {
                // v170: merged folder ke tamam buckets ke naam
                // (ek id par purani =? shakal hi rehti hai)
                String sel = bucketSelection(MediaStore.Images.Media.BUCKET_ID, bucketIds);
                String[] args = bucketSelectionArgs(bucketIds);
                // v166: Name-sort video mode me bhi — sirf URI badalta hai
                c = getContentResolver().query(
                    mVideoMode ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID,
                        MediaStore.Images.Media.DISPLAY_NAME},
                    sel, args, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        String n = c.getString(1);
                        names.put(c.getLong(0), n != null ? n : "");
                    }
                }
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Naam nahi mile (Name-sort fallback): " + e);
                return;
            } finally {
                if (c != null) c.close();
            }
            final java.util.Map<Long, String> ready = names;
            runOnUiThread(() -> {
                mNames = ready;
                if (mInGrid && mSortMode == BulkGalleryState.SORT_NAME) {
                    mIds = BulkGalleryState.orderIds(mLoadOrder, mSortMode, mNames);
                    refreshGridState();
                }
            });
        }).start();
    }

    private static Uri uriFor(long id) {
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }

    /** v166: mojooda mode ka content URI (image wala uriFor waisa hi rehta hai). */
    private Uri uriForMode(long id) {
        return mVideoMode
            ? ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            : uriFor(id);
    }

    // ------------------------------------------------------------ folder list

    private void showFolders() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));
        // v136 (owner ka FINAL header layout, preview
        // pv_v136_picker_chip): folderListHeader — back + title +
        // System Picker chip EK hi row me TITLE line par centered;
        // subtitle un ke neeche full width, saaf gap ke sath. Gear
        // is header me nahi (settings sirf gallery grids me hain).
        root.addView(folderListHeader());

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        // v170: top padding 0 — divider se pehli row (All Images)
        // tak sirf us row ka 10dp topMargin hai, bilkul baqi rows
        // ke darmiyan walay 10dp gap jaisa. Pehle 12dp padding +
        // 10dp margin mil kar double/uneven gap banta tha.
        body.setPadding(BulkTheme.dp(this, 18), 0,
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 14));
        scroll.addView(body);
        root.addView(scroll);

        // v132: All Images ka cover ab gallery ki pehli image hai
        // (pehle khaali box ata tha — coverId -1 pass ho raha tha)
        // v166: video mode me yehi list All Videos + video buckets
        // dikhati hai (apna count/cover — image state alag rehta hai)
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        allLp.topMargin = BulkTheme.dp(this, 10);
        body.addView(folderRow(null,
            BulkStrings.t(this, mVideoMode ? BulkStrings.ALL_VIDEOS : BulkStrings.ALL_IMAGES),
            mVideoMode ? mVideoTotalCount : mTotalCount,
            mVideoMode ? mVideoAllCoverId : mAllCoverId), allLp);
        for (Bucket b : (mVideoMode ? mVideoBuckets : mBuckets)) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = BulkTheme.dp(this, 10);
            body.addView(folderRow(b.ids, b.name, b.count, b.coverId), lp);
        }
        if ((mVideoMode ? mVideoTotalCount : mTotalCount) == 0) {
            TextView empty = new TextView(this);
            empty.setText(BulkStrings.t(this,
                mVideoMode ? BulkStrings.VIDEOS_EMPTY : BulkStrings.GALLERY_EMPTY));
            empty.setTextColor(BulkTheme.textMuted(this));
            empty.setTextSize(12);
            empty.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ep.topMargin = BulkTheme.dp(this, 16);
            empty.setLayoutParams(ep);
            body.addView(empty);
        }
        setContentView(root);
        BulkFonts.apply(this);
    }

    /**
     * v136 folder-list header (owner ka approved layout, preview
     * pv_v136_picker_chip): PEHLI row me back button, title or
     * System Picker chip — teeno TITLE line par vertically
     * centered (ek saaf row). Subtitle is row ke NEECHE full
     * width par ati hai, chip ke bottom se kam az kam 8dp saaf
     * gap ke sath — chip subtitle ko kabhi nahi chhooti.
     * (Aam subHeader yahan istemal nahi hota: wahan right button
     * title+subtitle ke pure block par center hota hai, jis se
     * 40dp chip subtitle se takrati thi.)
     */
    private View folderListHeader() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 20), 0);
        // v166: video folders se back image folders par le jata hai
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_back, 34,
            v -> { if (mVideoMode) switchMode(false); else finish(); }));

        TextView title = new TextView(this);
        title.setText(BulkStrings.t(this,
            mVideoMode ? BulkStrings.VIDEO_PICKER : BulkStrings.ADD_WALLPAPERS));
        title.setTextSize(16);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(BulkTheme.textMain(this));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = BulkTheme.dp(this, 10);
        tlp.rightMargin = BulkTheme.dp(this, 8);
        title.setLayoutParams(tlp);
        bar.addView(title);

        // v166 (approved preview app-preview-1-add-v5): top-right
        // pill ab Video Picker hai (video mode me Image Picker —
        // wapas image folders); System Picker pill ki jagah us ke
        // NEECHE, divider line ke just upar (line ko chhoota nahi),
        // ek gol folder-icon button hai — wohi purana system
        // picker, behavior bilkul nahi badla.
        bar.addView(pickerToggleChip());
        wrap.addView(bar);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        subRow.setPadding(BulkTheme.dp(this, 20), 0, BulkTheme.dp(this, 20),
            BulkTheme.dp(this, 8));
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srlp.topMargin = BulkTheme.dp(this, 8);
        subRow.setLayoutParams(srlp);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, mVideoMode
            ? BulkStrings.ADD_VIDEOS_SUBTITLE : BulkStrings.ADD_WALLPAPERS_SUBTITLE));
        sub.setTextSize(11);
        sub.setTextColor(BulkTheme.textMuted(this));
        sub.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        subRow.addView(sub);
        // v179: folder icon ke sath sirf sort icon — tap par
        // folder sort chun lo. Har row par grip/drag nahi hai.
        subRow.addView(folderSortButton());
        subRow.addView(systemPickerFolderButton());
        wrap.addView(subRow);

        View line = new View(this);
        line.setBackground(BulkTheme.hLine(this));
        wrap.addView(line, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f))));
        return wrap;
    }

    /**
     * Gallery Mode switch — select grid me, Clear ke baad
     * (jahan pehle Delete pill tha; Delete ab neeche bar me
     * hai, ek hi jagah). Sirf icon + switch, faltu text nahi.
     * ON: select karne par neeche gallery wali bar (Share /
     * Copy / Move / Delete / More) ati hai. OFF: bar nahi ati,
     * purana Add wala tareeka hi chalta hai. Image aur video
     * dono grid me yehi chip hai, choice save rehti hai,
     * badalte hi bar foran dikhti/chhupti hai.
     */
    private View galleryModeChip() {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(BulkTheme.pillBg(this));
        chip.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 2),
            BulkTheme.dp(this, 4), BulkTheme.dp(this, 2));
        chip.setContentDescription(
            BulkStrings.t(this, BulkStrings.GALLERY_MODE));
        final ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_image,
            mGalleryMode ? BulkTheme.accent(this)
                : BulkTheme.textMuted(this), 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        chip.addView(iv);
        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(mGalleryMode);
        sw.setContentDescription(
            BulkStrings.t(this, BulkStrings.GALLERY_MODE));
        sw.setOnCheckedChangeListener((button, on) -> {
            mGalleryMode = on;
            getSharedPreferences(PREFS_GALLERY, MODE_PRIVATE).edit()
                .putBoolean(KEY_GALLERY_MODE, on).apply();
            iv.setColorFilter(on ? BulkTheme.accent(this)
                : BulkTheme.textMuted(this));
            refreshGridState();
        });
        chip.addView(sw);
        chip.setClickable(true);
        chip.setOnClickListener(v -> sw.toggle());
        return chip;
    }

    /**
     * v166 Video Picker CHIP (approved preview
     * app-preview-1-add-v5): folder-list header ke top-right me
     * wohi themed pill chip jo v136 se System Picker ki thi —
     * wohi jagah, wohi ~40dp size/style — ab video glyph +
     * "Video Picker" text; tap = video folders. Video mode me
     * yehi chip "Image Picker" ban kar image folders par wapas
     * le jati hai. System Picker ab chip ke neeche gol folder
     * button par hai (systemPickerFolderButton).
     */
    private View pickerToggleChip() {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(BulkTheme.pillBg(this));
        chip.setPadding(BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 12), 0);
        chip.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, BulkTheme.dp(this, 40)));
        ImageView iv = BulkTheme.icon(this,
            mVideoMode ? R.drawable.ic_bulk_image : R.drawable.ic_bulk_video,
            BulkTheme.accent(this), 16);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16)));
        chip.addView(iv);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this,
            mVideoMode ? BulkStrings.IMAGE_PICKER : BulkStrings.VIDEO_PICKER));
        label.setTextColor(BulkTheme.textMain(this));
        label.setTextSize(12.5f);
        label.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = BulkTheme.dp(this, 6);
        label.setLayoutParams(lp);
        chip.addView(label);
        chip.setClickable(true);
        chip.setOnClickListener(v -> switchMode(!mVideoMode));
        return chip;
    }

    /**
     * v179: upar folder icon ke sath sirf MEDIUM sort icon
     * (36dp gol button, 18dp nishan — bara nahi, chhota nahi;
     * folder wala 40dp waisa hi). Tap par sab sort option.
     * Design waisa hi hai, har row par grip/drag nahi hai.
     */
    private View folderSortButton() {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(BulkTheme.circleBg(this));
        box.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 36), BulkTheme.dp(this, 36)));
        ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_sort,
            BulkTheme.accent(this), 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        box.addView(iv);
        box.setClickable(true);
        box.setContentDescription(BulkStrings.t(this, BulkStrings.SORT_SECTION));
        box.setOnClickListener(v -> showFolderSortMenu());
        return box;
    }

    /** Sort icon tap: chhota menu, choice save, list wahin sort. */
    private void showFolderSortMenu() {
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.SORT_SECTION), dialog);
        final int current = BulkFolderOrder.mode(this);
        // Sirf reference walay 8 option, screenshot wali tartib
        final int[] modes = {BulkFolderOrder.SORT_NAME,
            BulkFolderOrder.SORT_NAME_DESC,
            BulkFolderOrder.SORT_MODIFIED_NEWEST,
            BulkFolderOrder.SORT_MODIFIED_OLDEST,
            BulkFolderOrder.SORT_TYPE_ASC,
            BulkFolderOrder.SORT_TYPE_DESC,
            BulkFolderOrder.SORT_SIZE_LARGEST,
            BulkFolderOrder.SORT_SIZE_SMALLEST};
        final String[] keys = {BulkStrings.SORT_NAME_ASC,
            BulkStrings.SORT_NAME_DESC,
            BulkStrings.SORT_MODIFIED_NEWEST,
            BulkStrings.SORT_MODIFIED_OLDEST,
            BulkStrings.SORT_TYPE_ASC,
            BulkStrings.SORT_TYPE_DESC,
            BulkStrings.SORT_SIZE_LARGEST,
            BulkStrings.SORT_SIZE_SMALLEST};
        // Aath option screen se bahar na jayen — menu scroll hoga,
        // design/row waisi hi hai
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
        panel.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        for (int i = 0; i < modes.length; i++) {
            final int mode = modes[i];
            settingRow(rows, dialog, BulkStrings.t(this, keys[i]),
                current == mode, () -> {
                    BulkFolderOrder.saveMode(this, mode);
                    sortBuckets(mBuckets, false);
                    sortBuckets(mVideoBuckets, true);
                    showFolders();
                });
        }
        BulkTheme.showPanelDialog(this, panel);
        BulkFonts.applyToTree(this, panel);
    }

    /**
     * v166 (approved preview): Video Picker pill ke neeche,
     * divider line ke just upar (line ko chhoota nahi — subRow
     * ki bottom padding gap rakhti hai) ek gol, middle-size
     * (40dp) folder-icon button — yehi purana System Picker hai,
     * behavior bilkul nahi badla (launchSystemPicker wohi hai).
     */
    private View systemPickerFolderButton() {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(BulkTheme.circleBg(this));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 40), BulkTheme.dp(this, 40));
        boxLp.leftMargin = BulkTheme.dp(this, 8);
        box.setLayoutParams(boxLp);
        ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_folder,
            BulkTheme.accent(this), 20);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 20), BulkTheme.dp(this, 20)));
        box.addView(iv);
        box.setClickable(true);
        box.setContentDescription(BulkStrings.t(this, BulkStrings.SYSTEM_PICKER));
        box.setOnClickListener(v -> launchSystemPicker());
        return box;
    }

    private static final int REQ_SYS_PICK = 47;

    /** System picker (ACTION_OPEN_DOCUMENT) — v127 wala secondary route, ab folder screen se bhi. */
    private void launchSystemPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_SYS_PICK);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "System picker nahi khula: " + e);
            BulkTheme.showToast(this, BulkStrings.t(this, BulkStrings.GALLERY_EMPTY));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_TRASH) {
            // System confirm OK = Recycle Bin me gaye; cancel
            // par selection/grid bilkul waisa hi rehta hai
            if (resultCode == RESULT_OK && mTrashPendingIds != null) {
                applyTrashedIds(mTrashPendingIds, mTrashPendingVideo,
                    mTrashCounterpartIds);
            }
            mTrashPendingIds = null;
            mTrashCounterpartIds = null;
            return;
        }
        if (requestCode == REQ_WRITE) {
            // Move ki system ijazat mili to wohi move dobara;
            // cancel par selection/grid bilkul waisa hi
            if (resultCode == RESULT_OK && mWritePendingIds != null) {
                performCopyMove(true, mWritePendingIds, mWritePendingVideo,
                    mWritePendingPath, mWritePendingFolder, true);
            } else if (mWritePendingIds != null) {
                BulkTheme.showToast(this, BulkStrings.format(this,
                    BulkStrings.COPY_MOVE_FAILED_FMT,
                    mWritePendingIds.size()));
            }
            mWritePendingIds = null;
            return;
        }
        if (requestCode != REQ_SYS_PICK || resultCode != RESULT_OK || data == null) return;
        ArrayList<Uri> uris = new ArrayList<>();
        android.content.ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        // Wohi result rasta jo gallery selection ka hai — Stage par
        // ja kar ye picks bhi staging + Duplicates hash flow se
        // guzarte hain (Copy mode; system picker par Move nahi hota)
        Intent out = new Intent();
        out.putParcelableArrayListExtra(EXTRA_URIS, uris);
        out.putExtra(EXTRA_MOVE, false);
        setResult(RESULT_OK, out);
        finish();
    }

    private View folderRow(final List<String> bucketIds, final String name, int count, long coverId) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));

        // v132 restyle: asal cover thumbnail GOL konay ke sath
        // (pehle bitmap ke konay chaukor the — bg ka radius nazar
        // hi nahi ata tha); size baqi v131 rows se ham-ahang 48dp
        final ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(BulkTheme.iconBoxBg(this));
        cover.setClipToOutline(true);
        cover.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    BulkTheme.dp(BulkGalleryActivity.this, 10));
            }
        });
        cover.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout coverWrap = new FrameLayout(this);
        coverWrap.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 48), BulkTheme.dp(this, 48)));
        coverWrap.addView(cover);
        if (mVideoMode) {
            // v166: video folder cover par chhota play nishan
            ImageView play = BulkTheme.icon(this, R.drawable.ic_bulk_play, 0xFFFFFFFF, 16);
            FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));
            pp.gravity = Gravity.CENTER;
            play.setLayoutParams(pp);
            coverWrap.addView(play);
        }
        row.addView(coverWrap);
        if (coverId >= 0) loadThumb(coverId, cover);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = BulkTheme.dp(this, 11);
        texts.setLayoutParams(tp);
        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextColor(BulkTheme.textMain(this));
        tv.setTextSize(14);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(tv);
        TextView cnt = new TextView(this);
        cnt.setText(BulkStrings.format(this,
            mVideoMode ? BulkStrings.VIDEOS_COUNT : BulkStrings.WALLPAPERS_COUNT, count));
        cnt.setTextColor(BulkTheme.textMuted(this));
        cnt.setTextSize(11);
        texts.addView(cnt);
        row.addView(texts);

        // v134 (owner ki pasand, preview pv_picker4): folder row par
        // Select All control BILKUL nahi — na pill, na icon. Folder
        // select karne ka wahid rasta grid toolbar ka Select All
        // button hai (har folder type par wohi chalta hai).
        // v179 favorite: All Images/Videos par heart nahi (woh
        // sab se upar pakki hai); baqi folder par medium heart,
        // favorite folder sort se pehle upar rehta hai.
        if (bucketIds != null) {
            final boolean fav =
                BulkFolderOrder.isFavorite(this, mVideoMode, name);
            TextView heart = new TextView(this);
            heart.setText(fav ? "\u2665" : "\u2661");
            heart.setTextSize(18);
            heart.setGravity(Gravity.CENTER);
            heart.setTextColor(fav ? 0xFFE0245E
                : BulkTheme.textMuted(this));
            heart.setContentDescription(
                fav ? "Favorite hatayo" : "Favorite karo");
            heart.setLayoutParams(new LinearLayout.LayoutParams(
                BulkTheme.dp(this, 38), BulkTheme.dp(this, 44)));
            heart.setClickable(true);
            heart.setOnClickListener(v -> {
                BulkFolderOrder.toggleFavorite(this, mVideoMode, name);
                sortBuckets(mBuckets, false);
                sortBuckets(mVideoBuckets, true);
                showFolders();
            });
            row.addView(heart);
        }
        row.setOnClickListener(v -> openGrid(bucketIds, name));
        return row;
    }

    // ------------------------------------------------------------ grid

    private void openGrid(final List<String> bucketIds, final String title) {
        openGrid(bucketIds, title, false);
    }

    /**
     * @param selectAll true ho to folder ki TAMAM images pehle se
     *                  selected aati hain (v132 whole-folder select) —
     *                  baqi flow (grid, toolbar, confirm → staging)
     *                  bilkul wohi hai
     */
    private void openGrid(final List<String> bucketIds, final String title, final boolean selectAll) {
        mInGrid = true;
        final int gridGen = ++mGridGeneration;
        mGridTitle = title;
        // v170: snapshot copy — merged ids grid/Name-sort ke liye pakkay
        mBucketIds = bucketIds == null ? null : new ArrayList<>(bucketIds);
        mNames = null;
        mSelectedIds.clear();
        // v132: lock per-visit hai — grid khulte hi hamesha OFF
        mLocked = false;
        final List<String> bucketSnapshot = mBucketIds;
        // v183: grid screen FORAN — ids ka scan peeche, screen
        // scan khatam honay tak atki/black nahi rehti. Tasveerein
        // upar se neeche ahista bharti hain, lag nahi.
        mLoadOrder = new ArrayList<>();
        mIds = new ArrayList<>();
        buildGridUi();
        new Thread(() -> {
          try {
            // v182: v177 wala rasta — grid khulne par purge
            // nahi (purge folders ke baad peeche chalta hai);
            // khaali box nahi ayega kyunke file-gayab id
            // folder load wale ghost set se bahar hai
            // v182: ghost set folder load par mil chuka hai —
            // bara folder khulne par wahi poora scan dobara
            // nahi (grid late isi liye khulta tha). Set na
            // mila ho (query fail) to purana scan hi chalega,
            // khaali box phir bhi nahi ayega.
            final List<Long> ids = mVideoMode
                ? loadIds(bucketSnapshot)
                : BulkGalleryState.visibleIds(
                    loadIds(bucketSnapshot),
                    mMissingImageIds != null ? mMissingImageIds
                        : missingIds(bucketSnapshot, false));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || gridGen != mGridGeneration || !mInGrid) return;
                mLoadOrder = ids;
                mIds = BulkGalleryState.orderIds(mLoadOrder, mSortMode, mNames);
                if (selectAll) mSelectedIds.addAll(mIds);
                refreshGridState();
            });
          } catch (Throwable ignored) {}
        }).start();
    }

    private void buildGridUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));
        // v166 (approved preview app-preview-2-videos): video grid
        // ka subtitle project ke naam par ("Project 28 ke liye live
        // video chunein" — project Stage se ata hai, na ho to aam
        // line). v169: dayein gear image grid jaisa hi hai —
        // Add Mode (Manual/Auto Copy/Move) video par bhi wahi
        // setting se badalta hai, pehle miss tha.
        root.addView(BulkTheme.subHeader(this, mGridTitle,
            mVideoMode
                ? (mProjectNumber > 0
                    ? BulkStrings.format(this, BulkStrings.VIDEO_GRID_SUBTITLE, mProjectNumber)
                    : BulkStrings.t(this, BulkStrings.VIDEO_GRID_SUBTITLE_GENERIC))
                : BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS_SUBTITLE),
            gearButton(), v -> onBackPressed()));

        // v131 (Defect 2 fix): toolbar EK hi block ki surat me header
        // ke foran neeche — kisi scrollable/weighted container ke
        // ANDAR nahi. v180: block ki height content jitni hi hai
        // (WRAP_CONTENT) — pakki 186dp par chips do line hon to
        // Add ke neeche khaali jagah reh jati thi.
        root.addView(buildToolbarBlock(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        mGrid = new GridView(this);
        mGrid.setNumColumns(cols());
        mGrid.setHorizontalSpacing(BulkTheme.dp(this, 4));
        mGrid.setVerticalSpacing(BulkTheme.dp(this, 4));
        mGrid.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 4),
            BulkTheme.dp(this, 8), BulkTheme.dp(this, 8));
        mGrid.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mAdapter = new GalleryAdapter();
        mGrid.setAdapter(mAdapter);
        mGrid.setOnItemClickListener((parent, view, position, id) -> {
            if (mDragging) return;
            toggle(position);
        });
        mGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            // Long-press: range drag tayyar, lekin selection abhi
            // nahi badalti — ungli hile to purana range-select,
            // ruki rahe to full screen preview (v173, v174 tez).
            // Chhor dein to purana anchor-select lag jata hai.
            mHoldPendingRange = true;
            mDragPaint = false;
            mDragAnchor = position;
            mDragCurrent = position;
            mDragBase = selectedPositions();
            return true;
        });
        mGrid.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                // Paint-select ki tayyari: kahan se ungli chali — tap
                // abhi bhi aam click hi rehta hai (false wapas).
                // v132: pichli gesture ka atka hua drag state pehle
                // saaf — stuck "painting" ka koi rasta nahi rehta.
                resetDrag();
                mDownPos = mGrid.pointToPosition((int) e.getX(), (int) e.getY());
                mDownX = e.getX();
                mDownY = e.getY();
                mHoldPreviewShown = false;
                if (mDownPos >= 0) {
                    final int holdPos = mDownPos;
                    mHoldRunnable = () -> {
                        mHoldRunnable = null;
                        if (mGestureScroll || mDragging) return;
                        mHoldPreviewShown = true;
                        mHoldPendingRange = false;
                        showPreview(holdPos);
                    };
                    mHoldHandler.postDelayed(mHoldRunnable, HOLD_PREVIEW_MS);
                }
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (mHoldPreviewShown) return true;
                if (mHoldPendingRange && !mDragging) {
                    float pdx = Math.abs(e.getX() - mDownX);
                    float pdy = Math.abs(e.getY() - mDownY);
                    int pslop = BulkTheme.dp(this, 10);
                    if (pdx * pdx + pdy * pdy >= pslop * pslop) {
                        // Ungli hil gayi — preview cancel, purana
                        // range-select shuru (hamesha SELECT).
                        if (mHoldRunnable != null) {
                            mHoldHandler.removeCallbacks(mHoldRunnable);
                            mHoldRunnable = null;
                        }
                        mHoldPendingRange = false;
                        mDragging = true;
                        int pos = mGrid.pointToPosition((int) e.getX(), (int) e.getY());
                        if (pos >= 0) mDragCurrent = pos;
                        applyDrag();
                        return true;
                    }
                    return true;
                }
                if (!mDragging) {
                    // PAINT SELECT (v129 rawaiya, v132 me pakka):
                    // baghair long-press ke, ungli ghaseette hi
                    // selection shuru — jis image par se ungli guzre
                    // wo paint hoti jati hai. Seedha neeche scroll
                    // selection NAHI banata (owner ke HTML wala
                    // usool: horizontal swipe = select, vertical =
                    // scroll).
                    if (mDownPos < 0 || mGestureScroll) return false;
                    float dx = Math.abs(e.getX() - mDownX);
                    float dy = Math.abs(e.getY() - mDownY);
                    int slop = BulkTheme.dp(this, 10);
                    if (dx * dx + dy * dy < slop * slop) return false;
                    if (mHoldRunnable != null) {
                        mHoldHandler.removeCallbacks(mHoldRunnable);
                        mHoldRunnable = null;
                    }
                    if (dx < dy * 0.9f) {
                        // v132 FIX: vertical-dominant gesture ab
                        // SCROLL qarar paya — is poori gesture me
                        // paint phir kabhi shuru nahi hoga. Pehle:
                        // scroll ke baad side par ghaseetne se paint
                        // achanak SHURU ho jata tha, or anchor wo
                        // purani (scroll ho chuki) position hoti thi
                        // — bilkul ghalat cells select ho jate thay.
                        mGestureScroll = true;
                        return false;
                    }
                    mDragging = true;
                    mDragPaint = true;
                    mDragAnchor = mDownPos;
                    mDragCurrent = mDownPos;
                    mDragBase = selectedPositions();
                    // Paint ka target: anchor cell ki TOGGLED halat
                    // (selected par shuru -> unselect paint; lock on
                    // ho to hamesha select — BulkGallerySelect)
                    mDragPaintState = BulkGallerySelect.paintTargetState(
                        mDragBase.contains(mDragAnchor), mLocked);
                    applyDrag();
                    return true;
                }
                int pos = mGrid.pointToPosition((int) e.getX(), (int) e.getY());
                if (pos >= 0 && pos != mDragCurrent) {
                    mDragCurrent = pos;
                    applyDrag();
                }
                // Kinare par ungli ho to grid khud scroll ho — lambi
                // list me bhi swipe-select rukta nahi
                int edge = BulkTheme.dp(this, 56);
                int step = BulkTheme.dp(this, 28);
                if (e.getY() < edge) mGrid.smoothScrollBy(-step, 0);
                else if (e.getY() > mGrid.getHeight() - edge) mGrid.smoothScrollBy(step, 0);
                return true;
            }
            if (action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL) {
                boolean wasDragging = mDragging;
                boolean previewShown = mHoldPreviewShown;
                boolean pendingRange = mHoldPendingRange
                    && action == MotionEvent.ACTION_UP;
                int anchor = mDragAnchor;
                resetDrag();
                mHoldPreviewShown = false;
                if (previewShown) return true;
                if (pendingRange && anchor >= 0) {
                    // Hold preview se pehle chhoda — purana
                    // long-press anchor-select barqarar.
                    mDragAnchor = anchor;
                    mDragCurrent = anchor;
                    mDragBase = selectedPositions();
                    mDragPaint = false;
                    applyDrag();
                    mDragAnchor = -1;
                    mDragCurrent = -1;
                    return true;
                }
                return wasDragging;
            }
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                // Dusri ungli chal rahe drag ko kharab na kare
                return mDragging;
            }
            return mDragging;
        });
        // v134: grid ek FrameLayout me — right edge par scroll
        // HANDLE (BulkScrollHandle): list ki fraction ke sath khud
        // uper/neeche chalti hai, ghaseetne par fast-scroll (scrub),
        // chevron tap par bilkul top/bottom. Handle sirf apni jagah
        // par touchable hai; grid ke taps/drag-select neeche bilkul
        // wese hi chalte hain. Gear popup ki "Scroll Button" setting
        // (Show/Hide) se band bhi ho sakti hai.
        FrameLayout gridWrap = new FrameLayout(this);
        gridWrap.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mGrid.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        gridWrap.addView(mGrid);
        mScrollHandle = BulkScrollHandle.forAbsList(this, gridWrap, mGrid);
        // Gallery mode bar grid ke upar floating — selection
        // ho tab hi dikhti hai (refreshGridState), warna GONE
        mSelectBar = buildSelectBar();
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 68));
        barLp.gravity = Gravity.BOTTOM;
        barLp.leftMargin = BulkTheme.dp(this, 14);
        barLp.rightMargin = BulkTheme.dp(this, 14);
        barLp.bottomMargin = BulkTheme.dp(this, 14);
        mSelectBar.setLayoutParams(barLp);
        mSelectBar.setVisibility(View.GONE);
        gridWrap.addView(mSelectBar);
        root.addView(gridWrap);

        setContentView(root);
        BulkFonts.apply(this);
        refreshGridState();
    }

    // ------------------------------------------------------------ v130 toolbar

    /**
     * HTML design ki toolbar EK block me: chips (count / Select
     * All / Lock / Clear / Sort / Grid) / Add row / hint bar.
     * v131-v161: chips do pakki-height rows (46/42dp) me thay.
     * v162: chips ab EK ChipFlowLayout (wrap) me hain — Roman
     * Urdu ke lambe labels ("Sab Select Karo", "Saaf Karo")
     * pehli row me fit nahi hote thay or Clear pill screen se
     * kat jati thi; ab jagah kam ho to chips agli line me aa
     * jate hain, har chip poori dikhti hai. Chips ke kaam
     * (listeners/fields) bilkul wahi purane hain.
     */
    private View buildToolbarBlock() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 6),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 6));

        ChipFlowLayout chips = new ChipFlowLayout(this);
        chips.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(chips);

        mSelectAllBtn = toolPillText(BulkStrings.t(this, BulkStrings.SELECT_ALL));
        mSelectAllBtn.setOnClickListener(v -> {
            // v132: LOCK on ho to Select All sirf ADD karta hai —
            // unselect ka wahid rasta Clear hai
            if (!mLocked && BulkGalleryState.isAllSelected(mSelectedIds.size(), mIds.size())) {
                mSelectedIds.clear();
            } else {
                mSelectedIds.addAll(mIds);
            }
            refreshGridState();
        });
        mSelectAllBtn.setLayoutParams(chipFlowLp());
        chips.addView(mSelectAllBtn);

        // v132 redesign: Lock + Clear bhi chips me hain (Add button
        // neeche Add row me gaya). LOCK: on ho to selection se kuch
        // hataya nahi ja sakta — tap, drag, Select All sab sirf ADD
        // karte hain. CLEAR: poori selection ek tap me khaali — lock
        // on ho tab bhi chalta hai, yehi unselect ka asal rasta hai.
        mLockPill = toolPill(R.drawable.ic_bulk_lock);
        mLockIcon = (ImageView) mLockPill.getChildAt(0);
        mLockLabel = (TextView) mLockPill.getChildAt(1);
        mLockPill.setOnClickListener(v -> {
            mLocked = !mLocked;
            refreshGridState();
        });
        mLockPill.setLayoutParams(chipFlowLp());
        chips.addView(mLockPill);

        LinearLayout clearPill = toolPill(R.drawable.ic_bulk_trash);
        TextView clearLabel = (TextView) clearPill.getChildAt(1);
        clearLabel.setText(BulkStrings.t(this, BulkStrings.CLEAR));
        clearPill.setOnClickListener(v -> {
            // Clear hamesha chalta hai — lock on ho tab bhi
            mSelectedIds.clear();
            refreshGridState();
        });
        clearPill.setLayoutParams(chipFlowLp());
        chips.addView(clearPill);

        // Gallery Mode icon-switch Clear ke baad — pehle yahan
        // Delete pill tha, Delete ab neeche bar me hai
        View galleryChip = galleryModeChip();
        galleryChip.setLayoutParams(chipFlowLp());
        chips.addView(galleryChip);

        LinearLayout sortPill = toolPill(R.drawable.ic_bulk_sort);
        mSortLabel = (TextView) sortPill.getChildAt(1);
        sortPill.setOnClickListener(v -> {
            mSortMode = BulkGalleryState.nextSort(mSortMode);
            saveSortPref();
            if (mSortMode == BulkGalleryState.SORT_NAME && mNames == null) {
                fetchNamesAsync(); // naam ate hi order khud taaza hoga
            }
            mIds = BulkGalleryState.orderIds(mLoadOrder, mSortMode, mNames);
            refreshGridState();
        });
        sortPill.setLayoutParams(chipFlowLp());
        chips.addView(sortPill);

        LinearLayout gridPill = toolPill(R.drawable.ic_bulk_grid);
        mGridLabel = (TextView) gridPill.getChildAt(1);
        gridPill.setOnClickListener(v -> {
            // v166: cycle wohi 2-6, lekin video grid ki apni
            // setting (factory 4x) image wali se alag rehti hai
            setCols(BulkGalleryState.nextColumns(cols()));
            saveGridPref();
            if (mGrid != null) mGrid.setNumColumns(cols());
            refreshGridState();
        });
        gridPill.setLayoutParams(chipFlowLp());
        chips.addView(gridPill);

        // Selected number neeche right — image aur video
        // dono grid me ek jaisa (gallery mode)
        mCountLabel = new TextView(this);
        mCountLabel.setTag("alignRight");
        mCountLabel.setTextColor(BulkTheme.accent(this));
        mCountLabel.setTextSize(14);
        mCountLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        mCountLabel.setPadding(0, BulkTheme.dp(this, 7), 0, BulkTheme.dp(this, 7));
        mCountLabel.setLayoutParams(chipFlowLp());
        chips.addView(mCountLabel);

        // Add row — pakki height 42dp (v132 redesign): full-width
        // Add (n) button (Sort/Grid row ke neeche, jahan pehle
        // Copy/Move pills thay). Dabane par persisted Add Mode
        // setting ke hisab se ya seedha preset mode (Auto) lagta
        // hai ya Copy/Move popup khulta hai (Manual).
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 42));
        arp.topMargin = BulkTheme.dp(this, 4);
        addRow.setLayoutParams(arp);

        mConfirmBtn = new TextView(this);
        mConfirmBtn.setTextColor(BulkTheme.onAccent(this));
        mConfirmBtn.setTextSize(13.5f);
        mConfirmBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        mConfirmBtn.setGravity(Gravity.CENTER);
        mConfirmBtn.setBackground(BulkTheme.primaryBg(this));
        mConfirmBtn.setClickable(true);
        mConfirmBtn.setOnClickListener(v -> onAddPressed());
        mConfirmBtn.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 42)));
        addRow.addView(mConfirmBtn);
        bar.addView(addRow);

        bar.addView(buildHintBar());
        return bar;
    }

    /** v162: flow chip ke LayoutParams — dayein/neeche 6dp ka faasla (agla chip / agli line). */
    private ViewGroup.MarginLayoutParams chipFlowLp() {
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = BulkTheme.dp(this, 6);
        lp.bottomMargin = BulkTheme.dp(this, 6);
        return lp;
    }

    /**
     * v162 (PURE): flow lines ki tadaad — widths = har chip ki
     * kul chaudi (margins samet), tartib wahi jo layout ki hai.
     * Ek chip line se lambi ho to wo apni line par akeli rehti
     * hai (pehli chip kabhi wrap nahi hoti).
     */
    static int chipFlowLineCount(int[] widths, int availableWidth) {
        if (widths == null || widths.length == 0) return 0;
        int lines = 1;
        int x = 0;
        for (int w : widths) {
            if (x > 0 && x + w > availableWidth) {
                lines++;
                x = 0;
            }
            x += w;
        }
        return lines;
    }

    /**
     * v162: saada flow (wrap) layout — chips ko bayein se
     * dayein rakhta hai; line bhar jaye to agli line. Har chip
     * apni asal wrap-content size par measure hoti hai or
     * MarginLayoutParams ke margins ka ehtiram hota hai.
     * Sirf toolbar chips ke liye hai — koi aur behavior nahi.
     */
    static class ChipFlowLayout extends ViewGroup {
        ChipFlowLayout(android.content.Context ctx) {
            super(ctx);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int avail = Math.max(0, MeasureSpec.getSize(widthSpec)
                - getPaddingLeft() - getPaddingRight());
            int x = 0;
            int lineH = 0;
            int totalH = getPaddingTop() + getPaddingBottom();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChildWithMargins(child, widthSpec, 0, heightSpec, 0);
                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                int cw = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int ch = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                // Selected count (alignRight) Sort/Grid wali
                // line par right; jagah na ho to agli line right
                if (x > 0 && x + cw > avail) {
                    totalH += lineH;
                    x = 0;
                    lineH = 0;
                }
                x += cw;
                lineH = Math.max(lineH, ch);
            }
            totalH += lineH;
            setMeasuredDimension(MeasureSpec.getSize(widthSpec),
                resolveSize(totalH, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int avail = Math.max(0, (r - l) - getPaddingLeft() - getPaddingRight());
            int x = getPaddingLeft();
            int y = getPaddingTop();
            int lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                int cw = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int ch = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                if (x > getPaddingLeft()
                        && x - getPaddingLeft() + cw > avail) {
                    y += lineH;
                    x = getPaddingLeft();
                    lineH = 0;
                }
                // Selected number line ke right kinare par
                if ("alignRight".equals(child.getTag())) {
                    int rightX = getPaddingLeft() + avail - cw;
                    if (rightX > x) x = rightX;
                }
                child.layout(x + lp.leftMargin, y + lp.topMargin,
                    x + lp.leftMargin + child.getMeasuredWidth(),
                    y + lp.topMargin + child.getMeasuredHeight());
                x += cw;
                lineH = Math.max(lineH, ch);
            }
        }

        @Override
        protected LayoutParams generateDefaultLayoutParams() {
            return new MarginLayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        }

        @Override
        public LayoutParams generateLayoutParams(android.util.AttributeSet attrs) {
            return new MarginLayoutParams(getContext(), attrs);
        }

        @Override
        protected LayoutParams generateLayoutParams(LayoutParams p) {
            return new MarginLayoutParams(p);
        }

        @Override
        protected boolean checkLayoutParams(LayoutParams p) {
            return p instanceof MarginLayoutParams;
        }
    }

    /**
     * Gallery mode ki neeche wali bar: Share / Copy / Move /
     * Delete / More — paanch barabar action, icon upar label
     * neeche, app theme ka modal rang + accent border, gol
     * konay. Faltu text nahi; Delete laal hai, baqi accent.
     * Image aur video grid dono me bilkul yehi bar hai.
     */
    private LinearLayout buildSelectBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(BulkTheme.roundedBg(this,
            BulkTheme.modalColor(this), 20, BulkTheme.accentBorder(this), 1));
        bar.setElevation(BulkTheme.dp(this, 6));
        bar.setPadding(BulkTheme.dp(this, 6), BulkTheme.dp(this, 4),
            BulkTheme.dp(this, 6), BulkTheme.dp(this, 4));
        mBarActionViews.clear();
        int[] icons = {R.drawable.ic_bulk_share, R.drawable.ic_bulk_copy,
            R.drawable.ic_bulk_move, R.drawable.ic_bulk_trash,
            R.drawable.ic_bulk_more};
        String[] labels = {BulkStrings.SHARE, BulkStrings.COPY_MODE,
            BulkStrings.MOVE_MODE, BulkStrings.DELETE, BulkStrings.MORE};
        for (int i = 0; i < BulkGalleryOps.BAR_ACTIONS.length; i++) {
            final String key = BulkGalleryOps.BAR_ACTIONS[i];
            boolean danger = "delete".equals(key);
            LinearLayout action = new LinearLayout(this);
            action.setOrientation(LinearLayout.VERTICAL);
            action.setGravity(Gravity.CENTER);
            action.setPadding(0, BulkTheme.dp(this, 5), 0, BulkTheme.dp(this, 4));
            action.setClickable(true);
            action.setContentDescription(BulkStrings.t(this, labels[i]));
            ImageView iv = BulkTheme.icon(this, icons[i],
                danger ? BulkTheme.danger(this) : BulkTheme.accent(this), 21);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                BulkTheme.dp(this, 21), BulkTheme.dp(this, 21)));
            action.addView(iv);
            TextView label = new TextView(this);
            label.setText(BulkStrings.t(this, labels[i]));
            label.setTextSize(11);
            label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            label.setTextColor(danger
                ? BulkTheme.danger(this) : BulkTheme.textMain(this));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = BulkTheme.dp(this, 3);
            label.setLayoutParams(llp);
            action.addView(label);
            action.setOnClickListener(v -> onBarAction(key));
            action.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            bar.addView(action);
            mBarActionViews.add(action);
        }
        return bar;
    }

    /** Bar ke paanch action — sab mojooda selection par, dono modes me. */
    private void onBarAction(String key) {
        if (!mGalleryMode
                || !BulkGalleryOps.actionEnabled(key, mSelectedIds.size(), mLocked)) {
            return;
        }
        switch (key) {
            case "share": shareSelected(); break;
            case "copy": showFolderPicker(false); break;
            case "move": showFolderPicker(true); break;
            // Delete wohi v180 wala Recycle Bin center-blur confirm
            case "delete": confirmDeleteSelected(); break;
            case "more": showMoreMenu(); break;
            default: break;
        }
    }

    /** Hint bar (HTML): swipe tip bayein, kul items dayein — accent-soft patti, pakki height 30dp. */
    private View buildHintBar() {
        LinearLayout hint = new LinearLayout(this);
        hint.setOrientation(LinearLayout.HORIZONTAL);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        hint.setBackgroundColor(BulkTheme.iconBoxColor(this));
        hint.setPadding(BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 10), 0);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 30));
        hp.topMargin = BulkTheme.dp(this, 6);
        hint.setLayoutParams(hp);
        TextView tip = new TextView(this);
        tip.setText(BulkStrings.t(this,
            mVideoMode ? BulkStrings.VIDEO_SWIPE_TIP : BulkStrings.SWIPE_TIP));
        tip.setTextColor(BulkTheme.accent(this));
        tip.setTextSize(11);
        hint.addView(tip, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mTotalLabel = new TextView(this);
        mTotalLabel.setTextColor(BulkTheme.accent(this));
        mTotalLabel.setTextSize(11);
        mTotalLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        hint.addView(mTotalLabel);
        return hint;
    }

    /** Chhota pill button sirf text ke sath (Select All jesa). */
    private TextView toolPillText(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(BulkTheme.textMain(this));
        b.setGravity(Gravity.CENTER);
        b.setBackground(toolPillBg(false));
        b.setPadding(BulkTheme.dp(this, 11), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 11), BulkTheme.dp(this, 7));
        b.setClickable(true);
        return b;
    }

    /** Chhota pill button icon + label ke sath (Sort / Grid / Copy / Move). Label = child 1. */
    private LinearLayout toolPill(int iconRes) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(toolPillBg(false));
        pill.setPadding(BulkTheme.dp(this, 11), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 11), BulkTheme.dp(this, 7));
        pill.setClickable(true);
        ImageView iv = BulkTheme.icon(this, iconRes, BulkTheme.textSub(this), 13);
        pill.addView(iv);
        TextView tv = new TextView(this);
        tv.setTextSize(12);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setTextColor(BulkTheme.textMain(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = BulkTheme.dp(this, 5);
        tv.setLayoutParams(lp);
        pill.addView(tv);
        return pill;
    }

    /** Tool pill ka background: aam = glass + halki border; active (mode) = accent-soft + accent border. */
    private android.graphics.drawable.Drawable toolPillBg(boolean active) {
        return active
            ? BulkTheme.roundedBg(this, BulkTheme.iconBoxColor(this), 20,
                BulkTheme.accent(this), 1)
            : BulkTheme.roundedBg(this, BulkTheme.glassBg(this), 20,
                BulkTheme.accentBorder(this), 1);
    }

    private void styleModePill(LinearLayout pill, ImageView icon, TextView label, boolean active) {
        if (pill == null) return;
        pill.setBackground(toolPillBg(active));
        int fg = active ? BulkTheme.accent(this) : BulkTheme.textMain(this);
        label.setTextColor(fg);
        icon.setColorFilter(active ? BulkTheme.accent(this) : BulkTheme.textSub(this),
            android.graphics.PorterDuff.Mode.SRC_IN);
    }

    // ------------------------------------------------------------ selection state

    /** Mojooda selection ki positions (display order par) — drag ke base ke liye. */
    private Set<Integer> selectedPositions() {
        Set<Integer> out = new HashSet<>();
        for (int i = 0; i < mIds.size(); i++) {
            if (mSelectedIds.contains(mIds.get(i))) out.add(i);
        }
        return out;
    }

    private void applyDrag() {
        // Paint (swipe) drag: anchor ki toggled halat poore swept
        // range par; long-press drag: purana union-select rawaiya.
        Set<Integer> pos = mDragPaint
            ? BulkGallerySelect.paintSelection(mDragBase, mDragAnchor, mDragCurrent,
                mDragPaintState)
            : BulkGallerySelect.dragSelection(mDragBase, mDragAnchor, mDragCurrent);
        Set<Long> next = new HashSet<>();
        for (int p : pos) {
            if (p >= 0 && p < mIds.size()) next.add(mIds.get(p));
        }
        // Koi tabdeeli nahi to grid dobara mat bandho — har MOVE par
        // full rebind drag ko bhari or jumpy banata tha
        if (next.equals(mSelectedIds)) return;
        mSelectedIds.clear();
        mSelectedIds.addAll(next);
        refreshGridState();
    }

    /**
     * v173 hold preview + v179 swipe/select: grid wali
     * tartib par swipe left/right agli-pichli (video andar
     * bhi), upar check se select/unselect. Preview khud
     * selection nahi badalta; Back par selection waisi hi.
     */
    private void showPreview(int position) {
        if (position < 0 || position >= mIds.size()) return;
        final java.util.List<Long> ids = new ArrayList<>(mIds);
        final boolean video = mVideoMode;
        BulkMediaPreview.showPager(this, new BulkMediaPreview.Pager() {
            @Override public int count() { return ids.size(); }
            @Override public Uri uri(int pos) {
                if (pos < 0 || pos >= ids.size()) return null;
                long mediaId = ids.get(pos);
                return video
                    ? ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId)
                    : uriFor(mediaId);
            }
            @Override public boolean video(int pos) { return video; }
            @Override public boolean selected(int pos) {
                return pos >= 0 && pos < ids.size()
                    && mSelectedIds.contains(ids.get(pos));
            }
            @Override public void toggle(int pos) {
                if (pos >= 0 && pos < ids.size()) toggleId(ids.get(pos));
            }
        }, position);
    }

    private void toggle(int position) {
        if (position < 0 || position >= mIds.size()) return;
        toggleId(mIds.get(position));
    }

    private void toggleId(long id) {
        // v132: LOCK on ho to selected cell tap se unselect nahi hota
        boolean now = BulkGallerySelect.toggledState(mSelectedIds.contains(id), mLocked);
        if (now) mSelectedIds.add(id);
        else mSelectedIds.remove(id);
        refreshGridState();
    }

    private void refreshGridState() {
        int n = mSelectedIds.size();
        if (mCountLabel != null) {
            mCountLabel.setText(BulkStrings.format(this, BulkStrings.SELECTED_COUNT, n));
        }
        if (mSelectAllBtn != null) {
            // v132: lock on ho to button hamesha "Select All" hi
            // kehlata hai (uska click bhi sirf add karta hai)
            mSelectAllBtn.setText(BulkStrings.t(this,
                !mLocked && BulkGalleryState.isAllSelected(n, mIds.size())
                    ? BulkStrings.UNSELECT_ALL : BulkStrings.SELECT_ALL));
        }
        if (mConfirmBtn != null) {
            // v132 redesign: Add button hamesha "Add (n)" — Copy/Move
            // ka faisla Add dabane par hota hai (popup ya Auto preset)
            if (mVideoMode) {
                // v166 preview: hara button hamesha "Add Videos"
                mConfirmBtn.setText(BulkStrings.t(this, BulkStrings.ADD_VIDEOS));
            } else if (n > 0) {
                mConfirmBtn.setText(BulkStrings.format(this, BulkStrings.ADD_COUNT, n));
            } else {
                mConfirmBtn.setText(BulkStrings.t(this, BulkStrings.ADD));
            }
            mConfirmBtn.setEnabled(n > 0);
            mConfirmBtn.setAlpha(n > 0 ? 1f : 0.45f);
        }
        if (mSortLabel != null) {
            mSortLabel.setText(BulkStrings.t(this,
                mSortMode == BulkGalleryState.SORT_OLDEST ? BulkStrings.SORT_OLDEST
                    : mSortMode == BulkGalleryState.SORT_NAME ? BulkStrings.SORT_BY_NAME
                    : BulkStrings.SORT_NEWEST));
        }
        if (mGridLabel != null) {
            mGridLabel.setText(cols() + "x");
        }
        // Gallery mode bar: selection ho to neeche dikhe,
        // warna gayab. LOCK on ho to Move/Delete band
        // (BulkGalleryOps.actionEnabled), Share/Copy/More on.
        if (mSelectBar != null) {
            boolean show = mGalleryMode && BulkGalleryOps.barVisible(n);
            boolean wasGone = mSelectBar.getVisibility() != View.VISIBLE;
            mSelectBar.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show && wasGone) {
                mSelectBar.setAlpha(0f);
                mSelectBar.setTranslationY(BulkTheme.dp(this, 12));
                mSelectBar.animate().alpha(1f).translationY(0f)
                    .setDuration(160).start();
            }
            for (int i = 0; i < mBarActionViews.size(); i++) {
                String key = BulkGalleryOps.BAR_ACTIONS[i];
                boolean on = BulkGalleryOps.actionEnabled(key, n, mLocked);
                View action = mBarActionViews.get(i);
                action.setEnabled(on);
                action.setAlpha(on ? 1f : 0.35f);
            }
            if (mGrid != null) {
                // Bar grid ki aakhri row na chhupaye
                mGrid.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 4),
                    BulkTheme.dp(this, 8),
                    BulkTheme.dp(this, show ? 96 : 8));
            }
        }
        // v132: Lock pill — on ho to accent style + "Locked" label
        if (mLockPill != null && mLockLabel != null) {
            mLockLabel.setText(BulkStrings.t(this,
                mLocked ? BulkStrings.LOCKED : BulkStrings.LOCK));
            styleModePill(mLockPill, mLockIcon, mLockLabel, mLocked);
        }
        if (mTotalLabel != null) {
            mTotalLabel.setText(BulkStrings.format(this, BulkStrings.ITEMS_COUNT, mIds.size()));
        }
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
        BulkFonts.applyToTree(this, mGrid);
    }

    private static final int REQ_TRASH = 48;
    private static final int REQ_WRITE = 49;

    /**
     * v180: selected images/videos yahin se gallery Recycle
     * Bin me — pehle app confirm, phir system ka trash
     * confirm. Hamesha wala delete kabhi nahi: Android 11 se
     * purana ho to kuch delete hi nahi hota.
     */
    private void confirmDeleteSelected() {
        if (mLocked || mSelectedIds.isEmpty()) return;
        final Set<Long> ids = new HashSet<>(mSelectedIds);
        final boolean video = mVideoMode;
        BulkTheme.showConfirmCenterBlur(this,
            BulkStrings.t(this, BulkStrings.DELETE_RECYCLE_TITLE),
            BulkStrings.format(this,
                BulkStrings.DELETE_RECYCLE_MSG_FMT, ids.size()),
            BulkStrings.t(this, BulkStrings.DELETE),
            () -> startTrashRequest(ids, video));
    }

    /**
     * v182: live photo dono taraf show hoti hai (image side
     * bhi, video side bhi — Adnan ko dono me chahiye), lekin
     * delete kisi bhi side se ho to dono taraf saaf ho.
     * Selected file ke path par dusri collection me jo entry
     * hai wo bhi wohi trash request me jati hai.
     */
    private Set<Long> counterpartIds(Set<Long> ids, boolean video) {
        Set<Long> out = new HashSet<>();
        try {
            java.util.List<String> paths = new ArrayList<>();
            StringBuilder in = new StringBuilder();
            java.util.List<String> args = new ArrayList<>();
            for (Long id : ids) {
                if (id == null) continue;
                if (in.length() > 0) in.append(',');
                in.append('?');
                args.add(String.valueOf(id));
            }
            if (args.isEmpty()) return out;
            Cursor c = getContentResolver().query(
                video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DATA},
                MediaStore.MediaColumns._ID + " IN (" + in + ")",
                args.toArray(new String[0]), null);
            if (c != null) {
                while (c.moveToNext()) {
                    if (ids.contains(c.getLong(0))
                            && !c.isNull(1) && !c.getString(1).isEmpty()) {
                        paths.add(c.getString(1));
                    }
                }
                c.close();
            }
            if (paths.isEmpty()) return out;
            StringBuilder pin = new StringBuilder();
            for (int i = 0; i < paths.size(); i++) {
                if (i > 0) pin.append(',');
                pin.append('?');
            }
            Cursor o = getContentResolver().query(
                video ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DATA},
                MediaStore.MediaColumns.DATA + " IN (" + pin + ")",
                paths.toArray(new String[0]), null);
            if (o != null) {
                java.util.Set<String> wanted = new HashSet<>(paths);
                while (o.moveToNext()) {
                    if (!o.isNull(1) && wanted.contains(o.getString(1))) {
                        out.add(o.getLong(0));
                    }
                }
                o.close();
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void startTrashRequest(Set<Long> ids, boolean video) {
        if (ids == null || ids.isEmpty()) return;
        if (Build.VERSION.SDK_INT < 30) {
            BulkTheme.showToast(this, BulkStrings.t(this,
                BulkStrings.DELETE_RECYCLE_UNSUPPORTED));
            return;
        }
        // Delete tap ke foran baad loading — counterpart
        // query + system dialog ane tak screen atki/blank
        // na lage. System dialog khulte hi overlay hat jata hai.
        showLoadingOverlay();
        new Thread(() -> {
            Set<Long> counterpart = counterpartIds(ids, video);
            runOnUiThread(() -> {
                hideLoadingOverlay();
                if (isFinishing() || isDestroyed()) return;
                try {
                    List<Uri> uris = new ArrayList<>();
                    for (Long id : ids) {
                        if (id != null) uris.add(uriForVideoFlag(id, video));
                    }
                    for (Long id : counterpart) {
                        if (id != null) {
                            uris.add(uriForVideoFlag(id, !video));
                        }
                    }
                    if (uris.isEmpty()) return;
                    PendingIntent pi = MediaStore.createTrashRequest(
                        getContentResolver(), uris, true);
                    mTrashPendingIds = new HashSet<>(ids);
                    mTrashCounterpartIds = counterpart;
                    mTrashPendingVideo = video;
                    startIntentSenderForResult(pi.getIntentSender(),
                        REQ_TRASH, null, 0, 0, 0);
                } catch (Throwable e) {
                    mTrashPendingIds = null;
                    mTrashCounterpartIds = null;
                    Logger.logError(LOG_TAG, "Trash request nahi bana: " + e);
                    BulkTheme.showToast(this, BulkStrings.t(this,
                        BulkStrings.DELETE_RECYCLE_FAILED));
                }
            });
        }).start();
    }

    /** Trash kamyab ho to wohi ids grid/selection/count se bahar. */
    private void applyTrashedIds(Set<Long> ids, boolean video,
            Set<Long> counterpartIds) {
        if (ids == null || ids.isEmpty()) return;
        mLoadOrder.removeAll(ids);
        mIds.removeAll(ids);
        mSelectedIds.removeAll(ids);
        if (mNames != null) {
            for (Long id : ids) mNames.remove(id);
        }
        for (Long id : ids) {
            if (video) mVideoThumbCache.remove(id);
            else mThumbCache.remove(id);
            mVideoDurations.remove(id);
        }
        if (video) {
            mVideoTotalCount = Math.max(0, mVideoTotalCount - ids.size());
        } else {
            mTotalCount = Math.max(0, mTotalCount - ids.size());
        }
        // v182: dusri taraf ki entry bhi saaf — us ka cache
        // bhi bahar, dono taraf count/cover taaza
        if (counterpartIds != null) {
            for (Long id : counterpartIds) {
                if (video) mThumbCache.remove(id);
                else mVideoThumbCache.remove(id);
                mVideoDurations.remove(id);
            }
        }
        refreshGridState();
        refreshBucketsAfterTrash(video);
        if (counterpartIds != null && !counterpartIds.isEmpty()) {
            refreshBucketsAfterTrash(!video);
        }
        BulkTheme.showToast(this, BulkStrings.format(this,
            BulkStrings.DELETE_RECYCLE_DONE_FMT, ids.size()));
    }

    /** Trash ke baad buckets dobara load; folder list par hon to wahi taaza. */
    private void refreshBucketsAfterTrash(final boolean video) {
        // Delete ke baad refresh khatam honay tak loading
        // screen par rahe — purana count/blank atka na lage.
        showLoadingOverlay();
        new Thread(() -> {
            try {
                if (video) loadVideoBuckets();
                else loadBuckets();
            } catch (Throwable ignored) {}
            runOnUiThread(() -> {
                hideLoadingOverlay();
                if (isFinishing() || isDestroyed()) return;
                if (!mInGrid) showFolders();
            });
        }).start();
    }

    // ------------------------------------------------------------ gallery mode bar kaam

    /** Selection grid wali tartib me (Share/Copy/Move sab isi tartib se). */
    private List<Long> selectedIdsInOrder() {
        List<Long> out = new ArrayList<>();
        for (Long id : mIds) {
            if (mSelectedIds.contains(id)) out.add(id);
        }
        return out;
    }

    private static Uri uriForVideoFlag(long id, boolean video) {
        return video
            ? ContentUris.withAppendedId(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            : uriFor(id);
    }

    /** Share: selected images/videos system share sheet se. */
    private void shareSelected() {
        ArrayList<Uri> uris = new ArrayList<>();
        for (Long id : selectedIdsInOrder()) uris.add(uriForMode(id));
        if (uris.isEmpty()) return;
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType(BulkGalleryOps.shareMime(mVideoMode));
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            android.content.ClipData clip = android.content.ClipData.newUri(
                getContentResolver(), "media", uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new android.content.ClipData.Item(uris.get(i)));
            }
            intent.setClipData(clip);
        } catch (Throwable ignored) {}
        try {
            startActivity(Intent.createChooser(intent,
                BulkStrings.t(this, BulkStrings.SHARE)));
        } catch (Throwable e) {
            Logger.logError(LOG_TAG, "Share nahi khula: " + e);
        }
    }

    /** More: Select All / Clear / Details — chhoti saaf rows. */
    private void showMoreMenu() {
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.MORE), dialog);
        boolean all = !mLocked && BulkGalleryState.isAllSelected(
            mSelectedIds.size(), mIds.size());
        panel.addView(moreRow(R.drawable.ic_bulk_select,
            BulkStrings.t(this, all
                ? BulkStrings.UNSELECT_ALL : BulkStrings.SELECT_ALL), () -> {
                dialog.dismiss();
                if (all) mSelectedIds.clear();
                else mSelectedIds.addAll(mIds);
                refreshGridState();
            }));
        panel.addView(moreRow(R.drawable.ic_bulk_close,
            BulkStrings.t(this, BulkStrings.CLEAR), () -> {
                dialog.dismiss();
                mSelectedIds.clear();
                refreshGridState();
            }));
        panel.addView(moreRow(R.drawable.ic_bulk_eye,
            BulkStrings.t(this, BulkStrings.DETAILS), () -> {
                dialog.dismiss();
                showDetails();
            }));
        BulkTheme.showPanelDialog(this, panel, true);
        BulkFonts.applyToTree(this, panel);
    }

    private View moreRow(int iconRes, String label, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.glassPanel(this));
        row.setPadding(BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 12), 0);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 50));
        rp.topMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(rp);
        ImageView iv = BulkTheme.icon(this, iconRes, BulkTheme.accent(this), 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        row.addView(iv);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13.5f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setTextColor(BulkTheme.textMain(this));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = BulkTheme.dp(this, 10);
        tv.setLayoutParams(tp);
        row.addView(tv);
        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    /** Details: kitne selected, kul size, kaunsa folder — bas. */
    private void showDetails() {
        final List<Long> ids = selectedIdsInOrder();
        final boolean video = mVideoMode;
        final String folder = mGridTitle;
        new Thread(() -> {
            long total = 0;
            for (Long id : ids) {
                Cursor c = null;
                try {
                    c = getContentResolver().query(uriForVideoFlag(id, video),
                        new String[]{MediaStore.MediaColumns.SIZE},
                        null, null, null);
                    if (c != null && c.moveToFirst() && !c.isNull(0)) {
                        total += Math.max(0L, c.getLong(0));
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (c != null) c.close();
                }
            }
            final long size = total;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                android.app.Dialog dialog = new android.app.Dialog(this);
                LinearLayout panel = BulkTheme.modalPanel(this,
                    BulkStrings.t(this, BulkStrings.DETAILS), dialog);
                panel.addView(moreRow(R.drawable.ic_bulk_check,
                    BulkStrings.format(this, BulkStrings.SELECTED_COUNT,
                        ids.size()), dialog::dismiss));
                panel.addView(moreRow(R.drawable.ic_bulk_file,
                    BulkGalleryOps.formatSize(size), dialog::dismiss));
                panel.addView(moreRow(R.drawable.ic_bulk_folder,
                    folder, dialog::dismiss));
                BulkTheme.showPanelDialog(this, panel, true);
                BulkFonts.applyToTree(this, panel);
            });
        }).start();
    }

    /**
     * Copy/Move ka folder chunna: sab se upar New Folder, neeche
     * mojooda folders (naam + kitni files). Center popup, peeche
     * blur — Delete confirm jaisa hi.
     */
    private void showFolderPicker(final boolean move) {
        final Set<Long> ids = new HashSet<>(selectedIdsInOrder());
        final boolean video = mVideoMode;
        if (ids.isEmpty()) return;
        new Thread(() -> {
            final List<BulkGalleryOps.FolderDest> dests = loadFolderDests(video);
            // Folder list jaisi tartib: favorite pehle, baqi naam A-Z
            dests.sort((a, b) -> Boolean.compare(
                BulkFolderOrder.isFavorite(this, video, b.name),
                BulkFolderOrder.isFavorite(this, video, a.name)));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                android.app.Dialog dialog = new android.app.Dialog(this);
                LinearLayout panel = BulkTheme.modalPanel(this,
                    BulkStrings.t(this, move
                        ? BulkStrings.MOVE_TO : BulkStrings.COPY_TO), dialog);
                // New Folder — sab se upar, accent wali row
                LinearLayout newRow = new LinearLayout(this);
                newRow.setOrientation(LinearLayout.HORIZONTAL);
                newRow.setGravity(Gravity.CENTER_VERTICAL);
                newRow.setBackground(BulkTheme.roundedBg(this,
                    BulkTheme.iconBoxColor(this), 14,
                    BulkTheme.accentStrong(this), 1));
                newRow.setPadding(BulkTheme.dp(this, 12), 0,
                    BulkTheme.dp(this, 12), 0);
                newRow.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 54)));
                LinearLayout plusBox = new LinearLayout(this);
                plusBox.setGravity(Gravity.CENTER);
                plusBox.setBackground(BulkTheme.accentCircleBg(this));
                plusBox.setLayoutParams(new LinearLayout.LayoutParams(
                    BulkTheme.dp(this, 34), BulkTheme.dp(this, 34)));
                ImageView plus = BulkTheme.icon(this, R.drawable.ic_bulk_plus,
                    BulkTheme.onAccent(this), 17);
                plus.setLayoutParams(new LinearLayout.LayoutParams(
                    BulkTheme.dp(this, 17), BulkTheme.dp(this, 17)));
                plusBox.addView(plus);
                newRow.addView(plusBox);
                TextView newLabel = new TextView(this);
                newLabel.setText(BulkStrings.t(this, BulkStrings.NEW_FOLDER));
                newLabel.setTextSize(14);
                newLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                newLabel.setTextColor(BulkTheme.accent(this));
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                nlp.leftMargin = BulkTheme.dp(this, 11);
                newLabel.setLayoutParams(nlp);
                newRow.addView(newLabel);
                panel.addView(newRow);
                // New Folder tap = naam wala hissa usi sheet me
                // khulta hai (alag popup nahi)
                LinearLayout newBox = new LinearLayout(this);
                newBox.setOrientation(LinearLayout.VERTICAL);
                newBox.setVisibility(View.GONE);
                EditText input = new EditText(this);
                input.setHint(BulkStrings.t(this, BulkStrings.FOLDER_NAME));
                input.setSingleLine(true);
                input.setTextSize(14);
                input.setTextColor(BulkTheme.textMain(this));
                input.setHintTextColor(BulkTheme.textMuted(this));
                input.setBackground(BulkTheme.roundedBg(this,
                    BulkTheme.glassBg(this), 13,
                    BulkTheme.accentBorder(this), 1));
                input.setPadding(BulkTheme.dp(this, 14),
                    BulkTheme.dp(this, 12), BulkTheme.dp(this, 14),
                    BulkTheme.dp(this, 12));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = BulkTheme.dp(this, 10);
                input.setLayoutParams(ilp);
                newBox.addView(input);
                LinearLayout btnRow = new LinearLayout(this);
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                brp.topMargin = BulkTheme.dp(this, 10);
                btnRow.setLayoutParams(brp);
                TextView cancel = BulkTheme.secondaryButton(this,
                    BulkStrings.t(this, BulkStrings.CANCEL),
                    v -> newBox.setVisibility(View.GONE));
                cancel.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                btnRow.addView(cancel);
                TextView create = BulkTheme.primaryButton(this,
                    BulkStrings.t(this, BulkStrings.CREATE), v -> {
                        String name = BulkGalleryOps.sanitizeFolderName(
                            input.getText() == null ? ""
                                : input.getText().toString());
                        if (name.isEmpty()) return;
                        dialog.dismiss();
                        // Usi naam ka folder pehle se ho to wahin
                        // jaye, doosra khaali folder nahi banta
                        String path = BulkGalleryOps
                            .relativePathFor(video, name);
                        for (BulkGalleryOps.FolderDest d : dests) {
                            if (d.name.equalsIgnoreCase(name)) {
                                path = d.relativePath;
                                name = d.name;
                                break;
                            }
                        }
                        performCopyMove(move, ids, video, path, name, false);
                    });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.leftMargin = BulkTheme.dp(this, 10);
                create.setLayoutParams(clp);
                btnRow.addView(create);
                newBox.addView(btnRow);
                panel.addView(newBox);
                newRow.setClickable(true);
                newRow.setOnClickListener(v -> {
                    boolean open = newBox.getVisibility() != View.VISIBLE;
                    newBox.setVisibility(open ? View.VISIBLE : View.GONE);
                    if (open) input.requestFocus();
                });

                android.widget.ScrollView scroll =
                    new android.widget.ScrollView(this);
                LinearLayout rows = new LinearLayout(this);
                rows.setOrientation(LinearLayout.VERTICAL);
                scroll.addView(rows);
                int maxH = (int) (getResources().getDisplayMetrics()
                    .heightPixels * 0.52f);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = BulkTheme.dp(this, 4);
                scroll.setLayoutParams(slp);
                // Ek hi naam ke do folder hon to path bhi dikhe,
                // warna sirf naam + count (faltu text nahi)
                Set<String> seenNames = new HashSet<>();
                Set<String> dupNames = new HashSet<>();
                for (BulkGalleryOps.FolderDest d : dests) {
                    if (!seenNames.add(d.name)) dupNames.add(d.name);
                }
                for (BulkGalleryOps.FolderDest d : dests) {
                    rows.addView(folderDestRow(d, dupNames.contains(d.name),
                        video,
                        () -> {
                            dialog.dismiss();
                            performCopyMove(move, ids, video,
                                d.relativePath, d.name, false);
                        }));
                }
                if (rows.getChildCount() > 0) {
                    int rowsH = Math.min(maxH,
                        BulkTheme.dp(this, 76) * dests.size());
                    scroll.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, rowsH));
                    panel.addView(scroll);
                }
                BulkTheme.showPanelDialog(this, panel, true);
                BulkFonts.applyToTree(this, panel);
            });
        }).start();
    }

    /**
     * Copy/Move folder row — folder list wali asal row jaisi:
     * cover tasveer (gol konay, video par play nishan), naam,
     * neeche count, right medium heart. Heart tap sirf favorite
     * on/off karta hai, folder choose nahi hota; baqi row tap
     * par wohi folder destination hai.
     */
    private View folderDestRow(BulkGalleryOps.FolderDest dest, boolean showPath,
                               final boolean video, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(rp);

        final ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(BulkTheme.iconBoxBg(this));
        cover.setClipToOutline(true);
        cover.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    BulkTheme.dp(BulkGalleryActivity.this, 10));
            }
        });
        cover.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout coverWrap = new FrameLayout(this);
        coverWrap.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 48), BulkTheme.dp(this, 48)));
        coverWrap.addView(cover);
        if (video) {
            ImageView play = BulkTheme.icon(this, R.drawable.ic_bulk_play,
                0xFFFFFFFF, 16);
            FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));
            pp.gravity = Gravity.CENTER;
            play.setLayoutParams(pp);
            coverWrap.addView(play);
        }
        row.addView(coverWrap);
        if (dest.coverId >= 0) loadThumb(dest.coverId, cover);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = BulkTheme.dp(this, 11);
        texts.setLayoutParams(tp);
        TextView name = new TextView(this);
        name.setText(dest.name);
        name.setTextSize(14);
        name.setTextColor(BulkTheme.textMain(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView count = new TextView(this);
        count.setText(BulkStrings.format(this,
            video ? BulkStrings.VIDEOS_COUNT
                : BulkStrings.WALLPAPERS_COUNT, dest.count));
        count.setTextSize(11);
        count.setTextColor(BulkTheme.textMuted(this));
        texts.addView(count);
        if (showPath) {
            // Ek hi naam ke do folder: path bhi, warna ghalat
            // folder chunne ka khatra hai
            TextView path = new TextView(this);
            path.setText(dest.relativePath);
            path.setTextSize(10.5f);
            path.setTextColor(BulkTheme.textMuted(this));
            path.setSingleLine(true);
            path.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(path);
        }
        row.addView(texts);

        final TextView heart = new TextView(this);
        heart.setTextSize(18);
        heart.setGravity(Gravity.CENTER);
        heart.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 38), BulkTheme.dp(this, 44)));
        final Runnable paintHeart = () -> {
            boolean fav = BulkFolderOrder.isFavorite(this, video, dest.name);
            heart.setText(fav ? "\u2665" : "\u2661");
            heart.setTextColor(fav ? 0xFFE0245E
                : BulkTheme.textMuted(this));
            heart.setContentDescription(
                fav ? "Favorite hatayo" : "Favorite karo");
        };
        paintHeart.run();
        heart.setClickable(true);
        heart.setOnClickListener(v -> {
            BulkFolderOrder.toggleFavorite(this, video, dest.name);
            paintHeart.run();
        });
        row.addView(heart);

        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        return row;
    }

    /** Mojooda folders (naam + path + count) — MediaStore se, peeche. */
    private List<BulkGalleryOps.FolderDest> loadFolderDests(boolean video) {
        List<String[]> pairs = new ArrayList<>();
        Cursor c = null;
        try {
            Uri collection = video
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            if (Build.VERSION.SDK_INT >= 29) {
                // Cover = folder ki sab se nayi file, is liye
                // nayi-pehle tartib + _ID usi ek query me
                c = getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        MediaStore.MediaColumns._ID},
                    null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c != null) {
                    while (c.moveToNext()) {
                        pairs.add(new String[]{c.getString(0), c.getString(1),
                            String.valueOf(c.getLong(2))});
                    }
                }
            } else {
                String root = android.os.Environment
                    .getExternalStorageDirectory().getAbsolutePath();
                c = getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                        MediaStore.MediaColumns.DATA,
                        MediaStore.MediaColumns._ID},
                    null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c != null) {
                    while (c.moveToNext()) {
                        String data = c.getString(1);
                        String rel = "";
                        if (data != null) {
                            File parent = new File(data).getParentFile();
                            if (parent != null) {
                                String p = parent.getAbsolutePath();
                                rel = p.startsWith(root)
                                    ? p.substring(root.length()) : parent.getName();
                            }
                        }
                        pairs.add(new String[]{c.getString(0), rel,
                            String.valueOf(c.getLong(2))});
                    }
                }
            }
        } catch (Throwable e) {
            Logger.logError(LOG_TAG, "Folder list nahi mili: " + e);
        } finally {
            if (c != null) c.close();
        }
        return BulkGalleryOps.folderDests(pairs);
    }

    /**
     * Copy/Move asal kaam (peeche thread par). Move par kuch
     * files ke liye system ijazat chahiye ho to createWriteRequest
     * khulta hai; ijazat mile to wohi move dobara, cancel par
     * selection waisi hi. Kuch ghayab nahi hota: fail gina jata hai.
     */
    private void performCopyMove(final boolean move, final Set<Long> ids,
            final boolean video, final String relativePath,
            final String folderName, final boolean retried) {
        if (ids == null || ids.isEmpty() || relativePath == null
                || relativePath.isEmpty()) return;
        final List<Long> ordered = new ArrayList<>();
        for (Long id : mIds) if (ids.contains(id)) ordered.add(id);
        for (Long id : ids) if (!ordered.contains(id)) ordered.add(id);
        new Thread(() -> {
            List<Long> done = new ArrayList<>();
            List<Long> needWrite = new ArrayList<>();
            int failed = 0;
            for (Long id : ordered) {
                try {
                    if (move) {
                        int r = moveOne(id, video, relativePath);
                        if (r == 1) done.add(id);
                        else if (r == 2) needWrite.add(id);
                        else failed++;
                    } else if (copyOne(id, video, relativePath)) {
                        done.add(id);
                    } else {
                        failed++;
                    }
                } catch (Throwable e) {
                    failed++;
                }
            }
            final int failedFinal = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!done.isEmpty()) {
                    applyCopyMoveDone(move, done, video, folderName);
                }
                if (move && !needWrite.isEmpty() && !retried
                        && Build.VERSION.SDK_INT >= 30) {
                    try {
                        List<Uri> uris = new ArrayList<>();
                        for (Long id : needWrite) {
                            uris.add(uriForVideoFlag(id, video));
                        }
                        PendingIntent pi = MediaStore.createWriteRequest(
                            getContentResolver(), uris);
                        mWritePendingIds = new HashSet<>(needWrite);
                        mWritePendingVideo = video;
                        mWritePendingPath = relativePath;
                        mWritePendingFolder = folderName;
                        startIntentSenderForResult(pi.getIntentSender(),
                            REQ_WRITE, null, 0, 0, 0);
                        return;
                    } catch (Throwable e) {
                        Logger.logError(LOG_TAG, "Write ijazat nahi khuli: " + e);
                    }
                }
                int failTotal = failedFinal + (retried || !move
                    ? needWrite.size() : 0);
                if (!done.isEmpty()) {
                    String msg = BulkStrings.format(this, move
                        ? BulkStrings.MOVED_TO_FMT : BulkStrings.COPIED_TO_FMT,
                        done.size(), folderName);
                    if (failTotal > 0) {
                        msg += " · " + BulkStrings.format(this,
                            BulkStrings.COPY_MOVE_FAILED_FMT, failTotal);
                    }
                    BulkTheme.showToast(this, msg);
                } else if (failTotal > 0) {
                    BulkTheme.showToast(this, BulkStrings.format(this,
                        BulkStrings.COPY_MOVE_FAILED_FMT, failTotal));
                }
                refreshGridState();
            });
        }).start();
    }

    /** Ho gaya: selection saaf (lock copy par nahi), move par purana folder saaf. */
    private void applyCopyMoveDone(boolean move, List<Long> done,
                                   boolean video, String folderName) {
        if (move && mBucketIds != null && !folderName.equals(mGridTitle)) {
            mLoadOrder.removeAll(done);
            mIds.removeAll(done);
            if (mNames != null) for (Long id : done) mNames.remove(id);
            for (Long id : done) {
                if (video) mVideoThumbCache.remove(id);
                else mThumbCache.remove(id);
                mVideoDurations.remove(id);
            }
        }
        if (move || !mLocked) mSelectedIds.removeAll(done);
        refreshGridState();
        refreshBucketsAfterTrash(video);
    }

    private String[] queryNameMime(long id, boolean video) {
        String name = null;
        String mime = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(uriForVideoFlag(id, video),
                new String[]{MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE},
                null, null, null);
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
                mime = c.getString(1);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (name == null || name.trim().isEmpty()) {
            name = (video ? "video" : "image") + "_" + id
                + (video ? ".mp4" : ".jpg");
        }
        if (mime == null || mime.trim().isEmpty()) {
            mime = video ? "video/mp4" : "image/jpeg";
        }
        return new String[]{name, mime};
    }

    /** Ek file ki copy naye folder me; naam takraye to (1), (2)… */
    private boolean copyOne(long id, boolean video, String relativePath) {
        String[] nm = queryNameMime(id, video);
        Uri collection = video
            ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        for (int attempt = 0; attempt < 20; attempt++) {
            String display = BulkGalleryOps.copyDisplayName(nm[0], attempt);
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, display);
            values.put(MediaStore.MediaColumns.MIME_TYPE, nm[1]);
            File destFile = null;
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            } else {
                File dir = new File(android.os.Environment
                    .getExternalStorageDirectory(), relativePath);
                if (!dir.exists() && !dir.mkdirs()) return false;
                destFile = new File(dir, display);
                if (destFile.exists()) continue;
                values.put(MediaStore.MediaColumns.DATA,
                    destFile.getAbsolutePath());
            }
            Uri out = null;
            try {
                out = getContentResolver().insert(collection, values);
                if (out == null) continue;
                try (InputStream in = getContentResolver()
                        .openInputStream(uriForVideoFlag(id, video));
                     OutputStream os = destFile != null
                        ? new FileOutputStream(destFile)
                        : getContentResolver().openOutputStream(out)) {
                    if (in == null || os == null) throw new java.io.IOException();
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(out, done, null, null);
                } else {
                    android.media.MediaScannerConnection.scanFile(this,
                        new String[]{destFile.getAbsolutePath()},
                        new String[]{nm[1]}, null);
                }
                return true;
            } catch (Throwable e) {
                // Aadhi copy gallery me na rahe
                if (out != null) {
                    try { getContentResolver().delete(out, null, null); }
                    catch (Throwable ignored) {}
                }
                if (destFile != null && destFile.exists()) destFile.delete();
                return false;
            }
        }
        return false;
    }

    /** Ek file move: 1 = ho gaya, 2 = system ijazat chahiye, 0 = fail. */
    private int moveOne(long id, boolean video, String relativePath) {
        Uri uri = uriForVideoFlag(id, video);
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
                return getContentResolver().update(uri, values, null, null) > 0
                    ? 1 : 0;
            } catch (android.app.RecoverableSecurityException e) {
                return 2;
            } catch (SecurityException e) {
                return 2;
            }
        }
        // Purana Android: file khud naye folder me, phir DATA update
        String data = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
            if (c != null && c.moveToFirst()) data = c.getString(0);
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (data == null) return 0;
        File src = new File(data);
        if (!src.exists()) return 0;
        File dir = new File(android.os.Environment
            .getExternalStorageDirectory(), relativePath);
        if (!dir.exists() && !dir.mkdirs()) return 0;
        File dest = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            dest = new File(dir,
                BulkGalleryOps.copyDisplayName(src.getName(), attempt));
            if (!dest.exists()) break;
            dest = null;
        }
        if (dest == null) return 0;
        boolean moved = src.renameTo(dest);
        if (!moved) {
            try (InputStream in = new java.io.FileInputStream(src);
                 OutputStream os = new FileOutputStream(dest)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                moved = src.delete();
            } catch (Throwable e) {
                if (dest.exists()) dest.delete();
                return 0;
            }
        }
        if (!moved) return 0;
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DATA, dest.getAbsolutePath());
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, dest.getName());
        try { getContentResolver().update(uri, values, null, null); }
        catch (Throwable ignored) {}
        android.media.MediaScannerConnection.scanFile(this,
            new String[]{dest.getAbsolutePath()}, null, null);
        return 1;
    }

    /**
     * Add dabane par (v132 redesign): persisted Add Mode setting —
     * Auto (Copy/Move) ho to seedha usi mode se confirm; Manual ho
     * to Copy/Move popup. Factory default Auto–Move hai.
     */
    private void onAddPressed() {
        if (mSelectedIds.isEmpty()) return;
        // v169: Add Mode video par bhi image jaisa hi lagta hai
        // (Manual = Copy/Move popup, Auto-Copy/Auto-Move preset).
        // Move ho to Stage ka wohi move-intent rasta original
        // copy-verify ke baad delete karta hai.
        int preset = BulkGalleryState.resolveMode(mAddChoice);
        if (preset != BulkGalleryState.MODE_NONE) {
            doConfirm(preset);
        } else {
            showCopyMovePopup();
        }
    }

    /** Chune hue mode se wohi purana confirm rasta (Stage pipeline). */
    private void doConfirm(int mode) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (Long id : mIds) {
            if (mSelectedIds.contains(id)) uris.add(uriForMode(id));
        }
        Intent data = new Intent();
        data.putParcelableArrayListExtra(EXTRA_URIS, uris);
        data.putExtra(EXTRA_MOVE, mode == BulkGalleryState.MODE_MOVE);
        // v166: Stage ko batao ye videos hain (staging intake ka
        // v128 video-skip sirf baghair-flag picks par lagta hai)
        data.putExtra(EXTRA_VIDEO, mVideoMode);
        setResult(RESULT_OK, data);
        finish();
    }

    /** Manual mode ka popup: "Add N Wallpapers" + Copy / Move buttons. */
    private void showCopyMovePopup() {
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.format(this, mVideoMode ? BulkStrings.ADD_N_VIDEOS
                : BulkStrings.ADD_N_WALLPAPERS, mSelectedIds.size()),
            dialog);
        TextView q = new TextView(this);
        q.setText(BulkStrings.t(this, BulkStrings.COPY_OR_MOVE_Q));
        q.setTextColor(BulkTheme.textSub(this));
        q.setTextSize(13.5f);
        panel.addView(q);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brp.topMargin = BulkTheme.dp(this, 14);
        btnRow.setLayoutParams(brp);
        TextView copyBtn = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.COPY_MODE),
            v -> { dialog.dismiss(); doConfirm(BulkGalleryState.MODE_COPY); });
        copyBtn.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnRow.addView(copyBtn);
        TextView moveBtn = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.MOVE_MODE),
            v -> { dialog.dismiss(); doConfirm(BulkGalleryState.MODE_MOVE); });
        LinearLayout.LayoutParams mbp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mbp.leftMargin = BulkTheme.dp(this, 10);
        moveBtn.setLayoutParams(mbp);
        btnRow.addView(moveBtn);
        panel.addView(btnRow);

        BulkTheme.showPanelDialog(this, panel);
        BulkFonts.applyToTree(this, panel);
    }

    /** v133: Sort choice persist (Preview surfaces bhi yahi key parhte hain). */
    private void saveSortPref() {
        getSharedPreferences(PREFS_GALLERY, MODE_PRIVATE).edit()
            .putInt(BulkGalleryState.KEY_SORT, mSortMode).apply();
    }

    /** v133: Grid choice persist (Preview surfaces bhi yahi key parhte hain). */
    private void saveGridPref() {
        // v166: video grid apni key par persist hoti hai
        if (mVideoMode) {
            getSharedPreferences(PREFS_GALLERY, MODE_PRIVATE).edit()
                .putInt("video_grid", mVideoCols).apply();
            return;
        }
        getSharedPreferences(PREFS_GALLERY, MODE_PRIVATE).edit()
            .putInt(BulkGalleryState.KEY_GRID, mCols).apply();
    }

    /** v166: mojooda mode ki grid density (image = mCols, video = mVideoCols, factory 4x). */
    private int cols() {
        return mVideoMode ? mVideoCols : mCols;
    }

    private void setCols(int c) {
        if (mVideoMode) mVideoCols = c;
        else mCols = c;
    }

    /** Gear icon: EK hi Settings popup (image + video dono). */
    private void showAddModeMenu() {
        // v169 correction: setting EK hi hai — image grid ho ya
        // video grid, wohi BulkRunHelper.showSettings popup.
        // Yahan sirf grid ke Sort/Grid/Scroll rows neeche judte
        // hain; Add Mode/HD/Size/LIVE/Mockup/Sound sab usi ek
        // setting ke andar hain, alag Video/Wallpaper popup nahi.
        BulkRunHelper.showSettings(this, () -> {
            mAddChoice = BulkGalleryState.clampChoice(getSharedPreferences(
                PREFS_GALLERY, MODE_PRIVATE).getInt(KEY_ADD_CHOICE,
                    BulkGalleryState.CHOICE_AUTO_MOVE));
        }, (content, dialog) -> {
        // v179: Sort/Grid/Scroll bhi chhoti row ke andar
        LinearLayout sortBody = new LinearLayout(this);
        sortBody.setOrientation(LinearLayout.VERTICAL);
        final int[] sorts = {BulkGalleryState.SORT_NEWEST, BulkGalleryState.SORT_OLDEST,
            BulkGalleryState.SORT_NAME};
        final String[] sortKeys = {BulkStrings.SORT_NEWEST, BulkStrings.SORT_OLDEST,
            BulkStrings.SORT_BY_NAME};
        for (int i = 0; i < sorts.length; i++) {
            final int mode = sorts[i];
            settingRow(sortBody, dialog, BulkStrings.t(this, sortKeys[i]),
                mSortMode == mode, () -> {
                    mSortMode = mode;
                    saveSortPref();
                    if (mInGrid) {
                        if (mSortMode == BulkGalleryState.SORT_NAME && mNames == null) {
                            fetchNamesAsync();
                        }
                        mIds = BulkGalleryState.orderIds(mLoadOrder, mSortMode, mNames);
                        refreshGridState();
                    }
                });
        }

        BulkRunHelper.addSettingsRow(this, content,
            R.drawable.ic_bulk_sort,
            BulkStrings.t(this, BulkStrings.SORT_SECTION), sortBody);
        LinearLayout gridBody = new LinearLayout(this);
        gridBody.setOrientation(LinearLayout.VERTICAL);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 40));
        crp.topMargin = BulkTheme.dp(this, 6);
        chipRow.setLayoutParams(crp);
        gridBody.addView(chipRow);
        for (int cols = BulkGalleryState.MIN_COLUMNS;
             cols <= BulkGalleryState.MAX_COLUMNS; cols++) {
            final int c = cols;
            gridChip(chipRow, dialog, c + "x", cols() == c, () -> {
                setCols(c);
                saveGridPref();
                if (mGrid != null) mGrid.setNumColumns(cols());
                if (mInGrid) refreshGridState();
            });
        }

        BulkRunHelper.addSettingsRow(this, content,
            R.drawable.ic_bulk_grid,
            BulkStrings.t(this, BulkStrings.GRID_SECTION), gridBody);
        LinearLayout scrollBody = new LinearLayout(this);
        scrollBody.setOrientation(LinearLayout.VERTICAL);
        settingRow(scrollBody, dialog, BulkStrings.t(this, BulkStrings.SHOW),
            BulkScrollSettings.isShown(this), () -> {
                BulkScrollSettings.setShown(this, true);
                if (mScrollHandle != null) mScrollHandle.refreshGate();
            });
        settingRow(scrollBody, dialog, BulkStrings.t(this, BulkStrings.HIDE),
            !BulkScrollSettings.isShown(this), () -> {
                BulkScrollSettings.setShown(this, false);
                if (mScrollHandle != null) mScrollHandle.refreshGate();
            });
        BulkRunHelper.addSettingsRow(this, content,
            R.drawable.ic_bulk_chevron_up,
            BulkStrings.t(this, BulkStrings.SCROLL_BUTTON), scrollBody);
        });
        BulkFonts.apply(this);
    }

    /** v136: Grid section ki chip (2x–6x ek hi row me) — tap = amal + persist + band. */
    private void gridChip(LinearLayout row, final android.app.Dialog dialog,
                          String label, boolean selected, final Runnable action) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(13.5f);
        chip.setGravity(Gravity.CENTER);
        chip.setTextColor(selected ? BulkTheme.accent(this) : BulkTheme.textMain(this));
        if (selected) chip.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        chip.setBackground(selected ? BulkTheme.glassPanelStrong(this)
            : BulkTheme.glassPanel(this));
        chip.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = BulkTheme.dp(this, 3);
        lp.rightMargin = BulkTheme.dp(this, 3);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(v -> {
            action.run();
            dialog.dismiss();
        });
        row.addView(chip);
    }

    /** Gear popup ki radio row (purani radio row wali hi shakal): tap = amal + persist + band.
     *  v136: COMPACT — pakki 48dp height, tight padding, zara chhota text. */
    private void settingRow(LinearLayout panel, final android.app.Dialog dialog,
                            String label, boolean selected, final Runnable action) {
        TextView row = new TextView(this);
        row.setText(selected ? label + "  ✓" : label);
        row.setTextSize(13.5f);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setTextColor(selected ? BulkTheme.accent(this) : BulkTheme.textMain(this));
        if (selected) row.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.setBackground(selected ? BulkTheme.glassPanelStrong(this)
            : BulkTheme.glassPanel(this));
        row.setPadding(BulkTheme.dp(this, 14), 0, BulkTheme.dp(this, 14), 0);
        row.setClickable(true);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 48));
        rp.topMargin = BulkTheme.dp(this, 6);
        row.setLayoutParams(rp);
        row.setOnClickListener(v -> {
            action.run();
            dialog.dismiss();
        });
        panel.addView(row);
    }

    /** Header ke dayein taraf gear button (theme icon ki jagah — sirf is screen par). */
    private View gearButton() {
        return BulkTheme.circleButton(this, R.drawable.ic_bulk_gear, 34,
            v -> showAddModeMenu());
    }



    // ------------------------------------------------------------ adapter + thumbs

    private final class GalleryAdapter extends BaseAdapter {
        @Override public int getCount() { return mIds.size(); }
        @Override public Object getItem(int position) {
            return position >= 0 && position < mIds.size()
                ? mIds.get(position) : null;
        }
        @Override public long getItemId(int position) {
            return position >= 0 && position < mIds.size()
                ? mIds.get(position) : -1L;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FrameLayout cell;
            ImageView iv;
            TextView check;
            // v166 video cell ke hisse: play gola (beech me),
            // duration badge (neeche-dayein), selected hari border.
            // Image mode me teeno GONE — image cell bilkul purana hai.
            FrameLayout playWrap;
            TextView duration;
            View border;
            if (convertView instanceof FrameLayout) {
                cell = (FrameLayout) convertView;
                iv = (ImageView) cell.getChildAt(0);
                check = (TextView) cell.getChildAt(1);
                playWrap = (FrameLayout) cell.getChildAt(2);
                duration = (TextView) cell.getChildAt(3);
                border = cell.getChildAt(4);
            } else {
                cell = new FrameLayout(BulkGalleryActivity.this);
                iv = new ImageView(BulkGalleryActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(BulkTheme.iconBoxBg(BulkGalleryActivity.this));
                cell.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                check = new TextView(BulkGalleryActivity.this);
                check.setText("✓");
                check.setTextColor(BulkTheme.onAccent(BulkGalleryActivity.this));
                check.setTextSize(13);
                check.setGravity(Gravity.CENTER);
                check.setBackground(BulkTheme.accentCircleBg(BulkGalleryActivity.this));
                FrameLayout.LayoutParams chp = new FrameLayout.LayoutParams(
                    BulkTheme.dp(BulkGalleryActivity.this, 22), BulkTheme.dp(BulkGalleryActivity.this, 22));
                chp.gravity = Gravity.TOP | Gravity.RIGHT;
                chp.topMargin = BulkTheme.dp(BulkGalleryActivity.this, 5);
                chp.rightMargin = BulkTheme.dp(BulkGalleryActivity.this, 5);
                check.setLayoutParams(chp);
                cell.addView(check);
                // v166: beech me kaala gola + safed play (preview)
                playWrap = new FrameLayout(BulkGalleryActivity.this);
                playWrap.setBackground(BulkTheme.roundedBg(BulkGalleryActivity.this,
                    0xB3000000, 999, 0, 0));
                FrameLayout.LayoutParams pwp = new FrameLayout.LayoutParams(
                    BulkTheme.dp(BulkGalleryActivity.this, 34),
                    BulkTheme.dp(BulkGalleryActivity.this, 34));
                pwp.gravity = Gravity.CENTER;
                playWrap.setLayoutParams(pwp);
                ImageView play = BulkTheme.icon(BulkGalleryActivity.this,
                    R.drawable.ic_bulk_play, 0xFFFFFFFF, 16);
                FrameLayout.LayoutParams pip = new FrameLayout.LayoutParams(
                    BulkTheme.dp(BulkGalleryActivity.this, 16),
                    BulkTheme.dp(BulkGalleryActivity.this, 16));
                pip.gravity = Gravity.CENTER;
                pip.leftMargin = BulkTheme.dp(BulkGalleryActivity.this, 2);
                play.setLayoutParams(pip);
                playWrap.addView(play);
                cell.addView(playWrap);
                // v166: neeche-dayein duration badge (preview: 0:18)
                duration = new TextView(BulkGalleryActivity.this);
                duration.setTextColor(0xFFFFFFFF);
                duration.setTextSize(10);
                duration.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                duration.setBackground(BulkTheme.roundedBg(BulkGalleryActivity.this,
                    0xB3000000, 6, 0, 0));
                duration.setPadding(BulkTheme.dp(BulkGalleryActivity.this, 5),
                    BulkTheme.dp(BulkGalleryActivity.this, 2),
                    BulkTheme.dp(BulkGalleryActivity.this, 5),
                    BulkTheme.dp(BulkGalleryActivity.this, 2));
                FrameLayout.LayoutParams durp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                durp.gravity = Gravity.BOTTOM | Gravity.RIGHT;
                durp.bottomMargin = BulkTheme.dp(BulkGalleryActivity.this, 5);
                durp.rightMargin = BulkTheme.dp(BulkGalleryActivity.this, 5);
                duration.setLayoutParams(durp);
                cell.addView(duration);
                // v166: selected video ki hari border (preview)
                border = new View(BulkGalleryActivity.this);
                border.setBackground(BulkTheme.roundedBg(BulkGalleryActivity.this,
                    0, 8, BulkTheme.accent(BulkGalleryActivity.this), 3));
                cell.addView(border, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            int cellSize = gridCellSize();
            cell.setLayoutParams(new GridView.LayoutParams(cellSize, cellSize));
            if (position < 0 || position >= mIds.size()) return cell;
            long id = mIds.get(position);
            boolean sel = mSelectedIds.contains(id);
            check.setVisibility(sel ? View.VISIBLE : View.GONE);
            // v166 preview: video check UPAR-BAYEIN, image check
            // upar-dayein hi rehta hai (purana rawaiya)
            FrameLayout.LayoutParams chp = (FrameLayout.LayoutParams) check.getLayoutParams();
            chp.gravity = Gravity.TOP | (mVideoMode ? Gravity.LEFT : Gravity.RIGHT);
            chp.leftMargin = BulkTheme.dp(BulkGalleryActivity.this, mVideoMode ? 5 : 0);
            chp.rightMargin = BulkTheme.dp(BulkGalleryActivity.this, mVideoMode ? 0 : 5);
            check.setLayoutParams(chp);
            playWrap.setVisibility(mVideoMode ? View.VISIBLE : View.GONE);
            duration.setVisibility(mVideoMode ? View.VISIBLE : View.GONE);
            if (mVideoMode) {
                Long d = mVideoDurations.get(id);
                duration.setText(formatDuration(d != null ? d : 0L));
            }
            // Gallery mode: selected border image aur video dono par
            border.setVisibility(sel ? View.VISIBLE : View.GONE);
            cell.setAlpha(sel && !mVideoMode ? 0.82f : 1f);
            loadThumb(id, iv, true);
            return cell;
        }
    }

    private int gridCellSize() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int gaps = BulkTheme.dp(this, 16) + BulkTheme.dp(this, 4) * (cols() - 1);
        return Math.max(BulkTheme.dp(this, 40), (w - gaps) / cols());
    }

    /** Sampled chhota thumbnail — background decode + cache; full-size kabhi nahi. */
    private void loadThumb(final long id, final ImageView target) {
        loadThumb(id, target, false);
    }

    private void loadThumb(final long id, final ImageView target,
                           final boolean gridCell) {
        final int gridGen = mGridGeneration;
        final boolean video = mVideoMode;
        final LruCache<Long, Bitmap> cache = video ? mVideoThumbCache : mThumbCache;
        Bitmap cached = cache.get(id);
        if (cached != null) {
            target.setImageBitmap(cached);
            target.setTag(id);
            return;
        }
        target.setImageBitmap(null);
        target.setTag(id);
        final String loadKey = (video ? "v" : "i") + id;
        synchronized (mThumbWaiting) {
            java.util.List<java.lang.ref.WeakReference<ImageView>> waiting =
                mThumbWaiting.get(loadKey);
            if (waiting != null) {
                // Pehle se load ho raha hai: ye cell bhi intezar
                // kare, warna blank green box reh jata tha
                waiting.add(new java.lang.ref.WeakReference<>(target));
                return;
            }
            waiting = new ArrayList<>();
            waiting.add(new java.lang.ref.WeakReference<>(target));
            mThumbWaiting.put(loadKey, waiting);
        }
        try {
        mThumbPool.execute(() -> {
            // Stale skip: koi bhi cell ab is id ka intezar na
            // kar raha ho to decode chhodo. Pehle sirf pehle
            // cell ka tag dekha jata tha — wo scroll se hat
            // jaye to baqi intezar walay box khaali reh jate thay
            boolean wanted = false;
            synchronized (mThumbWaiting) {
                java.util.List<java.lang.ref.WeakReference<ImageView>> w =
                    mThumbWaiting.get(loadKey);
                if (w != null) {
                    for (java.lang.ref.WeakReference<ImageView> ref : w) {
                        ImageView iv = ref.get();
                        Object tag = iv == null ? null : iv.getTag();
                        if (tag instanceof Long && (Long) tag == id) {
                            wanted = true;
                            break;
                        }
                    }
                }
                if (!wanted) mThumbWaiting.remove(loadKey);
            }
            if (!wanted) return;
            Bitmap bmp = null;
            try {
                bmp = video ? decodeVideoThumb(id) : decodeThumb(uriFor(id), 192);
                // Ek aur koshish chhoti size par — bari/live
                // tasveer pehli koshish me fail ho to box khaali
                // na rahe
                if (bmp == null && !video) {
                    bmp = decodeThumb(uriFor(id), 96);
                }
            } catch (Throwable ignored) {
                // Thumbnail na bane to bhi app kabhi band nahi hoga
            }
            java.util.List<java.lang.ref.WeakReference<ImageView>> waiting;
            synchronized (mThumbWaiting) {
                waiting = mThumbWaiting.remove(loadKey);
            }
            if (bmp == null && gridCell) {
                // v179: jo tasveer khul hi na sakay (delete ho
                // chuki / kharab) us ka khaali box grid me nahi
                // rahega — id list se bahar, count bhi theek
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !mInGrid
                            || gridGen != mGridGeneration
                            || video != mVideoMode) return;
                    if (mIds.remove(Long.valueOf(id))) {
                        mLoadOrder.remove(Long.valueOf(id));
                        mSelectedIds.remove(id);
                        refreshGridState();
                    }
                });
            }
            if (bmp != null) {
                try { cache.put(id, bmp); } catch (Throwable ignored) {}
                final Bitmap done = bmp;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (waiting == null) return;
                    for (java.lang.ref.WeakReference<ImageView> ref : waiting) {
                        ImageView iv = ref.get();
                        if (iv == null) continue;
                        Object tag = iv.getTag();
                        if (tag instanceof Long && (Long) tag == id) {
                            iv.setImageBitmap(done);
                        }
                    }
                });
            }
        });
        } catch (Throwable ignored) {
            synchronized (mThumbWaiting) {
                mThumbWaiting.remove(loadKey);
            }
        }
    }

    /**
     * v166: video ka chhota frame thumbnail. API 29+ par
     * ContentResolver.loadThumbnail (MediaStore ka apna cached
     * thumb — tez), purane par MediaMetadataRetriever ka pehla
     * frame chhota karke. Fail ho to null (khaali box + play gola
     * phir bhi dikhta hai, selection nahi rukti).
     */
    private Bitmap decodeVideoThumb(long id) {
        Uri uri = ContentUris.withAppendedId(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return getContentResolver().loadThumbnail(uri, new Size(256, 256), null);
            }
        } catch (Exception ignored) {
            // neeche retriever wala rasta try hoga
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, uri);
            Bitmap frame = retriever.getFrameAtTime(0);
            if (frame == null) return null;
            int w = frame.getWidth();
            int h = frame.getHeight();
            if (w <= 256 && h <= 256) return frame;
            float scale = 256f / Math.max(w, h);
            Bitmap small = Bitmap.createScaledBitmap(frame,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)), true);
            if (small != frame) frame.recycle();
            return small;
        } catch (Exception e) {
            return null;
        } finally {
            try { retriever.release(); } catch (Exception ignored) {}
        }
    }

    private Bitmap decodeThumb(Uri uri, int reqSize) {
        // MediaStore ka apna cached thumbnail pehle — tez load,
        // 3701 items par bhi box der tak khaali nahi rehta.
        // Fail ho to neeche sampled decode wala purana rasta hai
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Bitmap thumb = getContentResolver().loadThumbnail(
                    uri, new Size(reqSize, reqSize), null);
                if (thumb != null) return thumb;
            }
        } catch (Throwable ignored) {
            // sampled decode par gir jao
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, reqSize);
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                return BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Throwable e) {
            return null;
        }
    }

    private static int sampleSize(int w, int h, int req) {
        int s = 1;
        while (Math.max(w, h) / (s * 2) >= req) s *= 2;
        return s;
    }
}
