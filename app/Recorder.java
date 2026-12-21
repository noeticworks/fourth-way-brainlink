package gr.fourthway.brainlink2;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What decides during a recording: one phase, the 1,000 ms grid, the alert, the Research
 * timetable, and one way out. There is no Android here. Every method is called on the recording
 * thread, which owns the packet parser, the per-second values and the writer through this class.
 * The screens read snapshot().
 *
 * The behaviour is the first app's service (its heartbeat, writeBucket, advanceResearch, markCatch
 * and finishSession), without what the plan leaves out: live feedback, prompts, saved references,
 * the compact gap rows of a day recording.
 */
final class Recorder implements RecordingThread.Timed, Link.Listener {
    enum Phase { IDLE, REFERENCE, RECORDING, CLOSING }

    /** What the screen should say about the last thing that ended, or a Start that was refused. */
    enum Note { NONE, SAVED, SAVED_WAVE_INCOMPLETE, WRITE_FAILED, NOT_OPENED, REFERENCE_STOPPED, CONNECT_FIRST, TIMING_GAP }

    /**
     * The vibrations of a Research session, with the first app's timings and strengths
     * (PracticeService.java 50-60, 1168): a stretch of sensing, one as usual, a catch taken, the end.
     */
    enum Cue {
        EFFORT(new long[]{0, 900}, new int[]{0, 255}),
        USUAL(new long[]{0, 300, 200, 300}, new int[]{0, 255, 0, 255}),
        TICK(new long[]{0, 70}, new int[]{0, 150}),
        END(new long[]{0, 200, 180, 200, 180, 320}, new int[]{0, 220, 0, 220, 0, 255});

        final long[] timings;
        final int[] strengths;

        Cue(long[] timings, int[] strengths) {
            this.timings = timings;
            this.strengths = strengths;
        }
    }

    /** What he chose on the start screen. */
    static final class Config {
        boolean day;              // a day recording; otherwise a sitting, or Research when research is set
        boolean requireHeadset;   // the Day screen requires a streaming link at Start
        int minutes;              // a sitting: its length. A day recording: 0 runs until he stops it. Research: 4 to 10
        String eyes = "closed";   // closed | open
        boolean reference;        // the original on/off choice means a 60 s reference
        int referenceSec;         // the Practice screen chooses 0, 30 or 60
        String title = "";        // as the list shows it
        String research = "";     // "A" (sensing, sitting) or "B" (sensing while reading): a Research session
        String place = "";        // Research: where in the body he senses; empty is the belly
        boolean testRun;          // the test build: Research in 5 s and four stretches of 12 s, marked as a test
        String kind = "sitting", activity = "", activityId = "", aim = "";
        String posture = "sitting", dayState = "", baselineTask = "quiet";

        int referenceSeconds() { return reference ? REFERENCE_SEC : referenceSec; }
        boolean needsHeadset() { return requireHeadset || (!research.isEmpty() && !testRun); }
        String category() { return day ? "day_monitor" : research.isEmpty() ? kind : "research"; }
        String posture() { return day ? "active" : posture; }
        int length() { return !research.isEmpty() ? ResearchPlan.clampMinutes(minutes) : Math.max(day ? 0 : 1, minutes); }

        // PracticeLog 82-104: the language-independent activity key and the exercise id in the file.
        String activityKey() {
            if (!research.isEmpty()) return "B".equals(research) ? "reading" : "sitting";
            if (!day && ("body_point".equals(kind) || "control_usual".equals(kind)))
                return activityId.isEmpty() ? "other_" + slug(activity) : activityId;
            return category();
        }

        String exerciseId() {
            switch (category()) {
                case "research": return "research_" + research.toLowerCase(Locale.ROOT) + "_" + slug(place(this));
                case "day_monitor": return "day_monitor";
                case "body_point": return "body_" + slug(place) + "__" + slug(activity);
                case "control_usual": return "usual_" + slug(activity);
                case "custom": return "own_exercise";
                default: return "sitting_" + length() + "m";
            }
        }

        String sessionTitle() { return !title.isEmpty() ? title : research.isEmpty() ? exerciseId() : researchTitle(this); }
    }

