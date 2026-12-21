package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The 20 reference recordings: short recordings check all fields against the frozen 10 s windows,
 * and >15 min recordings verify full-window spectral coverage without the old 16 s cap.
 */
final class EngineSuite {
    /** Fields of the first app's report that this app does not have. In the reference they are always empty. */
    private static final String[] NOT_CARRIED = {"\"notes\": [],", "\"review\": null,"};

    static void run() throws Exception {
        synthetic();
        if (!new File(Suites.root, "reference/expected").isDirectory()
                || !new File(Suites.root, "recordings/old-app").isDirectory()) return;
        List<File> expected = Suites.sorted(new File(Suites.root, "reference/expected"), ".json");
        Suites.check(expected.size() == 20, "20 frozen results are present, found " + expected.size());
        int windows = 0, shortCount = 0, longCount = 0;
        for (File f : expected) {
            String stem = f.getName().replaceFirst("\\.json$", "");
            Summary got = Summary.of(Suites.recording(stem));
            if (got.windowSizeMs <= 10_000L) {
                shortCount++;
                windows += same(stem, f, got);
            } else {
                longCount++;
                windows += checkLong(stem, f, got);
            }
        }
        Suites.check(shortCount == 12 && longCount == 8, "12 <=15-min and 8 >15-min reference recordings, got " + shortCount + " and " + longCount);
        Suites.check(windows == 775, "775 windows compared, got " + windows);

        // A waveform too long for memory is read from disk piece by piece: the result must not change.
        for (String stem : new String[]{"20261204-144409-ee7fd358", "variant-long-20261202-192549"}) {
            Summary memSummary = Summary.of(Suites.recording(stem));
            long keep = Recording.Wave.maxInMemoryBytes;
            Summary diskSummary;
            Recording.Wave.maxInMemoryBytes = 0L;
            try {
                diskSummary = Summary.of(Suites.recording(stem));
            } finally {
                Recording.Wave.maxInMemoryBytes = keep;
            }
            Suites.check(Dump.of(stem, diskSummary).equals(Dump.of(stem, memSummary)),
                stem + ": disk-streamed waveform equals in-memory waveform");
            if (memSummary.windowSizeMs <= 10_000L) {
                same(stem, new File(Suites.root, "reference/expected/" + stem + ".json"), diskSummary);
            }
        }

        // The JSON form reads back and holds the same headline numbers.
        Summary s = Summary.of(Suites.recording("20261204-144409-ee7fd358"));
        Map<String, Object> back = Json.object(s.toJson());
        Suites.check(Json.dbl(back, "cleanPercent", -1) == s.cleanPercent, "summary JSON keeps cleanPercent");
        Suites.check(((List<?>) back.get("windows")).size() == s.windows.size(), "summary JSON keeps every window");
        Suites.check(s.toJson().equals(Summary.of(Suites.recording("20261204-144409-ee7fd358")).toJson()),
            "the same recording gives the same summary text twice");
    }

