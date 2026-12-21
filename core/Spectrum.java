package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The spectrum of a stretch of the 512 Hz forehead waveform, with the artifact gating of the first
 * app (WindowFeatures.computeCleanSpectrumFromRuns), number for number.
 *
 * 2-second (1024-sample) Hann slices with 50% overlap, taken strictly inside each contiguous run
 * of samples. A slice with a large spike, a swing over 2400 units or strong muscle power is left
 * out. The rhythm shares are power over 4-45 Hz (no delta, 50 and 100 Hz notched), so that eye
 * movements at 1-4 Hz do not distort theta, alpha and beta.
 */
final class Spectrum {
    static final double FS = 512.0;
    static final int SLICE = 1024;
    /** Two seconds of samples that follow each other with a gap of at most this count as one run. */
    static final long MAX_CONTIGUOUS_GAP_MS = 250L;

    boolean valid;
    int totalSubwindows;
    int cleanSubwindows;
    /** Samples covered by the union of the accepted 2 s slices: the analysed duration. */
    int cleanUnionSamples;
    double cleanSubwindowFrac;
    double deltaShare;
    double rhythmTheta;
    double rhythmLowAlpha;
    double rhythmHighAlpha;
    double rhythmLowBeta;
    double rhythmHighBeta;
    double rhythmLowGamma;
    double alphaTotal;
    double betaTotal;
    double alphaTheta;
    double betaAlpha;
    double emgRatio;
    double iafHz = Double.NaN;
    double spectralEntropy = Double.NaN;
    double aperiodicSlope = Double.NaN;

