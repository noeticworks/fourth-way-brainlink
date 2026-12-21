package gr.fourthway.brainlink2;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The one recording thread. The packet parser, the per-second values, the writer and the link's
 * state are touched by this thread only. Every other thread (the Bluetooth callback, the screens)
 * hands its work over with post() and returns at once.
 *
 * The thread does two things: the work handed to it, in the order it came, and what is due by the
 * clock (the 1,000 ms grid of the recorder, the waits of the link). Nothing waiting is ever dropped,
 * and all of it goes before what is due: a packet that was received before a tick is counted in the
 * second that the tick closes, and before the tick that ends a recording. Work comes from the
 * Bluetooth callback and from his taps, each piece takes microseconds, so the clock cannot starve.
 */
final class RecordingThread {
    interface Clock {
        /** Milliseconds that only go forward (on the phone: the time since boot). */
        long now();
    }

    /** Something with a time at which it wants to run. */
    interface Timed {
        /** When it next wants to run, or NEVER. */
        long due();
        /** Called when that time has come. It must move its own time forward. */
        void run(long nowMs);
    }

    static final long NEVER = Long.MAX_VALUE;

    private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();
    private final Clock clock;
    private final Timed[] timed;
    private final Thread thread;
    private volatile boolean quit;

    RecordingThread(Clock clock, Timed... timed) {
        this.clock = clock;
        this.timed = timed;
        thread = new Thread(this::loop, "fw2-recording");
    }

    void start() { thread.start(); }

    /** Hands work to the recording thread. After quit() it is not taken any more. */
    void post(Runnable work) {
        if (!quit) queue.add(work);
    }

    boolean isCurrent() { return Thread.currentThread() == thread; }

    /** Ends the thread after the work that is already waiting, and waits for it to end. */
    void quit() throws InterruptedException { quit(0L); }

    /** A positive timeout bounds the caller's wait while queued work finishes on the recording thread. */
    void quit(long waitMs) throws InterruptedException {
        post(() -> quit = true);
        if (!isCurrent()) thread.join(Math.max(0L, waitMs));  // join(0) waits until exit
    }

    /** The one whose time comes first; with equal times, the one named first. */
    static Timed earliest(Timed... all) {
        Timed first = all[0];
        for (Timed t : all) if (t.due() < first.due()) first = t;
        return first;
    }

    private void loop() {
        try {
            while (!quit) {
                Timed next = earliest(timed);
                long wait = next.due() == NEVER ? Long.MAX_VALUE : next.due() - clock.now();
                Runnable work = wait > 0 ? queue.poll(wait, TimeUnit.MILLISECONDS) : queue.poll();
                if (work != null) work.run();
                else if (wait <= 0) next.run(clock.now());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
