package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import android.content.Intent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.time.ZoneId;

/**
 * The Today screen, the first app's TodayPane: the aim of the day with its evening verdict and the
 * month's count, the three shortcuts, his own passages with the passage of the day, Manage and
 * Export, and the self-remembering reminders with the sitting bell. The rules are Today's, and the
 * words are the first app's (Texts).
 */
final class TodayScreen {
    final ScrollView view;
    private final MainActivity host;
    private final Ui ui;
    private final Today today;
    private final LinearLayout page;

    TodayScreen(MainActivity host) {
        this.host = host;
        ui = host.ui;
        today = TodayStore.get(host);
        page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        view = new ScrollView(host);
        view.addView(page);
        show();
    }

    private static String day() { return Today.day(System.currentTimeMillis(), ZoneId.systemDefault()); }

    /** Builds the cards anew: after each change, and when the tab or the window is opened, so that a new day shows its own aim. */
    void show() {
        page.removeAllViews();
        String date = day();
        if (!today.readable()) ui.add(page, ui.text(Texts.TODAY_UNREADABLE.toString(), 13f, Ui.TERRACOTTA), 8);

        LinearLayout aimCard = ui.heroCard();
        aimCard.addView(ui.section(Texts.AIM.toString()));
        Today.Aim aim = today.aim(date);
        if (aim != null) {
            boolean kept = Today.KEPT.equals(aim.verdict), lost = Today.LOST.equals(aim.verdict);
            ui.add(aimCard, ui.serif(aim.text, 17f, Ui.TEXT), 8);
            ui.add(aimCard, ui.text((kept ? Texts.AIM_KEPT : lost ? Texts.AIM_LOST : Texts.AIM_WAITS).toString(), 12.5f, kept ? Ui.SAGE : lost ? Ui.TERRACOTTA : Ui.MUTED), 6);
            if (!aim.reflection.isEmpty()) ui.add(aimCard, ui.text("«" + aim.reflection + "»", 13f, Ui.MUTED), 4);
            ui.add(aimCard, ui.equalRow(ui.button(Texts.KEPT.toString(), kept ? Ui.PRIMARY : (lost ? Ui.NEUTRAL : Ui.OUTLINE), v -> review(date, Today.KEPT)),
                ui.button(Texts.LOST.toString(), lost ? Ui.OUTLINE : Ui.NEUTRAL, v -> review(date, Today.LOST)), ui.button(Texts.EDIT.toString(), Ui.NEUTRAL, v -> aimDialog(date))), 12);
        } else {
            ui.add(aimCard, ui.text(Texts.AIM_NONE.toString(), 13.5f, Ui.MUTED), 6);
            ui.add(aimCard, ui.button(Texts.AIM_SET.toString(), Ui.PRIMARY, v -> aimDialog(day())), 12);   // the day at the tap: the card may have stood past midnight
        }
        String month = today.month(date.substring(0, 7));
        if (month != null) ui.add(aimCard, ui.text(month, 12f, Ui.GOLD_DIM), 10);
        ui.add(page, aimCard, 2);
        // TodayPane 99-105.
        ui.add(page, ui.equalRow(ui.button(Texts.GO_OBSERVE.toString(), Ui.PRIMARY, v -> host.go(Today.Way.OBSERVE)),
            ui.button(Texts.GO_SITTING.toString(), Ui.OUTLINE, v -> host.go(Today.Way.SITTING)),
            ui.button(Texts.GO_EEG.toString(), Ui.NEUTRAL, v -> host.go(Today.Way.SIGNAL))), 12);

        LinearLayout notes = ui.card();
        notes.addView(ui.section(Texts.PASSAGES.toString()));
        Today.Passage ofDay = today.passageOf(date);
        if (ofDay == null) ui.add(notes, ui.text(Texts.PASSAGES_NONE.toString(), 13f, Ui.MUTED), 6);
        else if (!ofDay.title.isEmpty()) ui.add(notes, ui.bold(ofDay.title, 13f, Ui.GOLD), 6);
        if (ofDay != null) ui.add(notes, ui.serif(ofDay.body, 15.5f, Ui.TEXT), 4);
        ui.add(notes, ui.equalRow(ui.button(Texts.PASSAGE_ADD.toString(), Ui.OUTLINE, v -> addDialog()),
            ui.button(Texts.PASSAGE_ALL + " (" + today.passages().size() + ")", Ui.NEUTRAL, v -> manageDialog()),
            ui.button(Texts.EXPORT.toString(), Ui.NEUTRAL, v -> export())), 12);
        ui.add(notes, ui.text(Texts.EXPORT_HINT.toString(), 12f, Ui.MUTED), 6);
        ui.add(page, notes, 12);

        Today.Reminders r = today.reminders();
        LinearLayout pings = ui.card();
        pings.addView(ui.section(Texts.REMINDERS.toString()));
        ui.add(pings, ui.text(r.on ? Texts.remindersOn(r.perDay) : Texts.REMINDERS_OFF.toString(), 13f, r.on ? Ui.SAGE : Ui.MUTED), 6);
        ui.add(pings, ui.equalRow(ui.button((r.on ? Texts.TURN_OFF : Texts.TURN_ON).toString(), r.on ? Ui.NEUTRAL : Ui.OUTLINE, v -> {
                if (saveReminders(today.reminders().turned(!r.on), !r.on)) show();
            }), ui.button(Texts.CONFIGURE.toString(), Ui.NEUTRAL, v -> remindersDialog()),
            ui.button(Texts.BELL_TEST.toString(), Ui.NEUTRAL, v -> Bell.strike())), 12);
        ui.add(page, pings, 12);
    }

