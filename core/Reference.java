package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The reference a recording is compared against: about 60 s of quiet signal taken right before it,
 * stored in the recording as its "baseline" record. The record layout is the first app's (version 3),
 * so each app reads the other's recordings.
 */
final class Reference {
    long createdUnixMs;
    String deviceKind = "";
    String eyes = "unknown";       // closed | open | unknown
    String posture = "unknown";    // sitting | lying | active | unknown
    String task = "quiet";
    String dayState = "";
    String source = "calibrated";
    int sampleCount = 1;

    int cleanSeconds;
    double emgMedian = 45.0;
    double emgMad = 10.0;
    double motionMedian = SecondStats.MOTION_FLOOR_DEG_S;
    double motionMad = 1.5;
    double alphaThetaMedian = 1.0;
    double betaAlphaMedian = 0.8;
    double entropyMedian = 0.72;
    double rmssdMedian = -1;
    double attentionMedian = 50.0;
    double meditationMedian = 50.0;

    // The clean 512 Hz forehead spectrum of the reference (shares of 4-45 Hz).
    boolean hasSpectrum;
    double deltaShareMed = Double.NaN;
    double rhythmTheta = Double.NaN;
    double rhythmLowAlpha = Double.NaN;
    double rhythmHighAlpha = Double.NaN;
    double rhythmLowBeta = Double.NaN;
    double rhythmHighBeta = Double.NaN;
    double rhythmLowGamma = Double.NaN;
    double alphaTotal = Double.NaN;
    double betaTotal = Double.NaN;
    double rawAlphaThetaMed = Double.NaN;
    double rawBetaAlphaMed = Double.NaN;
    double rawEmgRatioMed = Double.NaN;
    double iafHzMed = Double.NaN;
    double rawEntropyMed = Double.NaN;
    double aperiodicSlopeMed = Double.NaN;
    double slowEventsPer10s = Double.NaN;
    double cleanSubwindowFrac = Double.NaN;

    static String normalizeDeviceKind(String deviceKind) {
        if (deviceKind == null) return "";
        String d = deviceKind.trim().toLowerCase(Locale.ROOT);
        return "unknown".equals(d) ? "" : d;
    }

    private static Object rounded(double v, int digits) {
        return Double.isNaN(v) || Double.isInfinite(v) ? null : (Object) Spectrum.round(v, digits);
    }

    Map<String, Object> toJson() {
        return Json.of(
            "version", 3,
            "created_unix_ms", createdUnixMs,
            "device_kind", normalizeDeviceKind(deviceKind),
            "eyes", eyes,
            "posture", posture,
            "task", task == null || task.isEmpty() ? "quiet" : task,
            "day_state", dayState == null ? "" : dayState,
            "source", source,
            "sample_count", sampleCount,
            "clean_seconds", cleanSeconds,
            "emg_median", Spectrum.round2(emgMedian),
            "emg_mad", Spectrum.round2(emgMad),
            "motion_median", Spectrum.round2(motionMedian),
            "motion_mad", Spectrum.round2(motionMad),
            "alpha_theta_median", Spectrum.round3(alphaThetaMedian),
            "beta_alpha_median", Spectrum.round3(betaAlphaMedian),
            "entropy_median", Spectrum.round3(entropyMedian),
            "rmssd_median", rmssdMedian > 0 ? (Object) Spectrum.round2(rmssdMedian) : null,
            "attention_median", Spectrum.round2(attentionMedian),
            "meditation_median", Spectrum.round2(meditationMedian),
            "has_spectrum", hasSpectrum,
            "delta_share_med", rounded(deltaShareMed, 4),
            "rhythm_theta", rounded(rhythmTheta, 4),
            "rhythm_low_alpha", rounded(rhythmLowAlpha, 4),
            "rhythm_high_alpha", rounded(rhythmHighAlpha, 4),
            "rhythm_low_beta", rounded(rhythmLowBeta, 4),
            "rhythm_high_beta", rounded(rhythmHighBeta, 4),
            "rhythm_low_gamma", rounded(rhythmLowGamma, 4),
            "alpha_total", rounded(alphaTotal, 4),
            "beta_total", rounded(betaTotal, 4),
            "raw_alpha_theta_med", rounded(rawAlphaThetaMed, 3),
            "raw_beta_alpha_med", rounded(rawBetaAlphaMed, 3),
            "raw_emg_ratio_med", rounded(rawEmgRatioMed, 4),
            "iaf_hz_med", rounded(iafHzMed, 2),
            "raw_entropy_med", rounded(rawEntropyMed, 4),
            "aperiodic_slope_med", rounded(aperiodicSlopeMed, 3),
            "slow_events_per_10s", rounded(slowEventsPer10s, 2),
            "clean_subwindow_frac", rounded(cleanSubwindowFrac, 3));
    }

