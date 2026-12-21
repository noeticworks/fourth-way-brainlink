package gr.fourthway.brainlink2;

import java.io.File;
import java.util.*;

/** A local reading of measured changes, separate from the practitioner's account (LocalReportEngine 61–177, 519–561). */
final class LocalReport {
    static final String MODEL = "local-deterministic-v1";
    private static final String[] MEASURE = {"d_th_db","d_la_db","d_ha_db","d_lb_db","d_hb_db","emg_r","eyes10s"};
    private static final String[] PERSONAL = {"med_d_theta_db","med_d_low_alpha_db","med_d_high_alpha_db","med_d_low_beta_db","med_d_high_beta_db","med_emg_ratio","med_eyes_per_10s"};
    private static final double[] SCALE = {1.2,1.2,1.2,1.2,1.2,0.04,1.5};

    static Ai.Report generate(Summary s, Review review, List<File> history, File current, File running) {
        Map<String,Object> context = AiPayload.priorContext(s,history,current,running,true);
        Map<String,Object> signatures = Ai.object(context.get("personal_bucket_signatures"));
        List<?> prior = Ai.list(context,"recent_prior_sessions");
        boolean measured = s.analyzedCleanMs > 0 && s.hasRawWaveform;
        boolean complete = s.complete && !s.truncatedOrMalformed;
        boolean ownBaseline = !"session_self".equals(s.baselineSource) && !s.baselineRetrospective && !s.baselineOtherConditions;
        boolean comparison = measured && complete && ownBaseline;
        boolean day = "day_monitor".equals(s.category);
        List<Object> timeline = new ArrayList<>();
        Set<String> matched = new LinkedHashSet<>();
        boolean agreement = false, disagreement = false;
        for (Object value : AiPayload.buildLongBlocks(s,8,review)) {
            Map<String,Object> block = Ai.object(value);
            String regime = Json.str(block,"regime","");
            String bucket = comparison ? guess(block,signatures) : "uncertain";
            String label = tag(regime);
            if (!bucket.equals("uncertain")) {
                matched.add(Review.overallLabel(bucket));
                label = Review.overallLabel(bucket);
                String mark = Json.str(block,"self_bucket","");
                if (!mark.isEmpty()) {
                    if (mark.equals(bucket)) agreement = true; else disagreement = true;
                }
            }
            timeline.add(Json.of("range", block.get("t"), "tag", label, "description", description(regime), "bucket_guess",bucket));
        }
        String headline;
        if (!measured) headline = Texts.AI_HEADLINE_NO_SIGNAL.toString();
        else if (!complete) headline = Texts.AI_HEADLINE_PARTIAL.toString();
        else if (s.noisyPercent >= 50) headline = Texts.AI_HEADLINE_NOISY.toString();
        else if (s.drowsyMs > 0) headline = Texts.AI_HEADLINE_DROWSINESS.toString();
        else if (s.settledMs > s.activeMs) headline = Texts.AI_HEADLINE_STEADY.toString();
        else headline = Texts.AI_HEADLINE_CHANGE.toString();

        String overview = day
            ? Texts.AI_OVERVIEW_DAY.toString()
            : Texts.AI_OVERVIEW_EXERCISE.toString();
        if (!complete) overview += " " + Texts.AI_PARTIAL_RECORDING.toString();
        if (!ownBaseline) overview += " " + Texts.AI_NO_MATCHING_BASELINE.toString();

        if (measured && complete && s.cleanPercent >= 50 && !prior.isEmpty()) {
            double previous = Json.dbl(Ai.object(prior.get(0)),"steady_pct",Double.NaN);
            if (s.settledPercent > previous) overview += " " + Texts.AI_MORE_STEADY_THAN_PRIOR.toString();
            if (s.settledPercent < previous) overview += " " + Texts.AI_LESS_STEADY_THAN_PRIOR.toString();
        }
        String physiology = physiology(s,measured);
        String dayState = Review.dayStateLabel(Review.pick(review, review == null ? "" : review.dayState, s.dayState));
        if (!dayState.isEmpty()) physiology += " " + Texts.AI_SELF_REPORTED_DAY.toString() + ": " + dayState + ".";
        String self = review == null ? "" : Review.overallLabel(review.overallPresence);
        String body = review == null ? "" : Review.bodyFeelingLabel(review.bodyFeeling);
        if (!body.isEmpty()) physiology += " " + Texts.AI_SELF_REPORTED_BODY.toString() + ": " + body + ".";
        String practice = self.isEmpty()
            ? Texts.AI_ATTENTION_UNKNOWN.toString()
            : Texts.AI_SELF_REPORTED_PRACTICE.toString() + ": " + self + ".";
        boolean periods = review != null && review.hasMarkedSegments();
        String alignment = periods
            ? Texts.AI_COMPARE_MARKED_PERIODS.toString()
            : Texts.AI_NO_MARKED_PERIODS.toString();
        if (disagreement) alignment += " " + Texts.AI_MARK_DIFFERS.toString();
        else if (agreement) alignment += " " + Texts.AI_MARK_AGREES.toString();
        String signature = !matched.isEmpty()
            ? Texts.AI_PRIOR_RESEMBLANCE.toString()
            : Texts.AI_INCONCLUSIVE_SIGNATURE.toString();
        if (!matched.isEmpty()) signature += " " + String.join(", ",matched) + ".";
        List<String> questions = Arrays.asList(
            s.drowsyMs > 0 ? Texts.AI_QUESTION_DROWSINESS.toString()
                : Texts.AI_QUESTION_BODY.toString(),
            Texts.AI_QUESTION_EXPERIENCE.toString());
        String next = !measured || s.noisyPercent >= 50
            ? Texts.AI_NEXT_CHECK_FIT.toString()
            : !ownBaseline ? Texts.AI_NEXT_BASELINE.toString()
            : Texts.AI_NEXT_REPEAT.toString();
        Ai.Report result = new Ai.Report();
        result.model = MODEL;
        result.createdUnixMs = System.currentTimeMillis();
        result.structured = Json.of("headline",headline,"overview",overview,"physiology_axis",physiology,"practice_axis",practice,
            "timeline",timeline,"alignment",alignment,"signature_insights",signature,"questions_for_you",questions,
            "next_experiment",next,"numbers_summary",numbers(s,prior,signatures));
        result.analysisText = Ai.plainTextFromStructured(result.structured);
        return result;
    }

