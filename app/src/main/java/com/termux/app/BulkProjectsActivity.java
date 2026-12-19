package com.termux.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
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
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.List;

/**
 * Termux Mod — Projects screen (v125, approved design).
 *
 * Glass panels ki list: naam + counts (Wallpapers · Mockups · Ready),
 * tap par panel khulta hai — Run / Batch / Delete. Neeche fixed bar me
 * "Project" button (v162 — tap par popup: Add Project (ZIP) /
 * Remove Project). List hamesha asal projects.conf + disk
 * folders se banti hai (BulkProjects) — koi hardcoded list nahi.
 * Run/Batch/Delete v124 ki tarah terminal me command bhej kar chalte hain.
 */
public class BulkProjectsActivity extends Activity {

    private static final String LOG_TAG = "BulkProjectsScreen";

    /** Theme toggle (recreate) ke baad bhi wahi project khula rahe. */
    private static int sExpandedNumber = Integer.MIN_VALUE;

    // v132: header search ki halat (recreate ke baad bhi mehfooz)
    private static String sQuery = "";
    private static boolean sSearchOpen = false;

    private LinearLayout mBody;
    private LinearLayout mSearchRow;
    private android.widget.EditText mSearchField;

    // v155: Status strip (Remove Project se upar) + us ka taaza data
    // v158: strip ab boxes wali scroll row hai (andar ki row = mStatusStrip)
    // v162: scroller ka apna handle — koi project qualify na
    // kare to poori strip chhupati hai
    private LinearLayout mStatusStrip;
    private View mStatusScroller;
    private ScrollView mListScroll;
    private int[] mStatusNumbers = new int[0];
    private int[] mStatusReady = new int[0];