    /** The phone's side of it (a stand-in in the tests). */
    interface Platform {
        long wallMs();
        /** A new random UUID. */
        String id();
        String version();
        /** Five quick pulses; in Research at full strength, as the first app gives them there. */
        void alert(boolean research);
        /** The bell at the start and at the end of a sitting, with its vibration; without the strike, the vibration alone. */
        void bell(boolean strike);
        /** His option: the bell at the start and at the end of a sitting. */
        boolean bellOn();
        /** A new snapshot is ready. */
        void changed();
        /** A random number: the order of a Research session's stretches. */
        long seed();
        /** A Research vibration. Null when Android took it; otherwise why not, as the cue record says it ("no_vibrator", "exception:..."). */
        String cue(Cue cue);
    }

    /** Everything a screen shows, as it was at one moment. Never changed after it is made. */
    static final class Snapshot {
        Phase phase = Phase.IDLE;
        Link.State link = Link.State.OFF;
        String linkWhy = "";
        Note note = Note.NONE;
        boolean day;
        long elapsedMs;
        long targetMs = -1L;
        int referenceLeftSec, referenceSec, referenceCleanSec;
        String baselineTask = "", eyes = "", activityId = "";
        long session;             // a button or confirmation belongs to the start that showed it
        boolean referenceMade;
        /** The chip's contact value of the last second (0 is good, 200 is none), or -1 when it sent none. */
        int poorSignal = -1;
        int batteryPct = -1;
        long rawFrames, summaryFrames, gravityFrames;
        /** Contact or the link has been away for 8 s or more. */
        boolean signalLost;
        boolean linkDropped;     // a previously streaming link was lost during this session, before the timed alert
        /** The samples of the last second, for the waveform of the fit check. */
        short[] wave;
        /** The recording that was closed last. */
        File file;
        File runningFile;          // the open writer; file above is the last recording already closed
        /** Research: "A" or "B" as chosen (read it with the phase), the place, the stretch under way (-1 in the lead-in), what it asks, his catches. */
        String research = "", place = "";
        int block = -1, catches;
        boolean effort;
        /** The recording's title as its start record has it, while it records. */
        String title = "";
    }

    static final int REFERENCE_SEC = 60;
    static final int NO_SIGNAL_ALERT_SEC = 8;
    static final long ALERT_AGAIN_MS = 45_000L;
    /** A second press within this time is the same press (the first app's guard). */
    static final long CATCH_GUARD_MS = 1500L;
    private static final String DEVICE = "brainlink_pro";

    private final File directory;
    private final Link link;
    private final Platform platform;
    private Live live;
    private final SecondStats stats = new SecondStats();
    private final Frames frames = new Frames(new Frames.Listener() {
        @Override public void raw(int value) {
            stats.raw(value);
            if (phase == Phase.RECORDING) writer.sample(value);
            link.sample(receivedMs);
            if (live != null) live.raw(value);
        }
        @Override public void summary(Frames.Summary summary) {
            stats.summary(summary.atMs >= 0 ? summary.atMs : receivedMs, summary);
        }
        @Override public void gravity(int x, int y, int z) { stats.gravity(receivedMs, x, y, z); }
        @Override public void hrv(int[] rrMs, int oxygen) { /* the headset sends zeros */ }
    });

    Recording.Writer writer;
    private Phase phase = Phase.IDLE;
    private Note note = Note.NONE;
    private Config config = new Config();
    private Reference.Builder builder;
    private SecondStats.Second last = new SecondStats.Second();   // the second closed last; an empty one until the first tick
    private File lastFile;
    private boolean streaming, referenceMade;
    /** The link was up at the tap or came up in this recording, and has not gone off: only then is a second without it a fault. */
    private boolean linkSeen;
    private boolean linkDropped;
    private long at, receivedMs, startedMs, previousTick, nextTick, targetMs = -1L;
    private long rejected, lastAlertMs;
    private int noSignalSec;
    /** The timetable of the Research session that records, or null. Its times count from the recording's start. */
    private ResearchPlan plan;
    private String title = "", activityId = "";
    private long session;
    private int block, catches;
    private long blockStartedMs, lastCatchMs;
    private volatile Snapshot snapshot = new Snapshot();

    Recorder(File directory, Link link, Platform platform, long now) {
        this.directory = directory;
        this.link = link;
        this.platform = platform;
        at = previousTick = now;
        nextTick = now + 1000L;
        link.listen(this);
    }

