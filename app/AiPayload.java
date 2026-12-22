package gr.fourthway.brainlink2;

import java.io.File;
import java.util.*;
import java.util.regex.Pattern;
import static gr.fourthway.brainlink2.Insights.BucketSignature.median;

/** Allow-listed measurements and relative clocks, following SessionAnalyzer 1467–1688 and 1811–2020. */
final class AiPayload {
    // Free-form titles and notes can themselves contain a filename, a date or a wall clock.
    private static final String MONTH = "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?|(?:Ιαν|Φεβ|Μαρ|Απρ|Μα[ΐίι]|Ιου[νλ]|Αυγ|Σεπ|Οκτ|Νοε|Δεκ)\\p{L}*)";
    private static final String MERIDIEM = "(?:[ap]\\.?m\\.?|[πμ]\\.?μ\\.?)";
    private static final Pattern PERSONAL_TIME = Pattern.compile("(?iu)(?<!\\d)(?:(?:19|20)\\d{6}[-_]\\d{6}(?:-[a-f0-9]+)?(?:\\.jsonl)?"
        + "|(?:19|20)\\d\\d[-/.]\\d{1,2}[-/.]\\d{1,2}(?:T[\\d:.+Z-]+)?|\\d{1,2}[-/.]\\d{1,2}[-/.](?:\\d{4}|\\d{2})"
        + "|(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])"
        + "|\\d{1,2}[-/.\\s]+"+MONTH+"(?:[-/.\\s]+\\d{4})?|"+MONTH+"[-/.\\s]+\\d{1,2}(?:,?[-/.\\s]+\\d{4})?"
        + "|(?<![\\p{L}:])(?:0?[1-9]|1[0-2])\\s*"+MERIDIEM+"(?!\\p{L})"
        + "|[12]\\d{9}(?:\\d{3})?|(?:[01]?\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d)?(?:\\s*"+MERIDIEM+")?)(?!\\d)");

    private static String freeText(String text) { return text == null ? "" : PERSONAL_TIME.matcher(text).replaceAll("…"); }

