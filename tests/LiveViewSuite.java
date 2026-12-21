package gr.fourthway.brainlink2;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** SignalPane 315-452 and SignalState 1007-1134. Only made-up packets, on the same link and clock as the recorder suite. */
final class LiveViewSuite {
    static void run() throws Exception {
        File root = Files.createTempDirectory(new File(Suites.root, "build").toPath(), "live-view-").toFile();
        boolean greek = Texts.greek;
        try {
            Texts.greek = false;
            history(root);
            historyWithoutSignal(root);
            stream(root);
            stalledTrace();
            thresholds();
            disconnect();
            blind(Files.createDirectory(root.toPath().resolve("banners")).toFile());
            reconnect(Files.createDirectory(root.toPath().resolve("reconnect")).toFile());
            gap(root);
            File a = record(Files.createDirectory(root.toPath().resolve("without")).toFile(), false, false);
            File b = record(Files.createDirectory(root.toPath().resolve("with")).toFile(), true, false);
            Suites.check(same(a, b), "attaching and reading Live preserves every JSONL byte, including times");
            Suites.check(same(Recording.waveFile(a), Recording.waveFile(b)), "attaching and reading Live preserves every raw16 byte");
        } finally {
            Texts.greek = greek;
            remove(root);
        }
    }

    private static void disconnect() {
        Recorder.Snapshot s = new Recorder.Snapshot();
        s.phase = Recorder.Phase.IDLE;
        Suites.check(Live.canDisconnect(null), "no recording snapshot permits disconnect");
        Suites.check(Live.canDisconnect(s), "idle permits disconnect");
        for (Recorder.Phase phase : new Recorder.Phase[]{Recorder.Phase.REFERENCE, Recorder.Phase.RECORDING, Recorder.Phase.CLOSING}) {
            s.phase = phase;
            Suites.check(!Live.canDisconnect(s), "the Live tab protects the headset link during " + phase);
        }
    }

    private static void stalledTrace() {
        Live live = new Live();
        live.link(Link.State.STREAMING,0);
        for (int n = 1; n <= 3; n++) {
            SecondStats.Second second = new SecondStats.Second();
            second.durationMs = 1000; second.poorSignal = 0;
            for (int i = 0; i < 512; i++) live.raw(17);
            second.atMs = n * 1000L; second.rawCount = 512;
            live.closed(second);
            short[] trace = live.wave();
            Suites.check(trace.length == 256 && trace[0] == 17 && trace[255] == 17, "fresh flat samples remain live");
        }
        SecondStats.Second quiet = new SecondStats.Second();
        quiet.atMs = 4000; quiet.durationMs = 1000; quiet.poorSignal = 0;
        live.closed(quiet);
        Suites.check(live.wave().length == 0,"a closed empty second with good contact expires the trace");
        short[] resumed = {17,17,17,17};
        for (short sample : resumed) live.raw(sample);
        Suites.check(Arrays.equals(live.wave(),resumed), "only post-gap samples appear when the stream resumes");
    }

    private static boolean same(File a, File b) throws Exception {
        return Arrays.equals(Files.readAllBytes(a.toPath()), Files.readAllBytes(b.toPath()));
    }

    private static void remove(File f) throws Exception {
        if (f.isDirectory()) for (File child : f.listFiles()) remove(child);
        Files.delete(f.toPath());
    }

