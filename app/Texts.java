package gr.fourthway.brainlink2;

import java.util.Locale;

/**
 * Every word the app shows, in Greek and in English, and the three ways a value is printed. There is
 * no Android here, so the suite can check that no text is missing in either language. The meanings
 * are those of the plan (README, section 5), the same words as on the PC's page.
 */
final class Texts {
    static volatile boolean greek = true;

    /** One text in both languages. */
    static final class T {
        final String el, en;

        T(String el, String en) {
            this.el = el;
            this.en = en;
        }

        @Override public String toString() { return greek ? el : en; }
    }

    static final T APP = new T("Τέταρτος Δρόμος 2", "Fourth Way 2");
    static final T TEST_BUILD = new T("ΔΟΚΙΜΗ: ψεύτικο headset", "TEST: stand-in headset");
    static final T PRACTICE = new T("Άσκηση", "Practice");
    static final T HISTORY = new T("Ιστορικό", "History");
    static final T INSIGHTS = new T("Αναλύσεις", "Insights");
    static final T JOURNAL = new T("Ημερολόγιο", "Journal");
    static final T SETTINGS = new T("Ρυθμίσεις", "Settings");

    // The first app's look: its header, its skins and its waveform.
    static final T TEST_NAME = new T("ΤΔ2 δοκιμή", "FW2 test");
    static final T SKIN_SWITCH = new T("Αλλαγή όψης", "Switch skin");
    static final T SKINS_TITLE = new T("Εμφάνιση & Όψη", "Appearance & Skins");
    static final T SKINS_CHOOSE = new T("Διάλεξε την αισθητική της εφαρμογής", "Choose your instrument look");
    static final T SKINS_NOTE = new T("Κάθε όψη αλλάζει παλέτα, φωτεινότητα, γραφήματα 512 Hz και τυπογραφία ακαριαία, χωρίς να διακόπτει την καταγραφή.",
        "Each skin adapts palette, luminance, 512 Hz charts, and typography instantly without interrupting recording.");
    static final T SKIN_LIGHT = new T("Φως", "Light");
    static final T SKIN_DARK = new T("Σκοτάδι", "Dark");
    static final T CLOSE = new T("Κλείσιμο", "Close");
    static final T PILL_LINKED = new T("Συνδ.", "Linked");
    static final T PILL_OFF = new T("Εκτός", "Offline");
    static final T PILL_SCANNING = new T("Αναζήτηση…", "Searching…");
    static final T WAVE_WAITING = new T("Αναμονή κυματομορφής EEG…", "Waiting for the EEG trace…");
    static final T BADGE_CLEAN = new T("● Καθαρή επαφή (0/200)", "● Clean contact (0/200)");
    static final T BADGE_CONTACT = new T("● Επαφή ", "● Contact ");
    static final T BADGE_STREAM = new T("● Ροή 512 Hz", "● 512 Hz stream");
    static final T KIND = new T("Είδος άσκησης", "Kind of exercise");
    static final T LENGTH = new T("Διάρκεια", "Length");

    // The link.
    static final T LINK_OFF = new T("Το headset δεν είναι συνδεδεμένο", "The headset is not connected");
    static final T LINK_SCANNING = new T("Αναζήτηση headset…", "Looking for the headset…");
    static final T LINK_CONNECTING = new T("Σύνδεση…", "Connecting…");
    static final T LINK_STREAMING = new T("Συνδεδεμένο", "Connected");
    static final T LINK_RECONNECTING = new T("Επανασύνδεση…", "Reconnecting…");
    static final T LINK_NOT_FOUND = new T("Δεν βρέθηκε headset. Είναι ανοιχτά το Bluetooth και το headset; Κλείσε κάθε άλλη εφαρμογή BrainLink.",
        "No headset was found. Are Bluetooth and the headset on? Close any other BrainLink app.");
    static final T LINK_LOST = new T("Η σύνδεση δεν έγινε ή χάθηκε. Είναι ανοιχτά το Bluetooth και το headset;",
        "The link could not be made or was lost. Are Bluetooth and the headset on?");
    static final T NEED_BLUETOOTH = new T("Χρειάζεται η άδεια «Κοντινές συσκευές» για το Bluetooth.", "The Nearby devices permission is needed for Bluetooth.");
    static final T NOT_NOW = new T("Το Android δεν επέτρεψε την καταγραφή τώρα. Πάτησε ξανά Έναρξη.", "Android did not allow the recording now. Tap Start again.");
    static final T STOP_RECORDING_FIRST = new T("Σταμάτησε πρώτα την καταγραφή.", "Stop the recording first.");
    static final T ENDED = new T("Η καταγραφή τελείωσε.", "The recording has ended.");
    static final T CONNECT = new T("Σύνδεση", "Connect");
    static final T DISCONNECT = new T("Αποσύνδεση", "Disconnect");

    // The fit check.
    static final T NO_SAMPLES = new T("Δεν έρχεται σήμα από το headset", "No signal is coming from the headset");
    static final T BATTERY = new T("Μπαταρία", "Battery");

    // SignalPane 59-210, 275-292, 326-452; LiveSpectrumView 84-132 and Strings 79-85.
    static final String DASH = "—";
    static final T LIVE = new T("Ζωντανά", "Live"), LIVE_OFF = new T("BrainLink Pro · Εκτός σύνδεσης", "BrainLink Pro · Disconnected");
    static final T WAVE_CONNECT = new T("Συνδέσου με το BrainLink Pro για ζωντανό σήμα", "Connect the BrainLink Pro for a live signal");
    static final T BLIND_TITLE = new T("Τυφλή καταγραφή σε εξέλιξη", "Blind recording active");
    static final T BLIND_BODY = new T("Για να παραμείνουν αμερόληπτα τα δεδομένα, η κυματομορφή, οι ζώνες EEG, το IAF και οι δείκτες Chip είναι κρυμμένα όσο τρέχει η συνεδρία. Εδώ ελέγχεις ελεύθερα σύνδεση, μπαταρία, επαφή (0/200) και 512 Hz.",
        "To keep study data unbiased, the waveform, EEG bands, IAF and Chip indices are hidden while recording. You can freely check link, battery, contact (0/200) and 512 Hz here.");
    static final T BACK_RECORDING = new T("Πίσω στην καταγραφή →", "Back to recording →");
    static final T LIVE_SPECTRUM = new T("Ζωντανό Φάσμα Κυμάτων", "Live Brainwave Spectrum");
    static final T[] LIVE_MODES = {new T("512 Hz · Ζώνες", "512 Hz · Bands"), new T("Φάσμα 1–45 Hz", "FFT 1–45 Hz"), new T("Chip (8 ζώνες)", "Chip (8 bands)")};
    static final T[] LIVE_CAPTIONS = {new T("Καθαρό φάσμα από τα 512 Hz.", "Clean 512 Hz spectrum."),
        new T("Ζωντανή καμπύλη ισχύος 1–45 Hz. Η πράσινη γραμμή δείχνει την προσωπική σου κορυφή Άλφα (IAF).", "Live 1–45 Hz power curve. The green line marks your Individual Alpha Frequency peak (IAF)."),
        new T("Ακατέργαστες 8 ζώνες του TGAM chip (λογαριθμική κλίμακα, όπως στο Basic Detection).", "Raw 8 TGAM chip bands (log-scaled, matching Basic Detection).")};
    static final T SPEC_CONNECT = new T("Σύνδεσε το BrainLink Pro για ζωντανό φάσμα", "Connect BrainLink Pro for live spectrum");
    static final T[] SPEC_WAIT = {new T("Αναμονή 2–3″ καθαρού 512 Hz σήματος…", "Waiting for 2–3s of clean 512 Hz signal…"),
        new T("Αναμονή καθαρού 512 Hz φάσματος FFT…", "Waiting for clean 512 Hz FFT spectrum…"),
        new T("Αναμονή πακέτου 8 ζωνών από το chip…", "Waiting for 8-band packet from chip…")};
    static final T[] LIVE_BANDS = {new T("Δέλτα", "Delta"), new T("Θήτα", "Theta"), new T("χ.Άλφα", "L.α"), new T("υ.Άλφα", "H.α"),
        new T("χ.Βήτα", "L.β"), new T("υ.Βήτα", "H.β"), new T("Γάμμα", "Gamma"), new T("EMG", "EMG")};
    static final T LIVE_INDICES = new T("Αναλυτικοί Δείκτες (512 Hz & Σώμα)", "Detailed Indices (512 Hz & Body)");
    static final T[] LIVE_LABELS = {new T("Επαφή", "Contact"), new T("Ρυθμός", "Rate"), new T("Καθαρότητα", "Clarity"),
        new T("Άλφα / Θήτα", "Alpha / Theta"), new T("Βήτα / Άλφα", "Beta / Alpha"), new T("Κορυφή IAF", "Peak IAF"),
        new T("Μέτωπο EMG", "Forehead EMG"), new T("Μάτια /10s", "Eyes /10s"), new T("Κίνηση κεφ.", "Head motion")};
    static final T[] LIVE_HINTS = {new T("0 = τέλεια", "0 = ideal"), new T("στόχος 512", "target 512"), new T("1/f & θόρυβος", "1/f & noise"),
        new T("εγρήγορση/νύστα", "alert/drowsy"), new T("ένταση/ηρεμία", "arousal/calm"), new T("κλίση 1/f", "1/f tilt"),
        new T("μύες μετώπου", "muscle tone"), new T("βλεφ. / κιν. ματιών", "eye/blink swings"), new T("°/δλ.", "deg/s")};
    static final T[] LIVE_CLARITY = {new T(DASH, DASH), new T("Καθαρό", "Clean"), new T("Ήπιος", "Mild"), new T("Θόρυβος", "Noisy")};
    static final T SUBWINDOWS = new T("καθαρά υπο-παρ.", "clean sub-win"), JAW = new T("σφίξιμο σαγονιού!", "jaw clench!");
    static final T NO_PEAK = new T("χωρίς κορυφή α", "no α peak"), ALPHA_PEAK = new T("κορυφή Άλφα", "alpha peak");
    static final T HEAD_ANGLES = new T("Στάση κεφαλιού (μοίρες):  Πάνω-κάτω %.0f°  ·  Στροφή %.0f°  ·  Πλάγια %.0f°",
        "Head posture (deg):  Pitch %.0f°  ·  Yaw %.0f°  ·  Roll %.0f°");
    static final T HEAD_WAIT = new T("Στάση κεφαλιού: αναμονή καθαρής επαφής για γωνίες 3 αξόνων.", "Head posture: waiting for clean contact for 3-axis angles.");
    static final T CHIP_INDICES = new T("Έτοιμοι Δείκτες Chip (0–100 · Ενδεικτικοί)", "Built-in Chip Indices (0–100 · Indicative)");
    static final T CHIP_BODY = new T("Όπως εμφανίζονται στο Basic Detection — χρήσιμοι για γρήγορη ματιά, αλλά επηρεάζονται από σφίξιμο μετώπου.",
        "Same indicators shown in Basic Detection — handy at a glance, though affected by forehead tension.");
    static final T[] CHIP_GAUGES = {new T("Attention (Προσοχή chip)", "Attention (chip focus)"), new T("Meditation (Χαλάρωση chip)", "Meditation (chip calm)"),
        new T("AP (Δείκτης διέγερσης chip)", "AP (chip arousal)")};
    static final T PACKETS = new T("Πακέτα: Raw %d · Sum %d · Στάση %d", "Packets: Raw %d · Sum %d · Posture %d");
    static final T LIVE_SETTINGS = new T("AI · Ρυθμίσεις →", "AI · Settings →");
    static final T CONTACT_GOOD = new T("Καλή", "Good"), CONTACT_NONE = new T("Χωρίς επαφή", "No contact"),
        CONTACT_NOISE = new T("Παρεμβολή", "Noise"), CONTACT_WAIT = new T("Αναμονή…", "Waiting…");

    static String liveContact(boolean up, int poor) {
        return (!up ? PILL_OFF : poor == 0 ? CONTACT_GOOD : poor == 200 ? CONTACT_NONE : poor > 0 ? CONTACT_NOISE : CONTACT_WAIT).toString();
    }

    static String liveNumber(double value, String format) {
        return Double.isNaN(value) ? DASH : String.format(Locale.ROOT, format, value);
    }

    // What he chooses before Start.
    static final T SITTING = new T("Κάθισμα", "Sitting");
    static final T DAY = new T("Ημέρα", "Day");
    static final T EYES_CLOSED = new T("Μάτια κλειστά", "Eyes closed");
    static final T EYES_OPEN = new T("Μάτια ανοιχτά", "Eyes open");
    static final T START = new T("Έναρξη", "Start");
    static final T STOP = new T("Τέλος", "Stop");

    // While it runs.
    static final T RECORDING = new T("Καταγράφεται", "Recording");
    static final T SIGNAL_LOST = new T("Το σήμα χάθηκε", "The signal is lost");
    static final T ACTIVITY = new T("Τι κάνω τώρα;", "What am I doing now?");
    /** The first app's activity ids, with its names. */
    static final String[] ACTIVITY_IDS = {"computer", "reading", "walking", "talking", "rest", "practice", "other"};
    static final T[] ACTIVITIES = {new T("Υπολογιστής", "Computer"), new T("Διάβασμα", "Reading"), new T("Περπάτημα", "Walking"),
        new T("Ομιλία / Κουβέντα", "Talking"), new T("Χαλάρωση", "Resting"), new T("Άσκηση / Παρουσία", "Practice"), new T("Άλλο", "Other")};

