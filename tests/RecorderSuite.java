package gr.fourthway.brainlink2;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The suite "recorder", as far as the core goes: the recording writer and the recovery after a kill.
 * (The service and the Bluetooth link join this suite when the phone app is built.)
 */
final class RecorderSuite {
    private static final String STEM = "20261204-144409-ee7fd358";   // a 5-minute sitting with its own reference

    static void run() throws Exception {
        json();
        String nested = "1";
        for (int i = 0; i < 64; i++) nested = i % 2 == 0 ? "[" + nested + "]" : "{\"a\":" + nested + "}";
        Suites.check(Json.parse(nested) != null, "64 levels of mixed JSON are accepted");
        boolean deep = false;
        try { Json.parse("[" + nested + "]"); }
        catch (Json.Bad bad) { deep = bad.getMessage().equals("nesting too deep"); }
        Suites.check(deep, "65 levels are rejected before stack exhaustion");
        exercise(null);
        File original = Suites.recording(STEM);
        if (original.isFile()) exercise(original);
    }

    static File synthetic(File dir, String stem, int seconds, boolean varying) throws Exception {
        Reference ref = new Reference();
        ref.cleanSeconds = 60;
        ref.createdUnixMs = 1_000_000L;
        Recording.Writer w = new Recording.Writer(dir, stem,
            Json.of("schema", 2, "wall_unix_ms", 1_000_000L, "category", "sitting", "baseline_mode", "pre_session",
                "has_raw16", true), ref);
        SecondStats stats = new SecondStats();
        Frames.Summary chip = new Frames.Summary();
        chip.bands = new int[]{10,20,40,30,15,10,5,2};
        for (int sec = 0; sec < seconds; sec++) {
            long end = (sec + 1L) * 1000L;
            chip.poorSignal = varying && sec / 30 % 2 == 1 ? 100 : 0;
            stats.summary(end - 100, chip);
            for (int i = 0; i < 512; i++) {
                int sample = (int) Math.round(45 * Math.sin(2 * Math.PI * 10 * i / 512) + 12 * Math.sin(2 * Math.PI * 6 * i / 512));
                stats.raw(sample);
                w.sample(sample);
            }
            w.second(stats.close(end, 1000, true), end, 0);
        }
        w.end("participant", seconds * 1000L);
        return w.jsonl;
    }

