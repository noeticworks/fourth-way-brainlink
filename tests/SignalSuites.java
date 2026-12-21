package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The suites "frames" and "seconds": the packet parser and the per-second values, on real data. */
final class SignalSuites {
    private static final String NOT_CARRIED = " | not carried: ";

    private static List<File> captures() {
        return Suites.sorted(new File(Suites.root, "recordings/ble-captures"), ".jsonl");
    }

    private static List<String> expected(File capture) throws Exception {
        File f = new File(Suites.root, "reference/expected-captures/" + capture.getName().replaceFirst("\\.jsonl$", ".txt"));
        return Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
    }

    /** The 9 real packet captures: Frames accepts and decodes exactly what the first app's parser did. */
    static void frames() throws Exception {
        final List<Integer> rawValues = new ArrayList<>();
        final List<Frames.Summary> summaries = new ArrayList<>();
        Frames f = new Frames(new Frames.Listener() {
            public void raw(int value) { rawValues.add(value); }
            public void summary(Frames.Summary s) { summaries.add(s); }
            public void gravity(int x, int y, int z) { Suites.check(x == -1 && y == 2 && z == 3, "gravity order and sign"); }
            public void hrv(int[] rr, int oxygen) { Suites.check(rr.length == 1 && rr[0] == 800 && oxygen == -1, "HRV RR"); }
        });
        f.accept(LiveSuite.raw(-12345));
        byte[] base = LiveSuite.summary(6), ext = {6,43,7,87}, tail = {8,0x12,3,1,36,5,73,85,0,0};
        f.accept(base, 0); f.flushPendingIfIdle(100, 100);
        f.accept(LiveSuite.join(base, ext), 200); f.flushPending();
        f.accept(base, 300); f.flushPendingIfIdle(310, 100);
        f.accept(ext, 320); f.flushPendingIfIdle(330, 100);
        Suites.check(summaries.size() == 2, "split extension stays pending");
        f.accept(tail, 340);
        Suites.check(summaries.size() == 3 && summaries.get(0).poorSignal == 6 && summaries.get(0).bands[0] == 0x010203
            && summaries.get(0).ap == -1 && summaries.get(1).ap == 43 && summaries.get(1).batteryCapacity == 87
            && summaries.get(2).heartRate == 73 && summaries.get(2).temperatureC == 36.5f, "32/36/46-byte summaries");
        byte[] gravity = {-86,-86,7,3,0,2,-1,-1,0,3,0x28,(byte)0xa2};
        byte[] rr = {-86,-69,5,3,32,40,0,0};
        f.accept(gravity); f.accept(rr);
        for (byte[] frame : new byte[][]{gravity,rr,base,LiveSuite.raw(999)}) {
            frame[frame == rr ? 5 : frame.length - 1] ^= 1;
            f.accept(frame);
        }
        f.flushPending();
        Suites.check(f.rejectedChecksums() == 4 && f.gravityFrames() == 1 && f.hrvFrames() == 1 && f.summaryFrames() == 3
            && rawValues.equals(java.util.Collections.singletonList(-12345)), "all corrupt frames rejected");
        Suites.check(summaries.get(0).atMs == 0 && summaries.get(1).atMs == 200 && summaries.get(2).atMs == 300,
            "32/36/46-byte summaries keep the time of the length byte, including time zero");
        byte[] full = LiveSuite.extended(0, 1);
        f.accept(java.util.Arrays.copyOf(full, 5), 59_990); // contact arrived, checksum still pending
        f.accept(java.util.Arrays.copyOfRange(full, 5, full.length), 60_010);
        Suites.check(summaries.get(3).atMs == 59_990, "even a split core retains its first timestamp");
        f.accept(full);
        f.accept(LiveSuite.raw(1), 61_000);
        for (byte b : full) f.accept(b);
        Suites.check(summaries.get(4).atMs == -1 && summaries.get(5).atMs == -1,
            "untimed arrays and individual bytes never borrow an earlier packet time");
        f.accept(LiveSuite.summary(0), 62_000);
        f.resetParserState();
        f.accept(full, 63_000);
        Suites.check(summaries.size() == 7 && summaries.get(6).atMs == 63_000, "parser reset discards pending summary time");
        if (!new File(Suites.root, "recordings/ble-captures").isDirectory()) return;
        List<File> captures = captures();
        Suites.check(captures.size() == 9, "9 packet captures are present, found " + captures.size());
        long raw = 0;
        for (File capture : captures) {
            List<String> want = expected(capture), got = Replay.capture(capture);
            Suites.check(got.get(0).equals(want.get(0)), capture.getName() + ": frame counts, expected [" + want.get(0) + "] got [" + got.get(0) + "]");
            Suites.check(got.get(1).equals(want.get(1)), capture.getName() + ": every decoded value, in order");
            raw += Long.parseLong(got.get(0).replaceFirst("frames raw=(\\d+) .*", "$1"));
        }
        Suites.check(raw == 626_694L, "626,694 samples decoded in all, got " + raw);
    }

