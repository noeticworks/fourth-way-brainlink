package gr.fourthway.brainlink2;

import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Research table of one recording: its stretches, its presses, and the 22 signals of every clean
 * 10-second window. It follows the first app's analysis (read_research_session and research_window
 * in its analyze_sessions.py) with window-local waveform and sensor features. pc/research.py does the statistics.
 *
 * The spectrum here is the first app's plain one: every 2 s slice counts and the shares are of
 * 1-45 Hz. The Research limits were set on these numbers, so the gated spectrum of the summaries
 * (Spectrum) is not used for them.
 */
final class ResearchTable {
    static final long WINDOW_MS = 10_000L;
    /** Nothing from the first seconds of a stretch. */
    static final long SETTLE_MS = 15_000L;
    /** Around a press: "lost" from 12 s to 2 s before it, "held" from 3 s to 13 s after it. */
    static final long LOST_FROM = -12_000L, LOST_TO = -2_000L, HELD_FROM = 3_000L, HELD_TO = 13_000L;
    /** Keep both press windows out of Step 1 training and the footprint's normalization. */
    static final long NEAR_BEFORE_MS = -LOST_FROM, NEAR_AFTER_MS = HELD_TO;
    static final int MIN_CLEAN_PERCENT = 70;
    static final double SWING_LIMIT = 4.5;
    private static final int SLICE = Spectrum.SLICE;
    private static final String[] BANDS = {"delta", "theta", "low_alpha", "high_alpha", "low_beta", "high_beta", "low_gamma"};
    private static final double[] BAND_FROM = {1.0, 4.0, 8.0, 10.0, 13.0, 20.0, 30.0, 45.0};
    private static final long NONE = Long.MIN_VALUE;

    private final List<Recording.Row> rows;
    private final double[] wave;

    private ResearchTable(List<Recording.Row> rows, double[] wave) {
        this.rows = rows;
        this.wave = wave;
    }

    /** The table of a Research session, or null when the recording is not one. */
    static Map<String, Object> of(File jsonl) {
        return read(jsonl, Recording.read(jsonl), true);
    }

    /** True when a Research session has no fault and holds clean 10 s windows in both conditions. */
    static boolean usable(Map<String, Object> table) {
        if (table == null || table.get("fault") != null || !(table.get("windows") instanceof List)) return false;
        boolean effort = false, usual = false;
        for (Object item : (List<?>) table.get("windows")) {
            if (!(item instanceof Map)) continue;
            Object condition = ((Map<?, ?>) item).get("condition");
            if ("effort".equals(condition)) effort = true;
            else if ("usual".equals(condition)) usual = true;
            if (effort && usual) return true;
        }
        return false;
    }

