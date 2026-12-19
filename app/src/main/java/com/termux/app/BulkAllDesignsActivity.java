package com.termux.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Termux Mod (v166 final) — "All Designs" screen (approved
 * previews all-designs-list / all-designs-grid /
 * all-designs-full): saaray designs ek jagah, upar search
 * ("Design search karein...") or list/grid toggle pill.
 *
 * List: Designs screen jaisi rows (thumb, "Design N",
 * Wallpapers/Mockups/Ready counts, chevron). Grid: 2-column
 * cards (bari thumbnail, "Design N", "N mockups - N ready").
 * Toggle SESSION-only hai (static, persist nahi — Show All /
 * Show More Options wala hi pattern); default list hai
 * (pehla preview).
 *
 * Design tap par full preview khulta hai (dark full-screen,
 * preview jaisa): EK full image asal ratio par FIT_CENTER —
 * crop kabhi nahi — "Design N", close button, neeche counts.
 * Full preview SIRF show ke liye hai — koi Run button nahi.
 *
 * Preview me empty (0 wale) designs bhi dikhte hain — is
 * liye yahan empty-hide NAHI hai: ye gallery hai, saaray
 * designs hamesha dikhte hain, search hi filter hai.
 * Tartib number ke hisab se (1, 2, 3...) preview jaisi.
 * Thumbnail source wahi DP wala (BulkPreviewUi: saved / sab
 * se nayi asal mockup / bundled preview / number).
 */
public class BulkAllDesignsActivity extends Activity {

    private static final String LOG_TAG = "BulkAllDesignsScreen";
    private static final int COLUMNS = 2;

    /** Session toggle: false = list (default), true = grid. */
    private static boolean sGridMode = false;