    /** Part 1: the captures, second by second, against the first app's per-second code. */
    static void seconds() throws Exception {
        rules();
        if (new File(Suites.root, "recordings/old-app").isDirectory()) waveforms();
        if (!new File(Suites.root, "recordings/ble-captures").isDirectory()) return;
        Suites.check(captures().size() == 9, "all nine captures available");
        int seconds = 0, references = 0, withAngles = 0;
        for (File capture : captures()) {
            List<String> want = expected(capture), got = Replay.capture(capture);
            Suites.check(want.size() == got.size(), capture.getName() + ": " + (want.size() - 3) + " seconds, got " + (got.size() - 3));
            int bad = 0;
            for (int i = 2; i < Math.min(want.size(), got.size()) - 1; i++) {
                String w = want.get(i);
                int cut = w.indexOf(NOT_CARRIED);
                Suites.check(cut > 0, capture.getName() + ": a reference line has both parts");
                if (!w.substring(0, cut).equals(got.get(i))) {
                    if (bad++ < 2) System.out.println("    line " + (i + 1) + "\n    expected " + w.substring(0, cut) + "\n    got      " + got.get(i));
                }
                if (got.get(i).contains("gravity.motion=")) withAngles++;
                seconds++;
            }
            Suites.check(bad == 0, capture.getName() + ": every second equals the first app's, " + bad + " differ");
            String wantRef = want.get(want.size() - 1), gotRef = got.get(got.size() - 1);
            Suites.check(sameFrozenReference(wantRef, gotRef), capture.getName() + ": the 60 s reference\n    expected " + wantRef + "\n    got      " + gotRef);
            if (!gotRef.equals("reference null")) references++;
        }
        Suites.check(seconds == 1311, "1,311 seconds compared, got " + seconds);
        Suites.check(withAngles == 977, "977 of the seconds carry head angles, got " + withAngles);
        Suites.check(references == 7, "7 references made and 2 refused, got " + references);
    }

    // Only low gamma gains the 45 Hz bin. Six shares rounded to four decimals can miss 1 by 6 * 0.00005.
    static boolean sameFrozenReference(String wantRef, String gotRef) {
        if (wantRef.equals(gotRef)) return true;
        Pattern gamma = Pattern.compile("(.*\\brhythm_low_gamma=)([^;]+)(;.*)");
        Matcher want = gamma.matcher(wantRef), got = gamma.matcher(gotRef);
        if (!want.matches() || !got.matches() || !want.group(1).equals(got.group(1))
                || !want.group(3).equals(got.group(3))) return false;
        try {
            double wantGamma = Double.parseDouble(want.group(2)), gotGamma = Double.parseDouble(got.group(2));
            double sum6 = gotGamma;
            for (String band : new String[]{"theta", "low_alpha", "high_alpha", "low_beta", "high_beta"}) {
                Matcher share = Pattern.compile("\\brhythm_" + band + "=([^;]+);").matcher(gotRef);
                if (!share.find()) return false;
                sum6 += Double.parseDouble(share.group(1));
            }
            return gotGamma >= wantGamma && Math.abs(sum6 - 1.0) <= 0.0003001;
        } catch (NumberFormatException bad) {
            return false;
        }
    }

