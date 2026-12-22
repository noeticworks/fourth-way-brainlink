package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import static gr.fourthway.brainlink2.MultiChannelChartView.Channel.*;
import gr.fourthway.brainlink2.MultiChannelChartView.Channel;
import java.util.EnumMap;
import java.util.EnumSet;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** SessionDataLab 26-512. Both panels use the same touch cursor and core report, including in fullscreen. */
final class SessionDataLab {
    static LinearLayout build(MainActivity host, Ui ui, String title, Summary report, Review review) {
        LinearLayout root = ui.column();

        if (report == null || report.windows.isEmpty()) {
            LinearLayout empty = ui.card();
            empty.addView(ui.text(Texts.CHARTS_EMPTY.toString(), 13.5f, Ui.MUTED));
            ui.add(root, empty, 4);
            addMeanings(ui, root);
            return root;
        }

        LinearLayout chartCard = ui.card();
        LinearLayout chartHead = ui.row();
        chartHead.addView(ui.section(Texts.MULTI_CHANNEL_CHART.toString()),
            new LinearLayout.LayoutParams(0, -2, 1f));
        Button fullBtn = ui.button(Texts.FULLSCREEN.toString(), Ui.OUTLINE, null);
        fullBtn.setTextSize(12f);
        fullBtn.setMinHeight(ui.dp(32));
        fullBtn.setMinimumHeight(ui.dp(32));
        fullBtn.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        chartHead.addView(fullBtn, new LinearLayout.LayoutParams(-2, ui.dp(32)));
        chartCard.addView(chartHead);

        ChartCursor cursor = new ChartCursor(report);
        MultiChannelChartView chart = new MultiChannelChartView(host, cursor, review);
        SpectralHeatmapView heatmap = new SpectralHeatmapView(host, cursor);
        if (Summary.shouldOfferSignalZoom(report)) {
            long[] range = Summary.activeSignalRange(report);
            String label = Texts.ZOOM_TO_SIGNAL + Texts.dialClock(range[0]) + "–" + Texts.dialClock(range[1]) + ")";
            FlowLayout zoomRow = new FlowLayout(host, ui.dp(6), ui.dp(6));
            TextView chip = ui.chip("");
            chip.setTextSize(12);
            chip.setMinHeight(ui.dp(32));
            chip.setPadding(ui.dp(11), ui.dp(5), ui.dp(11), ui.dp(5));
            Runnable zoom = () -> {
                boolean on = cursor.start != range[0] || cursor.end != range[1];
                cursor.range(on ? range[0] : 0, on ? range[1] : report.durationMs);
                ui.setChip(chip, on);
                chip.setText(label + (on ? " · " + Texts.TAP_FOR_FULL : ""));
            };
            zoom.run();
            chip.setOnClickListener(v -> zoom.run());
            zoomRow.addView(chip);
            ui.add(chartCard, zoomRow, 8);
        }
        ui.addSized(chartCard, chart, 232, 8);
        channels(ui, chartCard, chart);

        final LinearLayout cursorBox = ui.column();
        cursorBox.setBackground(ui.box(Ui.CARD_INNER, Ui.GOLD_DIM, 10));
        cursorBox.setPadding(ui.dp(11), ui.dp(9), ui.dp(11), ui.dp(9));
        ui.add(chartCard, cursorBox, 10);
        ui.add(root, chartCard, 4);

        LinearLayout heatCard = ui.card();
        heatCard.addView(ui.section(Texts.TIME_FREQUENCY_HEATMAP.toString()));
        ui.addSized(heatCard, heatmap, 150, 8);
        ui.add(root, heatCard, 12);

        fullBtn.setOnClickListener(v -> fullscreen(host, ui, title, chartCard, heatCard, chart, heatmap));

        cursor.changed = () -> {
            chart.invalidate();
            heatmap.invalidate();
            renderCursorReadout(ui, cursorBox, report, cursor.selected);
        };
        cursor.changed.run();

        // 3. Baseline vs Session comparison (visual +/- dB bars with plain Greek hints)
        LinearLayout baseCard = ui.card();
        String bSrc = Texts.BASELINE_PREFIX.toString() + Texts.baselineLabel(report);
        baseCard.addView(ui.section(Texts.BASELINE_VS_SESSION_512_HZ.toString()));
        ui.add(baseCard, ui.text(Texts.COMPARED_AGAINST.toString() + bSrc
            + (!"quiet".equals(report.baselineTask) && !report.baselineTask.isEmpty()
                ? " (" + Texts.taskLabel(report.baselineTask) + ")" : ""), 12f, Ui.MUTED), 3);

        Reference b = report.baselineUsed;
        boolean base = b != null && b.hasSpectrum;
        band(ui, baseCard, Texts.THETA_4_8_HZ, Texts.THETA_HINT, report.meanDThetaDb,
            base ? b.rhythmTheta : Double.NaN, report.meanThetaShare, Ui.VIOLET, Ui.SLATE_BLUE, 8);
        band(ui, baseCard, Texts.LOW_ALPHA_8_10_HZ, Texts.LOW_ALPHA_HINT, report.meanDLowAlphaDb,
            base ? b.rhythmLowAlpha : Double.NaN, report.meanLowAlphaShare, Ui.SAGE, Ui.TERRACOTTA, 6);
        band(ui, baseCard, Texts.HIGH_ALPHA_10_13_HZ, Texts.HIGH_ALPHA_HINT, report.meanDHighAlphaDb,
            base ? b.rhythmHighAlpha : Double.NaN, report.meanHighAlphaShare, Ui.TEAL, Ui.TERRACOTTA, 6);
        band(ui, baseCard, Texts.LOW_BETA_13_20_HZ, Texts.LOW_BETA_HINT, report.meanDLowBetaDb,
            base ? b.rhythmLowBeta : Double.NaN, report.meanLowBetaShare, Ui.GOLD, Ui.SLATE_BLUE, 6);
        band(ui, baseCard, Texts.HIGH_BETA_20_30_HZ, Texts.HIGH_BETA_HINT, report.meanDHighBetaDb,
            base ? b.rhythmHighBeta : Double.NaN, report.meanHighBetaShare, Ui.TERRACOTTA, Ui.SAGE, 6);
        ui.add(root, baseCard, 12);

        // 4. Complete Numerical Summary (512 Hz ratios + Body + Chip Gauges)
        LinearLayout kpiCard = ui.card();
        kpiCard.addView(ui.section(Texts.FULL_SESSION_METRICS.toString()));
        ui.add(kpiCard, ui.equalRow(
            ui.metricTile("IAF", fmtVal(report.medianIafHz, "%.2f Hz"), Ui.TEAL, Texts.ALPHA_PEAK.toString()),
            ui.metricTile(Texts.ALPHA_THETA.toString(), fmtVal(report.medianAlphaTheta, "%.2f"), Ui.SAGE, Texts.ALERTNESS.toString()),
            ui.metricTile(Texts.BETA_ALPHA.toString(), fmtVal(report.medianBetaAlpha, "%.2f"), Ui.AMBER, Texts.AROUSAL_CALM.toString())
        ), 10);
        ui.add(kpiCard, ui.equalRow(
            ui.metricTile(Texts.TILT_METRIC.toString(), fmtVal(report.medianAperiodicSlope, "%.2f"), Ui.SLATE_BLUE,
                !Double.isNaN(report.meanDSlope) ? String.format(Locale.ROOT, Texts.SLOPE_VS_BASELINE.toString(), report.meanDSlope) : ""),
            ui.metricTile(Texts.ENTROPY.toString(), fmtVal(report.medianEntropy, "%.3f"), Ui.TEXT, Texts.COMPLEXITY.toString()),
            ui.metricTile(Texts.SPEC_JUMP.toString(), fmtVal(report.meanSpectralJump, "%.3f"), Ui.GOLD, Texts.SHIFT_SPEED.toString())
        ), 8);
        ui.add(kpiCard, ui.equalRow(
            ui.metricTile("EMG", fmtVal(report.meanEmgRatio, "%.3f"), Ui.TERRACOTTA, Texts.FOREHEAD.toString()),
            ui.metricTile(Texts.EYES_10S.toString(), fmtVal(report.meanSlowEvents10s, "%.1f"), Ui.SLATE_BLUE, Texts.BLINKS.toString()),
            ui.metricTile(Texts.HEAD_MOTION.toString(), fmtVal(report.meanHeadMotion, "%.1f °/s"), Ui.MUTED, Texts.STILLNESS.toString())
        ), 8);

        if (!Double.isNaN(report.meanAttention) || !Double.isNaN(report.meanMeditation) || !Double.isNaN(report.meanAp)) {
            ui.add(kpiCard, ui.section(Texts.AVERAGE_CHIP_INDICES_0_100.toString()), 14);
            ui.add(kpiCard, ui.gaugeRow(Texts.AVERAGE_CHIP_LABELS[0].toString(), fmtVal(report.meanAttention, "%.0f / 100"),
                Double.isNaN(report.meanAttention) ? 0 : report.meanAttention, Ui.GOLD), 6);
            ui.add(kpiCard, ui.gaugeRow(Texts.AVERAGE_CHIP_LABELS[1].toString(), fmtVal(report.meanMeditation, "%.0f / 100"),
                Double.isNaN(report.meanMeditation) ? 0 : report.meanMeditation, Ui.TEAL), 6);
            if (!Double.isNaN(report.meanAp)) {
                ui.add(kpiCard, ui.gaugeRow(Texts.AVERAGE_CHIP_LABELS[2].toString(), fmtVal(report.meanAp, "%.0f / 100"), report.meanAp, Ui.VIOLET), 6);
            }
        }
        ui.add(root, kpiCard, 12);

        // 5. Activity Chapters Breakdown (great for All-Day sessions!)
        if (!report.activitySummaries.isEmpty()) {
            LinearLayout actCard = ui.card();
            actCard.addView(ui.section(Texts.BY_ACTIVITY_CHAPTER.toString()));
            for (Summary.Activity as : report.activitySummaries) {
                LinearLayout row = ui.column();
                row.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 9));
                row.setPadding(ui.dp(11), ui.dp(9), ui.dp(11), ui.dp(9));
                LinearLayout head = ui.row();
                head.addView(ui.bold(Texts.activity(as.label), 13.5f, Ui.SLATE_BLUE), new LinearLayout.LayoutParams(0, -2, 1f));
                int cleanPct = Summary.activityCleanPercent(as);
                head.addView(ui.text(Texts.dialClock(as.durationMs) + " · " + cleanPct + "%", 12, Ui.TEXT));
                row.addView(head);
                String line1 = String.format(Locale.ROOT,
                    Texts.CHAPTER_BANDS.toString(),
                    fmtDbShort(as.meanDThetaDb), fmtDbShort(as.meanDLowAlphaDb), fmtDbShort(as.meanDHighAlphaDb),
                    fmtDbShort(as.meanDLowBetaDb), fmtDbShort(as.meanDHighBetaDb));
                String line2 = String.format(Locale.ROOT,
                    Texts.CHAPTER_BODY.toString(),
                    fmtVal(as.meanAlphaTheta, "%.2f"), fmtVal(as.meanBetaAlpha, "%.2f"),
                    fmtVal(as.meanEmgRatio, "%.2f"), fmtVal(as.meanSlowEvents, "%.1f"),
                    fmtVal(as.meanAttention, "%.0f"), fmtVal(as.meanMeditation, "%.0f"));
                ui.add(row, ui.text(line1, 11.5f, Ui.TEXT), 4);
                ui.add(row, ui.text(line2, 11f, Ui.MUTED), 2);
                ui.add(actCard, row, 8);
            }
            ui.add(root, actCard, 12);
        }

        // 6. Per-Phase Numeric Breakdown
        if (!report.phases.isEmpty()) {
            LinearLayout phCard = ui.card();
            phCard.addView(ui.section(Texts.DETAILED_PHASE_TABLE.toString()));
            int shown = 0;
            for (Summary.Phase p : report.phases) {
                if (shown >= 35) {
                    ui.add(phCard, ui.text("… (+" + (report.phases.size() - shown)
                        + Texts.MORE_PHASES.toString(), 12, Ui.DIM), 8);
                    break;
                }
                LinearLayout row = ui.column();
                row.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 9));
                row.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
                LinearLayout head = ui.row();
                head.addView(ui.bold(Texts.dialClock(p.startMs) + "–" + Texts.dialClock(p.endMs), 12.5f, Ui.GOLD));
                TextView st = ui.text("  ·  " + Texts.phaseLabel(p.state), 12f, Ui.phaseColor(p.state));
                head.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(head);
                String bands = String.format(Locale.ROOT,
                    Texts.PHASE_BANDS.toString(),
                    fmtDbShort(p.meanDThetaDb), fmtDbShort(p.meanDLowAlphaDb), fmtDbShort(p.meanDHighAlphaDb),
                    fmtDbShort(p.meanDLowBetaDb), fmtDbShort(p.meanDHighBetaDb));
                String body = String.format(Locale.ROOT,
                    Texts.PHASE_BODY.toString(),
                    fmtVal(p.meanAlphaTheta, "%.2f"), fmtVal(p.meanBetaAlpha, "%.2f"),
                    fmtVal(p.meanEmgRatio, "%.2f"), fmtVal(p.meanSlowEvents, "%.1f"),
                    fmtVal(p.meanHeadMotion, "%.1f"), fmtVal(p.meanAttention, "%.0f"), fmtVal(p.meanMeditation, "%.0f"));
                ui.add(row, ui.text(bands, 11.5f, Ui.TEXT), 4);
                ui.add(row, ui.text(body, 11f, Ui.MUTED), 2);
                ui.add(phCard, row, shown == 0 ? 8 : 6);
                shown++;
            }
            ui.add(root, phCard, 12);
        }

        addMeanings(ui, root);
        return root;
    }

    private static void addMeanings(Ui ui, LinearLayout root) {
        LinearLayout card = ui.card(), detail = ui.column();
        TextView toggle = ui.bold(Texts.NUMBERS_HELP + "  ▾", 13.5f, Ui.GOLD);
        card.addView(toggle);
        for (int i = 0; i < Texts.NUMBERS.length; i++)
            ui.add(detail, ui.text(Texts.NUMBERS[i] + " · " + Texts.MEANINGS[i], 12.5f, Ui.TEXT), 6);
        ui.add(detail, ui.text(Texts.BANDS + " · " + Texts.BANDS_MEANING, 12.5f, Ui.TEXT), 6);
        ui.add(detail, ui.text(Texts.WAVEFORM_VS_ANALYZED.toString(), 12.5f, Ui.TEXT), 6);
        detail.setVisibility(View.GONE);
        card.addView(detail);
        toggle.setOnClickListener(v -> {
            boolean open = detail.getVisibility() == View.GONE;
            detail.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(Texts.NUMBERS_HELP + (open ? "  ▴" : "  ▾"));
        });
        ui.add(root, card, 12);
    }

    private static void renderCursorReadout(Ui ui, LinearLayout box, Summary report, int idx) {
        box.removeAllViews();
        if (idx < 0 || idx >= report.windows.size()) return;
        Windows.Window wm = report.windows.get(idx);

        LinearLayout head = ui.row();
        String span = Texts.dialClock(wm.startMs) + " – " + Texts.dialClock(wm.endMs);
        head.addView(ui.bold(span, 13.5f, Ui.GOLD));
        String extra = Texts.phaseLabel(wm.state)
            + (wm.activityLabel != null && !wm.activityLabel.isEmpty() ? (" · " + Texts.activity(wm.activityLabel)) : "");
        TextView st = ui.text("   " + extra, 12f, Ui.phaseColor(wm.state));
        st.setSingleLine(true);
        head.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(head);

        String line1 = String.format(Locale.ROOT,
            Texts.CURSOR_BANDS.toString(),
            fmtDbShort(wm.dThetaDb), fmtDbShort(wm.dLowAlphaDb), fmtDbShort(wm.dHighAlphaDb),
            fmtDbShort(wm.dLowBetaDb), fmtDbShort(wm.dHighBetaDb));
        ui.add(box, ui.text(line1, 11.5f, Ui.TEXT), 5);

        String line2 = String.format(Locale.ROOT,
            Texts.CURSOR_RATIOS_BODY.toString(),
            fmtVal(wm.alphaTheta, "%.2f"), fmtVal(wm.betaAlpha, "%.2f"),
            fmtVal(wm.iafHz, "%.1fHz"), fmtVal(wm.aperiodicSlope, "%.2f"),
            fmtVal(wm.emgRatio, "%.2f"), fmtVal(wm.slowEvents10s, "%.1f"),
            fmtVal(wm.headMotion, "%.1f°/s"));
        ui.add(box, ui.text(line2, 11f, Ui.MUTED), 3);

        ui.add(box, ui.text(String.format(Locale.ROOT,
                Texts.CURSOR_CHIP_CLEAN.toString(),
                fmtVal(wm.attentionMean, "%.0f"), fmtVal(wm.meditationMean, "%.0f"),
                fmtVal(wm.apMean, "%.0f"), Math.round(wm.cleanFrac * 100)), 11f, Ui.DIM), 2);
    }

    /** Reuse the inline controls and plots inside the fullscreen layout (SessionDataLab 331-441). */
    private static void fullscreen(MainActivity host, Ui ui, String title, LinearLayout chartCard,
                                   LinearLayout heatCard, MultiChannelChartView chart, SpectralHeatmapView heatmap) {
        if (chartCard.getChildCount() < 2) return;   // a second tap: the charts are in the first one's window already
        ScrollView scroll = new ScrollView(host);
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(14));
        box.setBackgroundColor(Ui.BG);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen).setView(scroll).create();
        LinearLayout head = ui.row();
        head.addView(ui.serif(title + " · " + Texts.CHART.toString(), 17, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        Button close = ui.button(Texts.CLOSE.toString(), Ui.NEUTRAL, v -> dialog.dismiss());
        close.setTextSize(12.5f);
        close.setMinimumHeight(ui.dp(34));
        close.setMinHeight(ui.dp(34));
        head.addView(close, new LinearLayout.LayoutParams(-2, ui.dp(34)));
        box.addView(head);
        int controls = chartCard.getChildCount() - 1;
        // Both cards keep their own heading in the inline layout.
        for (LinearLayout card : new LinearLayout[]{chartCard, heatCard}) while (card.getChildCount() > 1) {
            View child = card.getChildAt(1);
            card.removeView(child);
            box.addView(child);
        }
        chart.getLayoutParams().height = ui.dp(320);
        heatmap.getLayoutParams().height = ui.dp(170);
        dialog.setOnDismissListener(d -> {
            chart.getLayoutParams().height = ui.dp(232);
            heatmap.getLayoutParams().height = ui.dp(150);
            for (int i = 0; box.getChildCount() > 1; i++) {
                View child = box.getChildAt(1);
                box.removeView(child);
                (i < controls ? chartCard : heatCard).addView(child);
            }
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) window.setLayout(-1, -1);
    }

    private static void channels(Ui ui, LinearLayout card, MultiChannelChartView chart) {
        FlowLayout choices = new FlowLayout(ui.context, ui.dp(6), ui.dp(6)), presets = new FlowLayout(ui.context, ui.dp(6), ui.dp(6));
        EnumMap<Channel, TextView> chips = new EnumMap<>(Channel.class);
        Runnable paint = () -> {
            for (Channel ch : chips.keySet()) {
                TextView chip = chips.get(ch);
                boolean on = chart.enabled.contains(ch);
                int color = ch.color.getAsInt();
                chip.setTextColor(on ? color : Ui.MUTED);
                chip.setBackground(ui.pressable(on ? Theme.withAlpha(color, Ui.IS_LIGHT ? 36 : 46) : Ui.ELEVATED, on ? color : Ui.BORDER, 16));
                chip.setSelected(on);
            }
            chart.invalidate();
        };
        for (Channel ch : Channel.values()) {
            TextView chip = ui.text("● " + ch.label, 11.5f, Ui.TEXT);
            chip.setPadding(ui.dp(9), ui.dp(5), ui.dp(9), ui.dp(5));
            chip.setOnClickListener(v -> {
                if (!chart.enabled.remove(ch)) chart.enabled.add(ch);
                paint.run();
            });
            chips.put(ch, chip);
            choices.addView(chip);
        }
        Texts.T[] names = {Texts.WAVES_DB, Texts.BODY_NOISE, Texts.CHIP_0_100};
        int i = 0;
        for (EnumSet<Channel> channels : java.util.Arrays.asList(EnumSet.of(THETA, LOW_ALPHA, HIGH_ALPHA, HIGH_BETA),
                EnumSet.of(EMG, EYES, MOTION, HIGH_BETA), EnumSet.of(ATT, MED))) {
            TextView btn = ui.bold(names[i++].toString(), 11.5f, Ui.GOLD);
            btn.setBackground(ui.pressable(Ui.GOLD_TINT, Ui.GOLD_DIM, 14));
            btn.setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5));
            btn.setOnClickListener(v -> {
                chart.enabled.clear();
                chart.enabled.addAll(channels);
                paint.run();
            });
            presets.addView(btn);
        }
        paint.run();
        ui.add(card, presets, 10);
        ui.add(card, choices, 8);
    }

    private static void band(Ui ui, LinearLayout card, Texts.T name, Texts.T hint, double db, double base, double share, int up, int down, int gap) {
        ui.add(card, ui.deltaBarRow(name.toString(), hint.toString(), db, bandCompareText(base, share, db), up, down), gap);
    }

    private static String bandCompareText(double baseShare, double sessShare, double db) {
        String dbStr = Double.isNaN(db) ? "—" : String.format(Locale.ROOT, "%+.1f dB", db);
        if (!Double.isNaN(baseShare) && !Double.isNaN(sessShare)) {
            return String.format(Locale.ROOT, "%.0f%% → %.0f%% (%s)", baseShare * 100.0, sessShare * 100.0, dbStr);
        }
        if (!Double.isNaN(sessShare)) {
            return String.format(Locale.ROOT, "%.0f%% (%s)", sessShare * 100.0, dbStr);
        }
        return dbStr;
    }

    private static String fmtDbShort(double v) {
        return Double.isNaN(v) ? "—" : String.format(Locale.ROOT, "%+.1f", v);
    }

    private static String fmtVal(double v, String fmt) {
        return Double.isNaN(v) ? "—" : String.format(Locale.ROOT, fmt, v);
    }

}
