package gr.fourthway.brainlink2;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Lays children left to right and wraps to the next line when the row is full. */
// First app: FlowLayout.java 8-56, used in PracticePane 176-196 and DayPane 113-134.
final class FlowLayout extends ViewGroup {
    private final int gapX;
    private final int gapY;

    FlowLayout(Context context, int gapX, int gapY) {
        super(context);
        this.gapX = gapX;
        this.gapY = gapY;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int maxWidth = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) maxWidth = Integer.MAX_VALUE / 2;
        int childSpec = MeasureSpec.makeMeasureSpec(Math.max(0, maxWidth), MeasureSpec.AT_MOST);
        int x = 0, y = 0, rowHeight = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            child.measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            if (x > 0 && x + w > maxWidth) {
                x = 0;
                y += rowHeight + gapY;
                rowHeight = 0;
            }
            x += w + gapX;
            widest = Math.max(widest, x - gapX);
            rowHeight = Math.max(rowHeight, h);
        }
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
            ? MeasureSpec.getSize(widthSpec) : widest + getPaddingLeft() + getPaddingRight();
        setMeasuredDimension(width, resolveSize(y + rowHeight + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowHeight = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            if (x > 0 && x + w > maxWidth) {
                x = 0;
                y += rowHeight + gapY;
                rowHeight = 0;
            }
            child.layout(getPaddingLeft() + x, getPaddingTop() + y, getPaddingLeft() + x + w, getPaddingTop() + y + h);
            x += w + gapX;
            rowHeight = Math.max(rowHeight, h);
        }
    }
}
