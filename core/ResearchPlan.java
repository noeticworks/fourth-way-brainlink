package gr.fourthway.brainlink2;

/**
 * The timetable of one research session: a short lead-in, then stretches of equal length that
 * alternate between "effort" (sense the chosen place of the body from inside) and "usual" (the
 * same activity, with no effort). The label of a stretch is what was asked, never how it went.
 *
 * The order is drawn in pairs: every two stretches hold one of each kind, in random order. Both
 * kinds are then spread evenly over the session and neither runs more than twice in a row, so
 * tiredness and the passing of time cannot pass for the effort.
 *
 * Plain Java with no Android classes, so the order and the clock arithmetic are tested on the PC.
 */
final class ResearchPlan {
    static final String EFFORT = "effort";
    static final String USUAL = "usual";
    static final long LEAD_IN_MS = 20_000L;
    static final long BLOCK_MS = 150_000L;
    static final long TEST_LEAD_IN_MS = 5_000L;
    static final long TEST_BLOCK_MS = 12_000L;
    static final int MIN_MINUTES = 4;
    static final int MAX_MINUTES = 10;
    static final int DEFAULT_MINUTES = 10;
    /** Maximum allowed delay between a stretch's planned start and its actual cue before invalidating the timetable. */
    static final long MAX_BLOCK_START_DELAY_MS = 10_000L;

    enum AdvanceAction {
        NONE,
        START_BLOCK,
        COMPLETE,
        ABORT_TIMING_GAP
    }

    /** "A": sensing while sitting. "B": the same sensing while reading (double attention). */
    final String kind;
    final long seed;
    final long leadInMs;
    final long blockMs;
    private final String[] conditions;

    private ResearchPlan(String kind, long seed, long leadInMs, long blockMs, String[] conditions) {
        this.kind = kind;
        this.seed = seed;
        this.leadInMs = leadInMs;
        this.blockMs = blockMs;
        this.conditions = conditions;
    }

    static int clampMinutes(int minutes) {
        return Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, minutes));
    }

    /**
     * Always 4 stretches (2 pairs), whatever the length. With one pair in a session, the four
     * sessions of the first check hold only 16 possible orders, and the real order and its mirror
     * image always score the same. The test against chance on the computer could then never go
     * under 2/16, and the check could not pass.
     */
    static int blocksForMinutes(int minutes) {
        return 4;
    }

    /** Exact stretch length in ms for the chosen active minutes (every value from 4 to 10 divides cleanly). */
    static long blockMsForMinutes(int minutes) {
        int m = clampMinutes(minutes);
        return (m * 60_000L) / blocksForMinutes(m);
    }

    /** Stretch length actually executed for a given build (test build uses short 12 s stretches). */
    static long effectiveBlockMs(int minutes, boolean testBuild) {
        return testBuild ? TEST_BLOCK_MS : blockMsForMinutes(minutes);
    }

    /** Lead-in length actually executed for a given build (test build uses a short 5 s lead-in). */
    static long effectiveLeadInMs(boolean testBuild) {
        return testBuild ? TEST_LEAD_IN_MS : LEAD_IN_MS;
    }

    static ResearchPlan forMinutes(String kind, int minutes, long seed) {
        int m = clampMinutes(minutes);
        return create(kind, blocksForMinutes(m), seed, LEAD_IN_MS, blockMsForMinutes(m));
    }

    static ResearchPlan create(String kind, int blocks, long seed) {
        return create(kind, blocks, seed, LEAD_IN_MS, BLOCK_MS);
    }

    static ResearchPlan create(String kind, int blocks, long seed, long leadInMs, long blockMs) {
        int count = Math.max(2, blocks - (blocks % 2));
        String[] order = new String[count];
        long state = seed;
        for (int i = 0; i < count; i += 2) {
            state += 0x9E3779B97F4A7C15L;
            boolean effortFirst = (mix(state) >>> 63) != 0;
            order[i] = effortFirst ? EFFORT : USUAL;
            order[i + 1] = effortFirst ? USUAL : EFFORT;
        }
        return new ResearchPlan("B".equals(kind) ? "B" : "A", seed, Math.max(0L, leadInMs), Math.max(1000L, blockMs), order);
    }

    /**
     * The SplitMix64 scrambler. java.util.Random is not used here: with small seeds its first
     * draw comes out the same every time (seeds 1 to 300 all gave "effort first"), and the first
     * stretch of a session must be a fair coin whatever the seed is.
     */
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    int blocks() { return conditions.length; }

    String condition(int index) { return conditions[index]; }

    boolean isEffort(int index) { return EFFORT.equals(conditions[index]); }

    long blockStartMs(int index) { return leadInMs + index * blockMs; }

    long totalMs() { return leadInMs + conditions.length * blockMs; }

    /** The stretch running at this moment: -1 during the lead-in, blocks() once the last one is over. */
    int blockAt(long elapsedMs) {
        if (elapsedMs < leadInMs) return -1;
        long index = (elapsedMs - leadInMs) / blockMs;
        return index >= conditions.length ? conditions.length : (int) index;
    }

    /** Milliseconds from this moment to the next change of stretch, or to the end; 0 when it is over. */
    long untilNextChangeMs(long elapsedMs) {
        int index = blockAt(elapsedMs);
        if (index >= conditions.length) return 0L;
        long next = index < 0 ? leadInMs : blockStartMs(index + 1);
        return Math.max(0L, next - elapsedMs);
    }

    /**
     * Validates the transition from currentBlock (negative before block 0 has started) to elapsedMs.
     * Prevents a delayed Android timer from skipping an unannounced stretch or marking the session
     * complete without having cued every planned stretch 0..blocks()-1 within tolerance.
     */
    AdvanceAction evaluateAdvance(int currentBlock, long elapsedMs) {
        int index = blockAt(elapsedMs);
        if (index < 0 || index == currentBlock) return AdvanceAction.NONE;
        int expectedNext = currentBlock < 0 ? 0 : currentBlock + 1;
        if (index != expectedNext) {
            return AdvanceAction.ABORT_TIMING_GAP;
        }
        if (index >= conditions.length) {
            return AdvanceAction.COMPLETE;
        }
        long startDelay = elapsedMs - blockStartMs(index);
        long maxAllowedDelay = Math.min(MAX_BLOCK_START_DELAY_MS, Math.max(1500L, blockMs / 4L));
        if (startDelay > maxAllowedDelay) {
            return AdvanceAction.ABORT_TIMING_GAP;
        }
        return AdvanceAction.START_BLOCK;
    }
}
