package com.termux.app;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

/**
 * Termux Mod v163 — Projects status box ka premium dark background.
 *
 * Layered depth, kabhi flat nahi:
 *  1. Soft deep shadow — card ke neeche teen halki siyah
 *     paratoun wala gol saya.
 *  2. Deep charcoal body — diagonal gradient (#262730 →
 *     #131419 → #0A0A0E), har theme me dark hi rehta hai.
 *  3. Theme-accent glow — do konoun (upar-left, neeche-right)
 *     me accent rang ki naram roshni; tint mojooda theme ke
 *     accent se ata hai.
 *  4. Fine texture — boht halki noise grain (tile), premium
 *     glass feel ke liye.
 *  5. Glossy top highlight — upar wale hisse me safed chamak
 *     or 1px ki chamakti top edge.
 *
 * Text is par nahi banta — box ke TextViews alag hain (naam
 * safed, Ready number accent me), is liye har theme me
 * parhna asaan rehta hai.
 */
public class BulkPremiumBoxDrawable extends Drawable {

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mAccent;
    private final float mRadiusPx;
    private final float mShadowPx;

    private static Bitmap sNoiseTile;

    public BulkPremiumBoxDrawable(int accentColor, float radiusPx, float shadowPx) {
        mAccent = accentColor;
        mRadiusPx = radiusPx;
        mShadowPx = Math.max(2f, shadowPx);
    }

    /** Card ka asal rect — neeche shadow ki jagah chhod kar. */
    private RectF cardRect(Rect b) {
        return new RectF(b.left + 2f, b.top + 1f,
            b.right - 2f, b.bottom - mShadowPx);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        RectF card = cardRect(b);
        Path cardPath = new Path();
        cardPath.addRoundRect(card, mRadiusPx, mRadiusPx, Path.Direction.CW);

        // 1) Soft deep shadow — teen parat, har parat thodi
        //    zyada phaili hui or halki (baked, har device par ek jesi)
        for (int i = 3; i >= 1; i--) {
            RectF sh = new RectF(card.left + i * 0.8f,
                card.top + mShadowPx * 0.45f + i * 0.9f,
                card.right - i * 0.8f,
                card.bottom + mShadowPx * 0.55f + i * 1.1f);
            mPaint.setShader(null);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(Color.argb(16 * i, 0, 0, 0));
            canvas.drawRoundRect(sh, mRadiusPx, mRadiusPx, mPaint);
        }

        // 2) Deep charcoal body (diagonal gradient)
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setShader(new LinearGradient(card.left, card.top,
            card.right, card.bottom,
            new int[]{0xFF262730, 0xFF14151A, 0xFF0A0A0E},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(cardPath, mPaint);

        // Card ke andar ki layers — clip lazmi taake glow/texture
        // gol konoun se bahar na nikle
        canvas.save();
        canvas.clipPath(cardPath);

        // 3) Accent glow — upar-left zyada, neeche-right kam
        float glowR = card.width() * 0.95f;
        mPaint.setShader(new RadialGradient(card.left, card.top, glowR,
            Color.argb(96, Color.red(mAccent), Color.green(mAccent),
                Color.blue(mAccent)),
            Color.argb(0, Color.red(mAccent), Color.green(mAccent),
                Color.blue(mAccent)),
            Shader.TileMode.CLAMP));
        canvas.drawRect(card, mPaint);
        mPaint.setShader(new RadialGradient(card.right, card.bottom, glowR,
            Color.argb(56, Color.red(mAccent), Color.green(mAccent),
                Color.blue(mAccent)),
            Color.argb(0, Color.red(mAccent), Color.green(mAccent),
                Color.blue(mAccent)),
            Shader.TileMode.CLAMP));
        canvas.drawRect(card, mPaint);

        // 4) Fine noise texture (halki grain)
        Bitmap tile = noiseTile();
        if (tile != null) {
            Paint np = new Paint();
            np.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT));
            canvas.drawRect(card, np);
        }

        // 5) Glossy top highlight — upar wale 55% hisse me
        //    safed chamak, neeche ghayab
        mPaint.setShader(new LinearGradient(card.left, card.top,
            card.left, card.top + card.height() * 0.55f,
            Color.argb(44, 255, 255, 255), Color.argb(0, 255, 255, 255),
            Shader.TileMode.CLAMP));
        canvas.drawRect(card, mPaint);
        canvas.restore();

        // Glossy edge — gol frame ki patli stroke, upar chamak
        // zyada, neeche halki (glass ka kinara)
        mPaint.setShader(new LinearGradient(card.left, card.top,
            card.left, card.bottom,
            Color.argb(168, 255, 255, 255), Color.argb(22, 255, 255, 255),
            Shader.TileMode.CLAMP));
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1.4f);
        RectF edge = new RectF(card.left + 0.7f, card.top + 0.7f,
            card.right - 0.7f, card.bottom - 0.7f);
        canvas.drawRoundRect(edge, mRadiusPx - 0.7f, mRadiusPx - 0.7f, mPaint);
        mPaint.setShader(null);
    }

    /** Halki noise grain ki tile — ek dafa banti hai (fixed seed). */
    private static Bitmap noiseTile() {
        if (sNoiseTile != null) return sNoiseTile;
        try {
            int s = 128;
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Random rnd = new Random(42);
            for (int y = 0; y < s; y++) {
                for (int x = 0; x < s; x++) {
                    int a = rnd.nextInt(11); // 0..10 — sirf ek jhalak
                    bmp.setPixel(x, y, Color.argb(a, 255, 255, 255));
                }
            }
            sNoiseTile = bmp;
        } catch (Exception e) {
            sNoiseTile = null;
        }
        return sNoiseTile;
    }

    @Override
    public void getOutline(Outline outline) {
        RectF card = cardRect(getBounds());
        // int wali setRoundRect (API 21+) — RectF wali API 29 ki hai
        outline.setRoundRect((int) card.left, (int) card.top,
            (int) card.right, (int) card.bottom, mRadiusPx);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter colorFilter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
