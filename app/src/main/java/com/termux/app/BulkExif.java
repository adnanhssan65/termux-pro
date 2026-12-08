package com.termux.app;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.InputStream;

/**
 * Termux Mod v158 — EXIF orientation ka hisaab (picker
 * thumbnails ke liye).
 *
 * Masla (owner ki report): All Images picker me kuch photos
 * ulta/tercha dikhte thay — thumbnail loaders BitmapFactory
 * se seedha decode karte thay or EXIF orientation kabhi
 * lagate hi nahi thay. Camera photos ki asal rakh (upright)
 * aksar sirf EXIF tag me hoti hai; tag na parho to stored
 * pixels jis haal me hain wese hi dikhte hain.
 *
 * Ye class do hisson me hai:
 *  - PURE hisaab (rotationDegrees / flipHorizontal /
 *    swapsAxes / mapPoint): orientation value se sahi
 *    transform — JVM tests isi ko parakhte hain.
 *  - Android hissa (orientationOf / applyOrientation):
 *    stream se tag parhna or bitmap par Matrix lagana.
 *
 * Canonical table (har EXIF reader yahi karta hai;
 * transpose/transverse wali jori 5/7 aksar ghalti se
 * aapas me badal jati hai — ye table PIL ke
 * ImageOps.exif_transpose se verify ki gayi hai):
 *   1 = normal            2 = flip horizontal
 *   3 = rotate 180        4 = flip + rotate 180 (flip vertical)
 *   5 = flip + rotate 270 6 = rotate 90
 *   7 = flip + rotate 90  8 = rotate 270
 * Apply ki tartib: pehle flip, phir rotation (degrees
 * clockwise, screen coords — Android Matrix.postRotate
 * wali hi disha).
 */
public final class BulkExif {

    private BulkExif() {}

    // ------------------------------------------------------------ pure hisaab

    /** Is orientation ke liye clockwise rotation (degrees). */
    public static int rotationDegrees(int orientation) {
        switch (orientation) {
            case 3: case 4: return 180;
            case 5: case 8: return 270;
            case 6: case 7: return 90;
            default: return 0;
        }
    }

    /** Is orientation me horizontal mirror bhi hai? */
    public static boolean flipHorizontal(int orientation) {
        return orientation == 2 || orientation == 4
            || orientation == 5 || orientation == 7;
    }

    /** Is orientation ke baad width/height aapas me badalte hain? */
    public static boolean swapsAxes(int orientation) {
        return orientation >= 5 && orientation <= 8;
    }

    /** Koi transform chahiye bhi ya file pehle se seedhi hai? */
    public static boolean needsTransform(int orientation) {
        return rotationDegrees(orientation) != 0 || flipHorizontal(orientation);
    }

    /** Transform ke baad ki width. */
    public static int orientedWidth(int orientation, int w, int h) {
        return swapsAxes(orientation) ? h : w;
    }

    /** Transform ke baad ki height. */
    public static int orientedHeight(int orientation, int w, int h) {
        return swapsAxes(orientation) ? w : h;
    }

    /**
     * Pure: source pixel (x, y) transform ke baad kahan
     * jayega — {newX, newY}. Tartib: pehle flip horizontal
     * (agar hai), phir clockwise rotation. Tests isi se
     * poori grid ghuma kar upright hona parakhte hain.
     */
    public static int[] mapPoint(int orientation, int w, int h, int x, int y) {
        int cx = x, cy = y, cw = w, ch = h;
        if (flipHorizontal(orientation)) {
            cx = cw - 1 - cx;
        }
        switch (rotationDegrees(orientation)) {
            case 90: {
                int nx = ch - 1 - cy;
                cy = cx;
                cx = nx;
                int t = cw; cw = ch; ch = t;
                break;
            }
            case 180: {
                cx = cw - 1 - cx;
                cy = ch - 1 - cy;
                break;
            }
            case 270: {
                int nx = cy;
                cy = cw - 1 - cx;
                cx = nx;
                int t = cw; cw = ch; ch = t;
                break;
            }
            default:
                break;
        }
        return new int[]{cx, cy};
    }

    // ------------------------------------------------------------ Android hissa

    /**
     * Stream se EXIF orientation parho. Koi bhi kharabi
     * (EXIF na ho, format ajnabi ho) to ORIENTATION_NORMAL —
     * thumbnail wese hi rahe ga jesa pehle banta tha.
     * Stream band karna caller ki zimmedari hai.
     */
    public static int orientationOf(InputStream in) {
        if (in == null) return ExifInterface.ORIENTATION_NORMAL;
        try {
            ExifInterface exif = new ExifInterface(in);
            return exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    /**
     * Bitmap par orientation ka transform lagao. Transform
     * na chahiye ho (ya fail ho jaye) to asal bitmap hi
     * wapas — naya bitmap bane to purana recycle ho jata
     * hai (caller purane ko dobara istemal na kare).
     */
    public static Bitmap applyOrientation(Bitmap bmp, int orientation) {
        if (bmp == null || !needsTransform(orientation)) return bmp;
        Matrix m = new Matrix();
        if (flipHorizontal(orientation)) m.postScale(-1, 1);
        int deg = rotationDegrees(orientation);
        if (deg != 0) m.postRotate(deg);
        try {
            Bitmap out = Bitmap.createBitmap(bmp, 0, 0,
                bmp.getWidth(), bmp.getHeight(), m, true);
            if (out != bmp) bmp.recycle();
            return out;
        } catch (Exception e) {
            return bmp;
        }
    }
}
