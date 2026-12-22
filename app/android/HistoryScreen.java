package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** HistoryPane 63-253 and 292-331. Filters redraw the rows already in memory. */
final class HistoryScreen {
    static final ExecutorService WORKER = worker("fw2-history");
    static final ExecutorService SCAN = worker("fw2-scan");

    private final MainActivity host;
    private final Ui ui;
    final ScrollView view;
    private final LinearLayout list;
    private final TextView hint;
    private final TextView[] filters = new TextView[3];
    private final File summaries;
    private final List<Row> rows = new ArrayList<>();
    private int filter = History.ALL, scrollY;
    private volatile int generation;
    private boolean retired, wasBusy;
    private volatile AlertDialog progress;
    private AlertDialog inspector;

    private static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(job -> {
            Thread thread = new Thread(job, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    private static final class Row {
        final File file;
        Map<String, Object> info;
        final boolean reviewed, ai;
        Texts.T pending;
        View view;
        Row(File file, Map<String, Object> info, boolean ready) {
            this.file = file;
            this.info = info;
            pending = ready ? null : Texts.WORKING;
            Review review = Review.load(file);
            reviewed = review != null && review.hasContent();
            ai = Ai.hasAnyReport(file);
        }
        String category() { return Json.str(info,"category",""); }
        String title() { return History.title(Json.str(info,"title",""), category()); }
    }

    HistoryScreen(MainActivity host) {
        this.host = host;
        ui = host.ui;
        File cache = host.getExternalCacheDir();
        summaries = new File(cache == null ? host.getCacheDir() : cache, "summaries-" + host.service.installed());
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        FlowLayout bar = new FlowLayout(host, ui.dp(8), ui.dp(8));
        for (int i = 0; i < filters.length; i++) {
            final int index = i;
            TextView chip = ui.chip("");
            chip.setTextSize(13.5f);
            chip.setOnClickListener(v -> { filter = index; render(); });
            filters[i] = chip;
            bar.addView(chip);
        }
        ui.add(page, bar, 4);
        // HistoryPane 88-94: keep the shortcut within reach above the recording list.
        Button insights = ui.button(Texts.INSIGHTS_SHORTCUT.toString(), Ui.OUTLINE, v -> host.open(Today.INSIGHTS));
        insights.setTextSize(13);
        insights.setMinHeight(ui.dp(42));
        insights.setMinimumHeight(ui.dp(42));
        ui.add(page, insights, 14);
        list = ui.column();
        ui.add(page, list, 4);
        hint = ui.text("", 12.5f, Ui.DIM);
        ui.add(page, hint, 14);
        view = new ScrollView(host);
        view.addView(page);
        render();
    }

    void carry(HistoryScreen old, boolean shown) {
        old.retired = true;
        old.generation++;
        old.cancelAnalysis();
        if (old.inspector != null) old.inspector.dismiss();
        filter = old.filter;
        if (shown) scrollY = old.view.getScrollY();
    }

    void show(Recorder.Snapshot s, boolean shown) {
        boolean busy = s.phase != Recorder.Phase.IDLE;
        if (wasBusy && !busy && shown) load();
        wasBusy = busy;
    }

    private static boolean recording() {
        RecordService service = RecordService.alive;
        return service != null && service.snapshot().phase != Recorder.Phase.IDLE;
    }

    private File cache(File f) {
        return new File(summaries, Review.companion(f,".json").getName());
    }

    void load() {
        int ticket = ++generation;
        RecordService service = host.service;
        if (rows.isEmpty()) hint.setText(Texts.LOADING_SESSIONS.toString());
        WORKER.execute(() -> {
            service.settle();
            summaries.mkdirs();
            // A later installation uses a different engine cache.
            File[] old = summaries.getParentFile().listFiles((d, n) -> n.startsWith("summaries-") && !n.equals(summaries.getName()));
            if (old != null) for (File folder : old) {
                File[] files = folder.listFiles();
                if (files != null) for (File f : files) f.delete();
                folder.delete();
            }
            File[] files = service.directory.listFiles((d, n) -> n.endsWith(".jsonl") && n.length() > 6);
            List<Row> found = new ArrayList<>();
            if (files != null) {
                Arrays.sort(files, Collections.reverseOrder());
                for (File file : files) {
                    if (ticket != generation) return;
                    if (recording() && !Recording.hasEnd(file)) continue;
                    Map<String, Object> info = readCache(cache(file), file);
                    found.add(new Row(file, info == null ? header(file) : info, info != null));
                }
            }
            host.runOnUiThread(() -> {
                if (ticket != generation || host.isDestroyed()) return;
                rows.clear();
                rows.addAll(found);
                render();
                int y = scrollY;
                if (y > 0) view.post(() -> view.scrollTo(0, y));
                scrollY = 0;
                fillMissing(ticket, 0);
            });
        });
    }

    /** A cheap placeholder, including its correct filter and title, before a long session is analysed. */
    private static Map<String, Object> header(File file) {
        try (BufferedReader input = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = input.readLine()) != null && line.trim().isEmpty()) { }
            if (line != null) {
                Map<String, Object> start = Json.obj(Json.object(line),"data");
                if (start != null) return Json.of("category", Json.str(start,"category",""),"title", Json.str(start,"title",""),
                    "wallUnixMs", Json.lng(start,"wall_unix_ms", file.lastModified()));
            }
        } catch (IOException | Json.Bad ignored) { }
        return Collections.emptyMap();
    }

    private static String fileStamp(File log) {
        File raw = Recording.waveFile(log);
        return log.length() + ":" + log.lastModified() + ":"
            + (raw != null && raw.isFile() ? raw.length() + ":" + raw.lastModified() : "none");
    }

    private static Map<String, Object> readCache(File cache, File log) {
        if (cache.isFile()) try {
            Map<String, Object> data = Json.object(new String(Files.readAllBytes(cache.toPath()), StandardCharsets.UTF_8));
            if (data.containsKey("catchCount") && data.containsKey("waveformPercent")
                    && fileStamp(log).equals(Json.str(data, "fileStamp", ""))) return data;
        } catch (IOException | Json.Bad ignored) { }
        return null;
    }

    /** Queue one missing summary at a time and display each result as it arrives. */
    private void fillMissing(int ticket, int from) {
        while (from < rows.size() && rows.get(from).pending == null) from++;
        if (from >= rows.size()) return;
        if (recording()) {
            for (Row row : rows) if (row.pending == Texts.WORKING) row.pending = Texts.LATER;
            render();
            return;
        }
        Row row = rows.get(from);
        int next = from + 1;
        SCAN.execute(() -> {
            if (ticket != generation) return;
            Map<String, Object> info = null;
            boolean busy = recording();
            if (!busy) try {
                String stamp = fileStamp(row.file);
                info = History.card(History.Session.read(row.file,false));
                info.put("fileStamp", stamp);
                summaries.mkdirs();   // Android may have cleared the cache since the list was made
                File kept = cache(row.file), part = new File(summaries, kept.getName()+".part");
                Files.write(part.toPath(), Json.write(info).getBytes(StandardCharsets.UTF_8));
                Files.move(part.toPath(), kept.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException ignored) { } // cache is optional; still show a successful analysis
            final Map<String, Object> done = info;
            host.runOnUiThread(() -> {
                if (ticket != generation || host.isDestroyed()) return;
                if (done != null) row.info = done;
                row.pending = done != null ? null : busy ? Texts.LATER : Texts.UNREADABLE;
                int index = list.indexOfChild(row.view);
                if (index >= 0) {
                    android.view.ViewGroup.LayoutParams lp = row.view.getLayoutParams();
                    list.removeViewAt(index);
                    list.addView(row.view = card(row), index, lp);
                }
                fillMissing(ticket, next);
            });
        });
    }

    private void render() {
        int day = 0;
        list.removeAllViews();
        for (Row row : rows) {
            if (History.matches(History.DAY, row.category())) day++;
            row.view = null;
            if (History.matches(filter, row.category())) ui.add(list, row.view = card(row), 10);
        }
        int[] counts = {rows.size(), rows.size() - day, day};
        String[] names = {Texts.ALL.toString(), Texts.EXERCISES.toString(), Texts.DAY.toString()};
        for (int i = 0; i < filters.length; i++) {
            filters[i].setText(names[i] + " (" + counts[i] + ")");
            ui.setChip(filters[i], i == filter);
        }
        boolean empty = list.getChildCount() == 0;
        hint.setGravity(empty ? Gravity.CENTER : Gravity.START);
        hint.setText(empty ? filter == History.DAY
            ? Texts.HISTORY_NO_DAYS.toString()
            : Texts.NO_SAVED_SESSIONS_YET.toString()
            : Texts.HISTORY_HINT.toString());
    }

    String date(File file, long time) {
        return time > 0 ? DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Texts.locale()).format(new Date(time))
            : Texts.when(Review.companion(file,"").getName());
    }

    private View card(Row row) {
        Map<String, Object> s = row.info;
        boolean day = History.matches(History.DAY, row.category());
        LinearLayout item = ui.column(), head = ui.row();
        item.setBackground(ui.pressableGradient(Ui.SURFACE_TOP, Ui.SURFACE, day ? Ui.SLATE_BLUE : Ui.BORDER, 14));
        item.setPadding(ui.dp(16), ui.dp(13), ui.dp(16), ui.dp(14));
        head.addView(ui.serif(row.title(), 16.5f, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        if (day) {
            TextView tag = ui.text(Texts.DAY_BADGE.toString(), 10.5f, Ui.SLATE_BLUE);
            tag.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
            tag.setBackground(ui.box(Ui.SLATE_TINT, Ui.SLATE_BLUE, 10));
            head.addView(tag);
        }
        item.addView(head);
        String date = date(row.file, Json.lng(s,"wallUnixMs", 0));
        String mode = day ? Texts.ALL_DAY_LOG.toString() : History.kind(row.category());
        ui.add(item, ui.text(date + (row.pending == null ? "  ·  " + Texts.dialClock(Json.lng(s,"durationMs", 0)) : "") + "  ·  " + mode, 12.5f, Ui.MUTED), 4);
        if (row.pending != null) ui.add(item, ui.text(row.pending.toString(), 12.5f, Ui.MUTED), 2);
        else {
            String signal = History.waveformLabel(s);
            if ("research".equals(row.category())) signal += "  ·  " + History.catches(Json.integer(s,"catchCount", 0));
            String state = Review.dayStateLabel(Json.str(s,"dayState",""));
            if (!state.isEmpty()) signal += "  ·  " + state;
            if (Json.bool(s,"hasBaseline", false)) {
                String task = Json.str(s,"baselineTask","quiet");
                signal += "  ·  " + Texts.BASELINE_BADGE.toString() + (task.isEmpty() || "quiet".equals(task) ? "" : " (" + Texts.taskLabel(task) + ")");
            }
            if (row.reviewed) signal += "  ·  " + Texts.REVIEWED.toString();
            if (row.ai) signal += "  ·  AI";
            ui.add(item, ui.text(signal, 12.5f, Ui.MUTED), 2);
            if (!Json.bool(s,"complete", true) || Json.bool(s,"truncatedOrMalformed", false))
                ui.add(item, ui.text(Texts.INCOMPLETE_RECORDING.toString(), 12.5f, Ui.TERRACOTTA), 2);
            String fault = Texts.researchFault(Json.str(s,"fault",""));
            if (!fault.isEmpty()) ui.add(item, ui.text(Texts.DOES_NOT_COUNT + fault, 12.5f, Ui.TERRACOTTA), 2);
            Views.Strip strip = new Views.Strip(host);
            strip.show(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ui.dp(12));
            lp.topMargin = ui.dp(8);
            item.addView(strip, lp);
        }
        item.setOnClickListener(v -> inspect(row.file));
        item.setOnLongClickListener(v -> { confirmDelete(row.file, row.title(), null); return true; });
        return item;
    }

    boolean inspecting() { return inspector != null || progress != null; }

    void cancelAnalysis() {
        if (progress != null) { progress.dismiss(); progress = null; }
    }

    void inspect(File file) {
        if (!host.visible()) return;
        cancelAnalysis();
        AlertDialog wait = new AlertDialog.Builder(host).setMessage(Texts.ANALYSING_THE_SESSION.toString()).setCancelable(true).create();
        progress = wait;
        wait.setOnCancelListener(d -> {
            if (progress != wait) return;
            progress = null;
            if (host.visible()) host.refresh();
        });
        ui.show(wait);
        WORKER.execute(() -> {
            if (progress != wait) return;
            History.Session session = null;
            File kept = null;
            try {
                if (!recording() || Recording.hasEnd(file)) {
                    session = History.Session.read(file);
                    if (progress == wait) kept = Review.preserveUnreadable(file);
                }
            } catch (IOException | RuntimeException ignored) { }
            final History.Session done = session;
            final File preserved = kept;
            host.runOnUiThread(() -> {
                if (progress != wait) return;
                cancelAnalysis();
                if (retired || !host.visible()) return;
                if (done == null) { toast(Texts.COULD_NOT_READ_THIS_SESSION.toString()); host.refresh(); return; }
                if (preserved != null) toast(Texts.REVIEW_PRESERVED.toString() + preserved.getName());
                if (inspector != null) inspector.dismiss();
                inspector = new SessionInspector(host, this, file, done).show();
                inspector.setOnDismissListener(d -> {
                    if (d != inspector) return;
                    inspector = null;
                    if (!retired && host.visible()) host.refresh();
                });
            });
        });
    }

    void confirmDelete(File file, String title, AlertDialog parent) {
        ui.confirm(title + "\n" + Texts.DELETE_ASK, Texts.DELETE.toString(), Texts.CANCEL.toString(), true, () -> {
            generation++;
            WORKER.execute(() -> {
                boolean deleted;
                try {
                    History.delete(file, cache(file));
                    deleted = true;
                } catch (IOException | RuntimeException failure) { deleted = false; }
                final boolean ok = deleted;
                host.runOnUiThread(() -> {
                    if (retired || host.isDestroyed()) return;
                    if (ok) AiReportCard.deleted(file);
                    if (parent != null && ok) parent.dismiss();
                    if (!ok) toast(Texts.COULD_NOT_DELETE_THE_RECORDING.toString());
                    if (ok) host.reviewChanged();
                    else load();
                });
            });
        });
    }

    void toast(String text) { Toast.makeText(host, text, Toast.LENGTH_LONG).show(); }
}
