package gr.fourthway.brainlink2;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.*;

/** InsightsPane 44-73 and 108-252. The four cards share the most recent completed scan. */
final class InsightsScreen {
    final ScrollView view;
    private final MainActivity host;
    private final Ui ui;
    private final LinearLayout page;
    private volatile int generation; // changed only by the UI thread
    private static volatile Cache cache;

    private static final class Cache {
        final String key;
        final Insights.Data data;

        Cache(String key, Insights.Data data) {
            this.key = key;
            this.data = data;
        }
    }

    InsightsScreen(MainActivity host) {
        this.host = host;
        ui = host.ui;
        page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        view = new ScrollView(host);
        view.addView(page);
    }

    void stop() { generation++; }

    void show() {
        int ticket = ++generation;
        RecordService service = host.service;
        page.removeAllViews();
        ui.add(page, ui.text(Texts.INSIGHTS_WORKING.toString(), 13, Ui.MUTED), 8);
        HistoryScreen.SCAN.execute(() -> {
            if (ticket != generation) return;
            Insights.Data result = null;
            try {
                File[] files = service.directory.listFiles();
                // Wait AFTER listing: a writer already creating a listed file has now published its identity.
                // A writer started after the listing gets a new name, outside this list.
                service.settle();
                if (files != null && ticket == generation) {
                    List<File> list = Arrays.asList(files);
                    File running = service.snapshot().runningFile;
                    String key = Insights.fingerprint(list, running);
                    Cache previous = cache;
                    if (previous != null && key.equals(previous.key)) result = previous.data;
                    else {
                        result = Insights.compute(list, running, () -> ticket == generation);
                        if (result != null) cache = new Cache(key, result);
                    }
                }
            } catch (RuntimeException unreadable) { /* render the first app's failure line below */ }
            final Insights.Data data = result;
            host.runOnUiThread(() -> {
                if (ticket != generation || !host.visible()) return;
                page.removeAllViews();
                if (data == null) ui.add(page, ui.text(Texts.INSIGHTS_FAILED.toString(), 13, Ui.TERRACOTTA), 8);
                else render(data);
            });
        });
    }

    private void render(Insights.Data d) {
        LinearLayout overview = ui.heroCard();
        overview.addView(ui.section(Texts.OVERALL_SUMMARY.toString()));
        ui.add(overview, ui.equalRow(
            ui.metricTile(Texts.EXERCISES.toString(), Integer.toString(d.exCount), Ui.GOLD, ""),
            ui.metricTile(Texts.ALL_DAY.toString(), Integer.toString(d.dayCount), Ui.SLATE_BLUE, ""),
            ui.metricTile(Texts.CLEAN_EEG.toString(), Texts.dialClock(d.totalCleanSec * 1000L), Ui.SAGE, "")), 10);
        ui.add(page, overview, 4);
        signatures(d.sigs);
        if (d.dayCount > 0) activities(d.activities);
        LinearLayout research = ui.card();
        research.addView(ui.section(Texts.RESEARCH_FIRST_CHECK.toString()));
        ui.add(research, progress(Texts.SENSING_SEATED, d.resA), 10);
        ui.add(research, progress(Texts.DOUBLE_ATTENTION, d.resB), 8);
        ui.add(research, ui.text(Texts.RESEARCH_COUNT_HINT.toString(), 12.5f, Ui.MUTED), 10);
        ui.add(research, ui.button(Texts.GO_TO_PRACTICE.toString(), Ui.OUTLINE, v -> host.open(Today.PRACTICE)), 10);
        ui.add(page, research, 12);
    }

