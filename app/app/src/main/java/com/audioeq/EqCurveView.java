package com.audioeq;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * 10 段均衡曲线编辑器。
 *
 * 十根频点（31 / 62 / 125 / 250 / 500 / 1K / 2K / 4K / 8K / 16K）等距排布，
 * 上下拖动即在 ±15 dB 之间调节；曲线与数值实时跟随，配色取自 Material You 主题。
 * 和 ColorOS 的「照着调」界面一致，参数可以直接对着截图抄。
 */
public class EqCurveView extends View {

    public interface Listener {
        void onGainChanged(int index, int db);
    }

    public static final int BANDS = 10;
    public static final float DB_MAX = 15f;

    private static final String[] FREQ = {
            "31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"
    };

    private final float[] gain = new float[BANDS];
    private final float[] xs = new float[BANDS];
    private final float[] ys = new float[BANDS];

    private Ui.Theme theme;
    private int fillColor;
    private Listener listener;
    private int active = -1;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zeroPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curvePath = new Path();
    private final Path fillPath = new Path();
    private final RectF dotRect = new RectF();

    public EqCurveView(Context c) {
        super(c);
        setFocusable(true);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Ui.dp(c, 1));
        zeroPaint.setStyle(Paint.Style.STROKE);
        zeroPaint.setStrokeWidth(Ui.dp(c, 1));
        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeWidth(Ui.dp(c, 2.2f));
        curvePaint.setStrokeCap(Paint.Cap.ROUND);
        curvePaint.setStrokeJoin(Paint.Join.ROUND);
        dotPaint.setStyle(Paint.Style.STROKE);
        dotPaint.setStrokeWidth(Ui.dp(c, 2f));
        dotFillPaint.setStyle(Paint.Style.FILL);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        labelPaint.setTextSize(Ui.sp(c, 9f));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setTextSize(Ui.sp(c, 9.5f));
        valuePaint.setFakeBoldText(true);
    }

    public void setTheme(Ui.Theme t) {
        this.theme = t;
        this.fillColor = t.surfaceContainer;
        // 网格直接按「卡片底色 → onSurfaceVariant」混出一个中性灰，
        // 直接用 outlineVariant 加 alpha 在深色底下几乎看不见
        gridPaint.setColor(Ui.blend(t.surfaceContainer, t.onSurfaceVariant, 0.22f));
        zeroPaint.setColor(Ui.blend(t.surfaceContainer, t.onSurfaceVariant, 0.38f));
        curvePaint.setColor(t.primary);
        dotPaint.setColor(t.primary);
        dotFillPaint.setColor(fillColor);
        labelPaint.setColor(t.onSurfaceVariant);
        invalidate();
    }

    public void setFillColor(int c) {
        this.fillColor = c;
        dotFillPaint.setColor(c);
        invalidate();
    }

    public void setGains(float[] g) {
        if (g == null) return;
        for (int i = 0; i < BANDS; i++) {
            gain[i] = i < g.length ? clampDb(g[i]) : 0f;
        }
        active = -1;
        invalidate();
    }

    public float[] getGains() {
        float[] out = new float[BANDS];
        System.arraycopy(gain, 0, out, 0, BANDS);
        return out;
    }

    public int[] getGainsInt() {
        int[] out = new int[BANDS];
        for (int i = 0; i < BANDS; i++) out[i] = Math.round(gain[i]);
        return out;
    }

    public void setOnGainChangeListener(Listener l) {
        listener = l;
    }

    private static float clampDb(float v) {
        return v < -DB_MAX ? -DB_MAX : (v > DB_MAX ? DB_MAX : v);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        // 宽度自适应，但给上限：平板横屏时按 0.6 倍宽会算到 550dp+，一屏只能显示曲线
        int h = Math.min(Math.max(Ui.dp(getContext(), 176), Math.round(w * 0.60f)),
                Ui.dp(getContext(), 300));
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    private float plotLeft() { return Ui.dp(getContext(), 40); }
    private float plotRight() { return getWidth() - Ui.dp(getContext(), 12); }
    private float plotTop() { return Ui.dp(getContext(), 21); }
    private float plotBottom() { return getHeight() - Ui.dp(getContext(), 23); }

    private float yForDb(float db) {
        float zero = (plotTop() + plotBottom()) / 2f;
        float half = (plotBottom() - plotTop()) / 2f;
        return zero - db / DB_MAX * half;
    }

    private float dbForY(float y) {
        float zero = (plotTop() + plotBottom()) / 2f;
        float half = (plotBottom() - plotTop()) / 2f;
        if (half <= 0) return 0;
        return (zero - y) / half * DB_MAX;
    }

    private void ensurePositions() {
        float left = plotLeft();
        float step = (plotRight() - left) / (BANDS - 1);
        for (int i = 0; i < BANDS; i++) {
            xs[i] = left + step * i;
            ys[i] = yForDb(gain[i]);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (theme == null || getWidth() <= 0 || getHeight() <= 0) return;
        int n = BANDS;
        float left = plotLeft(), right = plotRight();
        float top = plotTop(), bottom = plotBottom();
        float step = (right - left) / (n - 1);

        ensurePositions();
        float zeroY = yForDb(0);

        // 横向刻度线 + 左侧 dB 标签
        float[] levels = {6, 3, 0, -3, -6};
        for (float lv : levels) {
            float y = yForDb(lv);
            c.drawLine(left, y, right, y, lv == 0 ? zeroPaint : gridPaint);
            String s = lv > 0 ? "+" + (int) lv : String.valueOf((int) lv);
            c.drawText(s, left - Ui.dp(getContext(), 13), y + Ui.sp(getContext(), 3.2f), labelPaint);
        }

        // 纵向分隔线
        for (int i = 0; i < n; i++) {
            c.drawLine(xs[i], top, xs[i], bottom, gridPaint);
        }

        // 曲线
        curvePath.reset();
        curvePath.moveTo(xs[0], ys[0]);
        for (int i = 1; i < n - 1; i++) {
            float mx = (xs[i] + xs[i + 1]) / 2f;
            float my = (ys[i] + ys[i + 1]) / 2f;
            curvePath.quadTo(xs[i], ys[i], mx, my);
        }
        curvePath.lineTo(xs[n - 1], ys[n - 1]);
        c.drawPath(curvePath, curvePaint);

        // 频点
        float r = Ui.dp(getContext(), 4.1f);
        float rActive = Ui.dp(getContext(), 5.6f);
        for (int i = 0; i < n; i++) {
            float rr = i == active ? rActive : r;
            dotRect.set(xs[i] - rr, ys[i] - rr, xs[i] + rr, ys[i] + rr);
            c.drawCircle(xs[i], ys[i], rr, dotFillPaint);
            c.drawCircle(xs[i], ys[i], rr, dotPaint);
        }

        // 每点数值
        float gapY = Ui.dp(getContext(), 11);
        for (int i = 0; i < n; i++) {
            int db = Math.round(gain[i]);
            String s = db > 0 ? "+" + db : String.valueOf(db);
            valuePaint.setColor(db == 0 ? Ui.alpha(theme.onSurfaceVariant, 190) : theme.primary);
            float ty = ys[i] - gapY;
            if (ty < top + Ui.dp(getContext(), 1)) ty = ys[i] + gapY + Ui.sp(getContext(), 8);
            c.drawText(s, xs[i], ty, valuePaint);
        }

        // 底部频率标签
        Paint.Align oldAlign = labelPaint.getTextAlign();
        labelPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            c.drawText(FREQ[i], xs[i], bottom + Ui.dp(getContext(), 14), labelPaint);
        }
        labelPaint.setTextAlign(oldAlign);

        // 拖动时的竖向高亮，提示当前正在调哪一段
        if (active >= 0 && active < n) {
            int strip = Ui.alpha(theme.primary, 22);
            gridPaint.setColor(strip);
            float halfW = step / 2f;
            float l = active == 0 ? xs[0] : xs[active] - halfW;
            float r2 = active == n - 1 ? xs[n - 1] : xs[active] + halfW;
            c.drawRect(l, top, r2, bottom, gridPaint);
            gridPaint.setColor(Ui.blend(theme.surfaceContainer, theme.onSurfaceVariant, 0.22f));
        }
    }

    private int nearestIndex(float x) {
        float left = plotLeft();
        float step = (plotRight() - left) / (BANDS - 1);
        int idx = Math.round((x - left) / step);
        if (idx < 0) idx = 0;
        if (idx > BANDS - 1) idx = BANDS - 1;
        return idx;
    }

    private void applyTouch(float y) {
        if (active < 0) return;
        float db = clampDb(Math.round(dbForY(y)));
        if (Math.abs(db - gain[active]) < 0.01f) return;
        gain[active] = db;
        invalidate();
        if (listener != null) listener.onGainChanged(active, Math.round(db));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                // 只有「按住频点」才进入拖拽，其它区域让页面正常滚动
                if (getWidth() <= 0) return false;
                ensurePositions();
                int idx = nearestIndex(e.getX());
                float grab = Ui.dp(getContext(), 26);
                if (Math.abs(e.getY() - ys[idx]) > grab
                        || Math.abs(e.getX() - xs[idx]) > grab * 1.6f) {
                    active = -1;
                    return false;
                }
                active = idx;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (active < 0) return false;
                applyTouch(e.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (active < 0) return false;
                active = -1;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                performClick();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
