package gr.fourthway.brainlink2;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns the stream of the headset (samples, chip summaries, head angles) into one value set per
 * second. The maths is the first app's (SignalState), number for number; live feedback, heart rate,
 * HRV and temperature are not carried over.
 *
 * Not thread-safe: the caller feeds it and closes each second from one thread.
 */
final class SecondStats {
    /** A head that turns less than this many degrees per second counts as still. */
    static final double MOTION_FLOOR_DEG_S = 3.0;
    /** Head-angle frames come about every 350 ms; after a longer silence the next frame starts afresh. */
    private static final long POSTURE_GAP_MS = 2000L;

    /** One second of signal, as it goes into the recording. */
    static final class Second implements Cloneable {
        long atMs;
        long durationMs;
        boolean subscribed;
        int rawCount;
        int rawMin;
        int rawMax;
        double rawRms;
        double emgProxy;
        int blinks;
        int summaryCount;
        int gravityCount;
        boolean contactGood;
        boolean dataSufficient;
        int poorSignal = -1;
        long poorSignalAgeMs = -1;
        int attention = -1;
        int meditation = -1;
        int[] bands;
        int ap = -1;
        int grind = -1;
        int grindCount;
        long grindAgeMs = -1;
        int batteryPct = -1;
        /** Head angles in whole degrees: x pitch (nodding), y yaw, z roll. headMotion is degrees per second. */
        boolean hasGravity;
        int gravX, gravY, gravZ;
        double headMotion;
        double alphaThetaRatio = Double.NaN;
        double betaAlphaRatio = Double.NaN;
        double spectralEntropy = Double.NaN;
        /** The samples of this second, for the reference. */
        short[] samples;

        private int heard;

        private Second copy() {
            try { return (Second) super.clone(); }  // samples and chip bands are immutable once this second closes
            catch (CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
        }

        /** newConnection() already clears brain, contact, posture and artifact state; sinceConnection()
         * masks sensors not yet heard on this connection (hiding batteryPct on Live until it speaks). */
        Second sinceConnection() {
            Second s = copy();
            if ((heard & CONTACT) == 0) {
                s.poorSignal = -1;
                s.poorSignalAgeMs = -1;
                s.contactGood = s.dataSufficient = false;
            }
            if ((heard & BANDS) == 0) {
                s.bands = null;
                s.alphaThetaRatio = s.betaAlphaRatio = s.spectralEntropy = Double.NaN;
            }
            if ((heard & ATTENTION) == 0) s.attention = -1;
            if ((heard & MEDITATION) == 0) s.meditation = -1;
            if ((heard & AP) == 0) s.ap = -1;
            if ((heard & GRIND) == 0) {
                s.grind = -1;
                s.grindCount = 0;
                s.grindAgeMs = -1;
            }
            if ((heard & BATTERY) == 0) s.batteryPct = -1;
            if ((heard & ANGLES) == 0) {
                s.hasGravity = false;
                s.gravX = s.gravY = s.gravZ = 0;
                s.headMotion = 0;
            }
            return s;
        }

        /** The part of the "eeg_window" record that comes from the signal, with the first app's keys and rounding. */
        Map<String, Object> row() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("duration_ms", durationMs);
            row.put("subscribed", subscribed);
            row.put("raw_count", rawCount);
            row.put("contact_good", contactGood);
            row.put("data_sufficient", dataSufficient);
            row.put("summary_count", summaryCount);
            row.put("raw_min", rawCount > 0 ? (Object) rawMin : null);
            row.put("raw_max", rawCount > 0 ? (Object) rawMax : null);
            row.put("raw_rms", rawCount > 0 ? (Object) Spectrum.round2(rawRms) : null);
            row.put("emg_proxy", rawCount > 0 ? (Object) Spectrum.round2(emgProxy) : null);
            row.put("blinks", blinks);
            row.put("poor_signal", poorSignal >= 0 ? (Object) poorSignal : null);
            row.put("quality_age_ms", poorSignalAgeMs >= 0 ? (Object) poorSignalAgeMs : null);
            row.put("attention", attention > 0 ? (Object) attention : null);
            row.put("meditation", meditation > 0 ? (Object) meditation : null);
            row.put("ap", ap >= 0 ? (Object) ap : null);
            row.put("grind", grind >= 0 ? (Object) grind : null);
            row.put("grind_count", grindCount);
            row.put("grind_age_ms", grindAgeMs >= 0 ? (Object) grindAgeMs : null);
            row.put("battery_pct", batteryPct >= 0 ? (Object) batteryPct : null);
            row.put("alpha_theta_ratio", Double.isNaN(alphaThetaRatio) ? null : (Object) Spectrum.round3(alphaThetaRatio));
            row.put("beta_alpha_ratio", Double.isNaN(betaAlphaRatio) ? null : (Object) Spectrum.round3(betaAlphaRatio));
            row.put("spectral_entropy", Double.isNaN(spectralEntropy) ? null : (Object) Spectrum.round3(spectralEntropy));
            if (bands != null) row.put("bands", bands);
            if (hasGravity) {
                row.put("gravity", Json.of(
                    "x", gravX, "y", gravY, "z", gravZ,
                    "motion", Spectrum.round2(headMotion),
                    "pitch_deg", Spectrum.round1(gravX),
                    "yaw_deg", Spectrum.round1(gravY),
                    "roll_deg", Spectrum.round1(gravZ),
                    "frames", gravityCount));
            }
            return row;
        }
    }

