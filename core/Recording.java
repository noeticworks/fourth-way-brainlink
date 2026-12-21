package gr.fourthway.brainlink2;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * A recording on disk, in the first app's format (schema 2):
 * <stem>.jsonl, one record per line as {"type", "elapsed_ms", "data"}, and
 * <stem>.raw16, the 512 Hz waveform as signed 16-bit little-endian samples.
 *
 * This class reads a recording into memory for the analysis, and holds the writer.
 */
final class Recording {
    /** One "eeg_window" record: one second of signal. */
    static final class Row {
        long elapsedMs;
        long durationMs;
        boolean contactOk;
        boolean clean;
        int rawCount;
        int rawOffset = -1;
        int blinks;
        double emgProxy = Double.NaN;
        double headMotion = Double.NaN;
        double pitchDeg = Double.NaN;
        int grind = -1;
        int grindCount = -1;
        long grindAgeMs = -1L;
        int attention = -1;
        int meditation = -1;
        int ap = -1;
        double alphaTheta = Double.NaN;
        double betaAlpha = Double.NaN;
        double entropy = Double.NaN;
        // Read for the Research table only.
        long qualityAgeMs = -1L;
        int gravityFrames = -1;
        double rawRms = Double.NaN;
        double yawDeg = Double.NaN;
        double rollDeg = Double.NaN;
        boolean hasChipSummary;
    }

    /** A change of activity during a day recording. */
    static final class Mark {
        final long atMs;
        final String id;
        final String label;

        Mark(long atMs, String id, String label) {
            this.atMs = atMs;
            this.id = id == null ? "" : id;
            this.label = label == null ? "" : label;
        }
    }

    String title = "";
    String category = "";
    String eyes = "unknown";
    String posture = "unknown";
    String dayState = "";
    String baselineTask = "quiet";
    String baselineMode = "";
    String deviceKind = "brainlink_pro";
    long durationMs;
    long wallUnixMs;
    Reference reference;
    String referenceOrigin = "";
    boolean referenceTaskDiffers;
    boolean declaredRaw16;
    boolean hasEndRecord;
    /** The end record is the last record of the file. */
    boolean endIsLast;
    private boolean afterEnd;
    boolean endPartial;
    boolean endRawIncomplete;
    boolean hasRawWriteError;
    long endExpectedRawSamples = -1L;
    private long endDeclaredBytes = -1L;  // PracticeLog's intact-waveform check gives raw_file_bytes precedence
    long totalRawInRows;
    boolean parseError;
    int parseErrorLine = -1;
    final List<Row> rows = new ArrayList<>();
    final List<Long> catches = new ArrayList<>();
    final List<Mark> activities = new ArrayList<>();
    /** A Research session: its plan from the start record, and its stretch, cue, timing and exposure records as {type, elapsed ms, data}. */
    Map<String, Object> research;
    final List<Object[]> researchRecords = new ArrayList<>();
    String uuid = "";
    String endReason = "";

    /** The waveform file of a recording, or null when there is none (or it is empty). */
    static File waveFile(File jsonl) {
        if (jsonl == null) return null;
        String name = jsonl.getName();
        if (!name.endsWith(".jsonl")) return null;
        File raw = new File(jsonl.getParentFile(), name.substring(0, name.length() - 6) + ".raw16");
        return raw.isFile() && raw.length() > 0 ? raw : null;
    }

    /**
     * How often this thread could not read a file (held by another program, or a failing disk).
     * The engine goes on as the first app does, as if that part were missing. Whoever must not take
     * such a result for the recording's numbers compares this count before and after (Cli).
     */
    private static final ThreadLocal<int[]> READ_FAILURES = ThreadLocal.withInitial(() -> new int[1]);

    static int readFailures() { return READ_FAILURES.get()[0]; }
    static void noteReadFailure() { READ_FAILURES.get()[0]++; }