    // Research, in the first app's words (PracticePane and PracticeLog).
    static final T RESEARCH = new T("Έρευνα", "Research");
    static final T RESEARCH_WHICH = new T("Ποια συνεδρία", "Which session");
    static final T[] RESEARCH_KINDS = {new T("Α · Αίσθηση, καθιστός", "A · Sensing, sitting"), new T("Β · Διπλή προσοχή, με ανάγνωση", "B · Double attention, reading")};
    static final T[] RESEARCH_KIND_NOTES = {
        new T("Κάθεσαι ήσυχα. Στα διαστήματα «αίσθηση» κρατάς την προσοχή στο σημείο, από μέσα. Στα «όπως συνήθως» κάθεσαι όπως πάντα, με ίδια στάση και ίδια μάτια.",
            "Sit quietly. In \"sensing\" keep attention on the place from inside. In \"as usual\" sit as always, same posture and same eyes."),
        new T("Διαβάζεις σε όλη τη διάρκεια. Στα διαστήματα «αίσθηση» κρατάς μαζί και την αίσθηση του σημείου. Στα «όπως συνήθως» απλώς διαβάζεις.",
            "Read all the way through. In \"sensing\" also keep the sensing of the place. In \"as usual\" just read.")};
    static final T PLACE = new T("Σημείο του σώματος", "Place in the body");
    static final T BELLY = new T("Κοιλιά", "Belly");
    static final T SIGNALS = new T("Τα σήματα", "The signals");
    static final T SCHEDULE = new T("%d διαστήματα × %s (τυχαία σειρά, +%d″ προετοιμασία). ", "%d stretches × %s (random order, +%d″ lead-in). ");
    static final T TEST_SCHEDULE = new T("%d διαστήματα × %s (δοκιμαστικό, +%d″ προετοιμασία). ", "%d stretches × %s (test build, +%d″ lead-in). ");
    static final T SIGNALS_NOTE = new T("Μία μακριά δόνηση: αίσθηση. Δύο δονήσεις: όπως συνήθως. Τρεις: τέλος. Δουλεύουν και στο αθόρυβο.",
        "One long vibration: sensing. Two vibrations: as usual. Three: the end. They also work on silent.");
    static final T SIGNAL_EFFORT = new T("Σήμα: αίσθηση", "Signal: sensing");
    static final T SIGNAL_USUAL = new T("Σήμα: συνήθως", "Signal: as usual");
    static final T ONE_THING = new T("Το μόνο που κάνεις", "The one thing you do");
    static final T ONE_THING_NOTE = new T("Όταν πιάσεις ότι η προσοχή είχε φύγει από το σημείο, πάτα μία φορά ένα πλήκτρο έντασης και γύρνα. Η οθόνη μπορεί να είναι κλειδωμένη.",
        "When you catch that attention had left the place, press a volume key once and come back. The screen may be locked.");
    static final T CONNECT_FIRST = new T("Σύνδεσε πρώτα το BrainLink Pro.", "Connect the BrainLink Pro first.");
    static final T RESEARCH_NEEDS_LINK = new T("Η συνεδρία έρευνας θέλει το BrainLink Pro συνδεδεμένο. Πάτα «Σύνδεση» επάνω και περίμενε καλή επαφή.",
        "A research session needs the BrainLink Pro connected. Tap \"Connect\" above and wait for good contact.");
    static final T STOP_ASK = new T("Να σταματήσει η συνεδρία τώρα; Ό,τι γράφτηκε αποθηκεύεται, αλλά μια μισή συνεδρία δεν μετρά στις οκτώ.",
        "Stop the session now? What was recorded is saved, but half a session does not count towards the eight.");
    static final T STOP_YES = new T("Διακοπή", "Stop");
    static final T KEEP_GOING = new T("Συνέχεια", "Keep going");
    static final T RESEARCH_A = new T("Έρευνα Α · ", "Research A · ");
    static final T RESEARCH_B = new T("Έρευνα Β · ", "Research B · ");
    static final T PLUS_READING = new T(" + ανάγνωση", " + reading");
    static final T READING = new T("Ανάγνωση", "Reading");
    static final T REMAINING = new T("Απομένουν", "Remaining");
    static final T LEAD_IN = new T("Προετοιμασία", "Lead-in");
    static final T SENSING = new T("Αίσθηση", "Sensing");
    static final T AS_USUAL = new T("Όπως συνήθως", "As usual");
    static final T STRETCH = new T("Διάστημα %d από %d", "Stretch %d of %d");
    static final T[] DO_NOW = {new T("Κάθισε όπως πάντα, χωρίς καμία προσπάθεια. Ίδια στάση, ίδια μάτια.", "Sit as always, with no effort. Same posture, same eyes."),
        new T("Νιώσε το σημείο από μέσα και κράτα την προσοχή εκεί όσο περισσότερο μπορείς.", "Sense the place from inside and keep the attention there as long as you can."),
        new T("Διάβασε όπως πάντα, χωρίς καμία προσπάθεια.", "Read as always, with no effort."),
        new T("Συνέχισε να διαβάζεις και κράτα μαζί την αίσθηση του σημείου, από μέσα.", "Keep reading and keep the sensing of the place with it, from inside.")};
    static final T CATCHES = new T("Πιασίματα: ", "Catches: ");
    static final T CAUGHT = new T("Το έπιασα: η προσοχή είχε φύγει", "Caught it: the attention had left");
    static final T CAUGHT_SHORT = new T("Το έπιασα", "Caught it");
    static final T CAUGHT_NOTE = new T("Πάτα το μόλις το καταλάβεις, και γύρνα στο σημείο. Το ίδιο κάνει ένα πλήκτρο έντασης, και με κλειδωμένη οθόνη.",
        "Press it the moment you notice, and come back to the place. A volume key does the same, with the screen locked too.");

    // PracticePane 118-327, 407-420, 465-504, 952-1043 and DayPane 69-165, 191-200, 312-327.
    static final T BRAINLINK = new T("BrainLink Pro", "BrainLink Pro"), SIGNAL = new T("Σήμα", "Signal");
    static final T LINK_CONTACT = new T("Συνδεδεμένο · επαφή: ", "Connected · contact: ");
    static final T OFFLINE = new T("Εκτός σύνδεσης", "Not connected"), CANCEL_STEP = new T("Ακύρωση", "Cancel");
    static final T DAY_RUNNING = new T("Καταγραφή ημέρας σε εξέλιξη", "All-Day monitor running");
    static final T DAY_BANNER = new T("Τρέχει η Καταγραφή Ημέρας (%s). Κλείσε την ημέρα (αποθηκεύεται κανονικά) αν θέλεις να ξεκινήσεις ξεχωριστή άσκηση/κάθισμα.",
        "All-Day monitor is running (%s). Save and close the day log if you want to start a separate sitting/exercise.");
    static final T BACK_DAY = new T("Πίσω στην Ημέρα", "Back to Day"), SAVE_DAY_PRACTICE = new T("Κλείσιμο ημέρας & άσκηση", "Save day & practice");
    static final T SWITCH_ASK = new T("Να κλείσει και να αποθηκευτεί η καταγραφή της ημέρας, ώστε να ξεκινήσει άσκηση;", "Finish and save today's recording, to start a practice?");
    static final T FINISH_DAY = new T("Κλείσιμο ημέρας", "Finish the day"), KEEP_DAY = new T("Συνέχεια ημέρας", "Keep recording");
    static final T PRACTICE_AIM_DAY = new T("Σκοπός ημέρας", "Aim of the day");
    static final T COMPARISON = new T("Σύγκριση", "Comparison");
    static final T[] KINDS = {RESEARCH, SITTING, new T("Σημείο στο σώμα", "Point in the body"), COMPARISON, new T("Δική μου", "My own")};
    static final T[] KIND_NOTES = {
        new T("Συνεδρία μέτρησης (4–10 λεπτά). Εναλλάσσονται μόνα τους διαστήματα «αίσθηση» και «όπως συνήθως», για να χτιστεί προσωπικό μοντέλο.",
            "A measuring session (4–10 min). Stretches of \"sensing\" and \"as usual\" alternate automatically to build a personal model."),
        new T("Ήσυχο κάθισμα με χρονόμετρο. Μετά το τέλος βλέπεις τις φάσεις του σήματος, σχολιάζεις και κάνεις ανάλυση AI.",
            "Quiet sitting with a timer. Afterward you see the signal phases, reflect, and run AI analysis."),
        new T("Κρατάς την προσοχή σε ένα σημείο του σώματος ενώ κάνεις κάτι άλλο. Στο τέλος δονείται και ανοίγει η ανασκόπηση.",
            "Keep attention on one point of the body while doing something else. At the end it vibrates and opens the review."),
        new T("Η ίδια δραστηριότητα όπως συνήθως, χωρίς προσπάθεια. Χρησιμεύει για σύγκριση.", "The same activity as usual, with no effort. Serves as a comparison."),
        new T("Δική σου άσκηση. Γράψε τον σκοπό της παρακάτω.", "Your own exercise. Write its aim below.")};
    static final T RESEARCH_PLACE = new T("π.χ. Κοιλιά", "e.g. Belly"), RESEARCH_LENGTH = new T("Διάρκεια (έως 10 λεπτά)", "Length (up to 10 min)");
    static final T CHOOSE_RESEARCH_LENGTH = new T("Διάλεξε από 4 έως 10 λεπτά (τυχαία σειρά διαστημάτων). ", "Choose from 4 to 10 minutes (random order of stretches). ");
    static final T READY = new T("Ετοιμάσου", "Get ready"), STARTING_IN = new T("Ξεκινά σε ", "Starting in ");
    static final T[] LEAD_NOTES = {new T("Κάθισε άνετα. Το πρώτο σήμα έρχεται σε λίγα δευτερόλεπτα.", "Sit comfortably. The first signal comes in a few seconds."),
        new T("Άνοιξε αυτό που θα διαβάσεις. Το πρώτο σήμα έρχεται σε λίγα δευτερόλεπτα.", "Open what you will read. The first signal comes in a few seconds.")};
    static final T OBS_POINT = new T("Σημείο παρατήρησης", "Point of observation"), FREE_POINT = new T("Ελεύθερο σημείο", "Free point");
    static final T[] BODY_POINTS = {BELLY, new T("Παλάμες / Δάχτυλα", "Palms / Fingers"), new T("Πέλματα / Βήμα", "Soles / Step"),
        new T("Πρόσωπο / Σαγόνι", "Face / Jaw"), new T("Στέρνο / Αναπνοή", "Chest / Breath"), new T("Όλο το σώμα", "Whole body"), new T("Άλλο…", "Other…")};
    static final T POINT_HINT = new T("Ποιο σημείο του σώματος;", "Which point of the body?");
    static final T ACTIVITY_LABEL = new T("Δραστηριότητα", "Activity"), OTHER_ACTIVITY = new T("Άλλη δραστηριότητα", "Other activity");
    static final T[] PRACTICE_ACTIVITIES = {READING, new T("Εργασία σε υπολογιστή", "Computer work"), ACTIVITIES[2], new T("Καθημερινή πράξη", "Everyday task"), new T("Άλλη…", "Other…")};
    static final T ACTIVITY_HINT = new T("Ποια δραστηριότητα;", "Which activity?");
    static final T CUSTOM_TIME = new T("Δικός μου…", "Custom…"), MIN_UNIT = new T(" λεπτά", " min");
    static final T MIN_HINT = new T("Λεπτά (1 έως 60)", "Minutes (1 to 60)"), RESEARCH_MIN_HINT = new T("Λεπτά (4 έως 10)", "Minutes (4 to 10)");
    static final T BAD_MIN = new T("Δώσε χρόνο από 1 έως 60 λεπτά.", "Enter a time from 1 to 60 minutes.");
    static final T BAD_RESEARCH_MIN = new T("Δώσε χρόνο από 4 έως 10 λεπτά.", "Enter a time from 4 to 10 minutes.");
    static final T AIM_OPTIONAL = new T("Σκοπός · προαιρετικό", "Aim · optional"), EXERCISE_AIM = new T("Σκοπός της άσκησης", "Aim of the exercise");
    static final T EXERCISE_AIM_HINT = new T("π.χ. Νιώθω την κοιλιά από μέσα", "e.g. Sense the belly from inside");
    static final T NEED_AIM = new T("Γράψε τον σκοπό της άσκησης.", "Write the aim of the exercise.");
    static final T TODAY_STATE = new T("Κατάσταση σήμερα (φυσιολογικό υπόβαθρο)", "Today's state (physiological baseline)");
    static final T[] DAY_STATES = {new T("Ήρεμος", "Calm"), new T("Ένταση / Στρες", "Stressed"), new T("Υπερδιέγερση", "Hyperaroused"), new T("Κουρασμένος", "Tired")};
    static final T EYES_POSTURE = new T("Μάτια & Στάση (κρίσιμο για το EEG)", "Eyes & Posture (essential for EEG)");
    static final T[] POSTURES = {new T("Καθιστός", "Sitting"), new T("Ξαπλωμένος", "Lying"), new T("Σε κίνηση", "Moving")};
    static final T PRE_BASE = new T("Βάση υποβάθρου (Background) πριν την άσκηση", "Pre-exercise Background Baseline");
    static final T[] REFERENCES = {new T("30″ πριν", "30″ before"), new T("60″ πριν", "60″ before"), new T("Χωρίς βάση", "None")};
    static final T BASE_TASK = new T("Τι κάνεις κατά τη βάση", "What you do during baseline");
    static final T[] BASE_TASKS = {new T("Σκέψεις / Μέρα", "Mental / Day plan"), new T("Μέτρημα 100−3", "Count 100−3"), new T("Διάβασμα", "Reading"), new T("Απλή ηρεμία", "Quiet rest")};
    static final T NO_BASE_HINT = new T("Χωρίς βάση υποβάθρου (η ανάλυση θα συγκρίνει με τον μέσο όρο της ίδιας συνεδρίας).",
        "No background baseline (analysis will compare against the session's own median).");
    static final T OPEN_EYES = new T("με ανοιχτά μάτια", "with open eyes"), CLOSED_EYES = new T("με κλειστά μάτια", "with closed eyes");
    static final T[] BASE_HINTS = {
        new T("%s σκέφτεσαι το πρόγραμμα της ημέρας (χωρίς άσκηση) — απομονώνει το σημερινό στρες/σκέψεις από την άσκηση.",
            "%s, plan your day freely (no practice) — isolates today's stress & ordinary thinking from the exercise."),
        new T("%s μετράς σιωπηλά 100, 97, 94… — κρατάει τον νου σε καθαρή σκέψη ώστε να μη σε τραβάει σε άσκηση.",
            "%s, count backwards 100, 97, 94… — holds the mind in pure thinking so it doesn't slip into practice."),
        new T("Κανονικό διάβασμα με ανοιχτά μάτια (ιδανικό για ασκήσεις με ανοιχτά μάτια / διπλή προσοχή).", "Ordinary reading with open eyes (best for open-eyes practice / double attention)."),
        new T("%s, ήρεμο κάθισμα στην ίδια στάση χωρίς προσπάθεια.", "%s, sit quietly in the same posture with no effort.")};
    static final T AUTO_START = new T(" Μετά ξεκινά αυτόματα με 2 δονήσεις.", " Then starts automatically with 2 pulses.");
    static final T BASE_STEP = new T("Βήμα 1 · Βάση υποβάθρου (Background)", "Step 1 · Background Baseline");
    static final T BASELINE = new T("Βάση υποβάθρου", "Baseline"), CLEAN = new T("Καθαρά ", "Clean ");
    static final T SKIP = new T("Παράλειψη & έναρξη", "Skip & start");
    static final T[] BASE_GUIDES = {
        new T("Κάθισε %s και σχεδίασε στο μυαλό σου τη μέρα σου ή άσε τις σκέψεις ελεύθερες — ΜΗΝ κάνεις άσκηση.\nΜόλις νιώσεις 2 δονήσεις, άσε τις σκέψεις και μπες στο σώμα.",
            "Sit %s and plan your day or let thoughts flow freely — DO NOT practice yet.\nOn 2 pulses, drop the thoughts and enter the body."),
        new T("Κάθισε %s και μέτρα σιωπηλά ανάποδα από το 100 ανά 3 (100, 97, 94…) — ΜΗΝ κάνεις άσκηση.\nΜόλις νιώσεις 2 δονήσεις, άσε το μέτρημα και μπες στο σώμα.",
            "Sit %s and count backwards silently from 100 by 3s (100, 97, 94…) — DO NOT practice yet.\nOn 2 pulses, drop counting and enter the body."),
        new T("Διάβασε κανονικά όπως συνήθως, με ανοιχτά μάτια και χωρίς προσπάθεια.\nΜόλις νιώσεις 2 δονήσεις, ξεκινά η άσκηση.",
            "Read normally with open eyes and no effort.\nOn 2 pulses, the exercise starts automatically."),
        new T("Κάθισε ήρεμα %s, χωρίς καμία προσπάθεια. Μετά τις 2 δονήσεις ξεκινά η άσκηση.", "Sit quietly %s, with no effort. On 2 pulses the practice starts automatically.")};
    static final T NO_HEADSET = new T("Το BrainLink Pro δεν είναι συνδεδεμένο. Η άσκηση θα ξεκινήσει χωρίς σήμα και χωρίς βάση υποβάθρου.",
        "The BrainLink Pro is not connected. The practice will start without a signal or baseline.");
    static final T START_PRACTICE = new T("Έναρξη άσκησης", "Start practice"), START_RESEARCH = new T("Έναρξη έρευνας", "Start the research session");
    static final T BACKGROUND = new T("Η καταγραφή συνεχίζει στο παρασκήνιο και με κλειδωμένη οθόνη. Μετά το τέλος σχολιάζεις πώς πήγε.",
        "Recording continues in the background with the screen locked. Afterwards you can review how it went.");
    static final T FINISH_PRACTICE = new T("Ολοκλήρωση άσκησης", "Finish practice"), STOP_RESEARCH = new T("Διακοπή συνεδρίας", "Stop the session");
    static final T FINISH = new T("Ολοκλήρωση", "Finish"), PRACTICE_ASK = new T("Να ολοκληρωθεί και να αποθηκευτεί η άσκηση;", "Finish and save the practice?");
    static final T PRACTICE_RUNNING = new T("Άσκηση σε εξέλιξη", "Practice running"), BACK_PRACTICE = new T("Πίσω στην Άσκηση", "Back to Practice");
    static final T PRACTICE_BANNER = new T("Τρέχει αυτή τη στιγμή: %s. Μόλις τελειώσει, μπορείς να ξεκινήσεις εδώ την Καταγραφή Ημέρας.",
        "Currently running: %s. Once it finishes, you can start All-Day Monitoring here.");
    static final T BEFORE_PRACTICE = new T("Βάση πριν την άσκηση", "Pre-exercise baseline");
    static final T MONITOR = new T("Καταγραφή Ημέρας", "All-Day Monitor"), DAY_ACTIVE = new T("Καταγραφή Ημέρας · Ενεργή", "All-Day Monitor · Active");
    static final T MONITOR_NOTE = new T("Ξεχωριστή από τις ασκήσεις. Καταγράφει τον «ύπνο της ημέρας» ό,τι κι αν κάνεις και επανασυνδέεται ήσυχα μετά από διαλείμματα.",
        "Separate from exercises. Maps your daily waking-sleep state whatever you do and reconnects silently after breaks.");
    static final T HOW_TODAY = new T("Πώς είσαι σήμερα;", "How are you today?"), DURATION = new T("Διάρκεια", "Duration");
    static final T[] MONITOR_STATES = {DAY_STATES[0], new T("Στρες / Ένταση", "Stressed"), DAY_STATES[2], DAY_STATES[3]};
    static final T[] DAY_LENGTHS = {new T("Ανοιχτή", "Open"), new T("30′", "30m"), new T("1 ώρα", "1h"), new T("2 ώρες", "2h")};
    static final T DAY_CONNECT = new T("Σύνδεσε το BrainLink Pro επάνω πριν ξεκινήσεις.", "Connect BrainLink Pro above before starting.");
    static final T START_DAY = new T("Έναρξη καταγραφής ημέρας", "Start all-day recording"), DAY_ELAPSED = new T("Διάρκεια ημέρας", "Day elapsed");
    static final T DAY_FOOT = new T("Τρέχει στο παρασκήνιο με κλειδωμένη οθόνη (~3–4 ώρες/φόρτιση). Αποθηκεύεται χωριστά στην ενότητα «Ημέρα».",
        "Runs in background with screen locked (~3–4 h/charge). Saved separately under \"Day\" in History.");
    static final T BREAKS = new T("Αν βγάλεις τη στέκα για διάλειμμα, περιμένει ήσυχα και επανασυνδέεται μόνη της.", "Take breaks anytime — it waits silently and reconnects automatically.");
    static final T END_DAY = new T("Τέλος καταγραφής ημέρας", "Finish all-day recording"), DAY_ASK = new T("Να ολοκληρωθεί και να αποθηκευτεί η καταγραφή της ημέρας;", "Finish and save today's recording?");

