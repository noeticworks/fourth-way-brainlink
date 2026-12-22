package gr.fourthway.brainlink2;

import java.io.File;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;

/** InsightsPane 75-105, 193-205. Only aggregation happens here; the core reads and measures each recording. */
final class Insights {
    static final class Data {
        int exCount, dayCount, resA, resB;
        long totalCleanSec;
        final Map<String, BucketSignature> sigs = new LinkedHashMap<>();
        final Map<String, ActivityProfile> activities = new LinkedHashMap<>();
    }

    static final class ActivityProfile {
        final long totalMs;
        final double meanAlphaTheta, meanBetaAlpha, meanEmgRatio, meanAttention, meanMeditation;

        ActivityProfile(List<Summary.Activity> chapters) {
            long ms = 0;
            for (Summary.Activity a : chapters) ms += a.durationMs;
            totalMs = ms;
            meanAlphaTheta = mean(chapters, a -> a.meanAlphaTheta, true);
            meanBetaAlpha = mean(chapters, a -> a.meanBetaAlpha, true);
            meanEmgRatio = mean(chapters, a -> a.meanEmgRatio, false);
            meanAttention = mean(chapters, a -> a.meanAttention, false);
            meanMeditation = mean(chapters, a -> a.meanMeditation, false);
        }

        private static double mean(List<Summary.Activity> chapters, ToDoubleFunction<Summary.Activity> metric, boolean clean) {
            double sum = 0;
            long count = 0;
            for (Summary.Activity a : chapters) {
                double value = metric.applyAsDouble(a);
                if (Double.isNaN(value)) continue;
                int weight = clean ? a.cleanWindows : a.totalWindows;
                sum += value * weight;
                count += weight;
            }
            return count > 0 ? sum / count : Double.NaN;
        }
    }

    /** SessionAnalyzer 1297-1348: one median per measurement across all marked windows, rounded only at the end. */
    static final class BucketSignature {
        final String bucket;
        final int windows, sessions;
        final List<String> dayStates;
        final double medDThetaDb, medDLowAlphaDb, medDHighAlphaDb, medDAlphaDb, medDLowBetaDb, medDHighBetaDb, medDBetaDb;
        final double medIafHz, medSlope, medDSlope, medJump, medEyes10s, medEmgRatio;

        BucketSignature(String key, List<Windows.Window> samples, int sessions, Set<String> days) {
            bucket = key;
            windows = samples.size();
            this.sessions = sessions;
            dayStates = new ArrayList<>(days);
            medDThetaDb = median(samples, w -> w.dThetaDb, 2);
            medDLowAlphaDb = median(samples, w -> w.dLowAlphaDb, 2);
            medDHighAlphaDb = median(samples, w -> w.dHighAlphaDb, 2);
            medDAlphaDb = median(samples, w -> w.dAlphaDb, 2);
            medDLowBetaDb = median(samples, w -> w.dLowBetaDb, 2);
            medDHighBetaDb = median(samples, w -> w.dHighBetaDb, 2);
            medDBetaDb = median(samples, w -> w.dBetaDb, 2);
            medIafHz = median(samples, w -> w.iafHz, 2);
            medSlope = median(samples, w -> w.aperiodicSlope, 3);
            medDSlope = median(samples, w -> w.dSlope, 3);
            medJump = median(samples, w -> w.spectralJump, 3);
            medEyes10s = median(samples, w -> w.slowEvents10s, 1);
            medEmgRatio = median(samples, w -> w.emgRatio, 3);
        }

        Map<String, Object> toJson() {
            return Json.of(
                "bucket", bucket, "label", Review.overallLabel(bucket),
                "clean_windows_10s", windows, "sessions", sessions,
                "day_states", dayStates,
                "med_d_theta_db", Json.num(medDThetaDb),
                "med_d_low_alpha_db", Json.num(medDLowAlphaDb), "med_d_high_alpha_db", Json.num(medDHighAlphaDb),
                "med_d_alpha_db", Json.num(medDAlphaDb),
                "med_d_low_beta_db", Json.num(medDLowBetaDb), "med_d_high_beta_db", Json.num(medDHighBetaDb),
                "med_d_beta_db", Json.num(medDBetaDb),
                "med_iaf_hz", Json.num(medIafHz),
                "med_aperiodic_slope", Json.num(medSlope), "med_d_slope", Json.num(medDSlope),
                "med_spectral_jump", Json.num(medJump),
                "med_eyes_per_10s", Json.num(medEyes10s),
                "med_emg_ratio", Json.num(medEmgRatio)
            );
        }

