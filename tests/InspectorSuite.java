package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

final class InspectorSuite {
    static void run() throws Exception {
        boolean greek = Texts.greek;
        File dir = Files.createTempDirectory("fw2-inspector-").toFile();
        try {
            Texts.greek = false;
            companions(dir);
            contactRuns(); zoom(); segments(); buckets(); files(dir); history(); finished(); researchCoverage(); recording(dir); sessionSignal(dir);
            trailingHistory(dir);
        } finally {
            Texts.greek = greek;
            for (File f : dir.listFiles()) Files.delete(f.toPath());
            Files.delete(dir.toPath());
        }
    }

    private static void contactRuns() {
        java.util.List<Recording.Row> rows = new java.util.ArrayList<>();
        long[][] seconds = {{1000,1000,1},{2000,1000,1},{3000,1000,0},{4000,1000,1},
            {5000,900,1},{7000,2000,1},{7200,200,1},{7400,200,0}};
        for (long[] second : seconds) {
            Recording.Row r = new Recording.Row(); r.elapsedMs = second[0]; r.durationMs = second[1]; r.clean = second[2] == 1;
            rows.add(r);
        }
        java.util.List<History.ContactRun> runs = History.contactRuns(rows);
        long[][] expected = {{0,2000,1},{3000,4000,1},{4100,5000,1},{5000,7200,1},{2000,3000,0},{7200,7400,0}};
        Suites.check(runs.size() == expected.length, "contact runs split at holes and timestamps more than 1500 ms apart");
        for (int i=0; i<Math.min(runs.size(),expected.length); i++) {
            History.ContactRun run=runs.get(i);
            Suites.check(run.start == expected[i][0] && run.end == expected[i][1] && run.good == (expected[i][2]==1),
                "draw good first, brief losses last, with partial final duration, run "+i);
        }
    }

    // SessionAnalyzer 388-428. Ten-second windows, with only the fourth and fifth connected.
    private static void zoom() {
        Summary s = new Summary();
        Suites.check(Summary.firstActiveWindowIndex(null) == -1 && Summary.firstActiveWindowIndex(s) == -1
            && Arrays.equals(Summary.activeSignalRange(s), new long[]{0, 0}) && !Summary.shouldOfferSignalZoom(s), "empty session");
        s.durationMs = 100000;
        for (int i = 0; i < 10; i++) {
            Windows.Window w = new Windows.Window();
            w.startMs = i * 10000L; w.endMs = w.startMs + 10000; s.windows.add(w);
        }
        Suites.check(Summary.firstActiveWindowIndex(s) == 0 && Arrays.equals(Summary.activeSignalRange(s), new long[]{0, 100000})
            && !Summary.shouldOfferSignalZoom(s), "all disconnected retains whole range");
        s.windows.get(3).state = Windows.NOISY; s.windows.get(4).state = Windows.SETTLED;
        Suites.check(Summary.firstActiveWindowIndex(s) == 3 && Arrays.equals(Summary.activeSignalRange(s), new long[]{20000, 60000})
            && Summary.shouldOfferSignalZoom(s), "one window margin includes noisy signal");
        ChartCursor cursor = new ChartCursor(s);
        Suites.check(cursor.selected == 3, "both panels initially inspect the first connected window");
        cursor.selectTime(90000);
        Suites.check(cursor.selected == 8, "a tie between window centres selects the earlier one");
        cursor.range(20000, 60000);
        Suites.check(cursor.start == 20000 && cursor.end == 60000 && cursor.selected == 5, "zoom brings a scrubbed cursor back into the displayed range");
        cursor.selectTime(44000);
        Suites.check(cursor.selected == 4, "either plot selects the same time");
        cursor.range(0, s.durationMs);
        Suites.check(cursor.selected == 4, "returning to the full range keeps the exact window");
        s.windowSizeMs = 26000;
        Suites.check(Arrays.equals(Summary.activeSignalRange(s), new long[]{4000, 76000}) && !Summary.shouldOfferSignalZoom(s), "exactly 72% does not offer zoom");
        for (Windows.Window w : s.windows) w.state = Windows.ACTIVE;
        Suites.check(Summary.firstActiveWindowIndex(s) == 0 && Arrays.equals(Summary.activeSignalRange(s), new long[]{0, 100000})
            && !Summary.shouldOfferSignalZoom(s), "all connected");
        s.durationMs = 30000;
        Suites.check(!Summary.shouldOfferSignalZoom(s), "short session");
    }

