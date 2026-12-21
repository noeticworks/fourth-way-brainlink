package gr.fourthway.brainlink2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The recording thread publishes the sole decoder's samples and already-closed seconds. It never
 * waits for the screen. Only the visible reader runs the rolling analysis or copies a trace. */
final class Live {
    private static final class Stream {
        final long since;  // after an automatic reconnect, the recorder can still know the previous chip readings
        final short[] trace = new short[512];  // SignalState 474, PracticeActivity 221-230 reads the last 256
        volatile long samples, traceStart;
        final ArrayDeque<SecondStats.Second> seconds = new ArrayDeque<>();
        volatile List<SecondStats.Second> window = Collections.emptyList();

        Stream(long since) { this.since = since; }
    }

    private volatile Stream stream;
    private boolean freshDecoder = true;

    void link(Link.State state, long now) {
        if (state == Link.State.STREAMING) {
            stream = new Stream(freshDecoder ? Long.MIN_VALUE : now);
            freshDecoder = false;
        } else {
            stream = null;
            if (state == Link.State.OFF) freshDecoder = true;
        }
    }

    void raw(int sample) {
        Stream s = stream;
        if (s == null) return;
        long n = s.samples;
        s.trace[(int) (n % s.trace.length)] = (short) sample;
        s.samples = n + 1;   // publish after the write
    }

    void closed(SecondStats.Second second) {
        Stream s = stream;
        if (s == null || second.atMs - second.durationMs < s.since) return;
        if (second.rawCount == 0) s.traceStart = s.samples;
        while (!s.seconds.isEmpty() && s.seconds.getFirst().atMs <= second.atMs - 10_000L) s.seconds.removeFirst();
        s.seconds.addLast(second);
        s.window = new ArrayList<>(s.seconds);  // immutable after publication
    }

    // Only the screen reads. Consecutive refreshes in the same second reuse the same analysis.
    private List<SecondStats.Second> previous;
    private boolean readDetails;
    private LiveWindow cached;

    LiveWindow read(boolean details) {
        Stream s = stream;
        List<SecondStats.Second> window = s == null ? Collections.emptyList() : s.window;
        if (window != previous || details != readDetails) {
            previous = window;
            readDetails = details;
            if (s != null && s.since != Long.MIN_VALUE) {
                window = new ArrayList<>(window);
                window.replaceAll(SecondStats.Second::sinceConnection);
            }
            cached = LiveWindow.of(window, details);
        }
        return cached;
    }

    short[] wave() {
        Stream s = stream;
        if (s == null) return new short[0];
        long floor = s.traceStart, end = s.samples;
        int count = (int) Math.min(256, end - floor);
        short[] out = new short[count];
        int start = (int) ((end - count) % s.trace.length);
        int first = Math.min(count, s.trace.length - start);
        System.arraycopy(s.trace, start, out, 0, first);
        System.arraycopy(s.trace, 0, out, first, count - first);
        // If the reader slept long enough for the writer to lap it, the next 85 ms tick gets a fresh trace.
        return stream == s && s.traceStart <= end - count && s.samples - end < s.trace.length - count ? out : new short[0];
    }

    static boolean canDisconnect(Recorder.Snapshot s) { return s == null || s.phase == Recorder.Phase.IDLE; }

    /** SignalPane 88-97: every collection in v2 is blind, including its reference. */
    static int backTab(Recorder.Snapshot state) { return Today.activeTab(state); }
}
