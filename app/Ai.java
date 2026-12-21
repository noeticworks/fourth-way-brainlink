package gr.fourthway.brainlink2;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Pattern;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** AiConfig 55-137, 231-356, 382-522; AiAnalyzer 197-348; SessionReview 64-195, 430-544. */
final class Ai {
    private static final String ENC_PREFIX = "v1:";
    private static final int GCM_IV_LEN = 12, GCM_TAG_BITS = 128;
    private static final Pattern BEARER_SCRUB = Pattern.compile("(?i)\\bBearer\\s+[^\\s\\\"',;}<>]+");
    static final String DEFAULT_URL = "https://openrouter.ai/api/v1/chat/completions";
    static final String DEFAULT_MODEL = "google/gemini-4-neon";
    static final String DEFAULT_EFFORT = "high";

    static final String[] PRESET_MODELS = {
        "google/gemini-4-neon",
        "anthropic/claude-fable-5.2",
        "anthropic/claude-opus-5.5",
        "openai/gpt-6.2-astra",
        "deepseek/deepseek-v4-pro"
    };
    static final String[] PRESET_LABELS = {
        "Gemini 4 Neon",
        "Claude Fable 5.2",
        "Claude Opus 5.5",
        "GPT-6.2 Astra",
        "DeepSeek V4 Pro"
    };

    static final String[] EFFORT_VALUES = { "high", "xhigh", "medium", "low", "off" };
    static final String[] EFFORT_LABELS = { "High", "XHigh", "Medium", "Low", "Off" };

