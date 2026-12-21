package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.*;
import java.util.EnumSet;
import java.util.function.IntSupplier;
import java.util.function.ToDoubleFunction;

/** MultiChannelChartView 18-484. Scales here map the core's values to pixels. */
final class MultiChannelChartView extends SessionChart {
    enum Scale {
        DB(-6, 6), CHIP(0, 100), MUSCLE(0, 1.2), RATIO(0, 3.5), TILT(-0.8, 0.8), BLINKS(0, 8), MOTION_RATE(0, 18);
        final double min, max;
        Scale(double min, double max) { this.min = min; this.max = max; }
    }

    enum Channel {
        THETA(Texts.THETA_DB, Scale.DB, w -> w.dThetaDb, () -> Ui.VIOLET),
        LOW_ALPHA(Texts.LOW_ALPHA_DB, Scale.DB, w -> w.dLowAlphaDb, () -> Ui.SAGE),
        HIGH_ALPHA(Texts.HIGH_ALPHA_DB, Scale.DB, w -> w.dHighAlphaDb, () -> Ui.TEAL),
        LOW_BETA(Texts.LOW_BETA_DB, Scale.DB, w -> w.dLowBetaDb, () -> Ui.GOLD),
        HIGH_BETA(Texts.HIGH_BETA_DB, Scale.DB, w -> w.dHighBetaDb, () -> Ui.TERRACOTTA),
        ALPHA_THETA(Texts.CHANNEL_ALPHA_THETA, Scale.RATIO, w -> w.alphaTheta, () -> Ui.IS_LIGHT ? 0xff2d8242 : 0xff8fd175),
        BETA_ALPHA(Texts.CHANNEL_BETA_ALPHA, Scale.RATIO, w -> w.betaAlpha, () -> Ui.AMBER),
        SLOPE(Texts.TILT_CHANNEL, Scale.TILT, w -> w.dSlope, () -> Ui.IS_LIGHT ? 0xff3b689e : 0xff88a8d4),
        EMG(Texts.EMG_CHANNEL, Scale.MUSCLE, w -> w.emgRatio, () -> Ui.IS_LIGHT ? 0xffbf3939 : 0xffe06666),
        EYES(Texts.EYES_10S, Scale.BLINKS, w -> w.slowEvents10s, () -> Ui.SLATE_BLUE),
        MOTION(Texts.MOTION, Scale.MOTION_RATE, w -> w.headMotion, () -> Ui.MUTED),
        ATT(Texts.ATTENTION_CHART, Scale.CHIP, w -> w.attentionMean, () -> Ui.IS_LIGHT ? 0xffa67418 : 0xffe8c26b),
        MED(Texts.MEDITATION_CHART, Scale.CHIP, w -> w.meditationMean, () -> Ui.IS_LIGHT ? 0xff1c827a : 0xff66c2b8);
        final Texts.T label;
        final Scale scale;
        final ToDoubleFunction<Windows.Window> value;
        final IntSupplier color;
        Channel(Texts.T label, Scale scale, ToDoubleFunction<Windows.Window> value, IntSupplier color) {
            this.label = label;
            this.scale = scale;
            this.value = value;
            this.color = color;
        }
        float height(Windows.Window w) {
            double v = (value.applyAsDouble(w) - scale.min) / (scale.max - scale.min);
            return (float) Math.max(0, Math.min(1, v));
        }
    }

    final EnumSet<Channel> enabled = EnumSet.of(Channel.LOW_ALPHA, Channel.HIGH_ALPHA, Channel.HIGH_BETA, Channel.EMG);
    private final Path path = new Path();
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Review review;

    MultiChannelChartView(Context context, ChartCursor cursor, Review review) {
        super(context, cursor, 34, 12);
        this.review = review;
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        dash.setStyle(Paint.Style.STROKE);
        dash.setPathEffect(new DashPathEffect(new float[]{4 * d, 4 * d}, 0));
    }

