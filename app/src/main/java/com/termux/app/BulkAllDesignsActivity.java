package com.termux.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
 * preview): saaray designs ek jagah, 3-column gallery grid.
 * Har card par design ki preview thumbnail (wahi source jo DP
 * ka hai — BulkPreviewUi: saved / sab se nayi asal mockup /
 * bundled preview / number placeholder), neeche "Design N" +
 * mockups ki ginti. Upar search ("Design search karein...").
 * Card tap par bara preview popup khulta hai (BulkPreviewUi
 * .showPopup, view-only — Designs screen ki DP wala hi).
 *
 * Preview me 0 mockups wale designs bhi dikhte hain (Design 2,
 * 3, 8) — is liye yahan empty-hide NAHI hai: ye gallery hai,
 * saaray designs hamesha dikhte hain, search hi filter hai.
 * Tartib number ke hisab se (1, 2, 3...) preview jaisi.
 */
public class BulkAllDesignsActivity extends Activity {

    private static final String LOG_TAG = "BulkAllDesignsScreen";
    private static final int COLUMNS = 3;

    private LinearLayout mBody;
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
        refreshGrid(); // counts + thumbnails taaza
    }

    private void buildShell() {
        BulkTheme.applyWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));

        // Header (preview): back gol button + title/subtitle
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
        TextView s = new TextView(this);
        s.setText(BulkStrings.t(this, BulkStrings.ALL_DESIGNS_SUBTITLE));
        s.setTextSize(12);
        s.setTextColor(BulkTheme.textMuted(this));
        titles.addView(s);
        bar.addView(titles);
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
                refreshGrid();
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
        refreshGrid();
        BulkFonts.apply(this);
    }

    /** Grid dobara banti hai — saaray designs, search filter ke sath. */
    private void refreshGrid() {
        if (mBody == null) return;
        mBody.removeAllViews();
        List<BulkProjects.ProjectInfo> designs = new ArrayList<>();
        for (BulkProjects.ProjectInfo p : loadDesigns()) {
            if (p == null || p.number <= 0) continue;
            if (BulkPreviewSource.matchesQuery(p.displayName(), p.number, mQuery)) {
                designs.add(p);
            }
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
        // Card chaudi screen se: padding (18+18) + 2 gap (8+8)
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = BulkTheme.dp(this, 8);
        int cardW = (screenW - BulkTheme.dp(this, 36) - gap * (COLUMNS - 1)) / COLUMNS;
        for (int i = 0; i < designs.size(); i += COLUMNS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
                    // Aakhri row adhoori ho to khaali jagah — cards
                    // apni chaudi par hi rehte hain, phailte nahi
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
        BulkFonts.applyToTree(this, mBody);
    }

    /** Ek design card: thumbnail upar, naam + mockups ginti neeche. */
    private View designCard(final BulkProjects.ProjectInfo p, int cardW) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(BulkTheme.glassPanel(this));
        card.setPadding(BulkTheme.dp(this, 5), BulkTheme.dp(this, 5),
            BulkTheme.dp(this, 5), BulkTheme.dp(this, 8));
        card.setClickable(true);
        card.setOnClickListener(v -> BulkPreviewUi.showPopup(this, p, false, null));

        // Thumbnail — preview jaisi unchi (chaudi ka ~1.35 guna)
        final int number = p.number;
        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackground(BulkTheme.roundedBg(this, BulkTheme.iconBoxColor(this),
            12, BulkTheme.accentBorder(this), 1));
        int thumbH = (int) (cardW * 1.35f);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, thumbH));
        TextView placeholder = new TextView(this);
        placeholder.setText(String.valueOf(number));
        placeholder.setTextColor(BulkTheme.textMuted(this));
        placeholder.setTextSize(26);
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
        final int req = Math.max(240, cardW * 2);
        new Thread(() -> {
            Bitmap bmp = BulkPreviewUi.loadBitmap(this, number, req);
            if (bmp == null) return;
            final Bitmap round = BulkPreviewUi.rounded(bmp, bmp.getWidth() * 0.08f);
            runOnUiThread(() -> {
                if (!isFinishing()) iv.setImageBitmap(round);
            });
        }).start();

        TextView name = new TextView(this);
        name.setText(p.displayName());
        name.setTextSize(13);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(BulkTheme.textMain(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.setMargins(BulkTheme.dp(this, 4), BulkTheme.dp(this, 7),
            BulkTheme.dp(this, 4), 0);
        name.setLayoutParams(nLp);
        card.addView(name);

        TextView count = new TextView(this);
        count.setText(BulkStrings.format(this, BulkStrings.MOCKUPS_COUNT_FMT,
            BulkProjects.outputCounts(number)[0]));
        count.setTextSize(11);
        count.setTextColor(BulkTheme.textMuted(this));
        count.setSingleLine(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(BulkTheme.dp(this, 4), BulkTheme.dp(this, 1),
            BulkTheme.dp(this, 4), 0);
        count.setLayoutParams(cLp);
        card.addView(count);
        return card;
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
