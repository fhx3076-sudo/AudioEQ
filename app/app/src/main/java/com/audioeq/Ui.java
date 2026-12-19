package com.audioeq;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewPropertyAnimator;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.InputStream;
import java.util.HashMap;

/**
 * Material You（Material 3）视觉层。
 *
 * 三条主线：
 *   1. 动态取色：Android 12+ 直接读系统的 Monet 色板（system_accent1/2/3、neutral1/2、error），
 *      和桌面、设置、通知栏是同一套颜色；旧系统则从 assets/bg.jpg 里取种子色自算色板。
 *   2. 表面不再叠壁纸：改为 M3 的 tonal surface（surface / surfaceContainer 各级），
 *      用「色调层级」而不是投影表达层次。
 *   3. 组件按 M3 规格画：52×32 开关、16dp 轨道 + 4×32dp 滑块的 Slider、8dp 圆角 Chip、
 *      24dp 全圆角按钮、28dp 圆角对话框、M3 字阶与字距。
 */
public final class Ui {

    private Ui() {}

    // ================================================================ 单位

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    public static int sp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                c.getResources().getDisplayMetrics());
    }

    // ================================================================ 色板（tonal palette）

    /** M3 色板的 13 个标准色调 */
    static final int[] TONES = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};

    /** 一条色调色板，at(tone) 取指定色调的颜色 */
    public abstract static class Ramp {
        public abstract int at(int tone);
    }

    /** 系统色板：只有 13 档，取最近档 */
    static final class TableRamp extends Ramp {
        final int[] c;

        TableRamp(int[] c) { this.c = c; }

        @Override public int at(int tone) {
            int best = 0, bd = Integer.MAX_VALUE;
            for (int i = 0; i < TONES.length; i++) {
                int d = Math.abs(TONES[i] - tone);
                if (d < bd) { bd = d; best = i; }
            }
            return c[best];
        }
    }

    /** 自算色板：固定色相与彩度，色调按 L* 映射，任意 tone 都能取 */
    static final class SynthRamp extends Ramp {
        final double hue, chroma;
        private final HashMap<Integer, Integer> memo = new HashMap<>();

        SynthRamp(double hue, double chroma) {
            this.hue = hue;
            this.chroma = chroma;
        }

        @Override public int at(int tone) {
            Integer v = memo.get(tone);
            if (v != null) return v;
            int col = oklch(toneL(tone), chroma, hue);
            memo.put(tone, col);
            return col;
        }
    }

    /** 一次算好、全局复用的主题色 */
    public static final class Theme {
        public boolean dark;
        public int seed;

        public int primary, onPrimary, primaryContainer, onPrimaryContainer;
        public int secondary, onSecondary, secondaryContainer, onSecondaryContainer;
        public int tertiary, onTertiary, tertiaryContainer, onTertiaryContainer;

        public int surface, surfaceDim, surfaceBright;
        public int surfaceContainerLowest, surfaceContainerLow, surfaceContainer;
        public int surfaceContainerHigh, surfaceContainerHighest;

        public int onSurface, onSurfaceVariant, outline, outlineVariant;
        public int error, onError, errorContainer, onErrorContainer;
        public int inverseSurface, inverseOnSurface, inversePrimary;

        /** 卡片圆角（M3 filled card） */
        public float cardRadius = 20f;

        /** 分组小标题颜色（M3 用 onSurfaceVariant，MIUIX 用 onBackgroundVariant） */
        public int sectionText;

        /** 视觉风格：STYLE_M3（Material You）/ STYLE_MIUIX（HyperOS） */
        public int style = STYLE_M3;

        public boolean miuix() {
            return style == STYLE_MIUIX;
        }
    }

    private static Theme sTheme;
    private static int sThemeKey = -1;
    private static int sSeed;

    /** 外观模式：跟随系统 / 强制浅色 / 强制深色 */
    public static final int MODE_SYSTEM = 0, MODE_LIGHT = 1, MODE_DARK = 2;

    /** 视觉风格：Material You 动态取色 / MIUIX（HyperOS 风） */
    public static final int STYLE_M3 = 0, STYLE_MIUIX = 1;

    private static final String PREF = "audioeq_cfg";

    public static int themeMode(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("themeMode", MODE_SYSTEM);
    }

    public static void setThemeMode(Context c, int mode) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt("themeMode", mode).apply();
        sTheme = null;
        sThemeKey = -1;
    }

    public static String themeModeName(Context c) {
        switch (themeMode(c)) {
            case MODE_LIGHT: return "浅色";
            case MODE_DARK: return "深色";
            default: return "跟随系统";
        }
    }

    public static int style(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt("uiStyle", STYLE_M3) == STYLE_MIUIX ? STYLE_MIUIX : STYLE_M3;
    }

    public static void setStyle(Context c, int style) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt("uiStyle", style).apply();
        sTheme = null;
        sThemeKey = -1;
    }

    public static String styleName(Context c) {
        return style(c) == STYLE_MIUIX ? "MIUIX" : "Material You";
    }

    private static boolean isDark(Context c) {
        int mode = themeMode(c);
        if (mode == MODE_LIGHT) return false;
        if (mode == MODE_DARK) return true;
        return (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static Theme theme(Context c) {
        int key = (isDark(c) ? 2 : 0) | (style(c) == STYLE_MIUIX ? 1 : 0);
        if (sTheme != null && sThemeKey == key) return sTheme;
        sTheme = build(c, (key & 2) != 0);
        sThemeKey = key;
        return sTheme;
    }

    /** 按 M3 的 token 关系组装主题 */
    private static Theme build(Context c, boolean dark) {
        if (style(c) == STYLE_MIUIX) return miuixPalette(dark);

        int seed = seedColor(c);
        Ramp a1, a2, a3, n1, n2, err;
        Ramp[] sys = Build.VERSION.SDK_INT >= 31 ? systemRamps(c) : null;
        if (sys != null) {
            a1 = sys[0]; a2 = sys[1]; a3 = sys[2]; n1 = sys[3]; n2 = sys[4]; err = sys[5];
        } else {
            // 种子色先在 OKLCH 里取色相和彩度 —— HSV 的色相角和 OKLCH 的不是一回事，
            // 直接拿 HSV 色相去算会让蓝偏成青、红偏成橙。
            double sr = srgbToLinear(((seed >> 16) & 0xFF) / 255.0);
            double sg = srgbToLinear(((seed >> 8) & 0xFF) / 255.0);
            double sb = srgbToLinear((seed & 0xFF) / 255.0);
            double[] lab = oklab(sr, sg, sb);
            double h = Math.toDegrees(Math.atan2(lab[2], lab[1]));
            if (h < 0) h += 360;

            a1 = new SynthRamp(h, 0.100);
            a2 = new SynthRamp(h, 0.040);
            a3 = new SynthRamp((h + 60) % 360, 0.060);
            n1 = new SynthRamp(h, 0.006);
            n2 = new SynthRamp(h, 0.014);
            err = new SynthRamp(29.5, 0.145);
        }

        Theme t = new Theme();
        t.dark = dark;
        t.seed = seed;
        android.util.Log.i("AudioEQ", "palette src=" + (sys != null ? "system" : "derived")
                + " dark=" + dark + " seed=#" + Integer.toHexString(seed));
        if (dark) {
            t.primary = a1.at(80);            t.onPrimary = a1.at(20);
            t.primaryContainer = a1.at(30);   t.onPrimaryContainer = a1.at(90);
            t.secondary = a2.at(80);          t.onSecondary = a2.at(20);
            t.secondaryContainer = a2.at(30); t.onSecondaryContainer = a2.at(90);
            t.tertiary = a3.at(80);           t.onTertiary = a3.at(20);
            t.tertiaryContainer = a3.at(30);  t.onTertiaryContainer = a3.at(90);

            t.surface = n1.at(6);
            t.surfaceDim = n1.at(6);
            t.surfaceBright = n1.at(24);
            t.surfaceContainerLowest = n1.at(4);
            t.surfaceContainerLow = n1.at(10);
            t.surfaceContainer = n1.at(12);
            t.surfaceContainerHigh = n1.at(17);
            t.surfaceContainerHighest = n1.at(22);

            t.onSurface = n1.at(90);
            t.onSurfaceVariant = n2.at(80);
            t.outline = n2.at(60);
            t.outlineVariant = n2.at(30);

            t.error = err.at(80);             t.onError = err.at(20);
            t.errorContainer = err.at(30);    t.onErrorContainer = err.at(90);

            t.inverseSurface = n1.at(90);
            t.inverseOnSurface = n1.at(20);
            t.inversePrimary = a1.at(40);
        } else {
            t.primary = a1.at(40);            t.onPrimary = a1.at(100);
            t.primaryContainer = a1.at(90);   t.onPrimaryContainer = a1.at(10);
            t.secondary = a2.at(40);          t.onSecondary = a2.at(100);
            t.secondaryContainer = a2.at(90); t.onSecondaryContainer = a2.at(10);
            t.tertiary = a3.at(40);           t.onTertiary = a3.at(100);
            t.tertiaryContainer = a3.at(90);  t.onTertiaryContainer = a3.at(10);

            t.surface = n1.at(98);
            t.surfaceDim = n1.at(87);
            t.surfaceBright = n1.at(98);
            t.surfaceContainerLowest = n1.at(100);
            t.surfaceContainerLow = n1.at(96);
            t.surfaceContainer = n1.at(94);
            t.surfaceContainerHigh = n1.at(92);
            t.surfaceContainerHighest = n1.at(90);

            t.onSurface = n1.at(10);
            t.onSurfaceVariant = n2.at(30);
            t.outline = n2.at(50);
            t.outlineVariant = n2.at(80);

            t.error = err.at(40);             t.onError = err.at(100);
            t.errorContainer = err.at(90);    t.onErrorContainer = err.at(10);

            t.inverseSurface = n1.at(20);
            t.inverseOnSurface = n1.at(95);
            t.inversePrimary = a1.at(80);
        }
        t.sectionText = t.onSurfaceVariant;
        android.util.Log.i("AudioEQ", "surface=#" + Integer.toHexString(t.surface)
                + " onSurface=#" + Integer.toHexString(t.onSurface)
                + " container=#" + Integer.toHexString(t.surfaceContainer)
                + " primary=#" + Integer.toHexString(t.primary)
                + " onSurfaceVariant=#" + Integer.toHexString(t.onSurfaceVariant));
        return t;
    }

    /**
     * MIUIX / HyperOS 风色板：不跟壁纸取色，固定 MIUI 蓝 + 中性灰。
     * 亮色是「浅灰底 + 纯白卡片」，暗色是「纯黑底 + 近黑卡片」，靠底色差分层而不是投影。
     */
    private static Theme miuixPalette(boolean dark) {
        Theme t = new Theme();
        t.dark = dark;
        t.style = STYLE_MIUIX;
        t.seed = 0xFF3482FF;
        t.cardRadius = 16f;

        if (dark) {
            // 暗色：纯黑页面 + #242424 卡片（Miuix 的 surface / surfaceContainer）
            t.primary = 0xFF277AF7;           t.onPrimary = 0xFFFFFFFF;
            t.primaryContainer = 0xFF338FE4;   t.onPrimaryContainer = 0xFFFFFFFF;
            t.secondary = 0xFF505050;          t.onSecondary = 0xFFFFFFFF;
            t.secondaryContainer = 0xFF2B3B54; t.onSecondaryContainer = 0xFF4788FF;
            t.tertiary = 0xFF4788FF;           t.onTertiary = 0xFFFFFFFF;
            t.tertiaryContainer = 0xFF2B3B54;  t.onTertiaryContainer = 0xFF4788FF;

            t.surface = 0xFF000000;
            t.surfaceDim = 0xFF000000;
            t.surfaceBright = 0xFF2D2D2D;
            t.surfaceContainerLowest = 0xFF000000;
            t.surfaceContainerLow = 0xFF1E1E1E;
            t.surfaceContainer = 0xFF242424;
            t.surfaceContainerHigh = 0xFF292929;
            t.surfaceContainerHighest = 0xFF2D2D2D;

            t.onSurface = 0xFFF2F2F2;
            t.onSurfaceVariant = 0xFF737373;
            t.outline = 0xFF404040;
            t.outlineVariant = 0xFF393939;
            t.sectionText = 0xFF787E96;

            t.error = 0xFFF12522;             t.onError = 0xFFFFFFFF;
            t.errorContainer = 0xFF2E0603;    t.onErrorContainer = 0xFFFFDAD6;

            t.inverseSurface = 0xFFF2F2F2;
            t.inverseOnSurface = 0xFF242424;
            t.inversePrimary = 0xFF3482FF;
        } else {
            // 亮色：#F7F7F7 页面 + 纯白卡片
            t.primary = 0xFF3482FF;           t.onPrimary = 0xFFFFFFFF;
            t.primaryContainer = 0xFF5D9BFF;   t.onPrimaryContainer = 0xFFFFFFFF;
            t.secondary = 0xFFE6E6E6;         t.onSecondary = 0xFFFFFFFF;
            t.secondaryContainer = 0xFFEAF2FF; t.onSecondaryContainer = 0xFF3482FF;
            t.tertiary = 0xFF3482FF;          t.onTertiary = 0xFFFFFFFF;
            t.tertiaryContainer = 0xFFEAF2FF; t.onTertiaryContainer = 0xFF3482FF;

            t.surface = 0xFFF7F7F7;
            t.surfaceDim = 0xFFEFEFEF;
            t.surfaceBright = 0xFFFFFFFF;
            t.surfaceContainerLowest = 0xFFFFFFFF;
            t.surfaceContainerLow = 0xFFFFFFFF;
            t.surfaceContainer = 0xFFFFFFFF;
            t.surfaceContainerHigh = 0xFFFFFFFF;
            t.surfaceContainerHighest = 0xFFE8E8E8;

            t.onSurface = 0xFF000000;
            t.onSurfaceVariant = 0xFF959595;
            t.outline = 0xFFD9D9D9;
            t.outlineVariant = 0xFFE0E0E0;
            t.sectionText = 0xFF8C93B0;

            t.error = 0xFFE94634;             t.onError = 0xFFFFFFFF;
            t.errorContainer = 0xFFFDF6F4;    t.onErrorContainer = 0xFF410002;

            t.inverseSurface = 0xFF242424;
            t.inverseOnSurface = 0xFFF7F7F7;
            t.inversePrimary = 0xFF3482FF;
        }
        return t;
    }

    /**
     * 读系统 Monet 色板。Android 12 起 framework 里有 system_accent1_0..1000 等资源，
     * 主题色跟着壁纸走，和系统 UI 完全一致。
     * 有些 ROM 没真正接入（色板全是灰），这时返回 null 走自算。
     */
    private static Ramp[] systemRamps(Context c) {
        String[] names = {"accent1", "accent2", "accent3", "neutral1", "neutral2", "error"};
        Resources r = c.getResources();
        Ramp[] out = new Ramp[names.length];
        for (int i = 0; i < names.length; i++) {
            int[] vals = new int[TONES.length];
            for (int j = 0; j < TONES.length; j++) {
                int id = r.getIdentifier("system_" + names[i] + "_" + TONES[j], "color", "android");
                if (id == 0) return null;
                try {
                    vals[j] = r.getColor(id);
                } catch (Throwable t) {
                    return null;
                }
            }
            out[i] = new TableRamp(vals);
        }
        // accent1 与 neutral1 同档同色 → 系统没接 Monet
        if (out[0].at(500) == out[3].at(500)) return null;
        // 有些 ROM 只保留了一套固定浅色值（不管要哪个色调都给浅色），
        // 用它拼深色主题会整屏发白，这里校验色板明暗是否随色调单调变化。
        if (luma(out[3].at(10)) > 0.35 || luma(out[3].at(90)) < 0.55) return null;
        if (luma(out[0].at(10)) > 0.35 || luma(out[0].at(90)) < 0.55) return null;
        return out;
    }

    /** 相对亮度，用来判断色板明暗顺序是否正确 */
    private static double luma(int color) {
        double r = srgbToLinear(((color >> 16) & 0xFF) / 255.0);
        double g = srgbToLinear(((color >> 8) & 0xFF) / 255.0);
        double b = srgbToLinear((color & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /**
     * 种子色：优先跟随系统壁纸。
     * 用 WallpaperManager.getWallpaperColors() 拿系统已经算好的壁纸主色 ——
     * 这个接口不需要存储权限，正好就是 Material You 取色的来源。
     * 拿不到时退回应用内置的 bg.jpg。
     */
    private static int seedColor(Context c) {
        if (sSeed != 0) return sSeed;
        int seed = wallpaperSeed(c);
        if (seed == 0) {
            InputStream is = null;
            try {
                is = c.getAssets().open("bg.jpg");
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 8;
                Bitmap bm = BitmapFactory.decodeStream(is, null, o);
                if (bm != null) {
                    seed = voteSeed(bm);
                    bm.recycle();
                }
            } catch (Throwable ignored) {
                // 读不到就用下面的默认色
            } finally {
                try { if (is != null) is.close(); } catch (Throwable ignored) { }
            }
        }
        if (seed == 0) seed = 0xFF3F6BD8;
        sSeed = seed;
        return seed;
    }

    /** 系统预算好的壁纸主色（无权限要求） */
    private static int wallpaperSeed(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 27) return 0;
            android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(c);
            android.app.WallpaperColors wc =
                    wm.getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM);
            if (wc == null) return 0;
            float[] hsv = new float[3];
            android.graphics.Color pc = wc.getPrimaryColor();
            if (pc == null) return 0;
            int col = pc.toArgb();
            Color.colorToHSV(col, hsv);
            // 主色太灰（黑白壁纸）时换成第二主色，再不行就交给内置图
            if (hsv[1] < 0.12f && Build.VERSION.SDK_INT >= 31) {
                android.graphics.Color sec = wc.getSecondaryColor();
                if (sec != null) {
                    int s2 = sec.toArgb();
                    Color.colorToHSV(s2, hsv);
                    if (hsv[1] >= 0.12f) col = s2;
                }
            }
            Color.colorToHSV(col, hsv);
            return hsv[1] < 0.08f ? 0 : col;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 按饱和度立方加权投票色相，得到最能代表画面的颜色 */
    private static int voteSeed(Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight();
        if (w <= 0 || h <= 0) return 0;
        int bins = 72;
        double[] weight = new double[bins];
        double[] sSin = new double[bins], sCos = new double[bins];
        double satSum = 0, valSum = 0, tot = 0;
        float[] hsv = new float[3];
        int stepX = Math.max(1, w / 48), stepY = Math.max(1, h / 48);
        for (int y = 0; y < h; y += stepY) {
            for (int x = 0; x < w; x += stepX) {
                Color.colorToHSV(bm.getPixel(x, y), hsv);
                if (hsv[1] < 0.16f || hsv[2] < 0.10f) continue;
                int b = (int) (hsv[0] / (360f / bins)) % bins;
                double wgt = hsv[1] * hsv[1] * hsv[2];
                double rad = Math.toRadians(hsv[0]);
                weight[b] += wgt;
                sSin[b] += Math.sin(rad) * wgt;
                sCos[b] += Math.cos(rad) * wgt;
                satSum += hsv[1] * wgt;
                valSum += hsv[2] * wgt;
                tot += wgt;
            }
        }
        if (tot < 0.001) return 0;
        int best = 0;
        for (int i = 1; i < bins; i++) if (weight[i] > weight[best]) best = i;
        double hue = Math.toDegrees(Math.atan2(sSin[best], sCos[best]));
        if (hue < 0) hue += 360;
        float sat = (float) clamp(satSum / tot * 1.25, 0.28, 0.72);
        float val = (float) clamp(valSum / tot * 1.15, 0.60, 0.95);
        return Color.HSVToColor(new float[]{(float) hue, sat, val});
    }

    // ---------------- OKLab / OKLCH 色彩换算（用于自算色板） ----------------

    private static double srgbToLinear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double linearToSrgb(double v) {
        return v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
    }

    private static double[] oklab(double r, double g, double b) {
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[]{
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    private static double[] oklabToLinear(double L, double a, double bb) {
        double l = L + 0.3963377774 * a + 0.2158037573 * bb;
        double m = L - 0.1055613458 * a - 0.0638541728 * bb;
        double s = L - 0.0894841775 * a - 1.2914855480 * bb;
        l = l * l * l; m = m * m * m; s = s * s * s;
        return new double[]{
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s};
    }

    /** 色调 → OKLab 的 L（用同亮度的灰色求，避免彩度干扰） */
    static double toneL(int tone) {
        double t = clamp(tone, 0, 100);
        double y = t <= 8 ? t / 903.3 : Math.pow((t + 16) / 116.0, 3);
        return oklab(y, y, y)[0];
    }

    private static boolean inGamut(double[] lin) {
        for (double v : lin) if (v < -0.002 || v > 1.002) return false;
        return true;
    }

    private static int pack(double[] lin) {
        int r = (int) Math.round(255 * clamp(linearToSrgb(clamp(lin[0], 0, 1)), 0, 1));
        int g = (int) Math.round(255 * clamp(linearToSrgb(clamp(lin[1], 0, 1)), 0, 1));
        int b = (int) Math.round(255 * clamp(linearToSrgb(clamp(lin[2], 0, 1)), 0, 1));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** OKLCH → sRGB，超出色域就逐步降彩度 */
    private static int oklch(double L, double C, double hueDeg) {
        double h = Math.toRadians(hueDeg);
        double a = C * Math.cos(h), b = C * Math.sin(h);
        for (int i = 0; i < 22; i++) {
            double[] lin = oklabToLinear(L, a, b);
            if (inGamut(lin)) return pack(lin);
            a *= 0.86;
            b *= 0.86;
        }
        return pack(oklabToLinear(L, a, b));
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ================================================================ 颜色工具

    public static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    /** 线性混合两个颜色（含 alpha） */
    public static int blend(int from, int to, float f) {
        if (f <= 0f) return from;
        if (f >= 1f) return to;
        int fa = (from >>> 24) & 0xFF, ta = (to >>> 24) & 0xFF;
        int fr = (from >> 16) & 0xFF, tr = (to >> 16) & 0xFF;
        int fg = (from >> 8) & 0xFF, tg = (to >> 8) & 0xFF;
        int fb = from & 0xFF, tb = to & 0xFF;
        int a = (int) (fa + (ta - fa) * f);
        int r = (int) (fr + (tr - fr) * f);
        int g = (int) (fg + (tg - fg) * f);
        int b = (int) (fb + (tb - fb) * f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** M3 状态层：在底色上压一层 12% 的前景色 */
    private static int state(int base, int on, float opacity) {
        return blend(base, alpha(on, (int) (255 * opacity)), 1f) & 0xFFFFFFFF;
    }

    // ================================================================ 窗口与基础表面

    /** 透明系统栏 + 深浅色对应的图标配色 */
    public static void applyWindow(Activity a, Theme t) {
        Window w = a.getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        View dv = w.getDecorView();
        int flags = dv.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 23) {
            if (t.dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            if (t.dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        dv.setSystemUiVisibility(flags);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        }
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(t.surface));
    }

    public static Drawable fill(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static Drawable stroked(Context c, int fillColor, int strokeColor,
                                   float radiusDp, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fillColor);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    /**
     * MIUIX 的超椭圆（squircle）圆角。
     * 普通 drawRoundRect 是四分之一圆；HyperOS 的圆角是 |x/a|^4+|y/b|^4=1 的方圆形，
     * 转角处过渡更平缓、看起来「更满」。用参数方程采样成 Path 即可。
     */
    static final class Squircle extends Drawable {
        private final Path path = new Path();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        private int fillColor;
        private int strokeColor;
        private float strokeW;
        private final Rect bounds = new Rect();
        private boolean dirty = true;

        Squircle(float radiusPx, int fillColor) {
            this.radius = radiusPx;
            this.fillColor = fillColor;
            sp.setStyle(Paint.Style.STROKE);
        }

        Squircle stroke(float w, int color) {
            strokeW = w;
            strokeColor = color;
            sp.setStrokeWidth(w);
            dirty = true;
            return this;
        }

        void setFill(int color) {
            if (fillColor != color) {
                fillColor = color;
                dirty = true;
            }
        }

        @Override
        public void setBounds(int left, int top, int right, int bottom) {
            super.setBounds(left, top, right, bottom);
            dirty = true;
        }

        @Override
        public void setBounds(Rect r) {
            super.setBounds(r);
            dirty = true;
        }

        private void build() {
            Rect b = getBounds();
            if (!dirty && b.equals(bounds)) return;
            bounds.set(b);
            dirty = false;
            path.reset();
            float l = b.left, tp = b.top, r = b.right, bt = b.bottom;
            float rad = Math.min(radius, Math.min(b.width(), b.height()) / 2f);
            if (strokeW > 0) {
                // 描边画在路径中心，向内收半个线宽，免得超出 View 边界
                float o = strokeW / 2f;
                l += o; tp += o; r -= o; bt -= o;
            }
            if (rad <= 0.5f) {
                path.addRect(l, tp, r, bt, Path.Direction.CW);
                return;
            }
            final int n = 8;
            path.moveTo(l + rad, tp);
            path.lineTo(r - rad, tp);
            // 右上
            float cx = r - rad, cy = tp + rad;
            for (int i = 1; i <= n; i++) {
                double a = (Math.PI / 2) * i / n;
                path.lineTo((float) (cx + rad * Math.pow(Math.sin(a), 0.5)),
                        (float) (cy - rad * Math.pow(Math.cos(a), 0.5)));
            }
            path.lineTo(r, bt - rad);
            // 右下
            cx = r - rad; cy = bt - rad;
            for (int i = 1; i <= n; i++) {
                double a = (Math.PI / 2) * i / n;
                path.lineTo((float) (cx + rad * Math.pow(Math.cos(a), 0.5)),
                        (float) (cy + rad * Math.pow(Math.sin(a), 0.5)));
            }
            path.lineTo(l + rad, bt);
            // 左下
            cx = l + rad; cy = bt - rad;
            for (int i = 1; i <= n; i++) {
                double a = (Math.PI / 2) * i / n;
                path.lineTo((float) (cx - rad * Math.pow(Math.sin(a), 0.5)),
                        (float) (cy + rad * Math.pow(Math.cos(a), 0.5)));
            }
            path.lineTo(l, tp + rad);
            // 左上
            cx = l + rad; cy = tp + rad;
            for (int i = 1; i <= n; i++) {
                double a = (Math.PI / 2) * i / n;
                path.lineTo((float) (cx - rad * Math.pow(Math.cos(a), 0.5)),
                        (float) (cy - rad * Math.pow(Math.sin(a), 0.5)));
            }
            path.close();
        }

        @Override
        public void draw(Canvas cv) {
            build();
            p.setColor(fillColor);
            cv.drawPath(path, p);
            if (strokeW > 0) {
                sp.setColor(strokeColor);
                cv.drawPath(path, sp);
            }
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
            sp.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            p.setColorFilter(cf);
            sp.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** 按风格造一个容器底：MIUIX 用超椭圆，M3 用普通圆角 */
    public static Drawable container(Context c, Theme t, int color, float radiusDp) {
        if (t.miuix()) return new Squircle(dp(c, radiusDp), color);
        return fill(c, color, radiusDp);
    }

    /** 圆角 mask 的 ripple，让状态层只出现在控件内部 */
    public static Drawable ripple(Context c, Drawable content, int color, float radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(color), content, mask);
    }

    /** 卡片底：M3 是 surfaceContainer；MIUIX 是 surfaceContainer + 16dp 超椭圆 */
    public static Drawable cardBg(Context c, Theme t) {
        return container(c, t, t.surfaceContainer, t.cardRadius);
    }

    /** 状态条底：M3 用 surfaceContainerHigh 16dp；MIUIX 用卡片色 12dp 超椭圆 */
    public static Drawable statusBg(Context c, Theme t) {
        if (t.miuix()) return container(c, t, t.surfaceContainer, 12f);
        return fill(c, t.surfaceContainerHigh, 16f);
    }

    /** 菜单 / 弹出层底：M3 是 4dp 小圆角描边，MIUIX 是 16dp 超椭圆无描边 */
    public static Drawable menuBg(Context c, Theme t) {
        if (t.miuix()) return container(c, t, t.surfaceContainer, 16f);
        return stroked(c, t.surfaceContainer, t.outlineVariant, 4, 1);
    }

    // ================================================================ 文字

    public static final int TYPE_TITLE = 0, TYPE_BODY = 1, TYPE_LABEL = 2;

    /**
     * M3 字阶。size 用 sp，medium 表示用 sans-serif-medium。
     * 字距按 M3 的 spec 换算成 em（Android 的 letterSpacing 单位是 em）。
     */
    public static TextView text(Context c, CharSequence s, float sizeSp, int color, boolean medium) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        tv.setLetterSpacing(sizeSp >= 22 ? 0f : (sizeSp >= 15 ? 0.01f : 0.02f));
        return tv;
    }

    public static TextView number(Context c, CharSequence s, float sizeSp, int color, boolean medium) {
        TextView tv = text(c, s, sizeSp, color, medium);
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    /** 大标题：M3 large title 28sp / MIUIX title1 32sp（MiSans 视觉上偏中等字重） */
    public static TextView largeTitle(Context c, Theme t, String s) {
        TextView tv = text(c, s, t.miuix() ? 30 : 28, t.onSurface, t.miuix());
        tv.setLetterSpacing(0f);
        return tv;
    }

    /** 滚动后浮现的小标题：M3 22sp / MIUIX title3 20sp */
    public static TextView barTitle(Context c, Theme t, String s) {
        TextView tv = text(c, s, t.miuix() ? 20 : 22, t.onSurface, t.miuix());
        tv.setLetterSpacing(0f);
        return tv;
    }

    /**
     * 分组标题。M3 是 14sp medium / onSurfaceVariant；
     * MIUIX 是 13sp / onBackgroundVariant（灰蓝），跟 HyperOS 设置页一致，不是主色。
     */
    public static TextView sectionHeader(Context c, Theme t, String s) {
        TextView tv = text(c, s, t.miuix() ? 13 : 14, t.sectionText, !t.miuix());
        tv.setLetterSpacing(t.miuix() ? 0.01f : 0.01f);
        return tv;
    }

    // ================================================================ Slider

    /**
     * M3（Android 13 之后的样式）Slider：
     * 轨道 16dp 高、全圆角，已选段整段填主色；滑块是 4×32dp 的竖胶囊，和轨道之间留 6dp 缝。
     * 滑块画在进度层里统一控制间距，SeekBar 自身那个 thumb 用透明占位。
     */
    static final class SliderTrack extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int h, thumbW, thumbH, gap, inset;
        private final float knob;        // >0 表示圆形滑块（MIUIX），0 表示 M3 的竖胶囊
        private final int cInactive, cActive, cThumb;
        private final boolean shadow;
        private final RectF r = new RectF();
        private float frac;

        /** M3：16dp 轨道 + 4×32dp 竖胶囊滑块，滑块与进度之间留 gap */
        SliderTrack(int h, int thumbW, int thumbH, int gap, int inactive, int active) {
            this.h = h;
            this.thumbW = thumbW;
            this.thumbH = thumbH;
            this.gap = gap;
            this.inset = thumbW / 2;
            this.knob = 0f;
            this.cInactive = inactive;
            this.cActive = active;
            this.cThumb = active;
            this.shadow = false;
        }

        /** MIUIX：整条轨道 = 圆角胶囊，圆形白色滑块圆心从两端各内缩 inset */
        SliderTrack(int h, int inset, float knobRadius, int inactive, int active, int thumb) {
            this.h = h;
            this.thumbW = 0;
            this.thumbH = 0;
            this.gap = 0;
            this.inset = inset;
            this.knob = knobRadius;
            this.cInactive = inactive;
            this.cActive = active;
            this.cThumb = thumb;
            this.shadow = true;
        }

        @Override
        protected boolean onLevelChange(int level) {
            float f = level / 10000f;
            if (f < 0f) f = 0f;
            if (f > 1f) f = 1f;
            if (f != frac) {
                frac = f;
                invalidateSelf();
            }
            return true;
        }

        @Override
        public int getIntrinsicHeight() {
            return Math.max(h, thumbH);
        }

        @Override
        public int getIntrinsicWidth() {
            return -1;
        }

        @Override
        public void draw(Canvas cv) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float cy = b.exactCenterY();
            float l = b.left, rt = b.right;
            float rad = h / 2f;

            r.set(l, cy - rad, rt, cy + rad);
            p.setColor(cInactive);
            cv.drawRoundRect(r, rad, rad, p);

            float sx = l + inset, ex = rt - inset;
            float cx = sx + (ex - sx) * frac;

            if (knob > 0f) {
                // 已选段一直铺到滑块圆心，两端都是圆头
                if (frac > 0.002f) {
                    r.set(l, cy - rad, Math.max(l + rad, cx), cy + rad);
                    p.setColor(cActive);
                    cv.drawRoundRect(r, rad, rad, p);
                }
                if (shadow) {
                    p.setColor(0x14000000);
                    cv.drawCircle(cx, cy + Math.max(1f, knob * 0.12f), knob + Math.max(1f, knob * 0.14f), p);
                }
                p.setColor(cThumb);
                cv.drawCircle(cx, cy, knob, p);
            } else {
                if (frac > 0.002f) {
                    float end = Math.max(l + h, Math.min(rt, cx - gap - thumbW / 2f));
                    r.set(l, cy - rad, end, cy + rad);
                    p.setColor(cActive);
                    cv.drawRoundRect(r, rad, rad, p);
                }
                float hw = thumbW / 2f, hh = thumbH / 2f;
                r.set(cx - hw, cy - hh, cx + hw, cy + hh);
                p.setColor(cThumb);
                cv.drawRoundRect(r, hw, hw, p);
            }
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * MIUIX 滑块完全按 SliderDefaults：组件高 28dp，轨道是整条 28dp 的圆角胶囊，
     * 滑块是 20dp 白圆（半径 = 14 × 0.72），圆心距两端各 14dp。
     */
    public static void slider(Context c, SeekBar sb, Theme t) {
        int thumbW, thumbH, trackH, gap;
        if (t.miuix()) {
            int bar = dp(c, 28);
            int inset = Math.round(bar / 2f);
            int idle = t.dark ? blend(t.surfaceContainer, 0xFFFFFFFF, 0.15f)
                    : blend(t.surfaceContainer, 0xFF000000, 0.055f);
            sb.setProgressDrawable(new SliderTrack(bar, inset, bar / 2f * 0.72f,
                    idle, t.primary, t.dark ? 0xFFFFFFFF : 0xFFFFFFFF));

            GradientDrawable ghost = new GradientDrawable();
            ghost.setColor(0x00000000);
            ghost.setSize(bar, bar);
            sb.setThumb(ghost);
            sb.setThumbOffset(0);
            sb.setSplitTrack(false);
            sb.setPadding(0, 0, 0, 0);
            sb.setMinimumHeight(bar + dp(c, 8));
            sb.setMaxHeight(bar + dp(c, 8));
            return;
        }
        trackH = dp(c, 16);
        thumbW = dp(c, 4);
        thumbH = dp(c, 32);
        gap = dp(c, 6);
        int idle = t.dark ? t.surfaceContainerHighest
                : blend(t.surfaceContainerHighest, t.outline, 0.55f);
        sb.setProgressDrawable(new SliderTrack(trackH, thumbW, thumbH, gap, idle, t.primary));

        GradientDrawable ghost = new GradientDrawable();
        ghost.setColor(0x00000000);
        ghost.setSize(thumbW + dp(c, 10), thumbH + dp(c, 10));
        sb.setThumb(ghost);
        sb.setThumbOffset(0);
        sb.setSplitTrack(false);
        sb.setPadding(dp(c, 1), dp(c, 2), dp(c, 1), dp(c, 2));
        sb.setMinimumHeight(thumbH + dp(c, 12));
        sb.setMaxHeight(thumbH + dp(c, 12));
    }

    // ================================================================ Switch

    /** M3 开关：52×32 轨道，未选 16dp 圆点 + 2dp 描边，选中 24dp 圆点填主色 */
    public static final class M3Switch extends View {

        public interface Listener {
            void onChecked(M3Switch v, boolean checked);
        }

        private final Theme t;
        private final int trackW, trackH, thumbMin, thumbMax;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        private boolean checked;
        private float anim;
        private float press;
        private Listener listener;
        private ValueAnimator animator;

        public M3Switch(Context c) {
            super(c);
            t = theme(c);
            if (t.miuix()) {
                // 完全按 Switch.kt：轨道 49×28，白色圆钮 20dp，起点 4dp、行程 21dp
                trackW = dp(c, 49);
                trackH = dp(c, 28);
                thumbMin = dp(c, 20);
                thumbMax = dp(c, 20);
            } else {
                trackW = dp(c, 52);
                trackH = dp(c, 32);
                thumbMin = dp(c, 16);
                thumbMax = dp(c, 24);
            }
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, dp(c, 2)));
            setClickable(true);
            setFocusable(true);
            setAlpha(1f);
        }

        public boolean isChecked() {
            return checked;
        }

        public void setOnCheckedListener(Listener l) {
            listener = l;
        }

        public void setChecked(boolean on) {
            setChecked(on, true);
        }

        public void setChecked(boolean on, boolean animate) {
            if (checked == on) {
                anim = on ? 1f : 0f;
                invalidate();
                return;
            }
            checked = on;
            if (animator != null) animator.cancel();
            float from = anim, to = on ? 1f : 0f;
            if (!animate || getWidth() <= 0) {
                anim = to;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration((long) (150 + 90 * Math.abs(to - from)));
            animator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    anim = from + (to - from) * a.getAnimatedFraction();
                    invalidate();
                }
            });
            animator.start();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(resolveSize(trackW, wSpec),
                    resolveSize(trackH + dp(getContext(), 4), hSpec));
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            float l = (w - trackW) / 2f;
            float top = (h - trackH) / 2f;
            float rad = trackH / 2f;
            r.set(l, top, l + trackW, top + trackH);

            fill.setStyle(Paint.Style.FILL);
            fill.setColor(t.miuix()
                    ? blend(t.secondary, t.primary, anim)
                    : blend(t.surfaceContainerHighest, t.primary, anim));
            cv.drawRoundRect(r, rad, rad, fill);

            // M3 未选中时轨道要描边；HyperOS 的轨道是实心灰，不描边
            int outlineA = t.miuix() ? 0 : (int) (255 * (1 - anim));
            if (outlineA > 6) {
                stroke.setColor(alpha(t.outline, outlineA));
                cv.drawRoundRect(r, rad, rad, stroke);
            }

            float d = t.miuix()
                    ? thumbMax * (1f + 0.127f * press)     // 按压时圆钮放大到 1.127
                    : thumbMin + (thumbMax - thumbMin) * anim;
            float cx = l + rad + (trackW - 2 * rad) * anim;
            float cy = h / 2f;

            if (press > 0.01f) {
                fill.setColor(alpha(checked ? t.primary : t.onSurface,
                        (int) (36 * press)));
                cv.drawCircle(cx, cy, d / 2f + dp(getContext(), 6) * press, fill);
            }

            if (t.miuix()) {
                fill.setColor(0x1A000000);
                cv.drawCircle(cx, cy + Math.max(1f, dp(getContext(), 0.5f)),
                        d / 2f + dp(getContext(), 1), fill);
                fill.setColor(t.onPrimary);
                cv.drawCircle(cx, cy, d / 2f, fill);
            } else {
                fill.setColor(blend(t.outline, t.onPrimary, anim));
                cv.drawCircle(cx, cy, d / 2f, fill);
            }
        }

        private void pressTo(float to) {
            press = to;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressTo(1f);
                    return true;
                case MotionEvent.ACTION_UP:
                    pressTo(0f);
                    if (e.getX() >= 0 && e.getX() <= getWidth()
                            && e.getY() >= 0 && e.getY() <= getHeight()) {
                        performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressTo(0f);
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            setChecked(!checked);
            if (listener != null) listener.onChecked(this, checked);
            return true;
        }

        @Override
        public void setEnabled(boolean on) {
            super.setEnabled(on);
            setAlpha(on ? 1f : 0.38f);
        }
    }

    // ================================================================ Chip / Button

    /** 18dp 的勾选图标（chip 选中时放在文字左侧） */
    static final class CheckDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        private final Path path = new Path();

        CheckDrawable(int sizePx, int color) {
            this.size = sizePx;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Math.max(1.6f, sizePx * 0.10f));
            p.setColor(color);
        }

        @Override
        public void draw(Canvas cv) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            path.reset();
            path.moveTo(b.left + w * 0.20f, b.top + h * 0.52f);
            path.lineTo(b.left + w * 0.42f, b.top + h * 0.74f);
            path.lineTo(b.left + w * 0.82f, b.top + h * 0.28f);
            cv.drawPath(path, p);
        }

        @Override public int getIntrinsicWidth() { return size; }

        @Override public int getIntrinsicHeight() { return size; }

        @Override public void setAlpha(int a) { p.setAlpha(a); }

        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static Drawable checkIcon(Context c, int color, float sizeDp) {
        return new CheckDrawable(dp(c, sizeDp), color);
    }

    /**
     * Filter chip。M3：选中 secondaryContainer + 8dp 圆角；
     * MIUIX：16dp 超椭圆，未选 secondaryVariant 灰底，选中 tertiaryContainer 淡蓝底 + 蓝字。
     */
    public static Drawable chip(Context c, Theme t, boolean active) {
        if (t.miuix()) {
            int base = active ? t.secondaryContainer
                    : (t.dark ? 0xFF434343 : 0xFFF0F0F0);
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed},
                    new Squircle(dp(c, 16), blend(base, t.onSurface, 0.06f)));
            s.addState(new int[]{}, new Squircle(dp(c, 16), base));
            return ripple(c, s, alpha(t.primary, active ? 38 : 24), 16);
        }
        int base = active ? t.secondaryContainer : t.surfaceContainerHighest;
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},
                fill(c, blend(base, t.onSurface, 0.10f), 8));
        GradientDrawable normal = (GradientDrawable) stroked(c, base,
                active ? alpha(t.secondaryContainer, 255) : t.outlineVariant, 8, 1);
        s.addState(new int[]{}, normal);
        return ripple(c, s, alpha(active ? t.onSecondaryContainer : t.onSurface, 31), 8);
    }

    /** 主按钮。M3：primary + 24dp 圆角；MIUIX：primary + 16dp 超椭圆（ButtonDefaults） */
    public static Drawable filledButton(Context c, Theme t) {
        if (t.miuix()) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{-android.R.attr.state_enabled},
                    new Squircle(dp(c, 16), t.dark ? 0xFF253E64 : 0xFFC2D9FF));
            s.addState(new int[]{android.R.attr.state_pressed},
                    new Squircle(dp(c, 16), blend(t.primary, 0xFF000000, 0.10f)));
            s.addState(new int[]{}, new Squircle(dp(c, 16), t.primary));
            return ripple(c, s, alpha(t.onPrimary, 38), 16);
        }
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled},
                fill(c, alpha(t.onSurface, 31), 24));
        s.addState(new int[]{android.R.attr.state_pressed},
                fill(c, blend(t.primary, t.onSurface, 0.12f), 24));
        s.addState(new int[]{}, fill(c, t.primary, 24));
        return ripple(c, s, alpha(t.onPrimary, 38), 24);
    }

    /** 次按钮。M3：描边；MIUIX：secondaryVariant 灰底（ButtonDefaults.buttonColors） */
    public static Drawable outlinedButton(Context c, Theme t) {
        if (t.miuix()) {
            int base = t.dark ? 0xFF434343 : 0xFFF0F0F0;
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{-android.R.attr.state_enabled},
                    new Squircle(dp(c, 16), t.dark ? 0xFF3F3F3F : 0xFFF0F0F0));
            s.addState(new int[]{android.R.attr.state_pressed},
                    new Squircle(dp(c, 16), blend(base, t.onSurface, 0.06f)));
            s.addState(new int[]{}, new Squircle(dp(c, 16), base));
            return ripple(c, s, alpha(t.onSurface, 24), 16);
        }
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled},
                stroked(c, 0x00000000, alpha(t.onSurface, 31), 24, 1));
        s.addState(new int[]{android.R.attr.state_pressed},
                fill(c, alpha(t.primary, 20), 24));
        s.addState(new int[]{}, stroked(c, 0x00000000, t.outline, 24, 1));
        return ripple(c, s, alpha(t.primary, 31), 24);
    }

    /** 圆形图标按钮（48dp 命中，24dp 视觉） */
    public static Drawable iconButton(Context c, Theme t) {
        return ripple(c, fill(c, 0x00000000, 24), alpha(t.onSurfaceVariant, 31), 24);
    }

    /** 对话框里的文字按钮 */
    public static Drawable textButton(Context c, Theme t) {
        if (t.miuix()) return ripple(c, fill(c, 0x00000000, 12), alpha(t.primary, 31), 12);
        return ripple(c, fill(c, 0x00000000, 20), alpha(t.primary, 31), 20);
    }

    // ================================================================ 对话框

    /**
     * M3 基础对话框：surfaceContainerHigh、28dp 圆角、24dp 内边距，
     * 标题 headlineSmall、正文 bodyMedium，动作是右对齐的文字按钮。
     */
    /** 对话框标题：M3 常规字重；MIUIX 用 title3/title4 的中等字重 */
    private static TextView dialogTitle(Activity a, Theme t, String s, float size) {
        TextView tv = text(a, s, t.miuix() ? size - 4 : size, t.onSurface, t.miuix());
        tv.setLetterSpacing(0f);
        return tv;
    }

    /** 对话框窗口宽度的一半，用作缩放中心 */
    private static float dialogCenterX(Activity a, float maxWdp) {
        int screen = a.getResources().getDisplayMetrics().widthPixels;
        return Math.min(screen - dp(a, 48), dp(a, maxWdp)) / 2f;
    }

    /** 对话框 / 弹出层底色：MIUIX 用 surfaceContainer + 20dp 超椭圆 */
    public static Drawable dialogBg(Activity a, Theme t) {
        if (t.miuix()) return container(a, t, t.surfaceContainer, 20f);
        return fill(a, t.surfaceContainerHigh, 28);
    }

    /** 遮罩浓度：MIUIX 按 windowDimming(#4D000000 / #99000000)，M3 固定 0.45 */
    public static float dimAmount(Theme t) {
        if (!t.miuix()) return 0.45f;
        return t.dark ? 0.60f : 0.30f;
    }

    // ================================================================ 动效

    /** 弹出层入场：从 0.86 缩放 + 淡入，带一点回弹（对应 Miuix 的 spring） */
    public static void popIn(View v, float pivotX, float pivotY) {
        v.setPivotX(pivotX);
        v.setPivotY(pivotY);
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        v.setAlpha(0f);
        v.animate()
                .scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.85f))
                .start();
    }

    /** 弹出层退场：快速缩小淡出，结束后再真正 dismiss */
    public static void popOut(final View v, final float pivotX, final float pivotY,
                              final Runnable after) {
        v.setPivotX(pivotX);
        v.setPivotY(pivotY);
        v.animate()
                .scaleX(0.92f).scaleY(0.92f).alpha(0f)
                .setDuration(120)
                .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (after != null) after.run();
                    }
                })
                .start();
    }

    /** 按压「下沉」反馈：Miuix 的 PressFeedbackType.Sink，缩到 0.94 再弹回 */
    public static void sink(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        animate(view).scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        animate(view).scaleX(1f).scaleY(1f).setDuration(160)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                                .start();
                        break;
                    default:
                        break;
                }
                return false;   // 不拦截，点击照常触发
            }
        });
    }

    private static ViewPropertyAnimator animate(View v) {
        return v.animate();
    }

    public static void showDialog(Activity a, String title, CharSequence msg,
                                  View extra, String okText, final Runnable onOk) {
        final Theme t = theme(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(dialogBg(a, t));
        col.setPadding(dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 12));

        TextView head = dialogTitle(a, t, title, 24);
        col.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView body = text(a, msg, 14, t.onSurfaceVariant, false);
        body.setLetterSpacing(0.02f);
        body.setLineSpacing(dp(a, 5), 1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(a, 14);
        col.addView(body, blp);

        if (extra != null) {
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(a, 14);
            col.addView(extra, elp);
        }

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView ok = text(a, okText, 14, t.primary, true);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        ok.setBackground(textButton(a, t));
        ok.setClickable(true);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (onOk != null) onOk.run();
            }
        });
        actions.addView(ok);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(a, 20);
        col.addView(actions, alp);

        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = dimAmount(t);
            int maxW = dp(a, 560);
            int wpx = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 48), maxW);
            lp.width = wpx;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        popIn(col, dialogCenterX(a, 560), 0f);
        d.show();
    }

    /** 单选对话框的回调 */
    public interface Choice {
        void onPick(int index);
    }

    /**
     * M3 单选对话框：标题 + 48dp 选项行，选中项右侧打勾。
     * 用于外观（跟随系统 / 浅色 / 深色）这类互斥选择。
     */
    public static void showChoice(Activity a, String title, String[] items, int selected,
                                  final Choice cb) {
        final Theme t = theme(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(dialogBg(a, t));
        col.setPadding(dp(a, 12), dp(a, 20), dp(a, 12), dp(a, 12));

        TextView head = dialogTitle(a, t, title, 24);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = dp(a, 12);
        hlp.rightMargin = dp(a, 12);
        hlp.bottomMargin = dp(a, 10);
        col.addView(head, hlp);

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(a, 12), dp(a, 13), dp(a, 12), dp(a, 13));
            row.setBackground(ripple(a, fill(a, 0, 12), alpha(t.onSurface, 31), 12));
            row.setClickable(true);

            TextView label = text(a, items[i], 15, t.onSurface, false);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (i == selected) {
                TextView mark = new TextView(a);
                mark.setBackground(checkIcon(a, t.primary, 18));
                row.addView(mark, new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18)));
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (cb != null) cb.onPick(idx);
                }
            });
            col.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = dimAmount(t);
            int maxW = dp(a, 380);
            lp.width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 48), maxW);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        popIn(col, dialogCenterX(a, 380), 0f);
        d.show();
    }

    /** 外观设置的回调：明暗模式 + 视觉风格 */
    public interface Appearance {
        void onApply(int themeMode, int style);
    }

    /**
     * 外观对话框：一组「明暗」，一组「界面风格」，底部「应用」。
     * 在对话框里改完再一起应用，避免选一项就重建一次界面。
     */
    public static void showAppearance(Activity a, int mode, int style, final Appearance cb) {
        final Theme t = theme(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int[] picked = {mode, style};

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(dialogBg(a, t));
        col.setPadding(dp(a, 12), dp(a, 20), dp(a, 12), dp(a, 16));

        TextView head = dialogTitle(a, t, "外观", 24);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = dp(a, 12);
        hlp.rightMargin = dp(a, 12);
        hlp.bottomMargin = dp(a, 6);
        col.addView(head, hlp);

        final java.util.ArrayList<TextView> marks = new java.util.ArrayList<TextView>();

        addGroupLabel(a, t, col, "明暗");
        final TextView[] modeMarks = new TextView[]{
                appearRow(a, t, col, "跟随系统", "随系统切换深色 / 浅色", marks, mode == MODE_SYSTEM, 0),
                appearRow(a, t, col, "浅色", null, marks, mode == MODE_LIGHT, 1),
                appearRow(a, t, col, "深色", null, marks, mode == MODE_DARK, 2)
        };

        addGroupLabel(a, t, col, "界面风格");
        final TextView[] styleMarks = new TextView[]{
                appearRow(a, t, col, "Material You", "跟随壁纸动态取色", marks, style == STYLE_M3, 3),
                appearRow(a, t, col, "MIUIX", "HyperOS 风格 · MIUI 蓝", marks, style == STYLE_MIUIX, 4)
        };

        // 行点击：同一组内互斥，标记就地刷新
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            View row = (View) modeMarks[i].getParent();
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    picked[0] = idx;
                    for (int k = 0; k < modeMarks.length; k++) {
                        setMark(a, t, modeMarks[k], k == idx);
                    }
                }
            });
        }
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            View row = (View) styleMarks[i].getParent();
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    picked[1] = idx == 0 ? STYLE_M3 : STYLE_MIUIX;
                    for (int k = 0; k < styleMarks.length; k++) {
                        setMark(a, t, styleMarks[k], k == idx);
                    }
                }
            });
        }

        TextView apply = text(a, "应用", 14, t.onPrimary, true);
        apply.setGravity(Gravity.CENTER);
        apply.setBackground(filledButton(a, t));
        apply.setPadding(0, dp(a, 14), 0, dp(a, 14));
        apply.setClickable(true);
        apply.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (cb != null) cb.onApply(picked[0], picked[1]);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(a, 12);
        alp.rightMargin = dp(a, 12);
        alp.topMargin = dp(a, 18);
        col.addView(apply, alp);

        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = dimAmount(t);
            int maxW = dp(a, 400);
            lp.width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 48), maxW);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        popIn(col, dialogCenterX(a, 400), 0f);
        d.show();
    }

    private static void addGroupLabel(Activity a, Theme t, LinearLayout col, String label) {
        TextView v = text(a, label, 12, t.onSurfaceVariant, true);
        v.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(a, 14);
        p.topMargin = dp(a, 14);
        p.bottomMargin = dp(a, 6);
        col.addView(v, p);
    }

    /**
     * 外观对话框里的一行。返回行的勾选标记（由调用方刷新）。
     * 行本身是父容器，调用方从标记的 parent 拿到它挂点击。
     */
    private static TextView appearRow(Activity a, Theme t, LinearLayout col, String name,
                                      String sub, java.util.List<TextView> all,
                                      boolean selected, int order) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 14), dp(a, 13), dp(a, 14), dp(a, 13));
        row.setBackground(ripple(a, fill(a, 0, 14), alpha(t.onSurface, 31), 14));
        row.setClickable(true);

        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView label = text(a, name, 15, t.onSurface, false);
        txt.addView(label);
        if (sub != null) {
            TextView s = text(a, sub, 12, t.onSurfaceVariant, false);
            s.setPadding(0, dp(a, 3), 0, 0);
            txt.addView(s);
        }
        row.addView(txt, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView mark = new TextView(a);
        setMark(a, t, mark, selected);
        row.addView(mark, new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18)));
        all.add(mark);

        col.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return mark;
    }

    private static void setMark(Activity a, Theme t, TextView mark, boolean on) {
        mark.setBackground(on ? checkIcon(a, t.primary, 18) : null);
    }

    /** 试听列表的选择回调 */
    public interface TrackPick {
        void onPick(int index);
    }

    /**
     * M3 试听列表：每行「歌名 + 艺术家·时长」，右侧一个播放三角。
     * 列表过长时限制高度并可滚动，条目少时对话框自然收缩。
     */
    public static void showTrackList(Activity a, String title, String hint,
                                     String[] names, String[] subs, final TrackPick cb) {
        final Theme t = theme(a);
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(dialogBg(a, t));
        col.setPadding(dp(a, 12), dp(a, 20), dp(a, 12), dp(a, 12));

        TextView head = dialogTitle(a, t, title, 22);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = dp(a, 12);
        hlp.rightMargin = dp(a, 12);
        hlp.bottomMargin = dp(a, hint == null ? 10 : 4);
        col.addView(head, hlp);

        if (hint != null) {
            TextView h = text(a, hint, 12, t.onSurfaceVariant, false);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hp.leftMargin = dp(a, 12);
            hp.rightMargin = dp(a, 12);
            hp.bottomMargin = dp(a, 10);
            col.addView(h, hp);
        }

        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(a, 12), dp(a, 11), dp(a, 12), dp(a, 11));
            row.setMinimumHeight(dp(a, 56));
            row.setBackground(ripple(a, fill(a, 0, 14), alpha(t.onSurface, 31), 14));
            row.setClickable(true);

            LinearLayout colText = new LinearLayout(a);
            colText.setOrientation(LinearLayout.VERTICAL);
            TextView name = text(a, names[i], 15, t.onSurface, false);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            colText.addView(name);
            if (subs != null && i < subs.length && subs[i] != null && subs[i].length() > 0) {
                TextView sub = text(a, subs[i], 12, t.onSurfaceVariant, false);
                sub.setMaxLines(1);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setPadding(0, dp(a, 3), 0, 0);
                colText.addView(sub);
            }
            row.addView(colText, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView play = text(a, "\u25B6", 13, t.primary, false);
            play.setPadding(dp(a, 10), 0, dp(a, 2), 0);
            row.addView(play, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    if (cb != null) cb.onPick(idx);
                }
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        final ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 按条数估算高度并设上限，避免几百首歌把对话框撑出屏幕
        final int cap = Math.min((int) (a.getResources().getDisplayMetrics().heightPixels * 0.60f),
                dp(a, 520));
        int rows = Math.min(cap, dp(a, 74) * names.length + dp(a, 4));
        col.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(dp(a, 74), rows)));

        // 布局完成后把高度对齐到整行，避免最后一行被裁成半行
        sv.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (list.getChildCount() == 0) return true;
                int rh = list.getChildAt(0).getHeight();
                int content = list.getHeight();
                if (rh <= 0 || content <= 0) return true;
                sv.getViewTreeObserver().removeOnPreDrawListener(this);
                // 内容比上限短就精确贴合，长了就取「整行」的最大值
                int fit = content <= cap ? content : Math.max(rh, (cap / rh) * rh);
                if (fit != sv.getLayoutParams().height) {
                    sv.getLayoutParams().height = fit;
                    sv.requestLayout();
                }
                return true;
            }
        });

        d.setContentView(col);
        int dlgW = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 48),
                dp(a, 420));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = dimAmount(t);
            lp.width = dlgW;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        popIn(col, dlgW / 2f, 0f);
        d.show();
    }

    /** 给对话框内部用的小块「标签 + 说明」行 */    public static View infoRow(Context c, Theme t, String name, String value) {        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = text(c, name, 13, t.onSurfaceVariant, false);
        row.addView(k, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = text(c, value, 13, t.onSurface, true);
        row.addView(v);
        return row;
    }

    /** 分隔线（M3 divider 用 outlineVariant，1dp） */
    public static View divider(Context c, Theme t) {
        View v = new View(c);
        v.setBackgroundColor(t.outlineVariant);
        return v;
    }

    static FrameLayout.LayoutParams matchWrap() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