    private static void slots(long duration, int count, long firstEnd, String label) {
        Review r = new Review(); r.ensureDefaultSegments(duration);
        Suites.check(r.segments.size() == count && (count == 0 || (r.segments.get(0).startMs == 0
            && r.segments.get(0).endMs == firstEnd && r.segments.get(0).label.equals(label)
            && r.segments.get(count - 1).endMs <= duration)), "default period count, length and label at " + duration);
        r.ensureDefaultSegments(duration);
        Suites.check(r.segments.size() == count && !r.hasContent(), "unmarked defaults survive reopening");
    }

    private static void segments() {
        slots(19999, 0, 0,""); slots(20000, 1, 20000,"00:00–00:20"); slots(210000, 7, 30000,"00:00–00:30");
        slots(215000, 7, 30000,"00:00–00:30"); slots(300000, 5, 60000,"0–1′");
        slots(720000, 10, 72000,"0–1′"); slots(3600000, 6, 600000,"0–10′");
        slots(7200000, 4, 1800000,"00:00–30:00");
    }

    private static void buckets() {
        String[] states = {"","body_calm","body_effort","thoughts","daydream","drowsy",""};
        for (int i=0;i<states.length - 1;i++) Suites.check(Review.nextCycleState(states[i]).equals(states[i + 1]), "period cycle " + i);
        String[] old = {" deep ","partial","lost","unrecognised"};
        for (int i=0;i<old.length;i++) Suites.check(Review.normalizeBucket(old[i]).equals(i == 3 ? "" : states[i + 1]), "legacy bucket " + i);
        Review r = new Review(); r.eyes="open"; r.posture="sitting"; r.comment="  "; r.ensureDefaultSegments(30000);
        Suites.check(!r.hasContent(), "context alone does not earn a review badge");
        r.segments.get(0).state="drowsy";
        Suites.check(r.hasContent(), "one marked period earns a badge");
        r.overallPresence="mixed"; r.dayState="stressed"; r.bodyFeeling="heavy";
        Suites.check(Review.tagsLine(r).equals("Shifts / Mixed · Stressed / Tense · Heavy / sleepy"), "ordered bilingual journal tags");
        Texts.greek=true;
        Suites.check(Review.tagsLine(r).equals("Εναλλαγές · Ένταση / Στρες · Βαρύ / νύστα"), "Greek journal tags");
        Texts.greek=false;
    }

