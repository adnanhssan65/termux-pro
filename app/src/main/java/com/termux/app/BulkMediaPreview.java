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
 * Istemal: BulkMediaPreview.show(activity, uri, isVideo);
 */
public final class BulkMediaPreview {

    private BulkMediaPreview() {}

    public static void show(final Activity a, final Uri uri, final boolean video) {
        if (a == null || uri == null || a.isFinishing() || a.isDestroyed()) return;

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

        FrameLayout mediaBox = new FrameLayout(a);
        mediaBox.setBackgroundColor(Color.BLACK);
        root.addView(mediaBox, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (video) {
            buildVideo(a, dialog, root, mediaBox, uri);
        } else {
            buildImage(a, dialog, mediaBox, uri);
        }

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

    // ------------------------------------------------------------ image

    private static void buildImage(final Activity a, final Dialog dialog,
                                   FrameLayout mediaBox, final Uri uri) {
        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(true);
        iv.setContentDescription("Image preview");
        mediaBox.addView(iv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bari (4K) image full decode par OOM de sakti hai — screen size ke
        // hisab se sampled decode, background thread par.
        final int req = Math.max(a.getResources().getDisplayMetrics().widthPixels,
            a.getResources().getDisplayMetrics().heightPixels);
        new Thread(() -> {
            Bitmap bmp = null;
            try {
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
                if (result != null) iv.setImageBitmap(result);
                // Decode fail ho to kaali screen hi rahegi —
                // poori bari tasveer dobara kholna app band
                // kar sakta tha.
            });
        }).start();
    }

    private static int sampleSize(int w, int h, int req) {
        int sample = 1;
        while ((w / (sample * 2)) >= req || (h / (sample * 2)) >= req) sample *= 2;
        return sample;
    }

    // ------------------------------------------------------------ video

    private static void buildVideo(final Activity a, final Dialog dialog,
                                   FrameLayout root, FrameLayout mediaBox, Uri uri) {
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
                            && !a.isDestroyed()) {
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
        videoView.setOnClickListener(v -> toggle.run());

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

        // Close (X) par: ticker band, playback stop + player release.
        dialog.setOnDismissListener(d -> {
            dismissed[0] = true;
            handler.removeCallbacks(ticker);
            try { videoView.stopPlayback(); } catch (Throwable ignored) {}
        });

        try {
            videoView.setVideoURI(uri);
            videoView.requestFocus();
        } catch (Exception e) {
        }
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
