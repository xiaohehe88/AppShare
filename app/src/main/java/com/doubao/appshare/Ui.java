package com.doubao.appshare;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.ContextCompat;

/** 一些运行时拼装的小控件样式，省掉一堆只在两处用到的 drawable xml。 */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    public static int color(Context c, int res) {
        return ContextCompat.getColor(c, res);
    }

    public static GradientDrawable round(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != Color.TRANSPARENT) d.setStroke(dp(c, 1.4f), stroke);
        return d;
    }

    /** 列表卡片：壁纸磨砂底 + 一层浅白，选中时更实并描边。 */
    public static Drawable card(Context c, View host, boolean selected) {
        int fill = color(c, selected ? R.color.glass_card_strong : R.color.glass_card);
        int stroke = selected ? color(c, R.color.accent) : color(c, R.color.glass_stroke);
        Drawable d = Frosted.glass(c, host, fill, stroke, 16, 1, false);
        return new InsetDrawable(d, dp(c, 2), 0, dp(c, 2), dp(c, 8));
    }

    /** 选项胶囊：浅白磨砂玻璃，选中时更实一点。 */
    public static Drawable pill(Context c, View host, boolean active) {
        return Frosted.glass(c, host,
                color(c, active ? R.color.glass_strong : R.color.glass),
                color(c, R.color.glass_stroke), 100, 1, true);
    }

    public static Drawable searchField(Context c, View host) {
        return Frosted.glass(c, host, color(c, R.color.glass),
                color(c, R.color.glass_stroke), 14, 1, true);
    }

    public static GradientDrawable primaryButton(Context c) {
        return round(c, color(c, R.color.accent), Color.TRANSPARENT, 100);
    }

    public static Drawable panel(Context c, View host) {
        return Frosted.glass(c, host, color(c, R.color.glass_strong),
                color(c, R.color.glass_stroke), 20, 1, true);
    }

    public static void setTextColorFor(View v, int color) {
        if (v instanceof android.widget.TextView) {
            ((android.widget.TextView) v).setTextColor(color);
        }
    }

    private static int blend(int base, int overlay, float ratio) {
        int r = (int) (Color.red(base) * (1 - ratio) + Color.red(overlay) * ratio);
        int g = (int) (Color.green(base) * (1 - ratio) + Color.green(overlay) * ratio);
        int b = (int) (Color.blue(base) * (1 - ratio) + Color.blue(overlay) * ratio);
        return Color.rgb(r, g, b);
    }
}