    private static void companions(File dir) throws Exception {
        File missing = new File(dir,"absent");
        Review.healCompanions(missing);
        Review.healCompanions(new File(dir.getPath()) {
            @Override public File[] listFiles(java.io.FilenameFilter filter) {
                Suites.check(!Thread.holdsLock(Review.class), "listing companions leaves observation snapshots unblocked");
                return super.listFiles(filter);
            }
        });
        Suites.check(!missing.exists() && dir.list().length == 0, "startup ignores missing and empty directories");
        File log = new File(dir,"atomic.jsonl"), target = Review.reviewFileFor(log);
        Files.createFile(log.toPath());
        Path path = target.toPath();
        byte[] old = {0, -1, 10, 13};
        Files.write(path,old);
        Path original = Files.createLink(dir.toPath().resolve("original"),path);
        Map<String,Object> next = Json.of("comment","νέο");
        Suites.check(!Review.writeCompanion(log,target,next,() -> { throw new java.io.IOException("cannot preserve"); })
            && Files.isSameFile(original,path) && Suites.sorted(dir,".tmp").isEmpty(), "failed preserve leaves the old file and no temp");
        Suites.check(Review.writeCompanion(log,target,next,() -> {
            Suites.check(Arrays.equals(old,Files.readAllBytes(path)), "old file intact until the atomic move");
            File[] temps = dir.listFiles((d,n) -> n.startsWith(target.getName()+".") && n.endsWith(".tmp"));
            Suites.check(temps.length == 1 && Arrays.equals(Files.readAllBytes(temps[0].toPath()),
                (Json.write(next)+"\n").getBytes(StandardCharsets.UTF_8)), "complete sibling ready before replacement");
        }) && !Files.isSameFile(original,path) && Arrays.equals(old,Files.readAllBytes(original))
            && Suites.text(target).equals(Json.write(next)+"\n") && Suites.sorted(dir,".tmp").isEmpty(), "replace atomically without temp residue");
        boolean posix = Files.getFileAttributeView(path,PosixFileAttributeView.class) != null;
        if (posix) Suites.check(groupOnly(path), "new companion readable by group without world read");
        long mtime = 1_600_000_000_000L;
        for (String suffix : Arrays.asList(".review.json",".analysis.json",".local_report.json")) {
            File file = Review.companion(log,suffix);
            Path p = Files.write(file.toPath(),old);
            if (posix) Files.setPosixFilePermissions(p,PosixFilePermissions.fromString("rw-------"));
            Files.setLastModifiedTime(p,java.nio.file.attribute.FileTime.fromMillis(mtime));
            Path before = Files.createLink(dir.toPath().resolve("before"+suffix+".bak"),p);
            Review.healCompanions(dir);
            Suites.check(Arrays.equals(old,Files.readAllBytes(p)) && file.lastModified() == mtime, "exact bytes and mtime survive repair " + suffix);
            Suites.check(posix ? !Files.isSameFile(before,p) && groupOnly(p) : Files.isSameFile(before,p),
                "repair 0600 only on POSIX " + suffix);
            Path after = Files.createLink(dir.toPath().resolve("after"+suffix+".bak"),p);
            Review.healCompanions(dir);
            Suites.check(Files.isSameFile(after,p) && Suites.sorted(dir,".tmp").isEmpty(), "readable companion never rewritten " + suffix);
        }
    }

    private static boolean groupOnly(Path path) throws java.io.IOException {
        java.util.Set<PosixFilePermission> mode = Files.getPosixFilePermissions(path);
        return mode.contains(PosixFilePermission.GROUP_READ) && !mode.contains(PosixFilePermission.OTHERS_READ);
    }

