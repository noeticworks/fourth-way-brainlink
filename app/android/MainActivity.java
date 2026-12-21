package gr.fourthway.brainlink2;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The one window, in the first app's form (its PracticeActivity): the header with the mark, the
 * name, the skin button and the headset pill, the bar of tabs under it, and under that Today, the
 * Live, Day, Practice, History, Insights, Journal or settings. Which tab a window shows is Today's rule (Today.tab).
 */
public final class MainActivity extends Activity {
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT, WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    // PracticeActivity 50-57, 843-852: only built tabs have a button, all keep their original numbers.
    private static final int[] BAR = {Today.TODAY, Today.SIGNAL, Today.DAY, Today.PRACTICE, Today.HISTORY, Today.INSIGHTS, Today.JOURNAL, Today.SETTINGS};
    SharedPreferences prefs;
    RecordService service;   // the one of the last binding: after onStop it may have ended, and then it takes no work
    Ui ui;
    private FrameLayout content;
    private TodayScreen today;
    private LiveScreen live;
    private PracticeScreen practice;
    private DayScreen day;
    private HistoryScreen history;
    private InsightsScreen insights;
    private JournalScreen journal;
    private View pillDot;
    private TextView pillText;
    private final TextView[] tabs = new TextView[Today.SETTINGS + 1];
    private HorizontalScrollView tabScroll;
    private int tab;
    private Today.Way launch = Today.Way.MADE;
    private boolean screenKept, visible;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder door) {
            service = ((RecordService.Door) door).service();
            service.screen = MainActivity.this::refresh;
            if (practice == null) build();   // once per window: coming back keeps his tab and his place in History
            else if (tab == Today.TODAY || tab == Today.JOURNAL || tab == Today.INSIGHTS) open(tab);
            else refresh();
        }

        @Override public void onServiceDisconnected(ComponentName name) { }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) {
            tab = saved.getInt("active_tab", Today.TODAY);
            launch = Today.Way.RESTORED;
        }
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        Texts.greek = prefs.getBoolean("greek", true);
        ReminderReceiver.restore(this);
        Ui.loadSkin(this);
        tint();   // the skin's colour from the first frame, and under the system's bars
        askPermissions();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("active_tab", tab);
    }

    /** The system's bars in the colours of the skin, with dark signs on a light one. */
    private void tint() {
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
        getWindow().setStatusBarColor(Ui.BG_GLOW);
        getWindow().setNavigationBarColor(Ui.BG);
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) bars.setSystemBarsAppearance(Ui.IS_LIGHT ? light : 0, light);
    }

    /**
     * The service is held only while the window is on the screen. Off the screen it lives only as
     * long as a recording runs: with nothing recorded it ends, and with it the link and the thread.
     */
    @Override protected void onStart() {
        super.onStart();
        visible = true;
        bindService(new Intent(this, RecordService.class), connection, Context.BIND_AUTO_CREATE);
    }

    @Override protected void onStop() {
        visible = false;
        if (history != null) history.cancelAnalysis();
        if (insights != null) insights.stop();
        if (live != null) live.hide();
        if (service != null) service.screen = null;
        unbindService(connection);
        super.onStop();
    }

    /** In a Research session a volume key is a catch, as in the first app; a held key counts once. With the screen locked the service's media session takes it. */
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean volume = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN;
        Recorder.Snapshot s = service != null ? service.snapshot() : null;
        if (!volume || s == null || s.phase != Recorder.Phase.RECORDING || s.research.isEmpty()) return super.onKeyDown(keyCode, event);
        if (event.getRepeatCount() == 0) service.caught("volume_key");
        return true;
    }

    /** Back from another tab goes to Today first (leaving the window ends an idle link, and with it a fit check); Back on Today is Android's. */
    @Override public void onBackPressed() {
        if (!go(Today.Way.BACK_KEY)) super.onBackPressed();
    }

    /**
     * A new intent for the window that is there. The recording's notification opens its own tab.
     * The launcher's, which this singleTop window also gets when he comes back by the app's icon, is a return: his tab stays.
     */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        go(Intent.ACTION_MAIN.equals(intent.getAction()) ? Today.Way.RETURN : Today.Way.NOTIFICATION);
    }

    /** Shows the tab that Today's rule gives for the way he came. False when the rule leaves it to Android, or no window is built yet. */
    boolean go(Today.Way way) {
        int next = practice == null ? -1 : Today.tab(way, tab, service.snapshot());
        if (next >= 0 && next != tab) open(next);   // the tab already shown is left as it is: his place in History, what he has open
        return next >= 0;
    }

    boolean bluetoothAllowed() {
        return RecordService.testBuild(this) || (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED);
    }

    /** The Live and recording screens operate the same service and its one Bluetooth link. */
    Texts.T toggleLink() {
        Recorder.Snapshot s = service.snapshot();
        if (s.link != Link.State.OFF && !Live.canDisconnect(s)) {
            android.widget.Toast.makeText(this, Texts.STOP_RECORDING_FIRST.toString(), android.widget.Toast.LENGTH_SHORT).show();
            return Texts.STOP_RECORDING_FIRST;
        }
        if (s.link != Link.State.OFF) service.disconnect();
        else if (bluetoothAllowed()) service.connect();
        else {
            android.widget.Toast.makeText(this, Texts.NEED_BLUETOOTH.toString(), android.widget.Toast.LENGTH_LONG).show();
            askPermissions();
            return Texts.NEED_BLUETOOTH;
        }
        return null;
    }

    void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
    }

    /** Bluetooth for the headset, and the notification that carries Stop while the screen is off. */
    void askPermissions() {
        List<String> missing = new ArrayList<>();
        for (String wanted : new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
                Build.VERSION.SDK_INT >= 33 ? Manifest.permission.POST_NOTIFICATIONS : null}) {
            if (wanted != null && checkSelfPermission(wanted) != PackageManager.PERMISSION_GRANTED) missing.add(wanted);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 1);
    }

    /** Builds the window: once at its start, and again when the language or the skin changes. */
    private void build() {
        ui = new Ui(this);
        tint();
        boolean test = RecordService.testBuild(this);
        LinearLayout root = ui.column();
        root.setBackground(ui.gradientBox(Ui.BG_GLOW, Ui.BG, 0, 0));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        // Header: jewel-like Enneagram mark, title, 1-tap Skin button (◐), and Headband pill
        LinearLayout header = ui.row();
        header.setPadding(ui.dp(14), ui.dp(11), ui.dp(12), ui.dp(9));
        header.addView(new Views.Logo(this), new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)));

        LinearLayout nameCol = ui.column();
        TextView name = test ? ui.serif(Texts.TEST_NAME.toString(), 16.5f, Ui.TERRACOTTA) : ui.serif(Texts.APP.toString(), 16.5f, Ui.TEXT);
        name.setSingleLine(true);
        name.setLineSpacing(0, 1f);
        nameCol.addView(name);
        TextView skinSub = ui.text(Theme.current().name(), 9.8f, Ui.GOLD_DIM);
        skinSub.setSingleLine(true);
        skinSub.setLineSpacing(0, 1f);
        nameCol.addView(skinSub);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        nameLp.leftMargin = ui.dp(8);
        nameLp.rightMargin = ui.dp(6);
        header.addView(nameCol, nameLp);

        // Quick 1-tap Skin Switcher button (opens visual skin gallery modal from any tab)
        TextView skinBtn = ui.bold("◐", 14.5f, Ui.GOLD);
        skinBtn.setGravity(Gravity.CENTER);
        skinBtn.setBackground(ui.pressable(Ui.SURFACE, Ui.BORDER_HIGHLIGHT, 16));
        skinBtn.setContentDescription(Texts.SKIN_SWITCH.toString());
        skinBtn.setOnClickListener(v -> ui.showSkinPickerDialog(index -> skin(Theme.SKINS[index].id)));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32));
        sbLp.rightMargin = ui.dp(6);
        header.addView(skinBtn, sbLp);

        LinearLayout pill = ui.row();
        pill.setBackground(ui.pressable(Ui.SURFACE, Ui.BORDER, 16));
        pill.setPadding(ui.dp(8), 0, ui.dp(9), 0);
        pill.setMinimumHeight(ui.dp(32));
        pillDot = ui.dot(Ui.DIM, 7);
        pill.addView(pillDot);
        pillText = ui.text("", 11f, Ui.MUTED);
        pillText.setSingleLine(true);
        pillText.setPadding(ui.dp(5), 0, 0, 0);
        pill.addView(pillText);
        pill.setOnClickListener(v -> go(Today.Way.PILL));
        header.addView(pill, new LinearLayout.LayoutParams(WRAP, ui.dp(32)));
        root.addView(header);

        if (test) {
            TextView warning = ui.text(Texts.TEST_BUILD.toString(), 13, Ui.TERRACOTTA);
            warning.setBackground(ui.box(Ui.TERRACOTTA_TINT, Ui.TERRACOTTA, 10));
            warning.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            LinearLayout.LayoutParams warningLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            warningLp.setMargins(ui.dp(14), 0, ui.dp(14), ui.dp(8));
            root.addView(warning, warningLp);
        }

        // PracticeActivity 843-852: the scrollable bar of eight tabs.
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setHorizontalFadingEdgeEnabled(true);
        tabScroll.setFadingEdgeLength(ui.dp(24));
        LinearLayout tabBar = ui.row();
        tabBar.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(2));
        for (int index : BAR) {
            TextView made = ui.text("", 13.5f, Ui.MUTED);
            made.setGravity(Gravity.CENTER);
            made.setSingleLine(true);
            made.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            made.setOnClickListener(v -> open(index));
            tabs[index] = made;
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(WRAP, ui.dp(39));
            if (index != Today.TODAY) tlp.leftMargin = ui.dp(7);
            tabBar.addView(made, tlp);
        }
        tabs[Today.TODAY].setText("☀ " + Texts.TODAY);
        tabs[Today.SIGNAL].setText("◉ " + Texts.LIVE);
        tabs[Today.HISTORY].setText("◷ " + Texts.HISTORY);
        tabs[Today.INSIGHTS].setText("▤ " + Texts.INSIGHTS);
        tabs[Today.JOURNAL].setText("✎ " + Texts.JOURNAL);
        tabs[Today.SETTINGS].setText("⚙ " + Texts.SETTINGS);
        tabScroll.addView(tabBar);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        barLp.bottomMargin = ui.dp(8);
        root.addView(tabScroll, barLp);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        HistoryScreen historyBefore = history;
        if (practice == null) tab = Today.tab(launch, tab, service.snapshot());
        if (live != null) live.hide();
        live = new LiveScreen(this);
        today = new TodayScreen(this);
        practice = new PracticeScreen(this, practice);
        day = new DayScreen(this, day);
        history = new HistoryScreen(this);
        if (insights != null) insights.stop();
        insights = new InsightsScreen(this);
        journal = new JournalScreen(this, journal);
        if (historyBefore != null) history.carry(historyBefore, tab == Today.HISTORY);
        setContentView(root);
        open(tab);
    }

    void open(int which) {
        if (which != Today.SIGNAL) live.hide();
        if (tab == Today.INSIGHTS && which != tab) insights.stop();
        tab = which;
        content.removeAllViews();
        switch (which) {
            case Today.TODAY: content.addView(today.view); break;
            case Today.SIGNAL: content.addView(live.view); break;
            case Today.DAY: content.addView(day.view); break;
            case Today.PRACTICE: content.addView(practice.view); break;
            case Today.HISTORY: content.addView(history.view); break;
            case Today.INSIGHTS: content.addView(insights.view); break;
            case Today.JOURNAL: content.addView(journal.view); break;
            case Today.SETTINGS: content.addView(settingsPane()); break;
            default: throw new IllegalArgumentException(Integer.toString(which));
        }
        for (int i : BAR) {
            boolean on = i == which;
            tabs[i].setBackground(ui.pressable(on ? Ui.GOLD_TINT : Ui.SURFACE, on ? Ui.GOLD : Ui.BORDER, 19));
            tabs[i].setTextColor(on ? Ui.GOLD : Ui.MUTED);
            tabs[i].setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            tabs[i].setSelected(on);   // for a screen reader
        }
        // The tab opened is brought into view, as in the first app (PracticeActivity 746-752): Back and Forget open one that may be scrolled away.
        tabScroll.post(() -> tabScroll.smoothScrollTo(Math.max(0, tabs[which].getLeft() + tabs[which].getWidth() / 2 - tabScroll.getWidth() / 2), 0));
        if (which == Today.TODAY) today.show();
        if (which == Today.HISTORY) history.load();
        if (which == Today.INSIGHTS) insights.show();
        if (which == Today.JOURNAL) journal.show();
        refresh();
    }

    /** Another skin, at once and for the next start. A recording goes on: the screens are built again from its snapshot. */
    private void skin(String id) {
        if (id.equals(Theme.current().id)) return;   // the one he has: nothing is built again
        Ui.saveSkin(this, id);
        build();
    }

    /** On the main thread, whenever the service has a new snapshot. */
    void refresh() {
        if (service == null || practice == null) return;
        Recorder.Snapshot s = service.snapshot();
        // The fit check is looked at for longer than a screen timeout, and a screen that goes off ends the idle service and its link.
        boolean keep = s.phase == Recorder.Phase.IDLE && s.link != Link.State.OFF;
        if (keep != screenKept) {
            screenKept = keep;
            if (keep) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        // The pill of the header: what it says and what its dot tells are decided in Texts, where the PC's suite checks them.
        Texts.Lamp lamp = Texts.lamp(s);
        ui.setDot(pillDot, lamp == Texts.Lamp.OFF ? Ui.DIM : lamp == Texts.Lamp.ON_THE_WAY ? Ui.GOLD : lamp == Texts.Lamp.GOOD ? Ui.SAGE
            : lamp == Texts.Lamp.POOR ? Ui.TERRACOTTA : Ui.MUTED);
        pillText.setText(Texts.pill(s));
        pillText.setTextColor(s.link == Link.State.STREAMING ? Ui.TEXT : Ui.MUTED);
        int activeTab = Today.activeTab(s);
        tabs[Today.DAY].setText("◎ " + Texts.DAY + (activeTab == Today.DAY ? " ●" : ""));
        tabs[Today.PRACTICE].setText("◈ " + Texts.PRACTICE + (activeTab == Today.PRACTICE ? " ●" : ""));
        java.io.File pending = visible() && s.phase == Recorder.Phase.IDLE && !history.inspecting() ? service.takeFinished() : null;
        if (pending != null && pending.isFile()) {
            history.inspect(pending);
            if (tab == Today.INSIGHTS) insights.show();
        }
        history.show(s, tab == Today.HISTORY);
        if (tab == Today.PRACTICE) practice.show(s);
        if (tab == Today.DAY) day.show(s);
        if (tab == Today.SIGNAL) live.show(s);
    }

    void aiSettingsChanged() { if (tab == Today.SETTINGS) open(tab); }

    void reviewChanged() {
        if (tab == Today.HISTORY) history.load();
        if (visible && tab == Today.INSIGHTS) insights.show();
        if (tab == Today.JOURNAL) journal.show();
    }

    boolean visible() { return visible && !isFinishing() && !isDestroyed(); }

    /** The settings, as a screen of their own: the skins, the language, forgetting the headset, the version. */
    private View settingsPane() {
        LinearLayout page = ui.column();
        page.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(28));
        LinearLayout looks = ui.card();
        looks.addView(ui.section(Texts.SKINS_TITLE.toString()));
        ui.add(looks, ui.buildSkinGallery(index -> skin(Theme.SKINS[index].id)), 10);
        ui.add(page, looks, 4);
        ui.add(page, AiDialogs.settingsCard(this), 12);
        LinearLayout rest = ui.card();
        rest.addView(ui.section(Texts.SETTINGS.toString()));
        ui.add(rest, ui.button(Texts.LANGUAGE.toString(), Ui.NEUTRAL, v -> {
            Texts.greek = !Texts.greek;
            prefs.edit().putBoolean("greek", Texts.greek).apply();
            build();
        }), 10);
        ui.add(rest, ui.button(Texts.FORGET.toString(), Ui.OUTLINE, v -> {
            if (service != null && !Live.canDisconnect(service.snapshot())) {
                android.widget.Toast.makeText(this, Texts.STOP_RECORDING_FIRST.toString(), android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            if (service != null) service.forget();
            go(Today.Way.FORGET);
        }), 8);
        ui.add(rest, ui.text(Texts.VERSION + " " + service.version(), 12.5f, Ui.MUTED), 12);
        ui.add(page, rest, 12);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        return scroll;
    }
}