    // v166: favorites + drag sort. Display groups (refreshList
    // bharta hai) — drag drop par poori tartib inhi se banti hai.
    private final java.util.List<Integer> mFavNumbers = new java.util.ArrayList<>();
    private final java.util.List<Integer> mAllNumbers = new java.util.ArrayList<>();
    private boolean mDragEnabled = true; // search ke doran drag band
    // v166: empty (0/0/0) projects dikhane ka SESSION toggle
    // (persist nahi — app restart par default hidden)
    private static boolean sShowAllEmpty = false;
    private int mHiddenEmptyCount;
    private View mDragPanel;
    private int mDragNumber;
    private float mDragStartRawY;
    private int mDragLayoutTop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Projects");
        buildShell();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList(); // counts taaza
        // v132: manual-move drop folders ka auto-import (peeche);
        // kuch move ho to counts dobara taaza
        new Thread(() -> {
            int moved = BulkDropFolders.syncNow(this);
            if (moved > 0) runOnUiThread(this::refreshList);
        }).start();
    }

    /**
     * v132: shell ek dafa banta hai (header + search row + scroll +
     * bottom bar); list sirf refreshList se badalti hai — search
     * field ka focus/text rebuild par mehfooz rehta hai.
     */
    private void buildShell() {
        BulkTheme.applyWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));
        root.addView(buildHeader());
        root.addView(buildSearchRow());
        // v166: purani status strip (v155-v165) ki jagah ab
        // list ke upar numbers-only premium card hai
        // (refreshList lagata hai) — strip screen par nahi
        // rehti. v162: Remove Project neeche wale Project
        // button ke popup me hi hai.

        ScrollView scroll = new ScrollView(this);
        mListScroll = scroll; // v158: status box ke tap par card tak scroll
        mBody = new LinearLayout(this);
        mBody.setOrientation(LinearLayout.VERTICAL);
        mBody.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 8), BulkTheme.dp(this, 18), BulkTheme.dp(this, 14));
        scroll.addView(mBody);
        // v136: scroll handle yahan NAHI — sirf Add Wallpapers ki
        // gallery grids me hota hai (owner ka rule)
        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // Bottom fixed bar: Project button (v162 — tap par
        // popup: Add Project (ZIP) / Remove Project)
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(BulkTheme.glassBg(this));
        View topLine = new View(this);
        topLine.setBackground(BulkTheme.hLine(this));
        bottom.addView(topLine, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f))));
        LinearLayout barInner = new LinearLayout(this);
        barInner.setOrientation(LinearLayout.HORIZONTAL);
        barInner.setGravity(Gravity.CENTER);
        barInner.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 12), BulkTheme.dp(this, 20), BulkTheme.dp(this, 12));
        // Plus icon + label wala primary button — design me + icon hai
        LinearLayout btnWrap = new LinearLayout(this);
        btnWrap.setOrientation(LinearLayout.HORIZONTAL);
        btnWrap.setGravity(Gravity.CENTER);
        btnWrap.setBackground(BulkTheme.primaryBg(this));
        btnWrap.setPadding(BulkTheme.dp(this, 16), BulkTheme.dp(this, 11), BulkTheme.dp(this, 16), BulkTheme.dp(this, 11));
        btnWrap.setClickable(true);
        btnWrap.setOnClickListener(v -> showProjectPopup());
        ImageView plus = BulkTheme.icon(this, R.drawable.ic_bulk_plus, BulkTheme.onAccent(this), 16);
        plus.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 16), BulkTheme.dp(this, 16)));
        btnWrap.addView(plus);
        TextView plusText = new TextView(this);
        plusText.setText(BulkStrings.t(this, BulkStrings.PROJECT_BTN));
        plusText.setTextSize(13.5f);
        plusText.setTypeface(Typeface.DEFAULT_BOLD);
        plusText.setTextColor(BulkTheme.onAccent(this));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.setMargins(BulkTheme.dp(this, 7), 0, 0, 0);
        plusText.setLayoutParams(ptLp);
        btnWrap.addView(plusText);
        barInner.addView(btnWrap, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bottom.addView(barInner);
        root.addView(bottom);

        setContentView(root);
        refreshList();
        BulkFonts.apply(this);
    }

    /**
     * Header: back (bayein) + title/subtitle + SEARCH icon + theme
     * icon (dayein) — subHeader jesa hi layout, search ke izafe ke
     * sath (owner ki hidayat, v132).
     */
    private LinearLayout buildHeader() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 20), BulkTheme.dp(this, 10));
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_back, 34, v -> finish()));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMargins(BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 8), 0);
        titles.setLayoutParams(tlp);
        TextView t = new TextView(this);
        t.setText(BulkStrings.t(this, BulkStrings.PROJECTS));
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(BulkTheme.textMain(this));
        titles.addView(t);
        TextView s = new TextView(this);
        s.setText(BulkStrings.t(this, BulkStrings.PROJECTS_SUBTITLE));
        s.setTextSize(11);
        s.setTextColor(BulkTheme.textMuted(this));
        titles.addView(s);
        bar.addView(titles);
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_search, 34,
            v -> toggleSearch()));
        LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 34), BulkTheme.dp(this, 34));
        thp.leftMargin = BulkTheme.dp(this, 8);
        View themeBtn = BulkTheme.themeButton(this);
        themeBtn.setLayoutParams(thp);
        bar.addView(themeBtn);
        wrap.addView(bar);
        View line = new View(this);
        line.setBackground(BulkTheme.hLine(this));
        wrap.addView(line, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f))));
        return wrap;
    }

    /** Search field wali row — icon se khulti/band hoti hai; likhte hi list live filter hoti hai. */
    private LinearLayout buildSearchRow() {
        mSearchRow = new LinearLayout(this);
        mSearchRow.setOrientation(LinearLayout.HORIZONTAL);
        mSearchRow.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 18), 0);
        mSearchRow.setVisibility(sSearchOpen ? View.VISIBLE : View.GONE);
        mSearchField = new android.widget.EditText(this);
        mSearchField.setHint(BulkStrings.t(this, BulkStrings.SEARCH_PROJECT));
        mSearchField.setSingleLine(true);
        mSearchField.setTextSize(13);
        mSearchField.setTextColor(BulkTheme.textMain(this));
        mSearchField.setHintTextColor(BulkTheme.textMuted(this));
        mSearchField.setBackground(BulkTheme.pillBg(this));
        mSearchField.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 9),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 9));
        mSearchRow.addView(mSearchField, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!sQuery.isEmpty()) mSearchField.setText(sQuery);
        mSearchField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                sQuery = s == null ? "" : s.toString();
                refreshList();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        return mSearchRow;
    }

    private void toggleSearch() {
        sSearchOpen = !sSearchOpen;
        if (mSearchRow == null) return;
        mSearchRow.setVisibility(sSearchOpen ? View.VISIBLE : View.GONE);
        if (sSearchOpen) {
            if (mSearchField != null) mSearchField.requestFocus();
        } else {
            // Band karne par filter saaf — poori list wapas
            sQuery = "";
            if (mSearchField != null) mSearchField.setText("");
            refreshList();
        }
    }

    /** Sirf list dobara banti hai (counts + search filter fresh). */
    private void refreshList() {
        if (mBody == null) return;
        mBody.removeAllViews();
        mFavNumbers.clear();
        mAllNumbers.clear();
        List<BulkProjects.ProjectInfo> projects = loadProjects();
        if (projects.isEmpty()) {
            mBody.addView(emptyState());
            BulkFonts.applyToTree(this, mBody);
            return;
        }
        // v166: tartib ab teen paraton me hai —
        //   1. Upar numbers-only premium card (aakhri chuna
        //      hua project, warna pehla favorite / pehla
        //      project): naam + counts + star, koi image nahi.
        //      Purani status strip is card se badal gayi hai.
        //   2. FAVORITES section: favorite projects, owner ki
        //      custom (drag) tartib me, hamesha upar or
        //      hamesha visible (counts 0 hon tab bhi).
        //   3. ALL PROJECTS section: baqi projects custom
        //      tartib me, magar v163/v165 promotion barqarar —
        //      total >= 2 walay group ke andar pehle (stable).
        //      Empty (0/0/0) projects default chhupe rehte
        //      hain; neeche wali "Show All Projects" row se
        //      dikhte hain (session toggle, app restart par
        //      wapas default hidden).
        // Search ke doran card/headers gayab or drag band
        // (aadhi list ki tartib save karna poori tartib bigaad
        // deta) — star toggle phir bhi chalta hai. Empty
        // projects search me bhi chhupe rehte hain jab tak
        // Show All on na ho.
        java.util.List<BulkProjects.ProjectInfo> favorites =
            new java.util.ArrayList<>();
        java.util.List<BulkProjects.ProjectInfo> rest =
            new java.util.ArrayList<>();
        splitForDisplay(projects, favorites, rest);
        boolean searching = !sQuery.trim().isEmpty();
        mDragEnabled = !searching;

        // Empty (0/0/0) non-favorites default hidden
        java.util.List<BulkProjects.ProjectInfo> restVisible =
            new java.util.ArrayList<>();
        int hiddenEmpty = 0;
        for (BulkProjects.ProjectInfo p : rest) {
            if (sShowAllEmpty || p.number <= 0 || contentTotal(p.number) > 0) {
                restVisible.add(p);
            } else {
                hiddenEmpty++;
            }
        }
        mHiddenEmptyCount = hiddenEmpty;
        for (BulkProjects.ProjectInfo p : favorites) mFavNumbers.add(p.number);
        for (BulkProjects.ProjectInfo p : restVisible) mAllNumbers.add(p.number);

        java.util.List<BulkProjects.ProjectInfo> favShown = filterQuery(favorites);
        java.util.List<BulkProjects.ProjectInfo> restShown = filterQuery(restVisible);
        java.util.List<BulkProjects.ProjectInfo> shown =
            new java.util.ArrayList<>(favShown);
        shown.addAll(restShown);

        if (!searching) {
            BulkProjects.ProjectInfo cardProject =
                cardProject(projects, favorites);
            if (cardProject != null) {
                View card = premiumCard(cardProject);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.setMargins(0, BulkTheme.dp(this, 4), 0, BulkTheme.dp(this, 6));
                card.setLayoutParams(clp);
                mBody.addView(card);
            }
        }
        if (shown.isEmpty()) {
            if (searching) {
                TextView none = new TextView(this);
                none.setText(BulkStrings.t(this, BulkStrings.NO_MATCHING));
                none.setTextColor(BulkTheme.textMuted(this));
                none.setTextSize(12.5f);
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, BulkTheme.dp(this, 18), 0, 0);
                mBody.addView(none);
            }
            // Warna sab empty hidden hain — card + Show All
            // row hi kaafi hai (neeche lag jati hai)
        } else {
            if (sExpandedNumber == Integer.MIN_VALUE && shown.get(0).number > 0) {
                sExpandedNumber = shown.get(0).number; // design: pehla project khula hua
            }
            if (searching) {
                for (BulkProjects.ProjectInfo p : shown) addPanel(p);
            } else {
                if (!favShown.isEmpty()) {
                    mBody.addView(sectionHeader(true));
                    for (BulkProjects.ProjectInfo p : favShown) addPanel(p);
                }
                if (!restShown.isEmpty()) {
                    mBody.addView(sectionHeader(false));
                    for (BulkProjects.ProjectInfo p : restShown) addPanel(p);
                }
            }
        }
        if (!searching && (hiddenEmpty > 0 || sShowAllEmpty)) {
            mBody.addView(showAllRow());
        }
        BulkFonts.applyToTree(this, mBody);
    }

    /** Card wala project: aakhri chuna hua, warna pehla favorite, warna pehla project. */
    private BulkProjects.ProjectInfo cardProject(
            List<BulkProjects.ProjectInfo> projects,
            java.util.List<BulkProjects.ProjectInfo> favorites) {
        int last = BulkFavorites.lastSelected(this);
        if (last > 0) {
            for (BulkProjects.ProjectInfo p : projects) {
                if (p != null && p.number == last) return p;
            }
        }
        if (!favorites.isEmpty()) return favorites.get(0);
        for (BulkProjects.ProjectInfo p : projects) {
            if (p != null && p.number > 0) return p;
        }
        return projects.isEmpty() ? null : projects.get(0);
    }

    /**
     * v166 numbers-only premium card (owner design): dark
     * premium upar wala hissa — project naam (safed bold) +
     * "Last selected project" + dayein upar star badge
     * (tap = favorite toggle); neeche teen stats boxes
     * Wallpapers / Mockups / Ready. Koi mockup image nahi,
     * koi blurred background nahi. Card tap = us project ka
     * panel khol kar wahan scroll (empty hidden ho to pehle
     * Show All on ho jata hai).
     */
    private View premiumCard(final BulkProjects.ProjectInfo p) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(BulkTheme.roundedBg(this, BulkTheme.glassBg(this),
            20, BulkTheme.accentBorder(this), 1));

        android.widget.FrameLayout dark = new android.widget.FrameLayout(this);
        dark.setBackground(new BulkPremiumBoxDrawable(
            BulkTheme.accent(this), BulkTheme.dp(this, 20),
            BulkTheme.dp(this, 6)));
        dark.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 16),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 16));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(p.name);
        name.setTextSize(21);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(0xFFFFFFFF);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, BulkStrings.LAST_SELECTED_PROJECT));
        sub.setTextSize(11.5f);
        sub.setTextColor(0xFFC9CDD6);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = BulkTheme.dp(this, 3);
        sub.setLayoutParams(subLp);
        texts.addView(sub);
        android.widget.FrameLayout.LayoutParams tlp =
            new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = BulkTheme.dp(this, 48); // star badge ki jagah
        texts.setLayoutParams(tlp);
        dark.addView(texts);

        if (p.number > 0) {
            final boolean fav = BulkFavorites.isFavorite(this, p.number);
            TextView badge = new TextView(this);
            badge.setText(fav ? "★" : "☆");
            badge.setTextSize(19);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(fav ? 0xFFF5A623 : 0xFF8A8F9C);
            badge.setBackground(BulkTheme.roundedBg(this, 0xFFFFFFFF, 20, 0, 0));
            badge.setContentDescription(fav ? "Favorite hatayo" : "Favorite karo");
            android.widget.FrameLayout.LayoutParams blp =
                new android.widget.FrameLayout.LayoutParams(
                    BulkTheme.dp(this, 38), BulkTheme.dp(this, 38));
            blp.gravity = Gravity.TOP | Gravity.END;
            badge.setLayoutParams(blp);
            badge.setClickable(true);
            badge.setOnClickListener(v -> {
                BulkFavorites.toggle(this, p.number);
                refreshList();
            });
            dark.addView(badge);
        }
        card.addView(dark, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        // Stats boxes: Wallpapers / Mockups / Ready
        int w = 0, m = 0, r = 0;
        if (p.number > 0) {
            w = BulkProjects.countFiles(new File(
                BulkProjects.projectDir(p.number), p.number + "_wallpapers"));
            int[] pairs = BulkProjects.outputCounts(p.number);
            m = pairs[0];
            r = pairs[1];
        }
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 12));
        stats.addView(statBox(w, "WALLPAPERS"), statLp(0));
        stats.addView(statBox(m, "MOCKUPS"), statLp(BulkTheme.dp(this, 10)));
        stats.addView(statBox(r, "READY"), statLp(BulkTheme.dp(this, 10)));
        card.addView(stats);

        card.setClickable(true);
        card.setOnClickListener(v -> {
            if (p.number <= 0) return;
            if (!sShowAllEmpty && !BulkFavorites.isFavorite(this, p.number)
                    && contentTotal(p.number) == 0) {
                sShowAllEmpty = true; // hidden empty — pehle dikhao
            }
            openProjectFromStatus(p.number);
        });
        return card;
    }

    private LinearLayout.LayoutParams statLp(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.leftMargin = leftMargin;
        return lp;
    }

    /** Card ka ek stats box: bara accent number + chhota label. */
    private LinearLayout statBox(int value, String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(BulkTheme.roundedBg(this, BulkTheme.accentSoft(this),
            14, 0, 0));
        box.setPadding(BulkTheme.dp(this, 6), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 6), BulkTheme.dp(this, 10));
        TextView num = new TextView(this);
        num.setText(String.valueOf(value));
        num.setTextSize(19);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setTextColor(BulkTheme.accent(this));
        num.setGravity(Gravity.CENTER);
        box.addView(num);
        TextView lab = new TextView(this);
        lab.setText(label);
        lab.setTextSize(10);
        lab.setTypeface(Typeface.DEFAULT_BOLD);
        lab.setTextColor(BulkTheme.textMuted(this));
        lab.setGravity(Gravity.CENTER);
        box.addView(lab);
        return box;
    }

    /**
     * Neeche wali chhoti row (icon + naam): "Show All
     * Projects" — empty (0/0/0) hidden projects dikhao;
     * on halat me "Hide Empty Projects" wapas chhupata hai.
     * Session toggle hai (persist nahi) — app restart par
     * default hidden hi rehta hai.
     */
    private LinearLayout showAllRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 11),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, BulkTheme.dp(this, 2), 0, BulkTheme.dp(this, 12));
        row.setLayoutParams(lp);
        ImageView eye = BulkTheme.icon(this, R.drawable.ic_bulk_eye,
            BulkTheme.accent(this), 18);
        eye.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        row.addView(eye);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, sShowAllEmpty
            ? BulkStrings.HIDE_EMPTY_PROJECTS
            : BulkStrings.SHOW_ALL_PROJECTS));
        label.setTextSize(13);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(BulkTheme.textMain(this));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        llp.leftMargin = BulkTheme.dp(this, 10);
        label.setLayoutParams(llp);
        row.addView(label);
        if (!sShowAllEmpty && mHiddenEmptyCount > 0) {
            TextView count = new TextView(this);
            count.setText(String.valueOf(mHiddenEmptyCount));
            count.setTextSize(12);
            count.setTypeface(Typeface.DEFAULT_BOLD);
            count.setTextColor(BulkTheme.textMuted(this));
            row.addView(count);
        }
        row.setClickable(true);
        row.setOnClickListener(v -> {
            sShowAllEmpty = !sShowAllEmpty;
            refreshList();
        });
        return row;
    }

    /** Search filter ek group par (tartib barqarar). */
    private java.util.List<BulkProjects.ProjectInfo> filterQuery(
            java.util.List<BulkProjects.ProjectInfo> group) {
        java.util.List<BulkProjects.ProjectInfo> out = new java.util.ArrayList<>();
        for (BulkProjects.ProjectInfo p : group) {
            if (BulkPreviewSource.matchesQuery(p.name, p.number, sQuery)) out.add(p);
        }
        return out;
    }

    /** Ek project panel list me lagao (tag = status scroll + drag nishan). */
    private void addPanel(BulkProjects.ProjectInfo p) {
        LinearLayout panel = projectPanel(p);
        panel.setTag(p.number); // v158: status box ka scroll nishan
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 12));
        panel.setLayoutParams(lp);
        mBody.addView(panel);
    }

    /**
     * v166 section header (approved preview): favorites par
     * sunehra star + "FAVORITES — HAMESHA UPAR", warna
     * "ALL PROJECTS — DRAG KARKE SORT KAREIN". Chhoti si row,
     * koi bara block nahi.
     */
    private LinearLayout sectionHeader(boolean favoritesSection) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(BulkTheme.dp(this, 4), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 4), BulkTheme.dp(this, 8));
        if (favoritesSection) {
            TextView star = new TextView(this);
            star.setText("★");
            star.setTextSize(13);
            star.setTextColor(0xFFF5A623);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.rightMargin = BulkTheme.dp(this, 6);
            star.setLayoutParams(slp);
            row.addView(star);
        }
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, favoritesSection
            ? BulkStrings.FAVORITES_HEADER : BulkStrings.ALL_PROJECTS_HEADER));
        label.setTextSize(11.5f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(BulkTheme.textMuted(this));
        row.addView(label);
        return row;
    }

    /**
     * v166: projects ko FAVORITES / ALL groups me baanto, dono
     * display tartib me. Bunyad BulkFavorites.applyOrder hai
     * (favorites pehle custom tartib me, baqi custom me,
     * unknown number tartib se). ALL group par v165 promotion
     * stable lagta hai (total >= 2 pehle, group ke andar
     * custom tartib barqarar). Number <= 0 walay ALL ke
     * aakhir me asal tartib se.
     */
    private void splitForDisplay(List<BulkProjects.ProjectInfo> projects,
                                 java.util.List<BulkProjects.ProjectInfo> favoritesOut,
                                 java.util.List<BulkProjects.ProjectInfo> restOut) {
        java.util.Map<Integer, BulkProjects.ProjectInfo> byNumber =
            new java.util.HashMap<>();
        java.util.List<Integer> numbers = new java.util.ArrayList<>();
        java.util.List<BulkProjects.ProjectInfo> invalid =
            new java.util.ArrayList<>();
        for (BulkProjects.ProjectInfo p : projects) {
            if (p == null) continue;
            if (p.number > 0 && !byNumber.containsKey(p.number)) {
                byNumber.put(p.number, p);
                numbers.add(p.number);
            } else if (p.number <= 0) {
                invalid.add(p);
            }
        }
        java.util.List<Integer> restNumbers = new java.util.ArrayList<>();
        for (Integer n : BulkFavorites.applyOrder(this, numbers)) {
            if (BulkFavorites.isFavorite(this, n)) {
                favoritesOut.add(byNumber.get(n));
            } else {
                restNumbers.add(n);
            }
        }
        int[] totals = new int[restNumbers.size()];
        for (int i = 0; i < restNumbers.size(); i++) {
            totals[i] = contentTotal(restNumbers.get(i));
        }
        for (Integer n : BulkFavorites.promoteStable(restNumbers, totals)) {
            restOut.add(byNumber.get(n));
        }
        restOut.addAll(invalid);
    }

    // ------------------------------------------------------------ v166 drag sort

    /**
     * Drag handle ka touch: panel ungli ke sath tairta hai
     * (translationY), drop par section ke andar nayi jagah
     * hisaab karke poori tartib BulkFavorites.saveCustomOrder
     * se mehfooz ho jati hai or list taaza banti hai. Section
     * ke bahar drag nahi jata — favorite hamesha favorites me,
     * baqi ALL me (star hi section badalta hai). Search ke
     * doran band hai. Koi nayi dependency nahi — aam
     * ScrollView + LinearLayout par hi chalta hai.
     */
    private boolean onDragTouch(final View panel, final int number,
                                MotionEvent e) {
        if (!mDragEnabled || panel == null || number <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mDragPanel = panel;
                mDragNumber = number;
                mDragStartRawY = e.getRawY();
                mDragLayoutTop = panel.getTop();
                panel.bringToFront();
                panel.setAlpha(0.96f);
                panel.setScaleX(1.015f);
                panel.setScaleY(1.015f);
                if (mListScroll != null) {
                    mListScroll.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mDragPanel != panel) return false;
                float dy = e.getRawY() - mDragStartRawY;
                float minTy = -mDragLayoutTop;
                float maxTy = mBody.getHeight() - panel.getHeight()
                    - mDragLayoutTop;
                panel.setTranslationY(Math.max(minTy, Math.min(maxTy, dy)));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mDragPanel != panel) return false;
                float centerY = mDragLayoutTop + panel.getTranslationY()
                    + panel.getHeight() / 2f;
                panel.setTranslationY(0f);
                panel.setAlpha(1f);
                panel.setScaleX(1f);
                panel.setScaleY(1f);
                mDragPanel = null;
                if (mListScroll != null) {
                    mListScroll.requestDisallowInterceptTouchEvent(false);
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    dropDragged(number, centerY);
                }
                return true;
            }
            default:
                return false;
        }
    }

    /** Drop: section ke andar nayi jagah -> poori tartib save -> list taaza. */
    private void dropDragged(int number, float centerY) {
        boolean favSection = mFavNumbers.contains(number);
        java.util.List<Integer> section = new java.util.ArrayList<>(
            favSection ? mFavNumbers : mAllNumbers);
        // Section ke baqi panels ke markaz (layout wale, asal jagah)
        java.util.List<Integer> others = new java.util.ArrayList<>();
        java.util.List<Float> centers = new java.util.ArrayList<>();
        for (Integer n : section) {
            if (n == number) continue;
            View v = panelForNumber(n);
            if (v == null) continue;
            others.add(n);
            centers.add(v.getTop() + v.getHeight() / 2f);
        }
        int insertAt = BulkFavorites.insertionIndex(centers, centerY);
        section.remove(Integer.valueOf(number));
        // others ki tartib section wali hi hai; insertAt ko
        // section ke index me badlo (dragged nikalne ke baad)
        section.add(Math.min(insertAt, section.size()), number);
        java.util.List<Integer> whole = new java.util.ArrayList<>();
        whole.addAll(favSection ? section : mFavNumbers);
        whole.addAll(favSection ? mAllNumbers : section);
        // Hidden empty projects display me nahi thay — un ki
        // purani custom jagah aakhir me mehfooz rakho taake
        // Show All par tartib na bigde
        for (Integer n : BulkFavorites.customOrder(this)) {
            if (!whole.contains(n)) whole.add(n);
        }
        BulkFavorites.saveCustomOrder(this, whole);
        refreshList();
    }

    /** List me is number wala panel view (tag se), warna null. */
    private View panelForNumber(int number) {
        if (mBody == null) return null;
        for (int i = 0; i < mBody.getChildCount(); i++) {
            View child = mBody.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof Integer && (Integer) tag == number) return child;
        }
        return null;
    }

    private LinearLayout emptyState() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackground(BulkTheme.glassPanel(this));
        panel.setPadding(BulkTheme.dp(this, 24), BulkTheme.dp(this, 24), BulkTheme.dp(this, 24), BulkTheme.dp(this, 24));
        TextView title = new TextView(this);
        title.setText(BulkStrings.t(this, BulkStrings.NO_PROJECTS));
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(BulkTheme.textMain(this));
        title.setGravity(Gravity.CENTER);
        panel.addView(title);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.format(this, BulkStrings.NO_PROJECTS_SUB,
            BulkStrings.t(this, BulkStrings.ADD_NEW_PROJECT_ZIP)));
        sub.setTextSize(12);
        sub.setTextColor(BulkTheme.textMuted(this));
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.setMargins(0, BulkTheme.dp(this, 4), 0, 0);
        sub.setLayoutParams(subLp);
        panel.addView(sub);
        return panel;
    }

    private LinearLayout projectPanel(final BulkProjects.ProjectInfo p) {
        final boolean expanded = p.number > 0 && p.number == sExpandedNumber;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(expanded ? BulkTheme.glassPanelStrong(this) : BulkTheme.glassPanel(this));
        panel.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14), BulkTheme.dp(this, 14), BulkTheme.dp(this, 14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setClickable(true);
        head.setOnClickListener(v -> {
            sExpandedNumber = expanded ? 0 : p.number; // 0 = koi khula nahi
            // v166: aakhri chuna hua project record (card design
            // hold hai — sirf record, screen par koi tabdeeli nahi)
            if (!expanded) BulkFavorites.recordSelected(this, p.number);
            refreshList();
        });

        // v132: DP — project ke asal frame ki chhoti preview.
        // SIRF DP par tap se bara preview popup khulta hai; baqi
        // row ka tap purana hi hai (expand / actions)
        if (p.number > 0) {
            View dp = BulkPreviewUi.dpView(this, p.number, 44);
            dp.setClickable(true);
            dp.setOnClickListener(v -> BulkPreviewUi.showPopup(this, p, false, null));
            // v166 preview: thumb mockup jaisa chauda (52x44)
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                BulkTheme.dp(this, 52), BulkTheme.dp(this, 44));
            dlp.rightMargin = BulkTheme.dp(this, 11);
            dp.setLayoutParams(dlp);
            head.addView(dp);
        }

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(p.name);
        name.setTextSize(14);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(BulkTheme.textMain(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);

        if (p.number > 0) {
            TextView counts = new TextView(this);
            counts.setText(countsSpans(p.number));
            counts.setTextSize(11);
            counts.setTypeface(Typeface.MONOSPACE);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.setMargins(0, BulkTheme.dp(this, 4), 0, 0);
            counts.setLayoutParams(cLp);
            texts.addView(counts);
        }
        head.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (p.number > 0) {
            // v166 (approved preview): chevron ki jagah star
            // (favorite toggle) + drag handle. Row ka tap ab bhi
            // expand hi karta hai (Run/Batch/Delete waisa hi).
            final boolean fav = BulkFavorites.isFavorite(this, p.number);
            TextView star = new TextView(this);
            star.setText(fav ? "★" : "☆");
            star.setTextSize(21);
            star.setGravity(Gravity.CENTER);
            star.setTextColor(fav ? 0xFFF5A623 : BulkTheme.textMuted(this));
            star.setContentDescription(fav ? "Favorite hatayo" : "Favorite karo");
            star.setLayoutParams(new LinearLayout.LayoutParams(
                BulkTheme.dp(this, 38), BulkTheme.dp(this, 44)));
            star.setClickable(true);
            star.setOnClickListener(v -> {
                BulkFavorites.toggle(this, p.number);
                refreshList();
            });
            head.addView(star);

            TextView handle = new TextView(this);
            handle.setText("≡");
            handle.setTextSize(20);
            handle.setGravity(Gravity.CENTER);
            handle.setTextColor(BulkTheme.textMuted(this));
            handle.setContentDescription("Drag karke sort karein");
            handle.setLayoutParams(new LinearLayout.LayoutParams(
                BulkTheme.dp(this, 34), BulkTheme.dp(this, 44)));
            // Panel abhi ban raha hai — touch ke waqt panel
            // khud hi closure se milta hai
            final LinearLayout panelRef = panel;
            handle.setOnTouchListener((v, e) -> onDragTouch(panelRef, p.number, e));
            head.addView(handle);
        } else {
            LinearLayout arrow = new LinearLayout(this);
            arrow.setGravity(Gravity.CENTER);
            arrow.setBackground(BulkTheme.arrowCircleBg(this));
            arrow.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 26), BulkTheme.dp(this, 26)));
            ImageView av = BulkTheme.icon(this, R.drawable.ic_bulk_chevron, BulkTheme.accent(this), 14);
            av.setLayoutParams(new LinearLayout.LayoutParams(BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
            arrow.addView(av);
            arrow.setRotation(expanded ? 90f : 0f);
            head.addView(arrow);
        }
        panel.addView(head);

        if (expanded) {
            View line = new View(this);
            line.setBackground(BulkTheme.hLine(this));
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, BulkTheme.dp(this, 0.6f)));
            lineLp.setMargins(0, BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 10));
            line.setLayoutParams(lineLp);
            panel.addView(line);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            // v127 RUN FILTER: 0 wallpapers wale project ka Run action
            // bilkul nahi dikhta (Batch/Delete par koi asar nahi).
            int wallCount = p.number > 0
                ? BulkProjects.countFiles(BulkProjects.wallpapersDir(p.number)) : 0;
            boolean first = true;
            if (BulkProjects.canRun(wallCount)) {
                TextView run = BulkTheme.primaryButton(this, BulkStrings.t(this, BulkStrings.RUN),
                    v -> BulkRunHelper.startRun(this, p));
                run.setTextSize(12);
                // v138: enable ka faisla bhi asal (run-time) command par
                setEnabledStyle(run, BulkProjects.effectiveCommand(p, "process") != null);
                actions.addView(run, actionLp(0));
                first = false;
            }

            // v138: Batch bhi snapshot alias par nahi — asal command
            // v151: Batch bhi BulkRunHelper se — pehle drop sync,
            // phir terminal session (Run wala hi rasta/view)
            TextView batch = BulkTheme.secondaryButton(this, BulkStrings.t(this, BulkStrings.BATCH),
                v -> showBatchNamePopup(p, () -> BulkRunHelper.startBatch(this, p)));
            batch.setTextSize(12);
            setEnabledStyle(batch, BulkProjects.effectiveCommand(p, "batch") != null);
            actions.addView(batch, actionLp(first ? 0 : BulkTheme.dp(this, 8)));

            TextView delete = new TextView(this);
            delete.setText(BulkStrings.t(this, BulkStrings.DELETE));
            delete.setTextSize(12);
            delete.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            delete.setTextColor(BulkTheme.danger(this));
            delete.setGravity(Gravity.CENTER);
            delete.setBackground(BulkTheme.dangerBg(this));
            delete.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 8), BulkTheme.dp(this, 8), BulkTheme.dp(this, 8));
            delete.setClickable(true);
            delete.setOnClickListener(v -> showDeletePopup(p));
            setEnabledStyle(delete, BulkProjects.effectiveCommand(p, "del") != null);
            actions.addView(delete, actionLp(BulkTheme.dp(this, 8)));

            panel.addView(actions);
            // v158: per-project Terminal row HATA di gayi (owner:
            // ab bekaar option) — us ka popup bhi sath gaya.
            // Dashboard wali Exit Terminals row alag cheez hai.
        }
        return panel;
    }

    /**
     * v154 (item 11 — sirf NAAM): Batch dabane par naam wala
     * popup. Field me default (auto) naam pehle se likha hota
     * hai, sath \u00D7 (clear) icon se field saaf karke apna
     * naam likha ja sakta hai, neeche Done. Chuna hua naam
     * engine folder ki ".batch_name" file se runner tak jata
     * hai or batch folder usi naam se banta hai — files apne
     * purane naamon/silsile ke sath EK hi flat folder me jati
     * hain. Batch ka baqi flow 100% original hai.
     */
    private void showBatchNamePopup(final BulkProjects.ProjectInfo p,
                                    final Runnable proceed) {
        if (p == null || p.number <= 0) return;
        final Dialog dialog = new Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            p.name + " — " + BulkStrings.t(this, BulkStrings.BATCH_NAME), dialog);

        LinearLayout fieldRow = new LinearLayout(this);
        fieldRow.setOrientation(LinearLayout.HORIZONTAL);
        fieldRow.setGravity(Gravity.CENTER_VERTICAL);
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setText(BulkProjects.defaultBatchName(
            BulkProjects.warehouseDir(p.number), p.number));
        field.setSingleLine(true);
        field.setTextSize(14);
        field.setTextColor(BulkTheme.textMain(this));
        field.setSelectAllOnFocus(true);
        fieldRow.addView(field, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView clear = new TextView(this);
        clear.setText("\u00D7");
        clear.setTextSize(20);
        clear.setGravity(Gravity.CENTER);
        clear.setTextColor(BulkTheme.textMuted(this));
        clear.setClickable(true);
        clear.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 36), BulkTheme.dp(this, 36)));
        clear.setOnClickListener(v -> {
            field.setText("");
            field.requestFocus();
        });
        fieldRow.addView(clear);
        panel.addView(fieldRow);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = BulkTheme.dp(this, 10);
        row.setLayoutParams(rowLp);
        TextView cancel = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.CANCEL), v -> dialog.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = BulkTheme.dp(this, 5);
        cancel.setLayoutParams(cLp);
        row.addView(cancel);
        TextView done = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.DONE_BTN), v -> {
                BulkProjects.writeBatchName(p.number, field.getText().toString());
                dialog.dismiss();
                if (proceed != null) proceed.run();
            });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dLp.leftMargin = BulkTheme.dp(this, 5);
        done.setLayoutParams(dLp);
        row.addView(done);
        panel.addView(row);

        BulkTheme.showPanelDialog(this, panel);
    }

    private LinearLayout.LayoutParams actionLp(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(leftMargin, 0, 0, 0);
        return lp;
    }

    private void setEnabledStyle(TextView b, boolean enabled) {
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.4f);
        b.setClickable(enabled);
    }

    /** Counts line design ke spans ke sath: labels sub, numbers bold (Mockups accent). */
    private SpannableStringBuilder countsSpans(int n) {
        File dir = BulkProjects.projectDir(n);
        int w = BulkProjects.countFiles(new File(dir, n + "_wallpapers"));
        // v154: Mockups/Ready ab engine folders se NAHI — TermuxMod
        // ke EK hi "Pairs" folder se, number ki parity par
        // (odd = Mockups, even = Ready)
        // v158: folder-system project ho to outputCounts khud
        // us ke shared folders (N_Mockups/N_Ready_Wallpapers)
        // gin deta hai — yahan koi alag branch nahi
        int[] pairs = BulkProjects.outputCounts(n);
        int m = pairs[0];
        int r = pairs[1];

        SpannableStringBuilder sb = new SpannableStringBuilder();
        java.util.List<int[]> ranges = new java.util.ArrayList<>();
        java.util.List<Integer> colors = new java.util.ArrayList<>();
        appendCount(sb, ranges, colors, "Wallpapers: ", String.valueOf(w), BulkTheme.textMain(this));
        sb.append(" · ");
        appendCount(sb, ranges, colors, "Mockups: ", String.valueOf(m), BulkTheme.accent(this));
        sb.append(" · ");
        appendCount(sb, ranges, colors, "Ready: ", String.valueOf(r), BulkTheme.textMain(this));
        // Pehle poori line ka base rang (labels + dots), phir numbers ke rang us ke upar
        sb.setSpan(new ForegroundColorSpan(BulkTheme.textSub(this)), 0, sb.length(),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (int i = 0; i < ranges.size(); i++) {
            int[] rg = ranges.get(i);
            sb.setSpan(new ForegroundColorSpan(colors.get(i)), rg[0], rg[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), rg[0], rg[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private void appendCount(SpannableStringBuilder sb, java.util.List<int[]> ranges,
                             java.util.List<Integer> colors, String label, String value, int valueColor) {
        sb.append(label);
        int vStart = sb.length();
        sb.append(value);
        ranges.add(new int[]{vStart, sb.length()});
        colors.add(valueColor);
    }

    private List<BulkProjects.ProjectInfo> loadProjects() {
        try {
            return BulkProjects.mergeProjects(ProjectsLauncher.readProjectsList(), BulkProjects.scanDiskProjects());
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Projects parhne me masla: " + e.getMessage());
            return java.util.Collections.emptyList();
        }
    }

    /**
     * v163: ek project ke content ka majmooa — bilkul card wali
     * ginti (Wallpapers: engine ka <N>_wallpapers folder;
     * Mockups/Ready: outputCounts, jo folder-system par shared
     * N_Mockups / N_Ready_Wallpapers khud gin deta hai).
     */
    private int contentTotal(int n) {
        File dir = BulkProjects.projectDir(n);
        int w = BulkProjects.countFiles(new File(dir, n + "_wallpapers"));
        int[] pairs = BulkProjects.outputCounts(n);
        return w + pairs[0] + pairs[1];
    }

    // v166: display tartib ab splitForDisplay banata hai
    // (favorites custom tartib me upar, ALL me v165 promotion
    // stable) — purana orderForDisplay is liye gaya.

    // ------------------------------------------------------------ v133 Delete popup

    /**
     * Delete popup: runner ke apne delete-menu ke radio options
     * (BulkDeleteMenu — script ke hisab se). Kuch NAHI chalta jab
     * tak Done na dabay; Cancel / X = koi action nahi. Option 1
     * pehle se select. Done par:
     *   - aam choice: del command console popup me, digit printf se
     *     pipe karke;
     *   - Warehouse choice: script batch ka sawal poochta hai, is
     *     liye command terminal par interactive jati hai (bina pipe).
     */
    private void showDeletePopup(final BulkProjects.ProjectInfo p) {
        // v138: asal delete command run ke waqt banti hai (snapshot
        // alias kabhi execute nahi hoti — popup wala rasta
        // non-interactive bash hai, wahan alias chalta hi nahi)
        if (p == null || p.number <= 0
            || BulkProjects.effectiveCommand(p, "del") == null) return;
        final String script = BulkProjects.resolveScript(p.number);
        final List<BulkDeleteMenu.Option> options = BulkDeleteMenu.optionsFor(script);
        final int[] selected = {options.get(0).digit};

        final Dialog dialog = new Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            p.name + " — " + BulkStrings.t(this, BulkStrings.DELETE), dialog);

        final LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        panel.addView(group);
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            group.removeAllViews();
            for (final BulkDeleteMenu.Option o : options) {
                group.addView(deleteOptionRow(o, o.digit == selected[0],
                    () -> { selected[0] = o.digit; refresh[0].run(); }));
            }
        };
        refresh[0].run();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = BulkTheme.dp(this, 6);
        row.setLayoutParams(rowLp);
        TextView cancel = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.CANCEL), v -> dialog.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = BulkTheme.dp(this, 5);
        cancel.setLayoutParams(cLp);
        row.addView(cancel);
        TextView done = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.DONE_BTN), v -> {
                dialog.dismiss();
                // v138: dono raston (terminal Warehouse + popup pipe)
                // par asal command — snapshot ki bare alias kabhi nahi
                final String delCmd = BulkProjects.effectiveCommand(p, "del");
                if (BulkDeleteMenu.isWarehouse(script, selected[0])) {
                    runInTerminal(delCmd);
                } else {
                    String piped = BulkRunSettings.buildPipedCommand(delCmd,
                        java.util.Collections.singletonList(String.valueOf(selected[0])));
                    BulkRunHelper.runCommandInPopup(this, p, piped);
                }
            });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dLp.leftMargin = BulkTheme.dp(this, 5);
        done.setLayoutParams(dLp);
        row.addView(done);
        panel.addView(row);

        BulkTheme.showPanelDialog(this, panel);
    }

    /** Delete popup ki radio row (Run Settings wali hi shakal: ●/○ + label). */
    private LinearLayout deleteOptionRow(final BulkDeleteMenu.Option o, boolean selected,
                                         final Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(selected ? BulkTheme.secondaryBg(this) : BulkTheme.pillBg(this));
        // v136: compact radio rows (Run Settings wali hi height family)
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = BulkTheme.dp(this, 6);
        row.setLayoutParams(lp);

        TextView dot = new TextView(this);
        dot.setText(selected ? "●" : "○");
        dot.setTextColor(selected ? BulkTheme.accent(this) : BulkTheme.textMuted(this));
        dot.setTextSize(13);
        row.addView(dot);

        TextView label = new TextView(this);
        label.setText(o.digit + ".  " + o.label);
        label.setTextColor(BulkTheme.textMain(this));
        label.setTextSize(13.5f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.leftMargin = BulkTheme.dp(this, 9);
        label.setLayoutParams(llp);
        row.addView(label);

        row.setOnClickListener(v -> { if (onTap != null) onTap.run(); });
        return row;
    }

    // ------------------------------------------------------------ v162 Project popup

    /**
     * v162 (owner ki approved design) — neeche wale "Project"
     * button ka popup: app ki apni choice-popup shakal
     * (BulkTheme.showChoice) — Add Project (ZIP) purana add
     * flow hi hai, Remove Project purana remove popup hi
     * (multi-select + Recycle Bin). Alag Remove Project row
     * (v138-v161) is liye khatam ho gayi.
     */
    private void showProjectPopup() {
        BulkTheme.showChoice(this, BulkStrings.t(this, BulkStrings.PROJECT_BTN),
            new String[]{
                BulkStrings.t(this, BulkStrings.ADD_PROJECT_ZIP),
                BulkStrings.t(this, BulkStrings.REMOVE_PROJECT)},
            idx -> {
                if (idx == 0) openAddProject();
                else if (idx == 1) showRemoveProjectPicker();
            });
    }

    /** Add Project (ZIP) wali screen — purana bottom-button wala flow, bilkul waisa hi. */
    private void openAddProject() {
        try {
            startActivity(new Intent(this, BulkAddProjectActivity.class));
        } catch (Exception e) {
            Toast.makeText(this, "Project add wali screen nahi khul saki.", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------ v155: Status strip + popup

    /**
     * v155 (PURE): status entries — {number, ready} jore, input
     * order me. number <= 0 wale skip; onlyPositive ho to
     * ready <= 0 wale bhi skip. Null / lambai ka farq mehfooz.
     */
    static java.util.List<int[]> statusEntries(int[] numbers, int[] readyCounts,
                                               boolean onlyPositive) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        if (numbers == null || readyCounts == null) return out;
        int len = Math.min(numbers.length, readyCounts.length);
        for (int i = 0; i < len; i++) {
            if (numbers[i] <= 0) continue;
            if (onlyPositive && readyCounts[i] <= 0) continue;
            out.add(new int[]{numbers[i], readyCounts[i]});
        }
        return out;
    }

    /** v155 (PURE): strip ka compact text — "P1 6 · P18 5 · P20 5"; khaali par "". */
    static String statusStripText(java.util.List<int[]> entries) {
        if (entries == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int[] e : entries) {
            if (e == null || e.length < 2) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append('P').append(e[0]).append(' ').append(e[1]);
        }
        return sb.toString();
    }

    /** v155 (PURE): popup ki rows — har row me zyada se zyada 2 entries (do column). */
    static java.util.List<java.util.List<int[]>> statusPairRows(
            java.util.List<int[]> entries) {
        java.util.List<java.util.List<int[]>> rows = new java.util.ArrayList<>();
        if (entries == null) return rows;
        for (int i = 0; i < entries.size(); i += 2) {
            java.util.List<int[]> row = new java.util.ArrayList<>();
            row.add(entries.get(i));
            if (i + 1 < entries.size()) row.add(entries.get(i + 1));
            rows.add(row);
        }
        return rows;
    }

    /** v158 (PURE): status box ki chaudi — screen par ek waqt me bilkul 4 boxes. */
    static int statusBoxWidthPx(int screenWidthPx, int sideMarginsPx, int gapPx) {
        int avail = screenWidthPx - sideMarginsPx - 3 * gapPx;
        return Math.max(0, avail / 4);
    }

    /**
     * v163 (PURE): ADAPTIVE status box chaudi — kitne boxes
     * qualify hue, usi hisaab se: 1 = poori chaudi, 2 = aadhi
     * aadhi, 3–4 = compact row (sab fit), 4 se zyada = purani
     * 4-visible wali chaudi (baqi swipe se). count <= 0 → 0.
     */
    static int statusBoxWidthForCount(int count, int screenWidthPx,
                                      int sideMarginsPx, int gapPx) {
        if (count <= 0) return 0;
        int avail = screenWidthPx - sideMarginsPx;
        if (count == 1) return Math.max(0, avail);
        if (count == 2) return Math.max(0, (avail - gapPx) / 2);
        if (count <= 4) return Math.max(0, (avail - (count - 1) * gapPx) / count);
        return statusBoxWidthPx(screenWidthPx, sideMarginsPx, gapPx);
    }

    /**
     * v163 (PURE): status box ka size tier — 0 = bara (1 box),
     * 1 = darmiyana (2 boxes), 2 = compact (3 ya zyada). Text
     * or padding tier se banti hai: chhote box me text bhi
     * naram se chhota, magar numaya rehta hai.
     */
    static int statusBoxTier(int count) {
        if (count <= 1) return 0;
        if (count == 2) return 1;
        return 2;
    }

    /**
     * v158: Status ki jagah boxes wali row — horizontally
     * scrollable, har project ka ek chhota box (naam + neeche
     * Ready ka saada number). Ek waqt me 4 boxes dikhte hain,
     * baqi swipe se. Purani strip + us ka popup gaya (owner ki
     * approved design); ginti cards wali hi outputCounts hai
     * (folder-system samet).
     */
    private View buildStatusStrip() {
        mStatusStrip = new LinearLayout(this);
        mStatusStrip.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(mStatusStrip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(BulkTheme.dp(this, 18), BulkTheme.dp(this, 10),
            BulkTheme.dp(this, 18), 0);
        scroller.setLayoutParams(lp);
        mStatusScroller = scroller;
        return scroller;
    }

    /**
     * v162 (PURE): status BOXES ke entries — {number, ready}
     * jore, input order me. Sirf wohi projects aate hain jin
     * ke paas asal outputs hain (mockups + ready > 0) — khaali
     * project ka box nahi banta (owner ki approved design).
     * Box me dikhne wala number hamesha Ready count hi hai.
     * number <= 0 / null / lambai ka farq mehfooz.
     */
    static java.util.List<int[]> statusBoxEntries(int[] numbers, int[] mockups,
                                                  int[] readyCounts) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        if (numbers == null || mockups == null || readyCounts == null) return out;
        int len = Math.min(numbers.length,
            Math.min(mockups.length, readyCounts.length));
        for (int i = 0; i < len; i++) {
            if (numbers[i] <= 0) continue;
            if (mockups[i] + readyCounts[i] <= 0) continue;
            out.add(new int[]{numbers[i], readyCounts[i]});
        }
        return out;
    }

    /** Boxes taaza karo — cards wali hi output ginti (Mockups + Ready). */
    private void refreshStatusStrip(List<BulkProjects.ProjectInfo> projects) {
        if (mStatusStrip == null) return;
        int size = projects != null ? projects.size() : 0;
        int[] numbers = new int[size];
        int[] mockups = new int[size];
        int[] ready = new int[size];
        for (int i = 0; i < size; i++) {
            BulkProjects.ProjectInfo p = projects.get(i);
            numbers[i] = p != null ? p.number : 0;
            if (numbers[i] > 0) {
                int[] counts = BulkProjects.outputCounts(numbers[i]);
                mockups[i] = counts[0];
                ready[i] = counts[1];
            }
        }
        mStatusNumbers = numbers;
        mStatusReady = ready;

        mStatusStrip.removeAllViews();
        // v162: boxes sirf un projects ke jin me kuch para ho;
        // koi qualify na kare to poori strip hi gayab
        java.util.List<int[]> all = statusBoxEntries(numbers, mockups, ready);
        if (mStatusScroller != null) {
            mStatusScroller.setVisibility(
                all.isEmpty() ? View.GONE : View.VISIBLE);
        }
        // v163: adaptive sizing — qualify karne wale boxes ki
        // tadaad se chaudi + size tier (1 = full-width, 2 = half,
        // 3–4 = compact row, zyada = 4 visible + swipe)
        int boxW = statusBoxWidthForCount(all.size(),
            getResources().getDisplayMetrics().widthPixels,
            BulkTheme.dp(this, 36), BulkTheme.dp(this, 8));
        int tier = statusBoxTier(all.size());
        for (int i = 0; i < all.size(); i++) {
            int[] e = all.get(i);
            mStatusStrip.addView(statusBox(e[0], e[1], boxW, tier,
                i == all.size() - 1));
        }
        BulkFonts.applyToTree(this, mStatusStrip);
    }

    /**
     * v163: ek status box — PREMIUM DARK card (BulkPremiumBoxDrawable:
     * charcoal gradient + accent glow + grain + glossy edge + soft
     * shadow). Text ki asal tartib wahi: beech me, upar project
     * naam (safed, bold), neeche bara Ready number theme accent
     * me — koi image nahi, koi extra caption nahi. Size tier ke
     * hisaab se text/padding: tier 0 (1 box) sab se bara magar
     * height mo'tadil, tier 1 (2 boxes) darmiyana, tier 2
     * (3+) compact — number phir bhi numaya bara rehta hai.
     * Tap ka rawaiya bilkul waisa hi (openProjectFromStatus).
     */
    private View statusBox(final int number, int ready, int widthPx,
                           int tier, boolean last) {
        int padH = tier == 0 ? 12 : (tier == 1 ? 10 : 6);
        int padV = tier == 0 ? 14 : (tier == 1 ? 12 : 9);
        float nameSp = tier == 0 ? 15f : (tier == 1 ? 14f : 12.5f);
        float countSp = tier == 0 ? 30f : (tier == 1 ? 26f : 21f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(new BulkPremiumBoxDrawable(
            BulkTheme.accent(this), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 6)));
        box.setPadding(BulkTheme.dp(this, padH), BulkTheme.dp(this, padV),
            BulkTheme.dp(this, padH), BulkTheme.dp(this, padV));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            widthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!last) lp.rightMargin = BulkTheme.dp(this, 8);
        box.setLayoutParams(lp);
        TextView name = new TextView(this);
        name.setText("Project " + number);
        name.setTextSize(nameSp);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        // Dark card har theme me dark hai — naam hamesha safed
        name.setTextColor(0xFFF4F4F8);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        box.addView(name);
        TextView count = new TextView(this);
        count.setText(String.valueOf(ready)); // saada number — koi bracket/label nahi
        count.setTextSize(countSp);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextColor(BulkTheme.accent(this));
        count.setGravity(Gravity.CENTER);
        box.addView(count);
        box.setClickable(true);
        box.setOnClickListener(v -> openProjectFromStatus(number));
        return box;
    }

    /** v158: box tap — us project ka card khol kar wahan scroll. */
    private void openProjectFromStatus(final int number) {
        if (number <= 0) return;
        sExpandedNumber = number;
        if (!sQuery.isEmpty()) {
            // Filter laga ho to card list me ho hi na — pehle saaf
            sQuery = "";
            if (mSearchField != null) mSearchField.setText("");
        }
        refreshList();
        if (mListScroll == null || mBody == null) return;
        mBody.post(() -> {
            for (int i = 0; i < mBody.getChildCount(); i++) {
                View child = mBody.getChildAt(i);
                Object tag = child.getTag();
                if (tag instanceof Integer && (Integer) tag == number) {
                    mListScroll.smoothScrollTo(0, child.getTop());
                    break;
                }
            }
        });
    }

    /**
     * v154 — Remove popup: upar tamam projects ki checkbox
     * list (kitne bhi select karke ek sath Recycle Bin me),
     * neeche USI popup me Recycle Bin ki list — har entry ke
     * sath Restore or Delete Forever. Removal = bin me move
     * (BulkProjectInstaller.removeProjectToBin); permanent
     * delete sirf bin ke andar se hota hai.
     */
    private void showRemoveProjectPicker() {
        final Dialog dialog = new Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.REMOVE_PROJECT), dialog);
        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        panel.addView(content);

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            content.removeAllViews();
            final java.util.List<BulkProjects.ProjectInfo> projects =
                new java.util.ArrayList<>();
            for (BulkProjects.ProjectInfo p : loadProjects()) {
                if (p != null && p.number > 0) projects.add(p);
            }
            final java.util.Set<Integer> checked = new java.util.HashSet<>();
            final TextView[] removeBtn = new TextView[1];

            ScrollView scroll = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (final BulkProjects.ProjectInfo p : projects) {
                list.addView(removeCheckRow(p, on -> {
                    if (on) checked.add(p.number); else checked.remove(p.number);
                    if (removeBtn[0] != null) {
                        setEnabledStyle(removeBtn[0], !checked.isEmpty());
                    }
                }));
            }
            if (projects.isEmpty()) {
                TextView none = new TextView(this);
                none.setText(BulkStrings.t(this, BulkStrings.NO_PROJECTS));
                none.setTextColor(BulkTheme.textMuted(this));
                none.setTextSize(13);
                list.addView(none);
            }
            scroll.addView(list);
            int scrollH = projects.size() > 5
                ? (int) (getResources().getDisplayMetrics().heightPixels * 0.38)
                : ViewGroup.LayoutParams.WRAP_CONTENT;
            content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, scrollH));

            TextView remove = new TextView(this);
            remove.setText(BulkStrings.t(this, BulkStrings.REMOVE_SELECTED));
            remove.setTextSize(13);
            remove.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            remove.setTextColor(BulkTheme.danger(this));
            remove.setGravity(Gravity.CENTER);
            remove.setBackground(BulkTheme.dangerBg(this));
            remove.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 9),
                BulkTheme.dp(this, 8), BulkTheme.dp(this, 9));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.topMargin = BulkTheme.dp(this, 6);
            remove.setLayoutParams(rLp);
            removeBtn[0] = remove;
            setEnabledStyle(remove, false);
            remove.setOnClickListener(v -> {
                if (checked.isEmpty()) return;
                final java.util.List<BulkProjects.ProjectInfo> sel =
                    new java.util.ArrayList<>();
                StringBuilder names = new StringBuilder();
                for (BulkProjects.ProjectInfo p : projects) {
                    if (checked.contains(p.number)) {
                        sel.add(p);
                        if (names.length() > 0) names.append(", ");
                        names.append(p.name);
                    }
                }
                BulkTheme.showConfirm(this,
                    BulkStrings.t(this, BulkStrings.REMOVE_PROJECT),
                    names + " — Recycle Bin me chale jayenge. TermuxMod ki"
                        + " images mehfooz rahengi.",
                    BulkStrings.t(this, BulkStrings.REMOVE_BTN), true,
                    () -> new Thread(() -> {
                        int moved = 0;
                        for (BulkProjects.ProjectInfo p : sel) {
                            try {
                                BulkProjectInstaller.removeProjectToBin(
                                    this, p.number, p.name);
                                moved++;
                            } catch (Exception e) {
                                Logger.logError(LOG_TAG, "Bin move fail Project "
                                    + p.number + ": " + e.getMessage());
                            }
                        }
                        final int doneCount = moved;
                        runOnUiThread(() -> {
                            Toast.makeText(this, BulkStrings.format(this,
                                BulkStrings.REMOVED_TO_BIN_FMT, doneCount),
                                Toast.LENGTH_SHORT).show();
                            refreshList();
                            rebuild[0].run();
                        });
                    }).start());
            });
            content.addView(remove);

            // ---- Recycle Bin section (usi popup ke andar)
            TextView binTitle = new TextView(this);
            binTitle.setText(BulkStrings.t(this, BulkStrings.RECYCLE_BIN));
            binTitle.setTextSize(13.5f);
            binTitle.setTypeface(Typeface.DEFAULT_BOLD);
            binTitle.setTextColor(BulkTheme.textMain(this));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = BulkTheme.dp(this, 14);
            binTitle.setLayoutParams(bLp);
            content.addView(binTitle);

            java.util.List<Integer> bin = BulkRecycleBin.entries();
            if (bin.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText(BulkStrings.t(this, BulkStrings.BIN_EMPTY));
                empty.setTextColor(BulkTheme.textMuted(this));
                empty.setTextSize(12.5f);
                LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                eLp.topMargin = BulkTheme.dp(this, 4);
                empty.setLayoutParams(eLp);
                content.addView(empty);
            } else {
                for (final int bn : bin) {
                    content.addView(binEntryRow(bn, rebuild[0]));
                }
            }
        };
        rebuild[0].run();
        BulkTheme.showPanelDialog(this, panel);
    }

    private interface CheckChange { void onChange(boolean on); }

    /** Remove popup ki checkbox wali project row. */
    private LinearLayout removeCheckRow(final BulkProjects.ProjectInfo p,
                                        final CheckChange onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(lp);
        row.setClickable(true);
        final android.widget.CheckBox cb = new android.widget.CheckBox(this);
        cb.setOnCheckedChangeListener((button, on) -> onChange.onChange(on));
        row.addView(cb);
        TextView name = new TextView(this);
        name.setText(p.name);
        name.setTextColor(BulkTheme.textMain(this));
        name.setTextSize(13.5f);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(name, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> cb.toggle());
        return row;
    }

    /** Recycle Bin ki ek entry: naam + Restore + Delete Forever. */
    private LinearLayout binEntryRow(final int n, final Runnable rebuild) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 8), BulkTheme.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = BulkTheme.dp(this, 8);
        row.setLayoutParams(lp);
        TextView name = new TextView(this);
        name.setText(BulkRecycleBin.displayName(n));
        name.setTextColor(BulkTheme.textMain(this));
        name.setTextSize(13.5f);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(name, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final String entryName = BulkRecycleBin.displayName(n);
        TextView restore = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.RESTORE), v -> new Thread(() -> {
                boolean ok = BulkRecycleBin.restoreProject(this, n);
                runOnUiThread(() -> {
                    if (ok) {
                        Toast.makeText(this, entryName + " wapas aa gaya",
                            Toast.LENGTH_SHORT).show();
                    }
                    refreshList();
                    rebuild.run();
                });
            }).start());
        restore.setTextSize(11.5f);
        row.addView(restore);
        TextView del = new TextView(this);
        del.setText(BulkStrings.t(this, BulkStrings.DELETE_FOREVER));
        del.setTextSize(11.5f);
        del.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        del.setTextColor(BulkTheme.danger(this));
        del.setGravity(Gravity.CENTER);
        del.setBackground(BulkTheme.dangerBg(this));
        del.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 8), BulkTheme.dp(this, 8));
        del.setClickable(true);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.leftMargin = BulkTheme.dp(this, 6);
        del.setLayoutParams(dLp);
        del.setOnClickListener(v -> BulkTheme.showConfirm(this,
            BulkStrings.t(this, BulkStrings.DELETE_FOREVER),
            BulkRecycleBin.displayName(n),
            BulkStrings.t(this, BulkStrings.DELETE), true,
            () -> {
                BulkRecycleBin.deleteForever(n);
                rebuild.run();
            }));
        row.addView(del);
        return row;
    }

    /** Command ko terminal me chalao — TermuxActivity khol kar wahan type ho jati hai. */
    private void runInTerminal(String command) {
        if (command == null) return;
        try {
            Intent intent = new Intent(this, TermuxActivity.class);
            intent.putExtra(BulkDashboardActivity.EXTRA_RUN_COMMAND, command);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Terminal nahi khul saka.", Toast.LENGTH_SHORT).show();
        }
    }
}