    private short[] buf = new short[1024];
    private int count, min, max, blinks;
    private double sum, sumSq, diffSq;
    private int summaries, grinds, gravities;
    private int prevRaw;
    private boolean hasPrevRaw;
    // Slow-deflection detector (blinks, large eye movements): a fast average minus a slow one.
    private double fast, slow, slowDev = 25.0;
    private int warmup, cooldown;

    private int poorSignal = -1, attention = -1, meditation = -1, ap = -1, grind = -1, batteryPct = -1;
    private int[] bands;
    private long tQuality = -1, tAtt = -1, tMed = -1, tBands = -1, tAp = -1, tGrind = -1, tBattery = -1, tGrav = -1;
    private int gravX, gravY, gravZ, prevGX, prevGY, prevGZ;
    private boolean hasPrevG;
    private double gravDeltaSum;

    // Which sensor readings belong to this connection (several packets may share one millisecond).
    private static final int CONTACT = 1, ATTENTION = 2, MEDITATION = 4, BANDS = 8, AP = 16, GRIND = 32, BATTERY = 64, ANGLES = 128;
    private int heard;

    /** Clears brain, contact, posture and artifact state on reconnect; batteryPct stays 30 s for capture parity (masked on Live via heard = 0). */
    void newConnection() {
        heard = 0;
        grinds = 0;
        poorSignal = attention = meditation = ap = grind = -1; // batteryPct / tBattery kept for 30 s stall-reconnect capture parity
        bands = null;
        tQuality = tAtt = tMed = tBands = tAp = tGrind = tGrav = -1;
        hasPrevRaw = hasPrevG = false;
        fast = slow = 0;
        slowDev = 25.0;
        warmup = cooldown = 0;
    }

    /** Forgets everything, as after a new connection. */
    void reset() {
        clearSecond();
        poorSignal = attention = meditation = ap = grind = batteryPct = -1;
        bands = null;
        tQuality = tAtt = tMed = tBands = tAp = tGrind = tBattery = tGrav = -1;
        hasPrevRaw = false;
        hasPrevG = false;
        fast = 0;
        slow = 0;
        slowDev = 25.0;
        warmup = 0;
        cooldown = 0;
    }

    /** Empties the running second and keeps what goes across seconds (the detector, the last values). */
    void clearSecond() {
        count = min = max = blinks = 0;
        sum = sumSq = diffSq = 0;
        summaries = grinds = gravities = 0;
        gravDeltaSum = 0;
    }

    void raw(int value) {
        if (count >= buf.length) buf = Arrays.copyOf(buf, buf.length * 2);
        buf[count] = (short) value;
        if (count == 0) { min = value; max = value; }
        else { if (value < min) min = value; if (value > max) max = value; }
        count++;
        sum += value;
        sumSq += (double) value * value;
        if (hasPrevRaw) {
            double d = value - prevRaw;
            diffSq += d * d;
        }
        prevRaw = value;
        hasPrevRaw = true;

        fast = fast * 0.96 + value * 0.04;
        slow = slow * 0.996 + value * 0.004;
        double gap = Math.abs(fast - slow);
        slowDev = slowDev * 0.998 + gap * 0.002;
        if (warmup <= 512) warmup++;
        if (cooldown > 0) {
            cooldown--;
        } else if (warmup > 512 && gap > Math.max(80.0, 4.5 * slowDev)) {
            blinks++;
            cooldown = 154; // about 300 ms before the next one can count
        }
    }

    void summary(long nowMs, Frames.Summary s) {
        summaries++;
        if (s.poorSignal >= 0) { poorSignal = s.poorSignal; tQuality = nowMs; heard |= CONTACT; }
        if (s.attention >= 0) { attention = s.attention; tAtt = nowMs; heard |= ATTENTION; }
        if (s.meditation >= 0) { meditation = s.meditation; tMed = nowMs; heard |= MEDITATION; }
        if (s.bands != null) { bands = s.bands.clone(); tBands = nowMs; heard |= BANDS; }
        if (s.ap >= 0) { ap = s.ap; tAp = nowMs; heard |= AP; }
        if (s.grind >= 0) { grinds++; grind = s.grind; tGrind = nowMs; heard |= GRIND; }
        if (s.batteryCapacity >= 0) { batteryPct = s.batteryCapacity; tBattery = nowMs; heard |= BATTERY; }
    }