    static Map<String, Object> read(File jsonl, Recording rec, boolean includeWindows) {
        Map<String, Object> plan = rec.research;
        if (plan == null) return null;
        List<Recording.Row> rows = new ArrayList<>(rec.rows);
        Collections.sort(rows, (a, b) -> Long.compare(a.elapsedMs, b.elapsedMs));
        int cleanPercent = Summary.waveformPercent(rows, rec.durationMs);

        // The stretches as they ran, the cues that were not given, and what spoils the timetable.
        long blockMs = Json.lng(plan, "block_ms", 150_000L);
        long maxStartDelay = Math.min(10_000L, Math.max(1_500L, Math.floorDiv(blockMs, 4L)));
        boolean exposure = false, timingGap = false;
        Map<Long, String> cueFailed = new LinkedHashMap<>();
        List<long[]> blocks = new ArrayList<>();          // {index, 1 for effort, start ms, end ms}
        for (Object[] note : rec.researchRecords) {
            String type = (String) note[0];
            long elapsed = (Long) note[1];
            @SuppressWarnings("unchecked") Map<String, Object> d = (Map<String, Object>) note[2];
            if (type.equals("feedback_exposure")) {
                exposure |= !d.containsKey("at_ms") || whole(d, "at_ms") != null;
            } else if (type.equals("cue")) {
                if (whole(d, "index") != null && Boolean.FALSE.equals(d.get("dispatched"))) {
                    String reason = Json.str(d, "reason", "");
                    cueFailed.put(whole(d, "index"), reason.isEmpty() ? "not_dispatched" : reason);
                }
            } else if (type.equals("research_timing_gap")) {
                timingGap = true;
            } else if ("effort".equals(d.get("condition")) || "usual".equals(d.get("condition"))) {
                long begin = whole(d, "start_ms") != null ? whole(d, "start_ms") : elapsed;
                Long planned = whole(d, "planned_start_ms");
                if (planned != null && begin - planned > maxStartDelay) timingGap = true;
                long plannedEnd = whole(d, "planned_end_ms") != null ? whole(d, "planned_end_ms") : begin + blockMs;
                long index = whole(d, "index") != null ? whole(d, "index") : blocks.size();
                blocks.add(new long[]{index, "effort".equals(d.get("condition")) ? 1L : 0L, begin, plannedEnd});
            }
        }
        Collections.sort(blocks, (a, b) -> Long.compare(a[2], b[2]));
        for (int i = 0; i < blocks.size(); i++) {
            // A stretch ends at its planned end, or earlier if the next one (or the end) came first.
            blocks.get(i)[3] = Math.min(blocks.get(i)[3], i + 1 < blocks.size() ? blocks.get(i + 1)[2] : rec.durationMs);
        }
        List<?> order = plan.get("order") instanceof List ? (List<?>) plan.get("order") : null;
        boolean badOrder = plan.containsKey("order") && order == null;
        Long declared = whole(plan, "blocks");
        boolean badBlocks = plan.containsKey("blocks") && declared == null;
        long expected = declared != null ? declared : order != null ? order.size() : 0L;
        boolean inOrder = !badOrder && !badBlocks && expected > 0L && blocks.size() == expected && blocks.size() % 2 == 0
            && (order == null || order.size() == blocks.size());
        for (int i = 0; inOrder && i < blocks.size(); i++) {
            long[] b = blocks.get(i);
            inOrder = b[0] == i && (i % 2 == 0 || b[1] != blocks.get(i - 1)[1])
                && (order == null || condition(b).equals(order.get(i)));
        }

        // Open without preloading. A rejected session needs only the file length.
        String fault = null;
        double[] wave = null;
        Recording.Wave file = Recording.Wave.open(Recording.waveFile(jsonl), 0L);
        try {
            if (Boolean.TRUE.equals(plan.get("test_run"))) fault = "test_run";
            else if (!rec.issues(file).isEmpty() || file == null || !rec.endIsLast) fault = "incomplete_recording";
            else if (!rec.hasEndRecord || !"research_complete".equals(rec.endReason)) fault = "stopped_before_the_end";
            else if (exposure) fault = "feedback_exposure";
            else if (cleanPercent < MIN_CLEAN_PERCENT) fault = "clean_signal_under_70";
            else if (timingGap || !inOrder) fault = "missed_cue_or_timing_gap";
            if (fault == null && includeWindows) {
                if (file != null && file.totalSamples <= Integer.MAX_VALUE / 2) wave = file.read(0L, (int) file.totalSamples);
                if (wave == null) fault = "incomplete_recording";
            }
        } finally {
            if (file != null) try { file.close(); } catch (java.io.IOException ignored) { }
        }

        List<Long> catches = new ArrayList<>(rec.catches);
        Collections.sort(catches);
        Map<String, Object> catchesIn = new LinkedHashMap<>(), leftOut = new LinkedHashMap<>(), pairDrops = new LinkedHashMap<>();
        for (long c : catches) {
            long[] b = blockOf(blocks, c);
            count(catchesIn, b == null ? "outside_a_stretch" : condition(b), 1L);
        }
        List<Map<String, Object>> windows = new ArrayList<>(), pairs = new ArrayList<>();
        if (fault == null && includeWindows) {
            ResearchTable table = new ResearchTable(rows, wave);
            boolean[] hasWindow = new boolean[blocks.size()];
            String[] why = new String[1];
            for (long[] b : blocks) {
                if (cueFailed.containsKey(b[0])) continue;
                // Exclude identical relative times on both sides of the randomized pair.
                long[] partner = blocks.get((int) b[0] ^ 1);
                List<long[]> zones = new ArrayList<>();
                for (long c : catches) {
                    long z0 = c - NEAR_BEFORE_MS, z1 = c + NEAR_AFTER_MS;
                    if (z1 > b[2] && z0 < b[3])
                        zones.add(new long[]{Math.max(b[2], z0), Math.min(b[3], z1)});
                    if (!cueFailed.containsKey(partner[0]) && z1 > partner[2] && z0 < partner[3]) {
                        long rel0 = Math.max(0L, z0 - partner[2]);
                        long rel1 = Math.min(partner[3] - partner[2], z1 - partner[2]);
                        zones.add(new long[]{Math.min(b[3], b[2] + rel0), Math.min(b[3], b[2] + rel1)});
                    }
                }
                zones.sort((a, z) -> Long.compare(a[0], z[0]));
                // The cursor merges touching and overlapping zones before emitting each free piece.
                long freeFrom = b[2] + SETTLE_MS, cursor = freeFrom, placed = 0L;
                List<long[]> pieces = new ArrayList<>();
                for (long[] zone : zones) {
                    if (zone[0] > cursor) pieces.add(new long[]{cursor, zone[0]});
                    cursor = Math.max(cursor, zone[1]);
                }
                if (cursor < b[3]) pieces.add(new long[]{cursor, b[3]});
                for (long[] piece : pieces) {
                    for (long t = piece[0]; t + WINDOW_MS <= piece[1]; t += WINDOW_MS) {
                        placed++;
                        Map<String, Object> features = table.window(t, t + WINDOW_MS, why);
                        if (features == null) count(leftOut, why[0], 1L);
                        else {
                            hasWindow[(int) b[0]] = true;
                            windows.add(Json.of("block", b[0], "pair", b[0] / 2, "condition", condition(b),
                                "t0", t / 1000.0, "features", features));
                        }
                    }
                }
                count(leftOut, "near_a_press", Math.max(0L, Math.floorDiv(b[3] - freeFrom, WINDOW_MS) - placed));
            }
            // Each validated pair has opposite instructions. Its eligibility must survive either label flip.
            int before = windows.size();
            windows.removeIf(w -> !hasWindow[Json.integer(w, "block", 0) ^ 1]);
            if (before > windows.size()) count(leftOut, "unpaired_stretch", before - windows.size());
            for (int i = 0; i < catches.size(); i++) {
                long c = catches.get(i);
                long[] b = blockOf(blocks, c);
                if (b == null || b[1] != 1L) continue;
                // Reject overlapping press intervals, including two presses at the same instant.
                boolean another = false;
                for (int j = 0; j < catches.size(); j++) {
                    long o = catches.get(j);
                    another |= j != i && Math.abs(o - c) < NEAR_BEFORE_MS + NEAR_AFTER_MS;
                }
                if (cueFailed.containsKey(b[0])) { count(pairDrops, "cue_not_dispatched", 1L); continue; }
                if (c + LOST_FROM < b[2] + SETTLE_MS || c + HELD_TO > b[3]) { count(pairDrops, "too_close_to_the_edge_of_a_stretch", 1L); continue; }
                if (another) { count(pairDrops, "another_press_close", 1L); continue; }
                Map<String, Object> lost = table.window(c + LOST_FROM, c + LOST_TO, why), held = table.window(c + HELD_FROM, c + HELD_TO, why);
                if (lost == null || held == null) count(pairDrops, "signal_not_clean", 1L);
                else pairs.add(Json.of("catch_ms", c, "lost", lost, "held", held));
            }
        }

        List<Object> stretches = new ArrayList<>();
        Map<String, Object> noCue = new LinkedHashMap<>();
        for (long[] b : blocks) {
            stretches.add(Json.of("index", b[0], "condition", condition(b), "start_ms", b[2], "end_ms", b[3]));
            if (cueFailed.containsKey(b[0])) noCue.put(String.valueOf(b[0]), cueFailed.get(b[0]));
        }
        String name = jsonl.getName().substring(0, jsonl.getName().length() - 6);
        return Json.of("id", rec.sessionId(name), "name", name,
            "kind", "B".equals(plan.get("kind")) ? "B" : "A", "body_place", Json.str(plan, "body_place", ""),
            "fault", fault, "clean_percent", cleanPercent, "blocks", stretches, "cue_not_dispatched", noCue,
            "catches", catches, "catches_in", catchesIn, "windows", windows, "pairs", pairs,
            "left_out", leftOut, "pair_drops", pairDrops);
    }

