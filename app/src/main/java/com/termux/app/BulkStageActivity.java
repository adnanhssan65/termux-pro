package com.termux.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Termux Mod (v127) — Stage screen (Add Wallpapers hub ke andar).
 * Naya design: pehle pick pill row, phir project dropdown, phir Drop Box.
 *
 * STAGING model (v125 se, barqarar): picked images staging me rehte
 * hain — project select hue baghair bhi pick ho sakta hai; staged
 * wallpapers SharedPreferences me persist hote hain (back ja kar wapas
 * ao to mehfooz). Project sirf tab move hota hai jab project select
 * karke "Add" dabao. Toolbar (v126): Clear (confirm), Select
 * (multi-select + delete), Sort, Rows (2/3/4). Har tile par x badge se
 * ek image remove ho jata hai. Duplicates pick ke waqt hi Duplicates
 * holding me chale jate hain (hash check processPicked me hai).
 *
 * Neeche fixed action bar: unlock hint + Add / Run Now — dono tab tak
 * locked jab tak project select na ho or staging khaali ho. "Add" =
 * staged images selected project ke <N>_wallpapers me copy (picker
 * order, +1 second mtime steps). "Run Now" = Add + BulkRunHelper se
 * run (sawal app poochti hai / saved jawab pipe hote hain).
 *
 * v130 (owner ki hidayat): staging KHAALI ho to screen par sirf ek
 * chhoti "Add Wallpapers" pill row — koi bara khaali box nahi, koi
 * locked bar nahi. Pehli image stage hote hi poora maujooda UI
 * (project + Drop Box + bar) waisa hi wapas aa jata hai.
 *
 * v130 MOVE: Gallery se Move mode me pick hue items par move-intent
 * persist hota hai. Commit par jis item ki copy VERIFY ho jaye
 * (dest file mojood + khaali nahi), us ka gallery original baad me
 * MediaStore delete flow se delete hota hai — API 30+ par ek hi
 * system confirmation (createDeleteRequest), API 29 par har item ki
 * apni consent. Copy fail hue item ka original KABHI delete nahi hota.
 */
public class BulkStageActivity extends Activity {

    private static final String LOG_TAG = "BulkStage";
    private static final int REQ_PICK = 41;
    private static final int REQ_GALLERY = 43;
    private static final int REQ_DELETE = 44;

    // Staging persistence (screen band hone par bhi mehfooz)
    private static final String PREFS_STAGE = "bulk_wallpapers_stage";
    private static final String KEY_ITEMS = "items";
    private static final String KEY_PROJECT = "project";
    private static final String KEY_COLS = "cols";
    private static final String KEY_MOVE_URIS = "move_uris";
    // v156: pending deletes ki key ab BulkPendingDeletes.KEY hai (wahi purani value)

    private List<BulkProjects.ProjectInfo> mProjects = new ArrayList<>();
    private int mSelectedNumber = -1;

    private List<BulkStaging.Item> mStaged = new ArrayList<>();
    private final Map<String, Bitmap> mThumbs = new HashMap<>();
    private int mThumbGen = 0;
    private int mCols = 2;

    private boolean mSelectMode = false;
    private final Set<String> mChecked = new HashSet<>();

    private boolean mCopying = false;
    private final Object mStageLock = new Object();

    // v130 MOVE: jin staged URIs par move-intent hai (Gallery Move mode
    // se aye) — commit par copy verify hone ke baad in ke originals
    // delete hote hain. Stage prefs me persist (KEY_MOVE_URIS).
    private final Set<String> mMoveUris = new HashSet<>();
    private boolean mDeletingOriginals = false;
    private int mPendingDeleteCount = 0;
    private int mDeletedSoFar = 0;
    // v156: API 30+ batch popup ke URIs — result OK aye to
    // yehi items pending list se nikalte hain (cancel par
    // list me rehte hain)
    private List<Uri> mBatchUris = null;
    // v156: is delete run ke saboot counters — finish par ek
    // BulkLog line (kis raste se kitne delete hue)
    private String mDeleteRunMode = BulkMoveDelete.MODE_AUTO;
    private int mDeleteViaMs = 0;
    private int mDeleteViaDirect = 0;
    private List<ConsentItem> mConsentQueue = null;

    // v157 PRE-RUN GATE: dusri screen (Dashboard / Projects)
    // se Run dabane par ye activity gate HOST banti hai —
    // intent extras me intezar wale run ka project number
    // (or terminal dispatch hai ya nahi). OnResume ka
    // processPendingDeletes wahi asal flow chalata hai;
    // flow khatam hote hi continueGate intezar wala run
    // shuru karke ye screen band kar deti hai.
    public static final String EXTRA_GATE_PROJECT = "bulk_gate_project";
    /** v168: Home Add se seedha gallery folders kholo (hub skip). */
    public static final String EXTRA_OPEN_GALLERY = "bulk_open_gallery";
    public static final String EXTRA_GATE_TERMINAL = "bulk_gate_terminal";
    private int mGateProject = -1;
    private boolean mGateTerminal = false;
    private boolean mGateContinued = false;
    // v157: is screen ke apne Run Now ka intezar — commit
    // ke baad pehle deletes, phir run (finishDeleteOriginals
    // isay shuru karti hai). Flow chalte hue naye items
    // queue hon to pehle un ka reprocess (mReprocessAfterFinish).
    private BulkProjects.ProjectInfo mRunNowProject = null;
    private boolean mReprocessAfterFinish = false;

    /** API 29: ek original ki delete-consent (exception ke sath). */
    private static final class ConsentItem {
        final Uri uri;
        final RecoverableSecurityException error;
        ConsentItem(Uri uri, RecoverableSecurityException error) {
            this.uri = uri;
            this.error = error;
        }
    }

    // View refs (refresh ke liye)
    private TextView mStep1Status;
    private TextView mStagedCount;
    private LinearLayout mToolbarNormal;
    private LinearLayout mToolbarSelect;
    private TextView mSelectCount;
    private GridLayout mStagedGrid;
    private TextView mStep3Count;
    private TextView mAddBtn;
    private TextView mRunBtn;
    private LinearLayout mStep3Buttons;
    private LinearLayout mStep3Progress;
    private TextView mProgressLabel;
    private LinearLayout mProgressBar;
    private TextView mUnlockHint;
    private TextView mDropEmpty;
    // v133: Drop Box compact halat — header + pehli 3 thumbs + "+N"
    // tile; tap par poora (purana) grid khulta hai. Expanded halat
    // sirf is screen ki zindagi tak (default har dafa compact).
    private LinearLayout mDropPreviewRow;
    private LinearLayout mDropCollapseRow;
    private boolean mDropExpanded = false;
    // v130: khaali staging par ye sab GONE — sirf pick pill row rehti hai
    private View mLinkView;
    private View mStep1View;
    private View mLivePillView;
    private View mDropBoxView;
    private View mBottomBarView;

    // v132: Step 1 ki project select row (DP + naam + count) — spinner
    // ki jagah; tap par full-screen Select Project picker khulta hai
    private LinearLayout mProjectRow;
    private FrameLayout mProjectDpSlot;
    private TextView mProjectRowName;
    private TextView mProjectRowCount;
    // v132: Select Project picker (Add flow ke andar hi rehta hai)
    private boolean mInPicker = false;
    private String mPickerQuery = "";
    private LinearLayout mPickerList;
    // v168 Select Design: favorites ALAG section, baqi sort
    // ALAG section — mix nahi. Drag sirf apne section ke andar.
    private ScrollView mPickerScroll;
    private final List<Integer> mFavNumbers = new ArrayList<>();
    private final List<Integer> mAllNumbers = new ArrayList<>();
    private View mDragPanel;
    private int mDragNumber = -1;
    private float mDragStartRawY;
    private int mDragLayoutTop;
    // v169 smooth drag: apne section ki tartib, shuru/target
    // index, ek row ka step (height + margin)
    private final List<Integer> mDragSection = new ArrayList<>();
    private int mDragFromIndex = -1;
    private int mDragTargetIndex = -1;
    private float mDragStep = 0f;
    // v174: design drag sirf 1 second hold ke baad shuru hota hai —
    // pehle ungli hil jaye to drag cancel, galti se tartib nahi badalti.
    static final long DRAG_HOLD_MS = 1000L;
    private boolean mDragActive = false;
    private float mDragLastRawY;
    private int mDragStartScrollY = 0;
    private View mDragGrip;
    private Runnable mDragAutoScrollRunnable;
    private final android.os.Handler mDragHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable mDragArmRunnable;
    private android.widget.EditText mPickerSearch;
    private LinearLayout mPickerSearchRow;

