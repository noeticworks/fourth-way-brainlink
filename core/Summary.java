package gr.fourthway.brainlink2;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Every number of one recording. The only way to get them is {@link #of(File)}, on the phone and
 * on the PC alike. The result depends on the recording's two files and on nothing else.
 *
 * The rules and the field names are the first app's (SessionAnalyzer.Report), number for number.
 */
final class Summary {
    /** A reference made longer than this before the start was a saved one, not this recording's own. */
    static final long OWN_REFERENCE_MAX_AGE_MS = 10L * 60_000L;

    /** A run of neighbouring windows with the same state. */
    static final class Phase {
        long startMs;
        long endMs;
        String state;
        double meanDAlphaDb = Double.NaN;
        double meanDLowAlphaDb = Double.NaN;
        double meanDHighAlphaDb = Double.NaN;
        double meanDThetaDb = Double.NaN;
        double meanDLowBetaDb = Double.NaN;
        double meanDHighBetaDb = Double.NaN;
        double meanAlphaTheta = Double.NaN;
        double meanBetaAlpha = Double.NaN;
        double meanSlowEvents = Double.NaN;
        double meanEmgRatio = Double.NaN;
        double meanHeadMotion = Double.NaN;
        double meanAttention = Double.NaN;
        double meanMeditation = Double.NaN;
        double meanNoiseFrac;
    }

    /** The windows of one activity of a day recording. */
    static final class Activity {
        String label;
        long durationMs;
        int totalWindows;
        int cleanWindows;
        double meanDThetaDb = Double.NaN;
        double meanDLowAlphaDb = Double.NaN;
        double meanDHighAlphaDb = Double.NaN;
        double meanDLowBetaDb = Double.NaN;
        double meanDHighBetaDb = Double.NaN;
        double meanAlphaTheta = Double.NaN;
        double meanBetaAlpha = Double.NaN;
        double meanEmgRatio = Double.NaN;
        double meanSlowEvents = Double.NaN;
        double meanHeadMotion = Double.NaN;
        double meanAttention = Double.NaN;
        double meanMeditation = Double.NaN;
    }

    String title = "";
    String category = "";
    String eyes = "unknown";
    String posture = "unknown";
    String dayState = "";
    String baselineTask = "quiet";
    String baselineMode = "";             // "" (older file) | pre_session | saved | none
    String deviceKind = "brainlink_pro";
    long durationMs;
    long wallUnixMs;
    String baselineSource = "session_self"; // pre_session | saved_context | session_self
    Reference baselineUsed;
    /** A saved reference taken with other eyes, posture or task than this recording. */
    boolean baselineOtherConditions;
    /** A saved reference that was measured after this recording started. */
    boolean baselineRetrospective;
    /** Time between the making of a saved reference and the start, in ms; -1 when unknown or the recording's own. */
    long baselineAgeMs = -1;

    double contactPercent;
    double capturedPercent;
    double analyzedCleanPercent;
    long contactMs;
    long capturedMs;
    long analyzedCleanMs;
    long analyzedIntervalMs;
    int qualifying2sSpectra;
    boolean complete = true;
    boolean truncatedOrMalformed;
    int malformedLineNumber = -1;
    String completenessIssue = "";
    boolean hasMotionMeasurement;
    boolean hasEmgMeasurement;
    boolean hasPitchMeasurement;
    boolean hasRawWaveform;

    double signalPercent;
    double cleanPercent;
    double noisyPercent;
    double unavailablePercent;
    double settledPercent;
    double activePercent;
    double drowsyPercent;
    long settledMs;
    long activeMs;
    long longestSettledMs;
    long drowsyMs;
    int drowsyWindows;
    long unavailableMs;
    double medianIafHz = Double.NaN;
    double medianAlphaTheta = Double.NaN;
    double medianBetaAlpha = Double.NaN;
    double medianEntropy = Double.NaN;
    double medianAperiodicSlope = Double.NaN;
    double meanThetaShare = Double.NaN;
    double meanLowAlphaShare = Double.NaN;
    double meanHighAlphaShare = Double.NaN;
    double meanLowBetaShare = Double.NaN;
    double meanHighBetaShare = Double.NaN;
    double meanLowGammaShare = Double.NaN;
    double meanDeltaShare = Double.NaN;
    double meanAttention = Double.NaN;
    double meanMeditation = Double.NaN;
    double meanAp = Double.NaN;
    double meanDAlphaDb = Double.NaN;
    double meanDLowAlphaDb = Double.NaN;
    double meanDHighAlphaDb = Double.NaN;
    double meanDThetaDb = Double.NaN;
    double meanDBetaDb = Double.NaN;
    double meanDLowBetaDb = Double.NaN;
    double meanDHighBetaDb = Double.NaN;
    double meanDSlope = Double.NaN;
    double meanSpectralJump = Double.NaN;
    double meanEmgRatio = Double.NaN;
    double meanHeadMotion = Double.NaN;
    double meanSlowEvents10s = Double.NaN;
    final List<Windows.Window> windows = new ArrayList<>();
    final List<Phase> phases = new ArrayList<>();
    final List<Activity> activitySummaries = new ArrayList<>();
    final List<Long> catches = new ArrayList<>();
    final List<Recording.Mark> activities = new ArrayList<>();
    long windowSizeMs = 10_000L;

    /** SessionAnalyzer 388-428. No-signal padding is omitted only when a tighter view is useful. */
    static int firstActiveWindowIndex(Summary s) {
        if (s == null || s.windows.isEmpty()) return -1;
        for (int i = 0; i < s.windows.size(); i++) if (!Windows.NO_SIGNAL.equals(s.windows.get(i).state)) return i;
        return 0;
    }

    static long[] activeSignalRange(Summary s) {
        if (s == null || s.durationMs <= 0) return new long[]{0, 0};
        long first = -1, last = -1;
        for (Windows.Window w : s.windows) {
            if (Windows.NO_SIGNAL.equals(w.state)) continue;
            if (first < 0) first = w.startMs;
            last = w.endMs;
        }
        if (first < 0 || last <= first) return new long[]{0, s.durationMs};
        long pad = Math.max(10_000L, s.windowSizeMs), start = Math.max(0, first - pad);
        return new long[]{start, Math.min(s.durationMs, Math.max(start + pad, last + pad))};
    }

    static boolean shouldOfferSignalZoom(Summary s) {
        if (s == null || s.durationMs <= 30_000 || s.windows.isEmpty()) return false;
        long[] range = activeSignalRange(s);
        return range[1] - range[0] < Math.round(s.durationMs * 0.72);
    }

    static int activityCleanPercent(Activity a) {
        return a.totalWindows > 0 ? Math.round(100f * a.cleanWindows / a.totalWindows) : 0;
    }

    /** The clean time in whole seconds, as PracticeLog 982 rounds it; a recording with any clean row has at least one. */
    static int waveformCleanSeconds(List<Recording.Row> rows) {
        Windows.markClean(rows);
        long ms = 0L;
        int count = 0;
        for (Recording.Row row : rows) if (row.clean) { count++; ms += Math.max(0L, row.durationMs); }
        return ms == 0L ? count : (int) Math.max(1L, Math.round(ms / 1000.0));
    }

    /** The clean share of the recording as the first app's History works it out, in whole percent. */
    static int waveformPercent(List<Recording.Row> rows) { return waveformPercent(rows, 0L); }

    static int waveformPercent(List<Recording.Row> rows, long durationMs) {
        if (rows.isEmpty()) return 0;
        Windows.markClean(rows);
        long totalMs = 0L, cleanMs = 0L, clean = 0L;
        for (Recording.Row b : rows) {
            totalMs += Math.max(0L, b.durationMs);
            if (b.clean) {
                clean++;
                cleanMs += Math.max(0L, b.durationMs);
            }
        }
        long totalS = rows.size(), cleanS = clean;
        long denomMs = Math.max(totalMs, Math.max(0L, durationMs));
        if (denomMs > 0L) {
            totalS = Math.max(1L, (long) Math.floor(denomMs / 1000.0 + 0.5));
            cleanS = Math.min(totalS, (long) Math.floor(cleanMs / 1000.0 + 0.5));
        }
        float share = (float) (100.0 * cleanS) / (float) totalS;      // in single precision, as on the phone
        return (int) Math.floor((double) share + 0.5);
    }

    static int waveformPercent(File file) throws IOException {
        int before = Recording.readFailures();
        Recording rec = Recording.read(file);
        if (before != Recording.readFailures()) throw new IOException("could not read waveform coverage");
        rec.rows.sort((a, b) -> Long.compare(a.elapsedMs, b.elapsedMs));
        return waveformPercent(rec.rows, rec.durationMs);
    }

    static Summary of(File jsonl) {
        return jsonl == null || !jsonl.isFile() ? new Summary() : of(jsonl, Recording.read(jsonl));
    }

    static Summary of(File jsonl, Recording rec) {
        Summary r = new Summary();
        r.title = rec.title;
        r.category = rec.category;
        r.eyes = rec.eyes;
        r.posture = rec.posture;
        r.dayState = rec.dayState;
        r.baselineTask = rec.baselineTask;
        r.baselineMode = rec.baselineMode;
        r.deviceKind = rec.deviceKind;
        r.durationMs = rec.durationMs;
        r.wallUnixMs = rec.wallUnixMs;
        r.catches.addAll(rec.catches);
        r.activities.addAll(rec.activities);
        r.analyzedIntervalMs = r.durationMs;
        r.truncatedOrMalformed = rec.parseError;
        r.malformedLineNumber = rec.parseErrorLine;

        Windows.markClean(rec.rows);
        long denomElapsedMs = r.durationMs;
        List<Double> openPitches = new ArrayList<>();
        for (Recording.Row b : rec.rows) {
            if (b.elapsedMs <= 35_000L && !Double.isNaN(b.pitchDeg)) openPitches.add(b.pitchDeg);
        }
        double openPitchRef = Spectrum.median(openPitches, Double.NaN);

        List<Spectrum> specs = new ArrayList<>();
        try (Recording.Wave wave = Recording.Wave.open(Recording.waveFile(jsonl))) {
            r.hasRawWaveform = wave != null && wave.totalSamples > 0L;
            r.completeness(rec, wave);

            long totalRowMs = 0L, sessionContactMs = 0L, sessionCapturedMs = 0L;
            for (Recording.Row b : rec.rows) {
                long bDur = Math.max(0L, b.durationMs);
                totalRowMs += bDur;
                if (b.contactOk) sessionContactMs += bDur;
                boolean rawOk = !rec.declaredRaw16 && !r.hasRawWaveform
                    ? b.clean
                    : (b.clean && wave != null && b.rawOffset >= 0 && b.rawCount > 0
                        && (long) b.rawOffset + b.rawCount <= wave.totalSamples);
                if (rawOk) sessionCapturedMs += bDur;
            }
            denomElapsedMs = Math.max(r.durationMs, totalRowMs);
            r.contactMs = Math.min(denomElapsedMs, sessionContactMs);
            r.capturedMs = Math.min(denomElapsedMs, sessionCapturedMs);
            r.contactPercent = denomElapsedMs > 0L ? Spectrum.round1(100.0 * r.contactMs / denomElapsedMs) : 0.0;
            r.capturedPercent = denomElapsedMs > 0L ? Spectrum.round1(100.0 * r.capturedMs / denomElapsedMs) : 0.0;

            if (rec.rows.isEmpty() || r.durationMs < 5000L) return r;

            // 10 s windows up to 15 minutes, 30 s up to an hour, 60 s beyond.
            r.windowSizeMs = r.durationMs <= 900_000L ? 10_000L : r.durationMs <= 3_600_000L ? 30_000L : 60_000L;
            specs = Windows.cut(rec, wave, r.windowSizeMs, openPitchRef, r.windows);
            for (Windows.Window w : r.windows) r.qualifying2sSpectra += w.qualifyingSubwindows;
        } catch (IOException closing) {
            // The waveform was read already; a failed close changes nothing.
        }
        if (r.windows.isEmpty()) return r;

        double minCleanGate = r.windowSizeMs > 10_000L ? 0.35 : 0.70;
        Reference ref = r.chooseReference(rec, minCleanGate);
        Windows.judge(r.windows, specs, ref, "day_monitor".equals(r.category), minCleanGate);
        Windows.smooth(r.windows);
        r.mergePhases();
        r.rollUp(!openPitches.isEmpty(), denomElapsedMs);
        return r;
    }

    private void completeness(Recording rec, Recording.Wave wave) {
        List<String> issues = rec.issues(wave);
        complete = issues.isEmpty();
        completenessIssue = String.join(",", issues);
    }

    /** The recording's own reference when it has one; otherwise the middle values of the recording itself. */
    private Reference chooseReference(Recording rec, double minCleanGate) {
        Reference own = rec.reference;
        Reference ref;
        if (own != null) {
            ref = own.hasSpectrum ? own : fillFromWindows(own, windows, minCleanGate);
            baselineSource = isOwnReference(own, rec.referenceOrigin, wallUnixMs) ? "pre_session" : "saved_context";
        } else {
            ref = fillFromWindows(new Reference(), windows, minCleanGate);
            baselineSource = "session_self";
        }
        baselineUsed = ref;
        if (own != null && "saved_context".equals(baselineSource)) {
            if (own.createdUnixMs > 0 && wallUnixMs > 0) {
                baselineRetrospective = own.createdUnixMs > wallUnixMs + 60_000L;
                baselineAgeMs = Math.abs(wallUnixMs - own.createdUnixMs);
            }
            baselineOtherConditions = differs(own.eyes, eyes) || differs(own.posture, posture) || rec.referenceTaskDiffers;
        }
        return ref;
    }

    /**
     * True when the reference in the file was measured just before the recording. Newer files say
     * so ("origin"); in older ones a reference made within the 10 minutes before the start counts.
     */
    static boolean isOwnReference(Reference b, String origin, long startWallMs) {
        if ("pre_session".equals(origin)) return true;
        if (origin != null && !origin.isEmpty()) return false;
        if (b == null || b.createdUnixMs <= 0 || startWallMs <= 0) return false;
        long age = startWallMs - b.createdUnixMs;
        return age >= -60_000L && age <= OWN_REFERENCE_MAX_AGE_MS;
    }

    private static boolean differs(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        if ("unknown".equals(a) || "unknown".equals(b)) return false;
        return !a.equals(b);
    }

    /** A reference whose spectrum is the middle values of the recording's own clean windows. */
    private static Reference fillFromWindows(Reference base, List<Windows.Window> wins, double minCleanGate) {
        Reference out = new Reference();
        out.createdUnixMs = base.createdUnixMs;
        out.eyes = base.eyes;
        out.posture = base.posture;
        out.cleanSeconds = base.cleanSeconds;
        out.emgMedian = base.emgMedian;
        out.motionMedian = base.motionMedian;
        out.alphaThetaMedian = base.alphaThetaMedian;
        out.betaAlphaMedian = base.betaAlphaMedian;
        out.entropyMedian = base.entropyMedian;

        // Windows that are at least 70% clean come first; the looser gate is used only when none is.
        boolean anyStrict = false;
        for (Windows.Window w : wins) {
            if (w.cleanFrac >= 0.70 && w.hasRawSpectrum) { anyStrict = true; break; }
        }
        double gate = anyStrict ? 0.70 : minCleanGate;

        List<Double> th = new ArrayList<>(), la = new ArrayList<>(), ha = new ArrayList<>(), al = new ArrayList<>();
        List<Double> lb = new ArrayList<>(), hb = new ArrayList<>(), be = new ArrayList<>(), at = new ArrayList<>();
        List<Double> emgR = new ArrayList<>(), emgP = new ArrayList<>(), iaf = new ArrayList<>();
        List<Double> del = new ArrayList<>(), slp = new ArrayList<>(), slow = new ArrayList<>();
        long cleanWinMs = 0L;
        for (Windows.Window w : wins) {
            if (w.cleanFrac < gate) continue;
            add(th, w.rhythmTheta);
            if (!Double.isNaN(w.rhythmTheta)) cleanWinMs += Math.max(0L, w.endMs - w.startMs);
            add(la, w.rhythmLowAlpha);
            add(ha, w.rhythmHighAlpha);
            add(al, w.alphaTotal);
            add(lb, w.rhythmLowBeta);
            add(hb, w.rhythmHighBeta);
            add(be, w.betaTotal);
            add(at, w.alphaTheta);
            add(emgR, w.emgRatio);
            add(emgP, w.emgProxy);
            add(iaf, w.iafHz);
            add(del, w.deltaShare);
            add(slp, w.aperiodicSlope);
            slow.add(w.slowEvents10s);
        }
        if (out.cleanSeconds <= 0 && cleanWinMs > 0L) out.cleanSeconds = (int) Math.max(1L, Math.round(cleanWinMs / 1000.0));
        if (!emgP.isEmpty() && base.cleanSeconds <= 0) out.emgMedian = Spectrum.median(emgP, 45.0);
        // Without a recorded still reference the motion reference stays at the calm floor, so that
        // movement during the recording never raises the motion gate.
        if (base.cleanSeconds <= 0) out.motionMedian = SecondStats.MOTION_FLOOR_DEG_S;
        if (!th.isEmpty() && !al.isEmpty()) {
            out.hasSpectrum = true;
            out.rhythmTheta = Spectrum.median(th, Double.NaN);
            out.rhythmLowAlpha = Spectrum.median(la, Double.NaN);
            out.rhythmHighAlpha = Spectrum.median(ha, Double.NaN);
            out.alphaTotal = Spectrum.median(al, Double.NaN);
            out.rhythmLowBeta = Spectrum.median(lb, Double.NaN);
            out.rhythmHighBeta = Spectrum.median(hb, Double.NaN);
            out.betaTotal = Spectrum.median(be, Double.NaN);
            out.rawAlphaThetaMed = Spectrum.median(at, Double.NaN);
            out.rawEmgRatioMed = Spectrum.median(emgR, Double.NaN);
            out.iafHzMed = Spectrum.median(iaf, Double.NaN);
            out.deltaShareMed = Spectrum.median(del, Double.NaN);
            out.aperiodicSlopeMed = Spectrum.median(slp, Double.NaN);
            out.slowEventsPer10s = Spectrum.median(slow, 2.0);
        }
        return out;
    }

    private static void add(List<Double> list, double v) {
        if (!Double.isNaN(v)) list.add(v);
    }

    private void mergePhases() {
        int pStart = 0;
        int n = windows.size();
        for (int i = 1; i <= n; i++) {
            if (i < n && windows.get(i).smoothedState.equals(windows.get(pStart).smoothedState)) continue;
            Phase span = new Phase();
            span.startMs = windows.get(pStart).startMs;
            span.endMs = windows.get(i - 1).endMs;
            span.state = windows.get(pStart).smoothedState;
            List<Double> dAs = new ArrayList<>(), dLAs = new ArrayList<>(), dHAs = new ArrayList<>();
            List<Double> dTs = new ArrayList<>(), dLBs = new ArrayList<>(), dHBs = new ArrayList<>();
            List<Double> ats = new ArrayList<>(), bas = new ArrayList<>(), slows = new ArrayList<>();
            List<Double> emgs = new ArrayList<>(), mots = new ArrayList<>(), atts = new ArrayList<>(), meds = new ArrayList<>();
            int noisy = 0;
            for (int k = pStart; k < i; k++) {
                Windows.Window wm = windows.get(k);
                add(dAs, wm.dAlphaDb);
                add(dLAs, wm.dLowAlphaDb);
                add(dHAs, wm.dHighAlphaDb);
                add(dTs, wm.dThetaDb);
                add(dLBs, wm.dLowBetaDb);
                add(dHBs, wm.dHighBetaDb);
                add(ats, wm.alphaTheta);
                add(bas, wm.betaAlpha);
                add(emgs, wm.emgRatio);
                add(mots, wm.headMotion);
                add(atts, wm.attentionMean);
                add(meds, wm.meditationMean);
                slows.add(wm.slowEvents10s);
                if (Windows.NOISY.equals(wm.state)) noisy++;
            }
            if (!dAs.isEmpty()) span.meanDAlphaDb = Spectrum.round2(Spectrum.mean(dAs));
            if (!dLAs.isEmpty()) span.meanDLowAlphaDb = Spectrum.round2(Spectrum.mean(dLAs));
            if (!dHAs.isEmpty()) span.meanDHighAlphaDb = Spectrum.round2(Spectrum.mean(dHAs));
            if (!dTs.isEmpty()) span.meanDThetaDb = Spectrum.round2(Spectrum.mean(dTs));
            if (!dLBs.isEmpty()) span.meanDLowBetaDb = Spectrum.round2(Spectrum.mean(dLBs));
            if (!dHBs.isEmpty()) span.meanDHighBetaDb = Spectrum.round2(Spectrum.mean(dHBs));
            if (!ats.isEmpty()) span.meanAlphaTheta = Spectrum.round2(Spectrum.mean(ats));
            if (!bas.isEmpty()) span.meanBetaAlpha = Spectrum.round2(Spectrum.mean(bas));
            if (!emgs.isEmpty()) span.meanEmgRatio = Spectrum.round3(Spectrum.mean(emgs));
            if (!mots.isEmpty()) span.meanHeadMotion = Spectrum.round1(Spectrum.mean(mots));
            if (!atts.isEmpty()) span.meanAttention = Spectrum.round1(Spectrum.mean(atts));
            if (!meds.isEmpty()) span.meanMeditation = Spectrum.round1(Spectrum.mean(meds));
            if (!slows.isEmpty()) span.meanSlowEvents = Spectrum.round1(Spectrum.mean(slows));
            span.meanNoiseFrac = Spectrum.round2((double) noisy / Math.max(1, i - pStart));
            phases.add(span);
            pStart = i;
        }
    }

    /** The numbers of the whole recording, weighted by the time that was really analysed. */
    private void rollUp(boolean anyPitch, long denomElapsedMs) {
        long totalWinMs = 0L, signalMs = 0L, cleanMsTotal = 0L, noisyMs = 0L, curSettled = 0L;
        List<Double> iafs = new ArrayList<>(), ats = new ArrayList<>(), bas = new ArrayList<>(), ents = new ArrayList<>(), slopes = new ArrayList<>();
        // The chip's values, used only when no clean window gave one (a recording without waveform).
        List<Double> chipAts = new ArrayList<>(), chipBas = new ArrayList<>(), chipEnts = new ArrayList<>();
        List<Double> shTh = new ArrayList<>(), shLa = new ArrayList<>(), shHa = new ArrayList<>(), shLb = new ArrayList<>();
        List<Double> shHb = new ArrayList<>(), shLg = new ArrayList<>(), shDe = new ArrayList<>();
        List<Double> sAtts = new ArrayList<>(), sMeds = new ArrayList<>(), sAps = new ArrayList<>();
        List<Double> dAs = new ArrayList<>(), dLAs = new ArrayList<>(), dHAs = new ArrayList<>();
        List<Double> dTs = new ArrayList<>(), dBs = new ArrayList<>(), dLBs = new ArrayList<>(), dHBs = new ArrayList<>();
        List<Double> dSlopes = new ArrayList<>(), jumps = new ArrayList<>();
        List<Double> emgRs = new ArrayList<>(), motions = new ArrayList<>(), slows = new ArrayList<>();
        Map<String, List<Windows.Window>> byActivity = new LinkedHashMap<>();

        for (Windows.Window wm : windows) {
            long dur = Math.max(0L, wm.endMs - wm.startMs);
            totalWinMs += dur;
            if (!Double.isNaN(wm.pitchMean)) anyPitch = true;
            if (wm.activityLabel != null && !wm.activityLabel.isEmpty()) {
                byActivity.computeIfAbsent(wm.activityLabel, k -> new ArrayList<>()).add(wm);
            }
            if (Windows.NO_SIGNAL.equals(wm.state)) {
                curSettled = 0L;
                continue;
            }
            long winRawEvMs = Math.min(dur, wm.rawAvailMs > 0L ? wm.rawAvailMs : Math.round(dur * wm.rawAvailFrac));
            long winCleanEvMs = Math.min(dur, wm.cleanBucketMs > 0L ? wm.cleanBucketMs : Math.round(dur * wm.cleanFrac));
            boolean cleanWin = !Windows.NOISY.equals(wm.state) && !Windows.UNAVAILABLE.equals(wm.state);
            long sigEvMs = cleanWin ? (wm.hasRawSpectrum ? winRawEvMs : winCleanEvMs) : winCleanEvMs;
            // Clean, steady, change and drowsy are weighted by the analysed time (the accepted 2 s slices).
            long evMs = cleanWin && wm.hasRawSpectrum && wm.analyzedMs >= 0L ? Math.min(dur, wm.analyzedMs) : sigEvMs;
            signalMs += sigEvMs;
            if (cleanWin) cleanMsTotal += evMs;
            if (Windows.NOISY.equals(wm.state)) noisyMs += evMs;
            if (Windows.UNAVAILABLE.equals(wm.state)) unavailableMs += evMs;
            if (Windows.SETTLED.equals(wm.smoothedState)) {
                settledMs += evMs;
                curSettled += evMs;
                if (curSettled > longestSettledMs) longestSettledMs = curSettled;
            } else {
                curSettled = 0L;
            }
            if (Windows.ACTIVE.equals(wm.smoothedState)) activeMs += evMs;
            if (Windows.DROWSY.equals(wm.smoothedState)) { drowsyMs += evMs; drowsyWindows++; }

            if (!wm.hasRawSpectrum && !Windows.NOISY.equals(wm.state)) {
                add(chipAts, wm.alphaTheta);
                add(chipBas, wm.betaAlpha);
                add(chipEnts, wm.spectralEntropy);
            }
            if (cleanWin) {
                add(iafs, wm.iafHz);
                add(ats, wm.alphaTheta);
                add(bas, wm.betaAlpha);
                add(ents, wm.spectralEntropy);
                add(slopes, wm.aperiodicSlope);
                add(shTh, wm.rhythmTheta);
                add(shLa, wm.rhythmLowAlpha);
                add(shHa, wm.rhythmHighAlpha);
                add(shLb, wm.rhythmLowBeta);
                add(shHb, wm.rhythmHighBeta);
                add(shLg, wm.rhythmLowGamma);
                add(shDe, wm.deltaShare);
                add(dAs, wm.dAlphaDb);
                add(dLAs, wm.dLowAlphaDb);
                add(dHAs, wm.dHighAlphaDb);
                add(dTs, wm.dThetaDb);
                add(dBs, wm.dBetaDb);
                add(dLBs, wm.dLowBetaDb);
                add(dHBs, wm.dHighBetaDb);
                add(dSlopes, wm.dSlope);
                add(jumps, wm.spectralJump);
            }
            add(sAtts, wm.attentionMean);
            add(sMeds, wm.meditationMean);
            add(sAps, wm.apMean);
            add(emgRs, wm.emgRatio);
            add(motions, wm.headMotion);
            slows.add(wm.slowEvents10s);
        }
        analyzedCleanMs = cleanMsTotal;
        long pctDenom = Math.max(totalWinMs, denomElapsedMs);
        if (pctDenom <= 0L) pctDenom = 1L;
        signalPercent = Spectrum.round1(Math.min(100.0, 100.0 * signalMs / pctDenom));
        cleanPercent = Spectrum.round1(Math.min(100.0, 100.0 * cleanMsTotal / pctDenom));
        analyzedCleanPercent = cleanPercent;
        noisyPercent = Spectrum.round1(Math.min(100.0, 100.0 * noisyMs / pctDenom));
        unavailablePercent = Spectrum.round1(Math.min(100.0, 100.0 * unavailableMs / pctDenom));
        settledPercent = Spectrum.round1(Math.min(100.0, 100.0 * settledMs / pctDenom));
        activePercent = Spectrum.round1(Math.min(100.0, 100.0 * activeMs / pctDenom));
        drowsyPercent = Spectrum.round1(Math.min(100.0, 100.0 * drowsyMs / pctDenom));
        hasMotionMeasurement = !motions.isEmpty();
        hasEmgMeasurement = !emgRs.isEmpty();
        hasPitchMeasurement = anyPitch;
        if (!iafs.isEmpty()) medianIafHz = Spectrum.round2(Spectrum.median(iafs, Double.NaN));
        if (ats.isEmpty()) ats = chipAts;
        if (bas.isEmpty()) bas = chipBas;
        if (ents.isEmpty()) ents = chipEnts;
        if (!ats.isEmpty()) medianAlphaTheta = Spectrum.round2(Spectrum.median(ats, Double.NaN));
        if (!bas.isEmpty()) medianBetaAlpha = Spectrum.round2(Spectrum.median(bas, Double.NaN));
        if (!ents.isEmpty()) medianEntropy = Spectrum.round3(Spectrum.median(ents, Double.NaN));
        if (!slopes.isEmpty()) medianAperiodicSlope = Spectrum.round3(Spectrum.median(slopes, Double.NaN));
        if (!shTh.isEmpty()) meanThetaShare = Spectrum.round3(Spectrum.mean(shTh));
        if (!shLa.isEmpty()) meanLowAlphaShare = Spectrum.round3(Spectrum.mean(shLa));
        if (!shHa.isEmpty()) meanHighAlphaShare = Spectrum.round3(Spectrum.mean(shHa));
        if (!shLb.isEmpty()) meanLowBetaShare = Spectrum.round3(Spectrum.mean(shLb));
        if (!shHb.isEmpty()) meanHighBetaShare = Spectrum.round3(Spectrum.mean(shHb));
        if (!shLg.isEmpty()) meanLowGammaShare = Spectrum.round3(Spectrum.mean(shLg));
        if (!shDe.isEmpty()) meanDeltaShare = Spectrum.round3(Spectrum.mean(shDe));
        if (!sAtts.isEmpty()) meanAttention = Spectrum.round1(Spectrum.mean(sAtts));
        if (!sMeds.isEmpty()) meanMeditation = Spectrum.round1(Spectrum.mean(sMeds));
        if (!sAps.isEmpty()) meanAp = Spectrum.round1(Spectrum.mean(sAps));
        if (!dAs.isEmpty()) meanDAlphaDb = Spectrum.round2(Spectrum.mean(dAs));
        if (!dLAs.isEmpty()) meanDLowAlphaDb = Spectrum.round2(Spectrum.mean(dLAs));
        if (!dHAs.isEmpty()) meanDHighAlphaDb = Spectrum.round2(Spectrum.mean(dHAs));
        if (!dTs.isEmpty()) meanDThetaDb = Spectrum.round2(Spectrum.mean(dTs));
        if (!dBs.isEmpty()) meanDBetaDb = Spectrum.round2(Spectrum.mean(dBs));
        if (!dLBs.isEmpty()) meanDLowBetaDb = Spectrum.round2(Spectrum.mean(dLBs));
        if (!dHBs.isEmpty()) meanDHighBetaDb = Spectrum.round2(Spectrum.mean(dHBs));
        if (!dSlopes.isEmpty()) meanDSlope = Spectrum.round3(Spectrum.mean(dSlopes));
        if (!jumps.isEmpty()) meanSpectralJump = Spectrum.round3(Spectrum.mean(jumps));
        if (!emgRs.isEmpty()) meanEmgRatio = Spectrum.round3(Spectrum.mean(emgRs));
        if (!motions.isEmpty()) meanHeadMotion = Spectrum.round2(Spectrum.mean(motions));
        if (!slows.isEmpty()) meanSlowEvents10s = Spectrum.round1(Spectrum.mean(slows));

        for (Map.Entry<String, List<Windows.Window>> e : byActivity.entrySet()) {
            Activity as = new Activity();
            as.label = e.getKey();
            List<Double> aTh = new ArrayList<>(), aLa = new ArrayList<>(), aHa = new ArrayList<>();
            List<Double> aLb = new ArrayList<>(), aHb = new ArrayList<>(), aAt = new ArrayList<>(), aBa = new ArrayList<>();
            List<Double> aEm = new ArrayList<>(), aSl = new ArrayList<>(), aMo = new ArrayList<>();
            List<Double> aAtt = new ArrayList<>(), aMed = new ArrayList<>();
            for (Windows.Window wm : e.getValue()) {
                as.totalWindows++;
                as.durationMs += Math.max(0L, wm.endMs - wm.startMs);
                if (Windows.NO_SIGNAL.equals(wm.state)) continue;
                if (!Windows.NOISY.equals(wm.state) && !Windows.UNAVAILABLE.equals(wm.state)) {
                    as.cleanWindows++;
                    add(aTh, wm.dThetaDb);
                    add(aLa, wm.dLowAlphaDb);
                    add(aHa, wm.dHighAlphaDb);
                    add(aLb, wm.dLowBetaDb);
                    add(aHb, wm.dHighBetaDb);
                    add(aAt, wm.alphaTheta);
                    add(aBa, wm.betaAlpha);
                }
                add(aEm, wm.emgRatio);
                aSl.add(wm.slowEvents10s);
                add(aMo, wm.headMotion);
                add(aAtt, wm.attentionMean);
                add(aMed, wm.meditationMean);
            }
            if (!aTh.isEmpty()) as.meanDThetaDb = Spectrum.round2(Spectrum.mean(aTh));
            if (!aLa.isEmpty()) as.meanDLowAlphaDb = Spectrum.round2(Spectrum.mean(aLa));
            if (!aHa.isEmpty()) as.meanDHighAlphaDb = Spectrum.round2(Spectrum.mean(aHa));
            if (!aLb.isEmpty()) as.meanDLowBetaDb = Spectrum.round2(Spectrum.mean(aLb));
            if (!aHb.isEmpty()) as.meanDHighBetaDb = Spectrum.round2(Spectrum.mean(aHb));
            if (!aAt.isEmpty()) as.meanAlphaTheta = Spectrum.round2(Spectrum.mean(aAt));
            if (!aBa.isEmpty()) as.meanBetaAlpha = Spectrum.round2(Spectrum.mean(aBa));
            if (!aEm.isEmpty()) as.meanEmgRatio = Spectrum.round3(Spectrum.mean(aEm));
            if (!aSl.isEmpty()) as.meanSlowEvents = Spectrum.round1(Spectrum.mean(aSl));
            if (!aMo.isEmpty()) as.meanHeadMotion = Spectrum.round1(Spectrum.mean(aMo));
            if (!aAtt.isEmpty()) as.meanAttention = Spectrum.round1(Spectrum.mean(aAtt));
            if (!aMed.isEmpty()) as.meanMeditation = Spectrum.round1(Spectrum.mean(aMed));
            activitySummaries.add(as);
        }
    }

    // ---- as JSON, the same text on the phone and on the PC ----

    /** Every field, keys in alphabetical order; a missing number is null. */
    String toJson() {
        return Json.write(tree(this));
    }

    private static Object tree(Object o) {
        if (o == null || o instanceof String || o instanceof Boolean || o instanceof Integer || o instanceof Long) return o;
        if (o instanceof Double) return Json.num((Double) o);
        if (o instanceof Collection) {
            List<Object> out = new ArrayList<>();
            for (Object item : (Collection<?>) o) out.add(tree(item));
            return out;
        }
        if (o instanceof Map || o instanceof Number || o instanceof Enum || o.getClass().isArray()) {
            throw new IllegalStateException("toJson has no rule for " + o.getClass().getName());
        }
        Map<String, Object> out = new TreeMap<>();
        for (Field f : o.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
            try {
                f.setAccessible(true);
                out.put(f.getName(), tree(f.get(o)));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }
}
