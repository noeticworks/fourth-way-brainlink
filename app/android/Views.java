package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import java.util.List;
import java.util.Map;

/**
 * The views drawn by hand. The mark, the waveform and the timer ring are the first app's (its
 * LogoView, WaveformView and TimerRingView of v0.13.10), drawn in the colours of the active skin;
 * what changed is named at each. The strip of states over time is v2's own.
 */
final class Views {
    static Paint paint(int colour, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        p.setStyle(width > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        p.setStrokeWidth(width);
        return p;
    }

    /**
     * Jewel-like Enneagram emblem: subtle ambient radial halo, outer ring,
     * Law of Seven hexad (1-4-2-8-5-7), Law of Three triangle (9-3-6), and nine points.
     */
    static final class Logo extends View {
        private static final int[] HEXAD = {1, 4, 2, 8, 5, 7};
        private static final int[] TRIANGLE = {9, 3, 6};

        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Logo(Context context) {
            super(context);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        private static float px(float cx, float r, int point) {
            return cx + r * (float) Math.cos(Math.toRadians(-90 + (point % 9) * 40));
        }

        private static float py(float cy, float r, int point) {
            return cy + r * (float) Math.sin(Math.toRadians(-90 + (point % 9) * 40));
        }

        private void polygon(float cx, float cy, float r, int[] points) {
            path.reset();
            for (int i = 0; i < points.length; i++) {
                float x = px(cx, r, points[i]), y = py(cy, r, points[i]);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            if (size <= 0) return;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float firm = size * 0.048f;
            float r = size / 2f - firm * 1.4f;

            // Soft ambient radial halo
            halo.setShader(new RadialGradient(cx, cy, size * 0.5f,
                Theme.withAlpha(Ui.GOLD, Ui.IS_LIGHT ? 34 : 46),
                Theme.withAlpha(Ui.GOLD, 0),
                Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, size * 0.5f, halo);

            // Outer ring
            stroke.setColor(Ui.GOLD);
            stroke.setAlpha(235);
            stroke.setStrokeWidth(firm);
            canvas.drawCircle(cx, cy, r, stroke);

            // Law of Seven hexad (1-4-2-8-5-7)
            stroke.setColor(Ui.GOLD_DIM);
            stroke.setAlpha(210);
            stroke.setStrokeWidth(firm * 0.72f);
            polygon(cx, cy, r, HEXAD);
            canvas.drawPath(path, stroke);

            // Law of Three triangle (9-3-6)
            stroke.setColor(Ui.GOLD);
            stroke.setAlpha(255);
            stroke.setStrokeWidth(firm * 1.02f);
            polygon(cx, cy, r, TRIANGLE);
            canvas.drawPath(path, stroke);

            // Nine perimeter points (apex 9 slightly crowned)
            for (int point = 1; point <= 9; point++) {
                boolean triad = (point == 9 || point == 3 || point == 6);
                fill.setColor(triad ? Ui.GOLD_BRIGHT : Ui.GOLD);
                float dotR = point == 9 ? (firm * 1.32f) : (triad ? firm * 1.12f : firm * 0.96f);
                canvas.drawCircle(px(cx, r, point), py(cy, r, point), dotR, fill);
            }
        }
    }

    /**
     * Skin-aware studio 512 Hz EEG oscilloscope with subtle graticule, optical phosphor under-glow,
     * and floating contact pill badge (WaveformView 40-129). Live supplies the last 256 samples.
     */
    static final class Wave extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tracePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        private short[] samples;
        private int poorSignal = -1;
        private boolean connected;

        Wave(Context context) {
            super(context);
            borderPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeCap(Paint.Cap.ROUND);
            glowPaint.setStrokeJoin(Paint.Join.ROUND);
            tracePaint.setStyle(Paint.Style.STROKE);
            tracePaint.setStrokeCap(Paint.Cap.ROUND);
            tracePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        void show(short[] latest, int poorSignal, boolean connected) {
            this.connected = connected;
            samples = latest;
            this.poorSignal = poorSignal;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float d = getResources().getDisplayMetrics().density;

            float r = 12f * d;
            bgPaint.setShader(new LinearGradient(0, 0, 0, h, Ui.CARD_INNER, Ui.BG, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, w, h, r, r, bgPaint);
            bgPaint.setShader(null);

            borderPaint.setColor(Ui.BORDER);
            borderPaint.setStrokeWidth(1f * d);
            canvas.drawRoundRect(0.5f * d, 0.5f * d, w - 0.5f * d, h - 0.5f * d, r, r, borderPaint);

            // Oscilloscope graticule: horizontal quartiles + subtle vertical divisions
            float midY = h / 2f;
            gridPaint.setStrokeWidth(1f * d);
            gridPaint.setColor(Ui.GRID);
            canvas.drawLine(8f * d, midY, w - 8f * d, midY, gridPaint);
            gridPaint.setColor(Theme.withAlpha(Ui.GRID, 150));
            canvas.drawLine(8f * d, h * 0.25f, w - 8f * d, h * 0.25f, gridPaint);
            canvas.drawLine(8f * d, h * 0.75f, w - 8f * d, h * 0.75f, gridPaint);
            for (int v = 1; v <= 3; v++) {
                float vx = (w * v) / 4f;
                canvas.drawLine(vx, 8f * d, vx, h - 8f * d, gridPaint);
            }

            if (samples == null || samples.length < 4) {
                textPaint.setTextSize(12f * d);
                textPaint.setColor(Ui.MUTED);
                textPaint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText((connected ? Texts.WAVE_WAITING : Texts.WAVE_CONNECT).toString(), w / 2f, midY + textPaint.getTextSize() * 0.35f, textPaint);
                return;
            }

            // Auto-scale with floor of 300 so flat noise doesn't look huge
            int maxAbs = 300;
            for (short v : samples) {
                int av = Math.abs(v);
                if (av > maxAbs) maxAbs = av;
            }
            maxAbs = Math.min(maxAbs, 4000);

            int traceCol = poorSignal == 0 ? Ui.GOLD : poorSignal == 200 ? Ui.TERRACOTTA : Ui.MUTED;
            path.reset();
            float padX = 10f * d;
            float usableW = Math.max(1f, w - 2 * padX);
            float scaleY = (h * 0.41f) / maxAbs;
            for (int i = 0; i < samples.length; i++) {
                float x = padX + (usableW * i) / (samples.length - 1);
                float clamped = Math.max(-maxAbs, Math.min(maxAbs, samples[i]));
                float y = midY - clamped * scaleY;
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }

            // Optical phosphor under-glow + crisp primary trace
            glowPaint.setColor(Theme.withAlpha(traceCol, Ui.IS_LIGHT ? 38 : 54));
            glowPaint.setStrokeWidth(5.5f * d);
            canvas.drawPath(path, glowPaint);

            tracePaint.setColor(traceCol);
            tracePaint.setStrokeWidth(2.1f * d);
            canvas.drawPath(path, tracePaint);

            // Floating pill status badge in top-left corner
            int badgeCol = poorSignal == 0 ? Ui.SAGE : poorSignal < 0 ? Ui.MUTED : Ui.TERRACOTTA;   // no contact value yet is not a warning
            String badge = poorSignal == 0 ? Texts.BADGE_CLEAN.toString()
                : poorSignal >= 0 ? (Texts.BADGE_CONTACT.toString() + poorSignal + "/200")
                : Texts.BADGE_STREAM.toString();
            textPaint.setTextSize(10.5f * d);
            textPaint.setTextAlign(Paint.Align.LEFT);
            float tw = textPaint.measureText(badge);
            float bx = 9f * d, by = 8f * d, bh = 20f * d, bw = tw + 14f * d;
            pillPaint.setColor(Theme.withAlpha(Ui.SURFACE, Ui.IS_LIGHT ? 225 : 210));
            canvas.drawRoundRect(bx, by, bx + bw, by + bh, bh / 2f, bh / 2f, pillPaint);
            borderPaint.setColor(Theme.withAlpha(badgeCol, 110));
            canvas.drawRoundRect(bx, by, bx + bw, by + bh, bh / 2f, bh / 2f, borderPaint);
            textPaint.setColor(badgeCol);
            canvas.drawText(badge, bx + 7f * d, by + 13.8f * d, textPaint);
        }
    }

    /**
     * Horological / contemplative dial for active sittings, the reference and all-day monitoring.
     * Renders a fine 9-point Enneagram octave ring, smooth progress arc with a luminous leading bead,
     * centered tabular clock, and subtle phase label. Changed from the first app: no accent of its own.
     */
    static final class Ring extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcBounds = new RectF();

        private String topLabel = "";
        private String clockText = "00:00";
        private String subText = "";
        private float progress = 0f; // 0..1
        private boolean openEnded = false;

        Ring(Context context) {
            super(context);
            trackPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);
            beadPaint.setStyle(Paint.Style.FILL);

            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            labelPaint.setLetterSpacing(0.14f);

            clockPaint.setTextAlign(Paint.Align.CENTER);
            clockPaint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            clockPaint.setFontFeatureSettings("tnum");

            subPaint.setTextAlign(Paint.Align.CENTER);
        }

        private int accent = Ui.GOLD;   // TimerRingView 54-61: the day and the Research phases use their own colours.

        void show(String topLabel, String clockText, String subText, float progress0to1, boolean openEnded, int accent) {
            this.topLabel = topLabel == null ? "" : topLabel;
            this.clockText = clockText == null ? "00:00" : clockText;
            this.subText = subText == null ? "" : subText;
            this.progress = Math.max(0f, Math.min(1f, progress0to1));
            this.openEnded = openEnded;
            this.accent = accent;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float d = getResources().getDisplayMetrics().density;
            float cx = w / 2f, cy = h / 2f;
            float radius = Math.min(w, h) * 0.43f;

            // Subtle inner dial face
            beadPaint.setColor(Theme.withAlpha(Ui.CARD_INNER, Ui.IS_LIGHT ? 190 : 150));
            canvas.drawCircle(cx, cy, radius - 4f * d, beadPaint);

            // Outer track ring
            trackPaint.setStrokeWidth(3.2f * d);
            trackPaint.setColor(Ui.BORDER);
            canvas.drawCircle(cx, cy, radius, trackPaint);

            // 9 subtle Enneagram octave ticks around perimeter (9 at top, 3 and 6 accented)
            for (int pt = 0; pt < 9; pt++) {
                double rad = Math.toRadians(-90.0 + pt * 40.0);
                boolean triad = (pt == 0 || pt == 3 || pt == 6);
                float rOuter = radius + (triad ? 5.5f * d : 4.0f * d);
                float rInner = radius + 2.0f * d;
                tickPaint.setStrokeWidth((triad ? 1.8f : 1.1f) * d);
                tickPaint.setColor(triad ? Ui.GOLD_DIM : Ui.DIM);
                canvas.drawLine(
                    cx + (float) Math.cos(rad) * rInner,
                    cy + (float) Math.sin(rad) * rInner,
                    cx + (float) Math.cos(rad) * rOuter,
                    cy + (float) Math.sin(rad) * rOuter,
                    tickPaint
                );
            }

            // Progress arc (or orbital 60-second sweep when open-ended)
            arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
            float sweep = openEnded ? Math.max(18f, progress * 360f) : (progress * 360f);
            if (sweep > 0.5f) {
                glowPaint.setStrokeWidth(8.5f * d);
                glowPaint.setColor(Theme.withAlpha(accent, Ui.IS_LIGHT ? 36 : 52));
                canvas.drawArc(arcBounds, -90f, sweep, false, glowPaint);

                arcPaint.setStrokeWidth(3.6f * d);
                arcPaint.setColor(accent);
                canvas.drawArc(arcBounds, -90f, sweep, false, arcPaint);

                // Luminous leading bead
                double tipRad = Math.toRadians(-90.0 + sweep);
                float bx = cx + (float) Math.cos(tipRad) * radius;
                float by = cy + (float) Math.sin(tipRad) * radius;
                beadPaint.setColor(Theme.withAlpha(accent, 75));
                canvas.drawCircle(bx, by, 6.2f * d, beadPaint);
                beadPaint.setColor(accent);
                canvas.drawCircle(bx, by, 3.6f * d, beadPaint);
            }

            // Top small-caps label
            if (!topLabel.isEmpty()) {
                labelPaint.setTextSize(9.5f * d);
                labelPaint.setColor(Ui.MUTED);
                canvas.drawText(topLabel, cx, cy - radius * 0.36f, labelPaint);
            }

            // Main focal clock (auto-sized slightly if H:MM:SS)
            boolean longClock = clockText.length() > 5;
            clockPaint.setTextSize((longClock ? 30f : 36f) * d);
            clockPaint.setColor(accent);
            Paint.FontMetrics fm = clockPaint.getFontMetrics();
            float clockBaseline = cy - (fm.ascent + fm.descent) * 0.5f + 2f * d;
            canvas.drawText(clockText, cx, clockBaseline, clockPaint);

            // Bottom subtle secondary readout
            if (!subText.isEmpty()) {
                subPaint.setTextSize(11f * d);
                subPaint.setColor(Ui.MUTED);
                canvas.drawText(subText, cx, cy + radius * 0.48f, subPaint);
            }
        }
    }

    /** The states of a recording over its time, one coloured piece per stretch, as on the PC's page. */
    static void phaseBand(Canvas canvas, float left, float top, float right, float bottom, String state,
                          int opacity, Paint fill, Paint outline) {
        int color = Ui.phaseColor(state);
        boolean empty = History.phaseTone(state) == History.Tone.BORDER;
        Paint paint = empty ? outline : fill;
        paint.setColor(empty ? color : Theme.withAlpha(color,opacity));
        canvas.drawRect(left,top,right,bottom,paint);
    }

    static final class Strip extends View {
        private final Paint fill = paint(0, 0), outline = paint(Ui.BORDER, 1f);
        private List<?> phases;
        private long total = 1;

        Strip(Context context) { super(context); }

        void show(Map<String, Object> summary) {
            Object list = summary.get("phases");
            phases = list instanceof List ? (List<?>) list : null;
            total = Math.max(1L, Json.lng(summary, "durationMs", 1L));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (phases == null) return;
            float w = getWidth(), h = getHeight();
            for (Object item : phases) {
                if (!(item instanceof Map)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> phase = (Map<String, Object>) item;
                float left = w * Json.lng(phase, "startMs", 0L) / total, right = Math.max(left + 1, w * Json.lng(phase, "endMs", 0L) / total - 1);
                String state = Json.str(phase, "state", "");
                phaseBand(canvas,left,0.5f,right,h-0.5f,state,255,fill,outline);
            }
        }
    }

    private Views() { }
}
