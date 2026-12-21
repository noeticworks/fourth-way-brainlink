package gr.fourthway.brainlink2;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The suite "recorder", as far as the phone shell can be run without a phone: the texts in both
 * languages, and the stand-in headset of the test build through the real link, recorder and thread.
 */
final class ShellSuite {
    static void run() throws Exception {
        texts();
        skins();
        pill();
        standin();
    }

    /** The first app's check of its skins (its ThemeCheck), on the copy of its Theme. The Android side that reads the skin does not run on the PC. */
    private static void skins() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        int light = 0, dark = 0;
        StringBuilder off = new StringBuilder();
        for (Theme.Skin s : Theme.SKINS) {
            if (s.id == null || s.id.isEmpty() || !ids.add(s.id)) off.append(s.id).append(": id; ");
            if (s.nameEl.isEmpty() || s.nameEn.isEmpty() || s.subEl.isEmpty() || s.subEn.isEmpty()) off.append(s.id).append(": a name is missing; ");
            double page = Theme.relativeLuminance(s.bg);
            if (s.isLight) light++; else dark++;
            if (s.isLight ? page < 0.70 : page > 0.04) off.append(s.id).append(": page brightness ").append(page).append("; ");
            if ("ember".equals(s.id) && page != 0.0) off.append("ember: its page is not pure black; ");
            if (Theme.contrastRatio(s.text, s.bg) < 7.0) off.append(s.id).append(": text on the page; ");
            if (Theme.contrastRatio(s.text, s.surface) < 7.0) off.append(s.id).append(": text on a card; ");
            if (Theme.contrastRatio(s.onAccent, s.gold) < 4.5) off.append(s.id).append(": text on the main button; ");
            // The contrast is worked out from the colour alone: a see-through text or ground would pass it and not be read.
            for (int solid : new int[]{s.text, s.muted, s.dim, s.onAccent, s.gold, s.bg, s.surface}) if (solid >>> 24 != 0xff) off.append(s.id).append(": a see-through colour; ");
            Theme.applyById(s.id);
            if (Theme.current() != s) off.append(s.id).append(": not applied by its id; ");
        }
        Suites.check(Theme.SKINS.length == 6 && light >= 2 && dark >= 4 && off.length() == 0,
            "six skins, each with its names in both languages, text contrast 7 or more on page and card, 4.5 or more on the main button: " + off);
        // The measure itself, on pairs whose answer is known.
        Suites.check(Math.abs(Theme.contrastRatio(0xff000000, 0xffffffff) - 21.0) < 1e-9 && Math.abs(Theme.contrastRatio(0xffffffff, 0xff000000) - 21.0) < 1e-9
            && Theme.contrastRatio(0xff808080, 0xff808080) == 1.0 && Theme.relativeLuminance(0xff000000) == 0.0 && Math.abs(Theme.relativeLuminance(0xffffffff) - 1.0) < 1e-9
            && Math.abs(Theme.contrastRatio(0xff777777, 0xffffffff) - 4.478) < 0.001,
            "contrast is 21 between black and white, 1 between a colour and itself, 4.48 for grey #777 on white: " + Theme.contrastRatio(0xff777777, 0xffffffff));
        Suites.check(Theme.withAlpha(0xff123456, 128) == 0x80123456 && Theme.withAlpha(0x00123456, 255) == 0xff123456
            && Theme.withAlpha(0xff123456, 300) == 0xff123456 && Theme.withAlpha(0xff123456, -5) == 0x00123456,
            "a colour takes the opacity it is given and keeps its own red, green and blue; an opacity outside 0 to 255 is the nearest end");
        boolean before = Texts.greek;
        Texts.greek = true;
        boolean el = Theme.OBSIDIAN.name().equals(Theme.OBSIDIAN.nameEl) && Theme.OBSIDIAN.subtitle().equals(Theme.OBSIDIAN.subEl);
        Texts.greek = false;
        boolean en = Theme.OBSIDIAN.name().equals(Theme.OBSIDIAN.nameEn) && Theme.OBSIDIAN.subtitle().equals(Theme.OBSIDIAN.subEn);
        Texts.greek = before;
        Theme.applyById("no such skin");
        Suites.check(el && en && Theme.current() == Theme.OBSIDIAN, "a skin's name follows the app's language, and an unknown skin is the default one");
    }

    /** The header's pill: its words for each state of the link, and what its dot tells. The Android side only gives each answer its colour. */
    private static void pill() {
        boolean before = Texts.greek;
        Texts.greek = false;
        short[] four = {1, 2, 3, 4};
        Recorder.Snapshot s = new Recorder.Snapshot();
        boolean off = Texts.pill(s).equals("Offline") && Texts.lamp(s) == Texts.Lamp.OFF;
        s.poorSignal = 0;   // values left from a link that was up light nothing
        s.wave = four;
        StringBuilder way = new StringBuilder();
        for (Link.State state : new Link.State[]{Link.State.SCANNING, Link.State.CONNECTING, Link.State.RECONNECTING}) {
            s.link = state;
            way.append(Texts.pill(s)).append(Texts.lamp(s) == Texts.Lamp.ON_THE_WAY ? "|" : "!");
        }
        Suites.check(off && way.toString().equals("Searching…|Connecting…|Reconnecting…|"),
            "the pill says whether the headset is looked for, connected to or reconnected to, and its dot shows it is on the way: " + way);

        s.link = Link.State.STREAMING;
        boolean good = Texts.lamp(s) == Texts.Lamp.GOOD && Texts.pill(s).equals("Connected");
        s.batteryPct = 80;
        boolean battery = Texts.pill(s).equals("Linked · 80%");
        s.wave = new short[0];
        boolean empty = Texts.lamp(s) == Texts.Lamp.UNKNOWN;
        s.wave = null;
        boolean none = Texts.lamp(s) == Texts.Lamp.UNKNOWN;
        s.wave = four;
        s.poorSignal = -1;
        boolean unknown = Texts.lamp(s) == Texts.Lamp.UNKNOWN;
        s.poorSignal = 37;
        boolean poor = Texts.lamp(s) == Texts.Lamp.POOR;
        Suites.check(good && battery && empty && none && unknown && poor,
            "with the link up the dot is green only for good contact with samples coming: good contact without samples, or no contact value, is not a signal");

        // A day recording shows the contact, and a signal that is lost.
        s.phase = Recorder.Phase.RECORDING;
        s.day = true;
        s.poorSignal = 0;
        boolean dayGood = Texts.lamp(s) == Texts.Lamp.GOOD;
        s.wave = new short[0];
        s.signalLost = true;
        boolean lostNoSamples = Texts.lamp(s) == Texts.Lamp.POOR;
        s.wave = four;
        boolean lost = Texts.lamp(s) == Texts.Lamp.POOR;
        Suites.check(dayGood && lostNoSamples && lost, "in a day recording the dot is green for good contact, and warns when the signal is lost, with samples or without");

        // A sitting is blind, its reference too: whatever the contact, and with samples or without, neither the dot nor the words show it.
        s.day = false;
        s.signalLost = false;
        StringBuilder blind = new StringBuilder();
        Recorder.Phase[] busy = {Recorder.Phase.REFERENCE, Recorder.Phase.RECORDING, Recorder.Phase.CLOSING};
        short[][] waves = {four, new short[0], null};
        for (Recorder.Phase phase : busy) {
            for (short[] wave : waves) {
                for (int contact = -1; contact <= 200; contact++) {
                    s.phase = phase;
                    s.wave = wave;
                    s.poorSignal = contact;
                    boolean ok = Texts.lamp(s) == Texts.Lamp.UNKNOWN && Texts.pill(s).equals("Linked · 80%");
                    if (!ok && blind.length() < 200) blind.append(phase).append(' ').append(contact).append(' ').append(Texts.pill(s)).append("; ");
                }
            }
        }
        Suites.check(blind.length() == 0, "in a sitting and its reference neither the dot nor the words show the contact, for every value from none to 200, with samples or without: " + blind);

        // A lost signal is the one thing the dot tells in a sitting, as the Record screen does: in every phase, whatever the contact value
        // and the samples, with the link up or being looked for again, and not before. In a day recording it warns the same way.
        StringBuilder lostIn = new StringBuilder();
        Link.State[] states = {Link.State.STREAMING, Link.State.RECONNECTING, Link.State.SCANNING, Link.State.CONNECTING};
        String[] says = {"Linked · 80%", "Reconnecting…", "Searching…", "Connecting…"};
        for (boolean day : new boolean[]{false, true}) {
            for (Recorder.Phase phase : busy) {
                for (int i = 0; i < states.length; i++) {
                    for (short[] wave : waves) {
                        for (int contact : new int[]{-1, 0, 37, 200}) {
                            s.day = day;
                            s.phase = phase;
                            s.link = states[i];
                            s.wave = wave;
                            s.poorSignal = contact;
                            s.signalLost = false;
                            Texts.Lamp before8 = Texts.lamp(s);
                            s.signalLost = true;
                            boolean ok = Texts.lamp(s) == Texts.Lamp.POOR && Texts.pill(s).equals(says[i])
                                && (i > 0 ? before8 == Texts.Lamp.ON_THE_WAY : day || before8 == Texts.Lamp.UNKNOWN);
                            if (!ok && lostIn.length() < 200) lostIn.append(day ? "day " : "sitting ").append(phase).append(' ').append(states[i]).append(' ').append(contact).append("; ");
                        }
                    }
                }
            }
        }
        s.link = Link.State.OFF;   // he disconnected it himself: off is off
        Suites.check(lostIn.length() == 0 && Texts.lamp(s) == Texts.Lamp.OFF && Texts.pill(s).equals("Offline"),
            "the dot warns when the signal is lost, in every phase, for every contact value, with the link up or being looked for again, and not before; the words stay the link's: " + lostIn);
        Texts.greek = before;
    }

    private static void texts() throws Exception {
        int seen = 0, empty = 0;
        for (Field f : Texts.class.getDeclaredFields()) {
            Object value = f.get(null);
            Texts.T[] all = value instanceof Texts.T ? new Texts.T[]{(Texts.T) value} : value instanceof Texts.T[] ? (Texts.T[]) value : new Texts.T[0];
            for (Texts.T t : all) {
                seen++;
                if (t.el.trim().isEmpty() || t.en.trim().isEmpty()) empty++;
            }
        }
        Suites.check(seen > 100 && empty == 0, "every text of the app has its Greek and its English: " + seen + " texts, " + empty + " empty");
        Suites.check(Texts.ACTIVITY_IDS.length == Texts.ACTIVITIES.length && Texts.STATE_KEYS.length == Texts.STATES.length
            && Texts.NUMBER_KEYS.length == Texts.NUMBERS.length && Texts.NUMBERS.length == Texts.MEANINGS.length
            && Texts.NUMBER_UNITS.length == Texts.NUMBERS.length && Texts.BAND_KEYS.length == Texts.BAND_NAMES.length
            && Texts.MONTHS.el.split(" ").length == 12 && Texts.MONTHS.en.split(" ").length == 12, "every key has its name, and every number its meaning");

        // The English names and meanings are the plan's (README, section 5), word for word, as on the PC's page.
        String readme = Suites.text(new File(Suites.root, "README.md"));
        if (readme.contains("## 5.") && readme.contains("## 6.")) {
            List<String> plan = new ArrayList<>();
            for (String line : readme.split("## 5[.]")[1].split("## 6[.]")[0].split("\n")) {
                if (line.startsWith("| ") && !line.contains("---")) plan.add(line.split("[|]")[1].trim() + "|" + line.split("[|]")[2].trim());
            }
            List<String> ours = new ArrayList<>();
            for (int i = 0; i < Texts.MEANINGS.length; i++) ours.add(Texts.NUMBERS[i].en + "|" + Texts.MEANINGS[i].en);
            ours.add(Texts.BANDS.en + "|" + Texts.BANDS_MEANING.en);
            Suites.check(plan.size() == 11 && plan.subList(1, 11).equals(ours), "each number's English name and meaning are the plan's words");
        }

        // Each name stands over its own value: the pairs are written out here a second time.
        StringBuilder named = new StringBuilder();
        for (int i = 0; i < Texts.NUMBERS.length; i++) named.append(Texts.NUMBERS[i].en).append('=').append(Texts.NUMBER_KEYS[i]).append(Texts.NUMBER_UNITS[i]).append(';');
        for (int i = 0; i < Texts.BAND_NAMES.length; i++) named.append(Texts.BAND_NAMES[i].en).append('=').append(Texts.BAND_KEYS[i]).append(';');
        for (int i = 0; i < Texts.STATES.length; i++) named.append(Texts.STATES[i].en).append('=').append(Texts.STATE_KEYS[i]).append(';');
        Suites.check(named.toString().equals("Contact=contactPercent%;Captured=capturedPercent%;Clean=cleanPercent%;Noise=noisyPercent%;Steady=settledPercent%;"
            + "Change=activePercent%;Drowsy signs=drowsyPercent%;Alpha/theta=medianAlphaTheta;IAF=medianIafHz Hz;"
            + "Theta=meanDThetaDb;Low alpha=meanDLowAlphaDb;High alpha=meanDHighAlphaDb;Low beta=meanDLowBetaDb;High beta=meanDHighBetaDb;"
            + "Steady=settled_steady;Change=active_shift;Drowsy signs=drowsy_risk;Noise=noisy;Too little data=spectrum_unavailable;No signal=no_signal;"),
            "each name stands over its own number, band or state, with its unit");

        // A recording keeps an activity's English name; the screen shows it in its own language.
        boolean before = Texts.greek;
        Texts.greek = true;
        boolean el = Texts.activity("Reading").equals("Διάβασμα") && Texts.activity("Gardening").equals("Gardening");
        Texts.greek = false;
        Suites.check(el && Texts.activity("Reading").equals("Reading"), "an activity is shown by its name in the language of the screen");
        Texts.greek = before;

        // The keys are those of a real summary, and its states are among the named ones.
        File sample = Suites.recording("20261204-144409-ee7fd358");
        File dir = java.nio.file.Files.createTempDirectory("fw2-shell-").toFile();
        Map<String, Object> summary;
        try {
            if (!sample.isFile()) sample = RecorderSuite.synthetic(dir, "phases", 150, true);
            summary = Json.object(Cli.read(sample).toJson());
        } finally {
            for (File f : dir.listFiles()) java.nio.file.Files.delete(f.toPath());
            java.nio.file.Files.delete(dir.toPath());
        }
        int missing = 0;
        for (String key : Texts.NUMBER_KEYS) if (!summary.containsKey(key)) missing++;
        for (String key : Texts.BAND_KEYS) if (!summary.containsKey(key)) missing++;
        List<String> states = java.util.Arrays.asList(Texts.STATE_KEYS);
        int phases = 0;
        for (Object phase : (List<?>) summary.get("phases")) {
            phases++;
            if (!states.contains(((Map<?, ?>) phase).get("state"))) missing++;
        }
        Suites.check(missing == 0 && phases > 3, "the numbers, bands and states the screens name are those of a real summary: " + missing + " not found");

        boolean was = Texts.greek;
        try {
            Texts.greek = true;
            String greek = Texts.START + "|" + Texts.when("20261204-144409-ee7fd358");
            Texts.greek = false;
            Suites.check(greek.equals("Έναρξη|4 Δεκ 2026, 14:44") && (Texts.START + "|" + Texts.when("20261204-144409-ee7fd358")).equals("Start|4 Dec 2026, 14:44"),
                "a text and a date follow the chosen language: " + greek);
        } finally {
            Texts.greek = was;
        }
        Suites.check(Texts.when("notes").equals("notes") && Texts.when("20261304-144409-x").equals("20261304-144409-x"), "a name without a date is shown as it is");
        Suites.check(Texts.number(12.5, "%", false).equals("12.5%") && Texts.number(100L, "%", false).equals("100%") && Texts.number(null, "%", false).equals("–")
            && Texts.number(1.23456, " dB", true).equals("+1.2346 dB") && Texts.number(-0.75, " dB", true).equals("-0.75 dB")
            && Texts.number(-0.00001, " dB", true).equals("0 dB") && Texts.number(0.0, "", true).equals("0"),
            "a number reads as on the PC's page: four decimals at most, a dash for none, a plus sign only where asked");
        Suites.check(Texts.clock(0L).equals("0:00") && Texts.clock(59_999L).equals("0:59") && Texts.clock(754_000L).equals("12:34")
            && Texts.clock(3_600_000L).equals("1:00:00") && Texts.clock(7_384_000L).equals("2:03:04"), "a length reads as minutes and seconds, with hours when there are any");
    }

    /** The test build's headset, at its real pace: about two and a half seconds of a day recording. */
    private static void standin() throws Exception {
        final RecordingThread.Clock clock = () -> System.nanoTime() / 1_000_000L;
        final AtomicInteger alerts = new AtomicInteger(), bells = new AtomicInteger();
        Recorder.Platform platform = new Recorder.Platform() {
            @Override public long wallMs() { return 1_796_400_000_000L; }
            @Override public String id() { return "5ad10000-0000-4000-8000-000000000000"; }
            @Override public String version() { return "test"; }
            @Override public void alert(boolean research) { alerts.incrementAndGet(); }
            @Override public void bell(boolean strike) { bells.incrementAndGet(); }
            @Override public boolean bellOn() { return true; }
            @Override public void changed() { }
            @Override public long seed() { return 1L; }
            @Override public String cue(Recorder.Cue cue) { return null; }
        };
        final Standin radio = new Standin(clock);
        final Link link = new Link(radio);
        final Recorder recorder = new Recorder(LiveSuite.temp(), link, platform, clock.now());
        RecordingThread thread = new RecordingThread(clock, link, recorder);
        radio.attach(link, thread);
        thread.start();
        thread.post(() -> {
            link.connect(clock.now());
            Recorder.Config day = new Recorder.Config();
            day.day = true;
            recorder.start(day, clock.now());
        });
        Thread.sleep(2600L);
        Recorder.Snapshot live = recorder.snapshot();
        int low = 0, high = 0;
        for (int k = 0; live.wave != null && k < live.wave.length; k++) {
            low = Math.min(low, live.wave[k]);
            high = Math.max(high, live.wave[k]);
        }
        Suites.check(live.link == Link.State.STREAMING && live.phase == Recorder.Phase.RECORDING && live.poorSignal == 0
            && live.wave != null && live.wave.length > 400 && live.batteryPct == -1 && low < -40 && high > 40,
            "the stand-in headset connects and streams a signal that swings, with good contact: " + live.link + ", contact " + live.poorSignal + ", from " + low + " to " + high);
        thread.post(() -> {
            recorder.stop("participant", clock.now());
            link.disconnect(clock.now());
        });
        thread.quit();
        File file = recorder.snapshot().file;
        List<Map<String, Object>> rows = LiveSuite.records(file, "eeg_window");
        Map<String, Object> end = LiveSuite.records(file, "end").get(0);
        long counted = LiveSuite.sum(rows, "raw_count"), expected = Json.lng(end, "@", 0L) * 512L / 1000L;
        Suites.check(Recording.hasEnd(file) && rows.size() >= 2 && Json.bool(end, "raw_complete", false) && Recording.waveFile(file).length() == counted * 2L
            && Math.abs(counted - expected) <= expected / 5 && LiveSuite.column(rows, "poor_signal").contains("0"),
            "its recording is whole, at about 512 samples a second: " + counted + " samples where the clock gives " + expected);
        Summary summary = Cli.read(file);
        Suites.check(summary.complete && Json.str(Json.object(summary.toJson()), "category", "").equals("day_monitor") && alerts.get() == 0 && bells.get() == 0
            && link.state() == Link.State.OFF, "the engine reads it as a complete day recording, with no alert and no bell");
        Thread.sleep(80L);
        int pumps = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("fw2-standin") && t.isAlive()) pumps++;
        Suites.check(pumps == 0, "after the disconnect the stand-in sends nothing more: " + pumps + " still sending");
    }
}
