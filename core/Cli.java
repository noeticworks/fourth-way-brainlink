package gr.fourthway.brainlink2;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The core from the command line, for the PC tools.
 *
 *   summary <recording.jsonl>                    every number of one recording, as JSON, printed
 *   summaries [--list] <out-folder> <folder> ... the same for every recording of the folders, one <stem>.json each
 *   close <recording.jsonl>                      closes a recording that was left without its end record
 */
final class Cli {
    public static void main(String[] args) throws IOException {
        if (args.length == 2 && args[0].equals("summary")) {
            File jsonl = new File(args[1]);
            if (!jsonl.isFile()) fail("no such recording: " + jsonl);
            String json = null;
            try { json = read(jsonl).toJson() + "\n"; } catch (IOException held) { fail("cannot be read now: " + jsonl + " (" + held.getMessage() + ")"); }
            System.out.write(json.getBytes(StandardCharsets.UTF_8));   // printed only: this command writes no file
            System.out.flush();
        } else if (args.length >= 3 && args[0].equals("summaries")) {
            boolean list = args[1].equals("--list");
            int first = list ? 3 : 2;
            if (args.length <= first) fail("usage: summary <recording.jsonl> | summaries [--list] <out-folder> <folder> ... | research <folder> ... | close <recording.jsonl>");
            for (int i = first; i < args.length; i++)   // before the output is made: that could make a misspelt one
                if (!new File(args[i]).isDirectory()) fail("no such folder: " + args[i]);
            File out = new File(args[first - 1]);
            if (!out.isDirectory() && !out.mkdirs()) fail("cannot make the folder " + out);
            int written = 0, unchanged = 0, order = 0;
            List<String> held = new ArrayList<>();
            Set<String> heldUpper = new HashSet<>();
            List<Candidate> all = new ArrayList<>();
            Map<String, Candidate> byId = new LinkedHashMap<>();
            Recording[] recBox = new Recording[1];
            for (int i = first; i < args.length; i++) {
                File[] found = new File(args[i]).listFiles();
                if (found == null) fail("no such folder: " + args[i]);
                Arrays.sort(found);
                for (File f : found) {
                    String name = f.getName();
                    if (!f.isFile() || !name.endsWith(".jsonl") || name.length() == 6) continue;
                    String upper = name.toUpperCase(Locale.ROOT);
                    Summary s;
                    try {
                        s = read(f, recBox);
                    } catch (IOException cannot) {
                        held.add(name);
                        heldUpper.add(upper);
                        continue;
                    }
                    String id = recBox[0].sessionId(name);
                    Candidate cur = new Candidate(name, upper, s.complete && !s.truncatedOrMalformed, order++, s);
                    all.add(cur);
                    Candidate prev = byId.get(id);
                    if (prev == null || (cur.whole != prev.whole ? cur.whole
                        : cur.upper.equals(prev.upper) ? cur.order < prev.order : cur.name.compareTo(prev.name) > 0)) {
                        byId.put(id, cur);
                    }
                }
            }
            Map<String, Candidate> winners = new LinkedHashMap<>();
            for (Candidate cur : byId.values()) {
                if (heldUpper.contains(cur.upper)) continue;   // on Windows Case and case share one summary file
                Candidate prev = winners.get(cur.upper);
                if (prev == null || (cur.whole != prev.whole ? cur.whole : cur.order < prev.order)) {
                    winners.put(cur.upper, cur);
                }
            }
            String[] existingNames = out.list();
            if (existingNames == null) fail("cannot list the folder " + out);
            Set<String> exactNames = new HashSet<>(Arrays.asList(existingNames));
            for (Candidate win : winners.values()) {
                byte[] json = win.json;
                File target = new File(out, win.name.substring(0, win.name.length() - 1));
                boolean sameName = target.isFile() && exactNames.contains(target.getName());
                // A summary that is already there under the same exact name and equal is not written again.
                if (sameName && Arrays.equals(json, Files.readAllBytes(target.toPath()))) { unchanged++; continue; }
                if (target.isFile() && !sameName) Files.delete(target.toPath());
                Files.write(target.toPath(), json);
                written++;
            }
            for (Candidate c : all) {
                if (heldUpper.contains(c.upper)) continue;
                Candidate win = winners.get(c.upper);
                if (win != null && win.name.equals(c.name)) continue;
                File stale = new File(out, c.name.substring(0, c.name.length() - 1));
                if (!stale.isFile()) continue;
                try {
                    if (win != null) {
                        File winTarget = new File(out, win.name.substring(0, win.name.length() - 1));
                        if (winTarget.isFile() && Files.isSameFile(stale.toPath(), winTarget.toPath())) continue;
                    }
                    Files.delete(stale.toPath());
                } catch (IOException heldFile) {
                    System.err.println("Warning: could not remove stale summary " + stale.getName());
                }
            }
            StringBuilder report = new StringBuilder("summaries: ").append(written).append(" written, ").append(unchanged).append(" unchanged")
                .append(held.isEmpty() ? "" : ", " + held.size() + " could not be read now and stay as they were: " + held).append('\n');
            if (list) {
                for (Candidate win : winners.values()) {
                    report.append("stem\t").append(win.name, 0, win.name.length() - 6).append('\n');
                }
                if (!held.isEmpty()) {
                    Map<String, String> onDisk = new LinkedHashMap<>();
                    File[] existing = out.listFiles();
                    if (existing != null) {
                        Arrays.sort(existing);
                        for (File f : existing) {
                            String n = f.getName();
                            if (f.isFile() && n.endsWith(".json") && n.length() > 5) {
                                String stem = n.substring(0, n.length() - 5);
                                onDisk.putIfAbsent(stem.toUpperCase(Locale.ROOT), stem);
                            }
                        }
                    }
                    Set<String> seenHeld = new HashSet<>();
                    for (String h : held) {
                        String hStem = h.substring(0, h.length() - 6);
                        String hUpper = hStem.toUpperCase(Locale.ROOT);
                        if (!seenHeld.add(hUpper)) continue;
                        File direct = new File(out, hStem + ".json");
                        String exact = direct.isFile() && exactNames.contains(direct.getName())
                            ? hStem : onDisk.get(hUpper);
                        report.append(exact != null ? "stem\t" + exact : "missing\t" + hStem).append('\n');
                    }
                }
            }
            System.out.write(report.toString().getBytes(StandardCharsets.UTF_8));
            System.out.flush();
        } else if (args.length >= 2 && args[0].equals("research")) {
            // One line for every Research session in the folders, in the order of their names.
            StringBuilder lines = new StringBuilder();
            for (int i = 1; i < args.length; i++) {
                File[] found = new File(args[i]).listFiles();
                if (found == null) fail("no such folder: " + args[i]);
                Arrays.sort(found);
                for (File f : found) {
                    if (!f.isFile() || !f.getName().endsWith(".jsonl") || f.getName().length() == 6) continue;
                    int before = Recording.readFailures();
                    Map<String, Object> table = ResearchTable.of(f);
                    if (Recording.readFailures() != before) fail("cannot be read now: " + f);
                    if (table != null) lines.append(Json.write(table)).append('\n');
                }
            }
            System.out.write(lines.toString().getBytes(StandardCharsets.UTF_8));
            System.out.flush();
        } else if (args.length == 2 && args[0].equals("close")) {
            File jsonl = new File(args[1]);
            if (!jsonl.isFile()) fail("no such recording: " + jsonl);
            System.out.println(Recording.recover(jsonl, "process_interrupted") ? "closed" : "nothing to close");
        } else {
            fail("usage: summary <recording.jsonl> | summaries [--list] <out-folder> <folder> ... | research <folder> ... | close <recording.jsonl>");
        }
    }

    private static final class Candidate {
        final String name, upper;
        final boolean whole;
        final int order;
        final byte[] json;

        Candidate(String name, String upper, boolean whole, int order, Summary summary) {
            this.name = name;
            this.upper = upper;
            this.whole = whole;
            this.order = order;
            this.json = (summary.toJson() + "\n").getBytes(StandardCharsets.UTF_8);
        }
    }

    /**
     * The summary of a recording whose files could be read. Another program may hold a file for a
     * moment (a virus scan, a copy): the engine reads that as a missing part and gives zeros. Here
     * such a result is not passed on: the engine counts every read that failed.
     */
    static Summary read(File jsonl) throws IOException {
        return read(jsonl, null);
    }

    private static Summary read(File jsonl, Recording[] outRec) throws IOException {
        int before = Recording.readFailures();
        Recording rec = Recording.read(jsonl);
        Summary summary = jsonl != null && jsonl.isFile() ? Summary.of(jsonl, rec) : new Summary();
        if (Recording.readFailures() != before) throw new IOException("a file of the recording could not be read");
        if (outRec != null) outRec[0] = rec;
        return summary;
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(2);
    }
}