    /** Signal and reference checks that run without saved recordings. */
    private static void rules() {
        String prefix = "reference clean_seconds=60;rhythm_theta=0.2;rhythm_low_alpha=0.2;rhythm_high_alpha=0.2;"
            + "rhythm_low_beta=0.2;rhythm_high_beta=0.1;rhythm_low_gamma=";
        String frozen = prefix + "0.0985;alpha_total=0.4;", corrected = prefix + "0.1;alpha_total=0.4;";
        Suites.check(sameFrozenReference(frozen, corrected), "45 Hz completes the six reference shares");
        Suites.check(!sameFrozenReference(frozen, corrected.replace("60;", "59;"))
            && !sameFrozenReference(frozen, corrected.replace("0.4;", "0.5;")), "only low gamma may change");
        Suites.check(!sameFrozenReference(corrected, prefix + "0.0999;alpha_total=0.4;"), "low gamma cannot decrease");
        Suites.check(!sameFrozenReference(frozen, prefix + "0.1004;alpha_total=0.4;"), "six shares exceed rounding tolerance");

        // After a second without samples the detector starts again: a jump across the gap is neither muscle nor a slow wave.
        SecondStats s = new SecondStats();
        for (int second = 0; second < 3; second++) {
            for (int i = 0; i < 512; i++) s.raw(0);
            s.close(1000L * (second + 1), 1000L, true);
        }
        s.close(4000L, 1000L, true);
        for (int i = 0; i < 512; i++) s.raw(1000);
        SecondStats.Second after = s.close(5000L, 1000L, true);
        Suites.check(after.emgProxy == 0.0 && after.blinks == 0, "a jump across a second without samples counts as nothing: muscle "
            + after.emgProxy + ", slow waves " + after.blinks);
        for (int i = 0; i < 512; i++) s.raw(i < 256 ? 1000 : -1000);
        Suites.check(s.close(6000L, 1000L, true).blinks == 1, "the same jump inside the signal counts as one slow wave");

        SecondStats reconnected = new SecondStats();
        for (int i = 0; i < 2048; i++) reconnected.raw(i % 128 < 64 ? -3000 : 3000);
        reconnected.close(1000, 1000, true);
        reconnected.newConnection();
        for (int i = 0; i < 850; i++) reconnected.raw(i < 600 ? 0 : 300);
        SecondStats.Second clean = reconnected.close(2000, 1000, true);
        Suites.check(clean.blinks == 1 && clean.rawMin == 0 && clean.rawMax == 300 && clean.rawCount == 850,
            "artifact thresholds and running averages reset on reconnect");
        Frames.Summary chip = new Frames.Summary();
        chip.poorSignal = 0;
        reconnected.summary(2200L, chip);
        for (int i = 0; i < 512; i++) reconnected.raw(i % 2 == 0 ? -20 : 20);
        SecondStats.Second dense = reconnected.close(3000, 1000, true);
        Suites.check(dense.rawRms == 20 && dense.poorSignal == 0 && dense.summaryCount == 1 && dense.dataSufficient,
            "dense second records contact, signal and RMS");
        Suites.check(reconnected.close(5700, 1000, true).poorSignal == -1, "contact expires at 3500 ms");

        chip.grind = 1;
        reconnected.summary(6000, chip);
        reconnected.summary(6010, chip);
        Map<String,Object> back = reconnected.close(5990, 1000, true).row();
        Suites.check(Json.lng(back,"quality_age_ms",-1) == 0 && Json.lng(back,"grind_age_ms",-1) == 0
            && Json.integer(back,"grind_count",-1) == 2, "a backward tick clamps both ages and keeps both grind readings");
        Map<String,Object> carried = reconnected.close(7010, 1000, true).row();
        Suites.check(Json.integer(carried,"grind_count",-1) == 0 && Json.lng(carried,"grind_age_ms",-1) == 1000,
            "a carried grind ages without a new reading");
        Map<String,Object> expired = reconnected.close(16010, 1000, true).row();
        Suites.check(expired.containsKey("grind_age_ms") && expired.get("grind_age_ms") == null && expired.get("grind") == null,
            "grind and its age expire together at 10 s");
        reconnected.summary(16100, chip);
        reconnected.newConnection();
        SecondStats.Second cleared = reconnected.close(16200, 1000, true);
        for (SecondStats.Second second : new SecondStats.Second[]{cleared, cleared.sinceConnection()}) {
            Map<String,Object> row = second.row();
            Suites.check(Json.integer(row,"grind_count",-1) == 0 && row.get("grind_age_ms") == null && row.get("grind") == null,
                "reconnect drops the previous grind, its age and its count");
        }

        // reset() gives the state of a new connection.
        s.gravity(6100L, 10, 20, 30);
        s.reset();
        SecondStats fresh = new SecondStats();
        for (int i = 0; i < 700; i++) { s.raw((i * 37) % 400 - 200); fresh.raw((i * 37) % 400 - 200); }
        Suites.check(Json.write(s.close(9000L, 1000L, true).row()).equals(Json.write(fresh.close(9000L, 1000L, true).row())),
            "after reset() the values are those of a new connection");
    }

