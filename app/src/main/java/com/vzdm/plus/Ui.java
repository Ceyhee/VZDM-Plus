package com.vzdm.plus;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Ui {
    public static final int DANGER = Color.parseColor("#EF5350");
    public static final int WARNING = Color.parseColor("#F59E0B");
    public static final int SUCCESS = Color.parseColor("#22C55E");

    private Ui() {
    }

    public static boolean isLight(Context ctx) {
        String customBg = Settings.customBgHex(ctx);
        if (!customBg.isEmpty()) {
            try {
                return colorLuminance(Color.parseColor(customBg)) > 0.55;
            } catch (Exception ignored) {
            }
        }
        return "Terang".equals(Settings.themeName(ctx));
    }

    public static double colorLuminance(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
    }

    private static int parseHexOr(String hex, int fallback) {
        if (hex == null || hex.isEmpty()) return fallback;
        try {
            return Color.parseColor(hex);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public static int screenWidthDp(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        if (dm.density <= 0f) return 360;
        return Math.round(dm.widthPixels / dm.density);
    }

    public static int screenMarginDp(Context ctx) {
        int sw = screenWidthDp(ctx);
        if (sw < 350) return 12;
        if (sw >= 600) return 24;
        return 16;
    }

    public static int responsiveMaxWidthPx(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int maxPx = rawDp(ctx, 640);
        return dm.widthPixels > maxPx ? maxPx : ViewGroup.LayoutParams.MATCH_PARENT;
    }

    public static FrameLayout responsiveHost(Context ctx, View child) {
        FrameLayout host = new FrameLayout(ctx);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                responsiveMaxWidthPx(ctx), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        host.addView(child, lp);
        return host;
    }

    public static LinearLayout.LayoutParams wrapParams() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static int bg(Context ctx) {
        String custom = Settings.customBgHex(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, Color.BLACK);
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t) || "Hitam Pekat".equals(t)) return Color.parseColor("#000000");
        if ("Tengah Malam".equals(t)) return Color.parseColor("#050914");
        if ("Nord".equals(t)) return Color.parseColor("#111622");
        if ("Abu".equals(t)) return Color.parseColor("#161618");
        if ("Sepia".equals(t)) return Color.parseColor("#120F0B");
        if ("Terang".equals(t)) return Color.parseColor("#F4F6F9");
        return Color.parseColor("#0D1016");
    }

    public static int card(Context ctx) {
        String custom = Settings.customCardHex(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, Color.parseColor("#0A0A0A"));
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t)) return Color.parseColor("#050505");
        if ("Hitam Pekat".equals(t)) return Color.parseColor("#0A0A0A");
        if ("Tengah Malam".equals(t)) return Color.parseColor("#0B1224");
        if ("Nord".equals(t)) return Color.parseColor("#182030");
        if ("Abu".equals(t)) return Color.parseColor("#202024");
        if ("Sepia".equals(t)) return Color.parseColor("#1B1610");
        if ("Terang".equals(t)) return Color.parseColor("#FFFFFF");
        return Color.parseColor("#151A22");
    }

    public static int toolbarBg(Context ctx) {
        String custom = Settings.toolbarBgHex(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, Color.BLACK);
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t) || "Hitam Pekat".equals(t)) return Color.parseColor("#000000");
        if ("Tengah Malam".equals(t)) return Color.parseColor("#070C1A");
        if ("Sepia".equals(t)) return Color.parseColor("#16120D");
        return card(ctx);
    }

    public static int navBg(Context ctx) {
        return toolbarBg(ctx);
    }

    public static int toolbarPillBg(Context ctx) {
        String custom = Settings.toolbarPillHex(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, cardAlt(ctx));
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t)) return Color.parseColor("#0C0C0C");
        if ("Hitam Pekat".equals(t)) return Color.parseColor("#131315");
        int tb = toolbarBg(ctx);
        if (!Settings.toolbarBgHex(ctx).isEmpty()) {
            return colorLuminance(tb) > 0.55 ? blend(tb, Color.BLACK, 0.08f) : blend(tb, Color.WHITE, 0.10f);
        }
        return cardAlt(ctx);
    }

    public static int toolbarIcon(Context ctx) {
        String custom = Settings.toolbarIconHex(ctx);
        if ("Aksen".equalsIgnoreCase(custom)) return accent(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, text(ctx));
        int tb = toolbarBg(ctx);
        return colorLuminance(tb) > 0.55 ? Color.parseColor("#11161F") : Color.parseColor("#F3F6FA");
    }

    public static int toolbarMuted(Context ctx) {
        String custom = Settings.toolbarIconHex(ctx);
        if (!custom.isEmpty()) return withAlpha(toolbarIcon(ctx), 155);
        int tb = toolbarBg(ctx);
        return colorLuminance(tb) > 0.55 ? Color.parseColor("#64748B") : Color.parseColor("#8D99A8");
    }

    public static int toolbarBorder(Context ctx) {
        String custom = Settings.toolbarBorderHex(ctx);
        if ("Mati".equalsIgnoreCase(custom)) return Color.TRANSPARENT;
        if ("Aksen".equalsIgnoreCase(custom)) return accent(ctx);
        if (!custom.isEmpty()) return parseHexOr(custom, border(ctx));
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t)) return Color.parseColor("#161616");
        return border(ctx);
    }

    public static int cardAlt(Context ctx) {
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t)) return Color.parseColor("#0D0D0D");
        if ("Hitam Pekat".equals(t)) return Color.parseColor("#151517");
        if ("Tengah Malam".equals(t)) return Color.parseColor("#131E38");
        if ("Nord".equals(t)) return Color.parseColor("#222C40");
        if ("Abu".equals(t)) return Color.parseColor("#2A2A30");
        if ("Sepia".equals(t)) return Color.parseColor("#262018");
        if ("Terang".equals(t)) return Color.parseColor("#E9EEF5");
        return Color.parseColor("#1D2430");
    }

    public static int border(Context ctx) {
        String t = Settings.themeName(ctx);
        if ("AMOLED".equals(t)) return Color.parseColor("#181818");
        if ("Hitam Pekat".equals(t)) return Color.parseColor("#222226");
        if ("Tengah Malam".equals(t)) return Color.parseColor("#1E2E52");
        if ("Nord".equals(t)) return Color.parseColor("#2B3750");
        if ("Abu".equals(t)) return Color.parseColor("#32323A");
        if ("Sepia".equals(t)) return Color.parseColor("#362D22");
        if ("Terang".equals(t)) return Color.parseColor("#DDE3EC");
        return Color.parseColor("#232B38");
    }

    public static int text(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#11161F") : Color.parseColor("#F3F6FA");
    }

    public static int muted(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#64748B") : Color.parseColor("#8D99A8");
    }

    public static int accent(Context ctx) {
        return Settings.accentColor(ctx);
    }

    public static int accentSoft(Context ctx) {
        return withAlpha(accent(ctx), isLight(ctx) ? 28 : 34);
    }

    public static int onAccent(Context ctx) {
        int c = accent(ctx);
        double lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
        return lum > 0.58 ? Color.parseColor("#0A1216") : Color.parseColor("#FFFFFF");
    }

    public static int danger(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#DC2626") : Color.parseColor("#FF6B6B");
    }

    public static int warning(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#D97706") : Color.parseColor("#FFB454");
    }

    public static int success(Context ctx) {
        return isLight(ctx) ? Color.parseColor("#16A34A") : Color.parseColor("#35D461");
    }

    public static int padH(Context ctx) {
        String d = Settings.densityStyle(ctx);
        if ("Ringkas".equals(d)) return dp(ctx, 11);
        if ("Lega".equals(d)) return dp(ctx, 18);
        return dp(ctx, 14);
    }

    public static int padV(Context ctx) {
        String d = Settings.densityStyle(ctx);
        if ("Ringkas".equals(d)) return dp(ctx, 9);
        if ("Lega".equals(d)) return dp(ctx, 15);
        return dp(ctx, 12);
    }

    public static int radius(Context ctx) {
        return Settings.cornerRadiusDp(ctx);
    }

    public static int smallRadius(Context ctx) {
        return Math.max(4, radius(ctx) - 4);
    }

    public static float sp(Context ctx, float baseSp) {
        return baseSp * Settings.textScale(ctx) * Settings.uiScale(ctx);
    }

    public static int lighten(int color, float factor) {
        int r = Math.min(255, (int) (Color.red(color) + (255 - Color.red(color)) * factor));
        int g = Math.min(255, (int) (Color.green(color) + (255 - Color.green(color)) * factor));
        int b = Math.min(255, (int) (Color.blue(color) + (255 - Color.blue(color)) * factor));
        return Color.argb(Color.alpha(color), r, g, b);
    }

    public static int blend(int base, int overlay, float ratio) {
        float inv = 1.0f - ratio;
        int r = (int) (Color.red(base) * inv + Color.red(overlay) * ratio);
        int g = (int) (Color.green(base) * inv + Color.green(overlay) * ratio);
        int b = (int) (Color.blue(base) * inv + Color.blue(overlay) * ratio);
        return Color.rgb(r, g, b);
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    public static void applyWindowChrome(Activity activity) {
        Window win = activity.getWindow();
        if (win == null) return;
        int bgColor = bg(activity);
        int navColor = navBg(activity);

        if (Build.VERSION.SDK_INT >= 30) {
            win.setDecorFitsSystemWindows(false);
            win.setStatusBarColor(Color.TRANSPARENT);
            win.setNavigationBarColor(Color.TRANSPARENT);
        } else {
            win.setStatusBarColor(bgColor);
            win.setNavigationBarColor(navColor);
        }

        View decor = win.getDecorView();
        decor.setBackgroundColor(bgColor);
        if (Build.VERSION.SDK_INT >= 26) {
            int flags = decor.getSystemUiVisibility();
            if (isLight(activity)) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (colorLuminance(navColor) > 0.55) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /**
     * Applies safe system-bar & display-cutout insets across all Android screens
     * (notches, punch-holes, gesture bars, 3-button nav, landscape, foldables, Android 8-16).
     */
    public static void applySafeInsets(View root, final View topView, final View bottomView, final View sideView) {
        if (Build.VERSION.SDK_INT < 30 || root == null) {
            return;
        }
        final int topBaseL = topView != null ? topView.getPaddingLeft() : 0;
        final int topBaseT = topView != null ? topView.getPaddingTop() : 0;
        final int topBaseR = topView != null ? topView.getPaddingRight() : 0;
        final int topBaseB = topView != null ? topView.getPaddingBottom() : 0;

        final int botBaseL = bottomView != null ? bottomView.getPaddingLeft() : 0;
        final int botBaseT = bottomView != null ? bottomView.getPaddingTop() : 0;
        final int botBaseR = bottomView != null ? bottomView.getPaddingRight() : 0;
        final int botBaseB = bottomView != null ? bottomView.getPaddingBottom() : 0;

        final int sideBaseL = sideView != null ? sideView.getPaddingLeft() : 0;
        final int sideBaseT = sideView != null ? sideView.getPaddingTop() : 0;
        final int sideBaseR = sideView != null ? sideView.getPaddingRight() : 0;
        final int sideBaseB = sideView != null ? sideView.getPaddingBottom() : 0;

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Boolean.TRUE.equals(v.getTag())) {
                if (topView != null) topView.setPadding(0, 0, 0, 0);
                if (sideView != null) sideView.setPadding(0, 0, 0, 0);
                if (bottomView != null) bottomView.setPadding(0, 0, 0, 0);
                return WindowInsets.CONSUMED;
            }
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            int botInset = Math.max(safe.bottom, ime.bottom);
            if (topView != null) {
                topView.setPadding(
                        topBaseL + safe.left,
                        topBaseT + safe.top,
                        topBaseR + safe.right,
                        topBaseB);
            }
            if (sideView != null) {
                int extraBottom = (bottomView == null) ? botInset : 0;
                sideView.setPadding(
                        sideBaseL + safe.left,
                        sideBaseT,
                        sideBaseR + safe.right,
                        sideBaseB + extraBottom);
            }
            if (bottomView != null) {
                bottomView.setPadding(
                        botBaseL + safe.left,
                        botBaseT,
                        botBaseR + safe.right,
                        botBaseB + botInset);
            }
            return WindowInsets.CONSUMED;
        });
        root.requestApplyInsets();
    }

    public static GradientDrawable rounded(int fillColor, int radiusDp, Context ctx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        return gd;
    }

    public static GradientDrawable outlined(int fillColor, int strokeColor, int strokeDp, int radiusDp, Context ctx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setStroke(dp(ctx, strokeDp), strokeColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        return gd;
    }

    public static GradientDrawable cardDrawable(Context ctx) {
        String style = Settings.cardStyle(ctx);
        int r = radius(ctx);
        if ("Garis".equals(style)) {
            return outlined(bg(ctx), border(ctx), 1, r, ctx);
        }
        if ("Tinted".equals(style)) {
            int tintedBg = blend(card(ctx), accent(ctx), isLight(ctx) ? 0.06f : 0.08f);
            int tintedBorder = withAlpha(accent(ctx), isLight(ctx) ? 55 : 65);
            return outlined(tintedBg, tintedBorder, 1, r, ctx);
        }
        if (isLight(ctx)) {
            return outlined(card(ctx), border(ctx), 1, r, ctx);
        }
        if ("AMOLED".equals(Settings.themeName(ctx)) && Settings.customCardHex(ctx).isEmpty()) {
            return outlined(card(ctx), border(ctx), 1, r, ctx);
        }
        return rounded(card(ctx), r, ctx);
    }

    public static Drawable ripple(Context ctx, Drawable content) {
        int rippleColor = withAlpha(isLight(ctx) ? Color.BLACK : Color.WHITE, isLight(ctx) ? 26 : 36);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, content);
    }

    public static Button button(Context ctx, String label, boolean primary) {
        Button btn = new Button(ctx);
        btn.setText(label);
        btn.setTextSize(sp(ctx, 13.0f));
        btn.setAllCaps(false);
        btn.setIncludeFontPadding(false);
        btn.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        btn.setTextColor(primary ? onAccent(ctx) : text(ctx));
        btn.setBackground(ripple(ctx, rounded(primary ? accent(ctx) : cardAlt(ctx), smallRadius(ctx), ctx)));
        btn.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setMinHeight(dp(ctx, 38));
        btn.setMinimumHeight(dp(ctx, 38));
        btn.setGravity(Gravity.CENTER);
        return btn;
    }

    public static LinearLayout iconButton(Context ctx, Icons.Kind icon, int sizeDp, int iconColor, int bgColor, int radiusDp) {
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER);
        box.setBackground(ripple(ctx, rounded(bgColor, radiusDp, ctx)));
        ImageView iv = Icons.view(ctx, icon, sizeDp, iconColor);
        box.addView(iv, new LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)));
        return box;
    }

    public static LinearLayout iconTextButton(Context ctx, Icons.Kind icon, String label, boolean primary) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        int fg = primary ? onAccent(ctx) : text(ctx);
        int bgC = primary ? accent(ctx) : cardAlt(ctx);
        row.setBackground(ripple(ctx, rounded(bgC, smallRadius(ctx), ctx)));
        row.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        row.setMinimumHeight(dp(ctx, 38));

        ImageView iv = Icons.view(ctx, icon, 16, fg);
        row.addView(iv, new LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16)));
        TextView tv = text(ctx, label, 12.5f, fg, primary);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setPadding(dp(ctx, 6), 0, 0, 0);
        row.addView(tv, wrapParams());
        return row;
    }

    public static int rawDp(Context ctx, int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics());
    }

    public static int dp(Context ctx, int value) {
        if (value == 0) return 0;
        float scaled = (Math.abs(value) <= 2) ? value : (value * Settings.uiScale(ctx));
        int px = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, scaled, ctx.getResources().getDisplayMetrics()));
        if (value > 0 && px < 1) return 1;
        if (value < 0 && px > -1) return -1;
        return px;
    }

    public static TextView text(Context ctx, String label, float baseSp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(sp(ctx, baseSp));
        tv.setTextColor(color);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }
}