    private static void files(File dir) throws Exception {
        File log = new File(dir,"morning.v2.jsonl"), companion = Review.reviewFileFor(log);
        Review r = new Review();
        Suites.check(companion.getName().equals("morning.v2.review.json") && Review.load(log) == null
            && !Review.save(log, r) && !companion.exists(), "companion name, missing recording refuses orphan");
        Suites.check(Review.preserveUnreadable(null) == null && Review.preserveUnreadable(new File(dir,"wrong.txt")) == null, "nothing to preserve without a recording name");
        Files.createFile(log.toPath());
        byte[] damaged = "{broken".getBytes(StandardCharsets.UTF_8);
        Files.write(companion.toPath(), damaged);
        Suites.check(Review.load(log) == null, "broken review readable as absent");
        r.eyes="open"; r.posture="active"; r.overallPresence="body_effort"; r.bodyFeeling="restless"; r.dayState="calm"; r.comment="first";
        r.ensureDefaultSegments(60000); r.segments.get(1).state="drowsy";
        Suites.check(Review.save(log, r), "save over unreadable companion");
        File[] kept = dir.listFiles((d, n)->n.startsWith("morning.v2.review.json.corrupt-"));
        Suites.check(kept.length == 1 && Arrays.equals(Files.readAllBytes(kept[0].toPath()), damaged), "damaged original preserved byte for byte");
        Map<String, Object> json = Json.object(Suites.text(companion));
        Suites.check(json.keySet().equals(new java.util.HashSet<>(Arrays.asList("version","updated_unix_ms","eyes","posture","day_state",
            "body_feeling","overall_presence","comment","segments"))) && Json.lng(json,"version", 0) == 2, "first-app review keys and version");
        Review read=Review.load(log);
        Suites.check(read.updatedUnixMs>0 && read.eyes.equals("open") && read.posture.equals("active") && read.overallPresence.equals("body_effort")
            && read.bodyFeeling.equals("restless") && read.dayState.equals("calm") && read.comment.equals("first")
            && read.segments.size() == 2 && read.segments.get(1).state.equals("drowsy") && read.segments.get(1).startMs == 30000
            && read.segments.get(1).endMs == 60000 && read.segments.get(1).label.equals("00:30–01:00"), "two-axis round trip");
        Today t = new Today(new TodaySuite.Memory(), true, Collections.emptyList(), Collections.emptyList());
        Journal j = new JournalSuite.Memory().open(t);
        for (String comment : Arrays.asList("first","edited","")) {
            read.comment=comment; Suites.check(Review.save(log, read) && Review.load(log).writeJournal(j, log,"Morning", 123), "save linked observation " + comment);
            Suites.check(comment.isEmpty() ? j.entries().isEmpty() : j.entries().size() == 1 && j.entries().get(0).text.equals(comment)
                && j.entries().get(0).timeMs == 123 && j.entries().get(0).key.equals("morning.v2.jsonl#post_review")
                && j.entries().get(0).tags.equals("Presence in tension / effort · Calm · Restless"), "journal reflects saved observation");
        }
        Review screen = new Review();
        Review empty = screen.copy();
        screen.dayState = "calm"; // History prefills this even before the first comment.
        Review earlier = screen.copy();
        screen.comment = "Steady attention";
        screen.overallPresence = "body_calm";
        Review later = screen.copy();
        Suites.check(!Review.stale(log,empty) && !Review.stale(log,earlier), "a later tap alone does not supersede a report");
        Suites.check(Boolean.TRUE.equals(Review.store(log, later, j, "Morning", 200)), "later tap saves first");
        Suites.check(Review.stale(log,earlier) && Review.stale(log,empty), "a saved observation supersedes both prefilled and empty Analyse snapshots");
        Suites.check(!Review.stale(log,later) && !Review.stale(log,screen) && !Review.stale(log,null), "latest, unsnapshotted and absent observations are not stale");
        Suites.check(Review.current(log, later) == later, "Analyse keeps the latest snapshot");
        Suites.check(Review.current(log, screen) == screen, "Analyse keeps an unsnapshotted observation");
        Suites.check(Review.current(log, null) == null, "Analyse keeps an absent observation");
        for (Review snapshot : Arrays.asList(earlier, empty)) {
            Review current = Review.current(log, snapshot);
            Suites.check(current != null && current.comment.equals("Steady attention") && current.overallPresence.equals("body_calm"),
                "Analyse loads the newer saved comment and rating for a " + (snapshot == empty ? "blank" : "prefilled") + " snapshot");
        }
        Suites.check(Boolean.TRUE.equals(Review.store(log, earlier, j, "Morning", 200)), "late arrival of the earlier tap succeeds");
        Review stored = Review.load(log);
        Suites.check(stored != null && stored.comment.equals("Steady attention") && stored.overallPresence.equals("body_calm"),
            "earlier tap cannot overwrite the saved comment or rating");
        Suites.check(j.entries().size() == 1 && j.entries().get(0).text.equals("Steady attention")
            && j.entries().get(0).key.equals("morning.v2.jsonl#post_review"), "earlier empty comment cannot delete the journal entry");

        screen.comment = "Attention shifted";
        screen.overallPresence = "mixed";
        Review newest = screen.copy();
        Suites.check(Boolean.TRUE.equals(Review.store(log, newest, j, "Morning", 200)), "a third tap can update the observation");
        File alias = new File(new File(dir, "."), log.getName());
        Suites.check(Review.stale(alias,later) && !Review.stale(alias,newest), "staleness follows the normalized recording path");
        Suites.check(Boolean.TRUE.equals(Review.store(alias, earlier, j, "Morning", 200)), "the same log reached through a dot has the same order");
        stored = Review.load(log);
        Suites.check(stored != null && stored.comment.equals("Attention shifted") && stored.overallPresence.equals("mixed"),
            "the newest comment and rating replace the previous ones");
        Suites.check(j.entries().size() == 1 && j.entries().get(0).text.equals("Attention shifted"),
            "the newest comment updates the linked journal entry");

        File missing = new File(dir, "missing.jsonl");
        Suites.check(Review.store(missing, newest, j, "Other", 300) == null, "a missing log refuses the snapshot");
        Suites.check(!Review.stale(missing,later), "another log and a failed save do not cancel this report");
        Files.createFile(missing.toPath());
        Suites.check(Boolean.TRUE.equals(Review.store(missing, later, j, "Other", 300)), "an earlier snapshot can save after the failed write");
        stored = Review.load(missing);
        Suites.check(stored != null && stored.comment.equals("Steady attention") && stored.overallPresence.equals("body_calm"),
            "a failed save does not advance the order for that log");
        Files.delete(companion.toPath());
        Suites.check(Review.current(log, earlier) == earlier, "missing newer observation falls back to the Analyse snapshot");
        Files.write(companion.toPath(), damaged);
        Suites.check(Review.current(log, earlier) == earlier, "unreadable newer observation falls back to the Analyse snapshot");
        Files.write(companion.toPath(),"{\"overall_presence\":\"deep\",\"segments\":[{\"state\":\"lost\"}]}".getBytes(StandardCharsets.UTF_8));
        Suites.check(Review.load(log).overallPresence.equals("body_calm") && Review.load(log).segments.get(0).state.equals("thoughts"), "legacy companion opens canonically");
    }