    /** HistoryPane 1262-1293. Seconds are identified by their end time, catches by their instant. */
    static int cleanInBlocks(List<Recording.Row> rows, List<Map<String,Object>> blocks, String condition) {
        int clean = 0, total = 0, i = 0;
        for (Recording.Row row : rows) {
            while (i < blocks.size() && row.elapsedMs > Json.lng(blocks.get(i), "end_ms", 0)) i++;
            if (i == blocks.size()) break;
            Map<String,Object> block = blocks.get(i);
            if (row.elapsedMs <= Json.lng(block, "start_ms", 0) || !condition.equals(block.get("condition"))) continue;
            total++;
            if (row.clean) clean++;
        }
        return total == 0 ? -1 : Math.round(100f * clean / total);
    }

    private static String condition(long[] block) { return block[1] == 1L ? "effort" : "usual"; }

    private static long[] blockOf(List<long[]> blocks, long t) {
        for (long[] b : blocks) if (b[2] <= t && t < b[3]) return b;
        return null;
    }

    private static void count(Map<String, Object> counts, String key, long more) {
        counts.put(key, (counts.containsKey(key) ? (Long) counts.get(key) : 0L) + more);
    }

    /** A whole number as it stands in the file, or null (a missing key, a fraction, a text). */
    private static Long whole(Map<String, Object> d, String key) {
        Object v = d.get(key);
        return v instanceof Long || v instanceof Integer ? (Long) ((Number) v).longValue() : null;
    }