    static Map<String,Object> build(Summary r, Review review, List<File> history, File current, File running) {
        Map<String,Object> root = new LinkedHashMap<>();
        long analyzedSec = (r.analyzedIntervalMs > 0L ? r.analyzedIntervalMs : r.durationMs) / 1000L;
        Map<String, Object> measuredChannels = Json.of(
            "raw_waveform", r.hasRawWaveform, "head_motion", r.hasMotionMeasurement,
            "forehead_emg", r.hasEmgMeasurement, "head_pitch", r.hasPitchMeasurement
        );
        root.put("session", Json.of(
            "title", freeText(r.title),
            "category", r.category,
            "duration_sec", r.durationMs / 1000L, "analyzed_interval_sec", analyzedSec,
            "complete", r.complete, "truncated_or_malformed", r.truncatedOrMalformed,
            "malformed_line_number", r.malformedLineNumber > 0 ? (Object) r.malformedLineNumber : null,
            "completeness_issue", r.completenessIssue,
            "measured_channels", measuredChannels,
            "eyes", Review.pick(review, review == null ? "" : review.eyes, r.eyes),
            "posture", Review.pick(review, review == null ? "" : review.posture, r.posture),
            "day_state", Review.pick(review, review == null ? "" : review.dayState, r.dayState),
            "baseline_task", r.baselineTask, "baseline_mode", r.baselineMode,
            "baseline_source", r.baselineSource,
            "baseline_retrospective", r.baselineRetrospective,
            "baseline_age_days", r.baselineAgeMs >= 0 ? (Object) (r.baselineAgeMs / 86_400_000L) : null,
            "baseline_other_conditions", r.baselineOtherConditions,
            "device_kind", r.deviceKind,
            "sensor_hardware", hardware(r.deviceKind)
        ));
        if (r.baselineUsed != null) {
            // The age goes as whole days above; the exact date and time stay on the phone.
            Map<String, Object> base = r.baselineUsed.toJson();
            base.remove("created_unix_ms");
            if (review != null && review.explicit) {
                if (review.eyes.isEmpty()) base.put("eyes", "");
                if (review.posture.isEmpty()) base.put("posture", "");
                if (review.dayState.isEmpty()) base.put("day_state", "");
            }
            root.put("baseline", base);
        }
        root.put("summary", Json.of(
            "contact_percent", r.contactPercent, "contact_sec", r.contactMs / 1000L,
            "captured_waveform_percent", r.capturedPercent, "captured_waveform_sec", r.capturedMs / 1000L,
            "analyzed_clean_percent", r.analyzedCleanPercent, "analyzed_clean_sec", r.analyzedCleanMs / 1000L,
            "qualifying_2s_spectra", r.qualifying2sSpectra,
            "signal_coverage_percent", r.signalPercent,
            "clean_percent", r.cleanPercent,
            "noisy_percent", r.noisyPercent,
            "spectrum_unavailable_percent", r.unavailablePercent, "spectrum_unavailable_sec", r.unavailableMs / 1000L,
            "steady_spectrum_percent", r.settledPercent, "steady_spectrum_sec", r.settledMs / 1000L,
            "active_shift_percent", r.activePercent, "active_shift_sec", r.activeMs / 1000L,
            "longest_steady_stretch_sec", r.longestSettledMs / 1000L,
            "drowsy_risk_sec", r.drowsyMs / 1000L,
            "median_iaf_hz", Json.num(r.medianIafHz),
            "median_alpha_theta", Json.num(r.medianAlphaTheta),
            "median_aperiodic_slope", Json.num(r.medianAperiodicSlope),
            "mean_d_theta_db", Json.num(r.meanDThetaDb),
            "mean_d_low_alpha_db", Json.num(r.meanDLowAlphaDb), "mean_d_high_alpha_db", Json.num(r.meanDHighAlphaDb),
            "mean_d_alpha_db", Json.num(r.meanDAlphaDb),
            "mean_d_low_beta_db", Json.num(r.meanDLowBetaDb), "mean_d_high_beta_db", Json.num(r.meanDHighBetaDb),
            "mean_d_beta_db", Json.num(r.meanDBetaDb),
            "mean_d_slope", Json.num(r.meanDSlope),
            "mean_spectral_jump", Json.num(r.meanSpectralJump),
            "mean_emg_ratio", Json.num(r.meanEmgRatio),
            "mean_head_motion_deg_s", Json.num(r.meanHeadMotion),
            "mean_slow_eye_events_per_10s", Json.num(r.meanSlowEvents10s)
        ));

        boolean longDayMode = r.windows.size() > 96 || "day_monitor".equals(r.category) || r.durationMs > 900_000L;
        if (!longDayMode) {
            List<Object> phasesArr = new ArrayList<>();
            for (Summary.Phase p : r.phases) {
                phasesArr.add(Json.of(
                    "range", Texts.dialClock(p.startMs) + "-" + Texts.dialClock(p.endMs),
                    "regime", p.state,
                    "d_alpha_db", Json.num(p.meanDAlphaDb),
                    "d_theta_db", Json.num(p.meanDThetaDb),
                    "alpha_theta", Json.num(p.meanAlphaTheta),
                    "slow_eye_10s", Json.num(p.meanSlowEvents)
                ));
            }
            root.put("physiological_regimes", phasesArr);
            List<Object> winArr = new ArrayList<>();
            for (Windows.Window w : r.windows) {
                String markedBucket = Insights.bucketAt(review, (w.startMs + w.endMs) / 2);
                winArr.add(Json.of(
                    "t", Texts.dialClock(w.startMs) + "-" + Texts.dialClock(w.endMs),
                    "regime", w.smoothedState != null ? w.smoothedState : w.state,
                    "self_bucket", markedBucket,
                    "clean_sub_frac", Json.num(w.cleanSubFrac),
                    "d_th_db", Json.num(w.dThetaDb),
                    "d_la_db", Json.num(w.dLowAlphaDb), "d_ha_db", Json.num(w.dHighAlphaDb),
                    "d_al_db", Json.num(w.dAlphaDb),
                    "d_lb_db", Json.num(w.dLowBetaDb), "d_hb_db", Json.num(w.dHighBetaDb),
                    "d_be_db", Json.num(w.dBetaDb),
                    "at", Json.num(w.alphaTheta), "iaf", Json.num(w.iafHz),
                    "slope", Json.num(w.aperiodicSlope), "d_slope", Json.num(w.dSlope),
                    "jump", Json.num(w.spectralJump),
                    "emg_r", Json.num(w.emgRatio),
                    "mot", Json.num(w.headMotion), "pitch_d", Json.num(w.pitchDropDeg),
                    "eyes10s", w.slowEvents10s, "flags", buildFlags(w)
                ));
            }
            root.put("windows_10s", winArr);
        } else {
            // Compact multi-hour payload: grouped timeline blocks (max ~45) + activity breakdown +
            // waking-sleep hourly profile + notable clean / wake-up moments
            root.put("timeline_blocks", buildLongBlocks(r, 45, null));
            Map<String, Object> actBrk = buildActivityBreakdown(r);
            root.put("activity_breakdown", actBrk);
            root.put("waking_sleep_profile", buildWakingSleepProfile(r));
            List<Object> notable = buildNotableMoments(r);
            root.put("notable_moments", notable);
        }
        if (!r.activities.isEmpty()) {
            List<Object> actArr = new ArrayList<>();
            for (Recording.Mark am : r.activities) {
                actArr.add(Json.of("at", Texts.dialClock(am.atMs), "id", freeText(am.id), "label", freeText(am.label)));
            }
            root.put("activity_checkpoints", actArr);
        }

        if (review != null && review.hasContent()) {
            Map<String, Object> reviewJson = review.json(0);
            reviewJson.remove("updated_unix_ms");
            reviewJson.put("comment",freeText(review.comment));
            for (Object slot : Ai.list(reviewJson,"segments")) {
                Map<String,Object> segment = Ai.object(slot);
                String label = Json.str(segment,"label","");
                if (!label.matches("[0-9:]+[–-][0-9:]+")) segment.put("label",freeText(label));
            }
            root.put("practitioner_post_review", reviewJson);
        }

        Map<String, Object> curBuckets = Insights.currentBuckets(r, review);
        if (curBuckets.size() > 0) {
            root.put("current_session_buckets", curBuckets);
        }

        if (!r.catches.isEmpty()) {
            List<Object> marks = new ArrayList<>();
            for (long c : r.catches) {
                marks.add(Json.of("at", Texts.dialClock(c), "response", "catch_attention_returned"));
            }
            root.put("in_session_markers", marks);
        }

        root.putAll(priorContext(r,history,current,running));
        return root;
    }

