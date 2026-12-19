package com.termux.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.R;
import com.termux.shared.logger.Logger;

/**
 * Termux Mod — Home (v125). App ki front screen (LAUNCHER), approved
 * design ki native shakal: top bar (drawer + theme toggle), hero,
 * wave, 4 glass pill rows — Add Wallpapers / Projects / New Project
 * (ZIP) / Terminal — footer badge + credits + waves, or left sidebar
 * drawer. Projects ki list ab alag screen (BulkProjectsActivity) par hai.
 *
 * Pehli setup mukammal na ho to ye screen TermuxActivity ki taraf bhej
 * deti hai (wahan bootstrap + packages setup v123 ki tarah chalta hai);
 * setup ke baad app khud yahin wapas le ata hai.
 */
public class BulkDashboardActivity extends Activity {

    private static final String LOG_TAG = "BulkDashboard";

    /** TermuxActivity ko diya jane wala extra: ye command terminal me chalao. */
    public static final String EXTRA_RUN_COMMAND = "bulk_run_command";
    /** TermuxActivity ko diya jane wala extra: setup ke baad dashboard khol do. */
    public static final String EXTRA_OPEN_DASHBOARD_AFTER_SETUP = "bulk_open_dashboard_after_setup";

    private boolean mRoutedToSetup = false;
    private boolean mRoutedToPermissions = false;
    private View mScrim;
    private View mDrawer;
    private int mDrawerWidth;
    private boolean mDrawerOpen = false;

    // v129: Home ke hero card par live logs (BulkLog) — har second taaza
    private LinearLayout mLogBox;
    private String mLogCache;
    private View mProgressFill;
    private android.animation.ObjectAnimator mLogPulse;
    private final android.os.Handler mLogHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mLogTicker = new Runnable() {
        @Override public void run() {
            refreshLogCard();
            refreshPendingBadge();
            mLogHandler.postDelayed(this, 1000);
        }
    };

    // v156: Home ke top-right par Pending Delete badge icon —
    // sirf jab pending list khali na ho; tap par wahi Pending
    // popup (BulkPendingUi). Is ki zindagi sirf list hai: popup
    // band karne se gayab nahi hota, list khali hone par hota
    // hai; restart ke baad bhi persisted list se wapas banta hai.
    private FrameLayout mPendingBadge;
    private TextView mPendingBadgeText;

    // v129: storage permission ghayab ho to design popup — ek "missing
    // episode" me ek dafa (process ke andar); access milte hi reset,
    // taake agli kami par phir samne aye. App band karke kholne par
    // (naya process) phir dikhta hai — permission na ho to har start par.
    private static boolean sPermPopupShown = false;
    private boolean mPermPopupOpen = false;

    // v135: App Lock gate (Control Panel) — process me ek dafa
    private boolean mLockGateOpen = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BulkRunSettings.videoSwitch(this);
        // v144: fresh install par saved settings khud wapas (sidebar
        // Backup) — UI banne se pehle, taake naam/theme/font wapas
        // wali halat me hi lagu hon. Flag/file ki shart helper me hai.
        BulkSettingsBackup.autoRestoreIfNeeded(this);
        // v158: Control Panel password ki ek-dafa migration
        // (owner ka hukm — password ab 0000); flag lag jane ke
        // baad ye call hamesha no-op hai
        BulkPanelSettings.applyPasswordMigrationV158(this);
        // v161: Scan Waqfa / Time Mode khatam (owner ka hukm) —
        // .scan_waqfa / .time_mode markers ab app kahin nahi likhta.
        setTitle(BulkPanelSettings.appName(this));

        if (!BulkMockupSetup.isSetupDone()) {
            // Setup baqi hai — terminal ki taraf bhejo; setup ke baad wapas yahin ana hai.
            mRoutedToSetup = true;
            try {
                Intent intent = new Intent(this, TermuxActivity.class);
                intent.putExtra(EXTRA_OPEN_DASHBOARD_AFTER_SETUP, true);
                startActivity(intent);
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Setup ke liye TermuxActivity nahi khula: " + e.getMessage());
                Toast.makeText(this, "Terminal nahi khul saka.", Toast.LENGTH_LONG).show();
            }
            finish();
            return;
        }