    private static void researchCoverage() {
        java.util.List<Recording.Row> rows = new java.util.ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            Recording.Row row = new Recording.Row();
            row.elapsedMs = i * 1000; row.clean = i != 2;
            rows.add(row);
        }
        java.util.List<Map<String, Object>> blocks = Arrays.asList(Json.of("start_ms", 1000,"end_ms", 3000,"condition","effort"),
            Json.of("start_ms", 3000,"end_ms", 5000,"condition","usual"));
        // Seconds end at 2 and 3 in sensing (one clean), at 4 and 5 as usual (both clean). The lead-in is excluded.
        Suites.check(ResearchTable.cleanInBlocks(rows, blocks,"effort") == 50 && ResearchTable.cleanInBlocks(rows, blocks,"usual") == 100
            && ResearchTable.cleanInBlocks(rows, Collections.emptyList(),"effort") == -1, "research waveform coverage by stretch condition");
    }

    private static void recording(File dir) throws Exception {
        LiveSuite.Rig rig = new LiveSuite.Rig(dir, 0);
        rig.connect();
        rig.recorder.start(Practice.day(0, 0), rig.now);
        rig.advance(30000);
        rig.recorder.stop("participant", rig.now);
        File log = rig.recorder.snapshot().file;
        History.Session session = History.Session.read(log);
        Suites.check(session.summary.toJson().equals(Summary.of(log).toJson()) && !Json.object(session.summary.toJson()).containsKey("waveformPercent"),
            "inspector uses the frozen core summary, waveform coverage belongs in the phone cache");
        Suites.check(session.summary.durationMs == 30000 && session.summary.category.equals("day_monitor") && session.waveform == 0
            && !session.rows.isEmpty() && !session.summary.windows.isEmpty() && session.research == null, "open a completed stand-in recording");
        Suites.check(Summary.firstActiveWindowIndex(session.summary) == 0 && Arrays.equals(Summary.activeSignalRange(session.summary), new long[]{0, 30000})
            && !Summary.shouldOfferSignalZoom(session.summary), "stand-in with no packets opens at the full range");
        File cache = new File(dir,"phone-cache.json"), backup = new File(dir,"other.jsonl");
        Files.createFile(cache.toPath()); Files.createFile(backup.toPath());
        String[] suffixes = {".review.json",".analysis.json",".local_report.json"};
        for (String suffix : suffixes) Files.createFile(Review.companion(log, suffix).toPath());
        // A filesystem refusal must leave the recording listed, so deleting it can be retried.
        File blocked = Review.companion(log,".analysis.json"), child = new File(blocked,"occupied");
        Files.delete(blocked.toPath()); Files.createDirectory(blocked.toPath()); Files.createFile(child.toPath());
        try { History.delete(log, cache); } catch (java.io.IOException expected) { }
        Suites.check(log.isFile(), "failed companion deletion keeps the recording available to retry");
        Files.delete(child.toPath()); Files.delete(blocked.toPath());
        File c1 = new File(dir, Review.companion(log, ".review.json").getName() + ".corrupt-111");
        File c2 = new File(dir, Review.companion(log, ".analysis.json").getName() + ".corrupt-222");
        File c3 = new File(dir, Review.companion(log, ".local_report.json").getName() + ".corrupt-333");
        File otherCorrupt = new File(dir, Review.companion(backup, ".review.json").getName() + ".corrupt-999");
        for (File cf : new File[]{c1, c2, c3, otherCorrupt}) Files.createFile(cf.toPath());
        History.delete(log, cache);
        Suites.check(!log.exists() && !Review.companion(log,".raw16").exists() && !cache.exists() && backup.exists(), "delete the phone session and cache only");
        for (String suffix : suffixes) Suites.check(!Review.companion(log, suffix).exists(), "delete companion " + suffix);
        Suites.check(!c1.exists() && !c2.exists() && !c3.exists() && otherCorrupt.isFile(), "delete preserved corrupt companions of deleted recording only");
        Suites.check(Texts.DELETE_ASK.en.equals("Delete this recording's files from the phone? Copies on your PC and saved journal notes stay.")
            && Texts.DELETE_ASK.el.equals("Να σβηστούν τα αρχεία αυτής της καταγραφής από το κινητό; Ό,τι έχει αντιγραφεί στον υπολογιστή και οι αποθηκευμένες σημειώσεις του ημερολογίου μένουν."),
            "honest delete prompt in both languages");
    }

    private static void trailingHistory(File dir) throws Exception {
        Recording.Writer w = new Recording.Writer(dir, "history-trailing", Json.of("wall_unix_ms", 1000L, "category", "sitting"), null);
        SecondStats.Second s = new SecondStats.Second();
        s.durationMs = 1000L; s.subscribed = true; s.rawCount = 512; s.poorSignal = 0; s.contactGood = true; s.dataSufficient = true;
        for (int sec = 1; sec <= 10; sec++) {
            for (int i = 0; i < 512; i++) w.sample(i % 32);
            w.second(s, sec * 1000L, 0L);
        }
        File f = w.end("participant", 10_000L);
        History.Session clean = History.Session.read(f, false);
        Suites.check(clean.summary.complete && Json.bool(History.card(clean), "complete", false),
            "History session and card mark clean synthetic recording complete");
        Files.write(f.toPath(), (Json.write(Json.of("type", "eeg_window", "elapsed_ms", 11_000L,
            "data", Json.of("duration_ms", 1000, "subscribed", false, "raw_count", 0))) + "\n").getBytes(StandardCharsets.UTF_8),
            java.nio.file.StandardOpenOption.APPEND);
        History.Session trailing = History.Session.read(f, false);
        Suites.check(!trailing.summary.complete && !Json.bool(History.card(trailing), "complete", true),
            "History session and card mark recording with trailing record after end incomplete");
        Files.write(f.toPath(), (Json.write(Json.of("type", "end", "elapsed_ms", 12_000L,
            "data", Json.of("reason", "participant", "raw_samples_received", 5120L, "raw_samples_persisted", 5120L,
                "raw_samples_total", 5120L, "raw_file_bytes", 10240L, "raw_complete", true, "partial", false))) + "\n").getBytes(StandardCharsets.UTF_8),
            java.nio.file.StandardOpenOption.APPEND);
        History.Session sandwiched = History.Session.read(f, false);
        Suites.check(!sandwiched.summary.complete && !Json.bool(History.card(sandwiched), "complete", true),
            "History session and card still mark sandwiched record between two ends incomplete");
    }

    private static void sessionSignal(File dir) throws Exception {
        // The only connected 10-second windows are [30,40) and [40,50) in the padded run.
        for (boolean padded : Arrays.asList(true, false)) {
            File log = new File(dir, padded ? "padded.jsonl" : "full.jsonl");
            java.util.List<String> lines = new java.util.ArrayList<>();
            lines.add(Json.write(Json.of("type","start","elapsed_ms", 0,"data", Json.of("category","sitting","wall_unix_ms", 1000))));
            for (int second = 0; second < 100; second++) {
                boolean on = !padded || (second >= 30 && second < 50);
                lines.add(Json.write(Json.of("type","eeg_window","elapsed_ms", (second + 1) * 1000L,
                    "data", Json.of("subscribed", on,"poor_signal", on ? 0 : 200,"raw_count", on ? 512 : 0,"duration_ms", 1000))));
            }
            lines.add(Json.write(Json.of("type","end","elapsed_ms", 100000,"data", Json.of("reason","participant"))));
            Files.write(log.toPath(), lines, StandardCharsets.UTF_8);
            Summary summary = Summary.of(log);
            Suites.check(Summary.firstActiveWindowIndex(summary) == (padded ? 3 : 0)
                && Arrays.equals(Summary.activeSignalRange(summary), padded ? new long[]{20000, 60000} : new long[]{0, 100000})
                && Summary.shouldOfferSignalZoom(summary) == padded, "zoom from second records, padded=" + padded);
        }
        Recorder.Config config = new Recorder.Config();
        config.research = "B"; config.testRun = true;
        LiveSuite.Rig rig = new LiveSuite.Rig(dir, 0);
        rig.recorder.start(config, rig.now);
        rig.advance(45000);
        rig.recorder.stop("participant", rig.now);
        File log = rig.recorder.snapshot().file;
        History.Session session = History.Session.read(log);
        Map<String, Object> full = ResearchTable.of(log);
        for (String key : Arrays.asList("kind","blocks","catches","catches_in","fault","clean_percent"))
            Suites.check(session.research.get(key).equals(full.get(key)), "inspector Research summary agrees with the core for " + key);
        Suites.check(session.planned > 0 && !session.blocks.isEmpty() && History.card(session).get("fault").equals("test_run"),
            "Research shows actual and planned blocks and why a test run does not count");
    }

    private static void history() {
        String[] cats={"research","sitting","body_point","control_usual","custom","day_monitor"};
        String[] names={"Research","Sitting","Point in the body","Comparison","My own","Day"};
        Suites.check(History.title("body_awareness","custom").equals("body_awareness") && History.title("sitting_5m","sitting").equals("Sitting 5′"),
            "keep a user's own title and format a legacy sitting id");
        for (int i=0;i<cats.length;i++) {
            Suites.check(History.title(cats[i], "").equals(names[i]), "a legacy file with only the kind as its title uses words");
            Suites.check(History.matches(History.ALL, cats[i]) && History.matches(History.DAY, cats[i]) == (i == 5)
                && History.matches(History.EXERCISES, cats[i]) == (i != 5), "filter " + cats[i]);
            Suites.check(History.title("", cats[i]).equals(names[i]) && History.title(cats[i], cats[i]).equals(names[i])
                && History.title("Morning", cats[i]).equals("Morning"), "human title for " + cats[i]);
        }
    }

    private static void finished() {
        String[] disk = {""};
        History.Finished f = new History.Finished(disk[0], path -> disk[0] = path);
        File file = new File("one.jsonl").getAbsoluteFile(), other = new File("two.jsonl").getAbsoluteFile();
        f.update(Recorder.Phase.IDLE, Recorder.Note.SAVED, file);
        Suites.check(f.take(Recorder.Phase.IDLE) == null, "old idle snapshot is not a new save");
        for (Recorder.Note saved : new Recorder.Note[]{Recorder.Note.SAVED, Recorder.Note.SAVED_WAVE_INCOMPLETE, Recorder.Note.TIMING_GAP}) {
            f.update(Recorder.Phase.RECORDING, Recorder.Note.NONE, null);
            f.update(Recorder.Phase.CLOSING, Recorder.Note.NONE, null);
            f.update(Recorder.Phase.IDLE, saved, file); // no window is bound
            Suites.check(disk[0].equals(file.getPath()), "hidden save persisted: " + saved);
            f = new History.Finished(disk[0], path -> disk[0] = path); // service stopped before unlock
            Suites.check(file.equals(f.take(Recorder.Phase.IDLE)) && disk[0].isEmpty(), "return consumes the persisted inspector");
            Suites.check(f.take(Recorder.Phase.IDLE) == null, "second return does not reopen");
        }
        f.update(Recorder.Phase.RECORDING, Recorder.Note.NONE, null);
        f.update(Recorder.Phase.IDLE, Recorder.Note.SAVED, file);
        // While the older file loads and is edited, refresh can receive more idle updates without taking it.
        for (String busy : Arrays.asList("loading", "editing")) {
            f.update(Recorder.Phase.IDLE, Recorder.Note.NONE, null);
            Suites.check(disk[0].equals(file.getPath()), "finished session stays pending while " + busy);
        }
        Suites.check(file.equals(f.take(Recorder.Phase.IDLE)) && disk[0].isEmpty() && f.take(Recorder.Phase.IDLE) == null,
            "dismissal takes the deferred session once");
        f.update(Recorder.Phase.RECORDING, Recorder.Note.NONE, null);
        f.update(Recorder.Phase.IDLE, Recorder.Note.SAVED, file);
        f.update(Recorder.Phase.REFERENCE, Recorder.Note.NONE, file);
        Suites.check(disk[0].isEmpty(), "new reference clears the unconsumed inspector");
        for (Recorder.Note failure : new Recorder.Note[]{Recorder.Note.WRITE_FAILED, Recorder.Note.REFERENCE_STOPPED, Recorder.Note.NOT_OPENED}) {
            f.update(Recorder.Phase.RECORDING, Recorder.Note.NONE, file);
            f.update(Recorder.Phase.IDLE, failure, other);
            Suites.check(f.take(Recorder.Phase.IDLE) == null && disk[0].isEmpty(), "failure/cancel schedules nothing");
        }
        String[] states = {Windows.SETTLED,Windows.ACTIVE,Windows.DROWSY,Windows.NOISY,Windows.UNAVAILABLE,Windows.NO_SIGNAL};
        History.Tone[] tones = {History.Tone.SAGE,History.Tone.GOLD,History.Tone.SLATE_BLUE,History.Tone.TERRACOTTA,History.Tone.DIM,History.Tone.BORDER};
        for (int n=0;n<states.length;n++) Suites.check(History.phaseTone(states[n]) == tones[n], "History and inspector tone for " + states[n]);
    }
}
