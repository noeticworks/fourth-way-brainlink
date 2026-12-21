package gr.fourthway.brainlink2;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/** PracticePane 423-456, 774-884, DayPane 247-274 and PracticeLog 82-124, 364-397, on a stand-in phone. */
final class PracticeSuite {
    static void run() throws Exception {
        boolean language = Texts.greek;
        File dir = Files.createTempDirectory(new File(Suites.root, "build").toPath(), "practice-").toFile();
        try {
            Texts.greek = false;
            form();
            LiveSuite.Rig phone = new LiveSuite.Rig(dir, 0L);
            phone.connect();
            kinds(phone);
            dayActivity(phone);
            references(phone);
            offline(phone);
            legacy(phone);
            activeSignal(phone);
            dayAndExerciseTimers(phone);
            dayContactRecovery(phone);
            referenceContact();
        } finally {
            Texts.greek = language;
            for (File file : dir.listFiles()) Files.delete(file.toPath());
            Files.delete(dir.toPath());
        }
    }

    /** DayPane 404-406 and README rule 6: only Day can show the contact number. */
    private static void activeSignal(LiveSuite.Rig r) {
        Recorder.Snapshot s = new Recorder.Snapshot();
        s.phase = Recorder.Phase.RECORDING;
        s.day = true;
        s.link = Link.State.STREAMING;
        s.poorSignal = 0;
        Suites.check("Contact: Good (0/200)".equals(Texts.activeSignal(s)) && !Texts.signalWarning(s), "calm contact on a streaming Day");
        s.signalLost = true;
        Suites.check("The signal is lost".equals(Texts.activeSignal(s)) && Texts.signalWarning(s), "Day warns even if the link is still up");
        Texts.greek = true;
        Suites.check("Το σήμα χάθηκε".equals(Texts.activeSignal(s)), "Greek loss warning");
        s.signalLost = false;
        Suites.check("Επαφή: Καλή (0/200)".equals(Texts.activeSignal(s)), "Greek Day contact line");
        Texts.greek = false;
        for (Link.State down : new Link.State[]{Link.State.OFF, Link.State.RECONNECTING}) {
            s.link = down;
            Suites.check("The signal is lost".equals(Texts.activeSignal(s)) && Texts.signalWarning(s), "Day warns immediately while " + down);
        }
        s.day = false;
        s.link = Link.State.STREAMING;
        for (String kind : new String[]{"", "A", "B"}) {
            s.research = kind;
            for (int poor : new int[]{0, 50}) {
                s.poorSignal = poor;
                s.signalLost = false;
                Suites.check(Texts.activeSignal(s).isEmpty() && !Texts.signalWarning(s), "blind practice hides good and poor contact");
                s.signalLost = true;
                Suites.check("The signal is lost".equals(Texts.activeSignal(s)) && Texts.signalWarning(s), "blind practice shows only its warning");
            }
        }
        r.link.disconnect(r.now);
        r.recorder.start(new Recorder.Config(), r.now);
        Suites.check(Texts.activeSignal(r.recorder.snapshot()).isEmpty(), "starting a sitting offline is not a signal loss");
        r.connect();
        r.link.lost(r.attempt, r.now);
        Suites.check(!r.recorder.snapshot().signalLost && "The signal is lost".equals(Texts.activeSignal(r.recorder.snapshot())),
            "a link seen during the sitting drops before the eight-second alert");
        r.link.disconnect(r.now);
        Suites.check(Texts.activeSignal(r.recorder.snapshot()).isEmpty(), "his own disconnect ends the immediate link warning");
        r.connect();
        r.known = false;
        r.link.lost(r.attempt, r.now);
        Suites.check(r.recorder.snapshot().link == Link.State.OFF && Texts.signalWarning(r.recorder.snapshot()),
            "an involuntary drop also warns when the radio has no remembered headset to retry");
        r.recorder.stop("participant", r.now);
    }

