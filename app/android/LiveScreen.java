package gr.fourthway.brainlink2;

import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** SignalPane 59-210 and 294-452, with the waveform tick of PracticeActivity 207-230. */
final class LiveScreen {
    final ScrollView view;
    private final MainActivity host;
    private final Ui ui;
    private final Views.Wave wave;
    private final LiveSpectrumView spectrum;
    private final View dot;
    private final TextView status, caption, posture, packets;
    private final Button link;
    private final LinearLayout banner, specCard, chipCard;
    private final View[] hiddenWhenBlind;
    private final TextView[] modes = new TextView[3], values = new TextView[9], hints = new TextView[9], gauges = new TextView[3];
    private final View[] fills = new View[3], rests = new View[3];
    private boolean ticking;
    private int contact = -1;

    LiveScreen(MainActivity host) {
        this.host = host;
        ui = host.ui;
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        view = new ScrollView(host);
        view.addView(page);

        LinearLayout hero = ui.heroCard(), row = ui.row();
        dot = ui.dot(Ui.DIM, 10);
        row.addView(dot);
        status = ui.bold("", 15.5f, Ui.TEXT);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(0, -2, 1);
        line.leftMargin = ui.dp(10);
        line.rightMargin = ui.dp(8);
        row.addView(status, line);
        link = ui.button("", Ui.PRIMARY, v -> host.toggleLink());
        size(link, 13.5f, 38);
        link.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        row.addView(link, new LinearLayout.LayoutParams(-2, ui.dp(38)));
        hero.addView(row);
        wave = new Views.Wave(host);
        chart(hero, wave, 122, 12);
        ui.add(page, hero, 4);

        banner = ui.card();
        banner.addView(ui.section(Texts.BLIND_TITLE.toString()));
        ui.add(banner, ui.text(Texts.BLIND_BODY.toString(), 12.5f, Ui.MUTED), 4);
        Button back = ui.button(Texts.BACK_RECORDING.toString(), Ui.OUTLINE, v -> {
            int target = Live.backTab(host.service.snapshot());
            if (target >= 0) host.open(target);
        });
        size(back, 13, 38);
        ui.add(banner, back, 10);
        ui.add(page, banner, 12);

        specCard = ui.card();
        specCard.addView(ui.section(Texts.LIVE_SPECTRUM.toString()));
        spectrum = new LiveSpectrumView(host);
        caption = ui.text(Texts.LIVE_CAPTIONS[0].toString(), 11.5f, Ui.DIM);
        FlowLayout flow = new FlowLayout(host, ui.dp(7), ui.dp(6));
        for (int i = 0; i < modes.length; i++) {
            final int mode = i;
            TextView chip = modes[i] = ui.chip(Texts.LIVE_MODES[i].toString());
            chip.setTextSize(12.5f);
            chip.setMinHeight(ui.dp(34));
            chip.setPadding(ui.dp(11), ui.dp(6), ui.dp(11), ui.dp(6));
            ui.setChip(chip, i == 0);
            chip.setOnClickListener(v -> {
                spectrum.setMode(mode);
                for (int j = 0; j < modes.length; j++) ui.setChip(modes[j], j == mode);
                caption.setText(Texts.LIVE_CAPTIONS[mode].toString());
            });
            flow.addView(chip);
        }
        ui.add(specCard, flow, 8);
        chart(specCard, spectrum, 194, 10);
        ui.add(specCard, caption, 6);
        ui.add(page, specCard, 12);

        LinearLayout metrics = ui.card(), clarity = tile(2);
        metrics.addView(ui.section(Texts.LIVE_INDICES.toString()));
        ui.add(metrics, ui.equalRow(tile(0), tile(1), clarity), 10);
        LinearLayout rhythms = ui.equalRow(tile(3), tile(4), tile(5)), body = ui.equalRow(tile(6), tile(7), tile(8));
        ui.add(metrics, rhythms, 8);
        ui.add(metrics, body, 8);
        posture = ui.text("", 12.5f, Ui.MUTED);
        posture.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 9));
        posture.setPadding(ui.dp(11), ui.dp(8), ui.dp(11), ui.dp(8));
        ui.add(metrics, posture, 10);
        ui.add(page, metrics, 12);

        chipCard = ui.card();
        chipCard.addView(ui.section(Texts.CHIP_INDICES.toString()));
        ui.add(chipCard, ui.text(Texts.CHIP_BODY.toString(), 11.5f, Ui.DIM), 4);
        LinearLayout bars = ui.column();
        int[] colors = {Ui.GOLD, Ui.TEAL, Ui.VIOLET};
        for (int i = 0; i < gauges.length; i++) ui.add(bars, gauge(i, colors[i]), i == 0 ? 0 : 8);
        ui.add(chipCard, bars, 8);
        ui.add(page, chipCard, 12);
        packets = ui.text("", 11.5f, Ui.DIM);
        packets.setGravity(Gravity.CENTER);
        ui.add(page, packets, 8);
        Button settings = ui.button(Texts.LIVE_SETTINGS.toString(), Ui.OUTLINE, v -> host.open(Today.SETTINGS));
        size(settings, 13.5f, 42);
        ui.add(page, settings, 10);
        hiddenWhenBlind = new View[]{wave, specCard, clarity, rhythms, body, posture, chipCard};
    }

    private void size(Button b, float sp, int height) {
        b.setTextSize(sp);
        b.setMinHeight(ui.dp(height));
        b.setMinimumHeight(ui.dp(height));
    }

    private void chart(LinearLayout card, View child, int height, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ui.dp(height));
        lp.topMargin = ui.dp(top);
        card.addView(child, lp);
    }

    private LinearLayout tile(int i) {
        LinearLayout box = ui.column();
        box.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 10));
        box.setPadding(ui.dp(9), ui.dp(8), ui.dp(9), ui.dp(8));
        TextView label = ui.text(Texts.LIVE_LABELS[i].toString(), 10.5f, Ui.MUTED);
        label.setSingleLine(true);
        box.addView(label);
        values[i] = ui.bold(Texts.DASH, 14.5f, Ui.TEXT);
        values[i].setFontFeatureSettings("tnum");
        values[i].setSingleLine(true);
        ui.add(box, values[i], 2);
        hints[i] = ui.text(Texts.LIVE_HINTS[i].toString(), 10, Ui.DIM);
        hints[i].setSingleLine(true);
        ui.add(box, hints[i], 1);
        return box;
    }

    private LinearLayout gauge(int i, int color) {
        LinearLayout box = ui.column(), top = ui.row(), track = ui.row();
        top.addView(ui.text(Texts.CHIP_GAUGES[i].toString(), 12.5f, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        gauges[i] = ui.bold(Texts.DASH, 13, color);
        gauges[i].setFontFeatureSettings("tnum");
        top.addView(gauges[i]);
        box.addView(top);
        track.setBackground(ui.box(Ui.CARD_INNER, Ui.BORDER, 5));
        fills[i] = new View(host);
        fills[i].setBackground(ui.box(color, 0, 5));
        rests[i] = new View(host);
        track.addView(fills[i], new LinearLayout.LayoutParams(0, -1, .001f));
        track.addView(rests[i], new LinearLayout.LayoutParams(0, -1, .999f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ui.dp(7.5f));
        lp.topMargin = ui.dp(4);
        box.addView(track, lp);
        return box;
    }

    private void gaugeValue(int i, int value) {
        gauges[i].setText(value < 0 ? Texts.DASH : value + " / 100");
        float fraction = Math.max(.001f, Math.min(1f, value / 100f));
        LinearLayout.LayoutParams fill = (LinearLayout.LayoutParams) fills[i].getLayoutParams();
        if (Math.abs(fill.weight - fraction) <= .005f) return;
        fill.weight = fraction;
        fills[i].setLayoutParams(fill);
        LinearLayout.LayoutParams rest = (LinearLayout.LayoutParams) rests[i].getLayoutParams();
        rest.weight = Math.max(.001f, 1f - fraction);
        rests[i].setLayoutParams(rest);
    }

    private void value(int i, String text, int color, String hint) {
        values[i].setText(text);
        values[i].setTextColor(color);
        hints[i].setText(hint == null ? Texts.LIVE_HINTS[i].toString() : hint);
    }

    void show(Recorder.Snapshot state) {
        boolean up = state.link == Link.State.STREAMING, busy = state.link != Link.State.OFF;
        boolean blind = Live.backTab(state) >= 0;
        LiveWindow v = host.service.live.read(!blind);
        SecondStats.Second s = v.second;
        contact = s.poorSignal;
        int contactColor = !up || s.poorSignal < 0 ? Ui.MUTED : s.poorSignal == 0 ? Ui.SAGE : Ui.TERRACOTTA;
        ui.setDot(dot, up ? contactColor : busy ? Ui.GOLD : Ui.DIM);
        String battery = s.batteryPct >= 0 ? " · " + s.batteryPct + "%" : "";
        status.setText(up ? Texts.LINK_STREAMING + battery : !busy && state.linkWhy.isEmpty() ? Texts.LIVE_OFF.toString() : RecordService.linkText(state));
        status.setTextColor(up ? Ui.SAGE : Ui.TEXT);
        link.setText((up ? Texts.DISCONNECT : busy ? Texts.CANCEL_STEP : Texts.CONNECT).toString());
        ui.styleButton(link, busy ? Ui.NEUTRAL : Ui.PRIMARY);
        link.setEnabled(!busy || Live.canDisconnect(state));
        link.setAlpha(link.isEnabled() ? 1f : 0.4f);
        banner.setVisibility(blind ? View.VISIBLE : View.GONE);
        for (View item : hiddenWhenBlind) item.setVisibility(blind ? View.GONE : View.VISIBLE);
        value(0, Texts.liveContact(up, s.poorSignal), contactColor, up && s.poorSignal >= 0 ? "signal " + s.poorSignal + "/200" : null);
        value(1, up ? v.rateHz + " Hz" : Texts.DASH, up && v.rateHz >= 400 ? Ui.SAGE : Ui.TEXT, null);
        packets.setText(String.format(Locale.ROOT, Texts.PACKETS.toString(), state.rawFrames, state.summaryFrames, state.gravityFrames));

        if (blind || !up) hide();
        if (blind) return;
        if (!up) wave.show(null, -1, false);
        else if (!ticking) { ticking = true; waveTick.run(); }
        spectrum.update(v, up);
        int[] clarityColors = {Ui.MUTED, Ui.SAGE, Ui.GOLD, Ui.TERRACOTTA};
        Spectrum sp = v.spectrum;
        value(2, Texts.LIVE_CLARITY[v.clarity.ordinal()].toString(), clarityColors[v.clarity.ordinal()],
            sp.valid && !Double.isNaN(sp.spectralEntropy) ? Texts.liveNumber(sp.spectralEntropy, "Ent %.2f") : Texts.SUBWINDOWS.toString());
        value(3, Texts.liveNumber(v.alphaTheta, "%.2f"), Ui.TEXT, null);
        value(4, Texts.liveNumber(v.betaAlpha, "%.2f"), Ui.TEXT, null);
        value(5, Texts.liveNumber(sp.iafHz, "%.1f Hz"), Double.isNaN(sp.iafHz) ? Ui.MUTED : Ui.TEAL,
            !Double.isNaN(sp.aperiodicSlope) ? Texts.liveNumber(sp.aperiodicSlope, "1/f %.2f") : (sp.valid ? Texts.NO_PEAK : Texts.ALPHA_PEAK).toString());
        value(6, s.rawCount > 0 ? Texts.liveNumber(s.emgProxy, "%.0f") : Texts.DASH,
            s.rawCount == 0 ? Ui.MUTED : v.emgElevated || s.grind >= 1 ? Ui.TERRACOTTA : Ui.SAGE,
            s.grind >= 1 ? Texts.JAW.toString() : sp.valid ? Texts.liveNumber(sp.emgRatio, "ratio %.2f") : null);
        value(7, Texts.liveNumber(v.eyes10s, "%.1f"), Ui.SLATE_BLUE, null);
        value(8, s.hasGravity ? Texts.liveNumber(s.headMotion, "%.1f") : Texts.DASH, v.motionElevated ? Ui.AMBER : Ui.TEXT, null);
        posture.setText(s.hasGravity ? String.format(Locale.ROOT, Texts.HEAD_ANGLES.toString(), (double) s.gravX, (double) s.gravY, (double) s.gravZ)
            : Texts.HEAD_WAIT.toString());
        posture.setTextColor(s.hasGravity ? Ui.TEXT : Ui.DIM);
        gaugeValue(0, s.attention);
        gaugeValue(1, s.meditation);
        gaugeValue(2, s.ap);
    }

    private final Runnable waveTick = new Runnable() {
        @Override public void run() {
            Recorder.Snapshot s = host.service.snapshot();
            if (!ticking || s.link != Link.State.STREAMING || Live.backTab(s) >= 0) { hide(); return; }
            wave.show(host.service.live.wave(), contact, true);
            view.postDelayed(this, 85L);
        }
    };

    void hide() {
        ticking = false;
        view.removeCallbacks(waveTick);
    }
}