    static final String DEFAULT_PROMPT =
        "Είσαι συνεργάτης έρευνας σε ασκήσεις αυτοπαρατήρησης Τέταρτου Δρόμου με BrainLink Pro "
        + "(1 στεγνό ηλεκτρόδιο μετώπου Fp1 στα 512 Hz, κίνηση/κλίση κεφαλιού και σφίξιμο σαγονιού, χωρίς HRV).\n\n"
        + "ΒΑΣΙΚΗ ΑΡΧΗ — ΔΥΟ ΞΕΧΩΡΙΣΤΟΙ ΑΞΟΝΕΣ & 5 ΞΕΧΩΡΙΣΤΑ BUCKETS:\n"
        + "Η άσκηση ΔΕΝ είναι παθητική χαλάρωση και ΔΕΝ μπαίνει σε έναν ενιαίο κουβά.\n"
        + "1) Άξονας Φυσιολογίας & Ημέρας: γενικό στρες/υπερδιέγερση της ημέρας (day_state), χαλάρωση ή ένταση μετώπου/σώματος, κίνηση κεφαλιού, μάτια, σημάδια υπνηλίας.\n"
        + "2) Άξονας Εσωτερικής Κατάστασης — 5 αυστηρά ξεχωριστά buckets που ΔΕΝ ταυτίζονται μεταξύ τους:\n"
        + "   - body_calm: Παρουσία σε ηρεμία (ήσυχη αίσθηση σώματος μέσα σε χαλάρωση)\n"
        + "   - body_effort: Παρουσία σε ένταση / μάχη (ενεργή εσωτερική προσπάθεια να μείνει στο σώμα κόντρα σε στρες, υπερδιέγερση ή σκέψεις)\n"
        + "   - thoughts: Χαμένος σε σκέψεις (εσωτερικός μονόλογος, σενάρια, αναλύσεις)\n"
        + "   - daydream: Παθητική ηρεμία / ονειροπόληση (ήρεμο σήμα/υψηλό Άλφα αλλά χωρίς συνειδητή άσκηση)\n"
        + "   - drowsy: Βύθιση / υπνηλία\n\n"
        + "ΕΠΙΣΤΗΜΟΝΙΚΗ ΑΚΡΙΒΕΙΑ:\n"
        + "- Λάβε υπόψη τι έκανε στη βάση (baseline_task: mental_plan = σκέψεις με κλειστά μάτια, mental_count = μέτρημα 100-3, reading = διάβασμα, quiet = απλή ηρεμία) και την κατάσταση ημέρας (day_state).\n"
        + "- Αξιοποίησε τους λεπτούς δείκτες: χαμηλό Άλφα (8-10 Hz) vs υψηλό Άλφα (10-13 Hz), μετωπιαίο Θήτα (4-8 Hz), χαμηλό Βήτα (13-20 Hz) vs υψηλό Βήτα (20-30 Hz), κλίση φάσματος 1/f (aperiodic slope), φασματικά άλματα (jump), και μικρο-κινήσεις ματιών με κλειστά μάτια.\n"
        + "- Αν υπάρχουν personal_bucket_signatures ή current_session_buckets, σύγκρινε το σημερινό σήμα με την ΕΜΠΕΙΡΙΚΗ υπογραφή του ίδιου του ασκουμένου ανά bucket (ξεχωριστά το body_calm από το body_effort και από το thoughts).\n"
        + "- Η φάση active_shift σημαίνει μόνο ότι το φάσμα άλλαξε σε σχέση με τη βάση· δεν είναι από μόνη της ένδειξη προσπάθειας ή body_effort. Τα παράθυρα με πολλά κομμένα κομμάτια σήματος μετρούν ως θόρυβος (noisy). Οι κινήσεις ματιών και τα βλεφαρίσματα από μόνα τους δεν είναι ένδειξη προσπάθειας ή εσωτερικής μεταβολής.\n"
        + "- Οι αποκλίσεις dB μετρούν έναντι της βάσης: με baseline_source=saved_context, ή baseline_other_conditions=true, ή πολλές baseline_age_days, η σύγκριση είναι λιγότερο αξιόπιστη· πες το απλά και μη βγάζεις συμπέρασμα μόνο από αυτές.\n"
        + "- Το bucket_guess είναι δική σου υπόθεση και θα φαίνεται ως τέτοια· όταν το σήμα δεν το ξεχωρίζει, γράψε uncertain.\n"
        + "- Ποτέ μην ερμηνεύεις μυϊκό θόρυβο (EMG) ή κίνηση ως συγκέντρωση. Ποτέ μην παρουσιάζεις το σήμα ως απόδειξη συνείδησης — μίλα με καθαρές, τίμιες υποθέσεις που ελέγχει ο ίδιος.\n"
        + "- Όταν πρόκειται για ολοήμερη / πολύωρη καταγραφή (category=day_monitor, χάρτης του «ύπνου της ημέρας»), χαρτογράφησε πώς κινείται η μηχανικότητα μέσα στη μέρα ανά δραστηριότητα και ανά ώρα (περίοδοι έντασης/υπερδιέγερσης, νησίδες παθητικής ονειροπόλησης ή θολώματος, σπάνιες καθαρές στιγμές παρουσίας, και τι άλλαξε πριν/μετά από κάθε σημάδι αφύπνισης), αγνοώντας τίμια τα τμήματα κίνησης/ομιλίας.\n\n"
        + "ΜΟΡΦΗ ΑΠΑΝΤΗΣΗΣ (ΑΥΣΤΗΡΑ ΕΓΚΥΡΟ JSON, ΧΩΡΙΣ MARKDOWN, ΧΩΡΙΣ ΑΣΤΕΡΑΚΙΑ **, ΧΩΡΙΣ ###, ΧΩΡΙΣ BACKTICKS):\n"
        + "Επίστρεψε ΜΟΝΟ ένα JSON αντικείμενο με ακριβώς αυτά τα κλειδιά στα ελληνικά.\n"
        + "ΚΡΙΣΙΜΟΣ ΚΑΝΟΝΑΣ: Στα πεδία αφήγησης (headline, overview, physiology_axis, practice_axis, timeline, alignment, signature_insights, questions_for_you, next_experiment) "
        + "ΜΗΝ βάζεις ΚΑΝΕΝΑ νούμερο dB/Hz/δεκαδικά και ΚΑΝΕΝΑΝ αγγλικό τεχνικό όρο (ούτε settled_steady, clean_sub_frac, jump, IAF, EMG, pre_session). Γράψε ζεστά, καθαρά, περιεκτικά ελληνικά. "
        + "Όλα τα νούμερα και οι τεχνικές λεπτομέρειες μπαίνουν ΑΠΟΚΛΕΙΣΤΙΚΑ στον πίνακα numbers_summary!\n\n"
        + "{\n"
        + "  \"headline\": \"Μία καθαρή, κοφτή πρόταση (έως 14 λέξεις) για την ουσία της συνεδρίας\",\n"
        + "  \"overview\": \"2–3 απλές, καθαρές προτάσεις για το τι έγινε συνολικά, χωρίς νούμερα.\",\n"
        + "  \"physiology_axis\": \"1–2 προτάσεις μόνο για το σώμα, την κατάσταση ημέρας, την ακινησία/χαλάρωση μετώπου, τα μάτια και την υπνηλία.\",\n"
        + "  \"practice_axis\": \"1–2 προτάσεις μόνο για το εσωτερικό μοτίβο άσκησης (αν φάνηκε σταθερή ηρεμία, ενεργή εσωτερική προσπάθεια, εναλλαγές ή πιθανές σκέψεις).\",\n"
        + "  \"timeline\": [\n"
        + "    {\n"
        + "      \"range\": \"00:00–00:30\",\n"
        + "      \"tag\": \"Σύντομος ελληνικός τίτλος φάσης (2–4 λέξεις)\",\n"
        + "      \"bucket_guess\": \"body_calm | body_effort | thoughts | daydream | drowsy | noise | uncertain\",\n"
        + "      \"description\": \"1–2 απλές ελληνικές προτάσεις χωρίς dB/Hz/αγγλικούς όρους.\"\n"
        + "    }\n"
        + "  ],\n"
        + "  \"alignment\": \"2–3 προτάσεις σύγκρισης του σήματος με όσα σημείωσε ο ασκούμενος και με τη βάση/κατάσταση ημέρας.\",\n"
        + "  \"signature_insights\": \"2–3 προτάσεις για το τι δείχνει η προσωπική υπογραφή άσκησης (ξεχωρίζοντας άσκηση σε ηρεμία vs άσκηση σε ένταση vs σκέψεις).\",\n"
        + "  \"questions_for_you\": [\n"
        + "    \"1 συγκεκριμένη ερώτηση πάνω σε ένα χρονικό σημείο της συνεδρίας για να ελέγξει τι ζούσε\",\n"
        + "    \"2η σύντομη ερώτηση ελέγχου (προαιρετικά)\"\n"
        + "  ],\n"
        + "  \"next_experiment\": \"1 συγκεκριμένη, απλή δοκιμή για το επόμενο κάθισμα (1–2 προτάσεις).\",\n"
        + "  \"numbers_summary\": [\n"
        + "    { \"label\": \"Ποιότητα & Βάση\", \"value\": \"Καθαρά δευτερόλεπτα, θόρυβος, είδος βάσης\" },\n"
        + "    { \"label\": \"Κύματα έναντι βάσης\", \"value\": \"Θήτα, χαμηλό/υψηλό Άλφα, χαμηλό/υψηλό Βήτα σε dB\" },\n"
        + "    { \"label\": \"Λεπτοί δείκτες\", \"value\": \"IAF, κλίση 1/f, φασματικά άλματα, α/θ\" },\n"
        + "    { \"label\": \"Μέτωπο, στάση & μάτια\", \"value\": \"EMG, κίνηση κεφαλιού, κινήσεις ματιών, υπνηλία\" },\n"
        + "    { \"label\": \"Σύγκριση ιστορικού\", \"value\": \"Πώς στέκεται έναντι προηγούμενων συνεδριών / buckets\" }\n"
        + "  ]\n"
        + "}";