    @Override protected void onDraw(Canvas c) {
        surface(c);
        float top = 20 * d, clean = getHeight() - 31 * d;
        boolean rated = review.hasMarkedSegments();
        float rating = clean - 12 * d, bottom = (rated ? rating : clean) - 4 * d, height = bottom - top;
        long from = cursor.start, to = cursor.end;
        c.save();
        c.clipRect(left, top, getWidth() - right, clean + 6 * d);
        for (Summary.Phase phase : report.phases)
            rect(c, phase.startMs, phase.endMs, top, bottom, phaseBg(phase.state));
        dash.setColor(Ui.BORDER);
        dash.setStrokeWidth(d);
        c.drawLine(left, top + height / 2, getWidth() - right, top + height / 2, dash);
        line.setColor(Ui.GRID);
        line.setStrokeWidth(.8f * d);
        for (float fraction : new float[]{.25f, .75f})
            c.drawLine(left, top + fraction * height, getWidth() - right, top + fraction * height, line);
        for (Recording.Mark mark : report.activities) {
            if (mark.atMs < from || mark.atMs > to) continue;
            float at = x(mark.atMs);
            dash.setColor(Theme.withAlpha(Ui.SLATE_BLUE, 150));
            dash.setStrokeWidth(1.2f * d);
            c.drawLine(at, top, at, bottom, dash);
            String name = Texts.activity(mark.label);
            label(c, name.substring(0, Math.min(10, name.length())), Math.min(getWidth() - right - 46 * d, at + 3 * d), top + 10 * d, 8.5f, Ui.SLATE_BLUE, Paint.Align.LEFT);
        }
        for (Channel channel : enabled) {
            path.reset();
            boolean started = false;
            for (Windows.Window w : report.windows) {
                long middle = w.startMs + (w.endMs - w.startMs) / 2;
                float fraction = channel.height(w);
                if (middle < from || middle > to || Float.isNaN(fraction)) { started = false; continue; }
                float y = bottom - 4 * d - fraction * (height - 8 * d);
                if (started) path.lineTo(x(middle), y);
                else path.moveTo(x(middle), y);
                started = true;
            }
            line.setColor(channel.color.getAsInt());
            line.setStrokeWidth(2 * d);
            c.drawPath(path, line);
        }
        if (rated) for (Review.Segment seg : review.segments) {
            if (seg.state.isEmpty() || seg.endMs <= from || seg.startMs >= to) continue;
            fill.setColor(Ui.bucketColor(seg.state, false));
            c.drawRoundRect(x(seg.startMs) + d / 2, rating, x(seg.endMs) - d / 2, rating + 9 * d, 2.5f * d, 2.5f * d, fill);
        }
        for (Windows.Window w : report.windows) {
            int col = Windows.NO_SIGNAL.equals(w.state) ? Theme.withAlpha(Ui.TERRACOTTA, 110)
                : Theme.withAlpha(Windows.NOISY.equals(w.state) ? Ui.AMBER
                : Windows.UNAVAILABLE.equals(w.state) ? Ui.MUTED : Ui.SAGE, 95);
            rect(c, w.startMs, w.endMs, clean, clean + 5 * d, col);
        }
        if (cursor.selected >= 0) {
            Windows.Window w = report.windows.get(cursor.selected);
            float at = x(w.startMs + (w.endMs - w.startMs) / 2);
            line.setColor(Ui.CROSSHAIR);
            line.setStrokeWidth(1.3f * d);
            c.drawLine(at, top, at, bottom, line);
            for (Channel channel : enabled) {
                float fraction = channel.height(w);
                if (Float.isNaN(fraction)) continue;
                float y = bottom - 4 * d - fraction * (height - 8 * d);
                fill.setColor(channel.color.getAsInt());
                c.drawCircle(at, y, 4.2f * d, fill);
                line.setColor(Ui.CARD_INNER);
                c.drawCircle(at, y, 4.2f * d, line);
            }
        }
        c.restore();
        Scale scale = enabled.isEmpty() ? null : enabled.iterator().next().scale;
        for (Channel channel : enabled) if (channel.scale != scale) scale = null;
        boolean db = scale == Scale.DB, chip = scale == Scale.CHIP, emg = scale == Scale.MUSCLE;
        label(c, db ? "+6dB" : chip ? "100" : emg ? "1.2" : "↑", left - 4 * d, top + 8 * d, 8, Ui.DIM, Paint.Align.RIGHT);
        label(c, db ? "0dB" : chip ? "50" : emg ? "0.6" : Texts.MID.toString(), left - 4 * d, top + height / 2 + 3 * d, 8, Ui.DIM, Paint.Align.RIGHT);
        label(c, db ? "−6dB" : chip || emg ? "0" : "↓", left - 4 * d, bottom - 2 * d, 8, Ui.DIM, Paint.Align.RIGHT);
        Texts.T hint = db ? Texts.DB_AXIS_HINT : chip ? Texts.CHIP_AXIS_HINT : emg ? Texts.EMG_AXIS_HINT : Texts.MIXED_AXIS_HINT;
        label(c, hint.toString(), 10 * d, 13 * d, 8.8f, Ui.DIM, Paint.Align.LEFT);
        times(c);
    }

    private void rect(Canvas c, long start, long end, float top, float bottom, int color) {
        if (end <= cursor.start || start >= cursor.end) return;
        fill.setColor(color);
        c.drawRect(x(start), top, Math.max(x(start) + 1, x(end)), bottom, fill);
    }

    private static int phaseBg(String state) {
        int a = Ui.IS_LIGHT ? 30 : 36;
        if (Windows.SETTLED.equals(state)) return Theme.withAlpha(Ui.SAGE, a);
        if (Windows.ACTIVE.equals(state)) return Theme.withAlpha(Ui.GOLD, a - 4);
        if (Windows.DROWSY.equals(state)) return Theme.withAlpha(Ui.SLATE_BLUE, a + 6);
        if (Windows.NOISY.equals(state)) return Theme.withAlpha(Ui.TERRACOTTA, a + 2);
        return Theme.withAlpha(Ui.MUTED, 18);
    }

}
