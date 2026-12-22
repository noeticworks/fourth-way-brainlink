package gr.fourthway.brainlink2;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** InsightsPane 75-105, 193-205 and SessionAnalyzer 1297-1453, using only made-up recordings. */
final class InsightsSuite {
    static void run() throws Exception {
        File dir = Files.createTempDirectory(new File(Suites.root, "build").toPath(), "insights-").toFile();
        try {
            totals(dir);
            eligibility(dir);
            duplicates(dir);
            researchWindows(dir);
            regeneratedTelemetry(dir);
            sensorProvenance(dir);
            packetProvenance(dir);
            swingWindows(dir);
            swingPieces(dir);
            fragmentedRates(dir);
            signatures(dir);
            limits(dir);
            activities(dir);
            keptAnalyses(dir);
            tenNewestDays(dir);
            cancellation(dir);
            badFile(dir);
            concurrentReads(dir);
            fingerprint(dir);
        } finally {
            for (File file : dir.listFiles()) Files.delete(file.toPath());
            Files.delete(dir.toPath());
        }
    }

    private static String line(String type, long at, Map<String, Object> data) {
        return Json.write(Json.of("type", type, "elapsed_ms", at, "data", data));
    }

    // Each character is 10 seconds: s = 10 Hz, h = 12 Hz, n = very large swings, x = no contact.
    static File file(File dir, String name, String kind, String windows, boolean baseline,
                             String activity, int chip, String end) throws Exception {
        File f = new File(dir, name + ".jsonl");
        boolean research = kind.equals("A") || kind.equals("B");
        boolean twoBlocks = research && windows.length() >= 6;
        Map<String, Object> start = Json.of("category", research ? "research" : kind, "has_raw16", true,
            "wall_unix_ms", 1000000, "day_state", "calm");
        if (research) start.put("research", Json.of("kind", kind, "blocks", twoBlocks ? 2 : 1,
            "block_ms", twoBlocks ? 30000L : windows.length() * 10000L));
        List<String> lines = new ArrayList<>();
        lines.add(line("start", 0, start));
        if (research) {
            lines.add(line("block", 0, Json.of("index", 0, "condition", "effort")));
            if (twoBlocks) lines.add(line("block", 30000, Json.of("index", 1, "condition", "usual")));
        }
        if (baseline) lines.add(line("baseline", 0, Json.of("clean_seconds", 30, "origin", "pre_session")));
        if (!activity.isEmpty()) lines.add(line("activity_change", 0, Json.of("activity_label", activity)));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int sec = 0; sec < windows.length() * 10; sec++) {
            char mode = windows.charAt(sec / 10);
            int offset = bytes.size() / 2;
            for (int i = 0; i < 512; i++) {
                double t = 2 * Math.PI * i / 512;
                int value = mode == 'n' ? (i % 2 == 0 ? 3000 : -3000)
                    : (int) Math.round(35 * Math.sin((mode == 'h' ? 12 : 10)*t) + (chip + 5) * Math.sin(6*t) + 15 * Math.sin(18*t)
                        + (chip / 8.0) * Math.sin(33*t));
                bytes.write(value); bytes.write(value >> 8);
            }
            lines.add(line("eeg_window", (sec + 1L) * 1000, Json.of("subscribed", true, "poor_signal", mode == 'x' ? 200 : 0,
                "duration_ms", 1000, "raw_count", 512, "raw_offset_samples", offset, "summary_count", 1,
                "blinks", sec % 10 == 2 ? 2 : 0, "attention", chip, "meditation", 100 - chip)));
        }
        if (!end.isEmpty()) lines.add(line("end", windows.length() * 10000L, Json.of("reason", end, "raw_file_bytes", bytes.size())));
        Files.write(f.toPath(), lines, StandardCharsets.UTF_8);
        Files.write(Review.companion(f, ".raw16").toPath(), bytes.toByteArray());
        return f;
    }

    private static void eligibility(File dir) throws Exception {
        List<File> copies = new ArrayList<>();
        for (String name : new String[]{"dup-a", "dup-b", "dup-z"}) {
            String id = name.endsWith("b") ? "ABC-123" : "abc-123";
            File f = withId(file(dir,name,"A","ssssss",false,"",25,"research_complete"), id);
            if (name.endsWith("z")) Files.delete(Recording.waveFile(f).toPath());
            Suites.check("uuid:abc-123".equals(ResearchTable.of(f).get("id")), "normalized Research UUID");
            copies.add(f);
        }
        Insights.Data counts = Insights.compute(copies, null, null);
        Suites.check(counts.resA == 1 && counts.resB == 0, "two complete and one incomplete copy count only once");
        File one = file(dir,"singleCondition","A","ssssxs",false,"",25,"research_complete");
        Suites.check("name:SINGLECONDITION".equals(ResearchTable.of(one).get("id")), "case-independent stem fallback");
        Map<String,Object> single = ResearchTable.of(one);
        Suites.check(((List<?>)single.get("windows")).isEmpty() && Json.lng(Json.obj(single,"left_out"),"unpaired_stretch",0) == 1,
            "the clean window of a one-sided pair is counted but not retained");
        File flat = file(dir,"zero","A","ssssss",false,"",25,"research_complete");
        Files.write(Recording.waveFile(flat).toPath(), new byte[60 * 1024]);
        Map<String,Object> table = ResearchTable.of(flat);
        Suites.check(((List<?>)table.get("windows")).isEmpty() && Json.lng(Json.obj(table,"left_out"),"flat_waveform",0) == 2,
            "zero-energy windows are excluded");
        for (File f : Arrays.asList(one,flat)) {
            String reason = f == one ? "missing_one_condition" : "no_clean_windows";
            History.Session session = History.Session.read(f);
            Suites.check(reason.equals(session.research.get("fault")) && reason.equals(History.card(session).get("fault")),
                "History and inspector explain " + reason);
            boolean old = Texts.greek;
            Texts.greek = true;
            String el = Texts.researchFault(reason);
            Texts.greek = false;
            String en = Texts.researchFault(reason);
            Texts.greek = old;
            Suites.check(!el.isEmpty() && !en.isEmpty() && !en.equals(el), "bilingual " + reason);
        }
        File f = file(dir,"integrity","A","ssssss",false,"",25,"research_complete");
        String log = Suites.text(f);
        String ordered = "\"order\":[\"effort\",\"usual\"]";
        Files.write(f.toPath(), log.replace("\"blocks\":2", ordered).getBytes(StandardCharsets.UTF_8));
        Suites.check(ResearchTable.usable(ResearchTable.of(f)), "a valid order alone supplies a missing block count");
        for (String bad : Arrays.asList(log.replace("\"usual\"", "\"effort\""),
                log.replace("\"blocks\":2", "\"blocks\":2,\"order\":\"invalid\""),
                log.replace("\"blocks\":2", "\"blocks\":2,\"order\":null"),
                log.replace("\"blocks\":2", "\"blocks\":2.5," + ordered),
                log.replace("\"blocks\":2", "\"blocks\":\"2\"," + ordered),
                log.replace("\"blocks\":2", "\"blocks\":null," + ordered),
                log.replace("\"blocks\":2", "\"blocks\":0").replaceAll("(?m)^.*\"type\":\"block\".*\\R", ""),
                log.replace("\"blocks\":2", "\"blocks\":2,\"order\":[\"usual\",\"effort\"]"),
                log.replace("\"blocks\":2", "\"blocks\":2,\"order\":[\"effort\"]"))) {
            Files.write(f.toPath(), bad.getBytes(StandardCharsets.UTF_8));
            Suites.check("missed_cue_or_timing_gap".equals(ResearchTable.of(f).get("fault")), "pair and order validation");
        }
        Files.write(f.toPath(), log.replace("\"raw_offset_samples\":512,", "\"raw_offset_samples\":999999,").getBytes(StandardCharsets.UTF_8));
        Suites.check(Recording.read(f).endedWithIntactWave(f) && ResearchTable.of(f).get("fault") == null,
            "out-of-bounds offset does not move the previous in-bounds end");
        Files.write(f.toPath(), log.replaceAll("\"raw_offset_samples\":[0-9]+", "\"raw_offset_samples\":0").getBytes(StandardCharsets.UTF_8));
        Suites.check(!Recording.read(f).endedWithIntactWave(f) && Summary.of(f).completenessIssue.contains("overlapping_raw_offsets")
            && "incomplete_recording".equals(ResearchTable.of(f).get("fault")), "duplicate in-bounds offsets rejected");
        StringBuilder sparse = new StringBuilder();
        for (String l : log.split("\n")) {
            Map<String,Object> row = Json.object(l);
            if ("eeg_window".equals(row.get("type")) && Json.lng(row,"elapsed_ms",0) > 20000) continue;
            if ("end".equals(row.get("type"))) row.put("elapsed_ms", 260000);
            sparse.append(Json.write(row)).append('\n');
        }
        Files.write(f.toPath(), sparse.toString().getBytes(StandardCharsets.UTF_8));
        History.Session sparseSession = History.Session.read(f);
        Suites.check(sparseSession.waveform == 8 && Json.integer(sparseSession.research,"clean_percent",0) == 8
            && "clean_signal_under_70".equals(sparseSession.research.get("fault")), "20 clean seconds of 260");
    }

    static File withId(File f, String id) throws Exception {
        String log = Suites.text(f).replace("\"category\":", "\"session_uuid\":\"" + id + "\",\"category\":");
        Files.write(f.toPath(), log.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private static void duplicates(File dir) throws Exception {
        File whole = withId(file(dir,"copy-b","A","ssssss",true,"",25,"research_complete"), "ABC-123");
        File partial = withId(file(dir,"copy-z","A","ssssss",true,"",25,"research_complete"), "abc-123");
        Files.delete(Recording.waveFile(partial).toPath());
        mark(whole, "calm", seg(0,60000,"thoughts"));
        mark(partial, "tired", seg(0,60000,"thoughts"));
        Insights.Data d = Insights.compute(Arrays.asList(partial,whole), null, null);
        Suites.check(d.exCount == 1 && d.totalCleanSec == 60 && d.resA == 1 && d.sigs.get("thoughts").sessions == 1,
            "a complete mixed-case UUID beats a later incomplete copy for all Insights totals");

        File older = withId(file(dir,"copy-a","B","ssssss",true,"",25,"research_complete"), "abc-123");
        mark(older, "tired", seg(0,60000,"thoughts"));
        List<File> copies = Arrays.asList(older,partial,whole);
        d = Insights.compute(copies, null, null);
        Insights.BucketSignature sig = Insights.computeBucketSignatures(copies, null).get("thoughts");
        Suites.check(d.exCount == 1 && d.totalCleanSec == 60 && d.resA == 1 && d.resB == 0 && d.sigs.get("thoughts").sessions == 1
            && sig.sessions == 1 && sig.windows == 6 && sig.dayStates.equals(Collections.singletonList("calm")),
            "equal complete UUIDs keep the later filename for both signature scans");
        Files.delete(Review.reviewFileFor(whole).toPath());
        Suites.check(Insights.computeBucketSignatures(copies, null).get("thoughts").sessions == 0,
            "an older duplicate cannot donate its review to an unmarked winner");

        File first = withId(file(dir,"day-copy-a","day_monitor","ss",false,"Walking",10,"participant"), "DAY-1");
        File last = withId(file(dir,"day-copy-z","day_monitor","ss",false,"Reading",20,"participant"), "day-1");
        d = Insights.compute(Arrays.asList(first,last), null, null);
        Suites.check(d.dayCount == 1 && d.totalCleanSec == 20 && d.activities.size() == 1
            && d.activities.get("reading").totalMs == 20000, "one day and one activity profile per UUID");
    }

    private static void researchWindows(File dir) throws Exception {
        File log = file(dir,"edges","A","ssssssssssss",false,"",25,"research_complete");
        // Each 46 s stretch fits windows ending at 25, 35 and 45 s. A catch at 47 s
        // removes [35,46) in the first stretch and the same interval in its partner.
        Recording rec = Recording.read(log);
        rec.research.put("block_ms", 46000L);
        rec.researchRecords.get(1)[1] = 46000L;
        rec.catches.add(47000L);
        Map<String,Object> table = ResearchTable.read(log, rec, true);
        List<Long> starts = new ArrayList<>();
        for (Object w : (List<?>)table.get("windows")) starts.add(((Number)((Map<?,?>)w).get("t0")).longValue());
        Suites.check(starts.equals(Arrays.asList(15L,25L,61L,71L)) && Json.lng(Json.obj(table,"left_out"),"near_a_press",0) == 2,
            "a press one second beyond a boundary removes the last 11 seconds on both sides");

        rec.catches.clear();
        rec.research.put("block_ms", 50000L);
        rec.researchRecords.get(1)[1] = 50000L;
        rec.catches.add(27000L);
        table = ResearchTable.read(log,rec,true);
        starts.clear();
        for (Object w : (List<?>)table.get("windows")) starts.add(((Number)((Map<?,?>)w).get("t0")).longValue());
        Suites.check(((List<?>)table.get("pairs")).size() == 1 && starts.equals(Arrays.asList(40L,90L)),
            "both blocks resume exactly 13 seconds after the press, beyond the entire held window");

        rec.catches.add(27000L);
        table = ResearchTable.read(log,rec,true);
        Suites.check(Ai.list(table,"pairs").isEmpty() && Json.lng(Json.obj(table,"pair_drops"),"another_press_close",0) == 2,
            "two presses at the same millisecond reject both copies of the pair");

        rec.catches.clear();
        rec.research.put("block_ms", 60000L);
        rec.researchRecords.get(1)[1] = 60000L;
        rec.catches.add(27002L);
        table = ResearchTable.read(log,rec,true);
        List<?> fractional = (List<?>) table.get("windows");
        Suites.check(((List<?>)table.get("pairs")).size() == 1 && fractional.size() == 2
            && ((Number)((Map<?,?>)fractional.get(0)).get("t0")).doubleValue() == 40.002,
            "the reported window start never rounds back inside the held interval");

        rec.catches.clear();
        rec.research.put("blocks", 4L);
        rec.research.put("block_ms", 25000L);
        rec.researchRecords.get(1)[1] = 25000L;
        rec.researchRecords.add(new Object[]{"block", 50000L, Json.of("index", 2, "condition", "usual")});
        rec.researchRecords.add(new Object[]{"block", 75000L, Json.of("index", 3, "condition", "effort")});
        rec.researchRecords.add(new Object[]{"cue", 25000L, Json.of("index", 1, "dispatched", false)});
        table = ResearchTable.read(log, rec, true);
        List<?> kept = (List<?>)table.get("windows");
        Suites.check(ResearchTable.usable(table) && kept.size() == 2 && kept.stream().allMatch(w -> Long.valueOf(1).equals(((Map<?,?>)w).get("pair")))
            && Json.lng(Json.obj(table,"left_out"),"unpaired_stretch",0) == 1, "only complete randomized pairs survive");
        rec.researchRecords.add(new Object[]{"cue", 75000L, Json.of("index", 3, "dispatched", false)});
        table = ResearchTable.read(log, rec, true);
        Suites.check(!ResearchTable.usable(table) && ((List<?>)table.get("windows")).isEmpty()
            && Json.lng(Json.obj(table,"left_out"),"unpaired_stretch",0) == 2, "clean effort and usual from different pairs cannot qualify");

        File raw = file(dir,"density","A","ssssss",false,"",25,"research_complete");
        String normal = Suites.text(raw);
        Files.write(raw.toPath(), normal.replace("\"raw_count\":512", "\"raw_count\":430").getBytes(StandardCharsets.UTF_8));
        table = ResearchTable.of(raw);
        Suites.check(((List<?>)table.get("windows")).isEmpty() && Json.lng(Json.obj(table,"left_out"),"insufficient_raw_density",0) == 2,
            "ten 430-sample rows spaced 512 samples apart never supply a continuous 1024-sample spectrum");
        Files.write(Recording.waveFile(raw).toPath(), new byte[60 * 1024]);
        for (String flag : Arrays.asList("", "\"has_raw16\":false,")) {
            Files.write(raw.toPath(), normal.replace("\"has_raw16\":true,", flag).getBytes(StandardCharsets.UTF_8));
            table = ResearchTable.of(raw);
            Suites.check(((List<?>)table.get("windows")).isEmpty() && Json.lng(Json.obj(table,"left_out"),"flat_waveform",0) == 2,
                "flat waveform excluded even with omitted or false flag " + flag);
        }
    }

    private enum HeldChange {
        PULSE, PITCH, GRAVITY_GAP, GRIND, CONTACT, CARRIED_CONTACT;

        boolean contact() { return this == CONTACT || this == CARRIED_CONTACT; }
    }

    private static File pressRecording(File dir, int pressMs, HeldChange change, boolean perturb) throws Exception {
        Recording.Writer writer = new Recording.Writer(dir, "press-" + pressMs + "-" + change + "-" + perturb,
            Json.of("wall_unix_ms", 1_000_000L, "category", "research",
                "research", Json.of("kind", "A", "blocks", 2, "block_ms", 75_000)), null);
        SecondStats stats = new SecondStats();
        Frames.Summary chip = new Frames.Summary();
        chip.attention = 50;
        int shift = change.contact() ? 500 : 0;
        int boundary = (pressMs + 13_000) * 512 / 1000;
        try {
            for (int sec = 0; sec < 150; sec++) {
                if (sec % 75 == 0) writer.add("block", sec * 1000L,
                    Json.of("index", sec / 75, "condition", sec == 0 ? "effort" : "usual"));
                long end = (sec + 1L) * 1000 + shift;
                if (pressMs >= end - 1000 && pressMs < end) writer.add("catch", pressMs, Json.of("at_ms", pressMs));
                // Repeat the pitch or grind change inside [15,25) in both recordings as a positive control.
                boolean changedReading = sec == 15 || (sec == 59 && perturb);
                long at = change == HeldChange.PULSE ? end : end - 100;
                chip.grind = change == HeldChange.GRIND && changedReading ? 1 : 0;
                chip.poorSignal = 0;
                if (change.contact() && sec == 59) {
                    // Change only the reading at 60.100 s in the row spanning 59.5–60.5 s.
                    boolean bad = change == HeldChange.CONTACT ? perturb : !perturb;
                    chip.poorSignal = bad ? 200 : 0;
                    stats.summary(60_100, chip);
                } else if (change != HeldChange.GRIND || (sec != 16 && sec != 60)) {
                    // A summary without a new quality reading still carries the previous contact.
                    if (change == HeldChange.CARRIED_CONTACT && sec == 60) chip.poorSignal = -1;
                    stats.summary(at, chip);
                }
                if (change == HeldChange.PITCH && changedReading) stats.gravity(at, 31, 2, 3);
                else if (sec == 59 && perturb && change == HeldChange.GRAVITY_GAP) stats.gravity(59_900, 31, 32, 33);
                else if (change != HeldChange.GRAVITY_GAP || sec != 60) stats.gravity(at, 1, 2, 3);
                for (int i = 0; i < 512; i++) {
                    int offset = sec * 512 + i - boundary;
                    int sample = i % 32 < 16 ? 0 : 10;
                    // Give both the partial row and the first contained row a distinct spectrum.
                    if (change.contact() && (sec == 59 || sec == 60)) sample = i % 64 < 32 ? 0 : 80;
                    // Held pulse at 60.094–60.172 s or 59.844–59.922 s. In the aligned case
                    // its cooldown suppresses a fixed pulse just inside the next second.
                    if (change == HeldChange.PULSE && perturb && offset >= -80 && offset <= -40) sample = 400;
                    if (pressMs == 47_000 && offset >= 20 && offset <= 60) sample = 400;
                    stats.raw(sample);
                    writer.sample(sample);
                }
                writer.second(stats.close(end, 1000, true), end, 0);
            }
            return writer.end("research_complete", 150_000 + shift);
        } finally {
            writer.abandon();
        }
    }

    private static Map<String,Object> stepAt(Map<String,Object> table, double start) {
        for (Object item : Ai.list(table,"windows")) {
            Map<String,Object> window = Ai.object(item);
            if (Double.valueOf(start).equals(window.get("t0"))) return Json.obj(window,"features");
        }
        return Collections.emptyMap();
    }

    private static void regeneratedTelemetry(File dir) throws Exception {
        for (int press : new int[]{47_250, 47_000}) {
            File base = pressRecording(dir,press,HeldChange.PULSE,false);
            File changed = pressRecording(dir,press,HeldChange.PULSE,true);
            Recording a = Recording.read(base), b = Recording.read(changed);
            int recorded = press == 47_250 ? 0 : 1;
            Suites.check(a.rows.get(60).blinks == recorded && b.rows.get(60).blinks == 1 - recorded,
                "regenerated 60–61 s blink count flips after press at " + press);
            double start = press / 1000.0 + 13;
            Map<String,Object> control = ResearchTable.read(base,a,true), perturbed = ResearchTable.read(changed,b,true);
            Suites.check(Ai.list(control,"pairs").size() == 1 && Ai.list(perturbed,"pairs").size() == 1,
                "both recordings retain the press pair at " + press);
            Map<String,Object> before = stepAt(control,start), after = stepAt(perturbed,start);
            Suites.check(before.size() == 22 && before.equals(after),
                "all 22 Step 1 features identical after regenerating telemetry at " + start);
            Suites.check(Double.valueOf(0).equals(before.get("blinks_10s")) && before.containsKey("slow_events_10s"),
                "a fresh detector warms up inside the window at " + start);
            // A typical 512-sample chunk has 256 tens and 31 transitions: sqrt(50) and 310/511.
            Suites.check(Double.valueOf(7.0711).equals(before.get("raw_rms")) && Double.valueOf(0.6067).equals(before.get("emg_proxy")),
                "RMS and mean absolute difference use only complete chunks at " + start);
            if (press == 47_250) {
                for (int sec : new int[]{60,70}) {
                    Recording.Row edge = a.rows.get(sec);
                    edge.grind = 1;
                    edge.headMotion = edge.pitchDeg = edge.yawDeg = edge.rollDeg = 90;
                }
                Suites.check(before.equals(stepAt(ResearchTable.read(base,a,true),start)),
                    "neither partial second supplies grind or posture");
                for (int sec = 61; sec < 70; sec++) a.rows.get(sec).hasChipSummary = false;
                Suites.check(stepAt(ResearchTable.read(base,a,true),start).isEmpty(),
                    "only the nine complete seconds can supply a chip summary");
            }
        }
    }

    private static void sensorProvenance(File dir) throws Exception {
        for (HeldChange change : HeldChange.values()) {
            if (change == HeldChange.PULSE) continue;  // covered at both press times by regeneratedTelemetry
            int press = change.contact() ? 47_250 : 47_000;
            File base = pressRecording(dir,press,change,false), changed = pressRecording(dir,press,change,true);
            Recording a = Recording.read(base), b = Recording.read(changed);
            Map<String,Object> control = ResearchTable.read(base,a,true), perturbed = ResearchTable.read(changed,b,true);
            Recording.Row first = b.rows.get(60);
            if (change == HeldChange.PITCH) {
                Suites.check(first.gravityFrames == 1 && a.rows.get(60).headMotion == 0 && first.headMotion == 30,
                    "the first contained second records the 30 degree change from 59.900 s");
                Map<String,Object> local = stepAt(control,15);
                Suites.check(Double.valueOf(9).equals(local.get("head_pitch_std"))
                    && Double.valueOf(3.3333).equals(local.get("head_motion_mean")),
                    "all ten fresh angles count, and the return by 30 degrees counts among nine motion deltas");
            } else if (change == HeldChange.GRAVITY_GAP) {
                Suites.check(first.gravityFrames == 0 && first.pitchDeg == 31 && first.yawDeg == 32 && first.rollDeg == 33
                    && b.rows.get(61).headMotion > 0, "angles carry over and the first fresh motion is delayed");
            } else if (change == HeldChange.GRIND) {
                Suites.check(!first.hasChipSummary && first.grind == 1 && a.rows.get(60).grind == 0,
                    "grind carries into the second with no chip summary");
                Suites.check(Double.valueOf(0.1111).equals(stepAt(control,15).get("grind_frac")),
                    "one grind in nine summaries even though all ten seconds have in-window contact");
            } else if (change == HeldChange.CONTACT) {
                Suites.check(a.rows.get(59).contactOk && !b.rows.get(59).contactOk && b.rows.get(59).qualityAgeMs == 400
                    && first.contactOk && first.qualityAgeMs == 100, "0 to 200 at 60.100 s changes only the partial row");
            } else {
                Suites.check(!a.rows.get(59).contactOk && b.rows.get(59).contactOk && !a.rows.get(60).contactOk
                    && first.contactOk && first.hasChipSummary && first.qualityAgeMs == 1400,
                    "200 to 0 at 60.100 s carries into a contained row with a chip summary");
            }

            double start = press / 1000.0 + 13;
            Map<String,Object> before = stepAt(control,start), after = stepAt(perturbed,start);
            // All values are finite Doubles, so Map.equals compares each feature bit for bit.
            Suites.check(before.size() == 22 && before.equals(after),
                "all 22 Step 1 features unchanged by held " + change + " at window start " + start);
            if (change == HeldChange.CARRIED_CONTACT) {
                // Eight seconds remain after the stale row. Losing one more must fail the contact gate.
                b.rows.get(62).contactOk = false;
                Map<String,Object> table = ResearchTable.read(changed,b,true);
                Suites.check(stepAt(table,start).isEmpty() && Json.lng(Json.obj(table,"left_out"),"insufficient_contact",0) == 1,
                    "stale quality contributes no contact time even when the row has a summary");
                first.qualityAgeMs = 1250;  // 61.500 - 1.250 = 60.250 s
                Suites.check(stepAt(ResearchTable.read(changed,b,true),start).size() == 22,
                    "a measurement exactly at the window start restores the eighth second");
                first.qualityAgeMs = -1;
                first.hasChipSummary = false;
                Suites.check(stepAt(ResearchTable.read(changed,b,true),start).isEmpty(),
                    "contact without an age or a chip summary cannot supply the eighth second");
            }
        }
    }

    private enum Delivery { NEXT, IDLE, SPLIT, SPLIT_REFRESH, SHORT_32, SHORT_36, AT_TICK }

    // A press at 47 s excludes [35,60). Change just one reading before the next Step 1 window.
    private static File packetRecording(File dir, Delivery mode, int shorts, boolean change) throws Exception {
        SecondStats stats = new SecondStats();
        List<Frames.Summary> decoded = new ArrayList<>();
        Frames parser = new Frames(new Frames.Listener() {
            public void summary(Frames.Summary s) { decoded.add(s); stats.summary(s.atMs, s); }
            public void raw(int value) { }
            public void gravity(int x, int y, int z) { }
            public void hrv(int[] rr, int oxygen) { }
        });
        Recording.Writer writer = new Recording.Writer(dir, "packet-" + mode + shorts + change,
            Json.of("wall_unix_ms", 1_000_000L, "category", "research",
                "research", Json.of("kind", "A", "blocks", 2, "block_ms", 75_000)), null);
        boolean split = mode == Delivery.SPLIT || mode == Delivery.SPLIT_REFRESH;
        boolean varyContact = mode == Delivery.NEXT || mode == Delivery.IDLE || mode == Delivery.SPLIT;
        int grind = mode == Delivery.SPLIT || (!varyContact && change) ? 1 : 0;
        byte[] edge = LiveSuite.extended(varyContact && change ? 200 : 0, grind);
        try {
            for (int sec = 0; sec < 150; sec++) {
                if (sec % 75 == 0) writer.add("block", sec * 1000L,
                    Json.of("index", sec / 75, "condition", sec == 0 ? "effort" : "usual"));
                if (sec == 47) writer.add("catch", 47_000, Json.of("at_ms", 47_000));
                long end = (sec + 1L) * 1000;
                if (sec == 59) {
                    if (varyContact || split) parser.accept(Arrays.copyOf(edge, 36), 59_990);
                    else parser.accept(edge, mode == Delivery.AT_TICK ? 60_000 : 59_900);
                } else if (sec == 60 && (varyContact || split)) {
                    Suites.check(decoded.size() == 59, mode + " is still pending at 60 s");
                    if (split) parser.accept(Arrays.copyOfRange(edge, 36, edge.length), 60_010);
                    else if (mode == Delivery.IDLE) parser.flushPendingIfIdle(60_010, 20);
                    else parser.accept(LiveSuite.raw(0), 60_010);
                    Suites.check(decoded.size() == 60 && decoded.get(59).atMs == 59_990, mode + " retains 59.990 s");
                    // Fresh contact makes the old grind independently observable in a clean row.
                    if (mode == Delivery.SPLIT_REFRESH) parser.accept(LiveSuite.summary(0), 60_100);
                } else if (sec >= 60 && sec < 60 + shorts) {
                    byte[] shortFrame = LiveSuite.summary(0);
                    if (mode == Delivery.SHORT_36) shortFrame = LiveSuite.join(shortFrame, new byte[]{6,43,7,87});
                    parser.accept(shortFrame, end - 100);
                } else {
                    parser.accept(LiveSuite.extended(varyContact && sec == 61 ? 200 : 0, sec == 15 ? 1 : 0), end - 100);
                }
                parser.flushPendingIfIdle(end, 20);
                stats.gravity(end - 100, sec == 60 ? 31 : 1, 2, 3);
                for (int i = 0; i < 512; i++) {
                    int sample = i % 32 < 16 ? 0 : 10;
                    stats.raw(sample);
                    writer.sample(sample);
                }
                writer.second(stats.close(end, 1000, true), end, 0);
            }
            return writer.end("research_complete", 150_000);
        } finally {
            writer.abandon();
        }
    }

    private static void packetProvenance(File dir) throws Exception {
        for (Delivery mode : Delivery.values()) {
            boolean omitted = mode == Delivery.SHORT_32 || mode == Delivery.SHORT_36;
            for (int n : omitted ? new int[]{1,9} : new int[]{mode == Delivery.AT_TICK ? 1 : 0}) {
                String label = mode + " " + n;
                File base = packetRecording(dir,mode,n,false), changed = packetRecording(dir,mode,n,true);
                Recording a = Recording.read(base), b = Recording.read(changed);
                Map<String,Object> control = ResearchTable.read(base,a,true), altered = ResearchTable.read(changed,b,true);
                Map<String,Object> before = stepAt(control,60), after = stepAt(altered,60);
                Suites.check(before.size() == 22 && before.equals(after) && control.get("windows").equals(altered.get("windows")),
                    label + " preserves all 22 features and eligible Step 1 windows");
                Suites.check(Double.valueOf(0.1).equals(stepAt(control,15).get("grind_frac"))
                    && Double.valueOf(0).equals(before.get("grind_frac")) && Double.valueOf(0).equals(after.get("grind_frac")),
                    label + " counts one real grind among ten at 15 s and none at 60 s");
                Recording.Row first = b.rows.get(60);
                if (n > 0) {
                    Recording.Row last = b.rows.get(59 + n);
                    Suites.check(last.hasChipSummary && last.grind == 1 && last.grindCount == 0
                        && last.grindAgeMs == n * 1000 + (omitted ? 100 : 0), label + " short summaries carry only the value");
                } else if (mode == Delivery.SPLIT_REFRESH) {
                    Suites.check(first.contactOk && first.qualityAgeMs == 900 && first.grind == 1
                        && first.grindCount == 1 && first.grindAgeMs == 1010, "fresh contact cannot refresh a split grind");
                } else {
                    Suites.check(a.rows.get(60).contactOk && !first.contactOk && first.hasChipSummary && first.qualityAgeMs == 1010
                        && Double.valueOf(0).equals(before.get("head_pitch_std")), label + " ignores the 59.990 s contact");
                    // Only [62,70) has fresh contact. At seven seconds both variants must fail.
                    a.rows.get(62).contactOk = b.rows.get(62).contactOk = false;
                    Suites.check(stepAt(ResearchTable.read(base,a,true),60).isEmpty()
                        && stepAt(ResearchTable.read(changed,b,true),60).isEmpty(), label + " cannot supply the eighth second");
                }
            }
        }
    }

    private static void pulse(byte[] wave, int ms, int height) {
        ShortBuffer samples = ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        int center = (int)Math.round(ms * 512.0 / 1000);
        for (int i = center - 20; i <= center + 20; i++) samples.put(i, (short)height);
    }

    private static void swingWindows(File dir) throws Exception {
        File log = file(dir,"swings","A","ssssssssssss",false,"",25,"research_complete");
        Recording rec = Recording.read(log);
        rec.research.put("block_ms", 60000L);
        rec.researchRecords.get(1)[1] = 60000L;
        rec.catches.add(38000L);
        for (Recording.Row row : rec.rows) {
            row.rawRms = 35;
            row.emgProxy = 10;
            row.grind = 0;
            row.headMotion = row.pitchDeg = row.rollDeg = row.yawDeg = 0;
        }
        // Step 1 uses [15,25) and [75,85). Lost [26,36) and held [41,51) have identical
        // pulses near both ends, close enough for a stronger outside peak to swallow one.
        File raw = Recording.waveFile(log);
        byte[] clean = Files.readAllBytes(raw.toPath());
        for (int ms : new int[]{24_883, 26_117, 35_883, 41_117, 50_883}) pulse(clean,ms,1000);
        Files.write(raw.toPath(),clean);
        Map<String,Object> control = ResearchTable.read(log,rec,true);
        Suites.check(Ai.list(control,"windows").size() == 2 && Ai.list(control,"pairs").size() == 1,
            "two Step 1 windows and a complete press pair");
        Map<String,Object> pair = Ai.object(Ai.list(control,"pairs").get(0));
        Map<String,Object> lost = Json.obj(pair,"lost");
        Suites.check(lost.size() == 22 && lost.equals(pair.get("held")) && Double.valueOf(2).equals(lost.get("slow_events_10s")),
            "all 22 features match, including both in-window swings");
        // At -12.117 s and +13.117 s, then one at a time, next to Step 1, and flush with both edges.
        for (int[] outside : new int[][]{{25_883,51_117}, {25_883}, {51_117}, {25_117}, {25_959,51_039}}) {
            byte[] changed = clean.clone();
            for (int ms : outside) pulse(changed,ms,5000);
            Files.write(raw.toPath(),changed);
            Map<String,Object> table = ResearchTable.read(log,rec,true);
            Suites.check(control.get("windows").equals(table.get("windows")), "Step 1 unchanged by " + Arrays.toString(outside));
            Suites.check(control.get("pairs").equals(table.get("pairs")), "lost and held unchanged by " + Arrays.toString(outside));
        }
    }

    private static void swingPieces(File dir) throws Exception {
        File log = file(dir,"swing-gap","A","ssssss",false,"",25,"research_complete");
        File raw = Recording.waveFile(log);
        byte[] wave = Files.readAllBytes(raw.toPath());
        pulse(wave,19_883,1000);
        pulse(wave,20_117,1000);
        Files.write(raw.toPath(),wave);
        Recording rec = Recording.read(log);
        Suites.check(Double.valueOf(1).equals(firstFeatures(log,rec).get("slow_events_10s")),
            "two close peaks merge within one contiguous piece");
        // One missing sample at 20 s splits two otherwise mergeable peaks.
        rec.rows.get(19).rawCount--;
        Suites.check(Double.valueOf(2).equals(firstFeatures(log,rec).get("slow_events_10s")),
            "peaks less than 0.3 s apart never merge across a sample gap");
        // Six isolated seconds leave exactly 4 eligible seconds. A single pulse gives
        // a spectrum but leaves over half the slow signal at zero.
        for (int i = 15; i < 21; i++) rec.rows.get(i).rawCount = 511;
        Arrays.fill(wave,21 * 1024,25 * 1024,(byte)0);
        pulse(wave,23_000,1000);
        Files.write(raw.toPath(),wave);
        Suites.check(Double.valueOf(0).equals(firstFeatures(log,rec).get("slow_events_10s")),
            "four eligible seconds with zero spread give a zero swing rate");
        rec.rows.get(21).rawCount--;
        Suites.check(!firstFeatures(log,rec).containsKey("slow_events_10s"), "under 4 eligible seconds omit the swing rate");
    }

    private static void fragmentedRates(File dir) throws Exception {
        File log = file(dir,"fragmented","A","ssssss",false,"",25,"research_complete");
        File raw = Recording.waveFile(log);
        byte[] wave = Files.readAllBytes(raw.toPath());
        pulse(wave,18_000,1000);
        Files.write(raw.toPath(),wave);
        Recording rec = Recording.read(log);
        // [15,21), [22,23) and [24,25) are clean. Only the first run reaches two seconds.
        rec.rows.get(21).contactOk = rec.rows.get(23).contactOk = false;
        Map<String,Object> features = firstFeatures(log,rec);
        Suites.check(Double.valueOf(1.667).equals(features.get("slow_events_10s")),
            "one slow swing in six examined seconds despite eight clean seconds");
        Suites.check(Double.valueOf(1.667).equals(features.get("blinks_10s")),
            "one blink in the same six examined seconds");

        // Restoring [23,24) gives a second piece [22,25). Its first second is detector warmup.
        rec.rows.get(23).contactOk = true;
        pulse(wave,22_500,1000);
        Files.write(raw.toPath(),wave);
        Suites.check(Double.valueOf(1.111).equals(firstFeatures(log,rec).get("blinks_10s")),
            "one blink in nine examined seconds when the detector restarts after a gap");
    }

    private static Map<String,Object> firstFeatures(File log, Recording rec) {
        return Json.obj(Ai.object(Ai.list(ResearchTable.read(log,rec,true),"windows").get(0)),"features");
    }

    private static void totals(File dir) throws Exception {
        File a = file(dir,"a","A","ssssss",false,"",25,"research_complete");
        File aEffortOnly = file(dir,"a-effort-only","A","sss",false,"",25,"research_complete");
        File aMissingUsual = file(dir,"a-missing-usual","A","ssssxs",false,"",25,"research_complete");
        File b = file(dir,"b","B","sssxxx",false,"",25,"research_complete"); // 50% clean
        File bGood = file(dir,"b-good","B","sssnss",false,"",25,"research_complete"); // noisy settle, clean windows in both stretches
        File missingEnd = file(dir,"unfinished","A","s",false,"",25,"");
        File stopped = file(dir,"stopped","B","s",false,"",25,"participant");
        File day = file(dir,"day","day_monitor","xss",false,"",25,"participant");
        File body = file(dir,"body","body_point","s",false,"",25,"participant");
        File running = file(dir,"open","day_monitor","ss",true,"Reading",25,"");
        Suites.check("missed_cue_or_timing_gap".equals(ResearchTable.of(aEffortOnly).get("fault")) && ResearchTable.of(aMissingUsual).get("fault") == null
            && ResearchTable.usable(ResearchTable.of(a)) && ResearchTable.usable(ResearchTable.of(bGood))
            && !ResearchTable.usable(null) && !ResearchTable.usable(ResearchTable.of(aEffortOnly))
            && !ResearchTable.usable(ResearchTable.of(aMissingUsual)) && !ResearchTable.usable(ResearchTable.of(b)),
            "odd block count faults and a missing condition fails usable()");
        Insights.Data d = Insights.compute(Arrays.asList(a,aEffortOnly,aMissingUsual,b,bGood,missingEnd,stopped,day,body,running,Recording.waveFile(a)), running, () -> true);
        Suites.check(d.exCount == 8 && d.dayCount == 1 && d.activities.isEmpty(), "counts completed and interrupted files, leaving out the open day");
        Suites.check(d.resA == 1 && d.resB == 1, "Research counts only completed >=70% clean sessions with clean windows in both effort and usual: resA=" + d.resA + ", resB=" + d.resB);
        Suites.check(d.totalCleanSec == 280, "good-contact rows: 60+30+50+30+60+10+10+20+10; open file contributes zero");
        Suites.check("Μετρά κάθε ολοκληρωμένη συνεδρία έρευνας με πλήρη καταγραφή, καθαρό σήμα από 70% και πάνω, και καθαρά παράθυρα και στα δύο είδη διαστημάτων («αίσθηση» και «όπως συνήθως»).".equals(Texts.RESEARCH_COUNT_HINT.el)
            && "Counts every completed research session with a full recording, at least 70% clean signal, and clean windows in both stretches (sensing and as usual).".equals(Texts.RESEARCH_COUNT_HINT.en),
            "RESEARCH_COUNT_HINT reflects unified phone and desktop eligibility rule");
        // Count individual clean rows, including a short final row, independently of display percentage.
        Recording.Row tail = new Recording.Row(); tail.durationMs = 200; tail.rawCount = 103; tail.contactOk = true;
        Suites.check(Summary.waveformCleanSeconds(Arrays.asList(tail, new Recording.Row())) == 1, "one dense partial second is one clean row");
        List<Recording.Row> minute = new ArrayList<>();
        for (int i = 0; i < 60; i++) { Recording.Row row = new Recording.Row(); row.durationMs = 1000; row.rawCount = 512; row.contactOk = true; minute.add(row); }
        minute.add(tail);
        Suites.check(Summary.waveformCleanSeconds(minute) == 60, "60.2 clean seconds are 60, as the first app rounds them (PracticeLog 982), not 61");
        tail.durationMs = 700; tail.rawCount = 358;
        Suites.check(Summary.waveformCleanSeconds(minute) == 61, "60.7 clean seconds are 61");
        Suites.check(Summary.waveformCleanSeconds(Collections.singletonList(new Recording.Row())) == 0, "no clean row, no clean second");
        Suites.check(Today.INSIGHTS == 5 && "Αναλύσεις".equals(Texts.INSIGHTS.el) && "Insights".equals(Texts.INSIGHTS.en), "sixth tab in both languages");
    }

    private static void mark(File file, String dayState, Review.Segment... segments) {
        Review r = new Review(); r.dayState = dayState;
        r.segments.addAll(Arrays.asList(segments));
        Suites.check(Review.save(file, r), "write made-up observation for " + file.getName());
    }

    private static Review.Segment seg(int from, int to, String state) {
        return new Review.Segment(from, to, "", state);
    }

    // The identical 512 samples in every second of the reference and the practice have a 10 Hz peak.
    private static File rig(File dir) throws Exception {
        LiveSuite.Rig rig = new LiveSuite.Rig(dir, 0);
        rig.connect();
        Recorder.Config c = new Recorder.Config(); c.referenceSec = 30; c.minutes = 2; c.dayState = "calm";
        rig.recorder.start(c, 0);
        Suites.check(rig.recorder.snapshot().runningFile == null, "no recording file is open during the reference");
        ByteArrayOutputStream one = new ByteArrayOutputStream();
        for (int i = 0; i < 512; i++) one.write(Standin.sample(i));
        one.write(Standin.SUMMARY);
        byte[] packet = one.toByteArray();
        for (int i = 0; i < 60; i++) {
            rig.advance(i*1000L + 500); rig.packet(packet); rig.advance((i+1L)*1000);
        }
        File open = rig.recorder.snapshot().runningFile;
        Suites.check(open != null && open.isFile() && Insights.compute(Collections.singletonList(open), open, null).exCount == 0,
            "real writer identifies its open file before the first save");
        rig.recorder.stop("participant", rig.now);
        Suites.check(open.equals(rig.recorder.snapshot().file) && rig.recorder.snapshot().runningFile == null, "closed file becomes available to Insights");
        rig.recorder.start(new Recorder.Config(), rig.now);
        Recorder.Snapshot second = rig.recorder.snapshot();
        Insights.Data during = Insights.compute(Arrays.asList(open, second.runningFile), second.runningFile, null);
        Suites.check(open.equals(second.file) && second.runningFile != null && !open.equals(second.runningFile)
            && during.exCount == 1 && during.totalCleanSec == 30, "a second writer leaves the previous completed practice in the totals");
        rig.recorder.stop("participant", rig.now);
        return open;
    }

    private static void signatures(File dir) throws Exception {
        File first = rig(dir);
        mark(first, History.Session.read(first).review.dayState, seg(0,15000,"deep"), seg(15000,25000,"body_effort"));
        File cleared = file(dir,"no-state","sitting","sss",true,"",20,"participant");
        Files.write(cleared.toPath(), Suites.text(cleared).replace("\"calm\"", "\"tired\"").getBytes(StandardCharsets.UTF_8));
        mark(cleared, "", seg(0,30000,"thoughts"));
        Insights.BucketSignature noState = Insights.computeBucketSignatures(Collections.singletonList(cleared), null).get("thoughts");
        Suites.check(noState.sessions == 1 && noState.windows == 3 && noState.dayStates.isEmpty(),
            "a saved empty day state keeps the windows without restoring tired to the personal signature");
        // Two clean windows, one noisy, one disconnected, then two clean. The tag at 45001 misses the midpoint.
        File other = file(dir,"other","sitting","shnxsh",true,"",20,"participant");
        mark(other, "stressed", seg(0,5000,"body_calm"), seg(5001,15000,"thoughts"),
            seg(15001,35000,"drowsy"), seg(45001,49999,"daydream"), seg(55000,55000,"daydream"));
        Map<String, Insights.BucketSignature> map = Insights.computeBucketSignatures(Arrays.asList(first, other), () -> true);
        Suites.check(new ArrayList<>(map.keySet()).equals(Arrays.asList(Review.BUCKETS)), "all five signature buckets in the first app's order");
        Insights.BucketSignature calm = map.get("body_calm"), effort = map.get("body_effort");
        Suites.check(calm.windows == 3 && calm.sessions == 2 && new HashSet<>(calm.dayStates).equals(new HashSet<>(Arrays.asList("calm","stressed"))),
            "a boundary belongs to the first marked period, one session per bucket, review day state takes priority");
        Suites.check(effort.windows == 1 && effort.sessions == 1 && effort.medDAlphaDb == 0 && effort.medDThetaDb == 0
            && effort.medIafHz == 10 && effort.medEyes10s == 0, "identical reference rhythm: zero delta dB, 10 Hz, no blinks");
        Suites.check(calm.medIafHz == 10 && calm.medEyes10s == 0, "median of the three eye counts 0, 0, 2");
        Suites.check(map.get("thoughts").medEyes10s == 2 && map.get("thoughts").medIafHz == 12 && map.get("daydream").windows == 1 && map.get("drowsy").windows == 0
            && Double.isNaN(map.get("drowsy").medIafHz), "unmarked and noisy/disconnected windows do not contribute a number");
        Insights.Data frozenList = Insights.compute(Arrays.asList(first, other), other, null);
        Suites.check(frozenList.exCount == 1 && frozenList.totalCleanSec == 30 && frozenList.sigs.get("thoughts").windows == 0,
            "the excluded path never contributes to totals or marked signatures even if an end and review are present");
        List<File> rejected = new ArrayList<>();
        rejected.add(file(dir,"self","sitting","ss",false,"",20,"participant"));
        rejected.add(file(dir,"short","sitting","s",true,"",20,"participant"));
        rejected.add(file(dir,"noisy","sitting","snn",true,"",20,"participant"));
        rejected.add(file(dir,"partial","sitting","ss",true,"",20,"process_interrupted"));
        rejected.add(file(dir,"malformed","sitting","ss",true,"",20,"participant"));
        Files.write(rejected.get(4).toPath(), new byte[]{'{'}, java.nio.file.StandardOpenOption.APPEND);
        rejected.add(file(dir,"broken-wave","sitting","ss",true,"",20,"participant"));
        Files.write(Recording.waveFile(rejected.get(5)).toPath(), new byte[20000]);
        rejected.add(file(dir,"marked-day","day_monitor","ss",true,"",20,"participant"));
        for (File f : rejected) mark(f, "", seg(0,30000,"body_calm"));
        rejected.add(file(dir,"unmarked","sitting","ss",true,"",20,"participant"));
        Suites.check(Insights.computeBucketSignatures(rejected, null).get("body_calm").windows == 0,
            "missing personal reference, short, below 40%, interrupted, malformed, damaged wave, day, and unmarked files excluded");
        File edge = file(dir,"exactly40","sitting","ssxxx",true,"",20,"participant");
        mark(edge, "", seg(0,50000,"thoughts"));
        Suites.check(Insights.computeBucketSignatures(Collections.singletonList(edge), null).get("thoughts").windows == 2, "40% clean analyzed qualifies");
        // PracticeLog 983-990 checks the declared BYTE length even when a correct sample count is also present.
        List<String> lines = Files.readAllLines(edge.toPath(), StandardCharsets.UTF_8);
        long bytes = Recording.waveFile(edge).length();
        lines.set(lines.size()-1, line("end",50000,Json.of("reason","participant","raw_samples_persisted",bytes/2,"raw_file_bytes",bytes+2)));
        Files.write(edge.toPath(), lines, StandardCharsets.UTF_8);
        Suites.check(Insights.computeBucketSignatures(Collections.singletonList(edge), null).get("thoughts").windows == 0, "conflicting declared byte count excludes the entire sitting");
        medianFields();
    }

    private static void medianFields() {
        Windows.Window a = new Windows.Window(), b = new Windows.Window();
        a.dThetaDb = -4; b.dThetaDb = 1; a.dLowAlphaDb = 8; b.dLowAlphaDb = 2;
        a.dHighAlphaDb = -6; b.dHighAlphaDb = 0; a.dAlphaDb = 3; b.dAlphaDb = 2;
        a.dLowBetaDb = -3; b.dLowBetaDb = 2; a.dHighBetaDb = 2; b.dHighBetaDb = 6; a.dBetaDb = 7; b.dBetaDb = 4;
        a.iafHz = 8.5; b.iafHz = 11; a.aperiodicSlope = 1.1112; b.aperiodicSlope = 2;
        b.dSlope = -0.123; a.slowEvents10s = 0.5; b.slowEvents10s = 1; a.emgRatio = 0.25; b.emgRatio = 0.75;
        Insights.BucketSignature s = new Insights.BucketSignature("thoughts", Arrays.asList(a,b), 1, Collections.emptySet());
        Suites.check(s.medDThetaDb == -1.5 && s.medDLowAlphaDb == 5 && s.medDHighAlphaDb == -3 && s.medDAlphaDb == 2.5
            && s.medDLowBetaDb == -0.5 && s.medDHighBetaDb == 4 && s.medDBetaDb == 5.5, "seven independent even-sized dB medians");
        Suites.check(s.medIafHz == 9.75 && s.medSlope == 1.556 && s.medDSlope == -0.123 && Double.isNaN(s.medJump)
            && s.medEyes10s == 0.8 && s.medEmgRatio == 0.5, "first-app rounding per metric, missing samples skipped independently");
        boolean greek = Texts.greek;
        try {
            Texts.greek = true;
            Suites.check(Texts.signatureMetrics(s).equals("IAF 9.8 Hz  ·  1/f 1.56  ·  Μάτια 0.8/10s  ·  EMG 0.50"), "Greek signature metric line");
            Texts.greek = false;
            Suites.check(Texts.signatureMetrics(s).equals("IAF 9.8 Hz  ·  1/f 1.56  ·  Eyes 0.8/10s  ·  EMG 0.50"), "English signature metric line");
        } finally { Texts.greek = greek; }
    }

    private static void limits(File dir) throws Exception {
        List<File> files = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            File f = file(dir,String.format(Locale.ROOT,"limit-%02d",i),"sitting","ss",true,"",20,"participant");
            mark(f, "", seg(0,20000, i == 0 ? "thoughts" : "body_calm"));
            files.add(f);
        }
        Map<String, Insights.BucketSignature> map = Insights.computeBucketSignatures(files, null);
        Suites.check(map.get("body_calm").windows == 28 && map.get("thoughts").windows == 0, "newest fourteen usable files");
        for (int i = 0; i < 30; i++) {
            File shortFile = file(dir,"short-" + i,"sitting","s",true,"",20,"participant");
            mark(shortFile, "", seg(0,10000,"thoughts")); files.add(shortFile);
        }
        Suites.check(Insights.computeBucketSignatures(files, null).get("body_calm").sessions == 0, "thirty analysed marked but too-short recordings exhaust the search");
        // A comment alone does not spend a slot.
        mark(files.get(files.size()-1), "tired");
        Suites.check(Insights.computeBucketSignatures(files, null).get("body_calm").sessions == 1, "unmarked recordings leave room to analyse an older marked sitting");
    }

    /** An AI or offline report needs the signatures and the earlier sessions of the same files: each is analysed once. */
    private static void keptAnalyses(File dir) throws Exception {
        File marked = file(dir,"kept-a","sitting","sss",true,"",20,"participant"), plain = file(dir,"kept-b","sitting","sss",true,"",30,"participant");
        mark(marked, "calm", seg(0,30000,"thoughts"));
        Map<File, Summary> kept = new HashMap<>();
        Map<String, Insights.BucketSignature> map = Insights.computeBucketSignatures(Arrays.asList(marked,plain), null, kept);
        Suites.check(map.get("thoughts").sessions == 1 && kept.keySet().equals(Collections.singleton(marked)),
            "the scan hands over the analysis of the marked file, and of no other");
        Suites.check(kept.get(marked).toJson().equals(Summary.of(marked).toJson()), "what it hands over equals a new analysis, number for number");
        Files.delete(Recording.waveFile(plain).toPath());
        Suites.check(Insights.computeBucketSignatures(Arrays.asList(marked,plain), null, null).get("thoughts").windows == map.get("thoughts").windows,
            "without a place to keep them the signatures are the same");
    }

    /** The card says "last 10 all-day recordings" (InsightsPane 97, 182): one cut short is one of the ten, and nothing newer than the tenth is lost. */
    private static void tenNewestDays(File dir) throws Exception {
        List<File> files = new ArrayList<>();
        for (int i = 0; i < 12; i++) files.add(file(dir,String.format(Locale.ROOT,"ten-%02d",i),"day_monitor","s",false,
            i < 2 ? "Walking" : "Reading",20, i >= 10 ? "" : "participant"));
        Insights.Data d = Insights.compute(files, null, null);
        Suites.check(d.dayCount == 12 && d.activities.size() == 1 && d.activities.get("reading").totalMs == 100000,
            "two newest cut short and eight whole make the ten; the two oldest count as days only");
        // The oldest, whole copy of a newer cut-short log takes that log's place in the list by its own name.
        withId(files.get(0), "TEN-X"); withId(files.get(11), "ten-x");
        d = Insights.compute(files, null, null);
        Suites.check(d.dayCount == 11 && d.activities.size() == 2 && d.activities.get("reading").totalMs == 90000 && d.activities.get("walking").totalMs == 10000,
            "when a whole copy replaces it, the next older day moves into the ten");
    }

    private static void activities(File dir) throws Exception {
        List<File> files = new ArrayList<>();
        File old = file(dir,"day-00","day_monitor","s",false,"Walking",15,"participant");
        File a = file(dir,"day-01","day_monitor","ssx",false,"Διάβασμα",20,"participant");
        File b = file(dir,"day-02","day_monitor","sn",false,"reading",80,"participant");
        files.add(old); files.add(a); files.add(b);
        for (int i=3; i<=10; i++) files.add(file(dir,"day-" + String.format(Locale.ROOT,"%02d",i),"day_monitor","s",false,"",20,"participant"));
        Insights.Data data = Insights.compute(files, null, null);
        Suites.check(data.dayCount == 11 && data.activities.size() == 1, "all eleven count, only the newest ten contribute chapters");
        withId(old, "OLD-DAY");
        files.add(withId(file(dir,"day-99","day_monitor","s",false,"Walking",15,""), "old-day"));
        Insights.Data duplicates = Insights.compute(files,null,null);
        Suites.check(duplicates.dayCount == 11 && duplicates.totalCleanSec == data.totalCleanSec
            && duplicates.activities.size() == 1 && duplicates.activities.get("reading").totalMs == 50000,
            "a later incomplete copy does not move an old day into the ten newest profiles");
        Insights.ActivityProfile p = data.activities.get("reading");
        Summary.Activity left = Summary.of(a).activitySummaries.get(0), right = Summary.of(b).activitySummaries.get(0);
        Suites.check(left.cleanWindows == 2 && left.totalWindows == 3 && right.cleanWindows == 1 && right.totalWindows == 2, "two clean of three and one clean of two");
        Suites.check(p.totalMs == 50000 && near(p.meanAlphaTheta,(2*left.meanAlphaTheta + right.meanAlphaTheta)/3)
            && near(p.meanBetaAlpha,(2*left.meanBetaAlpha + right.meanBetaAlpha)/3), "ratios weighted 2:1 by clean windows");
        Suites.check(near(p.meanEmgRatio,(3*left.meanEmgRatio + 2*right.meanEmgRatio)/5) && p.meanAttention == 44 && p.meanMeditation == 56,
            "EMG and chip weighted 3:2 by all windows; Att (60+160)/5, Med (240+40)/5");
        Summary.Activity absent = new Summary.Activity(); absent.totalWindows = 20; absent.cleanWindows = 15; absent.durationMs = 200000;
        Insights.ActivityProfile sparse = new Insights.ActivityProfile(Arrays.asList(left, absent));
        Suites.check(sparse.totalMs == 230000 && near(sparse.meanEmgRatio,left.meanEmgRatio) && near(sparse.meanBetaAlpha,left.meanBetaAlpha)
            && sparse.meanAttention == 20, "missing metrics add time but do not dilute other chapters");
        Summary.Activity chipOnly = new Summary.Activity(); chipOnly.totalWindows = 1; chipOnly.meanAttention = 33; chipOnly.meanMeditation = 67;
        Suites.check(Texts.activityMetrics(new Insights.ActivityProfile(Collections.singletonList(chipOnly))).trim().equals("Chip: Att 33 · Med 67")
            && Texts.activityMetrics(new Insights.ActivityProfile(Collections.singletonList(absent))).isEmpty(), "a chapter displays only measured values");
        for (int i = 0; i < Texts.ACTIVITIES.length; i++) {
            String key = Texts.ACTIVITY_IDS[i]; Texts.T name = Texts.ACTIVITIES[i];
            Suites.check(key.equals(Texts.activityKey(name.el)) && key.equals(Texts.activityKey(name.en)) && key.equals(Texts.activityKey(key))
                && Texts.activity(key).equals(name.toString()), "same activity stored in either language: " + key);
        }
        Suites.check(Texts.activityKey("Gardening").equals("Gardening"), "custom chapter keeps its own name");
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static void badFile(File dir) throws Exception {
        File newer = file(dir,"skip-z","day_monitor","s",false,"Walking",21,"participant");
        File older = file(dir,"skip-a","sitting","sss",true,"",20,"participant");
        mark(older,"calm",seg(0,30000,"body_calm"));
        File damaged = file(dir,"skip-m","day_monitor","ss",false,"Reading",80,"participant");
        Files.write(damaged.toPath(),Arrays.asList("{"),StandardCharsets.UTF_8,java.nio.file.StandardOpenOption.APPEND);
        // Like a file removed between stat and open: the normal FileInputStream fails on both Windows and Linux.
        File disappeared = new File(dir,"skip-n.jsonl") { @Override public boolean isFile() { return true; } };
        File denied = new File(file(dir,"skip-o","day_monitor","s",false,"Reading",15,"participant").getPath()) {
            @Override public long lastModified() { throw new SecurityException("Cannot read recording metadata"); }
        };
        Insights.Data data = Insights.compute(Arrays.asList(newer,denied,disappeared,damaged,older),null,()->true);
        Suites.check(data != null && data.exCount == 1 && data.dayCount == 1 && data.totalCleanSec == 40,
            "an unreadable and a malformed log contribute no partial totals; both valid neighbours count");
        Suites.check(data != null && data.sigs.get("body_calm").windows == 3 && data.activities.size() == 1
            && data.activities.containsKey("walking"), "healthy signatures and chapters survive a bad log");
        int failures = Recording.readFailures();
        AiPayload.priorContext(Summary.of(older), Collections.singletonList(disappeared), older, null);
        Suites.check(Recording.readFailures() == failures, "report history skips even opening a log without a waveform");
    }

    private static void concurrentReads(File dir) throws Exception {
        File valid = file(dir,"thread-valid","sitting","",false,"",0,"participant");
        AtomicInteger failedDelta = new AtomicInteger();
        Thread failing = new Thread(() -> {
            int before = Recording.readFailures();
            Recording.read(dir);
            failedDelta.set(Recording.readFailures() - before);
        });
        int before = Recording.readFailures();
        failing.start();
        Recording good = Recording.read(valid);
        failing.join();
        Suites.check(failedDelta.get() == 1, "the reader that opened a directory counts its I/O failure");
        Suites.check(good.endIsLast && !good.parseError && Recording.readFailures() == before,
            "a simultaneous successful read sees no failures from the other thread");
    }

    private static void fingerprint(File dir) throws Exception {
        File log = new File(dir, "fingerprint.jsonl"), review = new File(dir, "fingerprint.review.json");
        File running = new File(dir, "growing.jsonl");
        Files.write(running.toPath(), new byte[]{1});
        List<File> files = Arrays.asList(log, running, review);
        String empty = Insights.fingerprint(files, running);
        Files.write(log.toPath(), new byte[]{2});
        String recorded = Insights.fingerprint(files, running);
        Suites.check(!recorded.equals(empty), "adding a closed log changes the key");
        Files.write(review.toPath(), new byte[]{3});
        String rated = Insights.fingerprint(files, running);
        Suites.check(!rated.equals(recorded), "adding its review changes the key");
        Suites.check(rated.equals(Insights.fingerprint(files, running))
            && rated.equals(Insights.fingerprint(Arrays.asList(review, log, running), running)),
            "the same history has one key in any listing order");
        Files.write(running.toPath(), new byte[]{1, 2});
        Suites.check(rated.equals(Insights.fingerprint(files, running)), "growth of the running file is ignored");
        Suites.check(!rated.equals(Insights.fingerprint(files, null))
            && !empty.equals(Insights.fingerprint(Collections.emptyList(), null))
            && !empty.equals(Insights.fingerprint(Collections.emptyList(), new File(dir, "next.jsonl"))),
            "the identity of the running file matters even when it is outside the listing");
        FileTime stamp = Files.getLastModifiedTime(log.toPath());
        Files.write(log.toPath(), new byte[]{2, 4});
        Files.setLastModifiedTime(log.toPath(), stamp);
        String longer = Insights.fingerprint(files, running);
        Suites.check(!longer.equals(rated), "a new size matters even at the same modification time");
        Files.setLastModifiedTime(review.toPath(), FileTime.fromMillis(review.lastModified() - 60_000));
        String updated = Insights.fingerprint(files, running);
        Suites.check(!updated.equals(longer), "a new review timestamp matters even at the same size");
        File raw = Review.companion(log, ".raw16"), directory = new File(dir, "folder.review.json");
        Files.write(raw.toPath(), new byte[]{5});
        Files.createDirectory(directory.toPath());
        Suites.check(updated.equals(Insights.fingerprint(Arrays.asList(null, directory, review, log), running)),
            "directories cannot enter the key");
        String withWave = Insights.fingerprint(Arrays.asList(raw,review,log), running);
        Files.write(raw.toPath(), new byte[]{1,2,3});
        Suites.check(!updated.equals(withWave) && !withWave.equals(Insights.fingerprint(Arrays.asList(raw,review,log), running)),
            "a new or resized waveform invalidates cached Insights");
    }

    private static void cancellation(File dir) {
        Suites.check(Insights.compute(Collections.emptyList(), null, () -> false) == null
            && Insights.computeBucketSignatures(Collections.emptyList(), () -> false) == null, "cancel before any files");
        AtomicInteger poll = new AtomicInteger();
        Suites.check(Insights.compute(Arrays.asList(new File(dir,"day-01.jsonl"),new File(dir,"day-02.jsonl")), null,
            () -> poll.incrementAndGet() < 4) == null, "cancel a scan in progress without publishing partial totals");
    }
}
