package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a recording into windows, measures each one, and gives each a state. The rules are the
 * first app's (SessionAnalyzer and WindowFeatures), number for number.
 */
final class Windows {
    static final String SETTLED = "settled_steady";
    static final String ACTIVE = "active_shift";
    static final String DROWSY = "drowsy_risk";
    static final String NOISY = "noisy";
    static final String UNAVAILABLE = "spectrum_unavailable";
    static final String NO_SIGNAL = "no_signal";

    static final class Window {
        int index;
        long startMs;
        long endMs;
        double contactFrac;
        double cleanFrac;
        double rawAvailFrac;
        long contactBucketMs;
        long cleanBucketMs;
        long rawAvailMs;
        /** Union of the accepted 2 s slices actually computed, in ms; -1 = not measured. */
        long analyzedMs = -1L;
        int qualifyingSubwindows;
        double cleanSubFrac = Double.NaN;
        boolean hasRawSpectrum;
        double emgProxy = Double.NaN;
        double emgRatio = Double.NaN;
        double headMotion = Double.NaN;
        double pitchMean = Double.NaN;
        double pitchDropDeg = Double.NaN;
        double grindFrac;
        double slowEvents10s;
        double deltaShare = Double.NaN;
        double rhythmTheta = Double.NaN;
        double rhythmLowAlpha = Double.NaN;
        double rhythmHighAlpha = Double.NaN;
        double rhythmLowBeta = Double.NaN;
        double rhythmHighBeta = Double.NaN;
        double rhythmLowGamma = Double.NaN;
        double alphaTotal = Double.NaN;
        double betaTotal = Double.NaN;
        double alphaTheta = Double.NaN;
        double betaAlpha = Double.NaN;
        double highLowAlpha = Double.NaN;
        double highLowBeta = Double.NaN;
        double iafHz = Double.NaN;
        double spectralEntropy = Double.NaN;
        double aperiodicSlope = Double.NaN;
        double attentionMean = Double.NaN;
        double meditationMean = Double.NaN;
        double apMean = Double.NaN;
        double dThetaDb = Double.NaN;
        double dLowAlphaDb = Double.NaN;
        double dHighAlphaDb = Double.NaN;
        double dAlphaDb = Double.NaN;
        double dLowBetaDb = Double.NaN;
        double dHighBetaDb = Double.NaN;
        double dBetaDb = Double.NaN;
        double dAlphaThetaDb = Double.NaN;
        double dSlope = Double.NaN;
        double spectralJump = Double.NaN;
        boolean emgFlag;
        boolean motionFlag;
        boolean eyesFlag;
        boolean drowsyFlag;
        String state = NO_SIGNAL;
        String smoothedState;
        String activityLabel = "";
    }

    // ---- which seconds hold enough samples ----

    /** The fewest samples for a second of this length to count: 70% of 512 Hz. */
    static int minSamples(long durMs) {
        return Math.max(1, (int) Math.floor(0.70 * Spectrum.FS * (Math.max(200L, durMs) / 1000.0)));
    }

    static boolean dense(int samples, long durMs) {
        return durMs > 0L && samples >= minSamples(durMs);
    }

    /**
     * Samples that Bluetooth delivered late: when a second holds a burst (530 Hz or more), its surplus
     * over 512 Hz may be credited once to the short second right before it, never forward.
     */
    private static int burstCredit(boolean prevOk, int prevRaw, long prevDur, boolean curOk, int curRaw, long curDur, long gapMs) {
        if (!prevOk || !curOk) return 0;
        if (prevRaw <= 0 || prevDur <= 0L || prevDur > 2000L) return 0;
        if (curDur <= 0L || curDur > 2000L || gapMs < 0L || gapMs > 2500L) return 0;
        int prevNeed = minSamples(prevDur);
        if (prevRaw >= prevNeed) return 0;
        if (curRaw < (int) Math.ceil(530.0 * (Math.max(0L, curDur) / 1000.0))) return 0;
        int curSurplus = Math.max(0, curRaw - Math.max(1, (int) Math.round(Spectrum.FS * (Math.max(0L, curDur) / 1000.0))));
        if (curSurplus <= 0) return 0;
        return Math.min(prevNeed - prevRaw, curSurplus);
    }

