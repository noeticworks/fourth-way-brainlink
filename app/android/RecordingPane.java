package gr.fourthway.brainlink2;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Shared pieces of PracticePane 141-167, 407-420, 493-506 and DayPane 81-105, 141-175. */
abstract class RecordingPane {
    final MainActivity host;
    final Ui ui;
    final ScrollView view;
    final LinearLayout setup, active;
    private final TextView message;
    final TextView activeSignal;
    long shownSession;
    private final LinearLayout page;
    private final View dot;
    private final TextView linkLine;
    private final Button linkButton;
    private LinearLayout shown;
    private long noSamplesSince = -1;
    private Texts.T refused;
    private Link.State paintedLink;
    private final boolean day;

    RecordingPane(MainActivity host, boolean day) {
        this.host = host;
        this.day = day;
        ui = host.ui;
        page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        page.setFocusableInTouchMode(true);
        view = new ScrollView(host);
        view.setFillViewport(true);
        view.addView(page);
        setup = ui.column();
        active = ui.column();
        LinearLayout strip = ui.row(), lines = ui.column();
        strip.setBackground(ui.gradientBox(Ui.SURFACE_TOP, Ui.SURFACE, Ui.BORDER, 14));
        strip.setPadding(ui.dp(16), ui.dp(9), ui.dp(10), ui.dp(9));
        strip.setMinimumHeight(ui.dp(58));
        dot = ui.dot(Ui.DIM, 10);
        strip.addView(dot);
        lines.addView(ui.bold(Texts.BRAINLINK.toString(), 14.5f, Ui.TEXT));
        linkLine = ui.text("", 13, Ui.MUTED);
        lines.addView(linkLine);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = ui.dp(12);
        lp.rightMargin = ui.dp(8);
        strip.addView(lines, lp);
        linkButton = ui.button("", Ui.PRIMARY, v -> linkTap());
        linkButton.setTextSize(14);
        linkButton.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        height(linkButton, 40);
        strip.addView(linkButton, new LinearLayout.LayoutParams(-2, ui.dp(40)));
        ui.add(setup, strip, 4);

        message = centered(ui.bold("", 14, Ui.MUTED));
        ui.add(setup, message, 10);
        activeSignal = centered(day ? ui.text("", 13.5f, Ui.MUTED) : ui.bold("", 14.5f, Ui.TERRACOTTA));
    }

    void carry(RecordingPane old) {
        noSamplesSince = old.noSamplesSince;
        refused = old.refused;
    }

    void present(LinearLayout panel, Recorder.Snapshot s) {
        shownSession = s.session;
        if (panel != shown) {
            page.removeAllViews();
            page.addView(panel);
            view.scrollTo(0, 0);
            shown = panel;
        }
        if (panel == setup) {
            showLink(s);
            String text = refused != null ? refused.toString() : s.note == Recorder.Note.NONE ? "" : Texts.note(s.note).toString();
            boolean warning = refused != null || s.note == Recorder.Note.WRITE_FAILED || s.note == Recorder.Note.NOT_OPENED
                || s.note == Recorder.Note.SAVED_WAVE_INCOMPLETE;
            message.setTextColor(warning ? Ui.TERRACOTTA : Ui.MUTED);
            message.setText(text);
            visible(message, !text.isEmpty());
        } else {
            if (panel == active) {
                String line = Texts.activeSignal(s);
                activeSignal.setText(line);
                activeSignal.setTextColor(Texts.signalWarning(s) ? Ui.TERRACOTTA : Ui.MUTED);
                visible(activeSignal, !line.isEmpty());
            }
            noSamplesSince = -1;
            refused = null;
        }
    }

    private void linkTap() {
        Recorder.Snapshot s = host.service.snapshot();
        refused = null;
        if (s.link == Link.State.STREAMING) host.open(Today.SIGNAL);
        else if (s.phase == Recorder.Phase.IDLE) {
            refused = host.toggleLink();
            present(setup, s);
        }
    }