        static double median(List<Windows.Window> samples, ToDoubleFunction<Windows.Window> metric, int digits) {
            List<Double> values = new ArrayList<>(samples.size());
            for (Windows.Window w : samples) {
                double value = metric.applyAsDouble(w);
                if (!Double.isNaN(value)) values.add(value);
            }
            return values.isEmpty() ? Double.NaN : Spectrum.round(Spectrum.median(values, Double.NaN), digits);
        }
    }

    private static final class Bucket {
        final List<Windows.Window> windows = new ArrayList<>();
        final Set<String> days = new LinkedHashSet<>();
        int sessions;
    }

    /** First marked segment at the midpoint wins, including either endpoint (SessionAnalyzer 1357-1399). */
    private static void accumulate(Summary s, Review review, Map<String, Bucket> buckets) {
        Set<Bucket> seen = new HashSet<>();
        for (Windows.Window w : s.windows) {
            if (Windows.NO_SIGNAL.equals(w.state) || Windows.NOISY.equals(w.state) || Windows.UNAVAILABLE.equals(w.state)) continue;
            Bucket bucket = buckets.get(bucketAt(review, (w.startMs + w.endMs) / 2));
            if (bucket != null) { bucket.windows.add(w); seen.add(bucket); }
        }
        String day = Review.pick(review, review.dayState, s.dayState);
        for (Bucket bucket : seen) {
            bucket.sessions++;
            if (!day.isEmpty()) bucket.days.add(day);
        }
    }

    static String bucketAt(Review review, long mid) {
        if (review != null) for (Review.Segment seg : review.segments)
            if (!seg.state.isEmpty() && mid >= seg.startMs && mid <= seg.endMs) return Review.normalizeBucket(seg.state);
        return "";
    }

    private static Map<String, Bucket> buckets() {
        Map<String, Bucket> result = new LinkedHashMap<>();
        for (String key : Review.BUCKETS) result.put(key, new Bucket());
        return result;
    }

    static Map<String,Object> currentBuckets(Summary s, Review review) {
        Map<String,Object> result = new LinkedHashMap<>();
        if (review == null) return result;
        Map<String,Bucket> buckets = buckets();
        accumulate(s,review,buckets);
        buckets.forEach((key,b) -> {
            if (!b.windows.isEmpty()) result.put(key,new BucketSignature(key,b.windows,b.sessions,b.days).toJson());
        });
        return result;
    }

    static String fingerprint(List<File> files, File running) {
        List<File> inputs = new ArrayList<>();
        File activeWave = running == null ? null : Review.companion(running, ".raw16");
        for (File f : files) {
            if (f == null || f.equals(running) || f.equals(activeWave)) continue;
            String name = f.getName();
            if ((name.endsWith(".jsonl") || name.endsWith(".review.json") || name.endsWith(".raw16")) && f.isFile()) inputs.add(f);
        }
        inputs.sort(Comparator.comparing(File::getName));
        StringBuilder key = new StringBuilder();
        for (File f : inputs)
            key.append(f.getName()).append(':').append(f.length()).append(':').append(f.lastModified()).append('\n');
        return key.append("running=").append(running == null ? "" : running.getName()).toString();
    }

    static Data compute(List<File> files, File runningFile, BooleanSupplier stillWanted) {
        return scan(files, runningFile, stillWanted, true, null);
    }

    static Map<String, BucketSignature> computeBucketSignatures(List<File> files, BooleanSupplier stillWanted) {
        return computeBucketSignatures(files, stillWanted, null);
    }

    /** The full analyses it had to make are put in kept, for a caller that needs the same files next. */
    static Map<String, BucketSignature> computeBucketSignatures(List<File> files, BooleanSupplier stillWanted, Map<File, Summary> kept) {
        Data d = scan(files, null, stillWanted, false, kept);
        return d == null ? null : d.sigs;
    }

    private static boolean cancelled(BooleanSupplier wanted) { return wanted != null && !wanted.getAsBoolean(); }

