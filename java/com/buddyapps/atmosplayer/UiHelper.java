package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Dynamic theme colors, rounded drawables, and system-bar inset helpers.
 */
public class UiHelper {
    public static int BG_DARK = Color.parseColor("#0B0D14");
    public static int BG_CARD = Color.parseColor("#141926");
    public static int BG_MODAL = Color.parseColor("#141926");
    public static int BG_ELEVATED = Color.parseColor("#1D2436");
    public static int BG_NAV = Color.parseColor("#10141F");
    public static int ACCENT = Color.parseColor("#38BDF8");
    public static int ACCENT_DIM = Color.parseColor("#16324A");
    public static int PURPLE = Color.parseColor("#818CF8");
    public static int TEXT_PRIMARY = Color.parseColor("#F8FAFC");
    public static int TEXT_SECONDARY = Color.parseColor("#94A3B8");
    public static int BORDER_SUBTLE = Color.parseColor("#242D42");
    public static int GREEN = Color.parseColor("#34D399");
    public static int AMBER = Color.parseColor("#FBBF24");

    public static void applyTheme(Context ctx) {
        String t = new SettingsStore(ctx).getTheme();
        if (SettingsStore.THEME_GLASS.equals(t)) {
            BG_DARK = Color.parseColor("#000000");
            BG_CARD = Color.argb(28, 255, 255, 255);
            BG_MODAL = Color.argb(238, 10, 14, 24);
            BG_ELEVATED = Color.argb(46, 255, 255, 255);
            BG_NAV = Color.argb(215, 7, 10, 18);
            ACCENT = Color.parseColor("#38BDF8");
            ACCENT_DIM = Color.argb(60, 56, 189, 248);
            PURPLE = Color.parseColor("#C084FC");
            TEXT_PRIMARY = Color.parseColor("#FFFFFF");
            TEXT_SECONDARY = Color.parseColor("#CBD5E1");
            BORDER_SUBTLE = Color.argb(72, 255, 255, 255);
            return;
        }
        if (SettingsStore.THEME_AMOLED.equals(t)) {
            BG_DARK = Color.parseColor("#000000");
            BG_CARD = Color.parseColor("#0C0E14");
            BG_ELEVATED = Color.parseColor("#171A24");
            BG_NAV = Color.parseColor("#050608");
            ACCENT = Color.parseColor("#38BDF8");
            ACCENT_DIM = Color.parseColor("#12304A");
            PURPLE = Color.parseColor("#A78BFA");
            TEXT_PRIMARY = Color.parseColor("#FFFFFF");
            TEXT_SECONDARY = Color.parseColor("#94A3B8");
            BORDER_SUBTLE = Color.parseColor("#1E2433");
        } else if (SettingsStore.THEME_OCEAN.equals(t)) {
            BG_DARK = Color.parseColor("#06131E");
            BG_CARD = Color.parseColor("#0D2133");
            BG_ELEVATED = Color.parseColor("#143047");
            BG_NAV = Color.parseColor("#081927");
            ACCENT = Color.parseColor("#22D3EE");
            ACCENT_DIM = Color.parseColor("#0E3C4C");
            PURPLE = Color.parseColor("#60A5FA");
            TEXT_PRIMARY = Color.parseColor("#F0FDFA");
            TEXT_SECONDARY = Color.parseColor("#94B8C8");
            BORDER_SUBTLE = Color.parseColor("#1B3B54");
        } else if (SettingsStore.THEME_PURPLE.equals(t)) {
            BG_DARK = Color.parseColor("#0F0A1A");
            BG_CARD = Color.parseColor("#19122B");
            BG_ELEVATED = Color.parseColor("#251B3D");
            BG_NAV = Color.parseColor("#130D22");
            ACCENT = Color.parseColor("#C084FC");
            ACCENT_DIM = Color.parseColor("#331D54");
            PURPLE = Color.parseColor("#F472B6");
            TEXT_PRIMARY = Color.parseColor("#FAF5FF");
            TEXT_SECONDARY = Color.parseColor("#B5A7CC");
            BORDER_SUBTLE = Color.parseColor("#31244E");
        } else if (SettingsStore.THEME_CRIMSON.equals(t)) {
            BG_DARK = Color.parseColor("#12090C");
            BG_CARD = Color.parseColor("#1E1015");
            BG_ELEVATED = Color.parseColor("#2C1820");
            BG_NAV = Color.parseColor("#160B0E");
            ACCENT = Color.parseColor("#FB7185");
            ACCENT_DIM = Color.parseColor("#4C1524");
            PURPLE = Color.parseColor("#F43F5E");
            TEXT_PRIMARY = Color.parseColor("#FFF1F2");
            TEXT_SECONDARY = Color.parseColor("#C99CA4");
            BORDER_SUBTLE = Color.parseColor("#3E1D27");
        } else if (SettingsStore.THEME_EMERALD.equals(t)) {
            BG_DARK = Color.parseColor("#07130E");
            BG_CARD = Color.parseColor("#0E2219");
            BG_ELEVATED = Color.parseColor("#153226");
            BG_NAV = Color.parseColor("#091811");
            ACCENT = Color.parseColor("#34D399");
            ACCENT_DIM = Color.parseColor("#0E402E");
            PURPLE = Color.parseColor("#2DD4BF");
            TEXT_PRIMARY = Color.parseColor("#ECFDF5");
            TEXT_SECONDARY = Color.parseColor("#93BFA9");
            BORDER_SUBTLE = Color.parseColor("#1B4332");
        } else if (SettingsStore.THEME_AMBER.equals(t)) {
            BG_DARK = Color.parseColor("#140F08");
            BG_CARD = Color.parseColor("#21180E");
            BG_ELEVATED = Color.parseColor("#2F2316");
            BG_NAV = Color.parseColor("#19120A");
            ACCENT = Color.parseColor("#FBBF24");
            ACCENT_DIM = Color.parseColor("#47300A");
            PURPLE = Color.parseColor("#FB923C");
            TEXT_PRIMARY = Color.parseColor("#FFFBEB");
            TEXT_SECONDARY = Color.parseColor("#CBB894");
            BORDER_SUBTLE = Color.parseColor("#44321D");
        } else if (SettingsStore.THEME_CYBER.equals(t)) {
            BG_DARK = Color.parseColor("#090814");
            BG_CARD = Color.parseColor("#131126");
            BG_ELEVATED = Color.parseColor("#1D1A38");
            BG_NAV = Color.parseColor("#0D0B1C");
            ACCENT = Color.parseColor("#00F5D4");
            ACCENT_DIM = Color.parseColor("#0A3F42");
            PURPLE = Color.parseColor("#FF4ECD");
            TEXT_PRIMARY = Color.parseColor("#F5F7FF");
            TEXT_SECONDARY = Color.parseColor("#A5A4D4");
            BORDER_SUBTLE = Color.parseColor("#2E2859");
        } else if (SettingsStore.THEME_COBALT.equals(t)) {
            BG_DARK = Color.parseColor("#060D1F");
            BG_CARD = Color.parseColor("#0D1836");
            BG_ELEVATED = Color.parseColor("#15244E");
            BG_NAV = Color.parseColor("#081026");
            ACCENT = Color.parseColor("#60A5FA");
            ACCENT_DIM = Color.parseColor("#163264");
            PURPLE = Color.parseColor("#38BDF8");
            TEXT_PRIMARY = Color.parseColor("#EFF6FF");
            TEXT_SECONDARY = Color.parseColor("#93AED6");
            BORDER_SUBTLE = Color.parseColor("#213569");
        } else if (SettingsStore.THEME_ROSEGOLD.equals(t)) {
            BG_DARK = Color.parseColor("#161013");
            BG_CARD = Color.parseColor("#23191E");
            BG_ELEVATED = Color.parseColor("#31232A");
            BG_NAV = Color.parseColor("#1A1317");
            ACCENT = Color.parseColor("#F9A8D4");
            ACCENT_DIM = Color.parseColor("#4A2237");
            PURPLE = Color.parseColor("#FDBA74");
            TEXT_PRIMARY = Color.parseColor("#FDF2F8");
            TEXT_SECONDARY = Color.parseColor("#C7A8B7");
            BORDER_SUBTLE = Color.parseColor("#422D38");
        } else if (SettingsStore.THEME_LIGHT.equals(t)) {
            BG_DARK = Color.parseColor("#F3F6FA");
            BG_CARD = Color.parseColor("#FFFFFF");
            BG_ELEVATED = Color.parseColor("#E8EEF6");
            BG_NAV = Color.parseColor("#FFFFFF");
            ACCENT = Color.parseColor("#0284C7");
            ACCENT_DIM = Color.parseColor("#E0F2FE");
            PURPLE = Color.parseColor("#6366F1");
            TEXT_PRIMARY = Color.parseColor("#0F172A");
            TEXT_SECONDARY = Color.parseColor("#475569");
            BORDER_SUBTLE = Color.parseColor("#CBD5E1");
        } else if (SettingsStore.THEME_LAVENDER.equals(t)) {
            BG_DARK = Color.parseColor("#F5F3FF");
            BG_CARD = Color.parseColor("#FFFFFF");
            BG_ELEVATED = Color.parseColor("#EDE9FE");
            BG_NAV = Color.parseColor("#FAF8FF");
            ACCENT = Color.parseColor("#7C3AED");
            ACCENT_DIM = Color.parseColor("#DDD6FE");
            PURPLE = Color.parseColor("#EC4899");
            TEXT_PRIMARY = Color.parseColor("#1E1B4B");
            TEXT_SECONDARY = Color.parseColor("#5B5482");
            BORDER_SUBTLE = Color.parseColor("#C4B5FD");
        } else { // Midnight Dark
            BG_DARK = Color.parseColor("#0B0D14");
            BG_CARD = Color.parseColor("#141926");
            BG_ELEVATED = Color.parseColor("#1D2436");
            BG_NAV = Color.parseColor("#10141F");
            ACCENT = Color.parseColor("#38BDF8");
            ACCENT_DIM = Color.parseColor("#16324A");
            PURPLE = Color.parseColor("#818CF8");
            TEXT_PRIMARY = Color.parseColor("#F8FAFC");
            TEXT_SECONDARY = Color.parseColor("#94A3B8");
            BORDER_SUBTLE = Color.parseColor("#242D42");
        }
        BG_MODAL = BG_CARD;
    }