    // ------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BulkRunSettings.liveMode(this);
        BulkTheme.applyWindow(this);
        // v157: pre-run gate ke extras (host mode hai ya nahi)
        Intent gateIntent = getIntent();
        if (gateIntent != null) {
            mGateProject = gateIntent.getIntExtra(EXTRA_GATE_PROJECT, -1);
            mGateTerminal = gateIntent.getBooleanExtra(EXTRA_GATE_TERMINAL, false);
        }
        if (!BulkStorageAccess.hasAccess(this)) {
            setContentView(buildPermissionUi());
            return;
        }
        mProjects = loadProjects();
        restoreStage();
        View ui = buildUi();
        setContentView(ui);
        BulkFonts.apply(this);
        loadStagedThumbs();
        // v168: Home Add = seedha gallery folders. Back/Add ke
        // baad yehi Stage screen (Step 1 / Drop Box) milti hai.
        if (gateIntent != null
                && gateIntent.getBooleanExtra(EXTRA_OPEN_GALLERY, false)
                && mGateProject <= 0) {
            openGallery();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v129: project list + counts bhi FRESH — bahar (ya pichli
        // screen) se folders badle hon to purane number na rahen.
        // Selection mehfooz rehti hai. v132: spinner ki jagah select
        // row / picker list refresh hoti hai.
        mProjects = loadProjects();
        if (mInPicker) {
            refreshPickerList();
        } else {
            refreshProjectRow();
        }
        refreshStates();
        // v130: pichle commit ke reh gaye move-deletes (masalan Run ke
        // baad activity band ho gayi thi) — Stage khulte hi mukammal karo
        processPendingDeletes();
        // v157: gate host hon or delete karne ko kuch bacha
        // hi na ho (list beech me khaali ho gayi ho) to
        // intezar wala run foran aage barhao — gate latka
        // kabhi nahi rehta. Flow chal raha ho to us ka
        // finishDeleteOriginals hi continueGate bulayega.
        if (mGateProject > 0 && !mGateContinued && !mDeletingOriginals) {
            continueGate();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // v175: screen ruk jaye to pending design-drag hold cancel —
        // wapas ane par purana callback row na uthaye
        if (mDragArmRunnable != null) {
            mDragHandler.removeCallbacks(mDragArmRunnable);
            mDragArmRunnable = null;
        }
        mDragActive = false;
        stopPickerDragAutoScroll();
        if (mPickerScroll != null) {
            mPickerScroll.requestDisallowInterceptTouchEvent(false);
        }
        resetPickerDragGrip();
        if (mDragPanel != null) {
            mDragPanel.setAlpha(1f);
            mDragPanel.setElevation(0);
            mDragPanel.setScaleX(1f);
            mDragPanel.setScaleY(1f);
            mDragPanel.setTranslationY(0f);
        }
    }

    @Override
    public void onBackPressed() {
        // v132: picker khula ho to back sirf picker band karta hai
        if (mInPicker) {
            closeProjectPicker();
            return;
        }
        super.onBackPressed();
    }

    private List<BulkProjects.ProjectInfo> loadProjects() {
        try {
            // v167 fix: selection me SAARE designs (0 walay
            // bhi) — empty-hide sirf Delete & Folder list me
            return BulkProjects.mergeProjects(
                ProjectsLauncher.readProjectsList(),
                BulkProjects.scanDiskProjects());
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Projects list nahi mili: " + e);
            return new ArrayList<>();
        }
    }

    private BulkProjects.ProjectInfo selectedProject() {
        for (BulkProjects.ProjectInfo p : mProjects) {
            if (p.number == mSelectedNumber) return p;
        }
        return null;
    }

    // ------------------------------------------------------------ staging persistence

    private SharedPreferences stagePrefs() {
        return getSharedPreferences(PREFS_STAGE, MODE_PRIVATE);
    }

    private void restoreStage() {
        SharedPreferences sp = stagePrefs();
        mStaged = BulkStaging.decode(sp.getString(KEY_ITEMS, ""));
        // v134: project selection restore NAHI hoti — screen har dafa
        // bina selection ke khulti hai (staged items barqarar rehte hain)
        mSelectedNumber = BulkStaging.restoredSelection(sp.getInt(KEY_PROJECT, -1));
        mCols = BulkStaging.clampColumns(sp.getInt(KEY_COLS, 2));
        mMoveUris.clear();
        mMoveUris.addAll(decodeUriSet(sp.getString(KEY_MOVE_URIS, "")));
        pruneMoveUris();
    }

    private void persistStage() {
        pruneMoveUris();
        stagePrefs().edit()
            .putString(KEY_ITEMS, BulkStaging.encode(mStaged))
            .putInt(KEY_PROJECT, mSelectedNumber)
            .putInt(KEY_COLS, mCols)
            .putString(KEY_MOVE_URIS, encodeUriSet(mMoveUris))
            .apply();
    }

    /** Move-intent sirf un URIs par rehta hai jo ab bhi staged hain. */
    private void pruneMoveUris() {
        if (mMoveUris.isEmpty()) return;
        Set<String> staged = new HashSet<>();
        for (BulkStaging.Item it : mStaged) staged.add(it.uri);
        mMoveUris.retainAll(staged);
    }

    private static Set<String> decodeUriSet(String data) {
        Set<String> out = new LinkedHashSet<>();
        if (data == null || data.isEmpty()) return out;
        for (String line : data.split("\n", -1)) {
            String s = line.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static String encodeUriSet(Set<String> uris) {
        StringBuilder sb = new StringBuilder();
        for (String u : uris) {
            if (u == null || u.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(u);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ image picker

    private void launchPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        // Persistable read permission — staging app restart ke baad bhi parhi ja sake
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Image picker nahi khula: " + e);
            BulkTheme.showToast(this, "Image picker nahi khula.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE) {
            // v130: MediaStore delete consent ka result (data aksar null hota hai)
            onDeleteRequestResult(resultCode);
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_GALLERY) {
            // App Gallery se ayi selection — aage wohi staging flow.
            // v130: Move mode me confirm hua tha to in URIs par move-intent.
            ArrayList<Uri> uris = data.getParcelableArrayListExtra(BulkGalleryActivity.EXTRA_URIS);
            boolean move = data.getBooleanExtra(BulkGalleryActivity.EXTRA_MOVE, false);
            // v166: Video Picker se ayi selection — staging ka wohi
            // rasta, bas video-skip in par nahi lagta
            boolean video = data.getBooleanExtra(BulkGalleryActivity.EXTRA_VIDEO, false);
            if (uris != null && !uris.isEmpty()) handlePicked(uris, move, video);
            return;
        }
        if (requestCode != REQ_PICK) return;
        List<Uri> picked = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) picked.add(u);
            }
        } else if (data.getData() != null) {
            picked.add(data.getData());
        }
        if (picked.isEmpty()) return;
        handlePicked(picked);
    }

    /** Dono routes (App Gallery / System Picker) ka mushtarka staging rasta. */
    private void handlePicked(List<Uri> picked) {
        handlePicked(picked, false, false);
    }

    private void handlePicked(List<Uri> picked, boolean move) {
        handlePicked(picked, move, false);
    }

    /**
     * @param move Gallery ke Move mode se aye hain — staging me in par
     *             move-intent lage ga (commit + copy verify ke baad
     *             original delete). System Picker hamesha copy-only hai.
     */
    /**
     * @param video v166 Video Picker se ayi hain — ye jaan-boojh kar
     *              chuni gayi videos hain (live wallpaper projects
     *              ke liye), is liye v128 wala video-skip in par
     *              NAHI lagta. Baqi sab wohi hai: wohi staging,
     *              wohi duplicates hash, wohi commit destination
     *              (selected project ka <N>_wallpapers), filename/
     *              extension mehfooz, duplicate naam par _1 wala
     *              wohi uniqueFile usool. Project select na ho to
     *              bhi images wala hi rawaiya: pehle staging, phir
     *              project select karke Add.
     */
    private void handlePicked(List<Uri> picked, final boolean move, final boolean video) {
        // Persistable permission + naam/size yahin (halka kaam); hash or
        // duplicates ka faisla background thread par hota hai.
        // v128: video kisi bhi route se aye to khamoshi se skip — video
        // wallpaper nahi hai, staging me jayegi hi nahi. (v166: sirf
        // Video Picker wali picks is se bahar hain — upar dekho.)
        final List<Uri> kept = new ArrayList<>();
        final List<String[]> infos = new ArrayList<>();
        for (Uri uri : picked) {
            String[] info = queryNameSize(uri);
            if (!video && isVideoPick(uri, info[0])) continue;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            kept.add(uri);
            infos.add(info);
        }
        if (kept.isEmpty()) return;
        new Thread(() -> processPicked(kept, infos, move)).start();
    }

    /** Pick video hai? Naam ki extension ya resolver ka video/* MIME. */
    private boolean isVideoPick(Uri uri, String name) {
        if (BulkProjects.isVideoFile(name)) return true;
        try {
            String type = getContentResolver().getType(uri);
            return type != null && type.startsWith("video/");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Picked images ka background process: har image ka SHA-256 hash,
     * mojooda staged hashes se muqabla — duplicate ho to staging ki
     * bajaye Duplicates holding me; warna hash ke sath staging me add.
     */
    private void processPicked(List<Uri> picked, List<String[]> infos, boolean move) {
        // 1) Mojooda staged items ke ghayab hashes bhardo (snapshot par)
        List<BulkStaging.Item> snapshot;
        synchronized (mStageLock) { snapshot = new ArrayList<>(mStaged); }
        Set<String> stagedHashes = new HashSet<>();
        Map<String, String> filledHashes = new HashMap<>();
        for (BulkStaging.Item it : snapshot) {
            String h = it.hash;
            if (h == null || h.isEmpty()) {
                h = hashOfUri(Uri.parse(it.uri));
                if (!h.isEmpty()) filledHashes.put(it.uri, h);
            }
            if (!h.isEmpty()) stagedHashes.add(h);
        }

        // 2) Naye picks classify karo
        Set<String> batchAccepted = new HashSet<>();
        List<BulkStaging.Item> accepted = new ArrayList<>();
        int dupCount = 0;
        long now = System.currentTimeMillis();
        for (int i = 0; i < picked.size(); i++) {
            Uri uri = picked.get(i);
            String name = infos.get(i)[0];
            long size = parseLong(infos.get(i)[1], -1);
            String hash = hashOfUri(uri);
            if (BulkDuplicates.isDuplicate(stagedHashes, batchAccepted, hash)) {
                InputStream in = null;
                try { in = getContentResolver().openInputStream(uri); } catch (Exception ignored) {}
                if (in != null && BulkDuplicatesStore.addDuplicate(
                        this, in, name, hash, System.currentTimeMillis()) != null) {
                    dupCount++;
                }
            } else {
                accepted.add(new BulkStaging.Item(uri.toString(), name, size, now++, hash));
                if (!hash.isEmpty()) batchAccepted.add(hash);
            }
        }

        // 3) Apply — lock ke andar taake is doran hue removals mehfooz rahen
        synchronized (mStageLock) {
            if (!filledHashes.isEmpty()) {
                List<BulkStaging.Item> updated = new ArrayList<>();
                for (BulkStaging.Item it : mStaged) {
                    String fh = filledHashes.get(it.uri);
                    updated.add(fh != null ? it.withHash(fh) : it);
                }
                mStaged = updated;
            }
            for (BulkStaging.Item item : accepted) {
                BulkStaging.addIfAbsent(mStaged, item);
            }
            if (move) {
                // Sirf asal staged hue items par intent — duplicate
                // (holding me gaya) item project me copy hi nahi hota,
                // us ka original delete karna ghalat hoga
                for (BulkStaging.Item item : accepted) {
                    if (BulkStaging.containsUri(mStaged, item.uri)) {
                        mMoveUris.add(item.uri);
                    }
                }
            }
            persistStage();
        }
        final int fDup = dupCount;
        runOnUiThread(() -> {
            refreshStagedViews();
            loadStagedThumbs();
            if (fDup > 0) {
                BulkTheme.showToast(this, BulkStrings.format(this, BulkStrings.DUP_MOVED_TOAST, fDup));
            }
        });
    }

    private String hashOfUri(Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            return BulkDuplicatesStore.sha256Hex(in);
        } catch (Exception e) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
        }
    }

    private String[] queryNameSize(Uri uri) {
        String name = null;
        String size = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ni >= 0) name = c.getString(ni);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (si >= 0 && !c.isNull(si)) size = String.valueOf(c.getLong(si));
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (name == null || name.isEmpty()) {
            String seg = uri.getLastPathSegment();
            name = seg != null ? seg : "image";
        }
        return new String[]{name, size};
    }

    private static long parseLong(String s, long fallback) {
        if (s == null) return fallback;
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return fallback; }
    }

    // ------------------------------------------------------------ permission screen

    private View buildPermissionUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));
        root.setPadding(BulkTheme.dp(this, 16), BulkTheme.dp(this, 16),
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(BulkTheme.glassPanelStrong(this));
        panel.setPadding(BulkTheme.dp(this, 16), BulkTheme.dp(this, 16),
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));

        TextView msg = new TextView(this);
        msg.setText("Storage permission chahiye.");
        msg.setTextColor(BulkTheme.textMain(this));
        msg.setTextSize(16);
        panel.addView(msg);

        TextView permBtn = BulkTheme.primaryButton(this, BulkStrings.t(this, BulkStrings.PERMISSIONS), null);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = BulkTheme.dp(this, 14);
        permBtn.setLayoutParams(pp);
        permBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, BulkPermissionsActivity.class));
            finish();
        });
        panel.addView(permBtn);

        TextView closeBtn = BulkTheme.secondaryButton(this, BulkStrings.t(this, BulkStrings.CLOSE), null);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = BulkTheme.dp(this, 10);
        closeBtn.setLayoutParams(cp);
        closeBtn.setOnClickListener(v -> finish());
        panel.addView(closeBtn);

        root.addView(panel);
        return root;
    }

    // ------------------------------------------------------------ main UI

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));

        // Upar moon ki jagah setting icon — Live saari setting
        root.addView(BulkTheme.subHeader(this, BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS),
            BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS_SUBTITLE),
            BulkTheme.circleButton(this, R.drawable.ic_bulk_gear, 34,
                v -> BulkRunHelper.showSettings(this, null, null))));

        ScrollView scroll = new ScrollView(this);
        // v134: unchai wala weight ab wrap (FrameLayout) par hai —
        // scroll handle usi wrap ke right edge par rehta hai
        // v131 (Defect 1): fillViewport KHATAM — ye body ko viewport ki
        // poori height par phaila deta tha; khaali halat me akeli bachi
        // hui pick row usi phaili hui jagah me devaar-dar "giant box"
        // ban kar dikhti thi (owner ka screenshot). Ab body apni asal
        // (content) height par rehti hai.
        scroll.setFillViewport(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 14));
        scroll.addView(body);
        android.widget.FrameLayout scrollWrap = new android.widget.FrameLayout(this);
        scrollWrap.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollWrap.addView(scroll);
        // v136: scroll handle yahan NAHI (Drop Box par bhi nahi) —
        // sirf Add Wallpapers ki gallery grids me hota hai
        root.addView(scrollWrap);

        // Naya design: pick pill row pehle, phir project, phir Drop Box
        // v131 (Defect 1): pick row ki height PAKKI 56dp — hub (v129)
        // wali hi dawa jo owner ke phone par proven hai (wrap-measure
        // wali row hi khaali screen par phail kar dikhti thi). Shakal
        // hub ki rows jesi hi rehti hai.
        body.addView(pickRow(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 56)));
        mLinkView = systemPickerLink();
        body.addView(mLinkView);
        LinearLayout pillRow = BulkRunHelper.livePillRow(this, null);
        LinearLayout.LayoutParams prp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        prp.topMargin = BulkTheme.dp(this, 12);
        pillRow.setLayoutParams(prp);
        mLivePillView = pillRow;
        body.addView(pillRow);
        mStep1View = step1Panel();
        body.addView(mStep1View, panelLp(12));
        mDropBoxView = dropBoxPanel();
        body.addView(mDropBoxView, panelLp(12));
        // v169 correction: Sirf Duplicate yahan hai — Add ke baad
        // project select wali isi screen par jahan zaroorat hai
        // (Live pill upar already hai). Setting popup me nahi;
        // Preview Added Images ki zaroorat nahi, wo khatam.
        body.addView(duplicateRow(), panelLp(12));

        // Fixed bottom action bar (design): unlock hint + Add / Run Now
        mBottomBarView = bottomBar();
        root.addView(mBottomBarView);

        refreshStates();
        refreshStagedViews();
        return root;
    }

    /** Design ki pick pill row: icon box + "Add Wallpapers" + arrow circle. */

    /** Duplicate Check ki chhoti row (icon + naam + badge + chevron). */
    private View duplicateRow() {
        int dupCount = BulkDuplicatesStore.count(this);
        return stageNavRow(R.drawable.ic_bulk_copy,
            BulkStrings.t(this, BulkStrings.DUPLICATE_CHECK),
            dupCount > 0 ? String.valueOf(dupCount) : null,
            () -> startActivity(new Intent(this, BulkDuplicatesActivity.class)));
    }

    private LinearLayout stageNavRow(int iconRes, String label,
            String badgeText, final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 11),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 11));
        ImageView iv = BulkTheme.icon(this, iconRes, BulkTheme.accent(this), 17);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 17), BulkTheme.dp(this, 17)));
        row.addView(iv);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(BulkTheme.textMain(this));
        tv.setTextSize(13.5f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        llp.leftMargin = BulkTheme.dp(this, 10);
        tv.setLayoutParams(llp);
        row.addView(tv);
        if (badgeText != null) {
            TextView badge = new TextView(this);
            badge.setText(badgeText);
            badge.setTextSize(11);
            badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            badge.setTextColor(0xFF1A1200);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(BulkTheme.roundedBg(this, 0xFFFFB300, 9, 0, 0));
            badge.setPadding(BulkTheme.dp(this, 7), BulkTheme.dp(this, 2),
                BulkTheme.dp(this, 7), BulkTheme.dp(this, 2));
            row.addView(badge);
        }
        ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 15);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 15), BulkTheme.dp(this, 15));
        clp.leftMargin = BulkTheme.dp(this, 8);
        chev.setLayoutParams(clp);
        row.addView(chev);
        row.setClickable(true);
        row.setOnClickListener(v -> { if (onTap != null) onTap.run(); });
        return row;
    }

    private View pickRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 11),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 11));

        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(BulkTheme.iconBoxBg(this));
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 34), BulkTheme.dp(this, 34)));
        ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_image, BulkTheme.accent(this), 17);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 17), BulkTheme.dp(this, 17));
        ip.gravity = Gravity.CENTER;
        iv.setLayoutParams(ip);
        iconBox.addView(iv);
        row.addView(iconBox);

        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS));
        label.setTextColor(BulkTheme.textMain(this));
        label.setTextSize(14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = BulkTheme.dp(this, 11);
        label.setLayoutParams(lp);
        row.addView(label);

        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout arrow = new FrameLayout(this);
        arrow.setBackground(BulkTheme.arrowCircleBg(this));
        arrow.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 24), BulkTheme.dp(this, 24)));
        ImageView av = BulkTheme.icon(this, R.drawable.ic_bulk_chevron, BulkTheme.textMuted(this), 12);
        FrameLayout.LayoutParams avp = new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 12));
        avp.gravity = Gravity.CENTER;
        av.setLayoutParams(avp);
        arrow.addView(av);
        row.addView(arrow);

        // Primary route (v127): app ki apni Gallery (drag-select wali)
        row.setOnClickListener(v -> openGallery());
        return row;
    }

    /** Gallery folders kholo (pick row + v168 Home Add dono yahi). */
    private void openGallery() {
        try {
            Intent gallery = new Intent(this, BulkGalleryActivity.class);
            // v166: video grid subtitle ke liye select-shuda project
            gallery.putExtra(BulkGalleryActivity.EXTRA_PROJECT_NUMBER, mSelectedNumber);
            startActivityForResult(gallery, REQ_GALLERY);
        } catch (Exception e) {
            launchPicker();
        }
    }

    /** Secondary chhota option: purana system picker (gallery na chale to bhi rasta). */
    private View systemPickerLink() {
        TextView link = new TextView(this);
        link.setText(BulkStrings.t(this, BulkStrings.SYSTEM_PICKER) + "  ›");
        link.setTextColor(BulkTheme.textMuted(this));
        link.setTextSize(12);
        link.setGravity(Gravity.RIGHT);
        link.setPadding(0, BulkTheme.dp(this, 7), BulkTheme.dp(this, 2), 0);
        link.setOnClickListener(v -> launchPicker());
        return link;
    }

    private LinearLayout.LayoutParams panelLp(int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = BulkTheme.dp(this, topMarginDp);
        return lp;
    }

    private LinearLayout stepPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(BulkTheme.glassPanel(this));
        panel.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14));
        return panel;
    }

    private LinearLayout headerRow(String label, TextView right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(BulkTheme.stepLabel(this, label));
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) row.addView(right);
        return row;
    }

    // ------------------------------------------------------------ Step 1 — project

    private View step1Panel() {
        LinearLayout panel = stepPanel();

        mStep1Status = new TextView(this);
        mStep1Status.setTextSize(11);
        panel.addView(headerRow(BulkStrings.t(this, BulkStrings.STEP1_SELECT_PROJECT), mStep1Status));

        // v132: spinner KHATAM — us ki jagah DP wali select row
        // (owner ka approved design): tap par Select Project picker.
        mProjectRow = buildProjectSelectRow();
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = BulkTheme.dp(this, 8);
        mProjectRow.setLayoutParams(rp);
        panel.addView(mProjectRow);
        refreshProjectRow();
        return panel;
    }

    /** Select row: DP (asal frame preview) + naam + wallpapers count + chevron. */
    private LinearLayout buildProjectSelectRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.spinnerBg(this, false));
        row.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        row.setClickable(true);

        mProjectDpSlot = new FrameLayout(this);
        mProjectDpSlot.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 48), BulkTheme.dp(this, 48)));
        row.addView(mProjectDpSlot);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = BulkTheme.dp(this, 11);
        texts.setLayoutParams(tp);
        mProjectRowName = new TextView(this);
        mProjectRowName.setTextSize(14);
        mProjectRowName.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        mProjectRowName.setSingleLine(true);
        mProjectRowName.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(mProjectRowName);
        mProjectRowCount = new TextView(this);
        mProjectRowCount.setTextSize(11);
        mProjectRowCount.setTextColor(BulkTheme.textMuted(this));
        texts.addView(mProjectRowCount);
        row.addView(texts);

        ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron, BulkTheme.textMuted(this), 16);
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));
        chev.setLayoutParams(chp);
        row.addView(chev);

        row.setOnClickListener(v -> showProjectPicker());
        return row;
    }

    /** Select row ki halat mojooda selection se taaza karo (DP dobara banti hai). */
    private void refreshProjectRow() {
        if (mProjectRow == null) return;
        BulkProjects.ProjectInfo sel = selectedProject();
        boolean has = sel != null;
        mProjectRow.setBackground(BulkTheme.spinnerBg(this, has));
        if (mProjectDpSlot != null) {
            mProjectDpSlot.removeAllViews();
            if (has) {
                mProjectDpSlot.addView(BulkPreviewUi.dpView(this, sel.number, 48));
            }
        }
        if (mProjectRowName != null) {
            mProjectRowName.setText(has ? sel.displayName()
                : BulkStrings.t(this, BulkStrings.CHOOSE_PROJECT));
            mProjectRowName.setTextColor(has
                ? BulkTheme.textMain(this) : BulkTheme.textMuted(this));
        }
        if (mProjectRowCount != null) {
            mProjectRowCount.setText(has
                ? BulkStrings.format(this, BulkStrings.WALLPAPERS_COUNT,
                    BulkProjects.inputCount(sel.number))
                : "");
            mProjectRowCount.setVisibility(has ? View.VISIBLE : View.GONE);
        }
    }

    // ------------------------------------------------------------ v132 Select Project picker

    private void showProjectPicker() {
        mInPicker = true;
        mPickerQuery = "";
        setContentView(buildPickerUi());
        BulkFonts.apply(this);
    }

    private void closeProjectPicker() {
        mInPicker = false;
        setContentView(buildUi());
        BulkFonts.apply(this);
        loadStagedThumbs();
    }

    /** Picker se select = purana spinner wala hi asar: number set + persist + Stage par wapas. */
    private void selectProjectFromPicker(BulkProjects.ProjectInfo p) {
        mSelectedNumber = p.number;
        persistStage();
        closeProjectPicker();
    }

    private View buildPickerUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));

        // Header: back + title/subtitle + SEARCH icon + theme
        // (subHeader jesa hi, lekin back yahan picker band karta hai
        // or dayein search bhi hai — owner ka approved design)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 20), BulkTheme.dp(this, 10));
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_back, 34,
            v -> closeProjectPicker()));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 8), 0);
        titles.setLayoutParams(tlp);
        TextView t = new TextView(this);
        t.setText(BulkStrings.t(this, BulkStrings.SELECT_PROJECT));
        t.setTextSize(16);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(BulkTheme.textMain(this));
        titles.addView(t);
        TextView s = new TextView(this);
        s.setText(BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS_SUBTITLE));
        s.setTextSize(11);
        s.setTextColor(BulkTheme.textMuted(this));
        titles.addView(s);
        bar.addView(titles);
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_search, 34,
            v -> togglePickerSearch()));
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 34), BulkTheme.dp(this, 34));
        thp.leftMargin = BulkTheme.dp(this, 8);
        View themeBtn = BulkTheme.circleButton(this, R.drawable.ic_bulk_gear, 34,
            v -> BulkRunHelper.showSettings(this, null, null));
        themeBtn.setLayoutParams(thp);
        bar.addView(themeBtn);
        header.addView(bar);
        View line = new View(this);
        line.setBackground(BulkTheme.hLine(this));
        header.addView(line, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f))));
        root.addView(header);

        // Search field — search icon se khulta/band hota hai
        mPickerSearchRow = new LinearLayout(this);
        mPickerSearchRow.setOrientation(LinearLayout.HORIZONTAL);
        mPickerSearchRow.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 18), 0);
        mPickerSearchRow.setVisibility(View.GONE);
        mPickerSearch = new android.widget.EditText(this);
        mPickerSearch.setHint(BulkStrings.t(this, BulkStrings.SEARCH_PROJECT));
        mPickerSearch.setSingleLine(true);
        mPickerSearch.setTextSize(13);
        mPickerSearch.setTextColor(BulkTheme.textMain(this));
        mPickerSearch.setHintTextColor(BulkTheme.textMuted(this));
        mPickerSearch.setBackground(BulkTheme.pillBg(this));
        mPickerSearch.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 9),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 9));
        mPickerSearchRow.addView(mPickerSearch, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mPickerSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                mPickerQuery = s == null ? "" : s.toString();
                refreshPickerList();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        root.addView(mPickerSearchRow);

        ScrollView scroll = new ScrollView(this);
        mPickerScroll = scroll;
        scroll.setFillViewport(false);
        mPickerList = new LinearLayout(this);
        mPickerList.setOrientation(LinearLayout.VERTICAL);
        mPickerList.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 14));
        scroll.addView(mPickerList);
        // v134: scroll handle (right edge) — lambi project list par
        android.widget.FrameLayout scrollWrap = new android.widget.FrameLayout(this);
        scrollWrap.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrollWrap.addView(scroll);
        // v136: scroll handle yahan (Select Project list) NAHI —
        // sirf Add Wallpapers ki gallery grids me hota hai
        root.addView(scrollWrap);

        refreshPickerList();
        return root;
    }

    private void togglePickerSearch() {
        if (mPickerSearchRow == null) return;
        if (mPickerSearchRow.getVisibility() == View.VISIBLE) {
            mPickerSearchRow.setVisibility(View.GONE);
            if (mPickerSearch != null) mPickerSearch.setText("");
            mPickerQuery = "";
            refreshPickerList();
        } else {
            mPickerSearchRow.setVisibility(View.VISIBLE);
            if (mPickerSearch != null) mPickerSearch.requestFocus();
        }
    }

    private void refreshPickerList() {
        if (mPickerList == null) return;
        mPickerList.removeAllViews();
        // v168: favorites ALAG section, baqi sort ALAG section.
        // Dono ke andar custom (drag) tartib, unknown number
        // tartib se. Saaray designs show hote hain (0 walay bhi).
        List<BulkProjects.ProjectInfo> favorites = new ArrayList<>();
        List<BulkProjects.ProjectInfo> rest = new ArrayList<>();
        splitPickerForDisplay(favorites, rest);
        mFavNumbers.clear();
        mAllNumbers.clear();
        for (BulkProjects.ProjectInfo p : favorites) mFavNumbers.add(p.number);
        for (BulkProjects.ProjectInfo p : rest) mAllNumbers.add(p.number);
        boolean any = false;
        boolean first = true;
        // Pehle wala hi asool: search ke doran section headers
        // gayab, rows seedhi tartib me (star rehta hai, drag band).
        boolean searching = mPickerQuery != null
            && !mPickerQuery.trim().isEmpty();
        if (!favorites.isEmpty()) {
            if (!searching) {
                mPickerList.addView(pickerSectionHeader(true));
                first = false;
            }
            for (BulkProjects.ProjectInfo p : favorites) {
                addPickerRow(p, first);
                first = false;
                any = true;
            }
        }
        if (!rest.isEmpty()) {
            if (!searching) {
                mPickerList.addView(pickerSectionHeader(false));
                first = false;
            }
            for (BulkProjects.ProjectInfo p : rest) {
                addPickerRow(p, first);
                first = false;
                any = true;
            }
        }
        if (!any) {
            TextView none = new TextView(this);
            none.setText(BulkStrings.t(this, BulkStrings.NO_MATCHING));
            none.setTextColor(BulkTheme.textMuted(this));
            none.setTextSize(12.5f);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, BulkTheme.dp(this, 18), 0, 0);
            mPickerList.addView(none);
        }
        BulkFonts.applyToTree(this, mPickerList);
    }

    private void addPickerRow(BulkProjects.ProjectInfo p, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = first ? BulkTheme.dp(this, 4) : BulkTheme.dp(this, 10);
        View row = pickerRow(p);
        row.setTag(p.number);
        mPickerList.addView(row, lp);
    }

    /** Chhoti section row: favorites par sunehra star. */
    private LinearLayout pickerSectionHeader(boolean favoritesSection) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(BulkTheme.dp(this, 4), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 4), BulkTheme.dp(this, 8));
        if (favoritesSection) {
            TextView star = new TextView(this);
            star.setText("\u2665");
            star.setTextSize(13);
            star.setTextColor(0xFFE0245E);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.rightMargin = BulkTheme.dp(this, 6);
            star.setLayoutParams(slp);
            row.addView(star);
        }
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, favoritesSection
            ? BulkStrings.FAVORITES_HEADER : BulkStrings.ALL_DESIGNS_HEADER));
        label.setTextSize(11.5f);
        label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        label.setTextColor(BulkTheme.textMuted(this));
        row.addView(label);
        return row;
    }

    /**
     * Designs ko FAVORITES / ALL groups me baanto — dono ALAG,
     * mix nahi. Bunyad BulkFavorites.applyOrder hai (favorites
     * custom tartib me, baqi custom me, unknown number se).
     * Search filter dono groups par wohi purana lagta hai.
     */
    private void splitPickerForDisplay(
            List<BulkProjects.ProjectInfo> favoritesOut,
            List<BulkProjects.ProjectInfo> restOut) {
        Map<Integer, BulkProjects.ProjectInfo> byNumber = new HashMap<>();
        List<Integer> numbers = new ArrayList<>();
        for (BulkProjects.ProjectInfo p : mProjects) {
            if (p == null || p.number <= 0) continue;
            if (!BulkPreviewSource.matchesQuery(
                    p.displayName(), p.number, mPickerQuery)) continue;
            if (!byNumber.containsKey(p.number)) {
                byNumber.put(p.number, p);
                numbers.add(p.number);
            }
        }
        for (Integer n : BulkFavorites.applyOrder(this, numbers)) {
            BulkProjects.ProjectInfo p = byNumber.get(n);
            if (p == null) continue;
            if (BulkFavorites.isFavorite(this, n)) favoritesOut.add(p);
            else restOut.add(p);
        }
    }

    // ------------------------------------------------------------ v168 picker drag sort

    /**
     * Drag handle touch: row ungli ke sath tairti hai, drop par
     * sirf APNE section ke andar nayi jagah save hoti hai —
     * favorite favorites me, baqi ALL me (star hi section
     * badalta hai). Search ke doran drag band hai.
     */
    private boolean onPickerDragTouch(final View panel, final View grip,
                                      final int number,
                                      android.view.MotionEvent e) {
        if (panel == null || number <= 0) return false;
        if (mPickerQuery != null && !mPickerQuery.trim().isEmpty()) return false;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN: {
                // Scroll ko touch chheen-ne se FORAN roko. Pehle ye
                // sirf 1-second hold ke baad hota tha, is liye halki
                // si harkat par ScrollView drag cancel kar deta tha
                // aur design hilta hi nahi tha.
                if (mPickerScroll != null) {
                    mPickerScroll.requestDisallowInterceptTouchEvent(true);
                }
                mDragPanel = panel;
                mDragGrip = grip;
                if (grip != null) {
                    grip.setBackground(BulkTheme.secondaryBg(this));
                    if (grip instanceof TextView) {
                        ((TextView) grip).setTextColor(BulkTheme.accent(this));
                    }
                }
                mDragNumber = number;
                mDragActive = false;
                mDragStartRawY = e.getRawY();
                mDragLastRawY = e.getRawY();
                mDragLayoutTop = panel.getTop();
                // v169: sirf apne section ke andar drag — section
                // ki tartib or step yahin pakka kar lo
                mDragSection.clear();
                mDragSection.addAll(mFavNumbers.contains(number)
                    ? mFavNumbers : mAllNumbers);
                mDragFromIndex = mDragSection.indexOf(number);
                mDragTargetIndex = mDragFromIndex;
                mDragStep = panel.getHeight() + BulkTheme.dp(this, 10);
                if (mDragFromIndex < 0) {
                    mDragPanel = null;
                    resetPickerDragGrip();
                    if (mPickerScroll != null) {
                        mPickerScroll.requestDisallowInterceptTouchEvent(false);
                    }
                    return false;
                }
                if (mDragSection.size() > 1) {
                    View other = pickerRowForNumber(
                        mDragSection.get(mDragFromIndex == 0 ? 1 : mDragFromIndex - 1));
                    if (other != null) {
                        mDragStep = Math.abs(other.getTop() - panel.getTop());
                    }
                }
                // 1 second hold: tab tak row nahi hilti. Hold pura
                // honay par halki vibration + row uth jati hai, phir
                // ungli ke sath upar/neeche jati hai.
                if (mDragArmRunnable != null) {
                    mDragHandler.removeCallbacks(mDragArmRunnable);
                }
                mDragArmRunnable = () -> {
                    if (mDragPanel != panel) return;
                    mDragActive = true;
                    mDragStartRawY = mDragLastRawY;
                    mDragStartScrollY = mPickerScroll == null
                        ? 0 : mPickerScroll.getScrollY();
                    panel.bringToFront();
                    panel.setAlpha(0.98f);
                    panel.setElevation(BulkTheme.dp(this, 10));
                    panel.setScaleX(1.015f);
                    panel.setScaleY(1.015f);
                    panel.performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS);
                    startPickerDragAutoScroll();
                };
                mDragHandler.postDelayed(mDragArmRunnable, DRAG_HOLD_MS);
                return true;
            }
            case android.view.MotionEvent.ACTION_MOVE: {
                if (mDragPanel != panel || mDragStep <= 0) return false;
                mDragLastRawY = e.getRawY();
                if (!mDragActive) {
                    // Hold pura honay se pehle ungli zyada hil jaye
                    // to drag cancel — scroll/tap galti se drag na bane.
                    if (Math.abs(e.getRawY() - mDragStartRawY)
                            > BulkTheme.dp(this, 12)) {
                        if (mDragArmRunnable != null) {
                            mDragHandler.removeCallbacks(mDragArmRunnable);
                            mDragArmRunnable = null;
                        }
                        mDragPanel = null;
                        mDragFromIndex = -1;
                        mDragTargetIndex = -1;
                        resetPickerDragGrip();
                        if (mPickerScroll != null) {
                            mPickerScroll.requestDisallowInterceptTouchEvent(false);
                        }
                    }
                    return true;
                }
                updatePickerDragPosition();
                return true;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                if (mDragPanel != panel) return false;
                if (mDragArmRunnable != null) {
                    mDragHandler.removeCallbacks(mDragArmRunnable);
                    mDragArmRunnable = null;
                }
                boolean commit = mDragActive
                    && e.getActionMasked()
                    == android.view.MotionEvent.ACTION_UP
                    && mDragTargetIndex != mDragFromIndex;
                mDragActive = false;
                stopPickerDragAutoScroll();
                int from = mDragFromIndex;
                int target = mDragTargetIndex;
                List<Integer> section = new ArrayList<>(mDragSection);
                // Sab rows ki translation saaf, phir tartib save
                for (Integer n : section) {
                    View v = pickerRowForNumber(n);
                    if (v != null) {
                        v.animate().cancel();
                        v.setTranslationY(0f);
                    }
                }
                panel.setAlpha(1f);
                panel.setElevation(0f);
                panel.setScaleX(1f);
                panel.setScaleY(1f);
                resetPickerDragGrip();
                mDragPanel = null;
                mDragFromIndex = -1;
                mDragTargetIndex = -1;
                if (mPickerScroll != null) {
                    mPickerScroll.requestDisallowInterceptTouchEvent(false);
                }
                if (commit) dropPickerDragged(number, section, from, target);
                return true;
            }
            default:
                return false;
        }
    }

    /** Dragged row ko ungli ke neeche rakho, gap target par banao. */
    private void updatePickerDragPosition() {
        if (!mDragActive || mDragPanel == null || mDragStep <= 0
                || mDragFromIndex < 0) return;
        int scrollDelta = mPickerScroll == null ? 0
            : mPickerScroll.getScrollY() - mDragStartScrollY;
        // Section ki had ke andar hi rakho — header ya doosre
        // section par kabhi overlap nahi. Auto-scroll ka farq
        // shamil hai, is liye lambi list me bhi row ungli ke
        // sath rehti hai aur door ki jagah par ja sakti hai.
        float minTy = -mDragFromIndex * mDragStep;
        float maxTy = (mDragSection.size() - 1 - mDragFromIndex)
            * mDragStep;
        float dy = Math.max(minTy, Math.min(maxTy,
            mDragLastRawY - mDragStartRawY + scrollDelta));
        mDragPanel.setTranslationY(dy);
        int target = mDragFromIndex + Math.round(dy / mDragStep);
        target = Math.max(0, Math.min(mDragSection.size() - 1, target));
        if (target != mDragTargetIndex) {
            mDragTargetIndex = target;
            shiftPickerRowsForDrag();
            mDragPanel.performHapticFeedback(
                android.view.HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /**
     * Kinare par ungli rakho to list khud scroll hoti hai —
     * Design 3 ko bohat neeche, masalan Design 6 ke baad ya
     * us se bhi aage, ek hi pakad me rakha ja sakta hai.
     */
    private void startPickerDragAutoScroll() {
        stopPickerDragAutoScroll();
        mDragAutoScrollRunnable = new Runnable() {
            @Override public void run() {
                if (!mDragActive || mPickerScroll == null) return;
                int[] loc = new int[2];
                mPickerScroll.getLocationOnScreen(loc);
                int top = loc[1];
                int bottom = top + mPickerScroll.getHeight();
                int edge = BulkTheme.dp(BulkStageActivity.this, 76);
                int speed = 0;
                if (mDragLastRawY < top + edge) {
                    speed = -Math.max(4, Math.round(
                        (top + edge - mDragLastRawY) / 6f));
                } else if (mDragLastRawY > bottom - edge) {
                    speed = Math.max(4, Math.round(
                        (mDragLastRawY - (bottom - edge)) / 6f));
                }
                if (speed != 0) {
                    int before = mPickerScroll.getScrollY();
                    mPickerScroll.scrollBy(0, speed);
                    if (mPickerScroll.getScrollY() != before) {
                        updatePickerDragPosition();
                    }
                }
                mDragHandler.postDelayed(this, 16L);
            }
        };
        mDragHandler.postDelayed(mDragAutoScrollRunnable, 16L);
    }

    private void stopPickerDragAutoScroll() {
        if (mDragAutoScrollRunnable != null) {
            mDragHandler.removeCallbacks(mDragAutoScrollRunnable);
            mDragAutoScrollRunnable = null;
        }
    }

    private void resetPickerDragGrip() {
        if (mDragGrip != null) {
            mDragGrip.setBackground(BulkTheme.iconBoxBg(this));
            if (mDragGrip instanceof TextView) {
                ((TextView) mDragGrip).setTextColor(BulkTheme.textMuted(this));
            }
            mDragGrip = null;
        }
    }

    /**
     * v169: drag ke doran baqi rows naram animation se hat kar
     * khaali jagah (gap) banati hain — dragged row ungli ke
     * sath, baqi overlap kiye baghair upar/neeche sarakti hain.
     */
    private void shiftPickerRowsForDrag() {
        for (int i = 0; i < mDragSection.size(); i++) {
            if (i == mDragFromIndex) continue;
            View v = pickerRowForNumber(mDragSection.get(i));
            if (v == null) continue;
            float ty = 0f;
            if (mDragFromIndex < mDragTargetIndex
                    && i > mDragFromIndex && i <= mDragTargetIndex) {
                ty = -mDragStep;
            } else if (mDragFromIndex > mDragTargetIndex
                    && i < mDragFromIndex && i >= mDragTargetIndex) {
                ty = mDragStep;
            }
            v.animate().translationY(ty).setDuration(160).start();
        }
    }

    /** Drop: apne section me nayi jagah -> poori tartib save. */
    private void dropPickerDragged(int number, List<Integer> section,
                                   int from, int target) {
        if (section == null || from < 0 || from >= section.size()
                || target < 0 || target >= section.size()) return;
        boolean favSection = mFavNumbers.contains(number);
        List<Integer> moved = BulkFavorites.movedToOrder(section, number, target);
        List<Integer> whole = new ArrayList<>();
        whole.addAll(favSection ? moved : mFavNumbers);
        whole.addAll(favSection ? mAllNumbers : moved);
        for (Integer n : BulkFavorites.customOrder(this)) {
            if (!whole.contains(n)) whole.add(n);
        }
        BulkFavorites.saveCustomOrder(this, whole);
        refreshPickerList();
    }

    private View pickerRowForNumber(int number) {
        if (mPickerList == null) return null;
        for (int i = 0; i < mPickerList.getChildCount(); i++) {
            View child = mPickerList.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof Integer && (Integer) tag == number) return child;
        }
        return null;
    }

    /** Picker ki ek row: DP + naam + count; row tap = select; DP image tap = bara preview popup. */
    private View pickerRow(final BulkProjects.ProjectInfo p) {
        final boolean isSel = p.number == mSelectedNumber;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(isSel ? BulkTheme.glassPanelStrong(this) : BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        row.setClickable(true);

        // v169: preview ke liye side image icon khatam — jo
        // image show ho rahi hai usi par click karke bara
        // preview dekho, pehle ki tarah
        View dp = BulkPreviewUi.dpView(this, p.number, 52);
        dp.setClickable(true);
        dp.setContentDescription("Preview dekho");
        dp.setOnClickListener(v -> BulkPreviewUi.showPopup(this, p, true,
            () -> selectProjectFromPicker(p)));
        row.addView(dp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = BulkTheme.dp(this, 11);
        texts.setLayoutParams(tp);
        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextColor(BulkTheme.textMain(this));
        name.setTextSize(14);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView count = new TextView(this);
        count.setText(BulkStrings.format(this, BulkStrings.WALLPAPERS_COUNT,
            BulkProjects.inputCount(p.number)));
        count.setTextColor(BulkTheme.textMuted(this));
        count.setTextSize(11);
        texts.addView(count);
        row.addView(texts);

        // v168: star (favorite toggle) + drag handle (sort).
        // Star section badalta hai, drag sirf apne section me.
        final boolean fav = BulkFavorites.isFavorite(this, p.number);
        TextView star = new TextView(this);
        star.setText(fav ? "\u2665" : "\u2661");
        // Heart MEDIUM: na bara na chhota (Adnan 2026-12-19).
        // Tap area 38x44 waisa hi, sirf star ka size medium.
        star.setTextSize(18);
        star.setGravity(Gravity.CENTER);
        star.setTextColor(fav ? 0xFFE0245E : BulkTheme.textMuted(this));
        star.setContentDescription(fav ? "Favorite hatayo" : "Favorite karo");
        star.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 38), BulkTheme.dp(this, 44)));
        star.setClickable(true);
        star.setOnClickListener(v -> {
            BulkFavorites.toggle(this, p.number);
            refreshPickerList();
        });
        row.addView(star);

        // Custom move: bara grip pakdo, 1 second hold karo,
        // phir design ko jahan chaho wahan rakho — masalan
        // Design 3 seedha Design 6 ke neeche. Arrow wala
        // ek-qadam tareeka khatam hai.
        boolean searching = mPickerQuery != null
            && !mPickerQuery.trim().isEmpty();
        TextView grip = new TextView(this);
        grip.setText("\u2261");
        grip.setTextSize(23);
        grip.setGravity(Gravity.CENTER);
        grip.setTextColor(BulkTheme.textMuted(this));
        grip.setBackground(BulkTheme.iconBoxBg(this));
        grip.setContentDescription("Design pakad kar jagah badlo");
        grip.setAlpha(searching ? 0.35f : 1f);
        LinearLayout.LayoutParams gripLp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 44), BulkTheme.dp(this, 56));
        gripLp.leftMargin = BulkTheme.dp(this, 4);
        grip.setLayoutParams(gripLp);
        final LinearLayout rowRef = row;
        grip.setOnTouchListener((v, e) ->
            onPickerDragTouch(rowRef, v, p.number, e));
        row.addView(grip);

        row.setOnClickListener(v -> selectProjectFromPicker(p));
        return row;
    }

    // ------------------------------------------------------------ Drop Box (staging)

    private View dropBoxPanel() {
        LinearLayout panel = stepPanel();

        mStagedCount = new TextView(this);
        mStagedCount.setTextSize(11);
        mStagedCount.setTextColor(BulkTheme.textSub(this));
        mStagedCount.setTypeface(android.graphics.Typeface.MONOSPACE);
        LinearLayout dropHeader = headerRow(BulkStrings.t(this, BulkStrings.DROP_BOX), mStagedCount);
        // v133: header par tap = compact <-> full grid toggle
        dropHeader.setClickable(true);
        dropHeader.setOnClickListener(v -> {
            if (mStaged.isEmpty()) return;
            mDropExpanded = !mDropExpanded;
            refreshStagedViews();
        });
        panel.addView(dropHeader);

        // v133: compact preview row — pehli 3 thumbs + "+N View all"
        // tile; tap = poora grid (neeche wala, bilkul purana)
        mDropPreviewRow = new LinearLayout(this);
        mDropPreviewRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prp.topMargin = BulkTheme.dp(this, 10);
        mDropPreviewRow.setLayoutParams(prp);
        mDropPreviewRow.setClickable(true);
        mDropPreviewRow.setOnClickListener(v -> {
            if (mStaged.isEmpty()) return;
            mDropExpanded = true;
            refreshStagedViews();
        });
        panel.addView(mDropPreviewRow);

        // Toolbar (v126, barqarar) — sirf jab staging khaali na ho
        mToolbarNormal = buildToolbarNormal();
        panel.addView(mToolbarNormal);
        mToolbarSelect = buildToolbarSelect();
        panel.addView(mToolbarSelect);

        // Khaali halat: design ka dashed box
        mDropEmpty = new TextView(this);
        mDropEmpty.setText(BulkStrings.t(this, BulkStrings.DROP_BOX_EMPTY));
        mDropEmpty.setTextColor(BulkTheme.textMuted(this));
        mDropEmpty.setTextSize(12);
        mDropEmpty.setGravity(Gravity.CENTER);
        mDropEmpty.setBackground(getResources().getDrawable(R.drawable.bulk_dashed_box));
        mDropEmpty.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 22),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 22));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = BulkTheme.dp(this, 10);
        mDropEmpty.setLayoutParams(ep);
        panel.addView(mDropEmpty);

        mStagedGrid = new GridLayout(this);
        mStagedGrid.setColumnCount(mCols);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = BulkTheme.dp(this, 10);
        mStagedGrid.setLayoutParams(gp);
        panel.addView(mStagedGrid);

        // v134: expanded halat me saaf "View less" control — grid ke
        // neeche, tap par compact halat wapas (header tap bhi toggle
        // karta hai, ye sirf zyada wazeh rasta hai)
        mDropCollapseRow = new LinearLayout(this);
        mDropCollapseRow.setOrientation(LinearLayout.HORIZONTAL);
        mDropCollapseRow.setGravity(Gravity.CENTER);
        mDropCollapseRow.setBackground(BulkTheme.pillBg(this));
        mDropCollapseRow.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 10), BulkTheme.dp(this, 8));
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = BulkTheme.dp(this, 10);
        mDropCollapseRow.setLayoutParams(crp);
        ImageView upIcon = BulkTheme.icon(this, R.drawable.ic_bulk_chevron_up, BulkTheme.accent(this), 13);
        mDropCollapseRow.addView(upIcon);
        TextView lessText = new TextView(this);
        lessText.setText(BulkStrings.t(this, BulkStrings.VIEW_LESS));
        lessText.setTextSize(12);
        lessText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        lessText.setTextColor(BulkTheme.accent(this));
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltp.leftMargin = BulkTheme.dp(this, 5);
        lessText.setLayoutParams(ltp);
        mDropCollapseRow.addView(lessText);
        mDropCollapseRow.setClickable(true);
        mDropCollapseRow.setOnClickListener(v -> {
            mDropExpanded = false;
            refreshStagedViews();
        });
        mDropCollapseRow.setVisibility(View.GONE);
        panel.addView(mDropCollapseRow);
        return panel;
    }

    private LinearLayout toolbarRowBase() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = BulkTheme.dp(this, 10);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout buildToolbarNormal() {
        // v134: 2+2 split — sort + grid LEFT, select + delete RIGHT
        LinearLayout row = toolbarRowBase();
        ImageView sort = toolbarButton(R.drawable.ic_bulk_sort, BulkTheme.textSub(this));
        sort.setOnClickListener(v -> showSortDialog());
        row.addView(sort);
        ImageView grid = toolbarButton(R.drawable.ic_bulk_grid, BulkTheme.textSub(this));
        grid.setOnClickListener(v -> {
            mCols = BulkStaging.nextColumns(mCols);
            persistStage();
            refreshStagedViews();
        });
        row.addView(grid, toolbarBtnLp(8));
        row.addView(new View(this), new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView select = toolbarButton(R.drawable.ic_bulk_select, BulkTheme.textSub(this));
        select.setOnClickListener(v -> setSelectMode(true));
        row.addView(select);
        ImageView clear = toolbarButton(R.drawable.ic_bulk_trash, BulkTheme.danger(this));
        clear.setOnClickListener(v -> confirmClearAll());
        row.addView(clear, toolbarBtnLp(8));
        return row;
    }

    private LinearLayout buildToolbarSelect() {
        LinearLayout row = toolbarRowBase();
        row.setGravity(Gravity.CENTER_VERTICAL);
        mSelectCount = new TextView(this);
        mSelectCount.setTextSize(12);
        mSelectCount.setTextColor(BulkTheme.accent(this));
        mSelectCount.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.addView(mSelectCount);
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout del = new LinearLayout(this);
        del.setOrientation(LinearLayout.HORIZONTAL);
        del.setGravity(Gravity.CENTER);
        del.setBackground(BulkTheme.dangerBg(this));
        del.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 10), BulkTheme.dp(this, 7));
        del.addView(BulkTheme.icon(this, R.drawable.ic_bulk_trash, BulkTheme.danger(this), 13));
        TextView delText = new TextView(this);
        delText.setText(BulkStrings.t(this, BulkStrings.DELETE));
        delText.setTextColor(BulkTheme.danger(this));
        delText.setTextSize(12);
        delText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams dtp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtp.leftMargin = BulkTheme.dp(this, 5);
        delText.setLayoutParams(dtp);
        del.addView(delText);
        del.setOnClickListener(v -> deleteSelected());
        row.addView(del);

        ImageView done = toolbarButton(R.drawable.ic_bulk_check, BulkTheme.accent(this));
        done.setOnClickListener(v -> setSelectMode(false));
        row.addView(done, toolbarBtnLp(8));
        return row;
    }

    private ImageView toolbarButton(int iconRes, int tint) {
        ImageView b = new ImageView(this);
        b.setImageResource(iconRes);
        b.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
        b.setBackground(BulkTheme.circleBg(this));
        b.setPadding(BulkTheme.dp(this, 7), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 7), BulkTheme.dp(this, 7));
        b.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 30), BulkTheme.dp(this, 30)));
        return b;
    }

    private LinearLayout.LayoutParams toolbarBtnLp(int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 30), BulkTheme.dp(this, 30));
        lp.leftMargin = BulkTheme.dp(this, leftDp);
        return lp;
    }

    // ------------------------------------------------------------ staging actions

    private void setSelectMode(boolean on) {
        mSelectMode = on;
        if (on) mDropExpanded = true; // select mode sirf full grid me hota hai
        if (!on) mChecked.clear();
        refreshStagedViews();
    }

    // ------------------------------------------------------------ v133 Drop Box compact

    /**
     * Compact preview row dobara banao — v134: hamesha EK hi shakal:
     * chhoti thumbnails (max 3) + "View all" tile, kul 4 slots;
     * staged kam hon to baqi slots khaali (spacer) rehte hain taake
     * 1 image bhi full-width banner na bane (v133 ki ghalati).
     */
    private void rebuildDropPreview() {
        if (mDropPreviewRow == null) return;
        mDropPreviewRow.removeAllViews();
        int show = Math.min(3, mStaged.size());
        for (int i = 0; i < show; i++) {
            View thumb = buildPreviewThumb(mStaged.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, BulkTheme.dp(this, 60), 1f);
            if (i > 0) lp.leftMargin = BulkTheme.dp(this, 8);
            thumb.setLayoutParams(lp);
            mDropPreviewRow.addView(thumb);
        }
        int remaining = mStaged.size() - show;
        View tile = buildMoreTile(remaining);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            0, BulkTheme.dp(this, 60), 1f);
        tp.leftMargin = BulkTheme.dp(this, 8);
        tile.setLayoutParams(tp);
        mDropPreviewRow.addView(tile);
        for (int s = 0; s < BulkStaging.compactSpacerCount(mStaged.size()); s++) {
            View spacer = new View(this);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                0, BulkTheme.dp(this, 60), 1f);
            sp.leftMargin = BulkTheme.dp(this, 8);
            spacer.setLayoutParams(sp);
            mDropPreviewRow.addView(spacer);
        }
        BulkFonts.applyToTree(this, mDropPreviewRow);
    }

    /** Compact row ki ek thumbnail — v134: tap = bara preview popup
     *  (row ka expand listener is par lagu nahi hota). */
    private View buildPreviewThumb(final BulkStaging.Item item) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(BulkTheme.tileBg(this));
        Bitmap bmp = mThumbs.get(item.uri);
        if (bmp != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setPadding(BulkTheme.dp(this, 3), BulkTheme.dp(this, 3),
                BulkTheme.dp(this, 3), BulkTheme.dp(this, 3));
            box.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_image, BulkTheme.textMuted(this), 18);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(
                BulkTheme.dp(this, 18), BulkTheme.dp(this, 18));
            ip.gravity = Gravity.CENTER;
            iv.setLayoutParams(ip);
            box.addView(iv);
        }
        box.setClickable(true);
        box.setOnClickListener(v -> showStagedPreview(item));
        return box;
    }

    /** "View all" tile — hamesha dikhta hai; "+N" line sirf jab
     *  compact me na dikhne wali images baqi hon. Tap par poora grid
     *  khulta hai (row ka hi listener). */
    private View buildMoreTile(int remaining) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(BulkTheme.tileBg(this));
        if (remaining > 0) {
            TextView plus = new TextView(this);
            plus.setText("+" + remaining);
            plus.setTextSize(15);
            plus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            plus.setTextColor(BulkTheme.accent(this));
            plus.setGravity(Gravity.CENTER);
            tile.addView(plus);
        }
        TextView viewAll = new TextView(this);
        viewAll.setText(BulkStrings.t(this, BulkStrings.VIEW_ALL));
        viewAll.setTextSize(11);
        viewAll.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        viewAll.setTextColor(BulkTheme.textMain(this));
        viewAll.setGravity(Gravity.CENTER);
        tile.addView(viewAll);
        TextView tap = new TextView(this);
        tap.setText(BulkStrings.t(this, BulkStrings.TAP_TO_VIEW));
        tap.setTextSize(9.5f);
        tap.setTextColor(BulkTheme.textMuted(this));
        tap.setGravity(Gravity.CENTER);
        tile.addView(tap);
        return tile;
    }

    private void confirmClearAll() {
        if (mStaged.isEmpty()) return;
        BulkTheme.showConfirm(this, BulkStrings.t(this, BulkStrings.CLEAR_STAGING_TITLE),
            BulkStrings.format(this, BulkStrings.CLEAR_STAGING_MSG, mStaged.size()),
            BulkStrings.t(this, BulkStrings.CLEAR), true, () -> {
                mStaged.clear();
                mChecked.clear();
                mSelectMode = false;
                mThumbs.clear();
                persistStage();
                refreshStagedViews();
            });
    }

    private void deleteSelected() {
        if (mChecked.isEmpty()) return;
        List<BulkStaging.Item> keep = new ArrayList<>();
        for (BulkStaging.Item it : mStaged) {
            if (mChecked.contains(it.uri)) {
                mThumbs.remove(it.uri);
            } else {
                keep.add(it);
            }
        }
        mStaged = keep;
        mChecked.clear();
        mSelectMode = false;
        persistStage();
        refreshStagedViews();
    }

    private void removeStaged(BulkStaging.Item item) {
        mStaged.remove(item);
        mThumbs.remove(item.uri);
        mChecked.remove(item.uri);
        persistStage();
        refreshStagedViews();
    }

    private void showSortDialog() {
        String[] options = {
            BulkStrings.t(this, BulkStrings.SORT_NAME_ASC), BulkStrings.t(this, BulkStrings.SORT_NAME_DESC),
            BulkStrings.t(this, BulkStrings.SORT_DATE_ASC), BulkStrings.t(this, BulkStrings.SORT_DATE_DESC),
            BulkStrings.t(this, BulkStrings.SORT_SIZE_ASC), BulkStrings.t(this, BulkStrings.SORT_SIZE_DESC)};
        BulkTheme.showChoice(this, BulkStrings.t(this, BulkStrings.SORT_TITLE), options, which -> {
            mStaged = BulkStaging.sorted(mStaged, which);
            persistStage();
            refreshStagedViews();
        });
    }

    // ------------------------------------------------------------ staging refresh

    private void refreshStagedViews() {
        if (mStagedGrid == null) return;
        boolean has = !mStaged.isEmpty();
        // v133: compact halat me sirf header + preview row; toolbars
        // or poora grid sirf expanded halat me (bilkul purane jese)
        boolean compact = has && !mDropExpanded;
        mToolbarNormal.setVisibility(has && !compact && !mSelectMode ? View.VISIBLE : View.GONE);
        mToolbarSelect.setVisibility(has && !compact && mSelectMode ? View.VISIBLE : View.GONE);
        mStagedGrid.setVisibility(has && !compact ? View.VISIBLE : View.GONE);
        if (mDropPreviewRow != null) {
            mDropPreviewRow.setVisibility(compact ? View.VISIBLE : View.GONE);
            if (compact) rebuildDropPreview();
        }
        if (mDropCollapseRow != null) {
            mDropCollapseRow.setVisibility(has && !compact ? View.VISIBLE : View.GONE);
        }
        if (mDropEmpty != null) mDropEmpty.setVisibility(has ? View.GONE : View.VISIBLE);
        if (mSelectMode) {
            mSelectCount.setText(BulkStrings.format(this, BulkStrings.SELECTED_COUNT, mChecked.size()));
        }
        mStagedGrid.setColumnCount(mCols);
        mStagedGrid.removeAllViews();
        for (BulkStaging.Item item : mStaged) {
            mStagedGrid.addView(buildTile(item));
        }
        BulkFonts.applyToTree(this, mStagedGrid);
        refreshStates();
    }

    private View buildTile(final BulkStaging.Item item) {
        final boolean checked = mSelectMode && mChecked.contains(item.uri);
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(BulkTheme.tileBg(this, checked));
        tile.setPadding(BulkTheme.dp(this, 6), BulkTheme.dp(this, 6),
            BulkTheme.dp(this, 6), BulkTheme.dp(this, 6));
        int gap = BulkTheme.dp(this, 8);
        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        glp.width = 0;
        glp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        glp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
        tile.setLayoutParams(glp);

        FrameLayout thumbBox = new FrameLayout(this);
        int thumbH = mCols == 2 ? 76 : (mCols == 3 ? 60 : 48);
        thumbBox.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, thumbH)));
        Bitmap bmp = mThumbs.get(item.uri);
        if (bmp != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbBox.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            View ph = new View(this);
            ph.setBackground(BulkTheme.iconBoxBg(this));
            thumbBox.addView(ph, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ImageView iv = BulkTheme.icon(this, R.drawable.ic_bulk_image, BulkTheme.textMuted(this), 18);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(
                BulkTheme.dp(this, 18), BulkTheme.dp(this, 18));
            ip.gravity = Gravity.CENTER;
            iv.setLayoutParams(ip);
            thumbBox.addView(iv);
        }

        // Badge: normal mode = x (remove), select mode = check state
        FrameLayout badge = new FrameLayout(this);
        if (mSelectMode) {
            badge.setBackground(checked
                ? BulkTheme.accentCircleBg(this) : BulkTheme.circleBg(this));
        } else {
            android.graphics.drawable.GradientDrawable gd =
                new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            gd.setColor(0x8C000000);
            badge.setBackground(gd);
        }
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18));
        bp.gravity = Gravity.TOP | Gravity.RIGHT;
        bp.topMargin = BulkTheme.dp(this, 4);
        bp.rightMargin = BulkTheme.dp(this, 4);
        badge.setLayoutParams(bp);
        ImageView badgeIcon;
        if (mSelectMode) {
            badgeIcon = BulkTheme.icon(this, R.drawable.ic_bulk_check,
                checked ? BulkTheme.onAccent(this) : BulkTheme.textMuted(this), 10);
        } else {
            badgeIcon = BulkTheme.icon(this, R.drawable.ic_bulk_close, 0xFFFFFFFF, 10);
        }
        FrameLayout.LayoutParams bip = new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 10), BulkTheme.dp(this, 10));
        bip.gravity = Gravity.CENTER;
        badgeIcon.setLayoutParams(bip);
        badge.addView(badgeIcon);
        thumbBox.addView(badge);
        tile.addView(thumbBox);

        TextView name = new TextView(this);
        name.setText(item.name);
        name.setTextSize(9.5f);
        name.setTextColor(BulkTheme.textMain(this));
        name.setTypeface(android.graphics.Typeface.MONOSPACE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = BulkTheme.dp(this, 4);
        name.setLayoutParams(np);
        tile.addView(name);

        if (mSelectMode) {
            tile.setOnClickListener(v -> {
                if (mChecked.contains(item.uri)) mChecked.remove(item.uri);
                else mChecked.add(item.uri);
                refreshStagedViews();
            });
        } else {
            badge.setOnClickListener(v -> removeStaged(item));
            // v134: thumbnail tap = bara preview popup (× remove
            // badge apni jagah alag rehta hai)
            thumbBox.setClickable(true);
            thumbBox.setOnClickListener(v -> showStagedPreview(item));
        }
        return tile;
    }

    /**
     * v134 — staged image ka bara preview popup: poori image +
     * filename + Close. Select Project wale preview popup ki hi
     * design zubaan (modalPanel), image URI se baray size par
     * decode hoti hai.
     */
    private void showStagedPreview(final BulkStaging.Item item) {
        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this, item.name, dialog);
        final ImageView big = new ImageView(this);
        // v134 (owner ki pakki hidayat, preview pvB2_popup): image
        // POORI asal aspect par — fit-center, KABHI crop nahi.
        // Portrait (9:16) par card khud lamba ho jata hai; chaudi/
        // square image width par fit hoti hai. Unchai screen ke
        // 78% par capped hai taake popup screen se bahar na jaye.
        big.setScaleType(ImageView.ScaleType.FIT_CENTER);
        big.setAdjustViewBounds(true);
        big.setMaxHeight((int) (getResources().getDisplayMetrics().heightPixels * 0.78f));
        big.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Bitmap cached = mThumbs.get(item.uri);
        if (cached != null) big.setImageBitmap(cached);
        panel.addView(big);
        TextView close = BulkTheme.primaryButton(this, BulkStrings.t(this, BulkStrings.CLOSE),
            v -> dialog.dismiss());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = BulkTheme.dp(this, 12);
        close.setLayoutParams(cp);
        panel.addView(close);
        BulkTheme.showPanelDialog(this, panel);
        new Thread(() -> {
            Bitmap bmp = BulkProjects.isVideoFile(item.name)
                ? decodeVideoFrame(Uri.parse(item.uri), 1024)
                : decodeUriThumb(Uri.parse(item.uri), 1024);
            if (bmp != null) runOnUiThread(() -> big.setImageBitmap(bmp));
        }).start();
    }

    private void loadStagedThumbs() {
        final int gen = ++mThumbGen;
        final List<BulkStaging.Item> snapshot = new ArrayList<>(mStaged);
        new Thread(() -> {
            for (BulkStaging.Item item : snapshot) {
                if (mThumbs.containsKey(item.uri)) continue;
                // v166: staged video ka thumb us ke frame se banta hai
                Bitmap bmp = BulkProjects.isVideoFile(item.name)
                    ? decodeVideoFrame(Uri.parse(item.uri), 256)
                    : decodeUriThumb(Uri.parse(item.uri), 256);
                if (bmp != null) {
                    mThumbs.put(item.uri, bmp);
                    runOnUiThread(() -> {
                        if (gen == mThumbGen) refreshStagedViews();
                    });
                }
            }
        }).start();
    }

    /**
     * v166: staged video ka frame thumbnail (Drop Box tile + bara
     * preview). API 29+ loadThumbnail, warna retriever ka pehla
     * frame. Fail ho to null — placeholder icon dikh jata hai.
     */
    private Bitmap decodeVideoFrame(Uri uri, int reqSize) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                return getContentResolver().loadThumbnail(uri,
                    new android.util.Size(reqSize, reqSize), null);
            }
        } catch (Exception ignored) {
            // neeche retriever wala rasta try hoga
        }
        android.media.MediaMetadataRetriever retriever =
            new android.media.MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, uri);
            Bitmap frame = retriever.getFrameAtTime(0);
            if (frame == null) return null;
            int w = frame.getWidth();
            int h = frame.getHeight();
            if (w <= reqSize && h <= reqSize) return frame;
            float scale = (float) reqSize / Math.max(w, h);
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

    private Bitmap decodeUriThumb(Uri uri, int reqSize) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, reqSize);
            in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
            in.close();
            // v158: EXIF orientation — picker wala hi loader
            // hisaab (BulkExif); staged thumbnails + bare
            // preview me bhi photo seedhi dikhe
            if (bmp != null) {
                InputStream exifIn = getContentResolver().openInputStream(uri);
                if (exifIn != null) {
                    int orientation = BulkExif.orientationOf(exifIn);
                    exifIn.close();
                    bmp = BulkExif.applyOrientation(bmp, orientation);
                }
            }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private static int sampleSize(int w, int h, int req) {
        int s = 1;
        while (w / (s * 2) >= req && h / (s * 2) >= req) s *= 2;
        return s;
    }

    // ------------------------------------------------------------ Bottom bar — commit / run

    private View bottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(BulkTheme.glassPanelStrong(this));
        bar.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));

        mUnlockHint = new TextView(this);
        mUnlockHint.setTextSize(11);
        mUnlockHint.setTextColor(BulkTheme.textMuted(this));
        mUnlockHint.setGravity(Gravity.CENTER);
        bar.addView(mUnlockHint);

        mStep3Count = new TextView(this);
        mStep3Count.setVisibility(View.GONE);
        bar.addView(mStep3Count);

        mStep3Buttons = new LinearLayout(this);
        mStep3Buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = BulkTheme.dp(this, 10);
        mStep3Buttons.setLayoutParams(bp);

        mAddBtn = BulkTheme.secondaryButton(this, BulkStrings.t(this, BulkStrings.ADD), null);
        mAddBtn.setLayoutParams(new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mAddBtn.setOnClickListener(v -> startCommit(false));
        mStep3Buttons.addView(mAddBtn);

        mRunBtn = BulkTheme.primaryButton(this, BulkStrings.t(this, BulkStrings.RUN_NOW), null);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rp.leftMargin = BulkTheme.dp(this, 10);
        mRunBtn.setLayoutParams(rp);
        mRunBtn.setOnClickListener(v -> startCommit(true));
        mStep3Buttons.addView(mRunBtn);
        bar.addView(mStep3Buttons);

        mStep3Progress = new LinearLayout(this);
        mStep3Progress.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = BulkTheme.dp(this, 10);
        mStep3Progress.setLayoutParams(pp);
        mStep3Progress.setVisibility(View.GONE);
        mProgressLabel = new TextView(this);
        mProgressLabel.setTextSize(12);
        mProgressLabel.setTextColor(BulkTheme.textSub(this));
        mStep3Progress.addView(mProgressLabel);
        mProgressBar = BulkTheme.progressTrack(this);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 4));
        pbp.topMargin = BulkTheme.dp(this, 6);
        mProgressBar.setLayoutParams(pbp);
        mStep3Progress.addView(mProgressBar);
        bar.addView(mStep3Progress);
        return bar;
    }

    /** Lock halat: commit/run sirf project + staged images ke sath. */
    private void refreshStates() {
        // v130: staging KHAALI ho to sirf pick pill row — bara khaali
        // box (Step 1 + Drop Box panels) or locked bottom bar nahi.
        // Pehli image stage hote hi sab wapas VISIBLE.
        boolean stageEmpty = mStaged.isEmpty();
        if (mLinkView != null) mLinkView.setVisibility(stageEmpty ? View.GONE : View.VISIBLE);
        if (mStep1View != null) mStep1View.setVisibility(stageEmpty ? View.GONE : View.VISIBLE);
        // Live pill sirf video walay project select honay par
        if (mLivePillView != null) mLivePillView.setVisibility(
            mSelectedNumber > 0 && BulkProjects.isVideoProject(mSelectedNumber)
                ? View.VISIBLE : View.GONE);
        if (mDropBoxView != null) mDropBoxView.setVisibility(stageEmpty ? View.GONE : View.VISIBLE);
        if (mBottomBarView != null) mBottomBarView.setVisibility(stageEmpty ? View.GONE : View.VISIBLE);
        BulkProjects.ProjectInfo sel = selectedProject();
        boolean hasProject = sel != null;
        if (mStep1Status != null) {
            mStep1Status.setText(BulkStrings.t(this, hasProject ? BulkStrings.UNLOCKED : BulkStrings.REQUIRED));
            mStep1Status.setTextColor(hasProject ? BulkTheme.accent(this) : BulkTheme.textMuted(this));
            mStep1Status.setTypeface(android.graphics.Typeface.DEFAULT,
                hasProject ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        // v132: spinner ki jagah select row ka background selection
        // ke hisab se (strong border = project select hai)
        refreshProjectRow();
        if (mStagedCount != null) {
            mStagedCount.setText(BulkStrings.format(this, BulkStrings.SELECTED_COUNT, mStaged.size()));
        }
        if (mStep3Count != null) {
            mStep3Count.setText(BulkStrings.format(this, BulkStrings.WALLPAPERS_COUNT, mStaged.size()));
        }
        if (mAddBtn != null) {
            boolean canCommit = BulkStaging.canCommit(mSelectedNumber, mStaged.size()) && !mCopying;
            boolean canRun = BulkStaging.canRun(mSelectedNumber, mStaged.size(),
                sel != null && sel.workCmd != null) && !mCopying;
            mStep3Buttons.setAlpha((canCommit || canRun) ? 1f : 0.4f);
            mAddBtn.setEnabled(canCommit);
            mAddBtn.setAlpha(canCommit ? 1f : 0.4f);
            mRunBtn.setEnabled(canRun);
            mRunBtn.setAlpha(canRun ? 1f : 0.4f);
            // Design: locked halat me lock icon + wajah (hint)
            setLockIcon(mAddBtn, !canCommit);
            setLockIcon(mRunBtn, !canRun);
            if (mUnlockHint != null) {
                if (!hasProject) {
                    mUnlockHint.setText(BulkStrings.t(this, BulkStrings.UNLOCK_SELECT_PROJECT));
                    mUnlockHint.setVisibility(View.VISIBLE);
                } else if (mStaged.isEmpty()) {
                    mUnlockHint.setText(BulkStrings.t(this, BulkStrings.UNLOCK_ADD_IMAGES));
                    mUnlockHint.setVisibility(View.VISIBLE);
                } else {
                    mUnlockHint.setVisibility(View.GONE);
                }
            }
        }
    }

    private void setLockIcon(TextView btn, boolean locked) {
        if (locked) {
            btn.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_bulk_lock, 0, 0, 0);
            btn.setCompoundDrawablePadding(BulkTheme.dp(this, 6));
        } else {
            btn.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0);
        }
    }

    private void setProgressUi(boolean active, String label, int pct) {
        if (mStep3Progress == null) return;
        mStep3Progress.setVisibility(active ? View.VISIBLE : View.GONE);
        mStep3Buttons.setVisibility(active ? View.GONE : View.VISIBLE);
        if (active) {
            mProgressLabel.setText(label);
            BulkTheme.setProgress(mProgressBar, pct);
        }
    }

    private void startCommit(final boolean runNow) {
        final BulkProjects.ProjectInfo sel = selectedProject();
        if (sel == null || sel.number <= 0) return;
        if (!BulkStaging.canCommit(sel.number, mStaged.size())) return;
        if (runNow && sel.workCmd == null) return;
        final List<BulkStaging.Item> todo = new ArrayList<>(mStaged);
        final Set<String> moveSnapshot = new HashSet<>(mMoveUris);
        final File destDir = BulkProjects.wallpapersDir(sel.number);
        mCopying = true;
        refreshStates();
        setProgressUi(true, BulkStrings.t(this, runNow ? BulkStrings.RENDERING : BulkStrings.ADDING), 0);

        new Thread(() -> {
            final CopyResult result = copyStaged(todo, destDir, pct ->
                runOnUiThread(() -> BulkTheme.setProgress(mProgressBar, pct)));
            runOnUiThread(() -> {
                mCopying = false;
                setProgressUi(false, "", 0);
                Set<String> failedSet = new HashSet<>(result.failedUris);
                if (result.copied > 0) {
                    // Sirf copy hue items staging se saaf — fail hue (or copy ke
                    // doran add hue naye) items mehfooz rehte hain
                    List<BulkStaging.Item> keep = new ArrayList<>();
                    for (BulkStaging.Item it : mStaged) {
                        boolean inTodo = BulkStaging.containsUri(todo, it.uri);
                        if (inTodo && !failedSet.contains(it.uri)) continue; // copied
                        keep.add(it);
                    }
                    mStaged = keep;
                    persistStage();
                }
                // v130 MOVE: copy VERIFY hue + move-intent wale items ke
                // originals delete-queue me (asal delete processPendingDeletes
                // karegi — fail hue item ka original kabhi queue nahi hota)
                List<Uri> moveDelete = new ArrayList<>();
                for (BulkStaging.Item it : todo) {
                    if (!failedSet.contains(it.uri) && moveSnapshot.contains(it.uri)) {
                        moveDelete.add(Uri.parse(it.uri));
                    }
                }
                if (!moveDelete.isEmpty()) queuePendingDeletes(moveDelete);
                refreshStagedViews();
                if (result.copied == 0) {
                    BulkTheme.showToast(BulkStageActivity.this, "Copy fail ho gaya.");
                    return;
                }
                String msg = BulkStrings.format(BulkStageActivity.this,
                        BulkStrings.ADDED_TOAST, result.copied, sel.displayName())
                    + (result.failed > 0 ? BulkStrings.format(BulkStageActivity.this,
                        BulkStrings.FAIL_SUFFIX, result.failed) : "");
                BulkTheme.showToast(BulkStageActivity.this, msg);
                BulkLog.add(msg); // v129: Home live-log card ke liye
                if (runNow) {
                    // v157 (owner ka hukm: "pehle ye popup aye,
                    // delete kry phr run kry agr move wla hy tu"):
                    // pehle pending deletes mukammal, PHIR run.
                    // v127–v156 me ye step yahan SKIP hota tha —
                    // run foran shuru, activity band, or deletes
                    // kabhi hote hi nahi thay (owner ke phone par
                    // 4 items Pending me atke rahe, koi popup
                    // kabhi nahi aya — yahi asal defect tha).
                    // Ab run ka intezar mRunNowProject me rehta
                    // hai; finishDeleteOriginals use shuru karegi
                    // (delete kamyab / cancel / fail — har surat
                    // me run aage barhta hai).
                    mRunNowProject = sel;
                    if (mDeletingOriginals) {
                        // Pichla delete flow chal raha hai — is
                        // commit ke naye items us flow me nahi
                        // hain; wo khatam hote hi pehle in ka
                        // reprocess hoga, phir run.
                        mReprocessAfterFinish = true;
                    } else {
                        processPendingDeletes();
                        if (!mDeletingOriginals) {
                            // Delete karne ko kuch nahi — seedha run
                            mRunNowProject = null;
                            BulkRunHelper.startRunAfterGate(
                                BulkStageActivity.this, sel, () -> finish());
                        }
                    }
                } else {
                    processPendingDeletes();
                }
            });
        }).start();
    }

    private interface ProgressCb { void onProgress(int pct); }

    private static final class CopyResult {
        int copied;
        int failed;
        final List<String> failedUris = new ArrayList<>();
    }

    /** Staged images ko picker order me copy karo; har file +1s mtime step. */
    private CopyResult copyStaged(List<BulkStaging.Item> items, File destDir, ProgressCb cb) {
        CopyResult result = new CopyResult();
        if (!destDir.exists()) destDir.mkdirs();
        ContentResolver cr = getContentResolver();
        long anchor = System.currentTimeMillis() / 1000L;
        long step = 0;
        int total = Math.max(1, items.size());
        for (BulkStaging.Item item : items) {
            Uri uri = Uri.parse(item.uri);
            String rawName = item.name != null && !item.name.isEmpty()
                ? item.name : displayName(cr, uri);
            File dest = uniqueFile(destDir, sanitizeFileName(rawName));
            boolean ok = copyUri(cr, uri, dest);
            if (ok && (!dest.exists() || dest.length() == 0)) {
                // v130: copy VERIFY — dest mojood + khaali na ho, warna
                // fail gino (Move wala original isi verify par delete hota hai)
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                ok = false;
            }
            if (ok) {
                result.copied++;
                //noinspection ResultOfMethodCallIgnored
                dest.setLastModified((anchor + step) * 1000L);
                step++;
            } else {
                result.failed++;
                result.failedUris.add(item.uri);
            }
            if (cb != null) cb.onProgress((result.copied + result.failed) * 100 / total);
        }
        return result;
    }

    private String sanitizeFileName(String name) {
        String n = name == null ? "" : name;
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        n = n.trim();
        return n.isEmpty() ? "image.jpg" : n;
    }

    private String displayName(ContentResolver cr, Uri uri) {
        Cursor c = null;
        try {
            c = cr.query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = c.getString(idx);
                    if (name != null && !name.isEmpty()) return name;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        String seg = uri.getLastPathSegment();
        return seg != null ? seg : "image.jpg";
    }

    private File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        int i = 1;
        while (true) {
            f = new File(dir, base + "_" + i + ext);
            if (!f.exists()) return f;
            i++;
        }
    }

    private boolean copyUri(ContentResolver cr, Uri uri, File dest) {
        InputStream in = null;
        OutputStream out = null;
        try {
            in = cr.openInputStream(uri);
            if (in == null) return false;
            out = new FileOutputStream(dest);
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            out.flush();
            return true;
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Copy fail " + uri + ": " + e);
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }
    }

    // ------------------------------------------------------------ v130 MOVE — originals delete

    /**
     * Copy verify hue move items ko DURABLE pending list
     * (BulkPendingDeletes) me daalo — process alag se hota
     * hai. Ye list ka ek hi writer hai: sirf copy-verify
     * hue move originals hi yahan ate hain.
     */
    private void queuePendingDeletes(List<Uri> uris) {
        List<String> strs = new ArrayList<>();
        for (Uri u : uris) strs.add(u.toString());
        BulkPendingDeletes.addAll(this, strs);
    }

    /**
     * Pending list ke move-originals ka asal delete. Ek
     * dafa me ek hi process (in-memory mDeletingOriginals
     * flag hi dohri launch ki hifazat hai).
     *
     * v156: list process shuru hone par pehle se SAAF
     * NAHI hoti — har item apne asal delete ke kamyab
     * hone par hi list se nikalta hai. Jo reh jaye
     * (fail / popup cancel / app band) wahi Pending
     * rehta hai or More Settings / Home badge par
     * dikhta hai; copy project me pehle se mehfooz hai.
     */
    private void processPendingDeletes() {
        if (mDeletingOriginals || mCopying) return;
        Set<String> pending = BulkPendingDeletes.load(this);
        if (pending.isEmpty()) return;
        List<Uri> uris = new ArrayList<>();
        for (String s : pending) uris.add(Uri.parse(s));
        mDeletingOriginals = true;
        mPendingDeleteCount = uris.size();
        mDeletedSoFar = 0;
        deleteOriginals(uris);
    }

    /**
     * v156: Move Delete setting (BulkMoveDelete) ka order.
     *
     * POPUP mode ya storage access na ho to seedha purana
     * (pre-v133) rasta — deleteOriginalsLegacy.
     *
     * AUTO (default): har original par —
     *  1. asal path PEHLE nikalo (delete ke baad row gayab
     *     ho jati hai, path phir nahi milta);
     *  2. MediaStore delete ki EK koshish: file + gallery
     *     record ek sath, usi waqt khatam. Pehli
     *     SecurityException ke baad baqi files par ye
     *     koshish dobara nahi hoti (seedha step 3);
     *  3. fallback: seedha File.delete + reh gayi gallery
     *     entry DATA se delete + scan (purana order);
     *  4. jis file ka FILE phir bhi na hate, sirf wohi
     *     aakhir me EK batch popup (legacy machinery).
     * Har step har file par EK hi dafa — koi retry loop
     * nahi, move kabhi atak nahi sakta. Queue/commit ka
     * design barqarar: delete sirf copy-verify hue items
     * par, pending list prefs me process shuru hone tak.
     */
    private void deleteOriginals(final List<Uri> uris) {
        mDeleteRunMode = BulkMoveDelete.currentMode(this);
        mDeleteViaMs = 0;
        mDeleteViaDirect = 0;
        if (BulkMoveDelete.isPopup(mDeleteRunMode)
            || !BulkStorageAccess.hasAccess(this)) {
            deleteOriginalsLegacy(uris);
            return;
        }
        new Thread(() -> {
            int viaMs = 0, viaDirect = 0;
            Uri firstMsUri = null;
            boolean msBlocked = false;
            List<Uri> popupUris = new ArrayList<>();
            List<String> doneStrings = new ArrayList<>();
            for (Uri u : uris) {
                String path = resolveMediaPath(u);
                boolean done = false;
                if (BulkMoveDelete.shouldTryMediaStore(msBlocked)) {
                    int msResult;
                    try {
                        msResult = getContentResolver().delete(u, null, null) > 0
                            ? BulkMoveDelete.MS_OK : BulkMoveDelete.MS_ZERO;
                    } catch (SecurityException se) {
                        // RecoverableSecurityException bhi isi
                        // ki subclass hai — dono yahi pakre jate
                        msResult = BulkMoveDelete.MS_SECURITY;
                    } catch (Exception e) {
                        msResult = BulkMoveDelete.MS_ERROR;
                    }
                    int route = BulkMoveDelete.routeForMsResult(msResult);
                    if (route == BulkMoveDelete.ROUTE_DONE) {
                        viaMs++;
                        done = true;
                        doneStrings.add(u.toString());
                        if (firstMsUri == null) firstMsUri = u;
                        // Record ke sath file bhi gayi hoti
                        // hai — phir bhi reh gayi ho to saaf
                        if (path != null) {
                            try {
                                File f = new File(path);
                                if (f.exists()) f.delete();
                            } catch (Exception ignored) {}
                        }
                    } else if (route == BulkMoveDelete.ROUTE_FALLBACK_BLOCK) {
                        msBlocked = true;
                    }
                }
                if (!done) {
                    if (tryDirectDeleteWithRow(path)) {
                        viaDirect++;
                        doneStrings.add(u.toString());
                    } else {
                        popupUris.add(u);
                    }
                }
            }
            // Kamyab hue items pending list se abhi nikaal
            // do — app yahan band bhi ho jaye to list asal
            // halat hi dikhayegi (popup wale abhi rehte hain)
            if (!doneStrings.isEmpty()) {
                BulkPendingDeletes.removeAll(BulkStageActivity.this, doneStrings);
            }
            final int fMs = viaMs, fDirect = viaDirect;
            final List<Uri> fPopup = popupUris;
            if (firstMsUri != null) scheduleRowRecheck(firstMsUri);
            runOnUiThread(() -> {
                mDeleteViaMs = fMs;
                mDeleteViaDirect = fDirect;
                mDeletedSoFar = fMs + fDirect;
                if (fPopup.isEmpty()) {
                    finishDeleteOriginals(mDeletedSoFar);
                } else {
                    deleteOriginalsLegacy(fPopup);
                }
            });
        }).start();
    }

    /**
     * v156 AUTO fallback (step 3): seedha File.delete, phir
     * MediaStore ki reh gayi entry DATA se delete, aakhir
     * me scan (jaisa aaj hota hai). Kamyabi tab hi jab
     * file asal me gayab ho jaye.
     */
    private boolean tryDirectDeleteWithRow(String path) {
        if (!BulkStorageAccess.shouldDeleteDirectly(true, path)) return false;
        try {
            File f = new File(path);
            if (f.exists() && (!f.delete() || f.exists())) return false;
            try {
                getContentResolver().delete(
                    MediaStore.Files.getContentUri("external"),
                    MediaStore.MediaColumns.DATA + "=?",
                    new String[]{path});
            } catch (Exception ignored) {}
            android.media.MediaScannerConnection.scanFile(this,
                new String[]{path}, null, null);
            return !f.exists();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * v156 saboot: MediaStore raste se delete hui pehli
     * file ka gallery record ~30 second baad dobara check
     * — record gayab = system theek chal raha hai; record
     * mojood magar file gayab = gallery app ki apni cache
     * ki deri (app ke control se bahir). Sirf BulkLog —
     * flow par koi asar nahi, har ghalti khamoshi se.
     */
    private void scheduleRowRecheck(final Uri uri) {
        new Thread(() -> {
            try {
                Thread.sleep(30000);
            } catch (Exception ignored) {}
            try {
                Cursor c = getContentResolver().query(uri,
                    new String[]{MediaStore.Images.Media._ID}, null, null, null);
                boolean present = false;
                if (c != null) {
                    present = c.moveToFirst();
                    c.close();
                }
                BulkLog.add(present
                    ? "Move check: gallery record 30s baad bhi hai — gallery cache ki deri"
                    : "Move check: gallery record 30s ke andar saaf");
            } catch (Exception ignored) {}
        }).start();
    }

    /** Seedha File.delete — kamyabi tab hi jab file asal me gayab ho jaye. */
    private boolean tryDirectDelete(Uri uri) {
        String path = resolveMediaPath(uri);
        if (!BulkStorageAccess.shouldDeleteDirectly(true, path)) return false;
        try {
            File f = new File(path);
            if (!f.exists()) {
                // Asal file pehle se gayab — original khatam hi hai;
                // MediaStore ki purani entry rescan se saaf ho jayegi
                android.media.MediaScannerConnection.scanFile(this,
                    new String[]{path}, null, null);
                return true;
            }
            if (!f.delete() || f.exists()) return false;
            android.media.MediaScannerConnection.scanFile(this,
                new String[]{path}, null, null);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** MediaStore DATA column se asal file path (na mile to null). */
    private String resolveMediaPath(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                new String[]{MediaStore.Images.Media.DATA}, null, null, null);
            if (c == null || !c.moveToFirst()) return null;
            String path = c.getString(0);
            return (path == null || path.isEmpty()) ? null : path;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.close();
        }
    }

    /** Purana rasta (v132 tak ka): API 30+ par EK system dialog, warna per-item delete/consent. */
    private void deleteOriginalsLegacy(final List<Uri> uris) {
        final int baseDeleted = mDeletedSoFar;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                // Poore batch ke liye EK system confirmation dialog
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                // v156: result OK aye to yehi batch pending
                // list se nikalega (cancel par rehta hai)
                mBatchUris = uris;
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE, null, 0, 0, 0);
                return;
            } catch (Exception e) {
                mBatchUris = null;
                Logger.logError(LOG_TAG, "Delete request nahi bana, seedha rasta: " + e);
            }
        }
        new Thread(() -> {
            int deleted = 0;
            List<ConsentItem> consent = new ArrayList<>();
            List<String> doneStrings = new ArrayList<>();
            for (Uri u : uris) {
                try {
                    if (getContentResolver().delete(u, null, null) > 0) {
                        deleted++;
                        doneStrings.add(u.toString());
                        continue;
                    }
                    if (deleteFileFallback(u)) {
                        deleted++;
                        doneStrings.add(u.toString());
                        continue;
                    }
                } catch (RecoverableSecurityException rse) {
                    // API 29: is item ke liye user ki razamandi chahiye
                    consent.add(new ConsentItem(u, rse));
                    continue;
                } catch (Exception e) {
                    Logger.logError(LOG_TAG, "Original delete fail " + u + ": " + e);
                    continue;
                }
                Logger.logError(LOG_TAG, "Original delete nahi hua: " + u);
            }
            // v156: kamyab hue items pending list se nikaal do
            if (!doneStrings.isEmpty()) {
                BulkPendingDeletes.removeAll(BulkStageActivity.this, doneStrings);
            }
            final int fDeleted = deleted;
            final List<ConsentItem> fConsent = consent;
            runOnUiThread(() -> {
                mDeletedSoFar = baseDeleted + fDeleted;
                if (!fConsent.isEmpty()) {
                    mConsentQueue = new ArrayList<>(fConsent);
                    launchNextConsent();
                } else {
                    finishDeleteOriginals(baseDeleted + fDeleted);
                }
            });
        }).start();
    }

    /** MediaStore delete 0 rows de to asal file (All-Files-Access se) hata kar rescan. */
    private boolean deleteFileFallback(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                new String[]{MediaStore.Images.Media.DATA}, null, null, null);
            if (c == null || !c.moveToFirst()) return false;
            String path = c.getString(0);
            if (path == null || path.isEmpty()) return false;
            File f = new File(path);
            if (!f.exists() || !f.delete()) return false;
            android.media.MediaScannerConnection.scanFile(this,
                new String[]{path}, null, null);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.close();
        }
    }

    /** API 29 consent queue: ek item ki razamandi, phir delete, phir agli. */
    private void launchNextConsent() {
        if (mConsentQueue == null || mConsentQueue.isEmpty()) {
            mConsentQueue = null;
            finishDeleteOriginals(mDeletedSoFar);
            return;
        }
        ConsentItem item = mConsentQueue.get(0);
        try {
            IntentSender sender = item.error.getUserAction().getActionIntent().getIntentSender();
            startIntentSenderForResult(sender, REQ_DELETE, null, 0, 0, 0);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Consent nahi khula " + item.uri + ": " + e);
            mConsentQueue.remove(0);
            launchNextConsent();
        }
    }

    private void onDeleteRequestResult(int resultCode) {
        if (mConsentQueue != null && !mConsentQueue.isEmpty()) {
            // API 29 wala rasta: sirf pehle item ki razamandi thi
            final ConsentItem item = mConsentQueue.remove(0);
            if (resultCode != RESULT_OK) {
                mConsentQueue = null;
                finishDeleteOriginals(mDeletedSoFar);
                return;
            }
            new Thread(() -> {
                boolean ok = false;
                try {
                    ok = getContentResolver().delete(item.uri, null, null) > 0
                        || deleteFileFallback(item.uri);
                } catch (Exception ignored) {}
                if (ok) {
                    mDeletedSoFar++;
                    // v156: kamyab item pending list se nikaal do
                    List<String> one = new ArrayList<>();
                    one.add(item.uri.toString());
                    BulkPendingDeletes.removeAll(BulkStageActivity.this, one);
                }
                runOnUiThread(this::launchNextConsent);
            }).start();
            return;
        }
        // API 30+ batch request: OK = poora batch delete ho gaya
        if (resultCode == RESULT_OK && mBatchUris != null) {
            // v156: batch ke items pending list se nikaal do
            // (cancel par list me rehte hain — Pending)
            List<String> strs = new ArrayList<>();
            for (Uri u : mBatchUris) strs.add(u.toString());
            BulkPendingDeletes.removeAll(this, strs);
        }
        finishDeleteOriginals(resultCode == RESULT_OK ? mPendingDeleteCount : mDeletedSoFar);
    }

    private void finishDeleteOriginals(int deleted) {
        mDeletingOriginals = false;
        mConsentQueue = null;
        mBatchUris = null;
        // v156 saboot: is run me kis raste se kitne delete
        // hue (popup wala hissa = kul − store − direct)
        int viaPopup = Math.max(0, deleted - mDeleteViaMs - mDeleteViaDirect);
        int failed = Math.max(0, mPendingDeleteCount - deleted);
        BulkLog.add(BulkMoveDelete.runSummary(mDeleteRunMode,
            mDeleteViaMs, mDeleteViaDirect, viaPopup, failed));
        if (deleted > 0) {
            String msg = BulkStrings.format(this, BulkStrings.MOVED_ORIGINALS_TOAST, deleted);
            BulkTheme.showToast(this, msg);
            BulkLog.add(msg);
        }
        // v157: koi run is delete ke khatam hone ka intezar
        // kar raha ho (is screen ka Run Now, ya dusri screen
        // se aya pre-run gate) to ab use shuru karo. Delete
        // kamyab ho, user ne popup cancel kiya ho ya kuch
        // items fail hue hon — run KABHI nahi rukta; jo
        // items reh gaye wo Pending me rehte hain.
        if (mReprocessAfterFinish) {
            mReprocessAfterFinish = false;
            processPendingDeletes();
            if (mDeletingOriginals) return; // naya flow — us ka finish aage barhayega
        }
        if (mRunNowProject != null) {
            BulkProjects.ProjectInfo p = mRunNowProject;
            mRunNowProject = null;
            BulkRunHelper.startRunAfterGate(this, p, () -> finish());
            return;
        }
        continueGate();
    }

    /**
     * v157: pre-run gate ka dusra hissa — delete flow
     * khatam (ya karne ko kuch tha hi nahi) to intezar
     * wala run ab shuru karo or ye host screen band karo.
     * Project list me na mile (beech me remove ho gaya
     * ho) to sirf band — run ka koi rasta hi nahi bacha.
     * Ek dafa se zyada kabhi nahi chalta (mGateContinued).
     */
    private void continueGate() {
        if (mGateProject <= 0 || mGateContinued) return;
        mGateContinued = true;
        BulkProjects.ProjectInfo target = null;
        for (BulkProjects.ProjectInfo p : mProjects) {
            if (p.number == mGateProject) { target = p; break; }
        }
        BulkLog.add(BulkRunGate.gateDoneLine(BulkPendingDeletes.countNow(this)));
        if (target == null) {
            finish();
            return;
        }
        if (mGateTerminal) {
            BulkRunHelper.startInTerminalAfterGate(this, target, "process",
                () -> finish());
        } else {
            BulkRunHelper.startRunAfterGate(this, target, () -> finish());
        }
    }

}
