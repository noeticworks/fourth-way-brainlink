package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * All tests. Run with: python tests/run.py [suite ...]
 * Each suite checks behaviour by running the code on real recordings; none reads source text.
 */
final class Suites {
    static File root;
    private static int checks, failures;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("  FAIL " + what);
        }
    }

    static String text(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    static File recording(String stem) {
        File a = new File(root, "recordings/old-app/" + stem + ".jsonl");
        return a.isFile() ? a : new File(root, "recordings/variants/" + stem + ".jsonl");
    }

    static List<File> sorted(File dir, String suffix) {
        File[] found = dir.listFiles((d, n) -> n.endsWith(suffix));
        List<File> out = new ArrayList<>(Arrays.asList(found == null ? new File[0] : found));
        out.sort((x, y) -> x.getName().compareTo(y.getName()));
        return out;
    }

    public static void main(String[] args) throws Exception {
        root = new File(args[0]);
        List<String> wanted = Arrays.asList(args).subList(1, args.length);
        String[] names = {"frames", "seconds", "engine", "recorder", "today", "practice", "live", "journal", "inspector", "insights", "ai", "size"};
        if (wanted.size() == 2 && wanted.get(0).equals("research-files")) {   // for the PC suite "research": version 2's own two Research sessions, left in a folder
            LiveSuite.researchFiles(new File(wanted.get(1)));
            System.exit(failures == 0 ? 0 : 1);
        }
        long t0 = System.nanoTime();
        for (String name : names) {
            if (!wanted.isEmpty() && !wanted.contains(name)) continue;
            int before = failures, checksBefore = checks;
            long s0 = System.nanoTime();
            switch (name) {
                case "frames": SignalSuites.frames(); break;
                case "seconds": SignalSuites.seconds(); break;
                case "engine": EngineSuite.run(); break;
                case "recorder": RecorderSuite.run(); LiveSuite.run(); ShellSuite.run(); break;
                case "today": TodaySuite.run(); break;
                case "practice": PracticeSuite.run(); break;
                case "live": LiveViewSuite.run(); break;
                case "journal": JournalSuite.run(); break;
                case "inspector": InspectorSuite.run(); break;
                case "insights": InsightsSuite.run(); break;
                case "ai": AiSuite.run(); break;
                case "size": SizeSuite.run(); break;
                default: throw new IllegalArgumentException(name);
            }
            System.out.printf("%-8s %s  (%d checks, %.1f s)%n", name, failures == before ? "PASS" : "FAIL",
                checks - checksBefore, (System.nanoTime() - s0) / 1e9);
        }
        System.out.printf("%s: %d checks, %d failed, %.1f s%n", failures == 0 ? "ALL PASS" : "FAILED",
            checks, failures, (System.nanoTime() - t0) / 1e9);
        System.exit(failures == 0 ? 0 : 1);
    }
}