    private static void dayAndExerciseTimers(LiveSuite.Rig r) throws Exception {
        r.known = true;
        r.connect();
        int pulses = r.pulses, bells = r.bells, alerts = r.alerts;
        r.recorder.start(Practice.day(1, 0), r.now);
        r.advance(r.now + 30 * 60_000L);
        Recorder.Snapshot timed = r.recorder.snapshot();
        Suites.check(timed.phase == Recorder.Phase.IDLE && "timer_complete".equals(first(timed.file,"end").get("reason")),
            "the thirty-minute Day closes on its timer");
        Suites.check(r.pulses == pulses + 1 && r.bells == bells && r.alerts == alerts, "timed Day gives just one end pulse");

        pulses = r.pulses;
        r.recorder.start(Practice.day(1, 0), r.now);
        r.recorder.stop("participant",r.now);
        Suites.check(r.pulses == pulses && r.bells == bells && r.alerts == alerts, "manual Day stop is silent");

        r.recorder.start(Practice.day(0, 0), r.now);
        feed(r,1);
        r.recorder.finish(r.recorder.snapshot().session,"switched_to_practice",r.now);
        File day = r.recorder.snapshot().file;
        Suites.check("switched_to_practice".equals(first(day,"end").get("reason")) && Recording.read(day).endedWithIntactWave(day),
            "switching to Practice closes the Day with its recording intact");
        Practice next = new Practice();
        next.chooseKind(Practice.COMPARISON);
        next.reference = 2; next.duration = 4; next.durationWords = "1";
        r.recorder.start(next.config(false),r.now);
        feed(r,60);
        Recorder.Snapshot exercise = r.recorder.snapshot();
        Suites.check(exercise.phase == Recorder.Phase.IDLE && exercise.note == Recorder.Note.SAVED && !day.equals(exercise.file)
            && "control_usual".equals(first(exercise.file,"start").get("category"))
            && "timer_complete".equals(first(exercise.file,"end").get("reason")), "new Comparison reaches its own one-minute end");
    }

    private static void referenceContact() {
        Recorder.Snapshot s = new Recorder.Snapshot();
        s.phase = Recorder.Phase.REFERENCE; s.link = Link.State.STREAMING; s.poorSignal = 0;
        Suites.check("Contact: Good (0/200)".equals(Texts.referenceSignal(s)),"reference reads good contact");
        s.poorSignal = 180;
        Suites.check("Contact: Noise 180/200".equals(Texts.referenceSignal(s)),"reference reads poor contact");
        s.link = Link.State.RECONNECTING;
        Suites.check(Texts.SIGNAL_LOST.en.equals(Texts.referenceSignal(s)),"reference loses its number when disconnected");
    }

    private static void dayContactRecovery(LiveSuite.Rig r) throws Exception {
        Recorder.Snapshot s = new Recorder.Snapshot();
        s.phase = Recorder.Phase.RECORDING; s.day = true; s.link = Link.State.STREAMING; s.signalLost = true;
        s.poorSignal = 51;
        Suites.check("The signal is lost · Noise 51/200".equals(Texts.activeSignal(s)), "poor streaming Day keeps its contact reading");
        s.poorSignal = 50;
        Suites.check("The signal is lost".equals(Texts.activeSignal(s)), "sample loss at the contact threshold has no number");
        s.poorSignal = 200; s.link = Link.State.RECONNECTING;
        Suites.check("The signal is lost".equals(Texts.activeSignal(s)), "disconnected Day has no stale contact number");
        s.day = false; s.link = Link.State.STREAMING;
        for (String kind : new String[]{"","A","B"}) {
            s.research = kind;
            Suites.check("The signal is lost".equals(Texts.activeSignal(s)), "active Practice remains blind at 200/200");
        }
        r.recorder.start(Practice.day(0,0), r.now);
        feed(r,1);
        r.link.lost(r.attempt,r.now);
        r.advance(r.now + Recorder.NO_SIGNAL_ALERT_SEC * 1000L);
        Suites.check(Texts.signalWarning(r.recorder.snapshot()), "running Day warns after a sustained loss");
        r.connect(); feed(r,1);
        Suites.check(!Texts.signalWarning(r.recorder.snapshot()) && "Contact: Good (0/200)".equals(Texts.activeSignal(r.recorder.snapshot())),
            "the loss warning clears on a clean second after reconnection");
        r.recorder.stop("participant",r.now);
    }

