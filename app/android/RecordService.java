package gr.fourthway.brainlink2;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * The Android piece around the recorder: it owns the one recording thread, the link and the
 * recorder, keeps the phone awake and itself in the foreground while a recording runs, and is the
 * recorder's phone (bell, pulses, Research cues, the volume keys, wall clock). It decides nothing
 * about a recording.
 *
 * It lives by the screen's binding while nothing is recorded, and the screen holds it only while
 * the window is shown. From his tap on Start until a moment after the end of the recording it is a
 * started foreground service that keeps the phone awake, so a recording goes on with the screen off
 * or the app swiped away. Every call from a screen is handed to the recording thread.
 */
public final class RecordService extends Service implements Recorder.Platform {
    static final String STOP = "gr.fourthway.brainlink2.STOP", CATCH = "gr.fourthway.brainlink2.CATCH";
    private static final String CHANNEL = "recording";
    private static final int NOTE = 1;
    private static final long[] ALERT = {0, 60, 70, 60, 70, 60, 70, 60, 70, 60};   // five quick pulses
    private static final int[] FULL = {0, 255, 0, 255, 0, 255, 0, 255, 0, 255};     // their strength in Research: the first app's CONTACT_TICKS_AMPS
    private static final long[] WITH_BELL = {0, 200, 180, 200};
    private static final long LINGER_MS = 3_000L;   // the closing bell lasts 2 s
    private static final String OFF_BY_HIM = "disconnected";

    final class Door extends Binder {
        RecordService service() { return RecordService.this; }
    }

    private final RecordingThread.Clock clock = SystemClock::elapsedRealtime;
    private final Handler main = new Handler(Looper.getMainLooper());
    private RecordingThread thread;
    private Link link;
    final Live live = new Live();
    private Recorder recorder;
    private History.Finished finished;
    private static final String PENDING_REVIEW = "pending_review_file";
    private Ble ble;                 // null in the test build, whose headset is a stand-in
    private PowerManager.WakeLock awake;
    private long wakeAtMs;
    private MediaSession keys;       // the volume keys, taken while a Research session records
    private boolean keysAsked;       // asked for in this session: a refusal is written once, not after every snapshot
    private AudioTrack primer;
    private final Runnable primerOff = this::stopPrimer;
    private long lastKeyMs = -1_000L;
    private SharedPreferences prefs;
    private String shown = "";       // what the notification says now
    private boolean started;         // it was started: show() lets go of that when nothing is recorded
    private int starting;            // his taps on Start that the recorder has not answered yet
    private volatile boolean ended;
    /** The one service of the app that lives now, for a load that a window before this one began. */
    static volatile RecordService alive;
    File directory;
    /** The screen, told on the main thread whenever a new snapshot is ready. */
    Runnable screen;

    static boolean testBuild(Context context) { return context.getPackageName().endsWith(".test"); }

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        Texts.greek = prefs.getBoolean("greek", true);
        finished = new History.Finished(prefs.getString(PENDING_REVIEW, ""), path -> {
            SharedPreferences.Editor edit = prefs.edit();
            if (path.isEmpty()) edit.remove(PENDING_REVIEW); else edit.putString(PENDING_REVIEW, path);
            edit.apply();
        });
        // The one folder that History and the pull read. When Android does not give it, no other is
        // used in its place: the recorder then refuses Start at the tap.
        File external = getExternalFilesDir("sessions");
        directory = external != null ? external : new File(getFilesDir(), "no-storage");
        HistoryScreen.WORKER.execute(() -> Review.healCompanions(directory));
        Standin standin = testBuild(this) ? new Standin(clock) : null;
        if (standin == null) ble = new Ble(this, clock);
        link = new Link(standin != null ? standin : ble);
        recorder = new Recorder(directory, link, this, clock.now());
        recorder.observe(live);
        thread = new RecordingThread(clock, link, recorder);
        if (standin != null) standin.attach(link, thread);
        else ble.attach(link, thread);
        NotificationChannel channel = new NotificationChannel(CHANNEL, Texts.CHANNEL.toString(), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FourthWay2::Recording");
        awake.setReferenceCounted(false);
        thread.start();
        if (prefs.getBoolean(OFF_BY_HIM, false)) thread.post(() -> link.disconnect(clock.now()));   // his Disconnect holds until his Connect
        thread.post(recorder::closeInterrupted);   // a recording that a kill left open gets its end record
        alive = this;
    }

