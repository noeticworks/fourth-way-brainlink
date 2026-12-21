package gr.fourthway.brainlink2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Time axis and touch geometry shared by MultiChannelChartView 163-195 and SpectralHeatmapView 76-107. */
abstract class SessionChart extends View {
    final ChartCursor cursor;
    final Summary report;
    final float d, left, right;
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

    SessionChart(Context context, ChartCursor cursor, int leftDp, int rightDp) {
        super(context);
        this.cursor = cursor;
        report = cursor.report;
        d = getResources().getDisplayMetrics().density;
        left = leftDp * d;
        right = rightDp * d;
        line.setStyle(Paint.Style.STROKE);
    }

    float x(long ms) {
        float frac = (ms - cursor.start) / (float) Math.max(1, cursor.end - cursor.start);
        return left + (getWidth() - left - right) * Math.max(0, Math.min(1, frac));
    }

    void surface(Canvas c) {
        fill.setColor(Ui.CARD_INNER);
        c.drawRoundRect(0, 0, getWidth(), getHeight(), 12 * d, 12 * d, fill);
        line.setColor(Ui.BORDER);
        line.setStrokeWidth(d);
        c.drawRoundRect(d / 2, d / 2, getWidth() - d / 2, getHeight() - d / 2, 12 * d, 12 * d, line);
    }

    void label(Canvas c, String value, float x, float y, float sp, int color, Paint.Align align) {
        text.setColor(color);
        text.setTextSize(sp * d);
        text.setTextAlign(align);
        c.drawText(value, x, y, text);
    }

    void times(Canvas c) {
        float y = getHeight() - 7 * d;
        long mid = cursor.start + (cursor.end - cursor.start) / 2;
        label(c, Texts.dialClock(cursor.start), left, y, 8.5f, Ui.DIM, Paint.Align.LEFT);
        label(c, Texts.dialClock(mid), x(mid), y, 8.5f, Ui.DIM, Paint.Align.CENTER);
        label(c, Texts.dialClock(cursor.end), getWidth() - right, y, 8.5f, Ui.DIM, Paint.Align.RIGHT);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (report.windows.isEmpty()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            getParent().requestDisallowInterceptTouchEvent(true);
            float frac = (event.getX() - left) / Math.max(1, getWidth() - left - right);
            cursor.selectTime(cursor.start + Math.round((double) frac * (cursor.end - cursor.start)));
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        return super.onTouchEvent(event);
    }
}