    private static void form() {
        Practice form = new Practice();
        Suites.check(form.kind == Practice.SITTING && form.minutes() == 5 && form.config(false).referenceSec == 60,
            "initial sitting: five minutes and a 60 s reference");
        for (int i = 0; i < 4; i++) {
            form.duration = i;
            Suites.check(form.minutes() == new int[]{3, 5, 10, 20}[i], "preset " + i);
        }
        form.duration = 4;
        for (int i = 1; i <= 60; i++) {
            form.durationWords = " " + i + " ";
            Suites.check(form.config(false) != null && form.config(false).minutes == i, "custom duration " + i);
        }
        for (String text : new String[]{"", "  ", "-1", "0", "61", "4.5", "xx", "999999999999"}) {
            form.durationWords = text;
            Suites.check(form.config(false) == null, "invalid minutes refused: '" + text + "'");
        }
        form.duration = 1;
        form.chooseKind(Practice.OWN);
        form.aim = "  ";
        Suites.check(form.config(false) == null, "My own requires a nonblank aim");
        form.aim = "  Listen  ";
        Suites.check("Listen".equals(form.config(false).aim), "My own keeps his words, trimmed");
        form.posture = 2;
        form.chooseKind(Practice.BODY);
        Suites.check(form.eyes == 1 && form.posture == 2 && form.task == 2, "body point opens eyes and selects reading, keeping posture");
        form.chooseEyes(0);
        Suites.check(form.task == 0, "closing eyes changes reading to day plan");
        form.task = 1;
        form.chooseEyes(1);
        Suites.check(form.task == 2, "opening eyes changes counting to reading");
        form.task = 3;
        form.chooseEyes(0);
        Suites.check(form.task == 3, "quiet rest survives an eyes change");
        form.chooseKind(Practice.OWN);
        Suites.check(form.eyes == 0 && form.posture == 2 && form.task == 3, "My own keeps the participant's context");
        form.chooseKind(Practice.SITTING);
        Suites.check(form.eyes == 0 && form.posture == 0 && form.task == 0, "returning to Sitting restores closed, sitting, day plan");
        form.chooseKind(Practice.RESEARCH);
        form.researchLength = 4;
        for (int i = 3; i <= 11; i++) {
            form.researchWords = Integer.toString(i);
            Suites.check((form.config(true) != null) == (i >= 4 && i <= 10), "Research length " + i);
        }
        String[] oldLengths = {"3", "5", "10", "15", "20", "30", "45", "60"};
        for (int i = 0; i < oldLengths.length; i++) {
            form.restoreSteps(i, i % 7);
            form.chooseKind(Practice.SITTING);
            Suites.check(Integer.toString(form.minutes()).equals(oldLengths[i]), "previous sitting length at step " + i);
            form.chooseKind(Practice.RESEARCH);
            Suites.check(form.minutes() == 4 + i % 7, "previous Research length at step " + i);
        }
        Suites.check(Texts.dialClock(59_999L).equals("00:59") && Texts.dialClock(3_600_000L).equals("1:00:00"),
            "the recording dial uses the first app's two-digit minutes (Strings 148-154)");
    }