    private static void synthetic() throws Exception {
        File dir = Files.createTempDirectory("fw2-engine-").toFile();
        long limit = Recording.Wave.maxInMemoryBytes;
        try {
            Summary partial = Summary.of(AiSuite.syntheticLong(dir, "partial", 12));
            Suites.check(partial.windows.size() == 2 && partial.baselineUsed.cleanSeconds == 12,
                "a clean two-second final window adds only two seconds to the self-reference");
            for (int seconds : new int[]{300,960,3660}) {
                String stem = "clean-" + seconds;
                File f = AiSuite.syntheticLong(dir, stem, seconds);
                Summary s = Summary.of(f);
                int size = seconds == 300 ? 10 : seconds == 960 ? 30 : 60;
                Suites.check(s.complete && s.cleanPercent == 100 && s.windowSizeMs == size * 1000
                    && s.windows.size() == seconds / size && s.baselineUsed.cleanSeconds == seconds,
                    "full spectral coverage and self-reference in seconds for " + seconds + " s");
                Recording.Wave.maxInMemoryBytes = 0;
                Suites.check(Dump.of(stem, s).equals(Dump.of(stem, Summary.of(f))), "disk and memory agree for " + seconds + " s");
                Recording.Wave.maxInMemoryBytes = limit;
            }
            Summary tail = Summary.of(AiSuite.syntheticLong(dir, "stub", 21));
            Suites.check(tail.windows.size() == 2 && tail.cleanPercent == 95.2 && tail.signalPercent == 95.2,
                "one dropped second still counts in the 21-second denominator");
            Map<String,Object> legacy = Json.obj(Json.object(Dump.of("stub", tail)), "report");
            for (String field : new String[]{"cleanPercent", "analyzedCleanPercent", "signalPercent", "settledPercent"})
                legacy.put(field, 100.0);
            adjust(legacy, tail, 21000L);
            Suites.check(legacy.equals(Json.obj(Json.object(Dump.of("stub", tail)), "report")),
                "short golden comparison preserves unrelated fields");
            File noisy = InsightsSuite.file(dir, "noisy", "sitting", "nn", false, "", 25, "participant");
            String chip = Suites.text(noisy).replace("\"summary_count\":1",
                "\"summary_count\":1,\"alpha_theta_ratio\":2,\"beta_alpha_ratio\":3,\"spectral_entropy\":0.75");
            Files.write(noisy.toPath(), chip.getBytes(StandardCharsets.UTF_8));
            File muscle = InsightsSuite.file(dir, "muscle", "sitting", "ss", true, "", 25, "participant");
            Files.write(muscle.toPath(), Suites.text(muscle).replace("\"summary_count\":1",
                "\"summary_count\":1,\"gravity\":{\"motion\":40}").getBytes(StandardCharsets.UTF_8));
            Summary dirty = Summary.of(muscle);
            Suites.check(dirty.noisyPercent == 100 && dirty.windows.get(0).hasRawSpectrum
                && Double.isNaN(dirty.medianAlphaTheta) && Double.isNaN(dirty.medianBetaAlpha) && Double.isNaN(dirty.medianEntropy),
                "measurable but noisy spectra cannot supply fallback medians");
            Summary n = Summary.of(noisy);
            Suites.check(n.noisyPercent == 100 && Double.isNaN(n.medianAlphaTheta) && Double.isNaN(n.medianBetaAlpha)
                && Double.isNaN(n.medianEntropy), "no chip fallback for noise");
            Files.delete(Recording.waveFile(noisy).toPath());
            Summary u = Summary.of(noisy);
            Suites.check(u.unavailablePercent == 100 && u.medianAlphaTheta == 2 && u.medianBetaAlpha == 3
                && u.medianEntropy == 0.75, "chip ratios retained when waveform unavailable");
            File mixed = InsightsSuite.file(dir, "mixed", "sitting", "sss", true, "", 25, "participant");
            Files.delete(Recording.waveFile(mixed).toPath());
            Recording rec = Recording.read(mixed);
            for (Recording.Row row : rec.rows) {
                int i = (int) ((row.elapsedMs - 1) / 10000);
                row.headMotion = i == 0 ? 40 : 0;
                row.alphaTheta = 1 + .25 * i;
                row.betaAlpha = 2 - .25 * i;
                row.entropy = .5 + .125 * i;
            }
            Summary m = Summary.of(mixed, rec);
            Map<String,Object> frozen = Json.obj(Json.object(Dump.of("mixed", m)), "report");
            frozen.put("medianAlphaTheta", 1.25);
            frozen.put("medianBetaAlpha", 1.75);
            frozen.put("medianEntropy", .625);
            adjust(frozen, m, 30000L);
            Suites.check(Windows.NOISY.equals(m.windows.get(0).state) && m.unavailableMs == 20000L
                && frozen.get("medianAlphaTheta").equals(1.38) && frozen.get("medianBetaAlpha").equals(1.63)
                && frozen.get("medianEntropy").equals(.688), "frozen chip medians exclude the first noisy window");
            double[] sine = new double[5120];
            for (int i = 0; i < sine.length; i++) sine[i] = 40 * Math.sin(2 * Math.PI * 45 * i / 512);
            Spectrum band = Spectrum.of(java.util.Collections.singletonList(sine));
            Suites.check(band.valid && band.rhythmLowGamma == 1.0, "45 Hz is included in low gamma");
        } finally {
            Recording.Wave.maxInMemoryBytes = limit;
            for (File f : dir.listFiles()) Files.delete(f.toPath());
            Files.delete(dir.toPath());
        }
    }

    private static int checkLong(String stem, File expectedFile, Summary got) throws Exception {
        Map<String, Object> frozen = Json.obj(Json.object(Suites.text(expectedFile)), "report");
        List<?> frozenWindows = frozen == null ? null : (List<?>) frozen.get("windows");
        Suites.check(frozen != null && frozenWindows != null && got.windows.size() == frozenWindows.size(),
            stem + ": long recording window count matches frozen metadata");
        Suites.check(frozen != null && got.durationMs == Json.lng(frozen, "durationMs", -1L)
            && got.windowSizeMs == Json.lng(frozen, "windowSizeMs", -1L)
            && got.complete == Json.bool(frozen, "complete", !got.complete)
            && got.truncatedOrMalformed == Json.bool(frozen, "truncatedOrMalformed", !got.truncatedOrMalformed)
            && got.baselineSource.equals(Json.str(frozen, "baselineSource", "")),
            stem + ": long recording structural metadata matches frozen reference");
        if (frozen != null && (stem.equals("20261201-185341-40d26245") || stem.equals("variant-long-20261202-192549"))) {
            double v1CleanPercent = Json.dbl(frozen, "cleanPercent", 100.0);
            Suites.check(got.cleanPercent > v1CleanPercent + 10.0,
                stem + ": full long-window analysis exceeds v1 16 s cap by >10 percentage points");
        }
        return got.windows.size();
    }

