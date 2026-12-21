package gr.fourthway.brainlink2;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * The first app's look, copied from its Ui (v0.13.10): the colours of the active skin and the
 * cards, buttons, chips and headings made from them. Left out until a part needs them: the text
 * input, the list dialog, the metric tile and the gauge and delta bars. Changed: the wording comes
 * from Texts, and the skin is loaded and saved here.
 *
 * Dynamic skin-aware palette and premium tactile widgets.
 * All color tokens update live whenever {@link Theme#apply(Theme.Skin)} runs.
 */
final class Ui {
    private static final String PREFS = "ui";
    private static final String KEY_SKIN = "skin_id";

    static int BG = Theme.OBSIDIAN.bg;
    static int BG_GLOW = Theme.OBSIDIAN.bgGlow;
    static int SURFACE = Theme.OBSIDIAN.surface;
    static int SURFACE_TOP = Theme.OBSIDIAN.surfaceTop;
    static int ELEVATED = Theme.OBSIDIAN.elevated;
    static int CARD_INNER = Theme.OBSIDIAN.cardInner;
    static int BORDER = Theme.OBSIDIAN.border;
    static int BORDER_HIGHLIGHT = Theme.OBSIDIAN.borderHighlight;
    static int GOLD = Theme.OBSIDIAN.gold;
    static int GOLD_BRIGHT = Theme.OBSIDIAN.goldBright;
    static int GOLD_DIM = Theme.OBSIDIAN.goldDim;
    static int GOLD_TINT = Theme.OBSIDIAN.goldTint;
    static int ON_ACCENT = Theme.OBSIDIAN.onAccent;
    static int TEXT = Theme.OBSIDIAN.text;
    static int MUTED = Theme.OBSIDIAN.muted;
    static int DIM = Theme.OBSIDIAN.dim;
    static int SAGE = Theme.OBSIDIAN.sage;
    static int SAGE_TINT = Theme.OBSIDIAN.sageTint;
    static int TERRACOTTA = Theme.OBSIDIAN.terracotta;
    static int TERRACOTTA_TINT = Theme.OBSIDIAN.terracottaTint;
    static int SLATE_BLUE = Theme.OBSIDIAN.slateBlue;
    static int SLATE_TINT = Theme.OBSIDIAN.slateTint;
    static int VIOLET = Theme.OBSIDIAN.violet;
    static int VIOLET_TINT = Theme.OBSIDIAN.violetTint;
    static int TEAL = Theme.OBSIDIAN.teal;
    static int AMBER = Theme.OBSIDIAN.amber;
    static int GRID = Theme.OBSIDIAN.grid;
    static int RIPPLE = Theme.OBSIDIAN.ripple;
    static int CROSSHAIR = Theme.OBSIDIAN.crosshair;
    static boolean IS_LIGHT = Theme.OBSIDIAN.isLight;
    static boolean SERIF_HEADINGS = Theme.OBSIDIAN.serifHeadings;

    static final int PRIMARY = 0;
    static final int NEUTRAL = 1;
    static final int OUTLINE = 2;
    static final int DANGER = 3;

    static void syncFromTheme(Theme.Skin s) {
        BG = s.bg;
        BG_GLOW = s.bgGlow;
        SURFACE = s.surface;
        SURFACE_TOP = s.surfaceTop;
        ELEVATED = s.elevated;
        CARD_INNER = s.cardInner;
        BORDER = s.border;
        BORDER_HIGHLIGHT = s.borderHighlight;
        GOLD = s.gold;
        GOLD_BRIGHT = s.goldBright;
        GOLD_DIM = s.goldDim;
        GOLD_TINT = s.goldTint;
        ON_ACCENT = s.onAccent;
        TEXT = s.text;
        MUTED = s.muted;
        DIM = s.dim;
        SAGE = s.sage;
        SAGE_TINT = s.sageTint;
        TERRACOTTA = s.terracotta;
        TERRACOTTA_TINT = s.terracottaTint;
        SLATE_BLUE = s.slateBlue;
        SLATE_TINT = s.slateTint;
        VIOLET = s.violet;
        VIOLET_TINT = s.violetTint;
        TEAL = s.teal;
        AMBER = s.amber;
        GRID = s.grid;
        RIPPLE = s.ripple;
        CROSSHAIR = s.crosshair;
        IS_LIGHT = s.isLight;
        SERIF_HEADINGS = s.serifHeadings;
    }

    static void loadSkin(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Theme.applyById(sp.getString(KEY_SKIN, Theme.OBSIDIAN.id));
        syncFromTheme(Theme.current());
    }

    static void saveSkin(Context context, String skinId) {
        Theme.Skin target = Theme.byId(skinId);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SKIN, target.id).apply();
        Theme.apply(target);
        syncFromTheme(target);
    }

    final Context context;
    private final float density;

    Ui(Context context) {
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    int dp(float value) { return Math.round(density * value); }

    GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    GradientDrawable gradientBox(int topFill, int bottomFill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topFill, bottomFill});
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    /** A box that answers a touch with a skin-matched ripple. */
    Drawable pressable(int fill, int stroke, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), box(fill, stroke, radiusDp), box(0xffffffff, 0, radiusDp));
    }

    Drawable pressableGradient(int topFill, int bottomFill, int stroke, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE),
            gradientBox(topFill, bottomFill, stroke, radiusDp),
            box(0xffffffff, 0, radiusDp));
    }

    /**
     * v2's own. Android cuts what a letter draws left of the text's edge, and padding moves the cut
     * with it: on the Motorola the accent of a Greek capital at the start of a line lost its left
     * part. On the S23 a line that the text had wrapped lost it too. Three cuts stand in the accent's
     * way: the text's own, which a shadow that draws nothing widens by its radius; its parent's at the
     * text's bounds; and its parent's at its own padding, where a card's texts begin. column() and
     * row() lift the last two.
     */
    TextView text(String value, float sp, int color) {
        TextView tv = new TextView(context);
        tv.setText(value);
        tv.setShadowLayer(dp(3), 0, 0, 0);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(dp(2.5f), 1f);
        return tv;
    }

    /** Display / editorial heading: classical Serif on contemplative skins, architectural Medium Sans on modernist skins. */
    TextView serif(String value, float sp, int color) {
        TextView tv = text(value, sp, color);
        if (SERIF_HEADINGS) {
            tv.setTypeface(Typeface.SERIF);
        } else {
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tv.setLetterSpacing(-0.01f);
        }
        return tv;
    }

    TextView bold(String value, float sp, int color) {
        TextView tv = text(value, sp, color);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return tv;
    }

    /** Refined small-caps overline that names a group inside a card. */
    TextView section(String value) {
        TextView tv = text(upper(value), 10.8f, GOLD);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setLetterSpacing(0.14f);
        return tv;
    }

    /** Capitals for the small headings, without the Greek accents (from the first app's Strings). */
    static String upper(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case 'ά': case 'Ά': c = 'α'; break;
                case 'έ': case 'Έ': c = 'ε'; break;
                case 'ή': case 'Ή': c = 'η'; break;
                case 'ί': case 'Ί': case 'ΐ': c = 'ι'; break;
                case 'ό': case 'Ό': c = 'ο'; break;
                case 'ύ': case 'Ύ': case 'ΰ': c = 'υ'; break;
                case 'ώ': case 'Ώ': c = 'ω'; break;
                default: break;
            }
            out.append(c);
        }
        return out.toString().toUpperCase(new Locale("el", "GR"));
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        l.setClipToPadding(false);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setClipChildren(false);
        l.setClipToPadding(false);
        return l;
    }

    /** Layered surface card with subtle top-to-bottom luminosity and generous breathing room. */
    LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(gradientBox(SURFACE_TOP, SURFACE, BORDER, 16));
        l.setPadding(dp(17), dp(15), dp(17), dp(17));
        if (IS_LIGHT) l.setElevation(dp(1.5f));
        return l;
    }

    /** Elevated focal card with subtle accent wash and highlighted border for active timers & studio headers. */
    LinearLayout heroCard() {
        LinearLayout l = column();
        int topWash = blendColor(SURFACE_TOP, GOLD_TINT, IS_LIGHT ? 0.38f : 0.30f);
        l.setBackground(gradientBox(topWash, SURFACE, BORDER_HIGHLIGHT, 18));
        l.setPadding(dp(18), dp(16), dp(18), dp(18));
        if (IS_LIGHT) l.setElevation(dp(2.5f));
        return l;
    }

    private static int blendColor(int c0, int c1, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int r = Math.round(((c0 >> 16) & 0xff) * (1f - t) + ((c1 >> 16) & 0xff) * t);
        int g = Math.round(((c0 >> 8) & 0xff) * (1f - t) + ((c1 >> 8) & 0xff) * t);
        int b = Math.round((c0 & 0xff) * (1f - t) + (c1 & 0xff) * t);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    Button button(String label, int style, View.OnClickListener click) {
        Button b = new Button(context) {
            @Override public void setTextSize(float sp) {
                super.setTextSize(sp);
                // Keep this button's chosen (often fractional) sp size as the upper limit.
                int min = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
                int max = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
                if (max > min) setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, TypedValue.COMPLEX_UNIT_PX);
                else setAutoSizeTextTypeUniformWithPresetSizes(new int[]{Math.max(1, max)}, TypedValue.COMPLEX_UNIT_PX);
            }
        };
        b.setSingleLine(true);
        b.setHorizontallyScrolling(false);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14.5f);
        b.setLetterSpacing(0.015f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setStateListAnimator(null);
        styleButton(b, style);
        b.setOnClickListener(click);
        return b;
    }

    void styleButton(Button b, int style) {
        if (style == PRIMARY) {
            b.setBackground(pressableGradient(GOLD_BRIGHT, GOLD, 0, 12));
            b.setTextColor(ON_ACCENT);
        } else if (style == OUTLINE) {
            b.setBackground(pressable(SURFACE, GOLD_DIM, 12));
            b.setTextColor(GOLD);
        } else if (style == DANGER) {
            b.setBackground(pressable(TERRACOTTA_TINT, TERRACOTTA, 12));
            b.setTextColor(TERRACOTTA);
        } else {
            b.setBackground(pressable(ELEVATED, BORDER, 12));
            b.setTextColor(TEXT);
        }
    }

    TextView chip(String label) {
        TextView tv = text(label, 13.5f, TEXT);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(38));
        tv.setMinWidth(dp(48));
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        tv.setLineSpacing(0, 1f);
        setChip(tv, false);
        return tv;
    }

    void setChip(TextView chip, boolean on) {
        chip.setBackground(pressable(on ? GOLD_TINT : ELEVATED, on ? GOLD : BORDER, 20));
        chip.setTextColor(on ? GOLD : TEXT);
        chip.setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    }

    /** A text field in the first app's form, of one line or of several. */
    EditText input(String hint, boolean multiline) {
        EditText et = new EditText(context);
        et.setHint(hint);
        et.setHintTextColor(DIM);
        et.setTextColor(TEXT);
        et.setTextSize(15);
        et.setPadding(dp(13), dp(11), dp(13), dp(11));
        et.setBackground(box(CARD_INNER, BORDER, 10));
        et.setHighlightColor(Theme.withAlpha(GOLD, 88));
        GradientDrawable cursor = new GradientDrawable();
        cursor.setColor(GOLD);
        cursor.setSize(dp(2), dp(20));
        et.setTextCursorDrawable(cursor);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        et.setSingleLine(!multiline);
        if (multiline) et.setMinLines(2);
        if (multiline) et.setGravity(Gravity.TOP | Gravity.START);
        return et;
    }

    View dot(int color, int sizeDp) {
        View v = new View(context);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        v.setBackground(d);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    void setDot(View dot, int color) {
        ((GradientDrawable) dot.getBackground()).setColor(color);
    }

    /** Shows a dialog whose whole face is the given view, with no system frame around it. */
    void show(AlertDialog dialog) {
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0));
    }

    private LinearLayout dialogBox() {
        LinearLayout box = column();
        box.setPadding(dp(22), dp(20), dp(22), dp(18));
        box.setBackground(gradientBox(SURFACE_TOP, SURFACE, BORDER_HIGHLIGHT, 18));
        return box;
    }

    /** A yes/no question in the app's own style. */
    void confirm(String message, String yes, String no, boolean danger, final Runnable onYes) {
        LinearLayout box = dialogBox();
        box.addView(serif(message, 18, TEXT));
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(box).create();
        Button noButton = button(no, NEUTRAL, v -> dialog.dismiss());
        Button yesButton = button(yes, danger ? DANGER : PRIMARY, v -> {
            dialog.dismiss();
            onYes.run();
        });
        add(box, equalRow(noButton, yesButton), 20);
        show(dialog);
    }

    /**
     * Builds a rich visual 2-column gallery of all 6 curated skins, rendering each preview tile
     * using that skin's own true colors, mini swatches, and active checkmark border.
     */
    LinearLayout buildSkinGallery(final IntConsumer onSelectSkin) {
        LinearLayout grid = column();
        String activeId = Theme.current().id;
        for (int i = 0; i < Theme.SKINS.length; i += 2) {
            View left = makeSkinPreviewCard(Theme.SKINS[i], i, Theme.SKINS[i].id.equals(activeId), onSelectSkin);
            if (i + 1 < Theme.SKINS.length) {
                View right = makeSkinPreviewCard(Theme.SKINS[i + 1], i + 1, Theme.SKINS[i + 1].id.equals(activeId), onSelectSkin);
                add(grid, equalRow(left, right), i == 0 ? 0 : 8);
            } else {
                add(grid, left, i == 0 ? 0 : 8);
            }
        }
        return grid;
    }

    private View makeSkinPreviewCard(final Theme.Skin s, final int idx, boolean active, final IntConsumer onSelectSkin) {
        LinearLayout card = column();
        int stroke = active ? s.gold : s.border;
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{s.surfaceTop, s.bg});
        bg.setCornerRadius(dp(13));
        bg.setStroke(dp(active ? 2f : 1f), stroke);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(s.ripple), bg, box(0xffffffff, 0, 13)));
        card.setPadding(dp(11), dp(10), dp(11), dp(10));

        // Top mini preview header: 3 palette swatches + active badge
        LinearLayout swatches = row();
        swatches.addView(swatchCircle(s.gold, 13, 0));
        swatches.addView(swatchCircle(s.sage, 10, 5));
        swatches.addView(swatchCircle(s.slateBlue, 10, 4));
        swatches.addView(swatchCircle(s.terracotta, 10, 4));
        View spacer = new View(context);
        swatches.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (active) {
            TextView check = bold("✓", 12, s.onAccent);
            check.setGravity(Gravity.CENTER);
            check.setBackground(box(s.gold, 0, 99));
            check.setPadding(dp(6), dp(1), dp(6), dp(1));
            check.setLineSpacing(0, 1f);
            swatches.addView(check);
        } else {
            TextView tag = text((s.isLight ? Texts.SKIN_LIGHT : Texts.SKIN_DARK).toString(), 9.5f, s.muted);
            tag.setLineSpacing(0, 1f);
            swatches.addView(tag);
        }
        card.addView(swatches);

        // Mini preview bar simulating an inner wave line
        View bar = new View(context);
        GradientDrawable barBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{s.gold, Theme.withAlpha(s.sage, 190), Theme.withAlpha(s.border, 90)});
        barBg.setCornerRadius(dp(2));
        bar.setBackground(barBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, dp(3));
        bLp.topMargin = dp(8);
        card.addView(bar, bLp);

        TextView title = bold(s.name(), 13f, s.text);
        title.setMaxLines(2);   // a long name at a large font size goes on to a second line
        add(card, title, 7);

        TextView sub = text(s.subtitle(), 10.5f, s.muted);
        sub.setMaxLines(3);   // the Greek descriptions of two skins need a third line
        sub.setLineSpacing(dp(1), 1f);
        add(card, sub, 2);

        card.setOnClickListener(v -> {
            if (onSelectSkin != null) onSelectSkin.accept(idx);
        });
        return card;
    }

    private View swatchCircle(int color, int sizeDp, int leftMarginDp) {
        View v = new View(context);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        v.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        if (leftMarginDp > 0) lp.leftMargin = dp(leftMarginDp);
        v.setLayoutParams(lp);
        return v;
    }

    /** Opens a quick modal sheet allowing the user to switch skins from anywhere in the app. */
    void showSkinPickerDialog(final IntConsumer onSelectSkin) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout box = dialogBox();
        box.addView(section(Texts.SKINS_TITLE.toString()));
        add(box, serif(Texts.SKINS_CHOOSE.toString(), 19, TEXT), 4);
        add(box, text(Texts.SKINS_NOTE.toString(), 12.5f, MUTED), 4);
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(scroll).create();
        add(box, buildSkinGallery(idx -> {
            dialog.dismiss();
            if (onSelectSkin != null) onSelectSkin.accept(idx);
        }), 14);
        add(box, button(Texts.CLOSE.toString(), NEUTRAL, v -> dialog.dismiss()), 14);
        scroll.addView(box);
        show(dialog);
    }

    /** Adds a full-width child with a gap above it. */
    void add(ViewGroup parent, View child, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        parent.addView(child, lp);
    }

    /** Compact rounded metric tile with clear label, crisp value, and optional subtle hint. */
    LinearLayout metricTile(String label, String value, int valueColor, String hint) {
        LinearLayout tile = column();
        tile.setBackground(box(CARD_INNER, BORDER, 11));
        tile.setPadding(dp(11), dp(9), dp(11), dp(9));
        tile.addView(text(label, 11, MUTED));
        TextView vtv = bold(value, 16, valueColor);
        vtv.setFontFeatureSettings("tnum");
        vtv.setSingleLine(true);
        add(tile, vtv, 2);
        if (hint != null && !hint.isEmpty()) {
            TextView htv = text(hint, 10.5f, DIM);
            htv.setSingleLine(true);
            add(tile, htv, 1);
        }
        return tile;
    }

    /** Clean horizontal gauge bar (0..100) for chip indices or clean percentages. */
    LinearLayout gaugeRow(String label, String valueText, double pct0to100, int barColor) {
        LinearLayout wrap = column();
        LinearLayout top = row();
        TextView ltv = text(label, 12.5f, TEXT);
        top.addView(ltv, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView vtv = bold(valueText, 13, barColor);
        vtv.setFontFeatureSettings("tnum");
        top.addView(vtv);
        wrap.addView(top);

        LinearLayout track = row();
        track.setBackground(box(CARD_INNER, BORDER, 5));
        double frac = Double.isNaN(pct0to100) ? 0.0 : Math.max(0.0, Math.min(1.0, pct0to100 / 100.0));
        barPiece(track, box(barColor, 0, 5), frac);
        barPiece(track, null, 1-frac);
        addSized(wrap, track, 7.5f, 4);
        return wrap;
    }

    /** Centered +/- dB deviation bar row (scale -6..+6 dB) with baseline/session text and plain hint. */
    LinearLayout deltaBarRow(String label, String plainHint, double dbVal, String rightText, int posColor, int negColor) {
        LinearLayout wrap = column();
        wrap.setBackground(box(CARD_INNER, BORDER, 10));
        wrap.setPadding(dp(11), dp(9), dp(11), dp(9));

        LinearLayout head = row();
        TextView ltv = bold(label, 12.5f, TEXT);
        head.addView(ltv, new LinearLayout.LayoutParams(0, -2, 1f));
        int valCol = Double.isNaN(dbVal) ? MUTED : Math.abs(dbVal) < 0.4 ? TEXT : (dbVal > 0 ? posColor : negColor);
        TextView rtv = bold(rightText, 12.5f, valCol);
        rtv.setFontFeatureSettings("tnum");
        head.addView(rtv);
        wrap.addView(head);

        LinearLayout bar = row();
        bar.setBackground(box(BG, BORDER, 4));
        double frac = Double.isNaN(dbVal) ? 0 : Math.max(-1, Math.min(1, dbVal / 6));
        double neg = Math.max(0, -frac)/2, pos = Math.max(0, frac)/2;
        barPiece(bar, null, 0.5-neg);
        barPiece(bar, neg > .005 ? new ColorDrawable(negColor) : null, neg);
        View zero = new View(context);
        zero.setBackgroundColor(DIM);
        bar.addView(zero, new LinearLayout.LayoutParams(Math.max(1,dp(1)), -1));
        barPiece(bar, pos > .005 ? new ColorDrawable(posColor) : null, pos);
        barPiece(bar, null, 0.5-pos);
        addSized(wrap, bar, 7.5f, 5);
        if (plainHint != null && !plainHint.isEmpty()) add(wrap, text(plainHint, 11, DIM), 4);
        return wrap;
    }
    private void barPiece(LinearLayout track, Drawable background, double weight) {
        View piece = new View(context);
        piece.setBackground(background);
        track.addView(piece, new LinearLayout.LayoutParams(0, -1, (float) Math.max(.001, weight)));
    }

    void addSized(LinearLayout parent, View child, float height, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(height));
        lp.topMargin = dp(top);
        parent.addView(child, lp);
    }

    static int phaseColor(String state) {
        switch (History.phaseTone(state)) {
            case SAGE: return SAGE;
            case GOLD: return GOLD;
            case SLATE_BLUE: return SLATE_BLUE;
            case TERRACOTTA: return TERRACOTTA;
            case DIM: return DIM;
            default: return BORDER;
        }
    }

    static int bucketColor(String key, boolean tint) {
        switch (Review.normalizeBucket(key)) {
            case "body_calm": return tint ? SAGE_TINT : SAGE;
            case "body_effort": return tint ? GOLD_TINT : GOLD;
            case "thoughts": return tint ? TERRACOTTA_TINT : TERRACOTTA;
            case "daydream": return tint ? VIOLET_TINT : VIOLET;
            case "drowsy": return tint ? SLATE_TINT : SLATE_BLUE;
            default: return tint ? ELEVATED : BORDER;
        }
    }

    /** Lays the given views side by side with equal width. */
    LinearLayout equalRow(View... children) {
        LinearLayout r = row();
        for (int i = 0; i < children.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);   // as tall as the tallest of the row
            if (i > 0) lp.leftMargin = dp(8);
            r.addView(children[i], lp);
        }
        return r;
    }
}
