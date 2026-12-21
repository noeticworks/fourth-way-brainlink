package gr.fourthway.brainlink2;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** HistoryPane 63-235 and PracticeActivity 412-435. These rules also apply to older recordings. */
final class History {
    static final int ALL = 0, EXERCISES = 1, DAY = 2;

    static boolean matches(int filter, String category) {
        boolean day = "day_monitor".equals(category);
        return filter == ALL || (filter == DAY) == day;
    }

    static String waveformLabel(Map<String, Object> summary) {
        return Json.bool(summary, "hasRawWaveform", false)
            ? Texts.WAVEFORM + " " + Json.integer(summary, "waveformPercent", 0) + "%" : Texts.STATES[5].toString();
    }

    static final class ContactRun {
        final long start;
        final boolean good;
        long end;
        ContactRun(long start, boolean good) { this.start = start; this.good = good; }
    }

    static List<ContactRun> contactRuns(List<Recording.Row> rows) {
        List<ContactRun> good = new ArrayList<>(), poor = new ArrayList<>();
        ContactRun last = null;
        for (Recording.Row row : rows) {
            long start = row.elapsedMs - row.durationMs;
            if (last == null || last.good != row.clean || start > last.end || row.elapsedMs - last.end > 1500) {
                last = new ContactRun(start, row.clean);
                (row.clean ? good : poor).add(last);
            }
            last.end = row.elapsedMs;
        }
        good.addAll(poor);  // paint a short contact loss on top of neighboring subpixel runs
        return good;
    }

    static String catches(int count) {
        return count + " " + (count == 1 ? Texts.CATCH.toString() : Texts.CATCH_PLURAL.toString());
    }

    private static Texts.T kindName(String category) {
        switch (category) {
            case "day_monitor": return Texts.DAY;
            case "research": return Texts.RESEARCH;
            case "sitting": return Texts.SITTING;
            case "body_point": return Texts.KINDS[Practice.BODY];
            case "control_usual": return Texts.COMPARISON;
            case "custom": return Texts.KINDS[Practice.OWN];
            default: return null;
        }
    }

    static String kind(String category) {
        Texts.T name = kindName(category);
        return (name != null ? name : Texts.PRACTICE).toString();
    }

    static String title(String title, String category) {
        String name = title.trim();
        Texts.T kindTitle = kindName(name);
        if (kindTitle != null) return kindTitle.toString();
        if (name.isEmpty() || name.equals(category) || ("custom".equals(category) && name.equals("own_exercise"))
            || ("control_usual".equals(category) && name.startsWith("usual_"))
            || ("body_point".equals(category) && name.startsWith("body_") && name.contains("__"))
            || ("research".equals(category) && name.matches("research_[ab]_.*"))) return kind(category);
        if ("sitting".equals(category) && name.matches("sitting_[0-9]+m")) return Texts.SITTING + " " + name.substring(8, name.length() - 1) + "′";
        return name;
    }

    /** Loaded once for the dialog, off the UI thread. The views share these exact core windows and the same review. */
    static final class Session {
        final Summary summary;
        final String title;
        final List<Recording.Row> rows;
        final int waveform, planned, sensingClean, usualClean;
        final boolean hasBaseline;
        final Map<String, Object> research;
        final List<Map<String, Object>> blocks;
        final Review review;
        final Ai.Report aiReport, localReport;

        static Session read(File file) throws IOException { return read(file,true); }

        static Session read(File file, boolean withReports) throws IOException {
            if (!file.isFile()) throw new IOException("Recording missing");
            int failures = Recording.readFailures();
            Recording recording = Recording.read(file);
            Session session = new Session(file, recording, Summary.of(file, recording), withReports);
            if (failures != Recording.readFailures()) throw new IOException("Could not read recording");
            return session;
        }

