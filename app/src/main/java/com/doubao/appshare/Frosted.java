package com.doubao.appshare;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.View;

/**
 * 自己实现的「背景磨砂」：把壁纸缩到 1/8 做多次盒式模糊，再按控件在屏幕上的位置
 * 取对应区域贴到控件底下，然后盖一层浅白。这样不依赖系统的窗口模糊开关，
 * 任何机型上磨砂效果都一样，列表滚动时跟着实时取景。
 */
public final class Frosted {

    /** 壁纸缩小倍数。 */
    private static final float SCALE = 8f;
    /** 小图上的模糊半径，折算到屏幕空间约 160px。 */
    private static final int SMALL_RADIUS = 20;
    private static final int PASSES = 4;

    private static Bitmap sBackdrop;
    /** 选项专用的「二次模糊」底图：在已经糊过的图上再缩一半、再糊一遍。 */
    private static Bitmap sDeep;
    private static int sScreenW;
    private static int sScreenH;

    private Frosted() {
    }

    /** 磨砂玻璃面：fill 是盖在上面的颜色。deep=true 时用更糊的底图（用于选项）。 */
    public static Drawable glass(Context c, View host, int fillColor, int strokeColor,
                                 float radiusDp, int strokeDp, boolean deep) {
        return new GlassDrawable(c, host, fillColor, strokeColor, radiusDp, strokeDp, deep);
    }

    public static Drawable glass(Context c, View host, int fillColor, int strokeColor,
                                 float radiusDp, int strokeDp) {
        return glass(c, host, fillColor, strokeColor, radiusDp, strokeDp, false);
    }

    /** 给选项用的二次模糊底图。 */
    private static synchronized Bitmap deepBackdrop(Context c) {
        Bitmap base = backdrop(c);
        if (base == null) return null;
        if (sDeep != null && sDeepScreenW == sScreenW) return sDeep;
        int w = Math.max(1, base.getWidth() / 4);
        int h = Math.max(1, base.getHeight() / 4);
        Bitmap half = Bitmap.createScaledBitmap(base, w, h, true);
        sDeep = boxBlur(half, 14, 5);
        if (sDeep != half) half.recycle();
        sDeepScreenW = sScreenW;
        return sDeep;
    }

    private static int sDeepScreenW;

    private static synchronized Bitmap backdrop(Context c) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        if (sBackdrop != null && sScreenW == dm.widthPixels && sScreenH == dm.heightPixels) {
            return sBackdrop;
        }
        sScreenW = dm.widthPixels;
        sScreenH = dm.heightPixels;
        sBackdrop = null;
        try {
            Drawable wall = android.app.WallpaperManager.getInstance(c).getDrawable();
            if (wall != null) {
                int smallW = Math.max(1, Math.round(sScreenW / SCALE));
                int smallH = Math.max(1, Math.round(sScreenH / SCALE));
                // 直接画到小图上，避免先建一张整屏大 bitmap 占十几兆
                Bitmap small = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(small);
                float w = wall.getIntrinsicWidth() > 0 ? wall.getIntrinsicWidth() : smallW;
                float h = wall.getIntrinsicHeight() > 0 ? wall.getIntrinsicHeight() : smallH;
                float k = Math.max(smallW / w, smallH / h);
                int dw = Math.round(w * k);
                int dh = Math.round(h * k);
                wall.setBounds((smallW - dw) / 2, (smallH - dh) / 2,
                        (smallW + dw) / 2, (smallH + dh) / 2);
                wall.draw(canvas);
                sBackdrop = boxBlur(small, SMALL_RADIUS, PASSES);
                if (sBackdrop != small) small.recycle();
            }
        } catch (Throwable ignored) {
            sBackdrop = null;
        }
        return sBackdrop;
    }

    /** 多次盒式模糊，足够做出磨砂感，比高斯快很多。 */
    private static Bitmap boxBlur(Bitmap src, int radius, int passes) {
        if (radius <= 0) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        int[] in = new int[w * h];
        src.getPixels(in, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        for (int p = 0; p < passes; p++) {
            blurPass(in, tmp, w, h, radius, true);
            blurPass(tmp, in, w, h, radius, false);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(in, 0, w, 0, 0, w, h);
        return out;
    }

    private static void blurPass(int[] src, int[] dst, int w, int h, int r, boolean horizontal) {
        int len = horizontal ? w : h;
        int lines = horizontal ? h : w;
        int div = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int a = 0, rr = 0, gg = 0, bb = 0;
            for (int i = -r; i <= r; i++) {
                int c = pixel(src, w, h, line, i, len, horizontal);
                a += (c >>> 24);
                rr += (c >> 16) & 0xFF;
                gg += (c >> 8) & 0xFF;
                bb += c & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                int out = ((a / div) << 24) | ((rr / div) << 16) | ((gg / div) << 8) | (bb / div);
                setPixel(dst, w, h, line, i, out, horizontal);
                int add = pixel(src, w, h, line, i + r + 1, len, horizontal);
                int sub = pixel(src, w, h, line, i - r, len, horizontal);
                a += ((add >>> 24) - (sub >>> 24));
                rr += (((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF));
                gg += (((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF));
                bb += ((add & 0xFF) - (sub & 0xFF));
            }
        }
    }

    private static int pixel(int[] px, int w, int h, int line, int i, int len, boolean horizontal) {
        int idx = Math.max(0, Math.min(len - 1, i));
        int x = horizontal ? idx : line;
        int y = horizontal ? line : idx;
        return px[y * w + x];
    }

    private static void setPixel(int[] px, int w, int h, int line, int i, int color, boolean horizontal) {
        int x = horizontal ? i : line;
        int y = horizontal ? line : i;
        px[y * w + x] = color;
    }

    private static final class GlassDrawable extends Drawable {
        private final View host;
        private final float scale;
        private final float radius;
        private final int strokeWidth;
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint filmPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final BitmapShader shader;
        private final int[] loc = new int[2];
        private final RectF rect = new RectF();

        GlassDrawable(Context c, View host, int fill, int stroke, float radiusDp, int strokeDp,
                      boolean deep) {
            this.host = host;
            this.radius = Ui.dp(c, radiusDp);
            this.strokeWidth = strokeDp <= 0 ? 0 : Ui.dp(c, strokeDp);

            Bitmap b = deep ? deepBackdrop(c) : backdrop(c);
            if (b != null) {
                shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                scale = (float) sScreenW / b.getWidth();
            } else {
                shader = null;
                scale = 1f;
            }
            fillPaint.setColor(fill);
            filmPaint.setColor(Ui.color(c, R.color.film));
            strokePaint.setColor(stroke);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeWidth);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float inset = strokeWidth / 2f;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            if (shader != null && host != null) {
                host.getLocationOnScreen(loc);
                matrix.setScale(scale, scale);
                matrix.postTranslate(-loc[0], -loc[1]);
                shader.setLocalMatrix(matrix);
                shaderPaint.setShader(shader);
                canvas.drawRoundRect(rect, radius, radius, shaderPaint);
            }
            canvas.drawRoundRect(rect, radius, radius, filmPaint);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (strokeWidth > 0) canvas.drawRoundRect(rect, radius, radius, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static int white(int alpha) {
        return Color.argb(alpha, 255, 255, 255);
    }
}