    /** Marks each second clean when it has good contact and enough samples. */
    static void markClean(List<Recording.Row> rows) {
        int n = rows.size();
        int[] eff = new int[n];
        for (int i = 0; i < n; i++) eff[i] = Math.max(0, rows.get(i).rawCount);
        for (int i = 0; i < n; i++) {
            Recording.Row cur = rows.get(i);
            if (i > 0 && !rows.get(i - 1).clean) {
                Recording.Row prev = rows.get(i - 1);
                int credit = burstCredit(prev.contactOk, eff[i - 1], prev.durationMs,
                    cur.contactOk, eff[i], cur.durationMs, cur.elapsedMs - prev.elapsedMs);
                if (credit > 0 && dense(eff[i - 1] + credit, prev.durationMs)) {
                    eff[i - 1] += credit;
                    eff[i] -= credit;
                    prev.clean = true;
                }
            }
            cur.clean = cur.contactOk && dense(eff[i], cur.durationMs);
        }
    }

    // ---- first pass: the measurements of each window ----

    /** Fills {@code out} with the windows of the recording and returns the spectrum of each (null where none). */
    static List<Spectrum> cut(Recording rec, Recording.Wave wave, long winMs, double openPitchRef, List<Window> out) {
        List<Spectrum> specs = new ArrayList<>();
        List<Recording.Row> rows = rec.rows;
        int maxRawPerWindow = 64_000;
        int nWin = (int) Math.max(1, (rec.durationMs + winMs - 1L) / winMs);
        long maxRowDurMs = 1000L;
        for (Recording.Row b : rows) {
            if (b.durationMs > maxRowDurMs) maxRowDurMs = b.durationMs;
        }
        double minCleanGate = winMs > 10_000L ? 0.35 : 0.70;

        int cursor = 0;
        int nRows = rows.size();
        for (int wi = 0; wi < nWin; wi++) {
            long w0 = wi * winMs;
            long w1 = Math.min(rec.durationMs, (wi + 1) * winMs);
            long winDur = w1 - w0;
            // A last stub under 2 s is not a window.
            if (wi > 0 && winDur < 2000L) break;
            winDur = Math.max(1L, winDur);
            Window wm = new Window();
            wm.index = wi;
            wm.startMs = w0;
            wm.endMs = w1;
            wm.activityLabel = activityAt(rec.activities, (w0 + w1) / 2L);

            while (cursor < nRows && rows.get(cursor).elapsedMs <= w0) cursor++;

            int totalB = 0, cleanB = 0, grindOn = 0, grindCount = 0;
            double blinkSum = 0.0;
            long totalMs = 0L, contactMs = 0L, cleanMs = 0L, rawAvailMs = 0L;
            List<Double> emgs = new ArrayList<>(), motions = new ArrayList<>(), pitches = new ArrayList<>();
            List<Double> atChip = new ArrayList<>(), baChip = new ArrayList<>(), entChip = new ArrayList<>();
            List<Double> atts = new ArrayList<>(), meds = new ArrayList<>(), aps = new ArrayList<>();
            // Contiguous runs of samples: {first sample, count, start ms, end ms}.
            List<long[]> runs = new ArrayList<>();

            int scan = cursor;
            while (scan < nRows && rows.get(scan).elapsedMs <= w1 + maxRowDurMs) {
                Recording.Row b = rows.get(scan++);
                long bEnd = b.elapsedMs;
                long bStart = Math.max(0L, bEnd - Math.max(1L, b.durationMs));
                long ov0 = Math.max(bStart, w0);
                long ov1 = Math.min(bEnd, w1);
                long ovMs = ov1 - ov0;
                if (ovMs <= 0L) continue;

                totalB++;
                totalMs += ovMs;
                if (b.contactOk) contactMs += ovMs;
                if (!b.clean) continue;
                cleanB++;
                cleanMs += ovMs;
                long bSpan = Math.max(1L, bEnd - bStart);
                blinkSum += b.blinks * ((double) ovMs / bSpan);
                if (ovMs * 2L >= bSpan || ovMs >= 500L) {
                    if (!Double.isNaN(b.emgProxy)) emgs.add(b.emgProxy);
                    if (!Double.isNaN(b.headMotion)) motions.add(b.headMotion);
                    if (!Double.isNaN(b.pitchDeg)) pitches.add(b.pitchDeg);
                    if (!Double.isNaN(b.alphaTheta)) atChip.add(b.alphaTheta);
                    if (!Double.isNaN(b.betaAlpha)) baChip.add(b.betaAlpha);
                    if (!Double.isNaN(b.entropy)) entChip.add(b.entropy);
                    if (b.attention > 0 && b.attention <= 100) atts.add((double) b.attention);
                    if (b.meditation > 0 && b.meditation <= 100) meds.add((double) b.meditation);
                    if (b.ap >= 0 && b.ap <= 100) aps.add((double) b.ap);
                    if (b.grind >= 0) {
                        grindCount++;
                        if (b.grind >= 1) grindOn++;
                    }
                }
                if (wave != null && b.rawOffset >= 0 && b.rawCount > 0
                    && (long) b.rawOffset + b.rawCount <= wave.totalSamples) {
                    int s0, s1;
                    if (ov0 == bStart && ov1 == bEnd) {
                        s0 = 0;
                        s1 = b.rawCount;
                    } else {
                        s0 = Math.max(0, Math.min(b.rawCount, (int) Math.round(b.rawCount * ((double) (ov0 - bStart) / bSpan))));
                        s1 = Math.max(s0, Math.min(b.rawCount, (int) Math.round(b.rawCount * ((double) (ov1 - bStart) / bSpan))));
                    }
                    int sliceCnt = s1 - s0;
                    if (sliceCnt > 0) {
                        long sliceRawStart = (long) b.rawOffset + s0;
                        long[] prevRun = runs.isEmpty() ? null : runs.get(runs.size() - 1);
                        if (prevRun != null && sliceRawStart == prevRun[0] + prevRun[1]
                            && Math.abs(ov0 - prevRun[3]) <= Spectrum.MAX_CONTIGUOUS_GAP_MS) {
                            prevRun[1] += sliceCnt;
                            prevRun[3] = ov1;
                        } else {
                            runs.add(new long[]{sliceRawStart, sliceCnt, ov0, ov1});
                        }
                        rawAvailMs += ovMs;
                    }
                }
            }

            long denomMs = Math.max(winDur, totalMs);
            wm.contactBucketMs = contactMs;
            wm.cleanBucketMs = cleanMs;
            wm.rawAvailMs = rawAvailMs;
            wm.analyzedMs = 0L;
            wm.contactFrac = denomMs > 0 ? Spectrum.round3(Math.min(1.0, (double) contactMs / denomMs)) : 0.0;
            wm.cleanFrac = denomMs > 0
                ? Spectrum.round3(Math.min(1.0, (double) cleanMs / denomMs))
                : (totalB > 0 ? Spectrum.round3((double) cleanB / totalB) : 0.0);
            wm.rawAvailFrac = denomMs > 0 ? Spectrum.round3(Math.min(1.0, (double) rawAvailMs / denomMs)) : 0.0;
            wm.emgProxy = emgs.isEmpty() ? Double.NaN : Spectrum.round2(Spectrum.median(emgs, Double.NaN));
            wm.headMotion = motions.isEmpty() ? Double.NaN : Spectrum.round2(Spectrum.median(motions, Double.NaN));
            wm.pitchMean = pitches.isEmpty() ? Double.NaN : Spectrum.round1(Spectrum.median(pitches, Double.NaN));
            if (!Double.isNaN(wm.pitchMean) && !Double.isNaN(openPitchRef)) {
                wm.pitchDropDeg = Spectrum.round1(wm.pitchMean - openPitchRef);
            }
            wm.grindFrac = grindCount > 0 ? Spectrum.round3((double) grindOn / grindCount) : 0.0;
            wm.slowEvents10s = cleanMs > 0 ? Spectrum.round2(blinkSum * 10000.0 / cleanMs) : 0.0;
            if (!atts.isEmpty()) wm.attentionMean = Spectrum.round1(Spectrum.mean(atts));
            if (!meds.isEmpty()) wm.meditationMean = Spectrum.round1(Spectrum.mean(meds));
            if (!aps.isEmpty()) wm.apMean = Spectrum.round1(Spectrum.mean(aps));

            Spectrum cs = null;
            if (wm.cleanFrac >= minCleanGate && wm.rawAvailFrac >= minCleanGate && wave != null) {
                List<double[]> arrays = new ArrayList<>();
                for (long[] run : spreadRuns(runs, maxRawPerWindow)) {
                    if (run[1] >= Spectrum.SLICE) {
                        double[] arr = wave.read(run[0], (int) run[1]);
                        if (arr != null && arr.length >= Spectrum.SLICE) arrays.add(arr);
                    }
                }
                if (!arrays.isEmpty()) {
                    cs = Spectrum.of(arrays);
                    // Analysed time: the union of the accepted 2 s slices actually computed.
                    wm.analyzedMs = Math.min(rawAvailMs, ((long) cs.cleanUnionSamples * 1000L + 256L) / 512L);
                }
                if (cs != null && cs.totalSubwindows > 0) {
                    wm.qualifyingSubwindows = cs.totalSubwindows;
                    wm.cleanSubFrac = cs.cleanSubwindowFrac;
                }
                if (cs != null && cs.valid) {
                    wm.hasRawSpectrum = true;
                    wm.deltaShare = cs.deltaShare;
                    wm.rhythmTheta = cs.rhythmTheta;
                    wm.rhythmLowAlpha = cs.rhythmLowAlpha;
                    wm.rhythmHighAlpha = cs.rhythmHighAlpha;
                    wm.rhythmLowBeta = cs.rhythmLowBeta;
                    wm.rhythmHighBeta = cs.rhythmHighBeta;
                    wm.rhythmLowGamma = cs.rhythmLowGamma;
                    wm.alphaTotal = cs.alphaTotal;
                    wm.betaTotal = cs.betaTotal;
                    wm.alphaTheta = cs.alphaTheta;
                    wm.betaAlpha = cs.betaAlpha;
                    wm.highLowAlpha = cs.rhythmLowAlpha > 1e-4 ? Spectrum.round3(cs.rhythmHighAlpha / cs.rhythmLowAlpha) : Double.NaN;
                    wm.highLowBeta = cs.rhythmLowBeta > 1e-4 ? Spectrum.round3(cs.rhythmHighBeta / cs.rhythmLowBeta) : Double.NaN;
                    wm.emgRatio = cs.emgRatio;
                    wm.iafHz = cs.iafHz;
                    wm.spectralEntropy = cs.spectralEntropy;
                    wm.aperiodicSlope = cs.aperiodicSlope;
                }
            } else if (wm.cleanFrac >= minCleanGate && !atChip.isEmpty()) {
                // Without the waveform only the chip's ratios are shown. The 512 Hz spectrum stays
                // unavailable, so a window without waveform can never be called steady.
                wm.alphaTheta = Spectrum.round3(Spectrum.median(atChip, Double.NaN));
                wm.betaAlpha = Spectrum.round3(Spectrum.median(baChip, Double.NaN));
                wm.spectralEntropy = Spectrum.round3(Spectrum.median(entChip, Double.NaN));
            }
            specs.add(cs);
            out.add(wm);
        }
        return specs;
    }