    private void showLink(Recorder.Snapshot s) {
        boolean up = s.link == Link.State.STREAMING, off = s.link == Link.State.OFF;
        if (s.link != paintedLink) {
            paintedLink = s.link;
            ui.styleButton(linkButton, up ? Ui.OUTLINE : off ? Ui.PRIMARY : Ui.NEUTRAL);
            linkButton.setText((up ? Texts.SIGNAL : off ? Texts.CONNECT : Texts.CANCEL_STEP).toString());
        }
        boolean idle = off && !s.linkWhy.equals("not_found") && !s.linkWhy.equals("lost");
        boolean samples = up && s.wave != null && s.wave.length > 0;
        if (!up || samples) noSamplesSince = -1;
        else if (noSamplesSince < 0) noSamplesSince = SystemClock.elapsedRealtime();
        boolean flat = noSamplesSince >= 0 && SystemClock.elapsedRealtime() - noSamplesSince > 2500L;
        String contact = flat ? Texts.NO_SAMPLES.toString() : Texts.contact(s.poorSignal);
        String battery = s.batteryPct < 0 ? "" : " · " + s.batteryPct + "%";
        int color = !up ? (idle ? Ui.MUTED : off ? Ui.TERRACOTTA : Ui.GOLD)
            : flat || s.poorSignal > 0 ? Ui.TERRACOTTA : s.poorSignal < 0 || !samples ? Ui.MUTED : Ui.SAGE;
        String connected = day ? Texts.LINK_STREAMING + " · " + contact + battery : Texts.LINK_CONTACT + contact;
        linkLine.setText(up ? connected : idle ? Texts.OFFLINE.toString() : RecordService.linkText(s));
        linkLine.setTextColor(color);
        ui.setDot(dot, off ? Ui.DIM : color);
    }

    void explain(Texts.T why) {
        refused = why;
        if (why == null) return;
        message.setTextColor(Ui.TERRACOTTA);
        message.setText(why.toString());
        visible(message, true);
        Toast.makeText(host, why.toString(), Toast.LENGTH_LONG).show();
        if (why == Texts.NEED_BLUETOOTH) host.askPermissions();
    }

    boolean start(Recorder.Config config) {
        ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(view.getWindowToken(), 0);
        page.requestFocus();
        view.scrollTo(0, 0);   // creating the file can fail before this pane ever leaves setup
        Texts.T why = host.service.start(config);
        explain(why);
        return why == null;
    }

    void confirmFinish(Texts.T question, Texts.T yes, Texts.T no, boolean danger, String reason) {
        long session = shownSession;
        RecordService service = host.service;
        ui.confirm(question.toString(), yes.toString(), no.toString(), danger, () -> service.finish(session, reason));
    }

    void height(Button button, int dp) {
        button.setMinHeight(ui.dp(dp));
        button.setMinimumHeight(ui.dp(dp));
    }

    Button startButton(Texts.T label, Runnable action) {
        Button button = ui.button(label.toString(), Ui.PRIMARY, v -> action.run());
        button.setTextSize(16);
        height(button, 54);
        ui.add(setup, button, 12);
        return button;
    }

    Views.Ring ring(LinearLayout card, int height, int margin) {
        Views.Ring ring = new Views.Ring(host);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ui.dp(height));
        lp.topMargin = ui.dp(margin);
        card.addView(ring, lp);
        return ring;
    }

    static void clock(Views.Ring ring, Recorder.Snapshot s, String sub, int accent) {
        boolean timed = s.targetMs > 0;
        long time = timed ? Math.max(0L, s.targetMs - s.elapsedMs + 999L) : s.elapsedMs;
        float progress = timed ? s.elapsedMs / (float) s.targetMs : (s.elapsedMs % 60_000L) / 60_000f;
        ring.show(Ui.upper((timed ? Texts.REMAINING : Texts.DAY_ELAPSED).toString()), Texts.dialClock(time), sub, progress, !timed, accent);
    }

    static void visible(View v, boolean on) { v.setVisibility(on ? View.VISIBLE : View.GONE); }
    static TextView centered(TextView text) { text.setGravity(Gravity.CENTER); return text; }
}