    /** Saves the reminders' settings, then sets the next reminder or takes the waiting one away. */
    private boolean saveReminders(Today.Reminders next, boolean turnedOn) {
        if (!today.saveReminders(next)) {
            toast(Texts.REMINDERS_NOT_SAVED);
            return false;
        }
        if (turnedOn) host.askNotificationPermission();   // a reminder is a notification; Android asks once, and a no leaves them silent
        ReminderReceiver.set(host, turnedOn);
        return true;
    }

    private void remindersDialog() {
        Today.Reminders now = today.reminders();
        LinearLayout box = box(Texts.REMINDER_SETTINGS);
        int[] count = {now.perDay};
        boolean[] bell = {now.bell};
        TextView counts = ui.bold(Texts.remindersCount(count[0]), 14f, Ui.GOLD);
        ui.add(box, counts, 10);
        ui.add(box, ui.equalRow(ui.button("−1", Ui.NEUTRAL, v -> counts.setText(Texts.remindersCount(count[0] = Math.max(1, count[0] - 1)))),
            ui.button("+1", Ui.NEUTRAL, v -> counts.setText(Texts.remindersCount(count[0] = Math.min(12, count[0] + 1))))), 8);
        TextView chip = ui.chip(Texts.BELL_OPTION.toString());
        ui.setChip(chip, bell[0]);
        chip.setOnClickListener(v -> ui.setChip(chip, bell[0] = !bell[0]));
        ui.add(box, chip, 10);
        ui.add(box, ui.section(Texts.PROMPTS_OWN.toString()), 12);
        EditText prompts = ui.input(Texts.PROMPTS_HINT.toString(), true);
        prompts.setText(now.promptsText());
        ui.add(box, prompts, 6);
        finish(box, Texts.SAVE, () -> saveReminders(new Today.Reminders(today.reminders().on, count[0], bell[0], prompts.getText().toString()), false));
    }

    private void toast(Object text) {
        Toast.makeText(host, text.toString(), Toast.LENGTH_LONG).show();
    }

    private void review(String date, String verdict) {
        if (today.review(date, verdict, System.currentTimeMillis())) show();
        else toast(Texts.REVIEW_NOT_SAVED);
    }

    /** A dialog's face in the first app's form: its title, then what the caller adds. */
    private LinearLayout box(Texts.T title) {
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        box.setBackground(ui.box(Ui.BG, Ui.BORDER, 14));
        box.addView(ui.serif(title.toString(), 19f, Ui.TEXT));
        return box;
    }

