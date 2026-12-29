package com.termux.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import com.termux.R;

import java.io.InputStream;
import java.util.Locale;

/**
 * Full-screen media preview popup (image / video) — BulkTheme design me.
 *
 * Image/video: black full-screen, floating Back, koi label text nahi.
 * Video: VideoView autoplay, neeche glass controls me pause/play,
 * duration SeekBar aur current/total time. Back par playback
 * stop + MediaPlayer release ho jata hai (VideoView.stopPlayback()).
 *
 * v179 swipe: preview khulne ke baad swipe left = agli,
 * swipe right = pichli (image aur video dono andar), kinare
 * par ruk jata hai. Upar-dayein check gola select/unselect
 * karta hai. Back sirf preview band karta hai — selection
 * screen par 1 step back, Home nahi, selection waisi hi.
 *
 * Istemal: BulkMediaPreview.show(activity, uri, isVideo);
 *          BulkMediaPreview.showPager(activity, pager, start);
 */
public final class BulkMediaPreview {

    private BulkMediaPreview() {}

    /** Grid wali tartib par pager — preview swipe isi par chalta hai. */
    public interface Pager {
        int count();
        Uri uri(int position);
        boolean video(int position);
        boolean selected(int position);
        void toggle(int position);
    }

    /**
     * Swipe ka faisla (pure): left = agli, right = pichli,
     * kinare par wrap nahi. Chhoti ya zyada vertical harkat
     * tap hi rehti hai (video pause/seek kharab nahi hota).
     */
    static int swipeTarget(int current, int count,
                           float dx, float dy, float threshold) {
        if (count <= 0) return current;
        if (Math.abs(dx) < threshold || Math.abs(dx) < Math.abs(dy) * 2) {
            return current;
        }
        int next = dx < 0 ? current + 1 : current - 1;
        return Math.max(0, Math.min(count - 1, next));
    }

    public static void show(final Activity a, final Uri uri, final boolean video) {
        if (a == null || uri == null) return;
        showInternal(a, new Pager() {
            @Override public int count() { return 1; }
            @Override public Uri uri(int position) { return uri; }
            @Override public boolean video(int position) { return video; }
            @Override public boolean selected(int position) { return false; }
            @Override public void toggle(int position) {}
        }, 0, false);
    }

    public static void showPager(final Activity a, final Pager pager,
                                 int start) {
        if (a == null || pager == null || pager.count() <= 0) return;
        showInternal(a, pager,
            Math.max(0, Math.min(pager.count() - 1, start)), true);
    }