    static Map<String,Object> priorContext(Summary r, List<File> history, File current, File running) {
        return priorContext(r,history,current,running,false);
    }

    static Map<String,Object> priorContext(Summary r, List<File> history, File current, File running, boolean sameCategory) {
        Map<String,Object> root = new LinkedHashMap<>();
        // LocalReportEngine 66–76, 251–264: all prior labels calibrate, only like sessions compare.
        Set<File> comparable = sameCategory ? new HashSet<>() : null;
        List<File> priorFiles = priorFiles(r, history, current, running, comparable);
        Map<File, Summary> kept = new HashMap<>();
        Map<String, Insights.BucketSignature> signatures = Insights.computeBucketSignatures(priorFiles, null, kept);
        Map<String,Object> personal = new LinkedHashMap<>();
        if (signatures != null) signatures.forEach((key,s) -> { if (s.windows > 0) personal.put(key, s.toJson()); });
        if (!personal.isEmpty()) root.put("personal_bucket_signatures", personal);
        List<Object> prior = new ArrayList<>();
        int tried = 0;
        for (File f : priorFiles) {
            if (sameCategory && !comparable.contains(f)) continue;
            if (prior.size() >= 4 || tried++ >= 12) break;
            Summary pr = kept.containsKey(f) ? kept.get(f) : Summary.of(f);
            if (!pr.complete || pr.truncatedOrMalformed || !pr.hasRawWaveform || pr.durationMs < 30000 || pr.cleanPercent < 50) continue;
            Review rating = Review.load(f);
            prior.add(Json.of(
                "title", freeText(pr.title), "duration_sec", pr.durationMs / 1000L,
                "day_state", Review.pick(rating, rating == null ? "" : rating.dayState, pr.dayState),
                "baseline_task", pr.baselineTask, "steady_pct", pr.settledPercent, "active_pct", pr.activePercent,
                "noisy_pct", pr.noisyPercent, "drowsy_sec", pr.drowsyMs / 1000L,
                "median_at", Json.num(pr.medianAlphaTheta), "median_iaf", Json.num(pr.medianIafHz),
                "median_slope", Json.num(pr.medianAperiodicSlope), "overall_self", rating == null ? "" : rating.overallPresence));
        }
        if (!prior.isEmpty()) root.put("recent_prior_sessions", prior);
        return root;
    }

