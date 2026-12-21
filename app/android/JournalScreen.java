package gr.fourthway.brainlink2;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.DateFormat;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** JournalPane 33-108, 136-181. Open notes and the shared daily aim from the one SQLite store. */
final class JournalScreen {
    final ScrollView view;
    private final MainActivity host;
    private final Ui ui;
    private final Journal journal;
    private final LinearLayout list;
    private final TextView aimShown;
    private final EditText aimInput, entryInput;
    private final Button aimButton;
    private String date;

    JournalScreen(MainActivity host, JournalScreen previous) {
        this.host = host;
        ui = host.ui;
        journal = TodayStore.journal(host);
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        page.setFocusableInTouchMode(true);
        view = new ScrollView(host);
        view.addView(page);

        LinearLayout aim = ui.heroCard();
        aim.addView(ui.section(Texts.PRACTICE_AIM_DAY.toString()));
        aimShown = ui.serif("", 18.5f, Ui.TEXT);
        ui.add(aim, aimShown, 8);
        aimInput = ui.input(Texts.JOURNAL_AIM_HINT.toString(), true);
        ui.add(aim, aimInput, 10);
        aimButton = ui.button("", Ui.NEUTRAL, v -> onAim());
        ui.add(aim, aimButton, 10);
        ui.add(page, aim, 4);

        LinearLayout write = ui.card();
        write.addView(ui.section(Texts.NEW_NOTE.toString()));
        entryInput = ui.input(Texts.NOTE_HINT.toString(), true);
        entryInput.setMinLines(3);
        ui.add(write, entryInput, 10);
        ui.add(write, ui.button(Texts.SAVE_NOTE.toString(), Ui.PRIMARY, v -> onSave()), 10);
        ui.add(page, write, 12);
        list = ui.column();
        ui.add(page, list, 6);
        if (previous != null) {
            date = previous.date;
            entryInput.setText(previous.entryInput.getText().toString());
            if (previous.aimInput.getVisibility() == View.VISIBLE) aimInput.setText(previous.aimInput.getText().toString());
        }
    }

    void show() {
        String today = Today.day(System.currentTimeMillis(), ZoneId.systemDefault());
        if (!today.equals(date)) aimInput.setText("");
        date = today;
        showAim(aimInput.getVisibility() == View.VISIBLE && aimInput.length() > 0);
        rebuildList();
    }

    private void showAim(boolean edit) {
        Today.Aim aim = journal.aim(date);
        boolean editing = edit || aim == null;
        aimShown.setText(aim == null ? "" : aim.text);
        aimShown.setVisibility(editing ? View.GONE : View.VISIBLE);
        aimInput.setVisibility(editing ? View.VISIBLE : View.GONE);
        aimButton.setText((editing ? Texts.SAVE_AIM : Texts.CHANGE_AIM).toString());
        ui.styleButton(aimButton, editing ? Ui.OUTLINE : Ui.NEUTRAL);
    }

    private void onAim() {
        long now = System.currentTimeMillis();
        date = Today.day(now, ZoneId.systemDefault());   // JournalPane 73-82 uses the date at the tap
        if (aimInput.getVisibility() != View.VISIBLE) {
            Today.Aim aim = journal.aim(date);
            aimInput.setText(aim == null ? "" : aim.text);
            aimInput.setSelection(aimInput.length());
            showAim(true);
        } else if (journal.saveAim(date, aimInput.getText().toString(), now)) {
            hideKeyboard();
            aimInput.setText("");
            showAim(false);
        } else toast(Texts.AIM_NOT_SAVED);
    }

    private void onSave() {
        String text = entryInput.getText().toString();
        if (text.trim().isEmpty()) return;
        if (!journal.add(text, System.currentTimeMillis())) { toast(Texts.NOTE_NOT_SAVED); return; }
        entryInput.setText("");
        hideKeyboard();
        rebuildList();
    }

    private void hideKeyboard() {
        ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private void toast(Texts.T reason) { Toast.makeText(host, reason.toString(), Toast.LENGTH_LONG).show(); }

    private void rebuildList() {
        list.removeAllViews();
        if (!journal.readable()) {
            ui.add(list, ui.text(Texts.TODAY_UNREADABLE.toString(), 13.5f, Ui.TERRACOTTA), 22);
            return;
        }
        List<Journal.Entry> entries = journal.entries();
        if (entries.isEmpty()) {
            TextView empty = ui.text(Texts.JOURNAL_EMPTY.toString(), 13.5f, Ui.MUTED);
            empty.setGravity(Gravity.CENTER);
            ui.add(list, empty, 22);
            return;
        }
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Texts.greek ? new Locale("el", "GR") : Locale.UK);
        for (Journal.Entry e : entries) {
            LinearLayout item = ui.column();
            item.setBackground(ui.pressableGradient(Ui.SURFACE_TOP, Ui.SURFACE, Ui.BORDER, 14));
            item.setPadding(ui.dp(16), ui.dp(13), ui.dp(16), ui.dp(15));
            String meta = format.format(new Date(e.timeMs)) + (e.session.isEmpty() ? "" : "  ·  " + e.session);
            item.addView(ui.text(meta, 12, Ui.MUTED));
            ui.add(item, ui.serif(e.text, 16, Ui.TEXT), 5);
            String detail = Texts.journalDetail(e.state, e.tags);
            if (!detail.isEmpty()) ui.add(item, ui.text(detail, 12.5f, Ui.GOLD_DIM), 5);
            item.setOnLongClickListener(v -> {
                ui.confirm(Texts.NOTE_DELETE_ASK.toString(), Texts.NOTE_DELETE.toString(), Texts.CANCEL.toString(), true, () -> {
                    if (journal.remove(e.id)) rebuildList();
                    else toast(Texts.NOTE_NOT_DELETED);
                });
                return true;
            });
            ui.add(list, item, 10);
        }
        ui.add(list, ui.text(Texts.NOTE_HOLD.toString(), 12.5f, Ui.DIM), 14);
    }
}