    private void signatures(Map<String, Insights.BucketSignature> sigs) {
        LinearLayout card = ui.card();
        card.addView(ui.section(Texts.PERSONAL_SIGNATURE.toString()));
        ui.add(card, ui.text(Texts.SIGNATURE_HINT.toString(), 12.5f, Ui.MUTED), 4);
        boolean empty = true;
        for (Insights.BucketSignature s : sigs.values()) {
            if (s.windows == 0) continue;
            empty = false;
            LinearLayout row = ui.column();
            row.setBackground(ui.box(Ui.ELEVATED, Ui.BORDER, 10));
            row.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            LinearLayout head = ui.row();
            head.addView(ui.dot(Ui.bucketColor(s.bucket, false), 10));
            LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0, -2, 1f);
            title.leftMargin = ui.dp(8);
            head.addView(ui.bold(Review.overallLabel(s.bucket), 14, Ui.TEXT), title);
            head.addView(ui.text(s.windows + " " + Texts.WINDOW_COUNT + " · " + s.sessions + Texts.SIGNATURE_SESSIONS, 11.5f, Ui.MUTED));
            row.addView(head);
            band(row, Texts.THETA_4_8_HZ, s.medDThetaDb, Ui.VIOLET, Ui.SLATE_BLUE, 8);
            band(row, Texts.LOW_ALPHA_8_10_HZ, s.medDLowAlphaDb, Ui.SAGE, Ui.TERRACOTTA, 5);
            band(row, Texts.HIGH_ALPHA_10_13_HZ, s.medDHighAlphaDb, Ui.TEAL, Ui.TERRACOTTA, 5);
            band(row, Texts.LOW_BETA_13_20_HZ, s.medDLowBetaDb, Ui.GOLD, Ui.SLATE_BLUE, 5);
            band(row, Texts.HIGH_BETA_20_30_HZ, s.medDHighBetaDb, Ui.TERRACOTTA, Ui.SAGE, 5);
            String extra = Texts.signatureMetrics(s);
            if (!extra.isEmpty()) ui.add(row, ui.text(extra, 11.5f, Ui.MUTED), 7);
            ui.add(card, row, 10);
        }
        if (empty) ui.add(card, ui.text(Texts.SIGNATURE_EMPTY.toString(), 13, Ui.DIM), 10);
        ui.add(page, card, 12);
    }

    private void band(LinearLayout row, Texts.T name, double db, int up, int down, int gap) {
        String value = Double.isNaN(db) ? "—" : String.format(Locale.ROOT, "%+.1f dB", db);
        ui.add(row, ui.deltaBarRow(name.toString(), "", db, value, up, down), gap);
    }

    private void activities(Map<String, Insights.ActivityProfile> profiles) {
        LinearLayout card = ui.card();
        card.addView(ui.section(Texts.DAY_PROFILE.toString()));
        ui.add(card, ui.text(Texts.DAY_PROFILE_HINT.toString(), 12.5f, Ui.MUTED), 4);
        if (profiles.isEmpty()) ui.add(card, ui.text(Texts.DAY_PROFILE_EMPTY.toString(), 12.5f, Ui.DIM), 8);
        for (Map.Entry<String, Insights.ActivityProfile> e : profiles.entrySet()) {
            Insights.ActivityProfile a = e.getValue();
            LinearLayout row = ui.column();
            row.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 9));
            row.setPadding(ui.dp(11), ui.dp(9), ui.dp(11), ui.dp(9));
            LinearLayout head = ui.row();
            head.addView(ui.bold(Texts.activity(e.getKey()), 13.5f, Ui.SLATE_BLUE), new LinearLayout.LayoutParams(0, -2, 1f));
            head.addView(ui.text(Texts.dialClock(a.totalMs), 12.5f, Ui.TEXT));
            row.addView(head);
            ui.add(row, ui.text(Texts.activityMetrics(a), 12, Ui.MUTED), 4);
            ui.add(card, row, 8);
        }
        ui.add(page, card, 12);
    }

    private LinearLayout progress(Texts.T label, int done) {
        LinearLayout row = ui.row();
        row.addView(ui.text(label.toString(), 14, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        for (int i = 0; i < 4; i++) {
            View dot = ui.dot(i < done ? Ui.GOLD : Ui.BORDER, 10);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(10), ui.dp(10));
            lp.leftMargin = ui.dp(5);
            row.addView(dot, lp);
        }
        TextView number = ui.bold(done + " / 4", 13.5f, done >= 4 ? Ui.SAGE : Ui.TEXT);
        number.setPadding(ui.dp(10), 0, 0, 0);
        row.addView(number);
        return row;
    }
}
