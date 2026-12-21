package gr.fourthway.brainlink2;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.crypto.*;

final class AiSuite {
    static void run() throws Exception {
        File dir = Files.createTempDirectory(new File(Suites.root, "build").toPath(), "ai-").toFile();
        try {
            rules(); fullLongWindows(dir); credentials(); reports(dir); clearedReview(dir); clearedBaseline(dir);
            payload(dir); headsetFreePrior(dir); duplicatePriors(dir); matchedReport(dir); comparisons(dir); calibration(); http();
        }
        finally { for (File f : dir.listFiles()) Files.delete(f.toPath()); Files.delete(dir.toPath()); }
    }

    static File syntheticLong(File dir, String stem, int seconds) throws Exception {
        File jsonl = new File(dir, stem + ".jsonl"), raw = new File(dir, stem + ".raw16");
        byte[] oneSec = new byte[512 * 2];
        for (int i = 0; i < 512; i++) {
            int v = (int) Math.round(45.0 * Math.sin(2.0 * Math.PI * 10.0 * i / 512.0)
                + 12.0 * Math.sin(2.0 * Math.PI * 6.0 * i / 512.0));
            oneSec[2 * i] = (byte) (v & 0xff);
            oneSec[2 * i + 1] = (byte) ((v >> 8) & 0xff);
        }
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(raw))) {
            for (int sec = 0; sec < seconds; sec++) out.write(oneSec);
        }
        try (BufferedWriter w = Files.newBufferedWriter(jsonl.toPath(), StandardCharsets.UTF_8)) {
            w.write("{\"type\":\"start\",\"elapsed_ms\":0,\"data\":{\"category\":\"sitting\",\"has_raw16\":true,\"wall_unix_ms\":1000000}}\n");
            for (int sec = 0; sec < seconds; sec++) {
                w.write("{\"type\":\"eeg_window\",\"elapsed_ms\":" + ((sec + 1L) * 1000L)
                    + ",\"data\":{\"subscribed\":true,\"poor_signal\":0,\"duration_ms\":1000,\"raw_count\":512,\"raw_offset_samples\":"
                    + (sec * 512L) + ",\"blinks\":0,\"emg_proxy\":12.0,\"gravity\":{\"motion\":0.5,\"pitch_deg\":0.0}}}\n");
            }
            w.write("{\"type\":\"end\",\"elapsed_ms\":" + (seconds * 1000L) + ",\"data\":{\"reason\":\"participant\",\"raw_samples_persisted\":"
                + (seconds * 512L) + ",\"raw_file_bytes\":" + (seconds * 1024L) + ",\"raw_complete\":true,\"partial\":false}}\n");
        }
        return jsonl;
    }

    private static void fullLongWindows(File dir) throws Exception {
        boolean was = Texts.greek;
        try {
            Summary s30 = Summary.of(syntheticLong(dir, "long-16m", 960));
            Suites.check(s30.complete && s30.windowSizeMs == 30_000L
                && s30.analyzedCleanPercent >= 95.0 && s30.cleanPercent >= 95.0,
                "16-minute clean recording analyzes full 30 s windows (>=95%): " + s30.analyzedCleanPercent);
            Summary s60 = Summary.of(syntheticLong(dir, "long-61m", 3660));
            Suites.check(s60.complete && s60.windowSizeMs == 60_000L
                && s60.analyzedCleanPercent >= 95.0 && s60.cleanPercent >= 95.0,
                "61-minute clean recording analyzes full 60 s windows (>=95%): " + s60.analyzedCleanPercent);
            Texts.greek = true;
            String el30 = Json.str(Ai.object(LocalReport.measuredNumbers(s30).get(0)), "value", "");
            String el60 = Json.str(Ai.object(LocalReport.measuredNumbers(s60).get(0)), "value", "");
            Suites.check(el30.contains("Καθαρή ανάλυση ") && !el30.contains("16") && !el30.contains("δειγμ")
                && el60.contains("Καθαρή ανάλυση ") && !el60.contains("16") && !el60.contains("δειγμ"),
                "Greek measuredNumbers omits 16 s sampling cap wording: " + el30);
            Texts.greek = false;
            String en30 = Json.str(Ai.object(LocalReport.measuredNumbers(s30).get(0)), "value", "");
            String en60 = Json.str(Ai.object(LocalReport.measuredNumbers(s60).get(0)), "value", "");
            Suites.check(en30.contains("Clean analyzed ") && !en30.contains("16s") && !en30.contains("sampled")
                && en60.contains("Clean analyzed ") && !en60.contains("16s") && !en60.contains("sampled"),
                "English measuredNumbers omits 16 s sampling cap wording: " + en30);
            Suites.check("Η κυματομορφή μετρά τα δευτερόλεπτα με καλή επαφή και αρκετά δείγματα. Η καθαρή ανάλυση μετρά όλο τον χρόνο σε παράθυρα 10, 30 ή 60 δευτερολέπτων που πέρασαν τους φασματικούς ελέγχους.".equals(Texts.WAVEFORM_VS_ANALYZED.el)
                && "Waveform counts seconds with good contact and enough samples. Clean analyzed measures all time in 10-, 30- or 60-second windows that passed the spectral checks.".equals(Texts.WAVEFORM_VS_ANALYZED.en),
                "WAVEFORM_VS_ANALYZED describes full long-window spectral coverage without 16 s cap");
            Suites.check(Texts.RESEARCH_COUNT_HINT.el.contains("αίσθηση") && Texts.RESEARCH_COUNT_HINT.el.contains("όπως συνήθως")
                && Texts.RESEARCH_COUNT_HINT.en.contains("sensing") && Texts.RESEARCH_COUNT_HINT.en.contains("as usual"),
                "RESEARCH_COUNT_HINT discloses clean windows in both stretches");
        } finally {
            Texts.greek = was;
        }
    }

    private static void rules() {
        for (Texts.T notice : new Texts.T[]{Texts.AI_CONSENT_DISCLOSURE, Texts.AI_CONFIG_PRIVACY})
            Suites.check(notice.el.contains(".raw16") && notice.el.contains("Κάποιες μπορεί να μείνουν")
                && notice.en.contains("session timestamps") && notice.en.contains("may miss some"),
                "both AI notices explain the limits of free-text redaction in each language");
        for (String host : new String[]{"localhost","ip6-localhost","127.254.2.1","192.168.1.10","10.0.0.5","172.16.0.1",
                "172.31.255.1","[::1]","[fd12::1]","[fc01::3]","box.local","srv.lan","host.home.arpa"}) {
            String url = "http://" + host + ":8080/chat";
            Suites.check(Ai.validateEndpointUrl(url) == null && Ai.isPrivateNetworkUrl(url) && !Ai.requiresApiKey(url), "permitted local host " + host);
        }
        Suites.check(Ai.validateEndpointUrl("https://example.com/v1") == null && Ai.requiresApiKey("https://example.com/v1"), "public HTTPS");
        for (String url : new String[]{"http://example.com","http://172.15.0.1","http://172.32.0.1","http://192.169.1.1","http://10.999.1.1",
                "file:///tmp/file","ftp://localhost","http:///x","https://a/b c","https://example.org\n","https://a/\u0001b","http://[fe80::1]"})
            Suites.check(Ai.validateEndpointUrl(url) != null, "reject invalid endpoint");
        Suites.check("https://example.com".equals(Ai.endpointOrigin("HTTPS://ExAmPlE.com:443/chat?q=1"))
            && "http://[::1]:8080".equals(Ai.endpointOrigin("http://[::1]:8080/chat")), "origin contains only normalized scheme/host/port");
        Suites.check(Ai.DEFAULT_PROMPT.contains("bucket_guess") && Ai.DEFAULT_PROMPT.contains("physiology_axis") && Ai.PRESET_MODELS.length == 5, "v5 schema and presets");
    }

    private static void credentials() throws Exception {
        String url = "https://example.com/chat", origin = "https://example.com", key = "sample-SECRET-123";
        Ai.KeySavePlan fail = Ai.planKeySave(url, origin, true, url, key, false, plain -> null);
        Suites.check(!fail.ok && fail.encryptedValue == null && !fail.clearStoredKey, "Keystore failure does not replace existing credentials");
        Ai.KeySavePlan unencrypted = Ai.planKeySave(url,origin,true,url,key,false,value -> value);
        Suites.check(!unencrypted.ok && unencrypted.encryptedValue == null, "an encryptor returning the input cannot persist plaintext");
        Ai.KeySavePlan change = Ai.planKeySave(url, origin, true, "http://localhost:8/chat", "", false, value -> "unused");
        Suites.check(change.ok && change.clearStoredKey && change.keyClearedForOriginChange, "blank new-origin field clears key");
        Ai.KeySavePlan keep = Ai.planKeySave(url, origin, true, origin + ":443/other", "", false, plain -> null);
        Suites.check(keep.ok && !keep.clearStoredKey && origin.equals(keep.boundOrigin), "same-origin path change retains key");
        Suites.check(Ai.resolveKeyForOrigin(key,origin,url).equals(key) && Ai.resolveKeyForOrigin(key,origin,origin+":444").isEmpty()
            && Ai.resolveKeyForOrigin(key,"",url).isEmpty(), "no unbound key and no cross-port credential");
        for (String host : new String[]{"192.168.1.2","server.lan","[fd12::1]","127.0.0.1.local"}) {
            String lan = "http://" + host + "/chat";
            Ai.KeySavePlan blocked = Ai.planKeySave("", "", false, lan, key, false, value -> "encrypted");
            Suites.check(!blocked.ok && Ai.resolveKeyForOrigin(key, Ai.endpointOrigin(lan), lan).isEmpty()
                && Ai.planKeySave("", "", false, lan, "", false, null).ok, "no cleartext LAN credentials for " + host);
        }
        for (String host : new String[]{"localhost","ip6-localhost","[::1]","127.255.0.2"}) {
            String local = "http://" + host;
            Suites.check(Ai.planKeySave("", "", false, local, key, false, value -> "encrypted").ok
                && Ai.resolveKeyForOrigin(key, Ai.endpointOrigin(local), local).equals(key), "loopback auth " + host);
        }
        for (String host : new String[]{"127.0.0.256", "127.0.0.1.local", "localhost.lan", "10.0.0.2", "[fd01::1]"})
            Suites.check(!Ai.isLoopbackHost(host), "not loopback " + host);
        for (int limit : new int[]{65536, 2097152})
            Suites.check(Ai.readAll(new ByteArrayInputStream(new byte[limit]), limit).length() == limit,
                "the response limit itself is accepted");
        KeyGenerator g = KeyGenerator.getInstance("AES"); g.init(256); SecretKey secret = g.generateKey();
        String enc = Ai.encryptWithKey(secret,key);
        Suites.check(enc.startsWith("v1:") && key.equals(Ai.decryptWithKey(secret,enc)) && !enc.equals(Ai.encryptWithKey(secret,key)), "authenticated encryption with fresh IV");
        byte[] changed = Base64.getDecoder().decode(enc.substring(3)); changed[changed.length-1] ^= 1;
        try { Ai.decryptWithKey(secret,"v1:"+Base64.getEncoder().encodeToString(changed)); Suites.check(false,"tampered tag"); }
        catch (java.security.GeneralSecurityException rejected) { Suites.check(true,"GCM rejected tamper"); }
        Suites.check(!Ai.maskedKey(key).contains(key) && Ai.sanitizeError(key+" Bearer unknown/Token+xx==",key).equals("[REDACTED] Bearer [REDACTED]"),
            "literal and echoed bearer credentials scrubbed");
    }

    private static void reports(File dir) throws Exception {
        File f = new File(dir,"report.jsonl"); Files.createFile(f.toPath());
        String raw = "{\"headline\":\"**Clarity**\",\"overview\":\"Here\",\"timeline\":[{\"range\":\"00:00-00:10\",\"description\":\"Quiet\"}],\"numbers_summary\":[\"10 Hz\"]}";
        Ai.Report r = new Ai.Report(); r.model = "model"; r.createdUnixMs=19; r.promptTokens=13; r.completionTokens=4;
        r.structured=Ai.tryParseStructured("prefix\n```json\n"+raw+"\n```"); r.analysisText=Ai.plainTextFromStructured(r.structured);
        Suites.check(Ai.tryParseStructured(raw)!=null && Ai.tryParseStructured("text only")==null && Ai.tryParseStructured("{\"overview\":\" \"}")==null
            && r.analysisText.contains("Quiet") && !Ai.cleanInline("**Clarity**").contains("*"), "structured, fenced and legacy text");
        File target=Review.companion(f,".analysis.json");
        Files.createFile(target.toPath());
        Suites.check(!Ai.hasAnyReport(f), "empty companion does not show a report badge");
        Files.write(target.toPath(),"{damaged".getBytes(StandardCharsets.UTF_8));
        Suites.check(Ai.saveAnalysis(f,r) && Ai.hasAnyReport(f) && dir.listFiles((d,n)->n.startsWith("report.analysis.json.corrupt-")).length==1, "corrupt bytes preserved before replacing report");
        Ai.Report read=Ai.loadAnalysis(f);
        Suites.check(read.persisted && read.model.equals("model") && read.createdUnixMs==19 && read.promptTokens==13 && read.completionTokens==4 && read.structured!=null,"AI fields round-trip");
        byte[] kept=Files.readAllBytes(target.toPath());
        Ai.Report local=LocalReport.generate(new Summary(),new Review(),Collections.emptyList(),f,null);
        Suites.check(Ai.saveLocalReport(f,local) && "local-deterministic-v1".equals(Ai.loadLocalReport(f).model) && Arrays.equals(kept,Files.readAllBytes(target.toPath())), "local and AI save independently");
        Files.delete(f.toPath());
        Suites.check(!Ai.saveAnalysis(f,r) && !r.persisted && !Ai.saveLocalReport(f,local) && !local.persisted,"no orphan writes; retry status");
    }

    private static File prior(File dir,String name,long time,String end) throws Exception {
        return prior(dir,name,time,end,"sitting","ssss");
    }
    private static File prior(File dir,String name,long time,String end,String category,String windows) throws Exception {
        File f=InsightsSuite.file(dir,name,category,windows,true,"",25,end);
        String text=Suites.text(f).replace("\"wall_unix_ms\":1000000","\"wall_unix_ms\":"+time).replace("\"category\":","\"title\":\""+name+"\",\"category\":");
        Files.write(f.toPath(),text.getBytes(StandardCharsets.UTF_8));
        Review r=new Review(); r.segments.add(new Review.Segment(0,40000,"","deep")); r.overallPresence="body_calm"; Review.save(f,r);
        return f;
    }
    private static void headsetFreePrior(File dir) throws Exception {
        LiveSuite.Rig rig = new LiveSuite.Rig(dir, 0L);
        rig.known = false;
        rig.recorder.start(new Recorder.Config(), rig.now);
        rig.advance(40_000L);
        rig.recorder.stop("participant", rig.now);
        File silent = rig.recorder.snapshot().file;
        Path raw = Review.companion(silent, ".raw16").toPath();
        Map<String,Object> end = LiveSuite.records(silent, "end").get(0);
        Suites.check("participant".equals(end.get("reason")) && Json.lng(end, "raw_file_bytes", -1) == 0
            && Recording.read(silent).endedWithIntactWave(silent) && Files.size(raw) == 0, "normally closed headset-free sitting");

        File current = prior(dir, "after-silent", rig.wallMs() + 60_000, "participant");
        File earlier = prior(dir, "earlier-with-wave", rig.wallMs() - 60_000, "participant");
        List<File> history = Arrays.asList(silent, current, earlier);
        Summary summary = Summary.of(current);
        Review rating = Review.load(current);
        Ai.Report expected = LocalReport.generate(summary, rating, Collections.singletonList(earlier), current, null);
        for (boolean missing : new boolean[]{false, true}) {
            if (missing) Files.delete(raw);
            String variant = missing ? "missing waveform" : "empty waveform";
            Map<String,Object> payload = AiPayload.build(summary, rating, history, current, null);
            List<?> recent = Ai.list(payload, "recent_prior_sessions");
            Suites.check(recent.size() == 1 && "earlier-with-wave".equals(Ai.object(recent.get(0)).get("title")),
                "AI payload keeps only the valid prior sitting with a " + variant + " in history");
            Ai.Report report = LocalReport.generate(summary, rating, history, current, null);
            Suites.check(expected.structured.equals(report.structured), "offline report excludes the sitting with a " + variant);
        }
    }

    private static void clearedReview(File dir) throws Exception {
        File log = InsightsSuite.file(dir,"cleared","sitting","ssss",false,"",25,"participant");
        String text = Suites.text(log).replace("\"calm\"", "\"tired\",\"eyes\":\"closed\",\"posture\":\"sitting\"");
        Files.write(log.toPath(), text.getBytes(StandardCharsets.UTF_8));
        History.Session draft = History.Session.read(log);
        Suites.check("tired".equals(draft.review.dayState), "a new observation starts with the recorded day state");
        for (Review empty : Arrays.asList(null, new Review().copy())) {
            Map<String,Object> start = Json.obj(AiPayload.build(draft.summary,empty,null,log,null),"session");
            Suites.check("tired".equals(start.get("day_state")) && "closed".equals(start.get("eyes"))
                && "sitting".equals(start.get("posture")), "an uninitialized review keeps recording defaults");
        }
        draft.review.dayState = draft.review.eyes = draft.review.posture = "";
        clearedPayload(log,draft.summary,draft.review.copy(),"at Send before saving");
        Review saved = new Review();
        saved.dayState = "";
        saved.comment = "Keep this observation";
        Journal journal = new JournalSuite.Memory().open(new Today(new TodaySuite.Memory(),true,Collections.emptyList(),Collections.emptyList()));
        Suites.check(Boolean.TRUE.equals(Review.store(log,saved,journal,"Sitting",100))
            && journal.remove(journal.entries().get(0).id), "delete the journal entry after clearing the day state");
        History.Session session = History.Session.read(log);
        Suites.check(session.review.dayState.isEmpty() && session.review.eyes.isEmpty() && session.review.posture.isEmpty(),
            "saved empty observation fields stay empty on opening the inspector");
        clearedPayload(log,session.summary,saved,"after saving");
        clearedPayload(log,session.summary,session.review.copy(),"after reopening");
        Ai.Report local = LocalReport.generate(session.summary, session.review, null, log, null);
        Suites.check(!local.analysisText.contains(Texts.AI_SELF_REPORTED_DAY.toString())
            && !local.analysisText.contains("Self-reported day state"), "offline report omits the cleared day state");
        File next = prior(dir,"after-cleared",2000000,"participant");
        Map<String,Object> payload = AiPayload.build(Summary.of(next),null,Collections.singletonList(log),next,null);
        List<?> recent = Ai.list(payload,"recent_prior_sessions");
        Suites.check(recent.size() == 1 && "".equals(Ai.object(recent.get(0)).get("day_state")),
            "a prior session never sends the cleared start day state");
        Suites.check(!session.review.segments.isEmpty() && !Ai.needsReviewSave(log,session.review,session.summary.durationMs)
            && journal.entries().isEmpty(),
            "default segments alone cannot cause either report to restore a deleted Journal entry");
        session.review.dayState = "calm";
        Suites.check(Ai.needsReviewSave(log,session.review,session.summary.durationMs), "editing the day state still requests a save");
    }

    private static void clearedPayload(File log, Summary summary, Review review, String when) {
        Map<String,Object> session = Json.obj(AiPayload.build(summary,review,null,log,null),"session");
        Suites.check("".equals(session.get("day_state")) && "".equals(session.get("eyes")) && "".equals(session.get("posture")),
            "AI payload honors all three cleared fields " + when);
    }

    private static void clearedBaseline(File dir) throws Exception {
        File log = InsightsSuite.file(dir,"cleared-base","sitting","ssss",true,"",25,"participant");
        List<String> lines = Files.readAllLines(log.toPath(),StandardCharsets.UTF_8);
        Map<String,Object> fields = Json.of("eyes","closed","posture","sitting","day_state","tired");
        for (int i = 0; i < 2; i++) {
            Map<String,Object> row = Json.object(lines.get(i)), data = Json.obj(row,"data");
            data.putAll(fields);
            if (i == 1) data.put("has_spectrum",true);
            lines.set(i,Json.write(row));
        }
        Files.write(log.toPath(),lines,StandardCharsets.UTF_8);
        History.Session session = History.Session.read(log);
        Map<String,Object> base = Json.obj(AiPayload.build(session.summary,new Review(),null,log,null),"baseline");
        Suites.check("pre_session".equals(session.summary.baselineSource) && base.entrySet().containsAll(fields.entrySet()),
            "an uninitialized review preserves all pre-session metadata");
        Review review = session.review.copy();
        review.eyes = "";
        review.dayState = "calm";
        base = Json.obj(AiPayload.build(session.summary,review,null,log,null),"baseline");
        Suites.check("".equals(base.get("eyes")) && "sitting".equals(base.get("posture")) && "tired".equals(base.get("day_state")),
            "clearing eyes alone keeps the original baseline posture and day state");
        review.posture = review.dayState = "";
        Map<String,Object> payload = AiPayload.build(session.summary,review,null,log,null);
        for (String section : Arrays.asList("session","baseline")) for (String field : fields.keySet())
            Suites.check("".equals(Json.obj(payload,section).get(field)), "explicitly cleared " + section + "." + field);
    }

    private static void duplicatePriors(File dir) throws Exception {
        File current = InsightsSuite.withId(prior(dir,"now",3000,"participant"),"NOW-1");
        // Give the copy an earlier clock so only its UUID disqualifies it.
        File copy = InsightsSuite.withId(prior(dir,"now-copy",2000,"participant"),"now-1");
        File older = InsightsSuite.withId(prior(dir,"prior-a",1000,"participant"),"prior-1");
        File newer = InsightsSuite.withId(prior(dir,"prior-b",1000,"participant"),"PRIOR-1");
        File partial = InsightsSuite.withId(prior(dir,"prior-z",1000,"process_interrupted"),"prior-1");
        for (File f : Arrays.asList(older,newer)) {
            Review review = Review.load(f);
            review.dayState = f == newer ? "calm" : "tired";
            Suites.check(Review.save(f,review), "save distinct prior observation");
        }
        Summary summary = Summary.of(current);
        for (List<File> history : Arrays.asList(Arrays.asList(older,copy,newer,partial), Arrays.asList(partial,newer,copy,older))) {
            Map<String,Object> payload = AiPayload.build(summary,null,history,current,null);
            List<?> recent = Ai.list(payload,"recent_prior_sessions");
            Suites.check(recent.stream().noneMatch(f -> "now-copy".equals(Ai.object(f).get("title"))),
                "a renamed copy of the current UUID cannot enter recents");
            Suites.check(recent.size() == 1 && "prior-b".equals(Ai.object(recent.get(0)).get("title"))
                && "calm".equals(Ai.object(recent.get(0)).get("day_state")), "only the later complete filename supplies its review");
            Map<String,Object> signature = Json.obj(Json.obj(payload,"personal_bucket_signatures"),"body_calm");
            Suites.check(Json.integer(signature,"sessions",0) == 1, "the current UUID is also excluded from prior signatures");
        }
    }

    private static void payload(File dir) throws Exception {
        File cur=prior(dir,"current",1000,"participant"), recent=prior(dir,"older",900,"participant"), future=prior(dir,"future",2000,"participant"),
            equal=prior(dir,"same-time",1000,"participant"), open=prior(dir,"running",780,""), partial=prior(dir,"partial",600,"process_interrupted"),
            missing=prior(dir,"missing-raw",500,"participant"), broken=prior(dir,"malformed",400,"participant"), zero=prior(dir,"unknown",0,"participant");
        Files.delete(Recording.waveFile(missing).toPath());
        Files.write(broken.toPath(),new byte[]{'{'},StandardOpenOption.APPEND);
        List<File> files=Arrays.asList(equal,missing,cur,open,future,partial,broken,recent,zero);
        Summary s=Summary.of(cur); Review review=Review.load(cur); s.catches.add(15000L); s.activities.add(new Recording.Mark(5000,"reading","Reading"));
        s.title = "Exercise 20261207-203000";
        review.comment = "Other day 2026-12-07 at 20:30; today I felt quiet";
        Review tapped = review.copy();
        Journal journal = new JournalSuite.Memory().open(new Today(new TodaySuite.Memory(),true,Collections.emptyList(),Collections.emptyList()));
        Suites.check(Ai.needsReviewSave(cur,tapped,s.durationMs) && Boolean.TRUE.equals(Review.store(cur,tapped,journal,"Sitting",200))
            && journal.remove(journal.entries().get(0).id) && !Ai.needsReviewSave(cur,tapped,s.durationMs) && journal.entries().isEmpty(),
            "an unchanged observation cannot recreate a deleted Journal entry");
        Review later = tapped.copy();
        later.comment = "later private edit";
        Suites.check(Boolean.TRUE.equals(Review.store(cur,later,journal,"Sitting",200)) && Review.stale(cur,tapped)
            && Review.current(cur,tapped).comment.equals(later.comment)
            && !Json.write(Ai.buildPayload(s,tapped,files,cur,open)).contains(later.comment),
            "a remote payload uses only the observation at Send");
        Review.save(cur,review);
        review.comment += " 21-Dec-2026 21/Dec/2026 Dec-21-2026 9pm 9 pm 10 a.m. 10 Hz";
        review.comment += " 21.Δεκ.2026 9 μ.μ. 9 π.μ. 20261221 45 Hz";
        Map<String,Object> p=Ai.buildPayload(s,review,files,cur,open);
        String scrubbed = Json.write(p);
        Suites.check(!scrubbed.contains("Dec") && !scrubbed.contains("9pm") && !scrubbed.contains("9 pm")
            && !scrubbed.contains("10 a.m.") && scrubbed.contains("10 Hz"), "named dates and bare AM/PM clocks removed");
        Suites.check(scrubbed.contains("… … … … 45 Hz") && !scrubbed.contains("Δεκ") && !scrubbed.contains("μ.μ.")
            && !scrubbed.contains("π.μ.") && !scrubbed.contains("20261221") && scrubbed.contains("10 Hz"),
            "Greek dates, meridiems and compact dates are redacted without removing frequencies");
        List<?> prior=(List<?>)p.get("recent_prior_sessions"); String sent=Json.write(p);
        Suites.check(!sent.contains("20261207-203000") && !sent.contains("2026-12-07") && !sent.contains("20:30")
            && sent.contains("today I felt quiet") && sent.contains("00:00-00:10"), "free text retains its observation, with personal dates and wall clocks removed");
        Suites.check(prior!=null && prior.size()==1 && Json.write(prior).contains("\"older\""), "only earlier whole recording enters recents");
        Map<String,Object> sig=Json.obj(Json.obj(p,"personal_bucket_signatures"),"body_calm");
        Suites.check(sig!=null && Json.integer(sig,"sessions",0)==1 && Json.integer(sig,"clean_windows_10s",0)==4, "prior signature excludes current/future/open/partial");
        for(String forbidden:new String[]{"wall_unix_ms","wallUnixMs","created_unix_ms","updated_unix_ms","raw_offset_samples","raw16","\"samples\""})
            Suites.check(!sent.contains(forbidden),"private field absent: "+forbidden);
        for(String required:new String[]{"windows_10s","physiological_regimes","practitioner_post_review","current_session_buckets","in_session_markers","activity_checkpoints"})
            Suites.check(p.containsKey(required),"compact summary includes "+required);
        Ai.Report local=LocalReport.generate(s,review,files,cur,open);
        Set<String> fields=new HashSet<>(Arrays.asList("headline","overview","physiology_axis","practice_axis","timeline","alignment","signature_insights","questions_for_you","next_experiment","numbers_summary"));
        Suites.check(fields.equals(local.structured.keySet()), "exact ten fields");
        Suites.check(Json.write(local.structured).equals(Json.write(LocalReport.generate(s,review,files,cur,open).structured)),"deterministic report");
        for(Object period:(List<?>)local.structured.get("timeline")) Suites.check("uncertain".equals(((Map<?,?>)period).get("bucket_guess")),"one calibrated bucket cannot identify a state");
        for(String key:fields) if (!key.equals("numbers_summary")) Suites.check(!Json.write(local.structured.get(key)).matches("(?is).*(?:[0-9]\\s*(?:dB|Hz|%)|settled_steady|active_shift|drowsy_risk|pre_session|\\bEMG\\b|\\bIAF\\b).*"),"no indices in prose: "+key);
        long anchor=s.wallUnixMs; s.wallUnixMs=0;
        Map<String,Object> unanchored=Ai.buildPayload(s,review,files,cur,open);
        Suites.check(!unanchored.containsKey("personal_bucket_signatures") && !unanchored.containsKey("recent_prior_sessions"), "unknown current date cannot establish prior history");
        s.wallUnixMs=anchor;
        s.category="day_monitor";
        for(int i=0;i<100;i++)s.windows.add(s.windows.get(0));
        Map<String,Object> day=Ai.buildPayload(s,review,Collections.emptyList(),cur,null);
        Suites.check(!day.containsKey("windows_10s") && ((List<?>)day.get("timeline_blocks")).size()<=45 && day.containsKey("waking_sleep_profile")
            && day.containsKey("activity_breakdown") && day.containsKey("notable_moments"),"long day uses bounded timeline and activity profile");
    }

    // Equal band distances use the fixed 1.2 dB scale of LocalReportEngine 519–561.
    private static File calibrated(File dir,String name,String windows,long wall,String state) throws Exception {
        File f = InsightsSuite.file(dir,name,"sitting",windows,true,"",25,"participant");
        List<String> lines = Files.readAllLines(f.toPath(),StandardCharsets.UTF_8);
        Map<String,Object> start = Json.object(lines.get(0)), ref = Json.object(lines.get(1));
        Json.obj(start,"data").put("wall_unix_ms",wall);
        // The same non-zero reference for both rhythms allows a measured dB comparison in all five bands.
        Map<String,Object> baseline = Json.obj(ref,"data");
        baseline.put("has_spectrum",true);
        for (String band : new String[]{"theta","low_alpha","high_alpha","low_beta","high_beta"}) baseline.put("rhythm_"+band,0.2);
        lines.set(0,Json.write(start)); lines.set(1,Json.write(ref));
        Files.write(f.toPath(),lines,StandardCharsets.UTF_8);
        Review review = new Review();
        review.segments.add(new Review.Segment(0,40000,"",state));
        Suites.check(Review.save(f,review),"saved calibrated observation");
        return f;
    }

    private static void matchedReport(File dir) throws Exception {
        File current = calibrated(dir,"match-now","ssss",9000,"body_calm");
        File calm = calibrated(dir,"match-calm","ssss",8000,"body_calm");
        File other = calibrated(dir,"match-thoughts","hhhh",7000,"thoughts");
        Ai.Report report = LocalReport.generate(Summary.of(current),Review.load(current),Arrays.asList(current,other,calm),current,null);
        boolean matched = false;
        for (Object block : Ai.list(report.structured,"timeline"))
            if ("body_calm".equals(Json.str(Ai.object(block),"bucket_guess",""))) matched = true;
        Suites.check(matched,"generated report matches the earlier calm recording with two calibrated buckets");
        Suites.check(!Json.str(report.structured,"headline","").trim().isEmpty()
            && Json.str(report.structured,"alignment","").contains(Texts.AI_MARK_AGREES.toString()),"headline and agreement describe the matched observation");
    }

    // LocalReportEngine 66–76, 251–264. Each s/h is ten seconds at 10/12 Hz, x has no contact.
    private static void comparisons(File dir) throws Exception {
        File sitting = prior(dir,"comparison-sit",1000,"participant","sitting","sssx");
        File day = prior(dir,"comparison-day",2000,"participant","day_monitor","hhhh");
        File current = prior(dir,"comparison-now",5000,"participant");
        File shorter = prior(dir,"comparison-less",6000,"participant","sitting","ssxx");
        Summary high = Summary.of(current), low = Summary.of(shorter);
        List<File> history = new ArrayList<>(Arrays.asList(sitting,day));
        String more = Texts.AI_MORE_STEADY_THAN_PRIOR.toString(), less = Texts.AI_LESS_STEADY_THAN_PRIOR.toString();
        Ai.Report report = LocalReport.generate(high,null,history,current,null);
        Suites.check(Json.str(report.structured,"overview","").contains(more), "four steady windows beat three despite the intervening Day");
        Suites.check(Json.write(report.structured.get("numbers_summary")).contains(Texts.AI_PREVIOUS_ALPHA_PEAK+" 10.00 Hz"),
            "previous alpha peak is the Sitting's 10 Hz, not the Day's 12 Hz");
        report = LocalReport.generate(low,null,history,shorter,null);
        Suites.check(Json.str(report.structured,"overview","").contains(less), "two steady windows fall short of three");
        report = LocalReport.generate(low,null,Collections.singletonList(day),shorter,null);
        String overview = Json.str(report.structured,"overview",""), numbers = Json.write(report.structured.get("numbers_summary"));
        Suites.check(!overview.contains(more) && !overview.contains(less) && numbers.contains(Texts.AI_PREVIOUS_ALPHA_PEAK+" —"),
            "Day alone cannot supply a Sitting comparison or alpha peak");
        File body = prior(dir,"comparison-body",3000,"participant","body_point","ssss");
        report = LocalReport.generate(low,null,Arrays.asList(day,body),shorter,null);
        numbers = Json.write(report.structured.get("numbers_summary"));
        Suites.check(numbers.contains(Texts.AI_LABELLED_STATES+" 1") && numbers.contains(Texts.AI_PRIOR_RECORDINGS+" 0"),
            "another exercise still calibrates the signature without supplying a Sitting comparison");
        List<?> ai = Ai.list(Ai.buildPayload(high,null,history,current,null),"recent_prior_sessions");
        Suites.check(ai.size() == 2 && "comparison-day".equals(Ai.object(ai.get(0)).get("title")), "remote context still includes both categories in time order");
        for (int i = 1; i < 12; i++) history.add(prior(dir,"comparison-day-"+i,2000+i,"participant","day_monitor","hhhh"));
        report = LocalReport.generate(high,null,history,current,null);
        Suites.check(Json.str(report.structured,"overview","").contains(more), "twelve intervening Days do not exhaust the Sitting search");
        high.capturedPercent = 37.5;
        String quality = Json.str(Ai.object(LocalReport.measuredNumbers(high).get(0)),"value","");
        Suites.check(quality.contains(Texts.NUMBERS[1]+" 37.5%") && !quality.contains(Texts.WAVEFORM+" 37.5%"), "captured percentage uses the Captured label");
    }

    private static void calibration() {
        Map<String,Object> block=Json.of("regime",Windows.ACTIVE,"d_th_db",1,"d_la_db",1,"d_ha_db",1);
        Map<String,Object> near=Json.of("clean_windows_10s",3,"med_d_theta_db",1,"med_d_low_alpha_db",1,"med_d_high_alpha_db",1);
        Map<String,Object> far=Json.of("clean_windows_10s",2,"med_d_theta_db",4,"med_d_low_alpha_db",4,"med_d_high_alpha_db",4);
        Map<String,Object> sigs=Json.of("body_effort",near,"thoughts",far);
        Suites.check("uncertain".equals(LocalReport.guess(block,sigs)), "two windows cannot calibrate the other bucket");
        far.put("clean_windows_10s",3);
        Suites.check("body_effort".equals(LocalReport.guess(block,sigs)), "distances zero and 2.5 support a tentative match");
        sigs.put("thoughts",near);
        Suites.check("uncertain".equals(LocalReport.guess(block,sigs)), "equal candidates do not distinguish inner states");
        sigs.put("thoughts",far);
        block.put("regime",Windows.NOISY);
        Suites.check("uncertain".equals(LocalReport.guess(block,sigs)), "a noisy window cannot identify a state");
        block.put("regime",Windows.SETTLED);
        block.remove("d_ha_db");
        Suites.check("uncertain".equals(LocalReport.guess(block,sigs)), "two comparable measurements are insufficient");
    }

    private static void answer(HttpExchange e,int code,String text) throws IOException {
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8); e.sendResponseHeaders(code,bytes.length);
        try(OutputStream out=e.getResponseBody()){out.write(bytes);} finally{e.close();}
    }
    private static void http() throws Exception {
        InetAddress local = InetAddress.getByName("127.0.0.1");
        Suites.check(Ai.allLoopback(new InetAddress[]{local, InetAddress.getByName("::1")})
            && !Ai.allLoopback(new InetAddress[0])
            && !Ai.allLoopback(new InetAddress[]{local, InetAddress.getByName("192.0.2.1")}),
            "a loopback name must resolve exclusively to loopback addresses");
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String url="http://127.0.0.1:"+server.getAddress().getPort(), secret="local-test-only";
        List<String> auth=Collections.synchronizedList(new ArrayList<>()); List<String> bodies=Collections.synchronizedList(new ArrayList<>());
        server.createContext("/ok",e->{
            auth.add(e.getRequestHeaders().getFirst("Authorization"));
            if(e.getRequestHeaders().getFirst("HTTP-Referer")!=null || e.getRequestHeaders().getFirst("X-Title")!=null) auth.add("unexpected public headers");
            ByteArrayOutputStream body=new ByteArrayOutputStream(); byte[] buf=new byte[2048]; int n;
            while((n=e.getRequestBody().read(buf))!=-1)body.write(buf,0,n); bodies.add(body.toString("UTF-8"));
            Object content=Arrays.asList(Json.of("text","{\"headline\":\"A view\"}"));
            answer(e,200,Json.write(Json.of("model","mock","usage",Json.of("prompt_tokens",17,"completion_tokens",3),
                "choices",Collections.singletonList(Json.of("message",Json.of("content",content))))));
        });
        server.createContext("/text",e -> answer(e,200,Json.write(Json.of("choices",
            Collections.singletonList(Json.of("message",Json.of("content","**A plain report**")))))));
        server.createContext("/redirect",e->{e.getResponseHeaders().add("Location",url+"/ok");answer(e,302,"redirect");});
        for(int code:new int[]{401,500})server.createContext("/err"+code,e->answer(e,code,Json.write(Json.of("error",Json.of("message",secret+" Bearer some-other-key")))));
        server.createContext("/large", e -> answer(e,200,new String(new char[2 * 1024 * 1024 + 1])));
        server.createContext("/largeError", e -> answer(e,500,new String(new char[65537])));
        server.start();
        try {
            for (String path : Arrays.asList("/large","/largeError")) {
                boolean limited = false;
                try { Ai.executeRequest(url+path,secret,url,"mock","off","sys","{}"); }
                catch (IOException e) { limited = e.getMessage().contains(path.equals("/large") ? "2097152" : "65536"); }
                Suites.check(limited, "response byte limit " + path);
            }
            ProxySelector original = ProxySelector.getDefault();
            Ai.Report report;
            try {
                ProxySelector.setDefault(new ProxySelector() {
                    public List<Proxy> select(URI uri) { throw new AssertionError("loopback reached the system proxy selector"); }
                    public void connectFailed(URI uri, SocketAddress address, IOException error) { throw new AssertionError(error); }
                });
                report=Ai.executeRequest(url+"/ok",secret,url,"mock","off","system","{}");
                Suites.check(auth.equals(Collections.singletonList("Bearer "+secret)), "loopback receives the key directly");
            } finally { ProxySelector.setDefault(original); }
            Suites.check(report.structured!=null && report.model.equals("mock") && report.promptTokens==17 && report.completionTokens==3,"chat response parts and usage");
            Ai.executeRequest(url+"/ok",secret,"https://elsewhere.test","mock","high","system","{}");
            Suites.check(auth.equals(Arrays.asList("Bearer "+secret,null)) && !bodies.get(1).contains("\"reasoning\""), "server observed origin-bound auth and local headers");
            Ai.Report plain=Ai.executeRequest(url+"/text","","","mock","off","sys","{}");
            Suites.check(plain.structured==null && "**A plain report**".equals(plain.analysisText), "string content remains available to markdown fallback");
            for(String path:new String[]{"/redirect","/err401","/err500"}) try {
                Ai.executeRequest(url+path,secret,url,"mock","off","system","{}"); Suites.check(false,"HTTP failure surfaced");
            } catch(IOException err) {
                Suites.check(!err.getMessage().contains(secret) && !err.getMessage().contains("some-other-key") &&
                    (path.equals("/redirect") || err.getMessage().contains("[REDACTED]")), "safe HTTP error "+path);
            }
            Suites.check(auth.size()==2,"redirect target never reached");
        } finally { server.stop(0); }
    }
}