    private static void history(File dir) throws Exception {
        File file = record(dir, false, true);
        Summary report = Summary.of(file);
        // 30 good-contact seconds x 512 samples: 30/30 = 100% waveform. The first 10 s are the
        // stand-in rhythm. In the remaining two 10 s windows every slice swings 6000 (>2400).
        // Only the first window's 10 s pass: 10 / 30 = 33.3% clean analyzed.
        Suites.check(Summary.waveformPercent(file) == 100 && Summary.waveformPercent(Recording.read(file).rows) == 100,
            "History counts all thirty captured seconds");
        Suites.check(report.hasRawWaveform && report.cleanPercent == 33.3, "clean analyzed counts ten seconds out of thirty");
        String keys = "title category eyes posture dayState baselineTask baselineMode deviceKind durationMs wallUnixMs baselineSource baselineUsed "
            + "baselineOtherConditions baselineRetrospective baselineAgeMs contactPercent capturedPercent analyzedCleanPercent contactMs capturedMs "
            + "analyzedCleanMs analyzedIntervalMs qualifying2sSpectra complete truncatedOrMalformed malformedLineNumber completenessIssue "
            + "hasMotionMeasurement hasEmgMeasurement hasPitchMeasurement hasRawWaveform signalPercent cleanPercent noisyPercent unavailablePercent "
            + "settledPercent activePercent drowsyPercent settledMs activeMs longestSettledMs drowsyMs drowsyWindows unavailableMs medianIafHz "
            + "medianAlphaTheta medianBetaAlpha medianEntropy medianAperiodicSlope meanThetaShare meanLowAlphaShare meanHighAlphaShare meanLowBetaShare "
            + "meanHighBetaShare meanLowGammaShare meanDeltaShare meanAttention meanMeditation meanAp meanDAlphaDb meanDLowAlphaDb meanDHighAlphaDb "
            + "meanDThetaDb meanDBetaDb meanDLowBetaDb meanDHighBetaDb meanDSlope meanSpectralJump meanEmgRatio meanHeadMotion meanSlowEvents10s "
            + "windows phases activitySummaries catches activities windowSizeMs";
        Set<String> frozen = new HashSet<>(Arrays.asList(keys.split(" ")));
        Suites.check(Json.object(report.toJson()).keySet().equals(frozen), "the phone-only History value leaves every public summary key intact");
    }

    private static void historyWithoutSignal(File dir) throws Exception {
        File f = InsightsSuite.file(dir,"no-contact","sitting","x",false,"",25,"participant");
        boolean greek = Texts.greek;
        try {
            Texts.greek = true;
            Map<String,Object> row = History.card(History.Session.read(f,false));
            Suites.check("Κυματομορφή 0%".equals(History.waveformLabel(row)), "an existing waveform can have zero clean rows");
            Files.delete(Recording.waveFile(f).toPath());
            row = History.card(History.Session.read(f,false));
            Suites.check(Json.integer(row,"waveformPercent",-1) == 0 && "Χωρίς σήμα".equals(History.waveformLabel(row)), "no waveform file shows no signal");
            Texts.greek = false;
            Suites.check("No signal".equals(History.waveformLabel(row)), "English no-signal History card");
        } finally { Texts.greek = greek; }
    }

    private static File record(File dir, boolean observe, boolean noisy) throws Exception {
        LiveSuite.Rig r = new LiveSuite.Rig(dir, 0);
        Live live = new Live();
        if (observe) r.recorder.observe(live);
        r.connect();
        Recorder.Config day = Practice.day(0, 0);
        r.recorder.start(day, r.now);
        for (int i = 0; i < 30; i++) {
            r.advance(i * 1000L + 500);
            r.packet(packet(i, noisy && i >= 10));
            r.advance((i + 1L) * 1000);
            if (observe) live.read(false);
        }
        r.recorder.stop("participant", r.now);
        return r.recorder.snapshot().file;
    }