    // LocalReportEngine 519–561. Require two calibrated, distinguishable patterns and three common measurements.
    static String guess(Map<String,Object> block, Map<String,Object> signatures) {
        String regime = Json.str(block,"regime","");
        if (!Windows.SETTLED.equals(regime) && !Windows.DROWSY.equals(regime) && !Windows.ACTIVE.equals(regime)) return "uncertain";
        double best = Double.POSITIVE_INFINITY, next = best;
        String nearest = "";
        for (String key : Review.BUCKETS) {
            Map<String,Object> sig = Ai.object(signatures.get(key));
            if (Json.integer(sig,"clean_windows_10s",0) < 3) continue;
            double sum = 0;
            int common = 0;
            for (int i = 0; i < MEASURE.length; i++) {
                double z = (Json.dbl(block,MEASURE[i],Double.NaN) - Json.dbl(sig,PERSONAL[i],Double.NaN)) / SCALE[i];
                if (Double.isFinite(z)) { sum += z*z; common++; }
            }
            if (common < 3) continue;
            double distance = Math.sqrt(sum/common);
            if (distance < best) { next = best; best = distance; nearest = key; }
            else if (distance < next) next = distance;
        }
        return Double.isFinite(next) && best <= 1.65 && next-best >= 0.30 ? nearest : "uncertain";
    }

    private static String physiology(Summary s, boolean measured) {
        if (!measured) return Texts.AI_PHYSIOLOGY_UNKNOWN.toString();
        if (s.drowsyMs > 0) return description(Windows.DROWSY);
        int muscle = 0, motion = 0, eyes = 0;
        for (Windows.Window w : s.windows) {
            if (Windows.NO_SIGNAL.equals(w.state)) continue;
            if (w.emgFlag) muscle++;
            if (w.motionFlag) motion++;
            if (w.eyesFlag) eyes++;
        }
        if (muscle > 0 && muscle >= motion && muscle >= eyes)
            return Texts.AI_PHYSIOLOGY_TENSION.toString();
        if (motion > 0 && motion >= eyes)
            return Texts.AI_PHYSIOLOGY_MOTION.toString();
        if (eyes > 0) return Texts.AI_PHYSIOLOGY_EYES.toString();
        return Texts.AI_PHYSIOLOGY_FOREHEAD.toString();
    }