    private static String activityAt(List<Recording.Mark> marks, long tMs) {
        String active = "";
        for (Recording.Mark m : marks) {
            if (m.atMs <= tMs) active = m.label.isEmpty() ? m.id : m.label;
            else break;
        }
        return active;
    }

    /**
     * Caps windows exceeding maxSamples (>125 s at 512 Hz) into four even chunks so no 2 s slice crosses a seam or gap.
     */
    static List<long[]> spreadRuns(List<long[]> runs, int maxSamples) {
        List<long[]> qualifying = new ArrayList<>();
        long totalAvail = 0L;
        for (long[] r : runs) {
            if (r[1] >= Spectrum.SLICE) {
                qualifying.add(new long[]{r[0], r[1]});
                totalAvail += r[1];
            }
        }
        if (qualifying.isEmpty() || totalAvail <= maxSamples || maxSamples < 2048) return qualifying;
        int chunks = 4;
        int chunkLen = maxSamples / chunks;
        double stride = (double) (totalAvail - chunkLen) / (chunks - 1);
        List<long[]> out = new ArrayList<>();
        for (int q = 0; q < chunks; q++) {
            long want0 = Math.round(q * stride);
            long want1 = want0 + chunkLen;
            long pos = 0L;
            for (long[] run : qualifying) {
                long sEnd = pos + run[1];
                if (sEnd > want0 && pos < want1) {
                    long lo = Math.max(pos, want0);
                    long hi = Math.min(sEnd, want1);
                    if (hi > lo) out.add(new long[]{run[0] + (lo - pos), hi - lo});
                }
                pos = sEnd;
                if (pos >= want1) break;
            }
        }
        return out;
    }