    @Override public IBinder onBind(Intent intent) { return new Door(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        started = true;
        if (intent != null && STOP.equals(intent.getAction())) stop();
        if (intent != null && CATCH.equals(intent.getAction())) caught("notification");
        main.post(this::show);   // with nothing recorded, show() lets go of the start
        return START_NOT_STICKY;
    }

    /** Queue the interrupted close before quitting. A stalled writer can finish after the five-second wait. */
    @Override public void onDestroy() {
        thread.post(() -> {
            recorder.stop("process_interrupted", clock.now());
            link.disconnect(clock.now());
        });
        try {
            thread.quit(5_000L);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        ended = true;   // settle() can return even if teardown outlasted the wait
        if (alive == this) alive = null;
        main.removeCallbacksAndMessages(null);
        letGoOfKeys();
        getSystemService(NotificationManager.class).cancel(NOTE);
        if (awake.isHeld()) awake.release();
        super.onDestroy();
    }

    // ---- what a screen may ask for ----

    Recorder.Snapshot snapshot() { return recorder.snapshot(); }

    void connect() {
        if (ended) return;
        prefs.edit().putBoolean(OFF_BY_HIM, false).apply();
        thread.post(() -> link.connect(clock.now()));
    }

    void disconnect() {
        if (ended) return;
        prefs.edit().putBoolean(OFF_BY_HIM, true).apply();
        thread.post(() -> link.disconnect(clock.now()));
    }

    /** His Stop at the time he gave it, not when the thread takes it: a Stop before the end stays one, as in the first app's queue. */
    void stop() {
        long tapped = clock.now();
        thread.post(() -> recorder.stop("participant", tapped));
    }
    void skipReference(long session) { thread.post(() -> recorder.skipReference(session, clock.now())); }
    void cancelReference(long session) { thread.post(() -> recorder.cancelReference(session, clock.now())); }
    void finish(long session, String reason) {
        long tapped = clock.now();
        thread.post(() -> recorder.finish(session, reason, tapped));
    }
    void markDay(long session, String id, String label) {
        long tapped = clock.now();
        thread.post(() -> recorder.markDay(session, id, label, tapped));
    }
    void caught(String source) {
        long tapped = clock.now();
        thread.post(() -> recorder.caught(source, tapped));
    }

    /** One of the two Research signals, so that he knows them before a session; not while anything records. */
    void testCue(boolean effort) {
        if (!ended && recorder.snapshot().phase == Recorder.Phase.IDLE) cue(effort ? Recorder.Cue.EFFORT : Recorder.Cue.USUAL);
    }

    /**
     * His tap on Start, on the main thread. The foreground state is taken here, while the app is on
     * the screen: asked for later, Android may refuse it. Returns what to tell him when it is
     * refused, and then nothing is started; otherwise null.
     */
    Texts.T start(Recorder.Config config) {
        if (ended) return Texts.NOT_NOW;
        Recorder.Snapshot now = recorder.snapshot(), first = new Recorder.Snapshot();   // the notification of the first moment
        // Refuse an offline Day or real Research session before taking foreground state; the recorder checks again on its thread.
        if (config.needsHeadset() && now.link != Link.State.STREAMING) return Texts.CONNECT_FIRST;
        first.phase = config.referenceSeconds() > 0 && now.link == Link.State.STREAMING ? Recorder.Phase.REFERENCE : Recorder.Phase.RECORDING;
        first.day = config.day;
        first.research = config.research;
        first.title = config.sessionTitle();
        first.link = now.link;
        first.linkWhy = now.linkWhy;
        first.targetMs = config.minutes > 0 ? config.minutes * 60_000L : -1L;
        main.removeCallbacks(letGo);
        try {
            startService(new Intent(this, RecordService.class));   // from here on it outlives the screen
            startForeground(NOTE, note(first), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException refused) {   // without "Nearby devices" Android would end a recording soon after the screen goes off
            main.postDelayed(letGo, LINGER_MS);   // not at once: the bell of a sitting that has just ended may still sound
            return refused instanceof SecurityException ? Texts.NEED_BLUETOOTH : Texts.NOT_NOW;
        }
        awake.acquire(12L * 3_600_000L);   // PracticeService 2051-2053
        wakeAtMs = clock.now();
        shown = "first";
        starting++;
        thread.post(() -> {
            recorder.start(config, clock.now());
            main.post(() -> {
                starting--;
                show();
            });
        });
        return null;
    }

    /** Forgetting the headset goes through Disconnect. */
    void forget() {
        if (ended) return;
        prefs.edit().putBoolean(OFF_BY_HIM, true).apply();
        thread.post(() -> {
            link.disconnect(clock.now());
            if (ble != null) ble.forget();
        });
    }

    /** Off the main thread: returns when the recording thread has done what was handed to it before, as the closing of a recording that a kill left open. */
    void settle() {
        CountDownLatch done = new CountDownLatch(1);
        thread.post(done::countDown);
        try {
            while (!ended && !done.await(200L, TimeUnit.MILLISECONDS)) { /* a service that has ended takes no work */ }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- the recorder's phone ----

    @Override public long wallMs() { return System.currentTimeMillis(); }
    @Override public String id() { return UUID.randomUUID().toString(); }

    @Override public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            return "";
        }
    }

    /** The moment this build was installed or updated. */
    long installed() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException impossible) {
            return 0L;
        }
    }

    @Override public void alert(boolean research) { vibrate(ALERT, research ? FULL : null); }

    /** He hears it with the phone on silent, and feels it, as in the first app. */
    @Override public void bell(boolean strike) {
        if (strike) Bell.strike();
        vibrate(WITH_BELL, null);
    }

    @Override public boolean bellOn() { return TodayStore.get(this).reminders().bell; }

    @Override public void changed() {
        if (recorder != null) {
            Recorder.Snapshot s = recorder.snapshot();
            finished.update(s.phase, s.note, s.file);
        }
        main.post(this::show);
    }

    File takeFinished() { return finished.take(recorder.snapshot().phase); }

    @Override public long seed() { return ThreadLocalRandom.current().nextLong(); }

    @Override public String cue(Recorder.Cue cue) { return vibrate(cue.timings, cue.strengths); }

    /**
     * With alarm usage, so it works on silent. Null when Android took it; otherwise why not, as the
     * first app writes it. A phone without a vibrator still rings the bell, and the screen shows
     * what was lost.
     */
    private String vibrate(long[] pattern, int[] strengths) {
        try {
            Vibrator vibrator = getSystemService(VibratorManager.class).getDefaultVibrator();
            if (!vibrator.hasVibrator()) return "no_vibrator";
            VibrationEffect effect = strengths == null ? VibrationEffect.createWaveform(pattern, -1) : VibrationEffect.createWaveform(pattern, strengths, -1);
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build());
            } else {
                vibrator.vibrate(effect, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            }
            return null;
        } catch (RuntimeException failed) {
            String name = failed.getClass().getSimpleName();
            return "exception:" + (name.isEmpty() ? failed.getClass().getName() : name);
        }
    }

