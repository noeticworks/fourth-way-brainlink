package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.List;
import java.util.Map;

/** TimelineView 47-191, 220-260. Both the physiological and Research timelines share the two lower strips. */
final class TimelineView extends View {
    private final History.Session session;
    private final List<History.ContactRun> contactRuns;
    private final float d;
    private final Paint fill = Views.paint(0, 0), line = Views.paint(0, 1), text = Views.paint(0, 0);
    private final Path curve = new Path();

    TimelineView(Context context, History.Session session) {
        super(context);
        this.session = session;
        contactRuns = History.contactRuns(session.rows);
        d = getResources().getDisplayMetrics().density;
        text.setTextSize(9.5f * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    private float x(long ms) {
        float fraction = ms / (float) Math.max(1000, session.summary.durationMs);
        return 12 * d + (getWidth() - 24 * d) * Math.min(1, Math.max(0, fraction));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        fill.setColor(Ui.CARD_INNER);
        c.drawRoundRect(0, 0, w, h, 12 * d, 12 * d, fill);
        line.setColor(Ui.BORDER);
        line.setStrokeWidth(d);
        c.drawRoundRect(d / 2, d / 2, w - d / 2, h - d / 2, 12 * d, 12 * d, line);
        text.setColor(Ui.MUTED);
        if (session.summary.durationMs <= 0) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(Texts.TIMELINE_EMPTY.toString(), w / 2, h / 2, text);
            return;
        }
        boolean marked = session.review.hasMarkedSegments();
        float top = 22 * d, contact = h - 30 * d, rating = contact - 15 * d, bottom = (marked ? rating : contact) - 4 * d;
        if (session.research != null) research(c, top, bottom);
        else phases(c, top, bottom);
        if (marked) for (Review.Segment s : session.review.segments) {
            if (s.state.isEmpty() || x(s.endMs) - x(s.startMs)<1) continue;
            fill.setColor(Ui.bucketColor(s.state, false));
            c.drawRoundRect(x(s.startMs) + d, rating, x(s.endMs) - d, rating + 11 * d, 3 * d, 3 * d, fill);
        }
        int good = Theme.withAlpha(Ui.SAGE, Ui.IS_LIGHT ? 92 : 76), poor = Theme.withAlpha(Ui.TERRACOTTA, Ui.IS_LIGHT ? 92 : 76);
        for (History.ContactRun run : contactRuns) {
            float left = x(run.start);
            fill.setColor(run.good ? good : poor);
            c.drawRect(left, contact, Math.max(left + 1, x(run.end)), contact + 6 * d, fill);
        }
        Texts.T header = session.research != null ? Texts.RESEARCH_TIMELINE_KEY : session.summary.phases.isEmpty()
            ? Texts.TIMELINE_CURVE_SIGNAL : Texts.PHASE_TIMELINE_KEY;
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(header.toString(), 12 * d, 14 * d, text);
        c.drawText("00:00", 12 * d, h - 6 * d, text);
        if (marked) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText(Texts.BOTTOM_BAR_YOUR_RATING.toString(), w / 2, h - 6 * d, text);
        }
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(Texts.dialClock(session.summary.durationMs), w - 12 * d, h - 6 * d, text);
    }

    private void phases(Canvas c, float top, float bottom) {
        int alpha = Ui.IS_LIGHT ? 42 : 56;
        for (Summary.Phase p : session.summary.phases) {
            int opacity = Windows.ACTIVE.equals(p.state) ? alpha - 8 : Windows.DROWSY.equals(p.state) ? alpha + 6 : alpha;
            Views.phaseBand(c,x(p.startMs) + d/2,top + 2*d,x(p.endMs) - d/2,bottom,p.state,opacity,fill,line);
        }
        line.setColor(Ui.GRID);
        c.drawLine(12 * d, (top + bottom) / 2, getWidth() - 12 * d, (top + bottom) / 2, line);
        curve.reset();
        boolean started = false;
        for (Windows.Window w : session.summary.windows) {
            if (Double.isNaN(w.dAlphaDb)) { started = false; continue; }
            float at = x((w.startMs + w.endMs) / 2);
            double fraction = Math.max(0, Math.min(1, (w.dAlphaDb + 6) / 12));
            float y = bottom - 4 * d - (float)fraction * (bottom - top - 10 * d);
            if (started) curve.lineTo(at, y);
            else curve.moveTo(at, y);
            started = true;
        }
        line.setColor(Ui.GOLD);
        line.setStrokeWidth(2.2f * d);
        c.drawPath(curve, line);
    }

    private void research(Canvas c, float top, float bottom) {
        top += 4 * d;
        for (Map<String, Object> block : session.blocks) {
            boolean effort = "effort".equals(block.get("condition"));
            fill.setColor(effort ? Theme.withAlpha(Ui.GOLD, Ui.IS_LIGHT ? 72 : 85) : Theme.withAlpha(Ui.MUTED, 40));
            c.drawRect(x(Json.lng(block,"start_ms", 0)) + d, top, x(Json.lng(block,"end_ms", 0)) - d, bottom, fill);
        }
        line.setColor(Ui.TEXT);
        line.setStrokeWidth(1.5f * d);
        fill.setColor(Ui.TEXT);
        for (long at : session.summary.catches) {
            c.drawLine(x(at), top, x(at), bottom, line);
            c.drawCircle(x(at), top, 4 * d, fill);
        }
    }
}
