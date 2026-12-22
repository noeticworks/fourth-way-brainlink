package gr.fourthway.brainlink2;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The suite "recorder", as far as the app goes: the link and the recorder with a stand-in clock and
 * a stand-in radio, on the real packet captures, and the one recording thread.
 */
final class LiveSuite {
    private static final String NOT_CARRIED = " | not carried: ";
    private static final List<Link.Command> SENT = new ArrayList<>();   // every command of every case below
    private static final List<File> DIRS = new ArrayList<>();

    /** The stand-in phone: a clock that the test moves, a radio that notes what it is told, the phone's calls counted. */
    static final class Rig implements Link.Radio, Recorder.Platform {
        long now;
        final Link link;
        final Recorder recorder;
        final List<Long> opens = new ArrayList<>(), writes = new ArrayList<>();
        final List<String> cues = new ArrayList<>();   // the Research vibrations, as "EFFORT@ms" from the rig's first moment
        final long born;
        long seed = 20_261_207L;
        String cueFails;                 // what the vibrator answers to a cue: null when it took it
        boolean known = true, sameName;
        int proofs;
        public void prove() { proofs++; }
        /** What the radio answers to open(): 0 it connects at once, 1 it fails at once, 2 nothing. */
        int answer;
        int attempt, scans, stops, closes, alerts, researchAlerts, bells, pulses, names, changes;
        boolean bellOn = true;           // his option for the sitting bell
        RecordingThread thread;          // set for the cases that run on the real thread
        RecordingThread.Clock clock;
        private final List<Object[]> waiting = new ArrayList<>();   // {time, work}: the radio's answers, in the order of their times

        Rig(File dir, long now) {
            this.now = born = now;
            link = new Link(this);
            recorder = new Recorder(dir, link, this, now);
        }

        private void later(Runnable work) {
            if (thread != null) thread.post(work);
            else waiting.add(new Object[]{now, work});
        }

        /** Moves the clock, doing on the way all that is due in the order of its time; an answer of the radio goes before what is due at the same time, as on the thread. */
        void advance(long to) {
            while (true) {
                RecordingThread.Timed next = RecordingThread.earliest(link, recorder);
                long answerAt = waiting.isEmpty() ? Long.MAX_VALUE : (Long) waiting.get(0)[0];
                if (answerAt <= to && answerAt <= next.due()) {
                    now = Math.max(now, answerAt);
                    ((Runnable) waiting.remove(0)[1]).run();
                } else if (next.due() <= to) {
                    now = Math.max(now, next.due());
                    next.run(now);
                } else {
                    break;
                }
            }
            now = Math.max(now, to);
        }

        long time() { return clock != null ? clock.now() : now; }

        void connect() {
            link.connect(now);
            advance(now);
        }

        void packet(byte[] bytes) { link.bytes(attempt, bytes, now); }

        @Override public boolean known() { return known; }
        @Override public void scan() { scans++; }
        @Override public void stopScan() { stops++; }
        @Override public void open(int id) {
            attempt = id;
            opens.add(time());
            if (answer == 0) later(() -> link.subscribed(id, time()));
            else if (answer == 1) later(() -> link.lost(id, time()));
        }
        @Override public void close() { closes++; }
        @Override public void write(Link.Command command) {
            synchronized (SENT) { SENT.add(command); }
            writes.add(time());
        }

        @Override public long wallMs() { return 1_796_400_000_000L; }
        @Override public String id() { return String.format("%08x-0000-4000-8000-000000000000", sameName ? 1 : ++names); }
        @Override public String version() { return "test"; }
        @Override public void alert(boolean research) {
            alerts++;
            if (research) researchAlerts++;
        }
        @Override public void bell(boolean strike) { if (strike) bells++; else pulses++; }
        @Override public boolean bellOn() { return bellOn; }
        @Override public void changed() { changes++; }
        @Override public long seed() { return seed; }
        @Override public String cue(Recorder.Cue cue) {
            cues.add(cue + "@" + (time() - born));
            return cueFails;
        }
    }

    /** One real packet capture, with the per-second values frozen from the first app's code. */
    static final class Capture {
        String name;
        long[] at;
        byte[][] bytes;
        List<String> frozen;   // line 0 frame counts, 1 a hash, then one line per second, last the reference

        int seconds() { return frozen.size() - 3; }
        long raw() { return frozen == null ? bytes.length * 64L : Long.parseLong(frozen.get(0).replaceFirst("frames raw=(\\d+) .*", "$1")); }
        long rejected() { return Long.parseLong(frozen.get(0).replaceFirst(".* rejected=(\\d+)$", "$1")); }

        /** The first packet at or after a time. */
        int indexAt(long ms) {
            int i = 0;
            while (i < at.length && at[i] < ms) i++;
            return i;
        }
    }

    private static final Map<String, Capture> CAPTURES = new LinkedHashMap<>();

    private static Capture capture(String name) {
        if (!PRIVATE) return CAPTURES.get("synthetic");
        for (Capture c : CAPTURES.values()) if (c.name.contains(name + ".")) return c;
        throw new IllegalArgumentException(name);
    }

    // Eight packets a second, one extended summary. Every second has the same known sample count and maximum.
    private static Capture syntheticCapture() {
        Capture c = new Capture();
        c.name = "synthetic";
        int seconds = 180;
        c.at = new long[seconds * 8];
        c.bytes = new byte[c.at.length][];
        byte[][] packets = new byte[8][];
        for (int i = 0; i < packets.length; i++) {
            byte[][] data = new byte[64][];
            for (int j = 0; j < 64; j++)
                data[j] = raw((int) Math.round(50 * Math.sin(2 * Math.PI * 10 * (64 * i + j) / 512)));
            packets[i] = i == 2 ? join(summary(0), new byte[]{6,42,7,88}, join(data)) : join(data);
        }
        for (int i = 0; i < c.at.length; i++) {
            c.at[i] = 1000L + 125L * i;
            c.bytes[i] = packets[i % 8];
        }
        return c;
    }