    // ---- one 10-second window ----

    /** The signals of the window, or null with the reason in why[0] when its signal is not clean. */
    private Map<String, Object> window(long start, long end, String[] why) {
        // Only whole rows may supply contact, samples or burst credit to this window.
        List<Recording.Row> contained = new ArrayList<>(), judged = new ArrayList<>();
        for (Recording.Row b : rows) {
            long from = b.elapsedMs - b.durationMs;
            if (from < start || b.elapsedMs > end) continue;
            Recording.Row copy = new Recording.Row();
            copy.elapsedMs = b.elapsedMs;
            copy.durationMs = b.durationMs;
            copy.rawCount = b.rawCount;
            boolean freshContact = b.qualityAgeMs >= 0L ? b.elapsedMs - b.qualityAgeMs >= start : b.hasChipSummary;
            copy.contactOk = b.contactOk && freshContact && b.durationMs > 0L && b.durationMs <= 2500L;
            contained.add(b);
            judged.add(copy);
        }
        Windows.markClean(judged);

        long contactMs = 0L, validMs = 0L, samples = 0L, prevUntil = NONE, prevRawEnd = NONE;
        boolean waveMissing = false, chip = false;
        List<Recording.Row> inside = new ArrayList<>();
        List<List<long[]>> runs = new ArrayList<>();              // contiguous spans {first sample, count}
        for (int i = 0; i < contained.size(); i++) {
            Recording.Row b = contained.get(i), local = judged.get(i);
            if (!local.contactOk) { prevUntil = prevRawEnd = NONE; continue; }
            contactMs += b.durationMs;
            if (!local.clean) { prevUntil = prevRawEnd = NONE; continue; }
            validMs += b.durationMs;
            inside.add(b);
            chip |= b.hasChipSummary;
            int count = b.rawCount;
            samples += count;
            long offset = b.rawOffset, from = b.elapsedMs - b.durationMs;
            if (wave == null || offset < 0L || offset + count > wave.length) {
                waveMissing = true;
                prevUntil = prevRawEnd = NONE;
            } else {
                if (prevUntil == NONE || offset != prevRawEnd || Math.abs(from - prevUntil) > Spectrum.MAX_CONTIGUOUS_GAP_MS)
                    runs.add(new ArrayList<>());
                runs.get(runs.size() - 1).add(new long[]{offset, count});
                prevUntil = b.elapsedMs;
                prevRawEnd = offset + count;
            }
        }
        why[0] = contactMs < 8000L ? "insufficient_contact"
            : validMs < 8000L || samples < 3800L || !chip ? "insufficient_raw_density"
            : waveMissing ? "missing_or_truncated_raw16" : null;
        if (why[0] != null) return null;
        List<double[]> pieces = new ArrayList<>();
        for (List<long[]> run : runs) {
            int length = 0, at = 0;
            for (long[] span : run) length += (int) span[1];
            if (length < SLICE) continue;
            double[] piece = new double[length];
            for (long[] span : run) {
                System.arraycopy(wave, (int) span[0], piece, at, (int) span[1]);
                at += (int) span[1];
            }
            pieces.add(piece);
        }
        if (pieces.isEmpty()) {       // no two seconds of waveform in a row
            why[0] = "insufficient_raw_density";
            return null;
        }

        Map<String, Object> out = new LinkedHashMap<>();
        if (!spectrum(pieces, out)) {
            why[0] = "flat_waveform";
            return null;
        }
        waveformStats(pieces, out);
        List<Double> pitches = new ArrayList<>(), rolls = new ArrayList<>(), yaws = new ArrayList<>();
        long grinds = 0L, grinding = 0L;
        double motion = 0.0, carried = 0.0;      // added up as Python's sum() adds: what a step loses is carried along
        int motions = 0;
        boolean seenGravity = false;
        for (Recording.Row b : inside) {
            boolean freshGrav = b.gravityFrames > 0
                || (b.gravityFrames < 0 && (!Double.isNaN(b.pitchDeg) || !Double.isNaN(b.headMotion)));
            if (freshGrav) {
                if (Double.isFinite(b.pitchDeg)) pitches.add(b.pitchDeg);
                if (Double.isFinite(b.rollDeg)) rolls.add(b.rollDeg);
                if (Double.isFinite(b.yawDeg)) yaws.add(b.yawDeg);
                // The first frame can measure a change from a position before the window.
                if (seenGravity && Double.isFinite(b.headMotion)) {
                    double sum = motion + b.headMotion;
                    carried += Math.abs(motion) >= Math.abs(b.headMotion) ? (motion - sum) + b.headMotion : (b.headMotion - sum) + motion;
                    motion = sum;
                    motions++;
                }
                seenGravity = true;
            }
            boolean freshGrind = (b.grindCount >= 0 ? b.grindCount > 0 : b.hasChipSummary)
                && (b.grindAgeMs < 0L || b.elapsedMs - b.grindAgeMs >= start);
            if (freshGrind && b.grind >= 0) {
                grinds++;
                if (b.grind >= 1) grinding++;
            }
        }
        if (grinds > 0L) out.put("grind_frac", round((double) grinding / grinds, 4));
        if (motions > 0) out.put("head_motion_mean", round((motion + carried) / motions, 4));
        if (pitches.size() >= 3) out.put("head_pitch_std", round(spread(pitches), 3));
        if (yaws.size() >= 3) {
            // The yaw wraps at 180 degrees: follow it step by step before measuring how far it spread.
            List<Double> path = new ArrayList<>();
            path.add(yaws.get(0));
            for (int i = 1; i < yaws.size(); i++) {
                double step = (yaws.get(i) - yaws.get(i - 1) + 180.0) % 360.0;
                path.add(path.get(i - 1) + (step < 0.0 ? step + 360.0 : step) - 180.0);
            }
            out.put("head_yaw_std", round(spread(path), 3));
        }
        if (rolls.size() >= 3) out.put("head_roll_std", round(spread(rolls), 3));
        return out;
    }