    /** Compares one recording and returns its number of windows. */
    private static int same(String stem, File expectedFile, Summary got) throws Exception {
        String expected = Suites.text(expectedFile);
        for (String line : NOT_CARRIED) {
            int at = expected.indexOf("\n" + line + "\n");
            Suites.check(at >= 0, stem + ": the reference has an empty " + line);
            if (at >= 0) expected = expected.substring(0, at) + expected.substring(at + line.length() + 1);
        }
        Map<String,Object> before = Json.object(expected), after = Json.object(Dump.of(stem, got));
        long elapsed = 0;
        for (Recording.Row row : Recording.read(Suites.recording(stem)).rows) elapsed += Math.max(0L,row.durationMs);
        adjust(Json.obj(before, "report"), got, Math.max(elapsed, got.durationMs));
        Suites.check(after.equals(before), "all short-recording fields match after the v2.1 corrections (" + stem + ")");
        return got.windows.size();
    }

    private static void addFinite(List<Double> values, Map<String,Object> window, String field) {
        double value = Json.dbl(window, field, Double.NaN);
        if (Double.isFinite(value)) values.add(value);
    }

    @SuppressWarnings("unchecked")
    private static void adjust(Map<String,Object> old, Summary got, long elapsed) {
        List<Map<String,Object>> windows = (List<Map<String,Object>>) old.get("windows");
        if (windows.size() != got.windows.size()) return;

        // Without a clean window, reconstruct the chip medians from the frozen windows alone.
        int cleanCount = 0;
        boolean hasNoisy = false;
        List<Double> ats = new ArrayList<>(), bas = new ArrayList<>(), ents = new ArrayList<>();
        for (Map<String,Object> w : windows) {
            Object state = w.get("state");
            if (Windows.NOISY.equals(state)) { hasNoisy = true; continue; }
            if (Windows.NO_SIGNAL.equals(state)) continue;
            if (!Windows.UNAVAILABLE.equals(state)) cleanCount++;
            if (!Json.bool(w, "hasRawSpectrum", false)) {
                addFinite(ats, w, "alphaTheta");
                addFinite(bas, w, "betaAlpha");
                addFinite(ents, w, "spectralEntropy");
            }
        }
        if (cleanCount == 0 && hasNoisy) {
            old.put("medianAlphaTheta", ats.isEmpty() ? "NaN" : Spectrum.round2(Spectrum.median(ats, Double.NaN)));
            old.put("medianBetaAlpha", bas.isEmpty() ? "NaN" : Spectrum.round2(Spectrum.median(bas, Double.NaN)));
            old.put("medianEntropy", ents.isEmpty() ? "NaN" : Spectrum.round3(Spectrum.median(ents, Double.NaN)));
        }

        // Only the last band changes. The five rounded shares constrain the sixth to within
        // six half-units of the last digit. All five and every other window field still compare exactly.
        long covered = 0, signal = 0, noisy = 0;
        int count = 0;
        double gamma = 0;
        for (Windows.Window w : got.windows) {
            long ms = w.endMs - w.startMs;
            covered += ms;
            boolean noise = Windows.NOISY.equals(w.state);
            boolean clean = !noise && !Windows.UNAVAILABLE.equals(w.state) && !Windows.NO_SIGNAL.equals(w.state);
            if (!Windows.NO_SIGNAL.equals(w.state))
                signal += Math.min(ms, clean && w.hasRawSpectrum ? w.rawAvailMs : w.cleanBucketMs);
            if (noise) noisy += Math.min(ms, w.cleanBucketMs);
            if (!w.hasRawSpectrum) continue;
            Map<String,Object> frozen = windows.get(w.index);
            double total = w.rhythmTheta + w.rhythmLowAlpha + w.rhythmHighAlpha + w.rhythmLowBeta + w.rhythmHighBeta + w.rhythmLowGamma;
            Suites.check(Math.abs(total - 1) <= 0.00003001 && w.rhythmLowGamma >= Json.dbl(frozen, "rhythmLowGamma", Double.NaN),
                "low gamma adds only the missing boundary power");
            frozen.put("rhythmLowGamma", w.rhythmLowGamma);
            if (clean) { count++; gamma += w.rhythmLowGamma; }
        }
        if (count > 0) old.put("meanLowGammaShare", Math.round(1000.0 * (gamma / count)) / 1000.0);
        if (elapsed <= covered || covered == 0) return;
        String[] fields = {"signalPercent","cleanPercent","analyzedCleanPercent","noisyPercent","unavailablePercent",
            "settledPercent","activePercent","drowsyPercent"};
        long[] times = {signal,got.analyzedCleanMs,got.analyzedCleanMs,noisy,got.unavailableMs,got.settledMs,got.activeMs,got.drowsyMs};
        for (int i = 0; i < fields.length; i++) {
            Suites.check(Json.dbl(old,fields[i],-1) == Math.round(1000.0 * times[i] / covered) / 10.0,
                "unchanged numerator on the frozen window denominator");
            old.put(fields[i], Math.round(1000.0 * times[i] / elapsed) / 10.0);
        }
    }
}