    public static boolean isGlassTheme(Context ctx) {
        return SettingsStore.THEME_GLASS.equals(new SettingsStore(ctx).getTheme());
    }

    public static void applyRootBackdrop(View root, Context ctx) {
        if (root == null) return;
        if (isGlassTheme(ctx)) {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{
                            Color.parseColor("#0A1326"),
                            Color.parseColor("#000000"),
                            Color.parseColor("#090614")
                    });
            root.setBackground(bg);
        } else {
            root.setBackgroundColor(BG_DARK);
        }
    }

    public static boolean isLightTheme(Context ctx) {
        String t = new SettingsStore(ctx).getTheme();
        return SettingsStore.THEME_LIGHT.equals(t) || SettingsStore.THEME_LAVENDER.equals(t);
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable roundRect(int fillColor, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable roundRectPx(Context ctx, int fillColor, int radiusDp) {
        return roundRect(fillColor, dp(ctx, radiusDp));
    }

    public static GradientDrawable borderedRectPx(Context ctx, int fillColor, int strokeColor, int strokeDp, int radiusDp) {
        GradientDrawable d;
        if (fillColor == BG_CARD && isGlassTheme(ctx)) {
            d = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(42, 255, 255, 255), Color.argb(16, 255, 255, 255)});
        } else {
            d = new GradientDrawable();
            d.setColor(fillColor);
        }
        d.setStroke(dp(ctx, strokeDp), strokeColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    public static TextView makePill(Context ctx, String text, boolean active) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setGravity(Gravity.CENTER);
        int ph = dp(ctx, 11);
        int pv = dp(ctx, 6);
        tv.setPadding(ph, pv, ph, pv);
        if (active) {
            tv.setTextColor(isLightTheme(ctx) ? Color.WHITE : BG_DARK);
            tv.setBackground(roundRectPx(ctx, ACCENT, 18));
        } else {
            tv.setTextColor(TEXT_SECONDARY);
            tv.setBackground(borderedRectPx(ctx, BG_ELEVATED, BORDER_SUBTLE, 1, 18));
        }
        return tv;
    }

    public static TextView makeBadge(Context ctx, String text, int bgColor, int textColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(10);
        tv.setTextColor(textColor);
        tv.setBackground(roundRectPx(ctx, bgColor, 6));
        tv.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2));
        return tv;
    }

    public static View makeDivider(Context ctx) {
        View v = new View(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        v.setLayoutParams(lp);
        v.setBackgroundColor(BORDER_SUBTLE);
        return v;
    }

    public static void enableFullDisplayWindow(final Activity activity) {
        if (activity == null) return;
        try {
            final Window w = activity.getWindow();
            if (w == null) return;
            if (Build.VERSION.SDK_INT >= 28) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(lp);
            }
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                final View decor = w.getDecorView();
                if (decor != null) {
                    decor.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                WindowInsetsController ctrl = decor.getWindowInsetsController();
                                if (ctrl != null) {
                                    int flag = isLightTheme(activity)
                                            ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                                            : 0;
                                    ctrl.setSystemBarsAppearance(flag,
                                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                                }
                            } catch (Throwable ignored) {}
                        }
                    });
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void applySystemBarInsets(final View rootView, final View topView, final View bottomView) {
        rootView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0;
                int bottom = 0;
                int left = 0;
                int right = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets sys = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = sys.top;
                    bottom = sys.bottom;
                    left = sys.left;
                    right = sys.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (topView != null) {
                    topView.setPadding(
                            left + dp(rootView.getContext(), 12),
                            top + dp(rootView.getContext(), 10),
                            right + dp(rootView.getContext(), 10),
                            dp(rootView.getContext(), 10));
                }
                if (bottomView != null) {
                    bottomView.setPadding(
                            left + dp(rootView.getContext(), 6),
                            dp(rootView.getContext(), 6),
                            right + dp(rootView.getContext(), 6),
                            bottom + dp(rootView.getContext(), 8));
                }
                return insets;
            }
        });
        rootView.requestApplyInsets();
    }

    /** Creates a rounded iPlay logo ImageView for headers, dialogs, and about footers. */
    public static ImageView makeAppLogoView(Context ctx, int sizeDp) {
        final int px = dp(ctx, sizeDp);
        final int radiusDp = Math.max(4, Math.round(sizeDp * 0.22f));
        final float radius = dp(ctx, radiusDp);
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(R.drawable.ic_launcher);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (isLightTheme(ctx)) {
            int pad = dp(ctx, Math.max(2, sizeDp / 10));
            iv.setPadding(pad, pad, pad, pad);
            iv.setBackground(roundRectPx(ctx, Color.parseColor("#0D0820"), radiusDp));
        }
        iv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }
}
