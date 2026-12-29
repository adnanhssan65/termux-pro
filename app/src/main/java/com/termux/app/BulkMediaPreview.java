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
import android.util.LruCache;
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
        // v180: pehle 2x vertical shart thi — halka tirchha
        // swipe bhi ruk jata tha, aage jata hi nahi tha
        if (Math.abs(dx) < threshold || Math.abs(dx) < Math.abs(dy) * 1.2f) {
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
        // v180: tez swipe par har page ka naya video player
        // banta tha — 3-4 video ke baad decoder/surface jama
        // ho kar swipe ruk jata tha. Ab page build ke beech
        // chhota waqfa hai; beech walay swipe sirf target
        // badalte hain, aakhri page ek dafa banta hai.
        final Handler pageHandler = new Handler(Looper.getMainLooper());
        final long[] lastBuildAt = {0};
        final Runnable[] pendingBuild = {null};
        final Runnable[] requestBuild = new Runnable[1];
        // v180 images bhi video jaisi tez: agli/pichli ka
        // cached thumbnail pehle se tayyar, full decode baad me.
        // Cache size par mehdood hai, memory nahi bharegi.
        final LruCache<String, Bitmap> imageCache =
            new LruCache<String, Bitmap>(24 * 1024 * 1024) {
                @Override protected int sizeOf(String k, Bitmap b) {
                    return b.getByteCount();
                }
            };
        final java.util.concurrent.ExecutorService imagePool =
            java.util.concurrent.Executors.newFixedThreadPool(2);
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
            lastBuildAt[0] = System.currentTimeMillis();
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
                cleanup[0] = buildImage(a, dialog, mediaBox, uri,
                    gen, generation, imageCache, imagePool);
                prefetchImageThumbs(a, pager, current[0],
                    imageCache, imagePool);
            }
            attachSwipeTree(a, pageBox, pageBox, pager, current,
                requestBuild, suppressClickUntil);
            updateSelect.run();
          } catch (Throwable ignored) {
            // v179 crash guard: page na bane to preview band,
            // app kabhi band nahi hoga
            try { dialog.dismiss(); } catch (Throwable ignored2) {}
          }
        };
        requestBuild[0] = () -> {
            // v180: waqfa sirf video player ke liye hai.
            // Image page foran bane, warna swipe sust/atka
            // lagta tha; cached thumbnail se foran dikhega.
            boolean targetVideo = current[0] >= 0
                && current[0] < pager.count()
                && pager.video(current[0]);
            if (!targetVideo) {
                if (pendingBuild[0] != null) {
                    pageHandler.removeCallbacks(pendingBuild[0]);
                    pendingBuild[0] = null;
                }
                buildPage[0].run();
                return;
            }
            long wait = 220 - (System.currentTimeMillis() - lastBuildAt[0]);
            if (pendingBuild[0] != null) {
                pageHandler.removeCallbacks(pendingBuild[0]);
                pendingBuild[0] = null;
            }
            if (wait <= 0) {
                buildPage[0].run();
            } else {
                // Select gola foran naye page wala dikhe,
                // video page waqfay ke baad ek dafa bane
                updateSelect.run();
                pendingBuild[0] = () -> {
                    pendingBuild[0] = null;
                    if (dialog.isShowing()) buildPage[0].run();
                };
                pageHandler.postDelayed(pendingBuild[0], wait);
            }
        };
        dialog.setOnDismissListener(d -> {
            if (pendingBuild[0] != null) {
                pageHandler.removeCallbacks(pendingBuild[0]);
                pendingBuild[0] = null;
            }
            generation[0]++;
            try { imagePool.shutdownNow(); } catch (Throwable ignored) {}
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
        // Ek hi touch halat poore page ke liye — pehle har
        // view ka apna down tha, touch dusri view par jaye
        // to hisaab reset ho kar swipe ruk jata tha
        attachSwipeTree(a, view, pageBox, pager, current, buildPage,
            suppressClickUntil, new float[2], new boolean[1]);
    }

    private static void attachSwipeTree(final Activity a, View view,
                                        final FrameLayout pageBox,
                                        final Pager pager,
                                        final int[] current,
                                        final Runnable[] buildPage,
                                        final long[] suppressClickUntil,
                                        final float[] down,
                                        final boolean[] dragging) {
        if ("previewControls".equals(view.getTag())) return;
        attachSwipe(a, view, pageBox, pager, current, buildPage,
            suppressClickUntil, down, dragging);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachSwipeTree(a, group.getChildAt(i), pageBox, pager,
                    current, buildPage, suppressClickUntil, down, dragging);
            }
        }
    }

    private static void attachSwipe(final Activity a, View view,
                                    final FrameLayout pageBox,
                                    final Pager pager,
                                    final int[] current,
                                    final Runnable[] buildPage,
                                    final long[] suppressClickUntil,
                                    final float[] down,
                                    final boolean[] dragging) {
        view.setOnTouchListener((v, e) -> {
            int act = e.getActionMasked();
            // v180: raw (screen) number — page hilne par view
            // ke andar wala number badal jata tha, fasla
            // ghalat ho kar swipe adhoora reh jata tha
            if (act == MotionEvent.ACTION_DOWN) {
                down[0] = e.getRawX();
                down[1] = e.getRawY();
                dragging[0] = false;
                View page = pageBox.getChildAt(0);
                if (page != null) {
                    page.animate().cancel();
                    page.setTranslationX(0);
                }
                // v180 audit: DOWN par true lazmi — warna
                // image view touch stream hi nahi deta aur
                // MOVE/UP kabhi ate hi nahi, swipe ruk jata hai
                return true;
            } else if (act == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - down[0];
                float dy = e.getRawY() - down[1];
                if (Math.abs(dx) > BulkTheme.dp(a, 12)
                        && Math.abs(dx) > Math.abs(dy)) {
                    dragging[0] = true;
                    View page = pageBox.getChildAt(0);
                    if (page != null) {
                        page.animate().cancel();
                        page.setTranslationX(dx);
                    }
                    return true;
                }
            } else if (act == MotionEvent.ACTION_UP
                    || act == MotionEvent.ACTION_CANCEL
                    || act == MotionEvent.ACTION_POINTER_DOWN) {
                float dx = e.getRawX() - down[0];
                float dy = e.getRawY() - down[1];
                int target = act != MotionEvent.ACTION_UP
                    ? current[0]
                    : swipeTarget(current[0], pager.count(),
                        dx, dy, BulkTheme.dp(a, 40));
                boolean wasDragging = dragging[0];
                dragging[0] = false;
                if (target == current[0] && wasDragging) {
                    // Adhoora swipe: page wapas apni jagah,
                    // atka nahi rehta
                    View page = pageBox.getChildAt(0);
                    if (page != null) {
                        page.animate().translationX(0)
                            .setDuration(140).start();
                    }
                    suppressClickUntil[0] =
                        System.currentTimeMillis() + 350;
                    return true;
                }
                if (target != current[0]) {
                    current[0] = target;
                    suppressClickUntil[0] =
                        System.currentTimeMillis() + 350;
                    buildPage[0].run();
                    // Halki slide: naya page swipe wali simt se aye
                    View page = pageBox.getChildAt(0);
                    if (page != null) {
                        page.animate().cancel();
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

    /** Cached thumbnail (tez) — na mile to null, full decode chalega. */
    private static Bitmap loadImageThumb(Activity a, Uri uri,
            android.os.CancellationSignal signal) {
        if (android.os.Build.VERSION.SDK_INT < 29) return null;
        try {
            return a.getContentResolver().loadThumbnail(uri,
                new android.util.Size(720, 720), signal);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Agli/pichli image ka thumbnail pehle se cache me. */
    private static void prefetchImageThumbs(final Activity a,
            final Pager pager, final int pos,
            final LruCache<String, Bitmap> cache,
            final java.util.concurrent.ExecutorService pool) {
        for (int d : new int[]{-1, 1}) {
            final int target = pos + d;
            if (target < 0 || target >= pager.count()
                    || pager.video(target)) continue;
            final Uri uri = pager.uri(target);
            if (uri == null || cache.get(uri.toString()) != null) continue;
            try {
                pool.execute(() -> {
                    if (cache.get(uri.toString()) != null) return;
                    Bitmap thumb = loadImageThumb(a, uri, null);
                    if (thumb != null) cache.put(uri.toString(), thumb);
                });
            } catch (Throwable ignored) {}
        }
    }

    private static Runnable buildImage(final Activity a,
            final Dialog dialog, FrameLayout mediaBox, final Uri uri,
            final int gen, final int[] generation,
            final LruCache<String, Bitmap> cache,
            final java.util.concurrent.ExecutorService pool) {
        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(true);
        iv.setContentDescription("Image preview");
        mediaBox.addView(iv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

        // Cache me thumbnail ho to foran dikhao — swipe par
        // kaali screen / intezar nahi ayega
        Bitmap cached = cache.get(uri.toString());
        if (cached != null) iv.setImageBitmap(cached);

        final android.os.CancellationSignal[] signal =
            {new android.os.CancellationSignal()};
        // Bari (4K) image full decode par OOM de sakti hai —
        // screen size ke hisab se sampled decode, pool par.
        // Tez swipe par purana kaam generation dekh kar ruk
        // jata hai, thread jama nahi hote.
        final int req = Math.min(1280, Math.max(
            a.getResources().getDisplayMetrics().widthPixels,
            a.getResources().getDisplayMetrics().heightPixels));
        try {
            pool.execute(() -> {
                Bitmap bmp = null;
                try {
                    if (gen != generation[0]) return;
                    if (cached == null) {
                        Bitmap thumb = loadImageThumb(a, uri, signal[0]);
                        if (thumb != null) {
                            cache.put(uri.toString(), thumb);
                            a.runOnUiThread(() -> {
                                if (dialog.isShowing()
                                        && gen == generation[0]) {
                                    iv.setImageBitmap(thumb);
                                }
                            });
                        }
                    }
                    if (gen != generation[0]) return;
                    BitmapFactory.Options bounds =
                        new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    try (InputStream in =
                            a.getContentResolver().openInputStream(uri)) {
                        if (in != null) BitmapFactory.decodeStream(
                            in, null, bounds);
                    }
                    if (gen != generation[0]) return;
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        BitmapFactory.Options opts =
                            new BitmapFactory.Options();
                        opts.inSampleSize = sampleSize(
                            bounds.outWidth, bounds.outHeight, req);
                        try (InputStream in =
                                a.getContentResolver().openInputStream(uri)) {
                            if (in != null) bmp =
                                BitmapFactory.decodeStream(in, null, opts);
                        }
                    }
                } catch (Throwable ignored) {}
                final Bitmap result = bmp;
                a.runOnUiThread(() -> {
                    if (!dialog.isShowing() || a.isFinishing()
                            || a.isDestroyed()) return;
                    if (gen != generation[0]) return;
                    if (result != null) iv.setImageBitmap(result);
                });
            });
        } catch (Throwable ignored) {}
        return () -> {
            try { signal[0].cancel(); } catch (Throwable ignored) {}
        };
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
        final android.os.CancellationSignal[] posterSignal =
            {new android.os.CancellationSignal()};
        new Thread(() -> {
            Bitmap frame = null;
            android.media.MediaMetadataRetriever mmr = null;
            try {
                if (gen != generation[0]) return; // purana page
                // v180: MediaStore ka cached thumbnail pehle —
                // har swipe par retriever se frame nikaalna
                // decoder se takrata tha, page sust ata tha
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    try {
                        frame = a.getContentResolver().loadThumbnail(
                            uri, new android.util.Size(512, 512),
                            posterSignal[0]);
                    } catch (Throwable ignored) {}
                }
                if (frame == null && gen == generation[0]) {
                    mmr = new android.media.MediaMetadataRetriever();
                    mmr.setDataSource(a, uri);
                    if (android.os.Build.VERSION.SDK_INT >= 27) {
                        frame = mmr.getScaledFrameAtTime(0,
                            android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            512, 512);
                    } else {
                        frame = mmr.getFrameAtTime(0);
                    }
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
            // Poster ka decoder kaam bhi rok do — puranay
            // page ka kaam naye video se takrata tha
            try { posterSignal[0].cancel(); } catch (Throwable ignored) {}
            try { videoView.stopPlayback(); } catch (Throwable ignored) {}
            try { videoView.setVideoURI(null); } catch (Throwable ignored) {}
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