    /**
     * On the main thread: the volume keys go to this app while a Research session records, through a
     * media session with a volume provider of its own, as in the first app. A held key repeats: only
     * a press 400 ms after the last one counts. Whether Android allowed it is written in the file.
     */
    private void takeKeys() {
        keysAsked = true;
        boolean ok;
        try {
            keys = new MediaSession(this, "FourthWayVolumeTagging");
            keys.setCallback(new MediaSession.Callback() { });
            keys.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE).build());
            keys.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, 100, 50) {
                @Override public void onAdjustVolume(int direction) {
                    if (direction == 0) return;
                    long t = SystemClock.elapsedRealtime();
                    boolean held = t - lastKeyMs < 400L;
                    lastKeyMs = t;
                    if (!held) caught("volume_key");
                }
            });
            keys.setActive(true);
            prime();
            ok = true;
        } catch (RuntimeException refused) {
            ok = keys != null && keys.isActive();
        }
        boolean taken = ok;
        thread.post(() -> recorder.volumeKeys(taken, clock.now()));
    }

    /**
     * A burst of 150 ms at one step above silence, played once and stopped: without it Android 14
     * and 15 keep the keys for the phone's own volume. No audio focus is asked for, so nothing else
     * that plays is quietened.
     */
    private void prime() {
        int length = Math.max(AudioTrack.getMinBufferSize(8000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 2400);
        if ((length & 1) != 0) length++;
        byte[] burst = new byte[length];
        for (int i = 0; i + 1 < length; i += 4) burst[i] = 1;
        primer = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(length).setTransferMode(AudioTrack.MODE_STATIC).build();
        primer.write(burst, 0, length);
        primer.setVolume(1f);
        primer.play();
        main.postDelayed(primerOff, 200L);
    }

    private void stopPrimer() {
        if (primer == null) return;
        try { primer.stop(); } catch (RuntimeException alreadyStopped) { /* released below */ }
        primer.release();
        primer = null;
    }

    private void letGoOfKeys() {
        keysAsked = false;
        main.removeCallbacks(primerOff);
        stopPrimer();
        if (keys == null) return;
        try { keys.setActive(false); } catch (RuntimeException ended) { /* released below */ }
        keys.release();
        keys = null;
    }

    /** On the main thread, after every new snapshot. The only place that lets go of a start, and so of the foreground state and the wake lock. */
    private void show() {
        if (ended) return;   // queued teardown may publish after onDestroy returns
        Recorder.Snapshot s = recorder.snapshot();
        boolean research = s.phase == Recorder.Phase.RECORDING && !s.research.isEmpty();
        if (research && !keysAsked) takeKeys();
        else if (!research && keysAsked) letGoOfKeys();
        if (s.phase != Recorder.Phase.IDLE) {
            long nowMs = clock.now();
            if (nowMs - wakeAtMs >= 2L * 3_600_000L) {   // PracticeService 1511-1516
                awake.acquire(12L * 3_600_000L);
                wakeAtMs = nowMs;
            }
            String now = s.phase + " " + s.day + " " + s.signalLost + " " + s.link + " " + s.linkWhy + " " + Texts.greek + " " + s.research + s.block;
            if (!now.equals(shown)) {
                shown = now;
                getSystemService(NotificationManager.class).notify(NOTE, note(s));
            }
        } else if (started && starting == 0) {
            if (!shown.isEmpty()) {   // for the seconds it stays: no clock and no Stop
                shown = "";
                getSystemService(NotificationManager.class).notify(NOTE, note(s));
            }
            started = false;
            main.postDelayed(letGo, LINGER_MS);   // not at once: with the screen off the closing bell and its pulses would be cut off
        }
        if (screen != null) screen.run();
    }

    /** Back to living by the screen's binding. */
    private final Runnable letGo = () -> {
        if (starting > 0 || recorder.snapshot().phase != Recorder.Phase.IDLE) return;   // a Start is unanswered or a recording runs: show() comes here again at its end
        if (awake.isHeld()) awake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(NOTE);
        stopSelf();
    };

    private Notification note(Recorder.Snapshot s) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), flags);
        boolean reference = s.phase == Recorder.Phase.REFERENCE, over = s.phase == Recorder.Phase.IDLE, research = !s.research.isEmpty();
        boolean catching = research && !over && !reference;   // a Research session that records: what its stretch asks, and the catch
        // For the seconds after an end: the recorder's own last sentence, under the app's name. A Start that was refused has no kind.
        String text = over ? (s.note == Recorder.Note.NONE ? Texts.ENDED : Texts.note(s.note)).toString() : reference ? Texts.BASELINE.toString()
            : catching ? Texts.stretch(s) + (s.signalLost ? " · " + Texts.SIGNAL_LOST : "")
            : s.signalLost ? Texts.SIGNAL_LOST.toString() : Texts.RECORDING + " · " + linkText(s);
        String title = over ? Texts.APP.toString() : !s.title.isEmpty() ? s.title   // the session's own, its reference included
            : (research ? Texts.RESEARCH : s.day ? Texts.DAY : Texts.SITTING).toString();
        Notification.Builder made = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.note)
            .setContentTitle((testBuild(this) ? Texts.TEST_BUILD + " · " : "") + title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open);
        if (catching) {   // as the first app's: the session's title, shown on the lock screen too, and the one button is the catch
            PendingIntent caught = PendingIntent.getService(this, 2, new Intent(this, RecordService.class).setAction(CATCH), flags);
            made.setVisibility(Notification.VISIBILITY_PUBLIC).setStyle(new Notification.BigTextStyle().bigText(text))
                .addAction(new Notification.Action.Builder(null, Texts.CAUGHT_SHORT.toString(), caught).build());
        } else if (!over) {
            PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, RecordService.class).setAction(STOP), flags);
            made.addAction(new Notification.Action.Builder(null, Texts.STOP.toString(), stop).build());
        }
        if (!reference && !over) {   // the time counts by itself: down to the end of a timed recording, up otherwise
            long wall = System.currentTimeMillis();
            boolean down = s.targetMs > 0;
            made.setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(down)
                .setWhen(down ? wall + s.targetMs - s.elapsedMs : wall - s.elapsedMs);
        }
        return made.build();
    }

    /** The link in a few words, for the screen's top line and the notification. */
    static String linkText(Recorder.Snapshot s) {
        switch (s.link) {
            case SCANNING: return Texts.LINK_SCANNING.toString();
            case CONNECTING: return Texts.LINK_CONNECTING.toString();
            case STREAMING: return Texts.LINK_STREAMING.toString();
            case RECONNECTING: return Texts.LINK_RECONNECTING.toString();
            default: return (s.linkWhy.equals("not_found") ? Texts.LINK_NOT_FOUND : s.linkWhy.equals("lost") ? Texts.LINK_LOST : Texts.LINK_OFF).toString();
        }
    }
}