        if (!BulkMockupSetup.isFirstRunPermissionsDone(this)) {
            // v126: setup ho chuki lekin pehli-dafa wali permission chain
            // abhi user ke samne nahi ayi — dashboard se PEHLE wahi screen.
            // Chain mukammal (ya skip) hone par Permissions screen khud
            // dashboard kholti hai; ye gate har start par yehi tartib
            // pakki karta hai.
            mRoutedToPermissions = true;
            try {
                Intent intent = new Intent(this, BulkPermissionsActivity.class);
                intent.putExtra("first_run", true);
                startActivity(intent);
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Permissions ke liye route nahi ho saka: " + e.getMessage());
                mRoutedToPermissions = false; // dashboard hi dikha do
                return;
            }
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mRoutedToSetup) return;
        if (mRoutedToPermissions) return;
        if (!BulkMockupSetup.isSetupDone()) return; // setup abhi chal raha hoga
        // v135: App Lock ON ho or is process me abhi unlock na hua ho
        // to pehle password gate — dashboard ka kuch nahi banta.
        if (BulkPanelSettings.appLockEnabled(this) && !BulkPanelSettings.sAppUnlocked) {
            showAppLockGate();
            return;
        }
        // Duplicates expiry — dashboard khulne par TTL guzri copies saaf
        new Thread(() -> BulkDuplicatesStore.runExpiry(this)).start();
        buildUi();
        // v129: live-log card ka ticker + ghayab permission ka design popup
        mLogHandler.removeCallbacks(mLogTicker);
        mLogHandler.post(mLogTicker);
        maybeShowPermissionPopup();
        // v156: Home badge — persisted pending list se refresh
        // (restart ke baad bhi); pehle ghosts prune
        BulkPendingUi.pruneGhosts(this, this::refreshPendingBadge);
        refreshPendingBadge();
        // App ke andar wale projects: jo folder na ho, peeche lag jata hai
        BulkProjectBundles.installInBackground(this, () -> runOnUiThread(() -> {
            if (!isFinishing() && !mDrawerOpen) buildUi();
        }));
        // v132: manual-move drop folders — TermuxMod/Project N folders
        // ensure + un se wallpapers auto-import (peeche, UI roke baghair)
        new Thread(() -> {
            int moved = BulkDropFolders.syncNow(this);
            if (moved > 0) runOnUiThread(() -> {
                if (!isFinishing() && !mDrawerOpen) buildUi();
            });
        }).start();
        // v136: ENGINE ka $HOME shift + drop folders ki pehli
        // setup — BulkHomeMigration ka ek pass (har project sirf
        // ek dafa, drop setup bhi ek dafa). Storage access ho tab
        // hi chalta hai; pehli dafa kuch shift/setup ho to EK
        // design-style summary. Is ke baad shared storage par
        // sirf TermuxMod/Project N folders rehte hain or app koi
        // folder khud dobara nahi banati. v133/v134 wali shifts
        // (BulkMigration / BulkMigrationBack) RETIRED hain —
        // kabhi nahi chaltin.
        new Thread(() -> {
            if (!BulkStorageAccess.hasAccess(this)) return;
            BulkHomeMigration.Result r = BulkHomeMigration.runFirstRunPass(this);
            if (r.moved > 0 || r.dropCreated > 0) runOnUiThread(() -> {
                if (!isFinishing() && !mDrawerOpen) buildUi();
            });
            if (r.anyWork() && !BulkHomeMigration.isSummaryShown(this)) {
                BulkHomeMigration.markSummaryShown(this);
                final int fMoved = r.moved;
                final int fImages = r.images;
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    BulkTheme.showConfirm(this,
                        BulkStrings.t(this, BulkStrings.HOMEMIG_TITLE),
                        BulkStrings.format(this, BulkStrings.HOMEMIG_MSG, fMoved, fImages),
                        BulkStrings.t(this, BulkStrings.OK), false, null);
                });
            }
        }).start();
    }

    @Override
    protected void onPause() {
        mLogHandler.removeCallbacks(mLogTicker);
        stopLogPulse();
        super.onPause();
    }

    /**
     * v135 — App Lock gate: themed password popup (Control Panel wala
     * hi password). Cancel nahi hota; durust password par unlock flag
     * set karke activity recreate — aam onResume flow phir khud chalta
     * hai. Ghalat par error text, entry nahi.
     */
    private void showAppLockGate() {
        if (mLockGateOpen || isFinishing()) return;
        mLockGateOpen = true;
        // Peeche kuch nazar na aye — khaali themed background
        View blank = new View(this);
        blank.setBackgroundColor(BulkTheme.appBg(this));
        setContentView(blank);

        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.CONTROL_PANEL), dialog);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        TextView hint = new TextView(this);
        hint.setText(BulkStrings.t(this, BulkStrings.CP_ENTER_PASSWORD));
        hint.setTextSize(12.5f);
        hint.setTextColor(BulkTheme.textSub(this));
        panel.addView(hint);

        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint(BulkStrings.t(this, BulkStrings.CP_PASSWORD));
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setTextColor(BulkTheme.textMain(this));
        input.setHintTextColor(BulkTheme.textMuted(this));
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setBackground(BulkTheme.pillBg(this));
        input.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.setMargins(0, BulkTheme.dp(this, 10), 0, 0);
        input.setLayoutParams(inLp);
        panel.addView(input);

        final TextView error = new TextView(this);
        error.setTextSize(12);
        error.setTextColor(BulkTheme.danger(this));
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams erLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        erLp.setMargins(0, BulkTheme.dp(this, 8), 0, 0);
        error.setLayoutParams(erLp);
        panel.addView(error);

        TextView unlock = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.CP_UNLOCK), null);
        LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unLp.setMargins(0, BulkTheme.dp(this, 14), 0, 0);
        unlock.setLayoutParams(unLp);
        unlock.setOnClickListener(v -> {
            if (BulkPanelSettings.verifyPassword(this, input.getText().toString())) {
                BulkPanelSettings.sAppUnlocked = true;
                mLockGateOpen = false;
                dialog.dismiss();
                recreate();
            } else {
                error.setText(BulkStrings.t(this, BulkStrings.CP_WRONG_PASSWORD));
                error.setVisibility(View.VISIBLE);
            }
        });
        panel.addView(unlock);
        // X se band karne par bhi gate wapas — unlock baghair entry nahi
        dialog.setOnDismissListener(d -> {
            if (!BulkPanelSettings.sAppUnlocked && BulkPanelSettings.appLockEnabled(this)) {
                mLockGateOpen = false;
                showAppLockGate();
            }
        });
        BulkTheme.showPanelDialog(this, panel);
    }

    /**
     * v156: Home badge ko pending list ki halat par taza karo —
     * count > 0 ho to icon + count badge, warna poora GONE.
     * Popup band karna isay NAHI hatata; sirf list ka khali
     * hona (kamyab delete ya ghost-prune) hatata hai.
     */
    private void refreshPendingBadge() {
        if (mPendingBadge == null || mPendingBadgeText == null) return;
        int count = BulkPendingDeletes.countNow(this);
        if (count <= 0) {
            mPendingBadge.setVisibility(View.GONE);
            return;
        }
        mPendingBadgeText.setText(count > 99 ? "99+" : String.valueOf(count));
        mPendingBadge.setVisibility(View.VISIBLE);
    }

    /** Hero card ki log lines taaza karo (BulkLog ki aakhri ~6 lines). */
    private void refreshLogCard() {
        if (mLogBox == null) return;
        // v133: run ke dauraan bhi taaza hota hai — status line ki
        // progress bar card me live tick hoti rehti hai (console
        // loader wala asar, neeche renderLogEntries). Rebuild sirf
        // tab jab text badla ho (ticker har second ata hai).
        String text = BulkLog.tailText(6, BulkStrings.t(this, BulkStrings.LOG_IDLE));
        if (!text.equals(mLogCache)) {
            renderLogEntries();
        }
    }

    /**
     * v133 — Log card ki styled entries banao: aakhri 6 buffer lines
     * + status line, har line BulkLogStyle.parse se apni shakal
     * (rang / pill / progress bar) leti hai. Entries neeche anchor
     * hoti hain (spacer uper); card ki unchai se barh jayen to sab
     * se purani entry uper se trim ho jati hai — nayi line hamesha
     * neeche dikhti hai, koi line chhupti nahi jab tak jagah ho.
     */
    private void renderLogEntries() {
        if (mLogBox == null) return;
        stopLogPulse();
        mLogCache = BulkLog.tailText(6, BulkStrings.t(this, BulkStrings.LOG_IDLE));
        mLogBox.removeAllViews();
        java.util.List<String> lines = BulkLog.lines();
        java.util.List<String> tail = new java.util.ArrayList<>();
        for (int i = Math.max(0, lines.size() - 6); i < lines.size(); i++) tail.add(lines.get(i));
        String status = BulkLog.status();
        if (status != null) tail.add(status);
        if (tail.isEmpty()) tail.add(BulkStrings.t(this, BulkStrings.LOG_IDLE));

        View spacer = new View(this);
        mLogBox.addView(spacer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        java.util.List<View> blocks = new java.util.ArrayList<>();
        for (int i = 0; i < tail.size(); i++) {
            View block = buildLogEntry(BulkLogStyle.parse(tail.get(i)), i > 0);
            blocks.add(block);
            mLogBox.addView(block, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        trimLogEntries(blocks);
        if (mProgressFill != null) startLogPulse();
    }

    /** Card ki unchai se zyada ho to purani entries uper se hatao. */
    private void trimLogEntries(java.util.List<View> blocks) {
        int width = mLogBox.getWidth() > 0 ? mLogBox.getWidth() : BulkTheme.dp(this, 100);
        int avail = mLogBox.getHeight() > 0 ? mLogBox.getHeight() : BulkTheme.dp(this, 84);
        int wSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST);
        int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int total = 0;
        for (View b : blocks) {
            b.measure(wSpec, hSpec);
            total += b.getMeasuredHeight();
        }
        while (total > avail && blocks.size() > 1) {
            View old = blocks.remove(0);
            total -= old.getMeasuredHeight();
            mLogBox.removeView(old);
        }
        // sab se pehle block ki divider (uper wali) ab zaroori nahi
        if (!blocks.isEmpty()) {
            View div = blocks.get(0).findViewWithTag("logdiv");
            if (div != null) div.setVisibility(View.GONE);
        }
    }

    private void stopLogPulse() {
        if (mLogPulse != null) {
            mLogPulse.cancel();
            mLogPulse = null;
        }
        mProgressFill = null;
    }

    /** Chalti run ki bar par console-loader pulse (halki, sirf alpha). */
    private void startLogPulse() {
        if (mProgressFill == null) return;
        mLogPulse = android.animation.ObjectAnimator.ofFloat(mProgressFill, "alpha", 0.35f, 1f);
        mLogPulse.setDuration(620);
        mLogPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        mLogPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        mLogPulse.start();
    }

    // ------------------------------------------------------------ log entry builders

    private TextView logTv(float sp, boolean mono) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        if (mono) t.setTypeface(Typeface.MONOSPACE);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private void span(SpannableStringBuilder sb, String s, int color, boolean bold) {
        if (s == null || s.isEmpty()) return;
        int start = sb.length();
        sb.append(s);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) {
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private TextView pillTv(String text, int bg, int fg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(6);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(bg);
        g.setCornerRadius(BulkTheme.dp(this, 999));
        t.setBackground(g);
        t.setPadding(BulkTheme.dp(this, 5), BulkTheme.dp(this, 1),
            BulkTheme.dp(this, 5), BulkTheme.dp(this, 1));
        return t;
    }

    /** Slim gradient progress bar + dayein taraf bold green count. */
    private LinearLayout logBarRow(BulkLogStyle.Parsed p, boolean liveEntry, boolean showTime) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, BulkTheme.dp(this, 2), 0, 0);
        row.setLayoutParams(rowLp);

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setShape(GradientDrawable.RECTANGLE);
        trackBg.setColor(BulkLogStyle.BAR_TRACK);
        trackBg.setCornerRadius(BulkTheme.dp(this, 999));
        track.setBackground(trackBg);
        row.addView(track, new LinearLayout.LayoutParams(0, BulkTheme.dp(this, 3), 1));

        View fill = new View(this);
        GradientDrawable fillBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{BulkLogStyle.BAR_START, BulkLogStyle.BAR_END});
        fillBg.setCornerRadius(BulkTheme.dp(this, 999));
        fill.setBackground(fillBg);
        int cur = Math.max(0, p.cur);
        int tot = Math.max(1, p.total);
        if (cur > tot) cur = tot;
        track.addView(fill, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, cur <= 0 ? 0.001f : cur));
        View rest = new View(this);
        track.addView(rest, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0.001f, tot - cur)));
        if (liveEntry) mProgressFill = fill;

        TextView count = logTv(8, false);
        count.setText(p.countText);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextColor(BulkLogStyle.COLOR_GREEN);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(BulkTheme.dp(this, 5), 0, 0, 0);
        count.setLayoutParams(cLp);
        row.addView(count);

        if (showTime && p.timeText != null) {
            TextView tm = logTv(8, true);
            tm.setText(" • " + p.timeText);
            tm.setTextColor(BulkLogStyle.COLOR_SUB);
            row.addView(tm);
        }
        return row;
    }

    /** Ek parsed line ki poori entry (block) — uper hairline divider
     *  ke sath jab ye pehli entry na ho. */
    private View buildLogEntry(BulkLogStyle.Parsed p, boolean withDivider) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        if (withDivider) {
            View div = new View(this);
            div.setTag("logdiv");
            div.setBackgroundColor(BulkLogStyle.COLOR_DIVIDER);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f)));
            dLp.setMargins(0, BulkTheme.dp(this, 3), 0, BulkTheme.dp(this, 3));
            div.setLayoutParams(dLp);
            block.addView(div);
        }
        switch (p.kind) {
            case RUN_DONE:
            case RUN_FAIL: {
                boolean done = p.kind == BulkLogStyle.Kind.RUN_DONE;
                // v134 layout (BulkLogStyle.entryLayout): BAR pehli
                // line, HEAD darmiyan, pill wali SUB line sab se
                // aakhir — lines ke beech saaf faasla, koi overlap nahi
                for (BulkLogStyle.LinePart part : BulkLogStyle.entryLayout(p)) {
                    switch (part) {
                        case BAR: {
                            block.addView(logBarRow(p, false, false));
                            break;
                        }
                        case HEAD: {
                            LinearLayout head = new LinearLayout(this);
                            head.setOrientation(LinearLayout.HORIZONTAL);
                            head.setGravity(Gravity.CENTER_VERTICAL);
                            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                            if (p.hasProgress()) hLp.topMargin = BulkTheme.dp(this, 3);
                            head.setLayoutParams(hLp);
                            if (p.stamp != null) {
                                TextView st = logTv(8.5f, true);
                                st.setText(p.stamp + "  ");
                                st.setTextColor(BulkLogStyle.COLOR_STAMP);
                                head.addView(st);
                            }
                            TextView mark = logTv(8.5f, false);
                            mark.setText(done ? "✔ " : "✖ ");
                            mark.setTypeface(Typeface.DEFAULT_BOLD);
                            mark.setTextColor(done ? BulkLogStyle.COLOR_GREEN : BulkLogStyle.COLOR_RED);
                            head.addView(mark);
                            TextView proj = logTv(8.5f, false);
                            proj.setText(p.project);
                            proj.setTypeface(Typeface.DEFAULT_BOLD);
                            proj.setTextColor(BulkLogStyle.COLOR_PROJECT);
                            head.addView(proj);
                            block.addView(head);
                            break;
                        }
                        case SUB_WITH_PILL: {
                            LinearLayout subRow = new LinearLayout(this);
                            subRow.setOrientation(LinearLayout.HORIZONTAL);
                            subRow.setGravity(Gravity.CENTER_VERTICAL);
                            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                            sLp.topMargin = BulkTheme.dp(this, 2);
                            subRow.setLayoutParams(sLp);
                            TextView sub = logTv(8.5f, true);
                            sub.setText(p.mainText + (p.timeText != null ? " • " + p.timeText : ""));
                            sub.setTextColor(BulkLogStyle.COLOR_SUB);
                            subRow.addView(sub, new LinearLayout.LayoutParams(0,
                                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                            subRow.addView(pillTv(p.pill,
                                done ? BulkLogStyle.COLOR_DONE_BG : BulkLogStyle.COLOR_FAIL_BG,
                                BulkLogStyle.COLOR_PILL_TEXT));
                            block.addView(subRow);
                            break;
                        }
                    }
                }
                break;
            }
            case RUN_PROGRESS: {
                TextView proj = logTv(8.5f, false);
                proj.setText(p.project);
                proj.setTypeface(Typeface.DEFAULT_BOLD);
                proj.setTextColor(BulkLogStyle.COLOR_PROJECT);
                block.addView(proj);
                if (p.hasProgress()) block.addView(logBarRow(p, true, true));
                break;
            }
            case RUN_START: {
                TextView t = logTv(8.5f, true);
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (p.stamp != null) span(sb, p.stamp + "  ", BulkLogStyle.COLOR_STAMP, false);
                span(sb, "▶ ", BulkLogStyle.COLOR_GREEN, true);
                span(sb, p.project, BulkLogStyle.COLOR_PROJECT, true);
                span(sb, " — " + p.mainText, BulkLogStyle.COLOR_TEXT, false);
                t.setText(sb);
                block.addView(t);
                break;
            }
            case MOVED: {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                if (p.stamp != null) {
                    TextView st = logTv(8.5f, true);
                    st.setText(p.stamp + "  ");
                    st.setTextColor(BulkLogStyle.COLOR_STAMP);
                    row.addView(st);
                }
                TextView body = logTv(8.5f, true);
                SpannableStringBuilder sb = new SpannableStringBuilder();
                span(sb, p.countText, BulkLogStyle.COLOR_GREEN, true);
                span(sb, " " + p.mainText, BulkLogStyle.COLOR_TEXT, false);
                body.setText(sb);
                row.addView(body, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView pill = pillTv(p.pill, BulkLogStyle.COLOR_MOVED_BG,
                    BulkLogStyle.COLOR_MOVED_TEXT);
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pLp.setMargins(BulkTheme.dp(this, 5), BulkTheme.dp(this, 1), 0, 0);
                pill.setLayoutParams(pLp);
                row.addView(pill);
                block.addView(row);
                break;
            }
            default: { // PLAIN — poori line default gehri rang me
                TextView t = logTv(8.5f, true);
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (p.stamp != null) span(sb, p.stamp + "  ", BulkLogStyle.COLOR_STAMP, false);
                span(sb, p.mainText, BulkLogStyle.COLOR_TEXT, false);
                t.setText(sb);
                block.addView(t);
                break;
            }
        }
        return block;
    }

    /**
     * v129 — DEFECT 2 (dusra hissa): required (storage) permission
     * ghayab ho to DESIGN-style popup lazmi samne aye — upgrade ke baad
     * bhi, sirf pehli install par nahi (v128 me first-run flag pehle
     * se set hone ki wajah se popup kabhi ata hi nahi tha). Button
     * Permissions screen ko first-run mode me kholta hai taake asal
     * system grant wali chain wahan se samne aye.
     */
    private void maybeShowPermissionPopup() {
        boolean has;
        try {
            has = BulkStorageAccess.hasAccess(this);
        } catch (Exception e) {
            has = true; // check fail ho to user ko roko mat
        }
        if (has) {
            sPermPopupShown = false;
            return;
        }
        if (sPermPopupShown || mPermPopupOpen) return;
        sPermPopupShown = true;

        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.PERM_POPUP_TITLE), dialog);
        TextView msg = new TextView(this);
        msg.setText(BulkStrings.t(this, BulkStrings.PERM_POPUP_MSG));
        msg.setTextColor(BulkTheme.textSub(this));
        msg.setTextSize(12.5f);
        msg.setLineSpacing(0, 1.35f);
        panel.addView(msg);

        TextView permBtn = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.PERMISSIONS), v -> {
                dialog.dismiss();
                try {
                    Intent intent = new Intent(this, BulkPermissionsActivity.class);
                    intent.putExtra("first_run", true);
                    startActivity(intent);
                } catch (Exception ignored) {}
            });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = BulkTheme.dp(this, 14);
        permBtn.setLayoutParams(pp);
        panel.addView(permBtn);

        TextView closeBtn = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.CLOSE), v -> dialog.dismiss());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = BulkTheme.dp(this, 8);
        closeBtn.setLayoutParams(cp);
        panel.addView(closeBtn);

        dialog.setOnDismissListener(d -> mPermPopupOpen = false);
        mPermPopupOpen = true;
        BulkTheme.showPanelDialog(this, panel);
    }

    // ------------------------------------------------------------ UI

    private void buildUi() {
        BulkTheme.applyWindow(this);
        mDrawerOpen = false;
        int dp = BulkTheme.dp(this, 1);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BulkTheme.appBg(this));

        BulkWaveView rays = new BulkWaveView(this, BulkWaveView.MODE_RAYS);
        frame.addView(rays, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- main column (scroll sirf chhoti screens par kaam ayega)
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        // Top utility bar: drawer button (left) + theme toggle (right)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 14), BulkTheme.dp(this, 20), BulkTheme.dp(this, 4));
        topBar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_menu, 34, v -> openDrawer()));
        topBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        // Language option (v126) — theme button ke sath; English default,
        // Roman Urdu select karne par tamam labels badal jate hain.
        topBar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_language, 34, v -> showLanguageChooser()));
        View langGap = new View(this);
        langGap.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 10), 1));
        topBar.addView(langGap);
        int themeIcon = BulkTheme.isLight(this) ? R.drawable.ic_bulk_moon : R.drawable.ic_bulk_sun;
        topBar.addView(BulkTheme.circleButton(this, themeIcon, 34, v -> {
            // v133: toggle ki jagah Themes popup (baqi screens jesa)
            BulkTheme.showThemesPopup(this);
        }));
        // v156: Pending Delete badge — top-right kone me EK
        // chhota trash icon + count badge; pending list khali
        // ho to poora GONE (jagah bhi nahi leta). Tap par wahi
        // Pending popup jo More Settings ki row kholti hai.
        mPendingBadge = new FrameLayout(this);
        LinearLayout.LayoutParams pendingBadgeLp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 34), BulkTheme.dp(this, 34));
        pendingBadgeLp.leftMargin = BulkTheme.dp(this, 10);
        mPendingBadge.setLayoutParams(pendingBadgeLp);
        View badgeBtn = BulkTheme.circleButton(this, R.drawable.ic_bulk_trash, 34,
            v -> BulkPendingUi.showPendingPopup(this));
        badgeBtn.setLayoutParams(new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 34), BulkTheme.dp(this, 34)));
        mPendingBadge.addView(badgeBtn);
        mPendingBadgeText = new TextView(this);
        mPendingBadgeText.setTextSize(9.5f);
        mPendingBadgeText.setTypeface(Typeface.DEFAULT_BOLD);
        mPendingBadgeText.setTextColor(0xFFFFFFFF);
        mPendingBadgeText.setGravity(Gravity.CENTER);
        GradientDrawable pendingBadgeBg = new GradientDrawable();
        pendingBadgeBg.setShape(GradientDrawable.OVAL);
        pendingBadgeBg.setColor(BulkTheme.danger(this));
        mPendingBadgeText.setBackground(pendingBadgeBg);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
            BulkTheme.dp(this, 17), BulkTheme.dp(this, 17));
        blp.gravity = Gravity.TOP | Gravity.END;
        mPendingBadgeText.setLayoutParams(blp);
        mPendingBadge.addView(mPendingBadgeText);
        mPendingBadge.setVisibility(View.GONE);
        mPendingBadge.setOnClickListener(v -> BulkPendingUi.showPendingPopup(this));
        topBar.addView(mPendingBadge);
        refreshPendingBadge();
        column.addView(topBar);

        // Hero
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setClipChildren(false);
        hero.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 4), BulkTheme.dp(this, 20), 0);

        LinearLayout heroLeft = new LinearLayout(this);
        heroLeft.setOrientation(LinearLayout.VERTICAL);
        heroLeft.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        // v135: Control Panel se custom logo laga ho to wahi, warna
        // pehle wala monitor icon (design bilkul waisa hi)
        // v164: v163 wala preset photo logo hero se khatam — owner ko
        // home screen par photo logo nahi chahiye tha; sirf title ka
        // naam selection ko follow karta hai, icon wapas purana
        // themed line icon hi hai.
        android.graphics.Bitmap customLogo = BulkPanelSettings.loadLogo(this);
        if (customLogo != null) {
            android.widget.ImageView logoIv = new android.widget.ImageView(this);
            logoIv.setImageBitmap(customLogo);
            logoIv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            logoIv.setBackground(BulkTheme.roundedBg(this, BulkTheme.accentSoft(this), 12, BulkTheme.accentBorder(this), 1));
            logoIv.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 42), BulkTheme.dp(this, 42)));
            heroLeft.addView(logoIv);
        } else {
            android.widget.ImageView monitor = BulkTheme.icon(this, R.drawable.ic_bulk_monitor, BulkTheme.accent(this), 42);
            monitor.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 42), BulkTheme.dp(this, 37)));
            heroLeft.addView(monitor);
        }

        TextView title = new TextView(this);
        title.setText(twoToneTitle());
        title.setTextSize(27);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(0, BulkTheme.dp(this, 6), 0, 0);
        title.setLayoutParams(titleLp);
        heroLeft.addView(title);

        TextView subtitle = new TextView(this);
        // v135: slogan Control Panel ki Home Slogan setting se
        subtitle.setText(BulkPanelSettings.slogan(this));
        subtitle.setTextSize(11.5f);
        subtitle.setTypeface(medium());
        subtitle.setTextColor(BulkTheme.textSub(this));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.setMargins(0, BulkTheme.dp(this, 6), 0, 0);
        subtitle.setLayoutParams(subLp);
        heroLeft.addView(subtitle);

        View accentBar = new View(this);
        accentBar.setBackground(BulkTheme.accentBarBg(this));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(BulkTheme.dp(this, 96), BulkTheme.dp(this, 2));
        barLp.setMargins(0, BulkTheme.dp(this, 8), 0, 0);
        accentBar.setLayoutParams(barLp);
        heroLeft.addView(accentBar);
        hero.addView(heroLeft);

        // 3D tilted terminal card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(BulkTheme.heroCardBg(this));
        card.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10), BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(BulkTheme.dp(this, 124), BulkTheme.dp(this, 126));
        card.setLayoutParams(cardLp);
        card.setRotationY(-14f);
        card.setRotationX(4f);
        card.setCameraDistance(12000f);

        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(BulkTheme.textMuted(this));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(BulkTheme.dp(this, 6), BulkTheme.dp(this, 6));
            if (i > 0) dlp.setMargins(BulkTheme.dp(this, 6), 0, 0, 0);
            dot.setLayoutParams(dlp);
            dots.addView(dot);
        }
        card.addView(dots);
        // v129: sajawati "$_" ki jagah LIVE LOGS (owner: "TV ki tarah") —
        // BulkLog ki aakhri ~6 lines, nayi line sab se neeche (gravity
        // BOTTOM = auto-scroll wali shakal). Card ka size/position
        // design wala hi hai; ticker onResume me har second taaza karta hai.
        // v133: styled entries wala box — card ka design/size/border
        // bilkul waisa hi; lines renderLogEntries() se banti hain.
        mLogBox = new LinearLayout(this);
        mLogBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        logLp.setMargins(0, BulkTheme.dp(this, 6), 0, BulkTheme.dp(this, 6));
        mLogBox.setLayoutParams(logLp);
        card.addView(mLogBox);
        mLogCache = null;
        renderLogEntries();
        View cardBar = new View(this);
        GradientDrawable cardBarBg = new GradientDrawable();
        cardBarBg.setColor(BulkTheme.accentSoft(this));
        cardBarBg.setCornerRadius(BulkTheme.dp(this, 999));
        cardBar.setBackground(cardBarBg);
        card.addView(cardBar, new LinearLayout.LayoutParams(BulkTheme.dp(this, 36), BulkTheme.dp(this, 4)));
        hero.addView(card);
        column.addView(hero);

        // Wave divider
        BulkWaveView wave = new BulkWaveView(this, BulkWaveView.MODE_HERO_WAVE);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 32));
        waveLp.setMargins(0, -BulkTheme.dp(this, 8), 0, 0);
        wave.setLayoutParams(waveLp);
        column.addView(wave);

        // Pill rows (v166 final tartib): Add Wallpapers / Run /
        // Delete / Preview Ready Assets / Terminal (Terminal
        // hamesha LAST). Delete row purani Projects row hi hai —
        // sirf label/icon badla, kaam wahi Designs list. All
        // Designs Home par NAHI hai — sidebar drawer me hai.
        // v135: tartib + show/hide Control Panel ki Home Rows setting
        // se — default yahi tartib hai.
        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.VERTICAL);
        pills.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 6), BulkTheme.dp(this, 20), 0);
        java.util.List<String> homeRows = BulkPanelSettings.visibleRows(
            BulkPanelSettings.homeOrder(this), BulkPanelSettings.homeHidden(this));
        boolean firstPill = true;
        for (String rowId : homeRows) {
            LinearLayout p;
            switch (rowId) {
                case BulkPanelSettings.ROW_RUN:
                    p = pill(R.drawable.ic_bulk_play, BulkStrings.t(this, BulkStrings.NAV_RUN),
                        v -> showQuickRun());
                    break;
                case BulkPanelSettings.ROW_PROJECTS:
                    // v166 final: SIRF text change Projects ->
                    // "Delete & Batch" — icon/color/layout purana
                    // exact, option wahi, Designs list khulti hai
                    p = pill(R.drawable.ic_bulk_folder, BulkStrings.t(this, BulkStrings.HOME_DELETE),
                        v -> openScreen(BulkProjectsActivity.class, "Designs screen nahi khul saki."));
                    break;
                case BulkPanelSettings.ROW_PREVIEW:
                    p = pill(R.drawable.ic_bulk_eye, BulkStrings.t(this, BulkStrings.PREVIEW_READY),
                        v -> openScreen(BulkReadyAssetsActivity.class, "Ready Assets screen nahi khul saki."));
                    break;
                case BulkPanelSettings.ROW_TERMINAL:
                    // v158: ye row Exit Terminals ban gayi thi.
                    // v162 (owner ka hukm): naam wapas saada
                    // "Terminal" hai — tap par popup khulta hai
                    // (Open Terminal / Exit Terminals), dono
                    // kaam pehle wale hi hain. Row ki jagah/style
                    // bilkul waisi hi hai.
                    p = pill(R.drawable.ic_bulk_terminal, BulkStrings.t(this, BulkStrings.TERMINAL),
                        v -> showTerminalPopup());
                    break;
                case BulkPanelSettings.ROW_ADD:
                default:
                    p = pill(R.drawable.ic_bulk_image, BulkStrings.t(this, BulkStrings.ADD_WALLPAPERS),
                        v -> {
                            // v168: Home Add seedha gallery folders —
                            // beech wali hub/menu screen skip.
                            // Stage host rehta hai taake Add ke
                            // baad Step 1 / Drop Box waisa hi aye.
                            try {
                                Intent add = new Intent(this, BulkStageActivity.class);
                                add.putExtra(BulkStageActivity.EXTRA_OPEN_GALLERY, true);
                                startActivity(add);
                            } catch (Exception e) {
                                Toast.makeText(this,
                                    "Wallpapers wali screen nahi khul saki.",
                                    Toast.LENGTH_SHORT).show();
                            }
                        });
                    break;
            }
            if (firstPill) {
                pills.addView(p);
                firstPill = false;
            } else {
                pills.addView(p, gapLp(dp));
            }
        }
        column.addView(pills);

        // Spacer
        View spacer = new View(this);
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        spacerLp.setMargins(0, BulkTheme.dp(this, 24), 0, 0);
        spacer.setLayoutParams(spacerLp);
        column.addView(spacer);

        // Footer: lines + >_ badge
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeRow.setPadding(BulkTheme.dp(this, 48), 0, BulkTheme.dp(this, 48), 0);
        View lineL = new View(this);
        lineL.setBackground(BulkTheme.lineBg(this, true));
        badgeRow.addView(lineL, new LinearLayout.LayoutParams(0, Math.max(2, BulkTheme.dp(this, 1.5f)), 1));
        TextView badge = new TextView(this);
        badge.setText(">_");
        badge.setTextSize(13.5f);
        badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        badge.setTextColor(BulkTheme.accent(this));
        badge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(BulkTheme.glassBg(this));
        badgeBg.setStroke(BulkTheme.dp(this, 2), BulkTheme.accent(this));
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(BulkTheme.dp(this, 38), BulkTheme.dp(this, 38));
        badgeLp.setMargins(BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 12), 0);
        badge.setLayoutParams(badgeLp);
        badge.setClickable(true);
        badge.setOnClickListener(v -> openTerminal());
        badgeRow.addView(badge);
        View lineR = new View(this);
        lineR.setBackground(BulkTheme.lineBg(this, false));
        badgeRow.addView(lineR, new LinearLayout.LayoutParams(0, Math.max(2, BulkTheme.dp(this, 1.5f)), 1));
        column.addView(badgeRow);

        // Credits
        TextView credits = new TextView(this);
        credits.setText(creditsText());
        credits.setTextSize(10);
        credits.setTypeface(Typeface.DEFAULT_BOLD);
        credits.setGravity(Gravity.CENTER);
        try { credits.setLetterSpacing(0.2f); } catch (Exception ignored) {}
        LinearLayout.LayoutParams creditsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        creditsLp.setMargins(0, BulkTheme.dp(this, 10), 0, 0);
        credits.setLayoutParams(creditsLp);
        column.addView(credits);

        TextView phone = new TextView(this);
        // v135: number Control Panel ki Contact setting se
        phone.setText(BulkPanelSettings.contactNumber(this));
        phone.setTextSize(10);
        phone.setTypeface(Typeface.MONOSPACE);
        phone.setTextColor(BulkTheme.textMuted(this));
        phone.setGravity(Gravity.CENTER);
        try { phone.setLetterSpacing(0.18f); } catch (Exception ignored) {}
        LinearLayout.LayoutParams phoneLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phoneLp.setMargins(0, BulkTheme.dp(this, 2), 0, 0);
        phone.setLayoutParams(phoneLp);
        column.addView(phone);

        // Footer waves
        BulkWaveView footerWaves = new BulkWaveView(this, BulkWaveView.MODE_FOOTER_WAVES);
        LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 44));
        fwLp.setMargins(0, BulkTheme.dp(this, 6), 0, 0);
        footerWaves.setLayoutParams(fwLp);
        column.addView(footerWaves);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(column, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(scroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // v136: scroll handle yahan NAHI — owner ka rule: handle
        // sirf Add Wallpapers ki gallery grids me hota hai.

        buildDrawer(frame);
        setContentView(frame);
        BulkFonts.apply(this);
    }

    private LinearLayout.LayoutParams gapLp(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(this, 52));
        lp.setMargins(0, BulkTheme.dp(this, 10), 0, 0);
        return lp;
    }

    private LinearLayout pill(int iconRes, String label, View.OnClickListener click) {
        return pill(iconRes, label, null, 0, click);
    }

    /**
     * v166 final pill variant: subtitle ho to label ke neeche
     * chhoti line or row thodi unchi; accentColor != 0 ho to
     * icon + chevron circle usi rang me (Delete row ka red,
     * preview jaisa).
     */
    private LinearLayout pill(int iconRes, String label, String subtitle,
                              int accentColor, View.OnClickListener click) {
        int tint = accentColor != 0 ? accentColor : BulkTheme.accent(this);
        int height = BulkTheme.dp(this, subtitle != null ? 60 : 52);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 12), 0);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
        row.setClickable(true);
        row.setOnClickListener(click);

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(BulkTheme.iconBoxBg(this));
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 34), BulkTheme.dp(this, 34)));
        android.widget.ImageView iv = BulkTheme.icon(this, iconRes, tint, 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        iconBox.addView(iv);
        row.addView(iconBox);

        View divider = new View(this);
        divider.setBackgroundColor(BulkTheme.accentBorder(this));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(Math.max(1, BulkTheme.dp(this, 0.6f)), BulkTheme.dp(this, 20));
        divLp.setMargins(BulkTheme.dp(this, 11), 0, BulkTheme.dp(this, 11), 0);
        divider.setLayoutParams(divLp);
        row.addView(divider);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(14.5f);
        text.setTypeface(medium());
        text.setTextColor(BulkTheme.textMain(this));
        text.setSingleLine(true);
        texts.addView(text);
        if (subtitle != null) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextSize(10.5f);
            sub.setTextColor(BulkTheme.textMuted(this));
            sub.setSingleLine(true);
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout arrow = new LinearLayout(this);
        arrow.setGravity(Gravity.CENTER);
        if (accentColor != 0) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(BulkTheme.glassBg(this));
            circle.setStroke(BulkTheme.dp(this, 1.2f), accentColor);
            arrow.setBackground(circle);
        } else {
            arrow.setBackground(BulkTheme.arrowCircleBg(this));
        }
        arrow.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 26), BulkTheme.dp(this, 26)));
        android.widget.ImageView av = BulkTheme.icon(this, R.drawable.ic_bulk_chevron, tint, 14);
        av.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        arrow.addView(av);
        row.addView(arrow);
        return row;
    }

    // ------------------------------------------------------------ drawer

    private void buildDrawer(FrameLayout frame) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        mDrawerWidth = Math.min((int) (screenW * 0.78f), BulkTheme.dp(this, 286));

        mScrim = new View(this);
        mScrim.setBackgroundColor(0xAD000000);
        mScrim.setAlpha(0f);
        mScrim.setVisibility(View.GONE);
        mScrim.setOnClickListener(v -> closeDrawer());
        frame.addView(mScrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout drawerWrap = new FrameLayout(this);
        LinearLayout drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(BulkTheme.drawerBg(this));
        drawer.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 18), BulkTheme.dp(this, 14), BulkTheme.dp(this, 16));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        // v135: custom logo (Control Panel) ho to drawer header me bhi wahi
        android.graphics.Bitmap drawerLogo = BulkPanelSettings.loadLogo(this);
        if (drawerLogo != null) {
            android.widget.ImageView logoIv = new android.widget.ImageView(this);
            logoIv.setImageBitmap(drawerLogo);
            logoIv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            logoIv.setBackground(BulkTheme.roundedBg(this, BulkTheme.accentSoft(this), 12, BulkTheme.accentStrong(this), 1));
            logoIv.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 36), BulkTheme.dp(this, 36)));
            header.addView(logoIv);
        } else {
            android.widget.ImageView logoIv2 = new android.widget.ImageView(this);
            logoIv2.setImageResource(BulkNotificationBrand.largeIconRes(BulkPanelSettings.iconChoice(this)));
            logoIv2.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            logoIv2.setBackground(BulkTheme.roundedBg(this, BulkTheme.accentSoft(this), 12, BulkTheme.accentStrong(this), 1));
            logoIv2.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 36), BulkTheme.dp(this, 36)));
            header.addView(logoIv2);
        }

        LinearLayout headTexts = new LinearLayout(this);
        headTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        htLp.setMargins(BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 6), 0);
        headTexts.setLayoutParams(htLp);
        TextView dTitle = new TextView(this);
        dTitle.setText(twoToneTitle());
        dTitle.setTextSize(16);
        dTitle.setTypeface(Typeface.DEFAULT_BOLD);
        headTexts.addView(dTitle);
        TextView dDev = new TextView(this);
        dDev.setText("Developer: Mehar Adnan");
        dDev.setTextSize(10.5f);
        dDev.setTypeface(medium());
        dDev.setTextColor(BulkTheme.textSub(this));
        headTexts.addView(dDev);
        TextView dPhone = new TextView(this);
        dPhone.setText(BulkPanelSettings.contactNumber(this));
        dPhone.setTextSize(10);
        dPhone.setTypeface(Typeface.MONOSPACE);
        dPhone.setTextColor(BulkTheme.textMuted(this));
        headTexts.addView(dPhone);
        header.addView(headTexts);
        // v127: FONT option — drawer ke sab se upar icon; tap par font picker
        header.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_font, 28, v -> showFontPicker()));
        View fontGap = new View(this);
        fontGap.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 6), 1));
        header.addView(fontGap);
        header.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_close, 28, v -> closeDrawer()));
        drawer.addView(header);

        View hLine = new View(this);
        hLine.setBackground(BulkTheme.hLine(this));
        LinearLayout.LayoutParams hlLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f)));
        hlLp.setMargins(0, BulkTheme.dp(this, 14), 0, BulkTheme.dp(this, 10));
        hLine.setLayoutParams(hlLp);
        drawer.addView(hLine);

        // Nav rows (v167): Home first option wapas; Add
        // Wallpapers / Projects sidebar se khatam hi hain,
        // All Designs bhi hai. Swipe drawer NAHI — sirf
        // 3-line button se khulta hai jaise pehle.
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.HOME), true, v -> closeDrawer()));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.ALL_DESIGNS), false, v -> {
            closeDrawer();
            openScreen(BulkAllDesignsActivity.class, "All Designs screen nahi khul saki.");
        }));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.NEW_PROJECT_ZIP), false, v -> {
            closeDrawer();
            openScreen(BulkAddProjectActivity.class, "Design add wali screen nahi khul saki.");
        }));

        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.PREVIEW_READY), false, v -> {
            closeDrawer();
            openScreen(BulkReadyAssetsActivity.class, "Ready Assets screen nahi khul saki.");
        }));

        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.TERMINAL), false, v -> {
            closeDrawer();
            openTerminal();
        }));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.EXIT_TERMINALS), false, v -> {
            closeDrawer();
            exitAllTerminals();
        }));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.PERMISSIONS), false, v -> {
            closeDrawer();
            openScreen(BulkPermissionsActivity.class, "Permissions screen nahi khul saki.");
        }));
        // v135: Control Panel — chhoti si row (owner ka UI rule);
        // khulte hi panel password gate ata hai (activity khud karti hai)
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.CONTROL_PANEL), false, v -> {
            closeDrawer();
            openScreen(BulkControlPanelActivity.class, "Control Panel nahi khul saka.");
        }));
        // v145: More Settings — Backup / Export Project / Output Folder
        // ab un ki apni screen (BulkMoreSettingsActivity) par hain;
        // drawer me un ki jagah sirf ye ek chhoti row hai
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.MORE_SETTINGS), false, v -> {
            closeDrawer();
            openScreen(BulkMoreSettingsActivity.class, "More Settings screen nahi khul saki.");
        }));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.CHECK_FOR_UPDATES), false, v -> {
            closeDrawer();
            openScreen(BulkUpdateActivity.class, "Update screen nahi khul saki.");
        }));
        drawer.addView(drawerRow(BulkStrings.t(this, BulkStrings.ABOUT), false, v -> {
            closeDrawer();
            BulkTheme.showAboutDialog(this);
        }));
        drawer.addView(contactAdminRow());

        drawer.addView(new View(this), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // Footer
        View fLine = new View(this);
        fLine.setBackground(BulkTheme.hLine(this));
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f)));
        flLp.setMargins(0, 0, 0, BulkTheme.dp(this, 12));
        fLine.setLayoutParams(flLp);
        drawer.addView(fLine);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView version = new TextView(this);
        version.setText(BulkStrings.t(this, BulkStrings.iconNameKey(BulkPanelSettings.iconChoice(this))) + " v168");
        version.setTextSize(11);
        version.setTextColor(BulkTheme.textMuted(this));
        footer.addView(version, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView switchTheme = new TextView(this);
        switchTheme.setText(BulkStrings.t(this, BulkStrings.SWITCH_THEME));
        switchTheme.setTextSize(11);
        switchTheme.setTypeface(Typeface.DEFAULT_BOLD);
        switchTheme.setTextColor(BulkTheme.accent(this));
        switchTheme.setBackground(BulkTheme.roundedBg(this, BulkTheme.accentSoft(this), 8, BulkTheme.accentBorder(this), 1));
        switchTheme.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 4), BulkTheme.dp(this, 10), BulkTheme.dp(this, 4));
        switchTheme.setClickable(true);
        switchTheme.setOnClickListener(v -> {
            // v133: toggle ki jagah Themes popup
            BulkTheme.showThemesPopup(this);
        });
        footer.addView(switchTheme);
        drawer.addView(footer);

        drawerWrap.addView(drawer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View rightBorder = new View(this);
        rightBorder.setBackgroundColor(BulkTheme.accentStrong(this));
        FrameLayout.LayoutParams rbLp = new FrameLayout.LayoutParams(Math.max(1, BulkTheme.dp(this, 0.8f)),
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT);
        drawerWrap.addView(rightBorder, rbLp);

        FrameLayout.LayoutParams dwLp = new FrameLayout.LayoutParams(mDrawerWidth,
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT);
        drawerWrap.setLayoutParams(dwLp);
        drawerWrap.setTranslationX(-mDrawerWidth - BulkTheme.dp(this, 16));
        drawerWrap.setVisibility(View.GONE);
        frame.addView(drawerWrap);
        mDrawer = drawerWrap;
    }

    private LinearLayout drawerRow(String label, boolean active, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.drawerRowBg(this, active));
        row.setPadding(BulkTheme.dp(this, 11), BulkTheme.dp(this, 9), BulkTheme.dp(this, 11), BulkTheme.dp(this, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 4));
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setOnClickListener(click);

        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(13.5f);
        text.setTypeface(medium());
        text.setTextColor(active ? BulkTheme.accent(this) : BulkTheme.textMain(this));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            active ? BulkTheme.accent(this) : BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        return row;
    }

    private void openDrawer() {
        if (mDrawer == null || mScrim == null) return;
        mDrawerOpen = true;
        mScrim.setVisibility(View.VISIBLE);
        mDrawer.setVisibility(View.VISIBLE);
        mScrim.animate().alpha(1f).setDuration(200).start();
        mDrawer.animate().translationX(0).setDuration(260).start();
    }

    private void closeDrawer() {
        if (mDrawer == null || mScrim == null) return;
        mDrawerOpen = false;
        mScrim.animate().alpha(0f).setDuration(200).start();
        mDrawer.animate().translationX(-mDrawerWidth - BulkTheme.dp(this, 16)).setDuration(260)
            .withEndAction(() -> {
                if (!mDrawerOpen) {
                    mDrawer.setVisibility(View.GONE);
                    mScrim.setVisibility(View.GONE);
                }
            }).start();
    }

    // v167 edge swipe drawer — sirf More Settings toggle ON ho
    // tab; DEFAULT OFF hai, off ho to sirf 3-line button chalta
    // hai. Left edge se right swipe = open, open halat me left
    // swipe = band. Touch consume nahi hota, clicks waisay hi.
    private float mSwipeDownX = -1f;
    private float mSwipeDownY = -1f;
    private boolean mSwipeFired = false;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (BulkPanelSettings.swipeDrawer(this)) {
            float x = ev.getX();
            float y = ev.getY();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mSwipeDownX = x;
                    mSwipeDownY = y;
                    mSwipeFired = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!mSwipeFired && mSwipeDownX >= 0) {
                        float dx = x - mSwipeDownX;
                        float dy = Math.abs(y - mSwipeDownY);
                        float edge = BulkTheme.dp(this, 28);
                        float need = BulkTheme.dp(this, 64);
                        if (dy < BulkTheme.dp(this, 48)) {
                            if (!mDrawerOpen && mSwipeDownX <= edge && dx > need) {
                                mSwipeFired = true;
                                openDrawer();
                            } else if (mDrawerOpen && dx < -need) {
                                mSwipeFired = true;
                                closeDrawer();
                            }
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mSwipeDownX = -1f;
                    break;
                default:
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onBackPressed() {
        if (mDrawerOpen) {
            closeDrawer();
            return;
        }
        super.onBackPressed();
    }

    /** Font picker (drawer header ke icon se) — choice tamam Bulk screens par lagu. */
    private void showFontPicker() {
        java.util.List<BulkFonts.FontInfo> fonts = BulkFonts.fonts();
        String[] names = new String[fonts.size()];
        for (int i = 0; i < fonts.size(); i++) names[i] = fonts.get(i).name;
        BulkTheme.showChoice(this, BulkStrings.t(this, BulkStrings.FONT), names, idx -> {
            BulkFonts.setFont(this, fonts.get(idx).id);
            buildUi();
        });
    }

    /**
     * Quick Run popup (Home ki Run row se): search + sirf RUNNABLE
     * projects (jin ke <N>_wallpapers me kam az kam 1 wallpaper ho —
     * BulkProjects.filterRunnable). Upar gear icon = List Settings
     * sheet (v165: sirf 1-item projects ke "Show in this list"
     * toggles; OFF wale picker se chhupte hain, ginti 2+ par
     * auto wapas; v168: upar Run Settings row, neeche LIVE
     * WALLPAPER section — Mockup Mode + Sound, Run Settings
     * wali hi prefs ke sath sync).
     * Tap par BulkRunHelper run
     * karta hai.
     */
    private void showQuickRun() {
        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.QUICK_RUN_TITLE), dialog);

        // Search + gear row
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        final android.widget.EditText search = new android.widget.EditText(this);
        search.setHint(BulkStrings.t(this, BulkStrings.SEARCH_PROJECT));
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setTextColor(BulkTheme.textMain(this));
        search.setHintTextColor(BulkTheme.textMuted(this));
        search.setBackground(BulkTheme.pillBg(this));
        search.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 9),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 9));
        topRow.addView(search, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextSize(17);
        gear.setTextColor(BulkTheme.accent(this));
        gear.setGravity(Gravity.CENTER);
        gear.setBackground(BulkTheme.circleBg(this));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 36), BulkTheme.dp(this, 36));
        gp.leftMargin = BulkTheme.dp(this, 8);
        gear.setLayoutParams(gp);
        topRow.addView(gear);
        panel.addView(topRow);

        // Video switch samne chhota sa — Run Settings wala hi, sync
        final TextView videoSwitch = new TextView(this);
        videoSwitch.setTextSize(12.5f);
        videoSwitch.setTypeface(medium());
        videoSwitch.setGravity(Gravity.CENTER);
        videoSwitch.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 7));
        videoSwitch.setClickable(true);
        LinearLayout.LayoutParams vsp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vsp.topMargin = BulkTheme.dp(this, 8);
        videoSwitch.setLayoutParams(vsp);
        panel.addView(videoSwitch);
        final Runnable[] syncVideoSwitch = new Runnable[1];
        syncVideoSwitch[0] = () -> {
            boolean on = BulkRunSettings.videoSwitch(this);
            videoSwitch.setText(BulkStrings.t(this, BulkStrings.VIDEO_DESIGN)
                + ": " + (on ? "ON" : "OFF"));
            videoSwitch.setTextColor(on ? BulkTheme.accent(this)
                : BulkTheme.textMuted(this));
            videoSwitch.setBackground(BulkTheme.pillBg(this));
        };
        syncVideoSwitch[0].run();
        videoSwitch.setOnClickListener(v -> {
            BulkRunSettings.setVideoSwitch(this,
                !BulkRunSettings.videoSwitch(this));
            syncVideoSwitch[0].run();
            dialog.dismiss(); showQuickRun();
        });

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbp.topMargin = BulkTheme.dp(this, 10);
        listBox.setLayoutParams(lbp);
        panel.addView(listBox);

        // Runnable projects + counts (ek dafa hisaab)
        final java.util.List<BulkProjects.ProjectInfo> allProjects = new java.util.ArrayList<>();
        final java.util.List<BulkProjects.ProjectInfo> runnable = new java.util.ArrayList<>();
        final java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        try {
            allProjects.addAll(BulkProjects.mergeProjects(
                ProjectsLauncher.readProjectsList(), BulkProjects.scanDiskProjects()));
            for (BulkProjects.ProjectInfo p : allProjects) {
                if (p.number > 0) {
                    counts.put(p.number, BulkProjects.inputCount(p.number));
                }
            }
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Quick Run list nahi bani: " + e.getMessage());
        }
        // v165: chhupaye hue projects (gear wali sheet se OFF kiye
        // hue) picker se bahar; ginti 2+ ho jaye to OFF khud saaf
        // (auto-enable) or persisted set bhi durust ho jata hai
        final java.util.Set<Integer> liveVideo =
            BulkProjects.liveVideoNumbers(allProjects);
        final Runnable rebuildRunnable = () -> {
            // v168: live-video design hidden/toggle se bahar —
            // show sirf video count se; purana OFF bhi saaf
            java.util.Set<Integer> hidden = BulkProjects.clearAutoEnabledHidden(
                BulkPanelSettings.runPickerHidden(this), counts, liveVideo);
            BulkPanelSettings.storeRunPickerHidden(this, hidden);
            runnable.clear();
            runnable.addAll(BulkProjects.filterRunPickerVisible(
                BulkProjects.filterRunnable(allProjects, counts),
                hidden, liveVideo));
        };
        rebuildRunnable.run();

        final Runnable refreshList = () -> {
            listBox.removeAllViews();
            String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase();
            int shown = 0;
            for (final BulkProjects.ProjectInfo p : runnable) {
                if (!BulkPreviewSource.matchesQuery(p.displayName(), p.number, q)) continue;
                shown++;
                listBox.addView(quickRunRow(p, counts.get(p.number), () -> {
                    dialog.dismiss();
                    BulkRunHelper.startRun(this, p);
                }));
            }
            if (shown == 0) {
                TextView none = new TextView(this);
                none.setText(BulkStrings.t(this, BulkStrings.NO_MATCHING));
                none.setTextColor(BulkTheme.textMuted(this));
                none.setTextSize(12);
                none.setPadding(0, BulkTheme.dp(this, 8), 0, BulkTheme.dp(this, 4));
                listBox.addView(none);
            }
            BulkFonts.applyToTree(this, listBox);
        };
        refreshList.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { refreshList.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        // v165: gear = List Settings sheet (sirf 1-item projects ke
        // "Show in this list" toggles). v168: sheet ke upar Run
        // Settings row (tap par Run Settings) or neeche LIVE
        // WALLPAPER section (Mockup Mode + Sound).
        gear.setOnClickListener(v -> showRunPickerSheet(allProjects, counts, liveVideo, () -> {
            rebuildRunnable.run();
            refreshList.run();
        }));

        BulkTheme.showPanelDialog(this, panel);
    }

    /**
     * v165: Quick Run gear wali settings sheet. Owner correction:
     * list me SIRF woh projects ate hain jin ki staged ginti
     * theek 1 hai — un ke liye "Show in this list" toggle hai
     * (default ON). OFF kiya hua project picker se chhup jata
     * hai (choice persisted rehti hai); ginti 2+ ho jaye to woh
     * project picker me aam tor par khud dikhta hai or is list
     * se bhi nikal jata hai. v168 (Adnan screenshot): upar
     * "Run Settings" row (chevron, tap par Run Settings khule)
     * + hidden design note + toggles/No matching designs waisa
     * hi; neeche "LIVE WALLPAPER" section — Mockup Mode ki
     * TikTok/Threads/Static radio rows + Sound ka alag on/off
     * toggle. Wahi prefs (run_mockup_mode/run_mockup_sound)
     * jo Run Settings istemal karta hai, is liye dono jagah
     * hamesha sync: yahan badlo to Run Settings me wahi,
     * Run Settings me badlo to band hote hi yahan refresh.
     */
    private void showRunPickerSheet(
            final java.util.List<BulkProjects.ProjectInfo> allProjects,
            final java.util.Map<Integer, Integer> counts,
            final java.util.Set<Integer> liveVideo,
            final Runnable onChanged) {
        final android.app.Dialog sheet = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.RUN_PICKER_LIST_SETTINGS), sheet);

        // v168: neeche wala LIVE WALLPAPER section pehle bana lo
        // taake Run Settings band hone par ye refresh ho sake;
        // panel me ye sab se aakhir me lagta hai.
        final LinearLayout liveGroup = new LinearLayout(this);
        liveGroup.setOrientation(LinearLayout.VERTICAL);

        // Upar wala hissa screenshot jaisa hi: "Run Settings"
        // row (chevron) — tap par Run Settings khulta hai,
        // band hote hi LIVE WALLPAPER section sync refresh.
        LinearLayout rsRow = new LinearLayout(this);
        rsRow.setOrientation(LinearLayout.HORIZONTAL);
        rsRow.setGravity(Gravity.CENTER_VERTICAL);
        rsRow.setBackground(BulkTheme.pillBg(this));
        rsRow.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 11),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 11));
        rsRow.setClickable(true);
        TextView rsLabel = new TextView(this);
        rsLabel.setText(BulkStrings.t(this, BulkStrings.RUN_SETTINGS));
        rsLabel.setTextSize(13.5f);
        rsLabel.setTypeface(medium());
        rsLabel.setTextColor(BulkTheme.textMain(this));
        rsRow.addView(rsLabel, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView rsChev = new TextView(this);
        rsChev.setText("›");
        rsChev.setTextSize(17);
        rsChev.setTextColor(BulkTheme.textMuted(this));
        rsRow.addView(rsChev);
        rsRow.setOnClickListener(v -> BulkRunHelper.showRunSettings(this,
            () -> refreshLiveWallpaperSection(liveGroup)));
        panel.addView(rsRow);

        TextView note = new TextView(this);
        note.setText(BulkStrings.t(this, BulkStrings.RUN_PICKER_AUTO_NOTE));
        note.setTextSize(11.5f);
        note.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.setMargins(0, BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 2));
        note.setLayoutParams(np);

        // Hidden design note hamesha dikhta hai (screenshot)
        panel.addView(note);

        // Sirf theek-1 ginti wale projects; v168 live-video bahar
        java.util.List<BulkProjects.ProjectInfo> toggleable =
            BulkProjects.filterRunPickerToggleable(allProjects, counts, liveVideo);
        final java.util.Set<Integer> hidden = BulkPanelSettings.runPickerHidden(this);
        if (toggleable.isEmpty()) {
            TextView none = new TextView(this);
            none.setText(BulkStrings.t(this, BulkStrings.NO_MATCHING));
            none.setTextColor(BulkTheme.textMuted(this));
            none.setTextSize(12);
            none.setPadding(0, BulkTheme.dp(this, 8), 0, BulkTheme.dp(this, 4));
            panel.addView(none);
        } else {
            android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            for (final BulkProjects.ProjectInfo p : toggleable) {
                col.addView(runPickerToggleRow(p, !hidden.contains(p.number), on -> {
                    BulkPanelSettings.setRunPickerProjectHidden(this, p.number, !on);
                    if (onChanged != null) onChanged.run();
                }));
            }
            scroll.addView(col);
            // v168: neeche LIVE WALLPAPER section bhi hai, is
            // liye toggle list ki unchai kam rakhi hai taake
            // poora popup screen par fit rahe (list scroll hoti hai)
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (getResources().getDisplayMetrics().heightPixels * 0.3));
            sp.topMargin = BulkTheme.dp(this, 6);
            scroll.setLayoutParams(sp);
            panel.addView(scroll);
        }

        // Neeche: LIVE WALLPAPER section (Mockup Mode + Sound)
        refreshLiveWallpaperSection(liveGroup);
        panel.addView(liveGroup);

        BulkTheme.showPanelDialog(this, panel);
    }

    /**
     * v168: List Settings ke neeche wala LIVE WALLPAPER section.
     * Mockup Mode ki teen chhoti radio rows + Sound ka alag
     * on/off toggle — wahi prefs jo Run Settings istemal karta
     * hai (BulkRunSettings.mockupMode/mockupSound), tap par
     * foran save, is liye dono jagah hamesha sync rehte hain.
     */
    private void refreshLiveWallpaperSection(final LinearLayout group) {
        group.removeAllViews();
        group.addView(liveSectionLabel(
            BulkStrings.t(this, BulkStrings.LIVE_WALLPAPER_SECTION), 14));
        group.addView(liveSectionLabel(
            BulkStrings.t(this, BulkStrings.MOCKUP_MODE), 8));
        String mode = BulkRunSettings.mockupMode(this);
        group.addView(liveRadioRow(
            BulkStrings.t(this, BulkStrings.TIKTOK_MODE_OPTION)
                + "  " + BulkStrings.t(this, BulkStrings.DEFAULT_TAG),
            BulkRunSettings.MOCKUP_TIKTOK.equals(mode),
            () -> {
                BulkRunSettings.setMockupMode(this, BulkRunSettings.MOCKUP_TIKTOK);
                refreshLiveWallpaperSection(group);
            }));
        group.addView(liveRadioRow(
            BulkStrings.t(this, BulkStrings.THREADS_MODE_OPTION),
            BulkRunSettings.MOCKUP_THREADS.equals(mode),
            () -> {
                BulkRunSettings.setMockupMode(this, BulkRunSettings.MOCKUP_THREADS);
                refreshLiveWallpaperSection(group);
            }));
        group.addView(liveRadioRow(
            BulkStrings.t(this, BulkStrings.STATIC_MODE_OPTION),
            BulkRunSettings.MOCKUP_STATIC.equals(mode),
            () -> {
                BulkRunSettings.setMockupMode(this, BulkRunSettings.MOCKUP_STATIC);
                refreshLiveWallpaperSection(group);
            }));

        // Sound — alag on/off toggle row (default ON wali hi pref)
        LinearLayout soundRow = new LinearLayout(this);
        soundRow.setOrientation(LinearLayout.HORIZONTAL);
        soundRow.setGravity(Gravity.CENTER_VERTICAL);
        soundRow.setBackground(BulkTheme.pillBg(this));
        soundRow.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 7));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 4);
        soundRow.setLayoutParams(slp);
        soundRow.setClickable(true);
        TextView soundLabel = new TextView(this);
        soundLabel.setText(BulkStrings.t(this, BulkStrings.SOUND));
        soundLabel.setTextSize(13.5f);
        soundLabel.setTypeface(medium());
        soundLabel.setTextColor(BulkTheme.textMain(this));
        soundRow.addView(soundLabel, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final android.widget.Switch soundSwitch = new android.widget.Switch(this);
        soundSwitch.setChecked(BulkRunSettings.mockupSound(this));
        soundSwitch.setOnCheckedChangeListener((button, on) ->
            BulkRunSettings.setMockupSound(this, on));
        soundRow.addView(soundSwitch);
        soundRow.setOnClickListener(v -> soundSwitch.toggle());
        group.addView(soundRow);

        BulkFonts.applyToTree(this, group);
    }

    /** LIVE WALLPAPER section ki chhoti si heading row. */
    private TextView liveSectionLabel(String text, int topMarginDp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTextColor(BulkTheme.textMuted(this));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = BulkTheme.dp(this, topMarginDp);
        lp.bottomMargin = BulkTheme.dp(this, 6);
        t.setLayoutParams(lp);
        return t;
    }

    /** Mockup Mode ki chhoti radio row (Run Settings wali hi shakal). */
    private LinearLayout liveRadioRow(String text, boolean selected,
                                      final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(selected ? BulkTheme.secondaryBg(this) : BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = BulkTheme.dp(this, 6);
        row.setLayoutParams(lp);
        row.setClickable(true);

        TextView dot = new TextView(this);
        dot.setText(selected ? "●" : "○");
        dot.setTextColor(selected ? BulkTheme.accent(this) : BulkTheme.textMuted(this));
        dot.setTextSize(13);
        row.addView(dot);

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(13.5f);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.leftMargin = BulkTheme.dp(this, 9);
        label.setLayoutParams(llp);
        row.addView(label);

        row.setOnClickListener(v -> { if (onTap != null) onTap.run(); });
        return row;
    }

    /** v165: settings sheet ki ek toggle row — project naam + "Show in this list" switch. */
    private LinearLayout runPickerToggleRow(final BulkProjects.ProjectInfo p, boolean shown,
                                              final java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextSize(13.5f);
        name.setTypeface(medium());
        name.setTextColor(BulkTheme.textMain(this));
        texts.addView(name);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, BulkStrings.RUN_PICKER_SHOW_IN_LIST));
        sub.setTextSize(11);
        sub.setTextColor(BulkTheme.textMuted(this));
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(shown);
        sw.setOnCheckedChangeListener((button, on) -> { if (onToggle != null) onToggle.accept(on); });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private LinearLayout quickRunRow(final BulkProjects.ProjectInfo p, Integer wallCount,
                                     final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(lp);

        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextColor(BulkTheme.textMain(this));
        name.setTextSize(13.5f);
        name.setTypeface(medium());
        row.addView(name, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView badge = new TextView(this);
        badge.setText(BulkStrings.format(this, BulkStrings.READY_COUNT,
            wallCount == null ? 0 : wallCount));
        badge.setTextSize(10.5f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(BulkTheme.onAccent(this));
        badge.setBackground(BulkTheme.roundedBg(this, BulkTheme.accent(this), 8, 0, 0));
        badge.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 3),
            BulkTheme.dp(this, 8), BulkTheme.dp(this, 3));
        row.addView(badge);

        row.setOnClickListener(v -> { if (onTap != null) onTap.run(); });
        return row;
    }

    /** Contact Admin row (drawer): WhatsApp icon + label + number; tap → WhatsApp. */
    private LinearLayout contactAdminRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.drawerRowBg(this, false));
        row.setPadding(BulkTheme.dp(this, 11), BulkTheme.dp(this, 9), BulkTheme.dp(this, 11), BulkTheme.dp(this, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 4));
        row.setLayoutParams(lp);
        row.setClickable(true);

        android.widget.ImageView wa = BulkTheme.icon(this, R.drawable.ic_bulk_whatsapp, 0xFF25D366, 17);
        wa.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 17), BulkTheme.dp(this, 17)));
        row.addView(wa);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = BulkTheme.dp(this, 9);
        texts.setLayoutParams(tp);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.CONTACT_ADMIN));
        label.setTextSize(13.5f);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        TextView number = new TextView(this);
        // v135: number Control Panel ki Contact setting se
        number.setText(BulkPanelSettings.contactNumber(this));
        number.setTextSize(10.5f);
        number.setTypeface(Typeface.MONOSPACE);
        number.setTextColor(BulkTheme.textMuted(this));
        texts.addView(number);
        row.addView(texts);

        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);

        row.setOnClickListener(v -> {
            closeDrawer();
            openWhatsApp();
        });
        return row;
    }

    /** WhatsApp par number kholo; app na ho to browser fallback (wa.me). */
    private void openWhatsApp() {
        // v135: number Control Panel ki Contact setting se (digits only)
        android.net.Uri uri = android.net.Uri.parse(
            "https://wa.me/" + BulkPanelSettings.digitsOf(BulkPanelSettings.contactNumber(this)));
        try {
            Intent wa = new Intent(Intent.ACTION_VIEW, uri);
            wa.setPackage("com.whatsapp");
            startActivity(wa);
            return;
        } catch (Exception ignored) {}
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            Toast.makeText(this, "WhatsApp nahi khul saka.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Language chooser — English (default) ya Roman Urdu; choice foran lagu. */
    private void showLanguageChooser() {
        BulkTheme.showChoice(this, BulkStrings.t(this, BulkStrings.LANGUAGE),
            new String[]{"English", "Roman Urdu"}, idx -> {
                BulkStrings.setUrdu(this, idx == 1);
                buildUi();
            });
    }

    // ------------------------------------------------------------ helpers

    /**
     * v135: two-tone title — tamam alfaz dark, AKHRI lafz accent;
     * ek-lafz naam poora dark (accent bar neeche pehle jesa hi
     * rehta hai).
     * v163: title ab mojooda Launcher preset ke naam se banta hai
     * (selection hi Home ka chehra hai) — naam ka source
     * BulkStrings.iconNameKey, Control Panel wala hi.
     */
    private SpannableString twoToneTitle() {
        String name = BulkStrings.t(this, BulkStrings.iconNameKey(
            BulkPanelSettings.iconChoice(this)));
        SpannableString s = new SpannableString(name);
        s.setSpan(new ForegroundColorSpan(BulkTheme.textMain(this)), 0, name.length(),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        int cut = BulkPanelSettings.accentStart(name);
        if (cut >= 0) {
            s.setSpan(new ForegroundColorSpan(BulkTheme.accent(this)), cut, name.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private SpannableString creditsText() {
        SpannableString s = new SpannableString("DEVELOPER • MEHAR ADNAN");
        s.setSpan(new ForegroundColorSpan(BulkTheme.textSub(this)), 0, 11, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(BulkTheme.accent(this)), 12, 23, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private static Typeface medium() {
        try {
            return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }

    private void openScreen(Class<?> cls, String errorToast) {
        try {
            startActivity(new Intent(this, cls));
        } catch (Exception e) {
            Toast.makeText(this, errorToast, Toast.LENGTH_SHORT).show();
        }
    }

    private void openTerminal() {
        try {
            startActivity(new Intent(this, TermuxActivity.class));
        } catch (Exception e) {
            Toast.makeText(this, "Terminal nahi khul saka.", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * v162: Terminal row ka popup — app ki apni choice-popup
     * shakal (BulkTheme.showChoice): Open Terminal (purana
     * openTerminal hi) ya Exit Terminals (v158 wala
     * exitAllTerminals hi). Koi naya behavior nahi — sirf
     * dono purane kaam ek popup me.
     */
    private void showTerminalPopup() {
        BulkTheme.showChoice(this, BulkStrings.t(this, BulkStrings.TERMINAL),
            new String[]{
                BulkStrings.t(this, BulkStrings.OPEN_TERMINAL),
                BulkStrings.t(this, BulkStrings.EXIT_TERMINALS)},
            idx -> {
                if (idx == 0) openTerminal();
                else if (idx == 1) exitAllTerminals();
            });
    }

    /** v158: Exit Terminals row — tamam sessions ek sath band (BulkRunHelper wala hi Cancel tareeqa). */
    private void exitAllTerminals() {
        int n = BulkRunHelper.exitAllTerminalSessions();
        Toast.makeText(this, n > 0
            ? String.format(BulkStrings.t(this, BulkStrings.EXIT_TERMINALS_DONE_FMT), n)
            : BulkStrings.t(this, BulkStrings.EXIT_TERMINALS_NONE),
            Toast.LENGTH_SHORT).show();
    }
}