    private static String tag(String state) {
        if (Windows.NOISY.equals(state)) return Texts.AI_INTERFERENCE.toString();
        if (Windows.SETTLED.equals(state)) return Texts.AI_STEADY_STRETCH.toString();
        if (Windows.ACTIVE.equals(state)) return Texts.AI_CHANGE.toString();
        if (Windows.DROWSY.equals(state)) return Texts.AI_POSSIBLE_DROWSINESS.toString();
        return Texts.AI_INSUFFICIENT_SIGNAL.toString();
    }

    private static String description(String state) {
        if (Windows.NOISY.equals(state)) return Texts.AI_STRETCH_NOISY.toString();
        if (Windows.SETTLED.equals(state)) return Texts.AI_STRETCH_STEADY.toString();
        if (Windows.ACTIVE.equals(state)) return Texts.AI_STRETCH_CHANGE.toString();
        if (Windows.DROWSY.equals(state)) return Texts.AI_STRETCH_DROWSY.toString();
        return Texts.AI_STRETCH_INSUFFICIENT.toString();
    }

    private static String fmt(double d, int decimals, String unit) {
        return Double.isFinite(d) ? String.format(Locale.ROOT,"%."+decimals+"f",d)+unit : "—";
    }

    static List<Object> measuredNumbers(Summary s) {
        List<Object> rows = new ArrayList<>();
        rows.add(Json.of("label",Texts.AI_QUALITY_BASELINE.toString(),"value",
            Texts.NUMBERS[0]+" "+fmt(s.contactPercent,1,"%")+" · "+Texts.NUMBERS[1]+" "+fmt(s.capturedPercent,1,"%")+" · "+Texts.CLEAN_ANALYZED+" "+fmt(s.analyzedCleanPercent,1,"%")+" · "+s.baselineSource));
        rows.add(Json.of("label",Texts.AI_WAVES_AGAINST_BASELINE.toString(),"value",
            "θ "+fmt(s.meanDThetaDb,2," dB")+" · α₁ "+fmt(s.meanDLowAlphaDb,2," dB")+" · α₂ "+fmt(s.meanDHighAlphaDb,2," dB")
            +" · β₁ "+fmt(s.meanDLowBetaDb,2," dB")+" · β₂ "+fmt(s.meanDHighBetaDb,2," dB")));
        rows.add(Json.of("label",Texts.AI_FINE_INDICES.toString(),"value",
            "IAF "+fmt(s.medianIafHz,2," Hz")+" · α/θ "+fmt(s.medianAlphaTheta,2,"")+" · 1/f "+fmt(s.medianAperiodicSlope,3,"")+" · Δ "+fmt(s.meanSpectralJump,3,"")));
        rows.add(Json.of("label",Texts.AI_FOREHEAD_POSTURE_EYES.toString(),"value",
            "EMG "+fmt(s.meanEmgRatio,3,"")+" · "+fmt(s.meanHeadMotion,1," °/s")+" · "+fmt(s.meanSlowEvents10s,1," /10s")+" · "+Texts.dialClock(s.drowsyMs)));
        return rows;
    }

    private static List<Object> numbers(Summary s, List<?> prior, Map<String,Object> signatures) {
        List<Object> rows = measuredNumbers(s);
        Map<String,Object> previous = prior.isEmpty() ? Collections.emptyMap() : Ai.object(prior.get(0));
        rows.add(Json.of("label",Texts.AI_HISTORY_COMPARISON.toString(),"value",
            Texts.AI_PRIOR_RECORDINGS.toString()+" "+prior.size()+" · "+Texts.AI_LABELLED_STATES.toString()+" "+signatures.size()
            +" · "+Texts.AI_PREVIOUS_ALPHA_PEAK.toString()+" "+fmt(Json.dbl(previous,"median_iaf",Double.NaN),2," Hz")));
        return rows;
    }
}