    // ---- second pass: against the reference, flags and states ----

    static void judge(List<Window> windows, List<Spectrum> specs, Reference ref, boolean dayMonitor, double minCleanGate) {
        double refEmg = ref != null ? Math.max(15.0, ref.emgMedian) : 45.0;
        double refMotion = ref != null ? Math.max(SecondStats.MOTION_FLOOR_DEG_S, ref.motionMedian) : SecondStats.MOTION_FLOOR_DEG_S;
        // NaN: emgFlag then uses 0.25 and the fixed 0.22 floor.
        double refEmgRatio = (ref != null && !Double.isNaN(ref.rawEmgRatioMed) && ref.rawEmgRatioMed > 0.02) ? ref.rawEmgRatioMed : Double.NaN;
        double refSlow = (ref != null && !Double.isNaN(ref.slowEventsPer10s)) ? ref.slowEventsPer10s : 2.0;

        Spectrum prevSpec = null;
        for (int i = 0; i < windows.size(); i++) {
            Window wm = windows.get(i);
            Spectrum cs = specs.get(i);
            if (wm.cleanFrac < minCleanGate) {
                wm.state = NO_SIGNAL;
                prevSpec = null;
                continue;
            }
            if (ref != null && ref.hasSpectrum && !Double.isNaN(wm.alphaTotal)) {
                wm.dThetaDb = Spectrum.dbRatio(wm.rhythmTheta, ref.rhythmTheta);
                wm.dAlphaDb = Spectrum.dbRatio(wm.alphaTotal, ref.alphaTotal);
                wm.dBetaDb = Spectrum.dbRatio(wm.betaTotal, ref.betaTotal);
                wm.dAlphaThetaDb = Spectrum.dbRatio(wm.alphaTheta, ref.rawAlphaThetaMed);
                if (!Double.isNaN(wm.rhythmLowAlpha) && !Double.isNaN(ref.rhythmLowAlpha)) {
                    wm.dLowAlphaDb = Spectrum.dbRatio(wm.rhythmLowAlpha, ref.rhythmLowAlpha);
                }
                if (!Double.isNaN(wm.rhythmHighAlpha) && !Double.isNaN(ref.rhythmHighAlpha)) {
                    wm.dHighAlphaDb = Spectrum.dbRatio(wm.rhythmHighAlpha, ref.rhythmHighAlpha);
                }
                if (!Double.isNaN(wm.rhythmLowBeta) && !Double.isNaN(ref.rhythmLowBeta)) {
                    wm.dLowBetaDb = Spectrum.dbRatio(wm.rhythmLowBeta, ref.rhythmLowBeta);
                }
                if (!Double.isNaN(wm.rhythmHighBeta) && !Double.isNaN(ref.rhythmHighBeta)) {
                    wm.dHighBetaDb = Spectrum.dbRatio(wm.rhythmHighBeta, ref.rhythmHighBeta);
                }
                if (!Double.isNaN(wm.aperiodicSlope) && !Double.isNaN(ref.aperiodicSlopeMed)) {
                    wm.dSlope = Spectrum.round3(wm.aperiodicSlope - ref.aperiodicSlopeMed);
                }
            }
            if (cs != null && cs.valid && prevSpec != null && prevSpec.valid) {
                wm.spectralJump = Spectrum.rhythmDistance(prevSpec, cs);
            }
            prevSpec = (cs != null && cs.valid) ? cs : null;

            wm.emgFlag = emgFlag(wm.emgProxy, refEmg, wm.emgRatio, refEmgRatio, wm.grindFrac);
            wm.motionFlag = motionFlag(dayMonitor, wm.headMotion, refMotion, wm.cleanSubFrac);
            wm.eyesFlag = (!Double.isNaN(wm.cleanSubFrac) && wm.cleanSubFrac < 0.55)
                || wm.slowEvents10s > Math.max(4.5, refSlow * 2.2);

            // Signs of drowsiness: a clear drop of alpha with more theta or delta, or with a downward
            // nod of the head (7 degrees or more; lifting the head never counts).
            boolean alphaDrop = !Double.isNaN(wm.dAlphaDb) && wm.dAlphaDb <= -2.0;
            boolean slowRise = (!Double.isNaN(wm.dThetaDb) && wm.dThetaDb >= 1.2)
                || (!Double.isNaN(wm.deltaShare) && ref != null && !Double.isNaN(ref.deltaShareMed)
                    && wm.deltaShare > ref.deltaShareMed + 0.14);
            boolean headNod = !Double.isNaN(wm.pitchDropDeg) && wm.pitchDropDeg <= -7.0
                && !wm.motionFlag && !dayMonitor;
            wm.drowsyFlag = (alphaDrop && slowRise) || (alphaDrop && headNod);

            wm.state = classify(wm);
        }
    }

