package com.hatopigeon.cubictimer.wca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The progress graph: a competitor's personal best after each competition, for one event.
 * Lower times are drawn lower, so getting faster makes the line go down. Stars mark new personal bests.
 */
public class WcaProgressChart extends View {
    private static final int GREEN = 0xFF2EA043;
    private static final int GREY = 0xFF8A90A8;

    private final List<WcaStats.Pt> pts = new ArrayList<>();
    private String ev = "333";
    private boolean showAvg = true;
    private int textColor = 0xFF222222;
    private final Paint single = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    public WcaProgressChart(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        single.setStyle(Paint.Style.STROKE);
        single.setColor(GREEN);
        single.setStrokeWidth(2.4f * d);
        single.setStrokeJoin(Paint.Join.ROUND);
        single.setStrokeCap(Paint.Cap.ROUND);
        avg.setStyle(Paint.Style.STROKE);
        avg.setColor(GREY);
        avg.setStrokeWidth(2f * d);
        avg.setPathEffect(new DashPathEffect(new float[]{5f * d, 4f * d}, 0f));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(1f);
        grid.setPathEffect(new DashPathEffect(new float[]{3f * d, 4f * d}, 0f));
        label.setTextSize(11f * d);
        fill.setStyle(Paint.Style.FILL);
    }

    public void setData(List<WcaStats.Pt> points, String event, boolean showAverage, int textCol) {
        pts.clear();
        pts.addAll(points);
        ev = event;
        showAvg = showAverage;
        textColor = textCol;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (int) (230 * d));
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

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = pts.size();
        if (n < 2) return;
        float w = getWidth();
        float h = getHeight();
        float left = 56 * d, right = 12 * d, top = 12 * d, bottom = 26 * d;
        float pw = w - left - right;
        float ph = h - top - bottom;

        double lo = Double.MAX_VALUE;
        double hi = 0;
        for (WcaStats.Pt p : pts) {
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
        double pad = (hi - lo) * 0.08;
        lo -= pad;
        hi += pad;

        grid.setColor((textColor & 0x00FFFFFF) | 0x26000000);
        label.setColor((textColor & 0x00FFFFFF) | 0xA0000000);
        label.setTextAlign(Paint.Align.RIGHT);
        for (int k = 0; k <= 4; k++) {
            double v = lo + (hi - lo) * k / 4;
            float y = (float) (top + (hi - v) / (hi - lo) * ph);
            canvas.drawLine(left, y, w - right, y, grid);
            canvas.drawText(WcaFormat.formatResult(Math.round(v), ev, false), left - 6 * d, y + 4 * d, label);
        }

        // Years under the graph, where the year changes
        label.setTextAlign(Paint.Align.CENTER);
        int lastYear = 0;
        float lastX = -1000f;
        for (int i = 0; i < n; i++) {
            int yr = WcaStats.year(pts.get(i).id);
            float x = left + i * pw / (n - 1);
            if (yr != 0 && yr != lastYear) {
                lastYear = yr;
                if (x - lastX > 44 * d) {
                    lastX = x;
                    canvas.drawText(String.valueOf(yr), x, h - 8 * d, label);
                }
            }
        }

        Path ps = new Path();
        Path pa = new Path();
        boolean startedS = false;
        boolean startedA = false;
        for (int i = 0; i < n; i++) {
            WcaStats.Pt p = pts.get(i);
            float x = left + i * pw / (n - 1);
            if (p.s > 0) {
                float y = (float) (top + (hi - p.s) / (hi - lo) * ph);
                if (!startedS) {
                    ps.moveTo(x, y);
                    startedS = true;
                } else {
                    ps.lineTo(x, y);
                }
            }
            if (showAvg && p.a > 0) {
                float y = (float) (top + (hi - p.a) / (hi - lo) * ph);
                if (!startedA) {
                    pa.moveTo(x, y);
                    startedA = true;
                } else {
                    pa.lineTo(x, y);
                }
            }
        }
        if (showAvg) canvas.drawPath(pa, avg);
        canvas.drawPath(ps, single);

        for (int i = 0; i < n; i++) {
            WcaStats.Pt p = pts.get(i);
            float x = left + i * pw / (n - 1);
            if (p.s > 0) {
                float y = (float) (top + (hi - p.s) / (hi - lo) * ph);
                if (p.ns) star(canvas, x, y, 6 * d, GREEN);
                else {
                    fill.setColor(GREEN);
                    canvas.drawCircle(x, y, 2.5f * d, fill);
                }
            }
            if (showAvg && p.a > 0 && p.na) {
                float y = (float) (top + (hi - p.a) / (hi - lo) * ph);
                star(canvas, x, y, 5 * d, GREY);
            }
        }
        WcaStats.Pt last = pts.get(n - 1);
        if (last.s > 0) {
            float y = (float) (top + (hi - last.s) / (hi - lo) * ph);
            fill.setColor(0xFFFFFFFF);
            canvas.drawCircle(w - right, y, 4.5f * d, fill);
            fill.setColor(GREEN);
            canvas.drawCircle(w - right, y, 3f * d, fill);
        }
    }
}