    /** PracticeLog 105-124. These titles are also the ones written into the file, in the language at Start. */
    static String practiceTitle(Recorder.Config c) {
        String length = c.minutes + "′";
        switch (c.kind) {
            case "research": return Recorder.researchTitle(c);
            case "sitting": return SITTING + " " + length;
            case "control_usual": return COMPARISON + " · " + c.activity + " · " + length;
            case "custom": return c.aim + " · " + length;
            default: return c.place + " · " + c.activity + " · " + length;
        }
    }

    static String dayTitle(int minutes) {
        if (minutes == 0) return greek ? "Καταγραφή ημέρας" : "All-day monitor";
        String prefix = greek ? "Καταγραφή ημέρας · " : "Day monitor · ";
        if (minutes % 60 != 0) return prefix + minutes + "′";
        return prefix + minutes / 60 + (greek ? (minutes == 60 ? " ώρα" : " ώρες") : "h");
    }

    static String baselineHint(Practice p) {
        if (p.referenceSeconds() == 0) return NO_BASE_HINT.toString();
        String eyes = (p.eyes == 1 ? OPEN_EYES : CLOSED_EYES).toString();
        eyes = Character.toUpperCase(eyes.charAt(0)) + eyes.substring(1);
        return p.referenceSeconds() + "″: " + String.format(Locale.ROOT, BASE_HINTS[p.task].toString(), eyes) + AUTO_START;
    }

    static String baselineGuide(Recorder.Snapshot s) {
        int task = java.util.Arrays.asList(Practice.TASKS).indexOf(s.baselineTask);
        return String.format(Locale.ROOT, BASE_GUIDES[task < 0 ? 3 : task].toString(), "open".equals(s.eyes) ? OPEN_EYES : CLOSED_EYES);
    }

    static String contact(int poor) {
        if (poor == 0) return greek ? "Καλή (0/200)" : "Good (0/200)";
        if (poor == 200) return greek ? "Χωρίς επαφή (200/200)" : "No contact (200/200)";
        if (poor < 0) return greek ? "Αναμονή…" : "Waiting…";
        return (greek ? "Παρεμβολή " : "Noise ") + poor + "/200";
    }

    /** DayPane 404-406 and README rule 6. A blind exercise shows only a loss, never the contact reading. */
    static boolean signalWarning(Recorder.Snapshot s) {
        return (s.phase == Recorder.Phase.RECORDING || s.phase == Recorder.Phase.CLOSING)
            && (s.signalLost || s.linkDropped || (s.day && s.link != Link.State.STREAMING));
    }

    // PracticePane 1040-1043: contact is visible during the reference.
    static String referenceSignal(Recorder.Snapshot s) {
        return s.link == Link.State.STREAMING ? (greek ? "Επαφή: " : "Contact: ") + contact(s.poorSignal) : SIGNAL_LOST.toString();
    }

    static String activeSignal(Recorder.Snapshot s) {
        if (signalWarning(s)) return s.day && s.link == Link.State.STREAMING && s.poorSignal > 50
            ? SIGNAL_LOST + " · " + contact(s.poorSignal) : SIGNAL_LOST.toString();
        return Today.activeTab(s) == Today.DAY ? referenceSignal(s) : "";
    }

    static String asks(Recorder.Snapshot s) { return s.effort ? SENSING + " · " + s.place : AS_USUAL.toString(); }

    static String stretch(Recorder.Snapshot s) {
        return s.block < 0 ? LEAD_IN.toString() : asks(s) + " · " + (s.block + 1) + "/" + ResearchPlan.blocksForMinutes(ResearchPlan.DEFAULT_MINUTES);
    }

    static T note(Recorder.Note note) {
        switch (note) {
            case SAVED: return NOTE_SAVED;
            case SAVED_WAVE_INCOMPLETE: return NOTE_WAVE_INCOMPLETE;
            case WRITE_FAILED: return NOTE_WRITE_FAILED;
            case NOT_OPENED: return NOTE_NOT_OPENED;
            case CONNECT_FIRST: return CONNECT_FIRST;
            case TIMING_GAP: return NOTE_TIMING_GAP;
            default: return NOTE_REFERENCE_STOPPED;
        }
    }

    /** A recording keeps an activity's English name, so that one activity stays one when the language changes; the screen shows it in its own. */
    /** DayPane 280-287: group a chapter under the same ID in either language. */
    static String activityKey(String label) {
        for (int i = 0; i < ACTIVITIES.length; i++) {
            T name = ACTIVITIES[i];
            if (name.el.equals(label) || name.en.equals(label)) return ACTIVITY_IDS[i];
        }
        return label;
    }

    static String activity(String label) {
        String key = activityKey(label);
        for (int i = 0; i < ACTIVITY_IDS.length; i++) if (ACTIVITY_IDS[i].equals(key)) return ACTIVITIES[i].toString();
        return label;
    }

    // What the last recording left.
    static final T NOTE_SAVED = new T("Αποθηκεύτηκε.", "Saved.");
    static final T NOTE_WAVE_INCOMPLETE = new T("Αποθηκεύτηκε, αλλά η κυματομορφή είναι ελλιπής.", "Saved, but the waveform is incomplete.");
    static final T NOTE_WRITE_FAILED = new T("Η αποθήκευση απέτυχε και η καταγραφή έκλεισε. Ό,τι γράφτηκε πριν σώθηκε.",
        "Saving failed and the recording was closed. What was written before is safe.");
    static final T NOTE_NOT_OPENED = new T("Η καταγραφή δεν ξεκίνησε: το αρχείο δεν άνοιξε.", "The recording did not start: its file could not be opened.");
    static final T NOTE_REFERENCE_STOPPED = new T("Σταμάτησε στην αναφορά. Δεν γράφτηκε τίποτα.", "Stopped during the reference. Nothing was written.");
    static final T NOTE_TIMING_GAP = new T("Η έρευνα διακόπηκε: καθυστέρηση χρονομέτρου έχασε ένα στάδιο.", "Research stopped: timer delay skipped a scheduled cue.");

    // History.
    static final T EMPTY = new T("Καμία καταγραφή ακόμα.", "No recordings yet.");
    static final T WORKING = new T("Υπολογίζεται…", "Working it out…");
    static final T WAITS = new T("Οι νέες καταγραφές υπολογίζονται όταν τελειώσει αυτή που τρέχει.", "New recordings are worked out when the running one has ended.");
    static final T LATER = new T("Οι αριθμοί της υπολογίζονται όταν τελειώσει η καταγραφή που τρέχει.", "Its numbers are worked out when the running recording has ended.");
    static final T UNREADABLE = new T("Δεν διαβάστηκε τώρα. Δοκιμάζεται ξανά στο επόμενο άνοιγμα της λίστας.", "It could not be read now. It is tried again when the list is next opened.");
    static final T INCOMPLETE = new T("ελλιπής", "incomplete");
    static final T DELETE = new T("Διαγραφή από το κινητό", "Delete from the phone");
    static final T DELETE_ASK = new T("Να σβηστούν τα αρχεία αυτής της καταγραφής από το κινητό; Ό,τι έχει αντιγραφεί στον υπολογιστή και οι αποθηκευμένες σημειώσεις του ημερολογίου μένουν.",
        "Delete this recording's files from the phone? Copies on your PC and saved journal notes stay.");
    static final T CANCEL = new T("Άκυρο", "Cancel");
    static final T EYES = new T("Μάτια", "Eyes");
    static final T FILE = new T("Αρχείο", "File");
    static final T REFERENCE_WORD = new T("Αναφορά", "Reference");
    static final T WAVEFORM = new T("Κυματομορφή", "Waveform"), CLEAN_ANALYZED = new T("Καθαρή ανάλυση", "Clean analyzed");
    static final T REFERENCE_OWN = new T("δική της, αμέσως πριν από την καταγραφή", "its own, taken right before the recording");
    static final T REFERENCE_SAVED = new T("αποθηκευμένη, από άλλη μέρα", "a saved one from an earlier day");
    static final T REFERENCE_SELF = new T("καμία· η καταγραφή συγκρίνεται με τον δικό της μέσο όρο", "none taken, so the recording is compared with its own average");
    static final T WINDOWS = new T("Ένα παράθυρο κρατά 10 δευτ. σε καταγραφές ως 15 λεπτά, 30 δευτ. ως 60 λεπτά και 60 δευτ. πιο πάνω. Ένα ποσοστό είναι μερίδιο όλης της καταγραφής.",
        "A window is 10 s long in recordings of up to 15 minutes, 30 s up to 60 minutes and 60 s beyond that. A percentage is a share of the recording's whole length.");
    static final T CLEAN_WINDOWS = new T("καθαρά παράθυρα", "clean windows");
    static final T MONTHS = new T("Ιαν Φεβ Μαρ Απρ Μαΐ Ιουν Ιουλ Αυγ Σεπ Οκτ Νοε Δεκ", "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec");

    /** The states of a stretch of time: the key in the summary, and its name. */
    static final String[] STATE_KEYS = {"settled_steady", "active_shift", "drowsy_risk", "noisy", "spectrum_unavailable", "no_signal"};
    static final T[] STATES = {new T("Σταθερό", "Steady"), new T("Αλλαγή", "Change"), new T("Σημάδια υπνηλίας", "Drowsy signs"),
        new T("Θόρυβος", "Noise"), new T("Λίγα δεδομένα", "Too little data"), new T("Χωρίς σήμα", "No signal")};