    private static void kinds(LiveSuite.Rig r) throws Exception {
        String[][] cases = {
            {"research", "research_a_belly", "Research A · Belly · 10′", "Belly", "Sitting", "sitting", "closed", "mental_plan"},
            {"sitting", "sitting_5m", "Sitting 5′", "Belly", "", "sitting", "closed", "mental_plan"},
            {"body_point", "body_belly__reading", "Belly · Reading · 5′", "Belly", "Reading", "reading", "open", "reading"},
            {"control_usual", "usual_reading", "Comparison · Reading · 5′", "Belly", "Reading", "reading", "open", "reading"},
            {"custom", "own_exercise", "Listen · 5′", "Belly", "", "custom", "closed", "mental_plan"},
            {"research", "research_b_belly", "Research B · Belly + reading · 10′", "Belly", "Reading", "reading", "open", "mental_plan"}
        };
        String[] keys = {"category", "exercise", "title", "body_point", "activity", "activity_key", "eyes", "baseline_task"};
        for (int i = 0; i < cases.length; i++) {
            Practice form = new Practice();
            form.chooseKind(i == 5 ? Practice.RESEARCH : i);
            if (i == 5) form.chooseResearch(1);
            if (i == 4) form.aim = "Listen";
            form.reference = 2;   // None
            File file = record(r, form.config(false));
            Map<String, Object> start = first(file, "start");
            for (int j = 0; j < keys.length; j++) field(start, keys[j], cases[i][j]);
            field(start, "day_state", "calm");
            field(start, "posture", "sitting");
            field(start, "feedback_mode", "blind");
            field(start, "aim_text", i == 4 ? "Listen" : "");
            field(start, "sitting_minutes", i == 1 ? "5" : "0");
            field(start, "target_minutes", i == 0 || i == 5 ? "10" : "5");
            Suites.check(LiveSuite.records(file, "aim").size() == (i == 4 ? 1 : 0), "only a supplied aim has a record");
        }
        Texts.greek = true;
        Practice form = new Practice();
        form.chooseKind(Practice.BODY);
        form.body = 6;
        form.bodyWords = "  Αριστερός ώμος! ";
        form.activity = 4;
        form.activityWords = "  Στον κήπο  ";
        form.aim = "   Να θυμάμαι   ";
        form.state = 3;
        form.posture = 1;
        form.task = 1;
        form.reference = 2;
        File file = record(r, form.config(false));
        Map<String, Object> start = first(file, "start");
        field(start, "exercise", "body_αριστερός_ώμος__στον_κήπο");
        field(start, "activity_key", "other_στον_κήπο");
        field(start, "title", "Αριστερός ώμος! · Στον κήπο · 5′");
        field(start, "posture", "lying");
        field(start, "day_state", "tired");
        field(start, "baseline_task", "mental_count");
        field(start, "aim_text", "Να θυμάμαι");
        field(first(file, "aim"), "text", "Να θυμάμαι");
        form.bodyWords = form.activityWords = " ";
        start = first(record(r, form.config(false)), "start");
        field(start, "body_point", "Ελεύθερο σημείο");
        field(start, "activity", "Άλλη δραστηριότητα");
        form.activity = 1;
        field(first(record(r, form.config(false)), "start"), "activity_key", "computer_work");
        for (int i = 0; i < 4; i++) {
            start = first(record(r, Practice.day(i, i)), "start");
            field(start, "category", "day_monitor");
            field(start, "exercise", "day_monitor");
            field(start, "activity_key", "day_monitor");
            field(start, "activity", "");
            field(start, "body_point", "");
            field(start, "title", new String[]{"Καταγραφή ημέρας", "Καταγραφή ημέρας · 30′", "Καταγραφή ημέρας · 1 ώρα", "Καταγραφή ημέρας · 2 ώρες"}[i]);
            field(start, "target_minutes", new String[]{"0", "30", "60", "120"}[i]);
            field(start, "day_state", new String[]{"calm", "stressed", "hyperaroused", "tired"}[i]);
            field(start, "eyes", "open");
            field(start, "posture", "active");
            field(start, "baseline_task", "quiet");
            field(start, "feedback_mode", "blind");
        }
        Texts.greek = false;
    }