    private static List<File> priorFiles(Summary s, List<File> files, File current, File running, Set<File> comparable) {
        List<File> history = new ArrayList<>();
        if (files != null && s.wallUnixMs > 0) for (File f : files) {
            if (f == null || same(f,current) || same(f,running) || !f.getName().endsWith(".jsonl") || !f.isFile()) continue;
            if (Recording.waveFile(f) != null) history.add(f);
        }
        if (history.isEmpty()) return history;
        Set<String> seenIds = new HashSet<>();
        if (current != null && !same(current,running) && current.isFile() && current.canRead())
            seenIds.add(Recording.read(current).sessionId(stem(current)));

        // Directory order is unspecified. The latest complete filename owns the review for each ID.
        history.sort(Comparator.comparing(File::getName).reversed());
        Map<File, Long> times = new LinkedHashMap<>();
        for (File f : history) {
            Recording rec = Recording.read(f);
            if (!rec.parseError && rec.wallUnixMs > 0 && rec.wallUnixMs < s.wallUnixMs
                    && rec.endedWithIntactWave(f) && seenIds.add(rec.sessionId(stem(f)))) {
                times.put(f, rec.wallUnixMs);
                if (comparable != null && Objects.equals(s.category, rec.category)) comparable.add(f);
            }
        }
        List<File> prior = new ArrayList<>(times.keySet());
        prior.sort(Comparator.comparingLong((File f) -> times.get(f)).reversed().thenComparing(File::getName));
        return prior;
    }

    private static String stem(File file) {
        String name = file.getName();
        return name.endsWith(".jsonl") ? name.substring(0, name.length() - 6) : name;
    }

    private static boolean same(File a, File b) {
        return b != null && a.toPath().toAbsolutePath().normalize().equals(b.toPath().toAbsolutePath().normalize());
    }

    private static String activityAt(Summary s, long mid) {
        for (Windows.Window w : s.windows) if (w.startMs <= mid && mid < w.endMs) return freeText(w.activityLabel);
        return "";
    }

    private static String hardware(String id) {
        return "brainlink_pro".equals(id) ? "BrainLink Pro (single dry Fp1 forehead electrode 512 Hz + head posture deg/s + jaw grind; no HR/HRV)"
            : "Single-channel consumer forehead EEG headset (512 Hz log stream; no HR/HRV)";
    }