    /** Restart the blink detector at each gap. Only complete seconds contribute to the two medians. */
    private static void waveformStats(List<double[]> pieces, Map<String, Object> out) {
        List<Double> rms = new ArrayList<>(), emg = new ArrayList<>();
        long pieceSamples = 0L, pieceBlinks = 0L;
        final int chunk = (int) Spectrum.FS;
        for (double[] piece : pieces) {
            pieceSamples += piece.length;
            SecondStats detector = new SecondStats();
            for (double v : piece) detector.raw((int) Math.round(v));
            pieceBlinks += detector.close(0L, 1000L, true).blinks;

            for (int off = 0; off + chunk <= piece.length; off += chunk) {
                double sumSq = 0.0, sumAbsDiff = 0.0;
                for (int i = off; i < off + chunk; i++) {
                    sumSq += piece[i] * piece[i];
                    if (i > off) sumAbsDiff += Math.abs(piece[i] - piece[i - 1]);
                }
                rms.add(Math.sqrt(sumSq / chunk));
                emg.add(sumAbsDiff / (chunk - 1));
            }
        }
        double pieceMs = pieceSamples * 1000.0 / Spectrum.FS;
        int events = countSwings(pieces);
        if (events >= 0) out.put("slow_events_10s", round(events * 10000.0 / pieceMs, 3));
        out.put("blinks_10s", round(pieceBlinks * 10000.0 / pieceMs, 3));
        out.put("raw_rms", round(Spectrum.median(rms, 0.0), 4));
        out.put("emg_proxy", round(Spectrum.median(emg, 0.0), 4));
    }

