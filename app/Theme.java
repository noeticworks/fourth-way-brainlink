package gr.fourthway.brainlink2;

/**
 * The first app's skins, copied from its Theme (v0.13.10). Changed here: the package, the two
 * lines that pick the language, and apply(), which no longer calls the Android side (Ui reads it).
 *
 * Curated visual skins ("looks") for Τέταρτος Δρόμος / The Work.
 * Kept pure Java (no Android framework imports) so desktop verification tests can check
 * WCAG contrast ratios, luminance bounds, and token completeness directly.
 */
final class Theme {
    static final class Skin {
        final String id;
        final String nameEl, nameEn;
        final String subEl, subEn;
        final boolean isLight;
        final boolean serifHeadings;

        final int bg, bgGlow;
        final int surface, surfaceTop, elevated, cardInner;
        final int border, borderHighlight;
        final int gold, goldBright, goldDim, goldTint, onAccent;
        final int text, muted, dim;
        final int sage, sageTint;
        final int terracotta, terracottaTint;
        final int slateBlue, slateTint;
        final int violet, violetTint;
        final int teal, amber;
        final int grid, ripple, crosshair;

        Skin(
            String id,
            String nameEl, String nameEn,
            String subEl, String subEn,
            boolean isLight, boolean serifHeadings,
            int bg, int bgGlow,
            int surface, int surfaceTop, int elevated, int cardInner,
            int border, int borderHighlight,
            int gold, int goldBright, int goldDim, int goldTint, int onAccent,
            int text, int muted, int dim,
            int sage, int sageTint,
            int terracotta, int terracottaTint,
            int slateBlue, int slateTint,
            int violet, int violetTint,
            int teal, int amber,
            int grid, int ripple, int crosshair
        ) {
            this.id = id;
            this.nameEl = nameEl;
            this.nameEn = nameEn;
            this.subEl = subEl;
            this.subEn = subEn;
            this.isLight = isLight;
            this.serifHeadings = serifHeadings;
            this.bg = bg;
            this.bgGlow = bgGlow;
            this.surface = surface;
            this.surfaceTop = surfaceTop;
            this.elevated = elevated;
            this.cardInner = cardInner;
            this.border = border;
            this.borderHighlight = borderHighlight;
            this.gold = gold;
            this.goldBright = goldBright;
            this.goldDim = goldDim;
            this.goldTint = goldTint;
            this.onAccent = onAccent;
            this.text = text;
            this.muted = muted;
            this.dim = dim;
            this.sage = sage;
            this.sageTint = sageTint;
            this.terracotta = terracotta;
            this.terracottaTint = terracottaTint;
            this.slateBlue = slateBlue;
            this.slateTint = slateTint;
            this.violet = violet;
            this.violetTint = violetTint;
            this.teal = teal;
            this.amber = amber;
            this.grid = grid;
            this.ripple = ripple;
            this.crosshair = crosshair;
        }

        String name() { return Texts.greek ? nameEl : nameEn; }
        String subtitle() { return Texts.greek ? subEl : subEn; }
    }

    static final Skin OBSIDIAN = new Skin(
        "obsidian",
        "Οψιδιανός & Χρυσός", "Obsidian & Gold",
        "Κλασικό νυχτερινό · θερμός μπρούντζος", "Signature nocturne · warm antique brass",
        false, true,
        0xff09090d, 0xff151310,
        0xff13131a, 0xff191923, 0xff1d1d27, 0xff0e0e14,
        0xff2a2a36, 0xff3c372d,
        0xffcca870, 0xffdfc08c, 0xff8c744c, 0xff292115, 0xff0b0a08,
        0xffece7db, 0xff96928a, 0xff625f59,
        0xff7da371, 0xff19261b,
        0xffcc6e5e, 0xff2b1817,
        0xff6e94bd, 0xff16212e,
        0xffa184bd, 0xff231b2d,
        0xff5fb0aa, 0xffd9984e,
        0xff22222e, 0x2effffff, 0xeeece7db
    );

    static final Skin PARCHMENT = new Skin(
        "parchment",
        "Περγαμηνή", "Prieuré Parchment",
        "Θερμό χαρτί βιβλίου · ιδανικό για ανάγνωση", "Warm book page · ideal for daytime & reading",
        true, true,
        0xfff4efe4, 0xfffaf6ed,
        0xfffffdf8, 0xffffffff, 0xffede6d8, 0xfff6f1e6,
        0xffd8cebc, 0xffc4b59b,
        0xff8a5a24, 0xff9e692c, 0xffa67c4e, 0xfff2e6d0, 0xfffffdf8,
        0xff1f1b16, 0xff5e564c, 0xff877e72,
        0xff366942, 0xffe1efe4,
        0xffa83e32, 0xfff7e3e0,
        0xff345d85, 0xffe1ebf5,
        0xff684785, 0xffede5f5,
        0xff286e6a, 0xff9c5d16,
        0xffe2dacb, 0x201f1b16, 0xdd1f1b16
    );