    static Capture packets(File f) throws Exception {
        Capture c = new Capture();
        c.name = f.getName();
        List<Long> at = new ArrayList<>();
        List<byte[]> bytes = new ArrayList<>();
        for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty()) continue;
            Map<String, Object> rec = Json.object(line);
            String hex = Json.str(rec, "hex", "");
            if (hex.isEmpty()) continue;
            byte[] b = new byte[hex.length() / 2];
            for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            at.add(Math.round(Json.dbl(rec, "t", 0.0) * 1000.0));
            bytes.add(b);
        }
        c.at = new long[at.size()];
        for (int i = 0; i < c.at.length; i++) c.at[i] = at.get(i);
        c.bytes = bytes.toArray(new byte[0][]);
        return c;
    }

    private static final boolean PRIVATE = new File(Suites.root, "recordings/ble-captures").isDirectory();
    private static void load() throws Exception {
        if (!PRIVATE) {
            CAPTURES.put("synthetic", syntheticCapture());
            return;
        }
        for (File f : Suites.sorted(new File(Suites.root, "recordings/ble-captures"), ".jsonl")) {
            Capture c = packets(f);
            c.frozen = Files.readAllLines(new File(Suites.root, "reference/expected-captures/" + c.name.replaceFirst("\\.jsonl$", ".txt")).toPath(), StandardCharsets.UTF_8);
            CAPTURES.put(c.name, c);
        }
    }

    /** Other devices announce the headset's service too: at first only one with its name is taken, then the first one heard. */
    private static void firstPairing() {
        Suites.check(Link.takes("BrainLink_Pro", 0) && Link.takes("BrainLink_Lite", 0) && Link.takes("brainlink", 0), "a headset that says its name is taken at once");
        for (String other : new String[]{null, "", "Nordic_UART", "My BrainLink case"})
            Suites.check(!Link.takes(other, 0) && !Link.takes(other, 2_999) && Link.takes(other, 3_000), "3 s for the named one, then any that has the service: " + other);
        Suites.check(Link.NAME_FIRST_MS * 2 < Link.SCAN_MS, "a headset without a name still has more than half of the search left");
    }

    static void run() throws Exception {
        firstPairing();
        load();
        try {
            link();
            if (PRIVATE) captures();
            contactAndProof();
            dropAndReturn();
            writeErrors();
            reference();
            made();
            bufferedSummaries();
            edges();
            timer();
            bellOption();
            day();
            research();
            researchEdges();
            names();
            kill();
            thread();
            commands();
        } finally {
            clean();
        }
    }

    /** Where the case "research" leaves a copy of its two sessions, for the PC suite that reads them with both analyses; null in a test run. */
    private static File keep;

    /** Only the case "research", leaving its sessions in a folder (Suites' "research-files"). */
    static void researchFiles(File into) throws Exception {
        keep = into;
        load();
        try {
            research();
        } finally {
            clean();
        }
    }

    private static void kept(File dir) throws Exception {
        if (keep == null) return;
        keep.mkdirs();
        for (String name : files(dir)) Files.copy(new File(dir, name).toPath(), new File(keep, name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static void clean() {
        for (File dir : DIRS) {
            File[] left = dir.listFiles();
            if (left != null) for (File f : left) f.delete();
            dir.delete();
        }
    }

    static File temp() throws Exception {
        File dir = Files.createTempDirectory("fw2-live-").toFile();
        DIRS.add(dir);
        return dir;
    }

    private static Recorder.Config sitting(int minutes, boolean reference) {
        Recorder.Config c = new Recorder.Config();
        c.minutes = minutes;
        c.reference = reference;
        return c;
    }

    /** Hands the packets [from, to) to the link at their own times, moved by shift. */
    private static void feed(Rig r, Capture c, int from, int to, long shift) {
        for (int i = from; i < to; i++) {
            r.advance(c.at[i] + shift);
            r.packet(c.bytes[i]);
        }
    }

    /** Runs the grid to its next step and stops there, as the first app's replay ends with one last second. */
    private static File finish(Rig r) {
        long end = r.recorder.due();
        r.advance(end);
        r.recorder.stop("participant", end);
        return r.recorder.snapshot().file;
    }

    static List<Map<String, Object>> records(File jsonl, String type) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String line : Files.readAllLines(jsonl.toPath(), StandardCharsets.UTF_8)) {
            Map<String, Object> rec = Json.object(line);
            if (type.equals(Json.str(rec, "type", ""))) {
                Map<String, Object> data = new LinkedHashMap<>(Json.obj(rec, "data"));
                data.put("@", Json.lng(rec, "elapsed_ms", -1L));
                out.add(data);
            }
        }
        return out;
    }

    /** One value of every record, joined by commas. */
    static String column(List<Map<String, Object>> records, String key) {
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> r : records) b.append(b.length() > 0 ? "," : "").append(r.get(key));
        return b.toString();
    }

    static long sum(List<Map<String, Object>> records, String key) {
        long total = 0;
        for (Map<String, Object> r : records) total += Json.lng(r, key, 0L);
        return total;
    }

    private static List<String> files(File dir) {
        String[] names = dir.list();
        List<String> out = new ArrayList<>(Arrays.asList(names == null ? new String[0] : names));
        java.util.Collections.sort(out);
        return out;
    }

    /** The same pairs with every number in one spelling: a file holds 59 where the memory held 59.0. */
    private static String same(String flat) {
        StringBuilder b = new StringBuilder();
        for (String pair : flat.split(";")) {
            int eq = pair.indexOf('=');
            String value = pair.substring(eq + 1);
            try {
                double d = Double.parseDouble(value);
                if (d == (double) (long) d) value = Long.toString((long) d);
            } catch (NumberFormatException notANumber) { /* text, a list or null: as it is */ }
            b.append(pair, 0, eq + 1).append(value).append(';');
        }
        return b.toString();
    }

    /** The frozen v1 signal fields, without the writer's waveform metadata. */
    private static Map<String, Object> signal(Map<String, Object> row, long contactDelay) {
        Map<String, Object> out = Replay.v1Signal(row);
        for (String key : new String[]{"@", "raw_persisted_count", "raw_offset_samples", "raw_write_ok", "new_bad_checksums"}) out.remove(key);
        // Convert only the measured buffering interval back to v1's clock. Age still compares exactly.
        if (contactDelay > 0 && !Json.isNull(out, "quality_age_ms"))
            out.put("quality_age_ms", Json.lng(out, "quality_age_ms", -1) - contactDelay);
        return out;
    }

    /**
     * The seconds of a file against the frozen ones: {equal, cut in two, different}. When the link
     * makes a new connection inside a second, the recorder closes that second at the drop, so it is
     * in the file as two parts; the two must add up to it.
     */
    private static int[] compare(String name, List<Map<String, Object>> rows, List<String> frozen, List<Long> delays) {
        int next = 0, equal = 0, cut = 0, different = 0, second = 0;
        for (String line : frozen) {
            long delay = delays.get(second++);
            String want = same(line.substring("second ".length(), line.indexOf(NOT_CARRIED)));
            if (next >= rows.size()) { different++; continue; }
            Map<String, Object> row = signal(rows.get(next++), delay);
            long duration = Json.lng(row, "duration_ms", 0L);
            if (duration != 1000L && next < rows.size()) {
                Map<String, Object> rest = signal(rows.get(next++), delay);
                boolean whole = duration + Json.lng(rest, "duration_ms", 0L) == 1000L;
                row.put("duration_ms", 1000L);
                rest.put("duration_ms", 1000L);
                if (whole && same(Replay.flat(row, "")).equals(want) && same(Replay.flat(rest, "")).equals(want)) cut++;
                else different++;
            } else if (same(Replay.flat(row, "")).equals(want)) {
                equal++;
            } else if (different++ < 2) {
                System.out.println("    " + name + "\n    expected " + want + "\n    got      " + same(Replay.flat(row, "")));
            }
        }
        if (next != rows.size()) different++;
        return new int[]{equal, cut, different};
    }

    private static List<Long> gaps(List<Long> times) {
        List<Long> out = new ArrayList<>();
        for (int i = 1; i < times.size(); i++) out.add(times.get(i) - times.get(i - 1));
        return out;
    }

    /** Moves the clock in steps of a second, with a sample of the signal arriving at each. */
    private static void alive(Rig r, long to) {
        while (r.now + 1000L <= to) {
            r.advance(r.now + 1000L);
            r.link.sample(r.now);
        }
        r.advance(to);
    }

    private static void link() throws Exception {
        final List<String> seen = new ArrayList<>();
        Link.Listener spy = new Link.Listener() {
            @Override public void link(Link.State state, long nowMs) { seen.add(state + "@" + nowMs); }
            @Override public void bytes(byte[] packet, long receivedMs) { seen.add("bytes@" + receivedMs); }
        };

        // No headset known: a scan, then the connection, then the start command.
        Rig r = new Rig(null, 1000L);
        r.link.listen(spy);
        r.known = false;
        r.link.connect(r.now);
        Suites.check(r.link.state() == Link.State.SCANNING && r.scans == 1 && r.opens.isEmpty(), "with no headset known, Connect starts a scan");
        r.advance(3000L);
        r.known = true;
        r.link.found(r.now);
        Suites.check(r.link.state() == Link.State.CONNECTING && r.opens.equals(Arrays.asList(3000L)), "the headset that was found is connected to");
        r.link.bytes(r.attempt, new byte[]{1}, r.now);   // a packet that comes before the radio says the connection is up
        r.advance(3000L);
        Suites.check(r.link.state() == Link.State.STREAMING && seen.equals(Arrays.asList("SCANNING@1000", "CONNECTING@3000", "STREAMING@3000", "bytes@3000")) && r.stops == 1 && r.writes.size() == 1,
            "the scan is stopped, and a packet that comes before the radio's report brings the link up and is passed on: " + seen);
        alive(r, 3000L + 45_000L);
        Suites.check(r.writes.equals(Arrays.asList(3000L, 3350L, 3700L, 4050L, 24_050L, 44_050L)), "the start command goes out four times 350 ms apart and then every 20 s: " + r.writes);
        r.link.bytes(r.attempt, new byte[]{1}, r.now);
        r.link.bytes(r.attempt - 1, new byte[]{1}, r.now);
        Suites.check(seen.get(seen.size() - 1).equals("bytes@48000") && seen.size() == 5, "packets of this connection are passed on, those of an older one are not");
        r.link.lost(r.attempt, r.now);
        r.link.bytes(r.attempt, new byte[]{1}, r.now);
        Suites.check(seen.size() == 6 && seen.get(5).equals("OFF@48000"), "nor those of a connection that has ended");

        // A scan that finds nothing ends by itself.
        r = new Rig(null, 0L);
        r.known = false;
        r.link.connect(0L);
        r.advance(6499L);
        boolean still = r.link.state() == Link.State.SCANNING;
        r.advance(6500L);
        Suites.check(still && r.link.state() == Link.State.OFF && r.link.why().equals("not_found") && r.stops == 1, "a scan that finds nothing is stopped after 6.5 s");
        r.link.found(7000L);
        Suites.check(r.link.state() == Link.State.OFF && r.opens.isEmpty(), "a headset reported after the scan ended is not connected to");
        r.link.connect(8000L);
        r.link.notFound(8010L);
        boolean ended = r.link.state() == Link.State.OFF && r.link.why().equals("not_found") && r.stops == 2;
        r.known = true;
        r.link.connect(9000L);
        r.link.notFound(9010L);
        Suites.check(ended && r.link.state() == Link.State.CONNECTING, "a scan that the radio could not make ends at once, and only a scan is ended so");
        r.known = true;
        r.link.connect(8000L);
        r.advance(8000L);
        Suites.check(r.link.state() == Link.State.STREAMING && r.link.why().isEmpty(), "a new connection clears the reason why the link went off");

        // A connection that never comes up, with no recording running: one try, then off.
        r = new Rig(null, 0L);
        r.answer = 2;
        r.link.connect(0L);
        r.advance(13_999L);
        still = r.link.state() == Link.State.CONNECTING;
        r.advance(200_000L);
        Suites.check(still && r.link.state() == Link.State.OFF && r.link.why().equals("lost") && r.opens.size() == 1,
            "without a recording, a connection that does not come up within 14 s is given up");

        // The radio searches for the remembered headset first: when it is heard, the connection gets its own 14 s, once.
        r = new Rig(null, 0L);
        r.answer = 2;
        r.link.connect(0L);
        r.advance(13_000L);
        r.link.heard(r.attempt - 1, r.now);   // an older try: not heard
        r.advance(13_999L);
        r.link.heard(r.attempt, r.now);
        r.advance(20_000L);
        still = r.link.state() == Link.State.CONNECTING;
        r.link.heard(r.attempt, r.now);       // a second time in the same try: no more time
        r.advance(27_998L);
        still &= r.link.state() == Link.State.CONNECTING;
        r.advance(27_999L);
        Suites.check(still && r.link.state() == Link.State.OFF && r.link.why().equals("lost") && r.opens.size() == 1,
            "a headset heard late in its try is given 14 s to connect from then, once");
        r.link.heard(r.attempt, r.now);
        r.advance(200_000L);
        Suites.check(r.link.state() == Link.State.OFF && r.opens.size() == 1, "and a try that has ended is not woken by it");

        // Only the try that is running is given the time: an older try's search changes nothing.
        r = new Rig(null, 0L);
        r.answer = 2;
        r.link.connect(0L);
        r.advance(13_000L);
        r.link.heard(r.attempt - 1, r.now);
        r.advance(13_999L);
        still = r.link.state() == Link.State.CONNECTING;
        r.advance(14_000L);
        Suites.check(still && r.link.state() == Link.State.OFF && r.link.why().equals("lost"), "a headset heard by an older try gives the running try no more time");

        // While the data is on there is no time limit to set: a late report of the search does not end the stream.
        r = new Rig(null, 0L);
        r.connect();
        still = r.link.state() == Link.State.STREAMING;
        r.link.heard(r.attempt, r.now);
        alive(r, 60_000L);
        Suites.check(still && r.link.state() == Link.State.STREAMING && r.opens.size() == 1, "a headset reported as heard while its data is on does not end the stream");

        // During a recording, in a try to reconnect: the same 14 s from the moment it is heard, then the wait.
        r = new Rig(null, 0L);
        r.answer = 2;
        r.link.keep(true, 0L);
        r.advance(10_000L);
        still = r.link.state() == Link.State.RECONNECTING;
        r.link.heard(r.attempt, r.now);
        r.advance(23_999L);
        still &= r.opens.size() == 1;
        r.advance(30_000L);
        Suites.check(still && r.opens.equals(Arrays.asList(0L, 26_500L)) && r.link.state() == Link.State.RECONNECTING,
            "a try to reconnect that hears the headset is given 14 s from then, and the next try comes after the wait: " + r.opens);

        // During a recording: tries that fail at once, at the first app's waits.
        r = new Rig(null, 0L);
        r.answer = 1;
        r.link.keep(true, 0L);
        r.advance(900_000L);
        List<Long> waits = gaps(r.opens);
        boolean ladder = waits.size() >= 33;
        for (int i = 0; ladder && i < 33; i++) ladder = waits.get(i) == (i < 6 ? 2500L : i < 18 ? 10_000L : i < 30 ? 30_000L : 60_000L);
        Suites.check(ladder && r.link.state() == Link.State.RECONNECTING, "tries to reconnect wait 2.5 s six times, 10 s twelve times, 30 s twelve times, then 60 s: " + waits.subList(0, Math.min(34, waits.size())));

        // Tries that get no answer are given 14 s each.
        r = new Rig(null, 0L);
        r.answer = 2;
        r.link.keep(true, 0L);
        r.advance(60_000L);
        Suites.check(r.opens.equals(Arrays.asList(0L, 16_500L, 33_000L, 49_500L)), "a try with no answer is given 14 s, then the wait: " + r.opens);
        int old = r.attempt - 1;
        r.answer = 0;
        r.link.subscribed(old, r.now);
        r.link.lost(old, r.now);
        Suites.check(r.link.state() == Link.State.RECONNECTING && r.opens.size() == 4, "an answer to an older try is not heard");
        r.advance(66_000L);
        Suites.check(r.link.state() == Link.State.STREAMING && r.opens.size() == 5 && r.writes.get(0) == 66_000L, "the next try connects, and the start command goes out again");
        alive(r, 70_000L);
        r.link.lost(r.attempt, r.now);
        r.advance(72_500L);
        Suites.check(r.opens.get(5) == 72_500L && r.link.state() == Link.State.STREAMING, "after a connection the waits start again from 2.5 s");

        // The stream stalls: one more start command after 8 s, one new connection after 16 s, then nothing more.
        r = new Rig(null, 0L);
        r.connect();
        alive(r, 30_000L);
        r.writes.clear();
        r.advance(45_999L);
        Suites.check(r.writes.equals(Arrays.asList(38_000L, 41_050L)) && r.opens.size() == 1, "8 s without a sample: the start command once more, beside the one every 20 s: " + r.writes);
        r.advance(46_000L);
        Suites.check(r.opens.equals(Arrays.asList(0L, 46_000L)) && r.link.state() == Link.State.STREAMING && r.closes >= 2, "16 s without a sample: one new connection");
        r.advance(300_000L);
        Suites.check(r.opens.size() == 2 && r.link.state() == Link.State.STREAMING, "and then nothing more while no sample arrives");
        r.link.sample(300_000L);
        r.advance(316_000L);
        Suites.check(r.opens.size() == 3 && r.opens.get(2) == 316_000L, "after samples have arrived again, the next stall is treated the same way");

        // A device that was searched for, connects and never sends a sample is no headset: after its one new connection it is let go.
        r = new Rig(null, 0L);
        r.known = false;
        r.link.connect(0L);
        r.advance(3000L);
        r.link.found(r.now);
        r.advance(3000L);
        r.packet(new byte[]{1, 2, 3});   // bytes that are no sample do not make it one
        r.advance(34_999L);
        Suites.check(r.link.state() == Link.State.STREAMING && r.opens.equals(Arrays.asList(3000L, 19_000L)), "a silent new device gets the start command again and one new connection: " + r.opens);
        r.advance(35_000L);
        Suites.check(r.link.state() == Link.State.OFF && r.link.why().equals("not_found") && r.link.due() == RecordingThread.NEVER, "and 16 s later the screen says that no headset was found, instead of Connected");
        r.link.connect(40_000L);
        r.advance(40_000L);
        Suites.check(r.link.state() == Link.State.SCANNING && r.scans == 2, "his next Connect searches again");
        r = new Rig(null, 0L);
        r.known = false;
        r.link.connect(0L);
        r.advance(3000L);
        r.link.found(r.now);
        r.advance(20_000L);
        r.known = true;   // its first sample came on the second connection: the radio remembers it
        r.link.sample(20_000L);
        r.advance(300_000L);
        Suites.check(r.link.state() == Link.State.STREAMING && r.opens.equals(Arrays.asList(3000L, 19_000L, 36_000L)), "a headset that has sent one sample is never let go for its silence: " + r.opens);

        // A sitting keeps such a device, and so goes on telling him that nothing arrives; the end of the sitting lets it go.
        r = new Rig(temp(), 0L);
        r.known = false;
        r.link.connect(0L);
        r.advance(3000L);
        r.link.found(r.now);
        r.advance(4000L);
        r.recorder.start(sitting(5, true), r.now);
        r.advance(363_000L);   // the reference, then the five minutes but for their last second
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING && r.link.state() == Link.State.STREAMING && r.recorder.snapshot().signalLost && r.alerts == 7,
            "a sitting on a silent new device warns him to its end: " + r.alerts + " alerts, " + r.link.state() + ", connections " + r.opens);
        List<Map<String, Object>> told = records(finish(r), "contact_alert");
        Suites.check(told.size() == 7 && column(told, "reason").replace("no_samples", "").replace(",", "").isEmpty(), "and its file says when and why: " + column(told, "@") + " " + column(told, "reason"));
        r.advance(r.now + 1000L);
        Suites.check(r.link.state() == Link.State.OFF && r.link.why().equals("not_found"), "after the sitting the device is let go");

        // A stall before the recording does not use up the recording's recovery; nor does one before he connects again.
        r = new Rig(null, 0L);
        r.connect();
        r.advance(40_000L);   // no sample at all: the command again at 8 s, a new connection at 16 s
        r.writes.clear();
        r.link.keep(true, 40_000L);
        r.advance(90_000L);
        Suites.check(r.opens.equals(Arrays.asList(0L, 16_000L, 56_000L)) && r.writes.contains(48_000L), "a stall during the fit check leaves the recording its own recovery, timed from its start: " + r.opens);
        r.link.connect(r.now);
        r.advance(200_000L);
        Suites.check(r.opens.equals(Arrays.asList(0L, 16_000L, 56_000L, 90_000L, 106_000L)), "and so does his own Connect: " + r.opens);

        // His own disconnect is not undone.
        r = new Rig(null, 0L);
        r.connect();
        r.link.keep(true, 0L);
        r.link.disconnect(5000L);
        r.link.lost(r.attempt, 5000L);
        r.link.keep(true, 6000L);
        r.advance(200_000L);
        Suites.check(r.link.state() == Link.State.OFF && r.opens.size() == 1 && r.link.why().isEmpty() && r.writes.get(r.writes.size() - 1) < 5000L,
            "after his own disconnect nothing is tried and nothing is sent, also during a recording");
        r.link.connect(r.now);
        r.advance(r.now);
        Suites.check(r.link.state() == Link.State.STREAMING && r.opens.size() == 2, "until he connects again");
        r.link.keep(false, r.now);
        r.link.lost(r.attempt, r.now);
        r.link.keep(true, r.now);
        Suites.check(r.opens.size() == 3, "and from then on the next recording looks for the headset again");

        // The recording ends while the link is being looked for.
        r = new Rig(null, 0L);
        r.connect();
        r.link.keep(true, 0L);
        r.answer = 2;
        r.link.lost(r.attempt, 1000L);
        r.advance(4000L);
        r.link.keep(false, 4000L);
        r.advance(200_000L);
        Suites.check(r.link.state() == Link.State.OFF && r.link.why().equals("lost") && r.opens.size() == 2, "when the recording ends, the tries to reconnect end with it");

        // A recording that starts with the link off looks for the headset that is known, and for no other.
        r = new Rig(null, 0L);
        r.link.keep(true, 0L);
        r.advance(0L);
        boolean looked = r.link.state() == Link.State.STREAMING && r.opens.size() == 1;
        r = new Rig(null, 0L);
        r.known = false;
        r.link.keep(true, 0L);
        r.advance(60_000L);
        Suites.check(looked && r.link.state() == Link.State.OFF && r.opens.isEmpty() && r.scans == 0, "a recording that starts with the link off looks for the known headset only");
    }

    private static void captures() throws Exception {
        int equal = 0, cut = 0, made = 0, refused = 0, stopped = 0;
        long samples = 0;
        Suites.check(CAPTURES.size() == 9, "9 packet captures are present, found " + CAPTURES.size());
        for (Capture c : CAPTURES.values()) {
            // As a recording that starts with the first packet.
            Replay replay = new Replay();
            replay.play(c.at, c.bytes);
            List<Long> delays = replay.contactDelays;
            File dir = temp();
            Rig r = new Rig(dir, c.at[0]);
            r.connect();
            r.recorder.start(sitting(600, false), r.now);
            feed(r, c, 0, c.at.length, 0L);
            File file = finish(r);
            List<Map<String, Object>> rows = records(file, "eeg_window");
            int[] result = compare(c.name, rows, c.frozen.subList(2, c.frozen.size() - 1), delays);
            equal += result[0];
            cut += result[1];
            Suites.check(result[2] == 0 && result[0] + result[1] == c.seconds(), c.name + ": link, parser, per-second values and writer give the frozen seconds: "
                + result[0] + " equal, " + result[1] + " cut in two by a new connection, " + result[2] + " different, of " + c.seconds());
            long saved = Recording.waveFile(file) == null ? 0L : Recording.waveFile(file).length() / 2L;
            samples += saved;
            Map<String, Object> end = records(file, "end").get(0);
            Suites.check(saved == c.raw() && Arrays.equals(Files.readAllBytes(Recording.waveFile(file).toPath()), wave(c))
                && sum(rows, "raw_count") == c.raw() && sum(rows, "raw_persisted_count") == c.raw()
                && Json.bool(end, "raw_complete", false) && !Json.bool(end, "partial", true),
                c.name + ": every sample of the capture is in the waveform file, value for value, and counted in a second: " + saved + " of " + c.raw());
            Suites.check(sum(rows, "new_bad_checksums") == c.rejected(), c.name + ": the rejected packets are counted in the seconds: " + c.rejected());
            Summary s = Summary.of(file);
            Suites.check(Recording.hasEnd(file) && s.complete && !s.truncatedOrMalformed && s.durationMs == r.now - c.at[0]
                && s.windows.size() == (c.seconds() + 9) / 10, c.name + ": the file can be analysed: " + s.windows.size() + " windows, " + s.completenessIssue);
            if (result[1] > 0) {
                List<Map<String, Object>> alerts = records(file, "contact_alert");
                Suites.check(column(alerts, "@").equals("76000,126000,204000,268000") && column(alerts, "reason").equals("no_samples,poor_contact,poor_contact,poor_contact")
                    && column(alerts, "seconds").equals("8,8,8,8") && column(alerts, "poor_signal").equals("80,55,200,200") && r.alerts == 4,
                    c.name + ": as a sitting it gives the alert after 8 s without samples and after 8 s of poor contact, not more often than every 45 s: "
                    + column(alerts, "@") + " " + column(alerts, "reason") + " " + column(alerts, "poor_signal"));
                int before = 0;
                while (c.at[before + 1] - c.at[before] < 16_000L) before++;
                Suites.check(r.writes.contains(c.at[before] + 8000L) && r.opens.size() == 2 && r.opens.get(1) == c.at[before] + 16_000L,
                    c.name + ": in its " + (c.at[before + 1] - c.at[before]) / 1000.0 + " s without packets the start command went out again after 8 s and a new connection was made after 16 s");
            } else {
                Suites.check(r.opens.size() == 1 && r.alerts == 0, c.name + ": one connection for the whole capture, and no alert");
            }

            // With the 60 s reference first.
            dir = temp();
            r = new Rig(dir, c.at[0]);
            r.connect();
            r.recorder.start(sitting(600, true), r.now);
            Suites.check(r.recorder.snapshot().phase == Recorder.Phase.REFERENCE && files(dir).isEmpty(), c.name + ": during the reference there is no file");
            feed(r, c, 0, c.at.length, 0L);
            file = finish(r);
            String frozenReference = c.frozen.get(c.frozen.size() - 1).substring("reference ".length());
            if (c.seconds() < 60) {
                stopped++;
                Suites.check(file == null && files(dir).isEmpty() && r.recorder.snapshot().note == Recorder.Note.REFERENCE_STOPPED && r.bells == 0,
                    c.name + " (" + c.seconds() + " s): a stop during the reference leaves no file");
                continue;
            }
            List<Map<String, Object>> baseline = records(file, "baseline");
            Map<String, Object> start = records(file, "start").get(0);
            if (frozenReference.equals("null")) {
                refused++;
                Suites.check(baseline.isEmpty() && Json.str(start, "baseline_mode", "").equals("none") && !r.recorder.snapshot().referenceMade,
                    c.name + ": too little clean signal for a reference, as in the first app, and the recording is made without one");
            } else {
                made++;
                Map<String, Object> written = new LinkedHashMap<>(baseline.get(0));
                boolean own = "pre_session".equals(written.remove("origin")) && Json.lng(written, "created_unix_ms", 0L) == r.wallMs();
                written.remove("created_unix_ms");
                written.remove("@");
                Suites.check(own && SignalSuites.sameFrozenReference(same(frozenReference), same(Replay.flat(written, "")))
                    && Json.str(start, "baseline_mode", "").equals("pre_session"),
                    c.name + ": the reference in the file is the frozen one\n    expected " + same(frozenReference) + "\n    got      " + same(Replay.flat(written, "")));
                Suites.check(c.seconds() == 60 || Summary.of(file).baselineSource.equals("pre_session"), c.name + ": and the analysis uses it as the recording's own reference");
            }
            rows = records(file, "eeg_window");
            byte[] all = wave(c), kept = Recording.waveFile(file) == null ? new byte[0] : Files.readAllBytes(Recording.waveFile(file).toPath());
            Suites.check(kept.length == 2 * sum(rows, "raw_count") && Arrays.equals(kept, Arrays.copyOfRange(all, all.length - kept.length, all.length)),
                c.name + ": after the reference the waveform file holds the samples of its seconds, value for value");
            result = compare(c.name, rows, c.frozen.subList(62, c.frozen.size() - 1), delays.subList(60, delays.size()));
            Suites.check(result[2] == 0 && result[0] + result[1] == c.seconds() - 60 && (rows.isEmpty() || Json.lng(rows.get(0), "@", 0L) <= 1000L),
                c.name + ": the seconds after the reference are the frozen ones from second 61 on: " + result[0] + " equal, " + result[1] + " cut, " + result[2] + " different");
            Summary s2 = Summary.of(file);
            Suites.check(Recording.hasEnd(file) && s2.complete && !s2.truncatedOrMalformed, c.name + ": that file can be analysed too: " + s2.completenessIssue);
        }
        Suites.check(equal == 1310 && cut == 1, "1,311 seconds through the whole path: 1,310 equal and 1 cut in two, got " + equal + " and " + cut);
        Suites.check(samples == 626_694L, "626,694 samples saved in all, got " + samples);
        Suites.check(made == 6 && refused == 1 && stopped == 2, "of the 9 references: 6 made, 1 refused, 2 captures shorter than 60 s, got " + made + ", " + refused + ", " + stopped);
    }

    /** The 512 Hz samples of a capture, decoded here, as the bytes of a waveform file. */
    private static byte[] wave(Capture c) {
        final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Frames decoder = new Frames(new Frames.Listener() {
            @Override public void raw(int value) { out.write(value & 255); out.write((value >> 8) & 255); }
            @Override public void summary(Frames.Summary summary) { }
            @Override public void gravity(int x, int y, int z) { }
            @Override public void hrv(int[] rrMs, int oxygen) { }
        });
        for (byte[] packet : c.bytes) decoder.accept(packet);
        return out.toByteArray();
    }

    /** A whole number from the frozen line of a second (1 is the first), or -1. */
    private static int frozen(Capture c, int second, String key) {
        if (c.frozen == null) {
            switch (key) {
                case "poor_signal": return 0;
                case "battery_pct": return 88;
                case "raw_count": return 512;
                case "raw_max": return 50;
                default: throw new AssertionError(key);
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(";" + key + "=(-?\\d+);").matcher(c.frozen.get(1 + second));
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static void dropAndReturn() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0];
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(30, false), t0);
        int first = c.indexAt(t0 + 20_500L), second = c.indexAt(t0 + 60_000L);
        feed(r, c, 0, first, 0L);

        // The headset goes away for 10 s: three tries fail, the fourth connects.
        r.advance(t0 + 20_500L);
        r.answer = 1;
        r.link.lost(r.attempt, r.now);
        r.advance(t0 + 29_000L);
        Recorder.Snapshot away = r.recorder.snapshot();
        Suites.check(away.link == Link.State.RECONNECTING && away.signalLost && away.phase == Recorder.Phase.RECORDING && away.wave == null,
            "while the link is away the recording goes on, and the snapshot says that the signal is lost");
        r.advance(t0 + 30_499L);
        r.answer = 0;
        r.advance(t0 + 30_500L);
        Suites.check(r.opens.equals(Arrays.asList(t0, t0 + 23_000L, t0 + 25_500L, t0 + 28_000L, t0 + 30_500L)) && r.link.state() == Link.State.STREAMING,
            "the link comes back by itself: " + gaps(r.opens));
        Suites.check(r.alerts == 1, "one alert, after 8 s without the link, got " + r.alerts);
        feed(r, c, first, second, 10_000L);
        Suites.check(!r.recorder.snapshot().signalLost && r.recorder.snapshot().wave != null, "with the signal back the snapshot says so");

        // It goes away again and answers nothing for more than a minute.
        r.advance(t0 + 70_500L);
        r.answer = 2;
        r.link.lost(r.attempt, r.now);
        r.advance(t0 + 130_000L);
        r.answer = 0;
        r.advance(t0 + 139_000L);
        Suites.check(r.link.state() == Link.State.STREAMING && r.opens.get(r.opens.size() - 1) == t0 + 139_000L, "it comes back after a long absence too");
        Suites.check(r.alerts == 3, "the alert comes again after 45 s while the link stays away: 3 in all, got " + r.alerts);
        feed(r, c, second, c.at.length, t0 + 139_050L - c.at[second]);
        Suites.check(r.bells == 1, "one bell so far, at the start");
        File file = finish(r);
        Suites.check(r.bells == 2 && r.recorder.snapshot().note == Recorder.Note.SAVED && r.recorder.snapshot().phase == Recorder.Phase.IDLE, "the stop closes it, with the bell");

        List<Map<String, Object>> links = records(file, "link"), alerts = records(file, "contact_alert"), rows = records(file, "eeg_window");
        Suites.check(column(links, "@").equals("0,20500,30500,70500,139000")
            && column(links, "subscribed").equals("true,false,true,false,true"), "the file says when the link went and came: " + column(links, "@"));
        Suites.check(column(alerts, "@").equals("28000,78000,123000") && column(alerts, "seconds").equals("8,8,53")
            && column(alerts, "reason").equals("no_link,no_link,no_link") && column(alerts, "poor_signal").equals("null,null,null"),
            "and when the phone gave the alert: " + column(alerts, "@"));
        int away1 = 0, cutRow = 0;
        for (Map<String, Object> row : rows) {
            long at = Json.lng(row, "@", 0L);
            if (at > 20_500L && at <= 30_000L && !Json.bool(row, "subscribed", true) && Json.lng(row, "raw_count", -1L) == 0L) away1++;
            if (at == 20_500L && Json.lng(row, "duration_ms", 0L) == 500L && Json.lng(row, "raw_count", 0L) > 0L && Json.bool(row, "subscribed", false)) cutRow++;
        }
        Suites.check(away1 == 10 && cutRow == 1, "what arrived up to the drop is a second of its own, and the seconds without the link are empty: " + away1);
        Map<String, Object> end = records(file, "end").get(0);
        long counted = sum(rows, "raw_count");
        Suites.check(Json.bool(end, "raw_complete", false) && Json.lng(end, "raw_samples_received", -1L) == counted
            && Recording.waveFile(file).length() == counted * 2L && c.raw() - counted >= 0 && c.raw() - counted <= 2,
            "no sample that arrived is missing from the waveform (a packet cut by a drop may lose its last one): " + counted + " of " + c.raw());
        Summary s = Summary.of(file);
        Suites.check(s.complete && !s.truncatedOrMalformed && s.contactPercent < 80.0 && s.contactPercent > 50.0 && !s.windows.isEmpty(),
            "the recording can be analysed, and the time away shows in its contact: " + s.contactPercent + "%");
        Suites.check(r.writes.contains(t0 + 30_500L) && r.writes.contains(t0 + 31_550L) && r.writes.contains(t0 + 139_000L), "after each return the start command goes out again");
    }

    private static void writeErrors() throws Exception {
        Capture c = capture("com6-b01-0111");
        long t0 = c.at[0];

        // The record file cannot be written any more: the recording is closed, and he is told.
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(10, false), t0);
        int at = c.indexAt(t0 + 10_300L);
        feed(r, c, 0, at, 0L);
        File file = r.recorder.writer.jsonl;
        r.recorder.writer.jsonlFile.close();
        feed(r, c, at, c.indexAt(t0 + 15_000L), 0L);
        Recorder.Snapshot after = r.recorder.snapshot();
        Suites.check(after.phase == Recorder.Phase.IDLE && after.note == Recorder.Note.WRITE_FAILED && r.recorder.writer == null && file.equals(after.file),
            "a record that cannot be written ends the recording");
        Suites.check(r.alerts == 1 && r.bells == 1, "he is told by the alert, not by the closing bell: " + r.alerts + " alert, " + r.bells + " bell");
        Map<String, Object> end = records(file, "end").get(0);
        Summary s = Summary.of(file);
        Suites.check(Recording.hasEnd(file) && Json.str(end, "reason", "").equals("write_failed") && Json.bool(end, "partial", false)
            && Json.lng(end, "@", 0L) == 10_000L && records(file, "eeg_window").size() == 10, "the file is closed at its last whole record, 10 s in");
        Suites.check(!s.truncatedOrMalformed && s.durationMs == 10_000L && s.windows.size() == 1 && s.completenessIssue.startsWith("interrupted_or_partial"),
            "and can be analysed as an interrupted recording: " + s.completenessIssue);
        r.link.lost(r.attempt, r.now);
        r.advance(r.now + 60_000L);
        Suites.check(r.link.state() == Link.State.OFF && r.opens.size() == 1, "after it the link is no longer kept up");
        r.connect();
        r.recorder.start(sitting(10, false), r.now);
        r.advance(r.now + 3000L);
        File next = finish(r);
        Suites.check(next != null && !next.equals(file) && Recording.hasEnd(next) && files(dir).size() == 4, "and a new recording can be made: " + files(dir));

        // The same at the very first record after the start.
        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(10, false), t0);
        r.recorder.writer.jsonlFile.close();
        r.link.lost(r.attempt, t0 + 400L);
        File early = r.recorder.snapshot().file;
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.WRITE_FAILED
            && early != null && Recording.hasEnd(early) && r.link.state() == Link.State.OFF && r.alerts == 1,
            "a write that fails while the link drops ends the recording once, and the link is not looked for");

        // The waveform file cannot be written any more: the recording goes on and says so.
        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(10, false), t0);
        feed(r, c, 0, at, 0L);
        r.recorder.writer.rawFile.close();
        feed(r, c, at, c.indexAt(t0 + 20_000L), 0L);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING && r.alerts == 0, "a waveform that cannot be written does not end the recording");
        file = finish(r);
        end = records(file, "end").get(0);
        List<Map<String, Object>> rows = records(file, "eeg_window");
        Suites.check(r.recorder.snapshot().note == Recorder.Note.SAVED_WAVE_INCOMPLETE && records(file, "raw_write_error").size() == 1
            && !Json.bool(end, "raw_complete", true) && Json.bool(end, "partial", false) && rows.size() == 20
            && !Json.bool(rows.get(19), "raw_write_ok", true) && Json.bool(rows.get(5), "raw_write_ok", false),
            "its seconds are all there, and the file says from where on the waveform is missing");
        s = Summary.of(file);
        Suites.check(!s.complete && !s.truncatedOrMalformed && s.windows.size() == 2, "it can be analysed, and is not called complete: " + s.completenessIssue);

        // The end record cannot be written: the alert and not the bell, in a sitting and in a day recording.
        for (int day = 0; day < 2; day++) {
            dir = temp();
            r = new Rig(dir, t0);
            r.connect();
            Recorder.Config config = sitting(10, false);
            config.day = day == 1;
            r.recorder.start(config, t0);
            feed(r, c, 0, c.indexAt(t0 + 3000L), 0L);
            r.advance(t0 + 3000L);
            file = r.recorder.writer.jsonl;
            r.recorder.writer.jsonlFile.close();
            r.recorder.stop("participant", r.now);   // right at a tick: the end record is the next write
            Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.WRITE_FAILED
                && r.alerts == 1 && r.bells == 1 - day && Recording.hasEnd(file) && records(file, "eeg_window").size() == 3,
                (day == 1 ? "a day recording" : "a sitting") + " whose end record cannot be written: the alert, no closing bell, and the file closed after its 3 seconds: "
                + r.alerts + " alert, " + r.bells + " bell");
        }

        // A write error at the stop, and at the tick that ends the sitting: the recording ends once.
        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(10, false), t0);
        feed(r, c, 0, c.indexAt(t0 + 2500L), 0L);
        r.recorder.writer.jsonlFile.close();
        r.recorder.stop("participant", r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.WRITE_FAILED && r.alerts == 1 && r.bells == 1,
            "a write error at the stop ends the recording once, with the alert");
        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(1, false), t0);
        feed(r, c, 0, c.indexAt(t0 + 59_500L), 0L);
        r.recorder.writer.jsonlFile.close();
        r.advance(t0 + 61_000L);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.IDLE && r.recorder.snapshot().note == Recorder.Note.WRITE_FAILED && r.alerts == 1 && r.bells == 1,
            "and so does one at the tick that ends the sitting");
    }

    private static void reference() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0];
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(5, true), t0);
        int half = c.indexAt(t0 + 30_250L);
        feed(r, c, 0, half, 0L);
        Suites.check(r.recorder.snapshot().referenceLeftSec == 30 && r.recorder.snapshot().elapsedMs == 0L, "half way through the reference 30 s are left");
        r.recorder.start(sitting(5, false), r.now);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.REFERENCE, "a second Start during the reference changes nothing");
        r.recorder.stop("participant", r.now);
        Recorder.Snapshot stopped = r.recorder.snapshot();
        Suites.check(stopped.phase == Recorder.Phase.IDLE && stopped.note == Recorder.Note.REFERENCE_STOPPED && stopped.file == null
            && files(dir).isEmpty() && r.bells == 0, "a stop during the reference ends it and writes no file");
        r.link.lost(r.attempt, r.now);
        Suites.check(r.link.state() == Link.State.OFF, "and the link is no longer kept up");

        // A recording started right after it has no reference and begins at the tap.
        long tap = t0 + 30_250L;
        r.advance(tap);
        r.connect();
        r.recorder.start(sitting(5, false), tap);
        feed(r, c, half, c.indexAt(t0 + 45_250L), 0L);
        r.advance(tap + 15_400L);
        r.recorder.stop("participant", r.now);
        File file = r.recorder.snapshot().file;
        List<Map<String, Object>> rows = records(file, "eeg_window");
        Map<String, Object> start = records(file, "start").get(0);
        Suites.check(records(file, "baseline").isEmpty() && Json.str(start, "baseline_mode", "").equals("none")
            && Summary.of(file).baselineSource.equals("session_self"), "the next recording has no reference and is its own");
        Suites.check(column(rows, "@").startsWith("1000,2000,3000,") && rows.size() == 16
            && Json.lng(rows.get(15), "@", 0L) == 15_400L && Json.lng(rows.get(15), "duration_ms", 0L) == 400L,
            "its seconds are counted from the tap, and the stop writes the part of a second that was under way: " + column(rows, "@"));
        Suites.check(Json.lng(rows.get(0), "raw_count", 0L) < 600L && Json.lng(rows.get(0), "raw_offset_samples", -1L) == 0L,
            "what arrived before the tap is not in its first second: " + rows.get(0).get("raw_count") + " samples");
        Suites.check(Json.str(start, "category", "").equals("sitting") && Json.str(start, "exercise", "").equals("sitting_5m") && Json.lng(start, "target_minutes", 0L) == 5L
            && Json.str(start, "posture", "").equals("sitting") && Json.str(start, "eyes", "").equals("closed") && Json.str(start, "feedback_mode", "").equals("blind")
            && Json.lng(start, "wall_unix_ms", 0L) == r.wallMs() && Json.lng(start, "schema", 0L) == 2L && Json.str(start, "app_version", "").equals("test"),
            "the start record names the sitting as the first app does");

        // A reference asked for with the link off: the recording starts at once, without one, and the headset is looked for.
        dir = temp();
        r = new Rig(dir, t0);
        r.recorder.start(sitting(5, true), t0);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING && r.opens.size() == 1, "with the link off there is no reference, and the recording looks for the headset");
        r.advance(t0);
        feed(r, c, 0, c.indexAt(t0 + 5000L), 0L);
        file = finish(r);
        Suites.check(column(records(file, "link"), "subscribed").equals("false,true") && records(file, "baseline").isEmpty()
            && sum(records(file, "eeg_window"), "raw_count") > 2000L, "and records from the moment the link is up");
    }

    /** One whole frame of the 512 Hz signal. */
    private static void contactAndProof() throws Exception {
        Rig r = new Rig(temp(), 0);
        r.connect();
        byte[] bad = raw(10);
        bad[7] ^= 1;
        r.packet(bad);
        Suites.check(r.proofs == 0, "subscription and corrupt samples do not prove a headset");
        r.packet(raw(10));
        r.packet(raw(11));
        Suites.check(r.proofs == 1, "only the first checksum-validated raw sample proves a headset");
        r.recorder.start(sitting(5, false), 0);
        steady(r, 7000, -1);
        Suites.check(r.alerts == 0, "no early alert for missing summaries");
        steady(r, 8000, -1);
        Suites.check(r.alerts == 1 && "poor_contact".equals(column(records(finish(r), "contact_alert"), "reason")),
            "eight seconds of samples without any contact readings trigger the sitting alert");
    }

    static byte[] raw(int value) {
        int hi = (value >> 8) & 255, lo = value & 255;
        return new byte[]{(byte) 0xAA, (byte) 0xAA, 4, (byte) 0x80, 2, (byte) hi, (byte) lo, (byte) ~(0x80 + 2 + hi + lo)};
    }

    /** The headset's one-per-second packet in its short form (32 bytes): contact, the eight bands, attention, meditation. */
    static byte[] summary(int poorSignal) {
        byte[] out = new byte[36];
        out[0] = out[1] = (byte) 0xAA;
        out[2] = 32;
        out[3] = 2; out[4] = (byte) poorSignal;
        out[5] = (byte) 0x83; out[6] = 24;
        for (int i = 0; i < 24; i++) out[7 + i] = (byte) (i + 1);
        out[31] = 4; out[33] = 5;
        int sum = 0;
        for (int i = 3; i < 35; i++) sum += out[i] & 255;
        out[35] = (byte) ~sum;
        return out;
    }

    static byte[] extended(int poorSignal, int grind) {
        return join(summary(poorSignal), new byte[]{6,43,7,87,8,0x12,(byte) grind,1,36,5,73,85,0,0});
    }

    static byte[] join(byte[]... parts) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static byte[] frames(int count) {
        byte[][] parts = new byte[count][];
        for (int i = 0; i < count; i++) parts[i] = raw(20 + i);
        return join(parts);
    }

    /** What no capture holds, with packets made here: a tap in the middle of a second, a held summary, a bad packet, a packet cut by a drop, his own disconnect. */
    private static void made() throws Exception {
        File dir = temp();
        Rig r = new Rig(dir, 0L);
        r.connect();
        r.advance(1300L);
        byte[] bad = raw(7);
        bad[7]++;
        r.packet(join(frames(40), bad, summary(80)));   // before the tap; the summary is still held at the tap
        long tap = 1600L;
        r.advance(tap);
        r.recorder.start(sitting(5, false), tap);
        r.advance(tap + 100L);
        byte[] held = join(frames(30), summary(0));    // the summary may be the start of the long form
        r.packet(held);
        r.advance(tap + 1200L);
        r.packet(join(frames(10), bad, frames(10)));
        r.advance(tap + 2300L);
        r.packet(frames(10));
        r.advance(tap + 3200L);
        r.packet(join(frames(5), Arrays.copyOf(raw(9), 5)));   // the last frame is cut off by the drop that follows
        r.advance(tap + 3400L);
        r.link.lost(r.attempt, r.now);
        r.advance(tap + 5950L);                    // back after the first wait of 2.5 s
        r.packet(frames(10));
        r.advance(tap + 6100L);
        r.packet(join(summary(0), raw(3)));
        r.advance(tap + 6400L);
        r.link.disconnect(r.now);                  // he switches the link off himself, and on again
        r.advance(tap + 6600L);
        r.connect();
        Recorder.Snapshot fresh = r.recorder.snapshot();
        r.advance(tap + 6700L);
        r.packet(bad);                             // counted from nought again after the link was off
        r.advance(tap + 7500L);
        r.recorder.stop("participant", r.now);
        File file = r.recorder.snapshot().file;
        List<Map<String, Object>> rows = records(file, "eeg_window");
        Suites.check(column(rows, "@").equals("1000,2000,3000,3400,4000,5000,6000,6400,7000,7500"), "made packets: the seconds, with a part second at each drop and at the stop: " + column(rows, "@"));
        Suites.check(column(rows, "raw_count").equals("30,20,10,5,0,0,10,1,0,0") && column(rows, "raw_persisted_count").equals(column(rows, "raw_count"))
            && Recording.waveFile(file).length() == 76L * 2L,
            "what arrived before the tap is not in the file, and the frame cut off by the drop does not spoil the first frame after the return: " + column(rows, "raw_count"));
        Suites.check(column(rows, "new_bad_checksums").equals("0,1,0,0,0,0,0,0,1,0"), "a packet with a wrong checksum is counted once, in its own second, also after the link was off: " + column(rows, "new_bad_checksums"));
        // Replay preserves v1's tick time. Feed it the same packet 100 ms after the grid starts.
        Replay replay = new Replay();
        replay.play(new long[]{0, 100}, new byte[][]{{0}, held});
        Map<String,Object> v1 = signal(rows.get(0), replay.contactDelays.get(0));
        Suites.check(column(rows, "summary_count").equals("1,0,0,0,0,0,0,1,0,0") && Json.lng(v1, "quality_age_ms", -1L) == 0L,
            "a summary held at the end of a packet is taken at the tick, with the tick's time on the v1 clock");
        Suites.check(Json.lng(rows.get(0), "quality_age_ms", -1L) == 900L, "Recorder measures contact age from arrival");
        Suites.check(column(rows, "poor_signal").equals("0,0,0,0,null,null,null,0,null,null"),
            "the contact value is given while it is fresh, and never from before the link was switched off: " + column(rows, "poor_signal"));
        Suites.check(fresh.link == Link.State.STREAMING && fresh.wave == null && fresh.poorSignal == -1 && fresh.batteryPct == -1,
            "right after a new connection the screen shows nothing of the old one");
        Suites.check(column(records(file, "link"), "@").equals("0,3400,5900,6400,6600") && r.alerts == 0 && Summary.of(file).complete, "and the file says each change of the link and can be analysed");
    }

    private static void bufferedSummaries() throws Exception {
        for (int length : new int[]{32, 36, 46}) {
            Rig r = new Rig(temp(), 59_000);
            r.connect();
            r.recorder.start(sitting(5, false), r.now);
            byte[] full = extended(0, 1);
            byte[] head = Arrays.copyOf(full, 36);  // header, 32 bytes and checksum
            byte[] tail = length == 32 ? raw(10) : Arrays.copyOfRange(full, 36, length + 4);
            r.advance(59_990);
            r.packet(head);
            r.advance(60_010);
            r.packet(tail);  // the 36-byte form stays pending until the next tick
            List<Map<String,Object>> rows = records(finish(r), "eeg_window");
            Map<String,Object> row = rows.get(1);
            Suites.check(Json.integer(row,"summary_count",0) == 1 && Json.lng(row,"quality_age_ms",-1) == 1010,
                length + " bytes through Recorder keep the 59.990 s contact at 61 s");
            Suites.check(Json.integer(row,"grind_count",-1) == (length == 46 ? 1 : 0)
                && (length == 46 ? Json.lng(row,"grind_age_ms",-1) == 1010 : Json.isNull(row,"grind_age_ms")),
                length + " bytes through Recorder timestamp only a received grind");
            Replay replay = new Replay();
            List<String> v1 = replay.play(new long[]{59_000, 59_990, 60_010}, new byte[][]{{0}, head, tail});
            List<String> frozen = Arrays.asList(v1.get(2) + NOT_CARRIED, v1.get(3) + NOT_CARRIED);
            Suites.check(compare("buffered", rows, frozen, replay.contactDelays)[0] == 2, length + " bytes compare exactly on the v1 clock");
        }
    }

    /** What the first review round of P2a asked for. */
    private static void edges() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0];

        // A sitting without the headset is not a fault: after his own disconnect (also right after a drop), and with no headset known.
        for (int kind = 0; kind < 3; kind++) {
            Rig r = new Rig(temp(), 0L);
            r.known = kind != 1;
            if (kind != 1) {
                r.connect();
                r.advance(500L);
                if (kind == 2) r.link.lost(r.attempt, r.now);
                r.link.disconnect(r.now);
            }
            r.advance(1000L);
            r.recorder.start(sitting(5, false), r.now);
            r.advance(r.now + 120_000L);
            Recorder.Snapshot quiet = r.recorder.snapshot();
            File file = finish(r);
            Suites.check(r.alerts == 0 && records(file, "contact_alert").isEmpty() && !quiet.signalLost && quiet.link == Link.State.OFF && r.opens.size() == (kind == 1 ? 0 : 1),
                "a sitting " + (kind == 1 ? "with no headset known" : kind == 0 ? "after his own disconnect" : "after a drop and then his own disconnect") + " gives no alert in two minutes: " + r.alerts);
        }

        // He switches the headset off during a sitting: no alert either.
        Rig r = new Rig(temp(), t0);
        r.connect();
        r.recorder.start(sitting(5, false), t0);
        feed(r, c, 0, c.indexAt(t0 + 5000L), 0L);
        r.advance(t0 + 5200L);
        r.link.disconnect(r.now);
        r.advance(t0 + 70_000L);
        Suites.check(r.alerts == 0 && !r.recorder.snapshot().signalLost, "nor after he switches the link off himself during a sitting");
        finish(r);

        // The reference lasts 60 s from the tap, wherever in a second the tap came.
        r = new Rig(temp(), t0);
        r.connect();
        long tap = t0 + 2010L;
        feed(r, c, 0, c.indexAt(tap), 0L);
        r.advance(tap);
        r.recorder.start(sitting(5, true), tap);
        int begin = c.indexAt(tap + 60_000L);
        feed(r, c, c.indexAt(tap), begin, 0L);
        r.advance(tap + 59_999L);
        boolean still = r.recorder.snapshot().phase == Recorder.Phase.REFERENCE && r.bells == 0;
        r.advance(tap + 60_000L);
        Suites.check(still && r.recorder.snapshot().phase == Recorder.Phase.RECORDING && r.bells == 1, "the reference lasts 60 s from the tap, wherever in a second the tap came");
        feed(r, c, begin, c.indexAt(tap + 65_000L), 0L);
        File file = finish(r);
        Suites.check(records(file, "baseline").size() == 1 && Json.str(records(file, "start").get(0), "baseline_mode", "").equals("pre_session")
            && column(records(file, "eeg_window"), "@").startsWith("1000,2000,"), "and the recording that follows has it");

        // Without a live link at the tap there is no reference and no alert, however the link came to be away:
        // dropped a moment before, still being connected, still being looked for, never reached.
        String[] ways = {"dropped a moment before the tap", "is still being connected", "is still being looked for", "was never reached"};
        for (int way = 0; way < 4; way++) {
            r = new Rig(temp(), 0L);
            r.known = way != 2;
            r.answer = way == 0 ? 0 : way == 3 ? 1 : 2;
            r.connect();
            r.advance(1000L);
            r.answer = way == 3 ? 1 : 2;
            if (way == 0) r.link.lost(r.attempt, r.now);
            r.advance(1010L);
            r.recorder.start(sitting(5, true), r.now);
            boolean atOnce = r.recorder.snapshot().phase == Recorder.Phase.RECORDING;
            r.advance(r.now + 120_000L);
            Suites.check(atOnce && r.alerts == 0 && !r.recorder.snapshot().signalLost && (way == 2 || r.opens.size() > 3),
                "a sitting whose headset " + ways[way] + " starts at once, without a reference, and gives no alert: " + r.alerts);
            finish(r);
        }

        // A link that dropped and stays away gives the alert until it goes off: by his Disconnect, or by itself when no headset is known any more.
        for (int alone = 0; alone < 2; alone++) {
            r = new Rig(temp(), 0L);
            r.connect();
            r.recorder.start(sitting(5, false), 0L);
            r.advance(1000L);
            r.answer = 2;
            r.known = alone == 0;
            r.link.lost(r.attempt, r.now);
            r.advance(12_000L);
            boolean lost = r.alerts == 1 - alone && r.recorder.snapshot().signalLost == (alone == 0);
            r.link.disconnect(r.now);
            r.advance(120_000L);
            Suites.check(lost && r.alerts == 1 - alone && !r.recorder.snapshot().signalLost, (alone == 0 ? "a link that was up at the tap and stays away gives the alert, and his Disconnect ends it: "
                : "a link that went off by itself, with no headset known any more, is not waited for: ") + r.alerts);
            finish(r);
        }

        // A summary held at the end of the last packet belongs to the row that a stop, a drop or the timer's last tick writes.
        for (int kind = 0; kind < 3; kind++) {
            long end = kind == 2 ? 60_000L : 800L;
            r = new Rig(temp(), 0L);
            r.connect();
            r.recorder.start(sitting(1, false), 0L);
            r.advance(end - 50L);
            r.packet(join(raw(1), summary(0)));
            r.advance(end);
            if (kind == 1) r.link.lost(r.attempt, r.now);
            else if (kind == 0) r.recorder.stop("participant", r.now);
            List<Map<String, Object>> all = records(kind == 1 ? finish(r) : r.recorder.snapshot().file, "eeg_window");
            Map<String, Object> row = all.get(kind == 2 ? all.size() - 1 : 0);
            Suites.check(Json.lng(row, "@", 0L) == end && Json.lng(row, "summary_count", 0L) == 1L && Json.lng(row, "poor_signal", -1L) == 0L,
                "a summary held at the end of the last packet is in the row written at " + (kind == 1 ? "a drop" : kind == 0 ? "a stop" : "the timer's last tick"));
        }

        // A packet of the connection that comes before the radio says it is up is recorded.
        r = new Rig(temp(), 0L);
        r.answer = 2;
        r.recorder.start(sitting(5, false), 0L);   // the link is off: the headset is looked for, and the radio has not answered yet
        r.advance(200L);
        r.packet(raw(1234));
        r.link.subscribed(r.attempt, r.now);
        r.packet(raw(5678));
        r.advance(3000L);
        r.link.lost(r.attempt, r.now);
        r.advance(12_000L);
        Suites.check(r.alerts == 1 && r.recorder.snapshot().signalLost, "a headset that connected during the recording is expected from then on: the alert 8 s after it went away");
        r.recorder.stop("participant", r.now);
        file = r.recorder.snapshot().file;
        Suites.check(!r.recorder.snapshot().signalLost && r.recorder.snapshot().linkWhy.equals("lost"), "after the end the screen no longer says that the signal is lost");
        Suites.check(sum(records(file, "eeg_window"), "raw_count") == 2L && Recording.waveFile(file).length() == 4L
            && column(records(file, "link"), "@").equals("0,200,3000"), "a sample that arrives just before the connection is reported up is in the file, and the link counts as up from that sample");

        // The end the service writes when Android takes it away during a recording is read as an interrupted one.
        r = new Rig(temp(), 0L);
        r.recorder.start(sitting(5, false), 0L);
        r.advance(20_000L);
        r.recorder.stop("process_interrupted", r.now);
        Summary cut = Summary.of(r.recorder.snapshot().file);
        Suites.check(!cut.complete && cut.completenessIssue.startsWith("interrupted_or_partial"), "a recording ended with the service is not called complete: " + cut.completenessIssue);

        // A second of the reference that came 5 s late is one long second, not a clean one.
        long[] clean = new long[2];
        for (int late = 0; late < 2; late++) {
            r = new Rig(temp(), t0);
            r.connect();
            r.recorder.start(sitting(5, true), t0);
            int a = c.indexAt(t0 + 20_000L), b = c.indexAt(t0 + 20_000L + late * 5000L);
            feed(r, c, 0, a, 0L);
            r.advance(t0 + 20_000L);
            for (int i = a; i < b; i++) r.link.bytes(r.attempt, c.bytes[i], c.at[i]);   // the thread was held up: these waited
            if (late == 1) {
                r.now = t0 + 25_000L;
                r.recorder.run(r.now);
            }
            feed(r, c, b, c.indexAt(t0 + 70_000L), 0L);
            Suites.check(r.recorder.snapshot().elapsedMs == 9000L, "the reference ends 60 s after the tap" + (late == 1 ? ", also after a late second" : "") + ": " + r.recorder.snapshot().elapsedMs);
            clean[late] = Json.lng(records(finish(r), "baseline").get(0), "clean_seconds", -1L);
        }
        Suites.check(clean[1] > 0L && clean[0] - clean[1] == (PRIVATE ? 7L : 5L), "a second of the reference that came 5 s late is one second, and not a clean one: " + clean[0] + " clean seconds without it, " + clean[1] + " with it");
    }

    /** The sitting bell's option (README, "The bell's option"): what he gets at the start and at each kind of end, as bells, lone vibrations and alerts. */
    private static void bellOption() throws Exception {
        String[] got = new String[2];
        for (int on = 0; on < 2; on++) {
            StringBuilder s = new StringBuilder();
            for (int end = 0; end < 3; end++) {   // the timer, his Stop, a write failure at his Stop
                Rig r = new Rig(temp(), 1_000_000L);
                r.bellOn = on == 1;
                r.known = false;   // no headset to look for, so nothing pulses for a lost signal
                r.recorder.start(sitting(1, false), r.now);
                s.append(r.bells).append(r.pulses).append(r.alerts).append('>');
                r.advance(r.now + (end == 0 ? 61_000L : 3000L));
                if (end == 2) r.recorder.writer.jsonlFile.close();
                if (end > 0) r.recorder.stop("participant", r.now);
                s.append(r.bells).append(r.pulses).append(r.alerts).append(r.recorder.snapshot().phase == Recorder.Phase.IDLE ? " " : "? ");
            }
            got[on] = s.toString().trim();
        }
        Suites.check(got[1].equals("100>200 100>200 100>101"), "with the bell on, the strike at the start, at a timed end and at his Stop, and the alert alone at a write failure: " + got[1]);
        Suites.check(got[0].equals("000>010 000>000 000>001"), "with it off, nothing at the start, the vibration alone at a timed end, nothing at his Stop, the alert at a write failure: " + got[0]);
    }

    private static void timer() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0];
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(1, false), t0);
        Recorder.Config other = new Recorder.Config();
        other.day = true;
        r.recorder.start(other, t0);   // a second Start during a recording changes nothing
        int half = c.indexAt(t0 + 30_500L);
        feed(r, c, 0, half, 0L);
        Recorder.Snapshot mid = r.recorder.snapshot();
        Suites.check(mid.elapsedMs == 30_000L && mid.targetMs == 60_000L && !mid.day && mid.linkWhy.isEmpty() && mid.poorSignal == frozen(c, 30, "poor_signal")
            && mid.batteryPct == frozen(c, 30, "battery_pct") && mid.batteryPct > 0 && mid.wave.length == frozen(c, 30, "raw_count") && r.changes >= 30
            && java.util.stream.IntStream.range(0, mid.wave.length).map(i -> mid.wave[i]).max().getAsInt() == frozen(c, 30, "raw_max"),
            "half way the screen is told the time, the target, the contact and the battery: " + mid.elapsedMs + " ms, contact " + mid.poorSignal + ", battery " + mid.batteryPct);
        feed(r, c, half, c.at.length, 0L);
        Recorder.Snapshot done = r.recorder.snapshot();
        File file = done.file;
        Map<String, Object> end = records(file, "end").get(0);
        Suites.check(done.phase == Recorder.Phase.IDLE && done.note == Recorder.Note.SAVED && r.bells == 2 && r.alerts == 0 && files(dir).size() == 2,
            "a sitting of one minute ends by itself, with the bell at its start and at its end");
        Suites.check(Json.str(end, "reason", "").equals("sitting_timer_complete") && Json.lng(end, "@", 0L) == 60_000L && records(file, "eeg_window").size() == 60
            && Json.bool(end, "raw_complete", false) && Summary.of(file).complete, "after exactly 60 seconds, complete");
        r.recorder.stop("participant", r.now);
        r.recorder.mark("x", "x", r.now);
        Suites.check(r.bells == 2 && files(dir).size() == 2 && r.recorder.snapshot().note == Recorder.Note.SAVED, "a stop or a label after the end does nothing");

        // With the reference first, the minute is counted from the end of the reference.
        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(1, true), t0);
        feed(r, c, 0, c.at.length, 0L);
        file = r.recorder.snapshot().file;
        end = records(file, "end").get(0);
        Suites.check(r.now - t0 > 120_000L && Json.lng(end, "@", 0L) == 60_000L && records(file, "eeg_window").size() == 60 && records(file, "baseline").size() == 1
            && r.bells == 2 && r.recorder.snapshot().referenceMade, "after a reference the sitting still lasts its full minute");

        // The step that ends the reference came 3 ms late, the later ones on time (the Motorola, 6 Dec: a sitting of 181 s).
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(sitting(1, true), 0L);
        r.advance(59_500L);
        r.recorder.run(r.now = 60_003L);
        r.advance(200_000L);
        Suites.check(records(r.recorder.snapshot().file, "eeg_window").size() == 60, "the sitting's seconds are counted from its own start: " + records(r.recorder.snapshot().file, "eeg_window").size() + " rows");
    }

    private static void day() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0];
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        Recorder.Config config = new Recorder.Config();
        config.day = true;
        config.eyes = "open";
        config.title = "Καταγραφή ημέρας";
        r.recorder.start(config, t0);
        int first = c.indexAt(t0 + 20_000L);
        feed(r, c, 0, first, 0L);
        r.advance(t0 + 20_100L);
        r.recorder.mark(" computer ", " Υπολογιστής ", r.now);
        r.advance(t0 + 20_200L);
        r.answer = 2;
        r.link.lost(r.attempt, r.now);
        r.advance(t0 + 60_000L);
        Suites.check(r.alerts == 0 && r.recorder.snapshot().signalLost && r.recorder.snapshot().phase == Recorder.Phase.RECORDING,
            "a day recording gives no alert when the headset is off for a minute; the snapshot says that the signal is lost");
        r.answer = 0;
        r.advance(t0 + 72_200L);
        Suites.check(r.link.state() == Link.State.STREAMING, "the link comes back in a day recording as in a sitting");
        feed(r, c, first, c.at.length, t0 + 72_300L - c.at[first]);
        File file = finish(r);
        Map<String, Object> start = records(file, "start").get(0), end = records(file, "end").get(0), mark = records(file, "activity_change").get(0);
        Suites.check(r.bells == 0 && r.alerts == 0 && records(file, "contact_alert").isEmpty() && Json.str(end, "reason", "").equals("participant")
            && Json.lng(end, "@", 0L) > 200_000L, "it has no bell and no end of its own: it runs until he stops it");
        Suites.check(Json.str(start, "category", "").equals("day_monitor") && Json.str(start, "exercise", "").equals("day_monitor") && Json.str(start, "posture", "").equals("active")
            && Json.str(start, "eyes", "").equals("open") && Json.lng(start, "target_minutes", -1L) == 0L && Json.lng(start, "sitting_minutes", -1L) == 0L
            && Json.str(start, "title", "").equals("Καταγραφή ημέρας"), "the start record names it a day recording");
        Suites.check(Json.lng(mark, "@", 0L) == 20_100L && Json.lng(mark, "at_ms", 0L) == 20_100L && Json.str(mark, "activity_id", "").equals("computer")
            && Json.str(mark, "activity_label", "").equals("Υπολογιστής"), "a label change is written with its time");
        Summary s = Summary.of(file);
        Suites.check(s.complete && s.category.equals("day_monitor") && s.activities.size() == 1 && s.title.equals("Καταγραφή ημέρας"), "and the analysis reads it as one: " + s.completenessIssue);

        dir = temp();
        r = new Rig(dir, t0);
        r.connect();
        config = new Recorder.Config();
        config.day = true;
        config.minutes = 1;
        r.recorder.start(config, t0);
        feed(r, c, 0, c.at.length, 0L);
        end = records(r.recorder.snapshot().file, "end").get(0);
        Suites.check(Json.str(end, "reason", "").equals("timer_complete") && Json.lng(end, "@", 0L) == 60_000L && r.bells == 0 && r.alerts == 0
            && r.recorder.snapshot().day && r.recorder.snapshot().targetMs == -1L, "a day recording with a time set ends by itself, without the bell");
    }

    private static Recorder.Config research(String kind, int minutes, boolean testRun) {
        Recorder.Config c = new Recorder.Config();
        c.research = kind;
        c.minutes = minutes;
        c.testRun = testRun;
        c.eyes = "B".equals(kind) ? "open" : "closed";
        return c;
    }

    /** Feeds the capture, moved by shift, up to a time and moves the clock there; returns the first packet not fed. */
    private static int upTo(Rig r, Capture c, int from, long to, long shift) {
        int next = Math.max(from, c.indexAt(to - shift));
        feed(r, c, from, next, shift);
        r.advance(to);
        return next;
    }

    /** Made signal up to a time: a packet in the middle of every second, a dense one (512 samples), with this contact value. */
    private static void steady(Rig r, long to, int poorSignal) { steady(r, to, poorSignal, 512); }

    /** The same with this many samples a second (359 make a dense second); a contact value below 0 sends no summary at all. */
    private static void steady(Rig r, long to, int poorSignal, int samples) {
        while (r.now + 1000L <= to) {
            r.advance(r.now + 500L);
            r.packet(poorSignal < 0 ? frames(samples) : join(frames(samples), summary(poorSignal)));
            r.advance(r.now + 500L);
        }
        r.advance(to);
    }

    /** The file being written, or the one closed last. */
    private static File fileOf(Rig r) { return r.recorder.writer != null ? r.recorder.writer.jsonl : r.recorder.snapshot().file; }

    /** The first record of a type, or an empty one: a check fails on it rather than the suite. */
    private static Map<String, Object> first(File file, String type) throws Exception {
        List<Map<String, Object>> all = records(file, type);
        return all.isEmpty() ? new LinkedHashMap<>() : all.get(0);
    }

    /** "type@elapsed" of every record of a file, in its order. */
    private static List<String> order(File jsonl) throws Exception {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(jsonl.toPath(), StandardCharsets.UTF_8)) {
            Map<String, Object> rec = Json.object(line);
            out.add(Json.str(rec, "type", "") + "@" + Json.lng(rec, "elapsed_ms", -1L));
        }
        return out;
    }

    /** P3b: Research A of 4 minutes on the real signal, as the first app runs it (PracticeService and PracticeLog of v0.13.10). */
    private static void research() throws Exception {
        Capture c = capture("com6-b01-0111-long");
        long t0 = c.at[0], again = c.at[c.at.length - 1] - t0 + 500L;   // the capture once whole, then again from its start
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.seed = 3L;   // a draw of its own, not the rig's usual one: a seed fixed in the normal build fails the seed check
        r.connect();
        r.recorder.start(research("A", 4, false), t0);
        ResearchPlan plan = ResearchPlan.forMinutes("A", 4, r.seed);
        int next = upTo(r, c, 0, t0 + 500L, 0L);
        r.recorder.volumeKeys(true, r.now);
        next = upTo(r, c, next, t0 + 10_000L, 0L);
        r.recorder.caught("volume_key", r.now);              // in the lead-in
        next = upTo(r, c, next, t0 + 30_000L, 0L);
        r.recorder.caught("volume_key", r.now);
        next = upTo(r, c, next, t0 + 30_900L, 0L);
        r.recorder.caught("volume_key", r.now);              // 900 ms after the last: the same press
        next = upTo(r, c, next, t0 + 31_600L, 0L);
        r.recorder.caught("screen", r.now);
        Recorder.Snapshot mid = r.recorder.snapshot();
        next = upTo(r, c, next, t0 + 150_000L, 0L);
        r.recorder.caught("notification", r.now);
        feed(r, c, next, c.at.length, 0L);
        upTo(r, c, 0, t0 + 262_000L, again);
        r.recorder.caught("volume_key", r.now);              // after the end: nothing
        Suites.check(mid.research.equals("A") && mid.block == 0 && mid.effort == plan.isEffort(0) && mid.catches == 3 && mid.targetMs == 260_000L
            && mid.place.equals("Κοιλιά") && mid.elapsedMs == 31_000L, "the screen is told the stretch, what it asks, the catches and the end: " + mid.block + ", " + mid.catches);

        File file = r.recorder.snapshot().file;
        Map<String, Object> start = records(file, "start").get(0), about = Json.obj(start, "research"), end = records(file, "end").get(0);
        String order = String.join(",", plan.condition(0), plan.condition(1), plan.condition(2), plan.condition(3));
        Suites.check(Json.str(start, "category", "").equals("research") && Json.str(start, "exercise", "").equals("research_a_κοιλιά")
            && Json.str(start, "title", "").equals("Έρευνα Α · Κοιλιά · 4′") && Json.str(start, "body_point", "").equals("Κοιλιά")
            && Json.str(start, "activity", "").equals("Κάθισμα") && Json.str(start, "activity_key", "").equals("sitting") && Json.str(start, "eyes", "").equals("closed")
            && Json.str(start, "posture", "").equals("sitting") && Json.lng(start, "target_minutes", 0L) == 4L && Json.lng(start, "sitting_minutes", -1L) == 0L
            && Json.str(start, "feedback_mode", "").equals("blind") && Json.str(start, "probe_profile", "").equals("manual")
            && Json.bool(start, "volume_keys_enabled", false) && Json.lng(start, "label_window_ms", 0L) == 10_000L,
            "the start record names Research A as the first app does");
        Suites.check(Json.str(about, "kind", "").equals("A") && Json.str(about, "body_place", "").equals("Κοιλιά") && Json.lng(about, "minutes", 0L) == 4L
            && Json.lng(about, "lead_in_ms", 0L) == 20_000L && Json.lng(about, "block_ms", 0L) == 60_000L && Json.lng(about, "blocks", 0L) == 4L
            && Json.lng(about, "seed", 0L) == r.seed && about.get("order").equals(Arrays.asList(order.split(","))) && !about.containsKey("test_run")
            && Json.str(about, "cue_effort", "").equals("1x900ms_alarm") && Json.str(about, "cue_usual", "").equals("2x300ms_alarm"),
            "and holds its timetable: " + Json.write(about));
        List<Map<String, Object>> blocks = records(file, "block"), cues = records(file, "cue"), catches = records(file, "catch");
        Suites.check(column(blocks, "@").equals("20000,80000,140000,200000") && column(blocks, "index").equals("0,1,2,3") && column(blocks, "condition").equals(order)
            && column(blocks, "planned_start_ms").equals(column(blocks, "@")) && column(blocks, "start_ms").equals(column(blocks, "@"))
            && column(blocks, "start_delay_ms").equals("0,0,0,0") && column(blocks, "planned_end_ms").equals("80000,140000,200000,260000"),
            "four stretches of a minute after 20 s, each at its planned time: " + column(blocks, "@"));
        Suites.check(column(cues, "@").equals(column(blocks, "@")) && column(cues, "index").equals("0,1,2,3") && column(cues, "condition").equals(order)
            && column(cues, "dispatched").equals("true,true,true,true") && column(cues, "reason").equals("null,null,null,null"), "each with its cue right after it");
        java.util.function.IntFunction<String> cue = i -> plan.isEffort(i) ? "EFFORT" : "USUAL";
        Suites.check(String.join(",", r.cues).equals("TICK@10000," + cue.apply(0) + "@20000,TICK@30000,TICK@31600," + cue.apply(1) + "@80000,"
            + cue.apply(2) + "@140000,TICK@150000," + cue.apply(3) + "@200000,END@260000"),
            "the phone vibrates each stretch's cue at its time, a tick for each catch, and the end: " + r.cues);
        Suites.check(column(catches, "@").equals("10000,30000,31600,150000") && column(catches, "at_ms").equals(column(catches, "@"))
            && column(catches, "block_index").equals("null,0,0,2") && column(catches, "ms_into_block").equals("null,10000,11600,10000")
            && column(catches, "condition").equals("null," + plan.condition(0) + "," + plan.condition(0) + "," + plan.condition(2))
            && column(catches, "source").equals("volume_key,volume_key,screen,notification"),
            "a catch is written with its stretch, with none in the lead-in, and a second press within 1.5 s is the same press: " + column(catches, "@"));
        Suites.check(column(records(file, "volume_capture"), "@").equals("500") && column(records(file, "volume_capture"), "ok").equals("true"),
            "whether the volume keys were taken is written");
        Suites.check(Json.str(end, "reason", "").equals("research_complete") && Json.lng(end, "@", 0L) == 260_000L && records(file, "eeg_window").size() == 260
            && r.bells == 0 && r.alerts == 0 && records(file, "contact_alert").isEmpty() && r.recorder.snapshot().note == Recorder.Note.SAVED && files(dir).size() == 2,
            "it ends by itself after 4 minutes and 20 s, with no bell: " + end.get("@") + ", alerts " + r.alerts);
        List<String> seq = order(file);
        Suites.check(seq.indexOf("eeg_window@20000") >= 0 && seq.indexOf("eeg_window@20000") < seq.indexOf("block@20000")
            && seq.indexOf("block@20000") + 1 == seq.indexOf("cue@20000") && seq.indexOf("eeg_window@260000") + 1 == seq.indexOf("end@260000"),
            "at a change of stretch the second that ends is written first, then the stretch and its cue");
        Map<String, Object> table = ResearchTable.of(file), in = Json.obj(table, "catches_in");
        boolean same = plan.condition(0).equals(plan.condition(2));
        Suites.check(table.get("fault") == null && Json.str(table, "kind", "").equals("A") && ((List<?>) table.get("blocks")).size() == 4
            && Json.lng(in, "outside_a_stretch", 0L) == 1L && Json.lng(in, plan.condition(0), 0L) == (same ? 3L : 2L) && Json.lng(in, plan.condition(2), 0L) == (same ? 3L : 1L)
            && Summary.of(file).complete, "the core's Research table counts it as a session: fault " + table.get("fault") + ", clean " + table.get("clean_percent") + "%");
        List<?> windows = (List<?>) table.get("windows");
        long effortWindows = windows.stream().filter(w -> "effort".equals(((Map<?, ?>) w).get("condition"))).count();
        Suites.check(effortWindows > 0 && effortWindows < windows.size(), "with clean windows of both kinds of stretch, which the verdict needs: "
            + effortWindows + " of " + windows.size() + " are of sensing");
        Suites.check(Arrays.equals(Recorder.Cue.EFFORT.timings, new long[]{0, 900}) && Arrays.equals(Recorder.Cue.EFFORT.strengths, new int[]{0, 255})
            && Arrays.equals(Recorder.Cue.USUAL.timings, new long[]{0, 300, 200, 300}) && Arrays.equals(Recorder.Cue.USUAL.strengths, new int[]{0, 255, 0, 255})
            && Arrays.equals(Recorder.Cue.TICK.timings, new long[]{0, 70}) && Arrays.equals(Recorder.Cue.TICK.strengths, new int[]{0, 150})
            && Arrays.equals(Recorder.Cue.END.timings, new long[]{0, 200, 180, 200, 180, 320}) && Arrays.equals(Recorder.Cue.END.strengths, new int[]{0, 220, 0, 220, 0, 255}),
            "the vibrations are the first app's: one long for sensing, two for as usual, a tick for a catch, three at the end (PracticeService.java 50-60, 1168)");
        kept(dir);

        // Research B in the test build: 5 s of lead-in and stretches of 12 s, marked as a test. It may start before the link is up.
        Capture s = capture("com6-b01-0111");
        long t1 = s.at[0];
        dir = temp();
        r = new Rig(dir, t1);
        r.seed = 12L;   // a draw of its own: the order is the phone's, not a constant
        r.names = 1;    // and a session id of its own
        Recorder.Config b = research("B", 7, true);
        b.place = " Παλάμες / Δάχτυλα ";
        r.recorder.start(b, t1);
        Suites.check(r.recorder.snapshot().phase == Recorder.Phase.RECORDING && r.opens.size() == 1, "the test build starts Research without the headset, and looks for it");
        r.advance(t1);
        int at = upTo(r, s, 0, t1 + 3_000L, 0L);
        r.recorder.caught("volume_key", r.now);           // in the lead-in
        at = upTo(r, s, at, t1 + 4_499L, 0L);
        r.recorder.caught("volume_key", r.now);           // 1,499 ms after it: the same press, though it was in no stretch
        at = upTo(r, s, at, t1 + 8_000L, 0L);
        r.recorder.caught("screen", r.now);
        at = upTo(r, s, at, t1 + 9_500L, 0L);
        r.recorder.caught("notification", r.now);         // exactly 1,500 ms after the last: a new press
        at = upTo(r, s, at, t1 + 20_000L, 0L);
        r.recorder.caught("volume_key", r.now);
        feed(r, s, at, s.at.length, 0L);
        file = r.recorder.snapshot().file;
        start = records(file, "start").get(0);
        about = Json.obj(start, "research");
        end = records(file, "end").get(0);
        Suites.check(Json.str(start, "exercise", "").equals("research_b_παλάμες_δάχτυλα") && Json.str(start, "title", "").equals("Έρευνα Β · Παλάμες / Δάχτυλα + ανάγνωση · 7′")
            && Json.str(start, "activity", "").equals("Ανάγνωση") && Json.str(start, "activity_key", "").equals("reading") && Json.str(start, "eyes", "").equals("open")
            && Json.lng(start, "target_minutes", 0L) == 7L && Json.str(about, "kind", "").equals("B") && Json.lng(about, "minutes", 0L) == 7L
            && Json.lng(about, "lead_in_ms", 0L) == 5_000L && Json.lng(about, "block_ms", 0L) == 12_000L && Json.bool(about, "test_run", false),
            "Research B names the reading, and the test build's short timetable is marked as a test");
        Suites.check(column(records(file, "block"), "@").equals("5000,17000,29000,41000") && Json.str(end, "reason", "").equals("research_complete")
            && Json.lng(end, "@", 0L) == 53_000L && Json.str(ResearchTable.of(file), "fault", "").equals("test_run") && r.alerts == 0,
            "it runs four stretches of 12 s after 5 s, and the core leaves it out as a test: " + column(records(file, "block"), "@") + ", alerts " + r.alerts);
        ResearchPlan planB = ResearchPlan.create("B", 4, 12L, ResearchPlan.TEST_LEAD_IN_MS, ResearchPlan.TEST_BLOCK_MS);
        String orderB = String.join(",", planB.condition(0), planB.condition(1), planB.condition(2), planB.condition(3));
        java.util.function.IntFunction<String> cueB = i -> planB.isEffort(i) ? "EFFORT" : "USUAL";
        List<Map<String, Object>> pressed = records(file, "catch");
        Suites.check(Json.lng(about, "seed", 0L) == 12L && about.get("order").equals(Arrays.asList(orderB.split(","))) && column(records(file, "block"), "condition").equals(orderB),
            "the order of the stretches is drawn from the phone's own random number: " + orderB);
        Suites.check(column(pressed, "@").equals("3000,8000,9500,20000") && column(pressed, "block_index").equals("null,0,0,1")
            && column(pressed, "ms_into_block").equals("null,3000,4500,3000") && column(pressed, "source").equals("volume_key,screen,notification,volume_key"),
            "the short run writes its catches: a press in the lead-in still holds off the next for 1.5 s, and one exactly 1.5 s later is new: " + column(pressed, "@"));
        Suites.check(column(records(file, "cue"), "@").equals("5000,17000,29000,41000") && column(records(file, "cue"), "dispatched").equals("true,true,true,true")
            && column(records(file, "cue"), "index").equals("0,1,2,3") && column(records(file, "cue"), "condition").equals(orderB)
            && String.join(",", r.cues).equals("TICK@3000," + cueB.apply(0) + "@5000,TICK@8000,TICK@9500," + cueB.apply(1) + "@17000,TICK@20000,"
                + cueB.apply(2) + "@29000," + cueB.apply(3) + "@41000,END@53000"),
            "and its cues, each with its stretch, a tick for each catch and the end pulses: " + r.cues);
        kept(dir);
    }

    /** P3b: what can go wrong in a Research session, and the reference before it. */
    private static void researchEdges() throws Exception {
        File none = temp();
        Rig r = new Rig(none, 0L);
        r.recorder.start(research("A", 10, false), 0L);
        Recorder.Snapshot refused = r.recorder.snapshot();
        Suites.check(refused.phase == Recorder.Phase.IDLE && refused.note == Recorder.Note.CONNECT_FIRST && r.opens.isEmpty() && files(none).isEmpty() && r.alerts == 0,
            "Research does not start without the headset connected, the test build aside, as on the first app's screen");

        // A change of stretch 3.5 s late is written with its delay; one more than 10 s late ends the session.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, false), 0L);
        steady(r, 79_000L, 0);
        r.recorder.caught("screen", r.now = 81_000L);   // the thread was held up at the change to stretch 1, and he pressed meanwhile
        r.recorder.run(r.now = 83_500L);                 // the second that ends; the change follows in a run of its own
        r.advance(r.now);
        steady(r, 88_500L, 0);
        r.recorder.caught("screen", r.now);              // 5 s into the stretch that began late
        steady(r, 139_000L, 0);
        r.now = 149_950L;
        r.packet(summary(0));                            // a summary held at the end of the last packet
        r.recorder.run(r.now = 150_001L);
        r.advance(r.now);
        File file = fileOf(r);
        List<Map<String, Object>> blocks = records(file, "block"), gaps = records(file, "research_timing_gap"), pressed = records(file, "catch");
        Map<String, Object> gap = first(file, "research_timing_gap"), early = first(file, "catch");
        Suites.check(column(blocks, "start_ms").equals("20000,83500") && column(blocks, "start_delay_ms").equals("0,3500") && column(blocks, "planned_start_ms").equals("20000,80000")
            && column(blocks, "planned_end_ms").equals("80000,140000") && early.containsKey("block_index") && early.get("block_index") == null && early.get("condition") == null
            && early.get("ms_into_block") == null && column(pressed, "block_index").equals("null,1") && column(pressed, "ms_into_block").equals("null,5000"),
            "a stretch that begins late is written with its delay and its planned end, a press before its cue belongs to no stretch, and the time into a stretch counts from its real start: "
            + column(blocks, "start_delay_ms") + ", " + column(pressed, "ms_into_block"));
        List<String> seq = order(file);
        Suites.check(gaps.size() == 1 && Json.lng(gap, "expected_block", -1L) == 2L && Json.lng(gap, "actual_block", -1L) == 2L && Json.lng(gap, "planned_start_ms", 0L) == 140_000L
            && Json.lng(gap, "elapsed_ms", 0L) == 150_001L && Json.str(first(file, "end"), "reason", "").equals("research_timing_gap")
            && r.cues.get(r.cues.size() - 1).equals("END@150001") && Json.str(ResearchTable.of(file), "fault", "").equals("stopped_before_the_end")
            && seq.get(seq.size() - 2).equals("research_timing_gap@150001") && r.recorder.snapshot().note == Recorder.Note.TIMING_GAP,
            "a change more than 10 s late ends the session with the gap written, no sliver of a second after it, the end pulses and a note of its own: "
            + r.cues + ", " + seq.subList(Math.max(0, seq.size() - 3), seq.size()));
        List<Map<String, Object>> late = records(file, "eeg_window");
        Suites.check(seq.indexOf("eeg_window@150001") == seq.size() - 3 && Json.lng(late.get(late.size() - 1), "duration_ms", -1L) == 11_501L
            && Json.lng(late.get(late.size() - 1), "summary_count", -1L) == 1L,
            "the step that finds the session ended takes the summary held before it into its own second, with no row of a moment after it: "
            + seq.subList(Math.max(0, seq.size() - 4), seq.size()));

        // A stretch skipped whole (test build), and a cue that the phone could not give.
        r = new Rig(temp(), 0L);
        r.connect();
        r.cueFails = "no_vibrator";
        r.recorder.start(research("A", 4, true), 0L);
        steady(r, 16_000L, 0);
        r.recorder.run(r.now = 30_000L);
        r.advance(r.now);
        file = fileOf(r);
        gaps = records(file, "research_timing_gap");
        gap = first(file, "research_timing_gap");
        List<Map<String, Object>> cues = records(file, "cue");
        Suites.check(gaps.size() == 1 && Json.lng(gap, "expected_block", -1L) == 1L && Json.lng(gap, "actual_block", -1L) == 2L && Json.lng(gap, "planned_start_ms", 0L) == 17_000L
            && column(cues, "dispatched").equals("false") && column(cues, "reason").equals("no_vibrator") && String.join(",", r.cues).endsWith(",END@30000"),
            "a skipped stretch ends the session with the end pulses, and a cue the phone did not give is written as such: " + column(cues, "reason") + ", " + r.cues);

        // The second before a change took 3.1 s to write (test build): the change is decided on the clock after the write, so the late cue ends the session.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, true), 0L);
        steady(r, 4_000L, 0);
        r.recorder.run(r.now = 5_000L);
        r.now = 8_100L;
        r.advance(r.now);
        file = fileOf(r);
        Suites.check(records(file, "block").isEmpty() && records(file, "research_timing_gap").size() == 1 && Json.lng(first(file, "research_timing_gap"), "@", 0L) == 8_100L
            && Json.lng(first(file, "research_timing_gap"), "expected_block", -1L) == 0L && String.join(",", r.cues).equals("END@8100"),
            "a change after a slow write takes the time after it, and 3.1 s late in the test build it ends the session: " + r.cues);

        // Writes of 1.1 s one after another (test build): the change that is due goes before the next step, so its cue comes 1.1 s late, not never.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, true), 0L);
        steady(r, 4_000L, 0);
        for (long t = 5_000L; t <= 8_300L; t += 1_100L) r.recorder.run(r.now = t);
        r.advance(r.now);
        r.recorder.stop("participant", r.now);
        file = fileOf(r);
        Suites.check(column(records(file, "block"), "@").equals("6100") && column(records(file, "block"), "start_delay_ms").equals("1100")
            && records(file, "research_timing_gap").isEmpty() && String.join(",", r.cues).matches("(EFFORT|USUAL)@6100"),
            "after slow writes one after another the change still comes at the first run it is due, with its delay: " + column(records(file, "block"), "@") + ", " + r.cues);

        // A summary held at 7,990 ms and a change 3,001 ms late that ends the session (test build): the last part of a second, with that summary, comes before the gap.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, true), 0L);
        steady(r, 4_000L, 0);
        r.now = 7_990L;
        r.packet(summary(0));
        r.recorder.run(r.now = 8_000L);   // a step, its write until 8,001 ms
        r.recorder.run(r.now = 8_001L);
        file = fileOf(r);
        seq = order(file);
        List<Map<String, Object>> rows = records(file, "eeg_window");
        Suites.check(seq.subList(seq.size() - 3, seq.size()).equals(Arrays.asList("eeg_window@8001", "research_timing_gap@8001", "end@8001"))
            && Json.lng(rows.get(rows.size() - 1), "summary_count", -1L) == 1L,
            "a session that ends at a late change writes its last part of a second before the gap, so nothing comes after the gap: " + seq.subList(Math.max(0, seq.size() - 3), seq.size()));

        // A change and the end off the grid of whole seconds (test build): a step 960 ms late moves the grid, not the cues, and the end writes the part of a second before it.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("B", 4, true), 0L);
        steady(r, 3_000L, 0);
        r.recorder.run(r.now = 4_960L);
        steady(r, 52_970L, 0);
        r.packet(join(frames(512), summary(0)));
        r.advance(54_000L);
        file = fileOf(r);
        seq = order(file);
        rows = records(file, "eeg_window");
        Map<String, Object> tail = rows.get(rows.size() - 1);
        Suites.check(column(records(file, "block"), "@").equals("5000,17000,29000,41000") && r.cues.get(0).matches("(EFFORT|USUAL)@5000")
            && seq.subList(seq.size() - 2, seq.size()).equals(Arrays.asList("eeg_window@53000", "end@53000")) && Json.str(first(file, "end"), "reason", "").equals("research_complete"),
            "each change comes at its own time between two steps, and the end writes the part of a second before it: " + column(records(file, "block"), "@") + ", "
            + seq.subList(seq.size() - 2, seq.size()));
        Suites.check(Json.lng(tail, "duration_ms", -1L) == 40L && Json.lng(tail, "raw_count", -1L) == 512L && Json.lng(tail, "summary_count", -1L) == 1L,
            "and that part holds what came in it, the summary held at the end of its packet included: " + tail.get("duration_ms") + " ms, "
            + tail.get("raw_count") + " samples, " + tail.get("summary_count") + " summary");

        // The end of the timetable is due and his Stop comes before its own run (test build): the session ends as complete, with the end pulses.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, true), 0L);
        steady(r, 52_000L, 0);
        r.recorder.run(r.now = 53_000L);   // the last step; the end, due at the same moment, waits for a run of its own
        r.recorder.stop("participant", r.now = 53_001L);
        file = fileOf(r);
        Suites.check(Json.str(first(file, "end"), "reason", "").equals("research_complete") && r.cues.get(r.cues.size() - 1).equals("END@53001"),
            "a Stop after the end of the timetable was due ends it as complete, as the first app's timer would have: "
            + first(file, "end").get("reason") + ", " + r.cues.get(r.cues.size() - 1));

        // Poor contact in the last 8 s of Research A: the timetable ends the session at its last step, with no contact alert at the end pulses.
        r = new Rig(temp(), 0L);
        r.seed = 5L;   // a second draw of the normal build: a seed fixed there fails this case or the case research
        r.connect();
        r.recorder.start(research("A", 4, false), 0L);
        steady(r, 252_000L, 0);
        steady(r, 260_000L, 26);
        file = fileOf(r);
        ResearchPlan five = ResearchPlan.forMinutes("A", 4, 5L);
        Map<String, Object> drawn = Json.obj(first(file, "start"), "research");
        Suites.check(Json.lng(drawn, "seed", 0L) == 5L
            && Arrays.asList(five.condition(0), five.condition(1), five.condition(2), five.condition(3)).equals(drawn.get("order")),
            "a second session of the normal build has its own seed and the order drawn from it: " + drawn.get("seed") + ", " + drawn.get("order"));
        Suites.check(Json.str(first(file, "end"), "reason", "").equals("research_complete") && records(file, "contact_alert").isEmpty() && r.alerts == 0
            && r.cues.get(r.cues.size() - 1).equals("END@260000"),
            "the last step of Research gives no contact alert: the first app ends the session before it looks at the contact: alerts " + r.alerts + ", "
            + column(records(file, "contact_alert"), "@"));

        // He stops it himself: no end pulses, and the session does not count. The next session's first press is not held off by the last one's.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, false), 0L);
        steady(r, 25_000L, 0);
        r.recorder.caught("volume_key", r.now);
        steady(r, 25_400L, 0);
        r.recorder.stop("participant", r.now);
        file = fileOf(r);
        Suites.check(Json.str(first(file, "end"), "reason", "").equals("participant") && Json.lng(first(file, "end"), "@", 0L) == 25_400L
            && String.join(",", r.cues).matches("(EFFORT|USUAL)@20000,TICK@25000") && r.bells == 0 && Json.str(ResearchTable.of(file), "fault", "").equals("stopped_before_the_end"),
            "his own stop ends it without the end pulses, and it does not count: " + r.cues);
        r.advance(26_000L);
        r.recorder.start(research("A", 4, false), r.now);
        steady(r, 27_000L, 0);
        r.recorder.caught("volume_key", r.now);
        r.recorder.stop("participant", r.now);
        Suites.check(column(records(fileOf(r), "catch"), "@").equals("1000"), "a new session's first press is not held off by the guard of the session before: "
            + column(records(fileOf(r), "catch"), "@"));

        // In Research any contact value but 0 is a fault (in a sitting, over 50), and so is the link that he switched off.
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(research("A", 4, false), 0L);
        steady(r, 9_000L, 26);
        r.link.disconnect(r.now);
        r.advance(54_000L);
        file = r.recorder.writer.jsonl;
        r.recorder.stop("participant", r.now);
        List<Map<String, Object>> alerts = records(file, "contact_alert");
        Suites.check(r.alerts == 2 && r.researchAlerts == 2 && column(alerts, "reason").equals("poor_contact,no_link") && column(alerts, "poor_signal").equals("26,null")
            && column(alerts, "@").equals("8000,53000"),
            "Research pulses, at full strength, for a contact of 26 and for the link switched off: " + column(alerts, "reason") + " at " + column(alerts, "@"));
        r = new Rig(temp(), 0L);
        r.connect();
        r.recorder.start(sitting(5, false), 0L);
        steady(r, 9_000L, 26);
        Suites.check(r.alerts == 0 && r.cues.isEmpty(), "a sitting does not, and has no cues");
        r.recorder.caught("volume_key", r.now);
        r.recorder.volumeKeys(true, r.now);
        steady(r, 18_000L, 0, 100);
        finish(r);
        Suites.check(records(r.recorder.snapshot().file, "catch").isEmpty() && records(r.recorder.snapshot().file, "volume_capture").isEmpty() && r.alerts == 0,
            "nor catches, and too few samples are no fault in a sitting");
        for (int contact : new int[]{0, -1}) {   // 100 samples a second with good contact; then dense seconds without any contact value
            r = new Rig(temp(), 0L);
            r.connect();
            r.recorder.start(research("A", 4, false), 0L);
            steady(r, 9_000L, contact, contact == 0 ? 100 : 512);
            r.recorder.stop("participant", r.now);
            alerts = records(fileOf(r), "contact_alert");
            Suites.check(r.alerts == 1 && column(alerts, "reason").equals(contact == 0 ? "few_samples" : "poor_contact") && column(alerts, "@").equals("8000")
                && column(alerts, "poor_signal").equals(contact == 0 ? "0" : "null"),
                "Research pulses after 8 s of " + (contact == 0 ? "too few samples with good contact, as the first app" : "no contact value") + ": " + column(alerts, "reason"));
        }

        // With the reference first, the timetable starts after its 60 s; a press during the reference is no catch.
        r = new Rig(temp(), 0L);
        r.connect();
        Recorder.Config first = research("A", 4, false);
        first.reference = true;
        r.recorder.start(first, 0L);
        Recorder.Snapshot tapped = r.recorder.snapshot();
        steady(r, 30_000L, 0);
        Recorder.Snapshot during = r.recorder.snapshot();
        r.recorder.caught("volume_key", r.now);
        steady(r, 100_000L, 0);
        r.recorder.stop("participant", r.now);
        file = r.recorder.snapshot().file;
        Suites.check(column(records(file, "block"), "@").equals("20000") && records(file, "catch").isEmpty() && r.bells == 0
            && Json.lng(records(file, "end").get(0), "@", 0L) == 40_000L && String.join(",", r.cues).matches("(EFFORT|USUAL)@80000"),
            "with a reference the lead-in starts after it, and a press during it is no catch: " + r.cues);
        Suites.check(tapped.phase == Recorder.Phase.REFERENCE && during.phase == Recorder.Phase.REFERENCE && tapped.title.equals("Έρευνα Α · Κοιλιά · 4′")
            && during.title.equals(tapped.title) && Json.str(records(file, "start").get(0), "title", "").equals(tapped.title),
            "the notification names the session from the tap on, through the reference, with the title its start record gets: " + tapped.title + " / " + during.title);
        Suites.check(Recorder.slug("Κοιλιά!").equals("κοιλιά") && Recorder.slug(" Παλάμες / Δάχτυλα ").equals("παλάμες_δάχτυλα") && Recorder.slug("Belly -- 2nd").equals("belly_2nd")
            && Recorder.slug(" !? ").equals("other") && Recorder.slug("").equals("other"),
            "a place in the exercise id is named as the first app names it: lower case, one \"_\" between words, none at the end, \"other\" for nothing");
    }

    private static void names() throws Exception {
        File dir = temp();
        Rig r = new Rig(dir, 0L);
        r.sameName = true;
        r.connect();
        r.recorder.start(sitting(5, false), 0L);
        r.advance(2000L);
        r.recorder.run(5500L);   // the thread was held up for 3.5 s
        Suites.check(r.recorder.due() == 6500L, "a step that comes seconds late starts the grid again from where it is");
        File file = finish(r);
        Suites.check(column(records(file, "eeg_window"), "duration_ms").equals("1000,1000,3500,1000"), "and the time it missed is one long second, not several short ones");
        byte[] before = Files.readAllBytes(file.toPath());
        r.recorder.start(sitting(5, false), r.now);
        Recorder.Snapshot refused = r.recorder.snapshot();
        Suites.check(refused.phase == Recorder.Phase.IDLE && refused.note == Recorder.Note.NOT_OPENED && r.bells == 2 && r.alerts == 1,
            "when the new recording's name is taken, nothing is recorded, and he is told by the screen and by the alert");
        Suites.check(files(dir).size() == 2 && Arrays.equals(before, Files.readAllBytes(file.toPath())), "and the recording that has the name is not touched");
        r.link.lost(r.attempt, r.now);
        Suites.check(r.link.state() == Link.State.OFF, "nor is the link kept up for it");

        // The same after a reference, when his eyes are closed.
        r.connect();
        r.recorder.start(sitting(5, true), r.now);
        r.advance(r.now + 62_000L);
        Recorder.Snapshot after = r.recorder.snapshot();
        Suites.check(after.phase == Recorder.Phase.IDLE && after.note == Recorder.Note.NOT_OPENED && r.alerts == 2 && r.bells == 2 && files(dir).size() == 2,
            "after a reference too: no recording, the alert, and the grid goes on");

        // With no folder to write into he is told at the tap, not after a minute with his eyes closed.
        Rig none = new Rig(new File(dir, "not-there"), 0L);
        none.connect();
        none.recorder.start(sitting(5, true), none.now);
        Recorder.Snapshot atOnce = none.recorder.snapshot();
        Suites.check(atOnce.phase == Recorder.Phase.IDLE && atOnce.note == Recorder.Note.NOT_OPENED && none.alerts == 1 && none.bells == 0,
            "with no folder to write into, Start is refused at the tap, before any reference, and he gets the alert once: " + none.alerts);
    }

    private static void kill() throws Exception {
        Capture c = capture("com6-b01-0111");
        long t0 = c.at[0];
        File dir = temp();
        Rig r = new Rig(dir, t0);
        r.connect();
        r.recorder.start(sitting(10, false), t0);
        feed(r, c, 0, c.indexAt(t0 + 15_400L), 0L);
        File file = r.recorder.writer.jsonl;
        r.recorder.writer.abandon();   // the app is killed: the files stay as they are
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            out.write("{\"type\":\"eeg_window\",\"elapsed_ms\":16000,\"data\":{\"duration_ms\":10".getBytes(StandardCharsets.UTF_8));
        }

        r = new Rig(dir, t0 + 100_000L);
        Suites.check(!Recording.hasEnd(file) && r.recorder.closeInterrupted() == 1 && Recording.hasEnd(file), "a recording cut off by a kill is closed at the next start");
        Summary s = Summary.of(file);
        Suites.check(!s.truncatedOrMalformed && s.durationMs == 15_000L && s.completenessIssue.equals("interrupted_or_partial,raw_marked_incomplete") && s.windows.size() == 2,
            "it reads as interrupted after 15 s and can be analysed: " + s.completenessIssue);
        byte[] closed = Files.readAllBytes(file.toPath());
        Suites.check(r.recorder.closeInterrupted() == 0 && Arrays.equals(closed, Files.readAllBytes(file.toPath())), "a second look changes nothing");

        r.connect();
        r.names = 1;   // this stand-in would give the new recording the name of the old one
        r.recorder.start(sitting(10, false), r.now);
        r.advance(r.now + 2000L);
        File open = r.recorder.writer.jsonl;
        Suites.check(r.recorder.closeInterrupted() == 0 && !Recording.hasEnd(open), "the recording that is being written is never closed this way");
        finish(r);
        Suites.check(Recording.hasEnd(open) && Summary.of(open).complete, "and ends as usual");
    }

    private static void thread() throws Exception {
        final RecordingThread.Clock clock = () -> System.nanoTime() / 1_000_000L;
        final List<int[]> ran = new ArrayList<>();
        final AtomicInteger elsewhere = new AtomicInteger(), ticks = new AtomicInteger();
        final RecordingThread[] t = new RecordingThread[1];
        RecordingThread.Timed often = new RecordingThread.Timed() {
            private long next = clock.now() + 5L;
            @Override public long due() { return next; }
            @Override public void run(long nowMs) {
                ticks.incrementAndGet();
                if (!t[0].isCurrent() || nowMs < next) elsewhere.incrementAndGet();
                next = nowMs + 5L;
            }
        };
        t[0] = new RecordingThread(clock, often);
        t[0].start();
        Thread[] callers = new Thread[3];
        for (int p = 0; p < callers.length; p++) {
            final int caller = p;
            callers[p] = new Thread(() -> {
                for (int i = 0; i < 2000; i++) {
                    final int n = i;
                    t[0].post(() -> {
                        ran.add(new int[]{caller, n});
                        if (!t[0].isCurrent()) elsewhere.incrementAndGet();
                    });
                    if (i % 250 == 0) try { Thread.sleep(3); } catch (InterruptedException e) { return; }
                }
            });
            callers[p].start();
        }
        for (Thread caller : callers) caller.join();
        long patience = clock.now() + 3000L;
        while (ticks.get() < 3 && clock.now() < patience) Thread.sleep(5);
        t[0].quit();
        t[0].post(() -> ran.add(new int[]{9, 9}));
        boolean inOrder = true;
        int[] last = {-1, -1, -1};
        for (int[] work : ran) {
            inOrder &= work[0] < 3 && work[1] == last[work[0]] + 1;
            if (work[0] < 3) last[work[0]] = work[1];
        }
        Suites.check(ran.size() == 6000 && inOrder && !t[0].isCurrent(), "work handed over by three threads at once: none lost, each caller's in its order, got " + ran.size());
        Suites.check(elsewhere.get() == 0 && ticks.get() >= 3, "all of it, and what is due by the clock, runs on the one recording thread: " + ticks.get() + " timed runs");
        Field queue = RecordingThread.class.getDeclaredField("queue");
        queue.setAccessible(true);
        Suites.check(ran.size() == 6000 && ((java.util.Collection<?>) queue.get(t[0])).isEmpty(), "work handed over after the end is not kept");

        // Work that is waiting goes before what is due, however much of it there is.
        final List<Integer> order = java.util.Collections.synchronizedList(new ArrayList<Integer>());
        final long[] dueAt = {RecordingThread.NEVER};
        RecordingThread held = new RecordingThread(clock, new RecordingThread.Timed() {
            @Override public long due() { return dueAt[0]; }
            @Override public void run(long nowMs) { order.add(-1); dueAt[0] = RecordingThread.NEVER; }
        });
        held.post(() -> dueAt[0] = clock.now() - 1L);   // from here on something is overdue
        for (int i = 0; i < 1500; i++) {
            final int n = i;
            held.post(() -> order.add(n));
        }
        held.start();
        long patient = clock.now() + 3000L;
        while (order.size() < 1501 && clock.now() < patient) Thread.sleep(2);
        held.quit();
        Suites.check(order.size() == 1501 && order.indexOf(-1) == 1500 && order.get(0) == 0,
            "all the work that is waiting goes before what is overdue: the clock's turn came after " + order.indexOf(-1) + " pieces");

        // The link, the recorder and the thread together, in real time, for a second and a half.
        Capture c = capture("com6-b01-0111");
        File dir = temp();
        final Rig r = new Rig(dir, clock.now());
        r.clock = clock;
        r.thread = new RecordingThread(clock, r.link, r.recorder);
        r.thread.start();
        r.thread.post(() -> {
            r.link.connect(clock.now());
            r.recorder.start(sitting(10, false), clock.now());   // the radio's answer is handed over, so it comes after this
        });
        long began = clock.now();
        for (int i = 0; c.at[i] - c.at[0] < 1500L; i++) {
            long wait = began + 50L + (c.at[i] - c.at[0]) - clock.now();
            if (wait > 0) Thread.sleep(wait);
            final byte[] packet = c.bytes[i];
            final long received = clock.now();   // stamped by the caller, as the Bluetooth callback does
            r.thread.post(() -> r.link.bytes(r.attempt, packet, received));
        }
        r.thread.post(() -> r.recorder.stop("participant", clock.now()));
        r.thread.quit();
        File file = r.recorder.snapshot().file;
        List<Map<String, Object>> rows = records(file, "eeg_window");
        Map<String, Object> end = records(file, "end").get(0);
        long counted = sum(rows, "raw_count");
        Suites.check(Recording.hasEnd(file) && rows.size() >= 2 && counted > 500L && Json.bool(end, "raw_complete", false)
            && Json.lng(end, "raw_samples_received", -1L) == counted && Recording.waveFile(file).length() == counted * 2L
            && column(records(file, "link"), "subscribed").equals("false,true"),
            "on the real thread and clock a recording is made and closed: " + rows.size() + " seconds, " + counted + " samples");
    }

    private static void commands() throws Exception {
        boolean onlyStart = !SENT.isEmpty();
        for (Link.Command command : SENT) onlyStart &= command == Link.Command.START;
        Suites.check(onlyStart && new String(Link.Command.START.bytes(), StandardCharsets.US_ASCII).equals("B01:0111;") && Link.Command.START.bytes().length == 9,
            "every command sent in the cases above (" + SENT.size() + ") is B01:0111;");
        boolean closed = Modifier.isFinal(Link.Command.class.getModifiers());
        for (Constructor<?> maker : Link.Command.class.getDeclaredConstructors()) closed &= Modifier.isPrivate(maker.getModifiers());
        int commands = 0;
        for (Field field : Link.Command.class.getDeclaredFields()) {
            if (field.getType() == Link.Command.class) commands++;
            else closed &= Modifier.isFinal(field.getModifiers()) && Modifier.isPrivate(field.getModifiers());
        }
        boolean oneWay = false;
        for (java.lang.reflect.Method method : Link.Radio.class.getDeclaredMethods()) {
            for (Class<?> taken : method.getParameterTypes()) {
                if (taken == Link.Command.class) oneWay = true;
                else closed &= taken == int.class;   // no method of the radio takes bytes or text
            }
        }
        Suites.check(closed && commands == 1 && oneWay, "no other command can be made: the radio takes a Command, and the only one is START");
        Link.Command.START.bytes()[1] = '2';
        Suites.check(Link.Command.START.bytes()[1] == '0', "and its bytes cannot be changed from outside");
    }
}