    private static double spread(List<Double> values) {
        double mean = 0.0, squares = 0.0;
        for (double v : values) mean += v;
        mean /= values.size();
        for (double v : values) squares += (v - mean) * (v - mean);
        return Math.sqrt(squares / values.size());
    }

    /** Rounded as the first app's Python rounds: on the number's exact value, a half to the even digit. */
    static double round(double v, int digits) {
        return new BigDecimal(v).setScale(digits, RoundingMode.HALF_EVEN).doubleValue();
    }

    // ---- the plain spectrum ----

    /** Welch's spectrum of the pieces (1024-sample Hann slices, half overlapping, never across two pieces) and what is read off it. */
    private static boolean spectrum(List<double[]> pieces, Map<String, Object> out) {
        int total = 0, at = 0;
        for (double[] piece : pieces) total += piece.length;
        double[] x = new double[total];
        for (double[] piece : pieces) {
            System.arraycopy(piece, 0, x, at, piece.length);
            at += piece.length;
        }
        double mean = 0.0;
        for (double v : x) mean += v;
        mean /= total;
        for (int i = 0; i < total; i++) x[i] -= mean;

        double[] window = Spectrum.hann(), psd = new double[SLICE / 2 + 1], one = new double[SLICE / 2 + 1], re = new double[SLICE], im = new double[SLICE];
        int slices = 0, pieceStart = 0;
        for (double[] piece : pieces) {
            for (int start = pieceStart; start + SLICE <= pieceStart + piece.length; start += SLICE / 2) {
                Spectrum.power(x, start, window, re, im, one);
                for (int k = 0; k < psd.length; k++) psd[k] += one[k];
                slices++;
            }
            pieceStart += piece.length;
        }
        for (int k = 0; k < psd.length; k++) psd[k] /= slices;

        // Bin k is at k/2 Hz. The mains hum and its double are left out everywhere.
        double eeg = 0.0, muscle = 0.0, peak = -1.0, peakHz = 0.0;
        double[] share = new double[BANDS.length];
        for (int k = 0; k < psd.length; k++) {
            double hz = k * 0.5;
            if (hz >= 7.5 && hz <= 13.5 && psd[k] > peak) {
                peak = psd[k];
                peakHz = hz;
            }
            if (Spectrum.notched(hz)) continue;
            if (hz >= 1.0 && hz <= 45.0) eeg += psd[k];
            if (hz >= 52.0 && hz <= 98.0) muscle += psd[k];
            for (int b = 0; b < BANDS.length; b++) if (hz >= BAND_FROM[b] && (b == BANDS.length - 1 ? hz <= BAND_FROM[b + 1] : hz < BAND_FROM[b + 1])) share[b] += psd[k];
        }
        if (eeg <= 1e-12) return false;                             // a flat line has no spectrum
        double[] shown = new double[BANDS.length];
        for (int b = 0; b < BANDS.length; b++) {
            share[b] /= eeg;
            shown[b] = round(share[b], 6);
        }
        double theta = share[1], alpha = share[2] + share[3], beta = share[4] + share[5];
        out.put("raw_rel_delta", shown[0]);
        // Shares of the 4-45 Hz power: the 1-4 Hz band of a forehead electrode is mostly the eyes.
        if (shown[0] < 0.999) for (int b = 1; b < BANDS.length; b++) out.put("rhythm_" + BANDS[b], round(shown[b] / (1.0 - shown[0]), 6));
        out.put("raw_emg_ratio", round(muscle / (eeg + 1e-9), 6));
        out.put("raw_alpha_theta", round((alpha + 1e-6) / (theta + 1e-6), 4));
        out.put("raw_beta_alpha", round((beta + 1e-6) / (alpha + 1e-6), 4));
        out.put("raw_engagement", round(beta / (alpha + theta + 1e-6), 4));
        out.put("raw_iaf_hz", round(peakHz, 2));

        // The share of samples far from the middle, when the signal is not almost flat.
        double middle = median(x.clone());
        double[] away = new double[total];
        for (int i = 0; i < total; i++) away[i] = Math.abs(x[i] - middle);
        double spread = median(away.clone()) * 1.4826;
        if (spread > 1.0) {
            int far = 0;
            for (double a : away) if (a > 4.5 * spread) far++;
            out.put("raw_artifact_frac", round((double) far / total, 5));
        }
        return true;
    }