    private static byte[] packet(int second, boolean noisy) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < 512; i++) {
            byte[] raw = Standin.sample(second * 512L + i);
            if (noisy) {
                int v = i % 2 == 0 ? -3000 : 3000;
                raw[5] = (byte) (v >> 8);
                raw[6] = (byte) v;
                raw[7] = (byte) ~(0x82 + raw[5] + raw[6]);
            }
            out.write(raw);
        }
        out.write(Standin.SUMMARY);
        out.write(new byte[]{6, 67, 7, 81, 8, 0x10, 0, 1, 35, 0, 0, 0, 0, 0});
        int[] angles = {3, 0, 12, 0, 1 + second, 0, 5};   // yaw, pitch, roll on the wire
        int crc = Frames.crc16Xmodem(angles, angles.length);
        out.write(new byte[]{(byte) 0xAA, (byte) 0xAA, 7});
        for (int v : angles) out.write(v);
        out.write(crc >>> 8);
        out.write(crc);
        return out.toByteArray();
    }

    private static void stream(File dir) throws Exception {
        LiveSuite.Rig r = new LiveSuite.Rig(dir, 0);
        Live live = new Live();
        r.recorder.observe(live);
        r.connect();
        LiveWindow empty = live.read(true);
        Suites.check(empty.second.poorSignal == -1 && empty.rateHz == 0 && empty.clarity == LiveWindow.Clarity.WAITING
            && "Waiting…".equals(Texts.liveContact(true, -1)), "connected before any samples: waiting, zero rate and no clarity");
        double[] raw = new double[5120];
        SecondStats direct = new SecondStats();
        SecondStats.Second expected = null;
        for (int sec = 0; sec < 10; sec++) {
            long received = sec * 1000L + 500;
            r.advance(received);
            r.packet(packet(sec, false));
            for (int i = 0; i < 512; i++) {
                byte[] sample = Standin.sample(sec * 512L + i);
                short v = (short) ((sample[5] << 8) | (sample[6] & 255));
                raw[sec * 512 + i] = v;
                direct.raw(v);
            }
            Frames.Summary chip = new Frames.Summary();
            chip.poorSignal = 0; chip.attention = 50; chip.meditation = 50; chip.ap = 67; chip.grind = 0; chip.batteryCapacity = 81;
            chip.bands = new int[8];
            for (int i = 0; i < 8; i++) chip.bands[i] = (41 + 3 * i) * 256;
            direct.summary(received, chip);
            direct.gravity(received, 1 + sec, 12, 5);
            if (sec == 0) {
                short[] wave = live.wave();
                Suites.check(wave.length == 256 && wave[255] == raw[511], "85 ms wave tick can read new samples before the first second closes");
            }
            r.advance((sec + 1L) * 1000);
            expected = direct.close(r.now, 1000, true);
            if (sec == 0) {
                LiveWindow first = live.read(true);
                Suites.check(!first.spectrum.valid && first.bands == null && first.fft == null && Double.isNaN(first.eyes10s)
                    && first.alphaTheta == expected.alphaThetaRatio && first.betaAlpha == expected.betaAlphaRatio,
                    "one second: chip ratios available, raw bands, FFT, peak and eyes wait");
            }
            if (sec == 1) Suites.check(live.read(true).spectrum.valid, "two contiguous seconds already give a spectrum");
        }
        LiveWindow got = live.read(true);
        Spectrum sp = Spectrum.of(Collections.singletonList(raw));
        Suites.check(Json.write(got.second.row()).equals(Json.write(expected.row())),
            "contact, angles, motion, EMG, jaw, chip gauges, battery and bands equal SecondStats on the same samples");
        Suites.check(got.rateHz == 512 && got.eyes10s == 0 && got.clarity == LiveWindow.Clarity.CLEAN,
            "512 samples per second, no deflections in ten seconds and clean signal");
        Suites.check(got.alphaTheta == sp.alphaTheta && got.betaAlpha == sp.betaAlpha && got.spectrum.iafHz == sp.iafHz
            && sp.iafHz == 10 && got.spectrum.aperiodicSlope == sp.aperiodicSlope && got.spectrum.emgRatio == sp.emgRatio
            && got.spectrum.spectralEntropy == sp.spectralEntropy, "raw ratios, 10 Hz peak, tilt, muscle and entropy equal Spectrum.of");
        Suites.check(Arrays.equals(got.bands, new double[]{sp.deltaShare, sp.rhythmTheta, sp.rhythmLowAlpha, sp.rhythmHighAlpha,
            sp.rhythmLowBeta, sp.rhythmHighBeta, sp.rhythmLowGamma, Math.min(1, sp.emgRatio)}), "eight 512 Hz bars in LiveSpectrumView order");
        Suites.check(Arrays.equals(got.second.bands, expected.bands), "all eight TGAM chip powers in device order");
        fftBins(raw, got.fft);
        Recorder.Snapshot state = r.recorder.snapshot();
        Suites.check(state.rawFrames == 5120 && state.summaryFrames == 10 && state.gravityFrames == 10, "footer counts come from the decoder");
        LiveWindow blind = live.read(false);
        Suites.check(blind.rateHz == 512 && blind.second.poorSignal == 0 && !blind.spectrum.valid, "blind refresh reads link health without computing a spectrum");
        for (int sec = 10; sec < 20; sec++) {  // off the Live tab: the first ten seconds must age out
            r.advance(sec * 1000L + 500);
            r.packet(packet(sec, true));
            r.advance((sec + 1L) * 1000);
        }
        LiveWindow noisy = live.read(true);
        Suites.check(!noisy.spectrum.valid && noisy.spectrum.totalSubwindows == 9 && noisy.clarity == LiveWindow.Clarity.NOISY,
            "returning shows just the latest ten seconds; none of the earlier good slices survive");
        Suites.check(live.read(true) == noisy, "repeated refreshes in one second reuse the same spectrum");
        r.link.lost(r.attempt, r.now);
        LiveWindow gone = live.read(true);
        Suites.check(live.wave().length == 0 && gone.second.poorSignal < 0 && gone.second.bands == null && !gone.second.hasGravity
            && gone.second.attention < 0 && gone.second.meditation < 0 && gone.second.ap < 0 && gone.second.batteryPct < 0
            && !gone.spectrum.valid && Double.isNaN(gone.eyes10s) && Double.isNaN(gone.alphaTheta)
            && "Offline".equals(Texts.liveContact(false, 0)) && "—".equals(Texts.liveNumber(gone.spectrum.iafHz, "%.1f Hz")),
            "link drop clears every family of readings and restores the first app's words and dashes");
        r.connect();
        r.advance(r.now + 1000);
        LiveWindow next = live.read(true);
        Suites.check(next.second.poorSignal == -1 && next.second.ap == -1 && next.second.bands == null && !next.second.hasGravity
            && !next.spectrum.valid && live.wave().length == 0, "reconnecting with no new data cannot bring back the old connection");
    }

    // WindowFeatures: the two half-Hz bins in [Hz-.5, Hz+.5) averaged, relative to mean 4-45 Hz power.
    private static void fftBins(double[] samples, float[] actual) {
        double[] sum = new double[513], powers = new double[513], hann = Spectrum.hann();
        for (int start = 0; start <= samples.length - 1024; start += 512) {
            Spectrum.power(samples, start, hann, new double[1024], new double[1024], powers);
            for (int k = 0; k < sum.length; k++) sum[k] += powers[k];
        }
        double rhythm = 0;
        for (int k = 8; k <= 90; k++) rhythm += sum[k];
        Suites.check(actual != null && actual.length == 45, "one FFT value at each whole Hz from 1 to 45");
        for (int hz = 1; actual != null && hz <= 45; hz++) {
            double relative = (sum[2 * hz - 1] + sum[2 * hz]) / 2 / (rhythm / 41);
            double db = Math.max(-20, Math.min(20, 10 * Math.log10(Math.max(0.0001, relative))));
            Suites.check(Math.abs(actual[hz - 1] - db) < 0.0001, "FFT bin " + hz + " Hz");
        }
    }

    private static void blind(File dir) {
        LiveSuite.Rig r = new LiveSuite.Rig(dir, 0);
        r.connect();
        Suites.check(Live.backTab(r.recorder.snapshot()) == -1, "idle has no blind banner");
        Recorder.Config c = new Practice().config(false);
        r.recorder.start(c, r.now);
        Suites.check(Live.backTab(r.recorder.snapshot()) == 3, "the reference stays blind");
        r.recorder.skipReference(r.recorder.snapshot().session, r.now);
        Suites.check(Live.backTab(r.recorder.snapshot()) == 3, "a sitting's banner returns to Practice");
        r.recorder.stop("participant", r.now);
        r.recorder.start(Practice.day(0, 0), r.now);
        Suites.check(Live.backTab(r.recorder.snapshot()) == 2, "a day banner returns to Day");
        r.recorder.stop("participant", r.now);
        c = new Recorder.Config();
        c.research = "B";
        r.recorder.start(c, r.now);
        Suites.check(Live.backTab(r.recorder.snapshot()) == 3, "Research returns to Practice");
        r.recorder.stop("participant", r.now);
    }

    private static void reconnect(File dir) throws Exception {
        LiveSuite.Rig r = new LiveSuite.Rig(dir, 0);
        Live live = new Live();
        r.recorder.observe(live);
        r.connect();
        r.recorder.start(Practice.day(0, 0), r.now);
        r.advance(500);
        r.packet(packet(0, false));
        r.link.lost(r.attempt, r.now);   // active recorder keeps looking; its chip readings have not expired
        Suites.check(r.link.state() == Link.State.RECONNECTING, "the automatic reconnect path keeps the previous decoder counters");
        r.connect();                     // another connection within the same clock millisecond
        r.advance(2000);
        SecondStats.Second s = live.read(true).second;
        Suites.check(s.poorSignal == -1 && s.bands == null && s.attention == -1 && s.meditation == -1
            && s.ap == -1 && s.grind == -1 && s.batteryPct == -1 && !s.hasGravity && live.wave().length == 0,
            "even an immediate reconnect cannot re-display the last connection's chip, angles or samples");
        r.advance(2500);
        r.packet(packet(1, false));
        r.advance(3000);
        s = live.read(true).second;
        Suites.check(s.poorSignal == 0 && s.ap == 67, "new readings are shown after the reconnect");
        Suites.check(s.hasGravity && s.gravX == 2 && s.headMotion == 0,
            "the first angle on a new connection gives posture; a turn requires two angles from that connection");
        r.packet(Standin.sample(0));   // one last sample, before a second immediate reconnect
        r.link.lost(r.attempt, r.now);
        r.connect();
        r.advance(3500);
        r.packet(new byte[]{(byte) 0xAA, (byte) 0xAA, 4, (byte) 0x80, 2, 3, (byte) 0xE8, (byte) ~(0x82 + 3 + 0xE8)});
        r.advance(4000);
        s = live.read(true).second;
        Suites.check(s.rawCount == 1 && s.emgProxy == 0, "one new sample cannot reveal muscle activity against a sample from the old connection");
        r.recorder.stop("participant", r.now);
        File file = r.recorder.snapshot().file;
        java.util.List<Recording.Row> rows = Recording.read(file).rows;
        Windows.markClean(rows);
        java.util.List<Map<String, Object>> saved = LiveSuite.records(file, "eeg_window");
        Map<String, Object> afterFirst = saved.get(1), afterSecond = saved.get(saved.size() - 1);
        Recording.Row rowAfterFirst = rows.get(1), rowAfterSecond = rows.get(rows.size() - 1);
        Suites.check(Json.integer(afterFirst, "poor_signal", -1) == -1 && !Json.bool(afterFirst, "contact_good", true)
            && !Json.bool(afterFirst, "data_sufficient", true) && !afterFirst.containsKey("bands")
            && !afterFirst.containsKey("gravity") && Json.isNull(afterFirst, "attention")
            && Json.isNull(afterFirst, "meditation") && Json.isNull(afterFirst, "ap") && Json.isNull(afterFirst, "grind")
            && !rowAfterFirst.contactOk && !rowAfterFirst.clean,
            "saved row after fast reconnect clears stale contact and chip sensors until the new connection speaks");
        Suites.check(rowAfterSecond.rawCount == 1 && rowAfterSecond.emgProxy == 0.0 && !rowAfterSecond.contactOk
            && Json.integer(afterSecond, "poor_signal", -1) == -1 && !Json.bool(afterSecond, "contact_good", true)
            && !Json.bool(afterSecond, "data_sufficient", true) && Json.dbl(afterSecond, "emg_proxy", -1) == 0.0,
            "saved row after second fast reconnect has zero cross-connection emgProxy and no stale contact");
    }

    private static void gap(File dir) throws Exception {
        LiveSuite.Rig r = new LiveSuite.Rig(dir, 0);
        Live live = new Live();
        r.recorder.observe(live);
        r.connect();
        for (int sec = 0; sec < 3; sec++) {
            r.advance(sec * 1000L + 500);
            byte[] bytes = packet(sec, false);
            if (sec == 1) {
                int summary = 512 * 8;
                bytes[summary + 4] = (byte) 200;
                bytes[summary + 35] -= (byte) 200;   // update the chip summary checksum
            }
            r.packet(bytes);
            r.advance((sec + 1L) * 1000);
        }
        LiveWindow split = live.read(true);
        Suites.check(!split.spectrum.valid && split.spectrum.totalSubwindows == 0 && split.eyes10s == 0,
            "two clean seconds separated by bad contact count for eyes but never join into a single FFT slice");
    }

    // SignalState 1092-1133, without a saved baseline. Boundaries include the first app's strict inequalities.
    private static void thresholds() {
        SecondStats.Second s = new SecondStats.Second();
        Spectrum sp = new Spectrum();
        sp.valid = true; sp.cleanSubwindowFrac = 1; sp.emgRatio = 0;
        clarity(s, sp, 0, "WAITING");
        s.dataSufficient = true; s.hasGravity = true;
        s.headMotion = 4.19; clarity(s, sp, 0, "CLEAN");
        s.headMotion = 4.21; clarity(s, sp, 0, "MILD");
        s.headMotion = 6.59; clarity(s, sp, 0, "MILD");
        s.headMotion = 6.61; clarity(s, sp, 0, "NOISY");
        s.headMotion = 0; s.blinks = 2; clarity(s, sp, 0, "CLEAN");
        s.blinks = 3; clarity(s, sp, 0, "NOISY");
        s.blinks = 0; sp.cleanSubwindowFrac = 0.549; clarity(s, sp, 0, "NOISY");
        sp.cleanSubwindowFrac = 0.55; clarity(s, sp, 0, "MILD");
        sp.cleanSubwindowFrac = 0.799; clarity(s, sp, 0, "MILD");
        sp.cleanSubwindowFrac = 0.8; clarity(s, sp, 0, "CLEAN");
        s.emgProxy = 71.4; clarity(s, sp, 0.22, "CLEAN");
        s.emgProxy = 71.6; clarity(s, sp, 0.22, "MILD");
        s.emgProxy = 81; clarity(s, sp, 0.22, "MILD");
        s.emgProxy = 81.1; clarity(s, sp, 0.22, "NOISY");
        clarity(s, sp, 0.219, "CLEAN");
        s.emgProxy = 0; clarity(s, sp, 0.324, "CLEAN");
        clarity(s, sp, 0.326, "MILD");
        clarity(s, sp, 0.55, "MILD"); clarity(s, sp, 0.551, "NOISY");
        s.grind = 1; clarity(s, sp, 0.22, "NOISY"); clarity(s, sp, 0.21, "CLEAN");
        sp.valid = false; clarity(s, sp, Double.NaN, "NOISY");
        s.grind = 0; clarity(s, sp, Double.NaN, "CLEAN");
        Suites.check(new LiveWindow(s, sp, true, Double.NaN, 0).clarity == LiveWindow.Clarity.NOISY, "a rejected raw spectrum is noisy");
    }

    private static void clarity(SecondStats.Second s, Spectrum sp, double ratio, String want) {
        LiveWindow v = new LiveWindow(s, sp, false, ratio, Double.NaN);
        Suites.check(v.clarity.name().equals(want), "clarity expects " + want + ", got " + v.clarity);
    }
}
