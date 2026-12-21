package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import java.util.Locale;

/** LiveSpectrumView 16-346 of the first app. The core supplies the bands, log-power bins and peak.
 * The band labels show the first app's values when there is no saved baseline. */
final class LiveSpectrumView extends View {
    static final int MODE_BANDS_512 = 0;
    static final int MODE_FFT = 1;
    static final int MODE_CHIP_8 = 2;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path fftPath = new Path();
    private final Path fftFill = new Path();

    private int mode = MODE_BANDS_512;
    private LiveWindow snap;
    private boolean connected;

    LiveSpectrumView(Context context) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    private static int bandColor(int idx) {
        switch (idx) {
            case 0: return Ui.SLATE_BLUE; // Delta
            case 1: return Ui.VIOLET;     // Theta
            case 2: return Ui.SAGE;       // Low Alpha
            case 3: return Ui.TEAL;       // High Alpha
            case 4: return Ui.GOLD;       // Low Beta
            case 5: return Ui.AMBER;      // High Beta
            case 6: return Ui.TERRACOTTA; // Low Gamma
            default: return Ui.IS_LIGHT ? 0xff943b3b : 0xffb85c5c; // EMG / Mid Gamma
        }
    }

    void setMode(int newMode) {
        if (this.mode != newMode) {
            this.mode = newMode;
            invalidate();
        }
    }

    void update(LiveWindow snapshot, boolean isConnected) {
        this.snap = snapshot;
        this.connected = isConnected;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;

        fill.setShader(null);
        fill.setColor(Ui.CARD_INNER);
        canvas.drawRoundRect(0, 0, w, h, 12f * d, 12f * d, fill);
        stroke.setColor(Ui.BORDER);
        stroke.setStrokeWidth(1f * d);
        canvas.drawRoundRect(0.5f * d, 0.5f * d, w - 0.5f * d, h - 0.5f * d, 12f * d, 12f * d, stroke);

        if (!connected || snap == null) {
            drawEmpty(canvas, w, h, d, Texts.SPEC_CONNECT.toString());
            return;
        }
        if (mode == MODE_BANDS_512) {
            drawBands512(canvas, w, h, d);
        } else if (mode == MODE_FFT) {
            drawFft(canvas, w, h, d);
        } else {
            drawChip8(canvas, w, h, d);
        }
    }

    private void drawEmpty(Canvas canvas, float w, float h, float d, String msg) {
        text.setColor(Ui.DIM);
        text.setTextSize(12f * d);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(msg, w / 2f, h / 2f + 4f * d, text);
    }

