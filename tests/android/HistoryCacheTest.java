package gr.fourthway.brainlink2;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.Map;

/** Exercise the real History screen's disk cache without constructing an Android view. */
public final class HistoryCacheTest {
    public static void main(String[] args) throws Exception {
        File log = new File(args[0], "test.jsonl"), wave = new File(args[0], "test.raw16"), cache = new File(args[0], "test.json");
        Files.write(log.toPath(), new byte[]{1});
        Method stamp = HistoryScreen.class.getDeclaredMethod("fileStamp", File.class);
        Method read = HistoryScreen.class.getDeclaredMethod("readCache", File.class, File.class);
        stamp.setAccessible(true);
        read.setAccessible(true);
        Map<String,Object> card = Json.of("catchCount", 0, "waveformPercent", 100);
        for (String change : new String[]{"legacy", "add", "truncate", "modify", "delete", "log time", "log size"}) {
            if (!change.equals("legacy")) card.put("fileStamp", stamp.invoke(null, log));
            Files.write(cache.toPath(), Json.write(card).getBytes(StandardCharsets.UTF_8));
            if (!change.equals("legacy") && read.invoke(null, cache, log) == null) throw new AssertionError("unchanged card");
            switch (change) {
                case "add": Files.write(wave.toPath(), new byte[10]); break;
                case "truncate": Files.write(wave.toPath(), new byte[2]); break;
                case "modify": Files.setLastModifiedTime(wave.toPath(), FileTime.fromMillis(1000000)); break;
                case "delete": Files.delete(wave.toPath()); break;
                case "log time": Files.setLastModifiedTime(log.toPath(), FileTime.fromMillis(1000000)); break;
                case "log size": Files.write(log.toPath(), new byte[10]); break;
            }
            if (read.invoke(null, cache, log) != null) throw new AssertionError("stale card after " + change);
        }
        System.out.println("History cache PASS (7 cases)");
    }
}