    interface Encryptor { String encrypt(String plaintext); }

    /** Pure-Java credential decision outcome shared by Android preferences and desktop tests. */
    static final class KeySavePlan {
        final boolean ok, clearStoredKey, keyClearedForOriginChange;
        final String encryptedValue, boundOrigin, errorMessage;

        private KeySavePlan(boolean ok, boolean clearStoredKey, boolean keyClearedForOriginChange,
                            String encryptedValue, String boundOrigin, String errorMessage) {
            this.ok = ok;
            this.clearStoredKey = clearStoredKey;
            this.keyClearedForOriginChange = keyClearedForOriginChange;
            this.encryptedValue = encryptedValue;
            this.boundOrigin = boundOrigin;
            this.errorMessage = errorMessage;
        }
    }

    /** Keep a blank key only on its saved origin. Failed encryption leaves the old settings intact. */
    static KeySavePlan planKeySave(String previousUrl, String storedKeyOrigin, boolean hadStoredKey,
                                   String newUrl, String newKey, boolean clearKey, Encryptor encryptor) {
        String invalid = validateEndpointUrl(newUrl);
        if (invalid != null) return new KeySavePlan(false, false, false, null, null, invalid);
        String targetOrigin = endpointOrigin(newUrl);
        String boundOrigin = storedKeyOrigin != null ? storedKeyOrigin.trim() : "";
        boolean changed = !targetOrigin.equals(boundOrigin) || !targetOrigin.equals(endpointOrigin(previousUrl));
        if (clearKey) return new KeySavePlan(true, true, false, null, null, null);
        if (newKey != null && !newKey.trim().isEmpty()) {
            if (unencryptedLan(newUrl)) return new KeySavePlan(false, false, false, null, null, Texts.AI_HTTP_KEY.toString());
            String enc = null;
            try { if (encryptor != null) enc = encryptor.encrypt(newKey.trim()); }
            catch (RuntimeException unavailable) { /* fail closed */ }
            if (enc == null || enc.trim().isEmpty() || enc.equals(newKey.trim()))
                return new KeySavePlan(false, false, false, null, null, Texts.AI_KEYSTORE_FAILED.toString());
            return new KeySavePlan(true, false, false, enc, targetOrigin, null);
        }
        if (hadStoredKey && (changed || unencryptedLan(newUrl))) {
            return new KeySavePlan(true, true, true, null, null, null);
        }
        return new KeySavePlan(true, false, false, null, hadStoredKey ? boundOrigin : null, null);
    }

