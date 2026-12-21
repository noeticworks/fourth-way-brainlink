package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The latest second and the first app's rolling ten-second instrument, without a saved baseline.
 * SignalState 1007-1134, WindowFeatures 237-337. Called only when someone reads the Live screen. */
final class LiveWindow {
    enum Clarity { WAITING, CLEAN, MILD, NOISY }

    final SecondStats.Second second;
    final long rateHz;
    final Spectrum spectrum;
    final double alphaTheta, betaAlpha, eyes10s;
    final boolean emgElevated, motionElevated;
    final Clarity clarity;
    final double[] bands;
    float[] fft;  // dB at 1, 2, …, 45 Hz, when a clean spectrum exists

    LiveWindow(SecondStats.Second s, Spectrum sp, boolean attempted, double bucketRatio, double eyes) {
        second = s;
        rateHz = s.durationMs > 0 ? Math.round(s.rawCount * 1000.0 / s.durationMs) : s.rawCount;
        spectrum = sp;
        alphaTheta = sp.valid ? sp.alphaTheta : s.alphaThetaRatio;
        betaAlpha = sp.valid ? sp.betaAlpha : s.betaAlphaRatio;
        eyes10s = eyes;
        bands = sp.valid ? new double[]{sp.deltaShare, sp.rhythmTheta, sp.rhythmLowAlpha, sp.rhythmHighAlpha,
            sp.rhythmLowBeta, sp.rhythmHighBeta, sp.rhythmLowGamma, Math.min(1.0, sp.emgRatio)} : null;

        double ratio = !sp.valid ? bucketRatio : Double.isNaN(bucketRatio) ? sp.emgRatio : Math.max(sp.emgRatio, bucketRatio);
        emgElevated = s.dataSufficient && Windows.emgFlag(s.emgProxy, 45, ratio, Double.NaN, s.grind >= 1 ? 1 : 0);
        double motion = s.hasGravity ? s.headMotion / SecondStats.MOTION_FLOOR_DEG_S : 0;
        motionElevated = s.dataSufficient && motion > 2.2;
        double load = s.emgProxy / 55.0;
        if (!Double.isNaN(ratio)) {
            double spectralLoad = ratio / 0.25;
            load = ratio >= Windows.emgFloor(Double.NaN) ? Math.max(load, spectralLoad) : Math.min(load, spectralLoad);
        }
        if (!s.dataSufficient) clarity = Clarity.WAITING;
        else if (emgElevated || motionElevated || (Double.isNaN(ratio) && s.grind >= 1) || s.blinks >= 3
                || (attempted && !sp.valid) || (sp.valid && sp.cleanSubwindowFrac < 0.55)) clarity = Clarity.NOISY;
        else if (load > 1.3 || motion > 1.4 || (sp.valid && sp.cleanSubwindowFrac < 0.80)) clarity = Clarity.MILD;
        else clarity = Clarity.CLEAN;
    }

    static LiveWindow of(List<SecondStats.Second> seconds, boolean details) {
        SecondStats.Second last = seconds.isEmpty() ? new SecondStats.Second() : seconds.get(seconds.size() - 1);
        if (!details || !last.dataSufficient) return new LiveWindow(last, new Spectrum(), false, Double.NaN, Double.NaN);
        List<Recording.Row> rows = new ArrayList<>();
        int samples = 0;
        for (SecondStats.Second s : seconds) {
            Recording.Row row = new Recording.Row();
            row.contactOk = s.contactGood && s.durationMs > 0 && s.durationMs <= 2500;
            row.durationMs = s.durationMs;
            row.elapsedMs = s.atMs;
            row.rawCount = s.rawCount;
            rows.add(row);
            samples += s.rawCount;
        }
        Windows.markClean(rows);  // same backward burst credit as in the file
        List<double[]> runs = new ArrayList<>();
        double[] run = new double[samples];
        int length = 0, eyes = 0;
        long cleanMs = 0, lastEnd = -1;
        for (int i = 0; i < seconds.size(); i++) {
            SecondStats.Second s = seconds.get(i);
            boolean clean = rows.get(i).clean;
            boolean gap = Math.abs(s.atMs - s.durationMs - lastEnd) > Spectrum.MAX_CONTIGUOUS_GAP_MS;
            if (!clean || gap) {
                if (length >= Spectrum.SLICE) runs.add(Arrays.copyOf(run, length));
                length = 0;
            }
            if (clean) {
                for (short v : s.samples) run[length++] = v;
                eyes += s.blinks;
                cleanMs += s.durationMs;
            }
            lastEnd = s.atMs;
        }
        if (length >= Spectrum.SLICE) runs.add(Arrays.copyOf(run, length));
        float[] fft = new float[45];
        Spectrum spectrum = Spectrum.of(runs, fft);
        LiveWindow result = new LiveWindow(last, spectrum, !runs.isEmpty(), bucketEmgRatio(last.samples),
            cleanMs >= 2000 ? eyes * 10000.0 / cleanMs : Double.NaN);
        if (spectrum.valid) result.fft = fft;
        return result;
    }

    /** SignalState 1225-1286: the current second can reveal a jaw/muscle burst that the accepted slices omit. */
    private static double bucketEmgRatio(short[] samples) {
        if (samples == null || samples.length < 256) return Double.NaN;
        int n = samples.length >= 512 ? 512 : 256, start = samples.length - n;
        double mean = 0;
        for (int i = start; i < samples.length; i++) mean += samples[i];
        mean /= n;
        double[] re = new double[n], im = new double[n];
        for (int i = 0; i < n; i++) re[i] = (samples[start + i] - mean) * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (n - 1)));
        Spectrum.fft(re, im);
        double rhythm = 0, muscle = 0;
        for (int k = 1; k <= n / 2; k++) {
            double hz = k * Spectrum.FS / n;
            if (Spectrum.notched(hz)) continue;
            double power = re[k] * re[k] + im[k] * im[k];
            if (hz >= 4 && hz <= 45) rhythm += power;
            else if (hz >= 52 && hz <= 98) muscle += power;
        }
        return rhythm > 1e-9 ? muscle / rhythm : muscle > 1e-6 ? 99.0 : Double.NaN;
    }
}