    /** The numbers of a recording: the key in the summary, the unit, the name, and the meaning (README, section 5). */
    static final String[] NUMBER_KEYS = {"contactPercent", "capturedPercent", "cleanPercent", "noisyPercent", "settledPercent", "activePercent",
        "drowsyPercent", "medianAlphaTheta", "medianIafHz"};
    static final String[] NUMBER_UNITS = {"%", "%", "%", "%", "%", "%", "%", "", " Hz"};
    static final T[] NUMBERS = {new T("Επαφή", "Contact"), new T("Καταγραμμένο", "Captured"), new T("Καθαρό", "Clean"), new T("Θόρυβος", "Noise"),
        new T("Σταθερό", "Steady"), new T("Αλλαγή", "Change"), new T("Σημάδια υπνηλίας", "Drowsy signs"), new T("Άλφα/θήτα", "Alpha/theta"), new T("IAF", "IAF")};
    static final T[] MEANINGS = {
        new T("Το μέρος του χρόνου με το headset συνδεδεμένο και σε καλή επαφή με το δέρμα.", "Share of the time with the headset linked and touching the skin well."),
        new T("Το μέρος του χρόνου με αρκετά αποθηκευμένα δείγματα για ανάλυση.", "Share of the time with enough samples saved to analyse."),
        new T("Το μέρος του χρόνου σε παράθυρα που πέρασαν τους ελέγχους θορύβου. Το καθαρό είναι το άθροισμα σταθερού, αλλαγής και σημαδιών υπνηλίας.",
            "Share of the time in windows that passed the noise checks. Clean is the sum of steady, change and drowsy signs."),
        new T("Παράθυρα χαλασμένα από μυϊκή ένταση ή κίνηση, ή με καθαρά λιγότερα από το 55% των κομματιών τους των 2 δευτερολέπτων.",
            "Windows spoiled by muscle tension or movement, or with under 55% of their 2-second slices clean."),
        new T("Καθαρό παράθυρο όπου το μείγμα των ρυθμών (θήτα ως υψηλό βήτα) έμεινε κοντά στο προηγούμενο, με βήτα το πολύ 1,8 dB πάνω από την αναφορά.",
            "A clean window whose mix of rhythms (theta to high beta) stayed close to the window before it, with beta at most 1.8 dB over the reference."),
        new T("Καθαρό παράθυρο όπου το μείγμα των ρυθμών απομακρύνθηκε από το προηγούμενο, ή με βήτα πάνω από 1,8 dB πάνω από την αναφορά. Λέει ότι το μοτίβο κινήθηκε. Δεν λέει αν η προσοχή ήταν καλή ή κακή.",
            "A clean window whose mix of rhythms moved away from the window before it, or with beta more than 1.8 dB over the reference. It says that the pattern moved. It does not say that attention was good or bad."),
        new T("Άλφα τουλάχιστον 2 dB κάτω από την αναφορά μαζί με περισσότερο θήτα ή δέλτα, ή κεφάλι που γέρνει προς τα κάτω.",
            "Alpha at least 2 dB under the reference together with more theta or delta, or a downward nod of the head."),
        new T("Η ισχύς στα 8–13 Hz προς την ισχύ στα 4–8 Hz· η μεσαία τιμή των καθαρών παραθύρων.", "Power at 8–13 Hz over power at 4–8 Hz; the middle value of the clean windows."),
        new T("Η συχνότητα της κορυφής του άλφα, σε Hz.", "The frequency of the alpha peak, in Hz.")};
    static final T NUMBERS_HELP = new T("Τι σημαίνουν τα νούμερα", "What the numbers mean");
    static final T WAVEFORM_VS_ANALYZED = new T("Η κυματομορφή μετρά τα δευτερόλεπτα με καλή επαφή και αρκετά δείγματα. Η καθαρή ανάλυση μετρά όλο τον χρόνο σε παράθυρα 10, 30 ή 60 δευτερολέπτων που πέρασαν τους φασματικούς ελέγχους.",
        "Waveform counts seconds with good contact and enough samples. Clean analyzed measures all time in 10-, 30- or 60-second windows that passed the spectral checks.");
    static final T BANDS = new T("Ρυθμοί ως προς την αναφορά", "Bands against the reference");
    static final T BANDS_MEANING = new T("Το μερίδιο κάθε ρυθμού στην ισχύ των 4–45 Hz, σε dB πάνω ή κάτω από την αναφορά.",
        "Each rhythm's share of the 4–45 Hz power, in dB over or under the reference.");
    static final String[] BAND_KEYS = {"meanDThetaDb", "meanDLowAlphaDb", "meanDHighAlphaDb", "meanDLowBetaDb", "meanDHighBetaDb"};
    static final T[] BAND_NAMES = {new T("Θήτα", "Theta"), new T("Χαμηλό άλφα", "Low alpha"), new T("Υψηλό άλφα", "High alpha"),
        new T("Χαμηλό βήτα", "Low beta"), new T("Υψηλό βήτα", "High beta")};

    // Today: the first app's words (TodayPane), and v2's own for a file that cannot be read.
    static final T TODAY = new T("Σήμερα", "Today");
    static final T TODAY_UNREADABLE = new T("Το αρχείο του Σήμερα δεν διαβάζεται. Δεν γράφτηκε τίποτα από πάνω· οι αλλαγές εδώ δεν αποθηκεύονται.",
        "Today's file could not be read. Nothing was overwritten; changes here are not saved.");
    static final T AIM = new T("Σημερινός σκοπός", "Today's Aim");
    static final T AIM_KEPT = new T("Βραδινή ανασκόπηση: Τηρήθηκε", "Evening review: Kept");
    static final T AIM_LOST = new T("Βραδινή ανασκόπηση: Χάθηκε", "Evening review: Lost");
    static final T AIM_WAITS = new T("Αναμένει βραδινή ανασκόπηση", "Tap below to review this evening");
    static final T KEPT = new T("Τηρήθηκε", "Kept");
    static final T LOST = new T("Χάθηκε", "Lost");
    static final T EDIT = new T("Αλλαγή", "Edit");
    static final T AIM_NONE = new T("Όρισε έναν μικρό, συγκεκριμένο και εφικτό σκοπό για σήμερα το πρωί, και έλεγξέ τον τίμια το βράδυ.",
        "Set one small, concrete, achievable aim for today, and review it honestly this evening.");
    static final T AIM_SET = new T("Ορισμός σημερινού σκοπού", "Set Today's Aim");
    static final T AIM_HINT = new T("Ένας μικρός, συγκεκριμένος σκοπός για σήμερα…", "One small, concrete aim for today…");
    static final T AIM_NOTE_HINT = new T("Βραδινή σημείωση (προαιρετικό)…", "Evening reflection (optional)…");
    static final T SAVE = new T("Αποθήκευση", "Save");
    static final T REVIEW_NOT_SAVED = new T("Δεν αποθηκεύτηκε η ανασκόπηση. Έλεγξε τον χώρο αποθήκευσης.", "Could not save review. Check storage and try again.");
    static final T AIM_NOT_SAVED = new T("Δεν αποθηκεύτηκε ο σκοπός. Έλεγξε τον χώρο αποθήκευσης.", "Could not save today's aim. Check storage and try again.");
    static final T GO_SITTING = new T("◈ Κάθισμα", "◈ Sitting");
    static final T GO_OBSERVE = new T("✎ Παρατήρηση", "✎ Observe"), GO_EEG = new T("◉ EEG", "◉ EEG");
    static final T PASSAGES = new T("Δικά σου αποσπάσματα & υπενθυμίσεις", "Your Own Passages & Notes");
    static final T PASSAGES_NONE = new T("Κανένα προεγκατεστημένο απόσπασμα. Πρόσθεσε εδώ δικές σου φράσεις, ασκήσεις ή σημειώσεις μελέτης που θέλεις να βλέπεις κάθε μέρα.",
        "No preloaded quotes. Add your own passages, exercises, or study lines you want to rotate here each day.");
    static final T PASSAGE_ADD = new T("+ Προσθήκη", "+ Add");
    static final T PASSAGE_ALL = new T("Όλα", "Manage");
    static final T EXPORT = new T("Εξαγωγή", "Export");
    static final T PASSAGE_NEW = new T("Νέο προσωπικό απόσπασμα", "Add Personal Passage");
    static final T PASSAGE_TITLE_HINT = new T("Τίτλος ή πηγή (προαιρετικό)", "Title or source (optional)");
    static final T PASSAGE_BODY_HINT = new T("Γράψε ή επικόλλησε το δικό σου κείμενο…", "Write or paste your own text…");
    static final T ADD = new T("Προσθήκη", "Add");
    static final T PASSAGE_EMPTY = new T("Γράψε πρώτα το κείμενο του αποσπάσματος.", "Enter passage text first.");
    static final T PASSAGE_NOT_SAVED = new T("Δεν αποθηκεύτηκε το απόσπασμα. Έλεγξε τον χώρο αποθήκευσης.", "Could not save passage. Check storage and try again.");
    static final T PASSAGES_YOURS = new T("Τα αποσπάσματά σου", "Your Passages");
    static final T PASSAGES_EMPTY = new T("Δεν έχεις προσθέσει ακόμη κάποιο απόσπασμα.", "No passages added yet.");
    static final T PASSAGE_DELETE = new T("Διαγραφή", "Delete");
    static final T PASSAGE_NOT_DELETED = new T("Δεν διαγράφηκε το απόσπασμα. Έλεγξε τον χώρο αποθήκευσης.", "Could not delete passage. Check storage and try again.");
    static final T EXPORT_HINT = new T("Η εξαγωγή περιέχει σκοπούς, αποσπάσματα και όλες τις σημειώσεις του Ημερολογίου.",
        "The export holds your aims, your passages and every Journal note.");
    static final T EXPORT_SAVED = new T("Αποθηκεύτηκε εξαγωγή: ", "Export saved: ");
    static final T EXPORT_SUBJECT = new T("Εξαγωγή σκοπών, αποσπασμάτων & ημερολογίου (JSON)", "Daily Work Aims, Passages & Journal (JSON)");
    static final T EXPORT_CHOOSER = new T("Αποθήκευση / κοινοποίηση JSON", "Save or share JSON export");
    static final T EXPORT_FAILED = new T("Απέτυχε η εξαγωγή αντιγράφου.", "Could not export daily work JSON.");

    // JournalPane 34-48 and 136-181. The shared SQLite file uses Today's unreadable warning.
    static final T JOURNAL_AIM_HINT = new T("Τι θέλω να θυμάμαι σήμερα;", "What do I want to remember today?");
    static final T SAVE_AIM = new T("Αποθήκευση σκοπού", "Save the aim"), CHANGE_AIM = new T("Αλλαγή", "Change");
    static final T NEW_NOTE = new T("Νέα σημείωση", "New note"), NOTE_HINT = new T("Τι παρατήρησα;", "What did I observe?");
    static final T SAVE_NOTE = new T("Αποθήκευση στο ημερολόγιο", "Save to the journal");
    static final T NOTE_NOT_SAVED = new T("Δεν αποθηκεύτηκε η σημείωση. Έλεγξε τον χώρο αποθήκευσης.", "Could not save note. Check storage and try again.");
    static final T JOURNAL_EMPTY = new T("Το ημερολόγιο είναι άδειο. Εδώ θα βρεις τις καθημερινές παρατηρήσεις σου και τα σχόλια που αποθηκεύεις από την «Παρατήρηση» μετά την καταγραφή.",
        "The journal is empty. Your daily observations and the comments you save from Observe after a recording appear here.");
    static final T NOTE_DELETE_ASK = new T("Να σβηστεί αυτή η σημείωση από το ημερολόγιο;", "Delete this note from the journal?");
    static final T NOTE_DELETE = new T("Σβήσιμο", "Delete");
    static final T NOTE_NOT_DELETED = new T("Δεν διαγράφηκε η σημείωση. Έλεγξε τον χώρο αποθήκευσης.", "Could not delete note. Check storage and try again.");
    static final T NOTE_HOLD = new T("Κράτα πατημένη μια σημείωση για να τη σβήσεις.", "Press and hold a note to delete it.");

    /** Strings.stateShort 61-66, including the v2 post-review state. */
    static String journalDetail(String state, String tags) {
        String label;
        switch (state) {
            case "": return tags;
            case "note_only": case "note": label = greek ? "Σημείωση" : "Note"; break;
            case "self_remembering": label = greek ? "Παρών" : "Present"; break;
            case "partial_effort": label = greek ? "Προσπάθεια" : "Effort"; break;
            case "absorbed": label = greek ? "Σκέψεις" : "Thoughts"; break;
            default: label = greek ? "Παθητικό / αβέβ." : "Passive / unc.";
        }
        return tags.isEmpty() ? label : label + "  ·  " + tags;
    }

    // The reminders and the sitting bell's option (TodayPane 127-159 and 302-378, WorkPingReceiver 49-74, DailyWorkStore 623-627).
    static final T REMINDERS = new T("Υπενθυμίσεις αυτο-ανάμνησης & καμπανάκι", "Self-Remembering Pings & Bell");
    static final T REMINDERS_OFF = new T("Ανενεργές · Τυχαίες ειδοποιήσεις μέσα στη μέρα για στάση και αυτο-ανάμνηση.",
        "Off · Randomized waking-hours notifications to pause and remember yourself.");
    static final T TURN_ON = new T("Ενεργοποίηση", "Turn On");
    static final T TURN_OFF = new T("Απενεργοποίηση", "Turn Off");
    static final T CONFIGURE = new T("Ρύθμιση", "Configure");
    static final T BELL_TEST = new T("🔔 Δοκιμή", "🔔 Bell");
    static final T REMINDERS_NOT_SAVED = new T("Δεν αποθηκεύτηκαν οι ρυθμίσεις υπενθυμίσεων. Έλεγξε τον χώρο αποθήκευσης.", "Could not save ping settings. Check storage and try again.");
    static final T REMINDER_SETTINGS = new T("Ρυθμίσεις υπενθυμίσεων", "Ping Settings");
    static final T BELL_OPTION = new T("Καμπανάκι στην αρχή/τέλος καθίσματος", "Gentle bell at start/end of sitting");
    static final T PROMPTS_OWN = new T("Δικές σου φράσεις (1 ανά γραμμή)", "Custom prompts (1 per line)");
    static final T PROMPTS_HINT = new T("Άφησέ το κενό για τις βασικές φράσεις…", "Leave blank for default prompts…");
    static final T REMINDER_CHANNEL = new T("Υπενθυμίσεις αυτο-ανάμνησης", "Self-Remembering Pings");
    static final T REMINDER_TITLE = new T("Αυτο-ανάμνηση", "Self-Remembering");
    static final T[] PROMPTS = {new T("Στάσου. Θυμήσου τον εαυτό σου τώρα.", "Pause. Remember yourself now."),
        new T("Είσαι παρών στο σώμα σου αυτή τη στιγμή;", "Are you present in your body right now?"), new T("Τι παρατηρεί αυτή τη στιγμή;", "What is observing right now?")};