    /**
     * Muscle noise. The 52-98 Hz share from the waveform must confirm it, because the time-domain
     * proxy and the chip's "grind" are both inflated by charger hum. Without that share: no flag.
     */
    static boolean emgFlag(double emgProxy, double refEmg, double emgRatio, double refEmgRatio, double grindFrac) {
        double safeRefEmg = Math.max(12.0, Double.isNaN(refEmg) ? 45.0 : refEmg);
        boolean hasRefRatio = !Double.isNaN(refEmgRatio) && refEmgRatio > 0.02;
        double safeRefRatio = hasRefRatio ? refEmgRatio : 0.25;
        boolean proxyHigh = (!Double.isNaN(emgProxy) && emgProxy > safeRefEmg * 1.8) || grindFrac >= 0.25;
        if (Double.isNaN(emgRatio)) return false;
        boolean rawHigh = emgRatio > Math.max(0.32, safeRefRatio * 2.2);
        return rawHigh || (proxyHigh && emgRatio >= emgFloor(refEmgRatio));
    }

    static double emgFloor(double refEmgRatio) {
        return refEmgRatio > 0.02 ? Math.max(0.10, refEmgRatio * 1.5) : 0.22;
    }

    /**
     * Head movement. In a sitting: over 6.5 deg/s or 2.3 times the reference. In a day recording
     * short head turns are already dropped by the 2 s slices, so only strong movement (over 18 deg/s)
     * or moderate movement (over 8 deg/s) that spoiled the slices flags the window.
     */
    static boolean motionFlag(boolean dayMonitor, double headMotion, double refMotion, double cleanSubFrac) {
        if (Double.isNaN(headMotion)) return false;
        if (!dayMonitor) return headMotion > Math.max(6.5, refMotion * 2.3);
        double dayHard = Math.max(18.0, refMotion * 2.5);
        boolean subDegraded = !Double.isNaN(cleanSubFrac) && cleanSubFrac < 0.55;
        return headMotion > dayHard || (headMotion > 8.0 && subDegraded);
    }

