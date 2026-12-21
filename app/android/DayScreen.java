package gr.fourthway.brainlink2;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Locale;

/** DayPane 69-165, 169-218, 239-278, 312-327 and 347-411, with v2's blind day recording. */
final class DayScreen extends RecordingPane {
    private final LinearLayout otherRunning;
    private final TextView otherTitle, offline;
    private final Choice state, duration, activity;
    private final Views.Ring dayRing;
    private final View contactDot;

    DayScreen(MainActivity host, DayScreen previous) {
        super(host, true);
        if (previous != null) carry(previous);
        otherRunning = ui.column();
        LinearLayout banner = ui.heroCard();
        banner.addView(ui.section(Texts.PRACTICE_RUNNING.toString()));
        otherTitle = ui.text("", 14, Ui.TEXT);
        ui.add(banner, otherTitle, 6);
        ui.add(banner, ui.button(Texts.BACK_PRACTICE.toString(), Ui.PRIMARY, v -> host.open(Today.PRACTICE)), 14);
        ui.add(otherRunning, banner, 4);

        LinearLayout card = ui.card();
        card.addView(ui.serif(Texts.MONITOR.toString(), 20, Ui.TEXT));
        ui.add(card, ui.text(Texts.MONITOR_NOTE.toString(), 13, Ui.MUTED), 4);
        ui.add(card, ui.section(Texts.HOW_TODAY.toString()), 14);
        state = Choice.chips(ui, Texts.MONITOR_STATES, previous == null ? host.prefs.getInt("dayState", 0) : previous.state.selected());
        ui.add(card, state.view(), 8);
        ui.add(card, ui.section(Texts.DURATION.toString()), 14);
        duration = Choice.chips(ui, Texts.DAY_LENGTHS, previous == null ? host.prefs.getInt("dayStep", 0) : previous.duration.selected());
        ui.add(card, duration.view(), 8);
        ui.add(setup, card, 12);
        offline = ui.text(Texts.DAY_CONNECT.toString(), 12.5f, Ui.TERRACOTTA);
        ui.add(setup, offline, 8);
        startButton(Texts.START_DAY, () -> {
            if (start(Practice.day(duration.selected(), state.selected())))
                host.prefs.edit().putInt("dayStep", duration.selected()).putInt("dayState", state.selected()).apply();
        });
        ui.add(setup, centered(ui.text(Texts.DAY_FOOT.toString(), 12, Ui.DIM)), 8);

        LinearLayout status = ui.heroCard();
        status.addView(centered(ui.serif(Texts.DAY_ACTIVE.toString(), 19, Ui.TEXT)));
        dayRing = ring(status, 172, 10);
        LinearLayout contactRow = ui.row();   // DayPane 178-186, 404-406
        contactRow.setGravity(Gravity.CENTER);
        contactDot = ui.dot(Ui.DIM, 9);
        contactRow.addView(contactDot);
        LinearLayout.LayoutParams label = new LinearLayout.LayoutParams(-2, -2);
        label.leftMargin = ui.dp(8);
        contactRow.addView(activeSignal, label);
        ui.add(status, contactRow, 6);
        ui.add(status, centered(ui.text(Texts.BREAKS.toString(), 12, Ui.DIM)), 8);
        ui.add(active, status, 4);
        LinearLayout chapters = ui.card();
        chapters.addView(ui.section(Texts.ACTIVITY.toString()));
        activity = Choice.chips(ui, Texts.ACTIVITIES, 0, 7);
        activity.onChange(i -> host.service.markDay(shownSession, Texts.ACTIVITY_IDS[i], Texts.ACTIVITIES[i].en));
        ui.add(chapters, activity.view(), 8);
        ui.add(active, chapters, 12);
        ui.add(active, ui.button(Texts.END_DAY.toString(), Ui.DANGER,
            v -> confirmFinish(Texts.DAY_ASK, Texts.SAVE, Texts.KEEP_GOING, false, "participant")), 12);
    }

    void show(Recorder.Snapshot s) {
        if (s.phase == Recorder.Phase.IDLE) {
            present(setup, s);
            visible(offline, s.link != Link.State.STREAMING);
        } else if (!s.day || s.phase == Recorder.Phase.REFERENCE) {
            present(otherRunning, s);
            String name = s.phase == Recorder.Phase.REFERENCE ? Texts.BEFORE_PRACTICE.toString() : s.title;
            otherTitle.setText(String.format(Locale.ROOT, Texts.PRACTICE_BANNER.toString(), name));
        } else {
            present(active, s);
            clock(dayRing, s, "", Ui.SLATE_BLUE);
            ui.setDot(contactDot, Texts.signalWarning(s) || s.poorSignal > 0 ? Ui.TERRACOTTA : s.poorSignal == 0 ? Ui.SAGE : Ui.MUTED);
            int selected = Arrays.asList(Texts.ACTIVITY_IDS).indexOf(s.activityId);
            if (selected != activity.selected()) activity.select(selected);
        }
    }
}
