package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * The rules of the Today tab, with no Android in them: the aim of a day and its evening verdict, the
 * month's count, his own passages and the passage of the day, the export, the tab a window shows, and
 * the self-remembering reminders with the sitting bell's option. What is shown lives here in memory and
 * changes only after the file took the change. A store that could not be read refuses every save and the
 * export, and its file is never asked.
 */
final class Today {
    static final String PENDING = "pending", KEPT = "kept", LOST = "lost";
    // PracticeActivity 50-57: the eight tabs in their original order.
    static final int TODAY = 0, SIGNAL = 1, DAY = 2, PRACTICE = 3, HISTORY = 4, INSIGHTS = 5, JOURNAL = 6, SETTINGS = 7;
    static final String EXPORT = "daily_work_export.json";
    static final int FROM_HOUR = 9, TO_HOUR = 21;   // the reminders' hours, fixed as the first app shows them
    static final int SET_NEXT = 1, SHOW = 2;         // what a call of the reminders' receiver does
    private static final String REMINDERS = "reminders";   // their row in the settings

    /** How a window comes to show a tab. */
    enum Way { MADE, RESTORED, RETURN, NOTIFICATION, PILL, FORGET, SITTING, OBSERVE, SIGNAL, BACK_KEY }

    static boolean emptyDatabase(File file) { return file.isFile() && file.length() == 0L; }

    /** Empty with no first creation under way: what it held is gone. Empty while one was under way is a creation cut short, which held nothing. */
    static boolean lostDatabase(File file, boolean creating) { return !creating && emptyDatabase(file); }

    static final class Aim {
        final String date, text, verdict, reflection;
        final long changed;

        Aim(String date, String text, String verdict, String reflection, long changed) {
            this.date = date;
            this.text = text;
            this.verdict = verdict;
            this.reflection = reflection;
            this.changed = changed;
        }
    }

    static final class Passage {
        final long id;
        final String title, body;
        final long added;