    /** The reminders' card while they are on. */
    static String remindersOn(int perDay) {
        return (greek ? "Ενεργές · " : "Active · ") + perDay + (greek ? "/ημέρα (" : "/day (") + Today.FROM_HOUR + ":00–" + Today.TO_HOUR + ":00)"
            + (greek ? " · σιωπή σε συνεδρία" : " · skips active sits");
    }

    /** The count and the fixed hours in the reminders' dialog. */
    static String remindersCount(int perDay) {
        return (greek ? "Υπενθυμίσεις/ημέρα: " : "Pings per day: ") + perDay + "\n" + (greek ? "Ώρες (σταθερές): " : "Window (fixed): ") + Today.FROM_HOUR + ":00 – " + Today.TO_HOUR + ":00";
    }

    /** The month's line of the aim card: kept against reviewed. */
    static String month(int kept, int reviewed, int percent) {
        return (greek ? "Αυτόν τον μήνα: " : "This month: ") + kept + " / " + reviewed + (greek ? " τηρήθηκαν (" : " kept (") + percent + "%)";
    }

    // The settings sheet and the notification.
    static final T LANGUAGE = new T("Γλώσσα: Ελληνικά (πάτα για English)", "Language: English (tap for Ελληνικά)");
    static final T FORGET = new T("Ξέχασε το headset", "Forget the headset");
    static final T VERSION = new T("Έκδοση", "Version");
    static final T CHANNEL = new T("Καταγραφή και σύνδεση", "Recording and link");

    /** A number as the engine rounded it, with its unit; a value the recording could not give is a dash. */
    static String number(Object value, String unit, boolean signed) {
        if (!(value instanceof Number)) return "–";
        double v = ((Number) value).doubleValue();
        String text = String.format(Locale.ROOT, "%.4f", v);
        text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        if (text.equals("-0")) text = "0";
        return (signed && v > 0 ? "+" : "") + text + unit;
    }

