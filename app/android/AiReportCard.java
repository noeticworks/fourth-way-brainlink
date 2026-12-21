package gr.fourthway.brainlink2;

import android.view.*;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** HistoryPane 665–909. Switching reports and retrying a save never make another HTTP request. */
final class AiReportCard {
    private static final ExecutorService HTTP = Executors.newSingleThreadExecutor();
    // Main thread only. A dialog reopened during a request, or after a failed save, rejoins that request.
    private static final Map<File, Work> pending = new HashMap<>();
    static void deleted(File file) { pending.remove(file); }

    private static final class Work {
        Ai.Report ai, local;
        boolean busy, preferLocal;
        String status = "";
        WeakReference<AiReportCard> observer = new WeakReference<>(null);
        Work(History.Session s) { ai=s.aiReport; local=s.localReport; preferLocal=ai == null; }
    }

    final LinearLayout card;
    private final MainActivity host;
    private final Ui ui;
    private final File file;
    private final String title;
    private final Summary summary;
    private final Supplier<Review> observation;
    private final LinearLayout reports, switches;
    private final TextView status;
    private final Button offline, remote;
    private final Work work;
    private final ReportView renderer;

    AiReportCard(MainActivity host, File file, History.Session session, Supplier<Review> observation) {
        this.host = host;
        this.ui = host.ui;
        this.file = file;
        this.title = session.title;
        this.summary = session.summary;
        this.observation = observation;
        Work inFlight = pending.get(file);
        work = inFlight != null ? inFlight : new Work(session);
        work.observer = new WeakReference<>(this);
        renderer = new ReportView(ui);
        card = ui.card();
        card.addView(ui.section(Texts.AI_3_LEVEL_REPORT_OFFLINE_AI.toString()));
        switches = ui.row();
        ui.add(card,switches,6);
        status = ui.text("",12.5f,Ui.MUTED);
        ui.add(card,status,4);
        reports = ui.column();
        ui.add(card,reports,8);
        offline = ui.button(Texts.AI_ANALYSE_NOW_OFFLINE.toString(),Ui.PRIMARY,v -> start(null));
        remote = ui.button(Texts.AI_RUN_REMOTE.toString(),Ui.OUTLINE,v -> request());
        ui.add(card,ui.equalRow(offline,remote),12);
        ui.add(card,ui.button(Texts.AI_SETTINGS_BUTTON.toString(),Ui.OUTLINE,v -> AiDialogs.showSettingsDialog(host)),8);
        draw();
    }

    private void request() {
        AiStore store = new AiStore(host);
        AiStore.Request request = new AiStore.Request(store);
        if (Ai.requiresApiKey(request.url) && request.key.isEmpty()) {
            AiDialogs.toast(host,Texts.AI_KEY_REQUIRED.toString());
            AiDialogs.showSettingsDialog(host);
            return;
        }
        AiDialogs.consent(host,store,request,() -> start(request));
    }

    private void start(AiStore.Request request) {
        if (work.busy || host.service == null) return;
        Review review = observation.get();
        RecordService service = host.service;
        begin(request == null ? Texts.AI_PREPARING_THE_OFFLINE_REPORT.toString()
            : Texts.AI_WORKING.toString());
        HistoryScreen.WORKER.execute(() -> {
            try {
                if (!file.isFile()) throw new IOException(Texts.COULD_NOT_SAVE.toString());
                if (Ai.needsReviewSave(file, review, summary.durationMs)) {
                    Boolean copied = Review.store(file, review, TodayStore.journal(host), title, summary.wallUnixMs + summary.durationMs);
                    if (copied == null) throw new IOException(Texts.COULD_NOT_SAVE.toString());
                    host.runOnUiThread(() -> {
                        if (host.isDestroyed()) return;
                        if (!copied) AiDialogs.toast(host, Texts.OBSERVATION_JOURNAL_FAILED.toString());
                        if (host.visible()) host.reviewChanged();
                    });
                }
                HistoryScreen.SCAN.execute(() -> analyse(service, request, review));
            } catch (Exception failure) { done(null, request == null, Objects.toString(failure.getMessage(),"")); }
        });
    }

    private void analyse(RecordService service, AiStore.Request request, Review review) {
        try {
            if (!file.isFile()) { done(null, request == null, null); return; }
            File[] logs = service.directory.listFiles((d,n) -> n.endsWith(".jsonl"));
            if (logs == null) throw new IOException(Texts.INSIGHTS_FAILED.toString());
            service.settle();
            File running = service.snapshot().runningFile;
            if (!file.isFile()) { done(null, request == null, null); return; }
            if (request == null) {
                Ai.Report result = LocalReport.generate(summary, Review.current(file, review), Arrays.asList(logs), file, running);
                save(result, true);
            } else {
                String payload = Json.write(Ai.buildPayload(summary, review, Arrays.asList(logs), file, running));
                if (!file.isFile()) { done(null, false, null); return; }
                HTTP.execute(() -> send(request, payload));
            }
        } catch (Exception failure) { done(null, request == null, Objects.toString(failure.getMessage(),"")); }
    }

