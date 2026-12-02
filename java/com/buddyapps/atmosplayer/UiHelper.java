package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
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
            BG_DARK = Color.parseColor("#02040A");
            BG_CARD = Color.argb(42, 255, 255, 255);
            BG_MODAL = Color.argb(232, 10, 16, 30);
            BG_ELEVATED = Color.argb(66, 255, 255, 255);
            BG_NAV = Color.argb(196, 10, 15, 28);
            ACCENT = Color.parseColor("#38BDF8");
            ACCENT_DIM = Color.argb(82, 56, 189, 248);
            PURPLE = Color.parseColor("#C084FC");
            TEXT_PRIMARY = Color.parseColor("#FFFFFF");
            TEXT_SECONDARY = Color.parseColor("#E2E8F0");
            BORDER_SUBTLE = Color.argb(138, 255, 255, 255);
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
            root.setBackground(new GlassBackdropDrawable());
        } else {
            root.setBackgroundColor(BG_DARK);
        }
    }

    public static void applyGlassDock(View dock, Context ctx, boolean topRounded) {
        if (dock == null) return;
        if (!isGlassTheme(ctx)) {
            dock.setBackgroundColor(BG_NAV);
            return;
        }
        float r = dp(ctx, 20);
        float[] radii = topRounded
                ? new float[]{r, r, r, r, 0, 0, 0, 0}
                : new float[]{0, 0, 0, 0, r, r, r, r};

        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(86, 255, 255, 255), Color.argb(34, 56, 189, 248), Color.argb(46, 15, 23, 42)});
        base.setCornerRadii(radii);
        base.setStroke(dp(ctx, 1), Color.argb(148, 255, 255, 255));

        GradientDrawable specular = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(76, 255, 255, 255), Color.argb(10, 255, 255, 255), Color.TRANSPARENT});
        specular.setCornerRadii(radii);
        specular.setStroke(dp(ctx, 1), Color.argb(52, 186, 230, 253));

        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, specular});
        int inset = dp(ctx, 1);
        ld.setLayerInset(1, inset, inset, inset, inset);
        dock.setBackground(ld);
    }

    /** Deep dark-rainbow gradient applied cleanly onto the developer's name. */
    public static void applyDarkRainbowDevText(final TextView tv, String fullText, final String devName) {
        if (tv == null || fullText == null) return;
        final int[] darkRainbow = new int[]{
                Color.parseColor("#DC2626"),
                Color.parseColor("#D97706"),
                Color.parseColor("#65A30D"),
                Color.parseColor("#0284C7"),
                Color.parseColor("#4338CA"),
                Color.parseColor("#7E22CE")
        };
        int start = fullText.indexOf(devName);
        if (start < 0) {
            tv.setText(fullText);
            return;
        }
        SpannableString ss = new SpannableString(fullText);
        ss.setSpan(new CharacterStyle() {
            @Override
            public void updateDrawState(TextPaint tp) {
                tp.setFakeBoldText(true);
                float w = Math.max(120f, tp.measureText(devName));
                tp.setShader(new LinearGradient(
                        0f, 0f, w, 0f, darkRainbow, null, Shader.TileMode.MIRROR));
            }
        }, start, start + devName.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
    }

    private static final class GlassBackdropDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas canvas) {
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;

            paint.setShader(null);
            paint.setColor(Color.parseColor("#02040A"));
            canvas.drawRect(0, 0, w, h, paint);

            float maxDim = Math.max(w, h);
            // Top-left cyan crystal orb
            paint.setShader(new RadialGradient(
                    w * 0.12f, h * 0.12f, maxDim * 0.50f,
                    new int[]{Color.argb(118, 56, 189, 248), Color.argb(38, 14, 116, 144), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Top-right aurora emerald accent
            paint.setShader(new RadialGradient(
                    w * 0.88f, h * 0.16f, maxDim * 0.36f,
                    new int[]{Color.argb(58, 52, 211, 153), Color.argb(16, 6, 95, 70), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Center-right royal violet liquid orb
            paint.setShader(new RadialGradient(
                    w * 0.86f, h * 0.46f, maxDim * 0.52f,
                    new int[]{Color.argb(110, 168, 85, 247), Color.argb(34, 91, 33, 182), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Bottom-left neon magenta orb
            paint.setShader(new RadialGradient(
                    w * 0.22f, h * 0.84f, maxDim * 0.48f,
                    new int[]{Color.argb(88, 236, 72, 153), Color.argb(24, 131, 24, 67), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Soft diagonal Pro-Glass specular light sweep
            paint.setShader(new LinearGradient(
                    0f, 0f, w, h * 0.85f,
                    new int[]{
                            Color.argb(26, 255, 255, 255),
                            Color.argb(4, 255, 255, 255),
                            Color.argb(20, 186, 230, 253),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.35f, 0.62f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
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

    public static Drawable borderedRectPx(Context ctx, int fillColor, int strokeColor, int strokeDp, int radiusDp) {
        if (isGlassTheme(ctx) && (fillColor == BG_CARD || fillColor == BG_ELEVATED || fillColor == BG_MODAL)) {
            int rad = dp(ctx, radiusDp);
            int[] bodyColors;
            if (fillColor == BG_MODAL) {
                bodyColors = new int[]{Color.argb(236, 22, 34, 60), Color.argb(226, 8, 13, 25), Color.argb(232, 14, 22, 42)};
            } else if (fillColor == BG_ELEVATED) {
                bodyColors = new int[]{Color.argb(92, 255, 255, 255), Color.argb(38, 186, 230, 253), Color.argb(46, 255, 255, 255)};
            } else {
                bodyColors = new int[]{Color.argb(76, 255, 255, 255), Color.argb(22, 255, 255, 255), Color.argb(40, 186, 230, 253)};
            }
            GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, bodyColors);
            body.setCornerRadius(rad);
            body.setStroke(dp(ctx, strokeDp), strokeColor);

            // Specular crystal inner rim + top gloss highlight
            GradientDrawable innerRim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(42, 255, 255, 255), Color.TRANSPARENT, Color.argb(14, 56, 189, 248)});
            innerRim.setCornerRadius(Math.max(1, rad - dp(ctx, 1)));
            innerRim.setStroke(dp(ctx, 1), Color.argb(72, 255, 255, 255));

            LayerDrawable ld = new LayerDrawable(new Drawable[]{body, innerRim});
            int inset = dp(ctx, 1);
            ld.setLayerInset(1, inset, inset, inset, inset);
            return ld;
        }
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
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
