package gr.fourthway.brainlink2;

import android.graphics.Typeface;
import android.text.*;
import android.text.style.*;
import android.view.View;
import android.widget.*;
import java.util.*;

/** HistoryPane 911–1218. Both reports use the same native levels, with numbers closed at first. */
final class ReportView {
    private final Ui ui;
    ReportView(Ui ui) { this.ui = ui; }
    void renderStructuredReport(LinearLayout parent, Map<String,Object> s, Summary report, boolean offline) {
        LinearLayout l1 = ui.heroCard();
        l1.addView(ui.section(Texts.AI_LEVEL_1_AT_A_GLANCE.toString()));

        String headline = Ai.cleanInline(Json.str(s,"headline",""));
        if (!headline.isEmpty()) {
            TextView hl = ui.serif(headline, 18, Ui.GOLD);
            hl.setTextIsSelectable(true);
            ui.add(l1, hl, 6);
        }
        String overview = Ai.cleanInline(Json.str(s,"overview",""));
        if (!overview.isEmpty()) {
            TextView ov = ui.text(overview, 14.5f, Ui.TEXT);
            ov.setTextIsSelectable(true);
            ui.add(l1, ov, 8);
        }

        axis(l1,s,"physiology_axis",Texts.AI_BODY_DAY_PHYSIOLOGY,Ui.SAGE,Ui.BORDER,10);
        axis(l1,s,"practice_axis",Texts.AI_INNER_PRACTICE_PICTURE,Ui.GOLD,Ui.GOLD_DIM,8);
        ui.add(parent, l1, 0);

        LinearLayout l2 = ui.column();
        l2.setBackground(ui.box(Ui.ELEVATED, Ui.BORDER, 12));
        l2.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14));
        l2.addView(ui.section(Texts.AI_LEVEL_2_PROGRESSION_SIGNATURE_QUESTIONS.toString()));

        List<?> tl = Ai.list(s,"timeline");
        if (!tl.isEmpty()) {
            for (int i = 0; i < tl.size(); i++) {
                Map<String,Object> item = Ai.object(tl.get(i));
                if (item.isEmpty()) continue;
                String range = Ai.cleanInline(Json.str(item,"range",""));
                String tag = Ai.cleanInline(Json.str(item,"tag",""));
                String guess = Json.str(item,"bucket_guess","uncertain").trim();
                String desc = Ai.cleanInline(Json.str(item,"description",""));
                if (range.isEmpty() && desc.isEmpty()) continue;

                LinearLayout row = ui.column();
                row.setBackground(ui.box(Ui.SURFACE, Ui.BORDER, 10));
                row.setPadding(ui.dp(11), ui.dp(9), ui.dp(11), ui.dp(9));

                int tone = "noise".equals(guess) ? Ui.TERRACOTTA : Review.normalizeBucket(guess).isEmpty() ? Ui.MUTED : Ui.bucketColor(guess,false);
                LinearLayout head = ui.row();
                head.addView(ui.dot(tone, 9));
                TextView rngTv = ui.bold(range, 13, Ui.TEXT);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
                rlp.leftMargin = ui.dp(7);
                head.addView(rngTv, rlp);

                // The AI's guess, never shown like his own marks: it says "AI guess" and has an
                // outline only, while his own marked periods have filled badges.
                String badgeTxt = Texts.AI_GUESS.toString() + (!tag.isEmpty() ? tag : bucketGuessLabel(guess));
                TextView badge = ui.text(badgeTxt, 12, tone);
                badge.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
                badge.setBackground(ui.box(Ui.SURFACE, tone, 12));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
                blp.leftMargin = ui.dp(8);
                head.addView(badge, blp);
                row.addView(head);

                if (!desc.isEmpty()) selectable(row,desc,6);
                ui.add(l2, row, i == 0 ? 10 : 7);
            }
        }

        paragraph(l2,s,"alignment",Texts.AI_COMPARED_WITH_YOUR_EXPERIENCE,Ui.GOLD);
        paragraph(l2,s,"signature_insights",Texts.AI_PERSONAL_SIGNATURE_INSIGHTS,Ui.SAGE);

        List<?> qs = Ai.list(s,"questions_for_you");
        if (!qs.isEmpty()) {
            ui.add(l2, ui.bold(Texts.AI_QUESTIONS_FOR_YOU_TO_CHECK.toString(), 13, Ui.GOLD), 12);
            for (int i = 0; i < qs.size(); i++) {
                String q = Ai.cleanInline(String.valueOf(qs.get(i)));
                if (q.isEmpty()) continue;
                LinearLayout qBox = ui.column();
                qBox.setBackground(ui.box(Ui.GOLD_TINT, Ui.GOLD_DIM, 10));
                qBox.setPadding(ui.dp(11), ui.dp(8), ui.dp(11), ui.dp(8));
                TextView qtv = ui.text("• " + q, 13.5f, Ui.TEXT);
                qtv.setTextIsSelectable(true);
                qBox.addView(qtv);
                ui.add(l2, qBox, 6);
            }
        }

        paragraph(l2,s,"next_experiment",Texts.AI_EXPERIMENT_FOR_NEXT_TIME,Ui.GOLD);
        ui.add(parent, l2, 10);

        addCollapsibleNumbersDrawer(parent, Ai.list(s,"numbers_summary"), report, offline);
    }

    private void axis(LinearLayout parent, Map<String,Object> s, String key, Texts.T label, int color, int edge, int gap) {
        String value = Ai.cleanInline(Json.str(s,key,""));
        if (value.isEmpty()) return;
        LinearLayout box = ui.column();
        box.setBackground(ui.box(Ui.SURFACE,edge,10));
        box.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));
        box.addView(ui.bold(label.toString(),12.5f,color));
        selectable(box,value,4);
        ui.add(parent,box,gap);
    }

    private void paragraph(LinearLayout parent, Map<String,Object> s, String key, Texts.T label, int color) {
        String value = Ai.cleanInline(Json.str(s,key,""));
        if (value.isEmpty()) return;
        ui.add(parent,ui.bold(label.toString(),13,color),12);
        selectable(parent,value,4);
    }

    private void selectable(LinearLayout parent, String value, int gap) {
        TextView tv = ui.text(value,13.5f,Ui.TEXT);
        tv.setTextIsSelectable(true);
        ui.add(parent,tv,gap);
    }

    /** Cleanly renders legacy markdown reports (like v0.8.1) with zero raw asterisks/hashes. */
    void renderLegacyReport(LinearLayout parent, String rawText, Summary report) {
        TextView tv = ui.text("", 13.5f, Ui.TEXT);
        tv.setText(formatCleanMarkdownFallback(rawText));
        tv.setTextIsSelectable(true);
        ui.add(parent, tv, 0);
        if (report != null && !report.phases.isEmpty()) {
            addCollapsibleNumbersDrawer(parent, null, report, false);
        }
    }

    /** Level 3: Numbers & Fine DSP Indices — strictly separated and collapsed by default. */
    void addCollapsibleNumbersDrawer(LinearLayout parent, List<?> aiNumbers, Summary report, boolean offline) {
        final LinearLayout box = ui.column();
        box.setBackground(ui.box(Ui.ELEVATED, Ui.BORDER, 12));
        box.setPadding(ui.dp(14), ui.dp(11), ui.dp(14), ui.dp(11));

        final TextView toggle = ui.bold(Texts.AI_OPEN_NUMBERS.toString(), 13.5f, Ui.GOLD);
        box.addView(toggle);

        final LinearLayout body = ui.column();
        body.setVisibility(View.GONE);

        if (aiNumbers != null && aiNumbers.size() > 0) {
            for (int i = 0; i < aiNumbers.size(); i++) {
                Map<String,Object> item = Ai.object(aiNumbers.get(i));
                if (item.isEmpty()) continue;
                String lbl = Ai.cleanInline(Json.str(item,"label",""));
                String val = Ai.cleanInline(Json.str(item,"value",""));
                if (lbl.isEmpty() && val.isEmpty()) continue;
                LinearLayout row = ui.column();
                row.setBackground(ui.box(Ui.SURFACE, Ui.BORDER, 8));
                row.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
                if (!lbl.isEmpty()) row.addView(ui.bold(lbl, 12, Ui.GOLD));
                if (!val.isEmpty()) {
                    TextView vtv = ui.text(val, 12.5f, Ui.TEXT);
                    vtv.setTextIsSelectable(true);
                    ui.add(row, vtv, 2);
                }
                ui.add(body, row, i == 0 ? 10 : 6);
            }
        }

        boolean showMeasured = !offline || aiNumbers == null || aiNumbers.isEmpty();
        if (report != null && report.cleanPercent > 0 && (showMeasured || !report.activities.isEmpty() || !report.phases.isEmpty())) {
            LinearLayout dsp = ui.column();
            dsp.setBackground(ui.box(Ui.SURFACE, Ui.BORDER, 8));
            dsp.setPadding(ui.dp(10), ui.dp(9), ui.dp(10), ui.dp(9));
            dsp.addView(ui.bold(Texts.AI_LOCAL_512_HZ_DSP.toString(), 12, Ui.MUTED));
            if (showMeasured) for (Object value : LocalReport.measuredNumbers(report)) {
                Map<String,Object> row = Ai.object(value);
                ui.add(dsp, ui.text(Json.str(row,"label","")+" · "+Json.str(row,"value",""), 12, Ui.MUTED), 4);
            }

            if (!report.activities.isEmpty()) {
                StringBuilder actLines = new StringBuilder();
                for (Recording.Mark am : report.activities) {
                    if (actLines.length() > 0) actLines.append("\n");
                    actLines.append(Texts.dialClock(am.atMs)).append("  ·  ")
                        .append(am.label.isEmpty() ? am.id : am.label);
                }
                ui.add(dsp, ui.bold(Texts.AI_ACTIVITY_CHAPTERS.toString(), 11.5f, Ui.GOLD), 8);
                ui.add(dsp, ui.text(actLines.toString(), 11.5f, Ui.MUTED), 3);
            }

            if (!report.phases.isEmpty()) {
                StringBuilder phaseLines = new StringBuilder();
                int shown = 0;
                for (Summary.Phase p : report.phases) {
                    if (shown >= 40) {
                        phaseLines.append("\n… (").append(report.phases.size() - shown).append(" ")
                            .append(Texts.AI_MORE_INTERVALS.toString()).append(")");
                        break;
                    }
                    if (phaseLines.length() > 0) phaseLines.append("\n");
                    phaseLines.append(Texts.dialClock(p.startMs)).append("–").append(Texts.dialClock(p.endMs))
                        .append("  ·  ").append(Texts.phaseLabel(p.state));
                    if (!Double.isNaN(p.meanDAlphaDb)) {
                        phaseLines.append(String.format(Locale.ROOT, " (α %+.1f dB)", p.meanDAlphaDb));
                    }
                    shown++;
                }
                ui.add(dsp, ui.text(phaseLines.toString(), 11.5f, Ui.DIM), 6);
            }
            ui.add(body, dsp, 8);
        }

        box.addView(body);
        final boolean[] open = {false};
        toggle.setOnClickListener(v -> {
            open[0] = !open[0];
            body.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            toggle.setText(open[0]
                ? Texts.AI_CLOSE_NUMBERS.toString()
                : Texts.AI_OPEN_NUMBERS.toString());
        });
        ui.add(parent, box, 10);
    }
    static CharSequence formatCleanMarkdownFallback(String raw) {
        if (raw == null) return "";
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = raw.replace("\r\n", "\n").split("\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.equals("---") || t.equals("***")) continue;
            if (t.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                out.append('\n');
                continue;
            }
            if (t.startsWith("#")) {
                String head = Ai.cleanInline(t.replaceFirst("^#+\\s*", ""));
                int start = out.length();
                out.append(head).append('\n');
                out.setSpan(new StyleSpan(Typeface.BOLD), start, start + head.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(Ui.GOLD), start, start + head.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            boolean bullet = t.startsWith("* ") || t.startsWith("- ");
            String body = bullet ? t.substring(2).trim() : t;
            if (bullet) out.append("• ");
            appendInlineBold(out, body.replace("`", ""));
            out.append('\n');
        }
        return out;
    }

    private static void appendInlineBold(SpannableStringBuilder out, String text) {
        int pos = 0;
        while (pos < text.length()) {
            int open = text.indexOf("**", pos);
            if (open < 0) {
                out.append(text.substring(pos));
                return;
            }
            int close = text.indexOf("**", open + 2);
            if (close < 0) {
                out.append(text.substring(pos).replace("**", ""));
                return;
            }
            out.append(text.substring(pos, open));
            int s = out.length();
            String inner = text.substring(open + 2, close);
            out.append(inner);
            out.setSpan(new StyleSpan(Typeface.BOLD), s, s + inner.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            pos = close + 2;
        }
    }
    private static String bucketGuessLabel(String guess) {
        if ("noise".equals(guess)) return Texts.AI_NOISE.toString();
        String c = Review.normalizeBucket(guess);
        if (!c.isEmpty()) return Review.stateLabel(c);
        return Texts.AI_OPEN.toString();
    }
}
