package gr.fourthway.brainlink2;

/** One time range and one selected core window for both plots (SessionDataLab 69-139, 356-431). */
final class ChartCursor {
    final Summary report;
    long start, end;
    int selected;
    Runnable changed;

    ChartCursor(Summary report) {
        this.report = report;
        end = report.durationMs;
        selected = Summary.firstActiveWindowIndex(report);
    }

    void range(long from, long to) {
        start = from;
        end = to;
        if (selected >= 0) selected = nearest(center(selected));
        if (changed != null) changed.run();
    }

    private long center(int index) {
        Windows.Window w = report.windows.get(index);
        return w.startMs + (w.endMs - w.startMs) / 2;
    }

    void selectTime(long time) {
        if (report.windows.isEmpty()) return;
        int next = nearest(time);
        if (next == selected) return;
        selected = next;
        if (changed != null) changed.run();
    }

    private int nearest(long time) {
        long at = Math.max(start, Math.min(time, end));
        int low = 0, high = report.windows.size() - 1;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (center(mid) < at) low = mid + 1;
            else high = mid;
        }
        int next = low;
        if (low > 0 && center(low - 1) >= start && (center(low) > end || at - center(low - 1) <= center(low) - at)) next--;
        return next;
    }
}