    private static void references(LiveSuite.Rig r) throws Exception {
        r.bellOn = false;
        Practice form = new Practice();
        form.aim = "Stay here";
        form.state = 2;
        form.posture = 1;
        form.task = 1;
        for (int sec : new int[]{30, 60}) {
            form.reference = sec == 30 ? 0 : 1;
            long tap = r.now;
            int pulses = r.pulses;
            r.recorder.start(form.config(false), tap);
            feed(r, sec - 1);
            Recorder.Snapshot before = r.recorder.snapshot();
            Suites.check(before.phase == Recorder.Phase.REFERENCE && before.referenceLeftSec == 1 && before.referenceSec == sec,
                sec + " s reference stays in its own step up to the last second");
            feed(r, 1);
            Recorder.Snapshot began = r.recorder.snapshot();
            Suites.check(began.phase == Recorder.Phase.RECORDING && began.referenceMade && began.elapsedMs == 0L
                && began.targetMs == 300_000L && r.pulses == pulses + 1, sec + " s accepted at its deadline with two pulses");
            r.recorder.cancelReference(before.session, r.now);
            r.recorder.skipReference(before.session, r.now);
            Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING, "late Skip or Cancel cannot finish the practice");
            File file = stop(r);
            field(first(file, "start"), "baseline_mode", "pre_session");
            Map<String, Object> base = first(file, "baseline");
            field(base, "task", "mental_count");
            field(base, "posture", "lying");
            field(base, "eyes", "closed");
            field(base, "day_state", "hyperaroused");
            List<String> rows = Files.readAllLines(file.toPath(), java.nio.charset.StandardCharsets.UTF_8);
            Suites.check(rows.size() >= 4 && rows.get(1).contains("\"type\":\"aim\"") && rows.get(2).contains("\"type\":\"baseline\""),
                "aim comes immediately after start, before the baseline");

            pulses = r.pulses;
            r.recorder.start(form.config(false), r.now);
            r.advance(r.now + sec * 1000L);   // no usable signal
            Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING && !r.recorder.snapshot().referenceMade && r.pulses == pulses + 1,
                "the same quality gate rejects an empty " + sec + " s reference");
            field(first(stop(r), "start"), "baseline_mode", "none");
        }
        r.recorder.start(form.config(false), r.now);
        feed(r, 15);   // enough to make a usable reference: Skip must still discard it
        r.advance(r.now + 475L);
        r.packet(Standin.sample(12));
        long skipped = r.now;
        long session = r.recorder.snapshot().session;
        r.recorder.skipReference(session, skipped);
        r.advance(skipped + 1000L);
        File file = stop(r);
        Suites.check(LiveSuite.records(file, "baseline").isEmpty() && "none".equals(first(file, "start").get("baseline_mode")),
            "Skip discards the reference even with 15 clean seconds");
        List<Map<String, Object>> seconds = LiveSuite.records(file, "eeg_window");
        File raw = new File(file.getParentFile(), Json.str(first(file, "start"), "raw_file", ""));
        Suites.check(seconds.size() == 1 && Json.lng(seconds.get(0), "@", -1) == 1000L && Json.lng(seconds.get(0), "duration_ms", -1) == 1000L
            && Json.lng(seconds.get(0), "raw_count", -1) == 0 && raw.isFile() && raw.length() == 0, "Skip starts a fresh grid and waveform at the tap");
        int files = file.getParentFile().list().length;
        r.recorder.start(form.config(false), r.now);
        r.recorder.skipReference(session, r.now);   // from the previous session
        feed(r, 10);
        r.recorder.cancelReference(r.recorder.snapshot().session, r.now);
        r.advance(r.now + 65_000L);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.REFERENCE_STOPPED
            && file.getParentFile().list().length == files, "Cancel discards the reference and never opens a file");
    }

    private static void dayActivity(LiveSuite.Rig r) throws Exception {
        r.recorder.start(Practice.day(0, 0), r.now);
        long day = r.recorder.snapshot().session;
        r.recorder.markDay(day, "reading", "Reading", r.now);
        r.recorder.markDay(day, "reading", "Reading", r.now);
        Suites.check(r.recorder.snapshot().activityId.equals("reading"), "the running day keeps the selected activity across windows");
        File file = stop(r);
        Suites.check(LiveSuite.records(file, "activity_change").size() == 1, "one change opens one activity chapter");
        r.recorder.start(Practice.day(1, 0), r.now);
        r.recorder.markDay(day, "walking", "Walking", r.now);
        r.recorder.finish(day, "switched_to_practice", r.now);
        Suites.check(r.recorder.snapshot().activityId.isEmpty() && r.recorder.snapshot().phase == Recorder.Phase.RECORDING,
            "a fresh day has no activity and cannot be closed or marked by the previous day's controls");
        stop(r);
    }

    private static void offline(LiveSuite.Rig r) throws Exception {
        r.link.disconnect(r.now);
        r.bellOn = false;
        int alerts = r.alerts, pulses = r.pulses, bells = r.bells;
        r.recorder.start(Practice.day(0, 0), r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.CONNECT_FIRST,
            "Day refuses Start without a headset");

        Recorder.Config rawDay = new Recorder.Config();
        rawDay.day = true;
        r.recorder.start(rawDay, r.now);
        Recorder.Snapshot day = r.recorder.snapshot();
        Suites.check(day.phase == Recorder.Phase.RECORDING && day.day && day.link == Link.State.OFF,
            "a raw day config starts recording before the headset streams");
        stop(r);

        Practice form = new Practice();
        r.recorder.start(form.config(false), r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING, "offline sitting starts at the tap");
        r.advance(r.now + 55_000L);
        File file = stop(r);
        field(first(file, "start"), "feedback_mode", "blind");
        field(first(file, "start"), "baseline_mode", "none");
        Suites.check(r.alerts == alerts && r.bells == bells && r.pulses == pulses && LiveSuite.records(file, "contact_alert").isEmpty()
            && Recording.hasEnd(file) && LiveSuite.records(file, "eeg_window").size() == 55, "offline sitting is recorded without a contact alert");
        // He has not disconnected: this time a known headset is being looked for but never answers.
        r.answer = 2;
        r.link.connect(r.now);
        r.recorder.start(form.config(false), r.now);
        r.advance(r.now + 55_000L);
        file = stop(r);
        Suites.check(r.alerts == alerts && !r.recorder.snapshot().signalLost && LiveSuite.records(file, "baseline").isEmpty()
            && LiveSuite.records(file, "contact_alert").isEmpty() && LiveSuite.records(file, "eeg_window").size() == 55,
            "absence of a headset that has never streamed is silent while the recorder looks for it");
        r.link.disconnect(r.now);
        r.answer = 0;
        form.chooseKind(Practice.RESEARCH);
        r.recorder.start(form.config(false), r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.CONNECT_FIRST,
            "ordinary Research still requires the headset");
        record(r, form.config(true));   // stand-in Research still works offline
    }

    private static void legacy(LiveSuite.Rig r) throws Exception {
        r.connect();
        for (int kind = 0; kind < 3; kind++) {
            Recorder.Config c = new Recorder.Config();   // the inputs used by the frozen recorder suite
            c.minutes = 5;
            c.day = kind == 1;
            c.research = kind == 2 ? "A" : "";
            Map<String, Object> start = first(record(r, c), "start");
            field(start, "title", new String[]{"sitting_5m", "day_monitor", "Research A · Belly · 5′"}[kind]);
            field(start, "day_state", "");
            field(start, "baseline_task", "quiet");
            field(start, "posture", kind == 1 ? "active" : "sitting");
        }
    }

    private static File record(LiveSuite.Rig r, Recorder.Config c) {
        r.recorder.start(c, r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING, "start opens a recording");
        return stop(r);
    }

    private static File stop(LiveSuite.Rig r) {
        r.recorder.stop("participant", r.now);
        return r.recorder.snapshot().file;
    }

    private static void feed(LiveSuite.Rig r, int seconds) throws Exception {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        for (int i = 0; i < 512; i++) packet.write(Standin.sample(i));
        packet.write(Standin.SUMMARY);
        for (int i = 0; i < seconds; i++) {
            r.advance(r.now + 500L);
            r.packet(packet.toByteArray());
            r.advance(r.now + 500L);
        }
    }

    private static Map<String, Object> first(File file, String type) throws Exception {
        List<Map<String, Object>> rows = file == null ? java.util.Collections.emptyList() : LiveSuite.records(file, type);
        return rows.isEmpty() ? java.util.Collections.emptyMap() : rows.get(0);
    }

    private static void field(Map<String, Object> data, String key, String expected) {
        Suites.check(expected.equals(String.valueOf(data.get(key))), key + ": expected [" + expected + "], got [" + data.get(key) + "]");
    }
}