    static String clock(long ms) {
        long seconds = ms / 1000L;
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Strings.clock 148-154: the two-digit minute field on the first app's recording dials. */
    static String dialClock(long ms) {
        String time = clock(ms);
        return time.length() == 4 ? "0" + time : time;
    }

    /** The date and time in a recording's name (yyyyMMdd-HHmmss-...), which the phone wrote in its own local time. */
    static String when(String stem) {
        if (!stem.matches("\\d{8}-\\d{6}.*")) return stem;
        int month = Integer.parseInt(stem.substring(4, 6));
        if (month < 1 || month > 12) return stem;
        return Integer.parseInt(stem.substring(6, 8)) + " " + MONTHS.toString().split(" ")[month - 1] + " " + stem.substring(0, 4)
            + ", " + stem.substring(9, 11) + ":" + stem.substring(11, 13);
    }

    /** What the dot of the header's pill tells. The screen gives each its colour. */
    enum Lamp { OFF, ON_THE_WAY, UNKNOWN, GOOD, POOR }

    static Lamp lamp(Recorder.Snapshot s) {
        if (s.link == Link.State.OFF) return Lamp.OFF;
        if (s.signalLost) return Lamp.POOR;   // also while the link is looked for again; the Record screen says it too, in a sitting as well
        if (s.link != Link.State.STREAMING) return Lamp.ON_THE_WAY;
        // A sitting is blind, its reference too: the dot then tells the link, not the contact. And good contact with no samples is not a signal.
        boolean blind = s.phase != Recorder.Phase.IDLE && !s.day, samples = s.wave != null && s.wave.length > 0;
        if (blind || !samples || s.poorSignal < 0) return Lamp.UNKNOWN;
        return s.poorSignal == 0 ? Lamp.GOOD : Lamp.POOR;
    }

    /** The words of the header's pill: short ones, for the room it has. */
    static String pill(Recorder.Snapshot s) {
        switch (s.link) {
            case OFF: return PILL_OFF.toString();
            case SCANNING: return PILL_SCANNING.toString();
            case RECONNECTING: return LINK_RECONNECTING.toString();
            case STREAMING: return s.batteryPct >= 0 ? PILL_LINKED + " · " + s.batteryPct + "%" : LINK_STREAMING.toString();
            default: return LINK_CONNECTING.toString();
        }
    }

    private Texts() { }
    static final T DROWSY = new T("Υπνηλία", "Drowsy");
    /** Plain words for the baseline the numbers are compared against, with its age and conditions. */
    static String baselineLabel(Summary s) {
        if ("pre_session".equals(s.baselineSource)) return PRE_SESSION.toString();
        if (!"saved_context".equals(s.baselineSource)) return SESSION_MEDIAN.toString();
        StringBuilder sb = new StringBuilder(s.baselineRetrospective
            ? RETROSPECTIVE_SAVED.toString()
            : SAVED_BASELINE.toString());
        if (s.baselineRetrospective && s.baselineAgeMs >= 60_000L) {
            long mins = s.baselineAgeMs / 60_000L;
            long hrs = mins / 60L;
            long days = hrs / 24L;
            if (days >= 1) {
                sb.append(", +").append(days).append(days == 1
                    ? DAY_LATER.toString() : DAYS_LATER.toString());
            } else if (hrs >= 1) {
                sb.append(", +").append(hrs).append(H_LATER.toString());
            } else {
                sb.append(", +").append(mins).append(M_LATER.toString());
            }
        } else {
            long days = s.baselineAgeMs >= 0 ? s.baselineAgeMs / 86_400_000L : -1;
            if (days >= 1) sb.append(", ").append(days).append(days == 1
                ? DAY_OLD.toString() : DAYS_OLD.toString());
        }
        if (s.baselineOtherConditions) sb.append(BASELINE_OTHER_CONDITIONS.toString());
        return sb.toString();
    }

    static String phaseLabel(String state) {
        if (Windows.SETTLED.equals(state)) return STEADY_CALM_SPECTRUM.toString();
        if (Windows.ACTIVE.equals(state)) return SPECTRUM_CHANGE.toString();
        if (Windows.DROWSY.equals(state)) return DROWSINESS_SIGNS.toString();
        if (Windows.NOISY.equals(state)) return NOISE_MUSCLE_MOTION_LOST_SIGNAL.toString();
        if (Windows.UNAVAILABLE.equals(state)) return NO_512_HZ_SPECTRUM_CHIP_ONLY.toString();
        return NO_CLEAN_SIGNAL.toString();
    }

    static String taskLabel(String task) {
        if ("mental_plan".equals(task)) return MENTAL_DAY_PLAN.toString();
        if ("mental_count".equals(task)) return COUNTING_100_3.toString();
        if ("reading".equals(task)) return BASELINE_READING.toString();
        return QUIET_REST.toString();
    }

    static Locale locale() { return greek ? new Locale("el", "GR") : Locale.UK; }

    static final T WINDOW_COUNT = new T("παράθυρα", "windows");
    static final T MISSING_CONDITION = new T("Κανένα ζεύγος δεν έχει καθαρά παράθυρα και στις δύο συνθήκες", "No pair has clean windows in both conditions");
    static final T NO_CLEAN_WINDOWS = new T("Δεν υπάρχουν καθαρά παράθυρα", "No clean windows");

    static String researchFault(String code) {
        switch (code) {
            case "no_clean_windows": return NO_CLEAN_WINDOWS.toString();
            case "missing_one_condition": return MISSING_CONDITION.toString();
            case "test_run": return TEST_SESSION.toString();
            case "incomplete_recording": return INCOMPLETE_SIGNAL_RECORDING.toString();
            case "stopped_before_the_end": return STOPPED_BEFORE_THE_END.toString();
            case "feedback_exposure": return LIVE_FEEDBACK_WAS_VIEWED.toString();
            case "clean_signal_under_70": return CLEAN_SIGNAL_UNDER.toString() + ResearchTable.MIN_CLEAN_PERCENT + "%";
            case "missed_cue_or_timing_gap": return MISSED_CUE_OR_TIMING_GAP.toString();
            default: return "";
        }
    }

    // SessionReview, HistoryPane and SessionDataLab: observation, chart and History labels.
    static final T SHIFTS_MIXED = new T("Εναλλαγές", "Shifts / Mixed");
    static final T[] AVERAGE_CHIP_LABELS = {new T("Attention (chip)", "Attention (chip)"), new T("Meditation (chip)", "Meditation (chip)"), new T("AP (chip)", "AP (chip)")};
    static final T ATTENTION_CHART = new T("Attention","Attention"), MEDITATION_CHART = new T("Meditation","Meditation");
    static final T THETA_DB = new T("Θήτα dB", "Theta dB");
    static final T LOW_ALPHA_DB = new T("χ.Άλφα dB", "L.α dB");
    static final T HIGH_ALPHA_DB = new T("υ.Άλφα dB", "H.α dB");
    static final T LOW_BETA_DB = new T("χ.Βήτα dB", "L.β dB");
    static final T HIGH_BETA_DB = new T("υ.Βήτα dB", "H.β dB");
    static final T CHANNEL_ALPHA_THETA = new T("Άλφα/Θήτα", "α/θ");
    static final T CHANNEL_BETA_ALPHA = new T("Βήτα/Άλφα", "β/α");
    static final T TILT_CHANNEL = new T("Κλίση 1/f", "1/f tilt");
    static final T EMG_CHANNEL = new T("EMG μετώπου", "EMG");
    static final T EYES_10S = new T("Μάτια /10s", "Eyes /10s");
    static final T MOTION = new T("Κίνηση κεφ.", "Motion");
    static final T MID = new T("μέση", "mid");
    static final T DB_AXIS_HINT = new T("Σύρε για λεπτομέρειες ανά στιγμή  (μέση = βάση 0 dB)", "Drag to inspect any moment  (midline = 0 dB baseline)");
    static final T CHIP_AXIS_HINT = new T("Σύρε για λεπτομέρειες ανά στιγμή  (κλίμακα chip 0–100)", "Drag to inspect any moment  (chip scale 0–100)");
    static final T EMG_AXIS_HINT = new T("Σύρε για λεπτομέρειες ανά στιγμή  (λόγος EMG 52–98 Hz)", "Drag to inspect any moment  (EMG ratio 52–98 Hz)");
    static final T MIXED_AXIS_HINT = new T("Σύρε για ακριβείς τιμές ανά κανάλι (μικτές κλίμακες)", "Drag to inspect exact per-channel values (mixed scales)");
    static final T H_BETA = new T("υ.Βήτα", "H.Beta");
    static final T L_BETA = new T("χ.Βήτα", "L.Beta");
    static final T H_ALPHA = new T("υ.Άλφα", "H.Alpha");
    static final T L_ALPHA = new T("χ.Άλφα", "L.Alpha");
    static final T THETA = new T("Θήτα", "Theta");
    static final T HEATMAP_LEGEND = new T("Μπλε: κάτω από βάση · Ουδέτερο: βάση · Χρυσό/Κόκκινο: πάνω από βάση", "Blue: below base · Neutral: base · Warm/Red: above base");
    static final T STRESSED_TENSE = new T("Ένταση / Στρες", "Stressed / Tense");
    static final T PRE_SESSION = new T("προ-συνεδριακή", "pre-session");
    static final T SESSION_MEDIAN = new T("μέσος όρος της συνεδρίας", "session median");
    static final T RETROSPECTIVE_SAVED = new T("μεταγενέστερη αποθηκευμένη", "retrospective saved");
    static final T SAVED_BASELINE = new T("αποθηκευμένη", "saved");
    static final T DAY_LATER = new T(" ημέρα μετά", " day later");
    static final T DAYS_LATER = new T(" ημέρες μετά", " days later");
    static final T H_LATER = new T(" ώρ. μετά", "h later");
    static final T M_LATER = new T(" λ. μετά", "m later");
    static final T DAY_OLD = new T(" ημέρας", " day old");
    static final T DAYS_OLD = new T(" ημερών", " days old");
    static final T BASELINE_OTHER_CONDITIONS = new T(", από άλλες συνθήκες (μάτια, στάση ή εργασία)", ", from other conditions (eyes, posture or task)");
    static final T STEADY_CALM_SPECTRUM = new T("Σταθερό, ήρεμο φάσμα", "Steady calm spectrum");
    static final T SPECTRUM_CHANGE = new T("Μεταβολή φάσματος", "Spectrum change");
    static final T DROWSINESS_SIGNS = new T("Σημάδια υπνηλίας", "Drowsiness signs");
    static final T NOISE_MUSCLE_MOTION_LOST_SIGNAL = new T("Θόρυβος (μύες, κίνηση, χαμένο σήμα)", "Noise (muscle, motion, lost signal)");
    static final T NO_512_HZ_SPECTRUM_CHIP_ONLY = new T("Χωρίς φάσμα 512 Hz (μόνο chip)", "No 512 Hz spectrum (chip only)");
    static final T NO_CLEAN_SIGNAL = new T("Χωρίς καθαρό σήμα", "No clean signal");
    static final T MENTAL_DAY_PLAN = new T("Σκέψεις / Μέρα", "Mental / Day plan");
    static final T COUNTING_100_3 = new T("Μέτρημα 100−3", "Counting 100−3");
    static final T BASELINE_READING = new T("Διάβασμα", "Reading");
    static final T QUIET_REST = new T("Απλή ηρεμία", "Quiet rest");
    static final T CHARTS_EMPTY = new T("Δεν υπάρχουν αρκετά καθαρά 512 Hz παράθυρα σε αυτή τη συνεδρία για βαθιά ανάλυση γραφημάτων.", "Not enough clean 512 Hz windows in this session for detailed charts.");
    static final T MULTI_CHANNEL_CHART = new T("Πολυκαναλικό Γράφημα", "Multi-Channel Chart");
    static final T FULLSCREEN = new T("Πλήρης οθόνη ⤢", "Fullscreen ⤢");
    static final T ZOOM_TO_SIGNAL = new T("⌕ Ζουμ στο σήμα (", "⌕ Zoom to signal (");
    static final T TAP_FOR_FULL = new T("Πάτα για όλο", "Tap for full");
    static final T TIME_FREQUENCY_HEATMAP = new T("Χάρτης Φάσματος στον Χρόνο (Heatmap)", "Time-Frequency Heatmap");
    static final T BASELINE_PREFIX = new T("βάση: ", "baseline: ");
    static final T BASELINE_VS_SESSION_512_HZ = new T("Βάση vs Συνεδρία (512 Hz)", "Baseline vs Session (512 Hz)");
    static final T COMPARED_AGAINST = new T("Σύγκριση έναντι: ", "Compared against: ");
    static final T THETA_4_8_HZ = new T("Θήτα (4–8 Hz)", "Theta (4–8 Hz)");
    static final T THETA_HINT = new T("Υπνηλία, ονειροπόληση ή βαθιά εσωτερική βύθιση", "Drowsiness, daydreaming, or deep inward drift");
    static final T LOW_ALPHA_8_10_HZ = new T("Χαμηλό Άλφα (8–10 Hz)", "Low Alpha (8–10 Hz)");
    static final T LOW_ALPHA_HINT = new T("Γενική σωματική χαλάρωση & «άφημα»", "General bodily relaxation & letting go");
    static final T HIGH_ALPHA_10_13_HZ = new T("Υψηλό Άλφα (10–13 Hz)", "High Alpha (10–13 Hz)");
    static final T HIGH_ALPHA_HINT = new T("Καθαρή, ήρεμη, εσωτερική εγρήγορση χωρίς νύστα", "Crisp, quiet internal alertness without drowsiness");
    static final T LOW_BETA_13_20_HZ = new T("Χαμηλό Βήτα (13–20 Hz)", "Low Beta (13–20 Hz)");
    static final T LOW_BETA_HINT = new T("Ενεργή ήρεμη προσπάθεια & εστιασμένη προσοχή", "Active steady effort & focused attention");
    static final T HIGH_BETA_20_30_HZ = new T("Υψηλό Βήτα (20–30 Hz)", "High Beta (20–30 Hz)");
    static final T HIGH_BETA_HINT = new T("Νοητικό τρέξιμο, ένταση, άγχος ή σωματική διέγερση", "Racing thoughts, tension, stress, or hyperarousal");
    static final T FULL_SESSION_METRICS = new T("Συνολικοί Δείκτες Συνεδρίας", "Full Session Metrics");
    static final T ALPHA_THETA = new T("Άλφα / Θήτα", "Alpha / Theta");
    static final T ALERTNESS = new T("εγρήγορση", "alertness");
    static final T BETA_ALPHA = new T("Βήτα / Άλφα", "Beta / Alpha");
    static final T AROUSAL_CALM = new T("ένταση/ηρεμία", "arousal/calm");
    static final T TILT_METRIC = new T("Κλίση 1/f", "1/f Tilt");
    static final T SLOPE_VS_BASELINE = new T("%+.2f vs βάση", "%+.2f vs base");
    static final T ENTROPY = new T("Εντροπία", "Entropy");
    static final T COMPLEXITY = new T("πολυπλοκότητα", "complexity");
    static final T SPEC_JUMP = new T("Μεταβολή", "Spec Jump");
    static final T SHIFT_SPEED = new T("αστάθεια", "shift speed");
    static final T FOREHEAD = new T("μύες μετώπου", "forehead");
    static final T BLINKS = new T("βλεφαρίσματα", "blinks");
    static final T HEAD_MOTION = new T("Κίνηση κεφ.", "Head motion");
    static final T STILLNESS = new T("ακινησία", "stillness");
    static final T AVERAGE_CHIP_INDICES_0_100 = new T("Μέσοι Δείκτες Chip (0–100)", "Average Chip Indices (0–100)");
    static final T BY_ACTIVITY_CHAPTER = new T("Ανά Κεφάλαιο Δραστηριότητας", "By Activity Chapter");
    static final T CHAPTER_BANDS = new T("Θ %s · χ.Α %s · υ.Α %s · χ.Β %s · υ.Β %s", "θ %s · Lα %s · Hα %s · Lβ %s · Hβ %s");
    static final T CHAPTER_BODY = new T("α/θ %s · β/α %s · EMG %s · Μάτια %s · Att %s / Med %s", "α/θ %s · β/α %s · EMG %s · Eyes %s · Att %s / Med %s");
    static final T DETAILED_PHASE_TABLE = new T("Αναλυτικός Πίνακας Φάσεων", "Detailed Phase Table");
    static final T MORE_PHASES = new T(" ακόμη φάσεις)", " more phases)");
    static final T PHASE_BANDS = new T("Θ %s · χ.Α %s · υ.Α %s · χ.Β %s · υ.Β %s dB", "θ %s · Lα %s · Hα %s · Lβ %s · Hβ %s dB");
    static final T PHASE_BODY = new T("α/θ %s · β/α %s · EMG %s · Μάτια %s · Κίν. %s · Att %s / Med %s", "α/θ %s · β/α %s · EMG %s · Eyes %s · Mot. %s · Att %s / Med %s");
    static final T CURSOR_BANDS = new T("Θήτα %s  ·  χ.Άλφα %s  ·  υ.Άλφα %s  ·  χ.Βήτα %s  ·  υ.Βήτα %s dB", "Theta %s  ·  L.α %s  ·  H.α %s  ·  L.β %s  ·  H.β %s dB");
    static final T CURSOR_RATIOS_BODY = new T("α/θ %s  ·  β/α %s  ·  IAF %s  ·  1/f %s  ·  EMG %s  ·  Μάτια %s  ·  Κίν. %s", "α/θ %s  ·  β/α %s  ·  IAF %s  ·  1/f %s  ·  EMG %s  ·  Eyes %s  ·  Mot. %s");
    static final T CURSOR_CHIP_CLEAN = new T("Chip: Attention %s  ·  Meditation %s  ·  AP %s  ·  Καθαρό %d%%", "Chip: Attention %s  ·  Meditation %s  ·  AP %s  ·  Clean %d%%");
    static final T CHART = new T("Γράφημα", "Chart");
    static final T WAVES_DB = new T("Κύματα dB", "Waves dB");
    static final T BODY_NOISE = new T("Σώμα & Θόρυβος", "Body & Noise");
    static final T CHIP_0_100 = new T("Chip 0–100", "Chip 0–100");
    static final T TIMELINE_EMPTY = new T("Χωρίς επαρκή χρονικά δεδομένα", "Not enough timeline data");
    static final T RESEARCH_TIMELINE_KEY = new T("Έντονο: αίσθηση · απαλό: συνήθως · κουκκίδα: πίασμα", "Accent: sensing · muted: as usual · dot: catch");
    static final T PHASE_TIMELINE_KEY = new T("Πράσινο: σταθερό · χρυσό: αλλαγή · μπλε: υπνηλία · κόκκινο: θόρυβος", "Green: steady · accent: shift · blue: drowsy · red: noise");
    static final T TIMELINE_CURVE_SIGNAL = new T("Χρονογραμμή · γραμμή: σήμα", "Timeline · curve: signal");
    static final T BOTTOM_BAR_YOUR_RATING = new T("κάτω μπάρα: δική σου αποτίμηση", "bottom bar: your rating");
    static final T BASE = new T("Βάση: ", "Base: ");
    static final T RESEARCH_CLEAN_TILE = new T("Καθαρό", "Clean");
    static final T CATCH_TILE = new T("Πιασίματα", "Catches");
    static final T CLEAN_ANALYZED_SUFFIX = new T("% καθαρή ανάλυση", "% clean analyzed");
    static final T NO_RAW16 = new T("χωρίς .raw16", "no .raw16");
    static final T STEADY = new T("Σταθερό", "Steady");
    static final T METRIC_UNAVAILABLE = new T("μη διαθέσιμο", "unavailable");
    static final T MOVING = new T("Κινείται", "Moving");
    static final T CONTACT = new T("Επαφή ", "Contact ");
    static final T MALFORMED_PREFIX = new T("Ημιτελές ή κατεστραμμένο αρχείο · αναλύθηκε μόνο το πρώτο ", "Incomplete or malformed recording · analyzed prefix only: ");
    static final T THIS_RECORDING_IS_INCOMPLETE = new T("Η καταγραφή αυτή έμεινε ημιτελής.", "This recording is incomplete.");
    static final T STORY_AI = new T("Εικόνα & AI", "Story & AI");
    static final T CHARTS_DATA = new T("Νούμερα & Γραφήματα", "Charts & Data");
    static final T OBSERVE = new T("Παρατήρηση", "Observe");
    static final T OBSERVATION_INTRO = new T("Ξεχώρισε τη φυσιολογική κατάσταση της ημέρας/σώματος από το τι συνέβαινε στην άσκηση, σε 5 ξεχωριστά buckets.", "Separate today's bodily tone from what happened inside the practice across 5 distinct buckets.");
    static final T AXIS_1_BODY_DAY_STATE = new T("Άξονας 1 · Σώμα & Κατάσταση ημέρας", "Axis 1 · Body & Day State");
    static final T AXIS_2_INNER_PRACTICE = new T("Άξονας 2 · Τι συνέβη στην άσκηση", "Axis 2 · Inner practice");
    static final T PERIOD_INSTRUCTIONS = new T("Περίοδοι (πάτα για εναλλαγή · κράτα πατημένο για καθαρισμό)", "Periods (tap to cycle · hold to clear)");
    static final T PERIOD_LEGEND = new T("Πράσινο: Παρουσία σε ηρεμία · Χρυσό: Παρουσία σε ένταση/μάχη · Κόκκινο: Σκέψεις · Μωβ: Ονειροπόληση · Μπλε: Υπνηλία", "Green: Calm presence · Gold: Effort in tension · Red: Thoughts · Violet: Daydream · Blue: Drowsy");
    static final T OBSERVATION_HINT = new T("Σχόλιο: π.χ. στο 1:20–2:30 έδινα έντονη μάχη να μείνω στο σώμα ενώ είχα στρες…", "Comment: e.g. at 1:20–2:30 I was fighting to stay in the body despite stress…");
    static final T SAVE_OBSERVATION = new T("Αποθήκευση παρατήρησης", "Save observation");
    static final T COULD_NOT_SAVE = new T("Απέτυχε η αποθήκευση.", "Could not save.");
    static final T OBSERVATION_SAVED = new T("Η παρατήρηση αποθηκεύτηκε.", "Observation saved.");
    static final T OBSERVATION_JOURNAL_FAILED = new T("Αποθηκεύτηκε στη συνεδρία· δεν αντιγράφηκε στο Ημερολόγιο.", "Saved in the session; not copied to the Journal.");
    static final T STRETCH_CLEAN = new T("καθαρό", "clean");
    static final T INSIDE_SENSING = new T(" μέσα στην αίσθηση)", " inside sensing)");
    static final T WHEN_YOU_PRESSED = new T("Πότε πάτησες", "When you pressed");
    static final T DOES_NOT_COUNT = new T("Δεν μετρά στις οκτώ: ", "Does not count: ");
    static final T YOUR_OBSERVATION_2_AXES = new T("Η δική σου παρατήρηση (2 άξονες)", "Your observation (2 axes)");
    static final T CATCH = new T("πίασμα", "catch");
    static final T CATCH_PLURAL = new T("πιασίματα", "catches");
    static final T TEST_SESSION = new T("δοκιμαστική συνεδρία", "test session");
    static final T INCOMPLETE_SIGNAL_RECORDING = new T("ημιτελής καταγραφή σήματος", "incomplete signal recording");
    static final T STOPPED_BEFORE_THE_END = new T("σταμάτησε πριν από το τέλος", "stopped before the end");
    static final T LIVE_FEEDBACK_WAS_VIEWED = new T("έγινε προβολή ζωντανής ανάδρασης", "live feedback was viewed");
    static final T CLEAN_SIGNAL_UNDER = new T("καθαρό σήμα κάτω από ", "clean signal under ");
    static final T MISSED_CUE_OR_TIMING_GAP = new T("χάθηκε σήμα αλλαγής ή υπήρξε χρονικό κενό", "missed cue or timing gap");
    static final T LOADING_SESSIONS = new T("Φόρτωση των συνεδριών…", "Loading sessions…");
    static final T ALL = new T("Όλες", "All");
    static final T EXERCISES = new T("Ασκήσεις", "Exercises");
    static final T HISTORY_NO_DAYS = new T("Δεν υπάρχει ακόμη καμία Καταγραφή Ημέρας. Ξεκίνα μία από την καρτέλα «Ημέρα».", "No All-Day recordings yet. Start one from the \"Day\" tab.");
    static final T NO_SAVED_SESSIONS_YET = new T("Δεν υπάρχουν ακόμη αποθηκευμένες συνεδρίες.", "No saved sessions yet.");
    static final T HISTORY_HINT = new T("Πάτα μια συνεδρία για Εικόνα & AI, Νούμερα & Γραφήματα, ή Παρατήρηση. Κράτα πατημένη για διαγραφή.", "Tap a session for Story & AI, Charts & Numbers, or Observation. Hold to delete.");
    static final T DAY_BADGE = new T("ΗΜΕΡΑ", "DAY");
    static final T ALL_DAY_LOG = new T("Καταγραφή ημέρας", "All-day log");
    static final T BASELINE_BADGE = new T("Βάση", "Baseline");
    static final T REVIEWED = new T("Σχόλιο", "Reviewed");
    static final T INCOMPLETE_RECORDING = new T("Ημιτελής καταγραφή", "Incomplete recording");
    static final T ANALYSING_THE_SESSION = new T("Ανάλυση της συνεδρίας…", "Analysing the session…");
    static final T COULD_NOT_READ_THIS_SESSION = new T("Δεν μπόρεσα να διαβάσω αυτή τη συνεδρία.", "Could not read this session.");
    static final T COULD_NOT_DELETE_THE_RECORDING = new T("Η διαγραφή απέτυχε.", "Could not delete the recording.");
    static final T[] PERIOD_NAMES = {
        new T("Ηρεμία·Παρών", "Calm·Present"),
        new T("Ένταση·Μάχη", "Effort·Tension"),
        new T("Σκέψεις", "Thoughts"),
        new T("Ονειροπόληση", "Daydream"),
        DROWSY};
    static final T[] PRESENCE_NAMES = {
        new T("Παρουσία σε ηρεμία", "Presence in calm"),
        new T("Παρουσία σε ένταση / μάχη", "Presence in tension / effort"),
        new T("Χαμένος σε σκέψεις", "Lost in thoughts"),
        new T("Παθητική ηρεμία / ονειροπόληση", "Passive calm / daydreaming"),
        new T("Βύθιση / υπνηλία", "Drowsiness")};
    static final T[] BODY_FEELINGS = {
        new T("Χαλαρό σώμα", "Relaxed body"),
        new T("Σωματική ένταση", "Body tension"),
        new T("Ανησυχία", "Restless"),
        new T("Βαρύ / νύστα", "Heavy / sleepy")};
    static final T[] REVIEW_DAY_STATES = {DAY_STATES[0], STRESSED_TENSE, DAY_STATES[2], DAY_STATES[3]};
    static final T REVIEW_PRESERVED = new T("Ένα αρχείο σχολίων δεν διαβαζόταν· κρατήθηκε ως ", "A review file could not be read; it was kept as ");

    // InsightsPane 57-64, 114-235 and the shortcut in HistoryPane 88-94.
    static final T INSIGHTS_SHORTCUT = new T("▤ Αναλύσεις · Προσωπική Υπογραφή & Έρευνα 4+4 →", "▤ Insights · Personal Signature & Research 4+4 →");
    static final T INSIGHTS_WORKING = new T("Υπολογισμός των αναλύσεων…", "Working out the analyses…");
    static final T INSIGHTS_FAILED = new T("Δεν μπόρεσα να υπολογίσω τις αναλύσεις.", "Could not work out the analyses.");
    static final T OVERALL_SUMMARY = new T("Συνολική Εικόνα", "Overall Summary");
    static final T ALL_DAY = new T("Ημέρες", "All-Day"), CLEAN_EEG = new T("Καθαρό EEG", "Clean EEG");
    static final T PERSONAL_SIGNATURE = new T("Προσωπική Υπογραφή · 5 Καταστάσεις", "Personal Signature · 5 States");
    static final T SIGNATURE_HINT = new T("Κάθε φορά που σημειώνεις περιόδους μετά από ένα κάθισμα, η εφαρμογή μαθαίνει ξεχωριστά τα κύματα του δικού σου οργανισμού σε κάθε κατάσταση.",
        "Every time you mark segments after a sitting, the app learns your own wave signature separately for each state.");
    static final T SIGNATURE_EMPTY = new T("Δεν υπάρχουν ακόμη σημειωμένες περίοδοι. Άνοιξε μια συνεδρία στο Ιστορικό → «Παρατήρηση» και σημείωσε τα 5 buckets (Ηρεμία·Παρών, Ένταση·Μάχη, Σκέψεις, Ονειροπόληση, Υπνηλία).",
        "No marked periods yet. Open a session in History → \"Observation\" and tag the 5 buckets.");
    static final T SIGNATURE_SESSIONS = new T(" συν.", " ses."), SIGNATURE_EYES = new T("Μάτια %.1f/10s", "Eyes %.1f/10s");
    static final T DAY_PROFILE = new T("Προφίλ Ημέρας ανά Δραστηριότητα", "All-Day Profile by Activity");
    static final T DAY_PROFILE_HINT = new T("Συγκεντρώνει τα κεφάλαια από τις ολοήμερες καταγραφές σου ώστε να βλέπεις πώς αλλάζει ο οργανισμός σου ανά δραστηριότητα (τελευταίες 10 ολοήμερες καταγραφές).",
        "Aggregates chapters from your all-day recordings so you can compare your signal across daily activities (last 10 all-day recordings).");
    static final T DAY_PROFILE_EMPTY = new T("Πάτα τα κουμπιά «Τι κάνω τώρα;» στην καρτέλα Ημέρα όσο καταγράφεις, για να φαίνεται εδώ η σύγκριση ανά δραστηριότητα.",
        "Tap \"What am I doing now?\" buttons in the Day tab while recording to compare activities here.");
    static final T RESEARCH_FIRST_CHECK = new T("Έρευνα · Πρώτος Έλεγχος 4 + 4", "Research · First Check 4 + 4");
    static final T SENSING_SEATED = new T("Α · Αίσθηση, καθιστός", "A · Sensing, seated"), DOUBLE_ATTENTION = new T("Β · Διπλή προσοχή", "B · Double attention");
    static final T RESEARCH_COUNT_HINT = new T("Μετρά κάθε ολοκληρωμένη συνεδρία έρευνας με πλήρη καταγραφή, καθαρό σήμα από 70% και πάνω, και καθαρά παράθυρα και στα δύο είδη διαστημάτων («αίσθηση» και «όπως συνήθως»).",
        "Counts every completed research session with a full recording, at least 70% clean signal, and clean windows in both stretches (sensing and as usual).");
    static final T GO_TO_PRACTICE = new T("Πήγαινε στην Άσκηση", "Go to Practice");

    static String signatureMetrics(Insights.BucketSignature s) {
        StringBuilder line = new StringBuilder();
        metric(line, "IAF %.1f Hz", s.medIafHz);
        metric(line, "  ·  1/f %.2f", s.medSlope);
        metric(line, "  ·  " + SIGNATURE_EYES, s.medEyes10s);
        metric(line, "  ·  EMG %.2f", s.medEmgRatio);
        return line.toString();
    }

    static String activityMetrics(Insights.ActivityProfile a) {
        StringBuilder line = new StringBuilder();
        metric(line, "α/θ %.2f", a.meanAlphaTheta);
        metric(line, "  ·  β/α %.2f", a.meanBetaAlpha);
        metric(line, "  ·  EMG %.2f", a.meanEmgRatio);
        if (!Double.isNaN(a.meanAttention) && !Double.isNaN(a.meanMeditation))
            line.append(String.format(Locale.ROOT, "\nChip: Att %.0f · Med %.0f", a.meanAttention, a.meanMeditation));
        return line.toString();
    }

    private static void metric(StringBuilder line, String format, double value) {
        if (!Double.isNaN(value)) line.append(String.format(Locale.ROOT, format, value));
    }

    static final T AI_KEYSTORE_FAILED = new T("Απέτυχε η κρυπτογράφηση του API key στο Android Keystore. Το κλειδί ΔΕΝ αποθηκεύτηκε σε απλό κείμενο.", "Failed to encrypt the API key in Android Keystore. The key was NOT saved in plaintext.");
    static final T AI_URL_CHARACTERS = new T("Η διεύθυνση API περιέχει μη έγκυρους χαρακτήρες.", "The API URL contains invalid characters.");
    static final T AI_INVALID_API_URL = new T("Μη έγκυρη διεύθυνση API.", "Invalid API URL.");
    static final T AI_URL_NEEDS_HOST = new T("Δώσε πλήρη διεύθυνση (π.χ. https://… ή http://192.168.x.x:11434/…).", "Enter a full URL (e.g. https://… or http://192.168.x.x:11434/…).");
    static final T AI_PUBLIC_HTTP_REFUSED = new T("Απλό http:// επιτρέπεται μόνο για τοπικά μοντέλα στο δίκτυό σου (localhost, 192.168.x.x, 10.x.x.x, 172.16–31.x.x, .local). Για δημόσιες υπηρεσίες χρησιμοποίησε https://.", "Plain http:// is only allowed for local models on your network (localhost, 192.168.x.x, 10.x.x.x, 172.16–31.x.x, .local). Use https:// for public providers.");
    static final T AI_UNSUPPORTED_SCHEME = new T("Επιτρέπονται μόνο διευθύνσεις https:// ή τοπικό http://.", "Only https:// or local-network http:// URLs are allowed.");
    static final T AI_NOT_SET = new T("Δεν έχει οριστεί", "Not set");
    static final T AI_BODY_PHYSIOLOGY = new T("Σώμα & φυσιολογία: ", "Body & physiology: ");
    static final T AI_INNER_PRACTICE = new T("Εσωτερική εικόνα: ", "Inner practice: ");
    static final T AI_SESSION_PROGRESSION = new T("Πορεία άσκησης:", "Session progression:");
    static final T AI_COMPARED_WITH_YOUR_OBSERVATION = new T("Σύγκριση με την αίσθησή σου: ", "Compared with your observation: ");
    static final T AI_PERSONAL_SIGNATURE = new T("Προσωπική υπογραφή: ", "Personal signature: ");
    static final T AI_QUESTIONS_TO_CHECK = new T("Ερωτήσεις ελέγχου:", "Questions to check:");
    static final T AI_NEXT_EXPERIMENT = new T("Επόμενη δοκιμή: ", "Next experiment: ");
    static final T AI_KEY_REQUIRED = new T("Βάλε πρώτα το API key για αυτόν τον πάροχο στις ρυθμίσεις AI.", "Set your API key for this endpoint in AI settings first.");
    static final T AI_REDIRECT_REFUSED = new T("Οι ανακατευθύνσεις δεν επιτρέπονται για ασφάλεια του κλειδιού.", "Redirects are disabled to protect your API key.");
    static final T AI_EMPTY_RESPONSE = new T("Το μοντέλο δεν επέστρεψε κείμενο.", "The model returned no text.");

    static final T AI_GENERAL_DAY = new T("Γενική ημέρα", "General day");

    static final T AI_HEADLINE_NO_SIGNAL = new T("Η καταγραφή δεν έδωσε αρκετό καθαρό σήμα", "There was too little clear signal to read the session");
    static final T AI_HEADLINE_PARTIAL = new T("Μια μερική εικόνα της καταγραφής", "A partial view of the session");
    static final T AI_HEADLINE_NOISY = new T("Το σήμα διαβάζεται σε διαστήματα", "The signal is readable in stretches");
    static final T AI_HEADLINE_DROWSINESS = new T("Υπήρξαν διαστήματα με ενδείξεις υπνηλίας", "Some stretches showed signs associated with drowsiness");
    static final T AI_HEADLINE_STEADY = new T("Το σήμα έμεινε σχετικά σταθερό", "The signal was relatively steady");
    static final T AI_HEADLINE_CHANGE = new T("Το σήμα άλλαζε στη διάρκεια της καταγραφής", "The signal changed during the session");
    static final T AI_OVERVIEW_DAY = new T("Διάβασε την πορεία μαζί με τις αλλαγές δραστηριότητας μέσα στην ημέρα.", "Read the progression alongside changes of activity during the day.");
    static final T AI_OVERVIEW_EXERCISE = new T("Η πορεία δείχνει πώς άλλαζε το σήμα από το μέτωπο στη διάρκεια της άσκησης.", "The progression follows changes in the forehead signal during the exercise.");
    static final T AI_PARTIAL_RECORDING = new T("Η εικόνα αφορά μόνο το τμήμα που γράφτηκε.", "This reading covers only the portion that was recorded.");
    static final T AI_NO_MATCHING_BASELINE = new T("Λείπει ανεξάρτητη αναφορά στις ίδιες συνθήκες για ασφαλή σύγκριση.", "A matching independent baseline is missing for a dependable comparison.");
    static final T AI_SELF_REPORTED_BODY = new T("Εσύ περιέγραψες το σώμα ως εξής", "You described your body as");
    static final T AI_ATTENTION_UNKNOWN = new T("Η καταγραφή από μόνη της δεν λέει πού ήταν η προσοχή σου.", "The recording alone cannot say where your attention was.");
    static final T AI_SELF_REPORTED_PRACTICE = new T("Στη δική σου συνολική παρατήρηση σημείωσες", "In your overall observation you marked");
    static final T AI_COMPARE_MARKED_PERIODS = new T("Σύγκρινε τις περιόδους που σημείωσες με τα αντίστοιχα διαστήματα της πορείας. Η ηρεμία του σώματος μπορεί να συνυπάρχει με σκέψεις.", "Compare the periods you marked with the same stretches on the timeline. A quiet body can coexist with thoughts.");
    static final T AI_NO_MARKED_PERIODS = new T("Χωρίς σημειωμένες περιόδους δεν μπορεί να ελεγχθεί η χρονική συμφωνία με την εμπειρία σου.", "Without marked periods, the timing of the signal cannot be checked against your experience.");
    static final T AI_PRIOR_RESEMBLANCE = new T("Ορισμένα διαστήματα μοιάζουν με παλιότερες περιόδους που χαρακτήρισες εσύ. Η ομοιότητα είναι υπόθεση προς έλεγχο.", "Some stretches resemble earlier periods that you labelled. The resemblance is a hypothesis for you to check.");
    static final T AI_INCONCLUSIVE_SIGNATURE = new T("Τα παλιότερα σημάδια και το σημερινό σήμα δεν ξεχωρίζουν με σιγουριά τις εσωτερικές καταστάσεις.", "Your earlier labels and the present signal do not distinguish inner states with sufficient confidence.");
    static final T AI_QUESTION_DROWSINESS = new T("Θυμάσαι νύστα ή χαμήλωμα του κεφαλιού κάπου στην πορεία;", "Do you remember sleepiness or your head dipping at any point?");
    static final T AI_QUESTION_BODY = new T("Πότε θυμάσαι καθαρότερα την αίσθηση του σώματος;", "When do you recall the sensation of the body most clearly?");
    static final T AI_QUESTION_EXPERIENCE = new T("Σε ποιο διάστημα η δική σου εμπειρία διέφερε από την εικόνα του σώματος;", "During which stretch did your experience differ from what the body signal suggests?");
    static final T AI_NEXT_CHECK_FIT = new T("Έλεγξε την εφαρμογή του αισθητήρα πριν αρχίσεις πάλι και κράτησε την ίδια στάση.", "Check the sensor fit before starting again and keep the same posture.");
    static final T AI_NEXT_BASELINE = new T("Πριν από την επόμενη άσκηση πάρε μια ήσυχη αναφορά στην ίδια στάση.", "Before the next exercise, take a quiet baseline in the same posture.");
    static final T AI_NEXT_REPEAT = new T("Επανάλαβε την άσκηση στις ίδιες συνθήκες και σημείωσε τις περιόδους από μνήμης πριν δεις τα γραφήματα.", "Repeat the exercise under the same conditions and mark the periods from memory before looking at the charts.");
    static final T AI_PHYSIOLOGY_UNKNOWN = new T("Η ποιότητα του σήματος δεν επιτρέπει ανάγνωση της φυσιολογίας.", "Signal quality does not support a physiological reading.");
    static final T AI_PHYSIOLOGY_TENSION = new T("Το σφίξιμο του μετώπου επηρέασε μέρος του σήματος. Θυμήσου πώς κρατούσες το σαγόνι.", "Forehead tension affected part of the signal. Recall how you held your jaw.");
    static final T AI_PHYSIOLOGY_MOTION = new T("Σε ορισμένα διαστήματα η κίνηση της κεφαλής επηρέασε τη μέτρηση.", "Head movement affected the measurement during some stretches.");
    static final T AI_PHYSIOLOGY_EYES = new T("Υπήρχαν διαστήματα με έντονη δραστηριότητα των ματιών.", "Some stretches showed pronounced eye activity.");
    static final T AI_PHYSIOLOGY_FOREHEAD = new T("Η γραμμή δείχνει τις αλλαγές που καταγράφηκαν στο μέτωπο. Η μυϊκή ένταση και τα μάτια μπορούν να την επηρεάσουν.", "The trace shows changes recorded at the forehead. Muscle tension and eye activity can affect it.");
    static final T AI_INTERFERENCE = new T("Παρεμβολές", "Interference");
    static final T AI_STEADY_STRETCH = new T("Σταθερό διάστημα", "Steady stretch");
    static final T AI_CHANGE = new T("Μεταβολή", "Change");
    static final T AI_POSSIBLE_DROWSINESS = new T("Πιθανή υπνηλία", "Possible drowsiness");
    static final T AI_INSUFFICIENT_SIGNAL = new T("Ανεπαρκές σήμα", "Insufficient signal");
    static final T AI_STRETCH_NOISY = new T("Παρεμβολές δυσκολεύουν την ανάγνωση αυτού του διαστήματος.", "Interference makes this stretch difficult to interpret.");
    static final T AI_STRETCH_STEADY = new T("Το μετωπικό σήμα ήταν σχετικά σταθερό εδώ.", "The forehead signal was relatively steady here.");
    static final T AI_STRETCH_CHANGE = new T("Η μορφή του σήματος μεταβαλλόταν σε αυτό το διάστημα.", "The signal pattern changed during this stretch.");
    static final T AI_STRETCH_DROWSY = new T("Το σήμα έχει στοιχεία συμβατά με υπνηλία. Έλεγξέ το με τη δική σου ανάμνηση.", "The signal has features compatible with drowsiness. Check that against your own recollection.");
    static final T AI_STRETCH_INSUFFICIENT = new T("Οι μετρήσεις δεν αρκούν για συμπέρασμα εδώ.", "There is too little usable evidence for an interpretation here.");
    static final T AI_QUALITY_BASELINE = new T("Ποιότητα & αναφορά", "Quality & baseline");
    static final T AI_WAVES_AGAINST_BASELINE = new T("Κύματα ως προς την αναφορά", "Waves against baseline");
    static final T AI_FINE_INDICES = new T("Λεπτοί δείκτες", "Fine indices");
    static final T AI_FOREHEAD_POSTURE_EYES = new T("Μέτωπο, στάση & μάτια", "Forehead, posture & eyes");
    static final T AI_HISTORY_COMPARISON = new T("Σύγκριση ιστορικού", "History comparison");
    static final T AI_PRIOR_RECORDINGS = new T("Προηγούμενες καταγραφές", "Prior recordings");
    static final T AI_LABELLED_STATES = new T("Καταστάσεις με σημάνσεις", "Labelled states");
    static final T AI_PREVIOUS_ALPHA_PEAK = new T("Προηγούμενη κορυφή άλφα", "Previous alpha peak");

    static final T AI_SETTINGS_TITLE = new T("Ανάλυση AI (OpenRouter / Τοπικό)", "AI Analysis (OpenRouter / Local)");
    static final T AI_SETTINGS_EXPLANATION = new T("Τρέχει πρώτα τοπικά η ανάλυση 512 Hz (υποζώνες, βάση, φάσεις, υπογραφή) και στέλνει το συμπυκνωμένο αποτέλεσμα στον πάροχο που όρισες (OpenRouter ή τοπικό μοντέλο στο δίκτυό σου) μόνο όταν το ζητήσεις.", "Runs local 512 Hz DSP first (sub-bands, baseline, phases, signature) and sends the compact summary to your chosen provider (OpenRouter or a local LAN model) only when requested.");
    static final T AI_CONFIGURE = new T("Ρυθμίσεις κλειδιού AI, Μοντέλου & Prompt", "AI Key, Model & Prompt settings");
    static final T AI_READY_KEY = new T("Έτοιμο · Κλειδί ", "Ready · Key ");
    static final T AI_KEYSTORE = new T(" (Keystore)", " (Keystore)");
    static final T AI_MODEL = new T("Μοντέλο: ", "Model: ");
    static final T AI_READY_LOCAL_LAN = new T("Έτοιμο (τοπικό δίκτυο) · ", "Ready (local LAN) · ");
    static final T AI_NO_KEY_HINT = new T("Δεν έχει οριστεί API key ακόμη. Πρόσθεσε το δικό σου κλειδί (ή τοπικό μοντέλο LAN) για ανάλυση συνεδριών.", "No API key set yet. Add your own key (or a local LAN model) for session analysis.");
    static final T AI_CONSENT_TITLE = new T("Πριν από την πρώτη αποστολή στο AI", "Before your first AI request");
    static final T AI_DESTINATION_LOCAL_NETWORK = new T("Προορισμός (τοπικό δίκτυο): ", "Destination (local network): ");
    static final T AI_DESTINATION_PROVIDER_YOU_CHOSE = new T("Προορισμός (πάροχος που όρισες): ", "Destination (provider you chose): ");
    static final T AI_LAN_WARNING = new T("Η αποστολή στο τοπικό δίκτυο γίνεται χωρίς κρυπτογράφηση. Άλλοι στο δίκτυο μπορεί να διαβάσουν τις μετρήσεις και τις σημειώσεις σου.",
        "This local network connection is unencrypted. Others on the network may read your measurements and notes.");
    static final T AI_HTTP_KEY = new T("Για κλειδί API απαιτείται HTTPS ή σύνδεση στην ίδια συσκευή.", "An API key requires HTTPS or a loopback connection.");
    static final T AI_RESPONSE_LIMIT = new T("Η απάντηση ξεπερνά το όριο σε byte", "Response exceeds byte limit");
    static final T AI_CONSENT_DISCLOSURE = new T(
        "Όταν πατάς «Ανάλυση AI», ο πάροχος που επέλεξες λαμβάνει τη σύνοψη μετρήσεων 512 Hz, τις φάσεις, τον τίτλο, τις σημειώσεις, τις αυτοαξιολογήσεις και τις ετικέτες δραστηριοτήτων. Λαμβάνει επίσης συνόψεις προηγούμενων συνεδριών και την ηλικία της βάσης σε ημέρες.\n\n"
        + "Η ακατέργαστη κυματομορφή (.raw16) και οι χρονοσφραγίδες των συνεδριών μένουν στο κινητό. Η εφαρμογή αφαιρεί όσες ημερομηνίες και ώρες αναγνωρίζει στις σημειώσεις. Κάποιες μπορεί να μείνουν. Απόφυγε ονόματα και άλλα στοιχεία που σε ταυτοποιούν.",
        "When you tap AI Analysis, your chosen provider receives the 512 Hz summary, timeline phases, title, notes, self-ratings and activity labels. It also receives summaries of earlier sessions and baseline age in days.\n\n"
        + "Raw waveforms (.raw16) and session timestamps stay on your phone. The app removes dates and times it recognizes in notes, but it may miss some. Avoid names and other identifying details.");
    static final T AI_SEND_NOW = new T("Κατάλαβα · Αποστολή", "Send now");
    static final T AI_CONFIG_TITLE = new T("Ρυθμίσεις AI (OpenRouter / Τοπικό)", "AI Settings (OpenRouter / Local)");
    static final T AI_CONFIG_PRIVACY = new T(
        "Το κλειδί κρυπτογραφείται τοπικά με το Android Keystore (χωρίς αντίγραφο ασφαλείας ή μεταφορά συσκευής).\n\n" + AI_CONSENT_DISCLOSURE.el,
        "Your key is encrypted locally with the Android Keystore (excluded from cloud backup and device transfer).\n\n" + AI_CONSENT_DISCLOSURE.en);
    static final T AI_API_KEY_OPTIONAL_ON_LOCAL_LAN = new T("Κλειδί API (προαιρετικό για τοπικό δίκτυο)", "API Key (optional on local LAN)");
    static final T AI_SAVED_KEY_FOR = new T("Αποθηκευμένο κλειδί για ", "Saved key for ");
    static final T AI_NO_API_KEY_STORED_FOR_THIS_ENDPOINT = new T("Δεν έχει αποθηκευτεί κλειδί για αυτή τη διεύθυνση.", "No API key stored for this endpoint.");
    static final T AI_REPLACE_KEY_HINT = new T("Νέο κλειδί (κενό = παραμένει μόνο για την ίδια διεύθυνση)", "New key (blank keeps key only for same server)");
    static final T AI_SHOW = new T("Εμφάνιση", "Show");
    static final T AI_HIDE = new T("Απόκρυψη", "Hide");
    static final T AI_CLEAR_KEY = new T("Διαγραφή κλειδιού", "Clear key");
    static final T AI_KEY_WILL_BE_REMOVED_ON_SAVE = new T("Το κλειδί θα διαγραφεί με την Αποθήκευση.", "Key will be removed on Save.");
    static final T AI_MODEL_TITLE = new T("Μοντέλο AI", "AI Model");
    static final T AI_REASONING_EFFORT = new T("Βάθος σκέψης (Reasoning)", "Reasoning Effort");
    static final T AI_API_ENDPOINT = new T("Διεύθυνση API (Endpoint)", "API Endpoint");
    static final T AI_ENDPOINT_HINT = new T("Υποστηρίζει HTTPS (OpenRouter κ.ά.) και τοπικά μοντέλα στο σπίτι μέσω http:// (π.χ. http://192.168.1.10:11434/v1/chat/completions).", "Supports HTTPS providers (OpenRouter, etc.) and local home-network models over http:// (e.g. http://192.168.1.10:11434/v1/chat/completions).");
    static final T AI_STANDARD_ANALYSIS_PROMPT = new T("Σταθερό Prompt Ανάλυσης", "Standard Analysis Prompt");
    static final T AI_RESET_DEFAULT_PROMPT = new T("Επαναφορά προεπιλεγμένου prompt", "Reset default prompt");
    static final T AI_SECURE_KEY_SAVE_FAILED = new T("Απέτυχε η ασφαλής αποθήκευση του κλειδιού.", "Secure key save failed.");
    static final T AI_ORIGIN_CHANGED = new T("Οι ρυθμίσεις αποθηκεύτηκαν · το παλιό API key διαγράφηκε λόγω αλλαγής παρόχου.", "Settings saved · previous API key was cleared because the server changed.");
    static final T AI_CONFIG_SAVED = new T("Οι ρυθμίσεις AI αποθηκεύτηκαν.", "AI settings saved.");

    static final T AI_LEVEL_1_AT_A_GLANCE = new T("Επίπεδο 1 · Με μια ματιά", "Level 1 · At a glance");
    static final T AI_BODY_DAY_PHYSIOLOGY = new T("Σώμα & Φυσιολογία ημέρας", "Body & Day Physiology");
    static final T AI_INNER_PRACTICE_PICTURE = new T("Εσωτερική εικόνα άσκησης", "Inner Practice Picture");
    static final T AI_LEVEL_2_PROGRESSION_SIGNATURE_QUESTIONS = new T("Επίπεδο 2 · Πορεία, Υπογραφή & Ερωτήσεις", "Level 2 · Progression, Signature & Questions");
    static final T AI_GUESS = new T("Εικασία AI: ", "AI guess: ");
    static final T AI_COMPARED_WITH_YOUR_EXPERIENCE = new T("Σύγκριση με την αίσθησή σου", "Compared with your experience");
    static final T AI_PERSONAL_SIGNATURE_INSIGHTS = new T("Τι δείχνει η προσωπική σου υπογραφή", "Personal signature insights");
    static final T AI_QUESTIONS_FOR_YOU_TO_CHECK = new T("Ερωτήσεις για να το ελέγξεις", "Questions for you to check");
    static final T AI_EXPERIMENT_FOR_NEXT_TIME = new T("Δοκιμή για την επόμενη φορά", "Experiment for next time");
    static final T AI_OPEN_NUMBERS = new T("Επίπεδο 3 · Νούμερα & Φυσιολογικοί Δείκτες  ▾", "Level 3 · Numbers & Physiological Indices  ▾");
    static final T AI_LOCAL_512_HZ_DSP = new T("Τοπική μέτρηση 512 Hz (DSP)", "Local 512 Hz DSP");
    static final T AI_ACTIVITY_CHAPTERS = new T("Κεφάλαια δραστηριότητας", "Activity chapters");
    static final T AI_MORE_INTERVALS = new T("ακόμη διαστήματα", "more intervals");
    static final T AI_CLOSE_NUMBERS = new T("Επίπεδο 3 · Νούμερα & Φυσιολογικοί Δείκτες  ▴", "Level 3 · Numbers & Physiological Indices  ▴");
    static final T AI_NOISE = new T("Θόρυβος", "Noise");
    static final T AI_OPEN = new T("Ανοιχτό", "Open");

    static final T AI_3_LEVEL_REPORT_OFFLINE_AI = new T("Ερμηνεία 3 Επιπέδων (Χωρίς AI & AI)", "3-Level Report (Offline & AI)");
    static final T AI_ANALYSE_NOW_OFFLINE = new T("Ανάλυση τώρα (χωρίς AI)", "Analyse now (offline)");
    static final T AI_RUN_REMOTE = new T("Ανάλυση AI", "AI Analysis");
    static final T AI_SETTINGS_BUTTON = new T("Ρυθμίσεις AI…", "AI Settings…");
    static final T AI_PREPARING_THE_OFFLINE_REPORT = new T("Ετοιμάζεται η τοπική αναφορά…", "Preparing the offline report…");
    static final T AI_WORKING = new T("Ανάλυση AI σε εξέλιξη…", "AI analysis in progress…");
    static final T AI_ANALYSIS_ERROR = new T("Σφάλμα ανάλυσης: ", "Analysis error: ");
    static final T AI_REPORT_CHIP = new T("Αναφορά AI", "AI report");
    static final T AI_OFFLINE = new T("Χωρίς AI", "Offline");
    static final T AI_OFFLINE_PREFIX = new T("Χωρίς AI · ", "Offline · ");
    static final T AI_REPORT_HINT = new T("Η τοπική ανάλυση συνδυάζει βάση, φάσεις και προηγούμενες σημάνσεις. Τα λόγια και τα νούμερα εμφανίζονται χωριστά.", "Local analysis uses the baseline, phases and earlier labels. Narrative and measurements appear separately.");
    static final T AI_THE_REPORT_COULD_NOT_BE_SAVED = new T("Προσοχή: η αναφορά δεν αποθηκεύτηκε στον δίσκο", "Warning: report could not be saved to disk");
    static final T AI_RETRY_SAVE = new T("Επανάληψη αποθήκευσης", "Retry Save");
    static final T AI_SAVING = new T("Αποθήκευση…", "Saving…");

    static final T AI_MORE_STEADY_THAN_PRIOR = new T("Το σταθερό σήμα κάλυψε μεγαλύτερο μέρος της καταγραφής από την πιο πρόσφατη συγκρίσιμη συνεδρία.", "Steady signal covered a greater share of this recording than in the most recent comparable session.");
    static final T AI_LESS_STEADY_THAN_PRIOR = new T("Το σταθερό σήμα κάλυψε μικρότερο μέρος της καταγραφής από την πιο πρόσφατη συγκρίσιμη συνεδρία.", "Steady signal covered a smaller share of this recording than in the most recent comparable session.");
    static final T AI_SELF_REPORTED_DAY = new T("Η δική σου περιγραφή της ημέρας", "Your description of the day");
    static final T AI_MARK_DIFFERS = new T("Η δική σου σήμανση διαφέρει από την εκτίμηση σε μέρος της πορείας. Κράτα τη δική σου παρατήρηση ως σημείο αναφοράς.", "Your label differs from the estimate during part of the session. Keep your observation as the reference.");
    static final T AI_MARK_AGREES = new T("Η εκτίμηση συνέπεσε με δική σου σήμανση σε μέρος της πορείας.", "The estimate coincided with your label during part of the session.");

    static final T AI_SHOWN_TEMPORARILY_BELOW_SO_IT_IS_NOT = new T("Εμφανίζεται προσωρινά εδώ για να μη χαθεί. Έλεγξε τον χώρο αποθήκευσης και πάτα επανάληψη αποθήκευσης.", "Shown temporarily below so it is not lost. Check storage space and tap Retry Save.");
}