    private LinearLayout mBody;
    private TextView mSubtitle;
    private LinearLayout mListSegment;
    private LinearLayout mGridSegment;
    private String mQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(BulkStrings.t(this, BulkStrings.ALL_DESIGNS));
        buildShell();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh(); // counts + thumbnails taaza
    }

    private void buildShell() {
        BulkTheme.applyWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));

        // Header (preview): back gol button + title/subtitle
        // + list/grid toggle pill (chuna hua hissa green)
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 20), BulkTheme.dp(this, 10));
        bar.addView(BulkTheme.circleButton(this, R.drawable.ic_bulk_back, 34,
            v -> finish()));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMargins(BulkTheme.dp(this, 10), 0, BulkTheme.dp(this, 8), 0);
        titles.setLayoutParams(tlp);
        TextView t = new TextView(this);
        t.setText(BulkStrings.t(this, BulkStrings.ALL_DESIGNS));
        t.setTextSize(20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(BulkTheme.textMain(this));
        titles.addView(t);
        mSubtitle = new TextView(this);
        mSubtitle.setTextSize(12);
        mSubtitle.setTextColor(BulkTheme.textMuted(this));
        titles.addView(mSubtitle);
        bar.addView(titles);
        bar.addView(togglePill());
        root.addView(bar);

        // Search pill (preview): icon + field, likhte hi filter
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(BulkTheme.pillBg(this));
        searchRow.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 4),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 4));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.setMargins(BulkTheme.dp(this, 18), BulkTheme.dp(this, 4),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 6));
        searchRow.setLayoutParams(srLp);
        ImageView searchIcon = BulkTheme.icon(this, R.drawable.ic_bulk_search,
            BulkTheme.textMuted(this), 18);
        searchIcon.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        searchRow.addView(searchIcon);
        EditText field = new EditText(this);
        field.setHint(BulkStrings.t(this, BulkStrings.ALL_DESIGNS_SEARCH));
        field.setSingleLine(true);
        field.setTextSize(13.5f);
        field.setTextColor(BulkTheme.textMain(this));
        field.setHintTextColor(BulkTheme.textMuted(this));
        field.setBackground(null);
        field.setPadding(BulkTheme.dp(this, 10), BulkTheme.dp(this, 9),
            BulkTheme.dp(this, 6), BulkTheme.dp(this, 9));
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {
                mQuery = cs == null ? "" : cs.toString();
                refresh();
            }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        searchRow.addView(field, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(searchRow);

        ScrollView scroll = new ScrollView(this);
        mBody = new LinearLayout(this);
        mBody.setOrientation(LinearLayout.VERTICAL);
        mBody.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 16));
        scroll.addView(mBody);
        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        refresh();
        BulkFonts.apply(this);
    }

    /** List/grid toggle pill (preview): menu icon | grid icon. */
    private LinearLayout togglePill() {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(BulkTheme.roundedBg(this, BulkTheme.glassBg(this),
            999, BulkTheme.accentBorder(this), 1));
        pill.setPadding(BulkTheme.dp(this, 3), BulkTheme.dp(this, 3),
            BulkTheme.dp(this, 3), BulkTheme.dp(this, 3));
        mListSegment = toggleSegment(R.drawable.ic_bulk_menu, false);
        mGridSegment = toggleSegment(R.drawable.ic_bulk_grid, true);
        pill.addView(mListSegment);
        pill.addView(mGridSegment);
        paintToggle();
        return pill;
    }

    private LinearLayout toggleSegment(int iconRes, final boolean grid) {
        LinearLayout seg = new LinearLayout(this);
        seg.setGravity(Gravity.CENTER);
        seg.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 44), BulkTheme.dp(this, 34)));
        seg.setTag(iconRes);
        seg.setClickable(true);
        seg.setOnClickListener(v -> {
            if (sGridMode == grid) return;
            sGridMode = grid;
            paintToggle();
            refresh();
        });
        return seg;
    }

    /** Chuna hua segment green pill + safed icon, doosra saada. */
    private void paintToggle() {
        paintSegment(mListSegment, !sGridMode);
        paintSegment(mGridSegment, sGridMode);
    }

    private void paintSegment(LinearLayout seg, boolean selected) {
        if (seg == null) return;
        seg.removeAllViews();
        seg.setBackground(selected
            ? BulkTheme.roundedBg(this, BulkTheme.accent(this), 999,
                Color.TRANSPARENT, 0)
            : null);
        int iconRes = (Integer) seg.getTag();
        ImageView iv = BulkTheme.icon(this, iconRes,
            selected ? BulkTheme.onAccent(this) : BulkTheme.textMuted(this), 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        seg.addView(iv);
    }

    /** List ya grid dobara banti hai — saaray designs, search ke sath. */
    private void refresh() {
        if (mBody == null) return;
        mBody.removeAllViews();
        List<BulkProjects.ProjectInfo> all = loadDesigns();
        int total = 0;
        List<BulkProjects.ProjectInfo> designs = new ArrayList<>();
        for (BulkProjects.ProjectInfo p : all) {
            if (p == null || p.number <= 0) continue;
            total++;
            if (BulkPreviewSource.matchesQuery(p.displayName(), p.number, mQuery)) {
                designs.add(p);
            }
        }
        if (mSubtitle != null) {
            mSubtitle.setText(BulkStrings.format(this,
                BulkStrings.ALL_DESIGNS_SUBTITLE, total));
        }
        if (designs.isEmpty()) {
            TextView none = new TextView(this);
            none.setText(BulkStrings.t(this, mQuery.trim().isEmpty()
                ? BulkStrings.NO_PROJECTS : BulkStrings.NO_MATCHING));
            none.setTextColor(BulkTheme.textMuted(this));
            none.setTextSize(13);
            none.setGravity(Gravity.CENTER);
            none.setPadding(0, BulkTheme.dp(this, 24), 0, 0);
            mBody.addView(none);
            BulkFonts.applyToTree(this, mBody);
            return;
        }
        if (sGridMode) {
            refreshGrid(designs);
        } else {
            refreshList(designs);
        }
        BulkFonts.applyToTree(this, mBody);
    }

    /** List rows — Designs screen wali shakal (thumb/naam/counts/chevron). */
    private void refreshList(List<BulkProjects.ProjectInfo> designs) {
        for (BulkProjects.ProjectInfo p : designs) {
            View row = designRow(p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = BulkTheme.dp(this, 10);
            row.setLayoutParams(lp);
            mBody.addView(row);
        }
    }

    private View designRow(final BulkProjects.ProjectInfo p) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.glassPanel(this));
        row.setPadding(BulkTheme.dp(this, 12), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 12), BulkTheme.dp(this, 12));
        row.setClickable(true);
        row.setOnClickListener(v -> showFullPreview(p));

        View thumb = BulkPreviewUi.dpView(this, p.number, 60);
        LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 60), BulkTheme.dp(this, 60));
        thumbLp.rightMargin = BulkTheme.dp(this, 12);
        thumb.setLayoutParams(thumbLp);
        row.addView(thumb);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(BulkTheme.textMain(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView counts = new TextView(this);
        int[] c = counts(p.number);
        counts.setText(BulkStrings.format(this, BulkStrings.DESIGN_COUNTS_FMT,
            c[0], c[1], c[2]));
        counts.setTextSize(12);
        counts.setTextColor(BulkTheme.textMuted(this));
        counts.setSingleLine(true);
        counts.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(0, BulkTheme.dp(this, 3), 0, 0);
        counts.setLayoutParams(cLp);
        texts.addView(counts);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout arrow = new LinearLayout(this);
        arrow.setGravity(Gravity.CENTER);
        arrow.setBackground(BulkTheme.arrowCircleBg(this));
        arrow.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 32), BulkTheme.dp(this, 32)));
        ImageView av = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.accent(this), 14);
        av.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        arrow.addView(av);
        row.addView(arrow);
        return row;
    }

    /** Grid — 2-column cards (preview). */
    private void refreshGrid(List<BulkProjects.ProjectInfo> designs) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = BulkTheme.dp(this, 12);
        int cardW = (screenW - BulkTheme.dp(this, 36) - gap * (COLUMNS - 1)) / COLUMNS;
        for (int i = 0; i < designs.size(); i += COLUMNS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = gap;
            row.setLayoutParams(rowLp);
            for (int j = 0; j < COLUMNS; j++) {
                int idx = i + j;
                if (idx < designs.size()) {
                    View card = designCard(designs.get(idx), cardW);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (j > 0) clp.leftMargin = gap;
                    card.setLayoutParams(clp);
                    row.addView(card);
                } else {
                    // Aakhri row adhoori ho to khaali jagah — card
                    // apni chaudi par hi rehta hai, phailta nahi
                    View spacer = new View(this);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        cardW, 1);
                    if (j > 0) slp.leftMargin = gap;
                    spacer.setLayoutParams(slp);
                    row.addView(spacer);
                }
            }
            mBody.addView(row);
        }
    }

    /** Ek grid card: bari thumbnail upar, naam + mockups/ready neeche. */
    private View designCard(final BulkProjects.ProjectInfo p, int cardW) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(BulkTheme.glassPanel(this));
        card.setPadding(BulkTheme.dp(this, 8), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 8), BulkTheme.dp(this, 10));
        card.setClickable(true);
        card.setOnClickListener(v -> showFullPreview(p));

        final int number = p.number;
        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackground(BulkTheme.roundedBg(this, BulkTheme.iconBoxColor(this),
            12, BulkTheme.accentBorder(this), 1));
        int thumbH = (int) (cardW * 0.95f);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, thumbH));
        TextView placeholder = new TextView(this);
        placeholder.setText(String.valueOf(number));
        placeholder.setTextColor(BulkTheme.textMuted(this));
        placeholder.setTextSize(30);
        placeholder.setTypeface(Typeface.DEFAULT_BOLD);
        placeholder.setGravity(Gravity.CENTER);
        thumb.addView(placeholder, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(iv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(thumb);
        // Load background thread par (DP wala hi source/order)
        final int req = Math.max(320, cardW * 2);
        new Thread(() -> {
            Bitmap bmp = BulkPreviewUi.loadBitmap(this, number, req);
            if (bmp == null) return;
            final Bitmap round = BulkPreviewUi.rounded(bmp, bmp.getWidth() * 0.06f);
            runOnUiThread(() -> {
                if (!isFinishing()) iv.setImageBitmap(round);
            });
        }).start();

        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(BulkTheme.textMain(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.setMargins(BulkTheme.dp(this, 4), BulkTheme.dp(this, 8),
            BulkTheme.dp(this, 4), 0);
        name.setLayoutParams(nLp);
        card.addView(name);

        TextView count = new TextView(this);
        int[] c = counts(number);
        count.setText(BulkStrings.format(this, BulkStrings.MOCKUPS_READY_FMT,
            c[1], c[2]));
        count.setTextSize(12);
        count.setTextColor(BulkTheme.textMuted(this));
        count.setSingleLine(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(BulkTheme.dp(this, 4), BulkTheme.dp(this, 2),
            BulkTheme.dp(this, 4), 0);
        count.setLayoutParams(cLp);
        card.addView(count);
        return card;
    }

    /**
     * Full preview (preview all-designs-full): dark full-screen,
     * back + "Design N" / "Live wallpaper design" + X (close),
     * beech me EK full image asal ratio par (FIT_CENTER — crop
     * nahi, poori image dikhti hai), neeche counts. Sirf show
     * ke liye hai — koi Run button nahi.
     */
    private void showFullPreview(final BulkProjects.ProjectInfo p) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0E1710"));
        root.setPadding(BulkTheme.dp(this, 20), BulkTheme.dp(this, 18),
            BulkTheme.dp(this, 20), BulkTheme.dp(this, 20));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(whiteCircleButton(R.drawable.ic_bulk_back,
            v -> dialog.dismiss()));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMargins(BulkTheme.dp(this, 12), 0, BulkTheme.dp(this, 8), 0);
        titles.setLayoutParams(tlp);
        TextView t = new TextView(this);
        t.setText(p.displayName());
        t.setTextSize(22);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        titles.addView(t);
        TextView s = new TextView(this);
        s.setText(BulkStrings.t(this, BulkStrings.LIVE_WALLPAPER_DESIGN));
        s.setTextSize(13);
        s.setTextColor(Color.parseColor("#B9CDBB"));
        titles.addView(s);
        bar.addView(titles);
        bar.addView(whiteCircleButton(R.drawable.ic_bulk_close,
            v -> dialog.dismiss()));
        root.addView(bar);

        // Full image: asal ratio, FIT_CENTER — kabhi crop nahi
        FrameLayout stage = new FrameLayout(this);
        final TextView placeholder = new TextView(this);
        placeholder.setText(String.valueOf(p.number));
        placeholder.setTextColor(Color.parseColor("#5E7263"));
        placeholder.setTextSize(56);
        placeholder.setTypeface(Typeface.DEFAULT_BOLD);
        placeholder.setGravity(Gravity.CENTER);
        stage.addView(placeholder, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(true);
        stage.addView(iv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        stageLp.setMargins(0, BulkTheme.dp(this, 16), 0, BulkTheme.dp(this, 16));
        stage.setLayoutParams(stageLp);
        root.addView(stage);
        final int number = p.number;
        final int req = Math.max(720,
            getResources().getDisplayMetrics().widthPixels);
        new Thread(() -> {
            Bitmap bmp = BulkPreviewUi.loadBitmap(this, number, req);
            if (bmp == null) return;
            final Bitmap round = BulkPreviewUi.rounded(bmp, bmp.getWidth() * 0.04f);
            runOnUiThread(() -> {
                if (dialog.isShowing()) {
                    placeholder.setVisibility(View.GONE);
                    iv.setImageBitmap(round);
                }
            });
        }).start();

        TextView counts = new TextView(this);
        int[] c = counts(number);
        counts.setText(BulkStrings.format(this, BulkStrings.DESIGN_COUNTS_FMT,
            c[0], c[1], c[2]));
        counts.setTextSize(15);
        counts.setTypeface(Typeface.DEFAULT_BOLD);
        counts.setTextColor(Color.WHITE);
        root.addView(counts);

        BulkFonts.applyToTree(this, root);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.parseColor("#0E1710")));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
    }

    /** Preview wala safed gol button (dark full preview par). */
    private LinearLayout whiteCircleButton(int iconRes, View.OnClickListener click) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.WHITE);
        box.setBackground(bg);
        int s = BulkTheme.dp(this, 44);
        box.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        ImageView iv = BulkTheme.icon(this, iconRes, BulkTheme.accent(this), 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 18)));
        box.addView(iv);
        box.setClickable(true);
        box.setOnClickListener(click);
        return box;
    }

    /** {wallpapers, mockups, ready} — Designs rows wali hi ginti. */
    private int[] counts(int number) {
        int w = BulkProjects.countFiles(BulkProjects.wallpapersDir(number));
        int[] out = BulkProjects.outputCounts(number);
        return new int[]{w, out[0], out[1]};
    }

    private List<BulkProjects.ProjectInfo> loadDesigns() {
        try {
            // mergeProjects number tartib se deta hai (sortByNumber)
            return BulkProjects.mergeProjects(
                ProjectsLauncher.readProjectsList(), BulkProjects.scanDiskProjects());
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Designs list nahi mili: " + e);
            return java.util.Collections.emptyList();
        }
    }
}