    private void send(AiStore.Request request, String payload) {
        try {
            if (!file.isFile()) { done(null, false, null); return; }
            Ai.Report result = Ai.executeRequest(request.url,request.key,request.origin,request.model,request.effort,request.prompt,payload);
            save(result, false);
        } catch (Exception failure) { done(null,false,Ai.sanitizeError(failure.getMessage(),request.key)); }
    }

    private void begin(String message) {
        work.busy = true;
        work.status = message;
        pending.put(file,work);
        draw();
    }

    private void save(Ai.Report result, boolean local) {
        if (local) Ai.saveLocalReport(file,result); else Ai.saveAnalysis(file,result);
        done(result,local,"");
    }

    private void done(Ai.Report result, boolean local, String error) {
        host.runOnUiThread(() -> {
            work.busy = false;
            work.status = result == null && error != null ? Texts.AI_ANALYSIS_ERROR.toString() + error : "";
            if (result != null) {
                if (local) work.local = result; else work.ai = result;
                work.preferLocal = local;
            }
            if (!file.isFile() || ((work.ai == null || work.ai.persisted) && (work.local == null || work.local.persisted)))
                pending.remove(file,work);
            AiReportCard current = work.observer.get();
            if (current != null && !current.host.isDestroyed()) {
                current.draw();
                if (result != null && result.persisted && current.host.visible()) current.host.reviewChanged();
            }
        });
    }

    private void draw() {
        switches.removeAllViews();
        reports.removeAllViews();
        boolean local = work.ai == null || (work.preferLocal && work.local != null);
        Ai.Report active = local ? work.local : work.ai;
        if (work.ai != null && work.local != null) {
            chip(Texts.AI_REPORT_CHIP.toString(),false,!local);
            chip(Texts.AI_OFFLINE.toString(),true,local);
        }
        switches.setVisibility(switches.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        offline.setEnabled(!work.busy);
        remote.setEnabled(!work.busy);
        status.setTextColor(!work.busy && !work.status.isEmpty() ? Ui.TERRACOTTA : Ui.DIM);
        String meta = active == null ? "" : (local ? Texts.AI_OFFLINE_PREFIX.toString() : "AI · ") + active.model;
        if (active != null && active.createdUnixMs > 0)
            meta += "  ·  "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,Texts.locale()).format(new Date(active.createdUnixMs));
        status.setText(work.status.isEmpty() ? meta : work.status);
        status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
        if (active == null) {
            ui.add(reports,ui.text(Texts.AI_REPORT_HINT.toString(),13.5f,Ui.MUTED),0);
            if (!"research".equals(summary.category) && !summary.phases.isEmpty()) renderer.addCollapsibleNumbersDrawer(reports,null,summary,false);
            return;
        }
        if (!active.persisted) {
            LinearLayout warning = ui.column();
            warning.setBackground(ui.box(Ui.SURFACE,Ui.TERRACOTTA,10));
            warning.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));
            warning.addView(ui.bold(Texts.AI_THE_REPORT_COULD_NOT_BE_SAVED.toString(),13,Ui.TERRACOTTA));
            ui.add(warning,ui.text(Texts.AI_SHOWN_TEMPORARILY_BELOW_SO_IT_IS_NOT.toString(),12.5f,Ui.TEXT),4);
            Button retry = ui.button(Texts.AI_RETRY_SAVE.toString(),Ui.OUTLINE,v -> {
                begin(Texts.AI_SAVING.toString());
                HistoryScreen.WORKER.execute(() -> save(active,local));
            });
            retry.setEnabled(!work.busy);
            ui.add(warning,retry,8);
            ui.add(reports,warning,4);
        }
        if (active.structured != null) renderer.renderStructuredReport(reports,active.structured,summary,LocalReport.MODEL.equals(active.model));
        else renderer.renderLegacyReport(reports,active.analysisText,summary);
    }

    private void chip(String label, boolean local, boolean selected) {
        TextView chip = ui.chip(label);
        ui.setChip(chip,selected);
        chip.setOnClickListener(v -> { work.preferLocal=local; draw(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,-2);
        if (switches.getChildCount() > 0) lp.leftMargin = ui.dp(8);
        switches.addView(chip,lp);
    }
}