    private static void exercise(File original) throws Exception {
        File dir = Files.createTempDirectory("fw2-recorder-").toFile();
        try {
            trailingRecord(dir);
            if (original == null) {
                original = synthetic(dir, "sitting", 300, false);
                Summary s = Summary.of(original);
                Suites.check(s.durationMs == 300000 && s.cleanPercent >= 99 && "pre_session".equals(s.baselineSource),
                    "five-minute synthetic recording has a pre-session reference and clean signal");
            }
            File copy = rewrite(original, dir, "whole", Integer.MAX_VALUE);
            Suites.check(Arrays.equals(Files.readAllBytes(Recording.waveFile(original).toPath()),
                Files.readAllBytes(Recording.waveFile(copy).toPath())), "the rewritten waveform equals the original, byte for byte");
            offsetsMatch(original, copy);
            Suites.check(Summary.of(copy).toJson().equals(Summary.of(original).toJson()),
                "a recording written by the writer analyses exactly like the original");
            Suites.check(Summary.of(copy).complete, "the rewritten recording is complete");
            Suites.check(Recording.hasEnd(copy), "it ends with an end record");
            byte[] before = Files.readAllBytes(copy.toPath());
            Suites.check(Recording.recover(copy, "process_interrupted") && Arrays.equals(before, Files.readAllBytes(copy.toPath())),
                "closing an already closed recording changes nothing");

            // A closed recording stays as it is, whatever an editor or a copy did to its last line end.
            String whole = new String(before, StandardCharsets.UTF_8);
            for (String ending : new String[]{"", "\n\n", "\r\n\r\n \n"}) {
                File odd = new File(dir, "odd.jsonl");
                byte[] bytes = (whole.trim() + ending).getBytes(StandardCharsets.UTF_8);
                Files.write(odd.toPath(), bytes);
                Suites.check(Recording.hasEnd(odd) && Recording.recover(odd, "process_interrupted") && Arrays.equals(bytes, Files.readAllBytes(odd.toPath())),
                    "a closed recording with " + ending.length() + " odd bytes after its end record is left alone");
            }

            boolean refused = false;
            try { new Recording.Writer(dir, "whole", Json.of("wall_unix_ms", 1L), null); }
            catch (IOException exists) { refused = true; }
            Suites.check(refused, "an existing recording is never overwritten");

            // Killed after 120 seconds, in the middle of writing a line.
            File killed = rewrite(original, dir, "killed", 120);
            String row = Files.readAllLines(original.toPath(), StandardCharsets.UTF_8).get(150);
            try (FileOutputStream out = new FileOutputStream(killed, true)) {
                out.write(row.substring(0, row.length() * 3 / 4).getBytes(StandardCharsets.UTF_8));   // longer than an end record
            }
            long cutAt = killed.length() - row.length() * 3 / 4;
            Summary open = Summary.of(killed);
            Suites.check(!open.complete && open.completenessIssue.equals("malformed_jsonl_line,missing_end_record"),
                "a killed recording is reported as cut off: " + open.completenessIssue);
            Suites.check(!Recording.hasEnd(killed), "it has no end record yet");
            Suites.check(Recording.recover(killed, "process_interrupted"), "it is closed at the next start");
            List<String> lines = Files.readAllLines(killed.toPath(), StandardCharsets.UTF_8);
            Suites.check(killed.length() > cutAt && killed.length() < cutAt + 400 && lines.get(lines.size() - 1).startsWith("{\"type\":\"end\""),
                "the half line is gone and one end record stands in its place");
            Summary closed = Summary.of(killed);
            Suites.check(Recording.hasEnd(killed) && !closed.truncatedOrMalformed, "after closing every line is whole and the last is the end record");
            Suites.check(closed.completenessIssue.equals("interrupted_or_partial,raw_marked_incomplete"),
                "the closed recording says it was interrupted: " + closed.completenessIssue);
            Suites.check(closed.windows.size() == 12 && closed.durationMs >= 120_000L && closed.durationMs < 121_000L,
                "its 120 seconds are analysed: " + closed.windows.size() + " windows, " + closed.durationMs + " ms");
            Suites.check(closed.cleanPercent > 0, "and give numbers: clean " + closed.cleanPercent + "%");

            // Killed so that the last line is whole but cannot be read.
            File garbled = rewrite(original, dir, "garbled", 60);
            try (FileOutputStream out = new FileOutputStream(garbled, true)) {
                out.write((row.substring(0, row.length() / 2) + "\n").getBytes(StandardCharsets.UTF_8));
            }
            Suites.check(Recording.recover(garbled, "process_interrupted") && Recording.hasEnd(garbled), "a recording with an unreadable last line is closed");
            Summary mended = Summary.of(garbled);
            Suites.check(!mended.truncatedOrMalformed && mended.completenessIssue.equals("interrupted_or_partial,raw_marked_incomplete")
                && mended.windows.size() == 6 && mended.durationMs >= 60_000L && mended.durationMs < 61_000L,
                "and reads as interrupted after 60 s, with no unreadable line left: " + mended.completenessIssue + ", " + mended.durationMs + " ms");

            // A name that is taken by a waveform file, or by anything else, is refused, and nothing is left or emptied.
            File taken = new File(dir, "taken.raw16");
            Files.write(taken.toPath(), new byte[]{1, 2, 3, 4});
            boolean kept = false;
            try { new Recording.Writer(dir, "taken", Json.of("wall_unix_ms", 1L), null); }
            catch (IOException exists) { kept = true; }
            Suites.check(kept && taken.length() == 4 && !new File(dir, "taken.jsonl").exists(), "an existing waveform file is not emptied, and no empty recording stays beside it");

            // A start record the writer cannot write leaves no file behind: no start time, or a value JSON has no word for.
            for (Map<String, Object> bad : Arrays.asList(new LinkedHashMap<String, Object>(), Json.of("wall_unix_ms", 1L, "x", Double.NaN))) {
                boolean thrown = false;
                try { new Recording.Writer(dir, "unstarted", bad, null); }
                catch (RuntimeException cannot) { thrown = true; }
                Suites.check(thrown && !new File(dir, "unstarted.jsonl").exists() && !new File(dir, "unstarted.raw16").exists(),
                    "a start record with " + bad.keySet() + " is refused and leaves no file");
            }

            // The last row is whole and only its line feed is missing: it is kept.
            File noFeed = rewrite(original, dir, "nofeed", 30);
            byte[] rows = Files.readAllBytes(noFeed.toPath());
            Files.write(noFeed.toPath(), Arrays.copyOf(rows, rows.length - 1));
            List<String> was = Files.readAllLines(noFeed.toPath(), StandardCharsets.UTF_8);
            Suites.check(rows[rows.length - 1] == 10 && Recording.recover(noFeed, "process_interrupted"), "a recording whose last row lacks its line feed is closed");
            List<String> now = Files.readAllLines(noFeed.toPath(), StandardCharsets.UTF_8);
            Map<String, Object> closing = Json.object(now.get(now.size() - 1));
            Suites.check(now.size() == was.size() + 1 && now.subList(0, was.size()).equals(was) && "end".equals(closing.get("type"))
                && Json.lng(closing, "elapsed_ms", -1) == Json.lng(Json.object(was.get(was.size() - 1)), "elapsed_ms", -2),
                "that row stays, and the end record after it carries its time");

            // Damage after the end record: the end record stands and no second one is added.
            for (String damage : new String[]{"{\"type\":\"eeg_win", "{\"type\":\"eeg_win\n", "\t\t not a record\n\n"}) {
                File torn = new File(dir, "torn.jsonl");
                Files.write(torn.toPath(), (whole + damage).getBytes(StandardCharsets.UTF_8));
                Suites.check(!Recording.hasEnd(torn) && Recording.recover(torn, "process_interrupted") && Arrays.equals(before, Files.readAllBytes(torn.toPath())),
                    "text after the end record is cut off and the recording is as it was closed");
            }

            // An end record without its time and data is not one: the reader would refuse it.
            File bare = rewrite(original, dir, "bare", 30);
            try (FileOutputStream out = new FileOutputStream(bare, true)) { out.write("{\"type\":\"end\"}\n".getBytes(StandardCharsets.UTF_8)); }
            Suites.check(!Recording.hasEnd(bare), "a line that only says end does not close a recording");
            Suites.check(Recording.recover(bare, "process_interrupted") && Recording.hasEnd(bare) && Summary.of(bare).windows.size() == 3
                && !Summary.of(bare).truncatedOrMalformed, "it is replaced by a whole end record, and the 30 seconds are read");

            // The waveform file stops taking writes: only samples that were written count as saved.
            Recording.Writer failing = new Recording.Writer(dir, "failing", Json.of("wall_unix_ms", 1L), null);
            for (int i = 0; i < 5000; i++) failing.sample(i);
            failing.rawFile.close();
            for (int i = 0; i < 3000; i++) failing.sample(i);
            failing.second(new SecondStats.Second(), 500, 0L);
            failing.second(new SecondStats.Second(), 900, 0L);
            failing.end("test", 1000);
            List<String> said = Files.readAllLines(failing.jsonl.toPath(), StandardCharsets.UTF_8);
            Map<String, Object> ended = Json.obj(Json.object(said.get(said.size() - 1)), "data");
            Suites.check(failing.raw.length() == 8192 && Json.lng(ended, "raw_samples_persisted", -1) == 4096 && Json.lng(ended, "raw_samples_received", -1) == 8000
                && Json.lng(ended, "raw_samples_total", -1) == 4096
                && Json.lng(ended, "raw_file_bytes", -1) == 8192 && !Json.bool(ended, "raw_complete", true) && Json.bool(ended, "partial", false),
                "after a failed write the end record counts the 4096 samples in the file, not the 8000 received: " + said.get(said.size() - 1));
            boolean bothSay = said.size() == 5 && "raw_write_error".equals(Json.object(said.get(1)).get("type"));
            for (int i = 2; i <= 3 && bothSay; i++) {
                Map<String, Object> lost = Json.obj(Json.object(said.get(i)), "data");
                bothSay = "eeg_window".equals(Json.object(said.get(i)).get("type")) && Json.isNull(lost, "raw_offset_samples") && !Json.bool(lost, "raw_write_ok", true);
            }
            Map<String, Object> error = Json.obj(Json.object(said.get(1)), "data");
            Suites.check(bothSay && Json.lng(Json.object(said.get(1)), "elapsed_ms", -1) == 500
                && Json.lng(error, "raw_samples_received", -1) == 8000 && Json.lng(error, "raw_samples_persisted", -1) == 4096,
                "and each second after it says that its samples are not in the file; the error itself is written once, with its counts");

            // The disk fills in the middle of a write: the count of saved samples is what the file holds.
            Recording.Writer filling = new Recording.Writer(dir, "filling", Json.of("wall_unix_ms", 1L), null);
            filling.rawFile.close();
            filling.rawFile = new FileOutputStream(filling.raw, true) {
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    super.write(b, off, 2);
                    throw new IOException("the disk is full");
                }
            };
            filling.sample(7);
            filling.sample(8);
            filling.end("test", 10);
            said = Files.readAllLines(filling.jsonl.toPath(), StandardCharsets.UTF_8);
            ended = Json.obj(Json.object(said.get(said.size() - 1)), "data");
            Map<String, Object> atEnd = Json.obj(Json.object(said.get(1)), "data");
            Suites.check(said.size() == 3 && "raw_write_error".equals(Json.object(said.get(1)).get("type")) && Json.lng(Json.object(said.get(1)), "elapsed_ms", -1) == 10
                && Json.lng(atEnd, "raw_samples_received", -1) == 2 && Json.lng(atEnd, "raw_samples_persisted", -1) == 1 && !filling.running(),
                "a write that fails at the end of the recording is said in the file too, with its counts");

            Suites.check(filling.raw.length() == 2 && Json.lng(ended, "raw_samples_persisted", -1) == 1 && Json.lng(ended, "raw_samples_total", -1) == 1
                && Json.lng(ended, "raw_samples_received", -1) == 2 && !Json.bool(ended, "raw_complete", true),
                "a write that stops half way counts the one sample that reached the file: " + said.get(said.size() - 1));

            // The disk reports the failure only when the waveform file is closed: it is still said, and the recording is partial.
            Recording.Writer late = new Recording.Writer(dir, "late", Json.of("wall_unix_ms", 1L), null);
            late.rawFile.close();
            late.rawFile = new FileOutputStream(late.raw, true) {
                @Override public void close() throws IOException {
                    super.close();
                    try (java.io.RandomAccessFile lost = new java.io.RandomAccessFile(late.raw, "rw")) { lost.setLength(0); }
                    throw new IOException("the write did not reach the disk");
                }
            };
            late.sample(7);
            late.end("test", 10);
            said = Files.readAllLines(late.jsonl.toPath(), StandardCharsets.UTF_8);
            ended = Json.obj(Json.object(said.get(said.size() - 1)), "data");
            Suites.check(said.size() == 3 && "raw_write_error".equals(Json.object(said.get(1)).get("type")) && Json.bool(ended, "partial", false)
                && !Json.bool(ended, "raw_complete", true) && !late.running()
                && Json.lng(ended, "raw_samples_received", -1) == 1 && Json.lng(ended, "raw_samples_persisted", -1) == 0 && Json.lng(ended, "raw_file_bytes", -1) == 0
                && Json.lng(Json.obj(Json.object(said.get(1)), "data"), "raw_samples_persisted", -1) == 0 && Json.lng(Json.object(said.get(1)), "elapsed_ms", -1) == 10,
                "a failure reported at the close of the waveform is said, makes the recording partial, and the saved count is what the file holds");

            // The same failure with every byte in the file: the length looks right, and the recording is still not called complete.
            Recording.Writer unsure = new Recording.Writer(dir, "unsure", Json.of("wall_unix_ms", 1L), null);
            unsure.rawFile.close();
            unsure.rawFile = new FileOutputStream(unsure.raw, true) {
                @Override public void close() throws IOException {
                    super.close();
                    throw new IOException("the write may not have reached the disk");
                }
            };
            unsure.sample(7);
            FileOutputStream handle = unsure.jsonlFile;
            unsure.end("test", 10);
            said = Files.readAllLines(unsure.jsonl.toPath(), StandardCharsets.UTF_8);
            ended = Json.obj(Json.object(said.get(said.size() - 1)), "data");
            Suites.check(said.size() == 3 && unsure.raw.length() == 2 && Json.lng(ended, "raw_samples_persisted", -1) == 1
                && !Json.bool(ended, "raw_complete", true) && Json.bool(ended, "partial", false),
                "a waveform whose last write was not confirmed is partial, whatever its length: " + said.get(said.size() - 1));
            Suites.check(!handle.getFD().valid(), "after the end the writer has let go of the recording's file");

            // A record that cannot be written stops the writer: nothing is put after a line that may be half in the file.
            Recording.Writer cut = new Recording.Writer(dir, "cut", Json.of("wall_unix_ms", 1L), null);
            cut.second(new SecondStats.Second(), 1000, 0L);
            cut.jsonlFile.close();
            boolean stopped = false;
            try { cut.add("note", 1500, Json.of()); } catch (IOException cannotWrite) { stopped = true; }
            cut.end("test", 2000);
            Suites.check(stopped && !cut.running() && Files.readAllLines(cut.jsonl.toPath(), StandardCharsets.UTF_8).size() == 2
                && Recording.recover(cut.jsonl, "process_interrupted") && Summary.of(cut.jsonl).durationMs == 1000,
                "a record that cannot be written stops the writer, and the recording is closed afterwards at its last whole second");

            // Nothing can be written any more, not even the end record: the writer still stops and lets go of its files.
            Recording.Writer full = new Recording.Writer(dir, "full", Json.of("wall_unix_ms", 1L), null);
            full.rawFile.close();
            full.sample(7);
            full.jsonlFile.close();
            boolean threw = false;
            try { full.end("test", 10); } catch (IOException cannotWrite) { threw = true; }
            full.sample(8);
            Suites.check(threw && !full.running() && full.samplesReceived() == 1 && !Recording.hasEnd(full.jsonl)
                && Recording.recover(full.jsonl, "process_interrupted") && Recording.hasEnd(full.jsonl),
                "when the end cannot be written the writer stops all the same, and the recording is closed as interrupted afterwards");

            // Samples that are still in memory when the recording ends, or when the app drops the writer in order, reach the file.
            // (A killed process is another matter: what it had not yet handed over, at most the samples since the last second, is lost.)
            Recording.Writer brief = new Recording.Writer(dir, "brief", Json.of("wall_unix_ms", 1L), null);
            for (int i = 0; i < 100; i++) brief.sample(i);
            brief.end("test", 200);
            said = Files.readAllLines(brief.jsonl.toPath(), StandardCharsets.UTF_8);
            ended = Json.obj(Json.object(said.get(said.size() - 1)), "data");
            Recording.Writer dropped = new Recording.Writer(dir, "dropped", Json.of("wall_unix_ms", 1L), null);
            for (int i = 0; i < 100; i++) dropped.sample(i);
            dropped.abandon();
            Suites.check(brief.raw.length() == 200 && Json.lng(ended, "raw_samples_persisted", -1) == 100 && Json.bool(ended, "raw_complete", false)
                && dropped.raw.length() == 200, "the last samples before the end are written, at an end and when the writer is dropped");

            File none = new File(dir, "none.jsonl");
            Suites.check(!Recording.recover(none, "process_interrupted") && !none.exists(), "closing a name that does not exist creates no file");

            File empty = new File(dir, "empty.jsonl");
            Suites.check(empty.createNewFile() && !Recording.recover(empty, "process_interrupted") && empty.length() == 0,
                "an empty file is left alone");
            byte[] half = row.substring(0, 200).getBytes(StandardCharsets.UTF_8);
            Files.write(empty.toPath(), half);
            Suites.check(!Recording.recover(empty, "process_interrupted") && Arrays.equals(half, Files.readAllBytes(empty.toPath())),
                "a file with only half a first line is left alone");
        } finally {
            File[] left = dir.listFiles();
            if (left != null) for (File f : left) f.delete();
            dir.delete();
        }
    }

    static void trailingRecord(File dir) throws Exception {
        Recording.Writer w = new Recording.Writer(dir, "trailing", Json.of("wall_unix_ms", 1000L, "category", "sitting"), null);
        SecondStats.Second s = new SecondStats.Second();
        s.durationMs = 1000L;
        s.subscribed = true;
        s.rawCount = 512;
        s.poorSignal = 0;
        s.contactGood = true;
        s.dataSufficient = true;
        for (int sec = 1; sec <= 10; sec++) {
            for (int i = 0; i < 512; i++) w.sample(i % 32);
            w.second(s, sec * 1000L, 0L);
        }
        File f = w.end("participant", 10_000L);
        Suites.check(Summary.of(f).complete && Recording.read(f).endedWithIntactWave(f),
            "a closed synthetic recording is complete before trailing lines");
        try (FileOutputStream out = new FileOutputStream(f, true)) {
            out.write((Json.write(Json.of("type", "eeg_window", "elapsed_ms", 11_000L,
                "data", Json.of("duration_ms", 1000, "subscribed", false, "raw_count", 0))) + "\n")
                .getBytes(StandardCharsets.UTF_8));
        }
        Summary after = Summary.of(f);
        Suites.check(!after.complete && after.completenessIssue.contains("trailing_records_after_end")
            && !Recording.read(f).endedWithIntactWave(f),
            "trailing record after end marks summary and intact-wave check incomplete: " + after.completenessIssue);
        try (FileOutputStream out = new FileOutputStream(f, true)) {
            out.write((Json.write(Json.of("type", "end", "elapsed_ms", 12_000L,
                "data", Json.of("reason", "participant", "raw_samples_received", 5120L,
                    "raw_samples_persisted", 5120L, "raw_samples_total", 5120L,
                    "raw_file_bytes", 10240L, "raw_complete", true, "partial", false))) + "\n")
                .getBytes(StandardCharsets.UTF_8));
        }
        Summary secondEnd = Summary.of(f);
        Suites.check(!secondEnd.complete && secondEnd.completenessIssue.contains("trailing_records_after_end")
            && !Recording.read(f).endedWithIntactWave(f),
            "a second end record after a trailing record still marks recording incomplete: " + secondEnd.completenessIssue);
        Files.deleteIfExists(f.toPath());
        Files.deleteIfExists(w.raw.toPath());
    }

    /** Writes the first {@code seconds} seconds of a recording again, through the writer. */
    private static File rewrite(File original, File dir, String stem, int seconds) throws Exception {
        byte[] bytes = Files.readAllBytes(Recording.waveFile(original).toPath());
        short[] wave = new short[bytes.length / 2];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(wave);
        Recording.Writer writer = null;
        Map<String, Object> start = null;
        int written = 0;
        for (String line : Files.readAllLines(original.toPath(), StandardCharsets.UTF_8)) {
            Map<String, Object> rec = Json.object(line);
            String type = Json.str(rec, "type", "");
            long elapsed = Json.lng(rec, "elapsed_ms", 0);
            Map<String, Object> d = Json.obj(rec, "data");
            if (type.equals("start")) {
                start = d;
            } else if (type.equals("baseline")) {
                writer = new Recording.Writer(dir, stem, start, Reference.fromJson(d));
            } else if (type.equals("eeg_window")) {
                if (written++ >= seconds) break;
                SecondStats.Second s = new SecondStats.Second();
                s.durationMs = Json.lng(d, "duration_ms", 0);
                s.subscribed = Json.bool(d, "subscribed", false);
                s.rawCount = Json.integer(d, "raw_count", 0);
                s.contactGood = Json.bool(d, "contact_good", false);
                s.dataSufficient = Json.bool(d, "data_sufficient", false);
                s.summaryCount = Json.integer(d, "summary_count", 0);
                s.rawMin = Json.integer(d, "raw_min", 0);
                s.rawMax = Json.integer(d, "raw_max", 0);
                s.rawRms = Json.dbl(d, "raw_rms", 0);
                s.emgProxy = Json.dbl(d, "emg_proxy", 0);
                s.blinks = Json.integer(d, "blinks", 0);
                s.poorSignal = Json.integer(d, "poor_signal", -1);
                s.poorSignalAgeMs = Json.lng(d, "quality_age_ms", -1);
                s.attention = Json.integer(d, "attention", -1);
                s.meditation = Json.integer(d, "meditation", -1);
                s.ap = Json.integer(d, "ap", -1);
                s.grind = Json.integer(d, "grind", -1);
                s.batteryPct = Json.integer(d, "battery_pct", -1);
                s.alphaThetaRatio = Json.dbl(d, "alpha_theta_ratio", Double.NaN);
                s.betaAlphaRatio = Json.dbl(d, "beta_alpha_ratio", Double.NaN);
                s.spectralEntropy = Json.dbl(d, "spectral_entropy", Double.NaN);
                Map<String, Object> g = Json.obj(d, "gravity");
                if (g != null) {
                    s.hasGravity = true;
                    s.gravX = Json.integer(g, "x", 0);
                    s.gravY = Json.integer(g, "y", 0);
                    s.gravZ = Json.integer(g, "z", 0);
                    s.headMotion = Json.dbl(g, "motion", 0);
                    s.gravityCount = Json.integer(g, "frames", 0);
                }
                int offset = Json.integer(d, "raw_offset_samples", 0);
                for (int i = offset; i < offset + s.rawCount; i++) writer.sample(wave[i]);
                writer.second(s, elapsed, 0L);
            } else if (type.equals("end")) {
                writer.end(Json.str(d, "reason", ""), elapsed);
            } else {
                writer.add(type, elapsed, d);
            }
        }
        if (writer.running()) writer.abandon();   // the kill: no end record
        return writer.jsonl;
    }

    private static void offsetsMatch(File original, File copy) throws Exception {
        List<String> a = Files.readAllLines(original.toPath(), StandardCharsets.UTF_8);
        List<String> b = Files.readAllLines(copy.toPath(), StandardCharsets.UTF_8);
        Suites.check(a.size() == b.size(), "the rewritten recording has the same " + a.size() + " records, got " + b.size());
        int bad = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            Map<String, Object> x = Json.object(a.get(i)), y = Json.object(b.get(i));
            Map<String, Object> dx = Json.obj(x, "data"), dy = Json.obj(y, "data");
            // The reference record carries the millisecond at which the first app wrote it (1); the writer puts it at 0.
            boolean same = x.get("type").equals(y.get("type"))
                && (x.get("type").equals("baseline") || x.get("elapsed_ms").equals(y.get("elapsed_ms")));
            for (String key : new String[]{"raw_offset_samples", "raw_count", "raw_persisted_count", "raw_samples_persisted",
                "raw_samples_received", "raw_samples_total", "reason", "raw_file_bytes", "raw_complete", "partial", "emg_proxy", "blinks", "poor_signal", "has_raw16"}) {
                Object vx = dx.get(key), vy = dy.get(key);
                if (vx instanceof Number && vy instanceof Number) same &= ((Number) vx).doubleValue() == ((Number) vy).doubleValue();
                else same &= vx == null ? vy == null : vx.equals(vy);
            }
            if (!same && bad++ < 3) System.out.println("    record " + (i + 1) + "\n    original " + a.get(i) + "\n    written  " + b.get(i));
        }
        Suites.check(bad == 0, "every record keeps its time, its place in the waveform and its values, " + bad + " differ");
    }

    /** The JSON reader and writer on values of every kind, and on cut-off text. */
    private static void json() throws Exception {
        String text = "{\"a\":1,\"b\":-2.5,\"c\":\"x\\\"y\\n\\u03b1\",\"d\":[true,false,null],\"e\":{\"f\":1.0E-4},\"g\":12345678901234}";
        Map<String, Object> o = Json.object(text);
        Suites.check(Json.lng(o, "a", 0) == 1 && Json.dbl(o, "b", 0) == -2.5 && Json.str(o, "c", "").equals("x\"y\nα"), "numbers and strings are read");
        Suites.check(Json.isNull(o, "missing") && Json.integer(o, "missing", 7) == 7 && Json.lng(o, "g", 0) == 12345678901234L, "missing values give the fallback");
        Suites.check(Json.dbl(Json.obj(o, "e"), "f", 0) == 1.0E-4 && Json.integer(o, "b", 0) == -2, "a number is cut to the type asked");
        Suites.check(Json.object(Json.write(o)).equals(o), "what is written reads back the same");
        Suites.check(Json.write(Json.of("n", 2.0, "m", 2.5, "s", "α")).equals("{\"n\":2,\"m\":2.5,\"s\":\"α\"}"), "a whole number is written without a fraction");
        Suites.check(Json.lng(Json.object("{\"a\":1}x"), "a", 0) == 1, "text after the closing brace is ignored, as in the first app");
        for (String cut : new String[]{"", "{", "{\"a\":1", "{\"a\":1,", "{\"a\":\"x", "[1]", "{\"a\":tru}", "{\"a\":1 \"b\":2}", "{\"a\":-Infinity}", "{\"a\":NaN}"}) {
            boolean refused = false;
            try { Json.object(cut); } catch (Json.Bad bad) { refused = true; }
            Suites.check(refused, "cut-off or broken text is refused: " + cut);
        }
    }
}
