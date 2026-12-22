package gr.fourthway.brainlink2;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToLongFunction;

/**
 * Today's file: one SQLite database in the app's own storage, with one writer for the whole process
 * (README, "A1 plan", the store). The rules are Today's; here are only the rows. Android's default
 * handler deletes a file it finds damaged and starts an empty one. This store's handler does nothing,
 * so the file stays as it is: a file that cannot be read makes Today refuse every save and the export.
 */
final class TodayStore extends SQLiteOpenHelper implements Today.Disk, Journal.Disk {
    private static final String CREATING = "todayCreating";   // on the disk before a first file is made, gone once it was read whole
    private static TodayStore instance;
    private Today today;
    private Journal journal;

    /** Both screens use the same process-wide writer and the same in-memory daily aims. */
    private static synchronized TodayStore open(Context context) {
        if (instance == null) {
            Context app = context.getApplicationContext();
            TodayStore store = new TodayStore(app);
            store.read(app);
            instance = store;
        }
        return instance;
    }

    static Today get(Context context) { return open(context).today; }
    static Journal journal(Context context) { return open(context).journal; }

    private TodayStore(Context context) {
        // Without localized collators Android does not write its own locale table into the file it opens, damaged or not.
        super(context, "today.db", 2, new SQLiteDatabase.OpenParams.Builder()
            .addOpenFlags(SQLiteDatabase.NO_LOCALIZED_COLLATORS).setErrorHandler(damaged -> { }).build());
        setWriteAheadLoggingEnabled(false);   // no write-ahead log; SQLite's rollback journal stays beside the file, empty between writes
    }

    /** The original three tables, followed by the version 2 additions. */
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE aims (date TEXT PRIMARY KEY, text TEXT NOT NULL, verdict TEXT NOT NULL, reflection TEXT NOT NULL, changed INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE passages (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, body TEXT NOT NULL, added INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE settings (name TEXT PRIMARY KEY, value TEXT NOT NULL)");
        createJournal(db);
    }

    private static void createJournal(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS journal (id INTEGER PRIMARY KEY AUTOINCREMENT, time_ms INTEGER NOT NULL, text TEXT NOT NULL, session TEXT NOT NULL, state TEXT NOT NULL, tags TEXT NOT NULL, entry_key TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS journal_removed (entry_key TEXT PRIMARY KEY)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) createJournal(db);
    }

    private void read(Context context) {
        List<Today.Aim> aims = new ArrayList<>();
        List<Today.Passage> passages = new ArrayList<>();
        List<Journal.Entry> entries = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE);
        try {
            File file = context.getDatabasePath(getDatabaseName());
            if (!file.exists()) prefs.edit().putBoolean(CREATING, true).commit();
            if (Today.lostDatabase(file, prefs.getBoolean(CREATING, false))) throw new IllegalStateException("Empty today.db");
            SQLiteDatabase db = getWritableDatabase();
            try (Cursor c = db.rawQuery("SELECT date, text, verdict, reflection, changed FROM aims", null)) {
                while (c.moveToNext()) aims.add(new Today.Aim(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)));
            }
            try (Cursor c = db.rawQuery("SELECT id, title, body, added FROM passages ORDER BY id DESC", null)) {
                while (c.moveToNext()) passages.add(new Today.Passage(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)));
            }
            Map<String, String> settings = new TreeMap<>();
            try (Cursor c = db.rawQuery("SELECT name, value FROM settings", null)) {
                while (c.moveToNext()) settings.put(c.getString(0), c.getString(1));
            }
            try (Cursor c = db.rawQuery("SELECT id, time_ms, text, session, state, tags, entry_key FROM journal", null)) {
                while (c.moveToNext()) entries.add(new Journal.Entry(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6)));
            }
            try (Cursor c = db.rawQuery("SELECT entry_key FROM journal_removed", null)) {
                c.getCount();   // verify the deletion records are readable before enabling either store
            }
            today = new Today(this, true, aims, passages, settings);
            if (prefs.contains(CREATING)) prefs.edit().remove(CREATING).commit();
        } catch (RuntimeException unreadable) {
            today = new Today(this, false, new ArrayList<>(), new ArrayList<>());
            entries.clear();
        }
        journal = new Journal(this, today, entries);
    }

    /** One write; -1 when the file did not take it. */
    private long write(ToLongFunction<SQLiteDatabase> work) {
        try {
            return work.applyAsLong(getWritableDatabase());
        } catch (RuntimeException refused) {
            return -1;
        }
    }

    @Override public boolean putAim(Today.Aim a) {
        ContentValues row = new ContentValues();
        row.put("date", a.date);
        row.put("text", a.text);
        row.put("verdict", a.verdict);
        row.put("reflection", a.reflection);
        row.put("changed", a.changed);
        return write(db -> db.insertWithOnConflict("aims", null, row, SQLiteDatabase.CONFLICT_REPLACE)) >= 0;
    }

    @Override public boolean deleteAim(String date) {
        return write(db -> db.delete("aims", "date = ?", new String[]{date})) >= 0;
    }

    @Override public long addPassage(String title, String body, long added) {
        ContentValues row = new ContentValues();
        row.put("title", title);
        row.put("body", body);
        row.put("added", added);
        return write(db -> db.insertOrThrow("passages", null, row));
    }

    @Override public boolean putSetting(String name, String value) {
        ContentValues row = new ContentValues();
        row.put("name", name);
        row.put("value", value);
        return write(db -> db.insertWithOnConflict("settings", null, row, SQLiteDatabase.CONFLICT_REPLACE)) >= 0;
    }

    @Override public boolean deletePassage(long id) {
        return write(db -> db.delete("passages", "id = ?", new String[]{String.valueOf(id)})) == 1;
    }

    /** Commit the note and its deletion key together. A failed write or commit leaves both as they were. */
    private long journalWrite(ToLongFunction<SQLiteDatabase> work) {
        return write(db -> {
            db.beginTransaction();
            try {
                long result = work.applyAsLong(db);
                if (result >= 0) db.setTransactionSuccessful();
                return result;
            } finally { db.endTransaction(); }
        });
    }

    @Override public long putEntry(Journal.Entry e) {
        ContentValues row = new ContentValues();
        row.put("time_ms", e.timeMs);
        row.put("text", e.text);
        row.put("session", e.session);
        row.put("state", e.state);
        row.put("tags", e.tags);
        row.put("entry_key", e.key);
        return journalWrite(db -> {
            long id = e.id;
            if (id == 0) id = db.insertOrThrow("journal", null, row);
            else if (db.update("journal", row, "id = ?", new String[]{Long.toString(id)}) != 1) return -1L;
            if (!e.key.isEmpty()) db.delete("journal_removed", "entry_key = ?", new String[]{e.key});
            return id;
        });
    }

    @Override public boolean deleteEntry(Journal.Entry e) {
        return journalWrite(db -> {
            if (db.delete("journal", "id = ?", new String[]{Long.toString(e.id)}) != 1) return -1L;
            if (!e.key.isEmpty()) db.execSQL("INSERT OR IGNORE INTO journal_removed (entry_key) VALUES (?)", new Object[]{e.key});
            return e.id;
        }) >= 0;
    }
}