    private static String buildFlags(Windows.Window w) {
        StringBuilder sb = new StringBuilder();
        if (w.emgFlag) sb.append("EMG,");
        if (w.motionFlag) sb.append("MOT,");
        if (w.eyesFlag) sb.append("EYE,");
        if (w.drowsyFlag) sb.append("DROWSY,");
        if (sb.length() > 0) sb.setLength(sb.length() - 1);
        return sb.toString();
    }
    static List<Object> buildLongBlocks(Summary r, int maxBlocks, Review review) {
        List<Object> out = new ArrayList<>();
        int n = r.windows.size();
        if (n == 0) return out;
        int group = Math.max(1, (n + maxBlocks - 1) / maxBlocks);
        for (int i = 0; i < n; i += group) {
            int end = Math.min(n, i + group);
            long s0 = r.windows.get(i).startMs;
            long s1 = r.windows.get(end - 1).endMs;
            int nNoisy = 0, nUnavail = 0, nSteady = 0, nActive = 0, nDrowsy = 0;
            List<Windows.Window> signal = new ArrayList<>(), clean = new ArrayList<>();
            String act = "";
            for (int k = i; k < end; k++) {
                Windows.Window w = r.windows.get(k);
                if (!w.activityLabel.isEmpty()) act = freeText(w.activityLabel);
                if (Windows.NO_SIGNAL.equals(w.state)) continue;
                signal.add(w);
                if (Windows.NOISY.equals(w.state)) { nNoisy++; continue; }
                if (Windows.UNAVAILABLE.equals(w.state)) { nUnavail++; continue; }
                clean.add(w);
                if (Windows.SETTLED.equals(w.state)) nSteady++;
                else if (Windows.ACTIVE.equals(w.state)) nActive++;
                else if (Windows.DROWSY.equals(w.state)) nDrowsy++;
            }
            int nSignal = signal.size(), nClean = clean.size();
            int span = Math.max(1, end - i);
            String dom = nSignal == 0 ? Windows.NO_SIGNAL
                : (nNoisy >= nSignal * 0.5 ? Windows.NOISY
                : (nClean == 0 && nUnavail > 0 ? Windows.UNAVAILABLE
                : (nDrowsy >= nSteady && nDrowsy >= nActive && nDrowsy > 0 ? Windows.DROWSY
                : (nSteady >= nActive ? Windows.SETTLED : Windows.ACTIVE))));
            Map<String,Object> block = Json.of(
                "t", Texts.dialClock(s0) + "-" + Texts.dialClock(s1),
                "activity", act,
                "regime", dom,
                "signal_coverage_pct", Math.round(100.0 * nSignal / span),
                "clean_pct", Math.round(100.0 * nClean / span),
                "noisy_pct", Math.round(100.0 * nNoisy / span),
                "d_th_db", Json.num(median(clean, w -> w.dThetaDb, 2)),
                "d_la_db", Json.num(median(clean, w -> w.dLowAlphaDb, 2)), "d_ha_db", Json.num(median(clean, w -> w.dHighAlphaDb, 2)),
                "d_lb_db", Json.num(median(clean, w -> w.dLowBetaDb, 2)), "d_hb_db", Json.num(median(clean, w -> w.dHighBetaDb, 2)),
                "d_slope", Json.num(median(clean, w -> w.dSlope, 3)),
                "iaf", Json.num(median(clean, w -> w.iafHz, 2)),
                "emg_r", Json.num(median(signal, w -> w.emgRatio, 3)),
                "mot", Json.num(median(signal, w -> w.headMotion, 1)),
                "eyes10s", Json.num(median(signal, w -> w.slowEvents10s, 1))
            );
            if (review != null) block.put("self_bucket",Insights.bucketAt(review,(s0+s1)/2));
            out.add(block);
        }
        return out;
    }

    private static Map<String, Object> buildActivityBreakdown(Summary r) {
        Map<String, List<Windows.Window>> byAct = new LinkedHashMap<>();
        for (Windows.Window w : r.windows) {
            if (Windows.NO_SIGNAL.equals(w.state) || Windows.NOISY.equals(w.state) || Windows.UNAVAILABLE.equals(w.state)) continue;
            String key = w.activityLabel.isEmpty() ? Texts.AI_GENERAL_DAY.toString() : freeText(w.activityLabel);
            byAct.computeIfAbsent(key, k -> new ArrayList<>()).add(w);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Windows.Window>> e : byAct.entrySet()) {
            Insights.BucketSignature sig = new Insights.BucketSignature(e.getKey(), e.getValue(), 1, Collections.emptySet());
            out.put(e.getKey(), Json.of(
                "clean_windows", sig.windows,
                "med_d_theta_db", Json.num(sig.medDThetaDb),
                "med_d_low_alpha_db", Json.num(sig.medDLowAlphaDb),
                "med_d_high_alpha_db", Json.num(sig.medDHighAlphaDb),
                "med_d_high_beta_db", Json.num(sig.medDHighBetaDb),
                "med_iaf_hz", Json.num(sig.medIafHz),
                "med_slope", Json.num(sig.medSlope),
                "med_emg_ratio", Json.num(sig.medEmgRatio),
                "med_eyes_10s", Json.num(sig.medEyes10s)
            ));
        }
        return out;
    }