    private static double num(Map<String, Object> o, String key, double fallback) {
        return Json.isNull(o, key) ? fallback : Json.dbl(o, key, fallback);
    }

    /** Null when the record holds no clean seconds. */
    static Reference fromJson(Map<String, Object> o) {
        if (o == null) return null;
        int sec = Json.integer(o, "clean_seconds", 0);
        if (sec <= 0) return null;
        Reference b = new Reference();
        b.createdUnixMs = Json.lng(o, "created_unix_ms", 0L);
        b.deviceKind = normalizeDeviceKind(Json.str(o, "device_kind", ""));
        b.eyes = Json.str(o, "eyes", "unknown");
        b.posture = Json.str(o, "posture", "unknown");
        b.task = Json.str(o, "task", "quiet");
        if (b.task.isEmpty()) b.task = "quiet";
        b.dayState = Json.str(o, "day_state", "");
        b.source = Json.str(o, "source", "calibrated");
        b.sampleCount = Math.max(1, Json.integer(o, "sample_count", 1));
        b.cleanSeconds = sec;
        b.emgMedian = num(o, "emg_median", 45.0);
        b.emgMad = num(o, "emg_mad", 10.0);
        b.motionMedian = num(o, "motion_median", SecondStats.MOTION_FLOOR_DEG_S);
        b.motionMad = num(o, "motion_mad", 1.5);
        b.alphaThetaMedian = num(o, "alpha_theta_median", 1.0);
        b.betaAlphaMedian = num(o, "beta_alpha_median", 0.8);
        b.entropyMedian = num(o, "entropy_median", 0.72);
        b.rmssdMedian = num(o, "rmssd_median", -1.0);
        b.attentionMedian = num(o, "attention_median", 50.0);
        b.meditationMedian = num(o, "meditation_median", 50.0);
        b.hasSpectrum = Json.bool(o, "has_spectrum", false);
        b.deltaShareMed = num(o, "delta_share_med", Double.NaN);
        b.rhythmTheta = num(o, "rhythm_theta", Double.NaN);
        b.rhythmLowAlpha = num(o, "rhythm_low_alpha", Double.NaN);
        b.rhythmHighAlpha = num(o, "rhythm_high_alpha", Double.NaN);
        b.rhythmLowBeta = num(o, "rhythm_low_beta", Double.NaN);
        b.rhythmHighBeta = num(o, "rhythm_high_beta", Double.NaN);
        b.rhythmLowGamma = num(o, "rhythm_low_gamma", Double.NaN);
        b.alphaTotal = num(o, "alpha_total", Double.NaN);
        b.betaTotal = num(o, "beta_total", Double.NaN);
        b.rawAlphaThetaMed = num(o, "raw_alpha_theta_med", Double.NaN);
        b.rawBetaAlphaMed = num(o, "raw_beta_alpha_med", Double.NaN);
        b.rawEmgRatioMed = num(o, "raw_emg_ratio_med", Double.NaN);
        b.iafHzMed = num(o, "iaf_hz_med", Double.NaN);
        b.rawEntropyMed = num(o, "raw_entropy_med", Double.NaN);
        b.aperiodicSlopeMed = num(o, "aperiodic_slope_med", Double.NaN);
        b.slowEventsPer10s = num(o, "slow_events_per_10s", Double.NaN);
        b.cleanSubwindowFrac = num(o, "clean_subwindow_frac", Double.NaN);
        if (!b.hasSpectrum && !Double.isNaN(b.alphaTotal) && !Double.isNaN(b.rhythmTheta)) b.hasSpectrum = true;
        return b;
    }

    /** Collects the seconds of the reference minute and turns them into a Reference. */
    static final class Builder {
        static final double MIN_CLEAN_SLICE_FRAC = 0.55;
        static final int MIN_CLEAN_SLICES = 4;

        private final List<Double> emg = new ArrayList<>(), motion = new ArrayList<>();
        private final List<Double> alphaTheta = new ArrayList<>(), betaAlpha = new ArrayList<>(), entropy = new ArrayList<>();
        private final List<Double> att = new ArrayList<>(), med = new ArrayList<>();
        private final List<List<short[]>> runs = new ArrayList<>();
        private List<short[]> currentRun;
        private long prevEndMs = -1L;
        private int blinkSum;
        private long cleanMs;

        /** Whole clean seconds collected so far. */
        int cleanSeconds() { return (int) (cleanMs / 1000L); }