    /** The middle value; the array is sorted in place. */
    private static double median(double[] values) {
        Arrays.sort(values);
        int mid = values.length / 2;
        return values.length % 2 == 1 ? values[mid] : (values[mid - 1] + values[mid]) / 2.0;
    }

    /** One threshold per window. Filtering and peak merging stop at each gap. */
    private static int countSwings(List<double[]> pieces) {
        int total = 0;
        for (double[] piece : pieces) total += piece.length;
        if (total < 4 * 512) return -1;

        List<double[]> slowPieces = new ArrayList<>(pieces.size());
        double[] all = new double[total];
        int at = 0;
        for (double[] piece : pieces) {
            // Subtract the 1 s drift from the 0.1 s mean, mirroring only within this piece.
            double[] slow = movingMean(piece, 51), drift = movingMean(piece, 512);
            for (int i = 0; i < slow.length; i++) slow[i] -= drift[i];
            slowPieces.add(slow);
            System.arraycopy(slow, 0, all, at, slow.length);
            at += slow.length;
        }
        double middle = median(all.clone());
        at = 0;
        for (double[] slow : slowPieces) {
            for (int i = 0; i < slow.length; i++) all[at++] = slow[i] = Math.abs(slow[i] - middle);
        }
        double spread = median(all) * 1.4826;
        if (spread < 1e-6) return 0;
        double limit = SWING_LIMIT * spread;
        // Merge runs less than 0.3 s apart, then require a span of at least 30 ms.
        final int shortest = 15, gap = 153;
        int found = 0;
        for (double[] slow : slowPieces) {
            int start = -1, end = -1;
            for (int i = 0; i < slow.length; i++) {
                if (slow[i] <= limit) continue;
                if (start < 0 || i - end >= gap) {
                    if (end - start >= shortest) found++;
                    start = i;
                }
                end = i + 1;
            }
            if (end - start >= shortest) found++;
        }
        return found;
    }

    /** The mean over n samples centred on each sample; past the two ends the signal is mirrored. */
    private static double[] movingMean(double[] x, int n) {
        int left = n / 2, length = x.length;
        double[] total = new double[length + n];
        for (int k = 0; k < length + n - 1; k++) {
            int i = k - left;
            double v = i < 0 ? x[-i] : i < length ? x[i] : x[2 * length - 2 - i];
            total[k + 1] = total[k] + v;
        }
        double[] out = new double[length];
        for (int i = 0; i < length; i++) out[i] = (total[i + n] - total[i]) / n;
        return out;
    }
}