    /**
     * Part 2: the 16 real recordings. Their saved waveform is played again and the result is compared
     * with what the phone stored in each second. A phone cannot be matched in three known places,
     * and every difference must be one of them:
     *   1. the muscle value of the first second: the sample before the first saved one is not in the file;
     *   2. slow-wave counts in the first seconds: the detector had been running before the recording;
     *   3. the second after one without samples: versions up to 0.13.9 kept the detector running across
     *      the gap, 0.13.10 (and this app) restarts it. "kept" below plays the older rule.
     * The recording made by 0.6.1 had an earlier slow-wave detector; only its other values are held to this.
     */
    private static void waveforms() throws Exception {
        List<File> files = Suites.sorted(new File(Suites.root, "recordings/old-app"), ".jsonl");
        Suites.check(files.size() == 16, "16 recordings are present, found " + files.size());
        int total = 0, afterGap = 0;
        for (File jsonl : files) {
            byte[] bytes = Files.readAllBytes(Recording.waveFile(jsonl).toPath());
            short[] wave = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(wave);
            SecondStats restart = new SecondStats(), kept = new SecondStats();
            String version = "";
            int n = 0, firstSeconds = 0, unexplained = 0, restartDiffers = 0, blinkSame = 0;
            int emgRestart = 0, emgKept = 0, blinkRestart = 0;   // plain agreement with the phone, nothing excused
            boolean previousEmpty = false;
            for (String line : Files.readAllLines(jsonl.toPath(), StandardCharsets.UTF_8)) {
                Map<String, Object> rec = Json.object(line);
                Map<String, Object> d = Json.obj(rec, "data");
                if ("start".equals(rec.get("type"))) version = Json.str(d, "app_version", "");
                if (!"eeg_window".equals(rec.get("type"))) continue;
                int count = Json.integer(d, "raw_count", 0);
                long at = Json.lng(rec, "elapsed_ms", 0);
                if (count <= 0 || Json.isNull(d, "raw_offset_samples")) {
                    restart.close(at, 1000L, true);   // an empty second restarts the detector
                    previousEmpty = true;
                    continue;
                }
                int offset = Json.integer(d, "raw_offset_samples", 0);
                for (int i = offset; i < offset + count; i++) {
                    restart.raw(wave[i]);
                    kept.raw(wave[i]);
                }
                SecondStats.Second a = restart.close(at, 1000L, true), b = kept.close(at, 1000L, true);
                n++;
                boolean exact = Json.integer(d, "raw_min", 0) == b.rawMin && Json.integer(d, "raw_max", 0) == b.rawMax
                    && near(Json.dbl(d, "raw_rms", -1), b.rawRms);
                double storedEmg = Json.dbl(d, "emg_proxy", -1);
                boolean emgOk = near(storedEmg, b.emgProxy);
                boolean blinksOk = Json.integer(d, "blinks", -1) == b.blinks;
                if (blinksOk) blinkSame++;
                if (emgOk) emgKept++;
                if (near(storedEmg, a.emgProxy)) emgRestart++;
                if (Json.integer(d, "blinks", -1) == a.blinks) blinkRestart++;
                if (n == 1 && !emgOk && storedEmg > b.emgProxy) { emgOk = true; firstSeconds++; }          // place 1
                if (n <= 3 && !blinksOk) { blinksOk = true; firstSeconds++; }                               // place 2
                if (version.equals("0.6.1")) blinksOk = true;
                if (!exact || !emgOk || !blinksOk) {
                    if (unexplained++ < 3) System.out.println("    " + jsonl.getName() + " second " + at / 1000 + ": stored emg " + storedEmg
                        + " blinks " + d.get("blinks") + ", replay emg " + b.emgProxy + " blinks " + b.blinks);
                }
                if (!near(a.emgProxy, b.emgProxy) || a.blinks != b.blinks) {
                    restartDiffers++;
                    Suites.check(previousEmpty, jsonl.getName() + " second " + at / 1000 + ": the two rules differ only right after a gap");
                }
                previousEmpty = false;
            }
            System.out.println(String.format(java.util.Locale.ROOT, "  %s  v%-7s %5d s  muscle %6.2f%% (older rule %6.2f%%)  slow waves %6.2f%% (older rule %6.2f%%)",
                jsonl.getName().replace(".jsonl", ""), version, n, 100.0 * emgRestart / n, 100.0 * emgKept / n, 100.0 * blinkRestart / n, 100.0 * blinkSame / n));
            total += n;
            afterGap += restartDiffers;
            Suites.check(unexplained == 0, jsonl.getName() + " (" + version + "): " + unexplained + " of " + n + " seconds differ with no known cause");
            Suites.check(firstSeconds <= 2, jsonl.getName() + ": at most 2 differences at the very start, got " + firstSeconds);
            if (version.equals("0.6.1")) Suites.check(blinkSame * 10 >= n * 9, jsonl.getName() + ": 0.6.1 slow-wave counts agree in 90% of seconds");
        }
        Suites.check(total == 11_927, "11,927 seconds with samples replayed, got " + total);
        Suites.check(afterGap > 0 && afterGap <= 20, "the restart rule changes a handful of seconds after gaps, got " + afterGap);
    }

    private static boolean near(double stored, double replayed) {
        return Math.abs(stored - replayed) <= 0.0051;   // the phone stored two decimals
    }
}