    /** Cancel beside the button that acts; a touch outside does not close a dialog he is writing in. */
    private void finish(LinearLayout box, Texts.T act, java.util.function.BooleanSupplier done) {
        ScrollView scroll = new ScrollView(host);   // a long text keeps the buttons in reach
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(host).setView(scroll).create();
        dialog.setCanceledOnTouchOutside(false);
        ui.add(box, ui.equalRow(ui.button(Texts.CANCEL.toString(), Ui.NEUTRAL, v -> dialog.dismiss()), ui.button(act.toString(), Ui.PRIMARY, v -> {
            if (!done.getAsBoolean()) return;
            dialog.dismiss();
            show();
        })), 14);
        ui.show(dialog);
    }

    private void aimDialog(String date) {
        Today.Aim now = today.aim(date);
        LinearLayout box = box(Texts.AIM);
        EditText text = ui.input(Texts.AIM_HINT.toString(), true), note = ui.input(Texts.AIM_NOTE_HINT.toString(), true);
        if (now != null) text.setText(now.text);
        if (now != null) note.setText(now.reflection);
        ui.add(box, text, 10);
        ui.add(box, note, 8);
        finish(box, Texts.SAVE, () -> {
            boolean saved = today.saveAim(date, text.getText().toString(), note.getText().toString(), System.currentTimeMillis());
            if (!saved) toast(Texts.AIM_NOT_SAVED);
            return saved;
        });
    }

    private void addDialog() {
        LinearLayout box = box(Texts.PASSAGE_NEW);
        EditText title = ui.input(Texts.PASSAGE_TITLE_HINT.toString(), false), body = ui.input(Texts.PASSAGE_BODY_HINT.toString(), true);
        ui.add(box, title, 10);
        ui.add(box, body, 8);
        finish(box, Texts.ADD, () -> {
            boolean empty = body.getText().toString().trim().isEmpty();
            boolean saved = !empty && today.addPassage(title.getText().toString(), body.getText().toString(), System.currentTimeMillis());
            if (!saved) toast(empty ? Texts.PASSAGE_EMPTY : Texts.PASSAGE_NOT_SAVED);
            return saved;
        });
    }

    private void manageDialog() {
        LinearLayout box = box(Texts.PASSAGES_YOURS);
        ScrollView scroll = new ScrollView(host);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(host).setView(scroll).create();
        if (today.passages().isEmpty()) ui.add(box, ui.text(Texts.PASSAGES_EMPTY.toString(), 13.5f, Ui.MUTED), 10);
        for (Today.Passage p : today.passages()) {
            LinearLayout row = ui.column();
            row.setBackground(ui.box(Ui.SURFACE, Ui.BORDER, 10));
            row.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            if (!p.title.isEmpty()) row.addView(ui.bold(p.title, 13f, Ui.GOLD));
            ui.add(row, ui.text(p.body, 13.5f, Ui.TEXT), p.title.isEmpty() ? 0 : 4);
            ui.add(row, ui.button(Texts.PASSAGE_DELETE.toString(), Ui.DANGER, v -> {
                if (!today.deletePassage(p.id)) {
                    toast(Texts.PASSAGE_NOT_DELETED);
                    return;
                }
                dialog.dismiss();
                show();
            }), 8);
            ui.add(box, row, 8);
        }
        ui.add(box, ui.button(Texts.CLOSE.toString(), Ui.OUTLINE, v -> dialog.dismiss()), 14);
        ui.show(dialog);
    }

    /** Writes the export over the last one and opens Android's share sheet with the same text; what happens there is his. */
    private void export() {
        File saved = today.writeExport(host.getExternalFilesDir(null));
        if (saved == null) {
            toast(Texts.EXPORT_FAILED);
            return;
        }
        toast(Texts.EXPORT_SAVED + saved.getName());
        Intent share = new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_SUBJECT, Texts.EXPORT_SUBJECT.toString())
            .putExtra(Intent.EXTRA_TEXT, today.export());
        try {
            host.startActivity(Intent.createChooser(share, Texts.EXPORT_CHOOSER.toString()));
        } catch (RuntimeException tooLargeOrNoSheet) {
            // The file is written. A text too large for Android to pass on must not end the app, and a recording with it.
        }
    }
}