        void add(SecondStats.Second s) {
            if (!s.dataSufficient) {
                // A lost contact or a thin second splits the waveform into separate runs.
                currentRun = null;
                prevEndMs = -1L;
                return;
            }
            emg.add(s.emgProxy);
            if (s.hasGravity) motion.add(s.headMotion);
            if (!Double.isNaN(s.alphaThetaRatio)) alphaTheta.add(s.alphaThetaRatio);
            if (!Double.isNaN(s.betaAlphaRatio)) betaAlpha.add(s.betaAlphaRatio);
            if (!Double.isNaN(s.spectralEntropy)) entropy.add(s.spectralEntropy);
            if (s.attention > 0) att.add((double) s.attention);
            if (s.meditation > 0) med.add((double) s.meditation);
            if (s.samples != null && s.samples.length > 0) {
                long start = Math.max(0L, s.atMs - Math.max(1L, s.durationMs));
                boolean gap = prevEndMs >= 0L && Math.abs(start - prevEndMs) > Spectrum.MAX_CONTIGUOUS_GAP_MS;
                if (currentRun == null || gap) {
                    currentRun = new ArrayList<>();
                    runs.add(currentRun);
                }
                currentRun.add(s.samples);
                prevEndMs = s.atMs;
            } else {
                currentRun = null;
                prevEndMs = -1L;
            }
            blinkSum += s.blinks;
            cleanMs += s.durationMs;
        }

        /** Null when there was too little clean signal for a reference. */
        Reference finish(long createdUnixMs, String deviceKind, String eyes, String posture) {
            if (emg.size() < 5) return null;
            List<double[]> arrays = new ArrayList<>(runs.size());
            int qualifyingSamples = 0;
            for (List<short[]> chunks : runs) {
                int len = 0;
                for (short[] c : chunks) len += c.length;
                if (len < Spectrum.SLICE) continue;
                double[] arr = new double[len];
                int pos = 0;
                for (short[] c : chunks) {
                    for (short v : c) arr[pos++] = v;
                }
                arrays.add(arr);
                qualifyingSamples += len;
            }
            if (arrays.isEmpty() || qualifyingSamples < Spectrum.SLICE) return null;
            Spectrum full = Spectrum.of(arrays);
            if (!full.valid || full.cleanSubwindows < MIN_CLEAN_SLICES || full.cleanSubwindowFrac < MIN_CLEAN_SLICE_FRAC) {
                return null;
            }

            Reference b = new Reference();
            b.createdUnixMs = createdUnixMs;
            b.deviceKind = normalizeDeviceKind(deviceKind);
            b.eyes = (eyes == null || eyes.isEmpty()) ? "unknown" : eyes;
            b.posture = (posture == null || posture.isEmpty()) ? "unknown" : posture;
            // The analysed duration: the union of the accepted 2 s slices, not the count of seconds.
            b.cleanSeconds = (int) (full.cleanUnionSamples / Spectrum.FS);
            b.emgMedian = Spectrum.median(emg, 45.0);
            b.emgMad = Math.max(4.0, mad(emg, b.emgMedian));
            b.motionMedian = Spectrum.median(motion, SecondStats.MOTION_FLOOR_DEG_S);
            b.motionMad = Math.max(0.8, mad(motion, b.motionMedian));
            b.alphaThetaMedian = Spectrum.median(alphaTheta, 1.0);
            b.betaAlphaMedian = Spectrum.median(betaAlpha, 0.8);
            b.entropyMedian = Spectrum.median(entropy, 0.72);
            b.attentionMedian = Spectrum.median(att, 50.0);
            b.meditationMedian = Spectrum.median(med, 50.0);
            if (cleanMs > 0) b.slowEventsPer10s = Spectrum.round2(blinkSum * 10000.0 / cleanMs);

            b.hasSpectrum = true;
            b.deltaShareMed = full.deltaShare;
            b.rhythmTheta = full.rhythmTheta;
            b.rhythmLowAlpha = full.rhythmLowAlpha;
            b.rhythmHighAlpha = full.rhythmHighAlpha;
            b.rhythmLowBeta = full.rhythmLowBeta;
            b.rhythmHighBeta = full.rhythmHighBeta;
            b.rhythmLowGamma = full.rhythmLowGamma;
            b.alphaTotal = full.alphaTotal;
            b.betaTotal = full.betaTotal;
            b.rawAlphaThetaMed = full.alphaTheta;
            b.rawBetaAlphaMed = full.betaAlpha;
            b.rawEmgRatioMed = full.emgRatio;
            b.iafHzMed = full.iafHz;
            b.rawEntropyMed = full.spectralEntropy;
            b.aperiodicSlopeMed = full.aperiodicSlope;
            b.cleanSubwindowFrac = full.cleanSubwindowFrac;
            if (!Double.isNaN(full.alphaTheta)) b.alphaThetaMedian = full.alphaTheta;
            if (!Double.isNaN(full.betaAlpha)) b.betaAlphaMedian = full.betaAlpha;
            return b;
        }

        private static double mad(List<Double> values, double median) {
            if (values.size() < 2) return 0.0;
            List<Double> devs = new ArrayList<>(values.size());
            for (double v : values) devs.add(Math.abs(v - median));
            return Spectrum.round(Spectrum.median(devs, 0.0) * 1.4826, 5);
        }
    }
}
