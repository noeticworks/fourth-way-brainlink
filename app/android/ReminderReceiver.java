package gr.fourthway.brainlink2;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.ZoneId;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The self-remembering reminders, the first app's WorkPingScheduler and WorkPingReceiver: one inexact alarm
 * that wakes the phone, set again each time it comes and after a restart of the phone. What a call does, when
 * the next one comes and what it says are Today's rules; here are only the alarm and the notification.
 */
public final class ReminderReceiver extends BroadcastReceiver {
    static final String DUE = "gr.fourthway.brainlink2.REMINDER";
    private static final String CHANNEL = "reminders";
    private static final int NOTE = 419, ALARM = 9101, OPEN = 3;   // the first app's two numbers; the recording's notification holds 0 to 2

    @Override public void onReceive(Context context, Intent intent) {
        boolean restart = Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction());
        if (!restart && !DUE.equals(intent.getAction())) return;
        Texts.greek = context.getSharedPreferences("app", Context.MODE_PRIVATE).getBoolean("greek", true);   // the process may have been started for this
        Today today = TodayStore.get(context);
        RecordService service = RecordService.alive;
        boolean recording = service != null && service.snapshot().phase != Recorder.Phase.IDLE;
        boolean mayNotify = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        int todo = Today.onCall(restart, today.reminders().on, recording, mayNotify);
        if ((todo & Today.SET_NEXT) != 0) schedule(context, false, restart);
        if ((todo & Today.SHOW) != 0) show(context, today.prompt((int) (System.currentTimeMillis() / 1000L)));
    }

    /** Sets the next reminder, or takes the waiting one away when they are off. Called after each change of the settings and from the receiver. */
    static void set(Context context, boolean turnedOn) {
        schedule(context, turnedOn, false);
    }

    static void restore(Context context) { schedule(context, false, true); }

    private static void schedule(Context context, boolean turnedOn, boolean restore) {
        Context app = context.getApplicationContext();
        Today today = TodayStore.get(app);
        Today.Reminders r = today.reminders();
        if (restore && !r.on) return;
        AlarmManager alarms = app.getSystemService(AlarmManager.class);
        PendingIntent due = PendingIntent.getBroadcast(app, ALARM, new Intent(app, ReminderReceiver.class).setAction(DUE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!r.on) {
            alarms.cancel(due);
            return;
        }
        long now = System.currentTimeMillis();
        today.scheduleReminder(now, restore, () -> {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            long byRule = Today.reminderAt(now, r.perDay, Today.FROM_HOUR, Today.TO_HOUR, random.nextDouble(), random.nextInt(45), ZoneId.systemDefault());
            return Today.nextReminder(app.getPackageName(), turnedOn, now, byRule);
        }, at -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, due));
    }

    private static void show(Context context, String prompt) {
        NotificationManager notes = context.getSystemService(NotificationManager.class);
        notes.createNotificationChannel(new NotificationChannel(CHANNEL, Texts.REMINDER_CHANNEL.toString(), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, OPEN, new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        notes.notify(NOTE, new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.note).setContentTitle(Texts.REMINDER_TITLE.toString()).setContentText(prompt)
            .setStyle(new Notification.BigTextStyle().bigText(prompt)).setContentIntent(open).setAutoCancel(true).build());
    }
}