    /** Returns storedKey strictly when its bound origin matches targetUrl's origin; otherwise "". */
    static String resolveKeyForOrigin(String storedKey, String storedOrigin, String targetUrl) {
        if (storedKey == null || storedKey.trim().isEmpty()) return "";
        if (storedOrigin == null || storedOrigin.trim().isEmpty()) return "";
        return validateEndpointUrl(targetUrl) == null && !unencryptedLan(targetUrl) && endpointOrigin(targetUrl).equals(storedOrigin.trim()) ? storedKey.trim() : "";
    }

    static String encryptWithKey(SecretKey key, String plaintext) throws Exception {
        if (plaintext == null || plaintext.isEmpty()) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        if (iv == null || iv.length != GCM_IV_LEN) {
            throw new IllegalStateException("Unexpected GCM IV length");
        }
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(ct, 0, combined, iv.length, ct.length);
        return ENC_PREFIX + Base64.getEncoder().encodeToString(combined);
    }

    /** Pure AES-GCM decryption helper (shared by Android Keystore and desktop JVM unit tests). */
    static String decryptWithKey(SecretKey key, String encoded) throws Exception {
        if (encoded == null || encoded.isEmpty()) return "";
        if (!encoded.startsWith(ENC_PREFIX)) return null;
        byte[] combined = Base64.getDecoder().decode(encoded.substring(ENC_PREFIX.length()));
        if (combined.length <= GCM_IV_LEN) return null;
        byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LEN);
        byte[] ct = Arrays.copyOfRange(combined, GCM_IV_LEN, combined.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
    }
    static String validateEndpointUrl(String rawUrl) {
        String u = rawUrl == null || rawUrl.isEmpty() ? DEFAULT_URL : rawUrl;
        if (u.chars().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c)))
            return Texts.AI_URL_CHARACTERS.toString();
        URI uri = endpoint(u);
        if (uri == null) return Texts.AI_INVALID_API_URL.toString();
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null || host.trim().isEmpty() || uri.getRawUserInfo() != null || uri.getPort() > 65535 || uri.getPort() == 0) {
            return Texts.AI_URL_NEEDS_HOST.toString();
        }
        String s = scheme.toLowerCase(Locale.ROOT);
        if ("https".equals(s)) return null;
        if ("http".equals(s)) {
            if (isPrivateNetworkHost(host)) return null;
            return Texts.AI_PUBLIC_HTTP_REFUSED.toString();
        }
        return Texts.AI_UNSUPPORTED_SCHEME.toString();
    }

    /** True when host refers strictly to loopback, RFC 1918 LAN IPv4, IPv6 ULA/loopback, or local LAN suffix. */
    static boolean isPrivateNetworkHost(String rawHost) {
        if (rawHost == null) return false;
        String h = rawHost.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]") && h.length() > 2) {
            h = h.substring(1, h.length() - 1);
        }
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty()) return false;
        if ("localhost".equals(h) || "ip6-localhost".equals(h)) return true;
        if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return true;
        // IPv6 loopback or Unique Local Address (fc00::/7 -> fc.. / fd..)
        if (h.indexOf(':') >= 0) {
            if (!h.matches("[0-9a-f:]+")) return false;
            try {
                byte[] bytes = InetAddress.getByName(h).getAddress();  // numeric IPv6 literal; no name lookup
                return bytes.length == 16 && (InetAddress.getByAddress(bytes).isLoopbackAddress() || (bytes[0] & 0xfe) == 0xfc);
            } catch (UnknownHostException invalid) { return false; }
        }
        // Strict numeric IPv4 parsing
        String[] parts = h.split("\\.", -1);
        if (parts.length != 4) return false;
        int[] oct = new int[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return false;
            oct[i] = Integer.parseInt(parts[i]);
            if (oct[i] > 255) return false;
        }
        if (oct[0] == 127) return true;                                // 127.0.0.0/8 loopback
        if (oct[0] == 10) return true;                                 // 10.0.0.0/8 RFC 1918
        if (oct[0] == 192 && oct[1] == 168) return true;               // 192.168.0.0/16 RFC 1918
        return oct[0] == 172 && oct[1] >= 16 && oct[1] <= 31;          // 172.16.0.0/12 RFC 1918
    }

    private static URI endpoint(String url) {
        try { return new URI(url == null || url.isEmpty() ? DEFAULT_URL : url); }
        catch (URISyntaxException invalid) { return null; }
    }

    static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        return h.equals("localhost") || h.equals("ip6-localhost") || h.equals("[::1]") || h.equals("::1")
            || (h.matches("127(?:\\.[0-9]{1,3}){3}") && isPrivateNetworkHost(h));
    }

    static boolean isLoopbackUrl(String url) {
        URI uri = endpoint(url);
        return uri != null && isLoopbackHost(uri.getHost());
    }

    static boolean allLoopback(InetAddress[] addresses) {
        for (InetAddress address : addresses) if (!address.isLoopbackAddress()) return false;
        return addresses.length > 0;
    }

    static boolean unencryptedLan(String url) {
        URI uri = endpoint(url);
        return uri != null && "http".equalsIgnoreCase(uri.getScheme()) && !isLoopbackUrl(url);
    }

    static boolean isPrivateNetworkUrl(String rawUrl) {
        URI uri = endpoint(rawUrl);
        return uri != null && isPrivateNetworkHost(uri.getHost());
    }

    static boolean requiresApiKey(String rawUrl) { return !isPrivateNetworkUrl(rawUrl); }

    static String endpointOrigin(String rawUrl) {
        URI uri = endpoint(rawUrl);
        if (uri == null || uri.getHost() == null || uri.getScheme() == null) return "";
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        boolean standard = port < 0 || ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
        return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (standard ? "" : ":" + port);
    }

    static String endpointHostLabel(String rawUrl) {
        URI uri = endpoint(rawUrl);
        if (uri == null || uri.getHost() == null) return "";
        return uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
    }

    /** Scrubs the API key and any echoed Bearer tokens from error strings before displaying or logging. */
    static String sanitizeError(String message, String apiKey) {
        String trimmed = apiKey == null ? "" : apiKey.trim();
        String out = message == null ? "" : message;
        if (trimmed.length() >= 4) out = out.replace(trimmed, "[REDACTED]");
        return BEARER_SCRUB.matcher(out).replaceAll("Bearer [REDACTED]");
    }

    static String maskedKey(String k) {
        if (k == null) k = "";
        if (k.isEmpty()) return Texts.AI_NOT_SET.toString();
        if (k.length() <= 10) return "••••" + k.substring(Math.max(0, k.length() - 3));
        return k.substring(0, 6) + "…" + k.substring(k.length() - 4);
    }

    static final class Report {
        long createdUnixMs;
        String model = "", analysisText = "";
        Map<String, Object> structured;
        int promptTokens, completionTokens;
        transient boolean persisted = true;

        Map<String, Object> json() {
            Map<String,Object> data = Json.of("version", structured == null ? 1 : 2, "created_unix_ms", createdUnixMs,
                "model", model, "analysis_text", analysisText, "prompt_tokens", promptTokens, "completion_tokens", completionTokens);
            if (structured != null) data.put("structured", structured);
            return data;
        }
    }

    static Map<String,Object> tryParseStructured(String raw) {
        if (raw == null) return null;
        int from = raw.indexOf('{'), to = raw.lastIndexOf('}');
        if (from < 0 || to <= from) return null;
        try {
            Map<String,Object> data = Json.object(raw.substring(from,to+1));
            return structured(data) ? data : null;
        } catch (Json.Bad ignored) { return null; }
    }

    private static boolean structured(Map<String,Object> data) {
        return data != null && (!Json.str(data,"headline","").trim().isEmpty() || !Json.str(data,"overview","").trim().isEmpty());
    }

    static List<?> list(Map<String,Object> data, String field) {
        Object value = data == null ? null : data.get(field);
        return value instanceof List ? (List<?>)value : Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    static Map<String,Object> object(Object o) { return o instanceof Map ? (Map<String,Object>)o : Collections.emptyMap(); }
    static String plainTextFromStructured(Map<String,Object> s) {
        if (s == null) return "";
        List<String> lines = new ArrayList<>();
        paragraph(lines,s,"headline","");
        paragraph(lines,s,"overview","");
        paragraph(lines,s,"physiology_axis",Texts.AI_BODY_PHYSIOLOGY.toString());
        paragraph(lines,s,"practice_axis",Texts.AI_INNER_PRACTICE.toString());
        List<?> timeline = list(s,"timeline");
        if (!timeline.isEmpty()) {
            lines.add(Texts.AI_SESSION_PROGRESSION.toString());
            for (Object value : timeline) {
                Map<String,Object> item = object(value);
                if (item.isEmpty()) continue;
                String tag = Json.str(item,"tag",""), desc = Json.str(item,"description","");
                lines.add("• " + Json.str(item,"range","") + (tag.isEmpty() ? "" : " · "+tag) + (desc.isEmpty() ? "" : ": "+desc));
            }
        }
        paragraph(lines,s,"alignment",Texts.AI_COMPARED_WITH_YOUR_OBSERVATION.toString());
        paragraph(lines,s,"signature_insights",Texts.AI_PERSONAL_SIGNATURE.toString());
        List<?> questions = list(s,"questions_for_you");
        if (!questions.isEmpty()) {
            lines.add(Texts.AI_QUESTIONS_TO_CHECK.toString());
            for (Object q : questions) if (q instanceof String && !((String)q).trim().isEmpty()) lines.add("• "+((String)q).trim());
        }
        paragraph(lines,s,"next_experiment",Texts.AI_NEXT_EXPERIMENT.toString());
        return String.join("\n",lines);
    }

    private static void paragraph(List<String> lines, Map<String,Object> data, String field, String prefix) {
        String value = Json.str(data,field,"").trim();
        if (!value.isEmpty()) lines.add(prefix+value);
    }

    /** Strips stray markdown tokens from single-line strings in structured JSON. */
    static String cleanInline(String raw) {
        if (raw == null) return "";
        return raw.replace("**", "").replace("__", "").replace("`", "").trim();
    }

    private static Report read(File f) {
        if (f == null || !f.isFile()) return null;
        try {
            Map<String,Object> data = Json.object(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            Report r = new Report();
            r.analysisText = Json.str(data,"analysis_text","");
            r.structured = Json.obj(data,"structured");
            if (!structured(r.structured)) r.structured = tryParseStructured(r.analysisText);
            if (r.structured == null && r.analysisText.trim().isEmpty()) return null;
            if (r.analysisText.trim().isEmpty()) r.analysisText = plainTextFromStructured(r.structured);
            r.model = Json.str(data,"model","");
            r.createdUnixMs = Json.lng(data,"created_unix_ms",0);
            r.promptTokens = Json.integer(data,"prompt_tokens",0);
            r.completionTokens = Json.integer(data,"completion_tokens",0);
            return r;
        } catch (IOException | Json.Bad | RuntimeException unreadable) { return null; }
    }

    static Report loadAnalysis(File log) {
        Report r = read(Review.companion(log,".analysis.json"));
        return isLocal(r) ? null : r;
    }

    static Report loadLocalReport(File log) {
        Report r = read(Review.companion(log,".local_report.json"));
        if (r != null) return r;
        Report legacy = read(Review.companion(log,".analysis.json"));
        return isLocal(legacy) ? legacy : null;
    }

    private static boolean isLocal(Report r) { return r != null && r.model.startsWith("local-deterministic"); }

    static boolean hasAnyReport(File log) {
        File ai = Review.companion(log,".analysis.json"), local = Review.companion(log,".local_report.json");
        return ai != null && (ai.isFile() && ai.length() > 10 || local.isFile() && local.length() > 10);
    }

    private static boolean write(File log, File target, Report r) {
        return Review.writeCompanion(log, target, r.json(), () -> {
            if (target.isFile() && read(target) == null) Review.keepCorrupt(target);
        });
    }

    static boolean saveAnalysis(File log, Report r) {
        if (r == null) return false;
        synchronized (Review.class) {
            File ai = Review.companion(log,".analysis.json"), local = Review.companion(log,".local_report.json");
            Report legacy = read(ai);
            if (isLocal(legacy) && read(local) == null && !write(log,local,legacy)) return r.persisted = false;
            return r.persisted = write(log,ai,r);
        }
    }

    static boolean saveLocalReport(File log, Report r) {
        if (r == null) return false;
        synchronized (Review.class) { return r.persisted = write(log,Review.companion(log,".local_report.json"),r); }
    }

    static boolean needsReviewSave(File file, Review review, long durationMs) {
        if (!review.hasContent()) return false;
        Review saved = Review.load(file);
        if (saved == null) return true;
        saved.ensureDefaultSegments(durationMs);
        return !saved.json(0).equals(review.json(0));
    }

    static Map<String,Object> buildPayload(Summary s, Review r, List<File> history, File current, File running) {
        return AiPayload.build(s,r,history,current,running);
    }
    static Report executeRequest(String apiUrl, String apiKey, String apiKeyOrigin, String model,
                                 String effort, String systemPrompt, String userContent) throws IOException {
        String invalid = validateEndpointUrl(apiUrl);
        if (invalid != null) throw new IOException(invalid);
        if (apiUrl == null || apiUrl.isEmpty()) apiUrl = DEFAULT_URL;
        if (unencryptedLan(apiUrl) && apiKey != null && !apiKey.trim().isEmpty())
            throw new IOException(Texts.AI_HTTP_KEY.toString());
        String cleanKey = resolveKeyForOrigin(apiKey, apiKeyOrigin, apiUrl);
        if (requiresApiKey(apiUrl) && cleanKey.isEmpty())
            throw new IOException(Texts.AI_KEY_REQUIRED.toString());
        HttpURLConnection conn = null;
        try {
            URL url = new URL(apiUrl);
            String eff = "openrouter.ai".equalsIgnoreCase(url.getHost()) && effort != null && !effort.trim().isEmpty() ? effort.trim() : "off";
            Map<String,Object> body = Json.of("model", model, "messages", Arrays.asList(
                Json.of("role","system","content",systemPrompt), Json.of("role","user","content",userContent)));
            if (!"off".equals(eff)) body.put("reasoning",Json.of("effort",eff));
            if (isLoopbackUrl(apiUrl)) {
                if (!allLoopback(InetAddress.getAllByName(url.getHost()))) throw new IOException(Texts.AI_HTTP_KEY.toString());
                conn = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            } else {
                conn = (HttpURLConnection) url.openConnection();
            }
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(180_000);
            conn.setDoOutput(true);
            if (!cleanKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + cleanKey);
            }
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (!isPrivateNetworkUrl(apiUrl)) {
                conn.setRequestProperty("HTTP-Referer", "https://fourthway.local");
                conn.setRequestProperty("X-Title", "Fourth Way BrainLink");
            }

            byte[] reqBytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) { out.write(reqBytes); }
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) throw new IOException(Texts.AI_REDIRECT_REFUSED.toString());
            if (code < 200 || code >= 300) {
                String detail = sanitizeError(readAll(conn.getErrorStream(), 65_536),apiKey);
                try { detail = Json.str(object(Json.object(detail).get("error")),"message",detail); } catch (Json.Bad ignored) { }
                detail = sanitizeError(detail,apiKey);
                throw new IOException("HTTP " + code + (detail.isEmpty() ? "" : ": " + detail.substring(0,Math.min(300,detail.length()))));
            }
            Map<String,Object> response = Json.object(readAll(conn.getInputStream(), 2 * 1024 * 1024));
            List<?> choices = list(response,"choices");
            Object content = choices.isEmpty() ? null : object(object(choices.get(0)).get("message")).get("content");
            StringJoiner parts = new StringJoiner("\n");
            if (content instanceof List) for (Object part : (List<?>)content) {
                String t = part instanceof String ? (String)part : Json.str(object(part),"text","");
                if (!t.isEmpty()) parts.add(t);
            }
            String text = (content instanceof String ? (String)content : parts.toString()).trim();
            if (text.isEmpty()) throw new IOException(Texts.AI_EMPTY_RESPONSE.toString());
            Report r = new Report();
            r.createdUnixMs = System.currentTimeMillis();
            r.model = Json.str(response,"model",model) + ("off".equals(eff) ? "" : " (" + eff + ")");
            r.structured = tryParseStructured(text);
            r.analysisText = r.structured == null ? text : plainTextFromStructured(r.structured);
            Map<String,Object> usage = object(response.get("usage"));
            r.promptTokens = Json.integer(usage,"prompt_tokens",0);
            r.completionTokens = Json.integer(usage,"completion_tokens",0);
            return r;
        } catch (IOException | Json.Bad | RuntimeException failed) {
            throw new IOException(sanitizeError(failed.getMessage(),apiKey));
        } finally { if (conn != null) conn.disconnect(); }
    }
    static String readAll(InputStream in, int maxBytes) throws IOException {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) != -1) {
                if (n > maxBytes - out.size()) throw new IOException(Texts.AI_RESPONSE_LIMIT + " (" + maxBytes + ")");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
