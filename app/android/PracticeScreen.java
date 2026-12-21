package gr.fourthway.brainlink2;

import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.ZoneId;
import java.util.Locale;

/** PracticePane 118-330, 407-550, 598-600, 846-884, 952-970 and 985-1154, on v2's recorder. */
final class PracticeScreen extends RecordingPane {
    private final Practice form;
    private final boolean test;
    private final LinearLayout dayBanner, aimOfDay, researchGroup, bodyGroup, activityGroup, durationGroup, baseline, researchCard;
    private final TextView bannerText, dayAim, categoryNote, aimLabel, taskLabel, hint, signals, offline;
    private final TextView guide, referenceContact, title, counts, step, now, instruction;
    private final EditText place, customBody, customActivity, customMinutes, researchMinutes, aim;
    private final String defaultPlace = Texts.BELLY.toString();
    private final Choice eyes, posture, task;
    private final Button start, finish;
    private final Views.Ring baseRing, activeRing;

    PracticeScreen(MainActivity host, PracticeScreen previous) {
        super(host, false);
        test = RecordService.testBuild(host);
        form = previous == null ? restore(host.prefs) : previous.draft();
        if (previous != null) carry(previous);
        LinearLayout banner = ui.card();
        banner.addView(ui.section(Texts.DAY_RUNNING.toString()));
        bannerText = ui.text("", 14, Ui.TEXT);
        ui.add(banner, bannerText, 6);
        ui.add(banner, ui.equalRow(ui.button(Texts.BACK_DAY.toString(), Ui.PRIMARY, v -> host.open(Today.DAY)),
            ui.button(Texts.SAVE_DAY_PRACTICE.toString(), Ui.NEUTRAL, v -> confirmFinish(Texts.SWITCH_ASK, Texts.FINISH_DAY, Texts.KEEP_DAY, false, "switched_to_practice"))), 14);
        dayBanner = ui.column();
        ui.add(dayBanner, banner, 4);

        aimOfDay = ui.column();
        aimOfDay.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        aimOfDay.addView(ui.section(Texts.PRACTICE_AIM_DAY.toString()));
        dayAim = ui.serif("", 16, Ui.TEXT);
        ui.add(aimOfDay, dayAim, 3);
        ui.add(setup, aimOfDay, 14);
        LinearLayout exercise = ui.card();
        exercise.addView(ui.section(Texts.KIND.toString()));
        pick(exercise, Texts.KINDS, form.kind, 10, form::chooseKind);
        categoryNote = ui.text("", 13, Ui.MUTED);
        ui.add(exercise, categoryNote, 8);

        // PracticePane 199-241: both Research rows, their notes and cues, and any length from 4 to 10.
        researchGroup = group(exercise, Texts.RESEARCH_WHICH);
        Choice which = Choice.rows(ui, Texts.RESEARCH_KINDS, Texts.RESEARCH_KIND_NOTES, form.researchKind);
        which.onChange(i -> { form.chooseResearch(i); updateSetup(); });
        ui.add(researchGroup, which.view(), 10);
        ui.add(researchGroup, ui.section(Texts.PLACE.toString()), 18);
        place = input(researchGroup, Texts.RESEARCH_PLACE, form.place.isEmpty() ? defaultPlace : form.place, 10);
        ui.add(researchGroup, ui.section(Texts.RESEARCH_LENGTH.toString()), 18);
        lengthChoice(researchGroup, Practice.RESEARCH_LENGTHS, form.researchLength, i -> form.researchLength = i);
        researchMinutes = minutesInput(researchGroup, Texts.RESEARCH_MIN_HINT, form.researchWords);
        ui.add(researchGroup, ui.section(Texts.SIGNALS.toString()), 18);
        signals = ui.text("", 13.5f, Ui.MUTED);
        ui.add(researchGroup, signals, 6);
        Button sensing = ui.button(Texts.SIGNAL_EFFORT.toString(), Ui.NEUTRAL, v -> host.service.testCue(true));
        Button usual = ui.button(Texts.SIGNAL_USUAL.toString(), Ui.NEUTRAL, v -> host.service.testCue(false));
        sensing.setTextSize(14);
        usual.setTextSize(14);
        ui.add(researchGroup, ui.equalRow(sensing, usual), 10);
        ui.add(researchGroup, ui.section(Texts.ONE_THING.toString()), 18);
        ui.add(researchGroup, ui.text(Texts.ONE_THING_NOTE.toString(), 13.5f, Ui.TEXT), 6);

        bodyGroup = group(exercise, Texts.OBS_POINT);
        pick(bodyGroup, Texts.BODY_POINTS, form.body, 10, i -> form.body = i);
        customBody = input(bodyGroup, Texts.POINT_HINT, form.bodyWords, 8);
        activityGroup = group(exercise, Texts.ACTIVITY_LABEL);
        pick(activityGroup, Texts.PRACTICE_ACTIVITIES, form.activity, 10, i -> form.activity = i);
        customActivity = input(activityGroup, Texts.ACTIVITY_HINT, form.activityWords, 8);
        durationGroup = group(exercise, Texts.LENGTH);
        lengthChoice(durationGroup, Practice.LENGTHS, form.duration, i -> form.duration = i);
        customMinutes = minutesInput(durationGroup, Texts.MIN_HINT, form.durationWords);
        aimLabel = ui.section("");
        ui.add(exercise, aimLabel, 18);
        aim = input(exercise, Texts.EXERCISE_AIM_HINT, form.aim, 10);
        ui.add(exercise, ui.section(Texts.TODAY_STATE.toString()), 18);
        pick(exercise, Texts.DAY_STATES, form.state, 8, i -> form.state = i);
        ui.add(exercise, ui.section(Texts.EYES_POSTURE.toString()), 16);
        eyes = pick(exercise, new Texts.T[]{Texts.EYES_CLOSED, Texts.EYES_OPEN}, form.eyes, 8, form::chooseEyes);
        posture = pick(exercise, Texts.POSTURES, form.posture, 8, i -> form.posture = i);
        ui.add(exercise, ui.section(Texts.PRE_BASE.toString()), 18);
        pick(exercise, Texts.REFERENCES, form.reference, 8, i -> form.reference = i);
        taskLabel = ui.section(Texts.BASE_TASK.toString());
        ui.add(exercise, taskLabel, 12);
        task = pick(exercise, Texts.BASE_TASKS, form.task, 8, i -> form.task = i);
        hint = ui.text("", 12.5f, Ui.MUTED);
        ui.add(exercise, hint, 6);
        ui.add(setup, exercise, 14);
        offline = ui.text("", 13, Ui.TERRACOTTA);
        ui.add(setup, offline, 14);
        start = startButton(Texts.START_PRACTICE, this::startTap);
        ui.add(setup, centered(ui.text(Texts.BACKGROUND.toString(), 12.5f, Ui.MUTED)), 10);

        baseline = ui.heroCard();
        baseline.addView(ui.section(Texts.BASE_STEP.toString()));
        baseRing = ring(baseline, 170, 8);
        guide = ui.text("", 14, Ui.TEXT);
        ui.add(baseline, guide, 10);
        referenceContact = ui.text("", 13.5f, Ui.MUTED);
        ui.add(baseline, referenceContact, 6);
        ui.add(baseline, ui.equalRow(ui.button(Texts.SKIP.toString(), Ui.PRIMARY, v -> host.service.skipReference(shownSession)),
            ui.button(Texts.CANCEL_STEP.toString(), Ui.NEUTRAL, v -> host.service.cancelReference(shownSession))), 16);

        LinearLayout status = ui.heroCard();
        title = centered(ui.serif("", 19, Ui.TEXT));
        status.addView(title);
        activeRing = ring(status, 174, 8);
        ui.add(status, activeSignal, 6);
        counts = centered(ui.text("", 13, Ui.TEXT));
        ui.add(status, counts, 8);
        ui.add(active, status, 4);
        researchCard = ui.heroCard();
        step = ui.section("");
        researchCard.addView(step);
        now = ui.serif("", 27, Ui.GOLD);
        ui.add(researchCard, now, 8);
        instruction = ui.text("", 14.5f, Ui.TEXT);
        ui.add(researchCard, instruction, 8);
        Button caught = ui.button(Texts.CAUGHT.toString(), Ui.NEUTRAL, v -> host.service.caught("screen"));
        caught.setBackground(ui.pressable(Ui.GOLD_TINT, Ui.GOLD, 12));
        height(caught, 64);
        caught.setTextSize(16);
        ui.add(researchCard, caught, 18);
        ui.add(researchCard, ui.text(Texts.CAUGHT_NOTE.toString(), 12.5f, Ui.MUTED), 8);
        ui.add(active, researchCard, 12);
        finish = ui.button("", Ui.DANGER, v -> {
            boolean research = !host.service.snapshot().research.isEmpty();
            confirmFinish(research ? Texts.STOP_ASK : Texts.PRACTICE_ASK, research ? Texts.STOP_YES : Texts.FINISH, Texts.KEEP_GOING, research, "participant");
        });
        ui.add(active, finish, 12);
        researchMinutes.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable text) { form.researchWords = text.toString(); schedule(); }
        });
        updateSetup();
    }

    private LinearLayout group(LinearLayout parent, Texts.T heading) {
        LinearLayout child = ui.column();
        child.addView(ui.section(heading.toString()));
        ui.add(parent, child, 18);
        return child;
    }

    private Choice pick(LinearLayout parent, Texts.T[] labels, int initial, int margin, Choice.Listener set) {
        Choice choice = Choice.chips(ui, labels, initial);
        choice.onChange(i -> { set.onChange(i); updateSetup(); });
        ui.add(parent, choice.view(), margin);
        return choice;
    }

    private void lengthChoice(LinearLayout parent, int[] lengths, int initial, Choice.Listener set) {
        String[] labels = new String[lengths.length];
        for (int i = 0; i < labels.length; i++) labels[i] = lengths[i] == 0 ? Texts.CUSTOM_TIME.toString() : lengths[i] + Texts.MIN_UNIT.toString();
        Choice choice = Choice.chips(ui, labels, initial, 8);
        choice.onChange(i -> { set.onChange(i); updateSetup(); });
        ui.add(parent, choice.view(), 10);
    }

    private EditText input(LinearLayout parent, Texts.T hint, String value, int margin) {
        EditText input = ui.input(hint.toString(), false);
        input.setText(value);
        ui.add(parent, input, margin);
        return input;
    }

    private EditText minutesInput(LinearLayout parent, Texts.T hint, String value) {
        EditText input = input(parent, hint, value, 8);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        return input;
    }

    private void updateSetup() {
        boolean research = form.kind == Practice.RESEARCH;
        categoryNote.setText(Texts.KIND_NOTES[form.kind].toString());
        visible(researchGroup, research);
        visible(researchMinutes, Practice.RESEARCH_LENGTHS[form.researchLength] == 0);
        visible(bodyGroup, form.kind == Practice.BODY);
        visible(customBody, form.body == Texts.BODY_POINTS.length - 1);
        visible(activityGroup, form.hasActivity());
        visible(customActivity, form.activity == Texts.PRACTICE_ACTIVITIES.length - 1);
        visible(durationGroup, !research);
        visible(customMinutes, Practice.LENGTHS[form.duration] == 0);
        visible(aim, !research);
        visible(aimLabel, !research);
        aimLabel.setText(Ui.upper((form.kind == Practice.OWN ? Texts.EXERCISE_AIM : Texts.AIM_OPTIONAL).toString()));
        eyes.select(form.eyes);
        posture.select(form.posture);
        task.select(form.task);
        visible(taskLabel, form.referenceSeconds() > 0);
        visible(task.view(), form.referenceSeconds() > 0);
        hint.setText(Texts.baselineHint(form));
        hint.setTextColor(form.referenceSeconds() > 0 ? Ui.MUTED : Ui.DIM);
        start.setText((research ? Texts.START_RESEARCH : Texts.START_PRACTICE).toString());
        offline.setText((research && !test ? Texts.RESEARCH_NEEDS_LINK : Texts.NO_HEADSET).toString());
        schedule();
    }

    private void schedule() {
        if (form.kind != Practice.RESEARCH) return;
        int minutes = form.minutes();
        String schedule = minutes <= 0 ? Texts.CHOOSE_RESEARCH_LENGTH.toString()
            : String.format(Locale.ROOT, (test ? Texts.TEST_SCHEDULE : Texts.SCHEDULE).toString(), ResearchPlan.blocksForMinutes(minutes),
                Texts.dialClock(ResearchPlan.effectiveBlockMs(minutes, test)), ResearchPlan.effectiveLeadInMs(test) / 1000L);
        signals.setText(schedule + Texts.SIGNALS_NOTE);
    }

    private Practice draft() {
        String typed = place.getText().toString();
        if (!form.place.isEmpty() || !typed.equals(defaultPlace)) form.place = typed;
        form.bodyWords = customBody.getText().toString();
        form.activityWords = customActivity.getText().toString();
        form.durationWords = customMinutes.getText().toString();
        form.aim = aim.getText().toString();
        return form;
    }

    private void startTap() {
        Recorder.Config config = draft().config(test);
        if (config == null) {
            boolean length = form.minutes() < 1, research = form.kind == Practice.RESEARCH;
            EditText field = length ? (research ? researchMinutes : customMinutes) : aim;
            field.setError((length ? (research ? Texts.BAD_RESEARCH_MIN : Texts.BAD_MIN) : Texts.NEED_AIM).toString());
            field.requestFocus();
        } else if (start(config)) {
            host.prefs.edit().putInt("practiceKind", form.kind).putInt("body", form.body).putInt("activity", form.activity)
                .putInt("duration", form.duration).putString("durationWords", form.durationWords).putString("bodyWords", form.bodyWords)
                .putString("activityWords", form.activityWords).putInt("practiceState", form.state).putBoolean("eyesOpen", form.eyes == 1)
                .putInt("posture", form.posture).putInt("baselineChoice", form.reference).putInt("baselineTask", form.task)
                .putInt("which", form.researchKind).putString("place", form.place).putInt("researchLength", form.researchLength)
                .putString("researchWords", form.researchWords).apply();
        }
    }

    private static Practice restore(SharedPreferences prefs) {
        Practice p = new Practice();
        p.researchKind = prefs.getInt("which", 0);
        p.chooseKind(prefs.getInt("practiceKind", prefs.getInt("kind", 0) == 2 ? Practice.RESEARCH : Practice.SITTING));
        p.body = prefs.getInt("body", 0);
        p.activity = prefs.getInt("activity", 0);
        p.state = prefs.getInt("practiceState", 0);
        p.eyes = prefs.getBoolean("eyesOpen", p.eyes == 1) ? 1 : 0;
        p.posture = prefs.getInt("posture", p.posture);
        p.task = prefs.getInt("baselineTask", p.task);
        p.reference = prefs.getInt("baselineChoice", prefs.getBoolean("reference", true) ? 1 : 2);
        p.place = prefs.getString("place", "");
        p.activityWords = prefs.getString("activityWords", "");
        p.bodyWords = prefs.getString("bodyWords", "");
        p.restoreSteps(prefs.getInt("sittingStep", 1), prefs.getInt("researchStep", 6));
        p.duration = prefs.getInt("duration", p.duration);
        p.durationWords = prefs.getString("durationWords", p.durationWords);
        p.researchLength = prefs.getInt("researchLength", p.researchLength);
        p.researchWords = prefs.getString("researchWords", p.researchWords);
        return p;
    }

    void show(Recorder.Snapshot s) {
        if (s.phase == Recorder.Phase.IDLE) {
            present(setup, s);
            Today.Aim today = TodayStore.get(host).aim(Today.day(System.currentTimeMillis(), ZoneId.systemDefault()));
            visible(aimOfDay, today != null);
            if (today != null) dayAim.setText(today.text);
            visible(offline, s.link != Link.State.STREAMING);
        } else if (s.day) {
            present(dayBanner, s);
            bannerText.setText(String.format(Locale.ROOT, Texts.DAY_BANNER.toString(), Texts.dialClock(s.elapsedMs)));
        } else if (s.phase == Recorder.Phase.REFERENCE) {
            present(baseline, s);
            guide.setText(Texts.baselineGuide(s));
            referenceContact.setText(Texts.referenceSignal(s));
            referenceContact.setTextColor(s.link != Link.State.STREAMING || s.poorSignal > 50 ? Ui.TERRACOTTA : Ui.MUTED);
            baseRing.show(Ui.upper(Texts.BASELINE.toString()), Texts.dialClock(s.referenceLeftSec * 1000L),
                Texts.CLEAN + Integer.toString(s.referenceCleanSec) + " / " + s.referenceSec + " s",
                (s.referenceSec - s.referenceLeftSec) / (float) s.referenceSec, false, Ui.GOLD);
        } else {
            present(active, s);
            boolean research = !s.research.isEmpty();
            title.setText(s.title);
            visible(researchCard, research);
            visible(counts, research);
            finish.setText((research ? Texts.STOP_RESEARCH : Texts.FINISH_PRACTICE).toString());
            if (research) showResearch(s);
            else clock(activeRing, s, "", Ui.GOLD);
        }
    }

    private void showResearch(Recorder.Snapshot s) {
        boolean lead = s.block < 0, reading = "B".equals(s.research);
        clock(activeRing, s, (lead ? Texts.LEAD_IN : s.effort ? Texts.SENSING : Texts.AS_USUAL).toString(), lead ? Ui.MUTED : s.effort ? Ui.GOLD : Ui.SLATE_BLUE);
        counts.setText(Texts.CATCHES + Integer.toString(s.catches));
        long wait = Math.max(0L, ResearchPlan.effectiveLeadInMs(test) - s.elapsedMs + 999L) / 1000L;
        step.setText(Ui.upper(lead ? Texts.STARTING_IN + Long.toString(wait) + "″"
            : String.format(Locale.ROOT, Texts.STRETCH.toString(), s.block + 1, ResearchPlan.blocksForMinutes(ResearchPlan.DEFAULT_MINUTES))));
        now.setText(lead ? Texts.READY.toString() : Texts.asks(s));
        now.setTextColor(lead ? Ui.MUTED : s.effort ? Ui.GOLD : Ui.TEXT);
        instruction.setText((lead ? Texts.LEAD_NOTES[reading ? 1 : 0] : Texts.DO_NOW[(reading ? 2 : 0) + (s.effort ? 1 : 0)]).toString());
    }
}