    private static void showInternal(final Activity a, final Pager pager,
                                     int start, final boolean selectEnabled) {
        if (a.isFinishing() || a.isDestroyed()) return;

        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        // Full-screen preview: Back sirf preview band karega; neeche wali
        // selection screen aur us ki selection bilkul waisi hi rahegi.
        // Home par nahi jayega, selection unselect nahi hogi.
        dialog.setCancelable(true);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK
                    && event.getAction() == android.view.KeyEvent.ACTION_UP) {
                dialog.dismiss();
                return true;
            }
            return false;
        });
        dialog.setCanceledOnTouchOutside(false);

        // Professional full-screen design: media edge-to-edge, koi label
        // ya extra text nahi. Sirf floating Back; video par neeche glass
        // controls (pause + duration line + time).
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);

        // Har page (image/video) isi box me banta hai; swipe par
        // purana page saaf, naya page wahin — design waisa hi.
        final FrameLayout pageBox = new FrameLayout(a);
        pageBox.setBackgroundColor(Color.BLACK);
        root.addView(pageBox, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final int[] current = {start};
        final int[] generation = {0};
        final Runnable[] cleanup = {null};
        final long[] suppressClickUntil = {0};

        // Upar halki si dark shade taake Back har image/video par saaf dikhe.
        View topScrim = new View(a);
        topScrim.setClickable(false);
        topScrim.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x8C000000, Color.TRANSPARENT}));
        root.addView(topScrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(a, 104)));

        FrameLayout back = new FrameLayout(a);
        GradientDrawable backBg = new GradientDrawable();
        backBg.setShape(GradientDrawable.OVAL);
        backBg.setColor(0x66000000);
        backBg.setStroke(BulkTheme.dp(a, 1), 0x33FFFFFF);
        back.setBackground(backBg);
        back.setClickable(true);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> dialog.dismiss());
        ImageView backIcon = BulkTheme.icon(a, R.drawable.ic_bulk_back, Color.WHITE, 18);
        FrameLayout.LayoutParams backIconLp = new FrameLayout.LayoutParams(
            BulkTheme.dp(a, 18), BulkTheme.dp(a, 18));
        backIconLp.gravity = Gravity.CENTER;
        back.addView(backIcon, backIconLp);
        FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(
            BulkTheme.dp(a, 42), BulkTheme.dp(a, 42));
        backLp.gravity = Gravity.TOP | Gravity.START;
        backLp.setMargins(BulkTheme.dp(a, 16), BulkTheme.dp(a, 16), 0, 0);
        root.addView(back, backLp);

        // Upar-dayein select gola: selected = bhara accent +
        // safed check, unselected = glass + halka check.
        final FrameLayout selectBtn = new FrameLayout(a);
        selectBtn.setClickable(true);
        selectBtn.setContentDescription("Select");
        FrameLayout.LayoutParams selectLp = new FrameLayout.LayoutParams(
            BulkTheme.dp(a, 42), BulkTheme.dp(a, 42));
        selectLp.gravity = Gravity.TOP | Gravity.END;
        selectLp.setMargins(0, BulkTheme.dp(a, 16),
            BulkTheme.dp(a, 16), 0);
        selectBtn.setVisibility(selectEnabled ? View.VISIBLE : View.GONE);
        root.addView(selectBtn, selectLp);

        final Runnable[] buildPage = new Runnable[1];
        final Runnable updateSelect = () -> {
            boolean sel = selectEnabled && pager.selected(current[0]);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(sel ? BulkTheme.accent(a) : 0x66000000);
            bg.setStroke(BulkTheme.dp(a, 1),
                sel ? BulkTheme.accent(a) : 0x33FFFFFF);
            selectBtn.setBackground(bg);
            selectBtn.removeAllViews();
            ImageView check = BulkTheme.icon(a, R.drawable.ic_bulk_check,
                sel ? BulkTheme.onAccent(a) : 0xB3FFFFFF, 20);
            FrameLayout.LayoutParams checkLp = new FrameLayout.LayoutParams(
                BulkTheme.dp(a, 20), BulkTheme.dp(a, 20));
            checkLp.gravity = Gravity.CENTER;
            selectBtn.addView(check, checkLp);
            selectBtn.setContentDescription(sel ? "Unselect" : "Select");
        };
        selectBtn.setOnClickListener(v -> {
            try {
                pager.toggle(current[0]);
                updateSelect.run();
            } catch (Throwable ignored) {}
        });

        buildPage[0] = () -> {
          try {
            if (pager.count() <= 0) return;
            current[0] = Math.max(0,
                Math.min(pager.count() - 1, current[0]));
            if (cleanup[0] != null) {
                try { cleanup[0].run(); } catch (Throwable ignored) {}
                cleanup[0] = null;
            }
            generation[0]++;
            final int gen = generation[0];
            pageBox.removeAllViews();
            FrameLayout mediaBox = new FrameLayout(a);
            mediaBox.setBackgroundColor(Color.BLACK);
            pageBox.addView(mediaBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            Uri uri = pager.uri(current[0]);
            if (uri != null && pager.video(current[0])) {
                cleanup[0] = buildVideo(a, dialog, pageBox, mediaBox, uri,
                    gen, generation, suppressClickUntil);
            } else if (uri != null) {
                buildImage(a, dialog, mediaBox, uri, gen, generation);
            }
            attachSwipeTree(a, pageBox, pageBox, pager, current,
                buildPage, suppressClickUntil);
            updateSelect.run();
          } catch (Throwable ignored) {
            // v179 crash guard: page na bane to preview band,
            // app kabhi band nahi hoga
            try { dialog.dismiss(); } catch (Throwable ignored2) {}
          }
        };
        dialog.setOnDismissListener(d -> {
            generation[0]++;
            if (cleanup[0] != null) {
                try { cleanup[0].run(); } catch (Throwable ignored) {}
                cleanup[0] = null;
            }
        });
        buildPage[0].run();

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            int sw = a.getResources().getDisplayMetrics().widthPixels;
            int sh = a.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(sw, sh); // full screen
        }
        // v176 CRASH GUARD: screen beech me band ho gayi ho to
        // dialog show fail ho sakta hai — preview na khule,
        // app band na ho.
        try {
            if (!a.isFinishing() && !a.isDestroyed()) dialog.show();
        } catch (Throwable ignored) {}
    }

    /**
     * Swipe left/right par page badlo. Chhoti harkat tap hi
     * rehti hai; swipe ke baad video ka tap-pause galti se
     * nahi chalta (suppressClickUntil).
     */
    /** Controls/seek chhor kar har media view par swipe lagao. */
    private static void attachSwipeTree(final Activity a, View view,
                                        final FrameLayout pageBox,
                                        final Pager pager,
                                        final int[] current,
                                        final Runnable[] buildPage,
                                        final long[] suppressClickUntil) {
        if ("previewControls".equals(view.getTag())) return;
        attachSwipe(a, view, pageBox, pager, current, buildPage,
            suppressClickUntil);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachSwipeTree(a, group.getChildAt(i), pageBox, pager,
                    current, buildPage, suppressClickUntil);
            }
        }
    }

    private static void attachSwipe(final Activity a, View view,
                                    final FrameLayout pageBox,
                                    final Pager pager,
                                    final int[] current,
                                    final Runnable[] buildPage,
                                    final long[] suppressClickUntil) {
        final float[] down = new float[2];
        view.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                down[0] = e.getX();
                down[1] = e.getY();
            } else if (e.getAction() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - down[0];
                float dy = e.getY() - down[1];
                int target = swipeTarget(current[0], pager.count(),
                    dx, dy, BulkTheme.dp(a, 56));
                if (target != current[0]) {
                    current[0] = target;
                    suppressClickUntil[0] =
                        System.currentTimeMillis() + 350;
                    buildPage[0].run();
                    // Halki slide: naya page swipe wali simt se aye
                    View page = pageBox.getChildAt(0);
                    if (page != null) {
                        page.setTranslationX(dx < 0
                            ? BulkTheme.dp(a, 48) : -BulkTheme.dp(a, 48));
                        page.animate().translationX(0).setDuration(180)
                            .start();
                    }
                    return true;
                }
            }
            return false;
        });
    }

    // ------------------------------------------------------------ image

    private static void buildImage(final Activity a, final Dialog dialog,
                                   FrameLayout mediaBox, final Uri uri,
                                   final int gen, final int[] generation) {
        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(true);
        iv.setContentDescription("Image preview");
        mediaBox.addView(iv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bari (4K) image full decode par OOM de sakti hai — screen size ke
        // hisab se sampled decode, background thread par.
        final int req = Math.min(1440, Math.max(
            a.getResources().getDisplayMetrics().widthPixels,
            a.getResources().getDisplayMetrics().heightPixels));
        new Thread(() -> {
            Bitmap bmp = null;
            try {
                if (gen != generation[0]) return; // purana page
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                    if (in != null) BitmapFactory.decodeStream(in, null, bounds);
                }
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, req);
                    try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                        if (in != null) bmp = BitmapFactory.decodeStream(in, null, opts);
                    }
                }
            } catch (Throwable ignored) {}
            final Bitmap result = bmp;
            a.runOnUiThread(() -> {
                if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                if (gen != generation[0]) return; // purana page
                if (result != null) iv.setImageBitmap(result);
                // Decode fail ho to kaali screen hi rahegi —
                // poori bari tasveer dobara kholna app band
                // kar sakta tha.
            });
        }).start();
    }

    private static int sampleSize(int w, int h, int req) {
        int sample = 1;
        while (Math.max(w, h) / (sample * 2) >= req) sample *= 2;
        return sample;
    }

    // ------------------------------------------------------------ video

    private static Runnable buildVideo(final Activity a, final Dialog dialog,
                                   FrameLayout root, FrameLayout mediaBox, Uri uri,
                                   final int gen, final int[] generation,
                                   final long[] suppressClickUntil) {
        // v174: poster frame foran — VideoView prepare honay tak
        // kaali screen ki jagah video ki pehli jhalak dikhti hai,
        // is liye hold preview sust mehsoos nahi hota.
        final ImageView poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mediaBox.addView(poster, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        new Thread(() -> {
            Bitmap frame = null;
            android.media.MediaMetadataRetriever mmr = null;
            try {
                mmr = new android.media.MediaMetadataRetriever();
                mmr.setDataSource(a, uri);
                // Chhota poster hi chahiye — poora 4K frame
                // memory bhar sakta tha.
                if (android.os.Build.VERSION.SDK_INT >= 27) {
                    frame = mmr.getScaledFrameAtTime(0,
                        android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        720, 720);
                } else {
                    frame = mmr.getFrameAtTime(0);
                }
            } catch (Throwable ignored) {
            } finally {
                if (mmr != null) {
                    try { mmr.release(); } catch (Throwable ignored) {}
                }
            }
            final Bitmap result = frame;
            if (result != null) {
                a.runOnUiThread(() -> {
                    if (dialog.isShowing() && !a.isFinishing()
                            && !a.isDestroyed() && gen == generation[0]) {
                        poster.setImageBitmap(result);
                    }
                });
            }
        }).start();

        final VideoView videoView = new VideoView(a);
        videoView.setContentDescription("Video preview");
        FrameLayout.LayoutParams videoLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        videoLp.gravity = Gravity.CENTER;
        mediaBox.addView(videoView, videoLp);

        // Bottom shade + floating glass controls: pause/play + SeekBar + time.
        View bottomScrim = new View(a);
        bottomScrim.setClickable(false);
        bottomScrim.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.TRANSPARENT, 0xB3000000}));
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, BulkTheme.dp(a, 128));
        scrimLp.gravity = Gravity.BOTTOM;
        root.addView(bottomScrim, scrimLp);

        LinearLayout controls = new LinearLayout(a);
        controls.setTag("previewControls");
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(BulkTheme.dp(a, 8), BulkTheme.dp(a, 8),
            BulkTheme.dp(a, 14), BulkTheme.dp(a, 8));
        controls.setBackground(BulkTheme.roundedBg(a, 0xB3141714, 999, 0x33FFFFFF, 1));
        FrameLayout.LayoutParams controlsLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        controlsLp.gravity = Gravity.BOTTOM;
        controlsLp.setMargins(BulkTheme.dp(a, 16), 0,
            BulkTheme.dp(a, 16), BulkTheme.dp(a, 22));
        root.addView(controls, controlsLp);

        final FrameLayout playBtn = new FrameLayout(a);
        playBtn.setBackground(BulkTheme.accentCircleBg(a));
        playBtn.setClickable(true);
        playBtn.setContentDescription("Pause");
        int btnSize = BulkTheme.dp(a, 40);
        controls.addView(playBtn, new LinearLayout.LayoutParams(btnSize, btnSize));
        setPlayIcon(a, playBtn, false); // autoplay: pehle pause icon

        final SeekBar seek = new SeekBar(a);
        seek.setMax(0);
        seek.setEnabled(false);
        ColorStateList accent = ColorStateList.valueOf(BulkTheme.accent(a));
        seek.setProgressTintList(accent);
        seek.setThumbTintList(accent);
        seek.setProgressBackgroundTintList(
            ColorStateList.valueOf(0x59FFFFFF));
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        seekLp.setMargins(BulkTheme.dp(a, 8), 0, BulkTheme.dp(a, 8), 0);
        controls.addView(seek, seekLp);

        final TextView time = new TextView(a);
        time.setText("0:00 / 0:00");
        time.setTextSize(12);
        time.setTypeface(Typeface.MONOSPACE);
        time.setTextColor(Color.WHITE);
        controls.addView(time, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] scrubbing = {false};
        final boolean[] completed = {false};
        final boolean[] dismissed = {false};

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                try {
                    if (!scrubbing[0] && videoView.getDuration() > 0) {
                        int pos = videoView.getCurrentPosition();
                        seek.setProgress(pos);
                        time.setText(formatTime(pos) + " / "
                            + formatTime(videoView.getDuration()));
                    }
                } catch (Throwable ignored) {}
                handler.postDelayed(this, 250);
            }
        };

        final Runnable toggle = () -> {
            try {
                if (videoView.isPlaying()) {
                    videoView.pause();
                    setPlayIcon(a, playBtn, true);
                    playBtn.setContentDescription("Play");
                } else {
                    if (completed[0]) {
                        videoView.seekTo(0);
                        seek.setProgress(0);
                        completed[0] = false;
                    }
                    videoView.start();
                    setPlayIcon(a, playBtn, false);
                    playBtn.setContentDescription("Pause");
                }
            } catch (Throwable ignored) {}
        };
        playBtn.setOnClickListener(v -> toggle.run());
        videoView.setOnClickListener(v -> {
            if (System.currentTimeMillis() < suppressClickUntil[0]) return;
            toggle.run();
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    time.setText(formatTime(progress) + " / "
                        + formatTime(Math.max(0, videoView.getDuration())));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                scrubbing[0] = true;
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                scrubbing[0] = false;
                completed[0] = false;
                try { videoView.seekTo(sb.getProgress()); } catch (Throwable ignored) {}
            }
        });

        videoView.setOnPreparedListener(mp -> {
            if (dismissed[0] || !dialog.isShowing()) {
                try { videoView.stopPlayback(); } catch (Throwable ignored) {}
                return;
            }
            int duration = videoView.getDuration();
            if (duration > 0) {
                seek.setMax(duration);
                seek.setEnabled(true);
                time.setText("0:00 / " + formatTime(duration));
            }
            poster.setVisibility(View.GONE);
            videoView.start(); // autoplay
            setPlayIcon(a, playBtn, false);
            playBtn.setContentDescription("Pause");
            handler.removeCallbacks(ticker);
            handler.post(ticker);
        });
        videoView.setOnCompletionListener(mp -> {
            completed[0] = true;
            int duration = videoView.getDuration();
            if (duration > 0) {
                seek.setProgress(duration);
                time.setText(formatTime(duration) + " / " + formatTime(duration));
            }
            setPlayIcon(a, playBtn, true);
            playBtn.setContentDescription("Play");
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            handler.removeCallbacks(ticker);
            setPlayIcon(a, playBtn, true);
            playBtn.setContentDescription("Play");
            return true; // system error dialog na aye
        });

        try {
            videoView.setVideoURI(uri);
            videoView.requestFocus();
        } catch (Exception e) {
        }
        // Page badle ya preview band ho: ticker band,
        // playback stop + player release.
        return () -> {
            dismissed[0] = true;
            handler.removeCallbacks(ticker);
            try { videoView.stopPlayback(); } catch (Throwable ignored) {}
        };
    }

    /** Gol button ke andar play triangle ya pause ki do bars. */
    private static void setPlayIcon(Activity a, FrameLayout btn, boolean play) {
        btn.removeAllViews();
        if (play) {
            ImageView iv = BulkTheme.icon(a, R.drawable.ic_bulk_play,
                BulkTheme.onAccent(a), 18);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                BulkTheme.dp(a, 18), BulkTheme.dp(a, 18));
            lp.gravity = Gravity.CENTER;
            // Triangle optical center se thora right lagta hai
            lp.leftMargin = BulkTheme.dp(a, 2);
            btn.addView(iv, lp);
        } else {
            LinearLayout bars = new LinearLayout(a);
            bars.setOrientation(LinearLayout.HORIZONTAL);
            bars.setGravity(Gravity.CENTER);
            for (int i = 0; i < 2; i++) {
                View bar = new View(a);
                bar.setBackground(BulkTheme.roundedBg(a, BulkTheme.onAccent(a),
                    2, android.graphics.Color.TRANSPARENT, 0));
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    BulkTheme.dp(a, 4), BulkTheme.dp(a, 16));
                if (i == 0) barLp.rightMargin = BulkTheme.dp(a, 4);
                bars.addView(bar, barLp);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER;
            btn.addView(bars, lp);
        }
    }

    private static String formatTime(int ms) {
        if (ms < 0) ms = 0;
        int totalSec = ms / 1000;
        int sec = totalSec % 60;
        int min = (totalSec / 60) % 60;
        int hr = totalSec / 3600;
        if (hr > 0) return String.format(Locale.US, "%d:%02d:%02d", hr, min, sec);
        return String.format(Locale.US, "%d:%02d", min, sec);
    }
}
