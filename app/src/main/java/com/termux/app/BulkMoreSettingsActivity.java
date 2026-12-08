package com.termux.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.R;

/**
 * Termux Mod (v145) — More Settings screen.
 *
 * Sidebar (drawer) lambi ho gayi thi — owner ke kehne par Backup,
 * Export Project aur Output Folder rows drawer se hat kar is apni
 * screen par ah gayi hain. Drawer me in ki jagah ek hi chhoti row
 * "More Settings" hai jo ye screen kholti hai. Teenon options ka
 * behavior bilkul wahi hai jo drawer rows ka tha — sirf jagah
 * badli hai: Backup → wahi Backup popup (BulkMoreActions),
 * Export Project → wahi export flow (BulkMoreActions),
 * Output Folder → wahi Output Folder screen.
 */
public class BulkMoreSettingsActivity extends Activity {

    /** v156: Pending Delete row ka count text (onResume par refresh). */
    private TextView mPendingSub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BulkTheme.applyWindow(this);
        setContentView(buildUi());
        BulkFonts.apply(this);
    }

    /**
     * v156: screen wapas khulne par ghost entries (file + media
     * row dono gayab) pending list se khamoshi se saaf hoti
     * hain aur row ka count refresh hota hai.
     */
    @Override
    protected void onResume() {
        super.onResume();
        BulkPendingUi.pruneGhosts(this, this::refreshPendingSub);
        refreshPendingSub();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BulkTheme.appBg(this));
        root.addView(BulkTheme.subHeader(this,
            BulkStrings.t(this, BulkStrings.MORE_SETTINGS),
            BulkStrings.t(this, BulkStrings.MORE_SETTINGS_SUB)));

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 18), BulkTheme.dp(this, 14));
        scroll.addView(body);
        root.addView(scroll);

        body.addView(menuRow(BulkStrings.t(this, BulkStrings.BACKUP),
            v -> BulkMoreActions.showBackupPopup(this)));
        body.addView(menuRow(BulkStrings.t(this, BulkStrings.EXPORT_PROJECT),
            v -> BulkMoreActions.startExportFlow(this)));
        body.addView(menuRow(BulkStrings.t(this, BulkStrings.OUTPUT_FOLDER), v -> {
            try {
                startActivity(new Intent(this, BulkOutputFolderActivity.class));
            } catch (Exception e) {
                Toast.makeText(this, "Output Folder screen nahi khul saki.",
                    Toast.LENGTH_SHORT).show();
            }
        }));
        body.addView(galleryScanRow());
        body.addView(waitTimeRow());
        body.addView(moveDeleteRow());
        body.addView(pendingDeleteRow());
        body.addView(runViewRow());
        body.addView(showpieceEditRow());
        return root;
    }

    /**
     * v152 — Showpiece Edit ki chhoti row: click par chhota
     * editor khulta hai jahan popup showpiece ka NAAM or
     * Loading/Done lines badli ja sakti hain (BulkRunSettings
     * me save; agli dafa panel khulte hi nayi values). Field
     * khaali = design wali default wapas.
     */
    private LinearLayout showpieceEditRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setOnClickListener(v -> showShowpieceEditor());

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.SHOWPIECE_EDIT));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, BulkStrings.SHOWPIECE_EDIT_SUB));
        sub.setTextSize(11.5f);
        sub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        return row;
    }

    /** Showpiece editor — chaar fields: naam, number (v153), loading line, done line. */
    private void showShowpieceEditor() {
        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(BulkTheme.glassPanelStrong(this));
        panel.setPadding(BulkTheme.dp(this, 16), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));

        TextView title = new TextView(this);
        title.setText(BulkStrings.t(this, BulkStrings.SHOWPIECE_EDIT));
        title.setTextSize(15);
        title.setTypeface(medium());
        title.setTextColor(BulkTheme.textMain(this));
        panel.addView(title);

        final android.widget.EditText nameField = showpieceField(panel,
            BulkStrings.t(this, BulkStrings.SHOWPIECE_NAME_LABEL),
            BulkRunSettings.showpieceName(this));
        final android.widget.EditText numberField = showpieceField(panel,
            BulkStrings.t(this, BulkStrings.SHOWPIECE_NUMBER_LABEL),
            BulkRunSettings.showpieceNumber(this));
        final android.widget.EditText loadingField = showpieceField(panel,
            BulkStrings.t(this, BulkStrings.SHOWPIECE_LOADING_LABEL),
            BulkRunSettings.showpieceLoading(this,
                BulkStrings.t(this, BulkStrings.RUNNING_IN_TERMINAL)));
        final android.widget.EditText doneField = showpieceField(panel,
            BulkStrings.t(this, BulkStrings.SHOWPIECE_DONE_LABEL),
            BulkRunSettings.showpieceDone(this,
                BulkStrings.t(this, BulkStrings.RUN_DONE)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = BulkTheme.dp(this, 14);
        row.setLayoutParams(rowLp);
        TextView cancel = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.CANCEL), v -> dialog.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = BulkTheme.dp(this, 5);
        cancel.setLayoutParams(cLp);
        row.addView(cancel);
        TextView save = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.SAVE), v -> {
                BulkRunSettings.setShowpieceName(this, nameField.getText().toString());
                BulkRunSettings.setShowpieceNumber(this, numberField.getText().toString());
                BulkRunSettings.setShowpieceLoading(this, loadingField.getText().toString());
                BulkRunSettings.setShowpieceDone(this, doneField.getText().toString());
                dialog.dismiss();
            });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp.leftMargin = BulkTheme.dp(this, 5);
        save.setLayoutParams(sLp);
        row.addView(save);
        panel.addView(row);

        dialog.setContentView(panel);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout(BulkTheme.dp(this, 320),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        // v155: popup sirf button se band hoga (bahir click / Back nahi)
        BulkTheme.lockDialog(dialog);
        dialog.show();
    }

    /** Editor ka ek label + field jora. */
    private android.widget.EditText showpieceField(LinearLayout panel, String label,
                                                   String value) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12);
        tv.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.topMargin = BulkTheme.dp(this, 10);
        tv.setLayoutParams(tvLp);
        panel.addView(tv);
        android.widget.EditText et = new android.widget.EditText(this);
        et.setText(value);
        et.setTextSize(13.5f);
        et.setTextColor(BulkTheme.textMain(this));
        et.setSingleLine(true);
        panel.addView(et);
        return et;
    }

    /** Switch wali chhoti row — Run View wali hi shakal, aam helper. */
    private interface SwitchSetter { void set(boolean on); }

    private LinearLayout switchRow(String label, String sub, boolean checked,
                                   final SwitchSetter setter) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(14);
        labelTv.setTypeface(medium());
        labelTv.setTextColor(BulkTheme.textMain(this));
        texts.addView(labelTv);
        TextView subTv = new TextView(this);
        subTv.setText(sub);
        subTv.setTextSize(11.5f);
        subTv.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        subTv.setLayoutParams(slp);
        texts.addView(subTv);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        final Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((button, on) -> setter.set(on));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /**
     * v151 — Run View ki switch wali chhoti row (Order Fix
     * wali row ki hi shakal). Halat BulkRunSettings ki
     * persisted setting hai (v152: fresh default ON =
     * terminal view; owner ki saved value ki hamesha izzat).
     * Switch sirf VIEW chunta hai: ON ho to Run par terminal
     * samne ata hai, OFF ho to console popup showpiece ban
     * kar dikhta hai — kaam dono haal me asal terminal
     * session hi karta hai.
     */
    private LinearLayout runViewRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.RUN_VIEW));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, BulkStrings.RUN_VIEW_SUB));
        sub.setTextSize(11.5f);
        sub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        final Switch sw = new Switch(this);
        sw.setChecked(BulkRunSettings.isTerminalView(this));
        sw.setOnCheckedChangeListener((button, on) ->
            BulkRunSettings.setTerminalView(this, on));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /**
     * v161 — Gallery Scan ki apni chhoti row (v154-v160 me ye
     * Auto Scan wale box ke andar thi; v161 me Auto Scan khatam
     * ho gaya — owner ka hukm — lekin Gallery Scan bilkul waisa
     * hi chalta rahe ga: ek dafa ka manual pass
     * (BulkDropFolders.galleryScanNow), koi automatic trigger
     * nahi raha.
     */
    private LinearLayout galleryScanRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.GALLERY_SCAN));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        TextView sub = new TextView(this);
        sub.setText(BulkStrings.t(this, BulkStrings.GALLERY_SCAN_SUB));
        sub.setTextSize(11.5f);
        sub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        row.setOnClickListener(v -> {
            Toast.makeText(this, BulkStrings.t(this, BulkStrings.GALLERY_SCAN_RUNNING),
                Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                final int done = BulkDropFolders.galleryScanNow(this);
                runOnUiThread(() -> Toast.makeText(this,
                    String.format(BulkStrings.t(this, BulkStrings.GALLERY_SCAN_DONE_FMT), done),
                    Toast.LENGTH_SHORT).show());
            }).start();
        });
        return row;
    }

    /**
     * v154 — Wait Time ki chhoti row: mojooda seconds sub me
     * dikhte hain; click par editor (seconds me qeemat) or
     * editor ke AAKHIR me reset icon jo shipped default
     * (0 seconds) wapas kar deta hai.
     */
    private LinearLayout waitTimeRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.WAIT_TIME));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        final TextView sub = new TextView(this);
        sub.setText(String.format(BulkStrings.t(this, BulkStrings.WAIT_TIME_SUB_FMT),
            BulkMediaRegister.waitSeconds(this)));
        sub.setTextSize(11.5f);
        sub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        row.setOnClickListener(v -> showWaitTimeEditor(sub));
        return row;
    }

    /**
     * v156 — Move Delete ki chhoti row (Time Mode wali hi
     * shakal): mojooda choice sub me dikhti hai; click par
     * popup — do choices (Auto default / Popup wala).
     * Halat BulkMoveDelete me save hoti hai (sirf app-side
     * pref — koi marker nahi, runners nahi parhte).
     */
    private LinearLayout moveDeleteRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.MOVE_DELETE));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        final TextView sub = new TextView(this);
        sub.setText(String.format(BulkStrings.t(this, BulkStrings.MOVE_DELETE_SUB_FMT),
            moveDeleteLabel(BulkMoveDelete.currentMode(this))));
        sub.setTextSize(11.5f);
        sub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        sub.setLayoutParams(slp);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        row.setOnClickListener(v -> showMoveDeletePopup(sub));
        return row;
    }

    /** Choice ki label (Auto / Popup wala). */
    private String moveDeleteLabel(String mode) {
        if (BulkMoveDelete.MODE_POPUP.equals(mode)) {
            return BulkStrings.t(this, BulkStrings.MOVE_DELETE_POPUP);
        }
        return BulkStrings.t(this, BulkStrings.MOVE_DELETE_AUTO);
    }

    /**
     * v156 — Pending Delete ki chhoti row (Move Delete wali hi
     * shakal): sub me live count; click par wahi shared popup
     * (BulkPendingUi) — list + Delete Now. List DURABLE hai:
     * app band ho jaye to bhi items yahin rehte hain (sirf
     * kamyab delete ya ghost-prune par nikalte hain).
     */
    private LinearLayout pendingDeleteRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(BulkStrings.t(this, BulkStrings.PENDING_DELETE));
        label.setTextSize(14);
        label.setTypeface(medium());
        label.setTextColor(BulkTheme.textMain(this));
        texts.addView(label);
        mPendingSub = new TextView(this);
        mPendingSub.setTextSize(11.5f);
        mPendingSub.setTextColor(BulkTheme.textMuted(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = BulkTheme.dp(this, 2);
        mPendingSub.setLayoutParams(slp);
        texts.addView(mPendingSub);
        row.addView(texts, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        refreshPendingSub();
        row.setOnClickListener(v -> BulkPendingUi.showPendingPopup(this));
        return row;
    }

    /** Pending row ke count text ko taza karo (0 = empty text). */
    private void refreshPendingSub() {
        if (mPendingSub == null) return;
        int count = BulkPendingDeletes.countNow(this);
        if (count > 0) {
            mPendingSub.setText(String.format(
                BulkStrings.t(this, BulkStrings.PENDING_DELETE_SUB_FMT), count));
        } else {
            mPendingSub.setText(BulkStrings.t(this, BulkStrings.PENDING_DELETE_EMPTY));
        }
    }

    /**
     * Move Delete popup: do radio choices (Auto / Popup
     * wala). Band sirf button se (showPanelDialog ka lock).
     */
    private void showMoveDeletePopup(final TextView subView) {
        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = BulkTheme.modalPanel(this,
            BulkStrings.t(this, BulkStrings.MOVE_DELETE), dialog);
        final String current = BulkMoveDelete.currentMode(this);
        String[] modes = {BulkMoveDelete.MODE_AUTO, BulkMoveDelete.MODE_POPUP};
        for (final String mode : modes) {
            TextView opt = new TextView(this);
            opt.setText((mode.equals(current) ? "●  " : "○  ") + moveDeleteLabel(mode));
            opt.setTextSize(14);
            opt.setTypeface(medium());
            opt.setTextColor(mode.equals(current)
                ? BulkTheme.accent(this) : BulkTheme.textMain(this));
            opt.setPadding(BulkTheme.dp(this, 4), BulkTheme.dp(this, 11),
                BulkTheme.dp(this, 4), BulkTheme.dp(this, 11));
            opt.setClickable(true);
            opt.setOnClickListener(v -> {
                BulkMoveDelete.setMode(this, mode);
                subView.setText(String.format(
                    BulkStrings.t(this, BulkStrings.MOVE_DELETE_SUB_FMT),
                    moveDeleteLabel(mode)));
                dialog.dismiss();
            });
            panel.addView(opt, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        BulkTheme.showPanelDialog(this, panel);
    }

    /** Wait Time editor — numeric field (seconds) + neeche reset ki chhoti row. */
    private void showWaitTimeEditor(final TextView subView) {
        final android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(BulkTheme.glassPanelStrong(this));
        panel.setPadding(BulkTheme.dp(this, 16), BulkTheme.dp(this, 14),
            BulkTheme.dp(this, 16), BulkTheme.dp(this, 16));

        TextView title = new TextView(this);
        title.setText(BulkStrings.t(this, BulkStrings.WAIT_TIME));
        title.setTextSize(15);
        title.setTypeface(medium());
        title.setTextColor(BulkTheme.textMain(this));
        panel.addView(title);

        final android.widget.EditText field = new android.widget.EditText(this);
        field.setText(String.valueOf(BulkMediaRegister.waitSeconds(this)));
        field.setHint(BulkStrings.t(this, BulkStrings.WAIT_TIME_HINT));
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setSingleLine(true);
        field.setTextSize(13.5f);
        field.setTextColor(BulkTheme.textMain(this));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = BulkTheme.dp(this, 10);
        field.setLayoutParams(fLp);
        panel.addView(field);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = BulkTheme.dp(this, 14);
        row.setLayoutParams(rowLp);
        TextView cancel = BulkTheme.secondaryButton(this,
            BulkStrings.t(this, BulkStrings.CANCEL), v -> dialog.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = BulkTheme.dp(this, 5);
        cancel.setLayoutParams(cLp);
        row.addView(cancel);
        TextView save = BulkTheme.primaryButton(this,
            BulkStrings.t(this, BulkStrings.SAVE), v -> {
                int secs = BulkMediaRegister.DEFAULT_WAIT_SECONDS;
                try {
                    secs = Integer.parseInt(field.getText().toString().trim());
                } catch (Exception ignored) {}
                BulkMediaRegister.setWaitSeconds(this, secs);
                subView.setText(String.format(
                    BulkStrings.t(this, BulkStrings.WAIT_TIME_SUB_FMT),
                    BulkMediaRegister.waitSeconds(this)));
                dialog.dismiss();
            });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp.leftMargin = BulkTheme.dp(this, 5);
        save.setLayoutParams(sLp);
        row.addView(save);
        panel.addView(row);

        // Option ke aakhir me reset ki chhoti row: shipped default wapas
        TextView reset = new TextView(this);
        reset.setText("\u21BA  " + BulkStrings.t(this, BulkStrings.RESET_DEFAULT));
        reset.setTextSize(12.5f);
        reset.setTextColor(BulkTheme.textMuted(this));
        reset.setGravity(Gravity.CENTER);
        reset.setClickable(true);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = BulkTheme.dp(this, 12);
        reset.setLayoutParams(rLp);
        reset.setOnClickListener(v -> {
            BulkMediaRegister.setWaitSeconds(this, BulkMediaRegister.DEFAULT_WAIT_SECONDS);
            subView.setText(String.format(
                BulkStrings.t(this, BulkStrings.WAIT_TIME_SUB_FMT),
                BulkMediaRegister.DEFAULT_WAIT_SECONDS));
            dialog.dismiss();
        });
        panel.addView(reset);

        dialog.setContentView(panel);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout(BulkTheme.dp(this, 320),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        // v155: popup sirf button se band hoga (bahir click / Back nahi)
        BulkTheme.lockDialog(dialog);
        dialog.show();
    }

    /** Chhoti si tappable row: label + chevron (owner ka UI rule). */
    private LinearLayout menuRow(String label, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(BulkTheme.pillBg(this));
        row.setPadding(BulkTheme.dp(this, 14), BulkTheme.dp(this, 12),
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, BulkTheme.dp(this, 10));
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setOnClickListener(click);

        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(14);
        text.setTypeface(medium());
        text.setTextColor(BulkTheme.textMain(this));
        row.addView(text, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        android.widget.ImageView chev = BulkTheme.icon(this, R.drawable.ic_bulk_chevron,
            BulkTheme.textMuted(this), 14);
        chev.setLayoutParams(new LinearLayout.LayoutParams(
            BulkTheme.dp(this, 14), BulkTheme.dp(this, 14)));
        row.addView(chev);
        return row;
    }

    private static Typeface medium() {
        try {
            return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }
}
