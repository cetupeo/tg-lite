package org.tglite.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/**
 * Minimal UI density and flat drawable helpers (zero XML shape inflation overhead).
 */
public final class UiUtil {

    private UiUtil() {}

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable roundedRect(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private static final int[] AVATAR_COLORS = new int[]{
            0xFFE56555, 0xFFF28C48, 0xFF8E85EE, 0xFF76C84D,
            0xFF5FBED5, 0xFF549CDD, 0xFFF2749A
    };

    public static int avatarColorForId(long id) {
        return AVATAR_COLORS[(int) (Math.abs(id) % AVATAR_COLORS.length)];
    }

    public static String initials(String title) {
        if (title == null) return "?";
        String t = title.trim();
        if (t.isEmpty()) return "?";
        String[] parts = t.split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
        }
        return t.substring(0, Math.min(2, t.length())).toUpperCase();
    }
}