    /** Keep only the totals of a candidate while an older, complete copy could still replace it. */
    private static final class SessionTotals {
        boolean complete, day;
        int cleanSec;
        String researchKind;
        List<Summary.Activity> activities;
    }

    /** One read of each log and at most one full analysis per file, even for a day with marked periods. */
    private static Data scan(List<File> files, File running, BooleanSupplier wanted, boolean totals, Map<File, Summary> kept) {
        if (cancelled(wanted)) return null;
        Data d = new Data();
        Map<String, Bucket> buckets = buckets();
        Map<String, List<Summary.Activity>> chapters = new LinkedHashMap<>();
        List<File> history = new ArrayList<>();
        if (files != null) for (File f : files) {
            if (f != null && !f.equals(running) && f.getName().endsWith(".jsonl") && f.getName().length() > 6) history.add(f);
        }
        history.sort(Comparator.comparing(File::getName).reversed()); // PracticeLog.history 515-524
        Map<String, SessionTotals> winners = new LinkedHashMap<>();
        int used = 0, tried = 0, completeDays = 0;
        for (File f : history) {
            if (cancelled(wanted)) return null;
            boolean signature = used < 14 && tried < 30;
            if (!signature && !totals) break;
            String id;
            SessionTotals candidate = new SessionTotals();
            Review review;
            Summary s;
            boolean marked;
            try {
                if (!f.isFile()) continue;
                int failures = Recording.readFailures();
                Recording rec = Recording.read(f);
                if (rec.parseError) continue;
                String name = f.getName();
                id = rec.sessionId(name.substring(0, name.length() - 6));
                SessionTotals previous = winners.get(id);
                if (previous != null && previous.complete) continue;
                candidate.complete = rec.endedWithIntactWave(f);
                if (!candidate.complete && (previous != null || !totals)) continue;
                candidate.day = "day_monitor".equals(rec.category);
                boolean profile = totals && candidate.day && completeDays < 10;
                review = signature && candidate.complete ? Review.load(f) : null;
                marked = review != null && review.hasMarkedSegments();
                if (cancelled(wanted)) return null;
                s = profile || marked ? Summary.of(f, rec) : null;
                if (totals) {
                    candidate.cleanSec = Summary.waveformCleanSeconds(rec.rows);
                    if (profile) candidate.activities = s.activitySummaries;
                    if (ResearchTable.usable(ResearchTable.read(f, rec, true)))
                        candidate.researchKind = Json.str(rec.research, "kind", "A");
                }
                if (Recording.readFailures() != failures) continue;
                if (kept != null && s != null) kept.put(f, s);
            } catch (RuntimeException unreadable) {
                continue;
            }
            if (cancelled(wanted)) return null;
            // Reinsert at the winning filename's position. Only complete winners can contribute marks.
            winners.remove(id);
            winners.put(id, candidate);
            if (candidate.day && candidate.complete) completeDays++;
            if (marked) {
                tried++;  // whole, marked files spend one of the 30 analyses even if their signal fails
                if (s.complete && !s.truncatedOrMalformed && s.durationMs >= 20000 && s.cleanPercent >= 40
                    && !"session_self".equals(s.baselineSource) && !candidate.day) {
                    accumulate(s, review, buckets);
                    used++;
                }
            }
        }
        if (totals) for (SessionTotals winner : winners.values()) {
            if (winner.day) d.dayCount++; else d.exCount++;
            d.totalCleanSec += winner.cleanSec;
            if ("B".equals(winner.researchKind)) d.resB++; else if (winner.researchKind != null) d.resA++;
            if (winner.activities != null && d.dayCount <= 10) for (Summary.Activity a : winner.activities)
                chapters.computeIfAbsent(Texts.activityKey(a.label), k -> new ArrayList<>()).add(a);
        }
        for (Map.Entry<String, Bucket> entry : buckets.entrySet()) {
            if (cancelled(wanted)) return null;
            Bucket b = entry.getValue();
            d.sigs.put(entry.getKey(), new BucketSignature(entry.getKey(), b.windows, b.sessions, b.days));
        }
        for (Map.Entry<String, List<Summary.Activity>> entry : chapters.entrySet())
            d.activities.put(entry.getKey(), new ActivityProfile(entry.getValue()));
        return cancelled(wanted) ? null : d;
    }
}