    /** The Hann weights of one slice; the place after the last holds what a slice's power is divided by. */
    static double[] hann() {
        double[] win = new double[SLICE + 1];
        for (int i = 0; i < SLICE; i++) {
            win[i] = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (SLICE - 1)));
            win[SLICE] += win[i] * win[i];
        }
        win[SLICE] *= FS;
        return win;
    }

    /** The power of the slice that starts at x[start], at k/2 Hz in out[k]: its mean taken out, then the weights. */
    static void power(double[] x, int start, double[] win, double[] re, double[] im, double[] out) {
        double mean = 0.0;
        for (int i = 0; i < SLICE; i++) mean += x[start + i];
        mean /= SLICE;
        for (int i = 0; i < SLICE; i++) {
            re[i] = (x[start + i] - mean) * win[i];
            im[i] = 0.0;
        }
        fft(re, im);
        for (int k = 0; k <= SLICE / 2; k++) out[k] = (re[k] * re[k] + im[k] * im[k]) / win[SLICE];
    }

    static Spectrum of(List<double[]> runs) {
        return of(runs, null);
    }

    /** Optional display bins share the recording analysis's accepted slices and PSD (WindowFeatures, compact 1..45 Hz spectrum). */
    static Spectrum of(List<double[]> runs, float[] displayDb) {
        Spectrum cs = new Spectrum();
        if (runs == null || runs.isEmpty()) return cs;
        final double fs = FS;
        int nperseg = SLICE;
        List<double[]> qualifying = new ArrayList<>();
        int totalLen = 0;
        for (double[] r : runs) {
            if (r != null && r.length >= nperseg) {
                qualifying.add(r);
                totalLen += r.length;
            }
        }
        if (qualifying.isEmpty() || totalLen < nperseg) return cs;

        double mean = 0;
        for (double[] r : qualifying) {
            for (double v : r) mean += v;
        }
        mean /= totalLen;

        double[] pooled = new double[totalLen];
        List<double[]> centeredRuns = new ArrayList<>(qualifying.size());
        double var = 0;
        int pIdx = 0;
        for (double[] r : qualifying) {
            double[] c = new double[r.length];
            for (int i = 0; i < r.length; i++) {
                double v = r[i] - mean;
                c[i] = v;
                pooled[pIdx++] = v;
                var += v * v;
            }
            centeredRuns.add(c);
        }
        if (Math.sqrt(var / totalLen) < 1e-6) return cs;

        double[] sorted = pooled.clone();
        Arrays.sort(sorted);
        double med = sorted.length % 2 == 1 ? sorted[sorted.length / 2]
            : 0.5 * (sorted[sorted.length / 2 - 1] + sorted[sorted.length / 2]);
        double[] absDev = new double[totalLen];
        for (int i = 0; i < totalLen; i++) absDev[i] = Math.abs(pooled[i] - med);
        Arrays.sort(absDev);
        double mad = (absDev.length % 2 == 1 ? absDev[absDev.length / 2]
            : 0.5 * (absDev[absDev.length / 2 - 1] + absDev[absDev.length / 2])) * 1.4826;
        double spikeLimit = Math.max(180.0, 6.5 * Math.max(1.0, mad));

        int step = nperseg / 2;
        double[] win = hann();

        int bins = nperseg / 2 + 1;
        double df = fs / nperseg;
        double[] psdClean = new double[bins];
        double[] segPsd = new double[bins];
        double[] re = new double[nperseg];
        double[] im = new double[nperseg];

        int totalSeg = 0;
        int cleanSeg = 0;
        int cleanUnion = 0;
        for (double[] x : centeredRuns) {
            int coveredEnd = 0;
            for (int start = 0; start <= x.length - nperseg; start += step) {
                double segMin = Double.POSITIVE_INFINITY;
                double segMax = Double.NEGATIVE_INFINITY;
                double maxDev = 0;
                for (int i = 0; i < nperseg; i++) {
                    double v = x[start + i];
                    if (v < segMin) segMin = v;
                    if (v > segMax) segMax = v;
                    double d = Math.abs(v - med);
                    if (d > maxDev) maxDev = d;
                }
                power(x, start, win, re, im, segPsd);

                double segEeg = 0;
                double segEmg = 0;
                for (int k = 0; k < bins; k++) {
                    double p = segPsd[k];
                    double f = k * df;
                    if (!notched(f)) {
                        if (f >= 1.0 && f <= 45.0) segEeg += p;
                        else if (f >= 52.0 && f <= 98.0) segEmg += p;
                    }
                }
                totalSeg++;
                double segEmgRatio = segEeg > 1e-9 ? (segEmg / segEeg) : 99.0;
                boolean segOk = (maxDev <= spikeLimit) && ((segMax - segMin) <= 2400.0) && (segEmgRatio <= 1.6);
                if (segOk) {
                    for (int k = 0; k < bins; k++) psdClean[k] += segPsd[k];
                    cleanSeg++;
                    cleanUnion += start + nperseg - Math.max(start, coveredEnd);
                    coveredEnd = start + nperseg;
                }
            }
        }
        if (totalSeg == 0) return cs;

        cs.totalSubwindows = totalSeg;
        cs.cleanSubwindows = cleanSeg;
        cs.cleanUnionSamples = cleanUnion;
        cs.cleanSubwindowFrac = round((double) cleanSeg / totalSeg, 4);
        // Never fall back to rejected slices: no clean slice means no spectrum.
        if (cleanSeg < 1) return cs;

        double[] psd = psdClean;
        for (int k = 0; k < bins; k++) psd[k] /= cleanSeg;

        double total1to45 = 0;
        double deltaPow = 0;
        double rhythmTotal = 0; // 4-45 Hz, without delta
        double emgPow = 0;
        double[] bandPow = new double[6]; // theta, low alpha, high alpha, low beta, high beta, low gamma
        double[] lo = {4.0, 8.0, 10.0, 13.0, 20.0, 30.0};
        double[] hi = {8.0, 10.0, 13.0, 20.0, 30.0, 45.0};

        for (int k = 0; k < bins; k++) {
            double f = k * df;
            if (notched(f)) continue;
            double p = psd[k];
            if (f >= 1.0 && f <= 45.0) total1to45 += p;
            if (f >= 1.0 && f < 4.0) deltaPow += p;
            if (f >= 4.0 && f <= 45.0) rhythmTotal += p;
            if (f >= 52.0 && f <= 98.0) emgPow += p;
            for (int b = 0; b < 6; b++) {
                if (f >= lo[b] && (b == 5 ? f <= hi[b] : f < hi[b])) bandPow[b] += p;
            }
        }
        if (total1to45 <= 1e-12 || rhythmTotal <= 1e-12) return cs;

        cs.valid = true;
        if (displayDb != null) {
            for (int hz = 1; hz <= 45; hz++) {
                // At 0.5 Hz resolution the two bins in [hz - .5, hz + .5) are 2*hz-1 and 2*hz.
                double average = (psd[2 * hz - 1] + psd[2 * hz]) * 0.5;
                double relative = average / (rhythmTotal / 41.0 + 1e-12);
                displayDb[hz - 1] = (float) Math.max(-20, Math.min(20, 10 * Math.log10(Math.max(1e-4, relative))));
            }
        }
        cs.deltaShare = round(deltaPow / total1to45, 5);
        cs.rhythmTheta = round(bandPow[0] / rhythmTotal, 5);
        cs.rhythmLowAlpha = round(bandPow[1] / rhythmTotal, 5);
        cs.rhythmHighAlpha = round(bandPow[2] / rhythmTotal, 5);
        cs.rhythmLowBeta = round(bandPow[3] / rhythmTotal, 5);
        cs.rhythmHighBeta = round(bandPow[4] / rhythmTotal, 5);
        cs.rhythmLowGamma = round(bandPow[5] / rhythmTotal, 5);
        cs.alphaTotal = round(cs.rhythmLowAlpha + cs.rhythmHighAlpha, 5);
        cs.betaTotal = round(cs.rhythmLowBeta + cs.rhythmHighBeta, 5);
        cs.alphaTheta = round((cs.alphaTotal + 1e-4) / (cs.rhythmTheta + 1e-4), 4);
        cs.betaAlpha = round((cs.betaTotal + 1e-4) / (cs.alphaTotal + 1e-4), 4);
        cs.emgRatio = round(emgPow / (rhythmTotal + 1e-9), 5);

        // The 1/f trend, a straight line in log-log over 4-7.5 Hz and 13.5-35 Hz (the alpha peak left out).
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        int sn = 0;
        for (int k = 1; k < bins; k++) {
            double f = k * df;
            if (((f >= 4.0 && f <= 7.5) || (f >= 13.5 && f <= 35.0)) && !notched(f) && psd[k] > 1e-12) {
                double lx = Math.log10(f);
                double ly = Math.log10(psd[k]);
                sx += lx; sy += ly; sxx += lx * lx; sxy += lx * ly;
                sn++;
            }
        }
        double aperiodicIntercept = Double.NaN;
        if (sn >= 5) {
            double den = sn * sxx - sx * sx;
            if (Math.abs(den) > 1e-9) {
                double slopeVal = (sn * sxy - sx * sy) / den;
                cs.aperiodicSlope = round(slopeVal, 4);
                aperiodicIntercept = (sy - slopeVal * sx) / sn;
            }
        }

        // The alpha peak (7.5-13.5 Hz): a real local peak at least 1.5 dB over the 1/f trend, so that
        // a bare 1/f slope does not report a false peak at the 7.5 Hz edge.
        int bestK = -1;
        double bestPromDb = -1e9;
        int loEdgeK = Math.max(1, (int) Math.floor(7.5 / df));
        int hiEdgeK = Math.min(bins - 1, (int) Math.ceil(13.5 / df));
        double edgeFallback = 0.5 * (Math.max(1e-12, psd[loEdgeK]) + Math.max(1e-12, psd[hiEdgeK]));
        for (int k = 1; k < bins - 1; k++) {
            double f = k * df;
            if (f <= 7.5 || f >= 13.5) continue;
            if (!(psd[k] > psd[k - 1] && psd[k] > psd[k + 1])) continue;
            if (psd[k] <= 1e-12) continue;
            double expectedLog10 = !Double.isNaN(aperiodicIntercept)
                ? (aperiodicIntercept + cs.aperiodicSlope * Math.log10(f))
                : Math.log10(edgeFallback);
            double promDb = 10.0 * (Math.log10(psd[k]) - expectedLog10);
            if (promDb > bestPromDb) {
                bestPromDb = promDb;
                bestK = k;
            }
        }
        if (bestK >= 0 && bestPromDb >= 1.5) {
            double peakF = bestK * df;
            double y1 = psd[bestK - 1], y2 = psd[bestK], y3 = psd[bestK + 1];
            double d2 = (y1 - 2.0 * y2 + y3);
            if (Math.abs(d2) > 1e-12) {
                double delta = 0.5 * (y1 - y3) / d2;
                if (Math.abs(delta) <= 0.5) peakF = (bestK + delta) * df;
            }
            cs.iafHz = round(peakF, 2);
        }

        // Spectral entropy over 4-45 Hz, 0 to 1.
        double h = 0;
        int pCount = 0;
        for (int k = 0; k < bins; k++) {
            double f = k * df;
            if (f >= 4.0 && f <= 45.0 && !notched(f)) {
                double p = psd[k] / rhythmTotal;
                if (p > 1e-12) {
                    h -= p * Math.log(p);
                    pCount++;
                }
            }
        }
        if (pCount > 1) cs.spectralEntropy = round(h / Math.log(pCount), 5);
        return cs;
    }

    /** A value against the reference in dB, kept within -20 and 20. Positive means higher than the reference. */
    static double dbRatio(double value, double referenceValue) {
        if (Double.isNaN(value) || Double.isNaN(referenceValue) || value < 0.0 || referenceValue < 0.0) return Double.NaN;
        double db = 10.0 * Math.log10((value + 1e-4) / (referenceValue + 1e-4));
        return round(Math.max(-20.0, Math.min(20.0, db)), 2);
    }

    /** How far the mix of rhythms moved between two spectra (0 is the same, about 0.35 is a large move). */
    static double rhythmDistance(Spectrum a, Spectrum b) {
        if (a == null || b == null || !a.valid || !b.valid) return Double.NaN;
        double d1 = a.rhythmTheta - b.rhythmTheta;
        double d2 = a.rhythmLowAlpha - b.rhythmLowAlpha;
        double d3 = a.rhythmHighAlpha - b.rhythmHighAlpha;
        double d4 = a.rhythmLowBeta - b.rhythmLowBeta;
        double d5 = a.rhythmHighBeta - b.rhythmHighBeta;
        return round(Math.sqrt(d1 * d1 + d2 * d2 + d3 * d3 + d4 * d4 + d5 * d5), 4);
    }

    static boolean notched(double f) {
        return (f >= 48.5 && f <= 51.5) || (f >= 98.5 && f <= 101.5);
    }

    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double tr = re[i]; re[i] = re[j]; re[j] = tr;
                double ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2.0 * Math.PI / len;
            double wlenRe = Math.cos(ang), wlenIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double wRe = 1.0, wIm = 0.0;
                int half = len >> 1;
                for (int j = 0; j < half; j++) {
                    double uRe = re[i + j], uIm = im[i + j];
                    double vRe = re[i + j + half] * wRe - im[i + j + half] * wIm;
                    double vIm = re[i + j + half] * wIm + im[i + j + half] * wRe;
                    re[i + j] = uRe + vRe;
                    im[i + j] = uIm + vIm;
                    re[i + j + half] = uRe - vRe;
                    im[i + j + half] = uIm - vIm;
                    double nextWRe = wRe * wlenRe - wIm * wlenIm;
                    wIm = wRe * wlenIm + wIm * wlenRe;
                    wRe = nextWRe;
                }
            }
        }
    }

    // ---- small number helpers used across the core ----

    static double round(double v, int digits) {
        double p = Math.pow(10, digits);
        return Math.round(v * p) / p;
    }

    static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
    static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }

    static double median(List<Double> values, double fallback) {
        if (values == null || values.isEmpty()) return fallback;
        List<Double> copy = new ArrayList<>(values);
        Collections.sort(copy);
        int mid = copy.size() / 2;
        return copy.size() % 2 == 1 ? copy.get(mid) : (copy.get(mid - 1) + copy.get(mid)) / 2.0;
    }

    static double mean(List<Double> values) {
        double s = 0;
        for (double v : values) s += v;
        return s / values.size();
    }
}
