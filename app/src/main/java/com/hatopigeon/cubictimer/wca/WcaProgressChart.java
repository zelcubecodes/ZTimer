package com.hatopigeon.cubictimer.wca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The progress graph: a competitor's personal best after each competition, for one event, drawn as smooth lines.
 * Lower times are drawn lower, so getting faster makes the line go down. Stars mark new personal bests.
 * Pinch to zoom, drag to move when zoomed, double tap to zoom in and out, tap a point to see that competition.
 */
public class WcaProgressChart extends View {
    private static final int GREEN = 0xFF2EA043;
    private static final int GREY = 0xFF8A90A8;

    /** Told which point is selected (-1 for none). */
    public interface OnSelect {
        void onSelect(int index);
    }

    private final List<WcaStats.Pt> pts = new ArrayList<>();
    private String ev = "333";
    private boolean showAvg = true;
    private int textColor = 0xFF222222;
    private int selected = -1;
    private float viewStart = 0f;
    private float viewSpan = 1f;
    private OnSelect listener;

    private final Paint single = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    // Where the plot is, set each time it is drawn (used to turn touches into points)
    private float pLeft, pRight, pTop, pBottom;

    public WcaProgressChart(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        single.setStyle(Paint.Style.STROKE);
        single.setColor(GREEN);
        single.setStrokeWidth(2.6f * d);
        single.setStrokeJoin(Paint.Join.ROUND);
        single.setStrokeCap(Paint.Cap.ROUND);
        avg.setStyle(Paint.Style.STROKE);
        avg.setColor(GREY);
        avg.setStrokeWidth(2.2f * d);
        avg.setStrokeCap(Paint.Cap.ROUND);
        avg.setPathEffect(new DashPathEffect(new float[]{6f * d, 5f * d}, 0f));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(1f);
        grid.setPathEffect(new DashPathEffect(new float[]{3f * d, 4f * d}, 0f));
        label.setTextSize(11f * d);
        fill.setStyle(Paint.Style.FILL);
        cross.setStyle(Paint.Style.STROKE);
        cross.setStrokeWidth(1.2f * d);

        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector det) {
                zoomAround(det.getFocusX(), 1f / Math.max(0.2f, det.getScaleFactor()));
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (!zoomed() || scaler.isInProgress()) return false;
                float plotW = Math.max(1f, pRight - pLeft);
                viewStart += dx / plotW * viewSpan;
                clampView();
                invalidate();
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                selectAt(e.getX());
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoomed()) resetZoom();
                else zoomAround(e.getX(), 0.4f);
                return true;
            }
        });
    }

    public void setOnSelect(OnSelect l) {
        listener = l;
    }

    public void setData(List<WcaStats.Pt> points, String event, boolean showAverage, int textCol) {
        pts.clear();
        pts.addAll(points);
        ev = event;
        showAvg = showAverage;
        textColor = textCol;
        selected = -1;
        viewStart = 0f;
        viewSpan = Math.max(1, pts.size() - 1);
        invalidate();
    }

    public int getSelected() {
        return selected;
    }

    private boolean zoomed() {
        return viewSpan < Math.max(1, pts.size() - 1) - 0.01f;
    }

    private void clampView() {
        float full = Math.max(1, pts.size() - 1);
        viewSpan = Math.max(Math.min(3f, full), Math.min(full, viewSpan));
        viewStart = Math.max(0f, Math.min(full - viewSpan, viewStart));
    }

    /** factor below 1 zooms in, above 1 zooms out; focusX is the screen position that stays put. */
    private void zoomAround(float focusX, float factor) {
        if (pts.size() < 3) return;
        float plotW = Math.max(1f, pRight - pLeft);
        float frac = Math.max(0f, Math.min(1f, (focusX - pLeft) / plotW));
        float at = viewStart + frac * viewSpan;
        viewSpan *= factor;
        float full = Math.max(1, pts.size() - 1);
        viewSpan = Math.max(Math.min(3f, full), Math.min(full, viewSpan));
        viewStart = at - frac * viewSpan;
        clampView();
        invalidate();
    }

    public void zoomBy(float factor) {
        zoomAround((pLeft + pRight) / 2f, factor);
    }

    public void resetZoom() {
        viewStart = 0f;
        viewSpan = Math.max(1, pts.size() - 1);
        invalidate();
    }

    private void selectAt(float x) {
        if (pts.isEmpty()) return;
        float plotW = Math.max(1f, pRight - pLeft);
        int idx = Math.round(viewStart + (x - pLeft) / plotW * viewSpan);
        idx = Math.max(0, Math.min(pts.size() - 1, idx));
        selected = idx;
        invalidate();
        if (listener != null) listener.onSelect(selected);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        // The page scrolls up and down as usual, but a zoomed graph keeps the touches that move it sideways
        if (a == MotionEvent.ACTION_DOWN && zoomed() && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (a == MotionEvent.ACTION_POINTER_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        boolean s = scaler.onTouchEvent(e);
        boolean g = gestures.onTouchEvent(e);
        return s || g || super.onTouchEvent(e);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (int) (250 * d));
    }

    private void star(Canvas c, float cx, float cy, float r, int color) {
        Path s = new Path();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 1 ? r * 0.45f : r;
            float x = cx + (float) (rr * Math.cos(a));
            float y = cy + (float) (rr * Math.sin(a));
            if (i == 0) s.moveTo(x, y);
            else s.lineTo(x, y);
        }
        s.close();
        fill.setColor(color);
        c.drawPath(s, fill);
    }

    /** A smooth line through the points that never swings past them (monotone cubic curve). */
    private static Path smooth(float[] x, float[] y, int m) {
        Path p = new Path();
        if (m == 0) return p;
        p.moveTo(x[0], y[0]);
        if (m == 1) return p;
        if (m == 2) {
            p.lineTo(x[1], y[1]);
            return p;
        }
        float[] dx = new float[m - 1];
        float[] sl = new float[m - 1];
        for (int i = 0; i < m - 1; i++) {
            dx[i] = x[i + 1] - x[i];
            sl[i] = dx[i] == 0 ? 0 : (y[i + 1] - y[i]) / dx[i];
        }
        float[] t = new float[m];
        t[0] = sl[0];
        t[m - 1] = sl[m - 2];
        for (int i = 1; i < m - 1; i++) {
            t[i] = sl[i - 1] * sl[i] <= 0 ? 0 : (sl[i - 1] + sl[i]) / 2f;
        }
        for (int i = 0; i < m - 1; i++) {
            if (sl[i] == 0) {
                t[i] = 0;
                t[i + 1] = 0;
            } else {
                float a = t[i] / sl[i];
                float b = t[i + 1] / sl[i];
                float h = a * a + b * b;
                if (h > 9f) {
                    float tau = 3f / (float) Math.sqrt(h);
                    t[i] = tau * a * sl[i];
                    t[i + 1] = tau * b * sl[i];
                }
            }
        }
        for (int i = 0; i < m - 1; i++) {
            float k = dx[i] / 3f;
            p.cubicTo(x[i] + k, y[i] + t[i] * k, x[i + 1] - k, y[i + 1] - t[i + 1] * k, x[i + 1], y[i + 1]);
        }
        return p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = pts.size();
        float w = getWidth();
        float h = getHeight();
        pLeft = 56 * d;
        pRight = w - 14 * d;
        pTop = 14 * d;
        pBottom = h - 26 * d;
        if (n < 2) return;
        float pw = pRight - pLeft;
        float ph = pBottom - pTop;

        // The height of the graph fits the part you are looking at
        double lo = Double.MAX_VALUE;
        double hi = 0;
        for (int i = 0; i < n; i++) {
            if (i < viewStart - 1.01f || i > viewStart + viewSpan + 1.01f) continue;
            WcaStats.Pt p = pts.get(i);
            if (p.s > 0) {
                lo = Math.min(lo, p.s);
                hi = Math.max(hi, p.s);
            }
            if (showAvg && p.a > 0) {
                lo = Math.min(lo, p.a);
                hi = Math.max(hi, p.a);
            }
        }
        if (lo == Double.MAX_VALUE) return;
        if (hi <= lo) {
            hi = lo + 1;
            lo = lo - 1;
        }
        double pad = (hi - lo) * 0.12;
        lo -= pad;
        hi += pad;

        grid.setColor((textColor & 0x00FFFFFF) | 0x26000000);
        label.setColor((textColor & 0x00FFFFFF) | 0xB0000000);
        label.setTextAlign(Paint.Align.RIGHT);
        for (int k = 0; k <= 4; k++) {
            double v = lo + (hi - lo) * k / 4;
            float y = (float) (pTop + (hi - v) / (hi - lo) * ph);
            canvas.drawLine(pLeft, y, pRight, y, grid);
            canvas.drawText(WcaFormat.formatResult(Math.round(v), ev, false), pLeft - 6 * d, y + 4 * d, label);
        }

        // Years under the graph, where the year changes
        label.setTextAlign(Paint.Align.CENTER);
        int lastYear = 0;
        float lastX = -1000f;
        for (int i = 0; i < n; i++) {
            float x = pLeft + (i - viewStart) / viewSpan * pw;
            if (x < pLeft - 1 || x > pRight + 1) continue;
            int yr = WcaStats.year(pts.get(i).id);
            if (yr != 0 && yr != lastYear) {
                lastYear = yr;
                if (x - lastX > 44 * d) {
                    lastX = x;
                    canvas.drawText(String.valueOf(yr), x, h - 8 * d, label);
                }
            }
        }

        canvas.save();
        canvas.clipRect(pLeft - 6 * d, pTop - 8 * d, pRight + 8 * d, pBottom + 6 * d);

        // Lines (only the points that have a value; the curve goes through them smoothly)
        float[] sx = new float[n];
        float[] sy = new float[n];
        float[] ax = new float[n];
        float[] ay = new float[n];
        int sm = 0;
        int am = 0;
        for (int i = 0; i < n; i++) {
            WcaStats.Pt p = pts.get(i);
            float x = pLeft + (i - viewStart) / viewSpan * pw;
            if (p.s > 0) {
                sx[sm] = x;
                sy[sm++] = (float) (pTop + (hi - p.s) / (hi - lo) * ph);
            }
            if (showAvg && p.a > 0) {
                ax[am] = x;
                ay[am++] = (float) (pTop + (hi - p.a) / (hi - lo) * ph);
            }
        }
        if (showAvg) canvas.drawPath(smooth(ax, ay, am), avg);
        canvas.drawPath(smooth(sx, sy, sm), single);

        for (int i = 0; i < n; i++) {
            WcaStats.Pt p = pts.get(i);
            float x = pLeft + (i - viewStart) / viewSpan * pw;
            if (x < pLeft - 12 * d || x > pRight + 12 * d) continue;
            if (p.s > 0) {
                float y = (float) (pTop + (hi - p.s) / (hi - lo) * ph);
                if (p.ns) star(canvas, x, y, 6.5f * d, GREEN);
                else {
                    fill.setColor(GREEN);
                    canvas.drawCircle(x, y, 2.6f * d, fill);
                }
            }
            if (showAvg && p.a > 0) {
                float y = (float) (pTop + (hi - p.a) / (hi - lo) * ph);
                if (p.na) star(canvas, x, y, 5.5f * d, GREY);
                else {
                    fill.setColor(GREY);
                    canvas.drawCircle(x, y, 2.2f * d, fill);
                }
            }
        }

        // The chosen competition: a line down the graph and a ring on its points
        if (selected >= 0 && selected < n) {
            WcaStats.Pt p = pts.get(selected);
            float x = pLeft + (selected - viewStart) / viewSpan * pw;
            cross.setColor((textColor & 0x00FFFFFF) | 0x80000000);
            canvas.drawLine(x, pTop, x, pBottom, cross);
            ring(canvas, x, p.s, hi, lo, ph, GREEN);
            if (showAvg) ring(canvas, x, p.a, hi, lo, ph, GREY);
        }
        canvas.restore();
    }

    private void ring(Canvas canvas, float x, long v, double hi, double lo, float ph, int color) {
        if (v <= 0) return;
        float y = (float) (pTop + (hi - v) / (hi - lo) * ph);
        fill.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y, 6f * d, fill);
        fill.setColor(color);
        canvas.drawCircle(x, y, 4.2f * d, fill);
    }
}