    /** Reads the records up to the first line that is not a whole record; that line is reported, not skipped. */
    static Recording read(File jsonl) {
        Recording r = new Recording();
        int lineNo = 0;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(jsonl), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.trim().isEmpty()) continue;
                Map<String, Object> rec;
                try {
                    rec = Json.object(line);
                } catch (Json.Bad ex) {
                    r.parseError = true;
                    r.parseErrorLine = lineNo;
                    break;
                }
                String type = Json.str(rec, "type", "");
                if (type.isEmpty() || !Json.has(rec, "elapsed_ms") || !Json.has(rec, "data")) {
                    r.parseError = true;
                    r.parseErrorLine = lineNo;
                    break;
                }
                long elapsed = Json.lng(rec, "elapsed_ms", 0L);
                if (elapsed > r.durationMs) r.durationMs = elapsed;
                Map<String, Object> d = Json.obj(rec, "data");
                if (d == null) {
                    r.parseError = true;
                    r.parseErrorLine = lineNo;
                    break;
                }
                if (r.hasEndRecord) r.afterEnd = true;
                r.take(type, elapsed, d, jsonl);
                r.endIsLast = "end".equals(type) && !r.afterEnd;
            }
        } catch (IOException ex) {
            noteReadFailure();
            r.parseError = true;
            if (r.parseErrorLine < 0) r.parseErrorLine = Math.max(1, lineNo);
        }
        return r;
    }

    private void take(String type, long elapsed, Map<String, Object> d, File jsonl) {
        if ("start".equals(type)) {
            wallUnixMs = Json.lng(d, "wall_unix_ms", jsonl.lastModified());
            title = Json.str(d, "title", Json.str(d, "exercise", "Session"));
            category = Json.str(d, "category", "");
            eyes = Json.str(d, "eyes", "unknown");
            posture = Json.str(d, "posture", "unknown");
            dayState = Json.str(d, "day_state", "");
            baselineTask = Json.str(d, "baseline_task", "quiet");
            baselineMode = Json.str(d, "baseline_mode", "");
            declaredRaw16 = Json.bool(d, "has_raw16", false);
            research = Json.obj(d, "research");
            uuid = Json.str(d, "session_uuid", "").trim();
            String dk = Json.str(d, "device_kind", "").trim();
            if (!dk.isEmpty()) deviceKind = dk;
        } else if ("link".equals(type)) {
            String dk = Json.str(d, "device_kind", "").trim();
            if (!dk.isEmpty()) deviceKind = dk;
        } else if ("baseline".equals(type)) {
            reference = Reference.fromJson(d);
            referenceOrigin = Json.str(d, "origin", "");
            referenceTaskDiffers = reference != null && !reference.task.equals(baselineTask.isEmpty() ? "quiet" : baselineTask);
            if (reference != null && !reference.task.isEmpty() && !"quiet".equals(reference.task)) baselineTask = reference.task;
            if (dayState.isEmpty() && reference != null && !reference.dayState.isEmpty()) dayState = reference.dayState;
        } else if ("raw_write_error".equals(type)) {
            hasRawWriteError = true;
        } else if ("end".equals(type)) {
            hasEndRecord = true;
            endReason = Json.str(d, "reason", "");
            if (Json.bool(d, "partial", false) || "process_interrupted".equals(Json.str(d, "reason", ""))) endPartial = true;
            if (!Json.isNull(d, "raw_complete") && !Json.bool(d, "raw_complete", true)) endRawIncomplete = true;
            if (!Json.isNull(d, "raw_samples_persisted")) {
                endExpectedRawSamples = Json.lng(d, "raw_samples_persisted", -1L);
            } else if (!Json.isNull(d, "raw_samples_total")) {
                endExpectedRawSamples = Json.lng(d, "raw_samples_total", -1L);
            } else if (!Json.isNull(d, "raw_file_bytes")) {
                long fb = Json.lng(d, "raw_file_bytes", -1L);
                if (fb >= 0L) endExpectedRawSamples = fb / 2L;
            }
            if (!Json.isNull(d, "raw_file_bytes")) endDeclaredBytes = Json.lng(d, "raw_file_bytes", -1L);
            else if (!Json.isNull(d, "raw_samples_persisted") || !Json.isNull(d, "raw_samples_total")) endDeclaredBytes = -1L;
        } else if ("block".equals(type) || "cue".equals(type) || "research_timing_gap".equals(type) || "feedback_exposure".equals(type)) {
            researchRecords.add(new Object[]{type, elapsed, d});
        } else if ("catch".equals(type)) {
            catches.add(Json.lng(d, "at_ms", elapsed));
        } else if ("activity_change".equals(type)) {
            activities.add(new Mark(Json.lng(d, "at_ms", elapsed), Json.str(d, "activity_id", ""), Json.str(d, "activity_label", "")));
        } else if ("eeg_window".equals(type)) {
            Row b = new Row();
            b.elapsedMs = elapsed;
            b.durationMs = Json.lng(d, "duration_ms", 1000L);
            b.rawCount = Json.integer(d, "raw_count", 0);
            totalRawInRows += Math.max(0, b.rawCount);
            b.rawOffset = Json.isNull(d, "raw_offset_samples") ? -1 : Json.integer(d, "raw_offset_samples", -1);
            b.blinks = Json.integer(d, "blinks", 0);
            if (!Json.isNull(d, "quality_age_ms")) b.qualityAgeMs = Json.lng(d, "quality_age_ms", -1L);
            b.contactOk = Json.bool(d, "subscribed", false) && !Json.isNull(d, "poor_signal")
                && Json.integer(d, "poor_signal", 200) == 0 && Json.lng(d, "capture_queue_overruns", 0L) == 0L;
            if (!Json.isNull(d, "emg_proxy")) b.emgProxy = Json.dbl(d, "emg_proxy", Double.NaN);
            if (!Json.isNull(d, "raw_rms")) b.rawRms = Json.dbl(d, "raw_rms", Double.NaN);
            b.hasChipSummary = Json.integer(d, "summary_count", 0) > 0;
            if (!Json.isNull(d, "grind")) b.grind = Json.integer(d, "grind", -1);
            if (!Json.isNull(d, "grind_count")) b.grindCount = Json.integer(d, "grind_count", -1);
            if (!Json.isNull(d, "grind_age_ms")) b.grindAgeMs = Json.lng(d, "grind_age_ms", -1L);
            if (!Json.isNull(d, "attention")) b.attention = Json.integer(d, "attention", -1);
            if (!Json.isNull(d, "meditation")) b.meditation = Json.integer(d, "meditation", -1);
            if (!Json.isNull(d, "ap")) b.ap = Json.integer(d, "ap", -1);
            if (!Json.isNull(d, "alpha_theta_ratio")) b.alphaTheta = Json.dbl(d, "alpha_theta_ratio", Double.NaN);
            if (!Json.isNull(d, "beta_alpha_ratio")) b.betaAlpha = Json.dbl(d, "beta_alpha_ratio", Double.NaN);
            if (!Json.isNull(d, "spectral_entropy")) b.entropy = Json.dbl(d, "spectral_entropy", Double.NaN);
            Map<String, Object> g = Json.obj(d, "gravity");
            if (g != null) {
                if (!Json.isNull(g, "frames")) b.gravityFrames = Json.integer(g, "frames", -1);
                if (!Json.isNull(g, "motion")) b.headMotion = Json.dbl(g, "motion", Double.NaN);
                if (!Json.isNull(g, "pitch_deg")) b.pitchDeg = Json.dbl(g, "pitch_deg", Double.NaN);
                if (!Json.isNull(g, "yaw_deg")) b.yawDeg = Json.dbl(g, "yaw_deg", Double.NaN);
                if (!Json.isNull(g, "roll_deg")) b.rollDeg = Json.dbl(g, "roll_deg", Double.NaN);
            }
            rows.add(b);
        }
    }

    String sessionId(String name) {
        return uuid.isEmpty() ? "name:" + name.toUpperCase(Locale.ROOT) : "uuid:" + uuid.toLowerCase(Locale.ROOT);
    }

    private boolean overlappingOffsets(long samples) {
        long prevEnd = 0;
        for (Row b : rows) {
            long end = (long) b.rawOffset + b.rawCount;
            if (b.rawOffset < 0 || b.rawCount <= 0 || end > samples) continue;
            if (b.rawOffset < prevEnd) return true;
            prevEnd = end;
        }
        return false;
    }

    /** First-app signature prefilter (PracticeLog 983-990, SessionAnalyzer 1407-1426).
     * Summary subsequently checks completeness, malformed lines and the signal itself. */
    boolean endedWithIntactWave(File jsonl) {
        if (!hasEndRecord || !endIsLast || endPartial || hasRawWriteError) return false;
        File raw = waveFile(jsonl);
        if (overlappingOffsets(raw == null || raw.length() < 2 ? Long.MAX_VALUE : raw.length() / 2)) return false;
        if (!declaredRaw16) return true;
        if (endRawIncomplete) return false;
        long expected = endDeclaredBytes >= 0 ? endDeclaredBytes : 2L * (endExpectedRawSamples >= 0 ? endExpectedRawSamples : totalRawInRows);
        return expected <= 0 || (raw != null && raw.length() == expected);
    }

    /** What keeps the recording from being whole; empty when nothing does. */
    List<String> issues(Wave wave) {
        List<String> issues = new ArrayList<>();
        if (overlappingOffsets(wave == null ? Long.MAX_VALUE : wave.totalSamples)) issues.add("overlapping_raw_offsets");
        if (parseError) issues.add("malformed_jsonl_line");
        if (!hasEndRecord) issues.add("missing_end_record");
        if (hasEndRecord && !endIsLast) issues.add("trailing_records_after_end");
        if (endPartial) issues.add("interrupted_or_partial");
        if (declaredRaw16 && endRawIncomplete) issues.add("raw_marked_incomplete");
        if (hasRawWriteError) issues.add("raw_write_error");
        if (declaredRaw16 && totalRawInRows > 0L && (wave == null || wave.totalSamples <= 0L)) issues.add("missing_companion_raw16");
        if (declaredRaw16 && endExpectedRawSamples > 0L && wave != null && wave.totalSamples != endExpectedRawSamples) {
            issues.add("raw_length_mismatch");
        }
        return issues;
    }

    /** The waveform file: in memory up to 16 MB, read from disk piece by piece when longer. */
    static final class Wave implements Closeable {
        static long maxInMemoryBytes = 16L * 1024L * 1024L;
        final long totalSamples;
        private final short[] inMem;
        private final RandomAccessFile raf;

        private Wave(long totalSamples, short[] inMem, RandomAccessFile raf) {
            this.totalSamples = totalSamples;
            this.inMem = inMem;
            this.raf = raf;
        }

        static Wave open(File rawFile) { return open(rawFile, maxInMemoryBytes); }

        static Wave open(File rawFile, long memoryLimit) {
            if (rawFile == null || !rawFile.isFile() || rawFile.length() < 2) return null;
            long len = rawFile.length();
            long samples = len / 2L;
            try {
                if (len <= memoryLimit) {
                    byte[] bytes = new byte[(int) len];
                    try (FileInputStream in = new FileInputStream(rawFile)) {
                        int off = 0, n;
                        while (off < bytes.length && (n = in.read(bytes, off, bytes.length - off)) != -1) off += n;
                    }
                    short[] out = new short[(int) samples];
                    ByteBuffer.wrap(bytes, 0, out.length * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
                    return new Wave(samples, out, null);
                }
                return new Wave(samples, null, new RandomAccessFile(rawFile, "r"));
            } catch (IOException e) {
                noteReadFailure();
                return null;
            }
        }

        double[] read(long startSample, int count) {
            if (count <= 0 || startSample < 0L || startSample + count > totalSamples) return null;
            double[] out = new double[count];
            try {
                if (inMem != null) {
                    int s = (int) startSample;
                    for (int k = 0; k < count; k++) out[k] = inMem[s + k];
                } else {
                    byte[] buf = new byte[count * 2];
                    raf.seek(startSample * 2L);
                    raf.readFully(buf, 0, buf.length);
                    ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
                    for (int k = 0; k < count; k++) out[k] = bb.getShort();
                }
                return out;
            } catch (IOException e) {
                noteReadFailure();
                return null;
            }
        }

        @Override public void close() throws IOException {
            if (raf != null) raf.close();
        }
    }

    /**
     * Writes one recording. Every record is flushed as it is written; the waveform is flushed once
     * a second. After end() nothing changes the two files. The caller supplies the elapsed time,
     * so the writer has no clock of its own.
     */
    static final class Writer {
        final File jsonl;
        final File raw;
        FileOutputStream jsonlFile;
        /** The waveform file. Samples go to it in pieces of 4 KB with no second buffer, so that a count of saved samples is a count of written ones. */
        FileOutputStream rawFile;
        private BufferedWriter out;
        private final byte[] chunk = new byte[4096];
        private int chunkPos;
        private long received, persisted, secondStartOffset;
        private boolean rawFailed, rawErrorLogged;

        /** Creates the two files and writes the start record (and the reference, when there is one). */
        Writer(File directory, String stem, Map<String, Object> startData, Reference reference) throws IOException {
            jsonl = new File(directory, stem + ".jsonl");
            raw = new File(directory, stem + ".raw16");
            // The start time is in the file, so that no result depends on the file's date (README, rule 3).
            if (!(startData.get("wall_unix_ms") instanceof Number)) throw new IllegalArgumentException("the start record needs wall_unix_ms");
            // Both names must be free: an existing file is never opened for writing, so it is never emptied.
            if (!jsonl.createNewFile()) throw new IOException("a recording with this name exists: " + jsonl.getName());
            boolean rawIsNew = false;
            try {
                rawIsNew = raw.createNewFile();
                if (!rawIsNew) throw new IOException("a waveform file with this name exists: " + raw.getName());
                jsonlFile = new FileOutputStream(jsonl);
                out = new BufferedWriter(new OutputStreamWriter(jsonlFile, StandardCharsets.UTF_8));
                rawFile = new FileOutputStream(raw);
                Map<String, Object> start = new LinkedHashMap<>();
                start.put("schema", 2);
                start.putAll(startData);
                start.put("has_raw16", true);
                start.put("raw_file", raw.getName());
                start.put("raw_sample_rate_nominal", 512);
                start.put("bands_order", "delta,theta,lowAlpha,highAlpha,lowBeta,highBeta,lowGamma,middleGamma");
                start.put("posture_units", "deg");
                start.put("head_motion_units", "deg_per_s");
                add("start", 0L, start);
                // PracticeLog 395-397: his aim immediately follows the start, before the reference.
                String aim = Json.str(start, "aim_text", "");
                if (!aim.isEmpty()) add("aim", 0L, Json.of("text", aim));
                if (reference != null) {
                    Map<String, Object> ref = reference.toJson();
                    ref.put("origin", "pre_session");
                    add("baseline", 0L, ref);
                }
            } catch (IOException | RuntimeException error) {
                abandon();
                // No writer comes out of this, so nothing was recorded: the files made above do not stay behind.
                jsonl.delete();
                if (rawIsNew) raw.delete();
                throw error;
            }
        }

        boolean running() { return out != null; }
        long samplesReceived() { return received; }
        long samplesPersisted() { return persisted; }
        boolean rawFailed() { return rawFailed; }

        void add(String type, long elapsedMs, Map<String, Object> data) throws IOException {
            if (out == null) return;
            try {
                out.write(Json.write(Json.of("type", type, "elapsed_ms", elapsedMs, "data", data)));
                out.write('\n');
                out.flush();
            } catch (IOException failed) {
                // The line may be half in the file. Nothing more is put after it: the writer stops here,
                // and the recording is closed at its last whole record at the next start.
                abandon();
                throw failed;
            }
        }

        void sample(int signed16) {
            if (out == null) return;
            received++;
            if (rawFile == null || rawFailed) return;
            short s = (short) signed16;
            chunk[chunkPos++] = (byte) (s & 0xff);
            chunk[chunkPos++] = (byte) ((s >> 8) & 0xff);
            if (chunkPos >= chunk.length) flushChunk();
        }

        /** Hands the collected samples to the file. A sample counts as saved only after its write succeeded. */
        private boolean flushChunk() {
            if (rawFile == null || rawFailed) return false;
            try {
                if (chunkPos > 0) rawFile.write(chunk, 0, chunkPos);
                persisted += chunkPos / 2;
                chunkPos = 0;
                return true;
            } catch (IOException e) {
                rawFailed = true;
                chunkPos = 0;
                try { rawFile.close(); } catch (IOException ignored) { /* already failed */ }
                rawFile = null;
                persisted = raw.length() / 2L;   // a failed write may have put a part into the file: the file says how much
                return false;
            }
        }

        /** Writes the record of one second, with where its samples are in the waveform file. */
        void second(SecondStats.Second s, long elapsedMs, long newBadChecksums) throws IOException {
            boolean rawOk = flushChunk();
            if (!rawOk && !rawErrorLogged) {
                rawErrorLogged = true;
                add("raw_write_error", elapsedMs, Json.of("raw_samples_received", received, "raw_samples_persisted", persisted));
            }
            long startOff = secondStartOffset;
            secondStartOffset = persisted;
            Map<String, Object> signal = s.row();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("duration_ms", signal.remove("duration_ms"));
            row.put("subscribed", signal.remove("subscribed"));
            row.put("raw_count", signal.remove("raw_count"));
            row.put("raw_persisted_count", Math.max(0L, persisted - startOff));
            row.put("raw_offset_samples", rawOk ? (Object) startOff : null);
            row.put("raw_write_ok", rawOk);
            row.putAll(signal);
            row.put("new_bad_checksums", newBadChecksums);
            add("eeg_window", elapsedMs, row);
        }

        /** Closes the recording with its end record. */
        File end(String reason, long elapsedMs) throws IOException {
            if (out == null) return jsonl;
            // Whatever fails from here on, the files are closed and the writer stops (the "finally" below).
            // A recording left without its end record is closed as interrupted at the next start.
            try {
                flushChunk();
                if (rawFile != null) {
                    // The waveform is asked onto the disk before the end record says that it is complete.
                    try { rawFile.getFD().sync(); } catch (IOException e) { rawFailed = true; }
                    try { rawFile.close(); } catch (IOException e) { rawFailed = true; }
                    rawFile = null;
                }
                long rawBytes = raw.isFile() ? raw.length() : 0L;
                if (rawFailed) persisted = Math.min(persisted, rawBytes / 2L);   // never more than the file holds
                if (rawFailed && !rawErrorLogged) {   // a write failed since the last second, or the disk refused at the very end
                    rawErrorLogged = true;
                    add("raw_write_error", elapsedMs, Json.of("raw_samples_received", received, "raw_samples_persisted", persisted));
                }
                boolean complete = !rawFailed && persisted == received && rawBytes == persisted * 2L;
                add("end", elapsedMs, Json.of(
                    "reason", reason,
                    "raw_samples_received", received,
                    "raw_samples_persisted", persisted,
                    "raw_samples_total", persisted,
                    "raw_file_bytes", rawBytes,
                    "raw_complete", complete,
                    "partial", !complete));
                jsonlFile.getFD().sync();
            } finally {
                abandon();
            }
            return jsonl;
        }

        /** Closes the files as they are, with no end record. */
        void abandon() {
            flushChunk();
            if (rawFile != null) {
                try { rawFile.close(); } catch (IOException ignored) { /* nothing more to do */ }
                rawFile = null;
            }
            if (out != null) {
                try { out.close(); } catch (IOException ignored) { /* nothing more to do */ }
                out = null;
            }
        }
    }

    /** True when the last line with text in it is an end record: the recording is closed. */
    static boolean hasEnd(File jsonl) {
        try (RandomAccessFile f = new RandomAccessFile(jsonl, "r")) {
            return isEnd(lastLine(f, f.length()));
        } catch (IOException e) {
            return false;
        }
    }

    /** Where the last line with text in it starts and ends within the first {@code upTo} bytes, or null. Blanks after it do not count. */
    private static long[] lastSpan(RandomAccessFile f, long upTo) throws IOException {
        long tail = upTo;
        while (tail > 0) { f.seek(tail - 1); if (f.read() > ' ') break; tail--; }
        long start = tail;
        while (start > 0 && tail - start < (1 << 20)) { f.seek(start - 1); if (f.read() == 10) break; start--; }
        return tail == start || tail - start >= (1 << 20) ? null : new long[]{start, tail};
    }

    private static String lastLine(RandomAccessFile f, long upTo) throws IOException {
        long[] span = lastSpan(f, upTo);
        if (span == null) return null;
        byte[] line = new byte[(int) (span[1] - span[0])];
        f.seek(span[0]);
        f.readFully(line);
        return new String(line, StandardCharsets.UTF_8);
    }

    /** The record in a line, when it is one the reader accepts; else null. */
    private static Map<String, Object> record(String line) {
        try {
            Map<String, Object> rec = line == null ? null : Json.object(line);
            boolean whole = rec != null && !Json.str(rec, "type", "").isEmpty() && Json.has(rec, "elapsed_ms") && Json.obj(rec, "data") != null;
            return whole ? rec : null;
        } catch (Json.Bad unreadable) {
            return null;
        }
    }

    /** An end record is one the reader accepts: a whole record with its time and its data. */
    private static boolean isEnd(String line) {
        Map<String, Object> rec = record(line);
        return rec != null && "end".equals(Json.str(rec, "type", ""));
    }

    /**
     * Closes a recording that was left without its end record (the app was killed, or a write
     * failed): a half-written last line is cut off, and so is a last line that is whole but cannot
     * be read, because the reader would stop there. Then an end record marked partial is added, with
     * the time of the last record. A closed recording and a file without one readable record are
     * never changed.
     * Returns true when the file ends with an end record.
     */
    static boolean recover(File jsonl, String reason) {
        if (!jsonl.isFile()) return false;   // opening a missing name for writing would create it
        try (RandomAccessFile f = new RandomAccessFile(jsonl, "rw")) {
            long length = f.length(), end = length;
            if (isEnd(lastLine(f, length))) return true;   // closed already
            while (end > 0) { f.seek(end - 1); if (f.read() == 10) break; end--; }
            // Text after the last line feed is a half-written line, unless it is a whole record that
            // only lacks its line feed: that one is kept.
            long[] tail = lastSpan(f, length);
            boolean lineFeedMissing = tail != null && tail[0] >= end && record(lastLine(f, length)) != null;
            if (lineFeedMissing) end = tail[1];
            long elapsed = 0;
            Map<String, Object> last = null;
            while (end > 0) {
                long[] span = lastSpan(f, end);
                last = span == null ? null : record(lastLine(f, end));
                if (span == null) end = 0;
                else if (last == null) end = span[0];
                else { elapsed = Json.lng(last, "elapsed_ms", 0); break; }
            }
            if (end == 0) return false;   // not one readable record in it: there is nothing to close
            if (end != length) f.setLength(end);
            if ("end".equals(Json.str(last, "type", ""))) return true;   // only damage after its end record: that end stands
            File raw = waveFile(jsonl);
            String record = Json.write(Json.of("type", "end", "elapsed_ms", elapsed, "data", Json.of(
                "reason", reason,
                "time_is_last_observed", true,
                "partial", true,
                "raw_file_bytes", raw != null ? raw.length() : 0L,
                "raw_complete", false)));
            f.seek(end);
            f.write(((lineFeedMissing ? "\n" : "") + record + "\n").getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