    private void drawGradientBar(Canvas canvas, float left, float top, float right, float bottom, int col, float d) {
        fill.setShader(new LinearGradient(0, top, 0, bottom,
            col, Theme.withAlpha(col, Ui.IS_LIGHT ? 150 : 120), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(left, top, right, bottom, 4.5f * d, 4.5f * d, fill);
        fill.setShader(null);
        // Crisp luminous top cap
        stroke.setColor(col);
        stroke.setStrokeWidth(1.5f * d);
        canvas.drawLine(left + 2f * d, top + 0.8f * d, right - 2f * d, top + 0.8f * d, stroke);
    }

    private void drawBands512(Canvas canvas, float w, float h, float d) {
        if (!snap.spectrum.valid) {
            drawEmpty(canvas, w, h, d, Texts.SPEC_WAIT[0].toString());
            return;
        }
        String[] hzSub = {"1-4", "4-8", "8-10", "10-13", "13-20", "20-30", "30-45", "52+"};
        double[] shares = snap.bands;
        double maxV = 0.35;
        for (int i = 1; i <= 6; i++) if (shares[i] > maxV) maxV = shares[i];

        float padL = 10f * d, padR = 10f * d, padT = 32f * d, padB = 34f * d;
        float plotW = w - padL - padR;
        float plotH = Math.max(24f * d, h - padT - padB);
        float slotW = plotW / 8f;
        float barW = Math.max(8f * d, slotW * 0.58f);

        // Subtle horizontal guides
        stroke.setColor(Ui.GRID);
        stroke.setStrokeWidth(1f * d);
        canvas.drawLine(padL, padT + plotH * 0.5f, w - padR, padT + plotH * 0.5f, stroke);
        canvas.drawLine(padL, padT + plotH, w - padR, padT + plotH, stroke);

        for (int i = 0; i < 8; i++) {
            float cx = padL + slotW * (i + 0.5f);
            double norm = (i == 0 || i == 7) ? Math.min(1.0, shares[i] / 0.85) : Math.min(1.0, shares[i] / (maxV * 1.12));
            float bh = Math.max(3.5f * d, (float) norm * plotH);
            float top = padT + plotH - bh;
            drawGradientBar(canvas, cx - barW / 2f, top, cx + barW / 2f, padT + plotH, bandColor(i), d);

            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(9f * d);
            text.setColor(Ui.TEXT);
            String value = i == 7 ? String.format(Locale.ROOT, "%.2f", shares[i]) : Math.round(shares[i] * 100) + "%";
            canvas.drawText(value, cx, Math.max(14f * d, top - 4.5f * d), text);

            // Bottom labels
            text.setTextSize(9.5f * d);
            text.setColor(Ui.TEXT);
            canvas.drawText(Texts.LIVE_BANDS[i].toString(), cx, padT + plotH + 13f * d, text);
            text.setTextSize(8f * d);
            text.setColor(Ui.DIM);
            canvas.drawText(hzSub[i], cx, padT + plotH + 24f * d, text);
        }
    }

    private void drawFft(Canvas canvas, float w, float h, float d) {
        if (!snap.spectrum.valid || snap.fft == null || snap.fft.length < 45) {
            drawEmpty(canvas, w, h, d, Texts.SPEC_WAIT[1].toString());
            return;
        }
        float[] psd = snap.fft;
        float padL = 28f * d, padR = 10f * d, padT = 22f * d, padB = 26f * d;
        float plotW = Math.max(1f, w - padL - padR);
        float plotH = Math.max(24f * d, h - padT - padB);

        // Auto-fit Y scale to observed 4..45 Hz EEG power so forehead 1..3 Hz Delta never flattens the EEG curve
        float min4to45 = 0f, max4to45 = 0f;
        for (int i = 3; i < 45; i++) {
            if (i == 3 || psd[i] < min4to45) min4to45 = psd[i];
            if (i == 3 || psd[i] > max4to45) max4to45 = psd[i];
        }
        float loDb = Math.max(-22f, Math.min(-6f, (float) Math.floor((min4to45 - 2f) / 2f) * 2f));
        float hiDb = Math.max(loDb + 14f, Math.min(22f, (float) Math.ceil((max4to45 + 3f) / 2f) * 2f));
        float spanDb = Math.max(12f, hiDb - loDb);

        int zAlpha = Ui.IS_LIGHT ? 28 : 34;
        int[][] zones = {
            {4, 8, Theme.withAlpha(Ui.VIOLET, zAlpha)},
            {8, 13, Theme.withAlpha(Ui.SAGE, zAlpha + 6)},
            {13, 20, Theme.withAlpha(Ui.GOLD, zAlpha)},
            {20, 30, Theme.withAlpha(Ui.AMBER, zAlpha)},
            {30, 45, Theme.withAlpha(Ui.TERRACOTTA, zAlpha - 6)}
        };
        fill.setShader(null);
        for (int[] z : zones) {
            float x0 = padL + ((z[0] - 1f) / 44f) * plotW;
            float x1 = padL + ((z[1] - 1f) / 44f) * plotW;
            fill.setColor(z[2]);
            canvas.drawRect(x0, padT, x1, padT + plotH, fill);
        }

        // Subtle horizontal dB guides + left-edge dB ticks
        stroke.setColor(Ui.GRID);
        stroke.setStrokeWidth(1f * d);
        float yZero = padT + plotH - Math.max(0f, Math.min(1f, (0f - loDb) / spanDb)) * plotH;
        canvas.drawLine(padL, yZero, w - padR, yZero, stroke);
        canvas.drawLine(padL, padT, w - padR, padT, stroke);
        canvas.drawLine(padL, padT + plotH, w - padR, padT + plotH, stroke);

        text.setTextSize(8f * d);
        text.setColor(Ui.DIM);
        text.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.format(Locale.ROOT, "%+.0f", hiDb), padL - 4f * d, padT + 7f * d, text);
        canvas.drawText("0dB", padL - 4f * d, Math.max(padT + 16f * d, Math.min(padT + plotH - 6f * d, yZero + 3f * d)), text);
        canvas.drawText(String.format(Locale.ROOT, "%.0f", loDb), padL - 4f * d, padT + plotH, text);

        // Build smooth FFT path over the auto-fitted 4..45 Hz range (clipping extreme 1..3 Hz Delta cleanly)
        fftPath.reset();
        fftFill.reset();
        for (int i = 0; i < 45; i++) {
            float x = padL + (i / 44f) * plotW;
            float norm = Math.max(0f, Math.min(1f, (psd[i] - loDb) / spanDb));
            float y = padT + plotH - norm * plotH;
            if (i == 0) {
                fftPath.moveTo(x, y);
                fftFill.moveTo(x, padT + plotH);
                fftFill.lineTo(x, y);
            } else {
                fftPath.lineTo(x, y);
                fftFill.lineTo(x, y);
            }
        }
        fftFill.lineTo(padL + plotW, padT + plotH);
        fftFill.close();

        fill.setShader(new LinearGradient(0, padT, 0, padT + plotH,
            Theme.withAlpha(Ui.GOLD, Ui.IS_LIGHT ? 70 : 88),
            Theme.withAlpha(Ui.GOLD, 4),
            Shader.TileMode.CLAMP));
        canvas.drawPath(fftFill, fill);
        fill.setShader(null);

        stroke.setColor(Ui.GOLD);
        stroke.setStrokeWidth(2.2f * d);
        canvas.drawPath(fftPath, stroke);

        // IAF peak vertical marker
        if (!Double.isNaN(snap.spectrum.iafHz) && snap.spectrum.iafHz >= 7.5 && snap.spectrum.iafHz <= 13.5) {
            float xIaf = padL + (float) ((snap.spectrum.iafHz - 1.0) / 44.0) * plotW;
            stroke.setColor(Ui.SAGE);
            stroke.setStrokeWidth(1.6f * d);
            canvas.drawLine(xIaf, padT, xIaf, padT + plotH, stroke);
            text.setColor(Ui.SAGE);
            text.setTextSize(9.5f * d);
            text.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(String.format(Locale.ROOT, "IAF %.1f Hz", snap.spectrum.iafHz),
                Math.min(w - padR - 54f * d, xIaf + 4f * d), padT + 11f * d, text);
        }

        // Zone header labels & Hz axis ticks
        text.setTextSize(8.5f * d);
        text.setColor(Ui.MUTED);
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("θ", padL + (5f / 44f) * plotW, 13f * d, text);
        canvas.drawText("α", padL + (9.5f / 44f) * plotW, 13f * d, text);
        canvas.drawText("Lβ", padL + (15.5f / 44f) * plotW, 13f * d, text);
        canvas.drawText("Hβ", padL + (24f / 44f) * plotW, 13f * d, text);
        canvas.drawText("γ", padL + (36.5f / 44f) * plotW, 13f * d, text);

        int[] ticks = {1, 4, 8, 13, 20, 30, 45};
        text.setColor(Ui.DIM);
        for (int t : ticks) {
            float tx = padL + ((t - 1f) / 44f) * plotW;
            canvas.drawText(t + "Hz", Math.max(padL + 10f * d, Math.min(w - padR - 10f * d, tx)), padT + plotH + 15f * d, text);
        }
    }

    private void drawChip8(Canvas canvas, float w, float h, float d) {
        if (snap.second.bands == null || snap.second.bands.length < 8) {
            drawEmpty(canvas, w, h, d, Texts.SPEC_WAIT[2].toString());
            return;
        }
        String[] labels = {"Δ", "Θ", "χ.Α", "υ.Α", "χ.Β", "υ.Β", "χ.Γ", "μ.Γ"};
        double[] logs = new double[8];
        double maxL = 4.0;
        for (int i = 0; i < 8; i++) {
            logs[i] = Math.log10(Math.max(1, snap.second.bands[i]));
            if (logs[i] > maxL) maxL = logs[i];
        }
        float padL = 10f * d, padR = 10f * d, padT = 22f * d, padB = 28f * d;
        float plotW = w - padL - padR;
        float plotH = Math.max(24f * d, h - padT - padB);
        float slotW = plotW / 8f;
        float barW = Math.max(8f * d, slotW * 0.58f);

        for (int i = 0; i < 8; i++) {
            float cx = padL + slotW * (i + 0.5f);
            float norm = (float) Math.max(0.05, Math.min(1.0, logs[i] / Math.max(6.2, maxL)));
            float bh = norm * plotH;
            float top = padT + plotH - bh;
            drawGradientBar(canvas, cx - barW / 2f, top, cx + barW / 2f, padT + plotH, bandColor(i), d);

            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(8.5f * d);
            text.setColor(Ui.MUTED);
            canvas.drawText(compact(snap.second.bands[i]), cx, Math.max(12f * d, top - 4f * d), text);

            text.setTextSize(10f * d);
            text.setColor(Ui.TEXT);
            canvas.drawText(labels[i], cx, padT + plotH + 15f * d, text);
        }
    }

    private static String compact(int v) {
        if (v >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", v / 1_000_000.0);
        if (v >= 1_000) return String.format(Locale.ROOT, "%dk", Math.round(v / 1_000.0));
        return String.valueOf(v);
    }
}