        @SuppressWarnings("unchecked") // ResearchTable constructs this list of JSON objects.
        private Session(File file, Recording recording, Summary s, boolean withReports) {
            summary = s;
            hasBaseline = recording.reference != null;
            title = title(s.title, s.category);
            rows = recording.rows;
            rows.sort(Comparator.comparingLong(row -> row.elapsedMs));
            waveform = Summary.waveformPercent(rows, recording.durationMs);
            research = ResearchTable.read(file, recording, true);
            if (research != null && research.get("fault") == null && !ResearchTable.usable(research))
                research.put("fault", Json.lng(Json.obj(research,"left_out"),"unpaired_stretch",0) > 0
                    ? "missing_one_condition" : "no_clean_windows");
            blocks = research == null ? Collections.emptyList() : (List<Map<String, Object>>) research.get("blocks");
            sensingClean = ResearchTable.cleanInBlocks(rows, blocks, "effort");
            usualClean = ResearchTable.cleanInBlocks(rows, blocks, "usual");
            Map<String, Object> plan = recording.research;
            int count = plan == null ? 0 : Json.integer(plan, "blocks", 0);
            planned = count > 0 || plan == null || !(plan.get("order") instanceof List) ? count : ((List<?>) plan.get("order")).size();
            aiReport = withReports ? Ai.loadAnalysis(file) : null;
            localReport = withReports ? Ai.loadLocalReport(file) : null;
            Review saved = Review.load(file);
            review = saved == null ? new Review() : saved;
            if (saved == null) {
                review.eyes = s.eyes;
                review.posture = s.posture;
                review.dayState = s.dayState;
                review.explicit = true;
            }
            review.ensureDefaultSegments(s.durationMs);
        }
    }

    /** Lightweight phone-only cache. No chart windows or editable badges are cached. */
    static Map<String, Object> card(Session session) {
        Summary s = session.summary;
        List<Object> strip = new ArrayList<>();
        for (Summary.Phase p : s.phases) strip.add(Json.of("state", p.state,"startMs", p.startMs,"endMs", p.endMs));
        return Json.of("category", s.category,"title", s.title,"wallUnixMs", s.wallUnixMs,"durationMs", s.durationMs,
            "hasRawWaveform", s.hasRawWaveform,"waveformPercent", session.waveform,"phases", strip,
            "hasBaseline", session.hasBaseline,"baselineTask", s.baselineTask,"dayState", s.dayState,
            "complete", s.complete,"truncatedOrMalformed", s.truncatedOrMalformed,"catchCount", s.catches.size(),
            "fault", session.research == null ? "" : Json.str(session.research,"fault",""));
    }

    enum Tone { SAGE, GOLD, SLATE_BLUE, TERRACOTTA, DIM, BORDER }

    static Tone phaseTone(String state) {
        if (Windows.SETTLED.equals(state)) return Tone.SAGE;
        if (Windows.ACTIVE.equals(state)) return Tone.GOLD;
        if (Windows.DROWSY.equals(state)) return Tone.SLATE_BLUE;
        if (Windows.NOISY.equals(state)) return Tone.TERRACOTTA;
        return Windows.UNAVAILABLE.equals(state) ? Tone.DIM : Tone.BORDER;
    }

    /** PracticeService 577-596, 1338-1356. The service sees every transition, even without a window. */
    static final class Finished {
        private final java.util.function.Consumer<String> store;
        private Recorder.Phase previous = Recorder.Phase.IDLE;
        private String pending;

        Finished(String restored, java.util.function.Consumer<String> store) {
            pending = restored == null ? "" : restored;
            this.store = store;
        }

        synchronized void update(Recorder.Phase phase, Recorder.Note note, File file) {
            boolean ended = previous == Recorder.Phase.RECORDING || previous == Recorder.Phase.CLOSING;
            if (phase != Recorder.Phase.IDLE && previous == Recorder.Phase.IDLE) set("");
            if (phase == Recorder.Phase.IDLE && ended && file != null && (note == Recorder.Note.SAVED
                || note == Recorder.Note.SAVED_WAVE_INCOMPLETE || note == Recorder.Note.TIMING_GAP)) set(file.getAbsolutePath());
            previous = phase;
        }

        synchronized File take(Recorder.Phase phase) {
            if (phase != Recorder.Phase.IDLE || previous != Recorder.Phase.IDLE || pending.isEmpty()) return null;
            File file = new File(pending);
            set("");
            return file;
        }

        private void set(String path) {
            if (path.equals(pending)) return;
            store.accept(path);
            pending = path;
        }
    }

    /** Work on the phone's directory and this installation's summary cache only. */
    static void delete(File log, File cache) throws IOException {
        synchronized (Review.class) {
            for (String suffix : new String[]{".raw16", ".review.json", ".analysis.json", ".local_report.json"})
                Files.deleteIfExists(Review.companion(log, suffix).toPath());
            File dir = log.getParentFile();
            File[] files = dir == null ? null : dir.listFiles();
            if (files != null) for (String suffix : new String[]{".review.json", ".analysis.json", ".local_report.json"}) {
                String prefix = Review.companion(log, suffix).getName() + ".corrupt-";
                for (File f : files) if (f.getName().startsWith(prefix)) Files.deleteIfExists(f.toPath());
            }
            Files.deleteIfExists(cache.toPath());
            Files.deleteIfExists(log.toPath());  // retain a retryable row until its companions are gone
        }
    }
}
