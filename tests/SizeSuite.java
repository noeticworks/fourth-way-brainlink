package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The size limits of the plan (README, section 3), counted as physical lines of every file in a part. */
final class SizeSuite {
    static void run() throws Exception {
        // Tests have no line limit; app/ is capped at 12,000 lines.
        int core = part("core", 4500), app = part("app", 12000), pc = part("pc", 1300), tests = part("tests", Integer.MAX_VALUE);
        Suites.check(core + app + pc <= 17_800, "the code without its tests is within 17,800 lines");
        System.out.println("  lines: core " + core + ", app " + app + ", pc " + pc + ", tests " + tests + ", total " + (core + app + pc + tests));
    }

    private static int part(String name, int limit) throws Exception {
        int lines = count(new File(Suites.root, name));
        Suites.check(lines <= limit, name + "/ has " + lines + " lines, the limit is " + limit);
        return lines;
    }

    private static int count(File dir) throws Exception {
        int lines = 0;
        File[] found = dir.listFiles();
        if (found == null) return 0;
        for (File f : found) {
            if (f.isDirectory()) {
                if (!f.getName().equals("__pycache__")) lines += count(f);
                continue;
            }
            Suites.check(!f.getName().matches(".*\\d+[._]\\d+[._]\\d+.*"), f.getName() + " is not named after a version");
            lines += new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1).split("\n", -1).length - 1;
        }
        return lines;
    }
}
