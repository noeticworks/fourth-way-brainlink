package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** HistoryPane 292-663 and 1249-1318. All three panes share the loaded summary and the editable review. */
final class SessionInspector {
    private final MainActivity host;
    private final HistoryScreen history;
    private final Ui ui;
    private final File file;
    private final History.Session session;
    private final Summary report;
    private final Review review;
    private final TimelineView timeline;
    private EditText commentInput;

    SessionInspector(MainActivity host, HistoryScreen history, File file, History.Session session) {
        this.host = host;
        this.history = history;
        this.ui = host.ui;
        this.file = file;
        this.session = session;
        report = session.summary;
        review = session.review;
        timeline = new TimelineView(host, session);
    }

    AlertDialog show() {
        ScrollView scroll = new ScrollView(host);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(18));
        content.setFocusableInTouchMode(true);
        content.setBackground(ui.box(Ui.BG, Ui.BORDER, 14));

        final AlertDialog dialog = new AlertDialog.Builder(host).setView(scroll).create();
        dialog.setCanceledOnTouchOutside(false);

        // Header with crisp top-right close button (no need to scroll to bottom to close)
        LinearLayout titleRow = ui.row();
        TextView titleTv = ui.serif(session.title, 19.5f, Ui.TEXT);
        titleRow.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView closeX = ui.bold("✕", 14.5f, Ui.MUTED);
        closeX.setGravity(Gravity.CENTER);
        closeX.setBackground(ui.pressable(Ui.SURFACE, Ui.BORDER, 16));
        closeX.setContentDescription(Texts.CLOSE.toString());
        closeX.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams xLp = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34));
        xLp.leftMargin = ui.dp(8);
        titleRow.addView(closeX, xLp);
        content.addView(titleRow);
        StringBuilder meta = new StringBuilder(history.date(file, report.wallUnixMs)).append("  ·  ").append(History.kind(report.category));
        String day = Review.dayStateLabel(report.dayState);
        if (!day.isEmpty()) meta.append("  ·  ").append(day);
        if (session.hasBaseline)
            meta.append("  ·  ").append(Texts.BASE.toString()).append(Texts.taskLabel(report.baselineTask));
        ui.add(content, ui.text(meta.toString(), 12.5f, Ui.MUTED), 4);

        // Compact 3-tile KPI strip
        if (session.research != null) {
            ui.add(content, ui.equalRow(
                ui.metricTile(Texts.LENGTH.toString(), Texts.dialClock(report.durationMs), Ui.TEXT, ""),
                ui.metricTile(Texts.RESEARCH_CLEAN_TILE.toString(), report.hasRawWaveform ? session.waveform + "%" : "—", Ui.SAGE, ""),
                ui.metricTile(Texts.CATCH_TILE.toString(), String.valueOf(report.catches.size()), Ui.GOLD,
                    session.blocks.size() + "/" + session.planned)
            ), 10);
        } else {
            boolean noRawSpec = report.unavailableMs > 0 && report.settledMs == 0 && report.activeMs == 0 && report.drowsyMs == 0;
            ui.add(content, ui.equalRow(
                ui.metricTile(Texts.LENGTH.toString(), Texts.dialClock(report.durationMs), Ui.TEXT,
                    report.hasRawWaveform
                        ? Math.round(report.analyzedCleanPercent) + Texts.CLEAN_ANALYZED_SUFFIX.toString()
                        : Texts.NO_RAW16.toString()),
                ui.metricTile(Texts.STEADY.toString(), noRawSpec ? "—" : (Math.round(report.settledPercent) + "%"), Ui.SAGE,
                    noRawSpec ? Texts.METRIC_UNAVAILABLE.toString() : Texts.dialClock(report.settledMs)),
                ui.metricTile(Texts.MOVING.toString(), noRawSpec ? "—" : (Math.round(report.activePercent) + "%"), Ui.GOLD,
                    noRawSpec ? Texts.METRIC_UNAVAILABLE.toString() : Texts.dialClock(report.activeMs))
            ), 10);
            ui.add(content, ui.text(
                Texts.NUMBERS[0] + " " + Math.round(report.contactPercent) + "%  ·  "
                    + Texts.WAVEFORM + " " + session.waveform + "%  ·  "
                    + Texts.CLEAN_ANALYZED + " " + Math.round(report.analyzedCleanPercent) + "%",
                12f, Ui.MUTED), 6);
        }
        if (report.truncatedOrMalformed || !report.complete) {
            long analyzedSec = (report.analyzedIntervalMs > 0L ? report.analyzedIntervalMs : report.durationMs) / 1000L;
            String warn = report.truncatedOrMalformed
                ? Texts.MALFORMED_PREFIX.toString() + Texts.dialClock(analyzedSec * 1000L) + "."
                : Texts.THIS_RECORDING_IS_INCOMPLETE.toString();
            ui.add(content, ui.text(warn, 13, Ui.TERRACOTTA), 8);
        }

        LinearLayout bar = ui.row(), story = ui.column(), data = ui.column(), observe = ui.column();
        bar.setBackground(ui.box(Ui.SURFACE, Ui.BORDER, 11));
        bar.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        ui.addSized(story, timeline, 170, 4);
        if (session.research != null) research(story);
        ui.add(story, new AiReportCard(host, file, session, this::reportReview).card, 12);
        ui.add(observe, observation(), 4);
        LinearLayout[] panes = {story, data, observe};
        Texts.T[] titles = {Texts.STORY_AI, Texts.CHARTS_DATA, Texts.OBSERVE};
        float[] weights = {0.95f, 1.32f, 0.93f};
        ui.add(content, bar, 12);
        for (int i = 0; i < titles.length; i++) {
            final int tab = i;
            TextView button = ui.text(titles[i].toString(), 12, Ui.MUTED);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            button.setGravity(Gravity.CENTER);
            button.setSingleLine(true);
            button.setOnClickListener(v -> {
                if (tab == 1 && data.getChildCount() == 0) data.addView(SessionDataLab.build(host, ui, session.title, report, review));
                for (int j = 0; j < panes.length; j++) {
                    TextView item = (TextView) bar.getChildAt(j);
                    item.setBackground(j == tab ? ui.box(Ui.GOLD_TINT, Ui.GOLD, 8) : null);
                    item.setTextColor(j == tab ? Ui.GOLD : Ui.MUTED);
                    item.setSelected(j == tab);
                    panes[j].setVisibility(j == tab ? View.VISIBLE : View.GONE);
                }
            });
            bar.addView(button, new LinearLayout.LayoutParams(0, ui.dp(36), Texts.greek ? weights[i] : 1f));
            ui.add(content, panes[i], 10);
        }
        bar.getChildAt(0).performClick();

        ui.add(content, ui.equalRow(
            ui.button(Texts.DELETE.toString(), Ui.DANGER, v -> history.confirmDelete(file, session.title, dialog)),
            ui.button(Texts.CLOSE.toString(), Ui.OUTLINE, v -> dialog.dismiss())), 16);
        scroll.addView(content);
        ui.show(dialog);
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -2);
        return dialog;
    }

    private LinearLayout observation() {
        LinearLayout revCard = ui.card();
        revCard.addView(ui.section(Texts.YOUR_OBSERVATION_2_AXES.toString()));
        ui.add(revCard, ui.text(Texts.OBSERVATION_INTRO.toString(),
            12.5f, Ui.DIM), 4);

        // Axis 1: Day physiological state + Body feeling during session + Eyes
        ui.add(revCard, ui.section(Texts.AXIS_1_BODY_DAY_STATE.toString()), 12);
        choices(revCard, Review.DAY_STATE_KEYS, Review::dayStateLabel, review.dayState, true, value -> review.dayState = value);
        choices(revCard, Review.BODY_FEELING_KEYS, Review::bodyFeelingLabel, review.bodyFeeling, true, value -> review.bodyFeeling = value);
        choices(revCard, new String[]{"closed","open"}, k -> ("closed".equals(k) ? Texts.EYES_CLOSED : Texts.EYES_OPEN).toString(),
            review.eyes, false, value -> review.eyes = value);

        // Axis 2: Inner practice — Overall + 5 separate buckets per time slot
        ui.add(revCard, ui.section(Texts.AXIS_2_INNER_PRACTICE.toString()), 16);
        choices(revCard, Review.OVERALL_KEYS, Review::overallLabel, review.overallPresence, true, value -> review.overallPresence = value);

        if (!review.segments.isEmpty()) {
            ui.add(revCard, ui.section(Texts.PERIOD_INSTRUCTIONS.toString()), 14);
            FlowLayout segFlow = new FlowLayout(host, ui.dp(7), ui.dp(7));
            for (final Review.Segment seg : review.segments) {
                final TextView chip = ui.chip("");
                chip.setTextSize(12.5f);
                styleSegmentChip(chip, seg);
                chip.setOnClickListener(v -> {
                    seg.state = Review.nextCycleState(seg.state);
                    styleSegmentChip(chip, seg);
                    timeline.invalidate();
                });
                chip.setOnLongClickListener(v -> {
                    seg.state = Review.STATE_NONE;
                    styleSegmentChip(chip, seg);
                    timeline.invalidate();
                    return true;
                });
                segFlow.addView(chip);
            }
            ui.add(revCard, segFlow, 8);
            ui.add(revCard, ui.text(Texts.PERIOD_LEGEND.toString(), 11.5f, Ui.DIM), 6);
        }

        commentInput = ui.input(Texts.OBSERVATION_HINT.toString(), true);
        commentInput.setMinLines(3);
        commentInput.setText(review.comment);
        ui.add(revCard, commentInput, 10);

        ui.add(revCard, ui.button(Texts.SAVE_OBSERVATION.toString(), Ui.PRIMARY, v -> {
            Review copy = reportReview();
            v.setEnabled(false);
            HistoryScreen.WORKER.execute(() -> {
                Boolean copied = Review.store(file, copy, TodayStore.journal(host), session.title, report.wallUnixMs + report.durationMs);
                host.runOnUiThread(() -> {
                    if (host.isDestroyed()) return;
                    v.setEnabled(true);
                    if (copied == null) {
                        history.toast(Texts.COULD_NOT_SAVE.toString());
                        return;
                    }
                    timeline.invalidate();
                    host.reviewChanged();
                    history.toast((copied ? Texts.OBSERVATION_SAVED : Texts.OBSERVATION_JOURNAL_FAILED).toString());
                });
            });
        }), 10);
        return revCard;
    }

    private Review reportReview() {
        review.comment = commentInput.getText().toString().trim();
        return review.copy();
    }

    private void choices(LinearLayout card, String[] keys, Function<String, String> label, String initial,
                         boolean canClear, Consumer<String> set) {
        FlowLayout flow = new FlowLayout(host, ui.dp(7), ui.dp(7));
        for (String key : keys) {
            TextView chip = ui.chip(label.apply(key));
            chip.setTextSize(13);
            ui.setChip(chip, key.equals(initial));
            chip.setSelected(key.equals(initial));
            chip.setOnClickListener(v -> {
                boolean select = !canClear || !chip.isSelected();
                set.accept(select ? key : "");
                for (int i = 0; i < flow.getChildCount(); i++) {
                    TextView other = (TextView) flow.getChildAt(i);
                    boolean on = other == chip && select;
                    ui.setChip(other, on);
                    other.setSelected(on);
                }
            });
            flow.addView(chip);
        }
        ui.add(card, flow, 8);
    }

    private void styleSegmentChip(TextView chip, Review.Segment seg) {
        String st = Review.normalizeBucket(seg.state);
        String suffix = st.isEmpty() ? "" : (" · " + Review.stateLabel(st));
        chip.setText(seg.label + suffix);
        if (!st.isEmpty()) {
            chip.setBackground(ui.pressable(Ui.bucketColor(st, true), Ui.bucketColor(st, false), 18));
            chip.setTextColor(Ui.bucketColor(st, false));
        } else {
            chip.setBackground(ui.pressable(Ui.ELEVATED, Ui.BORDER, 18));
            chip.setTextColor(Ui.MUTED);
        }
    }

    private void research(LinearLayout content) {
        FlowLayout legend = new FlowLayout(host, ui.dp(16), ui.dp(6));
        for (String condition : new String[]{"effort", "usual"}) {
            boolean effort = condition.equals("effort");
            int pct = effort ? session.sensingClean : session.usualClean;
            String label = (effort ? Texts.SENSING : Texts.AS_USUAL).toString();
            legend.addView(legendItem(effort ? Ui.GOLD : Ui.DIM, label + (pct < 0 ? "" : "  " + pct + "% " + Texts.STRETCH_CLEAN.toString())));
        }
        Map<String, Object> counts = Json.obj(session.research, "catches_in");
        int sensing = Json.integer(counts, "effort", 0);
        legend.addView(legendItem(Ui.TEXT, History.catches(report.catches.size()) + (report.catches.isEmpty() ? "" :
            " (" + sensing + Texts.INSIDE_SENSING.toString())));
        ui.add(content, legend, 12);
        if (!report.catches.isEmpty()) {
            StringBuilder times = new StringBuilder();
            for (long at : report.catches) {
                if (times.length() > 0) times.append("  ·  ");
                times.append(Texts.dialClock(at));
            }
            ui.add(content, ui.section(Texts.WHEN_YOU_PRESSED.toString()), 16);
            ui.add(content, ui.text(times.toString(), 13.5f, Ui.TEXT), 8);
        }
        String fault = Texts.researchFault(Json.str(session.research,"fault",""));
        if (!fault.isEmpty()) ui.add(content, ui.text(Texts.DOES_NOT_COUNT.toString() + fault, 13, Ui.TERRACOTTA), 12);
    }

    private LinearLayout legendItem(int color, String text) {
        LinearLayout one = ui.row();
        one.addView(ui.dot(color, 9));
        TextView label = ui.text(text, 13.5f, Ui.TEXT);
        label.setPadding(ui.dp(6), 0, 0, 0);
        one.addView(label);
        return one;
    }
}
