package gr.fourthway.brainlink2;

/** The choices on PracticePane 176-327, 423-456, 774-884 and DayPane 247-274. */
final class Practice {
    static final int RESEARCH = 0, SITTING = 1, BODY = 2, COMPARISON = 3, OWN = 4;
    private static final String[] KINDS = {"research", "sitting", "body_point", "control_usual", "custom"};
    private static final String[] ACTIVITIES = {"reading", "computer_work", "walking", "everyday_task", ""};
    private static final String[] STATES = {"calm", "stressed", "hyperaroused", "tired"};
    private static final String[] POSTURES = {"sitting", "lying", "active"};
    static final String[] TASKS = {"mental_plan", "mental_count", "reading", "quiet"};
    static final int[] LENGTHS = {3, 5, 10, 20, 0}, RESEARCH_LENGTHS = {4, 6, 8, 10, 0};
    private static final int[] DAY_LENGTHS = {0, 30, 60, 120}, REFERENCES = {30, 60, 0};

    int kind = SITTING, body, activity, duration = 1, state, eyes, posture, reference = 1, task;
    int researchKind, researchLength = 3;
    String bodyWords = "", activityWords = "", durationWords = "5", researchWords = "10", place = "", aim = "";

    void chooseKind(int index) {
        kind = index;
        if (kind == SITTING) {
            eyes = posture = task = 0;
        } else if (hasActivity()) {
            eyes = 1;
            task = 2;
        } else if (kind == RESEARCH) chooseResearch(researchKind);
    }

    void chooseResearch(int index) {
        researchKind = eyes = index;
        posture = 0;
    }

    void chooseEyes(int index) {
        eyes = index;
        if (eyes == 0 && task == 2) task = 0;
        else if (eyes == 1 && task < 2) task = 2;
    }

    boolean hasActivity() { return kind == BODY || kind == COMPARISON; }

    int minutes() {
        boolean research = kind == RESEARCH;
        int preset = research ? RESEARCH_LENGTHS[researchLength] : LENGTHS[duration];
        if (preset != 0) return preset;
        try {
            int value = Integer.parseInt((research ? researchWords : durationWords).trim());
            int min = research ? ResearchPlan.MIN_MINUTES : 1, max = research ? ResearchPlan.MAX_MINUTES : 60;
            return value >= min && value <= max ? value : -1;
        } catch (NumberFormatException invalid) { return -1; }
    }

    int referenceSeconds() { return REFERENCES[reference]; }

    /** RecordScreen's saved indexes: a length missing from the first app's chips is still available as Custom. */
    void restoreSteps(int sittingStep, int researchStep) {
        int[] old = {3, 5, 10, 15, 20, 30, 45, 60};
        int length = old[Math.max(0, Math.min(old.length - 1, sittingStep))];
        duration = preset(LENGTHS, length);
        durationWords = Integer.toString(length);
        length = ResearchPlan.clampMinutes(4 + researchStep);
        researchLength = preset(RESEARCH_LENGTHS, length);
        researchWords = Integer.toString(length);
    }

    private static int preset(int[] choices, int minutes) {
        for (int i = 0; i < choices.length - 1; i++) if (choices[i] == minutes) return i;
        return choices.length - 1;
    }

    /** A new config for each tap, independent of subsequent typing and language switches. */
    Recorder.Config config(boolean testRun) {
        int length = minutes();
        if (length < 1 || (kind == OWN && aim.trim().isEmpty())) return null;
        Recorder.Config c = new Recorder.Config();
        c.kind = KINDS[kind];
        c.minutes = length;
        c.eyes = eyes == 1 ? "open" : "closed";
        c.posture = POSTURES[posture];
        c.dayState = STATES[state];
        c.baselineTask = TASKS[task];
        c.referenceSec = referenceSeconds();
        if (kind == RESEARCH) {
            c.research = researchKind == 1 ? "B" : "A";
            c.place = words(place, Texts.BELLY);
            c.activity = (researchKind == 1 ? Texts.READING : Texts.SITTING).toString();
            c.testRun = testRun;
        } else {
            c.place = body == Texts.BODY_POINTS.length - 1 ? words(bodyWords, Texts.FREE_POINT) : Texts.BODY_POINTS[body].toString();
            if (hasActivity()) {
                c.activityId = ACTIVITIES[activity];
                c.activity = c.activityId.isEmpty() ? words(activityWords, Texts.OTHER_ACTIVITY) : Texts.PRACTICE_ACTIVITIES[activity].toString();
            }
            c.aim = aim.trim();
        }
        c.title = Texts.practiceTitle(c);
        return c;
    }

    static Recorder.Config day(int duration, int state) {
        Recorder.Config c = new Recorder.Config();
        c.day = true;
        c.requireHeadset = true;
        c.minutes = DAY_LENGTHS[duration];
        c.eyes = "open";
        c.dayState = STATES[state];
        c.title = Texts.dayTitle(c.minutes);
        return c;
    }

    private static String words(String typed, Texts.T fallback) {
        String text = typed.trim();
        return text.isEmpty() ? fallback.toString() : text;
    }
}