    static final Skin INDIGO = new Skin(
        "indigo",
        "Μεσονύκτιο Λουλάκι", "Celestial Indigo",
        "Αστεροσκοπείο · βαθύ μπλε & ασήμι", "Observatory · cosmos navy & starlight",
        false, true,
        0xff070c14, 0xff0e1829,
        0xff0f1724, 0xff152033, 0xff182438, 0xff0a101a,
        0xff23334d, 0xff31486b,
        0xff78b6e8, 0xff99cbf2, 0xff4e7ea8, 0xff13263b, 0xff060c14,
        0xffe6eef8, 0xff8ca0b8, 0xff586b82,
        0xff69b396, 0xff112922,
        0xffd4726a, 0xff2d181b,
        0xff829ce0, 0xff17213b,
        0xffa88be0, 0xff221c36,
        0xff5cc2c7, 0xffdbb06b,
        0xff1a273b, 0x2effffff, 0xeee6eef8
    );

    static final Skin JADE = new Skin(
        "jade",
        "Μοναστηριακός Νεφρίτης", "Monastic Jade",
        "Ησυχαστήριο · βαθύ κυπαρίσσι & σελαντόν", "Forest sanctuary · deep cypress & celadon",
        false, true,
        0xff080f0c, 0xff0f1f19,
        0xff101c17, 0xff15261f, 0xff192b24, 0xff0b1410,
        0xff233b31, 0xff315244,
        0xff74bf9f, 0xff92d4b7, 0xff4b856d, 0xff142b22, 0xff07100c,
        0xffe4ede8, 0xff8ba196, 0xff586e63,
        0xff8cc476, 0xff182916,
        0xffcf7463, 0xff2b1916,
        0xff6ca0bd, 0xff14232c,
        0xffa188c2, 0xff221c2e,
        0xff5cb8b2, 0xffd4a862,
        0xff1a2b24, 0x2effffff, 0xeee4ede8
    );

    static final Skin EMBER = new Skin(
        "ember",
        "Σιωπηλή Χόβολη · OLED", "Silent Ember · OLED",
        "Απόλυτο μαύρο · μηδενικό μπλε φως τη νύχτα", "True pitch black · zero blue-light for night sittings",
        false, true,
        0xff000000, 0xff0d0806,
        0xff0b0908, 0xff130f0d, 0xff181310, 0xff050404,
        0xff261e19, 0xff3b2c23,
        0xffd98a58, 0xffeba475, 0xff915a38, 0xff26160d, 0xff080503,
        0xffe3d5c8, 0xff948477, 0xff61554b,
        0xff829e6d, 0xff171f13,
        0xffcf6052, 0xff26110f,
        0xff758fa8, 0xff131a22,
        0xff9e7da6, 0xff1f1622,
        0xff639e96, 0xffd69e4e,
        0xff1a1411, 0x2affdcc2, 0xeee3d5c8
    );

    static final Skin ALABASTER = new Skin(
        "alabaster",
        "Αλάβαστρο", "Nordic Alabaster",
        "Καθαρό όργανο ακριβείας · μέγιστη ευκρίνεια", "Precision studio light · crisp outdoor clarity",
        true, false,
        0xfff0f3f7, 0xfff8fafc,
        0xffffffff, 0xffffffff, 0xffe6ebf2, 0xfff4f7fa,
        0xffd2dae6, 0xffb8c5d6,
        0xff245682, 0xff2f6ba1, 0xff587fa3, 0xffdfeaf5, 0xffffffff,
        0xff121820, 0xff4f5b6b, 0xff7b8798,
        0xff266e4a, 0xffdff0e7,
        0xffb03830, 0xfff8e2e0,
        0xff2c6694, 0xffdfecf7,
        0xff5e438a, 0xffebe4f7,
        0xff1e7075, 0xff9e5b14,
        0xffdce3ed, 0x1e121820, 0xdd121820
    );

    static final Skin[] SKINS = {
        OBSIDIAN, PARCHMENT, INDIGO, JADE, EMBER, ALABASTER
    };

    private static volatile Skin current = OBSIDIAN;

    private Theme() {}

    static Skin current() {
        return current;
    }

    static int indexOf(String id) {
        if (id != null) {
            for (int i = 0; i < SKINS.length; i++) {
                if (SKINS[i].id.equals(id)) return i;
            }
        }
        return 0;
    }

    static Skin byId(String id) {
        return SKINS[indexOf(id)];
    }

    static void apply(Skin skin) {
        if (skin == null) skin = OBSIDIAN;
        current = skin;
    }

    static void applyById(String id) {
        apply(byId(id));
    }

    /** Utility: apply 0..255 alpha to any RGB int color. */
    static int withAlpha(int rgb, int alpha0to255) {
        int a = Math.max(0, Math.min(255, alpha0to255));
        return (rgb & 0x00ffffff) | (a << 24);
    }

    /** WCAG 2.1 relative luminance (0.0 = pitch black, 1.0 = pure white). */
    static double relativeLuminance(int color) {
        double r = channelLinear((color >> 16) & 0xff);
        double g = channelLinear((color >> 8) & 0xff);
        double b = channelLinear(color & 0xff);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /** WCAG 2.1 contrast ratio (1.0 .. 21.0) between two opaque colors. */
    static double contrastRatio(int c1, int c2) {
        double l1 = relativeLuminance(c1);
        double l2 = relativeLuminance(c2);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static double channelLinear(int v8) {
        double s = v8 / 255.0;
        return s <= 0.03928 ? (s / 12.92) : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