    /** The state of a window that has signal. */
    static String classify(Window wm) {
        if (wm.emgFlag || wm.motionFlag || (!Double.isNaN(wm.cleanSubFrac) && wm.cleanSubFrac < 0.55)) return NOISY;
        if (Double.isNaN(wm.cleanSubFrac) || (Double.isNaN(wm.spectralJump) && Double.isNaN(wm.dBetaDb))) return UNAVAILABLE;
        if (wm.drowsyFlag) return DROWSY;
        boolean lowJump = Double.isNaN(wm.spectralJump) || wm.spectralJump <= 0.11;
        boolean calmBeta = Double.isNaN(wm.dBetaDb) || wm.dBetaDb <= 1.8;
        return (lowJump && calmBeta) ? SETTLED : ACTIVE;
    }

    /** One window that differs from both its equal neighbours takes their state (A B A becomes A A A). */
    static void smooth(List<Window> windows) {
        String[] smoothed = new String[windows.size()];
        for (int i = 0; i < smoothed.length; i++) smoothed[i] = windows.get(i).state;
        for (int i = 1; i + 1 < smoothed.length; i++) {
            String cur = smoothed[i];
            String nb = smoothed[i - 1];
            if (!NO_SIGNAL.equals(cur) && !NOISY.equals(cur) && !UNAVAILABLE.equals(cur)
                && !NO_SIGNAL.equals(nb) && !NOISY.equals(nb) && !UNAVAILABLE.equals(nb)
                && nb.equals(smoothed[i + 1]) && !cur.equals(nb)) {
                smoothed[i] = nb;
            }
        }
        for (int i = 0; i < smoothed.length; i++) windows.get(i).smoothedState = smoothed[i];
    }
}