        Passage(long id, String title, String body, long added) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.added = added;
        }
    }

    /** The reminders as he set them, and the sitting bell's option (DailyWorkStore 588-616): 1 to 12 a day, his prompts one to a line. */
    static final class Reminders {
        final boolean on, bell;
        final int perDay;
        final List<String> prompts = new ArrayList<>();

        Reminders(boolean on, int perDay, boolean bell, String promptLines) {
            this.on = on;
            this.perDay = Math.max(1, Math.min(12, perDay));
            this.bell = bell;
            for (String line : promptLines.split("\\r?\\n")) if (!line.trim().isEmpty()) prompts.add(line.trim());
        }

        String promptsText() { return String.join("\n", prompts); }

        Reminders turned(boolean nowOn) { return new Reminders(nowOn, perDay, bell, promptsText()); }
    }

    /** The file. Each call is one write and says whether it was taken; a new passage's id is -1 when it was not. */
    interface Disk {
        boolean putSetting(String name, String value);
        boolean putAim(Aim aim);
        boolean deleteAim(String date);
        long addPassage(String title, String body, long added);
        boolean deletePassage(long id);
    }

    private final Disk disk;
    private final boolean readable;
    private final Map<String, Aim> aims = new TreeMap<>();
    private final List<Passage> passages = new ArrayList<>();
    private Reminders reminders;
    Journal journal;   // its notes go out with the export; set by the Journal that shares this store
    private static final String NEXT_REMINDER = "next_reminder";
    private long nextReminderMs;

    Today(Disk disk, boolean readable, List<Aim> aims, List<Passage> passages) { this(disk, readable, aims, passages, new TreeMap<>()); }

    /** What the file held when it was read: the aims, the passages with the newest first, and the settings' rows. */
    Today(Disk disk, boolean readable, List<Aim> aims, List<Passage> passages, Map<String, String> settings) {
        this.disk = disk;
        this.readable = readable;
        for (Aim a : aims) this.aims.put(a.date, a);
        this.passages.addAll(passages);
        try { nextReminderMs = Long.parseLong(settings.get(NEXT_REMINDER)); }
        catch (NumberFormatException missingOrBad) { nextReminderMs = 0; }
        try {   // at first, as in the first app (DailyWorkStore 634-643): off, three a day, the bell on, no prompts of his own
            Map<String, Object> o = Json.object(settings.containsKey(REMINDERS) ? settings.get(REMINDERS) : "{}");
            reminders = new Reminders(Json.bool(o, "on", false), Json.integer(o, "per_day", 3), Json.bool(o, "bell", true), Json.str(o, "prompts", ""));
        } catch (Json.Bad row) {
            reminders = new Reminders(false, 3, true, "");
        }
    }

    /** The day's key: the local date of an instant, yyyy-MM-dd. */
    static String day(long millis, ZoneId zone) {
        return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString();
    }

    /** The tab a window shows; -1 leaves Back to Android. */
    static int tab(Way way, int shown, Recorder.Snapshot state) {
        int active = activeTab(state);
        switch (way) {
            case RESTORED:
                if (active >= 0) return active;
                return shown >= TODAY && shown <= SETTINGS ? shown : TODAY;
            case MADE: return active >= 0 ? active : TODAY;
            case NOTIFICATION: return active >= 0 ? active : shown;
            case PILL: case SIGNAL: return SIGNAL;
            case OBSERVE: return JOURNAL;
            case FORGET: case SITTING: return PRACTICE;
            case BACK_KEY: return shown == TODAY ? -1 : TODAY;
            default: return shown;
        }
    }

    static int activeTab(Recorder.Snapshot state) {
        if (state.phase == Recorder.Phase.IDLE) return -1;
        return state.day && state.phase != Recorder.Phase.REFERENCE ? DAY : PRACTICE;
    }

    boolean readable() { return readable; }

    synchronized Aim aim(String date) { return date == null ? null : aims.get(date); }

    /** Sets or edits a date's aim. An empty text removes it; an edit keeps the verdict; a reflection left out (null) keeps the old one. */
    synchronized boolean saveAim(String date, String text, String reflection, long now) {
        if (!readable || date == null) return false;
        String clean = text == null ? "" : text.trim();
        Aim old = aims.get(date);
        if (clean.isEmpty()) {
            if (old != null && !disk.deleteAim(date)) return false;
            aims.remove(date);
            return true;
        }
        String note = reflection != null ? reflection.trim() : old == null ? "" : old.reflection;
        return put(new Aim(date, clean, old == null ? PENDING : old.verdict, note, now));
    }

    /** The evening verdict. The text and the reflection stay; anything but kept or lost is pending. */
    synchronized boolean review(String date, String verdict, long now) {
        Aim old = readable ? aim(date) : null;
        return old != null && put(new Aim(date, old.text, KEPT.equals(verdict) || LOST.equals(verdict) ? verdict : PENDING, old.reflection, now));
    }

    private boolean put(Aim next) {
        if (!disk.putAim(next)) return false;
        aims.put(next.date, next);
        return true;
    }

    /** The month's line, kept against reviewed, or null while no aim of the month has a verdict. */
    synchronized String month(String yearMonth) {
        int reviewed = 0, kept = 0;
        for (Aim a : aims.values()) {
            if (!a.date.startsWith(yearMonth)) continue;
            if (KEPT.equals(a.verdict)) kept++;
            if (KEPT.equals(a.verdict) || LOST.equals(a.verdict)) reviewed++;
        }
        return reviewed == 0 ? null : Texts.month(kept, reviewed, (int) Math.round(100.0 * kept / reviewed));
    }

    synchronized List<Passage> passages() { return new ArrayList<>(passages); }

    synchronized boolean addPassage(String title, String body, long now) {
        String cleanTitle = title == null ? "" : title.trim(), cleanBody = body == null ? "" : body.trim();
        if (!readable || cleanBody.isEmpty()) return false;
        long id = disk.addPassage(cleanTitle, cleanBody, now);
        if (id < 0) return false;
        passages.add(0, new Passage(id, cleanTitle, cleanBody, now));
        return true;
    }

    synchronized boolean deletePassage(long id) {
        for (int k = 0; readable && k < passages.size(); k++) {
            if (passages.get(k).id != id) continue;
            if (!disk.deletePassage(id)) return false;
            passages.remove(k);
            return true;
        }
        return false;
    }

    /** The passage of a date: its day of the year, modulo their number, over the passages newest first. */
    synchronized Passage passageOf(String date) {
        return passages.isEmpty() ? null : passages.get(Math.floorMod(LocalDate.parse(date).getDayOfYear(), passages.size()));
    }

    /** Every aim by date, every passage and every Journal note, the newest first, under the first app's keys, one to a line; null when the store could not be read. */
    synchronized String export() {
        if (!readable) return null;
        List<Object> a = new ArrayList<>(), n = new ArrayList<>();
        for (Aim aim : aims.values()) a.add(Json.of("date", aim.date, "text", aim.text, "verdict", aim.verdict, "reflection", aim.reflection));
        for (Passage p : passages) n.add(Json.of("title", p.title, "body", p.body, "starred", false));
        List<Object> j = journal == null ? new ArrayList<>() : journal.export();
        return "{\"aims\": " + lines(a) + ",\n\"personal_notes\": " + lines(n) + (j.isEmpty() ? "" : ",\n\"journal\": " + lines(j)) + "}\n";
    }

    private static String lines(List<Object> entries) {
        StringBuilder out = new StringBuilder("[");
        for (Object e : entries) out.append(out.length() == 1 ? "\n  " : ",\n  ").append(Json.write(e));
        return out.append(entries.isEmpty() ? "]" : "\n]").toString();
    }

    synchronized Reminders reminders() { return reminders; }

    /** Window creation and package replacement restore the same alarm. A delivered alarm or a settings change draws anew. */
    synchronized void scheduleReminder(long now, boolean restore, LongSupplier draw, LongConsumer setAlarm) {
        if (!reminders.on) return;
        long next = restore && nextReminderMs > now ? nextReminderMs : draw.getAsLong();
        setAlarm.accept(next);
        if (disk.putSetting(NEXT_REMINDER, Long.toString(next))) nextReminderMs = next;
    }

    synchronized boolean saveReminders(Reminders next) {
        if (!readable || !disk.putSetting(REMINDERS, Json.write(Json.of("on", next.on, "per_day", next.perDay, "bell", next.bell, "prompts", next.promptsText())))) return false;
        reminders = next;
        return true;
    }

    /** A reminder's text: one of his own prompts, or with none one of the three built in, by the seed (DailyWorkStore 618-628). */
    synchronized String prompt(int seed) {
        List<String> own = reminders.prompts;
        return own.isEmpty() ? Texts.PROMPTS[Math.floorMod(seed, Texts.PROMPTS.length)].toString() : own.get(Math.floorMod(seed, own.size()));
    }

    /**
     * When the next reminder comes (WorkPingScheduler 19-45): 0.65 to 1.35 mean gaps from now, a gap never under 20 minutes;
     * a time outside the hours moves into the first 45 minutes of the next window. The two random numbers are the caller's.
     */
    static long reminderAt(long now, int perDay, int fromHour, int toHour, double draw, int minute, ZoneId zone) {
        int count = Math.max(1, Math.min(12, perDay)), from = Math.max(0, Math.min(22, fromHour)), to = Math.max(from + 1, Math.min(23, toHour));
        long gap = Math.max(20 * 60_000L, (to - from) * 3_600_000L / count);
        ZonedDateTime at = Instant.ofEpochMilli(now + (long) (gap * (0.65 + draw * 0.70))).atZone(zone);
        if (at.getHour() >= from && at.getHour() < to) return at.toInstant().toEpochMilli();
        return (at.getHour() < from ? at : at.plusDays(1)).withHour(from).withMinute(minute).withSecond(0).toInstant().toEpochMilli();
    }

    /** The time the alarm is set for. v2's own: in the test build the first reminder after turning them on comes a minute ahead, so that it can be seen. */
    static long nextReminder(String packageName, boolean turnedOn, long now, long byRule) {
        return turnedOn && packageName.endsWith(".test") ? now + 60_000L : byRule;
    }

    /**
     * What the receiver does (WorkPingReceiver 22-45): after a restart of the phone it sets the next reminder; a reminder that is due
     * sets the next one and is shown, but not while a recording runs or without the notification permission. Turned off, nothing.
     */
    static int onCall(boolean restart, boolean on, boolean recording, boolean mayNotify) {
        return !on ? 0 : restart || recording || !mayNotify ? SET_NEXT : SET_NEXT | SHOW;
    }

    /** Writes the export over the last one in a folder, through a part file and one rename, so that a failed write leaves the last one whole. */
    synchronized File writeExport(File dir) {
        String json = export();
        if (json == null || dir == null) return null;
        File out = new File(dir, EXPORT), part = new File(dir, EXPORT + ".part");
        try {
            dir.mkdirs();
            Files.write(part.toPath(), json.getBytes(StandardCharsets.UTF_8));
            Files.move(part.toPath(), out.toPath(), StandardCopyOption.ATOMIC_MOVE);   // one step; REPLACE_EXISTING would delete the last one first
            return out;
        } catch (Exception e) {
            part.delete();
            return null;
        }
    }
}
