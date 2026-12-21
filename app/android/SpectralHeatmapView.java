package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import java.util.List;

/**
 * Skin-aware 6-row Time-Frequency Spectral Heatmap (Spectrogram) across a recorded session:
 * High Beta, Low Beta, High Alpha, Low Alpha, Theta (all in +/- dB vs baseline) + Forehead EMG.
 * Synced with MultiChannelChartView's touch crosshair cursor, adapting neutral base colors cleanly
 * on both light (Parchment / Alabaster) and dark skins.
 */
// SpectralHeatmapView 109-235: the same six rows and colour scales as the first app.
final class SpectralHeatmapView extends SessionChart {
    SpectralHeatmapView(Context context, ChartCursor cursor) { super(context, cursor, 54, 10); }

    @Override protected void onDraw(Canvas canvas) {
        surface(canvas);
        String[] rows = {
            Texts.H_BETA.toString(),
            Texts.L_BETA.toString(),
            Texts.H_ALPHA.toString(),
            Texts.L_ALPHA.toString(),
            Texts.THETA.toString(),
            "EMG"
        };

        float w = getWidth(), h = getHeight(), labelW = left, padR = right, padT = 18f * d, padB = 22f * d;
        float plotW = Math.max(1f, w - labelW - padR);
        float plotH = Math.max(36f * d, h - padT - padB);
        float rowH = plotH / rows.length;
        long vStart = cursor.start;
        long vDur = Math.max(1, cursor.end - cursor.start);
        long vEnd = vStart + vDur;
        List<Windows.Window> wins = report.windows;

        // Top color scale legend
        text.setTextSize(8.5f * d);
        text.setColor(Ui.DIM);
        text.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(Texts.HEATMAP_LEGEND.toString(), 10f * d, 12f * d, text);

        // Draw cells (clipped to active view range)
        for (int r = 0; r < rows.length; r++) {
            float y0 = padT + r * rowH;
            float y1 = y0 + rowH - 1.5f * d;
            text.setTextSize(9.5f * d);
            text.setColor(r == 5 ? Ui.TERRACOTTA : Ui.MUTED);
            text.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(rows[r], labelW - 6f * d, y0 + rowH * 0.68f, text);

            for (Windows.Window wm : wins) {
                if (wm.endMs < vStart || wm.startMs > vEnd) continue;
                float x0 = x(wm.startMs);
                float x1 = x(wm.endMs);
                if (x1 <= x0) x1 = x0 + 1f;
                int col;
                if (Windows.NO_SIGNAL.equals(wm.state)) {
                    col = Ui.ELEVATED;
                } else if (r == 5) {
                    col = emgColor(wm.emgRatio);
                } else {
                    double db = r == 0 ? wm.dHighBetaDb
                        : r == 1 ? wm.dLowBetaDb
                        : r == 2 ? wm.dHighAlphaDb
                        : r == 3 ? wm.dLowAlphaDb : wm.dThetaDb;
                    col = dbColor(db);
                }
                fill.setColor(col);
                canvas.drawRect(x0, y0, x1 + 0.5f, y1, fill);
            }
        }

        // Synced cursor vertical line
        if (cursor.selected >= 0 && cursor.selected < wins.size()) {
            Windows.Window wm = wins.get(cursor.selected);
            float midMs = 0.5f * (wm.startMs + wm.endMs);
            if (midMs >= vStart && midMs <= vEnd) {
                float cx = labelW + plotW * Math.max(0f, Math.min(1f, (midMs - vStart) / (float) vDur));
                line.setColor(Ui.CROSSHAIR);
                line.setStrokeWidth(1.4f * d);
                canvas.drawLine(cx, padT, cx, padT + plotH, line);
            }
        }

        times(canvas);
    }

    private static int dbColor(double db) {
        int neutral = Ui.ELEVATED;
        if (Double.isNaN(db)) return neutral;
        float t = (float) Math.max(-5.0, Math.min(5.0, db)) / 5.0f; // -1..+1
        if (t < 0f) {
            return lerpColor(neutral, Ui.SLATE_BLUE, -t);
        } else if (t < 0.5f) {
            return lerpColor(neutral, Ui.AMBER, t * 2f);
        } else {
            return lerpColor(Ui.AMBER, Ui.TERRACOTTA, (t - 0.5f) * 2f);
        }
    }

    private static int emgColor(double emgRatio) {
        int calmBase = Ui.SAGE_TINT;
        if (Double.isNaN(emgRatio)) return Ui.ELEVATED;
        float t = (float) Math.max(0.0, Math.min(1.0, (emgRatio - 0.12) / 0.85));
        if (t < 0.5f) return lerpColor(calmBase, Ui.AMBER, t * 2f);
        return lerpColor(Ui.AMBER, Ui.TERRACOTTA, (t - 0.5f) * 2f);
    }

    private static int lerpColor(int c0, int c1, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
        int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
        int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
        return Color.rgb(r, g, b);
    }
}