    void gravity(long nowMs, int x, int y, int z) {
        // Three zeros are the headset's way of saying "no posture". Taking them for an angle would
        // count the jump back to zero as a turn of the head.
        if (x == 0 && y == 0 && z == 0) {
            hasPrevG = false;
            return;
        }
        gravities++;
        if (hasPrevG && tGrav >= 0 && nowMs - tGrav <= POSTURE_GAP_MS) {
            double dx = angleStep(x - prevGX), dy = angleStep(y - prevGY), dz = angleStep(z - prevGZ);
            gravDeltaSum += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        prevGX = x; prevGY = y; prevGZ = z;
        gravX = x; gravY = y; gravZ = z;
        hasPrevG = true;
        tGrav = nowMs;
        heard |= ANGLES;
    }

    /** The shorter way round between two angles: from 179 to -179 degrees is 2, not 358. */
    static double angleStep(int difference) {
        int d = difference % 360;
        if (d > 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    private static boolean fresh(boolean subscribed, long t, long now, long maxAge) {
        return subscribed && t >= 0 && now - t < maxAge;
    }

    /** Closes the running second and starts the next one. */
    Second close(long nowMs, long durationMs, boolean subscribed) {
        Second s = new Second();
        s.heard = heard;
        s.atMs = nowMs;
        s.durationMs = durationMs;
        s.subscribed = subscribed;
        s.rawCount = count;
        s.rawMin = min;
        s.rawMax = max;
        s.blinks = blinks;
        s.summaryCount = summaries;
        s.grindCount = grinds;
        s.gravityCount = gravities;
        if (count > 0) {
            double mean = sum / count;
            s.rawRms = Math.sqrt(Math.max(0.0, (sumSq / count) - mean * mean));
            s.emgProxy = Math.sqrt(diffSq / Math.max(1, count));
            s.samples = Arrays.copyOf(buf, count);
        } else {
            hasPrevRaw = false;
            warmup = 0;
        }
        if (fresh(subscribed, tQuality, nowMs, 3500)) {
            s.poorSignal = poorSignal;
            s.poorSignalAgeMs = Math.max(0L, nowMs - tQuality);
        }
        if (fresh(subscribed, tAtt, nowMs, 3500) && attention > 0) s.attention = attention;
        if (fresh(subscribed, tMed, nowMs, 3500) && meditation > 0) s.meditation = meditation;
        if (fresh(subscribed, tBands, nowMs, 3500) && bands != null) {
            s.bands = bands.clone();
            chipRatios(s);
        }
        if (fresh(subscribed, tAp, nowMs, 10000)) s.ap = ap;
        if (fresh(subscribed, tGrind, nowMs, 10000)) {
            s.grind = grind;
            s.grindAgeMs = Math.max(0L, nowMs - tGrind);
        }
        if (fresh(subscribed, tBattery, nowMs, 30000)) s.batteryPct = batteryPct;
        if (fresh(subscribed, tGrav, nowMs, 5000)) {
            s.hasGravity = true;
            s.gravX = gravX; s.gravY = gravY; s.gravZ = gravZ;
            s.headMotion = gravDeltaSum / (Math.max(200L, durationMs) / 1000.0);
        }
        // Contact (the chip says the skin contact is good) is separate from having enough samples.
        s.contactGood = subscribed && s.poorSignal == 0;
        s.dataSufficient = s.contactGood && Windows.dense(s.rawCount, Math.max(200L, durationMs)) && durationMs <= 2500L;
        clearSecond();
        return s;
    }

    /** Ratios and entropy from the chip's eight band powers. */
    private static void chipRatios(Second s) {
        double total = 0;
        for (int b : s.bands) total += Math.max(0, b);
        if (total <= 0) return;
        double theta = s.bands[1];
        double alpha = s.bands[2] + s.bands[3];
        double beta = s.bands[4] + s.bands[5];
        s.alphaThetaRatio = (alpha + 1.0) / (theta + 1.0);
        s.betaAlphaRatio = (beta + 1.0) / (alpha + 1.0);
        double h = 0;
        for (int b : s.bands) {
            double p = b / total;
            if (p > 1e-12) h -= p * Math.log(p);
        }
        s.spectralEntropy = h / Math.log(8.0);
    }
}