    /** Before the thread starts: retain its decoded waveform and seconds for the Live screen. */
    void observe(Live live) { this.live = live; }

    /** May be read from any thread. */
    Snapshot snapshot() { return snapshot; }

    /** Closes every recording that a kill left open. Only while nothing is being recorded. */
    int closeInterrupted() {
        if (phase != Phase.IDLE) return 0;
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".jsonl"));
        int closed = 0;
        for (File f : files == null ? new File[0] : files) {
            if (!Recording.hasEnd(f) && Recording.recover(f, "process_interrupted")) closed++;
        }
        return closed;
    }

    /**
     * His tap on Start. With a reference asked for and the link up, the recording begins after its chosen time.
     * Without a live link it begins at once: the headset is looked for, and its absence is no fault
     * until it has been there. Research needs the link up, as on the first app's screen, except in
     * the test build, and in Research the absence of the link is a fault from the start.
     */
    void start(Config chosen, long now) {
        at = now;
        if (phase != Phase.IDLE) return;
        if (chosen.needsHeadset() && !streaming) {
            note = Note.CONNECT_FIRST;
            publish();
            return;
        }
        if (!directory.isDirectory()) {   // nowhere to write: said at the tap, not after the reference
            note = Note.NOT_OPENED;
            platform.alert(false);
            publish();
            return;
        }
        config = chosen;
        session++;
        title = config.sessionTitle();
        activityId = "";
        note = Note.NONE;
        referenceMade = false;
        linkSeen = streaming;
        linkDropped = false;
        link.keep(true, now);
        frames.flushPending();
        stats.clearSecond();   // what came before the tap is in no file and in no reference
        startedMs = previousTick = now;
        nextTick = now + 1000L;
        if (config.referenceSeconds() > 0 && streaming) {
            builder = new Reference.Builder();
            phase = Phase.REFERENCE;
        } else {
            begin(null, false);
        }
        publish();
    }

    /** A Skip starts a new grid at the tap: even the unfinished second of the reference stays out of both files. */
    void skipReference(long shownSession, long now) {
        if (session != shownSession || phase != Phase.REFERENCE) return;
        builder = null;
        frames.flushPending();
        stats.clearSecond();
        at = previousTick = now;
        nextTick = now + 1000L;
        begin(null, false);
        publish();
    }

    void cancelReference(long shownSession, long now) {
        if (session == shownSession && phase == Phase.REFERENCE) stop("participant", now);
    }

    void finish(long shownSession, String reason, long now) {
        if (session == shownSession && phase == Phase.RECORDING) stop(reason, now);
    }

    /** DayPane 205-217: only a change opens a new activity chapter. */
    void markDay(long shownSession, String id, String label, long now) {
        if (phase != Phase.RECORDING || !config.day || session != shownSession || id.equals(activityId)) return;
        mark(id, label, now);
    }

    /** His tap on Stop, or the stop from the notification. During the reference nothing is written. */
    void stop(String reason, long now) {
        at = now;
        if (phase == Phase.REFERENCE) {
            builder = null;
            phase = Phase.IDLE;
            note = Note.REFERENCE_STOPPED;
            link.keep(false, now);
            publish();
        } else if (phase == Phase.RECORDING) {
            receivedMs = now;
            if (plan != null && ending(now)) {   // the end of the timetable came first, as the first app's timer, due before his stop, would end it
                research(now);
                return;
            }
            frames.flushPending();   // a summary held at the end of the last packet belongs to this row
            row(now);   // the part of a second since the last tick
            if (phase == Phase.RECORDING) close(reason, false);
        }
    }

    /**
     * His press that says "I have just caught that my attention had left", from a volume key, the
     * screen or the notification: Research only, outside the reference. It says nothing about how
     * long the attention was away. A short tick tells him it was taken.
     */
    void caught(String source, long now) {
        at = now;
        if (phase != Phase.RECORDING || plan == null) return;
        long elapsed = now - startedMs;
        if (elapsed - lastCatchMs < CATCH_GUARD_MS) return;
        lastCatchMs = elapsed;
        catches++;
        int index = plan.blockAt(elapsed);
        boolean in = index >= 0 && index < plan.blocks() && index == block;   // a press before its stretch's cue has none
        Integer stretch = in ? index : null;
        Long into = in ? elapsed - blockStartedMs : null;
        if (!write(() -> writer.add("catch", elapsed, Json.of("at_ms", elapsed, "block_index", stretch, "condition", in ? plan.condition(index) : null,
            "ms_into_block", into, "source", source)))) return;
        platform.cue(Cue.TICK);
        publish();
    }

    /** Whether Android let the app take the volume keys, told once by the phone when a Research session begins. */
    void volumeKeys(boolean ok, long now) {
        at = now;
        if (phase == Phase.RECORDING && plan != null) write(() -> writer.add("volume_capture", now - startedMs, Json.of("ok", ok)));
    }

    /** A new activity label during a recording. */
    void mark(String id, String label, long now) {
        at = now;
        if (phase != Phase.RECORDING) return;
        long elapsed = now - startedMs;
        String activity = id == null || id.trim().isEmpty() ? "other" : id.trim();
        String shown = label == null ? "" : label.trim();
        if (write(() -> writer.add("activity_change", elapsed, Json.of("at_ms", elapsed, "activity_id", activity, "activity_label", shown)))) {
            activityId = activity;
            publish();
        }
    }

    @Override public void bytes(byte[] packet, long receivedAtMs) {
        receivedMs = receivedAtMs;
        frames.accept(packet, receivedAtMs);
    }

    @Override public void link(Link.State state, long now) {
        at = now;
        boolean on = state == Link.State.STREAMING;
        linkDropped = linkSeen && (state == Link.State.RECONNECTING || (state == Link.State.OFF && "lost".equals(link.why())));
        if (live != null) live.link(state, now);
        if (streaming && !on) {
            receivedMs = now;
            frames.flushPending();
            if (phase == Phase.RECORDING) row(now);   // what arrived up to the drop, as a second of its own
            frames.resetParserState();
        }
        if (on && !streaming) {
            last = new SecondStats.Second();
            stats.newConnection();
        }
        if (on) linkSeen = true;
        if (state == Link.State.OFF) {
            linkSeen = false;   // he switched it off, or there is no headset to look for: its absence is no fault
            frames.reset();
            stats.reset();
            rejected = 0L;
        }
        boolean changed = on != streaming;
        streaming = on;
        if (changed && phase == Phase.RECORDING) {
            write(() -> writer.add("link", now - startedMs, Json.of("subscribed", on, "device_kind", DEVICE)));
        }
        publish();
    }

    /** The next step of the grid, or the next change of a Research stretch when that comes first. */
    @Override public long due() { return plan == null ? nextTick : Math.min(nextTick, change()); }

    /** When the next Research stretch begins, or the timetable ends after the last one. */
    private long change() { return startedMs + plan.blockStartMs(block + 1); }

    /**
     * One step of the fixed 1,000 ms grid, or the change of a Research stretch at its own time,
     * whichever was due first, as the first app's handler runs its timers. When both fall at the same
     * moment, the second that ends is written first, and the change comes in a run of its own, on the
     * clock read after that write, as the first app's timer reads it when it runs: a slow write cannot
     * hide a late cue. A step that comes much too late starts the grid again from now.
     */
    @Override public void run(long now) {
        if (now < due()) return;
        at = now;
        receivedMs = now;
        frames.flushPendingIfIdle(now, 150L);
        if (plan != null && change() < nextTick) {   // the change was due before the next step
            research(now);
            publish();
            return;
        }
        if (phase == Phase.RECORDING) {
            boolean end = ending(now);
            if (end) frames.flushPending();   // the last second takes a held summary
            row(now);
            // A sitting ends in watch(). Research ends in the change's own run, and its last step gives no contact alert:
            // the first app ends the session before it looks at the contact (checkTimersAndFeedback).
            if (phase == Phase.RECORDING && !(end && plan != null)) watch(now);
        } else {
            long duration = Math.max(100L, now - previousTick);
            previousTick = now;
            last = stats.close(now, duration, streaming);
            if (live != null) live.closed(last);
            if (phase == Phase.REFERENCE) {
                builder.add(last);
                if (now - startedMs >= config.referenceSeconds() * 1000L) {   // by the clock: a late second does not make it longer
                    Reference made = builder.finish(platform.wallMs(), DEVICE, config.eyes, config.posture());
                    if (made != null) {
                        made.task = config.baselineTask;
                        made.dayState = config.dayState;
                    }
                    builder = null;
                    begin(made, true);   // without enough clean signal there is none, and the recording is its own reference
                    nextTick = now;   // its seconds are counted from its own start: a late end of the reference does not add a second
                }
            }
        }
        nextTick += 1000L;
        if (nextTick - now < 50L || nextTick - now > 1500L) nextTick = now + 1000L;
        publish();
    }

    /** Whether the recording ends at this step: its time is up, or the change of stretch that is due ends the session. */
    private boolean ending(long now) {
        if (plan == null) return targetMs > 0 && now - startedMs >= targetMs;
        return now >= change() && plan.evaluateAdvance(block, now - startedMs) != ResearchPlan.AdvanceAction.START_BLOCK;
    }

    /**
     * The change of stretch that is due: the next stretch with its cue, or the end of the session,
     * when the timetable is over or the change came too late (the first app's advanceResearch).
     */
    private void research(long now) {
        long elapsed = now - startedMs;
        int index = plan.blockAt(elapsed);
        ResearchPlan.AdvanceAction action = plan.evaluateAdvance(block, elapsed);
        if (action == ResearchPlan.AdvanceAction.NONE) return;
        if (action == ResearchPlan.AdvanceAction.START_BLOCK) {
            block = index;
            blockStartedMs = elapsed;
            String condition = plan.condition(index);
            long planned = plan.blockStartMs(index);
            if (!write(() -> writer.add("block", elapsed, Json.of("index", index, "condition", condition, "planned_start_ms", planned, "start_ms", elapsed,
                "start_delay_ms", Math.max(0L, elapsed - planned), "planned_end_ms", planned + plan.blockMs)))) return;
            String failed = platform.cue(plan.isEffort(index) ? Cue.EFFORT : Cue.USUAL);
            write(() -> writer.add("cue", elapsed, Json.of("index", index, "condition", condition, "dispatched", failed == null, "reason", failed)));
            return;
        }
        frames.flushPending();
        row(now);   // the part of a second since the last step, before the gap is written: no row comes after it
        if (phase != Phase.RECORDING) return;
        if (action == ResearchPlan.AdvanceAction.ABORT_TIMING_GAP) {
            int expected = block + 1;
            long planned = plan.blockStartMs(expected);
            if (!write(() -> writer.add("research_timing_gap", elapsed, Json.of("expected_block", expected, "actual_block", index,
                "planned_start_ms", planned, "elapsed_ms", elapsed)))) return;
        }
        platform.cue(Cue.END);
        close(action == ResearchPlan.AdvanceAction.COMPLETE ? "research_complete" : "research_timing_gap", false);
    }

    /** Opens the files. The recording's time starts now. */
    private void begin(Reference reference, boolean afterCountdown) {
        String uuid = platform.id();
        long wall = platform.wallMs();
        String stem = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date(wall)) + "-" + uuid.substring(0, 8);
        boolean research = !config.research.isEmpty();
        int minutes = config.length();
        ResearchPlan timetable = !research ? null : config.testRun
            ? ResearchPlan.create(config.research, ResearchPlan.blocksForMinutes(minutes), platform.seed(), ResearchPlan.TEST_LEAD_IN_MS, ResearchPlan.TEST_BLOCK_MS)
            : ResearchPlan.forMinutes(config.research, minutes, platform.seed());
        boolean reading = research && timetable.kind.equals("B");
        String place = research ? place(config) : config.place;
        Map<String, Object> start = Json.of(
            "app_version", platform.version(),
            "session_uuid", uuid,
            "wall_unix_ms", wall,
            "exercise", config.exerciseId(),
            "title", title,
            "category", config.category(),
            "body_point", place,
            "activity", research && config.activity.isEmpty() ? (reading ? Texts.READING : Texts.SITTING).toString() : config.activity,
            "activity_key", config.activityKey(),
            "eyes", config.eyes,
            "posture", config.posture(),
            "day_state", config.dayState,
            "baseline_task", config.baselineTask,
            "baseline_mode", reference != null ? "pre_session" : "none",
            "target_minutes", minutes,
            "sitting_minutes", sitting() ? minutes : 0,
            "aim_text", config.aim,
            "probe_profile", "manual",
            "random_prompts", false,
            "feedback_mode", "blind",
            "volume_keys_enabled", research,
            "device_kind", DEVICE,
            "native_sample_rate_hz", 512);
        if (research) {   // as the first app's PracticeLog writes a Research session
            List<String> order = new ArrayList<>();
            for (int i = 0; i < timetable.blocks(); i++) order.add(timetable.condition(i));
            Map<String, Object> about = Json.of("kind", timetable.kind, "body_place", place, "minutes", minutes, "lead_in_ms", timetable.leadInMs,
                "block_ms", timetable.blockMs, "blocks", timetable.blocks(), "seed", timetable.seed, "order", order,
                "cue_effort", "1x900ms_alarm", "cue_usual", "2x300ms_alarm");
            if (config.testRun) about.put("test_run", true);
            start.put("label_window_ms", 10_000);
            start.put("research", about);
        }
        try {
            writer = new Recording.Writer(directory, stem, start, reference);
        } catch (IOException notOpened) {
            writer = null;
            phase = Phase.IDLE;
            note = Note.NOT_OPENED;
            link.keep(false, at);
            platform.alert(false);   // after a reference his eyes are closed
            return;
        }
        phase = Phase.RECORDING;
        referenceMade = reference != null;
        startedMs = at;
        targetMs = minutes > 0 && !research ? minutes * 60_000L : -1L;   // Research ends by its timetable
        rejected = frames.rejectedChecksums();
        noSignalSec = 0;
        lastAlertMs = -60_000L;
        plan = timetable;
        block = -1;
        catches = 0;
        lastCatchMs = -CATCH_GUARD_MS;
        if (!write(() -> writer.add("link", 0L, Json.of("subscribed", streaming, "device_kind", DEVICE)))) return;
        if (sitting() && platform.bellOn()) platform.bell(true);
        else if (afterCountdown && config.referenceSec > 0) platform.bell(false);   // the guide's two pulses when the chosen countdown ends
    }

    /** A sitting, the one kind with the bell. Research is announced only by its cues, as in the first app. */
    private boolean sitting() { return "sitting".equals(config.category()); }

    private static String place(Config c) { return c.place.trim().isEmpty() ? Texts.BELLY.toString() : c.place.trim(); }

    /** The title of a Research session, the first app's ("Έρευνα Α · Κοιλιά · 10′"): its start record's, and its notification's from the tap on. */
    static String researchTitle(Config c) {
        String place = place(c);
        return ("B".equals(c.research) ? Texts.RESEARCH_B + place + Texts.PLUS_READING : Texts.RESEARCH_A + place) + " · " + ResearchPlan.clampMinutes(c.minutes) + "′";
    }

    /** The first app's name of a place in an exercise id: lower case, letters and digits, one "_" for anything else. */
    static String slug(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.trim().toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) out.append(c);
            else if (out.length() > 0 && out.charAt(out.length() - 1) != '_') out.append('_');
        }
        String made = out.toString().replaceAll("_+$", "");
        return made.isEmpty() ? "other" : made;
    }

    /** Writes the second that ends now. */
    private void row(long now) {
        long duration = Math.max(0L, now - previousTick);
        previousTick = now;
        SecondStats.Second second = stats.close(now, Math.max(1L, duration), streaming);
        long bad = Math.max(0L, frames.rejectedChecksums() - rejected);
        rejected = frames.rejectedChecksums();
        // A sliver of time with nothing in it (a stop right after a tick) is not a second.
        if (duration < 100L && second.rawCount == 0 && second.summaryCount == 0) return;
        last = second;
        if (live != null) live.closed(last);
        write(() -> writer.second(second, now - startedMs, bad));
    }

    /** After each second of a recording: the end of its time, and the alert. */
    private void watch(long now) {
        long elapsed = now - startedMs;
        if (targetMs > 0 && elapsed >= targetMs) {
            close(sitting() ? "sitting_timer_complete" : "timer_complete", false);
            return;
        }
        // In Research the link is needed from the start, any contact value but 0 is poor, and so few samples that the second cannot
        // be used are a fault too (the first app's evaluateStreamHealth).
        boolean poor = plan != null ? last.poorSignal != 0 : last.poorSignal < 0 || last.poorSignal > 50;
        String fault = !streaming ? (linkSeen || plan != null ? "no_link" : null) : last.rawCount == 0 ? "no_samples" : poor ? "poor_contact"
            : plan != null && !last.dataSufficient ? "few_samples" : null;
        if (fault == null) {
            noSignalSec = 0;
            return;
        }
        noSignalSec++;
        // A day recording has breaks on purpose: the screen says it, the phone does not pulse.
        if (config.day || noSignalSec < NO_SIGNAL_ALERT_SEC || elapsed - lastAlertMs < ALERT_AGAIN_MS) return;
        lastAlertMs = elapsed;
        platform.alert(plan != null);
        int seconds = noSignalSec;
        Object contact = streaming && last.poorSignal >= 0 ? (Object) last.poorSignal : null;
        write(() -> writer.add("contact_alert", elapsed, Json.of("reason", fault, "seconds", seconds, "poor_signal", contact)));
    }

    private interface Write {
        void run() throws IOException;
    }

    /** Every record goes through here. One that cannot be written ends the recording. */
    private boolean write(Write record) {
        try {
            record.run();
            return true;
        } catch (IOException failed) {
            close("write_failed", true);
            return false;
        }
    }

    /**
     * The one way out of a recording. The writer closes the file with its end record; when that
     * cannot be written, or a record before it could not, the file is closed at its last whole record
     * and he gets the alert in place of the closing bell.
     */
    private void close(String reason, boolean writeFailed) {
        phase = Phase.CLOSING;
        publish();
        File file = writer.jsonl;
        boolean closedByWriter = !writeFailed;
        if (closedByWriter) {
            try {
                writer.end(reason, at - startedMs);
            } catch (IOException failed) {
                closedByWriter = false;
            }
        }
        if (!closedByWriter) {
            writer.abandon();
            Recording.recover(file, reason);
        }
        note = !closedByWriter ? Note.WRITE_FAILED : reason.equals("research_timing_gap") ? Note.TIMING_GAP
            : writer.rawFailed() ? Note.SAVED_WAVE_INCOMPLETE : Note.SAVED;
        writer = null;
        lastFile = file;
        phase = Phase.IDLE;
        plan = null;
        noSignalSec = 0;
        link.keep(false, at);
        if (!closedByWriter) platform.alert(false);
        else if (sitting() && platform.bellOn()) platform.bell(true);
        else if (reason.equals("sitting_timer_complete") || reason.equals("timer_complete")) platform.bell(false);
        publish();
    }

    private void publish() {
        Snapshot s = new Snapshot();
        s.phase = phase;
        s.session = session;
        s.activityId = activityId;
        s.link = link.state();
        s.linkWhy = link.why();
        s.note = note;
        s.day = config.day;
        s.elapsedMs = phase == Phase.RECORDING || phase == Phase.CLOSING ? previousTick - startedMs : 0L;
        s.targetMs = phase != Phase.RECORDING ? -1L : plan != null ? plan.totalMs() : targetMs;
        s.research = config.research;
        s.place = place(config);
        s.block = plan != null ? block : -1;
        s.effort = plan != null && block >= 0 && plan.isEffort(block);
        s.catches = catches;
        s.title = phase != Phase.IDLE ? title : "";
        s.referenceSec = config.referenceSeconds();
        s.referenceLeftSec = phase == Phase.REFERENCE ? s.referenceSec - (int) ((previousTick - startedMs) / 1000L) : 0;
        s.referenceCleanSec = builder == null ? 0 : builder.cleanSeconds();
        s.baselineTask = config.baselineTask;
        s.eyes = config.eyes;
        s.referenceMade = referenceMade;
        s.poorSignal = streaming ? last.poorSignal : -1;
        s.batteryPct = streaming ? last.batteryPct : -1;
        s.rawFrames = frames.rawFrames();
        s.summaryFrames = frames.summaryFrames();
        s.gravityFrames = frames.gravityFrames();
        s.signalLost = noSignalSec >= NO_SIGNAL_ALERT_SEC;
        s.linkDropped = linkDropped;
        s.wave = streaming ? last.samples : null;
        s.file = lastFile;
        s.runningFile = writer == null ? null : writer.jsonl;
        snapshot = s;
        platform.changed();
    }
}