    private static Map<String, Object> buildWakingSleepProfile(Summary r) {
        List<Double> ats = new ArrayList<>(), iafs = new ArrayList<>(), slopes = new ArrayList<>();
        List<Double> emgs = new ArrayList<>(), eyes = new ArrayList<>();
        Map<Integer, List<Double>> atByHour = new LinkedHashMap<>();
        Map<Integer, List<Double>> emgByHour = new LinkedHashMap<>();
        Map<Integer, Integer> drowsyByHour = new LinkedHashMap<>();
        for (Windows.Window w : r.windows) {
            if (Windows.NO_SIGNAL.equals(w.state)) continue;
            int hr = (int) (w.startMs / 3_600_000L) + 1;
            if (Windows.DROWSY.equals(w.state)) drowsyByHour.put(hr, drowsyByHour.getOrDefault(hr, 0) + 1);
            if (Windows.NOISY.equals(w.state) || Windows.UNAVAILABLE.equals(w.state)) continue;
            if (!Double.isNaN(w.alphaTheta)) {
                ats.add(w.alphaTheta);
                atByHour.computeIfAbsent(hr, k -> new ArrayList<>()).add(w.alphaTheta);
            }
            if (!Double.isNaN(w.iafHz)) iafs.add(w.iafHz);
            if (!Double.isNaN(w.aperiodicSlope)) slopes.add(w.aperiodicSlope);
            if (!Double.isNaN(w.emgRatio)) {
                emgs.add(w.emgRatio);
                emgByHour.computeIfAbsent(hr, k -> new ArrayList<>()).add(w.emgRatio);
            }
            eyes.add(w.slowEvents10s);
        }
        List<Object> hours = new ArrayList<>();
        Set<Integer> allH = new LinkedHashSet<>();
        allH.addAll(atByHour.keySet());
        allH.addAll(emgByHour.keySet());
        allH.addAll(drowsyByHour.keySet());
        for (int h : allH) {
            List<Double> ah = atByHour.get(h);
            List<Double> eh = emgByHour.get(h);
            hours.add(Json.of(
                "hour", h,
                "med_at", (ah == null || ah.isEmpty()) ? null : Spectrum.round(Spectrum.median(ah, Double.NaN), 2),
                "med_emg_r", (eh == null || eh.isEmpty()) ? null : Spectrum.round(Spectrum.median(eh, Double.NaN), 3),
                "drowsy_windows", drowsyByHour.getOrDefault(h, 0)
            ));
        }
        return Json.of(
            "window_size_sec", r.windowSizeMs / 1000L,
            "at_p25_p50_p75", percentiles3(ats),
            "iaf_p25_p50_p75", percentiles3(iafs),
            "slope_p25_p50_p75", percentiles3(slopes),
            "emg_p25_p50_p75", percentiles3(emgs),
            "eyes_p25_p50_p75", percentiles3(eyes),
            "by_hour", hours
        );
    }

    private static List<Object> percentiles3(List<Double> vals) {
        List<Object> arr = new ArrayList<>();
        if (vals == null || vals.isEmpty()) return arr;
        List<Double> sorted = new ArrayList<>(vals);
        Collections.sort(sorted);
        int n = sorted.size();
        arr.add(Spectrum.round(sorted.get((int) Math.floor((n - 1) * 0.25)), 2));
        arr.add(Spectrum.round(sorted.get((int) Math.floor((n - 1) * 0.50)), 2));
        arr.add(Spectrum.round(sorted.get((int) Math.floor((n - 1) * 0.75)), 2));
        return arr;
    }

    private static List<Object> buildNotableMoments(Summary r) {
        List<Object> out = new ArrayList<>();
        List<Summary.Phase> cleanSpans = new ArrayList<>();
        for (Summary.Phase p : r.phases) {
            if (Windows.SETTLED.equals(p.state) || Windows.DROWSY.equals(p.state) || Windows.ACTIVE.equals(p.state)) {
                cleanSpans.add(p);
            }
        }
        cleanSpans.sort((a, b) -> Long.compare((b.endMs - b.startMs), (a.endMs - a.startMs)));
        for (int i = 0; i < Math.min(6, cleanSpans.size()); i++) {
            Summary.Phase p = cleanSpans.get(i);
            out.add(Json.of(
                "kind", "longest_" + p.state,
                "range", Texts.dialClock(p.startMs) + "-" + Texts.dialClock(p.endMs),
                "duration_sec", (p.endMs - p.startMs) / 1000L,
                "activity", activityAt(r, (p.startMs + p.endMs) / 2L),
                "alpha_theta", Json.num(p.meanAlphaTheta),
                "d_alpha_db", Json.num(p.meanDAlphaDb)
            ));
        }
        return out;
    }
}
