package gr.fourthway.brainlink2;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pick one of a few options, all of them in view. Replaces the dropdowns of
 * v0.2: either a wrapping row of chips, or a list of rows with a line of
 * explanation under each title.
 */
// First app: Choice.java 13-88, the chips and the two Research rows of PracticePane 176-222.
final class Choice {
    interface Listener { void onChange(int index); }

    private final Ui ui;
    private final View view;
    private final View[] items;
    private final TextView[] titles;
    private final boolean rows;
    private int selected;
    private Listener listener;

    private Choice(Ui ui, View view, View[] items, TextView[] titles, boolean rows, int initial) {
        this.ui = ui;
        this.view = view;
        this.items = items;
        this.titles = titles;
        this.rows = rows;
        this.selected = Math.max(0, Math.min(items.length - 1, initial));
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            items[i].setOnClickListener(v -> {
                select(index);
                if (listener != null) listener.onChange(index);
            });
        }
        paint();
    }

    static Choice chips(Ui ui, String[] labels, int initial, int gap) {
        FlowLayout flow = new FlowLayout(ui.context, ui.dp(gap), ui.dp(gap));
        TextView[] chips = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            chips[i] = ui.chip(labels[i]);
            flow.addView(chips[i]);
        }
        return new Choice(ui, flow, chips, chips, false, initial);
    }

    static Choice chips(Ui ui, Texts.T[] labels, int initial) {
        return chips(ui, labels, initial, 8);
    }

    static Choice chips(Ui ui, Texts.T[] labels, int initial, int gap) {
        String[] names = new String[labels.length];
        for (int i = 0; i < labels.length; i++) names[i] = labels[i].toString();
        return chips(ui, names, initial, gap);
    }

    static Choice rows(Ui ui, Texts.T[] labels, Texts.T[] descriptions, int initial) {
        LinearLayout list = ui.column();
        View[] boxes = new View[labels.length];
        TextView[] titles = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            LinearLayout box = ui.column();
            box.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(10));
            box.setGravity(Gravity.CENTER_VERTICAL);
            titles[i] = ui.text(labels[i].toString(), 14.5f, Ui.TEXT);
            box.addView(titles[i]);
            TextView desc = ui.text(descriptions[i].toString(), 12.5f, Ui.MUTED);
            ui.add(box, desc, 1);
            ui.add(list, box, i == 0 ? 0 : 6);
            boxes[i] = box;
        }
        return new Choice(ui, list, boxes, titles, true, initial);
    }

    View view() { return view; }
    int selected() { return selected; }
    void onChange(Listener l) { this.listener = l; }

    void select(int index) {
        selected = Math.max(-1, Math.min(items.length - 1, index));
        paint();
    }

    private void paint() {
        for (int i = 0; i < items.length; i++) {
            boolean on = i == selected;
            items[i].setSelected(on);
            if (rows) {
                items[i].setBackground(ui.pressable(on ? Ui.GOLD_TINT : Ui.ELEVATED, on ? Ui.GOLD : Ui.BORDER, 10));
                titles[i].setTextColor(on ? Ui.GOLD : Ui.TEXT);
            } else {
                ui.setChip(titles[i], on);
            }
        }
    }
}
